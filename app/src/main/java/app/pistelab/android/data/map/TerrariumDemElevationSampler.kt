package app.pistelab.android.data.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.pistelab.android.domain.engine.DemElevationLookup
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.model.TrackPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sinh
import kotlin.math.tan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches and caches AWS Terrain Tiles (Mapzen Terrarium PNG format:
 * `https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png`) for the few tiles
 * covering a ski session's bounding box (`zoom = 13..14`, max 16 tiles — zero bulk downloading)
 * and builds an in-memory 4-pixel bilinearly interpolated [DemElevationLookup] for post-processing.
 *
 * Decoding formula: `h_meters = (R * 256.0 + G + B / 256.0) - 32768.0`.
 * Fails silently (`null`) when offline or if a tile is unreachable.
 */
@Singleton
class TerrariumDemElevationSampler @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    baseOkHttpClient: OkHttpClient
) {

    private val demHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val persistentDir: File by lazy {
        File(appContext.noBackupFilesDir, CACHE_DIR_NAME).apply { mkdirs() }
    }

    private val legacyCacheDir: File by lazy {
        File(appContext.cacheDir, CACHE_DIR_NAME)
    }

    /**
     * Checks on disk (zero network I/O) whether cached Terrarium DEM tiles already cover at least
     * a sample of the session's coordinates.
     */
    fun hasCachedCoverageForPoints(points: List<TrackPoint>): Boolean {
        if (points.isEmpty()) return false
        val zoom = selectZoomForPoints(points)
        val probeIndices = intArrayOf(0, points.size / 2, points.lastIndex)
        for (idx in probeIndices) {
            val pt = points[idx]
            val (tx, ty) = latLonToTileXY(pt.latitude, pt.longitude, zoom)
            if (findExistingTileFile(zoom, tx, ty) != null) {
                return true
            }
        }
        return false
    }

    /**
     * Pre-fetches and caches raw Mapzen Terrarium DEM PNG tiles covering [bbox] onto disk
     * on `Dispatchers.IO` (skipping `Bitmap` decoding) so offline post-session DEM ground
     * anchoring succeeds regardless of whether [selectZoomForPoints] picks zoom 13 or 14.
     *
     * @return Count of tiles ready on disk (valid cached + newly fetched).
     */
    suspend fun prefetchTilesForBoundingBox(
        bbox: GeoBoundingBox,
        zoomLevels: IntArray = intArrayOf(ZOOM_WIDE_AREA, ZOOM_COMPACT_RESORT),
        maxTiles: Int = MAX_PREFETCH_TILES_PER_RESORT
    ): Int = withContext(Dispatchers.IO) {
        val clampedMinLat = bbox.minLat.coerceIn(MIN_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val clampedMaxLat = bbox.maxLat.coerceIn(MIN_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val clampedMinLon = bbox.minLon.coerceIn(-180.0, 180.0)
        val clampedMaxLon = bbox.maxLon.coerceIn(-180.0, 180.0)
        if (clampedMinLat >= clampedMaxLat || clampedMinLon >= clampedMaxLon) return@withContext 0

        var readyCount = 0
        var totalVisited = 0
        val nowMs = System.currentTimeMillis()
        val missingTiles = ArrayList<Triple<Int, Int, Int>>()

        outer@ for (zoom in zoomLevels) {
            val (x0, y0) = latLonToTileXY(clampedMaxLat, clampedMinLon, zoom)
            val (x1, y1) = latLonToTileXY(clampedMinLat, clampedMaxLon, zoom)
            val minX = min(x0, x1)
            val maxX = kotlin.math.max(x0, x1)
            val minY = min(y0, y1)
            val maxY = kotlin.math.max(y0, y1)

            for (tx in minX..maxX) {
                for (ty in minY..maxY) {
                    if (totalVisited >= maxTiles) break@outer
                    totalVisited++
                    val existing = findExistingTileFile(zoom, tx, ty)
                    if (existing != null &&
                        existing.length() > 64L &&
                        nowMs - existing.lastModified() <= MAX_TILE_CACHE_AGE_MS
                    ) {
                        readyCount++
                    } else {
                        missingTiles.add(Triple(zoom, tx, ty))
                    }
                }
            }
        }

        if (missingTiles.isNotEmpty()) {
            val semaphore = Semaphore(DEM_DOWNLOAD_CONCURRENCY)
            val fetchedCount = coroutineScope {
                missingTiles.map { (zoom, tx, ty) ->
                    async {
                        semaphore.withPermit {
                            val downloaded = fetchTilePngBytes(zoom, tx, ty)
                            downloaded != null && writeTileAtomically(zoom, tx, ty, downloaded)
                        }
                    }
                }.awaitAll().count { it }
            }
            readyCount += fetchedCount
        }
        readyCount
    }

    /**
     * Prefetches/loads the few Terrarium DEM tiles touched by [points] on `Dispatchers.IO`,
     * decodes their `256x256` RGB grids once, and returns a pure lock-free [DemElevationLookup]
     * suitable for fast `Dispatchers.Default` post-processing (`null` if offline / unavailable).
     */
    suspend fun prepareLookupForPoints(
        points: List<TrackPoint>,
        networkTimeoutMs: Long = DEFAULT_SESSION_NETWORK_TIMEOUT_MS
    ): DemElevationLookup? =
        withContext(Dispatchers.IO) {
            if (points.isEmpty()) return@withContext null

            val zoom = selectZoomForPoints(points)
            val neededTiles = LinkedHashSet<Long>()
            val stride = (points.size / 600).coerceAtLeast(1)
            var idx = 0
            while (idx < points.size && neededTiles.size < MAX_TILES_PER_SESSION) {
                val pt = points[idx]
                if (pt.latitude.isFinite() && pt.longitude.isFinite() &&
                    pt.latitude in MIN_MERCATOR_LAT..MAX_MERCATOR_LAT
                ) {
                    val (tx, ty) = latLonToTileXY(pt.latitude, pt.longitude, zoom)
                    neededTiles.add(packTileKey(zoom, tx, ty))
                }
                idx += stride
            }
            if (neededTiles.isEmpty()) return@withContext null

            val decodedTiles = HashMap<Long, IntArray>(neededTiles.size * 2)
            val missingNetworkTiles = ArrayList<Long>()
            val nowMs = System.currentTimeMillis()

            // Pass 1: Load all already-cached disk tiles immediately (0 network latency)
            for (packedKey in neededTiles) {
                val tx = unpackTileX(packedKey)
                val ty = unpackTileY(packedKey)
                val cachedFile = findExistingTileFile(zoom, tx, ty)
                if (cachedFile != null &&
                    cachedFile.length() > 64L &&
                    nowMs - cachedFile.lastModified() <= MAX_TILE_CACHE_AGE_MS
                ) {
                    val bytes = runCatching { cachedFile.readBytes() }.getOrNull()
                    val pixels = bytes?.let(::decodePngToArgbGrid)
                    if (pixels != null) {
                        decodedTiles[packedKey] = pixels
                        continue
                    }
                }
                missingNetworkTiles.add(packedKey)
            }

            // Pass 2: Fetch any uncached tiles concurrently (max 4 in-flight) under an overall
            // wall-clock budget so slow mountain reception finishes ~4x faster without stalling.
            if (missingNetworkTiles.isNotEmpty() && networkTimeoutMs > 0L) {
                val semaphore = Semaphore(DEM_DOWNLOAD_CONCURRENCY)
                val fetchedResults = withTimeoutOrNull(networkTimeoutMs) {
                    coroutineScope {
                        missingNetworkTiles.map { packedKey ->
                            async {
                                semaphore.withPermit {
                                    val tx = unpackTileX(packedKey)
                                    val ty = unpackTileY(packedKey)
                                    val downloaded = fetchTilePngBytes(zoom, tx, ty) ?: return@withPermit null
                                    writeTileAtomically(zoom, tx, ty, downloaded)
                                    val pixels = decodePngToArgbGrid(downloaded) ?: return@withPermit null
                                    packedKey to pixels
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                }.orEmpty()
                for ((packedKey, pixels) in fetchedResults) {
                    decodedTiles[packedKey] = pixels
                }
            }

            if (decodedTiles.isEmpty()) {
                null
            } else {
                createInMemoryLookup(zoom = zoom, tilePixelsByKey = decodedTiles)
            }
        }

    private fun writeTileAtomically(zoom: Int, tileX: Int, tileY: Int, bytes: ByteArray): Boolean {
        return runCatching {
            persistentDir.mkdirs()
            val target = persistentTileFile(zoom, tileX, tileY)
            val tmp = File(persistentDir, "${zoom}_${tileX}_${tileY}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    private fun findExistingTileFile(zoom: Int, tileX: Int, tileY: Int): File? {
        val primary = persistentTileFile(zoom, tileX, tileY)
        if (primary.isFile) return primary
        val legacy = File(legacyCacheDir, "terrarium_${zoom}_${tileX}_${tileY}.png")
        return if (legacy.isFile) legacy else null
    }

    private fun persistentTileFile(zoom: Int, tileX: Int, tileY: Int): File =
        File(persistentDir, "terrarium_${zoom}_${tileX}_${tileY}.png")

    private fun fetchTilePngBytes(zoom: Int, tileX: Int, tileY: Int): ByteArray? {
        val url = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$zoom/$tileX/$tileY.png"
        val request = Request.Builder()
            .url(url)
            .get()
            .build()
        return runCatching {
            demHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bytes = response.body?.bytes() ?: return@use null
                bytes.takeIf { it.size in 64..MAX_SINGLE_TILE_BYTES }
            }
        }.getOrNull()
    }

    private fun decodePngToArgbGrid(pngBytes: ByteArray): IntArray? {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bitmap = runCatching {
            BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size, opts)
        }.getOrNull() ?: return null

        return try {
            if (bitmap.width != TILE_SIZE_PX || bitmap.height != TILE_SIZE_PX) {
                null
            } else {
                val pixels = IntArray(TILE_SIZE_PX * TILE_SIZE_PX)
                bitmap.getPixels(pixels, 0, TILE_SIZE_PX, 0, 0, TILE_SIZE_PX, TILE_SIZE_PX)
                pixels
            }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val CACHE_DIR_NAME = "terrarium_dem_tiles"
        private const val DEM_DOWNLOAD_CONCURRENCY = 4
        internal const val TILE_SIZE_PX = 256
        private const val ZOOM_COMPACT_RESORT = 14
        private const val ZOOM_WIDE_AREA = 13
        private const val MAX_TILES_PER_SESSION = 16
        private const val MAX_PREFETCH_TILES_PER_RESORT = 64
        private const val DEFAULT_SESSION_NETWORK_TIMEOUT_MS = 12_000L
        private const val MAX_SINGLE_TILE_BYTES = 512 * 1024
        private const val MAX_TILE_CACHE_AGE_MS = 90L * 24L * 3600L * 1000L
        private const val MIN_MERCATOR_LAT = -85.0511
        private const val MAX_MERCATOR_LAT = 85.0511

        internal fun selectZoomForPoints(points: List<TrackPoint>): Int {
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            val step = (points.size / 200).coerceAtLeast(1)
            var i = 0
            while (i < points.size) {
                val p = points[i]
                if (p.latitude < minLat) minLat = p.latitude
                if (p.latitude > maxLat) maxLat = p.latitude
                if (p.longitude < minLon) minLon = p.longitude
                if (p.longitude > maxLon) maxLon = p.longitude
                i += step
            }
            if (!minLat.isFinite() || !maxLat.isFinite()) return ZOOM_WIDE_AREA
            val (x0, y0) = latLonToTileXY(maxLat, minLon, ZOOM_COMPACT_RESORT)
            val (x1, y1) = latLonToTileXY(minLat, maxLon, ZOOM_COMPACT_RESORT)
            val spanX = kotlin.math.abs(x1 - x0) + 1
            val spanY = kotlin.math.abs(y1 - y0) + 1
            return if (spanX.toLong() * spanY.toLong() <= 12L) {
                ZOOM_COMPACT_RESORT
            } else {
                ZOOM_WIDE_AREA
            }
        }

        /**
         * Decodes a single ARGB pixel from an AWS Mapzen Terrarium tile into meters above MSL:
         * `h = (R * 256.0 + G + B / 256.0) - 32768.0`.
         */
        internal fun decodeTerrariumPixelMeters(argb: Int): Double {
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            return (r * 256.0 + g.toDouble() + b / 256.0) - 32768.0
        }

        /**
         * Creates a pure thread-safe bilinear [DemElevationLookup] over pre-decoded `256x256`
         * ARGB Terrarium tiles (also usable directly in JVM unit tests without Android Bitmaps).
         */
        internal fun createInMemoryLookup(
            zoom: Int,
            tilePixelsByKey: Map<Long, IntArray>
        ): DemElevationLookup {
            val nTiles = 1 shl zoom
            val worldPixels = nTiles.toDouble() * TILE_SIZE_PX.toDouble()

            return DemElevationLookup { latDeg, lonDeg ->
                if (!latDeg.isFinite() || !lonDeg.isFinite() ||
                    latDeg !in MIN_MERCATOR_LAT..MAX_MERCATOR_LAT
                ) {
                    return@DemElevationLookup null
                }

                var normLon = lonDeg % 360.0
                if (normLon > 180.0) normLon -= 360.0
                if (normLon < -180.0) normLon += 360.0

                val latRad = Math.toRadians(latDeg)
                val uNorm = (normLon + 180.0) / 360.0
                val vNorm = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) * 0.5

                // Pixel centers lie at +0.5 within each pixel cell
                val globalPx = uNorm * worldPixels - 0.5
                val globalPy = vNorm * worldPixels - 0.5

                val x0 = floor(globalPx).toInt()
                val y0 = floor(globalPy).toInt()
                val fx = (globalPx - x0.toDouble()).coerceIn(0.0, 1.0)
                val fy = (globalPy - y0.toDouble()).coerceIn(0.0, 1.0)

                val h00 = sampleGlobalPixel(zoom, nTiles, tilePixelsByKey, x0, y0)
                    ?: return@DemElevationLookup null
                val h10 = sampleGlobalPixel(zoom, nTiles, tilePixelsByKey, x0 + 1, y0) ?: h00
                val h01 = sampleGlobalPixel(zoom, nTiles, tilePixelsByKey, x0, y0 + 1) ?: h00
                val h11 = sampleGlobalPixel(zoom, nTiles, tilePixelsByKey, x0 + 1, y0 + 1)
                    ?: (0.5 * (h10 + h01))

                val top = h00 * (1.0 - fx) + h10 * fx
                val bottom = h01 * (1.0 - fx) + h11 * fx
                val hMeters = top * (1.0 - fy) + bottom * fy
                hMeters.takeIf { it in -500.0..9_000.0 }
            }
        }

        private fun sampleGlobalPixel(
            zoom: Int,
            nTiles: Int,
            tilePixelsByKey: Map<Long, IntArray>,
            globalX: Int,
            globalY: Int
        ): Double? {
            val totalPx = nTiles * TILE_SIZE_PX
            val wrappedX = ((globalX % totalPx) + totalPx) % totalPx
            val clampedY = globalY.coerceIn(0, totalPx - 1)

            val tileX = wrappedX / TILE_SIZE_PX
            val tileY = clampedY / TILE_SIZE_PX
            val localX = wrappedX % TILE_SIZE_PX
            val localY = min(clampedY % TILE_SIZE_PX, TILE_SIZE_PX - 1)

            val grid = tilePixelsByKey[packTileKey(zoom, tileX, tileY)] ?: return null
            val argb = grid[localY * TILE_SIZE_PX + localX]
            return decodeTerrariumPixelMeters(argb)
        }

        internal fun latLonToTileXY(latDeg: Double, lonDeg: Double, zoom: Int): Pair<Int, Int> {
            val clampedLat = latDeg.coerceIn(MIN_MERCATOR_LAT, MAX_MERCATOR_LAT)
            var normLon = lonDeg % 360.0
            if (normLon > 180.0) normLon -= 360.0
            if (normLon < -180.0) normLon += 360.0
            val n = (1 shl zoom).toDouble()
            val latRad = Math.toRadians(clampedLat)
            val tx = floor(((normLon + 180.0) / 360.0) * n).toInt().coerceIn(0, (1 shl zoom) - 1)
            val ty = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) * 0.5 * n)
                .toInt()
                .coerceIn(0, (1 shl zoom) - 1)
            return tx to ty
        }

        internal fun tileCenterLatLon(zoom: Int, tileX: Int, tileY: Int): Pair<Double, Double> {
            val n = (1 shl zoom).toDouble()
            val lonDeg = ((tileX + 0.5) / n) * 360.0 - 180.0
            val latRad = kotlin.math.atan(sinh(PI * (1.0 - 2.0 * (tileY + 0.5) / n)))
            return Math.toDegrees(latRad) to lonDeg
        }

        internal fun packTileKey(zoom: Int, tileX: Int, tileY: Int): Long =
            ((zoom.toLong() and 0xFFL) shl 48) or
                ((tileX.toLong() and 0xFFFFFFL) shl 24) or
                (tileY.toLong() and 0xFFFFFFL)

        private fun unpackTileX(packed: Long): Int = ((packed ushr 24) and 0xFFFFFFL).toInt()
        private fun unpackTileY(packed: Long): Int = (packed and 0xFFFFFFL).toInt()
    }
}
