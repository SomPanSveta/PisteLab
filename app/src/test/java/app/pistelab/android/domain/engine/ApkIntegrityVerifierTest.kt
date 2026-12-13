package app.pistelab.android.domain.engine

import java.io.ByteArrayInputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApkIntegrityVerifierTest {

    private val sampleApkBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x08, 0x00, 0x08, 0x00)
    private val sampleSha256 = ApkIntegrityVerifier.computeSha256Hex(sampleApkBytes)

    @Test
    fun parseDigest_handlesGithubSha256PrefixAndRawHexAndRejectsInvalid() {
        val upper = sampleSha256.uppercase()
        assertEquals(sampleSha256, ApkIntegrityVerifier.parseDigest("sha256:$upper"))
        assertEquals(sampleSha256, ApkIntegrityVerifier.parseDigest("  SHA-256:$sampleSha256  "))
        assertEquals(sampleSha256, ApkIntegrityVerifier.parseDigest(sampleSha256))

        assertNull(ApkIntegrityVerifier.parseDigest(null))
        assertNull(ApkIntegrityVerifier.parseDigest(""))
        assertNull(ApkIntegrityVerifier.parseDigest("sha256:short"))
        assertNull(ApkIntegrityVerifier.parseDigest("md5:$sampleSha256"))
        assertNull(ApkIntegrityVerifier.parseDigest("sha256:${"g".repeat(64)}"))
    }

    @Test
    fun parseChecksumFile_supportsGnuBsdMultiLineAndSingleLineFormats() {
        val otherHash = "a".repeat(64)
        val gnuMulti = """
            # Release SHA-256 checksums
            $otherHash  PisteLab-v0.12.0-debug.apk
            $sampleSha256 *./release-artifacts/PisteLab-v0.12.0-release.apk
        """.trimIndent()

        assertEquals(
            sampleSha256,
            ApkIntegrityVerifier.parseChecksumFile(gnuMulti, "PisteLab-v0.12.0-release.apk")
        )
        assertNull(
            ApkIntegrityVerifier.parseChecksumFile(gnuMulti, "PisteLab-v0.99.0-release.apk")
        )

        val bsdFormat = "SHA256 (PisteLab-v0.12.0-release.apk) = ${sampleSha256.uppercase()}"
        assertEquals(
            sampleSha256,
            ApkIntegrityVerifier.parseChecksumFile(bsdFormat, "PisteLab-v0.12.0-release.apk")
        )

        val singleLine = "sha256:$sampleSha256"
        assertEquals(
            sampleSha256,
            ApkIntegrityVerifier.parseChecksumFile(singleLine, "PisteLab-v0.12.0-release.apk")
        )
    }

    @Test
    fun selectChecksumAssetUrl_prefersExactApkSidecarOverGenericChecksumFiles() {
        val assets = listOf(
            "checksums.txt" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.12.0/checksums.txt",
            "PisteLab-v0.12.0-release.apk.sha256" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.12.0/PisteLab-v0.12.0-release.apk.sha256",
            "insecure.sha256" to "http://example.com/insecure.sha256"
        )

        assertEquals(
            "https://github.com/SomPanSveta/PisteLab/releases/download/v0.12.0/PisteLab-v0.12.0-release.apk.sha256",
            ApkIntegrityVerifier.selectChecksumAssetUrl(assets, "PisteLab-v0.12.0-release.apk")
        )

        val onlyGeneric = listOf(
            "checksums.txt" to "https://github.com/SomPanSveta/PisteLab/releases/download/v0.12.0/checksums.txt"
        )
        assertEquals(
            "https://github.com/SomPanSveta/PisteLab/releases/download/v0.12.0/checksums.txt",
            ApkIntegrityVerifier.selectChecksumAssetUrl(onlyGeneric, "PisteLab-v0.12.0-release.apk")
        )

        assertNull(
            ApkIntegrityVerifier.selectChecksumAssetUrl(
                listOf("file.sha256" to "http://insecure.example/file.sha256"),
                "PisteLab-v0.12.0-release.apk"
            )
        )
    }

    @Test
    fun verifyApk_validatesHeaderSizeAndOptionalSha256() {
        assertTrue(ApkIntegrityVerifier.hasApkZipMagicHeader(sampleApkBytes))
        assertFalse(ApkIntegrityVerifier.hasApkZipMagicHeader("<!DOCTYPE html>".toByteArray()))
        assertFalse(ApkIntegrityVerifier.hasApkZipMagicHeader(byteArrayOf(0x50, 0x4B)))

        assertEquals(
            sampleSha256,
            ApkIntegrityVerifier.computeSha256Hex(ByteArrayInputStream(sampleApkBytes))
        )

        assertEquals(
            ApkVerificationResult.Valid(sampleSha256),
            ApkIntegrityVerifier.verifyApk(
                fileSizeBytes = sampleApkBytes.size.toLong(),
                headerBytes = sampleApkBytes.copyOf(4),
                actualSha256Hex = sampleSha256,
                expectedSha256 = "sha256:$sampleSha256"
            )
        )

        assertEquals(
            ApkVerificationResult.Valid(sampleSha256),
            ApkIntegrityVerifier.verifyApk(
                fileSizeBytes = sampleApkBytes.size.toLong(),
                headerBytes = sampleApkBytes.copyOf(4),
                actualSha256Hex = sampleSha256,
                expectedSha256 = null
            )
        )

        assertEquals(
            ApkVerificationResult.EmptyFile,
            ApkIntegrityVerifier.verifyApk(
                fileSizeBytes = 0L,
                headerBytes = sampleApkBytes.copyOf(4),
                actualSha256Hex = sampleSha256,
                expectedSha256 = null
            )
        )

        assertEquals(
            ApkVerificationResult.InvalidApkHeader,
            ApkIntegrityVerifier.verifyApk(
                fileSizeBytes = 1024L,
                headerBytes = "<html>".toByteArray(),
                actualSha256Hex = sampleSha256,
                expectedSha256 = null
            )
        )

        val mismatch = ApkIntegrityVerifier.verifyApk(
            fileSizeBytes = sampleApkBytes.size.toLong(),
            headerBytes = sampleApkBytes.copyOf(4),
            actualSha256Hex = sampleSha256,
            expectedSha256 = "sha256:${"0".repeat(64)}"
        )
        assertTrue(mismatch is ApkVerificationResult.ChecksumMismatch)
    }

    @Test
    fun calculateDownloadPercent_andSanitizeApkFileName_handleEdgeCases() {
        assertEquals(-1, ApkIntegrityVerifier.calculateDownloadPercent(1024L, 0L))
        assertEquals(-1, ApkIntegrityVerifier.calculateDownloadPercent(1024L, -1L))
        assertEquals(0, ApkIntegrityVerifier.calculateDownloadPercent(0L, 1000L))
        assertEquals(50, ApkIntegrityVerifier.calculateDownloadPercent(500L, 1000L))
        assertEquals(100, ApkIntegrityVerifier.calculateDownloadPercent(1200L, 1000L))

        assertEquals(
            "PisteLab-v0.12.0-release.apk",
            ApkIntegrityVerifier.sanitizeApkFileName("../../PisteLab-v0.12.0-release.apk", "v0.12.0")
        )
        assertEquals(
            "PisteLab-v0.12.0-release.apk",
            ApkIntegrityVerifier.sanitizeApkFileName(null, "v0.12.0")
        )
    }
}
