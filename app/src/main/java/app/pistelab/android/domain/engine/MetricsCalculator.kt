package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure-Kotlin SI metrics calculator for individual [SessionSegment] intervals and full [SkiSession]
 * summaries per `docs/SEGMENTATION_ENGINE.md` Section 4 and `docs/PRD.md` Section 3.
 *
 * All inputs and outputs are strictly in SI units (`meters`, `m/s`, `degrees`, `milliseconds`).
 */
class MetricsCalculator(
    private val config: Config = Config()
) {

    data class Config(
        val maxSpeedSmoothingWindowMs: Long = 3_000L,
        val maxSlopeRollingWindowMs: Long = 8_000L,
        val minHorizDistanceForMaxSlopeMeters: Double = 25.0,
        val maxSlopeStepGapMs: Long = 5_000L,
        val maxRealisticVerticalSpeedMps: Double = 10.0,
        val maxStepVerticalToHorizontalRatio: Double = 1.25,
        val maxRealisticSlopeDeg: Float = 55.0f,
        val elevationDeadbandMeters: Double = 0.5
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

    fun calculateSegment(
        id: String,
        sessionId: String,
        orderIndex: Int,
        runNumber: Int?,
        type: SegmentType,
        points: List<TrackPoint>,
        pausedIntervals: List<PauseInterval> = emptyList(),
        existingMetadata: SessionSegment? = null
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
        val netActiveDurationMs = (totalSpanMs - pausedDurationMs).coerceAtLeast(0L)

        var activeDistance3dMeters = 0.0
        var activeHorizDistanceMeters = 0.0

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            val isPausedStep = effectivePauses.any {
                it.containsStep(prev.timestampEpochMs, curr.timestampEpochMs)
            }
            if (isPausedStep) continue

            val horiz = GeoMath.haversineDistanceMeters(
                lat1 = prev.latitude,
                lon1 = prev.longitude,
                lat2 = curr.latitude,
                lon2 = curr.longitude
            )
            val step3d = GeoMath.clampedDistance3dMeters(
                horizontalDistanceMeters = horiz,
                alt1Meters = prev.fusedAltitudeMeters,
                alt2Meters = curr.fusedAltitudeMeters
            )
            activeHorizDistanceMeters += horiz
            activeDistance3dMeters += step3d
        }

        val (gainMeters, lossMeters) = computeElevationGainAndLoss(points)
        val startAlt = points.first().fusedAltitudeMeters
        val endAlt = points.last().fusedAltitudeMeters

        val smoothedMaxSpeedMps = computeSmoothedMaxSpeedMps(
            points = points,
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
        val avgSlopeDeg = if (activeHorizDistanceMeters >= config.minHorizDistanceForMaxSlopeMeters) {
            GeoMath.slopeDegrees(
                deltaAltMeters = primaryVerticalMeters,
                horizontalDistanceMeters = activeHorizDistanceMeters
            ).coerceIn(0f, config.maxRealisticSlopeDeg)
        } else {
            0f
        }
        val maxSlopeDeg = max(
            avgSlopeDeg,
            computeRollingMaxSlopeDeg(type, points, effectivePauses)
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

        val skiDistanceMeters = skiSegments.sumOf { it.distanceMeters }
        val liftDistanceMeters = liftSegments.sumOf { it.distanceMeters } +
            skinningSegments.sumOf { it.distanceMeters }

        val totalDescentMeters = skiSegments.sumOf { it.elevationLossMeters }
        val totalAscentMeters = liftSegments.sumOf { it.elevationGainMeters } +
            skinningSegments.sumOf { it.elevationGainMeters } +
            skiSegments.sumOf { it.elevationGainMeters }

        val skiDurationMs = skiSegments.sumOf { it.netDurationMs }
        val mergedMicroPausesMs = skiSegments.sumOf { it.pausedDurationMs } +
            skinningSegments.sumOf { it.pausedDurationMs }
        val liftDurationMs = liftSegments.sumOf {
            (it.endTimeEpochMs - it.startTimeEpochMs).coerceAtLeast(0L)
        } + skinningSegments.sumOf { it.netDurationMs }
        val queueDurationMs = queueSegments.sumOf {
            (it.endTimeEpochMs - it.startTimeEpochMs).coerceAtLeast(0L)
        }
        val idleDurationMs = idleSegments.sumOf {
            (it.endTimeEpochMs - it.startTimeEpochMs).coerceAtLeast(0L)
        } + mergedMicroPausesMs

        val maxSpeedMps = if (skiSegments.isNotEmpty()) {
            skiSegments.maxOf { it.maxSpeedMps }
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

        val maxSlopeDeg = skiSegments.maxOfOrNull { it.maxSlopeDeg } ?: 0f
        val avgSlopeDeg = if (skiDistanceMeters > 0.0) {
            val weightedSlopeSum = skiSegments.sumOf {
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

    private fun computeElevationGainAndLoss(points: List<TrackPoint>): Pair<Double, Double> {
        if (points.size < 2) return 0.0 to 0.0

        var anchorAlt = points.first().fusedAltitudeMeters
        var gain = 0.0
        var loss = 0.0

        for (i in 1 until points.size) {
            val alt = points[i].fusedAltitudeMeters
            val diff = alt - anchorAlt
            if (diff >= config.elevationDeadbandMeters) {
                gain += diff
                anchorAlt = alt
            } else if (diff <= -config.elevationDeadbandMeters) {
                loss += -diff
                anchorAlt = alt
            }
        }

        val startAlt = points.first().fusedAltitudeMeters
        val endAlt = points.last().fusedAltitudeMeters
        val netGain = (endAlt - startAlt).coerceAtLeast(0.0)
        val netLoss = (startAlt - endAlt).coerceAtLeast(0.0)

        return max(gain, netGain) to max(loss, netLoss)
    }

    private fun computeSmoothedMaxSpeedMps(
        points: List<TrackPoint>,
        pausedIntervals: List<PauseInterval>
    ): Float {
        if (points.isEmpty()) return 0f
        if (points.size == 1) return points.first().speedMps.coerceAtLeast(0f)

        val windowMs = config.maxSpeedSmoothingWindowMs
        val totalSpanMs = points.last().timestampEpochMs - points.first().timestampEpochMs
        val minRequiredWindowSpanMs = if (totalSpanMs >= windowMs) {
            (windowMs * 2L) / 3L
        } else {
            0L
        }

        var maxSmoothed = 0.0
        var left = 0

        for (right in 1 until points.size) {
            val rightTime = points[right].timestampEpochMs
            while (left + 1 < right &&
                rightTime - points[left + 1].timestampEpochMs >= windowMs
            ) {
                left++
            }

            var weightedSpeedSum = 0.0
            var activeDurationMs = 0L
            for (k in (left + 1)..right) {
                val pPrev = points[k - 1]
                val pCurr = points[k]
                if (pausedIntervals.any {
                        it.containsStep(pPrev.timestampEpochMs, pCurr.timestampEpochMs)
                    }
                ) {
                    continue
                }
                val dtMs = (pCurr.timestampEpochMs - pPrev.timestampEpochMs).coerceAtLeast(0L)
                if (dtMs == 0L) continue

                val horiz = GeoMath.haversineDistanceMeters(
                    pPrev.latitude,
                    pPrev.longitude,
                    pCurr.latitude,
                    pCurr.longitude
                )
                val dist3d = GeoMath.clampedDistance3dMeters(
                    horiz,
                    pPrev.fusedAltitudeMeters,
                    pCurr.fusedAltitudeMeters
                )
                val stepKinematicSpeed = dist3d / (dtMs / 1_000.0)
                val sampleSpeed = if (pCurr.speedMps > 0f) {
                    pCurr.speedMps.toDouble()
                } else {
                    stepKinematicSpeed
                }
                weightedSpeedSum += sampleSpeed * dtMs
                activeDurationMs += dtMs
            }

            if (activeDurationMs >= minRequiredWindowSpanMs && activeDurationMs > 0L) {
                val avgWindowSpeed = weightedSpeedSum / activeDurationMs.toDouble()
                if (avgWindowSpeed > maxSmoothed) {
                    maxSmoothed = avgWindowSpeed
                }
            }
        }

        return maxSmoothed.toFloat()
    }

    fun computeRollingMaxSlopeDeg(
        type: SegmentType,
        points: List<TrackPoint>,
        pausedIntervals: List<PauseInterval> = emptyList()
    ): Float {
        if (points.size < 2) return 0f

        var maxSlope = 0f
        var left = 0

        for (right in 1 until points.size) {
            val rightTime = points[right].timestampEpochMs
            while (left + 1 < right &&
                rightTime - points[left + 1].timestampEpochMs >= config.maxSlopeRollingWindowMs
            ) {
                left++
            }

            if (rightTime - points[left].timestampEpochMs < config.maxSlopeRollingWindowMs / 2L) {
                continue
            }

            val containsPause = pausedIntervals.any { pause ->
                pause.startEpochMs <= rightTime && pause.endEpochMs >= points[left].timestampEpochMs
            }
            if (containsPause) continue

            var windowHoriz = 0.0
            var hasGlitch = false
            for (k in (left + 1)..right) {
                val pPrev = points[k - 1]
                val pCurr = points[k]
                val stepDtMs = pCurr.timestampEpochMs - pPrev.timestampEpochMs
                if (stepDtMs <= 0L || stepDtMs > config.maxSlopeStepGapMs) {
                    hasGlitch = true
                    break
                }
                val stepHoriz = GeoMath.haversineDistanceMeters(
                    pPrev.latitude,
                    pPrev.longitude,
                    pCurr.latitude,
                    pCurr.longitude
                )
                val stepAbsDeltaAlt = abs(pCurr.fusedAltitudeMeters - pPrev.fusedAltitudeMeters)
                val stepVertSpeedMps = stepAbsDeltaAlt / (stepDtMs / 1_000.0)
                if (stepVertSpeedMps > config.maxRealisticVerticalSpeedMps ||
                    stepAbsDeltaAlt > max(stepHoriz * config.maxStepVerticalToHorizontalRatio, 4.0)
                ) {
                    hasGlitch = true
                    break
                }
                windowHoriz += stepHoriz
            }
            if (hasGlitch) continue

            val netChordHoriz = GeoMath.haversineDistanceMeters(
                points[left].latitude,
                points[left].longitude,
                points[right].latitude,
                points[right].longitude
            )

            val deltaAlt = points[right].fusedAltitudeMeters - points[left].fusedAltitudeMeters
            val matchesDirection = when (type) {
                SegmentType.SKIING -> deltaAlt < 0.0
                SegmentType.LIFT, SegmentType.SKINNING -> deltaAlt > 0.0
                SegmentType.QUEUE, SegmentType.IDLE -> true
            }
            if (!matchesDirection) continue

            if (windowHoriz >= config.minHorizDistanceForMaxSlopeMeters &&
                netChordHoriz >= config.minHorizDistanceForMaxSlopeMeters * 0.7
            ) {
                val slope = GeoMath.slopeDegrees(deltaAlt, windowHoriz)
                    .coerceIn(0f, config.maxRealisticSlopeDeg)
                if (slope > maxSlope) {
                    maxSlope = slope
                }
            }
        }

        return maxSlope
    }
}
