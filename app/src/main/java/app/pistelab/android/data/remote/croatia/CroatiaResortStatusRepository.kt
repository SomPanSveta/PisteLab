package app.pistelab.android.data.remote.croatia

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.croatia.CroatianLiveFeedParser
import app.pistelab.android.domain.croatia.CroatianResortCatalog
import app.pistelab.android.domain.croatia.CroatianResortKey
import app.pistelab.android.domain.croatia.CroatianResortLiveSnapshot
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches and caches live lift, slope, and snow-depth operational status for all 6 verified
 * Croatian ski resorts via a single batch HTTP request to:
 * `https://www.skiresort.info/livedatalist.json?uids=3946,5060,11367,3952,11365,2257`
 *
 * Uses a 15-minute memory + disk cache (`cacheDir/croatia_live_cache/skiresort_hr_batch.json`)
 * so opening any Croatian resort is instant and costs only 1 HTTP request across all 6 resorts,
 * with graceful stale-cache fallback on network outage without poisoning the cache.
 */
@Singleton
class CroatiaResortStatusRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val batchUrl: String,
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
        batchUrl = CroatianResortCatalog.BATCH_LIVEDATA_URL,
        cacheDirProvider = { File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() } },
        nowProvider = { System.currentTimeMillis() }
    )

    @VisibleForTesting
    internal constructor(
        baseOkHttpClient: OkHttpClient,
        json: Json,
        ioDispatcher: CoroutineDispatcher,
        batchUrl: String,
        cacheDir: File,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        batchUrl = batchUrl,
        cacheDirProvider = { cacheDir.apply { mkdirs() } },
        nowProvider = nowProvider
    )

    @Serializable
    private data class CachedBatchEntry(
        val fetchedAtEpochMs: Long,
        val resortsByUid: Map<Int, CroatianResortLiveSnapshot> = emptyMap()
    )

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val batchMutex = Mutex()

    @Volatile
    private var memoryCache: CachedBatchEntry? = null

    private val cacheDir: File by lazy { cacheDirProvider() }

    /**
     * Returns the canonical SI [ResortLiveStatusSnapshot] for [key] backed by the cached
     * 6-resort batch feed.
     */
    suspend fun getStatus(
        key: CroatianResortKey,
        forceRefresh: Boolean = false
    ): Result<ResortLiveStatusSnapshot> = withContext(ioDispatcher) {
        val preset = CroatianResortCatalog.findByKey(key)
        getBatch(forceRefresh = forceRefresh).map { (entry, isStale) ->
            val snapshot = entry.resortsByUid[key.skiresortUid]
            snapshot?.toResortLiveStatusSnapshot(
                centerLatitude = preset?.latitude,
                centerLongitude = preset?.longitude,
                isStaleFromCache = isStale
            ) ?: ResortLiveStatusSnapshot(
                resortName = preset?.name ?: key.canonicalName,
                fetchedAtEpochMs = entry.fetchedAtEpochMs,
                providerName = key.providerName,
                isLiveOperatorFeed = false,
                openLiftsCount = 0,
                totalLiftsCount = 0,
                openPistesCount = 0,
                totalPistesCount = 0,
                isStaleFromCache = isStale,
                centerLatitude = preset?.latitude,
                centerLongitude = preset?.longitude,
                attributionText = key.providerName
            )
        }
    }

    /**
     * Returns the rich [CroatianResortLiveSnapshot] (including exact open/total slope kilometers,
     * operating status enum, snow quality label, and last snowfall label) for [key].
     */
    suspend fun getLiveSnapshot(
        key: CroatianResortKey,
        forceRefresh: Boolean = false
    ): Result<CroatianResortLiveSnapshot> = withContext(ioDispatcher) {
        getBatch(forceRefresh = forceRefresh).mapCatching { (entry, _) ->
            entry.resortsByUid[key.skiresortUid]
                ?: throw IllegalStateException("Croatian resort ${key.canonicalName} (uid=${key.skiresortUid}) missing from batch feed")
        }
    }

    /**
     * Returns all parsed Croatian resorts from the single batch feed, keyed by SkiResort.info UID.
     */
    suspend fun getAllResorts(
        forceRefresh: Boolean = false
    ): Result<Map<Int, CroatianResortLiveSnapshot>> = withContext(ioDispatcher) {
        getBatch(forceRefresh = forceRefresh).map { (entry, _) -> entry.resortsByUid }
    }

    private suspend fun getBatch(
        forceRefresh: Boolean
    ): Result<Pair<CachedBatchEntry, Boolean>> {
        val nowMs = nowProvider()
        if (!forceRefresh) {
            memoryCache
                ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, nowMs) && it.resortsByUid.isNotEmpty() }
                ?.let { return Result.success(it to false) }
        }

        return batchMutex.withLock {
            val lockedNowMs = nowProvider()
            if (!forceRefresh) {
                memoryCache
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.resortsByUid.isNotEmpty() }
                    ?.let { return@withLock Result.success(it to false) }

                val diskFresh = readDiskCache()
                    ?.takeIf { isCacheFresh(it.fetchedAtEpochMs, lockedNowMs) && it.resortsByUid.isNotEmpty() }
                if (diskFresh != null) {
                    memoryCache = diskFresh
                    return@withLock Result.success(diskFresh to false)
                }
            }

            val staleFallback = memoryCache ?: readDiskCache()
            val fetched = when (val http = executeGetText(batchUrl)) {
                is HttpTextResult.Ok -> CroatianLiveFeedParser.parseBatchJson(
                    rawJson = http.body,
                    fetchedAtEpochMs = lockedNowMs
                )
                is HttpTextResult.Error -> Result.failure(http.error)
            }

            fetched.fold(
                onSuccess = { byUid ->
                    val entry = CachedBatchEntry(
                        fetchedAtEpochMs = lockedNowMs,
                        resortsByUid = byUid
                    )
                    memoryCache = entry
                    writeDiskCache(entry)
                    Result.success(entry to false)
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.resortsByUid.isNotEmpty()) {
                        Result.success(staleFallback to true)
                    } else {
                        Result.failure(err)
                    }
                }
            )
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
                        IllegalStateException("Croatia resort status HTTP ${response.code} for $url")
                    )
                } else {
                    val body = response.body?.string()
                    when {
                        body.isNullOrBlank() -> HttpTextResult.Error(
                            IllegalStateException("Empty Croatia resort status response for $url")
                        )
                        body.length > MAX_JSON_CHARS -> HttpTextResult.Error(
                            IllegalStateException("Croatia resort status payload exceeds size limit")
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

    private fun cacheFile(): File = File(cacheDir, "skiresort_hr_batch.json")

    private fun readDiskCache(): CachedBatchEntry? {
        val file = cacheFile()
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(CachedBatchEntry.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(entry: CachedBatchEntry) {
        runCatching {
            val file = cacheFile()
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(CachedBatchEntry.serializer(), entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        const val CACHE_TTL_MS = 15L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "croatia_live_cache"
        private const val MAX_JSON_CHARS = 1024 * 1024
    }
}
