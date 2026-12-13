package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import kotlin.math.max
import kotlin.math.min

/**
 * Immutable real-time metrics for the currently active `SKIING` descent.
 * Strictly SI units (`m`, `m/s`, `ms`), zero `android.*` imports.
 */
data class LiveCurrentRunStats(
    val isActive: Boolean = false,
    val verticalDropMeters: Double = 0.0,
    val distanceMeters: Double = 0.0,
    val maxSpeedMps: Float = 0f,
    val durationMs: Long = 0L,
    val isNewSessionMaxSpeed: Boolean = false,
    val isNewSessionBestVertical: Boolean = false,
    val speedDeltaVsSessionBestMps: Float? = null,
    val verticalDeltaVsSessionBestMeters: Double? = null
)

/**
 * Pure-Kotlin stateful tracker for the skier's currently active `SKIING` descent.
 *
 * Accumulates real-time vertical drop (`m`), distance (`m`), max speed (`m/s`), and net skiing
 * duration (`ms`), compares live metrics against today's previously completed runs to flag
 * new session bests (`isNewSessionMaxSpeed`, `isNewSessionBestVertical`), and resets cleanly
 * when the skier finishes the run and enters `LIFT`, `QUEUE`, `SKINNING`, or prolonged `IDLE`.
 */
class LiveCurrentRunTracker(
    private val config: Config = Config()
) {

    data class Config(
        val idleResetDelayMs: Long = 20_000L,
        val minValidRunDropMeters: Double = 25.0,
        val minValidRunDistanceMeters: Double = 150.0,
        val maxStepGapMs: Long = 15_000L,
        val speedBeatEpsilonMps: Float = 0.05f,
        val verticalBeatEpsilonMeters: Double = 1.0
    )

    private var runActive: Boolean = false
    private var runPeakAltitudeMeters: Double = 0.0
    private var runMinAltitudeMeters: Double = 0.0
    private var runDistanceMeters: Double = 0.0
    private var runMaxSpeedMps: Float = 0f
    private var runDurationMs: Long = 0L
    private var lastSkiTimestampEpochMs: Long? = null
    private var idleEnteredAtEpochMs: Long? = null

    private var sessionBestMaxSpeedMps: Float = 0f
    private var sessionBestVerticalDropMeters: Double = 0.0

    val currentStats: LiveCurrentRunStats?
        get() = if (runActive) buildCurrentStats() else null

    /**
     * Seeds today's previously completed session bests (for example when resuming a recovered
     * session after an OS process restart).
     */
    fun seedSessionBests(
        bestMaxSpeedMps: Float,
        bestVerticalDropMeters: Double
    ) {
        sessionBestMaxSpeedMps = max(sessionBestMaxSpeedMps, bestMaxSpeedMps.coerceAtLeast(0f))
        sessionBestVerticalDropMeters = max(
            sessionBestVerticalDropMeters,
            bestVerticalDropMeters.coerceAtLeast(0.0)
        )
    }

    /**
     * Processes the next live telemetry fix and returns the active [LiveCurrentRunStats] while
     * skiing (or during a brief mid-run micro-pause), or `null` once the run has finished and reset.
     */
    fun processSample(
        timestampEpochMs: Long,
        altitudeMeters: Double,
        speedMps: Float,
        stepDistanceMeters: Double,
        segmentType: SegmentType,
        stepDurationMs: Long? = null
    ): LiveCurrentRunStats? {
        val safeAlt = if (altitudeMeters.isFinite()) altitudeMeters else 0.0
        val safeSpeed = if (speedMps.isFinite()) speedMps.coerceAtLeast(0f) else 0f
        val safeStepDist = if (stepDistanceMeters.isFinite()) stepDistanceMeters.coerceAtLeast(0.0) else 0.0

        if (segmentType == SegmentType.SKIING) {
            if (!runActive) {
                runActive = true
                runPeakAltitudeMeters = safeAlt
                runMinAltitudeMeters = safeAlt
                runDistanceMeters = safeStepDist
                runMaxSpeedMps = safeSpeed
                runDurationMs = (stepDurationMs ?: 0L).coerceIn(0L, config.maxStepGapMs)
            } else {
                runPeakAltitudeMeters = max(runPeakAltitudeMeters, safeAlt)
                runMinAltitudeMeters = min(runMinAltitudeMeters, safeAlt)
                runDistanceMeters += safeStepDist
                runMaxSpeedMps = max(runMaxSpeedMps, safeSpeed)
                val dt = stepDurationMs ?: lastSkiTimestampEpochMs?.let { prevTs ->
                    (timestampEpochMs - prevTs).coerceIn(0L, config.maxStepGapMs)
                } ?: 0L
                runDurationMs += dt.coerceIn(0L, config.maxStepGapMs)
            }
            lastSkiTimestampEpochMs = timestampEpochMs
            idleEnteredAtEpochMs = null
            return buildCurrentStats()
        }

        if (!runActive) {
            return null
        }

        val shouldFinishAndReset = when (segmentType) {
            SegmentType.SKIING -> false
            SegmentType.LIFT, SegmentType.QUEUE, SegmentType.SKINNING -> true
            SegmentType.IDLE -> {
                if (config.idleResetDelayMs <= 0L) {
                    true
                } else {
                    val entered = idleEnteredAtEpochMs
                    if (entered == null) {
                        idleEnteredAtEpochMs = timestampEpochMs
                        false
                    } else {
                        (timestampEpochMs - entered) >= config.idleResetDelayMs
                    }
                }
            }
        }

        if (shouldFinishAndReset) {
            finishCurrentRunAndReset()
            return null
        }

        // During a brief mid-run micro-pause (< idleResetDelayMs), preserve stats without growing duration
        lastSkiTimestampEpochMs = null
        return buildCurrentStats()
    }

    /** Explicitly commits the active run into session bests (if valid) and resets active run state. */
    fun finishCurrentRunAndReset() {
        if (runActive) {
            val dropMeters = (runPeakAltitudeMeters - runMinAltitudeMeters).coerceAtLeast(0.0)
            val isValidRun = dropMeters >= config.minValidRunDropMeters &&
                runDistanceMeters >= config.minValidRunDistanceMeters
            if (isValidRun) {
                sessionBestMaxSpeedMps = max(sessionBestMaxSpeedMps, runMaxSpeedMps)
                sessionBestVerticalDropMeters = max(sessionBestVerticalDropMeters, dropMeters)
            }
        }
        clearActiveRunOnly()
    }

    /** Resets both active run metrics and today's session best baselines (call on new session). */
    fun reset() {
        clearActiveRunOnly()
        sessionBestMaxSpeedMps = 0f
        sessionBestVerticalDropMeters = 0.0
    }

    private fun clearActiveRunOnly() {
        runActive = false
        runPeakAltitudeMeters = 0.0
        runMinAltitudeMeters = 0.0
        runDistanceMeters = 0.0
        runMaxSpeedMps = 0f
        runDurationMs = 0L
        lastSkiTimestampEpochMs = null
        idleEnteredAtEpochMs = null
    }

    private fun buildCurrentStats(): LiveCurrentRunStats {
        val dropMeters = (runPeakAltitudeMeters - runMinAltitudeMeters).coerceAtLeast(0.0)
        val hasPriorSpeedBest = sessionBestMaxSpeedMps > 0f
        val hasPriorVerticalBest = sessionBestVerticalDropMeters > 0.0

        val speedDelta = if (hasPriorSpeedBest) {
            runMaxSpeedMps - sessionBestMaxSpeedMps
        } else {
            null
        }
        val verticalDelta = if (hasPriorVerticalBest) {
            dropMeters - sessionBestVerticalDropMeters
        } else {
            null
        }

        val isNewMaxSpeed = hasPriorSpeedBest &&
            runMaxSpeedMps > sessionBestMaxSpeedMps + config.speedBeatEpsilonMps
        val isNewBestVertical = hasPriorVerticalBest &&
            dropMeters > sessionBestVerticalDropMeters + config.verticalBeatEpsilonMeters

        return LiveCurrentRunStats(
            isActive = true,
            verticalDropMeters = dropMeters,
            distanceMeters = runDistanceMeters,
            maxSpeedMps = runMaxSpeedMps,
            durationMs = runDurationMs,
            isNewSessionMaxSpeed = isNewMaxSpeed,
            isNewSessionBestVertical = isNewBestVertical,
            speedDeltaVsSessionBestMps = speedDelta,
            verticalDeltaVsSessionBestMeters = verticalDelta
        )
    }
}
