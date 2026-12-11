package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SkiSession
import kotlin.math.floor

/**
 * Pure-Kotlin SI calculator for ski-day time breakdown (`SKIING`, `LIFT`, `QUEUE`, `IDLE`) and
 * overall skiing efficiency percentage.
 *
 * Uses the largest-remainder (Hamilton) rounding method so integer percentages always sum to 100%
 * whenever total tracked duration is positive.
 */
object DayEfficiencyCalculator {

    data class DayEfficiencyBreakdown(
        val skiDurationMs: Long,
        val liftDurationMs: Long,
        val queueDurationMs: Long,
        val idleDurationMs: Long,
        val totalDurationMs: Long,
        val skiFraction: Float,
        val liftFraction: Float,
        val queueFraction: Float,
        val idleFraction: Float,
        val skiPercent: Int,
        val liftPercent: Int,
        val queuePercent: Int,
        val idlePercent: Int
    ) {
        /** Overall active skiing share of the recorded day in `[0..100]`. */
        val efficiencyPercent: Int
            get() = skiPercent
    }

    fun calculate(session: SkiSession): DayEfficiencyBreakdown = calculate(
        skiDurationMs = session.skiDurationMs,
        liftDurationMs = session.liftDurationMs,
        queueDurationMs = session.queueDurationMs,
        idleDurationMs = session.idleDurationMs
    )

    fun calculate(
        skiDurationMs: Long,
        liftDurationMs: Long,
        queueDurationMs: Long,
        idleDurationMs: Long
    ): DayEfficiencyBreakdown {
        val safeSki = skiDurationMs.coerceAtLeast(0L)
        val safeLift = liftDurationMs.coerceAtLeast(0L)
        val safeQueue = queueDurationMs.coerceAtLeast(0L)
        val safeIdle = idleDurationMs.coerceAtLeast(0L)
        val total = safeSki + safeLift + safeQueue + safeIdle

        if (total <= 0L) {
            return DayEfficiencyBreakdown(
                skiDurationMs = 0L,
                liftDurationMs = 0L,
                queueDurationMs = 0L,
                idleDurationMs = 0L,
                totalDurationMs = 0L,
                skiFraction = 0f,
                liftFraction = 0f,
                queueFraction = 0f,
                idleFraction = 0f,
                skiPercent = 0,
                liftPercent = 0,
                queuePercent = 0,
                idlePercent = 0
            )
        }

        val totalDouble = total.toDouble()
        val durations = longArrayOf(safeSki, safeLift, safeQueue, safeIdle)
        val exactPercents = DoubleArray(4) { index ->
            (durations[index].toDouble() / totalDouble) * 100.0
        }
        val floored = IntArray(4) { index ->
            floor(exactPercents[index]).toInt()
        }
        var remainderUnits = 100 - floored.sum()

        if (remainderUnits > 0) {
            val indicesByRemainder = (0..3).sortedWith(
                compareByDescending<Int> { idx -> exactPercents[idx] - floored[idx] }
                    .thenByDescending { idx -> durations[idx] }
                    .thenBy { idx -> idx }
            )
            for (i in 0 until remainderUnits.coerceAtMost(4)) {
                floored[indicesByRemainder[i]] += 1
            }
        }

        return DayEfficiencyBreakdown(
            skiDurationMs = safeSki,
            liftDurationMs = safeLift,
            queueDurationMs = safeQueue,
            idleDurationMs = safeIdle,
            totalDurationMs = total,
            skiFraction = (safeSki.toDouble() / totalDouble).toFloat(),
            liftFraction = (safeLift.toDouble() / totalDouble).toFloat(),
            queueFraction = (safeQueue.toDouble() / totalDouble).toFloat(),
            idleFraction = (safeIdle.toDouble() / totalDouble).toFloat(),
            skiPercent = floored[0],
            liftPercent = floored[1],
            queuePercent = floored[2],
            idlePercent = floored[3]
        )
    }
}
