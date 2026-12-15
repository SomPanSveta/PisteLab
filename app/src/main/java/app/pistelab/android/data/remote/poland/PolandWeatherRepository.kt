package app.pistelab.android.data.remote.poland

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.poland.ImgwStationReading
import app.pistelab.android.domain.poland.ImgwStationSpec
import app.pistelab.android.domain.poland.ImgwWeatherParser
import app.pistelab.android.domain.poland.PolandStationsSnapshot
import app.pistelab.android.domain.poland.PolishStationsAndWebcams
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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
 * Fetches and caches real-time mountain & ski-region weather observations from official IMGW-PIB
 * Open Data endpoints:
 * - Bulk hourly synoptic feed (`https://danepubliczne.imgw.pl/api/data/synop`, ~14 KB)
 * - Parallel per-station 10-minute telemetric feed
 *   (`https://danepubliczne.imgw.pl/api/data/meteo/id/{kod}`, ~730 B each) for up to 3 nearest
 *   stations to the requested coordinate.
 *
 * Uses a 5-minute memory + disk cache (`cacheDir/poland_live_cache/`) with graceful stale-cache
 * fallback on network outage without poisoning the cache.
 */
@Singleton
class PolandWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val synopUrl: String,
    private val meteoBaseUrl: String,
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
        synopUrl = IMGW_SYNOP_URL,
        meteoBaseUrl = IMGW_METEO_ID_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        synopUrl: String,
        meteoBaseUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        synopUrl = synopUrl,
        meteoBaseUrl = normalizeBaseUrl(meteoBaseUrl),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedSynopEntry(
        val fetchedAtEpochMs: Long,
        val readings: List<ImgwStationReading>
    )

    @Serializable
    private data class CachedMeteoEntry(
        val fetchedAtEpochMs: Long,
        val reading: ImgwStationReading
    )

    private sealed interface SynopOutcome {
        data class Available(
            val readings: List<ImgwStationReading>,
            val fetchedAtEpochMs: Long,
            val isStale: Boolean
        ) : SynopOutcome

        data class Failed(val error: Throwable) : SynopOutcome
    }

    private sealed interface MeteoOutcome {
        data class Available(
            val reading: ImgwStationReading,
            val fetchedAtEpochMs: Long,
            val isStale: Boolean
        ) : MeteoOutcome

        data class Failed(val error: Throwable) : MeteoOutcome
    }

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data object NotFound : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val synopMutex = Mutex()

    @Volatile
    private var synopMemoryCache: CachedSynopEntry? = null

    private val meteoMemoryCache = ConcurrentHashMap<String, CachedMeteoEntry>()
    private val meteoMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Resolves up to [maxCount] nearest IMGW-PIB stations (using [preferredIds] first, then GPS
     * proximity) and fetches merged `/synop` + `/meteo/id/{kod}` readings.
     */
    suspend fun getStationsForLocation(
        latitude: Double? = null,
        longitude: Double? = null,
        preferredIds: List<String> = emptyList(),
        maxCount: Int = 3,
        forceRefresh: Boolean = false
    ): Result<PolandStationsSnapshot> = withContext(ioDispatcher) {
        val targetSpecs = PolishStationsAndWebcams.resolveStations(
            preferredIds = preferredIds,
            latitude = latitude,
            longitude = longitude,
            limit = maxCount
        )
        if (targetSpecs.isEmpty()) {
            return@withContext Result.success(
                PolandStationsSnapshot(
                    stations = emptyList(),
                    fetchedAtEpochMs = nowProvider(),
                    isStale = false
                )
            )
        }
        getStations(stations = targetSpecs, forceRefresh = forceRefresh)
    }

    /**
     * Fetches bulk `/synop` (when any target station has a `synopId`) and parallel per-station
     * `/meteo/id/{kod}` for [stations], returning merged SI readings in input order.
     */
    suspend fun getStations(
        stations: List<ImgwStationSpec>,
        forceRefresh: Boolean = false
    ): Result<PolandStationsSnapshot> = withContext(ioDispatcher) {
        val distinctSpecs = stations.distinctBy { it.id }
        if (distinctSpecs.isEmpty()) {
            return@withContext Result.success(
                PolandStationsSnapshot(
                    stations = emptyList(),
                    fetchedAtEpochMs = nowProvider(),
                    isStale = false
                )
            )
        }

        val needsSynop = distinctSpecs.any { !it.synopId.isNullOrBlank() }

        val (synopOutcome, meteoOutcomes) = coroutineScope {
            val synopDeferred = if (needsSynop) {
                async { fetchOrLoadSynop(forceRefresh) }
            } else {
                null
            }
            val meteoDeferreds = distinctSpecs.map { spec ->
                async { fetchOrLoadMeteoStation(spec, forceRefresh) }
            }
            synopDeferred?.await() to meteoDeferreds.awaitAll()
        }

        val synopAvailable = synopOutcome as? SynopOutcome.Available
        val meteoAvailable = meteoOutcomes.filterIsInstance<MeteoOutcome.Available>()

        val mergedReadings = ImgwWeatherParser.mergeStationReadings(
            synopReadings = synopAvailable?.readings.orEmpty(),
            meteoReadings = meteoAvailable.map { it.reading },
            targetStations = distinctSpecs
        )

        if (mergedReadings.isEmpty()) {
            val firstError = (synopOutcome as? SynopOutcome.Failed)?.error
                ?: meteoOutcomes.filterIsInstance<MeteoOutcome.Failed>().firstOrNull()?.error
                ?: IllegalStateException("Unable to load requested IMGW-PIB stations")
            return@withContext Result.failure(firstError)
        }

        val fetchedTimestamps = buildList {
            if (synopAvailable != null) add(synopAvailable.fetchedAtEpochMs)
            meteoAvailable.forEach { add(it.fetchedAtEpochMs) }
        }
        val maxFetchedAt = fetchedTimestamps.maxOrNull() ?: nowProvider()
        val anyStale = (synopAvailable?.isStale == true) || meteoAvailable.any { it.isStale }

        Result.success(
            PolandStationsSnapshot(
                stations = mergedReadings,
                fetchedAtEpochMs = maxFetchedAt,
                isStale = anyStale
            )
        )
    }

    private suspend fun fetchOrLoadSynop(forceRefresh: Boolean): SynopOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            synopMemoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) }
                ?.let { cached ->
                    return SynopOutcome.Available(
                        readings = cached.readings,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        return synopMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                synopMemoryCache
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) }
                    ?.let { cached ->
                        return@withLock SynopOutcome.Available(
                            readings = cached.readings,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readSynopDiskCache()
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) }
                if (diskFresh != null) {
                    synopMemoryCache = diskFresh
                    return@withLock SynopOutcome.Available(
                        readings = diskFresh.readings,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = synopMemoryCache ?: readSynopDiskCache()
            val fetchResult = when (val http = executeGetText(synopUrl)) {
                is HttpTextResult.Ok -> {
                    if (http.body.length > MAX_PAYLOAD_CHARS) {
                        Result.failure(IllegalStateException("IMGW synop payload exceeds size limit"))
                    } else {
                        ImgwWeatherParser.parseSynopPayload(http.body)
                    }
                }
                HttpTextResult.NotFound -> Result.failure(IllegalStateException("IMGW synop endpoint returned 404"))
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            fetchResult.fold(
                onSuccess = { readings ->
                    val entry = CachedSynopEntry(
                        fetchedAtEpochMs = lockedNowMs,
                        readings = readings
                    )
                    synopMemoryCache = entry
                    writeSynopDiskCache(entry)
                    SynopOutcome.Available(
                        readings = readings,
                        fetchedAtEpochMs = lockedNowMs,
                        isStale = false
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readings.isNotEmpty()) {
                        SynopOutcome.Available(
                            readings = staleFallback.readings,
                            fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                            isStale = true
                        )
                    } else {
                        SynopOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private suspend fun fetchOrLoadMeteoStation(
        spec: ImgwStationSpec,
        forceRefresh: Boolean
    ): MeteoOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            meteoMemoryCache[spec.meteoCode]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) }
                ?.let { cached ->
                    return MeteoOutcome.Available(
                        reading = cached.reading,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        val mutex = meteoMutexes.computeIfAbsent(spec.meteoCode) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                meteoMemoryCache[spec.meteoCode]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) }
                    ?.let { cached ->
                        return@withLock MeteoOutcome.Available(
                            reading = cached.reading,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readMeteoDiskCache(spec.meteoCode)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) }
                if (diskFresh != null) {
                    meteoMemoryCache[spec.meteoCode] = diskFresh
                    return@withLock MeteoOutcome.Available(
                        reading = diskFresh.reading,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = meteoMemoryCache[spec.meteoCode] ?: readMeteoDiskCache(spec.meteoCode)
            val url = "$meteoBaseUrl${spec.meteoCode}"
            val fetchResult = when (val http = executeGetText(url)) {
                is HttpTextResult.Ok -> {
                    if (http.body.length > MAX_PAYLOAD_CHARS) {
                        Result.failure(IllegalStateException("IMGW meteo payload exceeds size limit for ${spec.meteoCode}"))
                    } else {
                        ImgwWeatherParser.parseMeteoStationPayload(
                            rawJson = http.body,
                            station = spec,
                            nowEpochMs = lockedNowMs
                        )
                    }
                }
                HttpTextResult.NotFound -> Result.failure(
                    IllegalStateException("IMGW meteo station ${spec.meteoCode} not found (HTTP 404)")
                )
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            fetchResult.fold(
                onSuccess = { reading ->
                    val entry = CachedMeteoEntry(
                        fetchedAtEpochMs = lockedNowMs,
                        reading = reading
                    )
                    meteoMemoryCache[spec.meteoCode] = entry
                    writeMeteoDiskCache(spec.meteoCode, entry)
                    MeteoOutcome.Available(
                        reading = reading,
                        fetchedAtEpochMs = lockedNowMs,
                        isStale = false
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null) {
                        MeteoOutcome.Available(
                            reading = staleFallback.reading,
                            fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                            isStale = true
                        )
                    } else {
                        MeteoOutcome.Failed(err)
                    }
                }
            )
        }
    }

    private fun executeGetText(url: String): HttpTextResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json, */*")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> HttpTextResult.NotFound
                    !response.isSuccessful -> HttpTextResult.Error(
                        IllegalStateException("IMGW HTTP ${response.code} for $url")
                    )
                    else -> {
                        val body = response.body?.string()
                        if (body.isNullOrBlank()) {
                            HttpTextResult.NotFound
                        } else {
                            HttpTextResult.Ok(body)
                        }
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            HttpTextResult.Error(t)
        }
    }

    private fun isCacheFresh(fetchedAtEpochMs: Long, nowMs: Long): Boolean {
        val ageMs = nowMs - fetchedAtEpochMs
        return ageMs in 0..CACHE_TTL_MS
    }

    private fun synopCacheFile(): File = File(cacheDir, "imgw_synop_bulk.json")

    private fun meteoCacheFileFor(meteoCode: String): File =
        File(cacheDir, "imgw_meteo_${sanitizeKey(meteoCode)}.json")

    private fun readSynopDiskCache(): CachedSynopEntry? {
        val file = synopCacheFile()
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedSynopEntry.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeSynopDiskCache(entry: CachedSynopEntry) {
        writeAtomic(synopCacheFile(), json.encodeToString(CachedSynopEntry.serializer(), entry))
    }

    private fun readMeteoDiskCache(meteoCode: String): CachedMeteoEntry? {
        val file = meteoCacheFileFor(meteoCode)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedMeteoEntry.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeMeteoDiskCache(meteoCode: String, entry: CachedMeteoEntry) {
        writeAtomic(meteoCacheFileFor(meteoCode), json.encodeToString(CachedMeteoEntry.serializer(), entry))
    }

    private fun writeAtomic(file: File, payload: String) {
        runCatching {
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val IMGW_SYNOP_URL = "https://danepubliczne.imgw.pl/api/data/synop"
        const val IMGW_METEO_ID_BASE_URL = "https://danepubliczne.imgw.pl/api/data/meteo/id/"
        const val CACHE_TTL_MS = 5L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "poland_live_cache"
        private const val MAX_PAYLOAD_CHARS = 2 * 1024 * 1024
        private val NON_SAFE_FILE_CHARS = Regex("""[^A-Za-z0-9]""")

        internal fun sanitizeKey(raw: String): String =
            NON_SAFE_FILE_CHARS.replace(raw.trim(), "_")

        private fun normalizeBaseUrl(raw: String): String =
            if (raw.endsWith("/")) raw else "$raw/"
    }
}
