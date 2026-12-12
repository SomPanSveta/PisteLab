package app.pistelab.android.data.export

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import app.pistelab.android.BuildConfig
import app.pistelab.android.data.local.PisteLabDatabase
import app.pistelab.android.data.local.mapper.toDomain
import app.pistelab.android.data.local.mapper.toEntity
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.export.SeasonBackupManifest
import app.pistelab.android.domain.export.SeasonBackupMapper
import app.pistelab.android.domain.export.SeasonRestoreSummary
import app.pistelab.android.domain.export.SessionBackupPayload
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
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
 * user preferences into a SAF `.zip` file one session at a time (never loading the entire DB into
 * RAM at once). Hardware-encrypted Strava OAuth tokens are intentionally excluded.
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

    suspend fun exportToUri(targetUri: Uri): SeasonExportSummary = withContext(ioDispatcher) {
        val sessionDao = database.skiSessionDao()
        val segmentDao = database.sessionSegmentDao()
        val pointDao = database.trackPointDao()

        val completedSessions = sessionDao.getAllCompletedSessions()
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

        val outputStream = context.contentResolver.openOutputStream(targetUri, "w")
            ?: throw IOException("Unable to open backup destination Uri")

        outputStream.use { rawOut ->
            ZipOutputStream(BufferedOutputStream(rawOut)).use { zipOut ->
                val manifestBytes = json.encodeToString(SeasonBackupManifest.serializer(), manifest)
                    .toByteArray(Charsets.UTF_8)
                zipOut.putNextEntry(ZipEntry(SeasonBackupManifest.MANIFEST_ENTRY_NAME))
                zipOut.write(manifestBytes)
                zipOut.closeEntry()

                for (sessionEntity in completedSessions) {
                    val sessionDomain = sessionEntity.toDomain()
                    val segments = segmentDao.getSegmentsForSession(sessionEntity.id).map { it.toDomain() }
                    val points = pointDao.getTrackPointsForSession(sessionEntity.id).map { it.toDomain() }
                    val payload = SessionBackupPayload(
                        session = SeasonBackupMapper.toDto(sessionDomain),
                        segments = segments.map(SeasonBackupMapper::toDto),
                        trackPoints = points.map(SeasonBackupMapper::toDto)
                    )
                    val entryBytes = json.encodeToString(SessionBackupPayload.serializer(), payload)
                        .toByteArray(Charsets.UTF_8)
                    val safeSessionFile = sessionEntity.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    zipOut.putNextEntry(ZipEntry("${SeasonBackupManifest.SESSIONS_DIR_PREFIX}$safeSessionFile.json"))
                    zipOut.write(entryBytes)
                    zipOut.closeEntry()
                }
            }
        }

        SeasonExportSummary(
            exportedSessions = completedSessions.size,
            exportedGearCount = gearList.size
        )
    }

    suspend fun restoreFromUri(sourceUri: Uri): SeasonRestoreSummary = withContext(ioDispatcher) {
        val sessionDao = database.skiSessionDao()
        val segmentDao = database.sessionSegmentDao()
        val pointDao = database.trackPointDao()

        val existingSessionIds = sessionDao.getAllSessionIds().toHashSet()
        var importedSessions = 0
        var skippedSessions = 0
        var importedGear = 0
        var restoredPrefs = false
        var sawManifest = false
        var totalBytesRead = 0L

        val inputStream = context.contentResolver.openInputStream(sourceUri)
            ?: throw IOException("Unable to open backup source Uri")

        inputStream.use { rawIn ->
            ZipInputStream(BufferedInputStream(rawIn)).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                while (entry != null) {
                    val entryName = entry.name
                    if (!entry.isDirectory && isSafeArchiveEntryName(entryName)) {
                        val remainingBudget = (MAX_TOTAL_UNCOMPRESSED_BYTES - totalBytesRead)
                            .coerceAtLeast(0L)
                            .coerceAtMost(MAX_SINGLE_ENTRY_BYTES.toLong())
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
                                if (manifest.gearItems.isNotEmpty()) {
                                    importedGear = gearRepository.mergeImportedGear(manifest.gearItems)
                                }
                                manifest.preferences?.let { prefsDto ->
                                    userPreferencesRepository.restorePreferences(
                                        SeasonBackupMapper.toDomain(prefsDto)
                                    )
                                    restoredPrefs = true
                                }
                            }

                            entryName.startsWith(SeasonBackupManifest.SESSIONS_DIR_PREFIX) &&
                                entryName.endsWith(".json") -> {
                                val payload = json.decodeFromString(
                                    SessionBackupPayload.serializer(),
                                    bytes.toString(Charsets.UTF_8)
                                )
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
                        }
                    }
                    zipIn.closeEntry()
                    entry = zipIn.nextEntry
                }
            }
        }

        if (!sawManifest && importedSessions == 0 && skippedSessions == 0) {
            throw IOException("Not a valid PisteLab backup archive")
        }

        SeasonRestoreSummary(
            importedSessions = importedSessions,
            skippedSessions = skippedSessions,
            importedGearCount = importedGear,
            restoredPreferences = restoredPrefs
        )
    }

    private fun isSafeArchiveEntryName(name: String): Boolean {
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

    companion object {
        private const val TRACK_POINT_INSERT_CHUNK_SIZE = 500
        private const val MAX_SINGLE_ENTRY_BYTES = 40 * 1024 * 1024 // 40 MB per ski day JSON
        private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 256L * 1024L * 1024L // 256 MB archive cap
    }
}
