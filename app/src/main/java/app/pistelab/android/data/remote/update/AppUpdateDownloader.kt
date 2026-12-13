package app.pistelab.android.data.remote.update

import android.content.Context
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.ApkIntegrityVerifier
import app.pistelab.android.domain.engine.ApkVerificationResult
import app.pistelab.android.domain.engine.AppUpdateDownloadState
import app.pistelab.android.domain.engine.UpdateDownloadErrorKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Abstraction over HTTP binary/text fetching so [AppUpdateDownloader] can be unit-tested
 * deterministically on JVM without hitting live GitHub servers.
 */
internal interface UpdateDownloadTransport {
    fun openApkStream(url: String): DownloadedStreamResponse
    fun fetchChecksumText(url: String): String?
}

internal data class DownloadedStreamResponse(
    val inputStream: InputStream,
    val contentLengthBytes: Long,
    val closeable: Closeable
) : Closeable {
    override fun close() {
        runCatching { inputStream.close() }
        runCatching { closeable.close() }
    }
}

internal class UpdateHttpStatusException(val statusCode: Int) :
    IOException("HTTP $statusCode while downloading update")

private class OkHttpUpdateDownloadTransport(
    okHttpClient: OkHttpClient
) : UpdateDownloadTransport {

    private val downloadClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override fun openApkStream(url: String): DownloadedStreamResponse {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream, application/vnd.android.package-archive, */*")
            .get()
            .build()
        val response = downloadClient.newCall(request).execute()
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw UpdateHttpStatusException(code)
        }
        val body = response.body
        if (body == null) {
            response.close()
            throw IOException("Empty APK response body")
        }
        return DownloadedStreamResponse(
            inputStream = body.byteStream(),
            contentLengthBytes = body.contentLength(),
            closeable = response
        )
    }

    override fun fetchChecksumText(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "text/plain, */*")
            .get()
            .build()
        return runCatching {
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                val len = body.contentLength()
                if (len > MAX_CHECKSUM_ASSET_BYTES) return@use null
                body.byteStream().use { stream ->
                    val bytes = stream.readNBytesCompat(MAX_CHECKSUM_ASSET_BYTES.toInt())
                    bytes.toString(Charsets.UTF_8)
                }
            }
        }.getOrNull()
    }

    private fun InputStream.readNBytesCompat(maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var remaining = maxBytes
        while (remaining > 0) {
            val toRead = minOf(buf.size, remaining)
            val read = read(buf, 0, toRead)
            if (read <= 0) break
            out.write(buf, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }

    companion object {
        private const val MAX_CHECKSUM_ASSET_BYTES = 64L * 1024L
    }
}

/**
 * Downloads PisteLab release APKs from GitHub Releases directly into `context.cacheDir/updates/`,
 * emitting live progress via [state], supporting cancellation, cleaning stale APKs, and verifying
 * APK ZIP magic bytes, file size, and SHA-256 digest before handing off to [AppUpdateInstaller].
 */
@Singleton
class AppUpdateDownloader internal constructor(
    private val updatesDir: File,
    private val transport: UpdateDownloadTransport,
    private val ioDispatcher: CoroutineDispatcher
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        updatesDir = File(context.cacheDir, UPDATES_DIR_NAME),
        transport = OkHttpUpdateDownloadTransport(okHttpClient),
        ioDispatcher = ioDispatcher
    )

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val jobLock = Any()
    private var activeDownloadJob: Job? = null

    private val _state = MutableStateFlow<AppUpdateDownloadState>(AppUpdateDownloadState.Idle)
    val state: StateFlow<AppUpdateDownloadState> = _state.asStateFlow()

    /**
     * Starts an asynchronous in-app APK download for [update]. Cancels any prior download job.
     */
    fun startDownload(update: AvailableAppUpdate) {
        synchronized(jobLock) {
            activeDownloadJob?.cancel()
            activeDownloadJob = scope.launch {
                downloadAndVerify(update)
            }
        }
    }

    /**
     * Cancels any active download, deletes temporary partial files, and returns state to [AppUpdateDownloadState.Idle].
     */
    fun cancelDownload() {
        synchronized(jobLock) {
            activeDownloadJob?.cancel()
            activeDownloadJob = null
        }
        deletePartialFiles()
        _state.value = AppUpdateDownloadState.Idle
    }

    /**
     * Resets an error or finished state back to [AppUpdateDownloadState.Idle] if no download is running.
     */
    fun resetState() {
        val current = _state.value
        if (current is AppUpdateDownloadState.Downloading || current is AppUpdateDownloadState.Verifying) {
            return
        }
        _state.value = AppUpdateDownloadState.Idle
    }

    /**
     * Removes cached `.apk` and `.part` files inside `cacheDir/updates/`, optionally preserving [keepFileName].
     */
    fun cleanupOldApks(keepFileName: String? = null) {
        if (!updatesDir.isDirectory) return
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && (keepFileName == null || file.name != keepFileName)) {
                runCatching { file.delete() }
            }
        }
    }

    internal suspend fun downloadAndVerify(update: AvailableAppUpdate) {
        val url = update.directApkUrl.trim()
        if (!url.startsWith("https://", ignoreCase = true)) {
            _state.value = AppUpdateDownloadState.Error(
                message = "Update URL must use HTTPS",
                errorKind = UpdateDownloadErrorKind.INVALID_URL,
                versionTag = update.tagName
            )
            return
        }

        val targetFileName = ApkIntegrityVerifier.sanitizeApkFileName(
            rawAssetName = update.apkFileName,
            versionTag = update.tagName
        )

        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            _state.value = AppUpdateDownloadState.Error(
                message = "Unable to create updates cache directory",
                errorKind = UpdateDownloadErrorKind.STORAGE_ERROR,
                versionTag = update.tagName
            )
            return
        }

        val finalFile = File(updatesDir, targetFileName)

        // Reuse an already-downloaded, fully verified APK for this exact release if still intact.
        if (finalFile.isFile && finalFile.length() > 0L) {
            val cachedVerification = runCatching {
                verifyExistingFile(
                    file = finalFile,
                    expectedSha256 = resolveExpectedSha256(update)
                )
            }.getOrNull()
            if (cachedVerification is ApkVerificationResult.Valid) {
                cleanupOldApks(keepFileName = finalFile.name)
                _state.value = AppUpdateDownloadState.ReadyToInstall(
                    file = finalFile,
                    sha256 = cachedVerification.sha256Hex,
                    versionTag = update.tagName
                )
                return
            }
        }

        cleanupOldApks(keepFileName = null)
        val partFile = File(updatesDir, "$targetFileName$PART_SUFFIX")

        try {
            val expectedTotalFromMeta = update.expectedSizeBytes ?: -1L
            _state.value = AppUpdateDownloadState.Downloading(
                percent = if (expectedTotalFromMeta > 0L) 0 else -1,
                bytesDownloaded = 0L,
                totalBytes = expectedTotalFromMeta.coerceAtLeast(0L),
                versionTag = update.tagName
            )

            var totalBytes = expectedTotalFromMeta
            var downloadedBytes = 0L
            val headerBytes = ByteArray(4)
            var headerBytesCaptured = 0
            val sha256Digest = MessageDigest.getInstance("SHA-256")

            transport.openApkStream(url).use { response ->
                if (response.contentLengthBytes > 0L) {
                    totalBytes = response.contentLengthBytes
                }
                val knownTotal = totalBytes.coerceAtLeast(0L)
                var lastReportedPercent = -2
                var lastReportedBytes = 0L

                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = response.inputStream.read(buffer)
                        if (read <= 0) break

                        if (headerBytesCaptured < headerBytes.size) {
                            val toCopy = minOf(read, headerBytes.size - headerBytesCaptured)
                            System.arraycopy(buffer, 0, headerBytes, headerBytesCaptured, toCopy)
                            headerBytesCaptured += toCopy
                        }

                        output.write(buffer, 0, read)
                        sha256Digest.update(buffer, 0, read)
                        downloadedBytes += read

                        val percent = ApkIntegrityVerifier.calculateDownloadPercent(
                            bytesDownloaded = downloadedBytes,
                            totalBytes = knownTotal
                        )
                        val bytesDelta = downloadedBytes - lastReportedBytes
                        if (percent != lastReportedPercent || bytesDelta >= PROGRESS_EMIT_BYTE_STEP) {
                            lastReportedPercent = percent
                            lastReportedBytes = downloadedBytes
                            _state.value = AppUpdateDownloadState.Downloading(
                                percent = percent,
                                bytesDownloaded = downloadedBytes,
                                totalBytes = knownTotal,
                                versionTag = update.tagName
                            )
                        }
                    }
                    output.flush()
                }
            }

            currentCoroutineContext().ensureActive()
            _state.value = AppUpdateDownloadState.Verifying(versionTag = update.tagName)

            val actualHeader = headerBytes.copyOf(headerBytesCaptured)
            val actualSha256 = ApkIntegrityVerifier.bytesToHex(sha256Digest.digest())
            val expectedSha256 = resolveExpectedSha256(update)

            when (
                val verification = ApkIntegrityVerifier.verifyApk(
                    fileSizeBytes = downloadedBytes,
                    headerBytes = actualHeader,
                    actualSha256Hex = actualSha256,
                    expectedSha256 = expectedSha256
                )
            ) {
                is ApkVerificationResult.Valid -> {
                    if (finalFile.exists()) {
                        finalFile.delete()
                    }
                    val renamed = partFile.renameTo(finalFile)
                    if (!renamed) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    cleanupOldApks(keepFileName = finalFile.name)
                    _state.value = AppUpdateDownloadState.ReadyToInstall(
                        file = finalFile,
                        sha256 = verification.sha256Hex,
                        versionTag = update.tagName
                    )
                }

                ApkVerificationResult.EmptyFile,
                ApkVerificationResult.InvalidApkHeader -> {
                    runCatching { partFile.delete() }
                    _state.value = AppUpdateDownloadState.Error(
                        message = "Downloaded file is not a valid APK package",
                        errorKind = UpdateDownloadErrorKind.INVALID_APK,
                        versionTag = update.tagName
                    )
                }

                is ApkVerificationResult.ChecksumMismatch -> {
                    runCatching { partFile.delete() }
                    _state.value = AppUpdateDownloadState.Error(
                        message = "SHA-256 mismatch (expected ${verification.expectedSha256Hex.take(12)}, got ${verification.actualSha256Hex.take(12)})",
                        errorKind = UpdateDownloadErrorKind.CHECKSUM_MISMATCH,
                        versionTag = update.tagName
                    )
                }
            }
        } catch (ce: CancellationException) {
            runCatching { partFile.delete() }
            if (_state.value !is AppUpdateDownloadState.Idle) {
                _state.value = AppUpdateDownloadState.Idle
            }
            throw ce
        } catch (httpEx: UpdateHttpStatusException) {
            runCatching { partFile.delete() }
            _state.value = AppUpdateDownloadState.Error(
                message = httpEx.message ?: "HTTP error during APK download",
                errorKind = UpdateDownloadErrorKind.HTTP_ERROR,
                versionTag = update.tagName
            )
        } catch (ioEx: IOException) {
            runCatching { partFile.delete() }
            _state.value = AppUpdateDownloadState.Error(
                message = ioEx.message ?: "Network error during APK download",
                errorKind = UpdateDownloadErrorKind.NETWORK_FAILED,
                versionTag = update.tagName
            )
        } catch (ex: Exception) {
            runCatching { partFile.delete() }
            _state.value = AppUpdateDownloadState.Error(
                message = ex.message ?: "Unexpected error during APK download",
                errorKind = UpdateDownloadErrorKind.NETWORK_FAILED,
                versionTag = update.tagName
            )
        }
    }

    private fun resolveExpectedSha256(update: AvailableAppUpdate): String? {
        val directDigest = ApkIntegrityVerifier.parseDigest(update.expectedSha256)
        if (directDigest != null) return directDigest

        val checksumUrl = update.checksumAssetUrl?.takeIf {
            it.startsWith("https://", ignoreCase = true)
        } ?: return null

        val checksumText = transport.fetchChecksumText(checksumUrl) ?: return null
        return ApkIntegrityVerifier.parseChecksumFile(
            checksumText = checksumText,
            targetFileName = update.apkFileName
        )
    }

    private fun verifyExistingFile(file: File, expectedSha256: String?): ApkVerificationResult {
        val size = file.length()
        if (size <= 0L) return ApkVerificationResult.EmptyFile
        val header = ByteArray(4)
        val headerRead = FileInputStream(file).use { it.read(header) }.coerceAtLeast(0)
        val actualSha256 = FileInputStream(file).use { ApkIntegrityVerifier.computeSha256Hex(it) }
        return ApkIntegrityVerifier.verifyApk(
            fileSizeBytes = size,
            headerBytes = header.copyOf(headerRead),
            actualSha256Hex = actualSha256,
            expectedSha256 = expectedSha256
        )
    }

    private fun deletePartialFiles() {
        if (!updatesDir.isDirectory) return
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(PART_SUFFIX)) {
                runCatching { file.delete() }
            }
        }
    }

    companion object {
        const val UPDATES_DIR_NAME = "updates"
        private const val PART_SUFFIX = ".part"
        private const val DOWNLOAD_BUFFER_SIZE = 16 * 1024
        private const val PROGRESS_EMIT_BYTE_STEP = 64L * 1024L
    }
}
