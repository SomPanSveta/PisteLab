package app.pistelab.android.data.export

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.pistelab.android.R
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.ElevationFilter
import app.pistelab.android.domain.engine.MetricsCalculator
import app.pistelab.android.domain.engine.SegmentationEngine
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

sealed interface GpxImportOutcome {
    data class Success(
        val sessionId: String,
        val importedPointsCount: Int,
        val validRunsCount: Int
    ) : GpxImportOutcome

    data object FileTooLarge : GpxImportOutcome
    data object InvalidOrEmptyGpx : GpxImportOutcome
    data object ReadFailure : GpxImportOutcome
}

@Singleton
class GpxSessionImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val gpxParser: GpxParser,
    private val skiSessionRepository: SkiSessionRepository,
    private val gearRepository: GearRepository,
    private val osmPisteMatchingService: OsmPisteMatchingService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    suspend fun importFromUri(uri: Uri): GpxImportOutcome = withContext(ioDispatcher) {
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
                gpxParser.parseStream(
                    inputStream = ByteArrayInputStream(rawBytes),
                    targetSessionId = sessionId,
                    fallbackStartEpochMs = System.currentTimeMillis()
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: GpxParseException) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        } catch (_: Exception) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        }

        val (finalSession, finalSegments, classifiedPoints) = withContext(defaultDispatcher) {
            val filteredPoints = ElevationFilter().smoothTrack(parsed.points)
            if (filteredPoints.size < 2) {
                return@withContext Triple(null, emptyList(), emptyList())
            }

            val segEngine = SegmentationEngine()
            val analysis = segEngine.analyze(
                points = filteredPoints,
                sessionId = sessionId,
                mode = parsed.detectedMode
            )

            val resolvedTitle = parsed.title
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: fallbackFileTitle
                ?: context.getString(R.string.tracking_default_session_title)

            val defaultGearId = gearRepository.getGearList()
                .firstOrNull { it.isDefault }
                ?.id

            val baseSession = SkiSession(
                id = sessionId,
                title = resolvedTitle,
                resortName = null,
                mode = parsed.detectedMode,
                startTimeEpochMs = analysis.classifiedPoints.first().timestampEpochMs,
                endTimeEpochMs = analysis.classifiedPoints.last().timestampEpochMs,
                isRecording = false,
                gearId = defaultGearId
            )

            val aggregated = MetricsCalculator().aggregateSession(
                baseSession = baseSession,
                points = analysis.classifiedPoints,
                segments = analysis.segments,
                suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs
            )

            Triple(aggregated, analysis.segments, analysis.classifiedPoints)
        }

        if (finalSession == null || classifiedPoints.isEmpty()) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        }

        skiSessionRepository.saveImportedSession(
            session = finalSession,
            points = classifiedPoints,
            segments = finalSegments
        )

        osmPisteMatchingService.matchSessionAutomatically(finalSession.id)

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
