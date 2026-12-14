package app.pistelab.android.data.remote.slovakia

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.slovakia.ShmuAlertDistrictMapper
import app.pistelab.android.domain.slovakia.ShmuAlertsParser
import app.pistelab.android.domain.slovakia.ShmuAlertsSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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
 * Fetches and caches official SHMÚ district weather warnings for Slovakia via the Meteoalarm
 * Atom+CAP feed (`https://feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-slovakia`).
 *
 * Uses a 15-minute memory + disk cache (`cacheDir/slovakia_live_cache/shmu_alerts.json`) with
 * graceful stale-cache fallback when offline.
 */
@Singleton
class ShmuAlertsRepository @VisibleForTesting internal constructor(
    private val cacheFileProvider: () -> File,
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val feedUrl: String = METEOALARM_SLOVAKIA_ATOM_URL
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        baseOkHttpClient: OkHttpClient,
        json: Json,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        cacheFileProvider = {
            val dir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
            File(dir, CACHE_FILE_NAME)
        },
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher
    )

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val fetchMutex = Mutex()

    @Volatile
    private var memorySnapshot: ShmuAlertsSnapshot? = null

    private val cacheFile: File by lazy(cacheFileProvider)

    /**
     * Loads active SHMÚ district weather warnings scoped to [presetId] or nearby Slovak mountain
     * coordinates. Returns an empty snapshot without hitting the network when the location is
     * outside Slovakia.
     */
    suspend fun getAlertsForResort(
        presetId: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        forceRefresh: Boolean = false
    ): Result<ShmuAlertsSnapshot> = withContext(ioDispatcher) {
        val targetEmmaIds = ShmuAlertDistrictMapper.resolveEmmaIds(
            presetId = presetId,
            latitude = latitude,
            longitude = longitude
        )
        if (targetEmmaIds.isEmpty()) {
            return@withContext Result.success(
                ShmuAlertsSnapshot(
                    fetchedAtEpochMs = clock(),
                    alerts = emptyList(),
                    isStale = false
                )
            )
        }

        getAllSlovakiaAlerts(forceRefresh = forceRefresh).map { snapshot ->
            snapshot.copy(alerts = snapshot.alerts.filter { it.emmaId in targetEmmaIds })
        }
    }

    /**
     * Loads all active SHMÚ district weather warnings across Slovakia with 15-minute memory + disk
     * caching and graceful stale-cache fallback on network failures.
     */
    suspend fun getAllSlovakiaAlerts(
        forceRefresh: Boolean = false
    ): Result<ShmuAlertsSnapshot> = withContext(ioDispatcher) {
        val nowMs = clock()
        if (!forceRefresh) {
            memorySnapshot
                ?.takeIf { nowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                ?.let { return@withContext Result.success(it.pruneExpired(nowMs, isStale = false)) }
        }

        fetchMutex.withLock {
            val lockedNowMs = clock()
            if (!forceRefresh) {
                memorySnapshot
                    ?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                    ?.let { return@withLock Result.success(it.pruneExpired(lockedNowMs, isStale = false)) }

                val diskFresh = readDiskCache()?.takeIf {
                    lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS
                }
                if (diskFresh != null) {
                    memorySnapshot = diskFresh
                    return@withLock Result.success(diskFresh.pruneExpired(lockedNowMs, isStale = false))
                }
            }

            val staleFallback = memorySnapshot ?: readDiskCache()
            val fetched = fetchLatestFromMeteoalarm(lockedNowMs)
            fetched.fold(
                onSuccess = { snapshot ->
                    memorySnapshot = snapshot
                    writeDiskCache(snapshot)
                    Result.success(snapshot)
                },
                onFailure = { err ->
                    if (staleFallback != null) {
                        Result.success(staleFallback.pruneExpired(lockedNowMs, isStale = true))
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private fun fetchLatestFromMeteoalarm(nowMs: Long): Result<ShmuAlertsSnapshot> {
        return try {
            val request = Request.Builder()
                .url(feedUrl)
                .header("Accept", "application/atom+xml, application/xml, text/xml, */*")
                .get()
                .build()
            val rawXml = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(
                        IllegalStateException("Meteoalarm Atom feed returned HTTP ${response.code}")
                    )
                }
                response.body?.string()
                    ?: return Result.failure(IllegalStateException("Empty Meteoalarm Atom feed body"))
            }
            if (rawXml.length > MAX_PAYLOAD_CHARS) {
                return Result.failure(IllegalStateException("Meteoalarm Atom payload exceeds size guard"))
            }
            ShmuAlertsParser.parseAtomXml(rawXml = rawXml, nowEpochMs = nowMs)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun ShmuAlertsSnapshot.pruneExpired(nowMs: Long, isStale: Boolean): ShmuAlertsSnapshot {
        val active = alerts.filter { it.expiresEpochMs == null || it.expiresEpochMs >= nowMs }
        return copy(alerts = active, isStale = isStale)
    }

    private fun readDiskCache(): ShmuAlertsSnapshot? {
        if (!cacheFile.isFile || cacheFile.length() == 0L) return null
        return runCatching {
            json.decodeFromString(ShmuAlertsSnapshot.serializer(), cacheFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(snapshot: ShmuAlertsSnapshot) {
        runCatching {
            cacheFile.parentFile?.mkdirs()
            val payload = json.encodeToString(ShmuAlertsSnapshot.serializer(), snapshot)
            val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val METEOALARM_SLOVAKIA_ATOM_URL =
            "https://feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-slovakia"
        const val CACHE_TTL_MS = 15L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "slovakia_live_cache"
        private const val CACHE_FILE_NAME = "shmu_alerts.json"
        private const val MAX_PAYLOAD_CHARS = 3 * 1024 * 1024
    }
}
