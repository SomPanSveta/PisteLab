package app.pistelab.android.data.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import androidx.core.graphics.createBitmap
import app.pistelab.android.BuildConfig
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.ui.history.HistoryMapThumbnailMath
import app.pistelab.android.ui.history.HistoryMapTileCoord
import app.pistelab.android.ui.history.HistoryMapViewportSpec
import app.pistelab.android.ui.map.SkiMapStyleBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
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
 * Lightweight, smooth-scrolling static basemap thumbnail stitcher & 2-tier cache (in-memory LRU +
 * disk PNG cache for both stitched thumbnails and raw 256 px tiles) for `HistoryScreen` day cards.
 *
 * Uses free CARTO Voyager (light mode) / CARTO Dark Matter (dark mode) raster tiles with automatic
 * OpenStreetMap fallback, respecting the app's `User-Agent` header and zero MapLibre GL overhead
 * inside `LazyColumn`.
 */
@Singleton
class HistoryMapThumbnailRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val tileHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val inFlightLoads = ConcurrentHashMap<String, Deferred<Bitmap?>>()

    private val thumbsCacheDir: File by lazy {
        File(context.cacheDir, THUMBS_CACHE_DIR_NAME).apply { mkdirs() }
    }
    private val rawTilesCacheDir: File by lazy {
        File(context.cacheDir, RAW_TILES_CACHE_DIR_NAME).apply { mkdirs() }
    }

    fun getCachedThumbnail(
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? {
        val key = viewport.cacheKey(isDarkTheme)
        return memoryCache.get(key)?.takeIf { !it.isRecycled }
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
        val diskFile = File(thumbsCacheDir, "${sha1Hex(cacheKey)}.png")
        if (diskFile.isFile && diskFile.length() > 0L) {
            val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (decoded != null && !decoded.isRecycled) {
                memoryCache.put(cacheKey, decoded)
                return@withContext decoded
            }
        }

        val fetchedTiles = coroutineScope {
            viewport.tiles.map { tileCoord ->
                async(ioDispatcher) {
                    tileCoord to fetchOrLoadRawTile(tileCoord, isDarkTheme)
                }
            }.awaitAll()
        }

        val loadedCount = fetchedTiles.count { it.second != null }
        if (loadedCount == 0) {
            return@withContext null
        }

        val widthPx = HistoryMapThumbnailMath.DEFAULT_THUMBNAIL_WIDTH_PX
        val heightPx = HistoryMapThumbnailMath.DEFAULT_THUMBNAIL_HEIGHT_PX
        val output = createBitmap(widthPx, heightPx)
        val canvas = Canvas(output)
        canvas.drawColor(if (isDarkTheme) DARK_BASE_FILL_ARGB else LIGHT_BASE_FILL_ARGB)

        val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val osmDarkPaint = if (isDarkTheme) {
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = buildDarkInvertColorFilter()
            }
        } else {
            tilePaint
        }

        val destRect = RectF()
        for ((coord, loaded) in fetchedTiles) {
            if (loaded == null) continue
            destRect.set(
                coord.destLeftNorm * widthPx,
                coord.destTopNorm * heightPx,
                coord.destRightNorm * widthPx,
                coord.destBottomNorm * heightPx
            )
            val paintToUse = if (loaded.isOsmFallback && isDarkTheme) osmDarkPaint else tilePaint
            canvas.drawBitmap(loaded.bitmap, null, destRect, paintToUse)
            loaded.bitmap.recycle()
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

    private data class LoadedTile(
        val bitmap: Bitmap,
        val isOsmFallback: Boolean
    )

    private fun fetchOrLoadRawTile(
        tile: HistoryMapTileCoord,
        isDarkTheme: Boolean
    ): LoadedTile? {
        val stylePrefix = if (isDarkTheme) "d" else "l"
        val primaryTileFile = File(rawTilesCacheDir, "${stylePrefix}_${tile.z}_${tile.x}_${tile.y}.png")
        val osmTileFile = File(rawTilesCacheDir, "osm_${tile.z}_${tile.x}_${tile.y}.png")

        decodeTileFile(primaryTileFile)?.let { return LoadedTile(it, isOsmFallback = false) }

        val cartoUrl = buildCartoTileUrl(tile, isDarkTheme)
        downloadAndCacheTile(cartoUrl, primaryTileFile)?.let {
            return LoadedTile(it, isOsmFallback = false)
        }

        decodeTileFile(osmTileFile)?.let { return LoadedTile(it, isOsmFallback = true) }

        val osmUrl = buildOsmFallbackTileUrl(tile)
        downloadAndCacheTile(osmUrl, osmTileFile)?.let {
            return LoadedTile(it, isOsmFallback = true)
        }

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
        private const val THUMBS_CACHE_DIR_NAME = "history_map_thumbs"
        private const val RAW_TILES_CACHE_DIR_NAME = "history_map_tiles"
        private const val MAX_MEMORY_CACHE_KB = 6 * 1024 // ~6 MB (~24-30 ARGB thumbnails)
        private const val MAX_DISK_THUMBNAILS = 80
        private const val MAX_DISK_RAW_TILES = 280
        private const val DARK_BASE_FILL_ARGB = 0xFF0D141F.toInt()
        private const val LIGHT_BASE_FILL_ARGB = 0xFFE8EFF6.toInt()

        private val CARTO_SUBDOMAINS = arrayOf("a", "b", "c", "d")

        internal fun buildCartoTileUrl(
            tile: HistoryMapTileCoord,
            isDarkTheme: Boolean,
            cartoApiKey: String = BuildConfig.CARTO_API_KEY
        ): String {
            val subdomain = CARTO_SUBDOMAINS[(tile.x + tile.y).and(3)]
            val stylePath = if (isDarkTheme) "dark_all" else "voyager"
            val suffix = SkiMapStyleBuilder.buildCartoKeyQuerySuffix(cartoApiKey)
            return "https://$subdomain.basemaps.cartocdn.com/rastertiles/$stylePath/${tile.z}/${tile.x}/${tile.y}.png$suffix"
        }

        internal fun buildOsmFallbackTileUrl(tile: HistoryMapTileCoord): String =
            "https://tile.openstreetmap.org/${tile.z}/${tile.x}/${tile.y}.png"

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
