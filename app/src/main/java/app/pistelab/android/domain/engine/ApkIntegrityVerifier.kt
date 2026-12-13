package app.pistelab.android.domain.engine

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Categorized failure reasons for in-app APK update downloads so the UI layer can display
 * strictly localized error messages via string resources.
 */
enum class UpdateDownloadErrorKind {
    INVALID_URL,
    NETWORK_FAILED,
    HTTP_ERROR,
    INVALID_APK,
    CHECKSUM_MISMATCH,
    STORAGE_ERROR,
    INSTALL_LAUNCH_FAILED
}

/**
 * Reactive state machine for the in-app 1-tap APK self-updater.
 * Pure Kotlin (zero `android.*` imports).
 */
sealed interface AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState

    data class Downloading(
        val percent: Int,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val versionTag: String = ""
    ) : AppUpdateDownloadState {
        val isIndeterminate: Boolean
            get() = totalBytes <= 0L || percent < 0
    }

    data class Verifying(
        val versionTag: String = ""
    ) : AppUpdateDownloadState

    data class ReadyToInstall(
        val file: File,
        val sha256: String,
        val versionTag: String = ""
    ) : AppUpdateDownloadState

    data class Error(
        val message: String,
        val errorKind: UpdateDownloadErrorKind = UpdateDownloadErrorKind.NETWORK_FAILED,
        val versionTag: String = ""
    ) : AppUpdateDownloadState
}

/**
 * Pure-Kotlin result of verifying a downloaded APK file before launching the Android installer.
 */
sealed interface ApkVerificationResult {
    data class Valid(val sha256Hex: String) : ApkVerificationResult
    data object EmptyFile : ApkVerificationResult
    data object InvalidApkHeader : ApkVerificationResult
    data class ChecksumMismatch(
        val expectedSha256Hex: String,
        val actualSha256Hex: String
    ) : ApkVerificationResult
}

/**
 * Pure-Kotlin APK integrity, SHA-256 checksum parsing, and download progress helper.
 * Zero `android.*` imports so all verification logic runs in fast JVM unit tests.
 */
object ApkIntegrityVerifier {

    private val ZIP_LOCAL_FILE_HEADER_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val SHA256_HEX_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private val CHECKSUM_LINE_REGEX = Regex("""^([0-9a-fA-F]{64})(?:\s+\*?(.+))?$""")

    /**
     * Checks that the initial file bytes match the ZIP/APK local file header magic (`PK\x03\x04`).
     */
    fun hasApkZipMagicHeader(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < ZIP_LOCAL_FILE_HEADER_MAGIC.size) return false
        for (i in ZIP_LOCAL_FILE_HEADER_MAGIC.indices) {
            if (headerBytes[i] != ZIP_LOCAL_FILE_HEADER_MAGIC[i]) return false
        }
        return true
    }

    /**
     * Parses a GitHub Release asset `digest` (e.g. `"sha256:abcd..."`) or raw 64-char hex digest.
     * Returns a normalized lowercase 64-char hex string, or `null` if invalid/unsupported.
     */
    fun parseDigest(rawDigest: String?): String? {
        if (rawDigest.isNullOrBlank()) return null
        val trimmed = rawDigest.trim()
        val hexCandidate = when {
            trimmed.startsWith("sha256:", ignoreCase = true) -> trimmed.substring(7).trim()
            trimmed.startsWith("sha-256:", ignoreCase = true) -> trimmed.substring(8).trim()
            trimmed.contains(':') -> return null // Unsupported digest algorithm (e.g. md5:, sha1:)
            else -> trimmed
        }
        return hexCandidate.takeIf { SHA256_HEX_REGEX.matches(it) }?.lowercase(Locale.ROOT)
    }

    /**
     * Parses a `.sha256` / `checksums.txt` / `SHA256SUMS` file and extracts the SHA-256 hex digest
     * for [targetFileName] (or the single digest if the checksum file contains only one entry).
     */
    fun parseChecksumFile(checksumText: String?, targetFileName: String? = null): String? {
        if (checksumText.isNullOrBlank()) return null
        val normalizedTarget = targetFileName?.trim()?.substringAfterLast('/')?.takeIf { it.isNotEmpty() }

        val parsedEntries = mutableListOf<Pair<String, String?>>()
        checksumText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .forEach { line ->
                // Support "sha256:<hex>" single-line format too
                val directDigest = parseDigest(line)
                if (directDigest != null) {
                    parsedEntries.add(directDigest to null)
                    return@forEach
                }

                // Support BSD format: "SHA256 (filename.apk) = <hex>"
                val bsdMatch = Regex("""(?i)^SHA-?256\s*\(([^)]+)\)\s*=\s*([0-9a-fA-F]{64})$""").matchEntire(line)
                if (bsdMatch != null) {
                    val fileName = bsdMatch.groupValues[1].trim().substringAfterLast('/')
                    val hash = bsdMatch.groupValues[2].lowercase(Locale.ROOT)
                    parsedEntries.add(hash to fileName)
                    return@forEach
                }

                // Support GNU sha256sum format: "<hex>  filename.apk" or "<hex> *filename.apk"
                val gnuMatch = CHECKSUM_LINE_REGEX.matchEntire(line)
                if (gnuMatch != null) {
                    val hash = gnuMatch.groupValues[1].lowercase(Locale.ROOT)
                    val rawFile = gnuMatch.groupValues[2].trim().removePrefix("./").substringAfterLast('/')
                        .takeIf { it.isNotEmpty() }
                    parsedEntries.add(hash to rawFile)
                }
            }

        if (parsedEntries.isEmpty()) return null

        if (normalizedTarget != null) {
            val exactMatch = parsedEntries.firstOrNull { (_, file) ->
                file != null && file.equals(normalizedTarget, ignoreCase = true)
            }
            if (exactMatch != null) return exactMatch.first

            // If file has multiple named entries and none matched the target APK, do not guess wrong hash.
            val namedEntries = parsedEntries.filter { it.second != null }
            if (namedEntries.size > 1) return null
            if (namedEntries.size == 1 && !namedEntries.first().second.equals(normalizedTarget, ignoreCase = true)) {
                return null
            }
        }

        return parsedEntries.first().first
    }

    /**
     * Selects the best companion `.sha256` / checksum asset URL from GitHub Release assets
     * `(assetName, downloadUrl)` for the chosen [apkAssetName].
     */
    fun selectChecksumAssetUrl(
        assets: List<Pair<String, String>>,
        apkAssetName: String?
    ): String? {
        val httpsAssets = assets.filter { (_, url) -> url.startsWith("https://", ignoreCase = true) }
        if (httpsAssets.isEmpty()) return null

        if (!apkAssetName.isNullOrBlank()) {
            val exactSidecar = httpsAssets.firstOrNull { (name, _) ->
                name.equals("$apkAssetName.sha256", ignoreCase = true) ||
                    name.equals("$apkAssetName.sha256sum", ignoreCase = true) ||
                    name.equals("$apkAssetName.sha256.txt", ignoreCase = true)
            }
            if (exactSidecar != null) return exactSidecar.second
        }

        val sha256Asset = httpsAssets.firstOrNull { (name, _) ->
            name.endsWith(".sha256", ignoreCase = true) ||
                name.endsWith(".sha256sum", ignoreCase = true) ||
                name.contains("sha256", ignoreCase = true)
        }
        if (sha256Asset != null) return sha256Asset.second

        val checksumsTxt = httpsAssets.firstOrNull { (name, _) ->
            name.equals("checksums.txt", ignoreCase = true) ||
                name.equals("checksums", ignoreCase = true)
        }
        return checksumsTxt?.second
    }

    /**
     * Computes lowercase SHA-256 hex digest of an [InputStream].
     */
    fun computeSha256Hex(stream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return bytesToHex(digest.digest())
    }

    /**
     * Computes lowercase SHA-256 hex digest of a [ByteArray].
     */
    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return bytesToHex(digest.digest(bytes))
    }

    /**
     * Validates downloaded APK integrity: size > 0, valid ZIP/APK magic header, and optional
     * SHA-256 checksum comparison when [expectedSha256] is provided.
     */
    fun verifyApk(
        fileSizeBytes: Long,
        headerBytes: ByteArray,
        actualSha256Hex: String,
        expectedSha256: String?
    ): ApkVerificationResult {
        if (fileSizeBytes <= 0L) return ApkVerificationResult.EmptyFile
        if (!hasApkZipMagicHeader(headerBytes)) return ApkVerificationResult.InvalidApkHeader

        val normalizedActual = actualSha256Hex.trim().lowercase(Locale.ROOT)
        if (!expectedSha256.isNullOrBlank()) {
            val normalizedExpected = parseDigest(expectedSha256)
                ?: return ApkVerificationResult.ChecksumMismatch(
                    expectedSha256Hex = expectedSha256.trim(),
                    actualSha256Hex = normalizedActual
                )
            if (normalizedActual != normalizedExpected) {
                return ApkVerificationResult.ChecksumMismatch(
                    expectedSha256Hex = normalizedExpected,
                    actualSha256Hex = normalizedActual
                )
            }
        }

        return ApkVerificationResult.Valid(sha256Hex = normalizedActual)
    }

    /**
     * Computes integer download percentage in `0..100`, or `-1` when [totalBytes] is unknown (`<= 0`).
     */
    fun calculateDownloadPercent(bytesDownloaded: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L) return -1
        val clampedDownloaded = bytesDownloaded.coerceAtLeast(0L)
        return ((clampedDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
    }

    /**
     * Sanitizes a release tag or filename into a safe local APK filename inside `cacheDir/updates/`.
     */
    fun sanitizeApkFileName(rawAssetName: String?, versionTag: String): String {
        val candidate = rawAssetName
            ?.trim()
            ?.substringAfterLast('/')
            ?.takeIf { it.endsWith(".apk", ignoreCase = true) }
            ?: "PisteLab-${versionTag.trim().ifEmpty { "update" }}-release.apk"

        val safe = candidate.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trimStart('.')
            .ifEmpty { "pistelab-update.apk" }
        return if (safe.endsWith(".apk", ignoreCase = true)) safe else "$safe.apk"
    }

    /**
     * Formats bytes as megabytes (`MB`) as a Double (pure SI/binary MiB helper for UI formatting).
     */
    fun bytesToMegabytes(bytes: Long): Double = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)

    internal fun bytesToHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val hexDigits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hexDigits[v ushr 4]
            chars[i * 2 + 1] = hexDigits[v and 0x0F]
        }
        return String(chars)
    }
}
