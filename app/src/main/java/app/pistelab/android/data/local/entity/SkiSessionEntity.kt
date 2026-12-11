package app.pistelab.android.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ski_sessions",
    indices = [
        Index(value = ["startTimeEpochMs"]),
        Index(value = ["isRecording"])
    ]
)
data class SkiSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val resortName: String? = null,
    val mode: String = "ALPINE",
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long? = null,
    val isRecording: Boolean,

    // Time and distance metrics (SI: meters, milliseconds)
    val skiDistanceMeters: Double = 0.0,
    val liftDistanceMeters: Double = 0.0,
    val totalDescentMeters: Double = 0.0,
    val totalAscentMeters: Double = 0.0,
    val skiDurationMs: Long = 0L,
    val liftDurationMs: Long = 0L,
    val queueDurationMs: Long = 0L,
    val idleDurationMs: Long = 0L,

    // Speed, altitude, slope, and dynamics (SI: m/s, meters, degrees, G)
    val maxSpeedMps: Float = 0f,
    val avgSkiSpeedMps: Float = 0f,
    val maxAltitudeMeters: Double = 0.0,
    val minAltitudeMeters: Double = 0.0,
    val maxSlopeDeg: Float = 0f,
    val avgSlopeDeg: Float = 0f,
    val maxLateralG: Float? = null,
    val totalTurns: Int? = null,
    val runCount: Int = 0,

    // Weather and snow context (SI: °C, m/s, WMO weather code, raw snow tag)
    val peakTempC: Float? = null,
    val valleyTempC: Float? = null,
    val windSpeedMps: Float? = null,
    val weatherCode: Int? = null,
    val snowConditionTag: String? = null,

    // Ski distance breakdown by OSM difficulty (SI: meters)
    val easyDistanceMeters: Double = 0.0,
    val intermediateDistanceMeters: Double = 0.0,
    val advancedDistanceMeters: Double = 0.0,
    val freerideDistanceMeters: Double = 0.0,

    // External integrations and non-destructive trim bounds
    val stravaActivityId: Long? = null,
    val gearId: String? = null,
    val trimStartTimeMs: Long? = null,
    val trimEndTimeMs: Long? = null,
    val suggestedTrimEndTimeMs: Long? = null
)
