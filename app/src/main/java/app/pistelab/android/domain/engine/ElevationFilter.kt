package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Physics Engine v2 stateful & bidirectional batch altimeter, 2D ENU trajectory smoother, 3D GNSS
 * Doppler velocity calculator, and 25 m spatial-chord slope estimator.
 *
 * Key physics upgrades:
 * 1. **2D WGS-84 ENU Kalman + RTS Smoother:** Projects `(lat, lon)` to local Cartesian `(E, N)`
 *    using ellipsoid radii `R_N`, `R_M` with `(R + h0)` correction and removes horizontal zig-zag.
 * 2. **Temperature- & Wind-Compensated Barometer:** Pre-filters `pressureHpa` with a `0.25 Hz`
 *    low-pass filter against rapid wind gusts and integrates altitude steps via the differential
 *    hypsometric equation `-(R_d * T_air / g_0) * ln(P_k / P_{k-1})` using interpolated Open-Meteo
 *    valley/peak temperatures (or `-3 °C` / `270.15 K` winter fallback).
 * 3. **3-State Joseph-Form Kalman + Rauch-Tung-Striebel (RTS) Smoother:** Estimates
 *    `x_k = [h_k, v_{z,k}, b_{p,k}]^T` with state-adaptive process noise, wind-adaptive barometer
 *    variance `R_baro = sigma_0^2 + (k_wind * v_3D^2)^2`, and `3-sigma` Mahalanobis GNSS gating
 *    (`NIS > 9.0`), plus full GPS-only fallback when barometer hardware is absent.
 * 4. **3D Slope-Tangent Doppler Speed & Kinematic Gating:** Computes `v_3D = sqrt(v_h^2 + v_z^2)`
 *    from verified GNSS Doppler (`speedAccuracyMps <= 2.5 m/s`, falling back to 2D ENU Kalman speed)
 *    with physical tangential acceleration gating `[-15.0, g_0*sin(alpha) + 4.5] m/s^2`.
 */
class ElevationFilter(
    private val config: Config = Config(),
    private var weatherContext: AltimeterWeatherContext = AltimeterWeatherContext.WINTER_DEFAULT
) {

    data class Config(
        val maxHorizontalAccuracyMeters: Float = 25.0f,
        val maxFirstFixAccuracyMeters: Float = 100.0f,
        val maxSpeedJumpMps: Float = 50.0f,
        val maxKinematicStepGapSec: Double = 15.0,
        val maxFilterGapResetSec: Double = 30.0,

        // 2D ENU Kalman & ZUPT parameters
        val enuProcessAccelStdMps2: Double = 2.5,
        val enuMinAxisStdMeters: Double = 1.5,
        val zuptMaxSpeedMps: Float = 0.40f,
        val zuptActivationDurationSec: Double = 3.0,
        val sigmaAccelZuptMps2: Double = 0.02,

        // Barometer low-pass & 3-state Kalman parameters
        val pressureLowPassCutoffHz: Double = 0.25,
        val sigmaAccelSkiingMps2: Double = 1.5,
        val sigmaAccelLiftMps2: Double = 0.2,
        val sigmaAccelIdleMps2: Double = 0.15,
        val sigmaBaroDriftMetersPerSqrtSec: Double = 0.008,
        val sigmaBaroBaseMeters: Double = 0.20,
        val windDynamicPressureCoeffSec2PerM: Double = 0.012,
        val minGpsVerticalVarianceM2: Double = 16.0,
        val mahalanobisGateChi2: Double = 9.0, // (3 sigma)^2
        val maxBaroStepRateMps: Double = 25.0,
        val goodGpsAccuracyForReanchorMeters: Float = 15.0f,

        // Post-processing DEM ground anchoring & repeated station drift calibration
        val demGroundSigmaMeters: Double = 3.0,
        val demLiftTransitionGuardMs: Long = 5_000L,
        val stationClusterRadiusMeters: Double = 25.0,
        val stationRevisitMinSpanSec: Double = 1_200.0, // 20 minutes
        val maxWeatherPressureDriftMps: Double = 0.012, // +-43.2 m/hour physical meteorology bound

        // GNSS Doppler & kinematic acceleration gating
        val maxDopplerSpeedAccuracyMps: Float = 2.5f,
        val minTangentialAccelMps2: Double = -15.0,
        val maxExtraForwardPushAccelMps2: Double = 4.5,

        // Spatial 25 m chord slope & live motion gate
        val spatialSlopeWindowMeters: Double = 25.0,
        val minLiveSlopeDisplacementMeters: Double = 8.0,
        val minLiveSlopeHorizSpeedMps: Double = 1.2,
        val minSkinningSlopeHorizSpeedMps: Double = 0.45,
        val minSkinningSlopeGainMeters: Double = 2.0,
        val maxTerrainSlopeDeg: Float = 60.0f,
        val liveSlopeEmaAlpha: Float = 0.45f
    )

    /**
     * Optional winter atmospheric temperature profile (`valleyTempC` at `valleyAltitudeMeters` to
     * `peakTempC` at `peakAltitudeMeters`) used by the differential hypsometric equation.
     */
    data class AltimeterWeatherContext(
        val valleyTempC: Float? = null,
        val valleyAltitudeMeters: Double? = null,
        val peakTempC: Float? = null,
        val peakAltitudeMeters: Double? = null,
        val fallbackAirTempKelvin: Double = GeoMath.WINTER_FALLBACK_AIR_TEMP_KELVIN
    ) {
        fun airTemperatureKelvinAt(altitudeMeters: Double): Double {
            val vTemp = valleyTempC?.takeIf { it.isFinite() }?.toDouble()
            val pTemp = peakTempC?.takeIf { it.isFinite() }?.toDouble()
            val vAlt = valleyAltitudeMeters?.takeIf { it.isFinite() }
            val pAlt = peakAltitudeMeters?.takeIf { it.isFinite() }

            val tempKelvin = when {
                vTemp != null && pTemp != null && vAlt != null && pAlt != null && (pAlt - vAlt) > 50.0 -> {
                    val frac = ((altitudeMeters - vAlt) / (pAlt - vAlt)).coerceIn(-0.25, 1.25)
                    val interpC = vTemp + frac * (pTemp - vTemp)
                    interpC + GeoMath.CELSIUS_TO_KELVIN_OFFSET
                }
                vTemp != null && pTemp != null -> {
                    0.5 * (vTemp + pTemp) + GeoMath.CELSIUS_TO_KELVIN_OFFSET
                }
                vTemp != null -> {
                    val refAlt = vAlt ?: 900.0
                    vTemp + GeoMath.CELSIUS_TO_KELVIN_OFFSET +
                        GeoMath.STANDARD_LAPSE_RATE_K_PER_M * (altitudeMeters - refAlt)
                }
                pTemp != null -> {
                    val refAlt = pAlt ?: 2_000.0
                    pTemp + GeoMath.CELSIUS_TO_KELVIN_OFFSET +
                        GeoMath.STANDARD_LAPSE_RATE_K_PER_M * (altitudeMeters - refAlt)
                }
                else -> fallbackAirTempKelvin
            }
            return tempKelvin.coerceIn(220.0, 315.0)
        }

        companion object {
            val WINTER_DEFAULT = AltimeterWeatherContext()

            fun fromSession(session: SkiSession): AltimeterWeatherContext {
                val hasAltBounds = session.maxAltitudeMeters > session.minAltitudeMeters + 20.0
                return AltimeterWeatherContext(
                    valleyTempC = session.valleyTempC,
                    valleyAltitudeMeters = if (hasAltBounds) session.minAltitudeMeters else null,
                    peakTempC = session.peakTempC,
                    peakAltitudeMeters = if (hasAltBounds) session.maxAltitudeMeters else null
                )
            }
        }
    }

    private var enuOrigin: GeoMath.EnuOrigin? = null
    private val enuFilter = GeoMath.EnuKalmanFilter2D(
        processAccelStdMps2 = config.enuProcessAccelStdMps2,
        minAxisStdMeters = config.enuMinAxisStdMeters,
        maxGapResetSec = config.maxKinematicStepGapSec
    )
    private val altKalman = AltimeterKalman3State()

    var lastDemAnchoredPointCount: Int = 0
        private set
    var lastCalibratedDriftMetersPerHour: Double? = null
        private set

    private var lastAcceptedPoint: TrackPoint? = null
    private var lowPassPressureHpa: Double? = null
    private var lowPassPressureRateHpaPerSec: Double? = null
    private var accumulatedBaroAltMeters: Double? = null
    private var hasInitializedAltitude: Boolean = false
    private var initializedFromBaroOnly: Boolean = false
    private var consecutiveGatedGpsCount: Int = 0
    private var consecutiveGatedGpsStartTimeMs: Long = 0L
    private var lastAcceptedLiveGpsAltMeters: Double? = null
    private var lastAcceptedLiveGpsAltTimeMs: Long = 0L
    private var liveCumHorizSinceAcceptedGpsAlt: Double = 0.0
    private var lastGpsWindowTimestampMs: Long = Long.MIN_VALUE
    private val recentGpsAltWindow = ArrayDeque<Double>()

    // Live Zero-Velocity Update (ZUPT) detector state
    private var liveZuptOriginEast: Double? = null
    private var liveZuptOriginNorth: Double? = null
    private var liveZuptAccumulatedSec: Double = 0.0

    private data class SpatialTrailSample(
        val timestampEpochMs: Long,
        val eastMeters: Double,
        val northMeters: Double,
        val upMeters: Double,
        val cumulativeArcMeters: Double
    )

    private val spatialTrail = ArrayDeque<SpatialTrailSample>()
    private var smoothedLiveSlopeDeg: Float = 0f
    private var hasActiveSlopeMotion: Boolean = false

    fun setWeatherContext(context: AltimeterWeatherContext) {
        weatherContext = context
    }

    fun reset() {
        enuOrigin = null
        enuFilter.reset()
        altKalman.reset()
        lastAcceptedPoint = null
        lowPassPressureHpa = null
        lowPassPressureRateHpaPerSec = null
        accumulatedBaroAltMeters = null
        hasInitializedAltitude = false
        initializedFromBaroOnly = false
        consecutiveGatedGpsCount = 0
        consecutiveGatedGpsStartTimeMs = 0L
        lastAcceptedLiveGpsAltMeters = null
        lastAcceptedLiveGpsAltTimeMs = 0L
        liveCumHorizSinceAcceptedGpsAlt = 0.0
        lastGpsWindowTimestampMs = Long.MIN_VALUE
        recentGpsAltWindow.clear()
        spatialTrail.clear()
        smoothedLiveSlopeDeg = 0f
        hasActiveSlopeMotion = false
        liveZuptOriginEast = null
        liveZuptOriginNorth = null
        liveZuptAccumulatedSec = 0.0
    }

    /**
     * Causal single-pass filter (delegates to [smoothTrack] with `enableRtsBackwardPass = false`
     * for streaming parity, while [smoothTrack] performs full bidirectional RTS smoothing).
     */
    fun filterAll(
        rawPoints: List<TrackPoint>,
        weather: AltimeterWeatherContext = weatherContext
    ): List<TrackPoint> {
        weatherContext = weather
        reset()
        if (rawPoints.isEmpty()) return emptyList()
        val sorted = if (isStrictlyIncreasing(rawPoints)) {
            rawPoints
        } else {
            rawPoints.sortedBy { it.timestampEpochMs }
        }
        val accepted = ArrayList<TrackPoint>(sorted.size)
        for (point in sorted) {
            val hasValidGpsAlt = point.gpsAltitudeMeters != 0.0
            val filtered = process(point, hasValidGpsAltitude = hasValidGpsAlt)
            if (filtered != null) {
                accepted.add(filtered)
            }
        }
        return accepted
    }

    /**
     * Post-processing bidirectional smoother:
     * 1. Validates and gates raw fixes (`horizontalAccuracyMeters <= 25 m`, `speed <= 50 m/s`).
     * 2. Projects to WGS-84 local ENU and runs 2D forward Kalman + backward RTS smoothing.
     * 3. Runs temperature- & wind-compensated 3-state Altimeter forward Kalman + backward RTS pass
     *    (`G_k = P_{k|k} F_{k+1}^T (P_{k+1|k})^{-1}`), eliminating phase lag on both barometric and
     *    GPS-only tracks.
     * 4. Recomputes 3D slope-tangent speed (`sqrt(v_h^2 + v_z^2)`) with tangential acceleration
     *    gating and 25 m spatial-chord terrain slope (`slopeDeg`).
     */
    fun smoothTrack(
        rawPoints: List<TrackPoint>,
        weather: AltimeterWeatherContext = weatherContext,
        demLookup: DemElevationLookup? = null,
        pointStatesHint: List<ActivityState>? = null
    ): List<TrackPoint> {
        weatherContext = weather
        reset()
        lastDemAnchoredPointCount = 0
        lastCalibratedDriftMetersPerHour = null
        if (rawPoints.isEmpty()) return emptyList()

        val hasAlignedStateHints = pointStatesHint != null && pointStatesHint.size == rawPoints.size
        val orderedIndices = if (isStrictlyIncreasing(rawPoints)) {
            IntArray(rawPoints.size) { it }
        } else {
            rawPoints.indices.sortedBy { rawPoints[it].timestampEpochMs }.toIntArray()
        }

        // Step 1: Reject invalid / poor-accuracy / teleporting raw fixes
        val validRaw = ArrayList<TrackPoint>(orderedIndices.size)
        val validHintStates = ArrayList<ActivityState>(orderedIndices.size)
        var lastValid: TrackPoint? = null
        for (rawIdx in orderedIndices) {
            val pt = rawPoints[rawIdx]
            val hintState = if (hasAlignedStateHints) pointStatesHint!![rawIdx] else pt.rawState
            if (!isValidNumericSample(pt)) continue
            if (lastValid == null) {
                if (pt.horizontalAccuracyMeters > config.maxFirstFixAccuracyMeters) continue
                if (pt.speedMps > config.maxSpeedJumpMps) continue
                validRaw.add(pt)
                validHintStates.add(hintState)
                lastValid = pt
            } else {
                if (pt.timestampEpochMs <= lastValid.timestampEpochMs) continue
                if (pt.horizontalAccuracyMeters > config.maxHorizontalAccuracyMeters) continue
                if (pt.speedMps > config.maxSpeedJumpMps) continue
                val dtSec = (pt.timestampEpochMs - lastValid.timestampEpochMs) / 1_000.0
                val stepHoriz = GeoMath.haversineDistanceMeters(
                    lastValid.latitude,
                    lastValid.longitude,
                    pt.latitude,
                    pt.longitude
                )
                if (stepHoriz / dtSec > config.maxSpeedJumpMps) continue
                validRaw.add(pt)
                validHintStates.add(hintState)
                lastValid = pt
            }
        }

        val n = validRaw.size
        if (n == 0) return emptyList()

        // Step 2: Project to local WGS-84 ENU, detect ZUPT intervals, and run 2D Kalman + RTS pass
        val firstAnchorAlt = firstReliableOriginAltitude(validRaw)
        val origin = GeoMath.EnuOrigin(
            lat0Deg = validRaw[0].latitude,
            lon0Deg = validRaw[0].longitude,
            alt0Meters = firstAnchorAlt
        )
        val projectedEnu = Array(n) { i ->
            origin.project(validRaw[i].latitude, validRaw[i].longitude, firstAnchorAlt)
        }
        val (lowMotionFlags, zuptFlags) = computeBatchZuptFlags(validRaw, projectedEnu)
        val enuBatch = List(n) { i ->
            val pt = validRaw[i]
            val proj = projectedEnu[i]
            GeoMath.EnuKalmanFilter2D.EnuBatchSample(
                timestampEpochMs = pt.timestampEpochMs,
                eastMeters = proj.eastMeters,
                northMeters = proj.northMeters,
                horizontalAccuracyMeters = pt.horizontalAccuracyMeters,
                isLowMotionCandidate = lowMotionFlags[i],
                isZuptActive = zuptFlags[i]
            )
        }
        val smoothedEnu = enuFilter.smoothBatch(enuBatch)

        // Pre-filter contiguous pressure series with zero-phase (forward-backward) 0.25 Hz low-pass
        // and GPS-only altitude series with a 5-point sliding median
        val zeroPhasePressures = computeZeroPhaseLowPassPressures(validRaw)
        val medianGpsAltitudes = computeSlidingMedianGpsAltitudes(validRaw, windowRadius = 2)
        val gpsAltCorrupted = detectCorruptedGpsAltitudeCliffs(validRaw, medianGpsAltitudes, smoothedEnu)

        // Calibrate slow synoptic weather pressure drift from repeated station clusters (< 25 m, > 20 min)
        val calibratedDriftRateMps = estimateStationPressureDriftMps(
            validRaw = validRaw,
            smoothedEnu = smoothedEnu,
            zeroPhasePressures = zeroPhasePressures,
            hintStates = validHintStates
        )
        if (calibratedDriftRateMps != null) {
            lastCalibratedDriftMetersPerHour = calibratedDriftRateMps * 3_600.0
        }
        val driftCorrectionMps = calibratedDriftRateMps ?: 0.0

        val demGroundEligible = if (demLookup != null) {
            computeDemGroundEligibilityMask(validRaw, validHintStates)
        } else {
            null
        }
        var demAnchoredCount = 0

        // Step 3: Forward 3-state Altimeter Kalman pass + record states for RTS backward smoother
        val altRecords = arrayOfNulls<AltRtsRecord>(n)
        val kalman = AltimeterKalman3State()
        var prevFilteredPressure: Double? = null
        var accumBaroAlt: Double? = null
        var altInitialized = false
        var baroOnlyStart = false
        var gatedStreak = 0
        var gatedStreakStartTimeMs = 0L

        for (i in 0 until n) {
            val pt = validRaw[i]
            val enuState = smoothedEnu[i]
            val isZupt = zuptFlags[i]
            val hasGpsAlt = pt.gpsAltitudeMeters != 0.0 && pt.gpsAltitudeMeters.isFinite()
            val dtSec = if (i == 0) {
                0.0
            } else {
                (pt.timestampEpochMs - validRaw[i - 1].timestampEpochMs) / 1_000.0
            }
            val isNewBlock = i == 0 || dtSec <= 0.0 || dtSec > config.maxFilterGapResetSec

            if (isNewBlock && i > 0) {
                prevFilteredPressure = null
                accumBaroAlt = null
                gatedStreak = 0
                gatedStreakStartTimeMs = 0L
            }

            val filteredPressure = zeroPhasePressures[i]
            val hasBaro = filteredPressure != null
            val effectiveGpsAlt = if (hasBaro) pt.gpsAltitudeMeters else medianGpsAltitudes[i]
            val approxSpeed3d = if (isZupt) {
                0.0
            } else {
                estimatePriorSpeed3d(pt, enuState.horizontalSpeedMps, kalman.vz)
            }
            val rGpsVar = computeGpsVerticalVariance(pt, hasBaro = hasBaro)
            val zDemSample = if (demLookup != null && demGroundEligible?.get(i) == true) {
                demLookup.sampleElevationMeters(pt.latitude, pt.longitude)?.takeIf { it.isFinite() }
            } else {
                null
            }

            if (!altInitialized || isNewBlock) {
                val initAlt = when {
                    zDemSample != null -> {
                        baroOnlyStart = false
                        demAnchoredCount += 1
                        zDemSample
                    }
                    hasGpsAlt -> {
                        baroOnlyStart = false
                        effectiveGpsAlt
                    }
                    filteredPressure != null -> {
                        baroOnlyStart = true
                        GeoMath.pressureToStandardAltitudeMeters(filteredPressure)
                    }
                    altInitialized -> kalman.h
                    else -> firstAnchorAlt
                }
                val initSigmaSq = if (zDemSample != null) {
                    config.demGroundSigmaMeters * config.demGroundSigmaMeters
                } else {
                    max(rGpsVar * 4.0, 225.0)
                }
                val rBaro0 = computeWindAdaptiveBaroVariance(approxSpeed3d)
                kalman.initialize(
                    initAlt = initAlt,
                    anchorUncertaintyVar = initSigmaSq,
                    baroNoiseVar = rBaro0,
                    hasBaro = hasBaro
                )
                if (filteredPressure != null) {
                    prevFilteredPressure = filteredPressure
                    accumBaroAlt = initAlt
                }
                altInitialized = true
                altRecords[i] = kalman.snapshotAsBlockStart(dtSec)
                continue
            }

            // Clean re-anchor on first good 3D GPS fix after a 2D baro-only start
            if (baroOnlyStart &&
                hasGpsAlt &&
                pt.horizontalAccuracyMeters <= config.goodGpsAccuracyForReanchorMeters
            ) {
                val anchorAlt = zDemSample ?: effectiveGpsAlt
                val initSigmaSq = if (zDemSample != null) {
                    demAnchoredCount += 1
                    config.demGroundSigmaMeters * config.demGroundSigmaMeters
                } else {
                    max(rGpsVar * 4.0, 225.0)
                }
                val rBaro0 = computeWindAdaptiveBaroVariance(approxSpeed3d)
                kalman.initialize(
                    initAlt = anchorAlt,
                    anchorUncertaintyVar = initSigmaSq,
                    baroNoiseVar = rBaro0,
                    hasBaro = hasBaro
                )
                if (filteredPressure != null) {
                    prevFilteredPressure = filteredPressure
                    accumBaroAlt = anchorAlt
                }
                baroOnlyStart = false
                altRecords[i] = kalman.snapshotAsBlockStart(dtSec)
                continue
            }

            // 1. Predict step (low vertical acceleration noise during ZUPT stationary lock)
            val sigmaA = if (isZupt) {
                config.sigmaAccelZuptMps2
            } else {
                selectProcessAccelStd(
                    point = pt,
                    horizSpeedMps = enuState.horizontalSpeedMps,
                    currentVzMps = kalman.vz,
                    hasBaro = hasBaro,
                    overrideState = validHintStates[i]
                )
            }
            val predSnap = kalman.predict(
                dtSec = dtSec,
                sigmaAccelMps2 = sigmaA,
                sigmaDriftMetersPerSqrtSec = config.sigmaBaroDriftMetersPerSqrtSec
            )

            if (isZupt) {
                kalman.updateZeroVerticalVelocity()
            }

            // 2. Barometer observation update (with synoptic station weather drift compensation)
            if (filteredPressure != null) {
                val prevP = prevFilteredPressure
                val prevBaroAlt = accumBaroAlt
                if (prevP != null && prevBaroAlt != null) {
                    val tAirK = weatherContext.airTemperatureKelvinAt(kalman.h)
                    val rawDeltaBaro = GeoMath.hypsometricDeltaAltitudeMeters(
                        prevPressureHpa = prevP,
                        currPressureHpa = filteredPressure,
                        airTempKelvin = tAirK
                    ) - (driftCorrectionMps * dtSec)
                    val maxBaroStep = max(3.0, config.maxBaroStepRateMps * dtSec.coerceAtLeast(0.25))
                    val clampedDelta = rawDeltaBaro.coerceIn(-maxBaroStep, maxBaroStep)
                    val nextBaroAlt = prevBaroAlt + clampedDelta
                    prevFilteredPressure = filteredPressure
                    accumBaroAlt = nextBaroAlt

                    val rBaro = if (isZupt) {
                        config.sigmaBaroBaseMeters * config.sigmaBaroBaseMeters
                    } else {
                        computeWindAdaptiveBaroVariance(
                            speed3dMps = approxSpeed3d,
                            predictedAltMeters = kalman.h + kalman.bp,
                            measBaroAltMeters = nextBaroAlt
                        )
                    }
                    kalman.updateBaro(zBaroMeters = nextBaroAlt, rBaroVar = rBaro)
                } else {
                    prevFilteredPressure = filteredPressure
                    accumBaroAlt = kalman.h + kalman.bp
                }
            }

            // 3. GNSS altitude update with 3-sigma Mahalanobis gating and vertical-cliff protection
            val gpsAltPlausible = hasGpsAlt &&
                !gpsAltCorrupted[i] &&
                (zDemSample == null || abs(effectiveGpsAlt - zDemSample) <= MAX_GPS_DEM_DISAGREEMENT_METERS)
            if (gpsAltPlausible) {
                val accepted = kalman.updateGpsWithMahalanobisGate(
                    zGpsMeters = effectiveGpsAlt,
                    rGpsVar = rGpsVar,
                    chi2Threshold = config.mahalanobisGateChi2
                )
                if (accepted) {
                    gatedStreak = 0
                    gatedStreakStartTimeMs = 0L
                } else if (pt.horizontalAccuracyMeters <= 12.0f) {
                    if (gatedStreak == 0) {
                        gatedStreakStartTimeMs = pt.timestampEpochMs
                    }
                    gatedStreak += 1
                    if (gatedStreak > 15) {
                        val streakElapsedSec = ((pt.timestampEpochMs - gatedStreakStartTimeMs) / 1_000.0)
                            .coerceAtLeast(1.0)
                        val maxReachableAltDelta = max(60.0, streakElapsedSec * MAX_PLAUSIBLE_VERTICAL_RATE_MPS)
                        // Guard against permanent lock-out after long tunnel / bad initial fix,
                        // while NEVER forcing a re-anchor onto an impossible vertical cliff.
                        if (abs(effectiveGpsAlt - kalman.h) <= maxReachableAltDelta) {
                            kalman.inflateAltitudeAndBiasVariance(144.0)
                            kalman.updateGpsWithMahalanobisGate(
                                zGpsMeters = effectiveGpsAlt,
                                rGpsVar = rGpsVar,
                                chi2Threshold = config.mahalanobisGateChi2 * 4.0
                            )
                            gatedStreak = 0
                            gatedStreakStartTimeMs = 0L
                        }
                    }
                }
            }

            // 4. Optional Terrarium DEM ground anchoring (ONLY on ground-contact states, NEVER on LIFT)
            if (zDemSample != null) {
                val hAcc = pt.horizontalAccuracyMeters.coerceIn(1.0f, 25.0f).toDouble()
                val rDemVar = config.demGroundSigmaMeters * config.demGroundSigmaMeters +
                    (0.30 * hAcc) * (0.30 * hAcc)
                if (kalman.updateDemGroundAnchor(zDemMeters = zDemSample, rDemVar = rDemVar)) {
                    demAnchoredCount += 1
                }
            }

            altRecords[i] = kalman.snapshotAfterUpdate(predSnap, dtSec)
        }
        lastDemAnchoredPointCount = demAnchoredCount

        // Step 4: Backward Rauch-Tung-Striebel (RTS) pass from N - 2 down to 0
        val rtsAlt = DoubleArray(n)
        val rtsVz = DoubleArray(n)
        val rtsBp = DoubleArray(n)

        val lastRec = altRecords[n - 1]!!
        rtsAlt[n - 1] = lastRec.x0Filt
        rtsVz[n - 1] = lastRec.x1Filt
        rtsBp[n - 1] = lastRec.x2Filt

        for (k in (n - 2) downTo 0) {
            val curr = altRecords[k]!!
            val next = altRecords[k + 1]!!
            if (next.isBlockStart) {
                rtsAlt[k] = curr.x0Filt
                rtsVz[k] = curr.x1Filt
                rtsBp[k] = curr.x2Filt
                continue
            }
            val smoothed = computeRtsBackwardStep3State(
                curr = curr,
                next = next,
                nextSmooth0 = rtsAlt[k + 1],
                nextSmooth1 = rtsVz[k + 1],
                nextSmooth2 = rtsBp[k + 1]
            )
            rtsAlt[k] = smoothed[0]
            rtsVz[k] = smoothed[1]
            rtsBp[k] = smoothed[2]
        }

        // Step 5: Compute spatial 25 m chord slopes over smoothed (E, N, U)
        val slopesDeg = computeSpatialChordSlopesBatch(
            validRaw = validRaw,
            smoothedEnu = smoothedEnu,
            smoothedAlt = rtsAlt
        )

        // Step 6: Compute 3D slope-tangent speeds with kinematic acceleration gating & ZUPT/dropout guards
        val rawSpeeds3d = DoubleArray(n)
        for (i in 0 until n) {
            if (zuptFlags[i]) {
                rawSpeeds3d[i] = 0.0
                continue
            }
            val pt = validRaw[i]
            val enu = smoothedEnu[i]
            val isPostDropout = i > 0 &&
                (pt.timestampEpochMs - validRaw[i - 1].timestampEpochMs) / 1_000.0 > config.maxKinematicStepGapSec
            val vz = if (isPostDropout) 0.0 else rtsVz[i]
            rawSpeeds3d[i] = resolveRaw3dSpeedMps(
                point = pt,
                enuHorizSpeedMps = if (isPostDropout) 0.0 else enu.horizontalSpeedMps,
                verticalSpeedMps = vz,
                isFirstSample = i == 0 || isPostDropout
            )
        }
        val gatedSpeeds3d = gateTangentialAccelerationsBatch(
            timestampsMs = LongArray(n) { validRaw[it].timestampEpochMs },
            speedsMps = rawSpeeds3d,
            slopesDeg = slopesDeg
        )

        // Step 7: Assemble enriched TrackPoints (preserving DB id, raw GPS alt, pressure, lateralG, HR)
        val result = ArrayList<TrackPoint>(n)
        for (i in 0 until n) {
            val pt = validRaw[i]
            val enu = smoothedEnu[i]
            val effectiveBearing = if (i > 0 && pt.bearingDeg == 0f) {
                val dE = enu.eastMeters - smoothedEnu[i - 1].eastMeters
                val dN = enu.northMeters - smoothedEnu[i - 1].northMeters
                if (hypot(dE, dN) > 0.5) {
                    ((Math.toDegrees(kotlin.math.atan2(dE, dN)) + 360.0) % 360.0).toFloat()
                } else {
                    pt.bearingDeg
                }
            } else {
                pt.bearingDeg
            }

            val isPostDropout = i > 0 &&
                (pt.timestampEpochMs - validRaw[i - 1].timestampEpochMs) / 1_000.0 > config.maxKinematicStepGapSec
            result.add(
                pt.copy(
                    fusedAltitudeMeters = rtsAlt[i],
                    speedMps = if (zuptFlags[i]) 0f else gatedSpeeds3d[i].coerceAtLeast(0.0).toFloat(),
                    bearingDeg = effectiveBearing,
                    verticalSpeedMps = if (i == 0 || isPostDropout || zuptFlags[i]) 0f else rtsVz[i].toFloat(),
                    slopeDeg = if (isPostDropout || zuptFlags[i]) 0f else slopesDeg[i],
                    hasDopplerSpeed = false,
                    smoothedEastMeters = enu.eastMeters,
                    smoothedNorthMeters = enu.northMeters
                )
            )
        }
        return result
    }

    fun process(
        rawPoint: TrackPoint,
        hasValidGpsAltitude: Boolean = true,
        accelMagnitudeVarianceMps4: Float? = null
    ): TrackPoint? {
        if (!isValidNumericSample(rawPoint)) return null

        val prev = lastAcceptedPoint
        val dtSec: Double
        val stepHorizMeters: Double

        if (prev == null) {
            if (rawPoint.horizontalAccuracyMeters > config.maxFirstFixAccuracyMeters) {
                return null
            }
            if (rawPoint.speedMps > config.maxSpeedJumpMps) {
                return null
            }
            dtSec = 0.0
            stepHorizMeters = 0.0
        } else {
            dtSec = rawPoint.deltaTimeSecondsFrom(prev)
            if (dtSec <= 0.0) {
                return null
            }
            if (rawPoint.horizontalAccuracyMeters > config.maxHorizontalAccuracyMeters) {
                return null
            }
            if (rawPoint.speedMps > config.maxSpeedJumpMps) {
                return null
            }

            stepHorizMeters = GeoMath.haversineDistanceMeters(
                lat1 = prev.latitude,
                lon1 = prev.longitude,
                lat2 = rawPoint.latitude,
                lon2 = rawPoint.longitude
            )
            val impliedGroundSpeedMps = stepHorizMeters / dtSec
            if (impliedGroundSpeedMps > config.maxSpeedJumpMps) {
                return null
            }
        }

        // Preserve monotonic UTC timestamps in DB even if NTP adjusted system clock backwards mid-run
        val safeTimestampMs = if (prev != null && rawPoint.timestampEpochMs <= prev.timestampEpochMs) {
            prev.timestampEpochMs + max(1L, (dtSec * 1_000.0).toLong())
        } else {
            rawPoint.timestampEpochMs
        }

        // 1. Local WGS-84 ENU projection, ZUPT evaluation & 2D Kalman smoothing
        val origin = enuOrigin ?: run {
            val initOriginAlt = if (hasValidGpsAltitude && rawPoint.gpsAltitudeMeters != 0.0) {
                rawPoint.gpsAltitudeMeters
            } else {
                rawPoint.pressureHpa?.takeIf { it > 10f && it.isFinite() }
                    ?.let { GeoMath.pressureToStandardAltitudeMeters(it.toDouble()) }
                    ?: 0.0
            }
            GeoMath.EnuOrigin(rawPoint.latitude, rawPoint.longitude, initOriginAlt)
                .also { enuOrigin = it }
        }
        val rawEnu = origin.project(rawPoint.latitude, rawPoint.longitude)
        val (isLowMotion, isZuptActive) = updateLiveZuptState(
            point = rawPoint,
            rawEastMeters = rawEnu.eastMeters,
            rawNorthMeters = rawEnu.northMeters,
            stepHorizMeters = stepHorizMeters,
            dtSec = dtSec,
            accelMagnitudeVarianceMps4 = accelMagnitudeVarianceMps4
        )
        val enuState = enuFilter.update(
            timestampEpochMs = safeTimestampMs,
            measEastMeters = rawEnu.eastMeters,
            measNorthMeters = rawEnu.northMeters,
            horizontalAccuracyMeters = rawPoint.horizontalAccuracyMeters,
            explicitDtSec = dtSec,
            isLowMotionCandidate = isLowMotion,
            isZuptActive = isZuptActive
        )

        // 2. 3-State Altimeter Kalman update
        val wasAltitudeInitializedBefore = hasInitializedAltitude
        val wasBaroOnlyBefore = initializedFromBaroOnly
        val isKinematicDropout = prev != null && dtSec > config.maxKinematicStepGapSec
        val isGapReset = prev != null && dtSec > config.maxFilterGapResetSec
        if (isGapReset) {
            lowPassPressureHpa = null
            lowPassPressureRateHpaPerSec = null
            accumulatedBaroAltMeters = null
            consecutiveGatedGpsCount = 0
            consecutiveGatedGpsStartTimeMs = 0L
            lastAcceptedLiveGpsAltMeters = null
            lastAcceptedLiveGpsAltTimeMs = 0L
            liveCumHorizSinceAcceptedGpsAlt = 0.0
            spatialTrail.clear()
            resetLiveSlopeMotion()
        } else if (isKinematicDropout) {
            spatialTrail.clear()
            resetLiveSlopeMotion()
        }

        val fusedAltitude = stepLiveAltimeterKalman(
            point = rawPoint,
            safeTimestampMs = safeTimestampMs,
            dtSec = dtSec,
            stepHorizMeters = stepHorizMeters,
            enuHorizSpeedMps = enuState.horizontalSpeedMps,
            hasValidGpsAltitude = hasValidGpsAltitude,
            isGapReset = isGapReset,
            isZuptActive = isZuptActive
        )

        val reanchoredFromBaroOnly = wasBaroOnlyBefore && !initializedFromBaroOnly
        val suppressVerticalJump = (!wasAltitudeInitializedBefore && hasInitializedAltitude) ||
            reanchoredFromBaroOnly ||
            prev == null ||
            isGapReset ||
            isKinematicDropout ||
            isZuptActive

        val verticalSpeedMps = if (suppressVerticalJump) {
            0.0
        } else {
            altKalman.vz
        }

        // 3. Spatial-chord calibrated terrain slope over smoothed (E, N, U)
        val calibratedSlopeDeg = updateLiveSpatialSlopeDegrees(
            timestampEpochMs = safeTimestampMs,
            eastMeters = enuState.eastMeters,
            northMeters = enuState.northMeters,
            upMeters = fusedAltitude,
            suppressSlope = suppressVerticalJump
        )

        // 4. 3D Doppler / ENU speed + tangential acceleration gate (never across dt > 15 s or ZUPT)
        val rawSpeed3d = if (isZuptActive) {
            0.0
        } else {
            val fallbackHorizSpeed = if (prev == null || isKinematicDropout) {
                0.0
            } else {
                max(enuState.horizontalSpeedMps, stepHorizMeters / dtSec.coerceAtLeast(0.1))
            }
            resolveRaw3dSpeedMps(
                point = rawPoint,
                enuHorizSpeedMps = fallbackHorizSpeed,
                verticalSpeedMps = verticalSpeedMps,
                isFirstSample = prev == null || isKinematicDropout
            )
        }
        val gatedSpeed3d = if (prev != null && !isGapReset && !isKinematicDropout && !isZuptActive && dtSec in 0.05..5.0) {
            val slopeRad = Math.toRadians(calibratedSlopeDeg.toDouble())
            val maxAccel = GeoMath.STANDARD_GRAVITY_MPS2 * sin(slopeRad) + config.maxExtraForwardPushAccelMps2
            val minSpeed = prev.speedMps.toDouble() + config.minTangentialAccelMps2 * dtSec
            val maxSpeed = prev.speedMps.toDouble() + maxAccel * dtSec
            if (rawSpeed3d > maxSpeed + 6.0) {
                maxSpeed
            } else if (rawSpeed3d < minSpeed - 6.0) {
                minSpeed.coerceAtLeast(0.0)
            } else {
                rawSpeed3d
            }
        } else {
            rawSpeed3d
        }

        val effectiveBearing = if (prev != null && rawPoint.bearingDeg == 0f && stepHorizMeters > 0.5 && !isZuptActive) {
            GeoMath.bearingDegrees(
                prev.latitude,
                prev.longitude,
                rawPoint.latitude,
                rawPoint.longitude
            )
        } else {
            rawPoint.bearingDeg
        }

        val enriched = rawPoint.copy(
            timestampEpochMs = safeTimestampMs,
            fusedAltitudeMeters = fusedAltitude,
            speedMps = gatedSpeed3d.coerceAtLeast(0.0).toFloat(),
            bearingDeg = effectiveBearing,
            verticalSpeedMps = verticalSpeedMps.toFloat(),
            slopeDeg = if (isZuptActive || isKinematicDropout) 0f else calibratedSlopeDeg,
            hasDopplerSpeed = false,
            smoothedEastMeters = enuState.eastMeters,
            smoothedNorthMeters = enuState.northMeters
        )

        lastAcceptedPoint = enriched
        return enriched
    }

    private fun stepLiveAltimeterKalman(
        point: TrackPoint,
        safeTimestampMs: Long,
        dtSec: Double,
        stepHorizMeters: Double,
        enuHorizSpeedMps: Double,
        hasValidGpsAltitude: Boolean,
        isGapReset: Boolean,
        isZuptActive: Boolean
    ): Double {
        val rawPressure = point.pressureHpa?.takeIf { it > 10f && it.isFinite() }?.toDouble()
        val hasBaro = rawPressure != null
        if (isGapReset) {
            recentGpsAltWindow.clear()
            lastGpsWindowTimestampMs = Long.MIN_VALUE
        } else if (lastAcceptedLiveGpsAltMeters != null) {
            liveCumHorizSinceAcceptedGpsAlt += stepHorizMeters
        }

        val liveCliffAnchor = lastAcceptedLiveGpsAltMeters
        val isLiveVerticalCliff = if (hasValidGpsAltitude &&
            hasInitializedAltitude &&
            !isGapReset &&
            !initializedFromBaroOnly &&
            liveCliffAnchor != null
        ) {
            val elapsedSec = ((safeTimestampMs - lastAcceptedLiveGpsAltTimeMs) / 1_000.0).coerceAtLeast(0.0)
            val maxByTime = elapsedSec * MAX_PLAUSIBLE_VERTICAL_RATE_MPS
            val maxByHoriz = liveCumHorizSinceAcceptedGpsAlt * MAX_CLIFF_SLOPE_TAN + 40.0
            val maxPlausibleDelta = max(40.0, min(maxByTime, maxByHoriz))
            abs(point.gpsAltitudeMeters - liveCliffAnchor) > maxPlausibleDelta
        } else {
            false
        }

        val effectiveGpsAlt = if (hasValidGpsAltitude && !isLiveVerticalCliff) {
            if (recentGpsAltWindow.isNotEmpty() &&
                lastGpsWindowTimestampMs != Long.MIN_VALUE &&
                (safeTimestampMs - lastGpsWindowTimestampMs) > 10_000L
            ) {
                recentGpsAltWindow.clear()
            }
            if (recentGpsAltWindow.size >= 5) recentGpsAltWindow.removeFirst()
            recentGpsAltWindow.addLast(point.gpsAltitudeMeters)
            lastGpsWindowTimestampMs = safeTimestampMs
            if (hasBaro) point.gpsAltitudeMeters else medianOfCollection(recentGpsAltWindow)
        } else {
            point.gpsAltitudeMeters
        }
        val approxSpeed3d = estimatePriorSpeed3d(point, enuHorizSpeedMps, altKalman.vz)
        val rGpsVar = computeGpsVerticalVariance(point, hasBaro = hasBaro)

        if (!hasInitializedAltitude || isGapReset) {
            if (!hasValidGpsAltitude && rawPressure == null) {
                return altKalman.h
            }
            val initAlt = if (hasValidGpsAltitude) {
                initializedFromBaroOnly = false
                lastAcceptedLiveGpsAltMeters = effectiveGpsAlt
                lastAcceptedLiveGpsAltTimeMs = safeTimestampMs
                liveCumHorizSinceAcceptedGpsAlt = 0.0
                effectiveGpsAlt
            } else {
                initializedFromBaroOnly = true
                GeoMath.pressureToStandardAltitudeMeters(rawPressure!!)
            }
            val initSigmaSq = if (hasBaro) 9.0 else rGpsVar
            altKalman.initialize(
                initAlt = initAlt,
                anchorUncertaintyVar = initSigmaSq,
                baroNoiseVar = computeWindAdaptiveBaroVariance(approxSpeed3d),
                hasBaro = hasBaro
            )
            if (rawPressure != null) {
                lowPassPressureHpa = rawPressure
                lowPassPressureRateHpaPerSec = null
                accumulatedBaroAltMeters = initAlt
            }
            hasInitializedAltitude = true
            return altKalman.h
        }

        // Re-anchor cleanly once the first accurate 3D GPS fix arrives after a 2D baro-only start
        if (initializedFromBaroOnly &&
            hasValidGpsAltitude &&
            point.horizontalAccuracyMeters <= config.goodGpsAccuracyForReanchorMeters
        ) {
            val initSigmaSq = 9.0
            altKalman.initialize(
                initAlt = effectiveGpsAlt,
                anchorUncertaintyVar = initSigmaSq,
                baroNoiseVar = computeWindAdaptiveBaroVariance(approxSpeed3d),
                hasBaro = hasBaro
            )
            if (rawPressure != null) {
                lowPassPressureHpa = rawPressure
                lowPassPressureRateHpaPerSec = null
                accumulatedBaroAltMeters = effectiveGpsAlt
            }
            initializedFromBaroOnly = false
            lastAcceptedLiveGpsAltMeters = effectiveGpsAlt
            lastAcceptedLiveGpsAltTimeMs = safeTimestampMs
            liveCumHorizSinceAcceptedGpsAlt = 0.0
            spatialTrail.clear()
            return altKalman.h
        }

        if (dtSec > 0.0) {
            val sigmaA = if (isZuptActive) {
                config.sigmaAccelZuptMps2
            } else {
                selectProcessAccelStd(point, enuHorizSpeedMps, altKalman.vz, hasBaro = hasBaro)
            }
            altKalman.predict(
                dtSec = dtSec,
                sigmaAccelMps2 = sigmaA,
                sigmaDriftMetersPerSqrtSec = config.sigmaBaroDriftMetersPerSqrtSec
            )
            if (isZuptActive) {
                altKalman.updateZeroVerticalVelocity()
            }
        }

        if (rawPressure != null) {
            val prevLp = lowPassPressureHpa
            val prevBaroAlt = accumulatedBaroAltMeters
            if (prevLp != null && prevBaroAlt != null && dtSec > 0.0) {
                val tau = 1.0 / (2.0 * PI * config.pressureLowPassCutoffHz)
                val alphaP = (dtSec / (tau + dtSec)).coerceIn(0.0, 1.0)
                val prevRate = lowPassPressureRateHpaPerSec
                val filteredP: Double
                if (prevRate == null) {
                    filteredP = rawPressure
                    lowPassPressureRateHpaPerSec = (rawPressure - prevLp) / dtSec
                } else {
                    val predictedP = prevLp + prevRate * dtSec
                    filteredP = predictedP + alphaP * (rawPressure - predictedP)
                    val betaRate = (0.35 * alphaP).coerceIn(0.0, 1.0)
                    val instRate = (filteredP - prevLp) / dtSec
                    lowPassPressureRateHpaPerSec = prevRate + betaRate * (instRate - prevRate)
                }
                val tAirK = weatherContext.airTemperatureKelvinAt(altKalman.h)
                val rawDeltaBaro = GeoMath.hypsometricDeltaAltitudeMeters(
                    prevPressureHpa = prevLp,
                    currPressureHpa = filteredP,
                    airTempKelvin = tAirK
                )
                val maxBaroStep = max(3.0, config.maxBaroStepRateMps * dtSec.coerceAtLeast(0.25))
                val clampedDelta = rawDeltaBaro.coerceIn(-maxBaroStep, maxBaroStep)
                val nextBaroAlt = prevBaroAlt + clampedDelta
                lowPassPressureHpa = filteredP
                accumulatedBaroAltMeters = nextBaroAlt

                val rBaro = if (isZuptActive) {
                    config.sigmaBaroBaseMeters * config.sigmaBaroBaseMeters
                } else {
                    computeWindAdaptiveBaroVariance(
                        speed3dMps = approxSpeed3d,
                        predictedAltMeters = altKalman.h + altKalman.bp,
                        measBaroAltMeters = nextBaroAlt
                    )
                }
                altKalman.updateBaro(zBaroMeters = nextBaroAlt, rBaroVar = rBaro)
            } else {
                lowPassPressureHpa = rawPressure
                lowPassPressureRateHpaPerSec = null
                accumulatedBaroAltMeters = altKalman.h + altKalman.bp
            }
        } else {
            lowPassPressureHpa = null
            lowPassPressureRateHpaPerSec = null
            accumulatedBaroAltMeters = null
        }

        if (hasValidGpsAltitude && !isLiveVerticalCliff) {
            val accepted = altKalman.updateGpsWithMahalanobisGate(
                zGpsMeters = effectiveGpsAlt,
                rGpsVar = rGpsVar,
                chi2Threshold = if (hasBaro) config.mahalanobisGateChi2 else config.mahalanobisGateChi2 * 2.5
            )
            if (accepted) {
                consecutiveGatedGpsCount = 0
                consecutiveGatedGpsStartTimeMs = 0L
                lastAcceptedLiveGpsAltMeters = effectiveGpsAlt
                lastAcceptedLiveGpsAltTimeMs = safeTimestampMs
                liveCumHorizSinceAcceptedGpsAlt = 0.0
            } else if (point.horizontalAccuracyMeters <= 12.0f) {
                if (consecutiveGatedGpsCount == 0) {
                    consecutiveGatedGpsStartTimeMs = safeTimestampMs
                }
                consecutiveGatedGpsCount += 1
                if (consecutiveGatedGpsCount > 15) {
                    val streakElapsedSec = ((safeTimestampMs - consecutiveGatedGpsStartTimeMs) / 1_000.0)
                        .coerceAtLeast(1.0)
                    val maxReachableAltDelta = max(60.0, streakElapsedSec * MAX_PLAUSIBLE_VERTICAL_RATE_MPS)
                    // Guard against permanent lock-out after long tunnel / bad initial fix,
                    // while NEVER forcing a re-anchor onto an impossible vertical cliff.
                    if (abs(effectiveGpsAlt - altKalman.h) <= maxReachableAltDelta) {
                        altKalman.inflateAltitudeAndBiasVariance(144.0)
                        val reanchored = altKalman.updateGpsWithMahalanobisGate(
                            zGpsMeters = effectiveGpsAlt,
                            rGpsVar = rGpsVar,
                            chi2Threshold = config.mahalanobisGateChi2 * 4.0
                        )
                        if (reanchored) {
                            lastAcceptedLiveGpsAltMeters = effectiveGpsAlt
                            lastAcceptedLiveGpsAltTimeMs = safeTimestampMs
                            liveCumHorizSinceAcceptedGpsAlt = 0.0
                        }
                        consecutiveGatedGpsCount = 0
                        consecutiveGatedGpsStartTimeMs = 0L
                    }
                }
            }
        }

        return altKalman.h
    }

    private fun updateLiveSpatialSlopeDegrees(
        timestampEpochMs: Long,
        eastMeters: Double,
        northMeters: Double,
        upMeters: Double,
        suppressSlope: Boolean
    ): Float {
        val last = spatialTrail.lastOrNull()
        val stepArc = if (last != null) {
            hypot(eastMeters - last.eastMeters, northMeters - last.northMeters)
        } else {
            0.0
        }
        val cumArc = (last?.cumulativeArcMeters ?: 0.0) + stepArc
        val currentSample = SpatialTrailSample(
            timestampEpochMs = timestampEpochMs,
            eastMeters = eastMeters,
            northMeters = northMeters,
            upMeters = upMeters,
            cumulativeArcMeters = cumArc
        )
        spatialTrail.addLast(currentSample)

        // Retain up to 80 m of trail or 25 seconds for slow skinning baselines
        while (spatialTrail.size > 2 &&
            cumArc - spatialTrail.first().cumulativeArcMeters > 80.0 &&
            timestampEpochMs - spatialTrail.first().timestampEpochMs > 25_000L
        ) {
            spatialTrail.removeFirst()
        }

        if (suppressSlope || spatialTrail.size < 2) {
            resetLiveSlopeMotion()
            return 0f
        }

        // 1. Prefer exact 25 m spatial window interpolation once >= 25 m has been traveled recently
        val targetArc = cumArc - config.spatialSlopeWindowMeters
        val trailList = spatialTrail.toList()
        if (targetArc >= trailList.first().cumulativeArcMeters) {
            val anchor = interpolateSpatialTrailAtArc(trailList, targetArc)
            val dtSec = (timestampEpochMs - anchor.timestampEpochMs) / 1_000.0
            val chordHoriz = hypot(eastMeters - anchor.eastMeters, northMeters - anchor.northMeters)
            val chordSpeed = if (dtSec > 0.0) chordHoriz / dtSec else 0.0
            if (dtSec in 0.2..65.0 &&
                chordHoriz >= config.spatialSlopeWindowMeters * 0.6 &&
                chordSpeed >= config.minSkinningSlopeHorizSpeedMps
            ) {
                val rawDeg = GeoMath.slopeDegrees(
                    deltaAltMeters = upMeters - anchor.upMeters,
                    horizontalDistanceMeters = chordHoriz
                ).coerceIn(0f, config.maxTerrainSlopeDeg)
                return smoothLiveSlope(rawDeg)
            }
        }

        // 2. Early-run ramp-up (< 25 m traveled so far): 5 s skiing (>= 8 m, >= 1.2 m/s) or 16 s skinning
        val fiveSecAnchor = trailList.firstOrNull { timestampEpochMs - it.timestampEpochMs <= 5_000L }
            ?: trailList.first()
        val fiveDt = (timestampEpochMs - fiveSecAnchor.timestampEpochMs) / 1_000.0
        val fiveChord = hypot(eastMeters - fiveSecAnchor.eastMeters, northMeters - fiveSecAnchor.northMeters)
        val fiveSpeed = if (fiveDt > 0.0) fiveChord / fiveDt else 0.0
        if (fiveDt > 0.0 &&
            fiveChord >= config.minLiveSlopeDisplacementMeters &&
            fiveSpeed >= config.minLiveSlopeHorizSpeedMps
        ) {
            val rawDeg = GeoMath.slopeDegrees(
                deltaAltMeters = upMeters - fiveSecAnchor.upMeters,
                horizontalDistanceMeters = fiveChord
            ).coerceIn(0f, config.maxTerrainSlopeDeg)
            return smoothLiveSlope(rawDeg)
        }

        val skinAnchor = trailList.firstOrNull { timestampEpochMs - it.timestampEpochMs <= 18_000L }
            ?: trailList.first()
        val skinDt = (timestampEpochMs - skinAnchor.timestampEpochMs) / 1_000.0
        val skinChord = hypot(eastMeters - skinAnchor.eastMeters, northMeters - skinAnchor.northMeters)
        val skinSpeed = if (skinDt > 0.0) skinChord / skinDt else 0.0
        val skinGain = upMeters - skinAnchor.upMeters
        if (skinDt in 0.5..25.0 &&
            skinChord >= config.minLiveSlopeDisplacementMeters &&
            skinSpeed >= config.minSkinningSlopeHorizSpeedMps &&
            skinGain >= config.minSkinningSlopeGainMeters
        ) {
            val rawDeg = GeoMath.slopeDegrees(
                deltaAltMeters = skinGain,
                horizontalDistanceMeters = skinChord
            ).coerceIn(0f, config.maxTerrainSlopeDeg)
            return smoothLiveSlope(rawDeg)
        }

        resetLiveSlopeMotion()
        return 0f
    }

    private fun smoothLiveSlope(rawSlopeDeg: Float): Float {
        smoothedLiveSlopeDeg = if (!hasActiveSlopeMotion) {
            hasActiveSlopeMotion = true
            rawSlopeDeg
        } else {
            val a = config.liveSlopeEmaAlpha
            (a * rawSlopeDeg + (1f - a) * smoothedLiveSlopeDeg)
                .coerceIn(0f, config.maxTerrainSlopeDeg)
        }
        return smoothedLiveSlopeDeg
    }

    private fun resetLiveSlopeMotion() {
        hasActiveSlopeMotion = false
        smoothedLiveSlopeDeg = 0f
    }

    private fun interpolateSpatialTrailAtArc(
        trail: List<SpatialTrailSample>,
        targetArc: Double
    ): SpatialTrailSample {
        for (i in (trail.size - 1) downTo 1) {
            val prev = trail[i - 1]
            val curr = trail[i]
            if (targetArc in prev.cumulativeArcMeters..curr.cumulativeArcMeters) {
                val segLen = curr.cumulativeArcMeters - prev.cumulativeArcMeters
                val frac = if (segLen > 1e-6) {
                    ((targetArc - prev.cumulativeArcMeters) / segLen).coerceIn(0.0, 1.0)
                } else {
                    0.0
                }
                return SpatialTrailSample(
                    timestampEpochMs = prev.timestampEpochMs +
                        ((curr.timestampEpochMs - prev.timestampEpochMs) * frac).toLong(),
                    eastMeters = prev.eastMeters + frac * (curr.eastMeters - prev.eastMeters),
                    northMeters = prev.northMeters + frac * (curr.northMeters - prev.northMeters),
                    upMeters = prev.upMeters + frac * (curr.upMeters - prev.upMeters),
                    cumulativeArcMeters = targetArc
                )
            }
        }
        return trail.first()
    }

    private fun computeSpatialChordSlopesBatch(
        validRaw: List<TrackPoint>,
        smoothedEnu: List<GeoMath.EnuKinematicsState>,
        smoothedAlt: DoubleArray
    ): FloatArray {
        val n = validRaw.size
        val out = FloatArray(n)
        if (n < 2) return out

        val cumArc = DoubleArray(n)
        val blockId = IntArray(n)
        var currentBlock = 0
        for (i in 1 until n) {
            val dtSec = (validRaw[i].timestampEpochMs - validRaw[i - 1].timestampEpochMs) / 1_000.0
            if (dtSec <= 0.0 || dtSec > config.maxKinematicStepGapSec) {
                currentBlock += 1
                cumArc[i] = 0.0
            } else {
                val step = hypot(
                    smoothedEnu[i].eastMeters - smoothedEnu[i - 1].eastMeters,
                    smoothedEnu[i].northMeters - smoothedEnu[i - 1].northMeters
                )
                cumArc[i] = cumArc[i - 1] + step
            }
            blockId[i] = currentBlock
        }

        val winLen = config.spatialSlopeWindowMeters
        var blockStart = 0
        var anchorIdx = 0
        for (j in 1 until n) {
            if (blockId[j] != blockId[blockStart]) {
                blockStart = j
                anchorIdx = j
                out[j] = 0f
                continue
            }
            val horizSpeed = smoothedEnu[j].horizontalSpeedMps
            if (horizSpeed < config.minSkinningSlopeHorizSpeedMps &&
                validRaw[j].speedMps < config.minSkinningSlopeHorizSpeedMps
            ) {
                out[j] = 0f
                continue
            }

            val targetArc = cumArc[j] - winLen
            if (targetArc >= cumArc[blockStart]) {
                // O(N) monotone sliding two-pointer across cumArc (immune to multi-hour stationary breaks)
                while (anchorIdx + 1 < j && cumArc[anchorIdx + 1] <= targetArc) {
                    anchorIdx += 1
                }
                val i = min(anchorIdx + 1, j)
                val span = cumArc[i] - cumArc[anchorIdx]
                val f = if (span > 1e-6) ((targetArc - cumArc[anchorIdx]) / span).coerceIn(0.0, 1.0) else 0.0
                val anchorE = smoothedEnu[anchorIdx].eastMeters +
                    f * (smoothedEnu[i].eastMeters - smoothedEnu[anchorIdx].eastMeters)
                val anchorN = smoothedEnu[anchorIdx].northMeters +
                    f * (smoothedEnu[i].northMeters - smoothedEnu[anchorIdx].northMeters)
                val anchorU = smoothedAlt[anchorIdx] + f * (smoothedAlt[i] - smoothedAlt[anchorIdx])
                val anchorT = validRaw[anchorIdx].timestampEpochMs +
                    ((validRaw[i].timestampEpochMs - validRaw[anchorIdx].timestampEpochMs) * f).toLong()
                val dtSec = (validRaw[j].timestampEpochMs - anchorT) / 1_000.0
                val chord = hypot(
                    smoothedEnu[j].eastMeters - anchorE,
                    smoothedEnu[j].northMeters - anchorN
                )
                if (dtSec in 0.2..65.0 && chord >= winLen * 0.6) {
                    out[j] = GeoMath.slopeDegrees(smoothedAlt[j] - anchorU, chord)
                        .coerceIn(0f, config.maxTerrainSlopeDeg)
                }
            } else if (cumArc[j] >= config.minLiveSlopeDisplacementMeters) {
                val chord = hypot(
                    smoothedEnu[j].eastMeters - smoothedEnu[blockStart].eastMeters,
                    smoothedEnu[j].northMeters - smoothedEnu[blockStart].northMeters
                )
                if (chord >= config.minLiveSlopeDisplacementMeters * 0.7) {
                    out[j] = GeoMath.slopeDegrees(smoothedAlt[j] - smoothedAlt[blockStart], chord)
                        .coerceIn(0f, config.maxTerrainSlopeDeg)
                }
            }
        }
        return out
    }

    private fun resolveRaw3dSpeedMps(
        point: TrackPoint,
        enuHorizSpeedMps: Double,
        verticalSpeedMps: Double,
        isFirstSample: Boolean
    ): Double {
        if (isFirstSample && point.speedMps <= 0f) return 0.0
        val dopplerValid = point.hasDopplerSpeed &&
            point.speedMps >= 0f &&
            (point.speedAccuracyMps == null || point.speedAccuracyMps <= config.maxDopplerSpeedAccuracyMps)

        return when {
            dopplerValid -> {
                // Upgrade verified 2D GNSS horizontal Doppler speed to true 3D slope-tangent speed
                val horiz = point.speedMps.toDouble()
                hypot(horiz, sanitizeVerticalSpeedFor3d(horiz, verticalSpeedMps))
            }
            point.hasDopplerSpeed -> {
                // High speedAccuracyMps error (> 2.5 m/s) -> fall back to 2D ENU Kalman + RTS vertical speed
                hypot(enuHorizSpeedMps, sanitizeVerticalSpeedFor3d(enuHorizSpeedMps, verticalSpeedMps))
            }
            point.speedMps > 0f -> {
                // Stored DB / GPX / synthetic 3D speed
                point.speedMps.toDouble()
            }
            else -> {
                val safeVz = sanitizeVerticalSpeedFor3d(enuHorizSpeedMps, verticalSpeedMps)
                if (enuHorizSpeedMps < 0.30 && abs(safeVz) < 0.20) {
                    0.0
                } else {
                    hypot(enuHorizSpeedMps, safeVz)
                }
            }
        }
    }

    /**
     * Rejects physically impossible vertical speeds (implied slope > 55 deg + 2 m/s margin)
     * so corrupted GPS/baro altitude cliffs never inflate 3D skiing speed.
     */
    private fun sanitizeVerticalSpeedFor3d(
        horizSpeedMps: Double,
        verticalSpeedMps: Double
    ): Double {
        if (!verticalSpeedMps.isFinite()) return 0.0
        val maxPlausibleVert = horizSpeedMps.coerceAtLeast(0.0) * GeoMath.MAX_TERRAIN_SLOPE_TAN + 2.0
        return if (abs(verticalSpeedMps) > maxPlausibleVert) 0.0 else verticalSpeedMps
    }

    /**
     * Detects sustained or sudden corrupted GPS altitude cliffs (e.g. altitude dropping -1300 m
     * to valley floor mid-run for 60-90 s and snapping back) that exceed physically reachable
     * vertical rates (`max(40 m, elapsedSec * 12 m/s)`).
     */
    private fun detectCorruptedGpsAltitudeCliffs(
        validRaw: List<TrackPoint>,
        medianGpsAltitudes: DoubleArray,
        smoothedEnu: List<GeoMath.EnuKinematicsState>
    ): BooleanArray {
        val n = validRaw.size
        val corrupted = BooleanArray(n)
        var lastValidAlt: Double? = null
        var lastValidTimeMs = 0L
        var cumHorizSinceValid = 0.0

        for (i in 0 until n) {
            val pt = validRaw[i]
            val hasGpsAlt = pt.gpsAltitudeMeters != 0.0 && pt.gpsAltitudeMeters.isFinite()
            val dtSec = if (i == 0) {
                0.0
            } else {
                (pt.timestampEpochMs - validRaw[i - 1].timestampEpochMs) / 1_000.0
            }
            val isNewBlock = i == 0 || dtSec <= 0.0 || dtSec > config.maxFilterGapResetSec
            val alt = medianGpsAltitudes[i]

            if (isNewBlock) {
                lastValidAlt = if (hasGpsAlt && alt.isFinite()) alt else null
                lastValidTimeMs = pt.timestampEpochMs
                cumHorizSinceValid = 0.0
                continue
            }

            cumHorizSinceValid += hypot(
                smoothedEnu[i].eastMeters - smoothedEnu[i - 1].eastMeters,
                smoothedEnu[i].northMeters - smoothedEnu[i - 1].northMeters
            )

            if (!hasGpsAlt || !alt.isFinite()) continue

            val anchor = lastValidAlt
            if (anchor == null) {
                lastValidAlt = alt
                lastValidTimeMs = pt.timestampEpochMs
                cumHorizSinceValid = 0.0
                continue
            }

            val elapsedSec = ((pt.timestampEpochMs - lastValidTimeMs) / 1_000.0).coerceAtLeast(0.0)
            val maxByTime = elapsedSec * MAX_PLAUSIBLE_VERTICAL_RATE_MPS
            val maxByHoriz = cumHorizSinceValid * MAX_CLIFF_SLOPE_TAN + 40.0
            val maxPlausibleDelta = max(40.0, min(maxByTime, maxByHoriz))
            if (abs(alt - anchor) > maxPlausibleDelta) {
                corrupted[i] = true
            } else {
                lastValidAlt = alt
                lastValidTimeMs = pt.timestampEpochMs
                cumHorizSinceValid = 0.0
            }
        }
        return corrupted
    }

    private fun gateTangentialAccelerationsBatch(
        timestampsMs: LongArray,
        speedsMps: DoubleArray,
        slopesDeg: FloatArray
    ): DoubleArray {
        val n = speedsMps.size
        val out = speedsMps.copyOf()
        if (n < 3) return out

        // Pass 1: Interpolate isolated 1-point speed anomalies violating [-15.0, g0*sin(alpha) + 4.5] m/s^2
        for (k in 1 until (n - 1)) {
            val dtPrev = (timestampsMs[k] - timestampsMs[k - 1]) / 1_000.0
            val dtNext = (timestampsMs[k + 1] - timestampsMs[k]) / 1_000.0
            if (dtPrev <= 0.0 || dtNext <= 0.0 || dtPrev > 5.0 || dtNext > 5.0) continue

            val slopeRad = Math.toRadians(max(slopesDeg[k], slopesDeg[k - 1]).toDouble())
            val aMax = GeoMath.STANDARD_GRAVITY_MPS2 * sin(slopeRad) + config.maxExtraForwardPushAccelMps2
            val aMin = config.minTangentialAccelMps2

            val aIn = (out[k] - out[k - 1]) / dtPrev
            val aOut = (out[k + 1] - out[k]) / dtNext
            val spanDt = dtPrev + dtNext
            val aBridge = (out[k + 1] - out[k - 1]) / spanDt

            val violatesStep = (aIn > aMax || aIn < aMin) && (aOut < aMin || aOut > aMax)
            if (violatesStep && aBridge in aMin..aMax) {
                val frac = dtPrev / spanDt
                out[k] = out[k - 1] + frac * (out[k + 1] - out[k - 1])
            }
        }
        return out
    }

    private fun computeWindAdaptiveBaroVariance(
        speed3dMps: Double,
        predictedAltMeters: Double? = null,
        measBaroAltMeters: Double? = null
    ): Double {
        val baseVar = config.sigmaBaroBaseMeters * config.sigmaBaroBaseMeters
        val windStd = config.windDynamicPressureCoeffSec2PerM * speed3dMps * speed3dMps
        val nominalVar = baseVar + windStd * windStd
        // Huber aerodynamic gust down-weighting at high speed (> 6 m/s): sudden Venturi pressure
        // drops produce large innovations against inertial prediction and are smoothly de-weighted.
        if (speed3dMps > 6.0 && predictedAltMeters != null && measBaroAltMeters != null) {
            val innovAbs = abs(measBaroAltMeters - predictedAltMeters)
            if (innovAbs > 1.5) {
                val huberScale = innovAbs * innovAbs
                return nominalVar * huberScale
            }
        }
        return nominalVar
    }

    private fun computeGpsVerticalVariance(point: TrackPoint, hasBaro: Boolean): Double {
        val explicitVert = point.verticalAccuracyMeters?.takeIf { it.isFinite() && it > 0f }?.toDouble()
        if (explicitVert != null) {
            return max(explicitVert * explicitVert, config.minGpsVerticalVarianceM2)
        }
        // When Android verticalAccuracyMeters is absent, mountain VDOP is ~2.5-3.5x HDOP
        val hAcc = point.horizontalAccuracyMeters.coerceAtLeast(1.0f).toDouble()
        return if (hasBaro) {
            val sigmaVert = max(3.0 * hAcc, 16.0)
            max(sigmaVert * sigmaVert, config.minGpsVerticalVarianceM2)
        } else {
            val sigmaVert = max(1.6 * hAcc, 6.5)
            max(sigmaVert * sigmaVert, 42.25)
        }
    }

    private fun estimatePriorSpeed3d(
        point: TrackPoint,
        enuHorizSpeedMps: Double,
        currentVzMps: Double
    ): Double {
        val vh = if (point.speedMps > 0f) point.speedMps.toDouble() else enuHorizSpeedMps
        return hypot(vh, currentVzMps)
    }

    private fun selectProcessAccelStd(
        point: TrackPoint,
        horizSpeedMps: Double,
        currentVzMps: Double,
        hasBaro: Boolean,
        overrideState: ActivityState = point.rawState
    ): Double {
        val base = when (overrideState) {
            ActivityState.SKIING -> config.sigmaAccelSkiingMps2
            ActivityState.LIFT, ActivityState.SKINNING -> config.sigmaAccelLiftMps2
            ActivityState.IDLE, ActivityState.QUEUE -> config.sigmaAccelIdleMps2
            ActivityState.UNKNOWN -> {
                val speed = max(horizSpeedMps, point.speedMps.toDouble())
                when {
                    speed < 0.8 -> config.sigmaAccelIdleMps2
                    speed <= 6.5 && currentVzMps > 0.20 -> config.sigmaAccelLiftMps2
                    else -> config.sigmaAccelSkiingMps2
                }
            }
        }
        return if (hasBaro) base else min(base, 0.85)
    }

    private fun updateLiveZuptState(
        point: TrackPoint,
        rawEastMeters: Double,
        rawNorthMeters: Double,
        stepHorizMeters: Double,
        dtSec: Double,
        accelMagnitudeVarianceMps4: Float? = null
    ): Pair<Boolean, Boolean> {
        val imuDynamic = accelMagnitudeVarianceMps4 != null &&
            accelMagnitudeVarianceMps4.isFinite() &&
            accelMagnitudeVarianceMps4 > IMU_ZUPT_DYNAMIC_VARIANCE_MPS4
        val imuStationary = accelMagnitudeVarianceMps4 != null &&
            accelMagnitudeVarianceMps4.isFinite() &&
            accelMagnitudeVarianceMps4 >= 0f &&
            accelMagnitudeVarianceMps4 <= IMU_ZUPT_STATIONARY_VARIANCE_MPS4

        if (imuDynamic) {
            liveZuptOriginEast = null
            liveZuptOriginNorth = null
            liveZuptAccumulatedSec = 0.0
            return false to false
        }

        val speedThreshold = if (imuStationary && !point.hasDopplerSpeed) {
            max(config.zuptMaxSpeedMps, IMU_ZUPT_MULTIPATH_SPEED_TOLERANCE_MPS)
        } else {
            config.zuptMaxSpeedMps
        }
        val lowReportedSpeed = point.speedMps >= 0f && point.speedMps < speedThreshold
        val maxDriftRadius = max(3.5 * point.horizontalAccuracyMeters.toDouble(), 16.0)
        val hasDoppler = point.hasDopplerSpeed
        val stepLimit = if (imuStationary) IMU_ZUPT_MULTIPATH_SPEED_TOLERANCE_MPS.toDouble() else 0.85
        val stepSpeedOk = hasDoppler || dtSec <= 0.0 || (stepHorizMeters / dtSec) < stepLimit

        if (!lowReportedSpeed || !stepSpeedOk || dtSec > config.maxKinematicStepGapSec) {
            liveZuptOriginEast = null
            liveZuptOriginNorth = null
            liveZuptAccumulatedSec = 0.0
            return false to false
        }

        val anchorE = liveZuptOriginEast
        val anchorN = liveZuptOriginNorth
        if (anchorE == null || anchorN == null) {
            liveZuptOriginEast = rawEastMeters
            liveZuptOriginNorth = rawNorthMeters
            liveZuptAccumulatedSec = 0.0
            return true to false
        }

        val driftFromAnchor = hypot(rawEastMeters - anchorE, rawNorthMeters - anchorN)
        if (driftFromAnchor > maxDriftRadius) {
            liveZuptOriginEast = rawEastMeters
            liveZuptOriginNorth = rawNorthMeters
            liveZuptAccumulatedSec = 0.0
            return false to false
        }

        liveZuptAccumulatedSec += dtSec.coerceAtLeast(0.0)
        val activationDuration = if (imuStationary) {
            min(config.zuptActivationDurationSec, IMU_ZUPT_ACTIVATION_SEC)
        } else {
            config.zuptActivationDurationSec
        }
        return true to (liveZuptAccumulatedSec >= activationDuration)
    }

    private fun computeBatchZuptFlags(
        points: List<TrackPoint>,
        projectedEnu: Array<GeoMath.EnuCoordinate>
    ): Pair<BooleanArray, BooleanArray> {
        val n = points.size
        val lowMotion = BooleanArray(n)
        val zupt = BooleanArray(n)
        if (n == 0) return lowMotion to zupt

        var anchorIdx = -1
        var accumSec = 0.0
        for (i in 0 until n) {
            val pt = points[i]
            val enu = projectedEnu[i]
            val dtSec = if (i == 0) 0.0 else (pt.timestampEpochMs - points[i - 1].timestampEpochMs) / 1_000.0
            val lowReportedSpeed = pt.speedMps >= 0f && pt.speedMps < config.zuptMaxSpeedMps
            if (!lowReportedSpeed || dtSec < 0.0 || dtSec > config.maxKinematicStepGapSec) {
                anchorIdx = -1
                accumSec = 0.0
                continue
            }

            if (!pt.hasDopplerSpeed) {
                // Without Doppler speed (e.g. raw GPX without <speed>), verify multi-second net displacement
                val probeIdx = min(n - 1, i + 4)
                val probeSpanSec = (points[probeIdx].timestampEpochMs - pt.timestampEpochMs) / 1_000.0
                if (probeSpanSec >= 1.5) {
                    val netChord = hypot(
                        projectedEnu[probeIdx].eastMeters - enu.eastMeters,
                        projectedEnu[probeIdx].northMeters - enu.northMeters
                    )
                    if (netChord / probeSpanSec > 1.2 &&
                        netChord > max(2.2 * pt.horizontalAccuracyMeters.toDouble(), 10.0)
                    ) {
                        anchorIdx = -1
                        accumSec = 0.0
                        continue
                    }
                }
            }

            if (anchorIdx < 0) {
                anchorIdx = i
                accumSec = 0.0
                lowMotion[i] = true
                continue
            }

            val anchorEnu = projectedEnu[anchorIdx]
            val maxRadius = max(3.5 * pt.horizontalAccuracyMeters.toDouble(), 16.0)
            if (hypot(enu.eastMeters - anchorEnu.eastMeters, enu.northMeters - anchorEnu.northMeters) > maxRadius) {
                anchorIdx = i
                accumSec = 0.0
                lowMotion[i] = true
                continue
            }

            lowMotion[i] = true
            accumSec += dtSec
            if (accumSec >= config.zuptActivationDurationSec) {
                if (!zupt[i - 1]) {
                    // Back-pin the 3 s ZUPT lead-in window to prevent start-of-standstill wander
                    for (k in anchorIdx..i) {
                        zupt[k] = true
                    }
                } else {
                    zupt[i] = true
                }
            }
        }
        return lowMotion to zupt
    }

    /**
     * Marks strictly ground-contact points (`SKIING`, `SKINNING`, `QUEUE`, `IDLE`) eligible for
     * DEM terrain anchoring while excluding `LIFT` points (plus a 5-second safety buffer around
     * `LIFT` boarding/unloading towers) and unclassified `UNKNOWN` points.
     */
    private fun computeDemGroundEligibilityMask(
        points: List<TrackPoint>,
        states: List<ActivityState>
    ): BooleanArray {
        val n = points.size
        val eligible = BooleanArray(n)
        for (i in 0 until n) {
            val st = states[i]
            eligible[i] = st == ActivityState.SKIING ||
                st == ActivityState.SKINNING ||
                st == ActivityState.QUEUE ||
                st == ActivityState.IDLE
        }

        val guardMs = config.demLiftTransitionGuardMs
        var lastLiftEpochMs: Long? = null
        for (i in 0 until n) {
            if (states[i] == ActivityState.LIFT) {
                lastLiftEpochMs = points[i].timestampEpochMs
                eligible[i] = false
            } else if (lastLiftEpochMs != null && points[i].timestampEpochMs - lastLiftEpochMs <= guardMs) {
                eligible[i] = false
            }
        }
        var nextLiftEpochMs: Long? = null
        for (i in (n - 1) downTo 0) {
            if (states[i] == ActivityState.LIFT) {
                nextLiftEpochMs = points[i].timestampEpochMs
                eligible[i] = false
            } else if (nextLiftEpochMs != null && nextLiftEpochMs - points[i].timestampEpochMs <= guardMs) {
                eligible[i] = false
            }
        }
        return eligible
    }

    private data class StationVisit(
        val timeSec: Double,
        val rawBaroAltMeters: Double
    )

    private class SpatialStationCluster(
        var centerEast: Double,
        var centerNorth: Double,
        val blockId: Int
    ) {
        var sampleCount: Int = 0
        val visits = ArrayList<StationVisit>(8)
        var activeVisitLastSec: Double = Double.NEGATIVE_INFINITY
        val activeVisitAlts = ArrayList<Double>(32)
        var activeVisitTimeSum: Double = 0.0

        fun addSample(east: Double, north: Double, timeSec: Double, rawBaroAlt: Double) {
            sampleCount += 1
            val w = 1.0 / sampleCount.toDouble()
            centerEast += w * (east - centerEast)
            centerNorth += w * (north - centerNorth)

            if (activeVisitAlts.isNotEmpty() && timeSec - activeVisitLastSec > 300.0) {
                flushVisit()
            }
            activeVisitLastSec = timeSec
            activeVisitTimeSum += timeSec
            activeVisitAlts.add(rawBaroAlt)
        }

        fun flushVisit() {
            if (activeVisitAlts.size >= 3) {
                val meanTime = activeVisitTimeSum / activeVisitAlts.size.toDouble()
                val sorted = activeVisitAlts.sorted()
                val mid = sorted.size / 2
                val medAlt = if (sorted.size % 2 == 1) sorted[mid] else 0.5 * (sorted[mid - 1] + sorted[mid])
                visits.add(StationVisit(timeSec = meanTime, rawBaroAltMeters = medAlt))
            }
            activeVisitAlts.clear()
            activeVisitTimeSum = 0.0
        }
    }

    /**
     * Estimates slow linear atmospheric weather pressure drift (`m/s`) over the ski day when the
     * skier revisits the same lift station / lodge spatial cluster (`< 25 m` horizontally) more
     * than `20 minutes` apart within a continuous barometric recording block.
     */
    private fun estimateStationPressureDriftMps(
        validRaw: List<TrackPoint>,
        smoothedEnu: List<GeoMath.EnuKinematicsState>,
        zeroPhasePressures: Array<Double?>,
        hintStates: List<ActivityState>
    ): Double? {
        val n = validRaw.size
        if (n < 60) return null
        val t0Ms = validRaw[0].timestampEpochMs
        if ((validRaw[n - 1].timestampEpochMs - t0Ms) / 1_000.0 < config.stationRevisitMinSpanSec) {
            return null
        }

        val clusters = ArrayList<SpatialStationCluster>()
        var blockId = 0
        var prevP: Double? = null
        var rawRelAlt = firstReliableOriginAltitude(validRaw)

        for (i in 0 until n) {
            val p = zeroPhasePressures[i]
            val dtSec = if (i == 0) 0.0 else (validRaw[i].timestampEpochMs - validRaw[i - 1].timestampEpochMs) / 1_000.0
            if (p == null || (i > 0 && (dtSec <= 0.0 || dtSec > config.maxFilterGapResetSec))) {
                blockId += 1
                prevP = p
                continue
            }
            if (prevP != null && dtSec > 0.0) {
                val tAirK = weatherContext.airTemperatureKelvinAt(rawRelAlt)
                rawRelAlt += GeoMath.hypsometricDeltaAltitudeMeters(prevP, p, tAirK)
            }
            prevP = p

            val st = hintStates[i]
            val enu = smoothedEnu[i]
            val isStationCandidate = st != ActivityState.LIFT &&
                st != ActivityState.SKIING &&
                enu.horizontalSpeedMps <= 1.2 &&
                validRaw[i].speedMps <= 1.5f
            if (!isStationCandidate) continue

            val relTimeSec = (validRaw[i].timestampEpochMs - t0Ms) / 1_000.0
            var matched: SpatialStationCluster? = null
            for (c in clusters) {
                if (c.blockId == blockId &&
                    hypot(enu.eastMeters - c.centerEast, enu.northMeters - c.centerNorth) <= config.stationClusterRadiusMeters
                ) {
                    matched = c
                    break
                }
            }
            if (matched == null) {
                if (clusters.size >= 64) continue
                matched = SpatialStationCluster(enu.eastMeters, enu.northMeters, blockId)
                clusters.add(matched)
            }
            matched.addSample(enu.eastMeters, enu.northMeters, relTimeSec, rawRelAlt)
        }

        val slopeEstimates = ArrayList<Double>()
        for (c in clusters) {
            c.flushVisit()
            if (c.visits.size < 2) continue
            val firstVisit = c.visits.first()
            for (vIdx in 1 until c.visits.size) {
                val laterVisit = c.visits[vIdx]
                val spanSec = laterVisit.timeSec - firstVisit.timeSec
                if (spanSec >= config.stationRevisitMinSpanSec) {
                    val rateMps = (laterVisit.rawBaroAltMeters - firstVisit.rawBaroAltMeters) / spanSec
                    if (abs(rateMps) <= config.maxWeatherPressureDriftMps) {
                        slopeEstimates.add(rateMps)
                    }
                }
            }
        }
        if (slopeEstimates.isEmpty()) return null
        return medianOfCollection(slopeEstimates)
    }

    private fun computeZeroPhaseLowPassPressures(points: List<TrackPoint>): Array<Double?> {
        val n = points.size
        val out = arrayOfNulls<Double>(n)
        if (n == 0) return out

        val tau = 1.0 / (2.0 * PI * config.pressureLowPassCutoffHz)
        var start = 0
        while (start < n) {
            val p0 = points[start].pressureHpa?.takeIf { it > 10f && it.isFinite() }?.toDouble()
            if (p0 == null) {
                start += 1
                continue
            }
            var end = start
            while (end + 1 < n) {
                val pNext = points[end + 1].pressureHpa?.takeIf { it > 10f && it.isFinite() }?.toDouble()
                val dt = (points[end + 1].timestampEpochMs - points[end].timestampEpochMs) / 1_000.0
                if (pNext == null || dt <= 0.0 || dt > config.maxFilterGapResetSec) break
                end += 1
            }

            val len = end - start + 1
            val fwd = DoubleArray(len)
            fwd[0] = p0
            for (k in 1 until len) {
                val rawP = points[start + k].pressureHpa!!.toDouble()
                val dt = (points[start + k].timestampEpochMs - points[start + k - 1].timestampEpochMs) / 1_000.0
                val alpha = (dt / (tau + dt)).coerceIn(0.0, 1.0)
                fwd[k] = fwd[k - 1] + alpha * (rawP - fwd[k - 1])
            }
            val bwd = DoubleArray(len)
            bwd[len - 1] = fwd[len - 1]
            for (k in (len - 2) downTo 0) {
                val dt = (points[start + k + 1].timestampEpochMs - points[start + k].timestampEpochMs) / 1_000.0
                val alpha = (dt / (tau + dt)).coerceIn(0.0, 1.0)
                bwd[k] = bwd[k + 1] + alpha * (fwd[k] - bwd[k + 1])
            }
            for (k in 0 until len) {
                out[start + k] = bwd[k]
            }
            start = end + 1
        }
        return out
    }

    private fun computeSlidingMedianGpsAltitudes(
        points: List<TrackPoint>,
        windowRadius: Int
    ): DoubleArray {
        val n = points.size
        val out = DoubleArray(n)
        val buf = ArrayList<Double>(2 * windowRadius + 1)
        for (i in 0 until n) {
            buf.clear()
            val lo = max(0, i - windowRadius)
            val hi = min(n - 1, i + windowRadius)
            for (j in lo..hi) {
                val alt = points[j].gpsAltitudeMeters
                if (alt != 0.0 && alt.isFinite()) {
                    buf.add(alt)
                }
            }
            out[i] = if (buf.isEmpty()) points[i].gpsAltitudeMeters else medianOfCollection(buf)
        }
        return out
    }

    private fun medianOfCollection(values: Collection<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            0.5 * (sorted[mid - 1] + sorted[mid])
        }
    }

    private fun firstReliableOriginAltitude(points: List<TrackPoint>): Double {
        val first3d = points.firstOrNull { it.gpsAltitudeMeters != 0.0 && it.gpsAltitudeMeters.isFinite() }
        if (first3d != null) return first3d.gpsAltitudeMeters
        val firstBaro = points.firstOrNull { it.pressureHpa != null && it.pressureHpa > 10f }
        if (firstBaro != null) {
            return GeoMath.pressureToStandardAltitudeMeters(firstBaro.pressureHpa!!.toDouble())
        }
        return 0.0
    }

    private fun isValidNumericSample(point: TrackPoint): Boolean {
        return point.latitude.isFinite() &&
            point.longitude.isFinite() &&
            point.latitude in -90.0..90.0 &&
            point.longitude in -180.0..180.0 &&
            point.gpsAltitudeMeters.isFinite() &&
            point.horizontalAccuracyMeters.isFinite() &&
            point.horizontalAccuracyMeters >= 0f &&
            point.speedMps.isFinite()
    }

    private fun isStrictlyIncreasing(points: List<TrackPoint>): Boolean {
        for (i in 1 until points.size) {
            if (points[i].timestampEpochMs < points[i - 1].timestampEpochMs) {
                return false
            }
        }
        return true
    }

    /**
     * Hand-unrolled 3-state `[h, v_z, b_p]^T` Double-precision Kalman filter with symmetric
     * Joseph-form covariance updates.
     */
    private class AltimeterKalman3State {
        var h: Double = 0.0
        var vz: Double = 0.0
        var bp: Double = 0.0

        // Symmetric 3x3 covariance matrix P
        var p00: Double = 225.0
        var p01: Double = 0.0
        var p02: Double = 0.0
        var p11: Double = 9.0
        var p12: Double = 0.0
        var p22: Double = 225.0
        private var hasVzSeed: Boolean = false
        private var initAnchorAlt: Double = 0.0
        private var lastPredictDtSec: Double = 1.0

        fun reset() {
            h = 0.0
            vz = 0.0
            bp = 0.0
            p00 = 225.0
            p01 = 0.0
            p02 = 0.0
            p11 = 9.0
            p12 = 0.0
            p22 = 225.0
            hasVzSeed = false
            initAnchorAlt = 0.0
            lastPredictDtSec = 1.0
        }

        /**
         * Anti-correlated `(h, b_p)` initialization (`P02 = -sigma_0^2`): allows absolute MSL
         * altitude and initial barometer offset to converge from noisy GNSS fixes without corrupting
         * sub-meter relative barometric elevation changes `h_k - h_0`.
         */
        fun initialize(
            initAlt: Double,
            anchorUncertaintyVar: Double,
            baroNoiseVar: Double,
            hasBaro: Boolean
        ) {
            h = initAlt
            vz = 0.0
            bp = 0.0
            hasVzSeed = false
            initAnchorAlt = initAlt
            lastPredictDtSec = 1.0
            if (hasBaro) {
                p00 = anchorUncertaintyVar + baroNoiseVar
                p01 = 0.0
                p02 = -anchorUncertaintyVar
                p11 = 36.0
                p12 = 0.0
                p22 = anchorUncertaintyVar
            } else {
                p00 = anchorUncertaintyVar
                p01 = 0.0
                p02 = 0.0
                p11 = 25.0
                p12 = 0.0
                p22 = 1e-6
            }
        }

        fun inflateAltitudeAndBiasVariance(extraVar: Double) {
            p00 += extraVar
            p22 += extraVar
        }

        fun predict(
            dtSec: Double,
            sigmaAccelMps2: Double,
            sigmaDriftMetersPerSqrtSec: Double
        ): AltPredSnapshot {
            lastPredictDtSec = dtSec.coerceAtLeast(1e-3)
            val dt2 = dtSec * dtSec
            val dt3 = dt2 * dtSec
            val dt4 = dt2 * dt2
            val qa = sigmaAccelMps2 * sigmaAccelMps2
            val qb = sigmaDriftMetersPerSqrtSec * sigmaDriftMetersPerSqrtSec * dtSec

            h += vz * dtSec

            // P^- = F P F^T + Q, where F = [[1, dt, 0], [0, 1, 0], [0, 0, 1]]
            val n00 = p00 + 2.0 * dtSec * p01 + dt2 * p11 + 0.25 * qa * dt4
            val n01 = p01 + dtSec * p11 + 0.5 * qa * dt3
            val n02 = p02 + dtSec * p12
            val n11 = p11 + qa * dt2
            val n12 = p12
            val n22 = p22 + qb

            p00 = n00
            p01 = n01
            p02 = n02
            p11 = n11
            p12 = n12
            p22 = n22

            return AltPredSnapshot(
                x0Pred = h,
                x1Pred = vz,
                x2Pred = bp,
                p00Pred = p00,
                p01Pred = p01,
                p02Pred = p02,
                p11Pred = p11,
                p12Pred = p12,
                p22Pred = p22
            )
        }

        /** Observation `z_baro = h + b_p + v` -> `H = [1, 0, 1]`. */
        fun updateBaro(zBaroMeters: Double, rBaroVar: Double) {
            if (!hasVzSeed && lastPredictDtSec in 0.05..10.0) {
                vz = ((zBaroMeters - initAnchorAlt) / lastPredictDtSec).coerceIn(-25.0, 25.0)
                h = zBaroMeters - bp
                hasVzSeed = true
            }
            josephScalarUpdate(
                h0 = 1.0,
                h1 = 0.0,
                h2 = 1.0,
                meas = zBaroMeters,
                rVar = rBaroVar.coerceAtLeast(1e-6)
            )
        }

        /**
         * Observation `z_gps = h + v` -> `H = [1, 0, 0]` with `3-sigma` Mahalanobis gate
         * (`y^2 / S <= chi2Threshold`). Returns `true` if accepted.
         */
        fun updateGpsWithMahalanobisGate(
            zGpsMeters: Double,
            rGpsVar: Double,
            chi2Threshold: Double
        ): Boolean {
            val safeR = rGpsVar.coerceAtLeast(1.0)
            val innov = zGpsMeters - h
            val s = (p00 + safeR).coerceAtLeast(1e-9)
            val nis = (innov * innov) / s
            if (nis > chi2Threshold) {
                return false
            }
            josephScalarUpdate(
                h0 = 1.0,
                h1 = 0.0,
                h2 = 0.0,
                meas = zGpsMeters,
                rVar = safeR
            )
            return true
        }

        /** Zero-Velocity Update (`v_z = 0`, `H = [0, 1, 0]`) while stationary to lock baro drift. */
        fun updateZeroVerticalVelocity(rVzVar: Double = 0.0025) {
            josephScalarUpdate(
                h0 = 0.0,
                h1 = 1.0,
                h2 = 0.0,
                meas = 0.0,
                rVar = rVzVar
            )
        }

        /**
         * Ground-contact DEM terrain observation (`z_dem = h + v_dem`, `H = [1, 0, 0]`, `sigma ~ 3 m`).
         * Maintains a minimum altitude/bias adaptability floor when systematic offset exists so
         * barometer bias `b_p` smoothly locks onto DEM terrain without distorting relative `v_z`.
         */
        fun updateDemGroundAnchor(
            zDemMeters: Double,
            rDemVar: Double,
            maxSanityOffsetMeters: Double = 250.0
        ): Boolean {
            val diff = abs(zDemMeters - h)
            if (!diff.isFinite() || diff > maxSanityOffsetMeters) return false
            if (diff > 1.5 && p00 < 1.0) {
                val boost = min(diff * diff * 0.25, 36.0)
                p00 += boost
                p02 -= boost
                p22 += boost
            }
            josephScalarUpdate(
                h0 = 1.0,
                h1 = 0.0,
                h2 = 0.0,
                meas = zDemMeters,
                rVar = rDemVar.coerceAtLeast(1.0)
            )
            return true
        }

        private fun josephScalarUpdate(
            h0: Double,
            h1: Double,
            h2: Double,
            meas: Double,
            rVar: Double
        ) {
            // P * H^T
            val ph0 = p00 * h0 + p01 * h1 + p02 * h2
            val ph1 = p01 * h0 + p11 * h1 + p12 * h2
            val ph2 = p02 * h0 + p12 * h1 + p22 * h2

            val s = (h0 * ph0 + h1 * ph1 + h2 * ph2 + rVar).coerceAtLeast(1e-12)
            val k0 = ph0 / s
            val k1 = ph1 / s
            val k2 = ph2 / s

            val y = meas - (h0 * h + h1 * vz + h2 * bp)
            h += k0 * y
            vz += k1 * y
            bp += k2 * y

            // Joseph form: P+ = A P A^T + R (K K^T), where A = I - K H
            val a00 = 1.0 - k0 * h0
            val a01 = -k0 * h1
            val a02 = -k0 * h2
            val a10 = -k1 * h0
            val a11 = 1.0 - k1 * h1
            val a12 = -k1 * h2
            val a20 = -k2 * h0
            val a21 = -k2 * h1
            val a22 = 1.0 - k2 * h2

            // B = A * P
            val b00 = a00 * p00 + a01 * p01 + a02 * p02
            val b01 = a00 * p01 + a01 * p11 + a02 * p12
            val b02 = a00 * p02 + a01 * p12 + a02 * p22

            val b10 = a10 * p00 + a11 * p01 + a12 * p02
            val b11 = a10 * p01 + a11 * p11 + a12 * p12
            val b12 = a10 * p02 + a11 * p12 + a12 * p22

            val b20 = a20 * p00 + a21 * p01 + a22 * p02
            val b21 = a20 * p01 + a21 * p11 + a22 * p12
            val b22 = a20 * p02 + a21 * p12 + a22 * p22

            // C = B * A^T + R * K * K^T (explicitly symmetrized)
            val c00 = b00 * a00 + b01 * a01 + b02 * a02 + rVar * k0 * k0
            val c01 = b00 * a10 + b01 * a11 + b02 * a12 + rVar * k0 * k1
            val c02 = b00 * a20 + b01 * a21 + b02 * a22 + rVar * k0 * k2
            val c10 = b10 * a00 + b11 * a01 + b12 * a02 + rVar * k1 * k0
            val c11 = b10 * a10 + b11 * a11 + b12 * a12 + rVar * k1 * k1
            val c12 = b10 * a20 + b11 * a21 + b12 * a22 + rVar * k1 * k2
            val c20 = b20 * a00 + b21 * a01 + b22 * a02 + rVar * k2 * k0
            val c21 = b20 * a10 + b21 * a11 + b22 * a12 + rVar * k2 * k1
            val c22 = b20 * a20 + b21 * a21 + b22 * a22 + rVar * k2 * k2

            p00 = c00.coerceAtLeast(1e-12)
            p01 = 0.5 * (c01 + c10)
            p02 = 0.5 * (c02 + c20)
            p11 = c11.coerceAtLeast(1e-12)
            p12 = 0.5 * (c12 + c21)
            p22 = c22.coerceAtLeast(1e-12)
        }

        fun snapshotAsBlockStart(dtSec: Double): AltRtsRecord = AltRtsRecord(
            x0Pred = h,
            x1Pred = vz,
            x2Pred = bp,
            p00Pred = p00,
            p01Pred = p01,
            p02Pred = p02,
            p11Pred = p11,
            p12Pred = p12,
            p22Pred = p22,
            x0Filt = h,
            x1Filt = vz,
            x2Filt = bp,
            p00Filt = p00,
            p01Filt = p01,
            p02Filt = p02,
            p11Filt = p11,
            p12Filt = p12,
            p22Filt = p22,
            dtFromPrevSec = dtSec,
            isBlockStart = true
        )

        fun snapshotAfterUpdate(pred: AltPredSnapshot, dtSec: Double): AltRtsRecord = AltRtsRecord(
            x0Pred = pred.x0Pred,
            x1Pred = pred.x1Pred,
            x2Pred = pred.x2Pred,
            p00Pred = pred.p00Pred,
            p01Pred = pred.p01Pred,
            p02Pred = pred.p02Pred,
            p11Pred = pred.p11Pred,
            p12Pred = pred.p12Pred,
            p22Pred = pred.p22Pred,
            x0Filt = h,
            x1Filt = vz,
            x2Filt = bp,
            p00Filt = p00,
            p01Filt = p01,
            p02Filt = p02,
            p11Filt = p11,
            p12Filt = p12,
            p22Filt = p22,
            dtFromPrevSec = dtSec,
            isBlockStart = false
        )
    }

    private data class AltPredSnapshot(
        val x0Pred: Double,
        val x1Pred: Double,
        val x2Pred: Double,
        val p00Pred: Double,
        val p01Pred: Double,
        val p02Pred: Double,
        val p11Pred: Double,
        val p12Pred: Double,
        val p22Pred: Double
    )

    private data class AltRtsRecord(
        val x0Pred: Double,
        val x1Pred: Double,
        val x2Pred: Double,
        val p00Pred: Double,
        val p01Pred: Double,
        val p02Pred: Double,
        val p11Pred: Double,
        val p12Pred: Double,
        val p22Pred: Double,
        val x0Filt: Double,
        val x1Filt: Double,
        val x2Filt: Double,
        val p00Filt: Double,
        val p01Filt: Double,
        val p02Filt: Double,
        val p11Filt: Double,
        val p12Filt: Double,
        val p22Filt: Double,
        val dtFromPrevSec: Double,
        val isBlockStart: Boolean
    )

    /**
     * Exact 3x3 Rauch-Tung-Striebel backward smoother update:
     * `G_k = P_{k|k} F_{k+1}^T (P_{k+1|k})^{-1}`, `x_{k|N} = x_{k|k} + G_k (x_{k+1|N} - x_{k+1|k})`.
     */
    private fun computeRtsBackwardStep3State(
        curr: AltRtsRecord,
        next: AltRtsRecord,
        nextSmooth0: Double,
        nextSmooth1: Double,
        nextSmooth2: Double
    ): DoubleArray {
        val dt = next.dtFromPrevSec
        // Regularized symmetric matrix A = P_{k+1|k} + eps * I
        val a00 = next.p00Pred + 1e-11
        val a01 = next.p01Pred
        val a02 = next.p02Pred
        val a11 = next.p11Pred + 1e-11
        val a12 = next.p12Pred
        val a22 = next.p22Pred + 1e-11

        // Cofactors of symmetric 3x3 matrix A
        val c00 = a11 * a22 - a12 * a12
        val c01 = -(a01 * a22 - a12 * a02)
        val c02 = a01 * a12 - a11 * a02
        val c11 = a00 * a22 - a02 * a02
        val c12 = -(a00 * a12 - a01 * a02)
        val c22 = a00 * a11 - a01 * a01

        val det = a00 * c00 + a01 * c01 + a02 * c02
        if (!det.isFinite() || abs(det) <= 1e-24) {
            return doubleArrayOf(curr.x0Filt, curr.x1Filt, curr.x2Filt)
        }
        val invDet = 1.0 / det
        val i00 = c00 * invDet
        val i01 = c01 * invDet
        val i02 = c02 * invDet
        val i11 = c11 * invDet
        val i12 = c12 * invDet
        val i22 = c22 * invDet

        // M = P_{k|k} * F^T, where F^T = [[1, 0, 0], [dt, 1, 0], [0, 0, 1]]
        val m00 = curr.p00Filt + dt * curr.p01Filt
        val m01 = curr.p01Filt
        val m02 = curr.p02Filt

        val m10 = curr.p01Filt + dt * curr.p11Filt
        val m11 = curr.p11Filt
        val m12 = curr.p12Filt

        val m20 = curr.p02Filt + dt * curr.p12Filt
        val m21 = curr.p12Filt
        val m22 = curr.p22Filt

        // G = M * A^{-1}
        val g00 = m00 * i00 + m01 * i01 + m02 * i02
        val g01 = m00 * i01 + m01 * i11 + m02 * i12
        val g02 = m00 * i02 + m01 * i12 + m02 * i22

        val g10 = m10 * i00 + m11 * i01 + m12 * i02
        val g11 = m10 * i01 + m11 * i11 + m12 * i12
        val g12 = m10 * i02 + m11 * i12 + m12 * i22

        val g20 = m20 * i00 + m21 * i01 + m22 * i02
        val g21 = m20 * i01 + m21 * i11 + m22 * i12
        val g22 = m20 * i02 + m21 * i12 + m22 * i22

        val dx0 = nextSmooth0 - next.x0Pred
        val dx1 = nextSmooth1 - next.x1Pred
        val dx2 = nextSmooth2 - next.x2Pred

        return doubleArrayOf(
            curr.x0Filt + g00 * dx0 + g01 * dx1 + g02 * dx2,
            curr.x1Filt + g10 * dx0 + g11 * dx1 + g12 * dx2,
            curr.x2Filt + g20 * dx0 + g21 * dx1 + g22 * dx2
        )
    }

    companion object {
        const val IMU_ZUPT_STATIONARY_VARIANCE_MPS4: Float = 0.04f
        const val IMU_ZUPT_DYNAMIC_VARIANCE_MPS4: Float = 0.18f
        const val IMU_ZUPT_MULTIPATH_SPEED_TOLERANCE_MPS: Float = 1.10f
        const val IMU_ZUPT_ACTIVATION_SEC: Double = 1.2
        private const val MAX_PLAUSIBLE_VERTICAL_RATE_MPS: Double = 9.0
        private const val MAX_CLIFF_SLOPE_TAN: Double = 0.85
        private const val MAX_GPS_DEM_DISAGREEMENT_METERS: Double = 80.0
    }
}
