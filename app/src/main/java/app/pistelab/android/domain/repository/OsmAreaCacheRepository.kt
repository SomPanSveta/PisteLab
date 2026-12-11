package app.pistelab.android.domain.repository

import app.pistelab.android.domain.model.OsmAreaCache
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface OsmAreaCacheRepository {

    fun observeValidCaches(nowEpochMs: Long): Flow<List<OsmAreaCache>> = emptyFlow()

    suspend fun getValidCacheByKey(
        areaKey: String,
        nowEpochMs: Long
    ): OsmAreaCache?

    suspend fun findValidContainingCache(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        nowEpochMs: Long
    ): OsmAreaCache?

    suspend fun saveCache(entry: OsmAreaCache)

    suspend fun purgeExpiredCaches(nowEpochMs: Long)

    companion object {
        const val CACHE_TTL_MS: Long = 30L * 24L * 60L * 60L * 1_000L
    }
}
