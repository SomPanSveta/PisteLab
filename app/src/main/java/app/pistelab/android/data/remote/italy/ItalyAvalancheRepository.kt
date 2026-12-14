package app.pistelab.android.data.remote.italy

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.italy.ItalianAvalancheCatalog
import app.pistelab.android.domain.italy.ItalianAvalancheScope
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

data class ItalyRegionalBulletinResult(
    val scope: ItalianAvalancheScope,
    val bulletin: RegionalAvalancheBulletin,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean,
    val isOffSeasonOrExpired: Boolean = false
)

/**
 * Fetches and caches official daily Italian Alpine avalanche bulletins across all 8 official
 * EAWS CAAMLv6 scopes (119 micro-regions):
 * - Euregio (`IT-32-BZ`, `IT-32-TN`): `static.avalanche.report/bulletins/latest/{SCOPE}_{lang}_CAAMLv6.json`
 * - AINEVA (`IT-21`, `IT-23`, `IT-25`, `IT-34`, `IT-36`): `bollettini.aineva.it/albina_files/latest/{SCOPE}_{lang}_CAAMLv6.json`
 * - Livigno (`IT-25-SO-LI`): `static.avalanche.report/eaws_bulletins/{date}/{date}-IT-25-SO-LI.json`
 *   with automatic fallback to AINEVA Lombardy (`IT-25`) on 404/empty response.
 *
 * Uses a 1-hour memory + disk cache (`cacheDir/italy_live_cache/avalanche_${scope.code}_${lang}.json`),
 * per-scope mutexes, fallback display names for unnamed AINEVA IDs, off-season expiration
 * detection, and graceful stale-cache fallback on network outage.
 */
@Singleton
class ItalyAvalancheRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val albinaBaseUrlOverride: String?,
    private val eawsBulletinsBaseUrl: String,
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
        albinaBaseUrlOverride = null,
        eawsBulletinsBaseUrl = ItalianAvalancheCatalog.EAWS_BULLETINS_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        albinaBaseUrlOverride: String? = null,
        eawsBulletinsBaseUrl: String = ItalianAvalancheCatalog.EAWS_BULLETINS_BASE_URL,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        albinaBaseUrlOverride = albinaBaseUrlOverride?.trimEnd('/'),
        eawsBulletinsBaseUrl = eawsBulletinsBaseUrl.trimEnd('/'),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedScopeBulletins(
        val scopeCode: String,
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

    private val memoryCache = ConcurrentHashMap<String, CachedScopeBulletins>()
    private val scopeMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Loads the Italian avalanche bulletin for [scope], resolving [preferredRegionCode] by exact
     * match, child/parent prefix match, or first active bulletin in [scope].
     *
     * For [ItalianAvalancheScope.IT_25_SO_LI] (Livigno), transparently falls back to AINEVA
     * Lombardy ([ItalianAvalancheScope.IT_25]) when the dedicated Livigno feed is unavailable.
     */
    suspend fun getBulletinForResort(
        scope: ItalianAvalancheScope,
        preferredRegionCode: String? = null,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<ItalyRegionalBulletinResult> = withContext(ioDispatcher) {
        val primaryResult = getScopeBulletins(
            scope = scope,
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )

        val effectiveScope: ItalianAvalancheScope
        val snapshotPair: Pair<CachedScopeBulletins, Boolean>

        if (primaryResult.isSuccess) {
            effectiveScope = scope
            snapshotPair = primaryResult.getOrThrow()
        } else {
            val fallback = scope.fallbackScope
            if (fallback != null) {
                val fallbackResult = getScopeBulletins(
                    scope = fallback,
                    appLanguageTag = appLanguageTag,
                    forceRefresh = forceRefresh
                )
                if (fallbackResult.isSuccess) {
                    effectiveScope = fallback
                    snapshotPair = fallbackResult.getOrThrow()
                } else {
                    return@withContext Result.failure(
                        primaryResult.exceptionOrNull()
                            ?: fallbackResult.exceptionOrNull()
                            ?: IllegalStateException("Unable to load Italian avalanche bulletin for ${scope.code}")
                    )
                }
            } else {
                return@withContext Result.failure(
                    primaryResult.exceptionOrNull()
                        ?: IllegalStateException("Unable to load Italian avalanche bulletin for ${scope.code}")
                )
            }
        }

        val (cached, isCacheStale) = snapshotPair
        val resolvedRaw = resolveRegionBulletin(
            bulletinsByRegion = cached.bulletinsByRegion,
            preferredRegionCode = preferredRegionCode
        ) ?: return@withContext Result.failure(
            IllegalStateException("No Italian avalanche bulletin available for ${effectiveScope.code}")
        )

        val enriched = applyFallbackRegionName(resolvedRaw)
        val expired = ItalianAvalancheCatalog.isBulletinExpired(
            validUntilEpochMs = enriched.validUntilEpochMs,
            nowEpochMs = nowProvider()
        )

        Result.success(
            ItalyRegionalBulletinResult(
                scope = effectiveScope,
                bulletin = enriched,
                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                isStale = isCacheStale || expired,
                isOffSeasonOrExpired = expired
            )
        )
    }

    /**
     * Resolves ([latitude], [longitude]) to an [ItalianAvalancheScope] and loads its bulletin,
     * or returns `Result.success(null)` immediately without network calls for locations outside
     * the Italian Alps.
     */
    suspend fun getBulletinForCoordinate(
        latitude: Double?,
        longitude: Double?,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<ItalyRegionalBulletinResult?> = withContext(ioDispatcher) {
        val scope = ItalianAvalancheCatalog.resolveScopeForCoordinate(latitude, longitude)
            ?: return@withContext Result.success(null)
        getBulletinForResort(
            scope = scope,
            preferredRegionCode = null,
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
    }

    private suspend fun getScopeBulletins(
        scope: ItalianAvalancheScope,
        appLanguageTag: String,
        forceRefresh: Boolean
    ): Result<Pair<CachedScopeBulletins, Boolean>> {
        val resolvedLang = scope.resolveLanguage(appLanguageTag)
        val cacheKey = "${scope.code}_$resolvedLang"
        val nowMs = nowProvider()

        if (!forceRefresh) {
            memoryCache[cacheKey]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.bulletinsByRegion.isNotEmpty() }
                ?.let { return Result.success(it to false) }
        }

        val mutex = scopeMutexes.computeIfAbsent(cacheKey) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memoryCache[cacheKey]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                    ?.let { return@withLock Result.success(it to false) }

                val diskFresh = readDiskCache(scope, resolvedLang)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                if (diskFresh != null) {
                    memoryCache[cacheKey] = diskFresh
                    return@withLock Result.success(diskFresh to false)
                }
            }

            val staleFallback = memoryCache[cacheKey] ?: readDiskCache(scope, resolvedLang)
            val fetched = fetchScopeBulletinsFromNetwork(
                scope = scope,
                resolvedLang = resolvedLang,
                nowMs = lockedNowMs
            )

            fetched.fold(
                onSuccess = { entry ->
                    memoryCache[cacheKey] = entry
                    writeDiskCache(scope, resolvedLang, entry)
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

    private fun fetchScopeBulletinsFromNetwork(
        scope: ItalianAvalancheScope,
        resolvedLang: String,
        nowMs: Long
    ): Result<CachedScopeBulletins> {
        var lastError: Throwable? = null

        // 1. Primary ALBINA /latest/{SCOPE}_{lang}_CAAMLv6.json (for Euregio & AINEVA scopes)
        val primaryUrl = buildPrimaryUrl(scope, resolvedLang)
        if (primaryUrl != null) {
            when (val http = executeGetText(primaryUrl)) {
                is HttpTextResult.Ok -> {
                    val parsed = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
                        caamlJson = http.body,
                        statePrefixFilter = scope.code,
                        defaultLanguage = resolvedLang
                    )
                    if (parsed.isNotEmpty()) {
                        return Result.success(
                            CachedScopeBulletins(
                                scopeCode = scope.code,
                                language = resolvedLang,
                                fetchedAtEpochMs = nowMs,
                                bulletinsByRegion = parsed.mapValues { (_, b) -> applyFallbackRegionName(b) }
                            )
                        )
                    }
                    lastError = IllegalStateException("Empty Italian CAAMLv6 bulletin list for ${scope.code}")
                }
                is HttpTextResult.Error -> lastError = http.error
            }
        }

        // 2. Date-addressed EAWS bulletin URL (primary for Livigno IT-25-SO-LI, fallback for others)
        val dates = ItalianAvalancheCatalog.cetDateStringsForFallback(nowMs)
        for (dateIso in dates) {
            val eawsUrl = buildEawsDateUrl(scope, dateIso)
            when (val http = executeGetText(eawsUrl)) {
                is HttpTextResult.Ok -> {
                    val parsed = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
                        caamlJson = http.body,
                        statePrefixFilter = scope.code,
                        defaultLanguage = "en"
                    )
                    if (parsed.isNotEmpty()) {
                        return Result.success(
                            CachedScopeBulletins(
                                scopeCode = scope.code,
                                language = resolvedLang,
                                fetchedAtEpochMs = nowMs,
                                bulletinsByRegion = parsed.mapValues { (_, b) -> applyFallbackRegionName(b) }
                            )
                        )
                    }
                    lastError = IllegalStateException("Empty EAWS Italian bulletin for ${scope.code} on $dateIso")
                }
                is HttpTextResult.Error -> lastError = http.error
            }
        }

        return Result.failure(
            lastError ?: IllegalStateException("Unable to fetch Italian avalanche bulletin for ${scope.code}")
        )
    }

    private fun buildPrimaryUrl(scope: ItalianAvalancheScope, resolvedLang: String): String? {
        if (scope.albinaLatestBaseUrl == null) return null
        val override = albinaBaseUrlOverride
        return if (override != null) {
            "$override/${scope.code}_${resolvedLang}_CAAMLv6.json"
        } else {
            scope.latestUrl(resolvedLang)
        }
    }

    private fun buildEawsDateUrl(scope: ItalianAvalancheScope, dateIso: String): String =
        "$eawsBulletinsBaseUrl/$dateIso/$dateIso-${scope.code}.json"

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
                        IllegalStateException("Italy avalanche HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Italy avalanche response for $url")
                        )
                        body.length > MAX_JSON_CHARS -> HttpTextResult.Error(
                            IllegalStateException("Italy avalanche payload exceeds size limit for $url")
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

    private fun cacheFileFor(scope: ItalianAvalancheScope, resolvedLang: String): File =
        File(cacheDir, "avalanche_${scope.code}_$resolvedLang.json")

    private fun readDiskCache(scope: ItalianAvalancheScope, resolvedLang: String): CachedScopeBulletins? {
        val file = cacheFileFor(scope, resolvedLang)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedScopeBulletins.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(
        scope: ItalianAvalancheScope,
        resolvedLang: String,
        entry: CachedScopeBulletins
    ) {
        runCatching {
            val file = cacheFileFor(scope, resolvedLang)
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedScopeBulletins.serializer(), entry)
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
        private const val CACHE_DIR_NAME = "italy_live_cache"
        private const val MAX_JSON_CHARS = 4 * 1024 * 1024

        internal fun applyFallbackRegionName(
            bulletin: RegionalAvalancheBulletin
        ): RegionalAvalancheBulletin {
            val currentName = bulletin.regionName?.trim()
            val isUnnamed = currentName.isNullOrEmpty() ||
                currentName.equals(bulletin.regionCode, ignoreCase = true)
            if (!isUnnamed) return bulletin
            val fallback = ItalianAvalancheCatalog.fallbackRegionName(bulletin.regionCode)
                ?: return bulletin
            return bulletin.copy(regionName = fallback)
        }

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
