package app.pistelab.android.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "session_segments",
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
        Index(value = ["osmFeatureId"])
    ]
)
data class SessionSegmentEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val orderIndex: Int,
    val runNumber: Int? = null,
    val type: String,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val pausedDurationMs: Long = 0L,
    val distanceMeters: Double,
    val startAltitudeMeters: Double? = null,
    val endAltitudeMeters: Double? = null,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val maxSpeedMps: Float,
    val avgSpeedMps: Float,
    val maxSlopeDeg: Float,
    val avgSlopeDeg: Float,

    // OpenStreetMap map-matching metadata (raw OSM difficulty tags only)
    val osmFeatureId: String? = null,
    val featureName: String? = null,
    val pisteDifficulty: String? = null,

    // IMU turn technique aggregation over the run
    val turnCount: Int? = null,
    val leftTurnCount: Int? = null,
    val rightTurnCount: Int? = null,
    val maxLateralG: Float? = null,
    val avgTurnDurationSec: Float? = null,
    val turnSymmetryPct: Float? = null
)
