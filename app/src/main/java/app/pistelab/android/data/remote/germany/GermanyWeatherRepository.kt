package app.pistelab.android.data.remote.germany

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.germany.DwdPoiCsvParser
import app.pistelab.android.domain.germany.DwdStationSpec
import app.pistelab.android.domain.germany.GermanStationsAndWebcams
import app.pistelab.android.domain.germany.GermanyStationReading
import app.pistelab.android.domain.germany.GermanyStationsSnapshot
import app.pistelab.android.domain.germany.GermanyWeatherSource
import app.pistelab.android.domain.germany.LwdBayernStationParser
import app.pistelab.android.domain.germany.LwdBayernStationSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches and caches real-time official German mountain weather station observations from:
 * 1. **Lawinenwarndienst Bayern (`api-la-dok.bayern.de/public/weatherWeb/{stationId}`)** —
 *    10-minute high-alpine snow depth, 24h new snow delta, air/snow temperature, and wind data
 *    across 20 Bavarian Alpine station complexes (10-minute memory + disk cache).
 * 2. **Deutscher Wetterdienst (DWD) Open Data POI CSV (`opendata.dwd.de/weather/weather_reports/poi/{wmoId}-BEOB.csv`)** —
 *    hourly summit & mountain observations across the Bavarian Alps and all German Mittelgebirge
 *    (15-minute memory + disk cache).
 *
 * All requested stations are fetched concurrently with per-station timeouts, per-station mutexes,
 * stale-cache fallback, and graceful partial-failure handling (one slow or offline station never
 * fails the entire call).
 */
@Singleton
class GermanyWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val lwdBaseUrl: String,
    private val dwdPoiBaseUrl: String,
    private val cacheDirProvider: () -> File,
    private val nowProvider: () -> Long
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        baseOkHttpClient: OkHttpClient,
        json: Json,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        lwdBaseUrl = LWD_BAYERN_WEATHER_WEB_BASE_URL,
        dwdPoiBaseUrl = DWD_POI_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        lwdBaseUrl: String,
        dwdPoiBaseUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        lwdBaseUrl = lwdBaseUrl.trimEnd('/'),
        dwdPoiBaseUrl = dwdPoiBaseUrl.trimEnd('/'),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedStationEntry(
        val fetchedAtEpochMs: Long,
        val reading: GermanyStationReading
    )

    private sealed interface StationFetchOutcome {
        data class Available(
            val reading: GermanyStationReading,
            val fetchedAtEpochMs: Long,
            val isStale: Boolean
        ) : StationFetchOutcome

        data class Failed(val error: Throwable) : StationFetchOutcome
    }

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val stationMemoryCache = ConcurrentHashMap<String, CachedStationEntry>()
    private val stationMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Resolves and fetches real-time German mountain weather stations (LWD Bayern + DWD Open Data)
     * for the given preferred station IDs and/or GPS coordinates.
     */
    suspend fun getStationsForLocation(
        preferredLwdStationIds: List<Int> = emptyList(),
        preferredDwdStationIds: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3,
        forceRefresh: Boolean = false
    ): Result<GermanyStationsSnapshot> = withContext(ioDispatcher) {
        val lwdSpecs = GermanStationsAndWebcams.resolveLwdBayernStations(
            preferredIds = preferredLwdStationIds,
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount
        )
        val dwdSpecs = GermanStationsAndWebcams.resolveDwdStations(
            preferredIds = preferredDwdStationIds,
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount
        )

        if (lwdSpecs.isEmpty() && dwdSpecs.isEmpty()) {
            return@withContext Result.success(
                GermanyStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )
        }

        fetchAndMerge(
            lwdSpecs = lwdSpecs,
            dwdSpecs = dwdSpecs,
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount.coerceIn(1, MAX_MERGED_READINGS),
            forceRefresh = forceRefresh
        )
    }

    /**
     * Fetches the explicitly requested LWD Bayern and DWD station specs in parallel with partial
     * failure tolerance and per-station caching.
     */
    suspend fun getStations(
        lwdSpecs: List<LwdBayernStationSpec> = emptyList(),
        dwdSpecs: List<DwdStationSpec> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = MAX_MERGED_READINGS,
        forceRefresh: Boolean = false
    ): Result<GermanyStationsSnapshot> = withContext(ioDispatcher) {
        val distinctLwd = lwdSpecs.distinctBy { it.stationId }
        val distinctDwd = dwdSpecs.distinctBy { it.wmoId }

        if (distinctLwd.isEmpty() && distinctDwd.isEmpty()) {
            return@withContext Result.success(
                GermanyStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )
        }

        fetchAndMerge(
            lwdSpecs = distinctLwd,
            dwdSpecs = distinctDwd,
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount.coerceIn(1, MAX_MERGED_READINGS),
            forceRefresh = forceRefresh
        )
    }

    private suspend fun fetchAndMerge(
        lwdSpecs: List<LwdBayernStationSpec>,
        dwdSpecs: List<DwdStationSpec>,
        latitude: Double?,
        longitude: Double?,
        maxCount: Int,
        forceRefresh: Boolean
    ): Result<GermanyStationsSnapshot> = coroutineScope {
        val lwdJobs = lwdSpecs.map { spec ->
            async { fetchOrLoadLwdStation(spec, forceRefresh) }
        }
        val dwdJobs = dwdSpecs.map { spec ->
            async { fetchOrLoadDwdStation(spec, forceRefresh) }
        }

        val lwdOutcomes = lwdJobs.awaitAll()
        val dwdOutcomes = dwdJobs.awaitAll()
        val allOutcomes = lwdOutcomes + dwdOutcomes

        val availableLwd = lwdOutcomes.filterIsInstance<StationFetchOutcome.Available>()
        val availableDwd = dwdOutcomes.filterIsInstance<StationFetchOutcome.Available>()

        if (availableLwd.isEmpty() && availableDwd.isEmpty()) {
            val firstError = allOutcomes.filterIsInstance<StationFetchOutcome.Failed>()
                .firstOrNull()?.error
                ?: IllegalStateException("Unable to load requested German weather stations")
            return@coroutineScope Result.failure(firstError)
        }

        val merged = mergeReadings(
            lwdReadings = availableLwd.map { it.reading },
            dwdReadings = availableDwd.map { it.reading },
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount
        )

        val fetchedAtMs = (availableLwd + availableDwd)
            .maxOfOrNull { it.fetchedAtEpochMs }
            ?: nowProvider()
        val anyStale = (availableLwd + availableDwd).any { it.isStale }

        Result.success(
            GermanyStationsSnapshot(
                fetchedAtEpochMs = fetchedAtMs,
                readings = merged,
                isStale = anyStale
            )
        )
    }

    private suspend fun fetchOrLoadLwdStation(
        spec: LwdBayernStationSpec,
        forceRefresh: Boolean
    ): StationFetchOutcome {
        val cacheKey = "lwd_${spec.stationId}"
        return fetchOrLoadSingleStation(
            cacheKey = cacheKey,
            ttlMs = LWD_CACHE_TTL_MS,
            forceRefresh = forceRefresh
        ) {
            val url = "$lwdBaseUrl/${spec.stationId}"
            when (val http = executeGetText(url, MAX_LWD_PAYLOAD_CHARS, "application/json, */*")) {
                is HttpTextResult.Ok -> LwdBayernStationParser.parseWeatherWebPayload(http.body, spec)
                is HttpTextResult.Error -> Result.failure(http.error)
            }
        }
    }

    private suspend fun fetchOrLoadDwdStation(
        spec: DwdStationSpec,
        forceRefresh: Boolean
    ): StationFetchOutcome {
        val cacheKey = "dwd_${spec.wmoId}"
        return fetchOrLoadSingleStation(
            cacheKey = cacheKey,
            ttlMs = DWD_CACHE_TTL_MS,
            forceRefresh = forceRefresh
        ) {
            val url = "$dwdPoiBaseUrl/${spec.wmoId}-BEOB.csv"
            when (val http = executeGetText(url, MAX_DWD_PAYLOAD_CHARS, "text/csv, text/plain, */*")) {
                is HttpTextResult.Ok -> DwdPoiCsvParser.parsePoiCsv(http.body, spec)
                is HttpTextResult.Error -> Result.failure(http.error)
            }
        }
    }

    private suspend fun fetchOrLoadSingleStation(
        cacheKey: String,
        ttlMs: Long,
        forceRefresh: Boolean,
        networkLoader: () -> Result<GermanyStationReading>
    ): StationFetchOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            stationMemoryCache[cacheKey]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, ttlMs) }
                ?.let { cached ->
                    return StationFetchOutcome.Available(
                        reading = cached.reading,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        val mutex = stationMutexes.computeIfAbsent(cacheKey) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                stationMemoryCache[cacheKey]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, ttlMs) }
                    ?.let { cached ->
                        return@withLock StationFetchOutcome.Available(
                            reading = cached.reading,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readDiskCache(stationCacheFile(cacheKey))
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, ttlMs) }
                if (diskFresh != null) {
                    stationMemoryCache[cacheKey] = diskFresh
                    return@withLock StationFetchOutcome.Available(
                        reading = diskFresh.reading,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = stationMemoryCache[cacheKey]
                ?: readDiskCache(stationCacheFile(cacheKey))

            val result = networkLoader()
            result.fold(
                onSuccess = { reading ->
                    val entry = CachedStationEntry(
                        fetchedAtEpochMs = lockedNowMs,
                        reading = reading
                    )
                    stationMemoryCache[cacheKey] = entry
                    writeDiskCache(stationCacheFile(cacheKey), entry)
                    StationFetchOutcome.Available(
                        reading = reading,
                        fetchedAtEpochMs = lockedNowMs,
                        isStale = false
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null) {
                        StationFetchOutcome.Available(
                            reading = staleFallback.reading,
                            fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                            isStale = true
                        )
                    } else {
                        StationFetchOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private fun mergeReadings(
        lwdReadings: List<GermanyStationReading>,
        dwdReadings: List<GermanyStationReading>,
        latitude: Double?,
        longitude: Double?,
        maxCount: Int
    ): List<GermanyStationReading> {
        val merged = ArrayList<GermanyStationReading>(lwdReadings.size + dwdReadings.size)
        val seenIds = HashSet<String>()

        for (lwd in lwdReadings) {
            if (seenIds.add(lwd.stationId)) {
                merged.add(lwd)
            }
        }

        for (dwd in dwdReadings) {
            if (dwd.stationId in seenIds) continue
            val dwdNorm = normalizeStationName(dwd.stationName)
            val colocatedIdx = merged.indexOfFirst { existing ->
                existing.source == GermanyWeatherSource.LWD_BAYERN &&
                    (normalizeStationName(existing.stationName).contains(dwdNorm) ||
                        dwdNorm.contains(normalizeStationName(existing.stationName))) &&
                    GeoMath.haversineDistanceMeters(
                        existing.latitude,
                        existing.longitude,
                        dwd.latitude,
                        dwd.longitude
                    ) <= COLOCATED_DEDUP_RADIUS_METERS
            }
            if (colocatedIdx >= 0) {
                val existing = merged[colocatedIdx]
                merged[colocatedIdx] = existing.copy(
                    observedAtEpochMs = maxOf(existing.observedAtEpochMs, dwd.observedAtEpochMs),
                    temperatureC = existing.temperatureC ?: dwd.temperatureC,
                    dewPointC = existing.dewPointC ?: dwd.dewPointC,
                    windSpeedMps = existing.windSpeedMps ?: dwd.windSpeedMps,
                    windGustMps = existing.windGustMps ?: dwd.windGustMps,
                    windDirectionDeg = existing.windDirectionDeg ?: dwd.windDirectionDeg,
                    pressureHpa = existing.pressureHpa ?: dwd.pressureHpa,
                    humidityPct = existing.humidityPct ?: dwd.humidityPct,
                    cloudCoverPct = existing.cloudCoverPct ?: dwd.cloudCoverPct,
                    visibilityKm = existing.visibilityKm ?: dwd.visibilityKm,
                    snowDepthMeters = existing.snowDepthMeters ?: dwd.snowDepthMeters,
                    newSnow24hMeters = existing.newSnow24hMeters ?: dwd.newSnow24hMeters
                )
            } else {
                seenIds.add(dwd.stationId)
                merged.add(dwd)
            }
        }

        val hasCoords = hasValidCoordinates(latitude, longitude)
        return merged
            .sortedWith(
                compareBy<GermanyStationReading>(
                    { -it.elevationMeters },
                    { reading ->
                        if (hasCoords) {
                            GeoMath.haversineDistanceMeters(
                                latitude!!,
                                longitude!!,
                                reading.latitude,
                                reading.longitude
                            )
                        } else {
                            0.0
                        }
                    },
                    { it.stationId }
                )
            )
            .take(maxCount)
    }

    private fun executeGetText(url: String, maxChars: Int, acceptHeader: String): HttpTextResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", acceptHeader)
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    HttpTextResult.Error(
                        IllegalStateException("Germany weather HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Germany weather HTTP response for $url")
                        )
                        body.length > maxChars -> HttpTextResult.Error(
                            IllegalStateException("Germany weather payload exceeds size limit for $url")
                        )
                        else -> HttpTextResult.Ok(body)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            HttpTextResult.Error(t)
        }
    }

    private fun isCacheFresh(fetchedAtEpochMs: Long, nowMs: Long, ttlMs: Long): Boolean {
        val ageMs = nowMs - fetchedAtEpochMs
        return ageMs in 0..ttlMs
    }

    private fun stationCacheFile(cacheKey: String): File =
        File(cacheDir, "$cacheKey.json")

    private fun readDiskCache(file: File): CachedStationEntry? {
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedStationEntry.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(file: File, entry: CachedStationEntry) {
        runCatching {
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedStationEntry.serializer(), entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun hasValidCoordinates(lat: Double?, lon: Double?): Boolean =
        lat != null && lon != null && lat.isFinite() && lon.isFinite()

    companion object {
        const val LWD_BAYERN_WEATHER_WEB_BASE_URL =
            "https://api-la-dok.bayern.de/public/weatherWeb"
        const val DWD_POI_BASE_URL =
            "https://opendata.dwd.de/weather/weather_reports/poi"

        const val LWD_CACHE_TTL_MS = 10L * 60L * 1_000L
        const val DWD_CACHE_TTL_MS = 15L * 60L * 1_000L
        const val MAX_MERGED_READINGS = 4

        private const val COLOCATED_DEDUP_RADIUS_METERS = 2_000.0
        private const val CACHE_DIR_NAME = "germany_live_cache"
        private const val MAX_LWD_PAYLOAD_CHARS = 1 * 1024 * 1024
        private const val MAX_DWD_PAYLOAD_CHARS = 512 * 1024

        private fun normalizeStationName(name: String): String {
            val expanded = name.replace("ß", "ss").replace("ẞ", "ss")
            return Normalizer.normalize(expanded, Normalizer.Form.NFD)
                .replace(Regex("""\p{Mn}+"""), "")
                .lowercase(Locale.ROOT)
                .replace(Regex("""[^a-z0-9]+"""), " ")
                .trim()
        }
    }
}
