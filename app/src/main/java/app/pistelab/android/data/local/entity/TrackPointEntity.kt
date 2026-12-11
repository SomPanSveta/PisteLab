package app.pistelab.android.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "track_points",
    foreignKeys = [
        ForeignKey(
            entity = SkiSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["timestampEpochMs"]),
        Index(value = ["sessionId", "timestampEpochMs"])
    ]
)
data class TrackPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val gpsAltitudeMeters: Double,
    val fusedAltitudeMeters: Double,
    val horizontalAccuracyMeters: Float,
    val speedMps: Float,
    val bearingDeg: Float,
    val pressureHpa: Float? = null,
    val verticalSpeedMps: Float,
    val slopeDeg: Float,
    val lateralG: Float? = null,
    val rawState: String,
    val segmentId: String? = null,
    val heartRateBpm: Int? = null
)
