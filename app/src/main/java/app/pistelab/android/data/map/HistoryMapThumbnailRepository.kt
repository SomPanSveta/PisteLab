package app.pistelab.android.data.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import androidx.core.graphics.createBitmap
import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.ui.history.HistoryMapThumbnailMath
import app.pistelab.android.ui.history.HistoryMapTileCoord
import app.pistelab.android.ui.history.HistoryMapViewportSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Lightweight, smooth-scrolling static alpine basemap thumbnail stitcher & 2-tier cache (in-memory
 * LRU + disk PNG cache for stitched thumbnails and raw 256 px tiles) for `HistoryScreen` day cards
 * and `GhostSectorMapCard`.
 *
 * Uses 100% free, zero-API-key **OpenTopoMap** alpine relief tiles (contours, hillshade, summits)
 * with automatic **OpenStreetMap** fallback, topped with cached local OSM piste & lift vectors
 * (offline-capable) or transparent **OpenSnowMap / Waymarked Trails** ski piste overlay tiles when
 * no local resort cache exists yet.
 */
@Singleton
class HistoryMapThumbnailRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val osmAreaCacheRepository: OsmAreaCacheRepository,
    private val overpassApiClient: OverpassApiClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val tileHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val inFlightLoads = ConcurrentHashMap<String, Deferred<Bitmap?>>()

    private val thumbsCacheDir: File by lazy {
        purgeLegacyCartoCacheDirs()
        File(context.cacheDir, THUMBS_CACHE_DIR_NAME).apply { mkdirs() }
    }
    private val rawTilesCacheDir: File by lazy {
        purgeLegacyCartoCacheDirs()
        File(context.cacheDir, RAW_TILES_CACHE_DIR_NAME).apply { mkdirs() }
    }

    private fun purgeLegacyCartoCacheDirs() {
        runCatching {
            LEGACY_CACHE_DIR_NAMES.forEach { legacyDirName ->
                File(context.cacheDir, legacyDirName).takeIf { it.exists() }?.deleteRecursively()
            }
        }
    }

    fun getCachedThumbnail(
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? {
        val key = viewport.cacheKey(isDarkTheme)
        return memoryCache.get(key)?.takeIf { !it.isRecycled }
    }

    suspend fun loadCustomMapBitmap(
        viewport: HistoryMapViewportSpec,
        widthPx: Int,
        heightPx: Int,
        isDarkTheme: Boolean = false
    ): Bitmap? = withContext(ioDispatcher) {
        if (viewport.tiles.isEmpty() || widthPx <= 0 || heightPx <= 0) return@withContext null

        val localOsmFeatures = loadLocalOsmFeatures(viewport)
        val shouldFetchPisteRasterOverlay = localOsmFeatures.isEmpty()
        val fetchedTiles = coroutineScope {
            viewport.tiles.map { tileCoord ->
                async(ioDispatcher) {
                    if (shouldFetchPisteRasterOverlay) {
                        val baseDeferred = async { fetchOrLoadBaseTile(tileCoord) }
                        val overlayDeferred = async { fetchOrLoadPisteOverlayTile(tileCoord) }
                        val base = baseDeferred.await()
                        val pisteOverlay = if (base != null) overlayDeferred.await() else null
                        Triple(tileCoord, base, pisteOverlay)
                    } else {
                        Triple(tileCoord, fetchOrLoadBaseTile(tileCoord), null)
                    }
                }
            }.awaitAll()
        }

        val loadedCount = fetchedTiles.count { it.second != null }
        if (loadedCount == 0 && localOsmFeatures.isEmpty()) {
            return@withContext null
        }

        val output = createBitmap(widthPx, heightPx)
        val canvas = Canvas(output)
        canvas.drawColor(if (isDarkTheme) DARK_BASE_FILL_ARGB else LIGHT_BASE_FILL_ARGB)

        val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            if (isDarkTheme) {
                colorFilter = buildDarkInvertColorFilter()
            }
        }
        val pisteOverlayPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            alpha = PISTE_RASTER_OVERLAY_ALPHA
        }

        val destRect = RectF()
        for ((coord, loadedBitmap, pisteBitmap) in fetchedTiles) {
            if (loadedBitmap == null) {
                pisteBitmap?.recycle()
                continue
            }
            destRect.set(
                coord.destLeftNorm * widthPx,
                coord.destTopNorm * heightPx,
                coord.destRightNorm * widthPx,
                coord.destBottomNorm * heightPx
            )
            canvas.drawBitmap(loadedBitmap, null, destRect, tilePaint)
            loadedBitmap.recycle()
            if (pisteBitmap != null) {
                canvas.drawBitmap(pisteBitmap, null, destRect, pisteOverlayPaint)
                pisteBitmap.recycle()
            }
        }

        if (localOsmFeatures.isNotEmpty()) {
            drawLocalOsmOverlay(
                canvas = canvas,
                viewport = viewport,
                features = localOsmFeatures,
                widthPx = widthPx.toFloat(),
                heightPx = heightPx.toFloat(),
                isDarkTheme = isDarkTheme,
                hasBasemapTiles = loadedCount > 0
            )
        }

        output
    }

    suspend fun loadThumbnail(
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? {
        if (viewport.tiles.isEmpty()) return null
        val key = viewport.cacheKey(isDarkTheme)
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        return coroutineScope {
            val existing = inFlightLoads[key]
            if (existing != null && !existing.isCancelled) {
                return@coroutineScope existing.await()
            }

            val created = async(ioDispatcher) {
                try {
                    loadOrRenderThumbnailInternal(
                        cacheKey = key,
                        viewport = viewport,
                        isDarkTheme = isDarkTheme
                    )
                } finally {
                    inFlightLoads.remove(key)
                }
            }
            val raced = inFlightLoads.putIfAbsent(key, created)
            if (raced != null && !raced.isCancelled) {
                created.cancel()
                raced.await()
            } else {
                created.await()
            }
        }
    }

    private suspend fun loadOrRenderThumbnailInternal(
        cacheKey: String,
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? = withContext(ioDispatcher) {
        val localOsmFeatures = loadLocalOsmFeatures(viewport)
        val effectiveKey = if (localOsmFeatures.isNotEmpty()) "${cacheKey}_osm" else cacheKey

        val diskFile = File(thumbsCacheDir, "${sha1Hex(effectiveKey)}.png")
        if (diskFile.isFile && diskFile.length() > 0L) {
            val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (decoded != null && !decoded.isRecycled) {
                memoryCache.put(cacheKey, decoded)
                return@withContext decoded
            }
        }

        val shouldFetchPisteRasterOverlay = localOsmFeatures.isEmpty()
        val fetchedTiles = coroutineScope {
            viewport.tiles.map { tileCoord ->
                async(ioDispatcher) {
                    if (shouldFetchPisteRasterOverlay) {
                        val baseDeferred = async { fetchOrLoadBaseTile(tileCoord) }
                        val overlayDeferred = async { fetchOrLoadPisteOverlayTile(tileCoord) }
                        val base = baseDeferred.await()
                        val pisteOverlay = if (base != null) overlayDeferred.await() else null
                        Triple(tileCoord, base, pisteOverlay)
                    } else {
                        Triple(tileCoord, fetchOrLoadBaseTile(tileCoord), null)
                    }
                }
            }.awaitAll()
        }

        val loadedCount = fetchedTiles.count { it.second != null }
        if (loadedCount == 0 && localOsmFeatures.isEmpty()) {
            return@withContext null
        }

        val widthPx = HistoryMapThumbnailMath.DEFAULT_THUMBNAIL_WIDTH_PX
        val heightPx = HistoryMapThumbnailMath.DEFAULT_THUMBNAIL_HEIGHT_PX
        val output = createBitmap(widthPx, heightPx)
        val canvas = Canvas(output)
        canvas.drawColor(if (isDarkTheme) DARK_BASE_FILL_ARGB else LIGHT_BASE_FILL_ARGB)

        val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            if (isDarkTheme) {
                colorFilter = buildDarkInvertColorFilter()
            }
        }
        val pisteOverlayPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            alpha = PISTE_RASTER_OVERLAY_ALPHA
        }

        val destRect = RectF()
        for ((coord, loadedBitmap, pisteBitmap) in fetchedTiles) {
            if (loadedBitmap == null) {
                pisteBitmap?.recycle()
                continue
            }
            destRect.set(
                coord.destLeftNorm * widthPx,
                coord.destTopNorm * heightPx,
                coord.destRightNorm * widthPx,
                coord.destBottomNorm * heightPx
            )
            canvas.drawBitmap(loadedBitmap, null, destRect, tilePaint)
            loadedBitmap.recycle()
            if (pisteBitmap != null) {
                canvas.drawBitmap(pisteBitmap, null, destRect, pisteOverlayPaint)
                pisteBitmap.recycle()
            }
        }

        if (localOsmFeatures.isNotEmpty()) {
            drawLocalOsmOverlay(
                canvas = canvas,
                viewport = viewport,
                features = localOsmFeatures,
                widthPx = widthPx.toFloat(),
                heightPx = heightPx.toFloat(),
                isDarkTheme = isDarkTheme,
                hasBasemapTiles = loadedCount > 0
            )
        }

        memoryCache.put(cacheKey, output)

        if (loadedCount == viewport.tiles.size) {
            runCatching {
                writeBitmapAtomically(output, diskFile)
                pruneDirectoryIfNeeded(thumbsCacheDir, MAX_DISK_THUMBNAILS)
            }
        }

        output
    }

    private suspend fun loadLocalOsmFeatures(viewport: HistoryMapViewportSpec): List<OsmFeature> {
        return runCatching {
            val bbox = HistoryMapThumbnailMath.viewportToGeoBoundingBox(viewport)
            val cache = osmAreaCacheRepository.findValidContainingCache(
                minLat = bbox.minLat,
                maxLat = bbox.maxLat,
                minLon = bbox.minLon,
                maxLon = bbox.maxLon,
                nowEpochMs = System.currentTimeMillis()
            ) ?: return emptyList()
            overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload).features
        }.getOrDefault(emptyList())
    }

    private fun drawLocalOsmOverlay(
        canvas: Canvas,
        viewport: HistoryMapViewportSpec,
        features: List<OsmFeature>,
        widthPx: Float,
        heightPx: Float,
        isDarkTheme: Boolean,
        hasBasemapTiles: Boolean
    ) {
        val spanWx = max(viewport.maxWx - viewport.minWx, 1e-9)
        val spanWy = max(viewport.maxWy - viewport.minWy, 1e-9)
        val pisteAlpha = if (hasBasemapTiles) 145 else 210
        val liftAlpha = if (hasBasemapTiles) 130 else 185

        val liftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            strokeCap = Paint.Cap.ROUND
            color = if (isDarkTheme) 0xFF94A3B8.toInt() else 0xFF475569.toInt()
            alpha = liftAlpha
            pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        }
        val pistePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (hasBasemapTiles) 1.8f else 2.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val path = Path()
        // Draw lifts first, then pistes on top
        for (feature in features) {
            if (feature.kind != OsmFeatureKind.AERIALWAY || feature.polyline.size < 2) continue
            buildProjectedPath(path, feature, viewport, spanWx, spanWy, widthPx, heightPx)
            canvas.drawPath(path, liftPaint)
        }
        for (feature in features) {
            if (feature.kind != OsmFeatureKind.PISTE || feature.polyline.size < 2) continue
            pistePaint.color = resolveOsmPisteOverlayArgb(feature.rawPisteDifficulty, isDarkTheme)
            pistePaint.alpha = pisteAlpha
            buildProjectedPath(path, feature, viewport, spanWx, spanWy, widthPx, heightPx)
            canvas.drawPath(path, pistePaint)
        }
    }

    private fun buildProjectedPath(
        path: Path,
        feature: OsmFeature,
        viewport: HistoryMapViewportSpec,
        spanWx: Double,
        spanWy: Double,
        widthPx: Float,
        heightPx: Float
    ) {
        path.reset()
        var started = false
        for (coord in feature.polyline) {
            val wx = HistoryMapThumbnailMath.lonToMercatorX(coord.longitude)
            val wy = HistoryMapThumbnailMath.latToMercatorY(coord.latitude)
            val px = (((wx - viewport.minWx) / spanWx).toFloat()) * widthPx
            val py = (((wy - viewport.minWy) / spanWy).toFloat()) * heightPx
            if (!started) {
                path.moveTo(px, py)
                started = true
            } else {
                path.lineTo(px, py)
            }
        }
    }

    private fun resolveOsmPisteOverlayArgb(rawDifficulty: String?, isDarkTheme: Boolean): Int {
        return when (rawDifficulty?.trim()?.lowercase(Locale.ROOT)) {
            "novice" -> 0xFF22C55E.toInt()
            "easy" -> 0xFF3B82F6.toInt()
            "intermediate" -> 0xFFEF4444.toInt()
            "advanced", "difficult", "expert", "extreme" -> {
                if (isDarkTheme) 0xFFE2E8F0.toInt() else 0xFF1E293B.toInt()
            }
            "freeride" -> 0xFFF97316.toInt()
            else -> if (isDarkTheme) 0xFF64748B.toInt() else 0xFF475569.toInt()
        }
    }

    private fun fetchOrLoadBaseTile(tile: HistoryMapTileCoord): Bitmap? {
        val topoTileFile = File(rawTilesCacheDir, "topo_${tile.z}_${tile.x}_${tile.y}.png")
        decodeTileFile(topoTileFile)?.let { return it }

        val topoUrl = buildOpenTopoTileUrl(tile)
        downloadAndCacheTile(topoUrl, topoTileFile)?.let { return it }

        val osmTileFile = File(rawTilesCacheDir, "osm_${tile.z}_${tile.x}_${tile.y}.png")
        decodeTileFile(osmTileFile)?.let { return it }

        val osmUrl = buildOsmFallbackTileUrl(tile)
        downloadAndCacheTile(osmUrl, osmTileFile)?.let { return it }

        return null
    }

    private fun fetchOrLoadPisteOverlayTile(tile: HistoryMapTileCoord): Bitmap? {
        val pisteTileFile = File(rawTilesCacheDir, "piste_${tile.z}_${tile.x}_${tile.y}.png")
        decodeTileFile(pisteTileFile)?.let { return it }

        val openSnowMapUrl = buildOpenSnowMapPistesTileUrl(tile)
        downloadAndCacheTile(openSnowMapUrl, pisteTileFile)?.let { return it }

        val waymarkedUrl = buildWaymarkedSlopesFallbackTileUrl(tile)
        downloadAndCacheTile(waymarkedUrl, pisteTileFile)?.let { return it }

        return null
    }

    private fun decodeTileFile(file: File): Bitmap? {
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun downloadAndCacheTile(url: String, targetFile: File): Bitmap? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "image/png,image/*;q=0.8")
                .get()
                .build()
            tileHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bytes = response.body?.bytes() ?: return null
                if (bytes.isEmpty()) return null
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                runCatching {
                    val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
                    tmpFile.writeBytes(bytes)
                    if (!tmpFile.renameTo(targetFile)) {
                        targetFile.writeBytes(bytes)
                        tmpFile.delete()
                    }
                    pruneDirectoryIfNeeded(rawTilesCacheDir, MAX_DISK_RAW_TILES)
                }
                bitmap
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    private fun writeBitmapAtomically(bitmap: Bitmap, targetFile: File) {
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        FileOutputStream(tmpFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
        if (!tmpFile.renameTo(targetFile)) {
            targetFile.delete()
            tmpFile.renameTo(targetFile)
        }
    }

    private fun pruneDirectoryIfNeeded(dir: File, maxFiles: Int) {
        val files = dir.listFiles() ?: return
        if (files.size <= maxFiles) return
        files.sortBy { it.lastModified() }
        val toDelete = files.size - maxFiles
        for (i in 0 until toDelete) {
            runCatching { files[i].delete() }
        }
    }

    private fun buildDarkInvertColorFilter(): ColorMatrixColorFilter {
        // Soft dark-theme invert for OSM fallback tiles so light roads/land stay dark-OLED friendly
        val matrix = ColorMatrix(
            floatArrayOf(
                -0.82f, 0f, 0f, 0f, 224f,
                0f, -0.82f, 0f, 0f, 228f,
                0f, 0f, -0.78f, 0f, 232f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        return ColorMatrixColorFilter(matrix)
    }

    companion object {
        private val LEGACY_CACHE_DIR_NAMES = arrayOf(
            "history_map_thumbs",
            "history_map_tiles",
            "history_map_thumbs_v2",
            "history_map_tiles_v2"
        )
        private const val THUMBS_CACHE_DIR_NAME = "history_map_thumbs_v3"
        private const val RAW_TILES_CACHE_DIR_NAME = "history_map_tiles_v3"
        private const val MAX_MEMORY_CACHE_KB = 6 * 1024 // ~6 MB (~24-30 ARGB thumbnails)
        private const val MAX_DISK_THUMBNAILS = 80
        private const val MAX_DISK_RAW_TILES = 360
        private const val PISTE_RASTER_OVERLAY_ALPHA = 185
        private const val DARK_BASE_FILL_ARGB = 0xFF0D141F.toInt()
        private const val LIGHT_BASE_FILL_ARGB = 0xFFE8EFF6.toInt()
        private val OPENTOPO_SUBDOMAINS = arrayOf("a", "b", "c")

        internal fun buildOpenTopoTileUrl(tile: HistoryMapTileCoord): String {
            val sub = OPENTOPO_SUBDOMAINS[Math.floorMod(tile.x + tile.y, OPENTOPO_SUBDOMAINS.size)]
            return "https://$sub.tile.opentopomap.org/${tile.z}/${tile.x}/${tile.y}.png"
        }

        internal fun buildOsmFallbackTileUrl(tile: HistoryMapTileCoord): String =
            "https://tile.openstreetmap.org/${tile.z}/${tile.x}/${tile.y}.png"

        internal fun buildOpenSnowMapPistesTileUrl(tile: HistoryMapTileCoord): String =
            "https://tiles.opensnowmap.org/pistes/${tile.z}/${tile.x}/${tile.y}.png"

        internal fun buildWaymarkedSlopesFallbackTileUrl(tile: HistoryMapTileCoord): String =
            "https://tile.waymarkedtrails.org/slopes/${tile.z}/${tile.x}/${tile.y}.png"

        private fun sha1Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append(String.format("%02x", b))
            }
            return sb.toString()
        }
    }
}
