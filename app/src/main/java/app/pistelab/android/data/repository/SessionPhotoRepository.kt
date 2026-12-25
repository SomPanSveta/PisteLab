package app.pistelab.android.data.repository

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.SessionPhotoMatcher
import app.pistelab.android.domain.model.SessionPhotoPin
import app.pistelab.android.domain.model.TrackPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Reads EXIF GPS/timestamp metadata from user-selected photos or the device gallery (`MediaStore`)
 * and persists matched [SessionPhotoPin] lists as lightweight per-session JSON sidecar files under
 * `filesDir/session_photos/` (zero Room database schema migration required).
 */
@Singleton
class SessionPhotoRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val listSerializer = ListSerializer(SessionPhotoPin.serializer())
    private val pinsCache = ConcurrentHashMap<String, List<SessionPhotoPin>>()

    private val photosDir: File by lazy {
        File(context.filesDir, PHOTOS_DIR_NAME).apply { mkdirs() }
    }

    suspend fun getPinsForSession(sessionId: String): List<SessionPhotoPin> {
        if (sessionId.isBlank()) return emptyList()
        pinsCache[sessionId]?.let { return it }
        return withContext(ioDispatcher) {
            pinsCache[sessionId]?.let { return@withContext it }
            val file = sidecarFile(sessionId)
            val loaded = if (!file.isFile || file.length() == 0L) {
                emptyList()
            } else {
                runCatching {
                    json.decodeFromString(listSerializer, file.readText(Charsets.UTF_8))
                }.getOrDefault(emptyList())
            }
            pinsCache[sessionId] = loaded
            loaded
        }
    }

    suspend fun attachPickedPhotos(
        sessionId: String,
        uris: List<Uri>,
        trackPoints: List<TrackPoint>
    ): List<SessionPhotoPin> = withContext(ioDispatcher) {
        if (uris.isEmpty() || trackPoints.isEmpty()) return@withContext getPinsForSession(sessionId)

        val candidates = ArrayList<SessionPhotoMatcher.RawPhotoCandidate>(uris.size)
        for (uri in uris) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val meta = extractExifMetadata(uri)
            // If user explicitly picked a photo lacking both GPS and matching timestamp,
            // fall back to session midpoint so the user's explicit pick is never silently dropped.
            val fallbackTime = meta.takenAtEpochMs ?: trackPoints[trackPoints.size / 2].timestampEpochMs
            candidates.add(
                SessionPhotoMatcher.RawPhotoCandidate(
                    id = UUID.randomUUID().toString(),
                    contentUri = uri.toString(),
                    exifLatitude = meta.lat,
                    exifLongitude = meta.lon,
                    exifAltitudeMeters = meta.alt,
                    takenAtEpochMs = fallbackTime
                )
            )
        }

        val matched = SessionPhotoMatcher.matchToSession(candidates, trackPoints)
        val existing = getPinsForSession(sessionId)
        val merged = (existing + matched).distinctBy { it.contentUri }
        savePins(sessionId, merged)
        merged
    }

    suspend fun scanGalleryForSessionWindow(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long,
        trackPoints: List<TrackPoint>
    ): List<SessionPhotoPin> = withContext(ioDispatcher) {
        if (trackPoints.isEmpty()) return@withContext getPinsForSession(sessionId)
        val windowStartSec = (startEpochMs - GALLERY_WINDOW_MARGIN_MS) / 1_000L
        val windowEndSec = (endEpochMs + GALLERY_WINDOW_MARGIN_MS) / 1_000L

        val candidates = ArrayList<SessionPhotoMatcher.RawPhotoCandidate>()
        runCatching {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED
            )
            val selection = "${MediaStore.Images.Media.DATE_ADDED} BETWEEN ? AND ?"
            val args = arrayOf(windowStartSec.toString(), windowEndSec.toString())
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val dateTakenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                while (cursor.moveToNext() && candidates.size < MAX_AUTO_SCAN_PHOTOS) {
                    val mediaId = cursor.getLong(idCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)
                    val exif = extractExifMetadata(uri)
                    val dateTakenMs = if (dateTakenCol >= 0) cursor.getLong(dateTakenCol).takeIf { it > 0L } else null
                    candidates.add(
                        SessionPhotoMatcher.RawPhotoCandidate(
                            id = "ms_$mediaId",
                            contentUri = uri.toString(),
                            exifLatitude = exif.lat,
                            exifLongitude = exif.lon,
                            exifAltitudeMeters = exif.alt,
                            takenAtEpochMs = exif.takenAtEpochMs ?: dateTakenMs
                        )
                    )
                }
            }
        }

        val matched = SessionPhotoMatcher.matchToSession(candidates, trackPoints)
        val existing = getPinsForSession(sessionId)
        val merged = (existing + matched).distinctBy { it.contentUri }
        savePins(sessionId, merged)
        merged
    }

    suspend fun removePin(sessionId: String, pinId: String): List<SessionPhotoPin> = withContext(ioDispatcher) {
        val updated = getPinsForSession(sessionId).filterNot { it.id == pinId }
        savePins(sessionId, updated)
        updated
    }

    /**
     * Migrates and combines photo pins from [sourceSessionIds] into [targetSessionId],
     * deduplicating by `contentUri` and cleaning up replaced sidecar files.
     */
    suspend fun mergeSessionPhotos(
        sourceSessionIds: List<String>,
        targetSessionId: String
    ): List<SessionPhotoPin> = withContext(ioDispatcher) {
        val combined = ArrayList<SessionPhotoPin>()
        for (sourceId in sourceSessionIds) {
            combined.addAll(getPinsForSession(sourceId))
        }
        val deduplicated = combined
            .distinctBy { it.contentUri }
            .sortedBy { it.takenAtEpochMs }
        if (deduplicated.isNotEmpty()) {
            savePins(targetSessionId, deduplicated)
        }
        for (sourceId in sourceSessionIds) {
            if (sourceId != targetSessionId) {
                pinsCache.remove(sourceId)
                runCatching { sidecarFile(sourceId).delete() }
            }
        }
        deduplicated
    }

    suspend fun decodeThumbnail(contentUri: String, maxDimPx: Int = 240): Bitmap? = withContext(ioDispatcher) {
        runCatching {
            val uri = contentUri.toUri()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= maxDimPx &&
                bounds.outHeight / (sampleSize * 2) >= maxDimPx
            ) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    private data class ExifMeta(
        val lat: Double? = null,
        val lon: Double? = null,
        val alt: Double? = null,
        val takenAtEpochMs: Long? = null
    )

    private fun extractExifMetadata(uri: Uri): ExifMeta {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val latLong = exif.latLong
                val alt = exif.getAltitude(Double.NaN).takeIf { it.isFinite() }
                val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                val takenMs = parseExifDateToEpochMs(rawDate)
                ExifMeta(
                    lat = latLong?.getOrNull(0),
                    lon = latLong?.getOrNull(1),
                    alt = alt,
                    takenAtEpochMs = takenMs
                )
            } ?: ExifMeta()
        }.getOrDefault(ExifMeta())
    }

    private fun parseExifDateToEpochMs(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val ldt = LocalDateTime.parse(raw.trim(), EXIF_DATE_FORMATTER)
            ldt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun savePins(sessionId: String, pins: List<SessionPhotoPin>) {
        pinsCache[sessionId] = pins
        val file = sidecarFile(sessionId)
        runCatching {
            if (pins.isEmpty()) {
                file.delete()
            } else {
                val payload = json.encodeToString(listSerializer, pins)
                file.writeText(payload, Charsets.UTF_8)
            }
        }
    }

    private fun sidecarFile(sessionId: String): File {
        val safeName = sessionId.replace(SAFE_FILE_NAME_REGEX, "_")
        return File(photosDir, "$safeName.json")
    }

    companion object {
        private const val PHOTOS_DIR_NAME = "session_photos"
        private const val GALLERY_WINDOW_MARGIN_MS = 15L * 60L * 1_000L
        private const val MAX_AUTO_SCAN_PHOTOS = 40
        private val SAFE_FILE_NAME_REGEX = Regex("[^A-Za-z0-9._-]")
        private val EXIF_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")
    }
}
