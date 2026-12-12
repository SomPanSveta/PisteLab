package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint

/**
 * Non-destructive session trim and full Physics Engine v2 metric recalculation processor.
 *
 * Original [TrackPoint] coordinates, raw `gpsAltitudeMeters`, and `pressureHpa` are never deleted;
 * when `recomputeElevationFusion = true`, [ElevationFilter.smoothTrack] executes bidirectional
 * 2D ENU + 3-state Altimeter Rauch-Tung-Striebel (RTS) smoothing (with optional ground-contact-only
 * AWS Terrarium [DemElevationLookup] anchoring and repeated lift-station pressure drift calibration)
 * before running [SegmentationEngine] and [MetricsCalculator].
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
        val suggestedTrimEndTimeMs: Long?,
        val smoothedAllPoints: List<TrackPoint> = classifiedPoints,
        val demAnchoredPointCount: Int = 0,
        val calibratedBaroDriftMetersPerHour: Double? = null
    )

    /**
     * Evaluates an untrimmed (or previously trimmed) session over [originalPoints] using its existing
     * `trimStartTimeMs` and `trimEndTimeMs` bounds.
     */
    fun processSession(
        session: SkiSession,
        originalPoints: List<TrackPoint>,
        recomputeElevationFusion: Boolean = false,
        existingSegments: List<SessionSegment> = emptyList(),
        demLookup: DemElevationLookup? = null
    ): SessionProcessingResult = applyTrim(
        session = session,
        originalPoints = originalPoints,
        trimStartTimeMs = session.trimStartTimeMs,
        trimEndTimeMs = session.trimEndTimeMs,
        recomputeElevationFusion = recomputeElevationFusion,
        existingSegments = existingSegments,
        demLookup = demLookup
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
        existingSegments: List<SessionSegment> = emptyList(),
        demLookup: DemElevationLookup? = null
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
                suggestedTrimEndTimeMs = null,
                smoothedAllPoints = emptyList()
            )
        }

        if (trimStartTimeMs != null && trimEndTimeMs != null) {
            require(trimStartTimeMs <= trimEndTimeMs) {
                "trimStartTimeMs ($trimStartTimeMs) must not exceed trimEndTimeMs ($trimEndTimeMs)"
            }
        }

        val sortedOriginal = if (isSortedByTime(originalPoints)) {
            originalPoints
        } else {
            originalPoints.sortedBy { it.timestampEpochMs }
        }

        val weather = ElevationFilter.AltimeterWeatherContext.fromSession(session)
        var demAnchoredCount = 0
        var calibratedDriftMph: Double? = null

        var preparedPoints = if (recomputeElevationFusion) {
            val filter = elevationFilterFactory()
            val smoothed = filter.smoothTrack(sortedOriginal, weather = weather)
            calibratedDriftMph = filter.lastCalibratedDriftMetersPerHour
            smoothed
        } else {
            sortedOriginal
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
                suggestedTrimEndTimeMs = null,
                smoothedAllPoints = emptyList()
            )
        }

        var sliceRange = resolveTrimIndexRange(preparedPoints, trimStartTimeMs, trimEndTimeMs)
        var slicedPoints = if (sliceRange != null) {
            preparedPoints.subList(sliceRange.first, sliceRange.last + 1)
        } else {
            emptyList()
        }

        var analysis = segmentationEngine.analyze(
            points = slicedPoints,
            sessionId = session.id,
            mode = session.mode
        )

        // Second pass with ground-contact-only DEM anchoring once segment activity states are known
        if (recomputeElevationFusion && demLookup != null && analysis.classifiedPoints.isNotEmpty()) {
            val stateHints = buildAlignedStateHints(
                sortedOriginal = sortedOriginal,
                classifiedPoints = analysis.classifiedPoints
            )
            val demFilter = elevationFilterFactory()
            val demSmoothed = demFilter.smoothTrack(
                rawPoints = sortedOriginal,
                weather = weather,
                demLookup = demLookup,
                pointStatesHint = stateHints
            )
            demAnchoredCount = demFilter.lastDemAnchoredPointCount
            calibratedDriftMph = demFilter.lastCalibratedDriftMetersPerHour ?: calibratedDriftMph
            if (demAnchoredCount > 0 && demSmoothed.isNotEmpty()) {
                preparedPoints = demSmoothed
                sliceRange = resolveTrimIndexRange(preparedPoints, trimStartTimeMs, trimEndTimeMs)
                slicedPoints = if (sliceRange != null) {
                    preparedPoints.subList(sliceRange.first, sliceRange.last + 1)
                } else {
                    emptyList()
                }
                analysis = segmentationEngine.analyze(
                    points = slicedPoints,
                    sessionId = session.id,
                    mode = session.mode
                )
            }
        }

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

        val mergedAllPoints = mergeClassifiedSliceLinear(
            preparedPoints = preparedPoints,
            sliceRange = sliceRange,
            classifiedPoints = analysis.classifiedPoints
        )

        return SessionProcessingResult(
            session = updatedSession,
            segments = enrichedSegments,
            classifiedPoints = analysis.classifiedPoints,
            suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs,
            smoothedAllPoints = mergedAllPoints,
            demAnchoredPointCount = demAnchoredCount,
            calibratedBaroDriftMetersPerHour = calibratedDriftMph
        )
    }

    private fun resolveTrimIndexRange(
        sortedPoints: List<TrackPoint>,
        trimStartTimeMs: Long?,
        trimEndTimeMs: Long?
    ): IntRange? {
        if (sortedPoints.isEmpty()) return null
        val minTimestamp = sortedPoints.first().timestampEpochMs
        val maxTimestamp = sortedPoints.last().timestampEpochMs
        val effectiveStart = (trimStartTimeMs ?: minTimestamp).coerceAtLeast(minTimestamp)
        val effectiveEnd = (trimEndTimeMs ?: maxTimestamp).coerceAtMost(maxTimestamp)
        if (effectiveStart > effectiveEnd) return null

        var low = 0
        var high = sortedPoints.lastIndex
        var firstIdx = sortedPoints.size
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (sortedPoints[mid].timestampEpochMs >= effectiveStart) {
                firstIdx = mid
                high = mid - 1
            } else {
                low = mid + 1
            }
        }
        if (firstIdx >= sortedPoints.size) return null

        low = firstIdx
        high = sortedPoints.lastIndex
        var lastIdx = firstIdx - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (sortedPoints[mid].timestampEpochMs <= effectiveEnd) {
                lastIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return if (lastIdx >= firstIdx) firstIdx..lastIdx else null
    }

    private fun buildAlignedStateHints(
        sortedOriginal: List<TrackPoint>,
        classifiedPoints: List<TrackPoint>
    ): List<ActivityState> {
        val out = ArrayList<ActivityState>(sortedOriginal.size)
        var cursor = 0
        for (orig in sortedOriginal) {
            while (cursor < classifiedPoints.size &&
                classifiedPoints[cursor].timestampEpochMs < orig.timestampEpochMs
            ) {
                cursor += 1
            }
            val matched = if (cursor < classifiedPoints.size &&
                classifiedPoints[cursor].timestampEpochMs == orig.timestampEpochMs
            ) {
                classifiedPoints[cursor].rawState
            } else {
                orig.rawState
            }
            out.add(matched)
        }
        return out
    }

    private fun mergeClassifiedSliceLinear(
        preparedPoints: List<TrackPoint>,
        sliceRange: IntRange?,
        classifiedPoints: List<TrackPoint>
    ): List<TrackPoint> {
        if (sliceRange == null || classifiedPoints.isEmpty()) return preparedPoints
        if (sliceRange.first == 0 &&
            sliceRange.last == preparedPoints.lastIndex &&
            classifiedPoints.size == preparedPoints.size
        ) {
            return classifiedPoints
        }
        val merged = ArrayList<TrackPoint>(preparedPoints.size)
        var cursor = 0
        for (pt in preparedPoints) {
            while (cursor < classifiedPoints.size &&
                classifiedPoints[cursor].timestampEpochMs < pt.timestampEpochMs
            ) {
                cursor += 1
            }
            if (cursor < classifiedPoints.size &&
                classifiedPoints[cursor].timestampEpochMs == pt.timestampEpochMs
            ) {
                merged.add(classifiedPoints[cursor])
            } else {
                merged.add(pt)
            }
        }
        return merged
    }

    private fun isSortedByTime(points: List<TrackPoint>): Boolean {
        for (i in 1 until points.size) {
            if (points[i].timestampEpochMs < points[i - 1].timestampEpochMs) return false
        }
        return true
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
                val isSamePhysicalInterval = overlapMs.toDouble() / newSpan.toDouble() >= 0.78 &&
                    overlapMs.toDouble() / priorSpan.toDouble() >= 0.78

                if (isSamePhysicalInterval) {
                    newSeg.copy(
                        osmFeatureId = newSeg.osmFeatureId ?: bestPrior.osmFeatureId,
                        featureName = newSeg.featureName ?: bestPrior.featureName,
                        pisteDifficulty = newSeg.pisteDifficulty ?: bestPrior.pisteDifficulty,
                        turnCount = bestPrior.turnCount ?: newSeg.turnCount,
                        leftTurnCount = bestPrior.leftTurnCount ?: newSeg.leftTurnCount,
                        rightTurnCount = bestPrior.rightTurnCount ?: newSeg.rightTurnCount,
                        maxLateralG = bestPrior.maxLateralG ?: newSeg.maxLateralG,
                        avgTurnDurationSec = bestPrior.avgTurnDurationSec ?: newSeg.avgTurnDurationSec,
                        turnSymmetryPct = bestPrior.turnSymmetryPct ?: newSeg.turnSymmetryPct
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
