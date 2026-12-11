package app.pistelab.android.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import app.pistelab.android.data.local.entity.OsmAreaCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OsmAreaCacheDao {

    @Upsert
    suspend fun upsertCache(entry: OsmAreaCacheEntity)

    @Query("SELECT * FROM osm_area_cache WHERE areaKey = :areaKey LIMIT 1")
    suspend fun getCacheByKey(areaKey: String): OsmAreaCacheEntity?

    @Query("SELECT * FROM osm_area_cache WHERE fetchedAtEpochMs >= :minFetchedAtEpochMs ORDER BY fetchedAtEpochMs DESC LIMIT 24")
    fun observeValidCaches(minFetchedAtEpochMs: Long): Flow<List<OsmAreaCacheEntity>>

    @Query(
        """
        SELECT * FROM osm_area_cache
        WHERE minLat <= :minLat
          AND maxLat >= :maxLat
          AND minLon <= :minLon
          AND maxLon >= :maxLon
          AND fetchedAtEpochMs >= :minFetchedAtEpochMs
        ORDER BY fetchedAtEpochMs DESC
        LIMIT 1
        """
    )
    suspend fun findContainingCache(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        minFetchedAtEpochMs: Long
    ): OsmAreaCacheEntity?

    @Query("DELETE FROM osm_area_cache WHERE fetchedAtEpochMs < :olderThanEpochMs")
    suspend fun deleteExpiredCaches(olderThanEpochMs: Long)

    @Query("DELETE FROM osm_area_cache")
    suspend fun clearAll()
}
