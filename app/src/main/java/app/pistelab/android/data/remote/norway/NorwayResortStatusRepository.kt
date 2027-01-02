package app.pistelab.android.data.remote.norway

import android.content.Context
import androidx.annotation.VisibleForTesting
import app.pistelab.android.data.remote.common.CachedBatchHttpLoader
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.norway.NorwegianLiveFeedParser
import app.pistelab.android.domain.norway.NorwegianResortCatalog
import app.pistelab.android.domain.norway.NorwegianResortKey
import app.pistelab.android.domain.norway.NorwegianResortLiveSnapshot
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Fetches and caches live lift, slope, and snow-depth operational status for all 20 verified
 * Norwegian ski resorts via a single batch HTTP request (`skiresort.info/livedatalist.json`),
 * backed by [CachedBatchHttpLoader].
 */
@Singleton
class NorwayResortStatusRepository private constructor(
    baseOkHttpClient: OkHttpClient,
    json: Json,
    ioDispatcher: CoroutineDispatcher,
    batchUrl: String,
    cacheDirProvider: () -> File,
    nowProvider: () -> Long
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
        batchUrl = NorwegianResortCatalog.BATCH_LIVEDATA_URL,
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
        val resortsByUid: Map<Int, NorwegianResortLiveSnapshot> = emptyMap()
    )

    private val loader = CachedBatchHttpLoader(
        baseOkHttpClient = baseOkHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        url = batchUrl,
        cacheFileProvider = { File(cacheDirProvider(), "skiresort_no_batch.json") },
        entrySerializer = CachedBatchEntry.serializer(),
        cacheTtlMs = CACHE_TTL_MS,
        maxChars = MAX_JSON_CHARS,
        sourceLabel = "Norway resort status",
        nowProvider = nowProvider,
        extractFetchedAt = { it.fetchedAtEpochMs },
        isNonEmpty = { it.resortsByUid.isNotEmpty() },
        parseAndBuildEntry = { body, fetchedAtMs ->
            NorwegianLiveFeedParser.parseBatchJson(body, fetchedAtMs).map { byUid ->
                CachedBatchEntry(fetchedAtEpochMs = fetchedAtMs, resortsByUid = byUid)
            }
        }
    )

    suspend fun getCachedStatus(
        key: NorwegianResortKey
    ): ResortLiveStatusSnapshot? {
        val (entry, isStale) = loader.getCached() ?: return null
        val preset = NorwegianResortCatalog.findByKey(key)
        return entry.resortsByUid[key.skiresortUid]?.toResortLiveStatusSnapshot(
            centerLatitude = preset?.latitude,
            centerLongitude = preset?.longitude,
            isStaleFromCache = isStale
        )
    }

    suspend fun getStatus(
        key: NorwegianResortKey,
        forceRefresh: Boolean = false
    ): Result<ResortLiveStatusSnapshot> {
        val preset = NorwegianResortCatalog.findByKey(key)
        return loader.getOrFetch(forceRefresh).map { (entry, isStale) ->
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

    suspend fun getAllResorts(
        forceRefresh: Boolean = false
    ): Result<Map<Int, NorwegianResortLiveSnapshot>> =
        loader.getOrFetch(forceRefresh).map { (entry, _) -> entry.resortsByUid }

    companion object {
        const val CACHE_TTL_MS = 15L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "norway_live_cache"
        private const val MAX_JSON_CHARS = 1024 * 1024
    }
}
