package app.pistelab.wear.data

import android.content.Context
import android.net.Uri
import android.os.Build
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Outcome of finishing an active standalone recording session on the watch.
 */
enum class StandaloneFinishOutcome {
    SAVED_AND_QUEUED,
    DISCARDED_TOO_SHORT,
    NO_ACTIVE_SESSION
}

/**
 * Crash-safe incremental NDJSON store and Wearable Data Layer publisher for standalone watch
 * ski sessions.
 *
 * Each active session streams fixes incrementally to
 * `filesDir/standalone_sessions/<sessionId>.ndjson` and flushes periodically so sudden watch
 * battery death preserves all recorded fixes up to that point.
 *
 * When a session finishes (or an interrupted file is recovered on startup), it is compressed to a
 * GZIP [Asset] and published via `DataClient.putDataItem("/pistelab/standalone_session/$sessionId")`,
 * surviving completely phone-free days and syncing automatically once Bluetooth/Wi-Fi reconnects.
 * Local files and DataItems are removed only once the phone confirms via `/pistelab/standalone_ack`.
 */
object WearStandaloneStore {

    private const val SESSIONS_DIR_NAME = "standalone_sessions"
    private const val FILE_EXTENSION = ".ndjson"
    private const val FLUSH_EVERY_N_POINTS = 5
    private const val MIN_POINTS_TO_SAVE = 2

    private val ioMutex = Mutex()

    private val _pendingSyncCount = MutableStateFlow(0)
    val pendingSyncCount: StateFlow<Int> = _pendingSyncCount.asStateFlow()

    @Volatile
    private var activeSessionId: String? = null
    private var activeHeader: WearStandaloneSessionHeader? = null
    private var activeFile: File? = null
    private var activeWriter: BufferedWriter? = null
    private var activePointCount: Int = 0
    private var pointsSinceFlush: Int = 0

    fun activeSessionIdOrNull(): String? = activeSessionId

    suspend fun beginSession(
        context: Context,
        sessionId: String,
        skiMode: String,
        startedAtEpochMs: Long,
        isNativeMslAltitude: Boolean = false
    ) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            closeActiveWriterLocked()
            val dir = sessionsDir(context.applicationContext)
            val safeId = sanitizeFileSessionId(sessionId)
            val header = WearStandaloneSessionHeader(
                sessionId = safeId,
                skiMode = WearSyncCodec.sanitizeSkiMode(skiMode),
                startedAtEpochMs = startedAtEpochMs.coerceAtLeast(0L),
                endedAtEpochMs = 0L,
                isNativeMslAltitude = isNativeMslAltitude,
                watchModel = resolveWatchModel()
            )
            val file = File(dir, "$safeId$FILE_EXTENSION")
            val writer = BufferedWriter(
                OutputStreamWriter(FileOutputStream(file, false), StandardCharsets.UTF_8)
            )
            writer.write(WearStandaloneSessionCodec.encodeHeaderLine(header))
            writer.newLine()
            writer.flush()

            activeSessionId = safeId
            activeHeader = header
            activeFile = file
            activeWriter = writer
            activePointCount = 0
            pointsSinceFlush = 0
            updatePendingCountLocked(context.applicationContext)
        }
    }

    suspend fun appendPoint(point: WearStandaloneTrackPoint) = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val writer = activeWriter ?: return@withLock
            runCatching {
                writer.write(WearStandaloneSessionCodec.encodePointLine(point))
                writer.newLine()
                activePointCount++
                pointsSinceFlush++
                if (pointsSinceFlush >= FLUSH_EVERY_N_POINTS) {
                    writer.flush()
                    pointsSinceFlush = 0
                }
            }
        }
    }

    suspend fun flushActiveSession() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            runCatching { activeWriter?.flush() }
            pointsSinceFlush = 0
        }
    }

    suspend fun finishSession(
        context: Context,
        endedAtEpochMs: Long
    ): StandaloneFinishOutcome = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val finalized: Pair<String, ByteArray>? = ioMutex.withLock {
            val sessionId = activeSessionId ?: return@withContext StandaloneFinishOutcome.NO_ACTIVE_SESSION
            val file = activeFile
            val header = activeHeader
            closeActiveWriterLocked()

            activeSessionId = null
            activeHeader = null
            activeFile = null
            activePointCount = 0
            pointsSinceFlush = 0

            if (file == null || !file.exists() || header == null) {
                updatePendingCountLocked(appCtx)
                return@withContext StandaloneFinishOutcome.DISCARDED_TOO_SHORT
            }

            val parsed = parseFileLocked(file)
            if (parsed == null || parsed.points.size < MIN_POINTS_TO_SAVE) {
                runCatching { file.delete() }
                updatePendingCountLocked(appCtx)
                return@withContext StandaloneFinishOutcome.DISCARDED_TOO_SHORT
            }

            val finalEndedMs = maxOf(
                endedAtEpochMs,
                parsed.points.maxOf { it.timestampEpochMs },
                parsed.header.startedAtEpochMs
            )
            val updatedHeader = parsed.header.copy(endedAtEpochMs = finalEndedMs)
            val updatedPayload = WearStandaloneSessionPayload(
                header = updatedHeader,
                points = parsed.points
            )
            val rawUtf8Bytes = WearStandaloneSessionCodec.encodeNdjson(updatedPayload)
                .toByteArray(StandardCharsets.UTF_8)
            rewriteBytesAtomicallyLocked(file, rawUtf8Bytes)
            updatePendingCountLocked(appCtx)
            sessionId to rawUtf8Bytes
        }

        if (finalized != null) {
            publishRawBytesToDataLayer(appCtx, finalized.first, finalized.second)
            return@withContext StandaloneFinishOutcome.SAVED_AND_QUEUED
        }
        StandaloneFinishOutcome.DISCARDED_TOO_SHORT
    }

    /**
     * Recovers any interrupted NDJSON files left on disk after an unexpected watch reboot or
     * battery depletion, finalizes them cleanly, and publishes them to the Wearable Data Layer.
     */
    suspend fun recoverInterruptedSessions(context: Context): Int = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val payloadsToPublish = ioMutex.withLock {
            val currentActive = activeSessionId
            val files = listPendingFilesLocked(appCtx, excludeSessionId = currentActive)
            val ready = ArrayList<Pair<String, ByteArray>>()

            for (file in files) {
                val parsed = parseFileLocked(file)
                if (parsed == null || parsed.points.size < MIN_POINTS_TO_SAVE) {
                    runCatching { file.delete() }
                    continue
                }
                val needsFinalize = parsed.header.endedAtEpochMs <= parsed.header.startedAtEpochMs
                val rawBytes = if (needsFinalize) {
                    val lastTs = parsed.points.maxOf { it.timestampEpochMs }
                    val fixedHeader = parsed.header.copy(
                        endedAtEpochMs = maxOf(lastTs, parsed.header.startedAtEpochMs)
                    )
                    val fixed = WearStandaloneSessionPayload(fixedHeader, parsed.points)
                    val encoded = WearStandaloneSessionCodec.encodeNdjson(fixed)
                        .toByteArray(StandardCharsets.UTF_8)
                    rewriteBytesAtomicallyLocked(file, encoded)
                    encoded
                } else {
                    runCatching { file.readBytes() }.getOrElse {
                        WearStandaloneSessionCodec.encodeNdjson(parsed)
                            .toByteArray(StandardCharsets.UTF_8)
                    }
                }
                ready.add(parsed.header.sessionId to rawBytes)
            }
            updatePendingCountLocked(appCtx)
            ready
        }

        var published = 0
        for ((sessionId, rawBytes) in payloadsToPublish) {
            if (publishRawBytesToDataLayer(appCtx, sessionId, rawBytes)) {
                published++
            }
        }
        published
    }

    /**
     * Manually re-publishes every pending standalone session file to the Wearable Data Layer
     * with a fresh timestamp so the connected phone ingests them immediately.
     */
    suspend fun retryPendingSyncs(context: Context): Int = withContext(Dispatchers.IO) {
        recoverInterruptedSessions(context)
    }

    suspend fun refreshPendingCount(context: Context): Int = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            updatePendingCountLocked(context.applicationContext)
        }
    }

    /**
     * Processes a phone `/pistelab/standalone_ack` confirmation.
     * On `IMPORTED` or `DUPLICATE`, deletes both the local NDJSON file and the Wearable DataItem.
     * On `FAILED`, retains the local file so the user can retry sync safely.
     */
    suspend fun onAckReceived(context: Context, ack: WearStandaloneAck) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val safeId = sanitizeFileSessionId(ack.sessionId)
        val shouldDelete = ack.status == WearStandaloneAck.STATUS_IMPORTED ||
            ack.status == WearStandaloneAck.STATUS_DUPLICATE

        if (!shouldDelete) {
            ioMutex.withLock { updatePendingCountLocked(appCtx) }
            return@withContext
        }

        ioMutex.withLock {
            if (safeId != activeSessionId) {
                val file = File(sessionsDir(appCtx), "$safeId$FILE_EXTENSION")
                if (file.exists()) {
                    runCatching { file.delete() }
                }
            }
            updatePendingCountLocked(appCtx)
        }

        // Remove the DataItem from the Wearable Data Layer so it does not linger in GMS storage.
        runCatching {
            val uri = Uri.Builder()
                .scheme("wear")
                .path(WearSyncCodec.standaloneSessionPath(ack.sessionId))
                .build()
            Wearable.getDataClient(appCtx).deleteDataItems(uri).await()
        }
    }

    private suspend fun publishRawBytesToDataLayer(
        appContext: Context,
        sessionId: String,
        rawNdjsonBytes: ByteArray
    ): Boolean {
        val gzipBytes = runCatching {
            WearStandaloneSessionCodec.gzipRawBytes(rawNdjsonBytes)
        }.getOrNull() ?: return false

        return runCatching {
            val asset = Asset.createFromBytes(gzipBytes)
            val request = PutDataMapRequest.create(WearSyncCodec.standaloneSessionPath(sessionId)).apply {
                dataMap.putString(WearSyncCodec.DATA_KEY_SESSION_ID, sessionId)
                dataMap.putAsset(WearSyncCodec.DATA_KEY_TRACK_ASSET, asset)
                dataMap.putLong(WearSyncCodec.DATA_KEY_UPDATED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()

            Wearable.getDataClient(appContext).putDataItem(request).await()
            true
        }.getOrDefault(false)
    }

    private fun closeActiveWriterLocked() {
        runCatching { activeWriter?.flush() }
        runCatching { activeWriter?.close() }
        activeWriter = null
    }

    private fun parseFileLocked(file: File): WearStandaloneSessionPayload? = runCatching {
        val content = file.readText(StandardCharsets.UTF_8)
        WearStandaloneSessionCodec.decodeNdjson(content)
    }.getOrNull()

    private fun rewriteBytesAtomicallyLocked(
        targetFile: File,
        rawUtf8Bytes: ByteArray
    ) {
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        runCatching {
            tempFile.writeBytes(rawUtf8Bytes)
            if (!tempFile.renameTo(targetFile)) {
                targetFile.writeBytes(rawUtf8Bytes)
                runCatching { tempFile.delete() }
            }
        }.onFailure {
            runCatching { tempFile.delete() }
        }
    }

    private fun sessionsDir(appContext: Context): File =
        File(appContext.filesDir, SESSIONS_DIR_NAME).apply { mkdirs() }

    private fun listPendingFilesLocked(
        appContext: Context,
        excludeSessionId: String?
    ): List<File> {
        val dir = sessionsDir(appContext)
        val excludedName = excludeSessionId?.let { "$it$FILE_EXTENSION" }
        return dir.listFiles { f ->
            f.isFile &&
                f.name.endsWith(FILE_EXTENSION) &&
                f.name != excludedName
        }?.sortedBy { it.lastModified() }.orEmpty()
    }

    private fun updatePendingCountLocked(appContext: Context): Int {
        val count = listPendingFilesLocked(appContext, excludeSessionId = activeSessionId).size
        _pendingSyncCount.value = count
        return count
    }

    private fun sanitizeFileSessionId(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "watch_${System.currentTimeMillis()}" }

    private fun resolveWatchModel(): String {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return when {
            model.isBlank() -> manufacturer
            manufacturer.isBlank() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }.take(64)
    }
}
