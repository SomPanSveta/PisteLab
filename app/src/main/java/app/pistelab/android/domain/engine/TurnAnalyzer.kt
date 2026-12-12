package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin in-memory IMU ski turn analyzer implementing `docs/SEGMENTATION_ENGINE.md` Section 7.
 *
 * Transforms linear acceleration from the phone's arbitrary pocket orientation into the world
 * East-North-Up (ENU) horizontal plane using the orientation quaternion (`TYPE_ROTATION_VECTOR`),
 * extracts the transverse component perpendicular to GPS `bearingDeg`, applies a 1.5 Hz low-pass
 * filter against ice chatter, detects valid carving turns via sign-changing zero-crossings
 * (`peak >= 0.25 G`, `duration 0.6 s – 8.0 s`), and emits 1-second peak `lateralG` without persisting
 * raw 50 Hz samples to SQLite.
 */
class TurnAnalyzer(
    private val config: Config = Config()
) {

    data class Config(
        val lowPassCutoffHz: Double = 1.5,
        val minTurnPeakG: Float = 0.25f,
        val minTurnDurationSec: Float = 0.6f,
        val maxTurnDurationSec: Float = 8.0f,
        val zeroCrossingDeadbandG: Double = 0.02,
        val maxSampleGapResetMs: Long = 1_500L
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
        val bearingDeg: Float
    )

    data class DetectedTurn(
        val startEpochMs: Long,
        val endEpochMs: Long,
        val durationSec: Float,
        val peakLateralG: Float,
        /** `true` = right turn (`lateralAccel > 0`), `false` = left turn (`lateralAccel < 0`). */
        val isRightTurn: Boolean
    )

    data class TurnMetricsSummary(
        val turnCount: Int,
        val leftTurnCount: Int,
        val rightTurnCount: Int,
        val maxLateralG: Float?,
        val avgTurnDurationSec: Float?,
        val turnSymmetryPct: Float?
    )

    private val completedTurns = ArrayList<DetectedTurn>()

    private var lastSampleEpochMs: Long? = null
    private var filteredLateralG: Double = 0.0

    // Active half-wave lobe between zero-crossings (+1 right, -1 left, 0 idle)
    private var activeLobeSign: Int = 0
    private var activeLobeStartEpochMs: Long = 0L
    private var activeLobeLastEpochMs: Long = 0L
    private var activeLobeLastOutsideDeadbandEpochMs: Long = 0L
    private var activeLobePeakAbsG: Float = 0f

    // 1-second peak lateralG accumulator for 1 Hz TrackPointEntity persistence
    private var windowPeakLateralG: Float? = null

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
            filteredLateralG = 0.0
            lastSampleEpochMs = null
        }

        val dtSec = if (lastSampleEpochMs == null) {
            NOMINAL_INITIAL_DT_SEC
        } else {
            ((sample.timestampEpochMs - lastSampleEpochMs!!) / 1_000.0)
                .coerceIn(0.001, 0.25)
        }

        val prevFilteredG = filteredLateralG
        val prevTimestampMs = lastSampleEpochMs ?: sample.timestampEpochMs

        val rc = 1.0 / (2.0 * PI * config.lowPassCutoffHz)
        val alpha = dtSec / (rc + dtSec)
        val nextFilteredG = prevFilteredG + alpha * (rawLateralG - prevFilteredG)

        filteredLateralG = nextFilteredG
        lastSampleEpochMs = sample.timestampEpochMs

        val absFilteredFloat = abs(nextFilteredG).toFloat()
        windowPeakLateralG = max(windowPeakLateralG ?: 0f, absFilteredFloat)

        evaluateZeroCrossingLobe(
            prevEpochMs = prevTimestampMs,
            prevG = prevFilteredG,
            currEpochMs = sample.timestampEpochMs,
            currG = nextFilteredG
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
        lastSampleEpochMs = null
        filteredLateralG = 0.0
        activeLobeSign = 0
        activeLobeStartEpochMs = 0L
        activeLobeLastEpochMs = 0L
        activeLobeLastOutsideDeadbandEpochMs = 0L
        activeLobePeakAbsG = 0f
        windowPeakLateralG = null
    }

    private fun evaluateZeroCrossingLobe(
        prevEpochMs: Long,
        prevG: Double,
        currEpochMs: Long,
        currG: Double
    ) {
        val deadband = config.zeroCrossingDeadbandG

        if (activeLobeSign == 0) {
            if (abs(currG) > deadband) {
                activeLobeSign = if (currG > 0.0) 1 else -1
                activeLobeStartEpochMs = currEpochMs
                activeLobeLastEpochMs = currEpochMs
                activeLobeLastOutsideDeadbandEpochMs = currEpochMs
                activeLobePeakAbsG = abs(currG).toFloat()
            }
            return
        }

        val signedValue = currG * activeLobeSign
        if (signedValue > deadband) {
            activeLobePeakAbsG = max(activeLobePeakAbsG, abs(currG).toFloat())
            activeLobeLastEpochMs = currEpochMs
            activeLobeLastOutsideDeadbandEpochMs = currEpochMs
            return
        }

        if (signedValue >= -deadband) {
            // Inside deadband (straight skiing / transition): close a valid turn after brief hold
            // so straight traverses do not discard valid turns or inflate turn duration.
            activeLobeLastEpochMs = currEpochMs
            if (activeLobePeakAbsG >= config.minTurnPeakG &&
                currEpochMs - activeLobeLastOutsideDeadbandEpochMs >= STRAIGHT_EXIT_HOLD_MS
            ) {
                val closeEndMs = activeLobeLastOutsideDeadbandEpochMs.coerceAtLeast(activeLobeStartEpochMs)
                commitLobeIfValid(
                    sign = activeLobeSign,
                    startMs = activeLobeStartEpochMs,
                    endMs = closeEndMs,
                    peakAbsG = activeLobePeakAbsG
                )
                activeLobeSign = 0
                activeLobeStartEpochMs = 0L
                activeLobeLastEpochMs = 0L
                activeLobeLastOutsideDeadbandEpochMs = 0L
                activeLobePeakAbsG = 0f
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
            // prevG had already entered the negative deadband side on an earlier sample
            activeLobeLastOutsideDeadbandEpochMs.coerceIn(activeLobeStartEpochMs, currEpochMs)
        }

        commitLobeIfValid(
            sign = activeLobeSign,
            startMs = activeLobeStartEpochMs,
            endMs = crossingEpochMs,
            peakAbsG = activeLobePeakAbsG
        )

        activeLobeSign = if (currG > 0.0) 1 else -1
        activeLobeStartEpochMs = crossingEpochMs
        activeLobeLastEpochMs = currEpochMs
        activeLobeLastOutsideDeadbandEpochMs = currEpochMs
        activeLobePeakAbsG = abs(currG).toFloat()
    }

    private fun flushActiveLobeIfValid(endEpochMs: Long) {
        if (activeLobeSign != 0 && endEpochMs > activeLobeStartEpochMs) {
            commitLobeIfValid(
                sign = activeLobeSign,
                startMs = activeLobeStartEpochMs,
                endMs = endEpochMs,
                peakAbsG = activeLobePeakAbsG
            )
        }
        activeLobeSign = 0
        activeLobeStartEpochMs = 0L
        activeLobeLastEpochMs = 0L
        activeLobeLastOutsideDeadbandEpochMs = 0L
        activeLobePeakAbsG = 0f
    }

    private fun commitLobeIfValid(
        sign: Int,
        startMs: Long,
        endMs: Long,
        peakAbsG: Float
    ) {
        val durationSec = ((endMs - startMs).coerceAtLeast(0L) / 1_000.0).toFloat()
        if (peakAbsG >= config.minTurnPeakG &&
            durationSec >= config.minTurnDurationSec &&
            durationSec <= config.maxTurnDurationSec
        ) {
            completedTurns.add(
                DetectedTurn(
                    startEpochMs = startMs,
                    endEpochMs = endMs,
                    durationSec = durationSec,
                    peakLateralG = peakAbsG,
                    isRightTurn = sign > 0
                )
            )
        }
    }

    private fun summarizeTurns(
        turns: List<DetectedTurn>,
        extraPeakG: Float?
    ): TurnMetricsSummary {
        val rightCount = turns.count { it.isRightTurn }
        val leftCount = turns.size - rightCount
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
                turnSymmetryPct = null
            )
        }

        val avgDuration = turns.map { it.durationSec.toDouble() }.average().toFloat()
        val symmetryPct = (1.0f - abs(leftCount - rightCount).toFloat() / total.toFloat()) * 100.0f

        return TurnMetricsSummary(
            turnCount = total,
            leftTurnCount = leftCount,
            rightTurnCount = rightCount,
            maxLateralG = resolvedPeakG,
            avgTurnDurationSec = avgDuration,
            turnSymmetryPct = symmetryPct.coerceIn(0f, 100f)
        )
    }

    companion object {
        const val STANDARD_GRAVITY_MPS2 = 9.80665
        private const val NOMINAL_INITIAL_DT_SEC = 0.02
        private const val STRAIGHT_EXIT_HOLD_MS = 400L

        /**
         * Rotates phone-frame linear acceleration `(linearAccelX, linearAccelY, linearAccelZ)` into
         * the world East-North-Up (ENU) frame via the unit orientation quaternion `(qx, qy, qz, qw)`,
         * then projects onto the horizontal right-hand vector perpendicular to GPS `bearingDeg`
         * (`0° = North`, `90° = East`) and converts to `G`.
         */
        fun projectBodyAccelToLateralG(sample: ImuSample): Double {
            val (aEast, aNorth, _) = rotateBodyToWorldEnu(
                vx = sample.linearAccelX.toDouble(),
                vy = sample.linearAccelY.toDouble(),
                vz = sample.linearAccelZ.toDouble(),
                qxRaw = sample.quatX.toDouble(),
                qyRaw = sample.quatY.toDouble(),
                qzRaw = sample.quatZ.toDouble(),
                qwRaw = sample.quatW.toDouble()
            )

            val bearingRad = Math.toRadians(sample.bearingDeg.toDouble())
            // Travel unit vector in ENU: (sin(bearing), cos(bearing))
            // Right-hand perpendicular unit vector (+90° CW): (cos(bearing), -sin(bearing))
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
            val (qx, qy, qz, qw) = if (normSq > 1e-12) {
                val invNorm = 1.0 / sqrt(normSq)
                Quadruple(qxRaw * invNorm, qyRaw * invNorm, qzRaw * invNorm, qwRaw * invNorm)
            } else {
                Quadruple(0.0, 0.0, 0.0, 1.0)
            }

            // t = 2 * (q_vec x v)
            val tx = 2.0 * (qy * vz - qz * vy)
            val ty = 2.0 * (qz * vx - qx * vz)
            val tz = 2.0 * (qx * vy - qy * vx)

            // v' = v + qw * t + (q_vec x t)
            val wx = vx + qw * tx + (qy * tz - qz * ty)
            val wy = vy + qw * ty + (qz * tx - qx * tz)
            val wz = vz + qw * tz + (qx * ty - qy * tx)

            return Triple(wx, wy, wz)
        }

        private data class Quadruple(
            val x: Double,
            val y: Double,
            val z: Double,
            val w: Double
        )

        /**
         * Pure-Kotlin GPS-trajectory turn estimator used as an automatic fallback when 50 Hz IMU
         * turn telemetry is unavailable (e.g., GPX imports, trimmed sessions, or devices without a
         * gyroscope).
         *
         * Computes signed heading rate `omega` between consecutive moving GPS samples (`>= 2.2 m/s`,
         * step `>= 1.5 m`), converts to centripetal lateral G (`v * omega / g`, `+` = right turn,
         * `-` = left turn), smooths GPS jitter, and counts valid carving turn lobes (`>= 20°`
         * cumulative heading change, `0.7 s – 12.0 s`, peak `>= 0.12 G`).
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
            var overallPeakG = 0f

            fun flushLobe() {
                if (activeSign == 0) return
                val durationSec = ((lobeEndMs - lobeStartMs) / 1_000.0).toFloat()
                if (durationSec in 0.7f..12.0f &&
                    lobeAbsAngleDeg >= 20.0 &&
                    lobePeakG >= 0.12f
                ) {
                    detected.add(
                        DetectedTurn(
                            startEpochMs = lobeStartMs,
                            endEpochMs = lobeEndMs,
                            durationSec = durationSec,
                            peakLateralG = lobePeakG,
                            isRightTurn = activeSign > 0
                        )
                    )
                    overallPeakG = max(overallPeakG, lobePeakG)
                }
                activeSign = 0
                lobeStartMs = 0L
                lobeEndMs = 0L
                lobeAbsAngleDeg = 0.0
                lobePeakG = 0f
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
                val speedMps = (distMeters / dtSec).coerceAtLeast(0.0)
                if (distMeters < 1.5 || speedMps < 2.2 || speedMps > 45.0) {
                    flushLobe()
                    prevBearingDeg = null
                    prevStepMidMs = null
                    filteredG = 0.0
                    continue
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

                var deltaDeg = currBearingDeg - lastBearing
                while (deltaDeg > 180.0) deltaDeg -= 360.0
                while (deltaDeg < -180.0) deltaDeg += 360.0

                val omegaRadSec = Math.toRadians(deltaDeg) / turnDtSec
                val rawG = ((speedMps * omegaRadSec) / STANDARD_GRAVITY_MPS2).coerceIn(-3.5, 3.5)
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
                } else if (sign == activeSign) {
                    lobeEndMs = stepMidMs
                    lobeAbsAngleDeg += abs(deltaDeg)
                    lobePeakG = max(lobePeakG, absFilteredG)
                } else {
                    flushLobe()
                    activeSign = sign
                    lobeStartMs = lastMidMs
                    lobeEndMs = stepMidMs
                    lobeAbsAngleDeg = abs(deltaDeg)
                    lobePeakG = absFilteredG
                }
            }
            flushLobe()

            if (detected.isEmpty()) {
                return TurnMetricsSummary(
                    turnCount = 0,
                    leftTurnCount = 0,
                    rightTurnCount = 0,
                    maxLateralG = null,
                    avgTurnDurationSec = null,
                    turnSymmetryPct = null
                )
            }

            val leftCount = detected.count { !it.isRightTurn }
            val rightCount = detected.count { it.isRightTurn }
            val total = detected.size
            val avgDuration = detected.map { it.durationSec.toDouble() }.average().toFloat()
            val symmetryPct = ((1.0f - abs(leftCount - rightCount).toFloat() / total.toFloat()) * 100.0f)
                .coerceIn(0f, 100f)

            return TurnMetricsSummary(
                turnCount = total,
                leftTurnCount = leftCount,
                rightTurnCount = rightCount,
                maxLateralG = overallPeakG.takeIf { it > 0.05f },
                avgTurnDurationSec = avgDuration,
                turnSymmetryPct = symmetryPct
            )
        }

        private fun computeBearingDegrees(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double
        ): Double {
            val phi1 = Math.toRadians(lat1)
            val phi2 = Math.toRadians(lat2)
            val dLon = Math.toRadians(lon2 - lon1)
            val y = sin(dLon) * cos(phi2)
            val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
            return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        }
    }
}
