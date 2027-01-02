package app.pistelab.android.data.remote.norway

import android.content.Context
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.norway.VarsomAvalancheParser
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

data class NorwayRegionalBulletinResult(
    val bulletin: RegionalAvalancheBulletin,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean
)

/**
 * Fetches and caches official Norwegian NVE Varsom EAWS avalanche bulletins
 * (`https://api01.nve.no/hydrology/forecast/avalanche/v6.3.0/api/AvalancheWarningByCoordinates/Detail/{lat}/{lon}/2/{date}/{date}`).
 *
 * Uses a 1-hour memory + disk cache keyed by rounded coordinate grid cell (`%.1f_%.1f`) with
 * graceful stale-cache fallback on network outages.
 */
@Singleton
class NorwayAvalancheRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    @Serializable
    private data class CachedNorwayBulletin(
        val fetchedAtEpochMs: Long,
        val bulletin: RegionalAvalancheBulletin
    )

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val memoryCache = ConcurrentHashMap<String, CachedNorwayBulletin>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy {
        File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
    }

    suspend fun getBulletinForLocation(
        latitude: Double,
        longitude: Double,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<NorwayRegionalBulletinResult> = withContext(ioDispatcher) {
        if (!latitude.isFinite() || !longitude.isFinite()) {
            return@withContext Result.failure(IllegalArgumentException("Non-finite coordinates"))
        }

        val (langKey, langCode) = VarsomAvalancheParser.resolveVarsomLang(appLanguageTag)
        val cellKey = String.format(Locale.US, "%.1f_%.1f_%s", latitude, longitude, langCode)
        val nowMs = System.currentTimeMillis()
        if (!forceRefresh) {
            memoryCache[cellKey]
                ?.takeIf { nowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                ?.let { cached ->
                    return@withContext Result.success(
                        NorwayRegionalBulletinResult(
                            bulletin = cached.bulletin,
                            fetchedAtEpochMs = cached.fetchedAtEpochMs,
                            isStale = false
                        )
                    )
                }
        }

        val mutex = locks.computeIfAbsent(cellKey) { Mutex() }
        mutex.withLock {
            val lockedNowMs = System.currentTimeMillis()
            if (!forceRefresh) {
                memoryCache[cellKey]
                    ?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                    ?.let { cached ->
                        return@withLock Result.success(
                            NorwayRegionalBulletinResult(
                                bulletin = cached.bulletin,
                                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                                isStale = false
                            )
                        )
                    }
                readDiskCache(cellKey)
                    ?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                    ?.let { cached ->
                        memoryCache[cellKey] = cached
                        return@withLock Result.success(
                            NorwayRegionalBulletinResult(
                                bulletin = cached.bulletin,
                                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                                isStale = false
                            )
                        )
                    }
            }

            val staleFallback = memoryCache[cellKey] ?: readDiskCache(cellKey)
            val dateStr = Instant.ofEpochMilli(lockedNowMs)
                .atZone(OSLO_ZONE)
                .toLocalDate()
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            val latStr = String.format(Locale.US, "%.4f", latitude)
            val lonStr = String.format(Locale.US, "%.4f", longitude)
            val url = "$VARSOM_BASE_URL/$latStr/$lonStr/$langKey/$dateStr/$dateStr"

            val rawBody = fetchText(url)
            if (rawBody != null) {
                val parsed = VarsomAvalancheParser.parseDetailJson(rawBody, languageCode = langCode)
                if (parsed.isSuccess) {
                    val bulletin = parsed.getOrThrow()
                    val fresh = CachedNorwayBulletin(
                        fetchedAtEpochMs = lockedNowMs,
                        bulletin = bulletin
                    )
                    memoryCache[cellKey] = fresh
                    writeDiskCache(cellKey, fresh)
                    return@withLock Result.success(
                        NorwayRegionalBulletinResult(
                            bulletin = bulletin,
                            fetchedAtEpochMs = lockedNowMs,
                            isStale = false
                        )
                    )
                }
            }

            if (staleFallback != null) {
                return@withLock Result.success(
                    NorwayRegionalBulletinResult(
                        bulletin = staleFallback.bulletin,
                        fetchedAtEpochMs = staleFallback.fetchedAtEpochMs,
                        isStale = true
                    )
                )
            }

            Result.failure(IllegalStateException("Varsom Norway avalanche bulletin unavailable for $cellKey"))
        }
    }

    private fun fetchText(url: String): String? = try {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "PisteLab-Android/1.0")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()?.takeIf { it.isNotBlank() }
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private fun cacheFile(cellKey: String): File = File(cacheDir, "varsom_$cellKey.json")

    private fun readDiskCache(cellKey: String): CachedNorwayBulletin? = runCatching {
        val file = cacheFile(cellKey)
        if (!file.isFile) return null
        json.decodeFromString(CachedNorwayBulletin.serializer(), file.readText())
    }.getOrNull()

    private fun writeDiskCache(cellKey: String, entry: CachedNorwayBulletin) {
        runCatching {
            val file = cacheFile(cellKey)
            val tmp = File(cacheDir, "varsom_$cellKey.json.tmp")
            tmp.writeText(json.encodeToString(CachedNorwayBulletin.serializer(), entry))
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val VARSOM_BASE_URL =
            "https://api01.nve.no/hydrology/forecast/avalanche/v6.3.0/api/AvalancheWarningByCoordinates/Detail"
        private const val CACHE_DIR_NAME = "norway_live_cache"
        private const val CACHE_TTL_MS = 60L * 60L * 1_000L
        private val OSLO_ZONE: ZoneId = ZoneId.of("Europe/Oslo")
    }
}
