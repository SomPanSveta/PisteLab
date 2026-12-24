package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class GeoCoordinate(
    val latitude: Double,
    val longitude: Double
)

data class GeoBoundingBox(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    fun contains(latitude: Double, longitude: Double): Boolean =
        latitude in minLat..maxLat && longitude in minLon..maxLon

    fun toRoundedAreaKey(): String {
        val qMinLat = floor(minLat * 50.0) / 50.0
        val qMaxLat = ceil(maxLat * 50.0) / 50.0
        val qMinLon = floor(minLon * 50.0) / 50.0
        val qMaxLon = ceil(maxLon * 50.0) / 50.0
        return String.format(
            Locale.US,
            "osm_%.2f_%.2f_%.2f_%.2f",
            qMinLat,
            qMaxLat,
            qMinLon,
            qMaxLon
        )
    }

    companion object {
        private const val METERS_PER_DEGREE_LAT = 111_132.0

        fun aroundPoint(
            latitude: Double,
            longitude: Double,
            radiusMeters: Double,
            minCosLat: Double = 0.1,
            maxAbsLat: Double = 90.0,
            maxAbsLon: Double = 180.0
        ): GeoBoundingBox {
            val deltaLat = radiusMeters / METERS_PER_DEGREE_LAT
            val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(minCosLat)
            val deltaLon = radiusMeters / (METERS_PER_DEGREE_LAT * cosLat)
            return GeoBoundingBox(
                minLat = (latitude - deltaLat).coerceIn(-maxAbsLat, maxAbsLat),
                maxLat = (latitude + deltaLat).coerceIn(-maxAbsLat, maxAbsLat),
                minLon = (longitude - deltaLon).coerceIn(-maxAbsLon, maxAbsLon),
                maxLon = (longitude + deltaLon).coerceIn(-maxAbsLon, maxAbsLon)
            )
        }
    }
}

enum class OsmFeatureKind {
    PISTE,
    AERIALWAY
}

data class OsmFeature(
    val osmFeatureId: String,
    val kind: OsmFeatureKind,
    val displayName: String?,
    val rawPisteDifficulty: String? = null,
    val aerialwayType: String? = null,
    val polyline: List<GeoCoordinate>,
    val ref: String? = null
)

data class OsmAreaDataset(
    val resortName: String?,
    val features: List<OsmFeature>
)

data class SegmentOsmMatchUpdate(
    val segmentId: String,
    val osmFeatureId: String?,
    val featureName: String?,
    val pisteDifficulty: String?
)

data class OsmMatchResult(
    val updatedSession: SkiSession,
    val updatedSegments: List<SessionSegment>,
    val segmentUpdates: List<SegmentOsmMatchUpdate>,
    val matchedSkiRunCount: Int,
    val matchedLiftCount: Int,
    val hasReclassifiedSegments: Boolean = false
)

/**
 * Pure-Kotlin OpenStreetMap downhill piste and aerialway map-matcher implementing
 * `docs/SEGMENTATION_ENGINE.md` Section 8.
 *
 * Zero `android.*` dependencies; stores and outputs exclusively SI meters and raw OSM difficulty tags.
 */
class OsmPisteMatcher(
    private val config: Config = Config()
) {

    data class Config(
        val sampleStride: Int = 5,
        val pisteMaxDistanceMeters: Double = 35.0,
        val aerialwayMaxDistanceMeters: Double = 25.0,
        val minHitShare: Double = 0.40,
        val downhillLiftMinHitShare: Double = 0.60,
        val downhillLiftMaxSpeedMps: Float = 14.0f,
        val boundingBoxBufferMeters: Double = 300.0
    )

    fun computeBufferedBoundingBox(
        points: List<TrackPoint>,
        bufferMeters: Double = config.boundingBoxBufferMeters
    ): GeoBoundingBox? {
        if (points.isEmpty()) return null

        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY

        for (pt in points) {
            minLat = min(minLat, pt.latitude)
            maxLat = max(maxLat, pt.latitude)
            minLon = min(minLon, pt.longitude)
            maxLon = max(maxLon, pt.longitude)
        }

        val midLatRad = Math.toRadians((minLat + maxLat) * 0.5)
        val deltaLat = bufferMeters / METERS_PER_DEGREE_LAT
        val deltaLon = bufferMeters / (METERS_PER_DEGREE_LAT * cos(midLatRad).coerceAtLeast(0.1))

        return GeoBoundingBox(
            minLat = (minLat - deltaLat).coerceIn(-90.0, 90.0),
            maxLat = (maxLat + deltaLat).coerceIn(-90.0, 90.0),
            minLon = (minLon - deltaLon).coerceIn(-180.0, 180.0),
            maxLon = (maxLon + deltaLon).coerceIn(-180.0, 180.0)
        )
    }

    fun matchSession(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>,
        dataset: OsmAreaDataset
    ): OsmMatchResult {
        val sortedPoints = points.sortedBy { it.timestampEpochMs }
        val minBound = session.trimStartTimeMs ?: Long.MIN_VALUE
        val maxBound = session.trimEndTimeMs ?: Long.MAX_VALUE
        val activePoints = sortedPoints.filter { it.timestampEpochMs in minBound..maxBound }

        val pisteFeatures = dataset.features.filter {
            it.kind == OsmFeatureKind.PISTE && it.polyline.isNotEmpty()
        }
        val aerialwayFeatures = dataset.features.filter {
            it.kind == OsmFeatureKind.AERIALWAY && it.polyline.isNotEmpty()
        }

        val segmentById = segments.associateBy { it.id }
        val updates = ArrayList<SegmentOsmMatchUpdate>(segments.size)
        var matchedRuns = 0
        var matchedLifts = 0
        var hasReclassifiedSegments = false

        val rawUpdatedSegments = segments.sortedBy { it.orderIndex }.map { segment ->
            val segPoints = selectPointsForSegment(activePoints, segment, segmentById)
            val sampledPoints = samplePointsEveryNth(segPoints, config.sampleStride)

            when (segment.type) {
                SegmentType.SKIING -> {
                    val winner = findBestMatchingFeature(
                        sampledPoints = sampledPoints,
                        candidates = pisteFeatures,
                        toleranceMeters = config.pisteMaxDistanceMeters
                    )
                    if (winner != null) {
                        matchedRuns += 1
                        val normalizedDifficulty = normalizeRawOsmDifficulty(winner.rawPisteDifficulty)
                        updates.add(
                            SegmentOsmMatchUpdate(
                                segmentId = segment.id,
                                osmFeatureId = winner.osmFeatureId,
                                featureName = winner.displayName,
                                pisteDifficulty = normalizedDifficulty
                            )
                        )
                        segment.copy(
                            osmFeatureId = winner.osmFeatureId,
                            featureName = winner.displayName,
                            pisteDifficulty = normalizedDifficulty
                        )
                    } else {
                        // Check if this descent followed a downhill-capable gondola / cable car / chairlift
                        // Never reclassify runs with clear ski turns or surface lifts (drag_lift, t-bar, platter, magic_carpet).
                        val downhillCapableAerialways = aerialwayFeatures.filter { feature ->
                            val type = feature.aerialwayType?.trim()?.lowercase(Locale.ROOT)
                            type == null || type in DOWNHILL_CAPABLE_AERIALWAY_TYPES
                        }
                        val hasSkiTurns = (segment.turnCount ?: 0) >= 2
                        val downhillLift = if (!hasSkiTurns &&
                            segment.maxSpeedMps <= config.downhillLiftMaxSpeedMps &&
                            downhillCapableAerialways.isNotEmpty()
                        ) {
                            findBestMatchingFeature(
                                sampledPoints = sampledPoints,
                                candidates = downhillCapableAerialways,
                                toleranceMeters = config.aerialwayMaxDistanceMeters,
                                minHitShareOverride = config.downhillLiftMinHitShare
                            )
                        } else {
                            null
                        }
                        if (downhillLift != null) {
                            hasReclassifiedSegments = true
                            matchedLifts += 1
                            updates.add(
                                SegmentOsmMatchUpdate(
                                    segmentId = segment.id,
                                    osmFeatureId = downhillLift.osmFeatureId,
                                    featureName = downhillLift.displayName,
                                    pisteDifficulty = null
                                )
                            )
                            val liftAvgSlopeDeg = if (segment.distanceMeters > 1.0) {
                                GeoMath.slopeDegrees(segment.elevationGainMeters, segment.distanceMeters)
                            } else {
                                0f
                            }
                            segment.copy(
                                type = SegmentType.LIFT,
                                runNumber = null,
                                osmFeatureId = downhillLift.osmFeatureId,
                                featureName = downhillLift.displayName,
                                pisteDifficulty = null,
                                pausedDurationMs = 0L,
                                avgSlopeDeg = liftAvgSlopeDeg,
                                turnCount = null,
                                leftTurnCount = null,
                                rightTurnCount = null,
                                turnSymmetryPct = null,
                                avgTurnDurationSec = null,
                                maxLateralG = null
                            )
                        } else {
                            updates.add(
                                SegmentOsmMatchUpdate(
                                    segmentId = segment.id,
                                    osmFeatureId = null,
                                    featureName = null,
                                    pisteDifficulty = RAW_DIFFICULTY_FREERIDE
                                )
                            )
                            segment.copy(
                                osmFeatureId = null,
                                featureName = null,
                                pisteDifficulty = RAW_DIFFICULTY_FREERIDE
                            )
                        }
                    }
                }

                SegmentType.LIFT -> {
                    val winner = findBestMatchingFeature(
                        sampledPoints = sampledPoints,
                        candidates = aerialwayFeatures,
                        toleranceMeters = config.aerialwayMaxDistanceMeters
                    )
                    if (winner != null) {
                        matchedLifts += 1
                        updates.add(
                            SegmentOsmMatchUpdate(
                                segmentId = segment.id,
                                osmFeatureId = winner.osmFeatureId,
                                featureName = winner.displayName,
                                pisteDifficulty = null
                            )
                        )
                        segment.copy(
                            osmFeatureId = winner.osmFeatureId,
                            featureName = winner.displayName,
                            pisteDifficulty = null
                        )
                    } else {
                        updates.add(
                            SegmentOsmMatchUpdate(
                                segmentId = segment.id,
                                osmFeatureId = null,
                                featureName = null,
                                pisteDifficulty = null
                            )
                        )
                        segment.copy(
                            osmFeatureId = null,
                            featureName = null,
                            pisteDifficulty = null
                        )
                    }
                }

                SegmentType.SKINNING, SegmentType.QUEUE, SegmentType.IDLE -> segment
            }
        }

        // Renumber valid SKIING runs cleanly if any downhill gondola ride was reclassified to LIFT
        var runCounter = 0
        val updatedSegments = if (hasReclassifiedSegments) {
            rawUpdatedSegments.map { seg ->
                if (seg.type == SegmentType.SKIING && seg.runNumber != null) {
                    runCounter += 1
                    seg.copy(runNumber = runCounter)
                } else {
                    seg
                }
            }
        } else {
            rawUpdatedSegments
        }

        var easyMeters = 0.0
        var intermediateMeters = 0.0
        var advancedMeters = 0.0
        var freerideMeters = 0.0

        for (seg in updatedSegments) {
            if (seg.type != SegmentType.SKIING) continue
            when (seg.pisteDifficulty?.trim()?.lowercase(Locale.ROOT)) {
                "novice", "easy" -> easyMeters += seg.distanceMeters
                "intermediate" -> intermediateMeters += seg.distanceMeters
                "advanced", "expert" -> advancedMeters += seg.distanceMeters
                "freeride" -> freerideMeters += seg.distanceMeters
            }
        }

        val resolvedResortName = session.resortName?.takeIf { it.isNotBlank() }
            ?: dataset.resortName?.takeIf { it.isNotBlank() }

        val baseSessionForOutput = if (hasReclassifiedSegments) {
            MetricsCalculator().aggregateSession(
                baseSession = session,
                points = activePoints,
                segments = updatedSegments,
                suggestedTrimEndTimeMs = session.suggestedTrimEndTimeMs
            )
        } else {
            session
        }

        val updatedSession = baseSessionForOutput.copy(
            resortName = resolvedResortName,
            easyDistanceMeters = easyMeters,
            intermediateDistanceMeters = intermediateMeters,
            advancedDistanceMeters = advancedMeters,
            freerideDistanceMeters = freerideMeters
        )

        return OsmMatchResult(
            updatedSession = updatedSession,
            updatedSegments = updatedSegments,
            segmentUpdates = updates,
            matchedSkiRunCount = matchedRuns,
            matchedLiftCount = matchedLifts,
            hasReclassifiedSegments = hasReclassifiedSegments
        )
    }

    private fun findBestMatchingFeature(
        sampledPoints: List<TrackPoint>,
        candidates: List<OsmFeature>,
        toleranceMeters: Double,
        minHitShareOverride: Double = config.minHitShare
    ): OsmFeature? {
        if (sampledPoints.isEmpty() || candidates.isEmpty()) return null

        var bestFeature: OsmFeature? = null
        var bestHitShare = 0.0
        var bestMeanDistMeters = Double.POSITIVE_INFINITY

        for (feature in candidates) {
            var withinToleranceCount = 0
            var totalDist = 0.0

            for (point in sampledPoints) {
                val dist = distancePointToPolylineMeters(
                    pointLat = point.latitude,
                    pointLon = point.longitude,
                    polyline = feature.polyline
                )
                totalDist += dist
                if (dist <= toleranceMeters) {
                    withinToleranceCount += 1
                }
            }

            val hitShare = withinToleranceCount.toDouble() / sampledPoints.size.toDouble()
            val meanDist = totalDist / sampledPoints.size.toDouble()

            if (hitShare >= minHitShareOverride) {
                val isStrictlyBetterShare = hitShare > bestHitShare + 1e-9
                val isTieWithCloserMean = kotlin.math.abs(hitShare - bestHitShare) <= 1e-9 &&
                    meanDist < bestMeanDistMeters
                if (isStrictlyBetterShare || isTieWithCloserMean) {
                    bestFeature = feature
                    bestHitShare = hitShare
                    bestMeanDistMeters = meanDist
                }
            }
        }

        return bestFeature
    }

    private fun selectPointsForSegment(
        allPoints: List<TrackPoint>,
        segment: SessionSegment,
        segmentById: Map<String, SessionSegment>
    ): List<TrackPoint> {
        return allPoints.filter { pt ->
            val explicitId = pt.segmentId
            if (explicitId != null && segmentById.containsKey(explicitId)) {
                explicitId == segment.id
            } else {
                pt.timestampEpochMs in segment.startTimeEpochMs..segment.endTimeEpochMs
            }
        }
    }

    private fun samplePointsEveryNth(points: List<TrackPoint>, stride: Int): List<TrackPoint> {
        if (points.isEmpty()) return emptyList()
        val effectiveStride = stride.coerceAtLeast(1)
        if (points.size <= effectiveStride) {
            return if (points.size >= 2) {
                listOf(points.first(), points.last())
            } else {
                points
            }
        }
        return points.filterIndexed { index, _ -> index % effectiveStride == 0 }
    }

    companion object {
        private const val METERS_PER_DEGREE_LAT = 111_194.9266
        const val RAW_DIFFICULTY_FREERIDE = "freeride"
        const val RAW_DIFFICULTY_UNKNOWN = "unknown"

        private val DOWNHILL_CAPABLE_AERIALWAY_TYPES = setOf(
            "cable_car",
            "gondola",
            "mixed_lift",
            "chair_lift",
            "funicular"
        )

        private val KNOWN_RAW_DIFFICULTIES = setOf(
            "novice",
            "easy",
            "intermediate",
            "advanced",
            "expert",
            "freeride"
        )

        fun normalizeRawOsmDifficulty(rawTag: String?): String {
            val cleaned = rawTag?.trim()?.lowercase(Locale.ROOT) ?: return RAW_DIFFICULTY_UNKNOWN
            return when (cleaned) {
                in KNOWN_RAW_DIFFICULTIES -> cleaned
                "extreme" -> "expert"
                else -> RAW_DIFFICULTY_UNKNOWN
            }
        }

        /**
         * Computes shortest perpendicular distance in meters from `(pointLat, pointLon)` to a
         * geographic polyline using local equirectangular tangent-plane projection.
         */
        fun distancePointToPolylineMeters(
            pointLat: Double,
            pointLon: Double,
            polyline: List<GeoCoordinate>
        ): Double {
            if (polyline.isEmpty()) return Double.POSITIVE_INFINITY
            if (polyline.size == 1) {
                val single = polyline.first()
                return GeoMath.haversineDistanceMeters(
                    pointLat,
                    pointLon,
                    single.latitude,
                    single.longitude
                )
            }

            val metersPerDegLon = METERS_PER_DEGREE_LAT * cos(Math.toRadians(pointLat))
            var minDistance = Double.POSITIVE_INFINITY

            for (i in 1 until polyline.size) {
                val a = polyline[i - 1]
                val b = polyline[i]

                val ax = (a.longitude - pointLon) * metersPerDegLon
                val ay = (a.latitude - pointLat) * METERS_PER_DEGREE_LAT
                val bx = (b.longitude - pointLon) * metersPerDegLon
                val by = (b.latitude - pointLat) * METERS_PER_DEGREE_LAT

                val dx = bx - ax
                val dy = by - ay
                val segLenSq = dx * dx + dy * dy

                val t = if (segLenSq <= 1e-9) {
                    0.0
                } else {
                    (-(ax * dx + ay * dy) / segLenSq).coerceIn(0.0, 1.0)
                }

                val projX = ax + t * dx
                val projY = ay + t * dy
                val dist = hypot(projX, projY)
                if (dist < minDistance) {
                    minDistance = dist
                }
            }

            return minDistance
        }
    }
}
