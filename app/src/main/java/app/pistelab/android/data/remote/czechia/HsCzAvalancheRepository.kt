package app.pistelab.android.data.remote.czechia

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.czechia.CzechAvalancheRegion
import app.pistelab.android.domain.czechia.HsCzAvalancheParser
import app.pistelab.android.domain.czechia.HsCzAvalancheSnapshot
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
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

data class HsCzRegionalBulletinResult(
    val bulletin: RegionalAvalancheBulletin,
    val bulletinDate: String,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean
)

/**
 * Fetches and caches the official daily Horská služba ČR avalanche bulletins in EAWS CAAMLv6 JSON
 * format (`https://static.avalanche.report/eaws_bulletins/{YYYY-MM-DD}/{YYYY-MM-DD}-CZ.json`) with
 * best-effort enrichment from `{YYYY-MM-DD}-CZ.raw.json` (3-day forecast trend and EAWS danger
 * patterns).
 *
 * Uses a 1-hour memory + disk cache (`cacheDir/czechia_live_cache/hscz_bulletins.json`), automatic
 * CET yesterday fallback on HTTP 404 (before morning publication), and graceful stale-cache
 * fallback on network outage without poisoning the cache.
 */
@Singleton
class HsCzAvalancheRepository private constructor(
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
        baseUrl = EAWS_BULLETINS_BASE_URL,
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

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data object NotFound : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val fetchMutex = Mutex()

    @Volatile
    private var memorySnapshot: HsCzAvalancheSnapshot? = null

    private val cacheFile: File by lazy {
        File(cacheDirProvider(), CACHE_FILE_NAME)
    }

    /**
     * Loads the official HS ČR avalanche bulletin for [region].
     */
    suspend fun getBulletinForRegion(
        region: CzechAvalancheRegion,
        forceRefresh: Boolean = false
    ): Result<HsCzRegionalBulletinResult> = withContext(ioDispatcher) {
        val snapshotResult = getAllBulletins(forceRefresh = forceRefresh)
        snapshotResult.mapCatching { snapshot ->
            val bulletin = snapshot.bulletinsByRegion[region.code]
                ?: throw IllegalStateException("No HS ČR bulletin available for region ${region.code}")
            HsCzRegionalBulletinResult(
                bulletin = bulletin,
                bulletinDate = snapshot.bulletinDate,
                fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
                isStale = snapshot.isStale
            )
        }
    }

    /**
     * Resolves [latitude]/[longitude] to a monitored Czech avalanche region and loads its bulletin,
     * or returns `Result.success(null)` for non-avalanche ranges (Krušné hory, Šumava, Jizerské
     * hory, Orlické hory) without making any network requests.
     */
    suspend fun getBulletinForCoordinate(
        latitude: Double?,
        longitude: Double?,
        forceRefresh: Boolean = false
    ): Result<HsCzRegionalBulletinResult?> = withContext(ioDispatcher) {
        val region = CzechAvalancheRegion.resolveForCoordinate(latitude, longitude)
            ?: return@withContext Result.success(null)
        getBulletinForRegion(region = region, forceRefresh = forceRefresh)
    }

    suspend fun getAllBulletins(
        forceRefresh: Boolean = false
    ): Result<HsCzAvalancheSnapshot> = withContext(ioDispatcher) {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            memorySnapshot
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.bulletinsByRegion.isNotEmpty() }
                ?.let { return@withContext Result.success(it.copy(isStale = false)) }
        }

        fetchMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memorySnapshot
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                    ?.let { return@withLock Result.success(it.copy(isStale = false)) }

                val diskFresh = readDiskCache()?.takeIf {
                    isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty()
                }
                if (diskFresh != null) {
                    memorySnapshot = diskFresh
                    return@withLock Result.success(diskFresh.copy(isStale = false))
                }
            }

            val staleFallback = memorySnapshot ?: readDiskCache()
            val fetched = fetchLatestBulletins(lockedNowMs)
            fetched.fold(
                onSuccess = { snapshot ->
                    memorySnapshot = snapshot
                    writeDiskCache(snapshot)
                    Result.success(snapshot)
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.bulletinsByRegion.isNotEmpty()) {
                        Result.success(staleFallback.copy(isStale = true))
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private fun fetchLatestBulletins(nowMs: Long): Result<HsCzAvalancheSnapshot> {
        val candidateDates = HsCzAvalancheParser.cetDateStringsForFallback(nowMs)
        var lastError: Throwable? = null

        for (date in candidateDates) {
            val caamlUrl = "$baseUrl$date/$date-CZ.json"
            when (val caamlHttp = executeGetText(caamlUrl)) {
                is HttpTextResult.Ok -> {
                    if (caamlHttp.body.length > MAX_JSON_CHARS) {
                        lastError = IllegalStateException("HS ČR CAAMLv6 JSON exceeds size limit")
                        continue
                    }
                    // Best-effort fetch of raw HS ČR JSON for 3-day trend & danger patterns
                    val rawUrl = "$baseUrl$date/$date-CZ.raw.json"
                    val rawBody = when (val rawHttp = executeGetText(rawUrl)) {
                        is HttpTextResult.Ok -> rawHttp.body.takeIf { it.length <= MAX_JSON_CHARS }
                        else -> null
                    }

                    val parsed = HsCzAvalancheParser.parseBulletins(
                        caamlJson = caamlHttp.body,
                        rawJson = rawBody,
                        bulletinDate = date,
                        fetchedAtEpochMs = nowMs
                    )
                    if (parsed.isSuccess) {
                        return parsed
                    }
                    lastError = parsed.exceptionOrNull()
                }
                HttpTextResult.NotFound -> {
                    // HTTP 404 before morning publication (~08:00-09:00 CET) -> try yesterday CET
                    lastError = IllegalStateException("HS ČR bulletin not found (HTTP 404) for $date")
                }
                is HttpTextResult.Error -> {
                    return Result.failure(caamlHttp.error)
                }
            }
        }

        return Result.failure(
            lastError ?: IllegalStateException("Unable to fetch HS ČR avalanche bulletin")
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
                        IllegalStateException("HS ČR HTTP ${response.code} for $url")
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

    private fun readDiskCache(): HsCzAvalancheSnapshot? {
        if (!cacheFile.isFile || cacheFile.length() == 0L) return null
        return runCatching {
            json.decodeFromString(HsCzAvalancheSnapshot.serializer(), cacheFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(snapshot: HsCzAvalancheSnapshot) {
        runCatching {
            val payload = json.encodeToString(HsCzAvalancheSnapshot.serializer(), snapshot)
            val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val EAWS_BULLETINS_BASE_URL = "https://static.avalanche.report/eaws_bulletins/"
        const val HS_CZ_PORTAL_URL = "https://www.horskasluzba.cz/cz/pocasi-na-horach/lavinova-predpoved"
        const val CACHE_TTL_MS = 60L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "czechia_live_cache"
        private const val CACHE_FILE_NAME = "hscz_bulletins.json"
        private const val MAX_JSON_CHARS = 1024 * 1024

        private fun normalizeBaseUrl(raw: String): String =
            if (raw.endsWith("/")) raw else "$raw/"
    }
}
