package app.pistelab.android.data.remote.slovenia

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.slovenia.ArsoStationReading
import app.pistelab.android.domain.slovenia.ArsoWeatherXmlParser
import app.pistelab.android.domain.slovenia.SloveniaStationsSnapshot
import app.pistelab.android.domain.slovenia.SlovenianStationsAndWebcams
import app.pistelab.android.domain.slovenia.SlovenianWeatherStation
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
 * Fetches and caches real-time mountain & ski-region weather observations from official ARSO
 * (Slovenian Environment Agency) public XML feeds:
 * - Primary 10-minute AMS feed:
 *   `https://meteo.arso.gov.si/uploads/probase/www/observ/surface/text/sl/observationAms_si_latest.xml`
 * - Hourly synoptic feed (adds `RATECE_` and `VOJSKO_`):
 *   `https://meteo.arso.gov.si/uploads/probase/www/observ/surface/text/en/observation_si_latest.xml`
 *
 * Merges both feeds by station ID (preferring AMS for 10-minute freshness, falling back to
 * Synoptic for `RATECE_` / `VOJSKO_` and missing fields). Uses a 10-minute memory + disk cache
 * (`cacheDir/slovenia_live_cache/`) with graceful stale-cache fallback on network outage.
 */
@Singleton
class SloveniaWeatherRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val amsXmlUrl: String,
    private val synopXmlUrl: String,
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
        amsXmlUrl = ARSO_AMS_XML_URL,
        synopXmlUrl = ARSO_SYNOP_XML_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        amsXmlUrl: String,
        synopXmlUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        amsXmlUrl = amsXmlUrl,
        synopXmlUrl = synopXmlUrl,
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedArsoSnapshot(
        val fetchedAtEpochMs: Long,
        val readings: List<ArsoStationReading>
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
    private var memoryCache: CachedArsoSnapshot? = null

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Resolves up to [maxCount] nearest verified ARSO stations (using [preferredIds] first, then
     * GPS proximity) and returns merged AMS + Synoptic SI readings.
     */
    suspend fun getStationsForLocation(
        latitude: Double? = null,
        longitude: Double? = null,
        preferredIds: List<String> = emptyList(),
        maxCount: Int = 3,
        forceRefresh: Boolean = false
    ): Result<SloveniaStationsSnapshot> = withContext(ioDispatcher) {
        val targetSpecs = SlovenianStationsAndWebcams.resolveStations(
            preferredIds = preferredIds,
            latitude = latitude,
            longitude = longitude,
            limit = maxCount
        )
        if (targetSpecs.isEmpty()) {
            return@withContext Result.success(
                SloveniaStationsSnapshot(
                    stations = emptyList(),
                    fetchedAtEpochMs = nowProvider(),
                    isStale = false
                )
            )
        }
        getStations(stations = targetSpecs, forceRefresh = forceRefresh)
    }

    /**
     * Loads merged ARSO readings for the requested [stations] in input order.
     */
    suspend fun getStations(
        stations: List<SlovenianWeatherStation>,
        forceRefresh: Boolean = false
    ): Result<SloveniaStationsSnapshot> = withContext(ioDispatcher) {
        val distinctSpecs = stations.distinctBy { it.id }
        if (distinctSpecs.isEmpty()) {
            return@withContext Result.success(
                SloveniaStationsSnapshot(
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
     * Returns all merged ARSO mountain station readings (curated 24 stations).
     */
    suspend fun getAllMergedStations(
        forceRefresh: Boolean = false
    ): Result<SloveniaStationsSnapshot> = withContext(ioDispatcher) {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            memoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.readings.isNotEmpty() }
                ?.let { cached ->
                    return@withContext Result.success(
                        SloveniaStationsSnapshot(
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
                            SloveniaStationsSnapshot(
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
                        SloveniaStationsSnapshot(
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
                    val entry = CachedArsoSnapshot(
                        fetchedAtEpochMs = lockedNowMs,
                        readings = readings
                    )
                    memoryCache = entry
                    writeDiskCache(entry)
                    Result.success(
                        SloveniaStationsSnapshot(
                            stations = readings,
                            fetchedAtEpochMs = lockedNowMs,
                            isStale = false
                        )
                    )
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readings.isNotEmpty()) {
                        Result.success(
                            SloveniaStationsSnapshot(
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

    private suspend fun fetchAndMergeFromNetwork(nowMs: Long): Result<List<ArsoStationReading>> = coroutineScope {
        val amsDeferred = async { executeGetText(amsXmlUrl) }
        val synopDeferred = async { executeGetText(synopXmlUrl) }

        val amsHttp = amsDeferred.await()
        val synopHttp = synopDeferred.await()

        val amsParsed = when (amsHttp) {
            is HttpTextResult.Ok -> ArsoWeatherXmlParser.parseXml(
                rawXml = amsHttp.body,
                nowEpochMs = nowMs,
                knownStationsOnly = true
            )
            is HttpTextResult.Error -> Result.failure(amsHttp.error)
        }

        val synopParsed = when (synopHttp) {
            is HttpTextResult.Ok -> ArsoWeatherXmlParser.parseXml(
                rawXml = synopHttp.body,
                nowEpochMs = nowMs,
                knownStationsOnly = true
            )
            is HttpTextResult.Error -> Result.failure(synopHttp.error)
        }

        val amsList = amsParsed.getOrDefault(emptyList())
        val synopList = synopParsed.getOrDefault(emptyList())
        val merged = ArsoWeatherXmlParser.mergeFeeds(
            amsReadings = amsList,
            synopReadings = synopList,
            targetStations = SlovenianStationsAndWebcams.ALL_STATIONS
        )

        if (merged.isEmpty()) {
            val firstError = amsParsed.exceptionOrNull()
                ?: synopParsed.exceptionOrNull()
                ?: IllegalStateException("No ARSO Slovenia mountain station readings available")
            Result.failure(firstError)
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
                    HttpTextResult.Error(IllegalStateException("ARSO HTTP ${response.code} for $url"))
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty ARSO XML response for $url")
                        )
                        body.length > MAX_XML_CHARS -> HttpTextResult.Error(
                            IllegalStateException("ARSO XML payload exceeds size limit for $url")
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

    private fun cacheFile(): File = File(cacheDir, "arso_stations_merged.json")

    private fun readDiskCache(): CachedArsoSnapshot? {
        val file = cacheFile()
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedArsoSnapshot.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(entry: CachedArsoSnapshot) {
        runCatching {
            val file = cacheFile()
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedArsoSnapshot.serializer(), entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val ARSO_AMS_XML_URL =
            "https://meteo.arso.gov.si/uploads/probase/www/observ/surface/text/sl/observationAms_si_latest.xml"
        const val ARSO_SYNOP_XML_URL =
            "https://meteo.arso.gov.si/uploads/probase/www/observ/surface/text/en/observation_si_latest.xml"
        const val CACHE_TTL_MS = 10L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "slovenia_live_cache"
        private const val MAX_XML_CHARS = 3 * 1024 * 1024
    }
}
