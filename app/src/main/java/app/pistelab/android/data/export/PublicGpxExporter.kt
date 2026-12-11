package app.pistelab.android.data.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.export.EncodedGpxPayload
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

data class SavedGpxResult(
    val fileName: String,
    val displayPath: String,
    val contentUri: Uri?,
    val sizeBytes: Long,
    val isGzipCompressed: Boolean = false
)

/**
 * Abstraction around public `Downloads/PisteLab/` GPX persistence so [app.pistelab.android.data.remote.strava.StravaWebUploadCoordinator]
 * can be verified deterministically in local JUnit 5 tests without Android framework mocks.
 */
interface GpxPublicSaver {
    fun requiresSafCreateDocument(): Boolean

    suspend fun saveToPublicDownloads(payload: EncodedGpxPayload): SavedGpxResult

    suspend fun saveToSafDocumentUri(
        targetUri: Uri,
        payload: EncodedGpxPayload
    ): SavedGpxResult
}

/**
 * Exports GPX 1.1 (or `.gpx.gz`) files into the user-visible `Downloads/PisteLab/` folder:
 * - On Android 10+ (API 29+): uses `MediaStore.Downloads` with `RELATIVE_PATH = "Download/PisteLab"`
 *   requiring zero runtime storage permissions.
 * - On Android 8–9 (API 26–28): writes to a Storage Access Framework `CreateDocument` URI so the app
 *   never declares deprecated `WRITE_EXTERNAL_STORAGE`.
 */
@Singleton
class PublicGpxExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : GpxPublicSaver {

    override fun requiresSafCreateDocument(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    override suspend fun saveToPublicDownloads(payload: EncodedGpxPayload): SavedGpxResult =
        withContext(ioDispatcher) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                throw UnsupportedOperationException(
                    "Direct MediaStore.Downloads insertion requires API 29+; use SAF CreateDocument on API 26-28"
                )
            }
            saveViaMediaStoreQ(payload)
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStoreQ(payload: EncodedGpxPayload): SavedGpxResult {
        val sanitizedName = sanitizeFileName(payload.fileName)
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        // Remove any previous PisteLab-owned export with the exact same filename so re-exports stay clean
        runCatching {
            resolver.delete(
                collection,
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf(sanitizedName, "$DOWNLOADS_RELATIVE_PATH%")
            )
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, sanitizedName)
            put(MediaStore.MediaColumns.MIME_TYPE, payload.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, DOWNLOADS_RELATIVE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val insertedUri = resolver.insert(collection, values)
            ?: throw IOException("MediaStore.Downloads returned null Uri for $sanitizedName")

        try {
            resolver.openOutputStream(insertedUri, "w")?.use { out ->
                out.write(payload.bytes)
                out.flush()
            } ?: throw IOException("Unable to open OutputStream for $insertedUri")

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(insertedUri, publishValues, null, null)

            val resolvedName = queryDisplayName(insertedUri) ?: sanitizedName
            return SavedGpxResult(
                fileName = resolvedName,
                displayPath = "$DISPLAY_FOLDER_LABEL/$resolvedName",
                contentUri = insertedUri,
                sizeBytes = payload.sizeBytes,
                isGzipCompressed = payload.isGzipCompressed
            )
        } catch (e: Exception) {
            runCatching { resolver.delete(insertedUri, null, null) }
            throw if (e is IOException) e else IOException("Failed saving GPX to Downloads/PisteLab", e)
        }
    }

    override suspend fun saveToSafDocumentUri(
        targetUri: Uri,
        payload: EncodedGpxPayload
    ): SavedGpxResult = withContext(ioDispatcher) {
        val resolver = context.contentResolver
        resolver.openOutputStream(targetUri, "w")?.use { out ->
            out.write(payload.bytes)
            out.flush()
        } ?: throw IOException("Unable to open SAF OutputStream for $targetUri")

        val resolvedName = queryDisplayName(targetUri) ?: sanitizeFileName(payload.fileName)
        SavedGpxResult(
            fileName = resolvedName,
            displayPath = "$DISPLAY_FOLDER_LABEL/$resolvedName",
            contentUri = targetUri,
            sizeBytes = payload.sizeBytes,
            isGzipCompressed = payload.isGzipCompressed
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    companion object {
        const val SUBFOLDER_NAME = "PisteLab"
        const val DISPLAY_FOLDER_LABEL = "Downloads/PisteLab"
        val DOWNLOADS_RELATIVE_PATH: String = "${Environment.DIRECTORY_DOWNLOADS}/$SUBFOLDER_NAME"

        fun sanitizeFileName(raw: String): String =
            raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "PisteLab_export.gpx" }
    }
}
