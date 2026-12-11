package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiSession
import kotlin.math.roundToInt

data class GearUsageSummary(
    val gear: SkiGear,
    val totalSkiDistanceMeters: Double,
    val totalSkiDaysCount: Int,
    val distanceSinceServiceMeters: Double,
    val remainingBeforeServiceMeters: Double,
    val wearFraction: Float,
    val wearPercent: Int,
    val isServiceSoon: Boolean,
    val isServiceDue: Boolean
)

/**
 * Pure-Kotlin calculator computing cumulative ski distance and wax/edge service wear for each
 * [SkiGear] item from completed [SkiSession] records (`0` `android.*` imports, strictly SI meters).
 */
object GearServiceCalculator {

    private const val SERVICE_SOON_THRESHOLD_FRACTION = 0.85f

    fun summarizeAll(
        gearList: List<SkiGear>,
        sessions: List<SkiSession>
    ): List<GearUsageSummary> {
        val completedSessions = sessions.filter { !it.isRecording }
        return gearList.map { gear ->
            summarizeSingle(gear = gear, completedSessions = completedSessions)
        }
    }

    fun summarizeSingle(
        gear: SkiGear,
        completedSessions: List<SkiSession>
    ): GearUsageSummary {
        val matching = completedSessions.filter { !it.isRecording && it.gearId == gear.id }
        val totalMeters = matching.sumOf { it.skiDistanceMeters.coerceAtLeast(0.0) }
        val sinceServiceMeters = matching
            .filter { session ->
                val effectiveTime = session.trimStartTimeMs ?: session.startTimeEpochMs
                effectiveTime >= gear.lastServicedAtEpochMs
            }
            .sumOf { it.skiDistanceMeters.coerceAtLeast(0.0) }

        val safeInterval = gear.serviceIntervalMeters.coerceAtLeast(SkiGear.MIN_SERVICE_INTERVAL_METERS)
        val rawFraction = (sinceServiceMeters / safeInterval).toFloat().coerceAtLeast(0f)
        val remainingMeters = (safeInterval - sinceServiceMeters).coerceAtLeast(0.0)
        val isDue = sinceServiceMeters >= safeInterval
        val isSoon = !isDue && rawFraction >= SERVICE_SOON_THRESHOLD_FRACTION

        return GearUsageSummary(
            gear = gear,
            totalSkiDistanceMeters = totalMeters,
            totalSkiDaysCount = matching.size,
            distanceSinceServiceMeters = sinceServiceMeters,
            remainingBeforeServiceMeters = remainingMeters,
            wearFraction = rawFraction.coerceIn(0f, 1f),
            wearPercent = (rawFraction * 100f).roundToInt().coerceAtLeast(0),
            isServiceSoon = isSoon,
            isServiceDue = isDue
        )
    }
}
