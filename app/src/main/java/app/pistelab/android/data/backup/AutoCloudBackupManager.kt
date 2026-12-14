package app.pistelab.android.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import app.pistelab.android.data.export.SeasonBackupManager
import app.pistelab.android.data.export.SeasonExportSummary
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.backup.AutoBackupConfig
import app.pistelab.android.domain.backup.AutoBackupErrorKind
import app.pistelab.android.domain.backup.AutoBackupPolicy
import app.pistelab.android.domain.backup.AutoBackupResult
import app.pistelab.android.domain.backup.AutoBackupSkipReason
import app.pistelab.android.domain.backup.BackupSnapshotDescriptor
import app.pistelab.android.domain.backup.CloudBackupDestinationType
import app.pistelab.android.domain.backup.WebDavUrlValidation
import app.pistelab.android.domain.export.SeasonRestoreSummary
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody

class AutoCloudBackupException(
    val errorKind: AutoBackupErrorKind,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

/**
 * Executes Automatic Cloud Backups and cloud restores against the configured destination:
 * - [CloudBackupDestinationType.SAF_FILE]: single SAF document (e.g. Google Drive, Nextcloud, local)
 * - [CloudBackupDestinationType.SAF_FOLDER]: SAF document tree with timestamped `.zip` snapshot rotation
 * - [CloudBackupDestinationType.WEBDAV]: HTTPS WebDAV `PUT` / `GET` via OkHttp with Basic Auth
 *
 * Refuses to overwrite remote backups when local completed session history is empty so a fresh
 * reinstall never clobbers an existing cloud backup before restore.
 */
@Singleton
class AutoCloudBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repository: AutoCloudBackupRepository,
    private val seasonBackupManager: SeasonBackupManager,
    private val okHttpClient: OkHttpClient,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val backupMutex = Mutex()

    private val webDavClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    suspend fun runBackupNow(
        onlyIfDue: Boolean = false,
        minIntervalMs: Long = 0L
    ): AutoBackupResult = withContext(ioDispatcher) {
        backupMutex.withLock {
            val state = repository.getState()
            val config = state.config
            val nowMs = System.currentTimeMillis()

            if (!config.isConfigured) {
                return@withLock if (onlyIfDue) {
                    AutoBackupResult.Skipped(AutoBackupSkipReason.NOT_CONFIGURED)
                } else {
                    repository.recordFailure(AutoBackupErrorKind.INVALID_DESTINATION)
                    AutoBackupResult.Failure(
                        errorKind = AutoBackupErrorKind.INVALID_DESTINATION,
                        isTransient = false
                    )
                }
            }

            if (onlyIfDue) {
                if (!config.enabled) {
                    return@withLock AutoBackupResult.Skipped(AutoBackupSkipReason.DISABLED)
                }
                if (!AutoBackupPolicy.isBackupDue(config, state.status, nowMs, minIntervalMs)) {
                    return@withLock AutoBackupResult.Skipped(AutoBackupSkipReason.UP_TO_DATE)
                }
            }

            // Never clobber a remote cloud backup with an empty local database (e.g. fresh reinstall).
            val completedCount = try {
                seasonBackupManager.getCompletedSessionCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                repository.recordFailure(AutoBackupErrorKind.IO_ERROR)
                return@withLock AutoBackupResult.Failure(
                    errorKind = AutoBackupErrorKind.IO_ERROR,
                    isTransient = true,
                    debugDetail = e.message
                )
            }

            if (completedCount <= 0) {
                repository.recordFailure(AutoBackupErrorKind.EMPTY_HISTORY)
                return@withLock AutoBackupResult.Failure(
                    errorKind = AutoBackupErrorKind.EMPTY_HISTORY,
                    isTransient = false
                )
            }

            repository.setRunning(true)
            try {
                val result = when (config.destinationType) {
                    CloudBackupDestinationType.NONE -> AutoBackupResult.Failure(
                        errorKind = AutoBackupErrorKind.INVALID_DESTINATION,
                        isTransient = false
                    )

                    CloudBackupDestinationType.SAF_FILE -> backupToSafFile(
                        uriString = config.destinationUriOrUrl.orEmpty(),
                        nowMs = nowMs
                    )

                    CloudBackupDestinationType.SAF_FOLDER -> backupToSafFolder(
                        treeUriString = config.destinationUriOrUrl.orEmpty(),
                        maxFolderSnapshots = config.maxFolderSnapshots,
                        nowMs = nowMs
                    )

                    CloudBackupDestinationType.WEBDAV -> backupToWebDav(
                        config = config,
                        nowMs = nowMs
                    )
                }

                when (result) {
                    is AutoBackupResult.Success -> repository.recordSuccess(
                        completedAtEpochMs = result.completedAtEpochMs,
                        backedUpSessionCount = result.exportedSessions
                    )

                    is AutoBackupResult.Failure -> repository.recordFailure(result.errorKind)
                    is AutoBackupResult.Skipped -> Unit
                }
                result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val mapped = mapUnexpectedThrowable(e)
                repository.recordFailure(mapped.errorKind)
                mapped
            } finally {
                repository.setRunning(false)
            }
        }
    }

    suspend fun restoreFromConfiguredCloud(): Result<SeasonRestoreSummary> =
        withContext(ioDispatcher) {
            backupMutex.withLock {
                val config = repository.getState().config
                if (!config.isConfigured) {
                    return@withLock Result.failure(
                        AutoCloudBackupException(
                            AutoBackupErrorKind.INVALID_DESTINATION,
                            "Cloud backup destination is not configured"
                        )
                    )
                }

                repository.setRunning(true)
                try {
                    val summary = when (config.destinationType) {
                        CloudBackupDestinationType.NONE -> throw AutoCloudBackupException(
                            AutoBackupErrorKind.INVALID_DESTINATION,
                            "Cloud backup destination is not configured"
                        )

                        CloudBackupDestinationType.SAF_FILE -> restoreFromSafFile(
                            uriString = config.destinationUriOrUrl.orEmpty()
                        )

                        CloudBackupDestinationType.SAF_FOLDER -> restoreFromSafFolder(
                            treeUriString = config.destinationUriOrUrl.orEmpty()
                        )

                        CloudBackupDestinationType.WEBDAV -> restoreFromWebDav(config)
                    }
                    repository.clearError()
                    Result.success(summary)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: AutoCloudBackupException) {
                    Result.failure(e)
                } catch (e: SecurityException) {
                    Result.failure(
                        AutoCloudBackupException(
                            AutoBackupErrorKind.PERMISSION_REVOKED,
                            "Cloud storage permission revoked",
                            e
                        )
                    )
                } catch (e: FileNotFoundException) {
                    Result.failure(
                        AutoCloudBackupException(
                            AutoBackupErrorKind.NOT_FOUND,
                            "Cloud backup file not found",
                            e
                        )
                    )
                } catch (e: IOException) {
                    val errorKind = if (isNetworkIoException(e)) {
                        AutoBackupErrorKind.NETWORK_ERROR
                    } else {
                        AutoBackupErrorKind.IO_ERROR
                    }
                    Result.failure(
                        AutoCloudBackupException(errorKind, e.message ?: "Restore failed", e)
                    )
                } catch (e: Exception) {
                    Result.failure(
                        AutoCloudBackupException(
                            AutoBackupErrorKind.IO_ERROR,
                            e.message ?: "Restore failed",
                            e
                        )
                    )
                } finally {
                    repository.setRunning(false)
                }
            }
        }

    private suspend fun backupToSafFile(
        uriString: String,
        nowMs: Long
    ): AutoBackupResult {
        val uri = parseSafeUri(uriString)
            ?: return AutoBackupResult.Failure(AutoBackupErrorKind.INVALID_DESTINATION)
        if (!hasPersistedUriPermission(uri, requireRead = false, requireWrite = true)) {
            return AutoBackupResult.Failure(AutoBackupErrorKind.PERMISSION_REVOKED)
        }

        val summary: SeasonExportSummary = try {
            val outStream = openSafOutputStreamForOverwrite(uri)
                ?: return AutoBackupResult.Failure(
                    errorKind = AutoBackupErrorKind.INVALID_DESTINATION,
                    isTransient = false
                )
            outStream.use { rawOut ->
                seasonBackupManager.exportToOutputStream(rawOut)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            return AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.PERMISSION_REVOKED,
                isTransient = false,
                debugDetail = e.message
            )
        } catch (e: FileNotFoundException) {
            return AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.INVALID_DESTINATION,
                isTransient = false,
                debugDetail = e.message
            )
        } catch (e: IOException) {
            return AutoBackupResult.Failure(
                errorKind = if (isNetworkIoException(e)) {
                    AutoBackupErrorKind.NETWORK_ERROR
                } else {
                    AutoBackupErrorKind.IO_ERROR
                },
                isTransient = true,
                debugDetail = e.message
            )
        }

        return AutoBackupResult.Success(
            exportedSessions = summary.exportedSessions,
            exportedGearCount = summary.exportedGearCount,
            completedAtEpochMs = nowMs
        )
    }

    private suspend fun backupToSafFolder(
        treeUriString: String,
        maxFolderSnapshots: Int,
        nowMs: Long
    ): AutoBackupResult {
        val treeUri = parseSafeUri(treeUriString)
            ?: return AutoBackupResult.Failure(AutoBackupErrorKind.INVALID_DESTINATION)
        if (!hasPersistedUriPermission(treeUri, requireRead = true, requireWrite = true)) {
            return AutoBackupResult.Failure(AutoBackupErrorKind.PERMISSION_REVOKED)
        }

        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: IllegalArgumentException) {
            return AutoBackupResult.Failure(AutoBackupErrorKind.INVALID_DESTINATION)
        }

        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val snapshotFileName = AutoBackupPolicy.buildSnapshotFileName(nowMs)

        val createdDocUri = try {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                ZIP_MIME_TYPE,
                snapshotFileName
            )
        } catch (e: SecurityException) {
            return AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.PERMISSION_REVOKED,
                isTransient = false,
                debugDetail = e.message
            )
        } catch (e: Exception) {
            return AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.INVALID_DESTINATION,
                isTransient = false,
                debugDetail = e.message
            )
        } ?: return AutoBackupResult.Failure(
            errorKind = AutoBackupErrorKind.IO_ERROR,
            isTransient = true
        )

        val summary: SeasonExportSummary = try {
            val outStream = openSafOutputStreamForOverwrite(createdDocUri)
                ?: throw IOException("Unable to open newly created snapshot document")
            outStream.use { rawOut ->
                seasonBackupManager.exportToOutputStream(rawOut)
            }
        } catch (e: CancellationException) {
            deleteDocumentQuietly(createdDocUri)
            throw e
        } catch (e: SecurityException) {
            deleteDocumentQuietly(createdDocUri)
            return AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.PERMISSION_REVOKED,
                isTransient = false,
                debugDetail = e.message
            )
        } catch (e: IOException) {
            deleteDocumentQuietly(createdDocUri)
            return AutoBackupResult.Failure(
                errorKind = if (isNetworkIoException(e)) {
                    AutoBackupErrorKind.NETWORK_ERROR
                } else {
                    AutoBackupErrorKind.IO_ERROR
                },
                isTransient = true,
                debugDetail = e.message
            )
        }

        // Best-effort snapshot rotation: never fail an already-completed backup if pruning throws.
        runCatching {
            val snapshots = listFolderSnapshotsNewestFirst(treeUri, treeDocId)
            val toPrune = AutoBackupPolicy.selectSnapshotsToPrune(snapshots, maxFolderSnapshots)
            for (oldSnapshot in toPrune) {
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, oldSnapshot.id)
                deleteDocumentQuietly(docUri)
            }
        }

        return AutoBackupResult.Success(
            exportedSessions = summary.exportedSessions,
            exportedGearCount = summary.exportedGearCount,
            completedAtEpochMs = nowMs,
            snapshotName = snapshotFileName
        )
    }

    private suspend fun backupToWebDav(
        config: AutoBackupConfig,
        nowMs: Long
    ): AutoBackupResult {
        val validated = when (val v = AutoBackupPolicy.validateWebDavUrl(config.destinationUriOrUrl.orEmpty())) {
            is WebDavUrlValidation.Valid -> v
            is WebDavUrlValidation.Invalid -> return AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.INVALID_DESTINATION,
                isTransient = false
            )
        }

        val tempFile = File.createTempFile("pistelab_cloud_backup_", ".zip", context.cacheDir)
        return try {
            val summary = FileOutputStream(tempFile).use { fileOut ->
                seasonBackupManager.exportToOutputStream(fileOut)
            }

            val password = repository.getWebDavPassword()
            val requestBuilder = Request.Builder()
                .url(validated.normalizedUrl)
                .header("Content-Type", ZIP_MIME_TYPE)
                .put(tempFile.asRequestBody(ZIP_MEDIA_TYPE))

            buildBasicAuthHeader(config.webDavUsername, password)?.let { authHeader ->
                requestBuilder.header("Authorization", authHeader)
            }

            webDavClient.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.isSuccessful -> AutoBackupResult.Success(
                        exportedSessions = summary.exportedSessions,
                        exportedGearCount = summary.exportedGearCount,
                        completedAtEpochMs = nowMs
                    )

                    response.code == 401 || response.code == 403 -> AutoBackupResult.Failure(
                        errorKind = AutoBackupErrorKind.AUTH_FAILED,
                        isTransient = false,
                        debugDetail = "HTTP ${response.code}"
                    )

                    response.code == 404 || response.code == 405 || response.code == 409 || response.code == 410 ->
                        AutoBackupResult.Failure(
                            errorKind = AutoBackupErrorKind.INVALID_DESTINATION,
                            isTransient = false,
                            debugDetail = "HTTP ${response.code}"
                        )

                    response.code == 408 || response.code == 429 || response.code in 500..599 ->
                        AutoBackupResult.Failure(
                            errorKind = AutoBackupErrorKind.NETWORK_ERROR,
                            isTransient = true,
                            debugDetail = "HTTP ${response.code}"
                        )

                    else -> AutoBackupResult.Failure(
                        errorKind = AutoBackupErrorKind.IO_ERROR,
                        isTransient = false,
                        debugDetail = "HTTP ${response.code}"
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.NETWORK_ERROR,
                isTransient = true,
                debugDetail = e.message
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun restoreFromSafFile(uriString: String): SeasonRestoreSummary {
        val uri = parseSafeUri(uriString)
            ?: throw AutoCloudBackupException(
                AutoBackupErrorKind.INVALID_DESTINATION,
                "Invalid SAF file URI"
            )
        if (!hasPersistedUriPermission(uri, requireRead = true, requireWrite = false)) {
            throw AutoCloudBackupException(
                AutoBackupErrorKind.PERMISSION_REVOKED,
                "Read permission for backup file was revoked"
            )
        }
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw AutoCloudBackupException(
                AutoBackupErrorKind.NOT_FOUND,
                "Unable to open backup file stream"
            )
        return inputStream.use { rawIn ->
            seasonBackupManager.restoreFromInputStream(rawIn)
        }
    }

    private suspend fun restoreFromSafFolder(treeUriString: String): SeasonRestoreSummary {
        val treeUri = parseSafeUri(treeUriString)
            ?: throw AutoCloudBackupException(
                AutoBackupErrorKind.INVALID_DESTINATION,
                "Invalid SAF folder URI"
            )
        if (!hasPersistedUriPermission(treeUri, requireRead = true, requireWrite = false)) {
            throw AutoCloudBackupException(
                AutoBackupErrorKind.PERMISSION_REVOKED,
                "Read permission for backup folder was revoked"
            )
        }
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: IllegalArgumentException) {
            throw AutoCloudBackupException(
                AutoBackupErrorKind.INVALID_DESTINATION,
                "Invalid SAF document tree ID",
                e
            )
        }
        val newestSnapshot = listFolderSnapshotsNewestFirst(treeUri, treeDocId).firstOrNull()
            ?: throw AutoCloudBackupException(
                AutoBackupErrorKind.NOT_FOUND,
                "No PisteLab backup snapshots found in folder"
            )
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, newestSnapshot.id)
        val inputStream = context.contentResolver.openInputStream(docUri)
            ?: throw AutoCloudBackupException(
                AutoBackupErrorKind.NOT_FOUND,
                "Unable to open newest snapshot file"
            )
        return inputStream.use { rawIn ->
            seasonBackupManager.restoreFromInputStream(rawIn)
        }
    }

    private suspend fun restoreFromWebDav(config: AutoBackupConfig): SeasonRestoreSummary {
        val validated = when (val v = AutoBackupPolicy.validateWebDavUrl(config.destinationUriOrUrl.orEmpty())) {
            is WebDavUrlValidation.Valid -> v
            is WebDavUrlValidation.Invalid -> throw AutoCloudBackupException(
                AutoBackupErrorKind.INVALID_DESTINATION,
                "Invalid WebDAV URL: ${v.reason}"
            )
        }

        val password = repository.getWebDavPassword()
        val requestBuilder = Request.Builder()
            .url(validated.normalizedUrl)
            .get()

        buildBasicAuthHeader(config.webDavUsername, password)?.let { authHeader ->
            requestBuilder.header("Authorization", authHeader)
        }

        return try {
            webDavClient.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val body = response.body ?: throw AutoCloudBackupException(
                            AutoBackupErrorKind.NOT_FOUND,
                            "Empty WebDAV response body"
                        )
                        body.byteStream().use { stream ->
                            seasonBackupManager.restoreFromInputStream(stream)
                        }
                    }

                    response.code == 401 || response.code == 403 -> throw AutoCloudBackupException(
                        AutoBackupErrorKind.AUTH_FAILED,
                        "WebDAV authentication failed (HTTP ${response.code})"
                    )

                    response.code == 404 || response.code == 410 -> throw AutoCloudBackupException(
                        AutoBackupErrorKind.NOT_FOUND,
                        "Remote WebDAV backup file not found (HTTP ${response.code})"
                    )

                    response.code == 408 || response.code == 429 || response.code in 500..599 ->
                        throw AutoCloudBackupException(
                            AutoBackupErrorKind.NETWORK_ERROR,
                            "WebDAV server unavailable (HTTP ${response.code})"
                        )

                    else -> throw AutoCloudBackupException(
                        AutoBackupErrorKind.IO_ERROR,
                        "WebDAV download failed (HTTP ${response.code})"
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AutoCloudBackupException) {
            throw e
        } catch (e: IOException) {
            throw AutoCloudBackupException(
                AutoBackupErrorKind.NETWORK_ERROR,
                e.message ?: "WebDAV network error",
                e
            )
        }
    }

    private fun listFolderSnapshotsNewestFirst(
        treeUri: Uri,
        treeDocId: String
    ): List<BackupSnapshotDescriptor> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val descriptors = mutableListOf<BackupSnapshotDescriptor>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                val modified = if (modifiedIdx >= 0 && !cursor.isNull(modifiedIdx)) {
                    cursor.getLong(modifiedIdx)
                } else {
                    0L
                }
                if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                if (AutoBackupPolicy.isAutoBackupSnapshotName(name)) {
                    descriptors += BackupSnapshotDescriptor(
                        id = docId,
                        displayName = name,
                        lastModifiedEpochMs = modified
                    )
                }
            }
        }
        return AutoBackupPolicy.sortSnapshotsNewestFirst(descriptors)
    }

    private fun openSafOutputStreamForOverwrite(uri: Uri): OutputStream? {
        val truncateStream = try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: UnsupportedOperationException) {
            null
        }
        return truncateStream ?: context.contentResolver.openOutputStream(uri, "w")
    }

    private fun hasPersistedUriPermission(
        uri: Uri,
        requireRead: Boolean,
        requireWrite: Boolean
    ): Boolean {
        val grants = runCatching { context.contentResolver.persistedUriPermissions }.getOrNull()
            ?: return false
        return grants.any { grant ->
            grant.uri == uri &&
                (!requireRead || grant.isReadPermission) &&
                (!requireWrite || grant.isWritePermission)
        }
    }

    private fun deleteDocumentQuietly(docUri: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, docUri) }
    }

    private fun parseSafeUri(raw: String): Uri? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return runCatching { trimmed.toUri() }.getOrNull()
    }

    private fun buildBasicAuthHeader(username: String?, password: String?): String? {
        if (username.isNullOrBlank() && password.isNullOrEmpty()) return null
        return Credentials.basic(username.orEmpty(), password.orEmpty(), Charsets.UTF_8)
    }

    private fun mapUnexpectedThrowable(e: Throwable): AutoBackupResult.Failure {
        return when (e) {
            is SecurityException -> AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.PERMISSION_REVOKED,
                isTransient = false,
                debugDetail = e.message
            )

            is IOException -> AutoBackupResult.Failure(
                errorKind = if (isNetworkIoException(e)) {
                    AutoBackupErrorKind.NETWORK_ERROR
                } else {
                    AutoBackupErrorKind.IO_ERROR
                },
                isTransient = true,
                debugDetail = e.message
            )

            else -> AutoBackupResult.Failure(
                errorKind = AutoBackupErrorKind.IO_ERROR,
                isTransient = false,
                debugDetail = e.message
            )
        }
    }

    private fun isNetworkIoException(e: IOException): Boolean =
        e is UnknownHostException ||
            e is SocketTimeoutException ||
            e is ConnectException ||
            e is SSLException

    companion object {
        private const val ZIP_MIME_TYPE = "application/zip"
        private val ZIP_MEDIA_TYPE = ZIP_MIME_TYPE.toMediaType()
    }
}
