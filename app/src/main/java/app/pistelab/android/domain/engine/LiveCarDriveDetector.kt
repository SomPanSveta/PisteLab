package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin stateful streaming detector for accidental recording while driving away in a car.
 *
 * Triggers when sustained flat high-speed road driving is observed:
 * - Speed `> minSpeedMps` (default `15.3 m/s`, ~55 km/h), AND
 * - Near-flat elevation gradient `|Δalt / Δdist| < maxAbsGradient` (default `0.04`, ~2.3°),
 * - Sustained continuously for `>= sustainedDurationMs` (default `90 s`),
 * while tolerating brief tunnels or low-accuracy GPS glitches and never triggering on steep
 * downhill skiing (e.g. 80 km/h on a 15° slope has `|Δalt / Δdist| ≈ 0.27 >> 0.04`).
 *
 * Records the exact [DetectionEvent.CarDriveDetected.carDriveStartTimestampMs] where the car drive
 * started so auto-trimming removes the exact car-drive tail cleanly.
 *
 * Strictly SI units and zero `android.*` dependencies.
 */
class LiveCarDriveDetector(
    private val config: Config = Config()
) {

    data class Config(
        /** Minimum speed in m/s (~55 km/h). */
        val minSpeedMps: Float = 15.3f,
        /** Maximum allowed absolute elevation gradient `|Δalt / Δdist|` (~2.29°). */
        val maxAbsGradient: Double = 0.04,
        /** Continuous flat high-speed duration required before alerting (90 s). */
        val sustainedDurationMs: Long = 90_000L,
        /** Horizontal accuracy gate; samples worse than this are ignored as GPS glitches. */
        val maxHorizontalAccuracyMeters: Float = 35.0f,
        /** Sliding window span for robust gradient evaluation (suppresses ±1–2 m alt jitter). */
        val gradientWindowMs: Long = 10_000L,
        /** Maximum tunnel / GPS dropout gap tolerated without resetting an ongoing car streak. */
        val maxTunnelGapMs: Long = 20_000L,
        /** Brief speed dip tolerance (e.g. mild slowdown / single noisy fix) before resetting streak. */
        val maxBriefDipMs: Long = 6_000L,
        /** Speed below which the streak resets immediately (definitely not cruising in a car). */
        val hardResetSpeedMps: Float = 8.0f,
        /** Gradient above which the streak resets immediately (definitely a ski slope, ~4.6°). */
        val steepSlopeResetGradient: Double = 0.08,
        /** Cooldown window after alert or "Keep Recording" dismissal (20 minutes). */
        val cooldownDurationMs: Long = 20L * 60_000L,
        /** Backtrack floor speed to capture smooth car acceleration ramp from parking lot. */
        val launchBacktrackMinSpeedMps: Float = 4.0f,
        /** Maximum lookback window when backtracking smooth flat acceleration onset. */
        val maxLaunchBacktrackMs: Long = 20_000L
    )

    data class Sample(
        val timestampMs: Long,
        val speedMs: Float,
        val altitudeM: Double,
        val accuracyM: Float
    )

    sealed interface DetectionEvent {
        data object None : DetectionEvent
        data class CarDriveDetected(
            val carDriveStartTimestampMs: Long,
            val detectedAtTimestampMs: Long,
            val avgSpeedMps: Float,
            val avgAbsGradient: Double
        ) : DetectionEvent
    }

    private val recentValidHistory = ArrayDeque<Sample>()
    private val fastWindow = ArrayDeque<Sample>()

    private var lastValidTimestampMs: Long = Long.MIN_VALUE
    private var streakStartTimestampMs: Long? = null
    private var streakStartAltitudeM: Double = 0.0
    private var streakCumulativeDistM: Double = 0.0
    private var streakSpeedWeightedSum: Double = 0.0
    private var streakDurationAccumMs: Long = 0L
    private var lastFastSampleTimestampMs: Long = Long.MIN_VALUE
    private var lastStreakSample: Sample? = null
    private var briefDipStartedMs: Long? = null
    private var suppressUntilTimestampMs: Long = Long.MIN_VALUE

    val isSuppressed: Boolean
        get() = suppressUntilTimestampMs > Long.MIN_VALUE

    fun reset() {
        recentValidHistory.clear()
        clearActiveStreak()
        lastValidTimestampMs = Long.MIN_VALUE
        suppressUntilTimestampMs = Long.MIN_VALUE
    }

    /**
     * Suppresses future alerts for [Config.cooldownDurationMs] starting from [nowTimestampMs]
     * (invoked when the user taps "Keep Recording").
     */
    fun suppressForCooldown(nowTimestampMs: Long) {
        suppressUntilTimestampMs = max(
            suppressUntilTimestampMs,
            nowTimestampMs + config.cooldownDurationMs
        )
        clearActiveStreak()
    }

    fun processTrackPoint(point: TrackPoint): DetectionEvent = processSample(
        Sample(
            timestampMs = point.timestampEpochMs,
            speedMs = point.speedMps,
            altitudeM = point.fusedAltitudeMeters,
            accuracyM = point.horizontalAccuracyMeters
        )
    )

    fun processSample(sample: Sample): DetectionEvent {
        if (!sample.speedMs.isFinite() ||
            !sample.altitudeM.isFinite() ||
            !sample.accuracyM.isFinite() ||
            sample.speedMs < 0f
        ) {
            return DetectionEvent.None
        }

        // Ignore out-of-order / duplicate timestamps
        if (lastValidTimestampMs != Long.MIN_VALUE && sample.timestampMs <= lastValidTimestampMs) {
            return DetectionEvent.None
        }

        // Ignore low-accuracy GPS glitches without tearing down an active streak (unless gap is huge)
        if (sample.accuracyM > config.maxHorizontalAccuracyMeters) {
            if (lastFastSampleTimestampMs != Long.MIN_VALUE &&
                sample.timestampMs - lastFastSampleTimestampMs > config.maxTunnelGapMs
            ) {
                clearActiveStreak()
            }
            return DetectionEvent.None
        }

        val prevValid = recentValidHistory.lastOrNull()
        val gapMs = if (prevValid != null) sample.timestampMs - prevValid.timestampMs else 0L
        if (prevValid != null && gapMs > config.maxTunnelGapMs) {
            clearActiveStreak()
            recentValidHistory.clear()
        }

        lastValidTimestampMs = sample.timestampMs

        // Active cooldown window: still record history for accurate future launch backtracking
        if (sample.timestampMs < suppressUntilTimestampMs) {
            appendHistory(sample)
            clearActiveStreak()
            return DetectionEvent.None
        }

        // Hard speed drop (stop/slow ski/lift) immediately resets any active car-drive streak
        if (sample.speedMs < config.hardResetSpeedMps) {
            appendHistory(sample)
            clearActiveStreak()
            return DetectionEvent.None
        }

        val isFastEnough = sample.speedMs > config.minSpeedMps
        if (!isFastEnough) {
            appendHistory(sample)
            if (streakStartTimestampMs != null) {
                val dipStart = briefDipStartedMs ?: sample.timestampMs.also { briefDipStartedMs = it }
                if (sample.timestampMs - dipStart > config.maxBriefDipMs) {
                    clearActiveStreak()
                }
            }
            return DetectionEvent.None
        }

        // Fast sample (> minSpeedMps): check immediate step slope against previous valid sample
        if (prevValid != null && gapMs in 1L..config.maxTunnelGapMs) {
            val stepDtSec = gapMs / 1_000.0
            val stepAvgSpeed = ((prevValid.speedMs + sample.speedMs) * 0.5).coerceAtLeast(1.0)
            val stepDistM = stepAvgSpeed * stepDtSec
            val stepGrad = abs(sample.altitudeM - prevValid.altitudeM) / max(stepDistM, 1.0)
            if (stepGrad > config.steepSlopeResetGradient && stepDistM >= 15.0) {
                appendHistory(sample)
                clearActiveStreak()
                return DetectionEvent.None
            }
        }

        // Candidate fast sample passes immediate steep-slope gate
        briefDipStartedMs = null

        if (streakStartTimestampMs == null) {
            val backtrackedStart = resolveBacktrackedStartTimestampMs(sample)
            streakStartTimestampMs = backtrackedStart
            streakStartAltitudeM = sample.altitudeM
            streakCumulativeDistM = 0.0
            streakSpeedWeightedSum = 0.0
            streakDurationAccumMs = 0L
            fastWindow.clear()
            fastWindow.addLast(sample)
            lastStreakSample = sample
            lastFastSampleTimestampMs = sample.timestampMs
            appendHistory(sample)
            return DetectionEvent.None
        }

        val prevStreak = lastStreakSample
        if (prevStreak != null) {
            val dtMs = (sample.timestampMs - prevStreak.timestampMs).coerceAtLeast(0L)
            if (dtMs > config.maxTunnelGapMs) {
                clearActiveStreak()
                appendHistory(sample)
                return DetectionEvent.None
            }
            val dtSec = dtMs / 1_000.0
            val avgStepSpeed = (prevStreak.speedMs + sample.speedMs) * 0.5
            streakCumulativeDistM += avgStepSpeed * dtSec
            streakSpeedWeightedSum += avgStepSpeed * dtMs
            streakDurationAccumMs += dtMs
        }

        fastWindow.addLast(sample)
        while (fastWindow.size > 2 &&
            sample.timestampMs - fastWindow.first().timestampMs > config.gradientWindowMs
        ) {
            fastWindow.removeFirst()
        }
        lastStreakSample = sample
        lastFastSampleTimestampMs = sample.timestampMs
        appendHistory(sample)

        // Evaluate sliding-window elevation gradient once window has enough span (>= 3 s)
        val windowFirst = fastWindow.first()
        val windowSpanMs = sample.timestampMs - windowFirst.timestampMs
        val windowGrad = if (windowSpanMs >= 3_000L) {
            computeWindowAbsGradient(fastWindow)
        } else {
            0.0
        }

        if (windowSpanMs >= 3_000L && windowGrad >= config.maxAbsGradient) {
            // Terrain is sloped (skiing or steep climb) — reset streak immediately
            clearActiveStreak()
            return DetectionEvent.None
        }

        val startMs = streakStartTimestampMs ?: return DetectionEvent.None
        val sustainedMs = sample.timestampMs - startMs
        if (sustainedMs >= config.sustainedDurationMs) {
            val cumulativeGrad = if (streakCumulativeDistM >= 50.0) {
                abs(sample.altitudeM - streakStartAltitudeM) / streakCumulativeDistM
            } else {
                windowGrad
            }
            if (cumulativeGrad >= config.maxAbsGradient) {
                clearActiveStreak()
                return DetectionEvent.None
            }

            val avgSpeed = if (streakDurationAccumMs > 0L) {
                (streakSpeedWeightedSum / streakDurationAccumMs.toDouble()).toFloat()
            } else {
                sample.speedMs
            }

            val event = DetectionEvent.CarDriveDetected(
                carDriveStartTimestampMs = startMs,
                detectedAtTimestampMs = sample.timestampMs,
                avgSpeedMps = avgSpeed,
                avgAbsGradient = max(windowGrad, cumulativeGrad)
            )
            // Start cooldown & clear streak so subsequent 1 Hz ticks never spam alerts
            suppressUntilTimestampMs = sample.timestampMs + config.cooldownDurationMs
            clearActiveStreak()
            return event
        }

        return DetectionEvent.None
    }

    private fun computeWindowAbsGradient(window: ArrayDeque<Sample>): Double {
        if (window.size < 2) return 0.0
        var distM = 0.0
        for (i in 1 until window.size) {
            val prev = window[i - 1]
            val curr = window[i]
            val dtSec = (curr.timestampMs - prev.timestampMs) / 1_000.0
            if (dtSec > 0.0) {
                distM += ((prev.speedMs + curr.speedMs) * 0.5) * dtSec
            }
        }
        val deltaAlt = abs(window.last().altitudeM - window.first().altitudeM)
        return if (distM > 1.0) deltaAlt / distM else Double.POSITIVE_INFINITY
    }

    /**
     * Backtracks cleanly through smooth flat acceleration samples immediately preceding [firstFast]
     * (e.g. pulling out of a resort parking lot from 0 -> 5 -> 10 -> 16 m/s on flat ground), while
     * stopping immediately at standstill (`<= launchBacktrackMinSpeedMps`) or sloped ski terrain.
     */
    private fun resolveBacktrackedStartTimestampMs(firstFast: Sample): Long {
        if (recentValidHistory.isEmpty()) return firstFast.timestampMs
        var startMs = firstFast.timestampMs
        var nextSample = firstFast
        val earliestAllowedMs = firstFast.timestampMs - config.maxLaunchBacktrackMs

        for (i in recentValidHistory.lastIndex downTo 0) {
            val prev = recentValidHistory[i]
            if (prev.timestampMs < earliestAllowedMs) break
            val dtMs = nextSample.timestampMs - prev.timestampMs
            if (dtMs <= 0L || dtMs > config.maxTunnelGapMs) break
            if (prev.speedMs <= config.launchBacktrackMinSpeedMps) break

            val dtSec = dtMs / 1_000.0
            val avgSpeed = (prev.speedMs + nextSample.speedMs) * 0.5
            val stepDist = avgSpeed * dtSec
            val stepGrad = if (stepDist > 1.0) {
                abs(nextSample.altitudeM - prev.altitudeM) / stepDist
            } else {
                0.0
            }
            if (stepGrad >= config.maxAbsGradient) break

            startMs = prev.timestampMs
            nextSample = prev
        }
        return startMs
    }

    private fun appendHistory(sample: Sample) {
        recentValidHistory.addLast(sample)
        val cutoff = sample.timestampMs - (config.maxLaunchBacktrackMs + 10_000L)
        while (recentValidHistory.size > 2 && recentValidHistory.first().timestampMs < cutoff) {
            recentValidHistory.removeFirst()
        }
    }

    private fun clearActiveStreak() {
        streakStartTimestampMs = null
        streakStartAltitudeM = 0.0
        streakCumulativeDistM = 0.0
        streakSpeedWeightedSum = 0.0
        streakDurationAccumMs = 0L
        lastFastSampleTimestampMs = Long.MIN_VALUE
        lastStreakSample = null
        briefDipStartedMs = null
        fastWindow.clear()
    }
}
