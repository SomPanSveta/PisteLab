package app.pistelab.android.data.remote.switzerland

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.regional.EawsCaamlv6AvalancheParser
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import app.pistelab.android.domain.switzerland.SwissAvalancheCatalog
import app.pistelab.android.domain.switzerland.SwissAvalancheRegion
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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

data class SwitzerlandAvalancheBulletinResult(
    val region: SwissAvalancheRegion?,
    val bulletin: RegionalAvalancheBulletin,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean,
    val isOffSeasonOrExpired: Boolean = false
)

/**
 * Fetches and caches official daily WSL/SLF Swiss avalanche bulletins across all 133 `CH-*`
 * micro-regions in EAWS CAAMLv6 JSON format (`https://aws.slf.ch/api/bulletin/caaml/{lang}/json`,
 * supporting `en`, `de`, `fr`, `it`).
 *
 * Uses a 1-hour memory + disk cache (`cacheDir/switzerland_live_cache/avalanche_CH_{lang}.json`),
 * per-language mutexes, off-season expiration detection (`validUntilEpochMs < now`), and graceful
 * stale-cache fallback on network outage.
 */
@Singleton
class SwitzerlandAvalancheRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val caamlBaseUrl: String,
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
        caamlBaseUrl = SwissAvalancheCatalog.CAAML_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        caamlBaseUrl: String = SwissAvalancheCatalog.CAAML_BASE_URL,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        caamlBaseUrl = caamlBaseUrl.trimEnd('/'),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedSwissBulletins(
        val language: String,
        val fetchedAtEpochMs: Long,
        val bulletinsByRegion: Map<String, RegionalAvalancheBulletin>
    )

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val memoryCache = ConcurrentHashMap<String, CachedSwissBulletins>()
    private val langMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Loads the WSL/SLF Swiss avalanche bulletin for [preferredRegionCode] (e.g. `"CH-4222"`),
     * flagging off-season/expired bulletins via `isOffSeasonOrExpired` and `isStale`.
     */
    suspend fun getBulletinForRegion(
        preferredRegionCode: String? = null,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<SwitzerlandAvalancheBulletinResult> = withContext(ioDispatcher) {
        val snapshotResult = getSwissBulletins(
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
        snapshotResult.mapCatching { (cached, isCacheStale) ->
            val resolved = resolveRegionBulletin(
                bulletinsByRegion = cached.bulletinsByRegion,
                preferredRegionCode = preferredRegionCode
            ) ?: throw IllegalStateException("No Swiss avalanche bulletin available for CH")

            val expired = SwissAvalancheCatalog.isBulletinExpired(
                validUntilEpochMs = resolved.validUntilEpochMs,
                nowEpochMs = nowProvider()
            )
            val regionMeta = SwissAvalancheCatalog.findByCode(resolved.regionCode)
                ?: SwissAvalancheCatalog.findByCode(preferredRegionCode)

            SwitzerlandAvalancheBulletinResult(
                region = regionMeta,
                bulletin = resolved,
                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                isStale = isCacheStale || expired,
                isOffSeasonOrExpired = expired
            )
        }
    }

    /**
     * Resolves ([latitude], [longitude]) to a Swiss Alpine micro-region (`CH-*`) and loads its
     * bulletin, or returns `Result.success(null)` immediately without network calls for locations
     * outside the Swiss Alps.
     */
    suspend fun getBulletinForCoordinate(
        latitude: Double?,
        longitude: Double?,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<SwitzerlandAvalancheBulletinResult?> = withContext(ioDispatcher) {
        val region = SwissAvalancheCatalog.resolveRegionForCoordinate(latitude, longitude)
            ?: return@withContext Result.success(null)
        getBulletinForRegion(
            preferredRegionCode = region.code,
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
    }

    private suspend fun getSwissBulletins(
        appLanguageTag: String,
        forceRefresh: Boolean
    ): Result<Pair<CachedSwissBulletins, Boolean>> {
        val resolvedLang = SwissAvalancheCatalog.resolveLanguage(appLanguageTag)
        val nowMs = nowProvider()

        if (!forceRefresh) {
            memoryCache[resolvedLang]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.bulletinsByRegion.isNotEmpty() }
                ?.let { return Result.success(it to false) }
        }

        val mutex = langMutexes.computeIfAbsent(resolvedLang) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memoryCache[resolvedLang]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                    ?.let { return@withLock Result.success(it to false) }

                val diskFresh = readDiskCache(resolvedLang)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                if (diskFresh != null) {
                    memoryCache[resolvedLang] = diskFresh
                    return@withLock Result.success(diskFresh to false)
                }
            }

            val staleFallback = memoryCache[resolvedLang] ?: readDiskCache(resolvedLang)
            val fetched = fetchFromNetwork(resolvedLang, lockedNowMs)

            fetched.fold(
                onSuccess = { entry ->
                    memoryCache[resolvedLang] = entry
                    writeDiskCache(resolvedLang, entry)
                    Result.success(entry to false)
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.bulletinsByRegion.isNotEmpty()) {
                        Result.success(staleFallback to true)
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private fun fetchFromNetwork(
        resolvedLang: String,
        nowMs: Long
    ): Result<CachedSwissBulletins> {
        val url = "$caamlBaseUrl/$resolvedLang/json"
        return when (val http = executeGetText(url)) {
            is HttpTextResult.Ok -> {
                EawsCaamlv6AvalancheParser.parseCaamlv6Document(
                    caamlJson = http.body,
                    statePrefixFilter = SwissAvalancheCatalog.STATE_PREFIX,
                    defaultLanguage = resolvedLang
                ).mapCatching { doc ->
                    if (doc.bulletinsByRegion.isEmpty()) {
                        throw IllegalStateException("Empty SLF CAAMLv6 bulletin list for CH ($resolvedLang)")
                    }
                    CachedSwissBulletins(
                        language = resolvedLang,
                        fetchedAtEpochMs = nowMs,
                        bulletinsByRegion = doc.bulletinsByRegion
                    )
                }
            }
            is HttpTextResult.Error -> Result.failure(http.error)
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
                if (!response.isSuccessful) {
                    HttpTextResult.Error(
                        IllegalStateException("Switzerland avalanche HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Switzerland avalanche response for $url")
                        )
                        body.length > MAX_JSON_CHARS -> HttpTextResult.Error(
                            IllegalStateException("Switzerland avalanche payload exceeds size limit for $url")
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

    private fun cacheFileFor(resolvedLang: String): File =
        File(cacheDir, "avalanche_CH_$resolvedLang.json")

    private fun readDiskCache(resolvedLang: String): CachedSwissBulletins? {
        val file = cacheFileFor(resolvedLang)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedSwissBulletins.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(resolvedLang: String, entry: CachedSwissBulletins) {
        runCatching {
            val file = cacheFileFor(resolvedLang)
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedSwissBulletins.serializer(), entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val CACHE_TTL_MS = 60L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "switzerland_live_cache"
        private const val MAX_JSON_CHARS = 6 * 1024 * 1024

        internal fun resolveRegionBulletin(
            bulletinsByRegion: Map<String, RegionalAvalancheBulletin>,
            preferredRegionCode: String?
        ): RegionalAvalancheBulletin? {
            if (bulletinsByRegion.isEmpty()) return null
            val preferred = preferredRegionCode?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            if (preferred != null) {
                bulletinsByRegion[preferred]?.let { return it }

                val childPrefix = "$preferred-"
                bulletinsByRegion.entries
                    .firstOrNull { (code, _) -> code.startsWith(childPrefix) }
                    ?.let { return it.value }

                bulletinsByRegion.entries
                    .filter { (code, _) -> preferred.startsWith("$code-") }
                    .maxByOrNull { (code, _) -> code.length }
                    ?.let { return it.value }
            }

            return bulletinsByRegion.values.firstOrNull { it.maxDangerLevel > 0 }
                ?: bulletinsByRegion.values.firstOrNull()
        }
    }
}
