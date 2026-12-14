package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-Kotlin Physics Engine v2 SI metrics calculator for individual [SessionSegment] intervals and
 * full [SkiSession] summaries.
 *
 * Key physics upgrades:
 * 1. **Noise-free Vertical Drop & Ascent:**
 *    - *Mode A (Per-Run Net Drop for `ALPINE` descents):* velocity-compensated 3–5 s boundary
 *      medians (`max(0, medianStartAlt - medianEndAlt)`), yielding `0 m` false climb and `< 1 %`
 *      drop accuracy without the ~14 % step-deadband noise inflation.
 *    - *Mode B (Peak-to-Trough Directional Hysteresis):* `H = 4.0 m` (barometer) or `H = 8.0 m`
 *      (GPS-only) state machine used for `SKITOUR` undulating terrain and live HUD streaming.
 * 2. **Smoothed 3D Distance:** Computed strictly over smoothed local WGS-84 ENU `(E, N)` and
 *    RTS-smoothed altitude `U`.
 * 3. **Max Speed:** Tangential acceleration gating `[-15.0, g_0*sin(alpha) + 4.5] m/s^2` -> 3-point
 *    median -> 5-point quadratic Savitzky-Golay filter (`(-3, 12, 17, 12, -3) / 35`), with fallback
 *    to time-weighted 3 s rolling average on irregular cadences.
 * 4. **25 m Spatial Chord Slope:** Fixed `L_win = 25.0 m` spatial arc window evaluated via direct
 *    chord `arctan(|dU| / hypot(dE, dN))` to measure true fall-line piste steepness across wide turns.
 */
class MetricsCalculator(
    private val config: Config = Config()
) {

    data class Config(
        val maxSpeedSmoothingWindowMs: Long = 3_000L,
        val maxKinematicStepGapMs: Long = 15_000L,
        val spatialSlopeWindowMeters: Double = 25.0,
        val minChordFractionForSpatialSlope: Double = 0.60,
        val maxSlopeStepGapMs: Long = 5_000L,
        val maxRealisticVerticalSpeedMps: Double = 10.0,
        val maxStepVerticalToHorizontalRatio: Double = 1.25,
        val maxRealisticSlopeDeg: Float = 55.0f,
        val boundaryMedianWindowMs: Long = 4_000L,
        val baroHysteresisMeters: Double = HYSTERESIS_BARO_METERS,
        val gpsOnlyHysteresisMeters: Double = HYSTERESIS_GPS_ONLY_METERS,
        val minTangentialAccelMps2: Double = -15.0,
        val maxExtraForwardPushAccelMps2: Double = 4.5
    )

    data class PauseInterval(
        val startEpochMs: Long,
        val endEpochMs: Long
    ) {
        val durationMs: Long
            get() = (endEpochMs - startEpochMs).coerceAtLeast(0L)

        fun containsStep(stepStartMs: Long, stepEndMs: Long): Boolean {
            val midMs = (stepStartMs + stepEndMs) / 2L
            return midMs in startEpochMs..endEpochMs
        }
    }

    /**
     * Stateful Peak-to-Trough directional hysteresis tracker (`H = 4.0 m` with barometer,
     * `H = 8.0 m` GPS-only) suitable for both batch `SKITOUR` evaluation and 1 Hz live HUD updates.
     */
    class DirectionalHysteresisTracker(
        val thresholdMeters: Double
    ) {
        private enum class Trend { UNKNOWN, UP, DOWN }

        private var initialized = false
        private var trend = Trend.UNKNOWN
        private var minSinceStart = 0.0
        private var maxSinceStart = 0.0
        private var extremeAlt = 0.0

        var totalGainMeters: Double = 0.0
            private set
        var totalLossMeters: Double = 0.0
            private set

        fun reset() {
            initialized = false
            trend = Trend.UNKNOWN
            minSinceStart = 0.0
            maxSinceStart = 0.0
            extremeAlt = 0.0
            totalGainMeters = 0.0
            totalLossMeters = 0.0
        }

        /**
         * Processes the next smoothed altitude sample and returns `(deltaGainMeters, deltaLossMeters)`
         * incremental elevation change confirmed on this step.
         */
        fun update(altitudeMeters: Double): Pair<Double, Double> {
            if (!altitudeMeters.isFinite()) return 0.0 to 0.0
            val safeH = thresholdMeters.coerceAtLeast(0.1)
            if (!initialized) {
                initialized = true
                trend = Trend.UNKNOWN
                minSinceStart = altitudeMeters
                maxSinceStart = altitudeMeters
                extremeAlt = altitudeMeters
                return 0.0 to 0.0
            }

            return when (trend) {
                Trend.UNKNOWN -> {
                    if (altitudeMeters < minSinceStart) minSinceStart = altitudeMeters
                    if (altitudeMeters > maxSinceStart) maxSinceStart = altitudeMeters
                    val climbFromMin = altitudeMeters - minSinceStart
                    val dropFromMax = maxSinceStart - altitudeMeters
                    when {
                        dropFromMax >= safeH && dropFromMax >= climbFromMin -> {
                            trend = Trend.DOWN
                            extremeAlt = altitudeMeters
                            totalLossMeters += dropFromMax
                            0.0 to dropFromMax
                        }
                        climbFromMin >= safeH -> {
                            trend = Trend.UP
                            extremeAlt = altitudeMeters
                            totalGainMeters += climbFromMin
                            climbFromMin to 0.0
                        }
                        else -> 0.0 to 0.0
                    }
                }

                Trend.DOWN -> {
                    if (altitudeMeters < extremeAlt) {
                        val dLoss = extremeAlt - altitudeMeters
                        extremeAlt = altitudeMeters
                        totalLossMeters += dLoss
                        0.0 to dLoss
                    } else if (altitudeMeters - extremeAlt >= safeH) {
                        val dGain = altitudeMeters - extremeAlt
                        trend = Trend.UP
                        extremeAlt = altitudeMeters
                        totalGainMeters += dGain
                        dGain to 0.0
                    } else {
                        0.0 to 0.0
                    }
                }

                Trend.UP -> {
                    if (altitudeMeters > extremeAlt) {
                        val dGain = altitudeMeters - extremeAlt
                        extremeAlt = altitudeMeters
                        totalGainMeters += dGain
                        dGain to 0.0
                    } else if (extremeAlt - altitudeMeters >= safeH) {
                        val dLoss = extremeAlt - altitudeMeters
                        trend = Trend.DOWN
                        extremeAlt = altitudeMeters
                        totalLossMeters += dLoss
                        0.0 to dLoss
                    } else {
                        0.0 to 0.0
                    }
                }
            }
        }
    }

    fun calculateSegment(
        id: String,
        sessionId: String,
        orderIndex: Int,
        runNumber: Int?,
        type: SegmentType,
        points: List<TrackPoint>,
        pausedIntervals: List<PauseInterval> = emptyList(),
        existingMetadata: SessionSegment? = null,
        mode: SkiMode = SkiMode.ALPINE
    ): SessionSegment {
        require(points.isNotEmpty()) { "Cannot compute metrics for an empty segment ($id)" }

        val startTimeMs = points.first().timestampEpochMs
        val endTimeMs = points.last().timestampEpochMs
        val totalSpanMs = (endTimeMs - startTimeMs).coerceAtLeast(0L)

        val effectivePauses = if (type == SegmentType.SKIING || type == SegmentType.SKINNING) {
            pausedIntervals
        } else {
            emptyList()
        }
        val pausedDurationMs = effectivePauses
            .sumOf { it.durationMs }
            .coerceIn(0L, totalSpanMs)

        val enuCoords = resolveSmoothedEnuCoordinates(points)

        var activeDistance3dMeters = 0.0
        var activeHorizDistanceMeters = 0.0
        var unrecordedDropoutDurationMs = 0L

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val stepDtMs = (curr.timestampEpochMs - prev.timestampEpochMs).coerceAtLeast(0L)
            val isPausedStep = effectivePauses.isNotEmpty() && effectivePauses.any {
                it.containsStep(prev.timestampEpochMs, curr.timestampEpochMs)
            }
            if (isPausedStep) continue

            val isLongKinematicGap = stepDtMs > config.maxKinematicStepGapMs
            if (isLongKinematicGap && (type == SegmentType.SKIING || type == SegmentType.SKINNING)) {
                unrecordedDropoutDurationMs += stepDtMs
                continue
            }

            val horiz = hypot(
                enuCoords[i].first - enuCoords[i - 1].first,
                enuCoords[i].second - enuCoords[i - 1].second
            )
            val step3d = if (isLongKinematicGap && type == SegmentType.LIFT) {
                // Straight 3D aerialway/funicular chord across tunnel or cabin GPS dropout
                GeoMath.distance3dMeters(horiz, prev.fusedAltitudeMeters, curr.fusedAltitudeMeters)
            } else {
                GeoMath.clampedDistance3dMeters(
                    horizontalDistanceMeters = horiz,
                    alt1Meters = prev.fusedAltitudeMeters,
                    alt2Meters = curr.fusedAltitudeMeters
                )
            }
            activeHorizDistanceMeters += horiz
            activeDistance3dMeters += step3d
        }

        val netActiveDurationMs = (totalSpanMs - pausedDurationMs - unrecordedDropoutDurationMs)
            .coerceAtLeast(0L)

        val (startAlt, endAlt) = computeBoundaryMedianAltitudes(points)
        val (gainMeters, lossMeters) = computeSegmentVerticalMetrics(
            type = type,
            mode = mode,
            points = points,
            boundaryStartAlt = startAlt,
            boundaryEndAlt = endAlt
        )

        val smoothedMaxSpeedMps = computeSmoothedMaxSpeedMps(
            points = points,
            enuCoords = enuCoords,
            pausedIntervals = effectivePauses
        )

        val avgSpeedMps = if (netActiveDurationMs > 0L) {
            (activeDistance3dMeters / (netActiveDurationMs / 1_000.0)).toFloat()
        } else {
            0f
        }

        val primaryVerticalMeters = when (type) {
            SegmentType.LIFT, SegmentType.SKINNING -> gainMeters
            SegmentType.SKIING -> lossMeters
            SegmentType.QUEUE, SegmentType.IDLE -> max(gainMeters, lossMeters)
        }
        val avgSlopeDeg = if (activeHorizDistanceMeters >= config.spatialSlopeWindowMeters * 0.4) {
            GeoMath.slopeDegrees(
                deltaAltMeters = primaryVerticalMeters,
                horizontalDistanceMeters = activeHorizDistanceMeters
            ).coerceIn(0f, config.maxRealisticSlopeDeg)
        } else {
            0f
        }
        val maxSlopeDeg = max(
            avgSlopeDeg,
            computeRollingMaxSlopeDeg(type, points, effectivePauses, enuCoords)
        ).coerceIn(0f, config.maxRealisticSlopeDeg)

        val pointPeakLateralG = points.mapNotNull { it.lateralG }.maxOrNull()
        val hasExistingTurns = (existingMetadata?.turnCount ?: 0) > 0
        val gpsTurnFallback = if (type == SegmentType.SKIING && !hasExistingTurns && points.size >= 4) {
            TurnAnalyzer.estimateTurnsFromGps(points).takeIf { it.turnCount > 0 }
        } else {
            null
        }
        val resolvedTurnCount = existingMetadata?.turnCount?.takeIf { it > 0 } ?: gpsTurnFallback?.turnCount
        val resolvedLeftTurns = existingMetadata?.leftTurnCount ?: gpsTurnFallback?.leftTurnCount
        val resolvedRightTurns = existingMetadata?.rightTurnCount ?: gpsTurnFallback?.rightTurnCount
        val resolvedAvgTurnDurationSec = existingMetadata?.avgTurnDurationSec ?: gpsTurnFallback?.avgTurnDurationSec
        val resolvedTurnSymmetryPct = existingMetadata?.turnSymmetryPct ?: gpsTurnFallback?.turnSymmetryPct
        val resolvedMaxLateralG = existingMetadata?.maxLateralG
            ?: pointPeakLateralG
            ?: gpsTurnFallback?.maxLateralG

        return SessionSegment(
            id = id,
            sessionId = sessionId,
            orderIndex = orderIndex,
            runNumber = runNumber,
            type = type,
            startTimeEpochMs = startTimeMs,
            endTimeEpochMs = endTimeMs,
            pausedDurationMs = pausedDurationMs,
            distanceMeters = activeDistance3dMeters,
            startAltitudeMeters = startAlt,
            endAltitudeMeters = endAlt,
            elevationGainMeters = gainMeters,
            elevationLossMeters = lossMeters,
            maxSpeedMps = smoothedMaxSpeedMps,
            avgSpeedMps = avgSpeedMps,
            maxSlopeDeg = maxSlopeDeg,
            avgSlopeDeg = avgSlopeDeg,
            osmFeatureId = existingMetadata?.osmFeatureId,
            featureName = existingMetadata?.featureName,
            pisteDifficulty = existingMetadata?.pisteDifficulty,
            turnCount = resolvedTurnCount,
            leftTurnCount = resolvedLeftTurns,
            rightTurnCount = resolvedRightTurns,
            maxLateralG = resolvedMaxLateralG,
            avgTurnDurationSec = resolvedAvgTurnDurationSec,
            turnSymmetryPct = resolvedTurnSymmetryPct
        )
    }

    fun aggregateSession(
        baseSession: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>,
        suggestedTrimEndTimeMs: Long? = baseSession.suggestedTrimEndTimeMs
    ): SkiSession {
        if (points.isEmpty()) {
            return baseSession.copy(
                skiDistanceMeters = 0.0,
                liftDistanceMeters = 0.0,
                totalDescentMeters = 0.0,
                totalAscentMeters = 0.0,
                skiDurationMs = 0L,
                liftDurationMs = 0L,
                queueDurationMs = 0L,
                idleDurationMs = 0L,
                maxSpeedMps = 0f,
                avgSkiSpeedMps = 0f,
                maxAltitudeMeters = 0.0,
                minAltitudeMeters = 0.0,
                maxSlopeDeg = 0f,
                avgSlopeDeg = 0f,
                maxLateralG = null,
                totalTurns = null,
                runCount = 0,
                easyDistanceMeters = 0.0,
                intermediateDistanceMeters = 0.0,
                advancedDistanceMeters = 0.0,
                freerideDistanceMeters = 0.0,
                suggestedTrimEndTimeMs = suggestedTrimEndTimeMs
            )
        }

        val skiSegments = segments.filter { it.type == SegmentType.SKIING }
        val liftSegments = segments.filter { it.type == SegmentType.LIFT }
        val skinningSegments = segments.filter { it.type == SegmentType.SKINNING }
        val queueSegments = segments.filter { it.type == SegmentType.QUEUE }
        val idleSegments = segments.filter { it.type == SegmentType.IDLE }

        val isContinuousEndurance = baseSession.mode.isContinuousEndurance
        val activeTravelSegments = if (isContinuousEndurance) {
            skiSegments + skinningSegments
        } else {
            skiSegments
        }

        val skiDistanceMeters = activeTravelSegments.sumOf { it.distanceMeters }
        val liftDistanceMeters = if (isContinuousEndurance) {
            liftSegments.sumOf { it.distanceMeters }
        } else {
            liftSegments.sumOf { it.distanceMeters } +
                skinningSegments.sumOf { it.distanceMeters }
        }

        val tracksHumanAscent = baseSession.mode.hasHumanPoweredAscent || skinningSegments.isNotEmpty()
        val totalDescentMeters = if (tracksHumanAscent) {
            skiSegments.sumOf { it.elevationLossMeters } +
                skinningSegments.sumOf { it.elevationLossMeters }
        } else {
            skiSegments.sumOf { it.elevationLossMeters }
        }
        val totalAscentMeters = if (tracksHumanAscent) {
            liftSegments.sumOf { it.elevationGainMeters } +
                skinningSegments.sumOf { it.elevationGainMeters } +
                skiSegments.sumOf { it.elevationGainMeters }
        } else {
            // In lift-served alpine modes (ALPINE, SNOWBOARD, TELEMARK), ascent comes exclusively
            // from LIFT segments (zero false ski climb).
            liftSegments.sumOf { it.elevationGainMeters }
        }

        val skiDurationMs = activeTravelSegments.sumOf { it.netDurationMs }
        val mergedMicroPausesMs = skiSegments.sumOf { it.pausedDurationMs } +
            skinningSegments.sumOf { it.pausedDurationMs }
        val liftDurationMs = if (isContinuousEndurance) {
            liftSegments.sumOf {
                (it.endTimeEpochMs - it.startTimeEpochMs).coerceAtLeast(0L)
            }
        } else {
            liftSegments.sumOf {
                (it.endTimeEpochMs - it.startTimeEpochMs).coerceAtLeast(0L)
            } + skinningSegments.sumOf { it.netDurationMs }
        }
        val queueDurationMs = queueSegments.sumOf {
            (it.endTimeEpochMs - it.startTimeEpochMs).coerceAtLeast(0L)
        }
        val idleDurationMs = idleSegments.sumOf {
            (it.endTimeEpochMs - it.startTimeEpochMs).coerceAtLeast(0L)
        } + mergedMicroPausesMs

        val maxSpeedMps = if (activeTravelSegments.isNotEmpty()) {
            activeTravelSegments.maxOf { it.maxSpeedMps }
        } else {
            0f
        }
        val avgSkiSpeedMps = if (skiDurationMs > 0L) {
            (skiDistanceMeters / (skiDurationMs / 1_000.0)).toFloat()
        } else {
            0f
        }

        val maxAltitudeMeters = points.maxOf { it.fusedAltitudeMeters }
        val minAltitudeMeters = points.minOf { it.fusedAltitudeMeters }

        val maxSlopeDeg = activeTravelSegments.maxOfOrNull { it.maxSlopeDeg } ?: 0f
        val avgSlopeDeg = if (skiDistanceMeters > 0.0) {
            val weightedSlopeSum = activeTravelSegments.sumOf {
                it.avgSlopeDeg.toDouble() * it.distanceMeters
            }
            (weightedSlopeSum / skiDistanceMeters).toFloat()
        } else {
            0f
        }

        var easyMeters = 0.0
        var intermediateMeters = 0.0
        var advancedMeters = 0.0
        var freerideMeters = 0.0
        for (run in skiSegments) {
            when (run.pisteDifficulty?.trim()?.lowercase(Locale.ROOT)) {
                "novice", "easy" -> easyMeters += run.distanceMeters
                "intermediate" -> intermediateMeters += run.distanceMeters
                "advanced", "expert" -> advancedMeters += run.distanceMeters
                "freeride" -> freerideMeters += run.distanceMeters
            }
        }

        val turnsList = skiSegments.mapNotNull { it.turnCount }
        val totalTurns = if (turnsList.isNotEmpty()) turnsList.sum() else null

        val maxLateralG = listOfNotNull(
            skiSegments.mapNotNull { it.maxLateralG }.maxOrNull(),
            points.mapNotNull { it.lateralG }.maxOrNull()
        ).maxOrNull()

        return baseSession.copy(
            skiDistanceMeters = skiDistanceMeters,
            liftDistanceMeters = liftDistanceMeters,
            totalDescentMeters = totalDescentMeters,
            totalAscentMeters = totalAscentMeters,
            skiDurationMs = skiDurationMs,
            liftDurationMs = liftDurationMs,
            queueDurationMs = queueDurationMs,
            idleDurationMs = idleDurationMs,
            maxSpeedMps = maxSpeedMps,
            avgSkiSpeedMps = avgSkiSpeedMps,
            maxAltitudeMeters = maxAltitudeMeters,
            minAltitudeMeters = minAltitudeMeters,
            maxSlopeDeg = maxSlopeDeg,
            avgSlopeDeg = avgSlopeDeg,
            maxLateralG = maxLateralG,
            totalTurns = totalTurns,
            runCount = RunGroupingEngine.groupIntoFullDescents(segments).size,
            easyDistanceMeters = easyMeters,
            intermediateDistanceMeters = intermediateMeters,
            advancedDistanceMeters = advancedMeters,
            freerideDistanceMeters = freerideMeters,
            suggestedTrimEndTimeMs = suggestedTrimEndTimeMs
        )
    }

    private fun computeSegmentVerticalMetrics(
        type: SegmentType,
        mode: SkiMode,
        points: List<TrackPoint>,
        boundaryStartAlt: Double,
        boundaryEndAlt: Double
    ): Pair<Double, Double> {
        if (points.size < 2) return 0.0 to 0.0
        val hasBaro = points.any { it.pressureHpa != null && it.pressureHpa > 10f }
        val hThreshold = if (hasBaro) config.baroHysteresisMeters else config.gpsOnlyHysteresisMeters

        return when (type) {
            SegmentType.SKIING -> {
                if (!mode.usesDirectionalHysteresis) {
                    // Mode A: Per-Run Net Drop (0 m false uphill noise, < 1% true drop accuracy)
                    // Used for lift-served downhill disciplines (ALPINE, SNOWBOARD, TELEMARK).
                    val netDrop = (boundaryStartAlt - boundaryEndAlt).coerceAtLeast(0.0)
                    0.0 to netDrop
                } else {
                    // Mode B: Peak-to-Trough Directional Hysteresis for undulating human-powered
                    // disciplines (SKITOUR, CROSS_COUNTRY, SNOWSHOE).
                    val (hGain, hLoss) = computeDirectionalHysteresis(
                        smoothedAltitudes = points.map { it.fusedAltitudeMeters },
                        thresholdMeters = hThreshold
                    )
                    val netDrop = (boundaryStartAlt - boundaryEndAlt).coerceAtLeast(0.0)
                    hGain to max(hLoss, netDrop)
                }
            }

            SegmentType.LIFT -> {
                val netGain = (boundaryEndAlt - boundaryStartAlt).coerceAtLeast(0.0)
                netGain to 0.0
            }

            SegmentType.SKINNING -> {
                val (hGain, hLoss) = computeDirectionalHysteresis(
                    smoothedAltitudes = points.map { it.fusedAltitudeMeters },
                    thresholdMeters = hThreshold
                )
                val netGain = (boundaryEndAlt - boundaryStartAlt).coerceAtLeast(0.0)
                max(hGain, netGain) to hLoss
            }

            SegmentType.QUEUE, SegmentType.IDLE -> {
                computeDirectionalHysteresis(
                    smoothedAltitudes = points.map { it.fusedAltitudeMeters },
                    thresholdMeters = hThreshold
                )
            }
        }
    }

    /**
     * Computes noise-immune boundary altitudes `(medianStartAlt, medianEndAlt)` over the first and
     * last `3–5 s` of [points] using a velocity-compensated Theil-Sen median projection so jitter
     * (+/- 0.6 m) cancels out without truncating descent traveled during the boundary window.
     */
    private fun computeBoundaryMedianAltitudes(points: List<TrackPoint>): Pair<Double, Double> {
        if (points.size == 1) {
            val alt = points.first().fusedAltitudeMeters
            return alt to alt
        }
        val tStart = points.first().timestampEpochMs
        val tEnd = points.last().timestampEpochMs
        if (tEnd - tStart < 2_000L || points.size < 4) {
            return points.first().fusedAltitudeMeters to points.last().fusedAltitudeMeters
        }

        val winMs = config.boundaryMedianWindowMs

        // Start boundary window [tStart .. tStart + winMs]
        val startWindow = points.filter { it.timestampEpochMs - tStart <= winMs }
            .let { if (it.size >= 3) it else points.take(min(3, points.size)) }
        val startSlopeProbe = points.take(min(8, points.size))
        val vzStart = estimateRobustVerticalSlopeMps(startSlopeProbe)
        val projectedStart = startWindow.map { pt ->
            val dtSec = (pt.timestampEpochMs - tStart) / 1_000.0
            pt.fusedAltitudeMeters - vzStart * dtSec
        }
        val medianStartAlt = medianOf(projectedStart)

        // End boundary window [tEnd - winMs .. tEnd]
        val endWindow = points.filter { tEnd - it.timestampEpochMs <= winMs }
            .let { if (it.size >= 3) it else points.takeLast(min(3, points.size)) }
        val endSlopeProbe = points.takeLast(min(8, points.size))
        val vzEnd = estimateRobustVerticalSlopeMps(endSlopeProbe)
        val projectedEnd = endWindow.map { pt ->
            val dtSec = (tEnd - pt.timestampEpochMs) / 1_000.0
            pt.fusedAltitudeMeters + vzEnd * dtSec
        }
        val medianEndAlt = medianOf(projectedEnd)

        return medianStartAlt to medianEndAlt
    }

    private fun estimateRobustVerticalSlopeMps(window: List<TrackPoint>): Double {
        if (window.size < 2) return 0.0
        val slopes = ArrayList<Double>()
        for (i in 0 until window.size) {
            for (j in (i + 1) until window.size) {
                val dtSec = (window[j].timestampEpochMs - window[i].timestampEpochMs) / 1_000.0
                if (dtSec >= 1.0) {
                    val rate = (window[j].fusedAltitudeMeters - window[i].fusedAltitudeMeters) / dtSec
                    slopes.add(rate.coerceIn(-20.0, 20.0))
                }
            }
        }
        if (slopes.isEmpty()) {
            val dt = ((window.last().timestampEpochMs - window.first().timestampEpochMs) / 1_000.0)
                .coerceAtLeast(1e-3)
            return ((window.last().fusedAltitudeMeters - window.first().fusedAltitudeMeters) / dt)
                .coerceIn(-20.0, 20.0)
        }
        return medianOf(slopes)
    }

    private fun computeSmoothedMaxSpeedMps(
        points: List<TrackPoint>,
        enuCoords: List<Pair<Double, Double>>,
        pausedIntervals: List<PauseInterval>
    ): Float {
        if (points.isEmpty()) return 0f
        if (points.size == 1) return points.first().speedMps.coerceAtLeast(0f)

        val n = points.size
        val rawSpeeds = DoubleArray(n)
        val isPausedPoint = BooleanArray(n)

        rawSpeeds[0] = points[0].speedMps.coerceAtLeast(0f).toDouble()
        for (i in 1 until n) {
            val pPrev = points[i - 1]
            val pCurr = points[i]
            val paused = pausedIntervals.any {
                it.containsStep(pPrev.timestampEpochMs, pCurr.timestampEpochMs)
            }
            isPausedPoint[i] = paused
            if (paused) {
                rawSpeeds[i] = 0.0
                continue
            }

            val stepDtMs = pCurr.timestampEpochMs - pPrev.timestampEpochMs
            val isDropoutGap = stepDtMs > config.maxKinematicStepGapMs
            val dtSec = stepDtMs / 1_000.0
            val horiz = hypot(
                enuCoords[i].first - enuCoords[i - 1].first,
                enuCoords[i].second - enuCoords[i - 1].second
            )
            val deltaAltAbs = abs(pCurr.fusedAltitudeMeters - pPrev.fusedAltitudeMeters)
            val isVerticalCliff = deltaAltAbs > horiz * GeoMath.MAX_TERRAIN_SLOPE_TAN + 3.0
            val dist3d = if (isVerticalCliff) {
                horiz
            } else {
                GeoMath.clampedDistance3dMeters(
                    horiz,
                    pPrev.fusedAltitudeMeters,
                    pCurr.fusedAltitudeMeters
                )
            }
            // Never compute instantaneous speed across a > 15 s signal dropout
            val stepKinematic3d = if (dtSec > 0.0 && !isDropoutGap) dist3d / dtSec else 0.0

            rawSpeeds[i] = when {
                pCurr.hasDopplerSpeed &&
                    pCurr.speedMps >= 0f &&
                    (pCurr.speedAccuracyMps == null || pCurr.speedAccuracyMps <= 2.5f) -> {
                    val hSpeed = pCurr.speedMps.toDouble()
                    val vz = pCurr.verticalSpeedMps.toDouble()
                    val safeVz = if (abs(vz) > hSpeed * GeoMath.MAX_TERRAIN_SLOPE_TAN + 2.0) 0.0 else vz
                    hypot(hSpeed, safeVz)
                }
                pCurr.speedMps > 0f -> pCurr.speedMps.toDouble()
                else -> stepKinematic3d
            }
        }

        // 1. Kinematic tangential acceleration gating [-15.0, g_0*sin(alpha) + 4.5] m/s^2
        val gated = rawSpeeds.copyOf()
        for (k in 1 until (n - 1)) {
            if (isPausedPoint[k] || isPausedPoint[k + 1]) continue
            val dtPrev = (points[k].timestampEpochMs - points[k - 1].timestampEpochMs) / 1_000.0
            val dtNext = (points[k + 1].timestampEpochMs - points[k].timestampEpochMs) / 1_000.0
            if (dtPrev <= 0.0 || dtNext <= 0.0 || dtPrev > 5.0 || dtNext > 5.0) continue

            val slopeRad = Math.toRadians(max(points[k].slopeDeg, points[k - 1].slopeDeg).toDouble())
            val aMax = GeoMath.STANDARD_GRAVITY_MPS2 * sin(slopeRad) + config.maxExtraForwardPushAccelMps2
            val aMin = config.minTangentialAccelMps2

            val aIn = (gated[k] - gated[k - 1]) / dtPrev
            val aOut = (gated[k + 1] - gated[k]) / dtNext
            val spanDt = dtPrev + dtNext
            val aBridge = (gated[k + 1] - gated[k - 1]) / spanDt
            if ((aIn > aMax || aIn < aMin) && (aOut < aMin || aOut > aMax) && aBridge in aMin..aMax) {
                gated[k] = gated[k - 1] + (dtPrev / spanDt) * (gated[k + 1] - gated[k - 1])
            }
        }

        // 2. 3-point median filter against residual single-sample spikes
        val medianFiltered = gated.copyOf()
        for (k in 1 until (n - 1)) {
            if (isPausedPoint[k - 1] || isPausedPoint[k] || isPausedPoint[k + 1]) continue
            val dt1 = points[k].timestampEpochMs - points[k - 1].timestampEpochMs
            val dt2 = points[k + 1].timestampEpochMs - points[k].timestampEpochMs
            if (dt1 in 1L..4_000L && dt2 in 1L..4_000L) {
                medianFiltered[k] = median3(gated[k - 1], gated[k], gated[k + 1])
            }
        }

        // 3. 5-point quadratic Savitzky-Golay filter (-3, 12, 17, 12, -3) / 35 on regular windows
        var maxSgSpeed = 0.0
        var hasRegularSgWindow = false
        if (n >= 5) {
            for (k in 2..(n - 3)) {
                if (isPausedPoint[k - 2] || isPausedPoint[k - 1] || isPausedPoint[k] ||
                    isPausedPoint[k + 1] || isPausedPoint[k + 2]
                ) {
                    continue
                }
                val meanDtMs = (points[k + 2].timestampEpochMs - points[k - 2].timestampEpochMs) / 4.0
                if (meanDtMs !in 200.0..2_500.0) continue
                var regular = true
                for (m in (k - 1)..(k + 2)) {
                    val stepMs = (points[m].timestampEpochMs - points[m - 1].timestampEpochMs).toDouble()
                    if (stepMs < 0.60 * meanDtMs || stepMs > 1.50 * meanDtMs) {
                        regular = false
                        break
                    }
                }
                if (regular) {
                    hasRegularSgWindow = true
                    var windowMax = medianFiltered[k - 2]
                    var windowMin = medianFiltered[k - 2]
                    for (m in (k - 1)..(k + 2)) {
                        if (medianFiltered[m] > windowMax) windowMax = medianFiltered[m]
                        if (medianFiltered[m] < windowMin) windowMin = medianFiltered[m]
                    }
                    val sg = (
                        -3.0 * medianFiltered[k - 2] +
                            12.0 * medianFiltered[k - 1] +
                            17.0 * medianFiltered[k] +
                            12.0 * medianFiltered[k + 1] -
                            3.0 * medianFiltered[k + 2]
                        ) / 35.0
                    // Bound against Gibb's negative-lobe overshoot on sharp step edges while
                    // preserving 100% of true quadratic / parabolic speed peaks.
                    val boundedSg = sg.coerceIn(windowMin, windowMax)
                    if (boundedSg > maxSgSpeed) {
                        maxSgSpeed = boundedSg
                    }
                }
            }
        }

        if (hasRegularSgWindow) {
            return maxSgSpeed.coerceAtLeast(0.0).toFloat()
        }

        // Fallback: 3-second time-weighted rolling average on sparse or irregular cadences
        val windowMs = config.maxSpeedSmoothingWindowMs
        val totalSpanMs = points.last().timestampEpochMs - points.first().timestampEpochMs
        val minRequiredWindowSpanMs = if (totalSpanMs >= windowMs) {
            (windowMs * 2L) / 3L
        } else {
            0L
        }

        var maxRolling = 0.0
        var left = 0
        for (right in 1 until n) {
            val rightTime = points[right].timestampEpochMs
            while (left + 1 < right &&
                rightTime - points[left + 1].timestampEpochMs >= windowMs
            ) {
                left++
            }
            var weightedSum = 0.0
            var activeDurationMs = 0L
            for (k in (left + 1)..right) {
                if (isPausedPoint[k]) continue
                val dtMs = (points[k].timestampEpochMs - points[k - 1].timestampEpochMs).coerceAtLeast(0L)
                if (dtMs == 0L || dtMs > config.maxKinematicStepGapMs) continue
                weightedSum += medianFiltered[k] * dtMs
                activeDurationMs += dtMs
            }
            if (activeDurationMs >= minRequiredWindowSpanMs && activeDurationMs > 0L) {
                val avgWindow = weightedSum / activeDurationMs.toDouble()
                if (avgWindow > maxRolling) {
                    maxRolling = avgWindow
                }
            }
        }

        return maxRolling.coerceAtLeast(0.0).toFloat()
    }

    /**
     * Computes maximum terrain slope over a fixed `25.0 m` spatial arc window (`L_win = 25 m`)
     * using the direct horizontal chord `arctan(|dU| / hypot(dE, dN))` over smoothed ENU coordinates,
     * recovering the true fall-line piste slope even across wide carving turns.
     */
    fun computeRollingMaxSlopeDeg(
        type: SegmentType,
        points: List<TrackPoint>,
        pausedIntervals: List<PauseInterval> = emptyList(),
        precomputedEnu: List<Pair<Double, Double>>? = null
    ): Float {
        if (points.size < 2) return 0f

        val enu = precomputedEnu ?: resolveSmoothedEnuCoordinates(points)
        val n = points.size
        val winLen = config.spatialSlopeWindowMeters
        val minChord = winLen * config.minChordFractionForSpatialSlope

        val cumArc = DoubleArray(n)
        var blockStart = 0
        var anchorIdx = 0
        var maxSlope = 0f

        for (j in 1 until n) {
            val pPrev = points[j - 1]
            val pCurr = points[j]
            val stepDtMs = pCurr.timestampEpochMs - pPrev.timestampEpochMs
            val isPaused = pausedIntervals.isNotEmpty() && pausedIntervals.any {
                it.containsStep(pPrev.timestampEpochMs, pCurr.timestampEpochMs)
            }
            val stepHoriz = hypot(
                enu[j].first - enu[j - 1].first,
                enu[j].second - enu[j - 1].second
            )
            val rawStepHoriz = GeoMath.haversineDistanceMeters(
                pPrev.latitude,
                pPrev.longitude,
                pCurr.latitude,
                pCurr.longitude
            )
            val stepAbsDeltaAlt = abs(pCurr.fusedAltitudeMeters - pPrev.fusedAltitudeMeters)
            val stepVertSpeedMps = if (stepDtMs > 0L) {
                stepAbsDeltaAlt / (stepDtMs / 1_000.0)
            } else {
                Double.POSITIVE_INFINITY
            }
            val effectiveStepHoriz = max(stepHoriz, rawStepHoriz)
            val hasVerticalGlitch = stepDtMs <= 0L ||
                stepDtMs > config.maxSlopeStepGapMs ||
                stepVertSpeedMps > config.maxRealisticVerticalSpeedMps ||
                stepAbsDeltaAlt > max(effectiveStepHoriz * config.maxStepVerticalToHorizontalRatio, 4.0)

            if (isPaused || hasVerticalGlitch) {
                blockStart = j
                anchorIdx = j
                cumArc[j] = 0.0
                continue
            }

            cumArc[j] = cumArc[j - 1] + stepHoriz
            val targetArc = cumArc[j] - winLen
            if (targetArc < cumArc[blockStart]) continue

            // Strict O(N) monotone sliding two-pointer interpolation of exact 25.0 m spatial anchor
            while (anchorIdx + 1 < j && cumArc[anchorIdx + 1] <= targetArc) {
                anchorIdx += 1
            }
            val i = min(anchorIdx + 1, j)
            val span = cumArc[i] - cumArc[anchorIdx]
            val f = if (span > 1e-6) ((targetArc - cumArc[anchorIdx]) / span).coerceIn(0.0, 1.0) else 0.0
            val anchorE = enu[anchorIdx].first + f * (enu[i].first - enu[anchorIdx].first)
            val anchorN = enu[anchorIdx].second + f * (enu[i].second - enu[anchorIdx].second)
            val anchorU = points[anchorIdx].fusedAltitudeMeters +
                f * (points[i].fusedAltitudeMeters - points[anchorIdx].fusedAltitudeMeters)

            val deltaAlt = pCurr.fusedAltitudeMeters - anchorU
            val matchesDirection = when (type) {
                SegmentType.SKIING -> deltaAlt < 0.0
                SegmentType.LIFT, SegmentType.SKINNING -> deltaAlt > 0.0
                SegmentType.QUEUE, SegmentType.IDLE -> true
            }
            if (!matchesDirection) continue

            val chordHoriz = hypot(enu[j].first - anchorE, enu[j].second - anchorN)
            if (chordHoriz >= minChord) {
                val slope = GeoMath.slopeDegrees(deltaAlt, chordHoriz)
                    .coerceIn(0f, config.maxRealisticSlopeDeg)
                if (slope > maxSlope) {
                    maxSlope = slope
                }
            }
        }

        return maxSlope
    }

    private fun resolveSmoothedEnuCoordinates(points: List<TrackPoint>): List<Pair<Double, Double>> {
        if (points.isEmpty()) return emptyList()
        if (points.all { it.smoothedEastMeters != null && it.smoothedNorthMeters != null }) {
            return points.map { it.smoothedEastMeters!! to it.smoothedNorthMeters!! }
        }
        val first = points.first()
        val origin = GeoMath.EnuOrigin(
            lat0Deg = first.latitude,
            lon0Deg = first.longitude,
            alt0Meters = first.fusedAltitudeMeters
        )
        val batch = points.map { pt ->
            val proj = origin.project(pt.latitude, pt.longitude)
            GeoMath.EnuKalmanFilter2D.EnuBatchSample(
                timestampEpochMs = pt.timestampEpochMs,
                eastMeters = proj.eastMeters,
                northMeters = proj.northMeters,
                horizontalAccuracyMeters = pt.horizontalAccuracyMeters
            )
        }
        return GeoMath.EnuKalmanFilter2D().smoothBatch(batch)
            .map { it.eastMeters to it.northMeters }
    }

    companion object {
        const val HYSTERESIS_BARO_METERS = 4.0
        const val HYSTERESIS_GPS_ONLY_METERS = 8.0

        /**
         * Mode B Peak-to-Trough directional hysteresis elevation accumulator over [smoothedAltitudes].
         * Returns `(totalGainMeters, totalLossMeters)`.
         */
        fun computeDirectionalHysteresis(
            smoothedAltitudes: List<Double>,
            thresholdMeters: Double
        ): Pair<Double, Double> {
            val tracker = DirectionalHysteresisTracker(thresholdMeters)
            for (alt in smoothedAltitudes) {
                tracker.update(alt)
            }
            return tracker.totalGainMeters to tracker.totalLossMeters
        }

        private fun median3(a: Double, b: Double, c: Double): Double =
            max(min(a, b), min(max(a, b), c))

        private fun medianOf(values: List<Double>): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) {
                sorted[mid]
            } else {
                0.5 * (sorted[mid - 1] + sorted[mid])
            }
        }
    }
}
