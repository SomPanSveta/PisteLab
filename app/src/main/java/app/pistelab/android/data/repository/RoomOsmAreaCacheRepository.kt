package app.pistelab.android.data.repository

import app.pistelab.android.data.local.dao.OsmAreaCacheDao
import app.pistelab.android.data.local.mapper.toDomain
import app.pistelab.android.data.local.mapper.toEntity
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

@Singleton
class RoomOsmAreaCacheRepository @Inject constructor(
    private val osmAreaCacheDao: OsmAreaCacheDao
) : OsmAreaCacheRepository {

    private val memoryCache = ConcurrentHashMap<String, OsmAreaCache>()

    override fun observeValidCaches(nowEpochMs: Long): Flow<List<OsmAreaCache>> {
        val minFetchedAt = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        return osmAreaCacheDao.observeValidCaches(minFetchedAt)
            .map { entities -> entities.map { it.toDomain() } }
            .onEach { validEntries ->
                memoryCache.entries.removeIf { (_, value) -> value.fetchedAtEpochMs < minFetchedAt }
                for (entry in validEntries) {
                    rememberEntry(entry)
                }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    override suspend fun getValidCacheByKey(
        areaKey: String,
        nowEpochMs: Long
    ): OsmAreaCache? {
        val minFetchedAt = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        memoryCache[areaKey]?.let { cached ->
            if (cached.fetchedAtEpochMs >= minFetchedAt) return cached
            memoryCache.remove(areaKey, cached)
        }
        return withContext(Dispatchers.IO) {
            val entity = osmAreaCacheDao.getCacheByKey(areaKey) ?: return@withContext null
            if (entity.fetchedAtEpochMs >= minFetchedAt) {
                entity.toDomain().also { rememberEntry(it) }
            } else {
                null
            }
        }
    }

    override suspend fun findValidContainingCache(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        nowEpochMs: Long
    ): OsmAreaCache? {
        val minFetchedAt = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        val inMemoryMatch = memoryCache.values
            .asSequence()
            .filter { entry ->
                entry.fetchedAtEpochMs >= minFetchedAt &&
                    entry.minLat <= minLat &&
                    entry.maxLat >= maxLat &&
                    entry.minLon <= minLon &&
                    entry.maxLon >= maxLon
            }
            .maxByOrNull { it.fetchedAtEpochMs }
        if (inMemoryMatch != null) {
            return inMemoryMatch
        }

        return withContext(Dispatchers.IO) {
            osmAreaCacheDao.findContainingCache(
                minLat = minLat,
                maxLat = maxLat,
                minLon = minLon,
                maxLon = maxLon,
                minFetchedAtEpochMs = minFetchedAt
            )?.toDomain()?.also { rememberEntry(it) }
        }
    }

    override suspend fun saveCache(entry: OsmAreaCache) {
        withContext(Dispatchers.IO) {
            osmAreaCacheDao.upsertCache(entry.toEntity())
        }
        rememberEntry(entry)
    }

    override suspend fun purgeExpiredCaches(nowEpochMs: Long) {
        val threshold = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        memoryCache.entries.removeIf { (_, value) -> value.fetchedAtEpochMs < threshold }
        withContext(Dispatchers.IO) {
            osmAreaCacheDao.deleteExpiredCaches(threshold)
        }
    }

    private fun rememberEntry(entry: OsmAreaCache) {
        memoryCache[entry.areaKey] = entry
        if (memoryCache.size > MAX_CACHED_AREAS) {
            val oldest = memoryCache.values.minByOrNull { it.fetchedAtEpochMs }
            if (oldest != null && oldest.areaKey != entry.areaKey) {
                memoryCache.remove(oldest.areaKey, oldest)
            }
        }
    }

    companion object {
        private const val MAX_CACHED_AREAS = 24
    }
}
