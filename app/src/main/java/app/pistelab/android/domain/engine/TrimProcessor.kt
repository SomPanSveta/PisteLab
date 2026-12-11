package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint

/**
 * Non-destructive session trim and full metric recalculation processor implementing
 * `docs/SEGMENTATION_ENGINE.md` Section 4.
 *
 * Original [TrackPoint] records are never deleted or mutated; instead, `trimStartTimeMs` and
 * `trimEndTimeMs` define an inclusive time window over which [SegmentationEngine] and
 * [MetricsCalculator] recompute all segments and session statistics.
 */
class TrimProcessor(
    private val segmentationEngine: SegmentationEngine = SegmentationEngine(),
    private val metricsCalculator: MetricsCalculator = MetricsCalculator(),
    private val elevationFilterFactory: () -> ElevationFilter = { ElevationFilter() }
) {

    data class SessionProcessingResult(
        val session: SkiSession,
        val segments: List<SessionSegment>,
        val classifiedPoints: List<TrackPoint>,
        val suggestedTrimEndTimeMs: Long?
    )

    /**
     * Evaluates an untrimmed (or previously trimmed) session over [originalPoints] using its existing
     * `trimStartTimeMs` and `trimEndTimeMs` bounds.
     */
    fun processSession(
        session: SkiSession,
        originalPoints: List<TrackPoint>,
        recomputeElevationFusion: Boolean = false,
        existingSegments: List<SessionSegment> = emptyList()
    ): SessionProcessingResult = applyTrim(
        session = session,
        originalPoints = originalPoints,
        trimStartTimeMs = session.trimStartTimeMs,
        trimEndTimeMs = session.trimEndTimeMs,
        recomputeElevationFusion = recomputeElevationFusion,
        existingSegments = existingSegments
    )

    /**
     * Applies non-destructive `[trimStartTimeMs .. trimEndTimeMs]` bounds over [originalPoints]
     * and recalculates all segments and [SkiSession] metrics.
     */
    fun applyTrim(
        session: SkiSession,
        originalPoints: List<TrackPoint>,
        trimStartTimeMs: Long?,
        trimEndTimeMs: Long?,
        recomputeElevationFusion: Boolean = false,
        existingSegments: List<SessionSegment> = emptyList()
    ): SessionProcessingResult {
        if (originalPoints.isEmpty()) {
            val emptyUpdated = metricsCalculator.aggregateSession(
                baseSession = session.copy(
                    trimStartTimeMs = trimStartTimeMs,
                    trimEndTimeMs = trimEndTimeMs
                ),
                points = emptyList(),
                segments = emptyList(),
                suggestedTrimEndTimeMs = null
            )
            return SessionProcessingResult(
                session = emptyUpdated,
                segments = emptyList(),
                classifiedPoints = emptyList(),
                suggestedTrimEndTimeMs = null
            )
        }

        val preparedPoints = if (recomputeElevationFusion) {
            elevationFilterFactory().filterAll(originalPoints)
        } else {
            originalPoints.sortedBy { it.timestampEpochMs }
        }

        if (preparedPoints.isEmpty()) {
            val emptyUpdated = metricsCalculator.aggregateSession(
                baseSession = session.copy(
                    trimStartTimeMs = trimStartTimeMs,
                    trimEndTimeMs = trimEndTimeMs
                ),
                points = emptyList(),
                segments = emptyList(),
                suggestedTrimEndTimeMs = null
            )
            return SessionProcessingResult(
                session = emptyUpdated,
                segments = emptyList(),
                classifiedPoints = emptyList(),
                suggestedTrimEndTimeMs = null
            )
        }

        if (trimStartTimeMs != null && trimEndTimeMs != null) {
            require(trimStartTimeMs <= trimEndTimeMs) {
                "trimStartTimeMs ($trimStartTimeMs) must not exceed trimEndTimeMs ($trimEndTimeMs)"
            }
        }

        val minTimestamp = preparedPoints.first().timestampEpochMs
        val maxTimestamp = preparedPoints.last().timestampEpochMs
        val effectiveStart = (trimStartTimeMs ?: minTimestamp).coerceAtLeast(minTimestamp)
        val effectiveEnd = (trimEndTimeMs ?: maxTimestamp).coerceAtMost(maxTimestamp)

        val slicedPoints = if (effectiveStart <= effectiveEnd) {
            preparedPoints.filter {
                it.timestampEpochMs in effectiveStart..effectiveEnd
            }
        } else {
            emptyList()
        }

        val analysis = segmentationEngine.analyze(
            points = slicedPoints,
            sessionId = session.id,
            mode = session.mode
        )

        val enrichedSegments = if (existingSegments.isEmpty()) {
            analysis.segments
        } else {
            carryOverMatchingSegmentMetadata(
                newSegments = analysis.segments,
                existingSegments = existingSegments
            )
        }

        val updatedSession = metricsCalculator.aggregateSession(
            baseSession = session.copy(
                trimStartTimeMs = trimStartTimeMs,
                trimEndTimeMs = trimEndTimeMs
            ),
            points = analysis.classifiedPoints,
            segments = enrichedSegments,
            suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs
        )

        return SessionProcessingResult(
            session = updatedSession,
            segments = enrichedSegments,
            classifiedPoints = analysis.classifiedPoints,
            suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs
        )
    }

    private fun carryOverMatchingSegmentMetadata(
        newSegments: List<SessionSegment>,
        existingSegments: List<SessionSegment>
    ): List<SessionSegment> {
        return newSegments.map { newSeg ->
            val newSpan = (newSeg.endTimeEpochMs - newSeg.startTimeEpochMs).coerceAtLeast(1L)
            val bestPrior = existingSegments
                .filter { it.type == newSeg.type }
                .maxByOrNull { prior ->
                    val overlapStart = maxOf(newSeg.startTimeEpochMs, prior.startTimeEpochMs)
                    val overlapEnd = minOf(newSeg.endTimeEpochMs, prior.endTimeEpochMs)
                    (overlapEnd - overlapStart).coerceAtLeast(0L)
                }

            if (bestPrior == null) {
                newSeg
            } else {
                val overlapStart = maxOf(newSeg.startTimeEpochMs, bestPrior.startTimeEpochMs)
                val overlapEnd = minOf(newSeg.endTimeEpochMs, bestPrior.endTimeEpochMs)
                val overlapMs = (overlapEnd - overlapStart).coerceAtLeast(0L)
                val priorSpan = (bestPrior.endTimeEpochMs - bestPrior.startTimeEpochMs).coerceAtLeast(1L)
                val isSamePhysicalInterval = overlapMs.toDouble() / newSpan.toDouble() >= 0.85 &&
                    overlapMs.toDouble() / priorSpan.toDouble() >= 0.85

                if (isSamePhysicalInterval) {
                    newSeg.copy(
                        osmFeatureId = newSeg.osmFeatureId ?: bestPrior.osmFeatureId,
                        featureName = newSeg.featureName ?: bestPrior.featureName,
                        pisteDifficulty = newSeg.pisteDifficulty ?: bestPrior.pisteDifficulty,
                        turnCount = newSeg.turnCount ?: bestPrior.turnCount,
                        leftTurnCount = newSeg.leftTurnCount ?: bestPrior.leftTurnCount,
                        rightTurnCount = newSeg.rightTurnCount ?: bestPrior.rightTurnCount,
                        maxLateralG = newSeg.maxLateralG ?: bestPrior.maxLateralG,
                        avgTurnDurationSec = newSeg.avgTurnDurationSec ?: bestPrior.avgTurnDurationSec,
                        turnSymmetryPct = newSeg.turnSymmetryPct ?: bestPrior.turnSymmetryPct
                    )
                } else {
                    newSeg.copy(
                        osmFeatureId = newSeg.osmFeatureId ?: bestPrior.takeIf { overlapMs > newSpan / 2 }?.osmFeatureId,
                        featureName = newSeg.featureName ?: bestPrior.takeIf { overlapMs > newSpan / 2 }?.featureName,
                        pisteDifficulty = newSeg.pisteDifficulty ?: bestPrior.takeIf { overlapMs > newSpan / 2 }?.pisteDifficulty
                    )
                }
            }
        }
    }
}
