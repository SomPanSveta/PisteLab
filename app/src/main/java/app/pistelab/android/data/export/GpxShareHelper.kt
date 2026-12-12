package app.pistelab.android.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.export.EncodedGpxPayload
import app.pistelab.android.domain.export.GpxDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Persists generated GPX 1.1 documents under `cacheDir/exports/` and constructs a permission-granted
 * [Intent.ACTION_SEND] chooser intent via [FileProvider].
 */
@Singleton
class GpxShareHelper @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    suspend fun prepareShareChooserIntent(document: GpxDocument): Intent =
        prepareShareChooserIntent(
            EncodedGpxPayload(
                fileName = document.fileName,
                mimeType = GPX_MIME_TYPE,
                bytes = document.xmlContent.toByteArray(Charsets.UTF_8),
                isGzipCompressed = false
            )
        )

    suspend fun prepareShareChooserIntent(
        payload: EncodedGpxPayload,
        @StringRes chooserTitleResId: Int = R.string.export_gpx_chooser_title
    ): Intent = withContext(ioDispatcher) {
        val exportDir = File(context.cacheDir, EXPORTS_SUBDIR)
        if (!exportDir.exists() && !exportDir.mkdirs()) {
            throw IllegalStateException("Unable to create export cache directory")
        }

        pruneStaleExports(exportDir)

        val sanitizedFileName = payload.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val targetFile = File(exportDir, sanitizedFileName)
        targetFile.writeBytes(payload.bytes)

        val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, targetFile)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = payload.mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, sanitizedFileName)
            clipData = ClipData.newRawUri(sanitizedFileName, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooserTitle = context.getString(chooserTitleResId)
        Intent.createChooser(sendIntent, chooserTitle)
    }

    private fun pruneStaleExports(exportDir: File) {
        val cutoffMs = System.currentTimeMillis() - STALE_EXPORT_MAX_AGE_MS
        exportDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoffMs) {
                runCatching { file.delete() }
            }
        }
    }

    companion object {
        private const val EXPORTS_SUBDIR = "exports"
        private const val GPX_MIME_TYPE = "application/gpx+xml"
        private const val STALE_EXPORT_MAX_AGE_MS = 24L * 60L * 60L * 1_000L
    }
}
