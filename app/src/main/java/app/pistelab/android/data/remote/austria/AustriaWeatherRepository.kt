package app.pistelab.android.data.remote.austria

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.austria.AustriaStationReading
import app.pistelab.android.domain.austria.AustriaStationsSnapshot
import app.pistelab.android.domain.austria.AustriaWeatherSource
import app.pistelab.android.domain.austria.AustrianAvalancheCatalog
import app.pistelab.android.domain.austria.AustrianFederalState
import app.pistelab.android.domain.austria.AustrianStationsAndWebcams
import app.pistelab.android.domain.austria.GeoSphereStationSpec
import app.pistelab.android.domain.austria.GeoSphereTawesParser
import app.pistelab.android.domain.austria.LwdSnowStationParser
import app.pistelab.android.domain.engine.GeoMath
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches and caches real-time official Austrian alpine weather station data from:
 * 1. **GeoSphere Austria Open Data Hub (`tawes-v1-10min`)** — single batched HTTP call covering
 *    all 7 Alpine federal states with 5-minute memory + disk caching
 *    (`cacheDir/austria_live_cache/geosphere_<key>.json`).
 * 2. **LWD Tirol (`static.avalanche.report/weather_stations/stations.geojson`)** — fetched in
 *    parallel whenever `includeLwdTirol = true` or the target coordinate resolves to Tirol
 *    (`AT-07`), with 10-minute memory + disk caching
 *    (`cacheDir/austria_live_cache/lwd_tirol_stations.json`), selecting the nearest 2 live LWD
 *    summit snow/wind stations and merging cleanly with GeoSphere stations (deduplicated, ordered
 *    highest/nearest first, max 4 readings).
 *
 * Uses graceful stale-cache fallback on network outage and never poisons caches on cold errors.
 */
@Singleton
class AustriaWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val geoSphereBaseUrl: String,
    private val lwdGeoJsonUrl: String,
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
        geoSphereBaseUrl = GEOSPHERE_TAWES_BASE_URL,
        lwdGeoJsonUrl = LWD_TIROL_GEOJSON_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        geoSphereBaseUrl: String,
        lwdGeoJsonUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        geoSphereBaseUrl = geoSphereBaseUrl.trimEnd('/'),
        lwdGeoJsonUrl = lwdGeoJsonUrl.trim(),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedReadingsEntry(
        val fetchedAtEpochMs: Long,
        val readings: List<AustriaStationReading>
    )

    private sealed interface FetchOutcome {
        data class Available(
            val readings: List<AustriaStationReading>,
            val fetchedAtEpochMs: Long,
            val isStale: Boolean
        ) : FetchOutcome

        data class Failed(val error: Throwable) : FetchOutcome
    }

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val geoSphereMemoryCache = ConcurrentHashMap<String, CachedReadingsEntry>()
    private val geoSphereMutexes = ConcurrentHashMap<String, Mutex>()

    @Volatile
    private var lwdMemoryCache: CachedReadingsEntry? = null
    private val lwdMutex = Mutex()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Resolves and fetches real-time Austrian mountain stations for the given preferred GeoSphere
     * station IDs and/or Alpine GPS coordinates, automatically augmenting Tirol (`AT-07`) queries
     * with live LWD Tirol high-alpine snow & wind stations.
     */
    suspend fun getStationsForLocation(
        preferredStationIds: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3,
        includeLwdTirol: Boolean = false,
        forceRefresh: Boolean = false
    ): Result<AustriaStationsSnapshot> = withContext(ioDispatcher) {
        val targetSpecs = AustrianStationsAndWebcams.resolveGeoSphereStations(
            preferredIds = preferredStationIds,
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount
        )
        val shouldFetchLwd = hasValidCoordinates(latitude, longitude) && (
            includeLwdTirol ||
                AustrianAvalancheCatalog.resolveStateForCoordinate(latitude, longitude) == AustrianFederalState.AT_07
            )

        if (targetSpecs.isEmpty() && !shouldFetchLwd) {
            return@withContext Result.success(
                AustriaStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )
        }

        fetchAndMerge(
            geoSphereSpecs = targetSpecs,
            latitude = latitude,
            longitude = longitude,
            fetchLwdTirol = shouldFetchLwd,
            forceRefresh = forceRefresh
        )
    }

    /**
     * Fetches the requested GeoSphere [stations] in a single batched HTTP call, optionally
     * fetching LWD Tirol stations in parallel when [includeLwdTirol] is true (or [latitude]/
     * [longitude] resolve to Tirol `AT-07`).
     */
    suspend fun getStations(
        stations: List<GeoSphereStationSpec>,
        latitude: Double? = null,
        longitude: Double? = null,
        includeLwdTirol: Boolean = false,
        forceRefresh: Boolean = false
    ): Result<AustriaStationsSnapshot> = withContext(ioDispatcher) {
        val distinctSpecs = stations.distinctBy { it.stationId }
        val shouldFetchLwd = hasValidCoordinates(latitude, longitude) && (
            includeLwdTirol ||
                AustrianAvalancheCatalog.resolveStateForCoordinate(latitude, longitude) == AustrianFederalState.AT_07
            )

        if (distinctSpecs.isEmpty() && !shouldFetchLwd) {
            return@withContext Result.success(
                AustriaStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )
        }

        fetchAndMerge(
            geoSphereSpecs = distinctSpecs,
            latitude = latitude,
            longitude = longitude,
            fetchLwdTirol = shouldFetchLwd,
            forceRefresh = forceRefresh
        )
    }

    private suspend fun fetchAndMerge(
        geoSphereSpecs: List<GeoSphereStationSpec>,
        latitude: Double?,
        longitude: Double?,
        fetchLwdTirol: Boolean,
        forceRefresh: Boolean
    ): Result<AustriaStationsSnapshot> = coroutineScope {
        val geoDeferred = if (geoSphereSpecs.isNotEmpty()) {
            async { fetchOrLoadGeoSphereBatch(geoSphereSpecs, forceRefresh) }
        } else {
            null
        }
        val lwdDeferred = if (fetchLwdTirol) {
            async { fetchOrLoadLwdTirol(forceRefresh) }
        } else {
            null
        }

        val geoOutcome = geoDeferred?.await()
        val lwdOutcome = lwdDeferred?.await()

        val geoAvailable = geoOutcome as? FetchOutcome.Available
        val lwdAvailable = lwdOutcome as? FetchOutcome.Available

        if (geoAvailable == null && lwdAvailable == null) {
            val firstError = (geoOutcome as? FetchOutcome.Failed)?.error
                ?: (lwdOutcome as? FetchOutcome.Failed)?.error
                ?: IllegalStateException("Unable to load requested Austrian weather stations")
            return@coroutineScope Result.failure(firstError)
        }

        val geoReadings = geoAvailable?.readings.orEmpty()
        val lwdNearest = if (lwdAvailable != null && hasValidCoordinates(latitude, longitude)) {
            LwdSnowStationParser.selectNearestStations(
                readings = lwdAvailable.readings,
                latitude = latitude!!,
                longitude = longitude!!,
                maxRadiusMeters = LWD_PROXIMITY_RADIUS_METERS,
                maxCount = MAX_LWD_STATIONS
            )
        } else {
            emptyList()
        }

        val merged = mergeReadings(
            geoReadings = geoReadings,
            lwdReadings = lwdNearest,
            latitude = latitude,
            longitude = longitude
        )

        val fetchedAtMs = listOfNotNull(
            geoAvailable?.fetchedAtEpochMs,
            lwdAvailable?.fetchedAtEpochMs
        ).maxOrNull() ?: nowProvider()

        val anyStale = (geoAvailable?.isStale == true) || (lwdAvailable?.isStale == true)

        Result.success(
            AustriaStationsSnapshot(
                fetchedAtEpochMs = fetchedAtMs,
                readings = merged,
                isStale = anyStale
            )
        )
    }

    private suspend fun fetchOrLoadGeoSphereBatch(
        specs: List<GeoSphereStationSpec>,
        forceRefresh: Boolean
    ): FetchOutcome {
        val sortedIds = specs.map { it.stationId.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        val cacheKey = buildBatchCacheKey(sortedIds)
        val nowMs = nowProvider()

        if (!forceRefresh) {
            geoSphereMemoryCache[cacheKey]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, GEOSPHERE_CACHE_TTL_MS) }
                ?.let { cached ->
                    return FetchOutcome.Available(
                        readings = cached.readings,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        val mutex = geoSphereMutexes.computeIfAbsent(cacheKey) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                geoSphereMemoryCache[cacheKey]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, GEOSPHERE_CACHE_TTL_MS) }
                    ?.let { cached ->
                        return@withLock FetchOutcome.Available(
                            readings = cached.readings,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readDiskCache(geoSphereCacheFile(cacheKey))
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, GEOSPHERE_CACHE_TTL_MS) }
                if (diskFresh != null) {
                    geoSphereMemoryCache[cacheKey] = diskFresh
                    return@withLock FetchOutcome.Available(
                        readings = diskFresh.readings,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = geoSphereMemoryCache[cacheKey]
                ?: readDiskCache(geoSphereCacheFile(cacheKey))

            val specMap = AustrianStationsAndWebcams.GEOSPHERE_STATIONS_BY_ID +
                specs.associateBy { it.stationId }
            val url = buildGeoSphereUrl(sortedIds)

            val result = when (val http = executeGetText(url, MAX_GEOSPHERE_PAYLOAD_CHARS)) {
                is HttpTextResult.Ok -> GeoSphereTawesParser.parseTawesPayload(http.body, specMap)
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            result.fold(
                onSuccess = { readings ->
                    val entry = CachedReadingsEntry(
                        fetchedAtEpochMs = lockedNowMs,
                        readings = readings
                    )
                    geoSphereMemoryCache[cacheKey] = entry
                    writeDiskCache(geoSphereCacheFile(cacheKey), entry)
                    FetchOutcome.Available(
                        readings = readings,
                        fetchedAtEpochMs = lockedNowMs,
                        isStale = false
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readings.isNotEmpty()) {
                        FetchOutcome.Available(
                            readings = staleFallback.readings,
                            fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                            isStale = true
                        )
                    } else {
                        FetchOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private suspend fun fetchOrLoadLwdTirol(forceRefresh: Boolean): FetchOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            lwdMemoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs, LWD_CACHE_TTL_MS) }
                ?.let { cached ->
                    return FetchOutcome.Available(
                        readings = cached.readings,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        return lwdMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                lwdMemoryCache
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, LWD_CACHE_TTL_MS) }
                    ?.let { cached ->
                        return@withLock FetchOutcome.Available(
                            readings = cached.readings,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readDiskCache(lwdCacheFile())
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs, LWD_CACHE_TTL_MS) }
                if (diskFresh != null) {
                    lwdMemoryCache = diskFresh
                    return@withLock FetchOutcome.Available(
                        readings = diskFresh.readings,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = lwdMemoryCache ?: readDiskCache(lwdCacheFile())
            val result = when (val http = executeGetText(lwdGeoJsonUrl, MAX_LWD_PAYLOAD_CHARS)) {
                is HttpTextResult.Ok -> LwdSnowStationParser.parseStationsGeoJson(http.body, lockedNowMs)
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            result.fold(
                onSuccess = { readings ->
                    val entry = CachedReadingsEntry(
                        fetchedAtEpochMs = lockedNowMs,
                        readings = readings
                    )
                    lwdMemoryCache = entry
                    writeDiskCache(lwdCacheFile(), entry)
                    FetchOutcome.Available(
                        readings = readings,
                        fetchedAtEpochMs = lockedNowMs,
                        isStale = false
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readings.isNotEmpty()) {
                        FetchOutcome.Available(
                            readings = staleFallback.readings,
                            fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                            isStale = true
                        )
                    } else {
                        FetchOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private fun mergeReadings(
        geoReadings: List<AustriaStationReading>,
        lwdReadings: List<AustriaStationReading>,
        latitude: Double?,
        longitude: Double?
    ): List<AustriaStationReading> {
        val merged = ArrayList<AustriaStationReading>(geoReadings.size + lwdReadings.size)
        val seenIds = HashSet<String>()

        for (geo in geoReadings) {
            if (seenIds.add(geo.stationId)) {
                merged.add(geo)
            }
        }

        for (lwd in lwdReadings) {
            if (lwd.stationId in seenIds) continue
            val lwdNormName = normalizeStationName(lwd.stationName)
            val colocatedIdx = merged.indexOfFirst { existing ->
                existing.source == AustriaWeatherSource.GEOSPHERE_TAWES &&
                    normalizeStationName(existing.stationName) == lwdNormName &&
                    GeoMath.haversineDistanceMeters(
                        existing.latitude,
                        existing.longitude,
                        lwd.latitude,
                        lwd.longitude
                    ) <= COLOCATED_DEDUP_RADIUS_METERS
            }
            if (colocatedIdx >= 0) {
                val existing = merged[colocatedIdx]
                merged[colocatedIdx] = existing.copy(
                    observedAtEpochMs = maxOf(existing.observedAtEpochMs, lwd.observedAtEpochMs),
                    temperatureC = existing.temperatureC ?: lwd.temperatureC,
                    windSpeedMps = existing.windSpeedMps ?: lwd.windSpeedMps,
                    windGustMps = existing.windGustMps ?: lwd.windGustMps,
                    windDirectionDeg = existing.windDirectionDeg ?: lwd.windDirectionDeg,
                    pressureHpa = existing.pressureHpa ?: lwd.pressureHpa,
                    humidityPct = existing.humidityPct ?: lwd.humidityPct,
                    snowDepthMeters = existing.snowDepthMeters ?: lwd.snowDepthMeters,
                    newSnow24hMeters = existing.newSnow24hMeters ?: lwd.newSnow24hMeters
                )
            } else {
                seenIds.add(lwd.stationId)
                merged.add(lwd)
            }
        }

        val hasCoords = hasValidCoordinates(latitude, longitude)
        return merged
            .sortedWith(
                compareBy<AustriaStationReading>(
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
            .take(MAX_MERGED_READINGS)
    }

    private fun buildGeoSphereUrl(sortedIds: List<String>): String {
        val sep = if (geoSphereBaseUrl.contains('?')) "&" else "?"
        return "${geoSphereBaseUrl}${sep}parameters=${GeoSphereTawesParser.REQUESTED_PARAMETERS}" +
            "&station_ids=${sortedIds.joinToString(",")}"
    }

    private fun executeGetText(url: String, maxChars: Int): HttpTextResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json, */*")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    HttpTextResult.Error(
                        IllegalStateException("Austria weather HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Austria weather HTTP response for $url")
                        )
                        body.length > maxChars -> HttpTextResult.Error(
                            IllegalStateException("Austria weather payload exceeds size limit for $url")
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

    private fun geoSphereCacheFile(cacheKey: String): File =
        File(cacheDir, "geosphere_$cacheKey.json")

    private fun lwdCacheFile(): File =
        File(cacheDir, LWD_CACHE_FILE_NAME)

    private fun readDiskCache(file: File): CachedReadingsEntry? {
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedReadingsEntry.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(file: File, entry: CachedReadingsEntry) {
        runCatching {
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedReadingsEntry.serializer(), entry)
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
        const val GEOSPHERE_TAWES_BASE_URL =
            "https://dataset.api.hub.geosphere.at/v1/station/current/tawes-v1-10min"
        const val LWD_TIROL_GEOJSON_URL =
            "https://static.avalanche.report/weather_stations/stations.geojson"

        const val GEOSPHERE_CACHE_TTL_MS = 5L * 60L * 1_000L
        const val LWD_CACHE_TTL_MS = 10L * 60L * 1_000L
        const val MAX_MERGED_READINGS = 4
        const val MAX_LWD_STATIONS = 2
        const val LWD_PROXIMITY_RADIUS_METERS = 25_000.0

        private const val COLOCATED_DEDUP_RADIUS_METERS = 1_500.0
        private const val CACHE_DIR_NAME = "austria_live_cache"
        private const val LWD_CACHE_FILE_NAME = "lwd_tirol_stations.json"
        private const val MAX_GEOSPHERE_PAYLOAD_CHARS = 2 * 1024 * 1024
        private const val MAX_LWD_PAYLOAD_CHARS = 4 * 1024 * 1024
        private val NON_SAFE_FILE_CHARS = Regex("""[^A-Za-z0-9_]""")

        internal fun buildBatchCacheKey(sortedIds: List<String>): String =
            NON_SAFE_FILE_CHARS.replace(sortedIds.joinToString("_"), "_")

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
