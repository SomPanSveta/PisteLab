package app.pistelab.android.data.remote.germany

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.germany.GermanAvalancheCatalog
import app.pistelab.android.domain.germany.GermanAvalancheRegion
import app.pistelab.android.domain.regional.EawsCaamlv6AvalancheParser
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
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

data class GermanyAvalancheBulletinResult(
    val region: GermanAvalancheRegion?,
    val bulletin: RegionalAvalancheBulletin,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean,
    val isOffSeasonOrExpired: Boolean = false
)

/**
 * Fetches and caches official daily Lawinenwarndienst Bayern (`DE-BY`) avalanche bulletins across
 * all 10 Bavarian Alpine micro-regions (`DE-BY-11`..`DE-BY-60`) in EAWS CAAMLv6 JSON format:
 * 1. Primary: `https://static.de-by.lawinen-warnung.eu/bulletins/latest/DE-BY_{de,en}_CAAMLv6.json`
 * 2. Fallback: unified EAWS daily archive (`static.avalanche.report/eaws_bulletins/{date}/{date}-DE-BY.json`)
 *    trying today and yesterday (`Europe/Berlin`) on HTTP error/timeout or empty primary response.
 *
 * Uses a 1-hour memory + disk cache (`cacheDir/germany_live_cache/avalanche_DE-BY_{lang}.json`),
 * off-season expiration detection (`validUntilEpochMs < now`), graceful stale-cache fallback on
 * network outage, and returns `null` without network calls for Mittelgebirge coordinates.
 */
@Singleton
class GermanyAvalancheRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val latestBaseUrl: String,
    private val eawsFallbackBaseUrl: String,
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
        latestBaseUrl = GermanAvalancheCatalog.LATEST_BASE_URL,
        eawsFallbackBaseUrl = GermanAvalancheCatalog.EAWS_FALLBACK_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        latestBaseUrl: String = GermanAvalancheCatalog.LATEST_BASE_URL,
        eawsFallbackBaseUrl: String = GermanAvalancheCatalog.EAWS_FALLBACK_BASE_URL,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        latestBaseUrl = latestBaseUrl.trimEnd('/'),
        eawsFallbackBaseUrl = eawsFallbackBaseUrl.trimEnd('/'),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedBavariaBulletins(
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
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val memoryCache = ConcurrentHashMap<String, CachedBavariaBulletins>()
    private val langMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Loads the Lawinenwarndienst Bayern avalanche bulletin for [preferredRegionCode]
     * (e.g. `"DE-BY-30"`), flagging off-season/expired bulletins via `isOffSeasonOrExpired` and
     * `isStale`.
     */
    suspend fun getBulletinForRegion(
        preferredRegionCode: String? = null,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<GermanyAvalancheBulletinResult> = withContext(ioDispatcher) {
        val snapshotResult = getBavariaBulletins(
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
        snapshotResult.mapCatching { (cached, isCacheStale) ->
            val resolved = resolveRegionBulletin(
                bulletinsByRegion = cached.bulletinsByRegion,
                preferredRegionCode = preferredRegionCode
            ) ?: throw IllegalStateException("No Bavarian avalanche bulletin available for DE-BY")

            val expired = GermanAvalancheCatalog.isBulletinExpired(
                validUntilEpochMs = resolved.validUntilEpochMs,
                nowEpochMs = nowProvider()
            )
            val regionMeta = GermanAvalancheCatalog.findByCode(resolved.regionCode)
                ?: GermanAvalancheCatalog.findByCode(preferredRegionCode)

            GermanyAvalancheBulletinResult(
                region = regionMeta,
                bulletin = resolved,
                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                isStale = isCacheStale || expired,
                isOffSeasonOrExpired = expired
            )
        }
    }

    /**
     * Resolves ([latitude], [longitude]) to a Bavarian Alpine micro-region (`DE-BY-*`) and loads
     * its bulletin, or returns `Result.success(null)` immediately without network calls for
     * Mittelgebirge and locations outside the Bavarian Alps.
     */
    suspend fun getBulletinForCoordinate(
        latitude: Double?,
        longitude: Double?,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<GermanyAvalancheBulletinResult?> = withContext(ioDispatcher) {
        val region = GermanAvalancheCatalog.resolveRegionForCoordinate(latitude, longitude)
            ?: return@withContext Result.success(null)
        getBulletinForRegion(
            preferredRegionCode = region.code,
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
    }

    private suspend fun getBavariaBulletins(
        appLanguageTag: String,
        forceRefresh: Boolean
    ): Result<Pair<CachedBavariaBulletins, Boolean>> {
        val resolvedLang = GermanAvalancheCatalog.resolveLanguage(appLanguageTag)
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
    ): Result<CachedBavariaBulletins> {
        var lastError: Throwable? = null

        // 1. Primary: official LWD Bayern /bulletins/latest/DE-BY_{lang}_CAAMLv6.json
        val primaryUrl = "$latestBaseUrl/${GermanAvalancheCatalog.STATE_CODE}_${resolvedLang}_CAAMLv6.json"
        when (val primaryHttp = executeGetText(primaryUrl)) {
            is HttpTextResult.Ok -> {
                val parsed = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
                    caamlJson = primaryHttp.body,
                    statePrefixFilter = GermanAvalancheCatalog.STATE_CODE,
                    defaultLanguage = resolvedLang
                )
                if (parsed.isNotEmpty()) {
                    return Result.success(
                        CachedBavariaBulletins(
                            language = resolvedLang,
                            fetchedAtEpochMs = nowMs,
                            bulletinsByRegion = parsed
                        )
                    )
                }
                lastError = IllegalStateException("Empty LWD Bayern CAAMLv6 bulletin list for DE-BY")
            }
            is HttpTextResult.Error -> {
                lastError = primaryHttp.error
            }
        }

        // 2. Fallback: unified EAWS daily archive (today & yesterday in Europe/Berlin)
        val fallbackDates = GermanAvalancheCatalog.berlinDateStringsForFallback(nowMs)
        for (dateIso in fallbackDates) {
            val fallbackUrl = "$eawsFallbackBaseUrl/$dateIso/$dateIso-${GermanAvalancheCatalog.STATE_CODE}.json"
            when (val fallbackHttp = executeGetText(fallbackUrl)) {
                is HttpTextResult.Ok -> {
                    val parsed = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
                        caamlJson = fallbackHttp.body,
                        statePrefixFilter = GermanAvalancheCatalog.STATE_CODE,
                        defaultLanguage = "en"
                    )
                    if (parsed.isNotEmpty()) {
                        return Result.success(
                            CachedBavariaBulletins(
                                language = resolvedLang,
                                fetchedAtEpochMs = nowMs,
                                bulletinsByRegion = parsed
                            )
                        )
                    }
                    lastError = IllegalStateException("Empty EAWS fallback bulletin for DE-BY on $dateIso")
                }
                is HttpTextResult.Error -> {
                    lastError = fallbackHttp.error
                }
            }
        }

        return Result.failure(
            lastError ?: IllegalStateException("Unable to fetch Bavarian avalanche bulletin for DE-BY")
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
                if (!response.isSuccessful) {
                    HttpTextResult.Error(
                        IllegalStateException("Germany avalanche HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Germany avalanche response for $url")
                        )
                        body.length > MAX_JSON_CHARS -> HttpTextResult.Error(
                            IllegalStateException("Germany avalanche payload exceeds size limit for $url")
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
        File(cacheDir, "avalanche_${GermanAvalancheCatalog.STATE_CODE}_$resolvedLang.json")

    private fun readDiskCache(resolvedLang: String): CachedBavariaBulletins? {
        val file = cacheFileFor(resolvedLang)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedBavariaBulletins.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(resolvedLang: String, entry: CachedBavariaBulletins) {
        runCatching {
            val file = cacheFileFor(resolvedLang)
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedBavariaBulletins.serializer(), entry)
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
        private const val CACHE_DIR_NAME = "germany_live_cache"
        private const val MAX_JSON_CHARS = 3 * 1024 * 1024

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
