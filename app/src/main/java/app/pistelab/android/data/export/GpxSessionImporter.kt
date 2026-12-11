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
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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

    private val backgroundEnrichmentScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    suspend fun importFromUri(uri: Uri): GpxImportOutcome = withContext(ioDispatcher) {
        val rawBytes = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = stream.readBytes()
                if (buffer.size > MAX_GPX_BYTES) {
                    return@withContext GpxImportOutcome.FileTooLarge
                }
                buffer
            } ?: return@withContext GpxImportOutcome.ReadFailure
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
        } catch (_: GpxParseException) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        } catch (_: Exception) {
            return@withContext GpxImportOutcome.InvalidOrEmptyGpx
        }

        val (finalSession, finalSegments, classifiedPoints) = withContext(defaultDispatcher) {
            val filteredPoints = ElevationFilter().filterAll(parsed.points)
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

        skiSessionRepository.upsertSession(finalSession)
        skiSessionRepository.insertTrackPoints(classifiedPoints)
        skiSessionRepository.replaceSegmentsForSession(
            sessionId = finalSession.id,
            segments = finalSegments
        )

        backgroundEnrichmentScope.launch {
            runCatching {
                osmPisteMatchingService.matchSession(sessionId = finalSession.id)
            }
        }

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
        private const val MAX_GPX_BYTES = 35 * 1024 * 1024 // 35 MB safety ceiling
    }
}
