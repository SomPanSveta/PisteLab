package app.pistelab.android.domain.engine

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin WGS-84 geodesic, local East-North-Up (ENU) projection, 2D ENU Kalman/RTS trajectory
 * smoothing, and temperature-compensated differential hypsometry utilities.
 *
 * Zero `android.*` dependencies so all physics algorithms execute fast on any JVM.
 */
object GeoMath {

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val SEA_LEVEL_PRESSURE_HPA = 1_013.25
    private const val ISA_SCALE_METERS = 44_330.0
    private const val ISA_EXPONENT = 0.190294957

    // WGS-84 reference ellipsoid parameters
    const val WGS84_SEMI_MAJOR_AXIS_METERS = 6_378_137.0
    const val WGS84_ECCENTRICITY_SQUARED = 6.694379990141316e-3

    // Atmospheric & gravitational physical constants (SI)
    const val DRY_AIR_GAS_CONSTANT_J_PER_KG_K = 287.058
    const val STANDARD_GRAVITY_MPS2 = 9.80665
    const val STANDARD_LAPSE_RATE_K_PER_M = -0.0065
    const val CELSIUS_TO_KELVIN_OFFSET = 273.15
    const val WINTER_FALLBACK_AIR_TEMP_KELVIN = 270.15 // -3.0 °C alpine winter baseline

    /** `tan(60°)` — upper physical terrain slope bound for 3D distance & speed calculations. */
    const val MAX_TERRAIN_SLOPE_TAN = 1.7320508075688772

    data class EnuCoordinate(
        val eastMeters: Double,
        val northMeters: Double,
        val upMeters: Double
    )

    data class EnuKinematicsState(
        val eastMeters: Double,
        val northMeters: Double,
        val velEastMps: Double,
        val velNorthMps: Double
    ) {
        val horizontalSpeedMps: Double
            get() = hypot(velEastMps, velNorthMps)
    }

    /**
     * Local Cartesian East-North-Up (ENU) tangent frame anchored at the first valid fix
     * `(lat0Deg, lon0Deg, alt0Meters)` of a session using WGS-84 prime-vertical (`R_N`) and
     * meridional (`R_M`) radii of curvature with `(R + h0)` elevation scaling.
     *
     * Horizontal scale uses fixed `alt0Meters` so vertical GPS noise never couples into `(E, N)`.
     */
    class EnuOrigin(
        val lat0Deg: Double,
        val lon0Deg: Double,
        val alt0Meters: Double = 0.0
    ) {
        val phi0Rad: Double = Math.toRadians(lat0Deg)
        val lambda0Rad: Double = Math.toRadians(lon0Deg)
        val safeAlt0Meters: Double = if (alt0Meters.isFinite()) {
            alt0Meters.coerceIn(-500.0, 9_000.0)
        } else {
            0.0
        }

        val radiusPrimeVerticalMeters: Double
        val radiusMeridionalMeters: Double
        private val metersPerRadEast: Double
        private val metersPerRadNorth: Double

        init {
            val sinPhi = sin(phi0Rad)
            val cosPhi = cos(phi0Rad)
            val oneMinusE2Sin2 = (1.0 - WGS84_ECCENTRICITY_SQUARED * sinPhi * sinPhi)
                .coerceAtLeast(1e-9)
            val sqrtTerm = sqrt(oneMinusE2Sin2)
            radiusPrimeVerticalMeters = WGS84_SEMI_MAJOR_AXIS_METERS / sqrtTerm
            radiusMeridionalMeters =
                (WGS84_SEMI_MAJOR_AXIS_METERS * (1.0 - WGS84_ECCENTRICITY_SQUARED)) /
                    (oneMinusE2Sin2 * sqrtTerm)
            metersPerRadEast = (radiusPrimeVerticalMeters + safeAlt0Meters) * cosPhi
            metersPerRadNorth = radiusMeridionalMeters + safeAlt0Meters
        }

        fun project(
            latDeg: Double,
            lonDeg: Double,
            altMeters: Double = safeAlt0Meters
        ): EnuCoordinate {
            var dLonDeg = lonDeg - lon0Deg
            while (dLonDeg > 180.0) dLonDeg -= 360.0
            while (dLonDeg < -180.0) dLonDeg += 360.0
            val dLatDeg = latDeg - lat0Deg

            val east = metersPerRadEast * Math.toRadians(dLonDeg)
            val north = metersPerRadNorth * Math.toRadians(dLatDeg)
            val up = altMeters - safeAlt0Meters
            return EnuCoordinate(eastMeters = east, northMeters = north, upMeters = up)
        }

        fun toWgs84(
            eastMeters: Double,
            northMeters: Double,
            upMeters: Double = 0.0
        ): Triple<Double, Double, Double> {
            val latDeg = if (abs(metersPerRadNorth) > 1e-6) {
                lat0Deg + Math.toDegrees(northMeters / metersPerRadNorth)
            } else {
                lat0Deg
            }
            val lonDeg = if (abs(metersPerRadEast) > 1e-6) {
                var rawLon = lon0Deg + Math.toDegrees(eastMeters / metersPerRadEast)
                while (rawLon > 180.0) rawLon -= 360.0
                while (rawLon < -180.0) rawLon += 360.0
                rawLon
            } else {
                lon0Deg
            }
            return Triple(latDeg, lonDeg, safeAlt0Meters + upMeters)
        }
    }

    /**
     * Lightweight decoupled 2D Constant-Velocity Kalman filter (with optional batch RTS backward
     * smoother) in the local WGS-84 ENU horizontal plane.
     *
     * Eliminates horizontal GPS zig-zag coordinate chatter before computing 3D distance, spatial
     * chord slope, and fallback ground speed. All covariance updates use the symmetric Joseph form.
     */
    class EnuKalmanFilter2D(
        private val processAccelStdMps2: Double = 2.5,
        private val minAxisStdMeters: Double = 1.5,
        private val maxGapResetSec: Double = 15.0
    ) {
        private val eastAxis = AxisCvFilter()
        private val northAxis = AxisCvFilter()
        private var lastTimestampEpochMs: Long? = null
        private var zuptAnchorEast: Double? = null
        private var zuptAnchorNorth: Double? = null

        fun reset() {
            eastAxis.reset()
            northAxis.reset()
            lastTimestampEpochMs = null
            zuptAnchorEast = null
            zuptAnchorNorth = null
        }

        fun update(
            timestampEpochMs: Long,
            measEastMeters: Double,
            measNorthMeters: Double,
            horizontalAccuracyMeters: Float,
            explicitDtSec: Double? = null,
            isLowMotionCandidate: Boolean = false,
            isZuptActive: Boolean = false
        ): EnuKinematicsState {
            val rAxisVar = axisMeasurementVariance(horizontalAccuracyMeters)
            val prevMs = lastTimestampEpochMs
            val dtSec = explicitDtSec ?: if (prevMs == null) {
                0.0
            } else {
                (timestampEpochMs - prevMs) / 1_000.0
            }
            lastTimestampEpochMs = timestampEpochMs

            if (prevMs == null || dtSec <= 0.0 || dtSec > maxGapResetSec) {
                val initVelVar = if (isLowMotionCandidate || isZuptActive) 0.04 else 25.0
                eastAxis.initialize(measEastMeters, rAxisVar, initVelVar)
                northAxis.initialize(measNorthMeters, rAxisVar, initVelVar)
                zuptAnchorEast = if (isZuptActive) measEastMeters else null
                zuptAnchorNorth = if (isZuptActive) measNorthMeters else null
            } else if (isZuptActive) {
                if (zuptAnchorEast == null || zuptAnchorNorth == null) {
                    zuptAnchorEast = eastAxis.pos
                    zuptAnchorNorth = northAxis.pos
                }
                eastAxis.stepZupt(zuptAnchorEast!!, dtSec)
                northAxis.stepZupt(zuptAnchorNorth!!, dtSec)
            } else {
                zuptAnchorEast = null
                zuptAnchorNorth = null
                val effectiveAccelStd = if (isLowMotionCandidate) 0.05 else processAccelStdMps2
                val qAccelVar = effectiveAccelStd * effectiveAccelStd
                val effectiveRVar = if (isLowMotionCandidate) max(rAxisVar * 12.0, 144.0) else rAxisVar
                eastAxis.step(
                    measPos = measEastMeters,
                    dtSec = dtSec,
                    qAccelVar = qAccelVar,
                    rVar = effectiveRVar,
                    allowVelocitySeed = !isLowMotionCandidate
                )
                northAxis.step(
                    measPos = measNorthMeters,
                    dtSec = dtSec,
                    qAccelVar = qAccelVar,
                    rVar = effectiveRVar,
                    allowVelocitySeed = !isLowMotionCandidate
                )
            }

            return EnuKinematicsState(
                eastMeters = eastAxis.pos,
                northMeters = northAxis.pos,
                velEastMps = eastAxis.vel,
                velNorthMps = northAxis.vel
            )
        }

        data class EnuBatchSample(
            val timestampEpochMs: Long,
            val eastMeters: Double,
            val northMeters: Double,
            val horizontalAccuracyMeters: Float,
            val isLowMotionCandidate: Boolean = false,
            val isZuptActive: Boolean = false
        )

        /**
         * Runs forward 2D Kalman filtering followed by a backward Rauch-Tung-Striebel (RTS) pass
         * within each contiguous recording segment (`dt <= maxGapResetSec`), removing phase lag on
         * carving turns and switchbacks.
         */
        fun smoothBatch(samples: List<EnuBatchSample>): List<EnuKinematicsState> {
            val n = samples.size
            if (n == 0) return emptyList()
            if (n == 1) {
                val s = samples[0]
                return listOf(
                    EnuKinematicsState(
                        eastMeters = s.eastMeters,
                        northMeters = s.northMeters,
                        velEastMps = 0.0,
                        velNorthMps = 0.0
                    )
                )
            }

            val qAccelVar = processAccelStdMps2 * processAccelStdMps2
            val eastSmooth = smoothAxisRts(
                n = n,
                getTimestampMs = { samples[it].timestampEpochMs },
                getMeasPos = { samples[it].eastMeters },
                getMeasVar = { axisMeasurementVariance(samples[it].horizontalAccuracyMeters) },
                isLowMotion = { samples[it].isLowMotionCandidate },
                isZupt = { samples[it].isZuptActive },
                qAccelVar = qAccelVar,
                maxGapSec = maxGapResetSec
            )
            val northSmooth = smoothAxisRts(
                n = n,
                getTimestampMs = { samples[it].timestampEpochMs },
                getMeasPos = { samples[it].northMeters },
                getMeasVar = { axisMeasurementVariance(samples[it].horizontalAccuracyMeters) },
                isLowMotion = { samples[it].isLowMotionCandidate },
                isZupt = { samples[it].isZuptActive },
                qAccelVar = qAccelVar,
                maxGapSec = maxGapResetSec
            )

            return List(n) { idx ->
                EnuKinematicsState(
                    eastMeters = eastSmooth.first[idx],
                    northMeters = northSmooth.first[idx],
                    velEastMps = eastSmooth.second[idx],
                    velNorthMps = northSmooth.second[idx]
                )
            }
        }

        private fun axisMeasurementVariance(horizontalAccuracyMeters: Float): Double {
            val safeAcc = if (horizontalAccuracyMeters.isFinite() && horizontalAccuracyMeters > 0f) {
                horizontalAccuracyMeters.toDouble()
            } else {
                6.0
            }
            val minVar = minAxisStdMeters * minAxisStdMeters
            // 2D radial accuracy sigma_2D^2 = sigma_E^2 + sigma_N^2 -> per-axis variance = 0.5 * acc^2
            return max(0.5 * safeAcc * safeAcc, minVar)
        }

        private class AxisCvFilter {
            var pos: Double = 0.0
            var vel: Double = 0.0
            var p00: Double = 10.0
            var p01: Double = 0.0
            var p11: Double = 25.0
            private var initialized: Boolean = false
            private var hasVelocitySeed: Boolean = false

            fun reset() {
                pos = 0.0
                vel = 0.0
                p00 = 10.0
                p01 = 0.0
                p11 = 25.0
                initialized = false
                hasVelocitySeed = false
            }

            fun initialize(measPos: Double, rVar: Double, initVelVar: Double = 25.0) {
                pos = measPos
                vel = 0.0
                p00 = rVar
                p01 = 0.0
                p11 = initVelVar
                initialized = true
                hasVelocitySeed = false
            }

            fun step(
                measPos: Double,
                dtSec: Double,
                qAccelVar: Double,
                rVar: Double,
                allowVelocitySeed: Boolean = true
            ): AxisForwardRecord {
                if (!initialized) {
                    initialize(measPos, rVar)
                    return AxisForwardRecord(
                        posPred = measPos,
                        velPred = 0.0,
                        p00Pred = rVar,
                        p01Pred = 0.0,
                        p11Pred = 25.0,
                        posFilt = measPos,
                        velFilt = 0.0,
                        p00Filt = rVar,
                        p01Filt = 0.0,
                        p11Filt = 25.0,
                        dtFromPrevSec = 0.0,
                        isBlockStart = true
                    )
                }

                if (!hasVelocitySeed && allowVelocitySeed && dtSec in 0.05..10.0) {
                    vel = (measPos - pos) / dtSec
                    p11 = max(p11, 25.0)
                    hasVelocitySeed = true
                } else if (!allowVelocitySeed) {
                    vel *= 0.15
                    p11 = kotlin.math.min(p11, 0.04)
                }

                val dt2 = dtSec * dtSec
                val dt3 = dt2 * dtSec
                val dt4 = dt2 * dt2

                val posPred = pos + vel * dtSec
                val velPred = vel

                val q00 = 0.25 * qAccelVar * dt4
                val q01 = 0.5 * qAccelVar * dt3
                val q11 = qAccelVar * dt2

                val p00m = p00 + 2.0 * dtSec * p01 + dt2 * p11 + q00
                val p01m = p01 + dtSec * p11 + q01
                val p11m = p11 + q11

                val innov = measPos - posPred
                val s = (p00m + rVar).coerceAtLeast(1e-12)
                val k0 = p00m / s
                val k1 = p01m / s

                pos = posPred + k0 * innov
                vel = velPred + k1 * innov

                // Closed-form Joseph covariance update: P+ = (I - K H) P- (I - K H)^T + R K K^T
                val c = 1.0 - k0
                p00 = (c * c * p00m + k0 * k0 * rVar).coerceAtLeast(1e-12)
                p01 = c * (-k1 * p00m + p01m) + k0 * k1 * rVar
                p11 = (k1 * k1 * p00m - 2.0 * k1 * p01m + p11m + k1 * k1 * rVar).coerceAtLeast(1e-12)

                return AxisForwardRecord(
                    posPred = posPred,
                    velPred = velPred,
                    p00Pred = p00m,
                    p01Pred = p01m,
                    p11Pred = p11m,
                    posFilt = pos,
                    velFilt = vel,
                    p00Filt = p00,
                    p01Filt = p01,
                    p11Filt = p11,
                    dtFromPrevSec = dtSec,
                    isBlockStart = false
                )
            }

            /**
             * Zero-Velocity Update (ZUPT): applies `v = 0` measurement (`R_v = 0.0025 (m/s)^2`)
             * in Joseph form and freezes horizontal position drift onto [anchorPos] so multipath
             * GPS spiderweb chatter while standing still accumulates zero phantom distance.
             */
            fun stepZupt(anchorPos: Double, dtSec: Double): AxisForwardRecord {
                if (!initialized) {
                    initialize(anchorPos, 1.0)
                }
                val posPred = anchorPos
                val velPred = vel
                val qVel = 1e-4 * dtSec * dtSec
                val p00m = p00.coerceAtLeast(0.25)
                val p01m = 0.0
                val p11m = (p11 + qVel).coerceAtLeast(1e-6)

                val rVel = 0.0025
                val s = p11m + rVel
                val k1 = p11m / s
                val c1 = 1.0 - k1

                pos = anchorPos
                vel = velPred + k1 * (0.0 - velPred)
                p00 = p00m
                p01 = 0.0
                p11 = (c1 * c1 * p11m + k1 * k1 * rVel).coerceAtLeast(1e-9)

                return AxisForwardRecord(
                    posPred = posPred,
                    velPred = velPred,
                    p00Pred = p00m,
                    p01Pred = p01m,
                    p11Pred = p11m,
                    posFilt = pos,
                    velFilt = vel,
                    p00Filt = p00,
                    p01Filt = p01,
                    p11Filt = p11,
                    dtFromPrevSec = dtSec,
                    isBlockStart = false,
                    isZuptPinned = true
                )
            }
        }

        private data class AxisForwardRecord(
            val posPred: Double,
            val velPred: Double,
            val p00Pred: Double,
            val p01Pred: Double,
            val p11Pred: Double,
            val posFilt: Double,
            val velFilt: Double,
            val p00Filt: Double,
            val p01Filt: Double,
            val p11Filt: Double,
            val dtFromPrevSec: Double,
            val isBlockStart: Boolean,
            val isZuptPinned: Boolean = false
        )

        private fun smoothAxisRts(
            n: Int,
            getTimestampMs: (Int) -> Long,
            getMeasPos: (Int) -> Double,
            getMeasVar: (Int) -> Double,
            isLowMotion: (Int) -> Boolean,
            isZupt: (Int) -> Boolean,
            qAccelVar: Double,
            maxGapSec: Double
        ): Pair<DoubleArray, DoubleArray> {
            val filter = AxisCvFilter()
            val records = arrayOfNulls<AxisForwardRecord>(n)
            var zuptAnchor: Double? = null

            for (i in 0 until n) {
                val pMeas = getMeasPos(i)
                val rVar = getMeasVar(i)
                val lowMot = isLowMotion(i)
                val zupt = isZupt(i)
                if (i == 0) {
                    filter.initialize(pMeas, rVar)
                    zuptAnchor = if (zupt) pMeas else null
                    records[0] = AxisForwardRecord(
                        posPred = pMeas,
                        velPred = 0.0,
                        p00Pred = rVar,
                        p01Pred = 0.0,
                        p11Pred = 25.0,
                        posFilt = pMeas,
                        velFilt = 0.0,
                        p00Filt = rVar,
                        p01Filt = 0.0,
                        p11Filt = 25.0,
                        dtFromPrevSec = 0.0,
                        isBlockStart = true,
                        isZuptPinned = zupt
                    )
                } else {
                    val dtSec = (getTimestampMs(i) - getTimestampMs(i - 1)) / 1_000.0
                    if (dtSec <= 0.0 || dtSec > maxGapSec) {
                        filter.initialize(pMeas, rVar)
                        zuptAnchor = if (zupt) pMeas else null
                        records[i] = AxisForwardRecord(
                            posPred = pMeas,
                            velPred = 0.0,
                            p00Pred = rVar,
                            p01Pred = 0.0,
                            p11Pred = 25.0,
                            posFilt = pMeas,
                            velFilt = 0.0,
                            p00Filt = rVar,
                            p01Filt = 0.0,
                            p11Filt = 25.0,
                            dtFromPrevSec = dtSec,
                            isBlockStart = true,
                            isZuptPinned = zupt
                        )
                    } else if (zupt) {
                        if (zuptAnchor == null) {
                            zuptAnchor = filter.pos
                        }
                        records[i] = filter.stepZupt(zuptAnchor!!, dtSec)
                    } else {
                        zuptAnchor = null
                        val stepQ = if (lowMot) 0.15 * 0.15 else qAccelVar
                        val stepR = if (lowMot) max(rVar * 4.0, 16.0) else rVar
                        records[i] = filter.step(
                            measPos = pMeas,
                            dtSec = dtSec,
                            qAccelVar = stepQ,
                            rVar = stepR,
                            allowVelocitySeed = !lowMot
                        )
                    }
                }
            }

            val smoothPos = DoubleArray(n)
            val smoothVel = DoubleArray(n)
            smoothPos[n - 1] = records[n - 1]!!.posFilt
            smoothVel[n - 1] = records[n - 1]!!.velFilt

            for (k in (n - 2) downTo 0) {
                val curr = records[k]!!
                val next = records[k + 1]!!
                if (next.isBlockStart || curr.isZuptPinned) {
                    smoothPos[k] = curr.posFilt
                    smoothVel[k] = if (curr.isZuptPinned) 0.0 else curr.velFilt
                    continue
                }

                val dt = next.dtFromPrevSec
                // Regularized inverse of P_{k+1|k}
                val a00 = next.p00Pred + 1e-12
                val a01 = next.p01Pred
                val a11 = next.p11Pred + 1e-12
                val det = a00 * a11 - a01 * a01
                if (det <= 1e-18) {
                    smoothPos[k] = curr.posFilt
                    smoothVel[k] = curr.velFilt
                    continue
                }
                val invDet = 1.0 / det
                val inv00 = a11 * invDet
                val inv01 = -a01 * invDet
                val inv11 = a00 * invDet

                // M = P_{k|k} * F_{k+1}^T where F = [[1, dt], [0, 1]] -> F^T = [[1, 0], [dt, 1]]
                val m00 = curr.p00Filt + dt * curr.p01Filt
                val m01 = curr.p01Filt
                val m10 = curr.p01Filt + dt * curr.p11Filt
                val m11 = curr.p11Filt

                // G_k = M * inv(P_{k+1|k})
                val g00 = m00 * inv00 + m01 * inv01
                val g01 = m00 * inv01 + m01 * inv11
                val g10 = m10 * inv00 + m11 * inv01
                val g11 = m10 * inv01 + m11 * inv11

                val diffPos = smoothPos[k + 1] - next.posPred
                val diffVel = smoothVel[k + 1] - next.velPred

                smoothPos[k] = curr.posFilt + g00 * diffPos + g01 * diffVel
                smoothVel[k] = curr.velFilt + g10 * diffPos + g11 * diffVel
            }

            return smoothPos to smoothVel
        }
    }

    fun haversineDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        if (lat1 == lat2 && lon1 == lon2) return 0.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)

        val sinLat = sin(dLat * 0.5)
        val sinLon = sin(dLon * 0.5)
        val a = (sinLat * sinLat + cos(radLat1) * cos(radLat2) * sinLon * sinLon)
            .coerceIn(0.0, 1.0)
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun distance3dMeters(
        horizontalDistanceMeters: Double,
        alt1Meters: Double,
        alt2Meters: Double
    ): Double = hypot(horizontalDistanceMeters, alt2Meters - alt1Meters)

    /**
     * Computes 3D step distance while clamping vertical displacement to a physically plausible
     * terrain slope (`|dAlt| <= horiz * maxSlopeTan`), preventing raw GPS elevation glitches
     * from fabricating impossible 3D distances or speeds when moving slowly or standing still.
     */
    fun clampedDistance3dMeters(
        horizontalDistanceMeters: Double,
        alt1Meters: Double,
        alt2Meters: Double,
        maxSlopeTan: Double = MAX_TERRAIN_SLOPE_TAN
    ): Double {
        val maxVert = (horizontalDistanceMeters * maxSlopeTan).coerceAtLeast(0.0)
        val clampedDeltaAlt = (alt2Meters - alt1Meters).coerceIn(-maxVert, maxVert)
        return hypot(horizontalDistanceMeters, clampedDeltaAlt)
    }

    fun slopeDegrees(
        deltaAltMeters: Double,
        horizontalDistanceMeters: Double
    ): Float {
        if (horizontalDistanceMeters <= 1e-6 && abs(deltaAltMeters) <= 1e-6) return 0f
        return Math.toDegrees(atan2(abs(deltaAltMeters), horizontalDistanceMeters)).toFloat()
    }

    fun bearingDegrees(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Float {
        if (lat1 == lat2 && lon1 == lon2) return 0f
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)

        val y = sin(dLon) * cos(radLat2)
        val x = cos(radLat1) * sin(radLat2) - sin(radLat1) * cos(radLat2) * cos(dLon)
        val deg = (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        return deg.toFloat()
    }

    /**
     * Temperature-compensated differential hypsometric equation:
     * `deltaAlt = -(R_d * T_air / g_0) * ln(P_curr / P_prev)`.
     *
     * Eliminates the systematic +5–9 % winter overestimation of standard +15 °C sea-level ISA.
     */
    fun hypsometricDeltaAltitudeMeters(
        prevPressureHpa: Double,
        currPressureHpa: Double,
        airTempKelvin: Double = WINTER_FALLBACK_AIR_TEMP_KELVIN
    ): Double {
        require(prevPressureHpa > 0.0 && currPressureHpa > 0.0) {
            "Pressures must be positive, got $prevPressureHpa -> $currPressureHpa hPa"
        }
        val safeTempK = airTempKelvin.coerceIn(215.0, 325.0)
        return -(DRY_AIR_GAS_CONSTANT_J_PER_KG_K * safeTempK / STANDARD_GRAVITY_MPS2) *
            ln(currPressureHpa / prevPressureHpa)
    }

    /**
     * Exact analytical inverse of [hypsometricDeltaAltitudeMeters] for an isothermal air column
     * at [airTempKelvin], useful for winter synthetic barometer generation.
     */
    fun altitudeToHypsometricPressureHpa(
        altitudeMeters: Double,
        airTempKelvin: Double = WINTER_FALLBACK_AIR_TEMP_KELVIN,
        seaLevelPressureHpa: Double = SEA_LEVEL_PRESSURE_HPA
    ): Double {
        val safeTempK = airTempKelvin.coerceIn(215.0, 325.0)
        val exponent = -(STANDARD_GRAVITY_MPS2 * altitudeMeters) /
            (DRY_AIR_GAS_CONSTANT_J_PER_KG_K * safeTempK)
        return seaLevelPressureHpa * exp(exponent)
    }

    /**
     * Converts atmospheric pressure in hPa to standard ISA barometric altitude in meters.
     */
    fun pressureToStandardAltitudeMeters(pressureHpa: Double): Double {
        require(pressureHpa > 0.0) { "Pressure must be positive, got $pressureHpa hPa" }
        return ISA_SCALE_METERS * (1.0 - (pressureHpa / SEA_LEVEL_PRESSURE_HPA).pow(ISA_EXPONENT))
    }

    /**
     * Inverse ISA formula converting standard altitude in meters to pressure in hPa.
     */
    fun standardAltitudeToPressureHpa(altitudeMeters: Double): Double {
        val ratio = (1.0 - altitudeMeters / ISA_SCALE_METERS).coerceAtLeast(1e-6)
        return SEA_LEVEL_PRESSURE_HPA * ratio.pow(1.0 / ISA_EXPONENT)
    }
}
