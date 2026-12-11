package app.pistelab.android.domain.engine

import kotlin.math.abs

enum class AvalancheSlopeTier {
    NORMAL,
    CAUTION_30_TO_35,
    CRITICAL_OVER_35
}

/**
 * Pure-Kotlin avalanche terrain slope classifier and VAM (Velocità Ascensionale Media, vertical
 * ascent speed in meters per hour) calculator for Skialp / Freeride mode (`SkiMode.SKITOUR`).
 */
object AvalancheSlopeClassifier {

    const val CAUTION_SLOPE_THRESHOLD_DEG = 30.0f
    const val CRITICAL_SLOPE_THRESHOLD_DEG = 35.0f
    private const val MS_PER_HOUR = 3_600_000.0
    private const val SEC_PER_HOUR = 3_600.0

    fun classify(slopeDeg: Float): AvalancheSlopeTier {
        if (!slopeDeg.isFinite()) return AvalancheSlopeTier.NORMAL
        val absSlope = abs(slopeDeg)
        return when {
            absSlope > CRITICAL_SLOPE_THRESHOLD_DEG -> AvalancheSlopeTier.CRITICAL_OVER_35
            absSlope >= CAUTION_SLOPE_THRESHOLD_DEG -> AvalancheSlopeTier.CAUTION_30_TO_35
            else -> AvalancheSlopeTier.NORMAL
        }
    }

    fun computeVamMetersPerHour(
        elevationGainMeters: Double,
        durationMs: Long
    ): Double {
        if (elevationGainMeters <= 0.0 || durationMs <= 0L) return 0.0
        val hours = durationMs.toDouble() / MS_PER_HOUR
        return (elevationGainMeters / hours).coerceIn(0.0, 4_000.0)
    }

    fun computeInstantVamMetersPerHour(verticalSpeedMps: Float): Double {
        if (!verticalSpeedMps.isFinite() || verticalSpeedMps <= 0.03f) return 0.0
        return (verticalSpeedMps.toDouble() * SEC_PER_HOUR).coerceIn(0.0, 4_000.0)
    }
}
