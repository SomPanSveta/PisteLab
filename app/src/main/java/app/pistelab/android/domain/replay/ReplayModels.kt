package app.pistelab.android.domain.replay

import app.pistelab.android.domain.model.ActivityState

/**
 * Available interactive replay speed multipliers.
 */
enum class ReplayPlaybackSpeed(
    val multiplier: Float,
    val label: String
) {
    X1(multiplier = 1f, label = "1x"),
    X2(multiplier = 2f, label = "2x"),
    X4(multiplier = 4f, label = "4x"),
    X8(multiplier = 8f, label = "8x"),
    X16(multiplier = 16f, label = "16x");

    fun next(): ReplayPlaybackSpeed {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

/**
 * Camera follow framing target computed purely from track geometry and replay mode.
 */
data class ReplayCameraTarget(
    val latitude: Double,
    val longitude: Double,
    val bearingDeg: Double,
    val pitchDeg: Double,
    val zoom: Double
)

/**
 * Precomputed sample vertex along a replay timeline (strictly SI units).
 */
data class ReplaySamplePoint(
    val normalizedProgress: Float,
    val elapsedMs: Long,
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double,
    val speedMps: Float,
    val headingDeg: Float,
    val lateralG: Float?,
    val heartRateBpm: Int?,
    val cumulativeVerticalDropMeters: Double,
    val cumulativeDistanceMeters: Double,
    val activityState: ActivityState
)

/**
 * Interpolated snapshot at an arbitrary playback progress `0f..1f` (strictly SI units).
 */
data class ReplayFrame(
    val progress: Float,
    val elapsedMs: Long,
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double,
    val speedMps: Float,
    val headingDeg: Float,
    val lateralG: Float?,
    val heartRateBpm: Int?,
    val cumulativeVerticalDropMeters: Double,
    val cumulativeDistanceMeters: Double,
    val activityState: ActivityState,
    val activeTrailIndex: Int,
    val cameraTarget: ReplayCameraTarget
)

/**
 * Normalized, immutable replay timeline built from either a full ski day or an individual run.
 */
data class ReplayTimeline(
    val samples: List<ReplaySamplePoint>,
    val totalDurationMs: Long,
    val effectiveBaseDurationMs: Long,
    val totalDistanceMeters: Double,
    val totalVerticalDropMeters: Double,
    val maxSpeedMps: Float,
    val maxAltitudeMeters: Double,
    val minAltitudeMeters: Double,
    val hasLateralG: Boolean,
    val hasHeartRate: Boolean,
    val isSingleRun: Boolean
) {
    val isEmpty: Boolean
        get() = samples.isEmpty()

    val isPlayable: Boolean
        get() = samples.size >= 2
}
