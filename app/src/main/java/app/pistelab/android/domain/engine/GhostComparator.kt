package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class GhostAltitudeSample(
    val altitudeMeters: Double,
    val speedAMps: Float,
    val speedBMps: Float,
    val elapsedASec: Double,
    val elapsedBSec: Double,
    /**
     * Split-time delta (`elapsedASec - elapsedBSec`).
     * Negative values mean Run A reached this altitude faster than Run B; positive values mean
     * Run A is behind Run B.
     */
    val deltaTimeSec: Double,
    val latitudeA: Double = 0.0,
    val longitudeA: Double = 0.0,
    val hasCoordinates: Boolean = false
)

sealed interface GhostComparisonResult {

    data class Available(
        val topAltitudeMeters: Double,
        val bottomAltitudeMeters: Double,
        val overlapDropMeters: Double,
        val samples: List<GhostAltitudeSample>,
        val totalTimeASec: Double,
        val totalTimeBSec: Double,
        val finalDeltaTimeSec: Double,
        val maxSpeedAdvantageAMps: Float,
        val maxSpeedAdvantageBMps: Float
    ) : GhostComparisonResult

    data class InsufficientOverlap(
        val topAltitudeMeters: Double,
        val bottomAltitudeMeters: Double
    ) : GhostComparisonResult
}

enum class ComparableMatchTier {
    SAME_OSM_PISTE,
    ELEVATION_OR_SPATIAL_OVERLAP,
    OTHER_RUN
}

data class RunCandidateDescriptor(
    val segment: SessionSegment,
    val sessionTitle: String,
    val sessionStartEpochMs: Long,
    val startCoordinate: GeoCoordinate? = null,
    val endCoordinate: GeoCoordinate? = null
)

data class RankedRunCandidate(
    val descriptor: RunCandidateDescriptor,
    val matchTier: ComparableMatchTier,
    val sharedElevationMeters: Double
)

/**
 * Pure-Kotlin elevation-normalized Ghost Overlay comparator implementing
 * `docs/SEGMENTATION_ENGINE.md` Section 9.
 *
 * Normalizes two downhill ski runs onto a common elevation interval `[bottomAlt .. topAlt]`
 * sampled every 5 vertical meters, linearly interpolating speed (`m/s`) and cumulative elapsed
 * split time (`seconds`) from `topAlt`.
 */
class GhostComparator(
    private val defaultStepMeters: Double = DEFAULT_STEP_METERS
) {

    fun compare(
        pointsA: List<TrackPoint>,
        pointsB: List<TrackPoint>,
        stepMeters: Double = defaultStepMeters
    ): GhostComparisonResult {
        require(stepMeters > 0.0) { "Elevation step must be positive, got $stepMeters" }

        if (pointsA.size < 2 || pointsB.size < 2) {
            return GhostComparisonResult.InsufficientOverlap(
                topAltitudeMeters = 0.0,
                bottomAltitudeMeters = 0.0
            )
        }

        val traceA = buildMonotonicDescentTrace(pointsA)
        val traceB = buildMonotonicDescentTrace(pointsB)

        if (traceA.size < 2 || traceB.size < 2) {
            return GhostComparisonResult.InsufficientOverlap(
                topAltitudeMeters = 0.0,
                bottomAltitudeMeters = 0.0
            )
        }

        val topAlt = min(traceA.first().altitudeMeters, traceB.first().altitudeMeters)
        val bottomAlt = max(traceA.last().altitudeMeters, traceB.last().altitudeMeters)
        val overlapDrop = topAlt - bottomAlt

        if (overlapDrop < stepMeters) {
            return GhostComparisonResult.InsufficientOverlap(
                topAltitudeMeters = topAlt,
                bottomAltitudeMeters = bottomAlt
            )
        }

        val altitudes = buildElevationGrid(
            topAlt = topAlt,
            bottomAlt = bottomAlt,
            stepMeters = stepMeters
        )

        val entryTimeASec = interpolateAtAltitude(traceA, topAlt).elapsedFromRunStartSec
        val entryTimeBSec = interpolateAtAltitude(traceB, topAlt).elapsedFromRunStartSec

        var maxAdvA = 0f
        var maxAdvB = 0f

        val samples = altitudes.map { alt ->
            val interpA = interpolateAtAltitude(traceA, alt)
            val interpB = interpolateAtAltitude(traceB, alt)

            val relTimeA = (interpA.elapsedFromRunStartSec - entryTimeASec).coerceAtLeast(0.0)
            val relTimeB = (interpB.elapsedFromRunStartSec - entryTimeBSec).coerceAtLeast(0.0)
            val deltaSec = relTimeA - relTimeB

            val speedDiff = interpA.speedMps - interpB.speedMps
            if (speedDiff > maxAdvA) {
                maxAdvA = speedDiff
            } else if (-speedDiff > maxAdvB) {
                maxAdvB = -speedDiff
            }

            GhostAltitudeSample(
                altitudeMeters = alt,
                speedAMps = interpA.speedMps,
                speedBMps = interpB.speedMps,
                elapsedASec = relTimeA,
                elapsedBSec = relTimeB,
                deltaTimeSec = deltaSec,
                latitudeA = interpA.latitude,
                longitudeA = interpA.longitude,
                hasCoordinates = interpA.hasCoordinates
            )
        }

        val lastSample = samples.last()
        return GhostComparisonResult.Available(
            topAltitudeMeters = topAlt,
            bottomAltitudeMeters = bottomAlt,
            overlapDropMeters = overlapDrop,
            samples = samples,
            totalTimeASec = lastSample.elapsedASec,
            totalTimeBSec = lastSample.elapsedBSec,
            finalDeltaTimeSec = lastSample.deltaTimeSec,
            maxSpeedAdvantageAMps = maxAdvA,
            maxSpeedAdvantageBMps = maxAdvB
        )
    }

    /**
     * Ranks candidate runs against [reference] so the UI can pre-select the most relevant partner
     * run (1. identical `osmFeatureId`, 2. spatial start/finish proximity or >= 50% vertical overlap,
     * 3. remaining runs ordered by same-session priority and shared drop).
     */
    fun rankComparableCandidates(
        reference: RunCandidateDescriptor,
        candidates: List<RunCandidateDescriptor>
    ): List<RankedRunCandidate> {
        val refSeg = reference.segment
        val refTop = maxOfNullable(refSeg.startAltitudeMeters, refSeg.endAltitudeMeters)
        val refBottom = minOfNullable(refSeg.startAltitudeMeters, refSeg.endAltitudeMeters)
        val refDrop = if (refTop != null && refBottom != null) {
            (refTop - refBottom).coerceAtLeast(1.0)
        } else {
            refSeg.elevationLossMeters.coerceAtLeast(1.0)
        }

        return candidates
            .filter {
                it.segment.id != refSeg.id &&
                    it.segment.type == SegmentType.SKIING &&
                    it.segment.runNumber != null
            }
            .map { candidate ->
                val candSeg = candidate.segment
                val candTop = maxOfNullable(candSeg.startAltitudeMeters, candSeg.endAltitudeMeters)
                val candBottom = minOfNullable(candSeg.startAltitudeMeters, candSeg.endAltitudeMeters)

                val sharedDrop = if (
                    refTop != null && refBottom != null &&
                    candTop != null && candBottom != null
                ) {
                    (min(refTop, candTop) - max(refBottom, candBottom)).coerceAtLeast(0.0)
                } else {
                    0.0
                }

                val sameOsmPiste = !refSeg.osmFeatureId.isNullOrBlank() &&
                    refSeg.osmFeatureId == candSeg.osmFeatureId

                val spatiallyClose = if (
                    reference.startCoordinate != null && reference.endCoordinate != null &&
                    candidate.startCoordinate != null && candidate.endCoordinate != null
                ) {
                    val startDist = GeoMath.haversineDistanceMeters(
                        reference.startCoordinate.latitude,
                        reference.startCoordinate.longitude,
                        candidate.startCoordinate.latitude,
                        candidate.startCoordinate.longitude
                    )
                    val endDist = GeoMath.haversineDistanceMeters(
                        reference.endCoordinate.latitude,
                        reference.endCoordinate.longitude,
                        candidate.endCoordinate.latitude,
                        candidate.endCoordinate.longitude
                    )
                    startDist <= SPATIAL_ENDPOINT_RADIUS_METERS &&
                        endDist <= SPATIAL_ENDPOINT_RADIUS_METERS
                } else {
                    false
                }

                val hasStrongVerticalOverlap = sharedDrop >= 0.5 * min(
                    refDrop,
                    candSeg.elevationLossMeters.coerceAtLeast(1.0)
                ) && sharedDrop >= defaultStepMeters * 3.0

                val tier = when {
                    sameOsmPiste -> ComparableMatchTier.SAME_OSM_PISTE
                    spatiallyClose || hasStrongVerticalOverlap -> {
                        ComparableMatchTier.ELEVATION_OR_SPATIAL_OVERLAP
                    }
                    else -> ComparableMatchTier.OTHER_RUN
                }

                RankedRunCandidate(
                    descriptor = candidate,
                    matchTier = tier,
                    sharedElevationMeters = sharedDrop
                )
            }
            .sortedWith(
                compareBy<RankedRunCandidate> { it.matchTier.ordinal }
                    .thenByDescending { it.descriptor.segment.sessionId == refSeg.sessionId }
                    .thenByDescending { it.sharedElevationMeters }
                    .thenByDescending { it.descriptor.segment.startTimeEpochMs }
            )
    }

    private data class DescentTraceNode(
        val altitudeMeters: Double,
        val speedMps: Float,
        val elapsedFromRunStartSec: Double,
        val latitude: Double = 0.0,
        val longitude: Double = 0.0,
        val hasCoordinates: Boolean = false
    )

    private fun buildMonotonicDescentTrace(points: List<TrackPoint>): List<DescentTraceNode> {
        val sorted = points.sortedBy { it.timestampEpochMs }
        val peakIndex = sorted.indices.maxByOrNull { sorted[it].fusedAltitudeMeters } ?: 0
        val startEpochMs = sorted[peakIndex].timestampEpochMs

        val nodes = ArrayList<DescentTraceNode>(sorted.size - peakIndex)
        var runningMinAlt = sorted[peakIndex].fusedAltitudeMeters

        for (i in peakIndex until sorted.size) {
            val pt = sorted[i]
            val clampedAlt = min(runningMinAlt, pt.fusedAltitudeMeters)
            val elapsedSec = (pt.timestampEpochMs - startEpochMs).coerceAtLeast(0L) / 1_000.0
            val cleanSpeed = pt.speedMps.coerceAtLeast(0f)

            val lastNode = nodes.lastOrNull()
            if (lastNode != null && abs(lastNode.altitudeMeters - clampedAlt) < 1e-6) {
                // Keep earliest arrival time at flat spots while averaging speed smoothly
                continue
            }

            val hasCoords = pt.latitude.isFinite() && pt.longitude.isFinite() &&
                (abs(pt.latitude) > 1e-6 || abs(pt.longitude) > 1e-6)
            nodes.add(
                DescentTraceNode(
                    altitudeMeters = clampedAlt,
                    speedMps = cleanSpeed,
                    elapsedFromRunStartSec = elapsedSec,
                    latitude = pt.latitude,
                    longitude = pt.longitude,
                    hasCoordinates = hasCoords
                )
            )
            runningMinAlt = clampedAlt
        }

        return nodes
    }

    private fun buildElevationGrid(
        topAlt: Double,
        bottomAlt: Double,
        stepMeters: Double
    ): List<Double> {
        val grid = ArrayList<Double>()
        var cursor = topAlt
        while (cursor >= bottomAlt - 1e-9) {
            grid.add(cursor.coerceAtLeast(bottomAlt))
            cursor -= stepMeters
        }
        val last = grid.lastOrNull()
        if (last == null || last - bottomAlt > 0.5) {
            grid.add(bottomAlt)
        }
        return grid
    }

    private fun interpolateAtAltitude(
        trace: List<DescentTraceNode>,
        targetAlt: Double
    ): DescentTraceNode {
        if (targetAlt >= trace.first().altitudeMeters) return trace.first()
        if (targetAlt <= trace.last().altitudeMeters) return trace.last()

        var low = 0
        var high = trace.lastIndex
        while (low + 1 < high) {
            val mid = (low + high) ushr 1
            if (trace[mid].altitudeMeters >= targetAlt) {
                low = mid
            } else {
                high = mid
            }
        }

        val upper = trace[low]
        val lower = trace[high]
        val altSpan = upper.altitudeMeters - lower.altitudeMeters
        if (altSpan <= 1e-9) return upper

        val fraction = ((upper.altitudeMeters - targetAlt) / altSpan).coerceIn(0.0, 1.0)
        val interpSpeed = upper.speedMps + (lower.speedMps - upper.speedMps) * fraction.toFloat()
        val interpTime = upper.elapsedFromRunStartSec +
            (lower.elapsedFromRunStartSec - upper.elapsedFromRunStartSec) * fraction

        val interpLat = upper.latitude + (lower.latitude - upper.latitude) * fraction
        val interpLon = upper.longitude + (lower.longitude - upper.longitude) * fraction

        return DescentTraceNode(
            altitudeMeters = targetAlt,
            speedMps = interpSpeed,
            elapsedFromRunStartSec = interpTime,
            latitude = interpLat,
            longitude = interpLon,
            hasCoordinates = upper.hasCoordinates && lower.hasCoordinates
        )
    }

    private fun maxOfNullable(a: Double?, b: Double?): Double? = when {
        a != null && b != null -> max(a, b)
        a != null -> a
        else -> b
    }

    private fun minOfNullable(a: Double?, b: Double?): Double? = when {
        a != null && b != null -> min(a, b)
        a != null -> a
        else -> b
    }

    companion object {
        const val DEFAULT_STEP_METERS = 5.0
        private const val SPATIAL_ENDPOINT_RADIUS_METERS = 140.0
    }
}
