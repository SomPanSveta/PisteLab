package app.pistelab.android.data.export

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.pistelab.android.R
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.data.remote.SessionEnrichmentWorkScheduler
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.export.FitParseException
import app.pistelab.android.domain.export.FitParser
import app.pistelab.android.domain.export.GpxParseException
import app.pistelab.android.domain.export.GpxParser
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

sealed interface GpxImportOutcome {
    data class Success(
        val sessionId: String,
        val importedPointsCount: Int,
        val validRunsCount: Int
    ) : GpxImportOutcome

    data object DuplicateSkipped : GpxImportOutcome
    data object FileTooLarge : GpxImportOutcome
    data object InvalidOrEmptyGpx : GpxImportOutcome
    data object ReadFailure : GpxImportOutcome
}

data class BatchTrackImportSummary(
    val importedSessionIds: List<String>,
    val duplicateSkippedCount: Int,
    val failedCount: Int
)

@Singleton
class GpxSessionImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val gpxParser: GpxParser,
    private val fitParser: FitParser,
    private val skiSessionRepository: SkiSessionRepository,
    private val gearRepository: GearRepository,
    private val terrariumDemSampler: TerrariumDemElevationSampler,
    private val sessionEnrichmentWorkScheduler: SessionEnrichmentWorkScheduler,
    private val autoBackupWorkScheduler: AutoBackupWorkScheduler,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    suspend fun importMultipleFromUris(
        uris: List<Uri>,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): BatchTrackImportSummary = withContext(ioDispatcher) {
        if (uris.isEmpty()) return@withContext BatchTrackImportSummary(emptyList(), 0, 0)
        val existingStarts = skiSessionRepository.observeAllSessions().first()
            .filter { !it.isRecording }
            .map { it.startTimeEpochMs }
            .toMutableList()

        val importedIds = ArrayList<String>(uris.size)
        var duplicateCount = 0
        var failedCount = 0

        uris.forEachIndexed { index, uri ->
            onProgress(index + 1, uris.size)
            when (
                val outcome = importFromUriInternal(
                    uri = uri,
                    existingSessionStartTimes = if (uris.size > 1) existingStarts else null
                )
            ) {
                is GpxImportOutcome.Success -> {
                    importedIds.add(outcome.sessionId)
                    skiSessionRepository.getSessionById(outcome.sessionId)?.let {
                        existingStarts.add(it.startTimeEpochMs)
                    }
                }
                GpxImportOutcome.DuplicateSkipped -> duplicateCount++
                GpxImportOutcome.FileTooLarge,
                GpxImportOutcome.InvalidOrEmptyGpx,
                GpxImportOutcome.ReadFailure -> failedCount++
            }
        }
        BatchTrackImportSummary(
            importedSessionIds = importedIds,
            duplicateSkippedCount = duplicateCount,
            failedCount = failedCount
        )
    }

    suspend fun importFromUri(uri: Uri): GpxImportOutcome = withContext(ioDispatcher) {
        importFromUriInternal(uri = uri, existingSessionStartTimes = null)
    }

    private suspend fun importFromUriInternal(
        uri: Uri,
        existingSessionStartTimes: List<Long>?
    ): GpxImportOutcome = withContext(ioDispatcher) {
        val rawBytes = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readBoundedBytes(stream, MAX_GPX_BYTES)
                    ?: return@withContext GpxImportOutcome.FileTooLarge
            } ?: return@withContext GpxImportOutcome.ReadFailure
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            return@withContext GpxImportOutcome.ReadFailure
        }

        if (rawBytes.isEmpty()) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        }

        val fallbackFileTitle = resolveDisplayNameWithoutExtension(uri)
        val sessionId = UUID.randomUUID().toString()

        val parsed = try {
            withContext(defaultDispatcher) {
                if (FitParser.isFitHeader(rawBytes)) {
                    fitParser.parseBytes(
                        bytes = rawBytes,
                        targetSessionId = sessionId
                    )
                } else {
                    gpxParser.parseStream(
                        inputStream = ByteArrayInputStream(rawBytes),
                        targetSessionId = sessionId,
                        fallbackStartEpochMs = System.currentTimeMillis()
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: FitParseException) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        } catch (_: GpxParseException) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        } catch (_: Exception) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        }

        if (parsed.points.size < 2) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        }

        val candidateStartMs = parsed.points.minOf { it.timestampEpochMs }
        if (existingSessionStartTimes != null &&
            existingSessionStartTimes.any { abs(it - candidateStartMs) <= DUPLICATE_START_TOLERANCE_MS }
        ) {
            return@withContext GpxImportOutcome.DuplicateSkipped
        }

        val demLookup = runCatching {
            terrariumDemSampler.prepareLookupForPoints(
                points = parsed.points,
                networkTimeoutMs = IMPORT_DEM_TIMEOUT_MS
            )
        }.getOrNull()

        val resolvedTitle = parsed.title
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: fallbackFileTitle
            ?: context.getString(R.string.tracking_default_session_title)

        val defaultGearId = gearRepository.getGearList()
            .firstOrNull { it.isDefault }
            ?.id

        val processingResult = withContext(defaultDispatcher) {
            val startEpochMs = parsed.points.minOf { it.timestampEpochMs }
            val endEpochMs = parsed.points.maxOf { it.timestampEpochMs }
            val baseSession = SkiSession(
                id = sessionId,
                title = resolvedTitle,
                resortName = null,
                mode = parsed.detectedMode,
                startTimeEpochMs = startEpochMs,
                endTimeEpochMs = endEpochMs,
                isRecording = false,
                gearId = defaultGearId
            )
            TrimProcessor().processSession(
                session = baseSession,
                originalPoints = parsed.points,
                recomputeElevationFusion = true,
                demLookup = demLookup
            )
        }

        val finalSession = processingResult.session
        val finalSegments = processingResult.segments
        val classifiedPoints = processingResult.classifiedPoints

        if (classifiedPoints.size < 2) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        }

        skiSessionRepository.saveImportedSession(
            session = finalSession,
            points = classifiedPoints,
            segments = finalSegments
        )

        sessionEnrichmentWorkScheduler.enqueueForSession(finalSession.id)
        autoBackupWorkScheduler.markDataDirtyAndSchedule()

        GpxImportOutcome.Success(
            sessionId = finalSession.id,
            importedPointsCount = classifiedPoints.size,
            validRunsCount = finalSession.runCount
        )
    }

    private fun resolveDisplayNameWithoutExtension(uri: Uri): String? {
        val rawName = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment

        return rawName
            ?.substringBeforeLast('.')
            ?.replace('_', ' ')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    companion object {
        internal const val MAX_GPX_BYTES = 35 * 1024 * 1024 // 35 MB safety ceiling
        private const val IMPORT_DEM_TIMEOUT_MS = 6_000L
        private const val DUPLICATE_START_TOLERANCE_MS = 60_000L

        /**
         * Reads at most [maxBytes] from [inputStream] in bounded chunks, returning `null`
         * immediately if the stream exceeds [maxBytes] so oversized files never cause OOM.
         */
        internal fun readBoundedBytes(inputStream: InputStream, maxBytes: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            var totalRead = 0
            while (true) {
                val read = inputStream.read(chunk)
                if (read < 0) break
                totalRead += read
                if (totalRead > maxBytes) {
                    return null
                }
                out.write(chunk, 0, read)
            }
            return out.toByteArray()
        }
    }
}
