package app.pistelab.android.domain.export

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json

/**
 * Pure-Kotlin streaming ZIP codec for PisteLab full-season backup archives.
 *
 * Encodes `manifest.json` + one `sessions/<id>.json` entry per session directly to any
 * [OutputStream] without buffering the full archive in RAM, and decodes from any [InputStream]
 * with zip-slip path filtering, schema-version verification, and uncompressed byte caps.
 */
object SeasonBackupArchiveCodec {

    const val MAX_SINGLE_ENTRY_BYTES: Int = 40 * 1024 * 1024 // 40 MB per ski day JSON
    const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 256L * 1024L * 1024L // 256 MB archive cap

    private val unsafeFileCharRegex = Regex("[^A-Za-z0-9._-]")

    /**
     * Streams [manifest] and each [SessionBackupPayload] fetched lazily via [sessionPayloadProvider]
     * into [outputStream] as a ZIP archive without closing [outputStream].
     */
    suspend fun writeArchive(
        outputStream: OutputStream,
        manifest: SeasonBackupManifest,
        json: Json,
        sessionPayloadProvider: suspend (sessionId: String) -> SessionBackupPayload?
    ) {
        ZipOutputStream(BufferedOutputStream(NonClosingOutputStream(outputStream))).use { zipOut ->
            val manifestBytes = json.encodeToString(SeasonBackupManifest.serializer(), manifest)
                .toByteArray(Charsets.UTF_8)
            zipOut.putNextEntry(ZipEntry(SeasonBackupManifest.MANIFEST_ENTRY_NAME))
            zipOut.write(manifestBytes)
            zipOut.closeEntry()

            for (sessionId in manifest.sessionIds) {
                val payload = sessionPayloadProvider(sessionId) ?: continue
                val entryBytes = json.encodeToString(SessionBackupPayload.serializer(), payload)
                    .toByteArray(Charsets.UTF_8)
                val safeSessionFile = sessionId.replace(unsafeFileCharRegex, "_")
                zipOut.putNextEntry(
                    ZipEntry("${SeasonBackupManifest.SESSIONS_DIR_PREFIX}$safeSessionFile.json")
                )
                zipOut.write(entryBytes)
                zipOut.closeEntry()
            }
        }
    }

    /**
     * Reads a PisteLab backup ZIP archive from [inputStream] without closing [inputStream],
     * invoking [onManifest] and [onSessionPayload] incrementally as each entry is unpacked.
     *
     * @throws IOException if the archive exceeds safety size limits, uses an unsupported schema
     * version, or contains neither a manifest nor any session entries.
     */
    suspend fun readArchive(
        inputStream: InputStream,
        json: Json,
        maxSingleEntryBytes: Int = MAX_SINGLE_ENTRY_BYTES,
        maxTotalUncompressedBytes: Long = MAX_TOTAL_UNCOMPRESSED_BYTES,
        onManifest: suspend (SeasonBackupManifest) -> Unit,
        onSessionPayload: suspend (SessionBackupPayload) -> Unit
    ) {
        var sawManifest = false
        var sessionEntriesSeen = 0
        var totalBytesRead = 0L

        ZipInputStream(BufferedInputStream(NonClosingInputStream(inputStream))).use { zipIn ->
            var entry: ZipEntry? = zipIn.nextEntry
            while (entry != null) {
                val entryName = entry.name
                if (!entry.isDirectory && isSafeArchiveEntryName(entryName)) {
                    val remainingBudget = (maxTotalUncompressedBytes - totalBytesRead)
                        .coerceAtLeast(0L)
                        .coerceAtMost(maxSingleEntryBytes.toLong())
                        .toInt()
                    if (remainingBudget <= 0) {
                        throw IOException("Backup archive exceeds safety size limit")
                    }
                    val bytes = readBoundedEntryBytes(zipIn, remainingBudget)
                    totalBytesRead += bytes.size

                    when {
                        entryName == SeasonBackupManifest.MANIFEST_ENTRY_NAME -> {
                            val manifest = json.decodeFromString(
                                SeasonBackupManifest.serializer(),
                                bytes.toString(Charsets.UTF_8)
                            )
                            if (manifest.schemaVersion > SeasonBackupManifest.CURRENT_SCHEMA_VERSION) {
                                throw IOException("Unsupported backup schema v${manifest.schemaVersion}")
                            }
                            sawManifest = true
                            onManifest(manifest)
                        }

                        entryName.startsWith(SeasonBackupManifest.SESSIONS_DIR_PREFIX) &&
                            entryName.endsWith(".json") -> {
                            val payload = json.decodeFromString(
                                SessionBackupPayload.serializer(),
                                bytes.toString(Charsets.UTF_8)
                            )
                            sessionEntriesSeen++
                            onSessionPayload(payload)
                        }
                    }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }

        if (!sawManifest && sessionEntriesSeen == 0) {
            throw IOException("Not a valid PisteLab backup archive")
        }
    }

    internal fun isSafeArchiveEntryName(name: String): Boolean {
        if (name.isBlank() || name.startsWith("/") || name.startsWith("\\")) return false
        if (name.contains("..") || name.contains("\\")) return false
        return true
    }

    private fun readBoundedEntryBytes(zipIn: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = zipIn.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("Archive entry exceeds safety limit ($maxBytes bytes)")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private class NonClosingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
        }

        override fun close() {
            flush()
        }
    }

    private class NonClosingInputStream(input: InputStream) : FilterInputStream(input) {
        override fun close() {
            // Leave underlying stream lifecycle to the caller.
        }
    }
}
