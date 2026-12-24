package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure-Kotlin Physics Engine v2 in-memory IMU + GNSS carving turn analyzer.
 *
 * Key physics upgrades:
 * 1. **Zero-allocation Rodrigues Quaternion Rotation:** Rotates 50 Hz phone-frame linear
 *    acceleration into the world East-North-Up (ENU) horizontal plane using primitive scalars
 *    (`a_ENU = a_body + w*t + (v x t)`), zero heap allocations per frame.
 * 2. **2nd-Order Butterworth Low-Pass Biquad (`f_c = 1.5 Hz`):** Bilinear-transformed biquad
 *    dynamically adapted to the actual sampling rate `f_s` (`-40 dB/decade` roll-off against
 *    12–20 Hz ice chatter).
 * 3. **GNSS Yaw-Rate Cross-Validation (`a_lat,GNSS = v_h * psi_dot`):** When moving faster than
 *    `4.0 m/s`, confirms an IMU turn lobe only if GNSS trajectory curvature agrees in sign or
 *    accumulates `>= 18°` heading change, rejecting pole plants and jacket bumps on straight runs.
 * 4. **Carving Dynamics:** Computes effective lean angle `theta_lean = arctan(|a_lat| / g_0)`,
 *    effective turn radius `R = v_3D^2 / |a_lat|` (`v_3D > 3 m/s`, `|a_lat| > 1.5 m/s^2`), and
 *    left/right G-force symmetry `gSymmetryPct`.
 */
class TurnAnalyzer(
    private val config: Config = Config()
) {

    data class Config(
        val lowPassCutoffHz: Double = 1.5,
        val nominalSampleRateHz: Double = 50.0,
        val minTurnPeakG: Float = 0.25f,
        val minTurnDurationSec: Float = 0.6f,
        val maxTurnDurationSec: Float = 8.0f,
        val zeroCrossingDeadbandG: Double = 0.02,
        val maxSampleGapResetMs: Long = 1_500L,
        val gnssValidationMinHorizSpeedMps: Double = 4.0,
        val gnssMinHeadingDeltaDeg: Double = 18.0,
        val gnssMinAgreedLateralAccelMps2: Double = 0.35,
        val minSpeed3dForRadiusMps: Double = 3.0,
        val minLateralAccelForRadiusMps2: Double = 1.5
    )

    data class ImuSample(
        val timestampEpochMs: Long,
        val linearAccelX: Float,
        val linearAccelY: Float,
        val linearAccelZ: Float,
        val quatX: Float,
        val quatY: Float,
        val quatZ: Float,
        val quatW: Float,
        val bearingDeg: Float,
        val horizontalSpeedMps: Float? = null,
        val speed3dMps: Float? = null
    )

    data class DetectedTurn(
        val startEpochMs: Long,
        val endEpochMs: Long,
        val durationSec: Float,
        val peakLateralG: Float,
        /** `true` = right turn (`lateralAccel > 0`), `false` = left turn (`lateralAccel < 0`). */
        val isRightTurn: Boolean,
        val peakLeanAngleDeg: Float = computeLeanAngleDegrees(peakLateralG),
        val effectiveRadiusMeters: Float? = null
    )

    data class TurnMetricsSummary(
        val turnCount: Int,
        val leftTurnCount: Int,
        val rightTurnCount: Int,
        val maxLateralG: Float?,
        val avgTurnDurationSec: Float?,
        val turnSymmetryPct: Float?,
        val gSymmetryPct: Float? = null,
        val maxLeanAngleDeg: Float? = null,
        val avgLeanAngleDeg: Float? = null,
        val avgTurnRadiusMeters: Float? = null,
        val minTurnRadiusMeters: Float? = null
    )

    private data class GnssKinematicsStep(
        val timestampEpochMs: Long,
        val horizontalSpeedMps: Double,
        val speed3dMps: Double,
        val bearingDeg: Double,
        val deltaBearingDeg: Double,
        val gnssLateralAccelMps2: Double
    )

    private val completedTurns = ArrayList<DetectedTurn>()
    private val gnssHistory = ArrayDeque<GnssKinematicsStep>()

    private var lastSampleEpochMs: Long? = null
    private var filteredLateralG: Double = 0.0

    // 2nd-order Butterworth Direct Form II Transposed biquad state
    private var biquadInitialized: Boolean = false
    private var cachedSampleRateHz: Double = 0.0
    private var b0: Double = 0.0
    private var b1: Double = 0.0
    private var b2: Double = 0.0
    private var a1: Double = 0.0
    private var a2: Double = 0.0
    private var biquadZ1: Double = 0.0
    private var biquadZ2: Double = 0.0

    // Active half-wave lobe between zero-crossings (+1 right, -1 left, 0 idle)
    private var activeLobeSign: Int = 0
    private var activeLobeStartEpochMs: Long = 0L
    private var activeLobeLastEpochMs: Long = 0L
    private var activeLobeLastOutsideDeadbandEpochMs: Long = 0L
    private var activeLobePeakAbsG: Float = 0f
    private var activeLobeSpeed3dSum: Double = 0.0
    private var activeLobeSpeed3dCount: Int = 0

    // 1-second peak lateralG accumulator for 1 Hz TrackPointEntity persistence
    private var windowPeakLateralG: Float? = null

    /**
     * Feeds 1 Hz GNSS horizontal speed, 3D speed, and bearing for yaw-rate cross-validation
     * (`a_lat,GNSS = v_h * psi_dot`) and effective turn-radius calculation (`R = v_3D^2 / |a_lat|`).
     */
    fun updateGnssKinematics(
        timestampEpochMs: Long,
        horizontalSpeedMps: Float,
        bearingDeg: Float,
        speed3dMps: Float = horizontalSpeedMps
    ) {
        if (!horizontalSpeedMps.isFinite() || !bearingDeg.isFinite() || !speed3dMps.isFinite()) {
            return
        }
        val vh = horizontalSpeedMps.coerceAtLeast(0f).toDouble()
        val v3d = max(vh, speed3dMps.coerceAtLeast(0f).toDouble())
        val normBearing = ((bearingDeg.toDouble() % 360.0) + 360.0) % 360.0

        val prev = gnssHistory.lastOrNull()
        var deltaDeg = 0.0
        var gnssLatAccel = 0.0
        if (prev != null) {
            val dtSec = (timestampEpochMs - prev.timestampEpochMs) / 1_000.0
            if (dtSec in 0.1..5.0) {
                deltaDeg = wrapAngleDeltaDegrees(normBearing - prev.bearingDeg)
                val psiDotRadSec = Math.toRadians(deltaDeg) / dtSec
                val meanVh = 0.5 * (vh + prev.horizontalSpeedMps)
                gnssLatAccel = meanVh * psiDotRadSec
            } else if (dtSec > 15.0) {
                gnssHistory.clear()
            }
        }

        gnssHistory.addLast(
            GnssKinematicsStep(
                timestampEpochMs = timestampEpochMs,
                horizontalSpeedMps = vh,
                speed3dMps = v3d,
                bearingDeg = normBearing,
                deltaBearingDeg = deltaDeg,
                gnssLateralAccelMps2 = gnssLatAccel
            )
        )
        while (gnssHistory.size > 2 &&
            timestampEpochMs - gnssHistory.first().timestampEpochMs > GNSS_HISTORY_RETENTION_MS
        ) {
            gnssHistory.removeFirst()
        }
    }

    fun processSample(sample: ImuSample): Float {
        if (!sample.linearAccelX.isFinite() ||
            !sample.linearAccelY.isFinite() ||
            !sample.linearAccelZ.isFinite() ||
            !sample.quatX.isFinite() ||
            !sample.quatY.isFinite() ||
            !sample.quatZ.isFinite() ||
            !sample.quatW.isFinite() ||
            !sample.bearingDeg.isFinite()
        ) {
            return filteredLateralG.toFloat()
        }

        val rawLateralG = projectBodyAccelToLateralG(sample)
        if (!rawLateralG.isFinite()) {
            return filteredLateralG.toFloat()
        }

        val prevTime = lastSampleEpochMs
        if (prevTime != null && sample.timestampEpochMs - prevTime > config.maxSampleGapResetMs) {
            flushActiveLobeIfValid(prevTime)
            resetBiquadState()
            filteredLateralG = 0.0
            lastSampleEpochMs = null
        }

        val dtSec = if (lastSampleEpochMs == null) {
            1.0 / config.nominalSampleRateHz
        } else {
            ((sample.timestampEpochMs - lastSampleEpochMs!!) / 1_000.0)
                .coerceIn(0.002, 0.25)
        }
        val instantFsHz = (1.0 / dtSec).coerceIn(10.0, 250.0)
        ensureButterworthBiquadCoefficients(instantFsHz)

        val prevFilteredG = filteredLateralG
        val prevTimestampMs = lastSampleEpochMs ?: sample.timestampEpochMs

        // Direct Form II Transposed 2nd-order Butterworth update
        val nextFilteredG = b0 * rawLateralG + biquadZ1
        biquadZ1 = b1 * rawLateralG - a1 * nextFilteredG + biquadZ2
        biquadZ2 = b2 * rawLateralG - a2 * nextFilteredG

        filteredLateralG = nextFilteredG
        lastSampleEpochMs = sample.timestampEpochMs

        val absFilteredFloat = abs(nextFilteredG).toFloat()
        windowPeakLateralG = max(windowPeakLateralG ?: 0f, absFilteredFloat)

        val sampleSpeed3d = sample.speed3dMps?.takeIf { it.isFinite() && it > 0f }?.toDouble()
            ?: sample.horizontalSpeedMps?.takeIf { it.isFinite() && it > 0f }?.toDouble()

        evaluateZeroCrossingLobe(
            prevEpochMs = prevTimestampMs,
            prevG = prevFilteredG,
            currEpochMs = sample.timestampEpochMs,
            currG = nextFilteredG,
            sampleSpeed3dMps = sampleSpeed3d
        )

        return nextFilteredG.toFloat()
    }

    /**
     * Drains and resets the peak `abs(lateralG)` observed since the previous 1 Hz [TrackPoint].
     */
    fun consumeWindowPeakLateralG(): Float? {
        val peak = windowPeakLateralG
        windowPeakLateralG = null
        return peak
    }

    /**
     * Flushes any in-progress turn lobe when leaving the `SKIING` state or finishing a session.
     */
    fun flushPendingTurn() {
        val endMs = lastSampleEpochMs ?: activeLobeLastEpochMs
        flushActiveLobeIfValid(endMs)
        resetBiquadState()
        filteredLateralG = 0.0
        lastSampleEpochMs = null
    }

    fun getDetectedTurns(): List<DetectedTurn> = completedTurns.toList()

    fun summarizeAll(): TurnMetricsSummary = summarizeTurns(completedTurns, extraPeakG = null)

    fun summarizeForTimeRange(
        startEpochMs: Long,
        endEpochMs: Long,
        pointPeakLateralG: Float? = null
    ): TurnMetricsSummary {
        val turnsInRange = completedTurns.filter { turn ->
            val midMs = (turn.startEpochMs + turn.endEpochMs) / 2L
            midMs in startEpochMs..endEpochMs
        }
        return summarizeTurns(turnsInRange, extraPeakG = pointPeakLateralG)
    }

    fun reset() {
        completedTurns.clear()
        gnssHistory.clear()
        lastSampleEpochMs = null
        filteredLateralG = 0.0
        resetBiquadState()
        clearActiveLobe()
        windowPeakLateralG = null
    }

    private fun ensureButterworthBiquadCoefficients(sampleRateHz: Double) {
        val safeFs = sampleRateHz.coerceIn(10.0, 250.0)
        if (biquadInitialized &&
            abs(safeFs - cachedSampleRateHz) <= 0.15 * cachedSampleRateHz
        ) {
            return
        }
        val safeFc = min(config.lowPassCutoffHz, 0.42 * safeFs).coerceAtLeast(0.1)
        val k = tan(PI * safeFc / safeFs)
        val k2 = k * k
        val norm = 1.0 / (1.0 + SQRT_2 * k + k2)

        b0 = k2 * norm
        b1 = 2.0 * b0
        b2 = b0
        a1 = 2.0 * (k2 - 1.0) * norm
        a2 = (1.0 - SQRT_2 * k + k2) * norm
        cachedSampleRateHz = safeFs

        if (!biquadInitialized) {
            biquadZ1 = 0.0
            biquadZ2 = 0.0
            biquadInitialized = true
        } else {
            // Re-seat internal delay lines smoothly to current output level
            val y = filteredLateralG
            biquadZ1 = (1.0 - b0) * y
            biquadZ2 = (b2 - a2) * y
        }
    }

    private fun resetBiquadState() {
        biquadInitialized = false
        cachedSampleRateHz = 0.0
        biquadZ1 = 0.0
        biquadZ2 = 0.0
    }

    private fun clearActiveLobe() {
        activeLobeSign = 0
        activeLobeStartEpochMs = 0L
        activeLobeLastEpochMs = 0L
        activeLobeLastOutsideDeadbandEpochMs = 0L
        activeLobePeakAbsG = 0f
        activeLobeSpeed3dSum = 0.0
        activeLobeSpeed3dCount = 0
    }

    private fun evaluateZeroCrossingLobe(
        prevEpochMs: Long,
        prevG: Double,
        currEpochMs: Long,
        currG: Double,
        sampleSpeed3dMps: Double?
    ) {
        val deadband = config.zeroCrossingDeadbandG

        if (activeLobeSign == 0) {
            if (abs(currG) > deadband) {
                activeLobeSign = if (currG > 0.0) 1 else -1
                activeLobeStartEpochMs = currEpochMs
                activeLobeLastEpochMs = currEpochMs
                activeLobeLastOutsideDeadbandEpochMs = currEpochMs
                activeLobePeakAbsG = abs(currG).toFloat()
                activeLobeSpeed3dSum = sampleSpeed3dMps ?: 0.0
                activeLobeSpeed3dCount = if (sampleSpeed3dMps != null) 1 else 0
            }
            return
        }

        val signedValue = currG * activeLobeSign
        if (signedValue > deadband) {
            activeLobePeakAbsG = max(activeLobePeakAbsG, abs(currG).toFloat())
            activeLobeLastEpochMs = currEpochMs
            activeLobeLastOutsideDeadbandEpochMs = currEpochMs
            if (sampleSpeed3dMps != null) {
                activeLobeSpeed3dSum += sampleSpeed3dMps
                activeLobeSpeed3dCount += 1
            }
            return
        }

        if (signedValue >= -deadband) {
            activeLobeLastEpochMs = currEpochMs
            if (activeLobePeakAbsG >= config.minTurnPeakG &&
                currEpochMs - activeLobeLastOutsideDeadbandEpochMs >= STRAIGHT_EXIT_HOLD_MS
            ) {
                val closeEndMs = activeLobeLastOutsideDeadbandEpochMs.coerceAtLeast(activeLobeStartEpochMs)
                val meanSampleSpeed = if (activeLobeSpeed3dCount > 0) {
                    activeLobeSpeed3dSum / activeLobeSpeed3dCount.toDouble()
                } else {
                    null
                }
                commitLobeIfValid(
                    sign = activeLobeSign,
                    startMs = activeLobeStartEpochMs,
                    endMs = closeEndMs,
                    peakAbsG = activeLobePeakAbsG,
                    fallbackSpeed3dMps = meanSampleSpeed
                )
                clearActiveLobe()
            }
            return
        }

        // Zero-crossing with opposite sign beyond deadband
        val crossingEpochMs = if (prevG * currG <= 0.0) {
            val denom = abs(prevG - currG)
            val fraction = if (denom > 1e-9) {
                (abs(prevG) / denom).coerceIn(0.0, 1.0)
            } else {
                0.5
            }
            prevEpochMs + ((currEpochMs - prevEpochMs) * fraction).toLong()
        } else {
            activeLobeLastOutsideDeadbandEpochMs.coerceIn(activeLobeStartEpochMs, currEpochMs)
        }

        val meanSampleSpeed = if (activeLobeSpeed3dCount > 0) {
            activeLobeSpeed3dSum / activeLobeSpeed3dCount.toDouble()
        } else {
            null
        }
        commitLobeIfValid(
            sign = activeLobeSign,
            startMs = activeLobeStartEpochMs,
            endMs = crossingEpochMs,
            peakAbsG = activeLobePeakAbsG,
            fallbackSpeed3dMps = meanSampleSpeed
        )

        activeLobeSign = if (currG > 0.0) 1 else -1
        activeLobeStartEpochMs = crossingEpochMs
        activeLobeLastEpochMs = currEpochMs
        activeLobeLastOutsideDeadbandEpochMs = currEpochMs
        activeLobePeakAbsG = abs(currG).toFloat()
        activeLobeSpeed3dSum = sampleSpeed3dMps ?: 0.0
        activeLobeSpeed3dCount = if (sampleSpeed3dMps != null) 1 else 0
    }

    private fun flushActiveLobeIfValid(endEpochMs: Long) {
        if (activeLobeSign != 0 && endEpochMs > activeLobeStartEpochMs) {
            val meanSampleSpeed = if (activeLobeSpeed3dCount > 0) {
                activeLobeSpeed3dSum / activeLobeSpeed3dCount.toDouble()
            } else {
                null
            }
            commitLobeIfValid(
                sign = activeLobeSign,
                startMs = activeLobeStartEpochMs,
                endMs = endEpochMs,
                peakAbsG = activeLobePeakAbsG,
                fallbackSpeed3dMps = meanSampleSpeed
            )
        }
        clearActiveLobe()
    }

    private fun commitLobeIfValid(
        sign: Int,
        startMs: Long,
        endMs: Long,
        peakAbsG: Float,
        fallbackSpeed3dMps: Double?
    ) {
        val durationSec = ((endMs - startMs).coerceAtLeast(0L) / 1_000.0).toFloat()
        if (peakAbsG < config.minTurnPeakG ||
            durationSec < config.minTurnDurationSec ||
            durationSec > config.maxTurnDurationSec
        ) {
            return
        }

        // Cross-validate against GNSS yaw-rate / heading curvature when GNSS kinematics are active
        if (gnssHistory.isNotEmpty()) {
            val windowMin = startMs - 750L
            val windowMax = endMs + 750L
            var overlapCount = 0
            var vhSum = 0.0
            var speed3dSum = 0.0
            var peakSignedGnssAccel = Double.NEGATIVE_INFINITY
            var signedStepHeadingSum = 0.0
            var firstBearing = 0.0
            var lastBearing = 0.0

            for (step in gnssHistory) {
                if (step.timestampEpochMs in windowMin..windowMax) {
                    if (overlapCount == 0) {
                        firstBearing = step.bearingDeg
                    } else {
                        val stepDelta = step.deltaBearingDeg * sign
                        if (stepDelta > 0.0) {
                            signedStepHeadingSum += stepDelta
                        }
                    }
                    lastBearing = step.bearingDeg
                    overlapCount++
                    vhSum += step.horizontalSpeedMps
                    speed3dSum += step.speed3dMps
                    val signedAccel = step.gnssLateralAccelMps2 * sign
                    if (signedAccel > peakSignedGnssAccel) {
                        peakSignedGnssAccel = signedAccel
                    }
                }
            }

            if (overlapCount >= 2) {
                val meanVh = vhSum / overlapCount.toDouble()
                if (meanVh > config.gnssValidationMinHorizSpeedMps) {
                    val netSignedHeading = wrapAngleDeltaDegrees(lastBearing - firstBearing) * sign
                    val bestSignedHeadingDeg = max(signedStepHeadingSum, netSignedHeading)
                    val confirmedByGnss = peakSignedGnssAccel >= config.gnssMinAgreedLateralAccelMps2 ||
                        bestSignedHeadingDeg >= config.gnssMinHeadingDeltaDeg
                    if (!confirmedByGnss) {
                        return
                    }
                }
            }

            val repSpeed3d = if (overlapCount > 0) {
                speed3dSum / overlapCount.toDouble()
            } else {
                fallbackSpeed3dMps
            }

            val peakLateralAccelMps2 = peakAbsG.toDouble() * STANDARD_GRAVITY_MPS2
            val effectiveRadius = if (repSpeed3d != null &&
                repSpeed3d > config.minSpeed3dForRadiusMps &&
                peakLateralAccelMps2 > config.minLateralAccelForRadiusMps2
            ) {
                ((repSpeed3d * repSpeed3d) / peakLateralAccelMps2).toFloat()
            } else {
                null
            }

            completedTurns.add(
                DetectedTurn(
                    startEpochMs = startMs,
                    endEpochMs = endMs,
                    durationSec = durationSec,
                    peakLateralG = peakAbsG,
                    isRightTurn = sign > 0,
                    peakLeanAngleDeg = computeLeanAngleDegrees(peakAbsG),
                    effectiveRadiusMeters = effectiveRadius
                )
            )
            return
        }

        val repSpeed3d = fallbackSpeed3dMps

        val peakLateralAccelMps2 = peakAbsG.toDouble() * STANDARD_GRAVITY_MPS2
        val effectiveRadius = if (repSpeed3d != null &&
            repSpeed3d > config.minSpeed3dForRadiusMps &&
            peakLateralAccelMps2 > config.minLateralAccelForRadiusMps2
        ) {
            ((repSpeed3d * repSpeed3d) / peakLateralAccelMps2).toFloat()
        } else {
            null
        }

        completedTurns.add(
            DetectedTurn(
                startEpochMs = startMs,
                endEpochMs = endMs,
                durationSec = durationSec,
                peakLateralG = peakAbsG,
                isRightTurn = sign > 0,
                peakLeanAngleDeg = computeLeanAngleDegrees(peakAbsG),
                effectiveRadiusMeters = effectiveRadius
            )
        )
    }

    companion object {
        const val STANDARD_GRAVITY_MPS2 = 9.80665
        private const val SQRT_2 = 1.4142135623730951
        private const val STRAIGHT_EXIT_HOLD_MS = 400L
        private const val GNSS_HISTORY_RETENTION_MS = 20_000L

        fun computeLeanAngleDegrees(lateralG: Float): Float =
            Math.toDegrees(atan(abs(lateralG.toDouble()))).toFloat()

        fun computeEffectiveTurnRadiusMeters(
            speed3dMps: Double,
            lateralAccelMps2: Double,
            minSpeed3dMps: Double = 3.0,
            minLateralAccelMps2: Double = 1.5
        ): Float? {
            val absAccel = abs(lateralAccelMps2)
            if (!speed3dMps.isFinite() || !absAccel.isFinite() ||
                speed3dMps <= minSpeed3dMps || absAccel <= minLateralAccelMps2
            ) {
                return null
            }
            return ((speed3dMps * speed3dMps) / absAccel).toFloat()
        }

        /**
         * Zero-allocation Rodrigues quaternion rotation from arbitrary phone-pocket frame into
         * world East-North-Up (ENU), projected perpendicular to GPS `bearingDeg` (`+` = right, `-` = left).
         */
        fun projectBodyAccelToLateralG(sample: ImuSample): Double {
            val vx = sample.linearAccelX.toDouble()
            val vy = sample.linearAccelY.toDouble()
            val vz = sample.linearAccelZ.toDouble()

            val qxRaw = sample.quatX.toDouble()
            val qyRaw = sample.quatY.toDouble()
            val qzRaw = sample.quatZ.toDouble()
            val qwRaw = sample.quatW.toDouble()

            val normSq = qxRaw * qxRaw + qyRaw * qyRaw + qzRaw * qzRaw + qwRaw * qwRaw
            val qx: Double
            val qy: Double
            val qz: Double
            val qw: Double
            if (normSq > 1e-12) {
                val invNorm = 1.0 / sqrt(normSq)
                qx = qxRaw * invNorm
                qy = qyRaw * invNorm
                qz = qzRaw * invNorm
                qw = qwRaw * invNorm
            } else {
                qx = 0.0
                qy = 0.0
                qz = 0.0
                qw = 1.0
            }

            // Rodrigues vector form: t = 2 * (q_vec x v), a_ENU = v + qw * t + (q_vec x t)
            val tx = 2.0 * (qy * vz - qz * vy)
            val ty = 2.0 * (qz * vx - qx * vz)
            val tz = 2.0 * (qx * vy - qy * vx)

            val aEast = vx + qw * tx + (qy * tz - qz * ty)
            val aNorth = vy + qw * ty + (qz * tx - qx * tz)

            val bearingRad = Math.toRadians(sample.bearingDeg.toDouble())
            val lateralAccelMps2 = aEast * cos(bearingRad) - aNorth * sin(bearingRad)
            return lateralAccelMps2 / STANDARD_GRAVITY_MPS2
        }

        fun rotateBodyToWorldEnu(
            vx: Double,
            vy: Double,
            vz: Double,
            qxRaw: Double,
            qyRaw: Double,
            qzRaw: Double,
            qwRaw: Double
        ): Triple<Double, Double, Double> {
            val normSq = qxRaw * qxRaw + qyRaw * qyRaw + qzRaw * qzRaw + qwRaw * qwRaw
            val qx: Double
            val qy: Double
            val qz: Double
            val qw: Double
            if (normSq > 1e-12) {
                val invNorm = 1.0 / sqrt(normSq)
                qx = qxRaw * invNorm
                qy = qyRaw * invNorm
                qz = qzRaw * invNorm
                qw = qwRaw * invNorm
            } else {
                qx = 0.0
                qy = 0.0
                qz = 0.0
                qw = 1.0
            }

            val tx = 2.0 * (qy * vz - qz * vy)
            val ty = 2.0 * (qz * vx - qx * vz)
            val tz = 2.0 * (qx * vy - qy * vx)

            val wx = vx + qw * tx + (qy * tz - qz * ty)
            val wy = vy + qw * ty + (qz * tx - qx * tz)
            val wz = vz + qw * tz + (qx * ty - qy * tx)

            return Triple(wx, wy, wz)
        }

        private fun summarizeTurns(
            turns: List<DetectedTurn>,
            extraPeakG: Float?
        ): TurnMetricsSummary {
            val rightTurns = turns.filter { it.isRightTurn }
            val leftTurns = turns.filter { !it.isRightTurn }
            val rightCount = rightTurns.size
            val leftCount = leftTurns.size
            val total = turns.size

            val turnPeakG = turns.maxOfOrNull { it.peakLateralG }
            val resolvedPeakG = when {
                turnPeakG != null && extraPeakG != null -> max(turnPeakG, extraPeakG)
                turnPeakG != null -> turnPeakG
                else -> extraPeakG
            }

            if (total == 0) {
                return TurnMetricsSummary(
                    turnCount = 0,
                    leftTurnCount = 0,
                    rightTurnCount = 0,
                    maxLateralG = resolvedPeakG,
                    avgTurnDurationSec = null,
                    turnSymmetryPct = null,
                    gSymmetryPct = null,
                    maxLeanAngleDeg = resolvedPeakG?.let(::computeLeanAngleDegrees),
                    avgLeanAngleDeg = null,
                    avgTurnRadiusMeters = null,
                    minTurnRadiusMeters = null
                )
            }

            val avgDuration = turns.map { it.durationSec.toDouble() }.average().toFloat()
            val symmetryPct = ((1.0f - abs(leftCount - rightCount).toFloat() / total.toFloat()) * 100.0f)
                .coerceIn(0f, 100f)

            val gSymmetryPct = if (leftTurns.isNotEmpty() && rightTurns.isNotEmpty()) {
                val avgLeftG = leftTurns.map { it.peakLateralG.toDouble() }.average()
                val avgRightG = rightTurns.map { it.peakLateralG.toDouble() }.average()
                val denom = avgLeftG + avgRightG
                if (denom > 1e-6) {
                    ((1.0 - abs(avgLeftG - avgRightG) / denom) * 100.0)
                        .toFloat()
                        .coerceIn(0f, 100f)
                } else {
                    null
                }
            } else {
                null
            }

            val maxLean = turns.maxOfOrNull { it.peakLeanAngleDeg }
            val avgLean = turns.map { it.peakLeanAngleDeg.toDouble() }.average().toFloat()
            val validRadii = turns.mapNotNull { it.effectiveRadiusMeters }
            val avgRadius = validRadii.takeIf { it.isNotEmpty() }
                ?.map { it.toDouble() }
                ?.average()
                ?.toFloat()
            val minRadius = validRadii.minOrNull()

            return TurnMetricsSummary(
                turnCount = total,
                leftTurnCount = leftCount,
                rightTurnCount = rightCount,
                maxLateralG = resolvedPeakG,
                avgTurnDurationSec = avgDuration,
                turnSymmetryPct = symmetryPct,
                gSymmetryPct = gSymmetryPct,
                maxLeanAngleDeg = maxLean,
                avgLeanAngleDeg = avgLean,
                avgTurnRadiusMeters = avgRadius,
                minTurnRadiusMeters = minRadius
            )
        }

        /**
         * Pure-Kotlin GPS-trajectory turn estimator used when 50 Hz IMU turn telemetry is
         * unavailable (GPX imports, trimmed sessions, or devices without a gyroscope).
         */
        fun estimateTurnsFromGps(points: List<TrackPoint>): TurnMetricsSummary {
            if (points.size < 4) {
                return TurnMetricsSummary(
                    turnCount = 0,
                    leftTurnCount = 0,
                    rightTurnCount = 0,
                    maxLateralG = null,
                    avgTurnDurationSec = null,
                    turnSymmetryPct = null
                )
            }

            val detected = ArrayList<DetectedTurn>()
            var prevBearingDeg: Double? = null
            var prevStepMidMs: Long? = null
            var filteredG = 0.0

            var activeSign = 0
            var lobeStartMs = 0L
            var lobeEndMs = 0L
            var lobeAbsAngleDeg = 0.0
            var lobePeakG = 0f
            var lobeSpeed3dSum = 0.0
            var lobeSpeed3dCount = 0

            fun flushLobe() {
                if (activeSign == 0) return
                val durationSec = ((lobeEndMs - lobeStartMs) / 1_000.0).toFloat()
                if (durationSec in 0.7f..12.0f &&
                    lobeAbsAngleDeg >= 20.0 &&
                    lobePeakG >= 0.12f
                ) {
                    val meanSpeed3d = if (lobeSpeed3dCount > 0) {
                        lobeSpeed3dSum / lobeSpeed3dCount.toDouble()
                    } else {
                        0.0
                    }
                    val radius = computeEffectiveTurnRadiusMeters(
                        speed3dMps = meanSpeed3d,
                        lateralAccelMps2 = lobePeakG.toDouble() * STANDARD_GRAVITY_MPS2
                    )
                    detected.add(
                        DetectedTurn(
                            startEpochMs = lobeStartMs,
                            endEpochMs = lobeEndMs,
                            durationSec = durationSec,
                            peakLateralG = lobePeakG,
                            isRightTurn = activeSign > 0,
                            peakLeanAngleDeg = computeLeanAngleDegrees(lobePeakG),
                            effectiveRadiusMeters = radius
                        )
                    )
                }
                activeSign = 0
                lobeStartMs = 0L
                lobeEndMs = 0L
                lobeAbsAngleDeg = 0.0
                lobePeakG = 0f
                lobeSpeed3dSum = 0.0
                lobeSpeed3dCount = 0
            }

            for (i in 1 until points.size) {
                val p0 = points[i - 1]
                val p1 = points[i]
                val dtSec = (p1.timestampEpochMs - p0.timestampEpochMs) / 1_000.0
                if (dtSec < 0.2 || dtSec > 4.0) {
                    flushLobe()
                    prevBearingDeg = null
                    prevStepMidMs = null
                    filteredG = 0.0
                    continue
                }

                val distMeters = GeoMath.haversineDistanceMeters(
                    lat1 = p0.latitude,
                    lon1 = p0.longitude,
                    lat2 = p1.latitude,
                    lon2 = p1.longitude
                )
                val horizSpeedMps = (distMeters / dtSec).coerceAtLeast(0.0)
                if (distMeters < 1.5 || horizSpeedMps < 2.2 || horizSpeedMps > 45.0) {
                    flushLobe()
                    prevBearingDeg = null
                    prevStepMidMs = null
                    filteredG = 0.0
                    continue
                }
                val speed3dMps = if (p1.speedMps > 0f) {
                    p1.speedMps.toDouble()
                } else {
                    hypot(horizSpeedMps, (p1.fusedAltitudeMeters - p0.fusedAltitudeMeters) / dtSec)
                }

                val currBearingDeg = computeBearingDegrees(
                    lat1 = p0.latitude,
                    lon1 = p0.longitude,
                    lat2 = p1.latitude,
                    lon2 = p1.longitude
                )
                val stepMidMs = (p0.timestampEpochMs + p1.timestampEpochMs) / 2L

                val lastBearing = prevBearingDeg
                val lastMidMs = prevStepMidMs
                prevBearingDeg = currBearingDeg
                prevStepMidMs = stepMidMs

                if (lastBearing == null || lastMidMs == null) continue
                val turnDtSec = ((stepMidMs - lastMidMs) / 1_000.0).coerceIn(0.2, 4.0)

                val deltaDeg = wrapAngleDeltaDegrees(currBearingDeg - lastBearing)
                val omegaRadSec = Math.toRadians(deltaDeg) / turnDtSec
                val rawG = ((horizSpeedMps * omegaRadSec) / STANDARD_GRAVITY_MPS2).coerceIn(-3.5, 3.5)
                filteredG = filteredG + 0.55 * (rawG - filteredG)

                val absFilteredG = abs(filteredG).toFloat()
                if (absFilteredG < 0.04f) {
                    flushLobe()
                    continue
                }

                val sign = if (filteredG > 0.0) 1 else -1
                if (activeSign == 0) {
                    activeSign = sign
                    lobeStartMs = lastMidMs
                    lobeEndMs = stepMidMs
                    lobeAbsAngleDeg = abs(deltaDeg)
                    lobePeakG = absFilteredG
                    lobeSpeed3dSum = speed3dMps
                    lobeSpeed3dCount = 1
                } else if (sign == activeSign) {
                    lobeEndMs = stepMidMs
                    lobeAbsAngleDeg += abs(deltaDeg)
                    lobePeakG = max(lobePeakG, absFilteredG)
                    lobeSpeed3dSum += speed3dMps
                    lobeSpeed3dCount += 1
                } else {
                    flushLobe()
                    activeSign = sign
                    lobeStartMs = lastMidMs
                    lobeEndMs = stepMidMs
                    lobeAbsAngleDeg = abs(deltaDeg)
                    lobePeakG = absFilteredG
                    lobeSpeed3dSum = speed3dMps
                    lobeSpeed3dCount = 1
                }
            }
            flushLobe()

            return summarizeTurns(detected, extraPeakG = null).let { summary ->
                if (summary.maxLateralG != null && summary.maxLateralG <= 0.05f) {
                    summary.copy(maxLateralG = null)
                } else {
                    summary
                }
            }
        }

        private fun wrapAngleDeltaDegrees(rawDelta: Double): Double {
            var d = rawDelta
            while (d > 180.0) d -= 360.0
            while (d < -180.0) d += 360.0
            return d
        }

        private fun computeBearingDegrees(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double
        ): Double = GeoMath.bearingDegrees(lat1, lon1, lat2, lon2).toDouble()
    }
}
