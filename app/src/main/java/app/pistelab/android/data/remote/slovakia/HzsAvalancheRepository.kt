package app.pistelab.android.data.remote.slovakia

import android.content.Context
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.slovakia.EawsAvalancheRegion
import app.pistelab.android.domain.slovakia.HzsAvalancheParser
import app.pistelab.android.domain.slovakia.HzsAvalancheSnapshot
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
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

data class HzsRegionalBulletinResult(
    val bulletin: RegionalAvalancheBulletin,
    val fetchedAtEpochMs: Long,
    val isStale: Boolean
)

/**
 * Fetches and caches the official daily HZS avalanche bulletin in EAWS CAAML v5 XML format from
 * `https://static.laviny.sk/bulletins/latest/sk.xml` (for Slovak/Czech) and `en.xml` (for all
 * other locales), with automatic cross-language fallback and 1-hour memory + disk cache.
 */
@Singleton
class HzsAvalancheRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val fetchMutex = Mutex()
    private val memoryCache = ConcurrentHashMap<String, HzsAvalancheSnapshot>()

    private val cacheDir: File by lazy {
        File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
    }

    suspend fun getBulletinForRegion(
        region: EawsAvalancheRegion,
        languageTag: String = Locale.getDefault().language,
        forceRefresh: Boolean = false
    ): Result<HzsRegionalBulletinResult> = withContext(ioDispatcher) {
        val snapshotResult = getAllBulletins(
            languageTag = languageTag,
            forceRefresh = forceRefresh
        )
        snapshotResult.mapCatching { snapshot ->
            val bulletin = snapshot.bulletinsByRegion[region.code]
                ?: throw IllegalStateException("No HZS bulletin available for region ${region.code}")
            HzsRegionalBulletinResult(
                bulletin = bulletin,
                fetchedAtEpochMs = snapshot.fetchedAtEpochMs,
                isStale = snapshot.isStale
            )
        }
    }

    suspend fun getAllBulletins(
        languageTag: String = Locale.getDefault().language,
        forceRefresh: Boolean = false
    ): Result<HzsAvalancheSnapshot> = withContext(ioDispatcher) {
        val preferredLang = resolvePreferredFeedLanguage(languageTag)
        val nowMs = System.currentTimeMillis()
        if (!forceRefresh) {
            memoryCache[preferredLang]
                ?.takeIf { nowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.bulletinsByRegion.isNotEmpty() }
                ?.let { return@withContext Result.success(it.copy(isStale = false)) }
        }

        fetchMutex.withLock {
            val lockedNowMs = System.currentTimeMillis()
            if (!forceRefresh) {
                memoryCache[preferredLang]
                    ?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.bulletinsByRegion.isNotEmpty() }
                    ?.let { return@withLock Result.success(it.copy(isStale = false)) }

                val diskFresh = readDiskCache(preferredLang)?.takeIf {
                    lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.bulletinsByRegion.isNotEmpty()
                }
                if (diskFresh != null) {
                    memoryCache[preferredLang] = diskFresh
                    return@withLock Result.success(diskFresh.copy(isStale = false))
                }
            }

            val staleFallback = memoryCache[preferredLang] ?: readDiskCache(preferredLang)
            val fallbackLang = if (preferredLang == LANG_SK) LANG_EN else LANG_SK

            val primaryResult = fetchLanguageXml(preferredLang, lockedNowMs)
            val effectiveResult = if (primaryResult.isSuccess) {
                primaryResult
            } else {
                fetchLanguageXml(fallbackLang, lockedNowMs)
            }

            effectiveResult.fold(
                onSuccess = { snapshot ->
                    memoryCache[preferredLang] = snapshot
                    writeDiskCache(preferredLang, snapshot)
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

    private fun fetchLanguageXml(lang: String, nowMs: Long): Result<HzsAvalancheSnapshot> {
        val url = if (lang == LANG_SK) HZS_BULLETIN_SK_URL else HZS_BULLETIN_EN_URL
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/xml, text/xml, */*")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("HZS HTTP ${response.code}"))
                }
                val xml = response.body?.string()
                if (xml.isNullOrBlank()) {
                    return Result.failure(IllegalStateException("Empty HZS XML body"))
                }
                if (xml.length > MAX_XML_CHARS) {
                    return Result.failure(IllegalStateException("HZS XML exceeds size limit"))
                }
                HzsAvalancheParser.parseCaamlXml(
                    rawXml = xml,
                    fallbackLanguage = lang,
                    fetchedAtEpochMs = nowMs
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun cacheFileFor(lang: String): File = File(cacheDir, "hzs_bulletin_$lang.json")

    private fun readDiskCache(lang: String): HzsAvalancheSnapshot? {
        val file = cacheFileFor(lang)
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(HzsAvalancheSnapshot.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(lang: String, snapshot: HzsAvalancheSnapshot) {
        runCatching {
            val file = cacheFileFor(lang)
            val payload = json.encodeToString(HzsAvalancheSnapshot.serializer(), snapshot)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val HZS_BULLETIN_SK_URL = "https://static.laviny.sk/bulletins/latest/sk.xml"
        const val HZS_BULLETIN_EN_URL = "https://static.laviny.sk/bulletins/latest/en.xml"
        const val HZS_PORTAL_URL = "https://www.laviny.sk/"
        const val CACHE_TTL_MS = 60L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "slovakia_live_cache"
        private const val MAX_XML_CHARS = 1024 * 1024
        private const val LANG_SK = "sk"
        private const val LANG_EN = "en"

        fun resolvePreferredFeedLanguage(languageTag: String?): String {
            val norm = languageTag?.trim()?.lowercase(Locale.ROOT)?.take(2).orEmpty()
            return if (norm == "sk" || norm == "cs") LANG_SK else LANG_EN
        }
    }
}
