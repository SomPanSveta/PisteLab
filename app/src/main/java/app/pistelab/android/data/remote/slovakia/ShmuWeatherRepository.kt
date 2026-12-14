package app.pistelab.android.data.remote.slovakia

import android.content.Context
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.slovakia.ShmuStationReading
import app.pistelab.android.domain.slovakia.ShmuStationsSnapshot
import app.pistelab.android.domain.slovakia.ShmuWeatherParser
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.slovakia.SlovakSkiResortPreset
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches and caches real-time measured mountain weather station data from official SHMÚ Open Data
 * (`https://opendata.shmu.sk/meteorology/climate/now/data/`).
 *
 * Uses a 5-minute memory + disk cache (`cacheDir/slovakia_live_cache/shmu_stations.json`) with
 * graceful stale-cache fallback when offline.
 */
@Singleton
class ShmuWeatherRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val fetchMutex = Mutex()

    @Volatile
    private var memorySnapshot: ShmuStationsSnapshot? = null

    private val cacheFile: File by lazy {
        val dir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
        File(dir, CACHE_FILE_NAME)
    }

    /**
     * Loads real-time SHMÚ mountain station readings scoped to [preset] or nearby Slovak coordinates.
     */
    suspend fun getStationsForResort(
        preset: SlovakSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        forceRefresh: Boolean = false
    ): Result<ShmuStationsSnapshot> = withContext(ioDispatcher) {
        val targetSpecs = SlovakResortCatalog.resolveShmuStations(
            preset = preset,
            latitude = latitude,
            longitude = longitude
        )
        if (targetSpecs.isEmpty()) {
            return@withContext Result.success(
                ShmuStationsSnapshot(
                    fetchedAtEpochMs = System.currentTimeMillis(),
                    readings = emptyList()
                )
            )
        }

        val allResult = getAllMountainStations(forceRefresh = forceRefresh)
        allResult.map { full ->
            val byId = full.readings.associateBy { it.stationId }
            val ordered = targetSpecs.mapNotNull { byId[it.stationId] }
            full.copy(readings = ordered)
        }
    }

    suspend fun getAllMountainStations(
        forceRefresh: Boolean = false
    ): Result<ShmuStationsSnapshot> = withContext(ioDispatcher) {
        val nowMs = System.currentTimeMillis()
        if (!forceRefresh) {
            memorySnapshot?.takeIf { nowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.readings.isNotEmpty() }
                ?.let { return@withContext Result.success(it.copy(isStale = false)) }
        }

        fetchMutex.withLock {
            val lockedNowMs = System.currentTimeMillis()
            if (!forceRefresh) {
                memorySnapshot?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.readings.isNotEmpty() }
                    ?.let { return@withLock Result.success(it.copy(isStale = false)) }

                val diskFresh = readDiskCache()?.takeIf {
                    lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.readings.isNotEmpty()
                }
                if (diskFresh != null) {
                    memorySnapshot = diskFresh
                    return@withLock Result.success(diskFresh.copy(isStale = false))
                }
            }

            val staleFallback = memorySnapshot ?: readDiskCache()

            val fetched = fetchLatestFromShmu(lockedNowMs)
            fetched.fold(
                onSuccess = { snapshot ->
                    memorySnapshot = snapshot
                    writeDiskCache(snapshot)
                    Result.success(snapshot)
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.readings.isNotEmpty()) {
                        Result.success(staleFallback.copy(isStale = true))
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private fun fetchLatestFromShmu(nowMs: Long): Result<ShmuStationsSnapshot> {
        return try {
            val todayFolder = LocalDate.now(SHMU_ZONE).format(DATE_DIR_FORMATTER)
            var resolvedDayDir = todayFolder
            var latestHref = fetchDayIndexLatestJson(todayFolder)

            // Around midnight CET or delayed rollovers (including when today's folder exists
            // but has no JSON files yet), inspect the newest date directories in `/data/`.
            if (latestHref == null) {
                val rootIndexHtml = executeGetText(SHMU_DATA_INDEX_URL)
                val candidateDirs = rootIndexHtml
                    ?.let(ShmuWeatherParser::extractDateDirectoriesDescending)
                    .orEmpty()
                    .filter { it != todayFolder }
                    .take(2)
                for (candidateDir in candidateDirs) {
                    val found = fetchDayIndexLatestJson(candidateDir)
                    if (!found.isNullOrBlank()) {
                        resolvedDayDir = candidateDir
                        latestHref = found
                        break
                    }
                }
            }

            if (latestHref.isNullOrBlank()) {
                return Result.failure(IllegalStateException("Unable to locate latest SHMÚ aws1min JSON file"))
            }

            val jsonUrl = if (latestHref.startsWith("http://") || latestHref.startsWith("https://")) {
                latestHref
            } else {
                "$SHMU_DATA_INDEX_URL$resolvedDayDir/${latestHref.trimStart('/')}"
            }

            val rawJson = executeGetText(jsonUrl)
                ?: return Result.failure(IllegalStateException("Failed to download SHMÚ station payload"))
            if (rawJson.length > MAX_PAYLOAD_CHARS) {
                return Result.failure(IllegalStateException("SHMÚ payload exceeds size guard"))
            }

            val parsed = ShmuWeatherParser.parseStationsPayload(
                rawJson = rawJson,
                targetStations = SlovakResortCatalog.ALL_SHMU_STATIONS,
                fetchedAtEpochMs = nowMs
            )
            parsed.map { readings: List<ShmuStationReading> ->
                ShmuStationsSnapshot(
                    fetchedAtEpochMs = nowMs,
                    sourceFileName = latestHref.replace("%20", " "),
                    readings = readings,
                    isStale = false
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun fetchDayIndexLatestJson(dayDir: String): String? {
        val html = executeGetText("$SHMU_DATA_INDEX_URL$dayDir/") ?: return null
        return ShmuWeatherParser.extractLatestJsonHref(html)
    }

    private fun executeGetText(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/html, */*")
            .get()
            .build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()?.takeIf { it.isNotBlank() }
        }
    }

    private fun readDiskCache(): ShmuStationsSnapshot? {
        if (!cacheFile.isFile || cacheFile.length() == 0L) return null
        return runCatching {
            json.decodeFromString(ShmuStationsSnapshot.serializer(), cacheFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(snapshot: ShmuStationsSnapshot) {
        runCatching {
            val payload = json.encodeToString(ShmuStationsSnapshot.serializer(), snapshot)
            val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val SHMU_DATA_INDEX_URL = "https://opendata.shmu.sk/meteorology/climate/now/data/"
        const val CACHE_TTL_MS = 5L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "slovakia_live_cache"
        private const val CACHE_FILE_NAME = "shmu_stations.json"
        private const val MAX_PAYLOAD_CHARS = 3 * 1024 * 1024
        private val SHMU_ZONE: ZoneId = ZoneId.of("Europe/Bratislava")
        private val DATE_DIR_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
    }
}
