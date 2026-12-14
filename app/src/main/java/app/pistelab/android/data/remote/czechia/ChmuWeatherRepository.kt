package app.pistelab.android.data.remote.czechia

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.czechia.ChmuStationReading
import app.pistelab.android.domain.czechia.ChmuStationSpec
import app.pistelab.android.domain.czechia.ChmuStationsSnapshot
import app.pistelab.android.domain.czechia.ChmuWeatherParser
import app.pistelab.android.domain.czechia.CzechStationsAndWebcams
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
 * Fetches and caches real-time 10-minute measured mountain weather station data from official
 * ČHMÚ Open Data (`https://opendata.chmi.cz/meteorology/climate/now/data/10m-{WSI}-{YYYYMMDD}.json`).
 *
 * Uses per-station 5-minute memory + disk caching (`cacheDir/czechia_live_cache/chmu_<wsi>.json`),
 * parallel station fetching, automatic UTC yesterday rollover fallback on HTTP 404 or empty
 * readings, and graceful stale-cache fallback on network outage without poisoning the cache.
 */
@Singleton
class ChmuWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val baseUrl: String,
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
        baseUrl = CHMU_10M_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        baseUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        baseUrl = normalizeBaseUrl(baseUrl),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedStationEntry(
        val fetchedAtEpochMs: Long,
        val reading: ChmuStationReading
    )

    private sealed interface StationFetchOutcome {
        data class Available(
            val reading: ChmuStationReading,
            val fetchedAtEpochMs: Long,
            val isStale: Boolean
        ) : StationFetchOutcome

        data class Failed(val error: Throwable) : StationFetchOutcome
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

    private val memoryCache = ConcurrentHashMap<String, CachedStationEntry>()
    private val stationMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Resolves and fetches real-time ČHMÚ stations for the given preferred WSI list or Czech GPS
     * coordinates (up to [maxCount] stations).
     */
    suspend fun getStationsForLocation(
        preferredWsis: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3,
        forceRefresh: Boolean = false
    ): Result<ChmuStationsSnapshot> = withContext(ioDispatcher) {
        val targetSpecs = CzechStationsAndWebcams.resolveChmuStations(
            preferredWsis = preferredWsis,
            latitude = latitude,
            longitude = longitude,
            maxCount = maxCount
        )
        if (targetSpecs.isEmpty()) {
            return@withContext Result.success(
                ChmuStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )
        }
        getStations(stations = targetSpecs, forceRefresh = forceRefresh)
    }

    /**
     * Fetches the requested ČHMÚ [stations] in parallel while preserving input order. Partial
     * station failures still return all successfully loaded (or stale-cached) stations.
     */
    suspend fun getStations(
        stations: List<ChmuStationSpec>,
        forceRefresh: Boolean = false
    ): Result<ChmuStationsSnapshot> = withContext(ioDispatcher) {
        val distinctSpecs = stations.distinctBy { it.stationWsi }
        if (distinctSpecs.isEmpty()) {
            return@withContext Result.success(
                ChmuStationsSnapshot(
                    fetchedAtEpochMs = nowProvider(),
                    readings = emptyList(),
                    isStale = false
                )
            )
        }

        val outcomes = coroutineScope {
            distinctSpecs.map { spec ->
                async { fetchOrLoadStation(spec, forceRefresh) }
            }.awaitAll()
        }

        val available = outcomes.filterIsInstance<StationFetchOutcome.Available>()
        if (available.isEmpty()) {
            val firstError = outcomes
                .filterIsInstance<StationFetchOutcome.Failed>()
                .firstOrNull()
                ?.error
                ?: IllegalStateException("Unable to load requested ČHMÚ stations")
            return@withContext Result.failure(firstError)
        }

        val maxFetchedAt = available.maxOf { it.fetchedAtEpochMs }
        val anyStale = available.any { it.isStale }
        Result.success(
            ChmuStationsSnapshot(
                fetchedAtEpochMs = maxFetchedAt,
                readings = available.map { it.reading },
                isStale = anyStale
            )
        )
    }

    private suspend fun fetchOrLoadStation(
        spec: ChmuStationSpec,
        forceRefresh: Boolean
    ): StationFetchOutcome {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            memoryCache[spec.stationWsi]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) }
                ?.let { cached ->
                    return StationFetchOutcome.Available(
                        reading = cached.reading,
                        fetchedAtEpochMs = cached.fetchedAtEpochMs,
                        isStale = false
                    )
                }
        }

        val mutex = stationMutexes.computeIfAbsent(spec.stationWsi) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memoryCache[spec.stationWsi]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) }
                    ?.let { cached ->
                        return@withLock StationFetchOutcome.Available(
                            reading = cached.reading,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    }

                val diskFresh = readDiskCache(spec.stationWsi)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) }
                if (diskFresh != null) {
                    memoryCache[spec.stationWsi] = diskFresh
                    return@withLock StationFetchOutcome.Available(
                        reading = diskFresh.reading,
                        fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                        isStale = false
                    )
                }
            }

            val staleFallback = memoryCache[spec.stationWsi] ?: readDiskCache(spec.stationWsi)
            val fetchResult = fetchStationFromChmu(spec, lockedNowMs)
            fetchResult.fold(
                onSuccess = { reading ->
                    val entry = CachedStationEntry(
                        fetchedAtEpochMs = lockedNowMs,
                        reading = reading
                    )
                    memoryCache[spec.stationWsi] = entry
                    writeDiskCache(spec.stationWsi, entry)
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

    private fun fetchStationFromChmu(
        spec: ChmuStationSpec,
        nowMs: Long
    ): Result<ChmuStationReading> {
        val candidateDates = ChmuWeatherParser.utcDateStringsForFallback(nowMs)
        var lastError: Throwable? = null

        for (dateStr in candidateDates) {
            val url = "${baseUrl}10m-${spec.stationWsi}-$dateStr.json"
            when (val http = executeGetText(url)) {
                is HttpTextResult.Ok -> {
                    if (http.body.length > MAX_PAYLOAD_CHARS) {
                        lastError = IllegalStateException("ČHMÚ payload exceeds size limit for ${spec.stationWsi}")
                        continue
                    }
                    val parsed = ChmuWeatherParser.parseStation10mPayload(http.body, spec)
                    if (parsed.isSuccess) {
                        return parsed
                    }
                    // Empty / no valid readings yet for today UTC -> fall back to yesterday UTC
                    lastError = parsed.exceptionOrNull()
                }
                HttpTextResult.NotFound -> {
                    // HTTP 404 during 00:00Z-00:25Z rollover -> try yesterday UTC
                    lastError = IllegalStateException("ČHMÚ 10m file not found (HTTP 404) for ${spec.stationWsi} on $dateStr")
                }
                is HttpTextResult.Error -> {
                    return Result.failure(http.error)
                }
            }
        }

        return Result.failure(
            lastError ?: IllegalStateException("Unable to fetch ČHMÚ reading for ${spec.stationWsi}")
        )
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
                        IllegalStateException("ČHMÚ HTTP ${response.code} for $url")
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

    private fun cacheFileFor(stationWsi: String): File =
        File(cacheDir, "chmu_${sanitizeWsi(stationWsi)}.json")

    private fun readDiskCache(stationWsi: String): CachedStationEntry? {
        val file = cacheFileFor(stationWsi)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedStationEntry.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(stationWsi: String, entry: CachedStationEntry) {
        runCatching {
            val file = cacheFileFor(stationWsi)
            val payload = json.encodeToString(CachedStationEntry.serializer(), entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val CHMU_10M_BASE_URL = "https://opendata.chmi.cz/meteorology/climate/now/data/"
        const val CACHE_TTL_MS = 5L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "czechia_live_cache"
        private const val MAX_PAYLOAD_CHARS = 2 * 1024 * 1024
        private val NON_SAFE_FILE_CHARS = Regex("""[^A-Za-z0-9]""")

        internal fun sanitizeWsi(stationWsi: String): String =
            NON_SAFE_FILE_CHARS.replace(stationWsi.trim(), "_")

        private fun normalizeBaseUrl(raw: String): String =
            if (raw.endsWith("/")) raw else "$raw/"
    }
}
