package app.pistelab.wear.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * GPS fix lock quality displayed on the standalone Wear OS live HUD.
 */
enum class WearGpsQuality {
    SEARCHING,
    GOOD,
    POOR
}

/**
 * Live metrics snapshot produced by [WearStandaloneMetricsTracker] in canonical SI units
 * (`m`, `m/s`, `ms`).
 */
data class WearStandaloneLiveMetrics(
    val currentSpeedMs: Double = 0.0,
    val maxSpeedMs: Double = 0.0,
    val verticalDropM: Double = 0.0,
    val cleanDistanceM: Double = 0.0,
    val runsCount: Int = 0,
    val altitudeM: Double = 0.0,
    val elapsedActiveMs: Long = 0L,
    val gpsQuality: WearGpsQuality = WearGpsQuality.SEARCHING,
    val activityState: String = WearLiveTelemetrySnapshot.STATE_IDLE,
    val horizontalAccuracyM: Float? = null,
    val pointCount: Int = 0
)

/**
 * Pure-Kotlin live telemetry accumulator for standalone Wear OS 1 Hz GPS recording.
 *
 * Computes:
 * - Current speed and max speed guarded by a 3-point sustained-speed sanity filter against GPS spikes
 * - Cumulative vertical descent using directional hysteresis (`10 m`) to suppress barometric/GPS noise
 * - Filtered clean distance (rejecting stationary drift and lift rides for downhill disciplines)
 * - Heuristic live run count (full Physics v2 5-state segmentation executes on the phone upon sync)
 * - Elapsed active duration excluding paused windows
 * - GPS signal lock quality (`SEARCHING` / `GOOD` / `POOR`)
 */
class WearStandaloneMetricsTracker(
    skiMode: String = WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE
) {
    private val normalizedSkiMode: String = WearSyncCodec.sanitizeSkiMode(skiMode)

    private enum class AltTrend {
        UNKNOWN,
        DESCENDING,
        ASCENDING
    }

    private var isStarted: Boolean = false
    private var isPaused: Boolean = false
    private var activeAccumulatedMs: Long = 0L
    private var activeSegmentStartMs: Long? = null

    private var currentSpeedMs: Double = 0.0
    private var maxSpeedMs: Double = 0.0
    private var verticalDropM: Double = 0.0
    private var cleanDistanceM: Double = 0.0
    private var runsCount: Int = 0
    private var latestAltitudeM: Double = 0.0
    private var gpsQuality: WearGpsQuality = WearGpsQuality.SEARCHING
    private var latestHorizontalAccuracyM: Float? = null
    private var activityState: String = WearLiveTelemetrySnapshot.STATE_IDLE
    private var pointCount: Int = 0

    // 3-point rolling window for spike-resistant max speed
    private val speedWindow = ArrayDeque<Double>(SPEED_GUARD_WINDOW_SIZE)

    // Previous accepted fix for displacement & dt
    private var lastAcceptedFix: WearStandaloneTrackPoint? = null

    // Directional hysteresis (10 m) state for vertical descent
    private var altInitialized: Boolean = false
    private var altTrend: AltTrend = AltTrend.UNKNOWN
    private var altExtremeM: Double = 0.0
    private var altReferenceM: Double = 0.0
    private var lastValidAltM: Double = 0.0
    private var lastValidAltEpochMs: Long = 0L

    // Heuristic run counter state
    private var runPeakAltM: Double = 0.0
    private var runLowestAltM: Double = 0.0
    private var runStartEpochMs: Long = 0L
    private var runDistanceM: Double = 0.0
    private var currentRunCounted: Boolean = false
    private var stationarySinceEpochMs: Long? = null

    fun start(nowEpochMs: Long) {
        reset()
        isStarted = true
        isPaused = false
        activeSegmentStartMs = nowEpochMs
    }

    fun pause(nowEpochMs: Long) {
        if (!isStarted || isPaused) return
        val segStart = activeSegmentStartMs
        if (segStart != null && nowEpochMs > segStart) {
            activeAccumulatedMs += (nowEpochMs - segStart)
        }
        activeSegmentStartMs = null
        isPaused = true
        currentSpeedMs = 0.0
        activityState = WearLiveTelemetrySnapshot.STATE_IDLE
        speedWindow.clear()
        lastAcceptedFix = null
    }

    fun resume(nowEpochMs: Long) {
        if (!isStarted || !isPaused) return
        isPaused = false
        activeSegmentStartMs = nowEpochMs
        speedWindow.clear()
        lastAcceptedFix = null
    }

    fun stop(nowEpochMs: Long): WearStandaloneLiveMetrics {
        if (isStarted && !isPaused) {
            val segStart = activeSegmentStartMs
            if (segStart != null && nowEpochMs > segStart) {
                activeAccumulatedMs += (nowEpochMs - segStart)
            }
        }
        activeSegmentStartMs = null
        isStarted = false
        isPaused = false
        currentSpeedMs = 0.0
        return snapshot(nowEpochMs)
    }

    fun onLocationFix(
        point: WearStandaloneTrackPoint,
        nowEpochMs: Long = point.timestampEpochMs
    ): WearStandaloneLiveMetrics {
        if (!isStarted || isPaused) {
            return snapshot(nowEpochMs)
        }

        if (!isValidCoordinate(point.latitude, point.longitude)) {
            return snapshot(nowEpochMs)
        }

        val acc = point.horizontalAccuracyMeters
        val validAcc = acc.isFinite() && acc > 0f
        if (validAcc) {
            latestHorizontalAccuracyM = acc
            gpsQuality = if (acc <= GOOD_ACCURACY_MAX_M) {
                WearGpsQuality.GOOD
            } else {
                WearGpsQuality.POOR
            }
        } else {
            gpsQuality = WearGpsQuality.POOR
        }

        // Ignore wildly inaccurate fixes for telemetry math so GPS drift doesn't corrupt stats.
        if (!validAcc || acc > MAX_USABLE_ACCURACY_M) {
            return snapshot(nowEpochMs)
        }

        val prev = lastAcceptedFix
        if (prev != null && point.timestampEpochMs <= prev.timestampEpochMs) {
            return snapshot(nowEpochMs)
        }

        pointCount++

        val dtSec = if (prev != null) {
            (point.timestampEpochMs - prev.timestampEpochMs) / 1_000.0
        } else {
            0.0
        }

        val stepDistM = if (prev != null && dtSec in MIN_DT_SEC..MAX_STEP_DT_SEC) {
            haversineMeters(prev.latitude, prev.longitude, point.latitude, point.longitude)
        } else {
            0.0
        }

        val derivedSpeed = if (prev != null && dtSec in MIN_DT_SEC..MAX_STEP_DT_SEC) {
            stepDistM / dtSec
        } else {
            0.0
        }

        val rawCandidateSpeed = when {
            point.hasSpeed && point.speedMps.isFinite() && point.speedMps >= 0f -> {
                val doppler = point.speedMps.toDouble()
                // Cross-check Doppler speed against large displacement spikes if available.
                if (prev != null && dtSec in MIN_DT_SEC..MAX_STEP_DT_SEC &&
                    doppler > MAX_PLAUSIBLE_SPEED_MPS
                ) {
                    Double.NaN
                } else {
                    doppler
                }
            }
            prev != null && dtSec in MIN_DT_SEC..MAX_STEP_DT_SEC -> derivedSpeed
            else -> 0.0
        }

        // Reject speed spikes cleanly and maintain the 3-point rolling window.
        val speedValid = rawCandidateSpeed.isFinite() &&
            rawCandidateSpeed in 0.0..MAX_PLAUSIBLE_SPEED_MPS &&
            (prev == null || dtSec > MAX_STEP_DT_SEC || derivedSpeed <= MAX_PLAUSIBLE_DISPLACEMENT_SPEED_MPS)

        if (!speedValid) {
            speedWindow.clear()
        } else {
            if (prev != null && dtSec > MAX_SPEED_WINDOW_GAP_SEC) {
                speedWindow.clear()
            }
            val cleanedSpeed = if (rawCandidateSpeed < STATIONARY_SPEED_THRESHOLD_MPS) {
                0.0
            } else {
                rawCandidateSpeed
            }
            currentSpeedMs = cleanedSpeed
            if (speedWindow.size == SPEED_GUARD_WINDOW_SIZE) {
                speedWindow.removeFirst()
            }
            speedWindow.addLast(cleanedSpeed)
            if (speedWindow.size == SPEED_GUARD_WINDOW_SIZE) {
                val guardedSustainedSpeed = speedWindow.minOrNull() ?: 0.0
                if (guardedSustainedSpeed > maxSpeedMs) {
                    maxSpeedMs = guardedSustainedSpeed
                }
            }
        }

        // Update vertical descent using 10 m directional hysteresis.
        var verticalRateMps = 0.0
        if (point.altitudeMeters.isFinite()) {
            val alt = point.altitudeMeters
            val altDt = if (altInitialized && point.timestampEpochMs > lastValidAltEpochMs) {
                (point.timestampEpochMs - lastValidAltEpochMs) / 1_000.0
            } else {
                0.0
            }
            val altPlausible = !altInitialized ||
                altDt <= 0.0 ||
                (abs(alt - lastValidAltM) / altDt) <= MAX_PLAUSIBLE_VERTICAL_SPEED_MPS

            if (altPlausible) {
                if (altInitialized && altDt > 0.0) {
                    verticalRateMps = (alt - lastValidAltM) / altDt
                }
                latestAltitudeM = alt
                updateAltitudeHysteresis(alt)
                lastValidAltM = alt
                lastValidAltEpochMs = point.timestampEpochMs
            }
        }

        // Classify live activity state for watch HUD & clean-distance gating.
        activityState = classifyActivityState(
            speedMs = currentSpeedMs,
            verticalRateMps = verticalRateMps
        )

        // Accumulate clean distance (excluding lift rides for downhill disciplines and GPS drift).
        val isLiftState = activityState == WearLiveTelemetrySnapshot.STATE_LIFT
        if (prev != null &&
            speedValid &&
            !isLiftState &&
            dtSec in MIN_DT_SEC..MAX_STEP_DT_SEC &&
            acc <= CLEAN_DISTANCE_MAX_ACCURACY_M &&
            stepDistM >= MIN_STEP_DISTANCE_M &&
            derivedSpeed in MIN_MOVING_DISTANCE_SPEED_MPS..MAX_PLAUSIBLE_SPEED_MPS
        ) {
            cleanDistanceM += stepDistM
            if (altTrend == AltTrend.DESCENDING || currentSpeedMs >= RUN_MIN_SPEED_MPS) {
                runDistanceM += stepDistM
            }
        }

        // Update heuristic run count.
        updateRunHeuristic(
            timestampEpochMs = point.timestampEpochMs,
            altitudeM = latestAltitudeM,
            speedMs = currentSpeedMs
        )

        lastAcceptedFix = point
        return snapshot(nowEpochMs)
    }

    fun snapshot(nowEpochMs: Long): WearStandaloneLiveMetrics {
        val elapsed = computeElapsedActiveMs(nowEpochMs)
        return WearStandaloneLiveMetrics(
            currentSpeedMs = currentSpeedMs,
            maxSpeedMs = maxSpeedMs,
            verticalDropM = verticalDropM,
            cleanDistanceM = cleanDistanceM,
            runsCount = runsCount,
            altitudeM = latestAltitudeM,
            elapsedActiveMs = elapsed,
            gpsQuality = gpsQuality,
            activityState = activityState,
            horizontalAccuracyM = latestHorizontalAccuracyM,
            pointCount = pointCount
        )
    }

    fun reset() {
        isStarted = false
        isPaused = false
        activeAccumulatedMs = 0L
        activeSegmentStartMs = null
        currentSpeedMs = 0.0
        maxSpeedMs = 0.0
        verticalDropM = 0.0
        cleanDistanceM = 0.0
        runsCount = 0
        latestAltitudeM = 0.0
        gpsQuality = WearGpsQuality.SEARCHING
        latestHorizontalAccuracyM = null
        activityState = WearLiveTelemetrySnapshot.STATE_IDLE
        pointCount = 0
        speedWindow.clear()
        lastAcceptedFix = null
        altInitialized = false
        altTrend = AltTrend.UNKNOWN
        altExtremeM = 0.0
        altReferenceM = 0.0
        lastValidAltM = 0.0
        lastValidAltEpochMs = 0L
        runPeakAltM = 0.0
        runLowestAltM = 0.0
        runStartEpochMs = 0L
        runDistanceM = 0.0
        currentRunCounted = false
        stationarySinceEpochMs = null
    }

    private fun computeElapsedActiveMs(nowEpochMs: Long): Long {
        val runningDelta = activeSegmentStartMs?.let { start ->
            (nowEpochMs - start).coerceAtLeast(0L)
        } ?: 0L
        return (activeAccumulatedMs + runningDelta).coerceAtLeast(0L)
    }

    private fun updateAltitudeHysteresis(alt: Double) {
        if (!altInitialized) {
            altInitialized = true
            altTrend = AltTrend.UNKNOWN
            altReferenceM = alt
            altExtremeM = alt
            runPeakAltM = alt
            runLowestAltM = alt
            return
        }

        when (altTrend) {
            AltTrend.UNKNOWN -> {
                if (altReferenceM - alt >= VERTICAL_HYSTERESIS_M) {
                    verticalDropM += (altReferenceM - alt)
                    altTrend = AltTrend.DESCENDING
                    altExtremeM = alt
                    altReferenceM = alt
                } else if (alt - altReferenceM >= VERTICAL_HYSTERESIS_M) {
                    altTrend = AltTrend.ASCENDING
                    altExtremeM = alt
                    altReferenceM = alt
                }
            }
            AltTrend.DESCENDING -> {
                if (alt < altExtremeM) {
                    verticalDropM += (altExtremeM - alt)
                    altExtremeM = alt
                } else if (alt - altExtremeM >= VERTICAL_HYSTERESIS_M) {
                    altTrend = AltTrend.ASCENDING
                    altExtremeM = alt
                }
            }
            AltTrend.ASCENDING -> {
                if (alt > altExtremeM) {
                    altExtremeM = alt
                } else if (altExtremeM - alt >= VERTICAL_HYSTERESIS_M) {
                    verticalDropM += (altExtremeM - alt)
                    altTrend = AltTrend.DESCENDING
                    altExtremeM = alt
                }
            }
        }
    }

    private fun classifyActivityState(
        speedMs: Double,
        verticalRateMps: Double
    ): String {
        val isUphillHumanPowered = normalizedSkiMode == "SKITOUR" || normalizedSkiMode == "SNOWSHOE"
        if (altTrend == AltTrend.ASCENDING && verticalRateMps >= ASCENT_STATE_RATE_MPS && speedMs >= 0.8) {
            return if (isUphillHumanPowered) {
                WearLiveTelemetrySnapshot.STATE_SKINNING
            } else {
                WearLiveTelemetrySnapshot.STATE_LIFT
            }
        }
        return if (speedMs >= ACTIVE_MOVING_SPEED_MPS) {
            WearLiveTelemetrySnapshot.STATE_SKIING
        } else {
            WearLiveTelemetrySnapshot.STATE_IDLE
        }
    }

    private fun updateRunHeuristic(
        timestampEpochMs: Long,
        altitudeM: Double,
        speedMs: Double
    ) {
        if (!altInitialized) return

        if (runStartEpochMs == 0L) {
            runStartEpochMs = timestampEpochMs
            runPeakAltM = altitudeM
            runLowestAltM = altitudeM
        }

        if (speedMs < RUN_IDLE_SPEED_MPS) {
            val idleStart = stationarySinceEpochMs
            if (idleStart == null) {
                stationarySinceEpochMs = timestampEpochMs
            } else if (currentRunCounted && (timestampEpochMs - idleStart) >= RUN_IDLE_RESET_MS) {
                resetRunWindow(timestampEpochMs, altitudeM)
            }
        } else {
            stationarySinceEpochMs = null
        }

        // Ascending cleanly (lift or skinning) resets the run latch so the next descent counts.
        if (altTrend == AltTrend.ASCENDING) {
            if (altitudeM > runPeakAltM) {
                runPeakAltM = altitudeM
            }
            if ((altitudeM - runLowestAltM) >= RUN_RESET_ASCENT_M) {
                resetRunWindow(timestampEpochMs, altitudeM)
            }
            return
        }

        if (altitudeM > runPeakAltM && !currentRunCounted) {
            runPeakAltM = altitudeM
            runStartEpochMs = timestampEpochMs
            runDistanceM = 0.0
        }
        runLowestAltM = min(runLowestAltM, altitudeM)

        val drop = runPeakAltM - runLowestAltM
        val runDurationMs = (timestampEpochMs - runStartEpochMs).coerceAtLeast(0L)
        if (!currentRunCounted &&
            altTrend == AltTrend.DESCENDING &&
            speedMs >= RUN_MIN_SPEED_MPS &&
            drop >= RUN_MIN_VERTICAL_DROP_M &&
            (runDurationMs >= RUN_MIN_DURATION_MS || runDistanceM >= RUN_MIN_DISTANCE_M)
        ) {
            runsCount++
            currentRunCounted = true
        }
    }

    private fun resetRunWindow(timestampEpochMs: Long, altitudeM: Double) {
        currentRunCounted = false
        runPeakAltM = altitudeM
        runLowestAltM = altitudeM
        runStartEpochMs = timestampEpochMs
        runDistanceM = 0.0
    }

    private fun isValidCoordinate(lat: Double, lon: Double): Boolean {
        if (!lat.isFinite() || !lon.isFinite()) return false
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return false
        if (abs(lat) < 1e-6 && abs(lon) < 1e-6) return false
        return true
    }

    companion object {
        const val VERTICAL_HYSTERESIS_M = 10.0
        const val SPEED_GUARD_WINDOW_SIZE = 3
        const val GOOD_ACCURACY_MAX_M = 25f
        const val CLEAN_DISTANCE_MAX_ACCURACY_M = 35f
        const val MAX_USABLE_ACCURACY_M = 60f

        const val MAX_PLAUSIBLE_SPEED_MPS = 55.0
        private const val MAX_PLAUSIBLE_DISPLACEMENT_SPEED_MPS = 65.0
        private const val MAX_PLAUSIBLE_VERTICAL_SPEED_MPS = 25.0
        private const val STATIONARY_SPEED_THRESHOLD_MPS = 0.5
        private const val ACTIVE_MOVING_SPEED_MPS = 2.0
        private const val ASCENT_STATE_RATE_MPS = 0.25

        private const val MIN_DT_SEC = 0.25
        private const val MAX_STEP_DT_SEC = 15.0
        private const val MAX_SPEED_WINDOW_GAP_SEC = 10.0
        private const val MIN_STEP_DISTANCE_M = 1.2
        private const val MIN_MOVING_DISTANCE_SPEED_MPS = 0.8

        private const val RUN_MIN_VERTICAL_DROP_M = 30.0
        private const val RUN_MIN_DURATION_MS = 8_000L
        private const val RUN_MIN_DISTANCE_M = 120.0
        private const val RUN_MIN_SPEED_MPS = 2.0
        private const val RUN_RESET_ASCENT_M = 25.0
        private const val RUN_IDLE_SPEED_MPS = 0.8
        private const val RUN_IDLE_RESET_MS = 45_000L

        private const val EARTH_RADIUS_M = 6_371_000.0

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dLat = (lat2 - lat1) * PI / 180.0
            val dLon = (lon2 - lon1) * PI / 180.0
            val radLat1 = lat1 * PI / 180.0
            val radLat2 = lat2 * PI / 180.0
            val sinHalfLat = sin(dLat / 2.0)
            val sinHalfLon = sin(dLon / 2.0)
            val a = sinHalfLat * sinHalfLat +
                cos(radLat1) * cos(radLat2) * sinHalfLon * sinHalfLon
            val c = 2.0 * atan2(sqrt(a.coerceIn(0.0, 1.0)), sqrt((1.0 - a).coerceIn(0.0, 1.0)))
            return EARTH_RADIUS_M * c
        }
    }
}
