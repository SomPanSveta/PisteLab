package app.pistelab.android.data.export

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import app.pistelab.android.BuildConfig
import app.pistelab.android.data.local.PisteLabDatabase
import app.pistelab.android.data.local.mapper.toDomain
import app.pistelab.android.data.local.mapper.toEntity
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.export.SeasonBackupArchiveCodec
import app.pistelab.android.domain.export.SeasonBackupManifest
import app.pistelab.android.domain.export.SeasonBackupMapper
import app.pistelab.android.domain.export.SeasonRestoreSummary
import app.pistelab.android.domain.export.SessionBackupPayload
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

data class SeasonExportSummary(
    val exportedSessions: Int,
    val exportedGearCount: Int
)

/**
 * Streaming `.zip` full-season backup and non-destructive restore manager.
 *
 * Exports all completed ski sessions (with segments and track points), gear locker items, and
 * user preferences into a `.zip` stream one session at a time (never loading the entire DB into
 * RAM at once). Hardware-encrypted Strava OAuth tokens and WebDAV credentials are intentionally
 * excluded.
 *
 * On restore, skips existing session IDs, forces `TrackPointEntity.id = 0L` so auto-generated PKs
 * never overwrite existing local points, merges gear items by ID preserving service timestamps,
 * and protects against zip-slip paths and oversized zip-bomb entries.
 */
@Singleton
class SeasonBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: PisteLabDatabase,
    private val gearRepository: GearRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    fun suggestedBackupFileName(nowEpochMs: Long = System.currentTimeMillis()): String {
        val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(nowEpochMs))
        return "PisteLab_Backup_$stamp.zip"
    }

    suspend fun getCompletedSessionCount(): Int = withContext(ioDispatcher) {
        database.skiSessionDao().getAllCompletedSessions().size
    }

    suspend fun exportToUri(targetUri: Uri): SeasonExportSummary = withContext(ioDispatcher) {
        val outputStream = context.contentResolver.openOutputStream(targetUri, "w")
            ?: throw IOException("Unable to open backup destination Uri")
        outputStream.use { rawOut ->
            exportToOutputStream(rawOut)
        }
    }

    suspend fun exportToOutputStream(outputStream: OutputStream): SeasonExportSummary =
        withContext(ioDispatcher) {
            val sessionDao = database.skiSessionDao()
            val segmentDao = database.sessionSegmentDao()
            val pointDao = database.trackPointDao()

            val completedSessions = sessionDao.getAllCompletedSessions()
            val sessionsById = completedSessions.associateBy { it.id }
            val gearList = gearRepository.getGearList()
            val prefs = userPreferencesRepository.userPreferences.first()

            val manifest = SeasonBackupManifest(
                schemaVersion = SeasonBackupManifest.CURRENT_SCHEMA_VERSION,
                appVersionName = BuildConfig.VERSION_NAME,
                exportedAtEpochMs = System.currentTimeMillis(),
                sessionIds = completedSessions.map { it.id },
                gearItems = gearList,
                preferences = SeasonBackupMapper.toDto(prefs)
            )

            SeasonBackupArchiveCodec.writeArchive(
                outputStream = outputStream,
                manifest = manifest,
                json = json
            ) { sessionId ->
                val sessionEntity = sessionsById[sessionId] ?: return@writeArchive null
                val sessionDomain = sessionEntity.toDomain()
                val segments = segmentDao.getSegmentsForSession(sessionEntity.id).map { it.toDomain() }
                val points = pointDao.getTrackPointsForSession(sessionEntity.id).map { it.toDomain() }
                SessionBackupPayload(
                    session = SeasonBackupMapper.toDto(sessionDomain),
                    segments = segments.map(SeasonBackupMapper::toDto),
                    trackPoints = points.map(SeasonBackupMapper::toDto)
                )
            }

            SeasonExportSummary(
                exportedSessions = completedSessions.size,
                exportedGearCount = gearList.size
            )
        }

    suspend fun restoreFromUri(sourceUri: Uri): SeasonRestoreSummary = withContext(ioDispatcher) {
        val inputStream = context.contentResolver.openInputStream(sourceUri)
            ?: throw IOException("Unable to open backup source Uri")
        inputStream.use { rawIn ->
            restoreFromInputStream(rawIn)
        }
    }

    suspend fun restoreFromInputStream(inputStream: InputStream): SeasonRestoreSummary =
        withContext(ioDispatcher) {
            val sessionDao = database.skiSessionDao()
            val segmentDao = database.sessionSegmentDao()
            val pointDao = database.trackPointDao()

            val existingSessionIds = sessionDao.getAllSessionIds().toHashSet()
            var importedSessions = 0
            var skippedSessions = 0
            var importedGear = 0
            var restoredPrefs = false

            SeasonBackupArchiveCodec.readArchive(
                inputStream = inputStream,
                json = json,
                onManifest = { manifest ->
                    if (manifest.gearItems.isNotEmpty()) {
                        importedGear = gearRepository.mergeImportedGear(manifest.gearItems)
                    }
                    manifest.preferences?.let { prefsDto ->
                        userPreferencesRepository.restorePreferences(
                            SeasonBackupMapper.toDomain(prefsDto)
                        )
                        restoredPrefs = true
                    }
                },
                onSessionPayload = { payload ->
                    val sessionDomain = SeasonBackupMapper.toDomain(payload.session)
                    if (sessionDomain.id.isBlank() || !existingSessionIds.add(sessionDomain.id)) {
                        skippedSessions++
                    } else {
                        val sessionEntity = sessionDomain.copy(isRecording = false).toEntity()
                        val segmentEntities = payload.segments.map { segDto ->
                            SeasonBackupMapper.toDomain(segDto).toEntity()
                        }
                        val pointEntities = payload.trackPoints.map { ptDto ->
                            // Force id = 0L so auto-generated PKs never collide with existing rows
                            SeasonBackupMapper.toDomain(sessionDomain.id, ptDto)
                                .toEntity()
                                .copy(id = 0L)
                        }
                        database.withTransaction {
                            sessionDao.upsertSession(sessionEntity)
                            if (segmentEntities.isNotEmpty()) {
                                segmentDao.upsertSegments(segmentEntities)
                            }
                            pointEntities.chunked(TRACK_POINT_INSERT_CHUNK_SIZE).forEach { chunk ->
                                pointDao.insertTrackPoints(chunk)
                            }
                        }
                        importedSessions++
                    }
                }
            )

            SeasonRestoreSummary(
                importedSessions = importedSessions,
                skippedSessions = skippedSessions,
                importedGearCount = importedGear,
                restoredPreferences = restoredPrefs
            )
        }

    companion object {
        private const val TRACK_POINT_INSERT_CHUNK_SIZE = 500
    }
}
