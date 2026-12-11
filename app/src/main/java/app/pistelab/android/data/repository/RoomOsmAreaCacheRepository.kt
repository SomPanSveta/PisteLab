package app.pistelab.android.data.repository

import app.pistelab.android.data.local.dao.OsmAreaCacheDao
import app.pistelab.android.data.local.mapper.toDomain
import app.pistelab.android.data.local.mapper.toEntity
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class RoomOsmAreaCacheRepository @Inject constructor(
    private val osmAreaCacheDao: OsmAreaCacheDao
) : OsmAreaCacheRepository {

    override fun observeValidCaches(nowEpochMs: Long): Flow<List<OsmAreaCache>> {
        val minFetchedAt = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        return osmAreaCacheDao.observeValidCaches(minFetchedAt).map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getValidCacheByKey(
        areaKey: String,
        nowEpochMs: Long
    ): OsmAreaCache? {
        val minFetchedAt = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        val entity = osmAreaCacheDao.getCacheByKey(areaKey) ?: return null
        return if (entity.fetchedAtEpochMs >= minFetchedAt) entity.toDomain() else null
    }

    override suspend fun findValidContainingCache(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        nowEpochMs: Long
    ): OsmAreaCache? {
        val minFetchedAt = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        return osmAreaCacheDao.findContainingCache(
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            minFetchedAtEpochMs = minFetchedAt
        )?.toDomain()
    }

    override suspend fun saveCache(entry: OsmAreaCache) {
        osmAreaCacheDao.upsertCache(entry.toEntity())
    }

    override suspend fun purgeExpiredCaches(nowEpochMs: Long) {
        val threshold = nowEpochMs - OsmAreaCacheRepository.CACHE_TTL_MS
        osmAreaCacheDao.deleteExpiredCaches(threshold)
    }
}
