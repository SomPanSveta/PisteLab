package app.pistelab.android.data.remote.slovenia

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.regional.EawsCaamlv6AvalancheParser
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import app.pistelab.android.domain.slovenia.SlovenianAvalancheCatalog
import app.pistelab.android.domain.slovenia.SlovenianAvalancheRegion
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

data class SloveniaRegionalBulletinResult(
    val region: SlovenianAvalancheRegion,
    val bulletin: RegionalAvalancheBulletin,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean
)

/**
 * Fetches and caches official ARSO / EAWS Slovenia avalanche bulletins published in standard
 * EAWS CAAMLv6 JSON format via [EawsCaamlv6AvalancheParser]:
 * - Slovenian (`sl`): `https://static.si.lawinen-warnung.eu/bulletins/latest/SI_sl_CAAMLv6.json`
 * - English (`en`): `https://static.si.lawinen-warnung.eu/bulletins/latest/SI_en_CAAMLv6.json`
 *
 * Uses a 1-hour memory + disk cache (`cacheDir/slovenia_live_cache/avalanche_si_{lang}.json`)
 * with graceful stale-cache fallback on network outage without poisoning the cache.
 */
@Singleton
class SloveniaAvalancheRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val enUrl: String,
    private val slUrl: String,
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
        enUrl = SlovenianAvalancheCatalog.CAAML_EN_URL,
        slUrl = SlovenianAvalancheCatalog.CAAML_SL_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        enUrl: String,
        slUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        enUrl = enUrl,
        slUrl = slUrl,
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedSloveniaBulletins(
        val language: String,
        val fetchedAtEpochMs: Long,
        val bulletinsByRegion: Map<String, RegionalAvalancheBulletin> = emptyMap()
    )

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val memoryCache = ConcurrentHashMap<String, CachedSloveniaBulletins>()
    private val langMutexes = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Loads the official ARSO / EAWS Slovenia avalanche bulletin for [region].
     */
    suspend fun getBulletinForRegion(
        region: SlovenianAvalancheRegion,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<SloveniaRegionalBulletinResult> = withContext(ioDispatcher) {
        val resolvedLang = SlovenianAvalancheCatalog.resolveLanguage(appLanguageTag)
        val snapshotResult = getBulletinsForLanguage(
            resolvedLang = resolvedLang,
            forceRefresh = forceRefresh
        )
        snapshotResult.mapCatching { (cached, isStale) ->
            val bulletin = cached.bulletinsByRegion[region.code]
                ?: cached.bulletinsByRegion.values.firstOrNull { it.maxDangerLevel > 0 }
                ?: cached.bulletinsByRegion.values.firstOrNull()
                ?: throw IllegalStateException("No Slovenian EAWS avalanche bulletin available for ${region.code}")
            val resolvedName = bulletin.regionName
                ?: if (resolvedLang == "sl") region.slovenianName else region.displayName
            SloveniaRegionalBulletinResult(
                region = region,
                bulletin = bulletin.copy(regionName = resolvedName),
                fetchedAtEpochMs = cached.fetchedAtEpochMs,
                isStale = isStale
            )
        }
    }

    /**
     * Resolves ([latitude], [longitude]) to a monitored Slovenian EAWS micro-region and loads its
     * bulletin, or returns `Result.success(null)` for non-avalanche ranges (e.g. Pohorje, Gače)
     * without making any network requests.
     */
    suspend fun getBulletinForCoordinate(
        latitude: Double?,
        longitude: Double?,
        appLanguageTag: String = Locale.getDefault().toLanguageTag(),
        forceRefresh: Boolean = false
    ): Result<SloveniaRegionalBulletinResult?> = withContext(ioDispatcher) {
        val region = SlovenianAvalancheCatalog.resolveRegionOrNull(latitude, longitude)
            ?: return@withContext Result.success(null)
        getBulletinForRegion(
            region = region,
            appLanguageTag = appLanguageTag,
            forceRefresh = forceRefresh
        )
    }

    private suspend fun getBulletinsForLanguage(
        resolvedLang: String,
        forceRefresh: Boolean
    ): Result<Pair<CachedSloveniaBulletins, Boolean>> {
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
            val fetched = fetchFromNetwork(resolvedLang = resolvedLang, nowMs = lockedNowMs)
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
    ): Result<CachedSloveniaBulletins> {
        val primaryUrl = if (resolvedLang == "sl") slUrl else enUrl
        val fallbackUrl = if (resolvedLang == "sl") enUrl else null

        val primaryResult = fetchAndParseUrl(primaryUrl, resolvedLang, nowMs)
        if (primaryResult.isSuccess) return primaryResult

        if (fallbackUrl != null) {
            val fallbackResult = fetchAndParseUrl(fallbackUrl, "en", nowMs)
            if (fallbackResult.isSuccess) return fallbackResult
        }

        return primaryResult
    }

    private fun fetchAndParseUrl(
        url: String,
        lang: String,
        nowMs: Long
    ): Result<CachedSloveniaBulletins> {
        return when (val http = executeGetText(url)) {
            is HttpTextResult.Ok -> {
                val parsed = EawsCaamlv6AvalancheParser.parseCaamlv6Document(
                    caamlJson = http.body,
                    statePrefixFilter = "SI",
                    defaultLanguage = lang
                ).getOrElse { return Result.failure(it) }

                if (parsed.bulletinsByRegion.isEmpty()) {
                    Result.failure(IllegalStateException("Empty ARSO/EAWS Slovenia CAAMLv6 bulletin payload"))
                } else {
                    Result.success(
                        CachedSloveniaBulletins(
                            language = lang,
                            fetchedAtEpochMs = nowMs,
                            bulletinsByRegion = parsed.bulletinsByRegion
                        )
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
                        IllegalStateException("Slovenia avalanche HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Slovenia avalanche response for $url")
                        )
                        body.length > MAX_JSON_CHARS -> HttpTextResult.Error(
                            IllegalStateException("Slovenia avalanche payload exceeds size limit for $url")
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
        File(cacheDir, "avalanche_si_${resolvedLang.lowercase(Locale.ROOT)}.json")

    private fun readDiskCache(resolvedLang: String): CachedSloveniaBulletins? {
        val file = cacheFileFor(resolvedLang)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedSloveniaBulletins.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(resolvedLang: String, entry: CachedSloveniaBulletins) {
        runCatching {
            val file = cacheFileFor(resolvedLang)
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedSloveniaBulletins.serializer(), entry)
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
        private const val CACHE_DIR_NAME = "slovenia_live_cache"
        private const val MAX_JSON_CHARS = 1024 * 1024
    }
}
