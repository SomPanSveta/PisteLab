package app.pistelab.android.ui.map

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.max
import kotlin.math.min
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

data class TrimPreviewWindow(
    val startEpochMs: Long,
    val endEpochMs: Long
)

data class LiveUserLocationMarker(
    val latitude: Double,
    val longitude: Double,
    val horizontalAccuracyMeters: Float? = null,
    val bearingDeg: Float? = null,
    val isMoving: Boolean = false
)

data class ReplayCursorPoint(
    val latitude: Double,
    val longitude: Double,
    val accentHex: String = "#00E5FF"
)

data class BuiltSkiMapLayers(
    val trimmedCollection: FeatureCollection,
    val connectorCollection: FeatureCollection,
    val liftCollection: FeatureCollection,
    val skinningCollection: FeatureCollection,
    val dimmedSkiCollection: FeatureCollection,
    val activeSkiCollection: FeatureCollection,
    val startMarkerCollection: FeatureCollection,
    val endMarkerCollection: FeatureCollection,
    val cameraTargetPoints: List<TrackPoint>
)

/**
 * Pure GeoJSON builder for PisteLab's MapLibre layers (unit-testable on local JVM with zero
 * Android View dependencies).
 *
 * Guarantees:
 * 1. Continuous gap-free GPS trace (`connectorCollection`) across every active [TrackPoint] between
 *    Start and Finish (`IDLE`, `QUEUE`, short transfers, and inter-segment boundaries).
 * 2. Speed-colored `SKIING` sub-segments (`#00E5FF` -> `#22E58A` -> `#FFB300` -> `#FF2E54`) split
 *    into `activeSkiCollection` and `dimmedSkiCollection` so MapLibre layers use strictly constant
 *    `line-opacity` and `line-width` properties (avoiding fragile C++ paint expressions).
 * 3. Dashed `LIFT` polylines from finalized [SessionSegment]s or live [TrackPoint.rawState] runs.
 */
object SkiMapTrackBuilder {

    const val PROP_COLOR = "color"

    fun build(
        allPoints: List<TrackPoint>,
        segments: List<SessionSegment>,
        referenceMaxSpeedMps: Float,
        highlightedSegmentId: String? = null,
        highlightedSegmentIds: Set<String> = emptySet(),
        trimPreviewWindow: TrimPreviewWindow? = null,
        includeFinishMarker: Boolean = true
    ): BuiltSkiMapLayers {
        val empty = FeatureCollection.fromFeatures(emptyList())
        if (allPoints.isEmpty()) {
            return BuiltSkiMapLayers(
                trimmedCollection = empty,
                connectorCollection = empty,
                liftCollection = empty,
                skinningCollection = empty,
                dimmedSkiCollection = empty,
                activeSkiCollection = empty,
                startMarkerCollection = empty,
                endMarkerCollection = empty,
                cameraTargetPoints = emptyList()
            )
        }

        val sortedPoints = if (isSortedByTime(allPoints)) {
            allPoints
        } else {
            allPoints.sortedBy { it.timestampEpochMs }
        }

        val trimmedFeatures = ArrayList<Feature>(2)
        val activePoints = if (trimPreviewWindow != null) {
            val preTrim = sortedPoints.filter { it.timestampEpochMs <= trimPreviewWindow.startEpochMs }
            if (preTrim.size >= 2) {
                trimmedFeatures.add(Feature.fromGeometry(toLineString(preTrim)))
            }
            val postTrim = sortedPoints.filter { it.timestampEpochMs >= trimPreviewWindow.endEpochMs }
            if (postTrim.size >= 2) {
                trimmedFeatures.add(Feature.fromGeometry(toLineString(postTrim)))
            }
            sortedPoints.filter {
                it.timestampEpochMs in trimPreviewWindow.startEpochMs..trimPreviewWindow.endEpochMs
            }
        } else {
            sortedPoints
        }

        // 1. Continuous base connector line spanning all active GPS points (zero gaps Start -> Finish)
        val connectorFeatures = ArrayList<Feature>(1)
        if (activePoints.size >= 2) {
            val connectorStride = max(1, activePoints.size / 900)
            val sampledConnector = downsamplePreservingEndpoints(activePoints, connectorStride)
            if (sampledConnector.size >= 2) {
                connectorFeatures.add(Feature.fromGeometry(toLineString(sampledConnector)))
            }
        }

        val liftFeatures = ArrayList<Feature>()
        val skinningFeatures = ArrayList<Feature>()
        val dimmedSkiFeatures = ArrayList<Feature>()
        val activeSkiFeatures = ArrayList<Feature>()
        val effectiveHighlightedIds = if (highlightedSegmentIds.isNotEmpty()) {
            highlightedSegmentIds
        } else if (highlightedSegmentId != null) {
            setOf(highlightedSegmentId)
        } else {
            emptySet()
        }
        val highlightedRunPoints = ArrayList<TrackPoint>()

        val skiSegments = segments.filter { it.type == SegmentType.SKIING }
        val liftSegments = segments.filter { it.type == SegmentType.LIFT }
        val skinningSegments = segments.filter { it.type == SegmentType.SKINNING }

        val peakReference = max(
            referenceMaxSpeedMps,
            max(
                skiSegments.maxOfOrNull { it.maxSpeedMps } ?: 0f,
                activePoints.maxOfOrNull { it.speedMps } ?: 12f
            ).coerceAtLeast(12f)
        )

        if (skiSegments.isNotEmpty() || liftSegments.isNotEmpty() || skinningSegments.isNotEmpty()) {
            // Finalized or preview-segmented session mode
            for (lift in liftSegments) {
                val pts = slicePointsWithBoundaryBridge(
                    sortedPoints = activePoints,
                    startMs = lift.startTimeEpochMs,
                    endMs = lift.endTimeEpochMs
                )
                if (pts.size >= 2) {
                    liftFeatures.add(Feature.fromGeometry(toLineString(pts)))
                }
            }

            for (skin in skinningSegments) {
                val pts = slicePointsWithBoundaryBridge(
                    sortedPoints = activePoints,
                    startMs = skin.startTimeEpochMs,
                    endMs = skin.endTimeEpochMs
                )
                if (pts.size >= 2) {
                    skinningFeatures.add(Feature.fromGeometry(toLineString(pts)))
                }
            }

            val stride = max(1, activePoints.size / 520)
            for (skiSeg in skiSegments) {
                val pts = slicePointsWithBoundaryBridge(
                    sortedPoints = activePoints,
                    startMs = skiSeg.startTimeEpochMs,
                    endMs = skiSeg.endTimeEpochMs
                )
                if (pts.size < 2) continue

                val isHighlighted = effectiveHighlightedIds.isNotEmpty() && skiSeg.id in effectiveHighlightedIds
                if (isHighlighted) {
                    highlightedRunPoints.addAll(pts)
                }
                val targetList = if (effectiveHighlightedIds.isEmpty() || isHighlighted) {
                    activeSkiFeatures
                } else {
                    dimmedSkiFeatures
                }
                appendSpeedColoredSubSegments(
                    points = pts,
                    stride = stride,
                    peakReferenceMps = peakReference,
                    outFeatures = targetList
                )
            }
        } else if (activePoints.size >= 2) {
            // Live tracking mode (segments not yet post-processed): group consecutive rawState runs
            val stride = max(1, activePoints.size / 480)
            var runStart = 0
            while (runStart < activePoints.size - 1) {
                val state = activePoints[runStart].rawState
                var runEnd = runStart + 1
                while (runEnd < activePoints.size && activePoints[runEnd].rawState == state) {
                    runEnd++
                }
                // Include one bridge point at the end so transitions touch seamlessly
                val sliceEndExclusive = min(runEnd + 1, activePoints.size)
                val runSlice = activePoints.subList(runStart, sliceEndExclusive)
                if (runSlice.size >= 2) {
                    when (state) {
                        ActivityState.SKIING -> {
                            appendSpeedColoredSubSegments(
                                points = runSlice,
                                stride = stride,
                                peakReferenceMps = peakReference,
                                outFeatures = activeSkiFeatures
                            )
                        }
                        ActivityState.LIFT -> {
                            liftFeatures.add(Feature.fromGeometry(toLineString(runSlice)))
                        }
                        ActivityState.SKINNING -> {
                            skinningFeatures.add(Feature.fromGeometry(toLineString(runSlice)))
                        }
                        else -> {
                            // Covered by continuous connectorCollection underneath
                        }
                    }
                }
                runStart = runEnd
            }
        }

        val markerSource = highlightedRunPoints.takeIf { it.isNotEmpty() } ?: activePoints
        val startMarkers = ArrayList<Feature>(1)
        val endMarkers = ArrayList<Feature>(1)
        if (markerSource.isNotEmpty()) {
            val first = markerSource.first()
            startMarkers.add(
                Feature.fromGeometry(Point.fromLngLat(first.longitude, first.latitude))
            )
            if (includeFinishMarker && markerSource.size >= 2) {
                val last = markerSource.last()
                endMarkers.add(
                    Feature.fromGeometry(Point.fromLngLat(last.longitude, last.latitude))
                )
            }
        }

        val cameraTarget = when {
            highlightedRunPoints.size >= 2 -> highlightedRunPoints
            trimPreviewWindow != null -> sortedPoints
            activePoints.isNotEmpty() -> activePoints
            else -> sortedPoints
        }

        return BuiltSkiMapLayers(
            trimmedCollection = FeatureCollection.fromFeatures(trimmedFeatures),
            connectorCollection = FeatureCollection.fromFeatures(connectorFeatures),
            liftCollection = FeatureCollection.fromFeatures(liftFeatures),
            skinningCollection = FeatureCollection.fromFeatures(skinningFeatures),
            dimmedSkiCollection = FeatureCollection.fromFeatures(dimmedSkiFeatures),
            activeSkiCollection = FeatureCollection.fromFeatures(activeSkiFeatures),
            startMarkerCollection = FeatureCollection.fromFeatures(startMarkers),
            endMarkerCollection = FeatureCollection.fromFeatures(endMarkers),
            cameraTargetPoints = cameraTarget
        )
    }

    private fun appendSpeedColoredSubSegments(
        points: List<TrackPoint>,
        stride: Int,
        peakReferenceMps: Float,
        outFeatures: MutableList<Feature>
    ) {
        var idx = 0
        while (idx < points.size - 1) {
            val nextIdx = min(idx + stride, points.size - 1)
            val subList = points.subList(idx, nextIdx + 1)
            var speedSum = 0f
            for (pt in subList) {
                speedSum += pt.speedMps.coerceAtLeast(0f)
            }
            val avgSpeed = speedSum / subList.size.toFloat()
            val hexColor = SpeedColorInterpolator.colorHexForSpeed(avgSpeed, peakReferenceMps)
            val feature = Feature.fromGeometry(toLineString(subList)).apply {
                addStringProperty(PROP_COLOR, hexColor)
            }
            outFeatures.add(feature)
            idx = nextIdx
        }
    }

    private fun downsamplePreservingEndpoints(
        points: List<TrackPoint>,
        stride: Int
    ): List<TrackPoint> {
        if (stride <= 1 || points.size <= 2) return points
        val out = ArrayList<TrackPoint>((points.size / stride) + 2)
        var i = 0
        while (i < points.lastIndex) {
            out.add(points[i])
            i += stride
        }
        out.add(points.last())
        return out
    }

    private fun isSortedByTime(points: List<TrackPoint>): Boolean {
        for (i in 1 until points.size) {
            if (points[i].timestampEpochMs < points[i - 1].timestampEpochMs) return false
        }
        return true
    }

    /**
     * Slices points within `[startMs..endMs]` and extends by 1 adjacent point if needed so adjacent
     * segments connect edge-to-edge without visual 1-second pixel gaps.
     */
    internal fun slicePointsWithBoundaryBridge(
        sortedPoints: List<TrackPoint>,
        startMs: Long,
        endMs: Long
    ): List<TrackPoint> {
        if (sortedPoints.isEmpty() || startMs > endMs) return emptyList()
        var low = 0
        var high = sortedPoints.size - 1
        var firstIdx = sortedPoints.size
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (sortedPoints[mid].timestampEpochMs >= startMs) {
                firstIdx = mid
                high = mid - 1
            } else {
                low = mid + 1
            }
        }
        if (firstIdx >= sortedPoints.size) return emptyList()

        low = firstIdx
        high = sortedPoints.size - 1
        var lastIdx = firstIdx - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (sortedPoints[mid].timestampEpochMs <= endMs) {
                lastIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (lastIdx < firstIdx) return emptyList()

        // Bridge up to 5 seconds across segment transition boundary
        val bridgedLast = if (lastIdx + 1 < sortedPoints.size &&
            sortedPoints[lastIdx + 1].timestampEpochMs - sortedPoints[lastIdx].timestampEpochMs <= 5_000L
        ) {
            lastIdx + 1
        } else {
            lastIdx
        }
        return sortedPoints.subList(firstIdx, bridgedLast + 1)
    }

    private fun toLineString(points: List<TrackPoint>): LineString {
        val coords = ArrayList<Point>(points.size)
        for (pt in points) {
            coords.add(Point.fromLngLat(pt.longitude, pt.latitude))
        }
        return LineString.fromLngLats(coords)
    }
}
