package app.pistelab.android.data.remote.austria

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.austria.AustrianAvalancheCatalog
import app.pistelab.android.domain.austria.AustrianFederalState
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

data class AustriaRegionalBulletinResult(
    val state: AustrianFederalState,
    val bulletin: RegionalAvalancheBulletin,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean
)

/**
 * Fetches and caches official daily Austrian avalanche bulletins across all 7 Alpine federal
 * states (`AT-02` Kärnten through `AT-08` Vorarlberg) in EAWS CAAMLv6 JSON format:
 * 1. Primary: official state ALBINA `/bulletins/latest/{STATE}_{lang}_CAAMLv6.json` endpoint
 *    (supporting localized German, English, Italian, French, Spanish depending on state),
 * 2. Fallback: unified EAWS daily archive (`static.avalanche.report/eaws_bulletins/{date}/{date}-{STATE}.json`)
 *    trying today and yesterday (`Europe/Vienna`) on HTTP error/timeout or empty primary response.
 *
 * Uses a 1-hour memory + disk cache (`cacheDir/austria_live_cache/avalanche_${state.code}_${lang}.json`),
 * graceful stale-cache fallback on network outage, and never poisons the cache on cold errors.
 */
@Singleton
class AustriaAvalancheRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val albinaBaseUrlOverride: String?,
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
        albinaBaseUrlOverride = null,
        eawsFallbackBaseUrl = AustrianAvalancheCatalog.EAWS_FALLBACK_BASE_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        albinaBaseUrlOverride: String?,
        eawsFallbackBaseUrl: String = AustrianAvalancheCatalog.EAWS_FALLBACK_BASE_URL,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        albinaBaseUrlOverride = albinaBaseUrlOverride?.trimEnd('/'),
        eawsFallbackBaseUrl = eawsFallbackBaseUrl.trimEnd('/'),
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedStateBulletins(
        val stateCode: String,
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

    private val memoryCache = ConcurrentHashMap<String, CachedStateBulletins>()
    private val stateMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Loads the Austrian avalanche bulletin for [state], resolving [preferredRegionCode] by:
     * 1. Exact EAWS micro-region code match (e.g. `AT-07-17-02`),
     * 2. Prefix match (e.g. `AT-07-20` -> `AT-07-20-01` or vice versa if sub-regions are merged),
     * 3. First non-empty bulletin in [state].
     */
    suspend fun getBulletinForResort(
        state: AustrianFederalState,
        preferredRegionCode: String? = null,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<AustriaRegionalBulletinResult> = withContext(ioDispatcher) {
        val snapshotResult = getStateBulletins(
            state = state,
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
        snapshotResult.mapCatching { (cached, isStale) ->
            val resolved = resolveRegionBulletin(
                bulletinsByRegion = cached.bulletinsByRegion,
                preferredRegionCode = preferredRegionCode
            ) ?: throw IllegalStateException("No Austrian avalanche bulletin available for ${state.code}")
            AustriaRegionalBulletinResult(
                state = state,
                bulletin = resolved,
                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                isStale = isStale
            )
        }
    }

    /**
     * Resolves ([latitude], [longitude]) to an [AustrianFederalState] and loads its avalanche
     * bulletin, or returns `Result.success(null)` for coordinates outside the Austrian Alps
     * without making any network requests.
     */
    suspend fun getBulletinForCoordinate(
        latitude: Double?,
        longitude: Double?,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<AustriaRegionalBulletinResult?> = withContext(ioDispatcher) {
        val state = AustrianAvalancheCatalog.resolveStateForCoordinate(latitude, longitude)
            ?: return@withContext Result.success(null)
        getBulletinForResort(
            state = state,
            preferredRegionCode = null,
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
    }

    private suspend fun getStateBulletins(
        state: AustrianFederalState,
        appLanguageTag: String,
        forceRefresh: Boolean
    ): Result<Pair<CachedStateBulletins, Boolean>> {
        val resolvedLang = state.resolveLanguage(appLanguageTag)
        val cacheKey = "${state.code}_$resolvedLang"
        val nowMs = nowProvider()

        if (!forceRefresh) {
            memoryCache[cacheKey]
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.bulletinsByRegion.isNotEmpty() }
                ?.let { return Result.success(it to false) }
        }

        val mutex = stateMutexes.computeIfAbsent(cacheKey) { Mutex() }
        return mutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memoryCache[cacheKey]
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                    ?.let { return@withLock Result.success(it to false) }

                val diskFresh = readDiskCache(state, resolvedLang)
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.bulletinsByRegion.isNotEmpty() }
                if (diskFresh != null) {
                    memoryCache[cacheKey] = diskFresh
                    return@withLock Result.success(diskFresh to false)
                }
            }

            val staleFallback = memoryCache[cacheKey] ?: readDiskCache(state, resolvedLang)
            val fetched = fetchStateBulletinsFromNetwork(
                state = state,
                resolvedLang = resolvedLang,
                nowMs = lockedNowMs
            )

            fetched.fold(
                onSuccess = { entry ->
                    memoryCache[cacheKey] = entry
                    writeDiskCache(state, resolvedLang, entry)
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

    private fun fetchStateBulletinsFromNetwork(
        state: AustrianFederalState,
        resolvedLang: String,
        nowMs: Long
    ): Result<CachedStateBulletins> {
        var lastError: Throwable? = null

        // 1. Primary: official ALBINA /bulletins/latest/{STATE}_{lang}_CAAMLv6.json
        val primaryUrl = buildPrimaryUrl(state, resolvedLang)
        when (val primaryHttp = executeGetText(primaryUrl)) {
            is HttpTextResult.Ok -> {
                val parsed = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
                    caamlJson = primaryHttp.body,
                    statePrefixFilter = state.code,
                    defaultLanguage = resolvedLang
                )
                if (parsed.isNotEmpty()) {
                    return Result.success(
                        CachedStateBulletins(
                            stateCode = state.code,
                            language = resolvedLang,
                            fetchedAtEpochMs = nowMs,
                            bulletinsByRegion = parsed
                        )
                    )
                }
                lastError = IllegalStateException("Empty ALBINA CAAMLv6 bulletin list for ${state.code}")
            }
            is HttpTextResult.Error -> {
                lastError = primaryHttp.error
            }
        }

        // 2. Fallback: unified EAWS daily archive (today & yesterday in Europe/Vienna)
        val fallbackDates = AustrianAvalancheCatalog.cetDateStringsForFallback(nowMs)
        for (dateIso in fallbackDates) {
            val fallbackUrl = buildFallbackUrl(state, dateIso)
            when (val fallbackHttp = executeGetText(fallbackUrl)) {
                is HttpTextResult.Ok -> {
                    val parsed = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
                        caamlJson = fallbackHttp.body,
                        statePrefixFilter = state.code,
                        defaultLanguage = "en"
                    )
                    if (parsed.isNotEmpty()) {
                        return Result.success(
                            CachedStateBulletins(
                                stateCode = state.code,
                                language = resolvedLang,
                                fetchedAtEpochMs = nowMs,
                                bulletinsByRegion = parsed
                            )
                        )
                    }
                    lastError = IllegalStateException("Empty EAWS fallback bulletin for ${state.code} on $dateIso")
                }
                is HttpTextResult.Error -> {
                    lastError = fallbackHttp.error
                }
            }
        }

        return Result.failure(
            lastError ?: IllegalStateException("Unable to fetch Austrian avalanche bulletin for ${state.code}")
        )
    }

    private fun buildPrimaryUrl(state: AustrianFederalState, resolvedLang: String): String {
        val override = albinaBaseUrlOverride
        return if (override != null) {
            "$override/${state.code}_${resolvedLang}_CAAMLv6.json"
        } else {
            state.latestUrl(resolvedLang)
        }
    }

    private fun buildFallbackUrl(state: AustrianFederalState, dateIso: String): String =
        "$eawsFallbackBaseUrl/$dateIso/$dateIso-${state.code}.json"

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
                        IllegalStateException("Austria avalanche HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Austria avalanche response for $url")
                        )
                        body.length > MAX_JSON_CHARS -> HttpTextResult.Error(
                            IllegalStateException("Austria avalanche payload exceeds size limit for $url")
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

    private fun cacheFileFor(state: AustrianFederalState, resolvedLang: String): File =
        File(cacheDir, "avalanche_${state.code}_$resolvedLang.json")

    private fun readDiskCache(state: AustrianFederalState, resolvedLang: String): CachedStateBulletins? {
        val file = cacheFileFor(state, resolvedLang)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedStateBulletins.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(
        state: AustrianFederalState,
        resolvedLang: String,
        entry: CachedStateBulletins
    ) {
        runCatching {
            val file = cacheFileFor(state, resolvedLang)
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedStateBulletins.serializer(), entry)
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
        private const val CACHE_DIR_NAME = "austria_live_cache"
        private const val MAX_JSON_CHARS = 3 * 1024 * 1024

        internal fun resolveRegionBulletin(
            bulletinsByRegion: Map<String, RegionalAvalancheBulletin>,
            preferredRegionCode: String?
        ): RegionalAvalancheBulletin? {
            if (bulletinsByRegion.isEmpty()) return null
            val preferred = preferredRegionCode?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            if (preferred != null) {
                bulletinsByRegion[preferred]?.let { return it }

                // Sub-region prefix match (e.g. preferred "AT-07-20" -> "AT-07-20-01")
                val childPrefix = "$preferred-"
                bulletinsByRegion.entries
                    .firstOrNull { (code, _) -> code.startsWith(childPrefix) }
                    ?.let { return it.value }

                // Parent prefix match (e.g. preferred "AT-07-20-01" -> "AT-07-20")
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
