package app.pistelab.android.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.pistelab.android.data.remote.strava.TokenCipher
import app.pistelab.android.di.CloudBackupDataStore
import app.pistelab.android.domain.backup.AutoBackupConfig
import app.pistelab.android.domain.backup.AutoBackupErrorKind
import app.pistelab.android.domain.backup.AutoBackupPolicy
import app.pistelab.android.domain.backup.AutoBackupState
import app.pistelab.android.domain.backup.AutoBackupStatus
import app.pistelab.android.domain.backup.CloudBackupDestinationType
import app.pistelab.android.domain.backup.WebDavUrlValidation
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/**
 * Persistence layer for Automatic Cloud Backup settings and runtime status.
 *
 * Stores destination metadata and timestamps in a dedicated device-local DataStore excluded from
 * Android Auto Backup, and encrypts optional WebDAV passwords with Android Keystore AES-256-GCM
 * via [TokenCipher]. The transient `isRunning` flag is tracked in-memory so an unexpected process
 * kill can never leave backup scheduling permanently wedged.
 */
@Singleton
class AutoCloudBackupRepository @Inject constructor(
    @param:CloudBackupDataStore private val dataStore: DataStore<Preferences>,
    private val tokenCipher: TokenCipher
) {

    private val isRunningFlow = MutableStateFlow(false)

    private val safePreferencesFlow: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    val state: Flow<AutoBackupState> = combine(safePreferencesFlow, isRunningFlow) { prefs, running ->
        mapPreferencesToState(prefs, running)
    }

    suspend fun getState(): AutoBackupState = state.first()

    suspend fun getWebDavPassword(): String? {
        val encrypted = safePreferencesFlow.first()[Keys.ENCRYPTED_WEBDAV_PASSWORD] ?: return null
        return tokenCipher.decrypt(encrypted)?.takeIf { it.isNotEmpty() }
    }

    suspend fun configureSafFile(uri: String, displayName: String) {
        val sanitizedUri = uri.trim()
        require(sanitizedUri.isNotEmpty()) { "SAF file URI must not be blank" }
        val cleanName = displayName.trim().ifEmpty { AutoBackupPolicy.DEFAULT_SINGLE_FILE_NAME }

        dataStore.edit { prefs ->
            val destinationChanged =
                prefs[Keys.DESTINATION_TYPE] != CloudBackupDestinationType.SAF_FILE.name ||
                    prefs[Keys.DESTINATION_URI_OR_URL] != sanitizedUri
            prefs[Keys.ENABLED] = true
            prefs[Keys.DESTINATION_TYPE] = CloudBackupDestinationType.SAF_FILE.name
            prefs[Keys.DESTINATION_URI_OR_URL] = sanitizedUri
            prefs[Keys.DESTINATION_DISPLAY_NAME] = cleanName
            prefs.remove(Keys.WEBDAV_USERNAME)
            prefs.remove(Keys.ENCRYPTED_WEBDAV_PASSWORD)
            prefs.remove(Keys.LAST_ERROR_KIND)
            if (destinationChanged) {
                prefs.remove(Keys.LAST_BACKUP_EPOCH_MS)
                prefs.remove(Keys.LAST_BACKED_UP_SESSION_COUNT)
            }
        }
    }

    suspend fun configureSafFolder(treeUri: String, displayName: String) {
        val sanitizedUri = treeUri.trim()
        require(sanitizedUri.isNotEmpty()) { "SAF folder tree URI must not be blank" }
        val cleanName = displayName.trim().ifEmpty { sanitizedUri }

        dataStore.edit { prefs ->
            val destinationChanged =
                prefs[Keys.DESTINATION_TYPE] != CloudBackupDestinationType.SAF_FOLDER.name ||
                    prefs[Keys.DESTINATION_URI_OR_URL] != sanitizedUri
            prefs[Keys.ENABLED] = true
            prefs[Keys.DESTINATION_TYPE] = CloudBackupDestinationType.SAF_FOLDER.name
            prefs[Keys.DESTINATION_URI_OR_URL] = sanitizedUri
            prefs[Keys.DESTINATION_DISPLAY_NAME] = cleanName
            prefs.remove(Keys.WEBDAV_USERNAME)
            prefs.remove(Keys.ENCRYPTED_WEBDAV_PASSWORD)
            prefs.remove(Keys.LAST_ERROR_KIND)
            if (destinationChanged) {
                prefs.remove(Keys.LAST_BACKUP_EPOCH_MS)
                prefs.remove(Keys.LAST_BACKED_UP_SESSION_COUNT)
            }
        }
    }

    suspend fun configureWebDav(
        url: String,
        username: String?,
        password: String?,
        preserveExistingPasswordIfBlank: Boolean = false
    ) {
        val validated = when (val validation = AutoBackupPolicy.validateWebDavUrl(url)) {
            is WebDavUrlValidation.Valid -> validation
            is WebDavUrlValidation.Invalid ->
                throw IllegalArgumentException("Invalid WebDAV URL: ${validation.reason}")
        }
        val cleanUser = username?.trim()?.takeIf { it.isNotEmpty() }
        val encryptedPassword = password?.takeIf { it.isNotEmpty() }?.let { tokenCipher.encrypt(it) }

        dataStore.edit { prefs ->
            val destinationChanged =
                prefs[Keys.DESTINATION_TYPE] != CloudBackupDestinationType.WEBDAV.name ||
                    prefs[Keys.DESTINATION_URI_OR_URL] != validated.normalizedUrl
            prefs[Keys.ENABLED] = true
            prefs[Keys.DESTINATION_TYPE] = CloudBackupDestinationType.WEBDAV.name
            prefs[Keys.DESTINATION_URI_OR_URL] = validated.normalizedUrl
            prefs[Keys.DESTINATION_DISPLAY_NAME] = validated.displayLabel
            if (cleanUser != null) {
                prefs[Keys.WEBDAV_USERNAME] = cleanUser
            } else {
                prefs.remove(Keys.WEBDAV_USERNAME)
            }
            when {
                encryptedPassword != null -> prefs[Keys.ENCRYPTED_WEBDAV_PASSWORD] = encryptedPassword
                !preserveExistingPasswordIfBlank || destinationChanged ->
                    prefs.remove(Keys.ENCRYPTED_WEBDAV_PASSWORD)
            }
            prefs.remove(Keys.LAST_ERROR_KIND)
            if (destinationChanged) {
                prefs.remove(Keys.LAST_BACKUP_EPOCH_MS)
                prefs.remove(Keys.LAST_BACKED_UP_SESSION_COUNT)
            }
        }
    }

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.ENABLED] = enabled
        }
    }

    suspend fun setWifiOnly(wifiOnly: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY] = wifiOnly
        }
    }

    suspend fun setMaxFolderSnapshots(maxSnapshots: Int) {
        val clamped = maxSnapshots.coerceIn(1, MAX_ALLOWED_SNAPSHOTS)
        dataStore.edit { prefs ->
            prefs[Keys.MAX_FOLDER_SNAPSHOTS] = clamped
        }
    }

    suspend fun clearDestination() {
        isRunningFlow.value = false
        dataStore.edit { prefs ->
            prefs[Keys.ENABLED] = false
            prefs.remove(Keys.DESTINATION_TYPE)
            prefs.remove(Keys.DESTINATION_URI_OR_URL)
            prefs.remove(Keys.DESTINATION_DISPLAY_NAME)
            prefs.remove(Keys.WEBDAV_USERNAME)
            prefs.remove(Keys.ENCRYPTED_WEBDAV_PASSWORD)
            prefs.remove(Keys.LAST_BACKUP_EPOCH_MS)
            prefs.remove(Keys.LAST_BACKED_UP_SESSION_COUNT)
            prefs.remove(Keys.LAST_ERROR_KIND)
        }
    }

    suspend fun markDataDirty(nowMs: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.LAST_MUTATION_EPOCH_MS] ?: 0L
            prefs[Keys.LAST_MUTATION_EPOCH_MS] = maxOf(current, nowMs)
        }
    }

    fun setRunning(isRunning: Boolean) {
        isRunningFlow.value = isRunning
    }

    suspend fun recordSuccess(completedAtEpochMs: Long, backedUpSessionCount: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_BACKUP_EPOCH_MS] = completedAtEpochMs
            prefs[Keys.LAST_BACKED_UP_SESSION_COUNT] = backedUpSessionCount.coerceAtLeast(0)
            prefs.remove(Keys.LAST_ERROR_KIND)
        }
    }

    suspend fun recordFailure(errorKind: AutoBackupErrorKind) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_ERROR_KIND] = errorKind.name
        }
    }

    suspend fun clearError() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.LAST_ERROR_KIND)
        }
    }

    private fun mapPreferencesToState(prefs: Preferences, isRunning: Boolean): AutoBackupState {
        val destinationType = CloudBackupDestinationType.fromStorageValue(prefs[Keys.DESTINATION_TYPE])
        val destinationUriOrUrl = prefs[Keys.DESTINATION_URI_OR_URL]?.takeIf { it.isNotBlank() }
        val effectiveType = if (destinationUriOrUrl == null) {
            CloudBackupDestinationType.NONE
        } else {
            destinationType
        }
        val config = AutoBackupConfig(
            enabled = (prefs[Keys.ENABLED] ?: false) && effectiveType != CloudBackupDestinationType.NONE,
            destinationType = effectiveType,
            destinationUriOrUrl = destinationUriOrUrl,
            destinationDisplayName = prefs[Keys.DESTINATION_DISPLAY_NAME]?.takeIf { it.isNotBlank() },
            webDavUsername = prefs[Keys.WEBDAV_USERNAME]?.takeIf { it.isNotBlank() },
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: true,
            maxFolderSnapshots = (prefs[Keys.MAX_FOLDER_SNAPSHOTS]
                ?: AutoBackupConfig.DEFAULT_MAX_FOLDER_SNAPSHOTS).coerceIn(1, MAX_ALLOWED_SNAPSHOTS)
        )
        val status = AutoBackupStatus(
            lastBackupEpochMs = prefs[Keys.LAST_BACKUP_EPOCH_MS],
            lastMutationEpochMs = prefs[Keys.LAST_MUTATION_EPOCH_MS],
            lastBackedUpSessionCount = prefs[Keys.LAST_BACKED_UP_SESSION_COUNT] ?: 0,
            lastErrorKind = AutoBackupErrorKind.fromStorageValue(prefs[Keys.LAST_ERROR_KIND]),
            isRunning = isRunning
        )
        val hasPassword = !prefs[Keys.ENCRYPTED_WEBDAV_PASSWORD].isNullOrBlank()
        return AutoBackupState(
            config = config,
            status = status,
            hasWebDavPassword = hasPassword
        )
    }

    private object Keys {
        val ENABLED = booleanPreferencesKey("enabled")
        val DESTINATION_TYPE = stringPreferencesKey("destination_type")
        val DESTINATION_URI_OR_URL = stringPreferencesKey("destination_uri_or_url")
        val DESTINATION_DISPLAY_NAME = stringPreferencesKey("destination_display_name")
        val WEBDAV_USERNAME = stringPreferencesKey("webdav_username")
        val ENCRYPTED_WEBDAV_PASSWORD = stringPreferencesKey("enc_webdav_password")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val MAX_FOLDER_SNAPSHOTS = intPreferencesKey("max_folder_snapshots")
        val LAST_BACKUP_EPOCH_MS = longPreferencesKey("last_backup_epoch_ms")
        val LAST_MUTATION_EPOCH_MS = longPreferencesKey("last_mutation_epoch_ms")
        val LAST_BACKED_UP_SESSION_COUNT = intPreferencesKey("last_backed_up_session_count")
        val LAST_ERROR_KIND = stringPreferencesKey("last_error_kind")
    }

    companion object {
        private const val MAX_ALLOWED_SNAPSHOTS = 10
    }
}
