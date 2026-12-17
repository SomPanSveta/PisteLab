package app.pistelab.android.data.remote.croatia

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.croatia.CroatiaStationsSnapshot
import app.pistelab.android.domain.croatia.CroatianStationsAndWebcams
import app.pistelab.android.domain.croatia.CroatianWeatherStation
import app.pistelab.android.domain.croatia.DhmzStationReading
import app.pistelab.android.domain.croatia.DhmzWeatherXmlParser
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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
 * Fetches and caches real-time mountain, highland, and ski-area weather & snow observations from
 * official DHMZ (Državni hidrometeorološki zavod — `vrijeme.hr`) public XML feeds:
 * - Hourly weather observations: `https://vrijeme.hr/hrvatska_n.xml`
 * - Daily snow depth observations: `https://vrijeme.hr/snijeg_n.xml`
 *
 * Fetches both feeds in parallel, merges hourly weather readings with snow depth readings by
 * normalized station name (`GradIme` / `ime`), and maintains a 10-minute memory + disk cache
 * (`cacheDir/croatia_live_cache/`) with graceful stale-cache fallback on network outage.
 */
@Singleton
class CroatiaWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val hourlyXmlUrl: String,
    private val snowXmlUrl: String,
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
        hourlyXmlUrl = DHMZ_HOURLY_XML_URL,
        snowXmlUrl = DHMZ_SNOW_XML_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        hourlyXmlUrl: String,
        snowXmlUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        hourlyXmlUrl = hourlyXmlUrl,
        snowXmlUrl = snowXmlUrl,
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedDhmzSnapshot(
        val fetchedAtEpochMs: Long,
        val readings: List<DhmzStationReading>
    )

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val fetchMutex = Mutex()

    @Volatile
    private var memoryCache: CachedDhmzSnapshot? = null

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Resolves up to [maxCount] nearest verified DHMZ stations (using [preferredDhmzNames] first,
     * then GPS proximity) and returns merged hourly + snow SI readings.
     */
    suspend fun getStationsForLocation(
        latitude: Double? = null,
        longitude: Double? = null,
        preferredDhmzNames: List<String> = emptyList(),
        maxCount: Int = 4,
        forceRefresh: Boolean = false
    ): Result<CroatiaStationsSnapshot> = withContext(ioDispatcher) {
        val targetSpecs = CroatianStationsAndWebcams.resolveStations(
            preferredDhmzNames = preferredDhmzNames,
            latitude = latitude,
            longitude = longitude,
            limit = maxCount
        )
        if (targetSpecs.isEmpty()) {
            return@withContext Result.success(
                CroatiaStationsSnapshot(
                    stations = emptyList(),
                    fetchedAtEpochMs = nowProvider(),
                    isStale = false
                )
            )
        }
        getStations(stations = targetSpecs, forceRefresh = forceRefresh)
    }

    /**
     * Loads merged DHMZ readings for the requested [stations] in input order.
     */
    suspend fun getStations(
        stations: List<CroatianWeatherStation>,
        forceRefresh: Boolean = false
    ): Result<CroatiaStationsSnapshot> = withContext(ioDispatcher) {
        val distinctSpecs = stations.distinctBy { it.id }
        if (distinctSpecs.isEmpty()) {
            return@withContext Result.success(
                CroatiaStationsSnapshot(
                    stations = emptyList(),
                    fetchedAtEpochMs = nowProvider(),
                    isStale = false
                )
            )
        }

        val allResult = getAllMergedStations(forceRefresh = forceRefresh)
        allResult.map { snapshot ->
            val byId = snapshot.stations.associateBy { it.station.id }
            val filtered = distinctSpecs.mapNotNull { spec -> byId[spec.id] }
            snapshot.copy(stations = filtered)
        }
    }

    /**
     * Returns all merged DHMZ mountain and highland station readings (curated 15 stations).
     */
    suspend fun getAllMergedStations(
        forceRefresh: Boolean = false
    ): Result<CroatiaStationsSnapshot> = withContext(ioDispatcher) {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            memoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.readings.isNotEmpty() }
                ?.let { cached ->
                    return@withContext Result.success(
                        CroatiaStationsSnapshot(
                            stations = cached.readings,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    )
                }
        }

        fetchMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memoryCache
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.readings.isNotEmpty() }
                    ?.let { cached ->
                        return@withLock Result.success(
                            CroatiaStationsSnapshot(
                                stations = cached.readings,
                                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                                isStale = false
                            )
                        )
                    }

                val diskFresh = readDiskCache()
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.readings.isNotEmpty() }
                if (diskFresh != null) {
                    memoryCache = diskFresh
                    return@withLock Result.success(
                        CroatiaStationsSnapshot(
                            stations = diskFresh.readings,
                            fetchedAtEpochMs = diskFresh.fetchedAtEpochMs,
                            isStale = false
                        )
                    )
                }
            }

            val staleFallback = memoryCache ?: readDiskCache()
            val fetched = fetchAndMergeFromNetwork(lockedNowMs)
            fetched.fold(
                onSuccess = { readings ->
                    val entry = CachedDhmzSnapshot(
                        fetchedAtEpochMs = lockedNowMs,
                        readings = readings
                    )
                    memoryCache = entry
                    writeDiskCache(entry)
                    Result.success(
                        CroatiaStationsSnapshot(
                            stations = readings,
                            fetchedAtEpochMs = lockedNowMs,
                            isStale = false
                        )
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readings.isNotEmpty()) {
                        Result.success(
                            CroatiaStationsSnapshot(
                                stations = staleFallback.readings,
                                fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                                isStale = true
                            )
                        )
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private suspend fun fetchAndMergeFromNetwork(nowMs: Long): Result<List<DhmzStationReading>> = coroutineScope {
        val hourlyDeferred = async { executeGetText(hourlyXmlUrl) }
        val snowDeferred = async { executeGetText(snowXmlUrl) }

        val hourlyHttp = hourlyDeferred.await()
        val snowHttp = snowDeferred.await()

        val hourlyParsed = when (hourlyHttp) {
            is HttpTextResult.Ok -> DhmzWeatherXmlParser.parseHourlyWeatherXml(
                rawXml = hourlyHttp.body,
                nowEpochMs = nowMs,
                knownStationsOnly = true
            )
            is HttpTextResult.Error -> Result.failure(hourlyHttp.error)
        }

        // Snow feed is optional (may be empty or temporarily unavailable in off-season).
        val snowList = when (snowHttp) {
            is HttpTextResult.Ok -> DhmzWeatherXmlParser.parseSnowDepthXml(snowHttp.body)
                .getOrDefault(emptyList())
            is HttpTextResult.Error -> emptyList()
        }

        val hourlyList = hourlyParsed.getOrNull()
        if (hourlyList.isNullOrEmpty()) {
            val error = hourlyParsed.exceptionOrNull()
                ?: IllegalStateException("No DHMZ Croatia mountain station readings available")
            return@coroutineScope Result.failure(error)
        }

        val merged = DhmzWeatherXmlParser.mergeWeatherAndSnow(
            hourlyReadings = hourlyList,
            snowReadings = snowList,
            targetStations = CroatianStationsAndWebcams.ALL_STATIONS
        )

        if (merged.isEmpty()) {
            Result.failure(IllegalStateException("No curated DHMZ Croatia station readings matched"))
        } else {
            Result.success(merged)
        }
    }

    private fun executeGetText(url: String): HttpTextResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/xml, text/xml, */*")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    HttpTextResult.Error(IllegalStateException("DHMZ HTTP ${response.code} for $url"))
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty DHMZ XML response for $url")
                        )
                        body.length > MAX_XML_CHARS -> HttpTextResult.Error(
                            IllegalStateException("DHMZ XML payload exceeds size limit for $url")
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

    private fun isCacheFresh(fetchedAtEpochMs: Long, nowMs: Long): Boolean {
        val ageMs = nowMs - fetchedAtEpochMs
        return ageMs in 0..CACHE_TTL_MS
    }

    private fun cacheFile(): File = File(cacheDir, "dhmz_stations_merged.json")

    private fun readDiskCache(): CachedDhmzSnapshot? {
        val file = cacheFile()
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedDhmzSnapshot.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(entry: CachedDhmzSnapshot) {
        runCatching {
            val file = cacheFile()
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedDhmzSnapshot.serializer(), entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val DHMZ_HOURLY_XML_URL = "https://vrijeme.hr/hrvatska_n.xml"
        const val DHMZ_SNOW_XML_URL = "https://vrijeme.hr/snijeg_n.xml"
        const val CACHE_TTL_MS = 10L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "croatia_live_cache"
        private const val MAX_XML_CHARS = 3 * 1024 * 1024
    }
}
