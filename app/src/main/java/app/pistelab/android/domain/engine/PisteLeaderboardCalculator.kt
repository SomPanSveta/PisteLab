package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment

data class PistePrSummary(
    val osmFeatureId: String,
    val rank: Int,
    val totalComparableRuns: Int,
    val isPersonalRecord: Boolean,
    val bestSegmentId: String,
    val bestSessionId: String,
    val bestNetDurationMs: Long,
    val deltaToPrSec: Double
)

/**
 * Pure-Kotlin seasonal/all-time personal record leaderboard calculator for OSM-matched ski pistes.
 *
 * Filters out partial/shortened runs on the same `osmFeatureId` (requiring at least 75% of the
 * median vertical drop and 75% of the median 3D distance recorded on that piste) so stopping midway
 * down a slope never produces a false fastest-time record.
 */
object PisteLeaderboardCalculator {

    private const val MIN_COMPARABLE_FRACTION = 0.75

    fun evaluateRun(
        currentSegment: SessionSegment,
        historicalMatches: List<SessionSegment>
    ): PistePrSummary? {
        val featureId = currentSegment.osmFeatureId?.takeIf { it.isNotBlank() } ?: return null
        if (currentSegment.type != SegmentType.SKIING || currentSegment.netDurationMs <= 0L) {
            return null
        }

        val allCandidates = (historicalMatches + currentSegment)
            .distinctBy { it.id }
            .filter {
                it.type == SegmentType.SKIING &&
                    it.osmFeatureId == featureId &&
                    it.netDurationMs > 0L &&
                    it.elevationLossMeters > 0.0 &&
                    it.distanceMeters > 0.0
            }

        if (allCandidates.isEmpty()) return null

        val medianDrop = computeMedian(allCandidates.map { it.elevationLossMeters })
        val medianDist = computeMedian(allCandidates.map { it.distanceMeters })
        val minDrop = medianDrop * MIN_COMPARABLE_FRACTION
        val minDist = medianDist * MIN_COMPARABLE_FRACTION

        val comparableRuns = allCandidates.filter { seg ->
            seg.elevationLossMeters >= minDrop && seg.distanceMeters >= minDist
        }

        if (comparableRuns.none { it.id == currentSegment.id }) {
            return null
        }

        val ranked = comparableRuns.sortedWith(
            compareBy<SessionSegment> { it.netDurationMs }
                .thenByDescending { it.maxSpeedMps }
                .thenBy { it.startTimeEpochMs }
        )

        val bestRun = ranked.first()
        val zeroBasedIdx = ranked.indexOfFirst { it.id == currentSegment.id }
        if (zeroBasedIdx < 0) return null

        val rank = zeroBasedIdx + 1
        val deltaSec = ((currentSegment.netDurationMs - bestRun.netDurationMs).coerceAtLeast(0L)) / 1_000.0

        return PistePrSummary(
            osmFeatureId = featureId,
            rank = rank,
            totalComparableRuns = ranked.size,
            isPersonalRecord = rank == 1,
            bestSegmentId = bestRun.id,
            bestSessionId = bestRun.sessionId,
            bestNetDurationMs = bestRun.netDurationMs,
            deltaToPrSec = deltaSec
        )
    }

    private fun computeMedian(values: List<Double>): Double {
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
