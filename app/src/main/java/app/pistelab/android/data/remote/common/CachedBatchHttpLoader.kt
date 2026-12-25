package app.pistelab.android.data.remote.common

import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Reusable thread-safe HTTP JSON/text loader with bounded stream reading, memory + atomic `.tmp`
 * disk cache, single-flight [Mutex] coalescing, and offline stale-cache fallback.
 */
class CachedBatchHttpLoader<E>(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val url: String,
    private val cacheFileProvider: () -> File,
    private val entrySerializer: KSerializer<E>,
    private val cacheTtlMs: Long,
    private val maxChars: Int,
    private val sourceLabel: String,
    private val nowProvider: () -> Long,
    private val extractFetchedAt: (E) -> Long,
    private val isNonEmpty: (E) -> Boolean,
    private val parseAndBuildEntry: (rawBody: String, fetchedAtEpochMs: Long) -> Result<E>
) {

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val error: Throwable) : HttpTextResult
    }

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val mutex = Mutex()

    @Volatile
    private var memoryCache: E? = null

    /**
     * Returns any cached entry from memory or disk immediately on [ioDispatcher] without
     * performing network I/O, paired with `isStale = true` when older than [cacheTtlMs].
     */
    suspend fun getCached(): Pair<E, Boolean>? = withContext(ioDispatcher) {
        val nowMs = nowProvider()
        memoryCache?.takeIf(isNonEmpty)?.let { entry ->
            return@withContext entry to !isCacheFresh(extractFetchedAt(entry), nowMs)
        }
        val disk = readDiskCache()?.takeIf(isNonEmpty) ?: return@withContext null
        memoryCache = disk
        disk to !isCacheFresh(extractFetchedAt(disk), nowMs)
    }

    suspend fun getOrFetch(forceRefresh: Boolean = false): Result<Pair<E, Boolean>> =
        withContext(ioDispatcher) {
            val nowMs = nowProvider()
            if (!forceRefresh) {
                memoryCache
                    ?.takeIf { isCacheFresh(extractFetchedAt(it), nowMs) && isNonEmpty(it) }
                    ?.let { return@withContext Result.success(it to false) }
            }

            mutex.withLock {
                val lockedNowMs = nowProvider()
                if (!forceRefresh) {
                    memoryCache
                        ?.takeIf { isCacheFresh(extractFetchedAt(it), lockedNowMs) && isNonEmpty(it) }
                        ?.let { return@withLock Result.success(it to false) }

                    val diskFresh = readDiskCache()
                        ?.takeIf { isCacheFresh(extractFetchedAt(it), lockedNowMs) && isNonEmpty(it) }
                    if (diskFresh != null) {
                        memoryCache = diskFresh
                        return@withLock Result.success(diskFresh to false)
                    }
                }

                val staleFallback = memoryCache ?: readDiskCache()
                val fetched = when (val http = executeGetBoundedText(url)) {
                    is HttpTextResult.Ok -> parseAndBuildEntry(http.body, lockedNowMs)
                    is HttpTextResult.Error -> Result.failure(http.error)
                }

                fetched.fold(
                    onSuccess = { entry ->
                        memoryCache = entry
                        writeDiskCache(entry)
                        Result.success(entry to false)
                    },
                    onFailure = { err ->
                        if (staleFallback != null && isNonEmpty(staleFallback)) {
                            Result.success(staleFallback to true)
                        } else {
                            Result.failure(err)
                        }
                    }
                )
            }
        }

    private fun executeGetBoundedText(requestUrl: String): HttpTextResult {
        return try {
            val request = Request.Builder()
                .url(requestUrl)
                .header("Accept", "application/json, */*")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return HttpTextResult.Error(
                        IllegalStateException("$sourceLabel HTTP ${response.code} for $requestUrl")
                    )
                }
                val body = response.body ?: return HttpTextResult.Error(
                    IllegalStateException("Empty $sourceLabel response for $requestUrl")
                )
                val advertisedBytes = body.contentLength()
                if (advertisedBytes > maxChars.toLong() * 4L) {
                    return HttpTextResult.Error(
                        IllegalStateException("$sourceLabel payload exceeds size limit")
                    )
                }
                val sb = StringBuilder(
                    if (advertisedBytes in 1..65_536) advertisedBytes.toInt() else 4_096
                )
                InputStreamReader(body.byteStream(), StandardCharsets.UTF_8).use { reader ->
                    val buf = CharArray(4_096)
                    while (true) {
                        val read = reader.read(buf)
                        if (read < 0) break
                        if (sb.length + read > maxChars) {
                            return HttpTextResult.Error(
                                IllegalStateException("$sourceLabel payload exceeds size limit")
                            )
                        }
                        sb.append(buf, 0, read)
                    }
                }
                val text = sb.toString()
                if (text.isBlank()) {
                    HttpTextResult.Error(
                        IllegalStateException("Empty $sourceLabel response for $requestUrl")
                    )
                } else {
                    HttpTextResult.Ok(text)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            HttpTextResult.Error(t)
        }
    }

    private fun isCacheFresh(fetchedAtEpochMs: Long, nowMs: Long): Boolean {
        val ageMs = nowMs - fetchedAtEpochMs
        return ageMs in 0..cacheTtlMs
    }

    private fun readDiskCache(): E? {
        val file = cacheFileProvider()
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            json.decodeFromString(entrySerializer, file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeDiskCache(entry: E) {
        runCatching {
            val file = cacheFileProvider()
            file.parentFile?.mkdirs()
            val payload = json.encodeToString(entrySerializer, entry)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
