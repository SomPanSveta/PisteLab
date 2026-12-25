package app.pistelab.android.ui.history

import androidx.compose.runtime.Immutable
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.ui.map.SpeedColorInterpolator
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

@Immutable
data class NormalizedSilhouettePoint(
    val x: Float,
    val y: Float
)

@Immutable
data class NormalizedSilhouetteSegment(
    val start: NormalizedSilhouettePoint,
    val end: NormalizedSilhouettePoint,
    val colorHex: String
)

@Immutable
data class TrackSilhouetteUi(
    val vertices: List<NormalizedSilhouettePoint>,
    val segments: List<NormalizedSilhouetteSegment>,
    val mapViewport: HistoryMapViewportSpec? = null,
    val mapAlignedVertices: List<NormalizedSilhouettePoint> = emptyList(),
    val mapAlignedSegments: List<NormalizedSilhouetteSegment> = emptyList()
)

/**
 * Pure-Kotlin generator for Strava/Slopes-style speed-gradient GPS track silhouettes on
 * [HistoryScreen] cards (downsampled to at most [maxPoints] vertices with `cos(meanLatitude)`
 * aspect-ratio preservation and zero MapLibre overhead).
 */
object TrackSilhouetteBuilder {

    const val DEFAULT_MAX_POINTS = 60
    private const val MAX_CACHED_SILHOUETTES = 256

    private data class SilhouetteUiCacheKey(
        val sessionId: String,
        val sampleCount: Int,
        val trimStartTimeMs: Long?,
        val trimEndTimeMs: Long?,
        val maxSpeedBits: Int,
        val maxPoints: Int,
        val firstLatBits: Long,
        val firstLonBits: Long,
        val lastLatBits: Long,
        val lastLonBits: Long
    )

    private val silhouetteUiCache = ConcurrentHashMap<SilhouetteUiCacheKey, TrackSilhouetteUi>(64)

    /**
     * Returns a memoized [TrackSilhouetteUi] keyed by [sessionId], sample count, and trim bounds
     * so revisiting `HistoryScreen` or toggling list filters reuses precomputed normalized polylines
     * and Web Mercator tile viewports in 0 ms.
     */
    fun getOrBuild(
        sessionId: String,
        trimStartTimeMs: Long?,
        trimEndTimeMs: Long?,
        samples: List<SessionSilhouetteSample>,
        referenceMaxSpeedMps: Float = 0f,
        maxPoints: Int = DEFAULT_MAX_POINTS
    ): TrackSilhouetteUi? {
        if (samples.size < 2) return null
        val first = samples.first()
        val last = samples.last()
        val key = SilhouetteUiCacheKey(
            sessionId = sessionId,
            sampleCount = samples.size,
            trimStartTimeMs = trimStartTimeMs,
            trimEndTimeMs = trimEndTimeMs,
            maxSpeedBits = referenceMaxSpeedMps.toRawBits(),
            maxPoints = maxPoints,
            firstLatBits = first.latitude.toRawBits(),
            firstLonBits = first.longitude.toRawBits(),
            lastLatBits = last.latitude.toRawBits(),
            lastLonBits = last.longitude.toRawBits()
        )
        silhouetteUiCache[key]?.let { return it }

        val built = build(
            samples = samples,
            referenceMaxSpeedMps = referenceMaxSpeedMps,
            maxPoints = maxPoints
        ) ?: return null

        if (silhouetteUiCache.size >= MAX_CACHED_SILHOUETTES) {
            silhouetteUiCache.clear()
        }
        silhouetteUiCache[key] = built
        return built
    }

    fun build(
        samples: List<SessionSilhouetteSample>,
        referenceMaxSpeedMps: Float = 0f,
        maxPoints: Int = DEFAULT_MAX_POINTS
    ): TrackSilhouetteUi? {
        if (samples.size < 2) return null

        val cappedMax = maxPoints.coerceAtLeast(4)
        val reduced = downsamplePreservingExtrema(samples, cappedMax)
        if (reduced.size < 2) return null

        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        var observedMaxSpeed = referenceMaxSpeedMps

        for (pt in reduced) {
            if (pt.latitude < minLat) minLat = pt.latitude
            if (pt.latitude > maxLat) maxLat = pt.latitude
            if (pt.longitude < minLon) minLon = pt.longitude
            if (pt.longitude > maxLon) maxLon = pt.longitude
            if (pt.speedMps > observedMaxSpeed) observedMaxSpeed = pt.speedMps
        }

        val meanLatRad = Math.toRadians((minLat + maxLat) * 0.5)
        val lonScale = cos(meanLatRad).coerceAtLeast(0.15)

        val projectedX = DoubleArray(reduced.size)
        val projectedY = DoubleArray(reduced.size)
        for (i in reduced.indices) {
            projectedX[i] = (reduced[i].longitude - minLon) * lonScale
            projectedY[i] = maxLat - reduced[i].latitude
        }

        val widthSpan = (maxLon - minLon) * lonScale
        val heightSpan = maxLat - minLat
        val maxSpan = max(widthSpan, heightSpan)

        val vertices = ArrayList<NormalizedSilhouettePoint>(reduced.size)
        if (maxSpan < 1e-7) {
            for (i in reduced.indices) {
                vertices.add(NormalizedSilhouettePoint(0.5f, 0.5f))
            }
        } else {
            val offsetX = ((maxSpan - widthSpan) * 0.5) / maxSpan
            val offsetY = ((maxSpan - heightSpan) * 0.5) / maxSpan
            for (i in reduced.indices) {
                val nx = (offsetX + projectedX[i] / maxSpan).toFloat().coerceIn(0f, 1f)
                val ny = (offsetY + projectedY[i] / maxSpan).toFloat().coerceIn(0f, 1f)
                vertices.add(NormalizedSilhouettePoint(nx, ny))
            }
        }

        val peakRef = max(observedMaxSpeed, 12f)
        val segments = ArrayList<NormalizedSilhouetteSegment>(vertices.size - 1)
        for (i in 0 until vertices.size - 1) {
            val avgSpeed = ((reduced[i].speedMps + reduced[i + 1].speedMps) * 0.5f).coerceAtLeast(0f)
            val colorHex = SpeedColorInterpolator.colorHexForSpeed(avgSpeed, peakRef)
            segments.add(
                NormalizedSilhouetteSegment(
                    start = vertices[i],
                    end = vertices[i + 1],
                    colorHex = colorHex
                )
            )
        }

        val mapViewport = HistoryMapThumbnailMath.computeViewport(reduced)
        val mapAlignedVertices = if (mapViewport != null) {
            HistoryMapThumbnailMath.projectToViewport(reduced, mapViewport)
        } else {
            emptyList()
        }
        val mapAlignedSegments = if (mapAlignedVertices.size >= 2) {
            val aligned = ArrayList<NormalizedSilhouetteSegment>(mapAlignedVertices.size - 1)
            for (i in 0 until mapAlignedVertices.size - 1) {
                val colorHex = segments.getOrNull(i)?.colorHex
                    ?: SpeedColorInterpolator.colorHexForSpeed(
                        ((reduced[i].speedMps + reduced[i + 1].speedMps) * 0.5f).coerceAtLeast(0f),
                        peakRef
                    )
                aligned.add(
                    NormalizedSilhouetteSegment(
                        start = mapAlignedVertices[i],
                        end = mapAlignedVertices[i + 1],
                        colorHex = colorHex
                    )
                )
            }
            aligned
        } else {
            emptyList()
        }

        return TrackSilhouetteUi(
            vertices = vertices,
            segments = segments,
            mapViewport = mapViewport,
            mapAlignedVertices = mapAlignedVertices,
            mapAlignedSegments = mapAlignedSegments
        )
    }

    private fun downsamplePreservingExtrema(
        samples: List<SessionSilhouetteSample>,
        maxPoints: Int
    ): List<SessionSilhouetteSample> {
        if (samples.size <= maxPoints) return samples

        var northIdx = 0
        var southIdx = 0
        var eastIdx = 0
        var westIdx = 0
        for (i in samples.indices) {
            val s = samples[i]
            if (s.latitude > samples[northIdx].latitude) northIdx = i
            if (s.latitude < samples[southIdx].latitude) southIdx = i
            if (s.longitude > samples[eastIdx].longitude) eastIdx = i
            if (s.longitude < samples[westIdx].longitude) westIdx = i
        }
        val mustKeep = setOf(0, samples.lastIndex, northIdx, southIdx, eastIdx, westIdx)
        val interiorSlots = (maxPoints - mustKeep.size).coerceAtLeast(2)
        val step = samples.lastIndex.toDouble() / (interiorSlots + 1).toDouble()

        val selectedIndices = sortedSetOf<Int>()
        selectedIndices.addAll(mustKeep)
        for (k in 1..interiorSlots) {
            val idx = (k * step).toInt().coerceIn(0, samples.lastIndex)
            if (selectedIndices.size < maxPoints) {
                selectedIndices.add(idx)
            }
        }

        val out = ArrayList<SessionSilhouetteSample>(min(selectedIndices.size, maxPoints))
        for (idx in selectedIndices) {
            out.add(samples[idx])
        }
        return out
    }
}
