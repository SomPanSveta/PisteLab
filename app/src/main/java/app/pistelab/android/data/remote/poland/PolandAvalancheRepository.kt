package app.pistelab.android.data.remote.poland

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.poland.PolishAvalancheCatalog
import app.pistelab.android.domain.poland.PolishAvalancheRegion
import app.pistelab.android.domain.regional.EawsCaamlv6AvalancheParser
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import okhttp3.OkHttpClient
import okhttp3.Request

data class PolandRegionalBulletinResult(
    val region: PolishAvalancheRegion,
    val bulletin: RegionalAvalancheBulletin,
    val bulletinDate: String,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean
)

/**
 * Fetches and caches official daily Polish avalanche bulletins published in standard EAWS CAAMLv6
 * JSON format via [EawsCaamlv6AvalancheParser]:
 * - TOPR (`PL-12` Tatry):
 *   `https://static.avalanche.report/eaws_bulletins/{YYYY-MM-DD}/{YYYY-MM-DD}-PL-12.json`
 * - GOPR (`PL-01` Karkonosze, `PL-02` Babia Góra, `PL-03` Bieszczady):
 *   `https://static.avalanche.report/eaws_bulletins/{YYYY-MM-DD}/{YYYY-MM-DD}-PL.json`
 *   with best-effort snowpack comment enrichment from `{YYYY-MM-DD}-PL.raw.json`.
 *
 * Uses a 1-hour memory + disk cache (`cacheDir/poland_live_cache/`), automatic `Europe/Warsaw`
 * yesterday rollover on HTTP 404 (before morning publication), and graceful stale-cache fallback
 * on network outage without poisoning the cache.
 */
@Singleton
class PolandAvalancheRepository private constructor(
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
        baseUrl = PolishAvalancheCatalog.EAWS_BULLETINS_BASE_URL,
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
    private data class CachedFeedSnapshot(
        val fetchedAtEpochMs: Long,
        val bulletinDate: String,
        val bulletinsByRegion: Map<String, RegionalAvalancheBulletin> = emptyMap(),
        val isStale: Boolean = false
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

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val memorySnapshots = ConcurrentHashMap<String, CachedFeedSnapshot>()
    private val feedMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Loads the official TOPR or GOPR EAWS avalanche bulletin for [region].
     */
    suspend fun getBulletinForRegion(
        region: PolishAvalancheRegion,
        forceRefresh: Boolean = false
    ): Result<PolandRegionalBulletinResult> = withContext(ioDispatcher) {
        val feedKey = region.eawsFileSuffix
        val snapshotResult = getFeedSnapshot(
            feedKey = feedKey,
            isTopr = region.isTopr,
            forceRefresh = forceRefresh
        )
        snapshotResult.mapCatching { snapshot ->
            val bulletin = snapshot.bulletinsByRegion[region.code]
                ?: throw IllegalStateException("No Polish EAWS bulletin available for region ${region.code}")
            PolandRegionalBulletinResult(
                region = region,
                bulletin = bulletin,
                bulletinDate = snapshot.bulletinDate,
                fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
                isStale = snapshot.isStale
            )
        }
    }

    /**
     * Resolves ([latitude], [longitude]) to a monitored Polish avalanche region and loads its
     * bulletin, or returns `Result.success(null)` for non-avalanche ranges without network I/O.
     */
    suspend fun getBulletinForCoordinate(
        latitude: Double?,
        longitude: Double?,
        forceRefresh: Boolean = false
    ): Result<PolandRegionalBulletinResult?> = withContext(ioDispatcher) {
        val region = PolishAvalancheCatalog.resolveRegionOrNull(latitude, longitude)
            ?: return@withContext Result.success(null)
        getBulletinForRegion(region = region, forceRefresh = forceRefresh)
    }

    private suspend fun getFeedSnapshot(
        feedKey: String,
        isTopr: Boolean,
        forceRefresh: Boolean
    ): Result<CachedFeedSnapshot> {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            memorySnapshots[feedKey]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.bulletinsByRegion.isNotEmpty() }
                ?.let { return Result.success(it.copy(isStale = false)) }
        }

        val mutex = feedMutexes.computeIfAbsent(feedKey) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memorySnapshots[feedKey]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                    ?.let { return@withLock Result.success(it.copy(isStale = false)) }

                val diskFresh = readDiskCache(feedKey)?.takeIf {
                    isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty()
                }
                if (diskFresh != null) {
                    memorySnapshots[feedKey] = diskFresh
                    return@withLock Result.success(diskFresh.copy(isStale = false))
                }
            }

            val staleFallback = memorySnapshots[feedKey] ?: readDiskCache(feedKey)
            val fetched = fetchLatestFeed(feedKey = feedKey, isTopr = isTopr, nowMs = lockedNowMs)
            fetched.fold(
                onSuccess = { snapshot ->
                    memorySnapshots[feedKey] = snapshot
                    writeDiskCache(feedKey, snapshot)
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

    private fun fetchLatestFeed(
        feedKey: String,
        isTopr: Boolean,
        nowMs: Long
    ): Result<CachedFeedSnapshot> {
        val candidateDates = PolishAvalancheCatalog.cetDateStringsForFallback(nowMs)
        var lastError: Throwable? = null

        for (date in candidateDates) {
            val caamlUrl = "$baseUrl$date/$date-$feedKey.json"
            when (val caamlHttp = executeGetText(caamlUrl)) {
                is HttpTextResult.Ok -> {
                    if (caamlHttp.body.length > MAX_JSON_CHARS) {
                        lastError = IllegalStateException("Polish EAWS CAAMLv6 JSON exceeds size limit")
                        continue
                    }

                    val parsedDoc = EawsCaamlv6AvalancheParser.parseCaamlv6Document(
                        caamlJson = caamlHttp.body,
                        statePrefixFilter = "PL",
                        defaultLanguage = "pl"
                    ).getOrElse { err ->
                        lastError = err
                        continue
                    }

                    if (parsedDoc.bulletinsByRegion.isEmpty()) {
                        lastError = IllegalStateException("No PL bulletins in EAWS CAAMLv6 payload for $date")
                        continue
                    }

                    // Best-effort enrichment from GOPR raw JSON (`-PL.raw.json`) for snowpack comments
                    val rawSnowpackByBulletinId = if (!isTopr) {
                        val rawUrl = "$baseUrl$date/$date-PL.raw.json"
                        val rawBody = when (val rawHttp = executeGetText(rawUrl)) {
                            is HttpTextResult.Ok -> rawHttp.body.takeIf { it.length <= MAX_JSON_CHARS }
                            else -> null
                        }
                        parseGoprRawSnowpackComments(rawBody)
                    } else {
                        emptyMap()
                    }

                    val enrichedBulletins = LinkedHashMap<String, RegionalAvalancheBulletin>(
                        parsedDoc.bulletinsByRegion.size
                    )
                    for ((regionCode, bulletin) in parsedDoc.bulletinsByRegion) {
                        val bulletinId = parsedDoc.bulletinIdsByRegion[regionCode]
                        val extraSnowpack = bulletinId?.let { rawSnowpackByBulletinId[it] }
                        val resolvedRegionName = bulletin.regionName
                            ?: PolishAvalancheCatalog.fromCode(regionCode)?.displayName
                        enrichedBulletins[regionCode] = bulletin.copy(
                            regionName = resolvedRegionName,
                            snowpackComment = bulletin.snowpackComment ?: extraSnowpack
                        )
                    }

                    val resolvedDate = parsedDoc.detectedMainDate?.takeIf { it.isNotBlank() } ?: date
                    return Result.success(
                        CachedFeedSnapshot(
                            fetchedAtEpochMs = nowMs,
                            bulletinDate = resolvedDate,
                            bulletinsByRegion = enrichedBulletins,
                            isStale = false
                        )
                    )
                }
                HttpTextResult.NotFound -> {
                    // HTTP 404 before morning publication -> try yesterday Europe/Warsaw
                    lastError = IllegalStateException("Polish EAWS bulletin not found (HTTP 404) for $date ($feedKey)")
                }
                is HttpTextResult.Error -> {
                    return Result.failure(caamlHttp.error)
                }
            }
        }

        return Result.failure(
            lastError ?: IllegalStateException("Unable to fetch Polish EAWS avalanche bulletin ($feedKey)")
        )
    }

    /**
     * Best-effort extractor for GOPR `-PL.raw.json` snowpack comments keyed by `bulletinId` /
     * `bulletinID`.
     */
    private fun parseGoprRawSnowpackComments(rawJson: String?): Map<String, String> {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isEmpty()) return emptyMap()
        val root = runCatching { lenientJson.parseToJsonElement(trimmed) }.getOrNull() ?: return emptyMap()
        val arr: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["bulletins"] as? JsonArray) ?: return emptyMap()
            else -> return emptyMap()
        }

        val out = HashMap<String, String>(arr.size)
        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val id = obj.stringField("bulletinID") ?: obj.stringField("bulletinId") ?: continue
            val snowpack = (obj["snowpackStructure"] as? JsonObject)?.stringField("comment")
                ?: obj.stringField("snowpackStructure")
                ?: continue
            out[id] = snowpack
        }
        return out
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
                        IllegalStateException("Polish EAWS HTTP ${response.code} for $url")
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

    private fun cacheFileFor(feedKey: String): File =
        File(cacheDir, "poland_eaws_${feedKey.lowercase()}.json")

    private fun readDiskCache(feedKey: String): CachedFeedSnapshot? {
        val file = cacheFileFor(feedKey)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedFeedSnapshot.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(feedKey: String, snapshot: CachedFeedSnapshot) {
        runCatching {
            val file = cacheFileFor(feedKey)
            val payload = json.encodeToString(CachedFeedSnapshot.serializer(), snapshot)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)
            ?.contentOrNull
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    companion object {
        const val CACHE_TTL_MS = 60L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "poland_live_cache"
        private const val MAX_JSON_CHARS = 1024 * 1024

        private fun normalizeBaseUrl(raw: String): String =
            if (raw.endsWith("/")) raw else "$raw/"
    }
}
