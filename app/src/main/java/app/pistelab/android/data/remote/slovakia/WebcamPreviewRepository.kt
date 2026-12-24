package app.pistelab.android.data.remote.slovakia

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.slovakia.ResortWebcam
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Loads and caches fast JPEG/WebP/PNG live webcam preview thumbnails with a bounded 8 MiB memory
 * [LruCache], per-webcam request coalescing, 5-minute disk cache, stale offline fallback, and
 * `inSampleSize` downsampling so high-resolution 1080p/4K webcams never inflate UI heap usage.
 */
@Singleton
class WebcamPreviewRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private data class CachedBytes(
        val bytes: ByteArray,
        val fetchedAtEpochMs: Long
    )

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val memoryCache = object : LruCache<String, CachedBytes>(MAX_MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: CachedBytes): Int =
            value.bytes.size.coerceAtLeast(1)
    }

    private val keyLocks = ConcurrentHashMap<String, Mutex>()

    private val cacheDir: File by lazy {
        File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
    }

    suspend fun loadPreviewBitmap(
        webcam: ResortWebcam,
        forceRefresh: Boolean = false
    ): Bitmap? = withContext(ioDispatcher) {
        val bytes = loadPreviewBytes(webcam, forceRefresh) ?: return@withContext null
        decodeDownsampledBitmap(bytes)
    }

    private suspend fun loadPreviewBytes(
        webcam: ResortWebcam,
        forceRefresh: Boolean
    ): ByteArray? {
        val cacheKey = SAFE_KEY_REGEX.replace(webcam.id, "_")
        val mutex = keyLocks.computeIfAbsent(cacheKey) { Mutex() }

        return mutex.withLock {
            val nowMs = System.currentTimeMillis()
            val diskFile = File(cacheDir, "$cacheKey.jpg")

            if (!forceRefresh) {
                memoryCache.get(cacheKey)
                    ?.takeIf { nowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                    ?.let { return@withLock it.bytes }

                if (diskFile.isFile && diskFile.length() > 100L &&
                    nowMs - diskFile.lastModified() <= CACHE_TTL_MS
                ) {
                    val diskBytes = runCatching { diskFile.readBytes() }.getOrNull()
                    if (diskBytes != null && isValidImageHeader(diskBytes)) {
                        memoryCache.put(cacheKey, CachedBytes(diskBytes, diskFile.lastModified()))
                        return@withLock diskBytes
                    }
                }
            }

            val fetched = fetchRemoteImageBytes(webcam.previewImageUrl)
            if (fetched != null) {
                memoryCache.put(cacheKey, CachedBytes(fetched, nowMs))
                runCatching {
                    val tmp = File(cacheDir, "$cacheKey.jpg.tmp")
                    tmp.writeBytes(fetched)
                    if (!tmp.renameTo(diskFile)) {
                        diskFile.writeBytes(fetched)
                        tmp.delete()
                    }
                }
                return@withLock fetched
            }

            // Graceful stale fallback when offline or CDN temporarily unreachable
            memoryCache.get(cacheKey)?.let { return@withLock it.bytes }
            if (diskFile.isFile && diskFile.length() > 100L) {
                val stale = runCatching { diskFile.readBytes() }.getOrNull()
                if (stale != null && isValidImageHeader(stale)) {
                    return@withLock stale
                }
            }
            null
        }
    }

    private fun decodeDownsampledBitmap(bytes: ByteArray): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val srcMaxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sampleSize = 1
        while (srcMaxDim / (sampleSize * 2) >= MAX_PREVIEW_DIMENSION_PX) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inSampleSize = sampleSize
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }.getOrNull()

    private fun fetchRemoteImageBytes(url: String): ByteArray? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "image/jpeg, image/webp, image/*, */*")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                val contentLength = body.contentLength()
                if (contentLength > MAX_IMAGE_BYTES) return null
                val bytes = body.bytes()
                if (bytes.size in 100..MAX_IMAGE_BYTES && isValidImageHeader(bytes)) {
                    bytes
                } else {
                    null
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun isValidImageHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        // JPEG (FF D8) or PNG (89 50 4E 47) or WebP (RIFF)
        return (b0 == 0xFF && b1 == 0xD8) ||
            (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) ||
            (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46)
    }

    companion object {
        const val CACHE_TTL_MS = 5L * 60L * 1_000L
        private const val CACHE_DIR_NAME = "slovakia_live_cache/webcams"
        private const val MAX_IMAGE_BYTES = 1_500_000
        private const val MAX_MEMORY_CACHE_BYTES = 8 * 1024 * 1024
        private const val MAX_PREVIEW_DIMENSION_PX = 640
        private val SAFE_KEY_REGEX = Regex("[^A-Za-z0-9._-]")
    }
}
