package app.pistelab.android.data.remote.update

import app.pistelab.android.domain.engine.ApkIntegrityVerifier
import app.pistelab.android.domain.engine.AppUpdateDownloadState
import app.pistelab.android.domain.engine.UpdateDownloadErrorKind
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateDownloaderTest {

    @TempDir
    lateinit var tempDir: File

    private fun buildSyntheticApkBytes(sizeBytes: Int = 160 * 1024): ByteArray {
        val bytes = ByteArray(sizeBytes) { idx -> ((idx * 31) and 0xFF).toByte() }
        // Standard ZIP / APK local file header magic: PK\x03\x04
        bytes[0] = 0x50
        bytes[1] = 0x4B
        bytes[2] = 0x03
        bytes[3] = 0x04
        return bytes
    }

    private fun fakeTransport(
        payload: ByteArray,
        reportedLength: Long = payload.size.toLong(),
        checksumText: String? = null,
        errorToThrow: Throwable? = null
    ): UpdateDownloadTransport = object : UpdateDownloadTransport {
        override fun openApkStream(url: String): DownloadedStreamResponse {
            errorToThrow?.let { throw it }
            return DownloadedStreamResponse(
                inputStream = ByteArrayInputStream(payload),
                contentLengthBytes = reportedLength,
                closeable = Closeable { }
            )
        }

        override fun fetchChecksumText(url: String): String? = checksumText
    }

    private fun sampleUpdate(
        apkUrl: String = "https://github.com/SomPanSveta/PisteLab/releases/download/v0.12.0/PisteLab-v0.12.0-release.apk",
        expectedSha256: String? = null,
        checksumAssetUrl: String? = null
    ) = AvailableAppUpdate(
        versionName = "0.12.0",
        tagName = "v0.12.0",
        directApkUrl = apkUrl,
        releasePageUrl = "https://github.com/SomPanSveta/PisteLab/releases/tag/v0.12.0",
        releaseSummary = "In-app 1-tap APK updater",
        apkFileName = "PisteLab-v0.12.0-release.apk",
        expectedSizeBytes = null,
        expectedSha256 = expectedSha256,
        checksumAssetUrl = checksumAssetUrl
    )

    @Test
    fun downloadAndVerify_transitionsThroughDownloadingVerifyingReadyToInstallAndCleansOldApks() = runTest {
        val updatesDir = File(tempDir, "updates").apply { mkdirs() }
        val staleApk = File(updatesDir, "PisteLab-v0.10.0-release.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x01))
        }
        val apkBytes = buildSyntheticApkBytes(192 * 1024)
        val expectedSha = ApkIntegrityVerifier.computeSha256Hex(apkBytes)
        val downloader = AppUpdateDownloader(
            updatesDir = updatesDir,
            transport = fakeTransport(payload = apkBytes),
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val observed = mutableListOf<AppUpdateDownloadState>()
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            downloader.state.toList(observed)
        }

        downloader.downloadAndVerify(sampleUpdate(expectedSha256 = "sha256:$expectedSha"))
        testScheduler.advanceUntilIdle()
        collectJob.cancel()

        assertTrue(observed.first() is AppUpdateDownloadState.Idle)
        assertTrue(observed.any { it is AppUpdateDownloadState.Downloading && it.percent in 0..100 })
        assertTrue(observed.any { it is AppUpdateDownloadState.Verifying })
        assertTrue(observed.last() is AppUpdateDownloadState.ReadyToInstall)
        val finalState = downloader.state.value
        assertTrue(finalState is AppUpdateDownloadState.ReadyToInstall)
        finalState as AppUpdateDownloadState.ReadyToInstall
        assertEquals(expectedSha, finalState.sha256)
        assertEquals("v0.12.0", finalState.versionTag)
        assertTrue(finalState.file.isFile)
        assertEquals(apkBytes.size.toLong(), finalState.file.length())
        assertFalse(staleApk.exists(), "Stale APK files must be deleted after verified download")
    }

    @Test
    fun downloadAndVerify_verifiesSha256FromCompanionChecksumAssetUrl() = runTest {
        val updatesDir = File(tempDir, "updates_checksum")
        val apkBytes = buildSyntheticApkBytes(32 * 1024)
        val expectedSha = ApkIntegrityVerifier.computeSha256Hex(apkBytes)
        val checksumBody = "$expectedSha  PisteLab-v0.12.0-release.apk\n"

        val downloader = AppUpdateDownloader(
            updatesDir = updatesDir,
            transport = fakeTransport(payload = apkBytes, checksumText = checksumBody),
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        downloader.downloadAndVerify(
            sampleUpdate(
                expectedSha256 = null,
                checksumAssetUrl = "https://github.com/SomPanSveta/PisteLab/releases/download/v0.12.0/PisteLab-v0.12.0-release.apk.sha256"
            )
        )

        val finalState = downloader.state.value
        assertTrue(finalState is AppUpdateDownloadState.ReadyToInstall)
        assertEquals(expectedSha, (finalState as AppUpdateDownloadState.ReadyToInstall).sha256)
    }

    @Test
    fun downloadAndVerify_failsOnChecksumMismatchAndDeletesPartialFile() = runTest {
        val updatesDir = File(tempDir, "updates_mismatch")
        val apkBytes = buildSyntheticApkBytes(24 * 1024)
        val downloader = AppUpdateDownloader(
            updatesDir = updatesDir,
            transport = fakeTransport(payload = apkBytes),
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        downloader.downloadAndVerify(sampleUpdate(expectedSha256 = "sha256:${"f".repeat(64)}"))

        val finalState = downloader.state.value
        assertTrue(finalState is AppUpdateDownloadState.Error)
        assertEquals(
            UpdateDownloadErrorKind.CHECKSUM_MISMATCH,
            (finalState as AppUpdateDownloadState.Error).errorKind
        )
        assertTrue(updatesDir.listFiles().orEmpty().isEmpty(), "Partial/corrupt APK must be deleted")
    }

    @Test
    fun downloadAndVerify_failsOnInvalidApkHeaderHtmlPayload() = runTest {
        val updatesDir = File(tempDir, "updates_html")
        val htmlPayload = "<!DOCTYPE html><html><body>Not an APK</body></html>".toByteArray()
        val downloader = AppUpdateDownloader(
            updatesDir = updatesDir,
            transport = fakeTransport(payload = htmlPayload),
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        downloader.downloadAndVerify(sampleUpdate())

        val finalState = downloader.state.value
        assertTrue(finalState is AppUpdateDownloadState.Error)
        assertEquals(
            UpdateDownloadErrorKind.INVALID_APK,
            (finalState as AppUpdateDownloadState.Error).errorKind
        )
        assertTrue(updatesDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun downloadAndVerify_failsCleanlyOnHttpErrorAndNonHttpsUrl() = runTest {
        val updatesDir = File(tempDir, "updates_errors")
        val httpDownloader = AppUpdateDownloader(
            updatesDir = updatesDir,
            transport = fakeTransport(
                payload = ByteArray(0),
                errorToThrow = UpdateHttpStatusException(404)
            ),
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        httpDownloader.downloadAndVerify(sampleUpdate())
        val httpState = httpDownloader.state.value
        assertTrue(httpState is AppUpdateDownloadState.Error)
        assertEquals(UpdateDownloadErrorKind.HTTP_ERROR, (httpState as AppUpdateDownloadState.Error).errorKind)

        httpDownloader.downloadAndVerify(sampleUpdate(apkUrl = "http://insecure.example/app.apk"))
        val urlState = httpDownloader.state.value
        assertTrue(urlState is AppUpdateDownloadState.Error)
        assertEquals(UpdateDownloadErrorKind.INVALID_URL, (urlState as AppUpdateDownloadState.Error).errorKind)
    }

    @Test
    fun downloadAndVerify_supportsIndeterminateContentLengthAndReusesVerifiedCache() = runTest {
        val updatesDir = File(tempDir, "updates_indeterminate")
        val apkBytes = buildSyntheticApkBytes(48 * 1024)
        var openCount = 0
        val countingTransport = object : UpdateDownloadTransport {
            override fun openApkStream(url: String): DownloadedStreamResponse {
                openCount += 1
                return DownloadedStreamResponse(
                    inputStream = ByteArrayInputStream(apkBytes),
                    contentLengthBytes = -1L,
                    closeable = Closeable { }
                )
            }

            override fun fetchChecksumText(url: String): String? = null
        }

        val downloader = AppUpdateDownloader(
            updatesDir = updatesDir,
            transport = countingTransport,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        downloader.downloadAndVerify(sampleUpdate())
        assertEquals(1, openCount)
        assertTrue(downloader.state.value is AppUpdateDownloadState.ReadyToInstall)

        // Second call should verify and reuse the cached APK without hitting network again.
        downloader.downloadAndVerify(sampleUpdate())
        assertEquals(1, openCount)
        assertTrue(downloader.state.value is AppUpdateDownloadState.ReadyToInstall)
    }

    @Test
    fun cancelDownload_abortsInFlightStreamCleansPartFileAndResetsToIdle() = runTest {
        val updatesDir = Files.createTempDirectory("pistelab_cancel_test").toFile()
        try {
            val chunkedStream = object : InputStream() {
                private var calls = 0
                override fun read(): Int = 0x50
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    calls += 1
                    if (calls == 1) {
                        b[off] = 0x50
                        b[off + 1] = 0x4B
                        b[off + 2] = 0x03
                        b[off + 3] = 0x04
                        return 4
                    }
                    Thread.sleep(25)
                    return minOf(len, 1024)
                }
            }
            val transport = object : UpdateDownloadTransport {
                override fun openApkStream(url: String): DownloadedStreamResponse =
                    DownloadedStreamResponse(chunkedStream, 10_000_000L, Closeable { })

                override fun fetchChecksumText(url: String): String? = null
            }

            val downloader = AppUpdateDownloader(
                updatesDir = updatesDir,
                transport = transport,
                ioDispatcher = Dispatchers.IO
            )

            val job = async(Dispatchers.IO) {
                try {
                    downloader.downloadAndVerify(sampleUpdate())
                } catch (_: CancellationException) {
                    // Expected on cancellation
                }
            }

            Thread.sleep(60)
            job.cancel()
            job.join()
            downloader.cancelDownload()

            assertEquals(AppUpdateDownloadState.Idle, downloader.state.value)
            assertTrue(
                updatesDir.listFiles().orEmpty().none { it.name.endsWith(".part") },
                "Partial download files must be removed on cancellation"
            )
        } finally {
            updatesDir.deleteRecursively()
        }
    }
}
