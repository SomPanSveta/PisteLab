package app.pistelab.android.ui.history

import androidx.compose.runtime.Immutable
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sinh
import kotlin.math.tan

@Immutable
data class HistoryMapTileCoord(
    val z: Int,
    val x: Int,
    val y: Int,
    val destLeftNorm: Float,
    val destTopNorm: Float,
    val destRightNorm: Float,
    val destBottomNorm: Float
)

@Immutable
data class HistoryMapViewportSpec(
    val zoom: Int,
    val minWx: Double,
    val maxWx: Double,
    val minWy: Double,
    val maxWy: Double,
    val aspectRatio: Float,
    val tiles: List<HistoryMapTileCoord>
) {
    private val coordinateKeySuffix: String = String.format(
        Locale.US,
        "z%d_%.6f_%.6f_%.6f_%.6f",
        zoom,
        minWx,
        minWy,
        maxWx,
        maxWy
    )
    private val lightCacheKey: String = "light_$coordinateKeySuffix"
    private val darkCacheKey: String = "dark_$coordinateKeySuffix"

    fun cacheKey(isDarkTheme: Boolean): String =
        if (isDarkTheme) darkCacheKey else lightCacheKey
}

/**
 * Pure-Kotlin Web Mercator (`EPSG:3857`) bounding-box, zoom, tile-grid, and track projection math
 * for static basemap thumbnails on `HistoryScreen` cards.
 *
 * Guarantees exact pixel alignment between stitched raster map tiles and the overlaid GPS track
 * polyline while capping tile count per thumbnail to keep list scrolling smooth and lightweight.
 */
object HistoryMapThumbnailMath {

    const val DEFAULT_THUMBNAIL_WIDTH_PX = 288
    const val DEFAULT_THUMBNAIL_HEIGHT_PX = 210
    const val DEFAULT_PADDING_FRACTION = 0.16f
    const val TILE_SIZE_PX = 256.0
    const val MIN_ZOOM = 8
    const val MAX_ZOOM = 15
    const val MAX_TILES_PER_THUMBNAIL = 9

    private const val MAX_MERCATOR_LAT = 85.05112878
    // Minimum world span (~750 m at 48°N) so very short/stationary tracks show useful map context.
    private const val MIN_MERCATOR_SPAN = 2.2e-5

    fun lonToMercatorX(lonDeg: Double): Double =
        ((lonDeg.coerceIn(-180.0, 180.0) + 180.0) / 360.0).coerceIn(0.0, 1.0)

    fun latToMercatorY(latDeg: Double): Double {
        val clampedLat = latDeg.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val latRad = Math.toRadians(clampedLat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) * 0.5
        return y.coerceIn(0.0, 1.0)
    }

    fun mercatorXToLon(wx: Double): Double =
        (wx.coerceIn(0.0, 1.0) * 360.0 - 180.0).coerceIn(-180.0, 180.0)

    fun mercatorYToLat(wy: Double): Double {
        val n = PI * (1.0 - 2.0 * wy.coerceIn(0.0, 1.0))
        return Math.toDegrees(atan(sinh(n))).coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
    }

    fun viewportToGeoBoundingBox(viewport: HistoryMapViewportSpec): GeoBoundingBox {
        return GeoBoundingBox(
            minLat = mercatorYToLat(viewport.maxWy),
            maxLat = mercatorYToLat(viewport.minWy),
            minLon = mercatorXToLon(viewport.minWx),
            maxLon = mercatorXToLon(viewport.maxWx)
        )
    }

    fun computeViewport(
        samples: List<SessionSilhouetteSample>,
        targetWidthPx: Int = DEFAULT_THUMBNAIL_WIDTH_PX,
        targetHeightPx: Int = DEFAULT_THUMBNAIL_HEIGHT_PX,
        paddingFraction: Float = DEFAULT_PADDING_FRACTION
    ): HistoryMapViewportSpec? {
        if (samples.isEmpty()) return null

        val safeWidth = targetWidthPx.coerceAtLeast(32).toDouble()
        val safeHeight = targetHeightPx.coerceAtLeast(32).toDouble()
        val aspectRatio = safeWidth / safeHeight

        var minWx = Double.POSITIVE_INFINITY
        var maxWx = Double.NEGATIVE_INFINITY
        var minWy = Double.POSITIVE_INFINITY
        var maxWy = Double.NEGATIVE_INFINITY
        var validCount = 0

        for (pt in samples) {
            if (!pt.latitude.isFinite() || !pt.longitude.isFinite()) continue
            val wx = lonToMercatorX(pt.longitude)
            val wy = latToMercatorY(pt.latitude)
            if (wx < minWx) minWx = wx
            if (wx > maxWx) maxWx = wx
            if (wy < minWy) minWy = wy
            if (wy > maxWy) maxWy = wy
            validCount++
        }
        if (validCount == 0) return null

        val rawSpanWx = max(maxWx - minWx, MIN_MERCATOR_SPAN)
        val rawSpanWy = max(maxWy - minWy, MIN_MERCATOR_SPAN)

        val pad = paddingFraction.coerceIn(0.05f, 0.35f).toDouble()
        val padMultiplier = 1.0 / (1.0 - 2.0 * pad)
        val paddedSpanWx = rawSpanWx * padMultiplier
        val paddedSpanWy = rawSpanWy * padMultiplier

        val viewSpanWx: Double
        val viewSpanWy: Double
        if (paddedSpanWx / paddedSpanWy >= aspectRatio) {
            viewSpanWx = paddedSpanWx
            viewSpanWy = paddedSpanWx / aspectRatio
        } else {
            viewSpanWy = paddedSpanWy
            viewSpanWx = paddedSpanWy * aspectRatio
        }

        val clampedSpanWx = viewSpanWx.coerceAtMost(1.0)
        val clampedSpanWy = viewSpanWy.coerceAtMost(1.0)

        val centerWx = ((minWx + maxWx) * 0.5).coerceIn(clampedSpanWx * 0.5, 1.0 - clampedSpanWx * 0.5)
        val centerWy = ((minWy + maxWy) * 0.5).coerceIn(clampedSpanWy * 0.5, 1.0 - clampedSpanWy * 0.5)

        val viewMinWx = (centerWx - clampedSpanWx * 0.5).coerceIn(0.0, 1.0)
        val viewMaxWx = (centerWx + clampedSpanWx * 0.5).coerceIn(0.0, 1.0)
        val viewMinWy = (centerWy - clampedSpanWy * 0.5).coerceIn(0.0, 1.0)
        val viewMaxWy = (centerWy + clampedSpanWy * 0.5).coerceIn(0.0, 1.0)

        val effectiveSpanWx = max(viewMaxWx - viewMinWx, 1e-9)
        val effectiveSpanWy = max(viewMaxWy - viewMinWy, 1e-9)

        // Pick zoom where raster resolution is close to targetWidthPx, then cap total tiles <= 9
        val idealZoom = log2(safeWidth / (effectiveSpanWx * TILE_SIZE_PX))
        var zoom = ceil(idealZoom).toInt().coerceIn(MIN_ZOOM, MAX_ZOOM)
        while (zoom > MIN_ZOOM && countOverlappingTiles(zoom, viewMinWx, viewMaxWx, viewMinWy, viewMaxWy) > MAX_TILES_PER_THUMBNAIL) {
            zoom -= 1
        }

        val tiles = buildTileGrid(
            zoom = zoom,
            viewMinWx = viewMinWx,
            viewMaxWx = viewMaxWx,
            viewMinWy = viewMinWy,
            viewMaxWy = viewMaxWy,
            effectiveSpanWx = effectiveSpanWx,
            effectiveSpanWy = effectiveSpanWy
        )

        return HistoryMapViewportSpec(
            zoom = zoom,
            minWx = viewMinWx,
            maxWx = viewMaxWx,
            minWy = viewMinWy,
            maxWy = viewMaxWy,
            aspectRatio = aspectRatio.toFloat(),
            tiles = tiles
        )
    }

    fun projectToViewport(
        samples: List<SessionSilhouetteSample>,
        viewport: HistoryMapViewportSpec
    ): List<NormalizedSilhouettePoint> {
        val spanWx = max(viewport.maxWx - viewport.minWx, 1e-9)
        val spanWy = max(viewport.maxWy - viewport.minWy, 1e-9)
        val out = ArrayList<NormalizedSilhouettePoint>(samples.size)
        for (pt in samples) {
            if (!pt.latitude.isFinite() || !pt.longitude.isFinite()) continue
            val wx = lonToMercatorX(pt.longitude)
            val wy = latToMercatorY(pt.latitude)
            val nx = ((wx - viewport.minWx) / spanWx).toFloat().coerceIn(0f, 1f)
            val ny = ((wy - viewport.minWy) / spanWy).toFloat().coerceIn(0f, 1f)
            out.add(NormalizedSilhouettePoint(x = nx, y = ny))
        }
        return out
    }

    private fun countOverlappingTiles(
        zoom: Int,
        viewMinWx: Double,
        viewMaxWx: Double,
        viewMinWy: Double,
        viewMaxWy: Double
    ): Int {
        val n = 1 shl zoom
        val minTx = floor(viewMinWx * n).toInt().coerceIn(0, n - 1)
        val maxTx = floor((viewMaxWx * n) - 1e-9).toInt().coerceIn(minTx, n - 1)
        val minTy = floor(viewMinWy * n).toInt().coerceIn(0, n - 1)
        val maxTy = floor((viewMaxWy * n) - 1e-9).toInt().coerceIn(minTy, n - 1)
        return (maxTx - minTx + 1) * (maxTy - minTy + 1)
    }

    private fun buildTileGrid(
        zoom: Int,
        viewMinWx: Double,
        viewMaxWx: Double,
        viewMinWy: Double,
        viewMaxWy: Double,
        effectiveSpanWx: Double,
        effectiveSpanWy: Double
    ): List<HistoryMapTileCoord> {
        val n = 1 shl zoom
        val nDouble = n.toDouble()
        val minTx = floor(viewMinWx * nDouble).toInt().coerceIn(0, n - 1)
        val maxTx = floor((viewMaxWx * nDouble) - 1e-9).toInt().coerceIn(minTx, n - 1)
        val minTy = floor(viewMinWy * nDouble).toInt().coerceIn(0, n - 1)
        val maxTy = floor((viewMaxWy * nDouble) - 1e-9).toInt().coerceIn(minTy, n - 1)

        val list = ArrayList<HistoryMapTileCoord>((maxTx - minTx + 1) * (maxTy - minTy + 1))
        for (ty in minTy..maxTy) {
            val tileMinWy = ty.toDouble() / nDouble
            val tileMaxWy = (ty + 1).toDouble() / nDouble
            val topNorm = ((tileMinWy - viewMinWy) / effectiveSpanWy).toFloat()
            val bottomNorm = ((tileMaxWy - viewMinWy) / effectiveSpanWy).toFloat()

            for (tx in minTx..maxTx) {
                val tileMinWx = tx.toDouble() / nDouble
                val tileMaxWx = (tx + 1).toDouble() / nDouble
                val leftNorm = ((tileMinWx - viewMinWx) / effectiveSpanWx).toFloat()
                val rightNorm = ((tileMaxWx - viewMinWx) / effectiveSpanWx).toFloat()

                list.add(
                    HistoryMapTileCoord(
                        z = zoom,
                        x = min(max(tx, 0), n - 1),
                        y = min(max(ty, 0), n - 1),
                        destLeftNorm = leftNorm,
                        destTopNorm = topNorm,
                        destRightNorm = rightNorm,
                        destBottomNorm = bottomNorm
                    )
                )
            }
        }
        return list
    }
}
