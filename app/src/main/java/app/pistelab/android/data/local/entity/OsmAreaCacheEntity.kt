package app.pistelab.android.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "osm_area_cache")
data class OsmAreaCacheEntity(
    @PrimaryKey val areaKey: String,
    val fetchedAtEpochMs: Long,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val geoJsonPayload: String
)
