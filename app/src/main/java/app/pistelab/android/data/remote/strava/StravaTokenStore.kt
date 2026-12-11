package app.pistelab.android.data.remote.strava

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.pistelab.android.di.StravaAuthDataStore
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

data class StravaTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val athleteId: Long? = null,
    val athleteName: String? = null
)

data class StravaConnectionState(
    val isConnected: Boolean = false,
    val athleteId: Long? = null,
    val athleteName: String? = null,
    val expiresAtEpochSec: Long? = null
)

interface StravaTokenStorage {
    val connectionState: Flow<StravaConnectionState>
    val customCredentials: Flow<StravaClientCredentials?>
        get() = flowOf(null)

    suspend fun getTokens(): StravaTokens?
    suspend fun saveTokens(tokens: StravaTokens)
    suspend fun clearTokens()
    suspend fun savePendingOAuthState(state: String)
    suspend fun consumePendingOAuthState(): String?

    suspend fun getCustomCredentials(): StravaClientCredentials? = null
    suspend fun saveCustomCredentials(clientId: String, clientSecret: String) = Unit
    suspend fun clearCustomCredentials() = Unit
}

/**
 * Encrypted OAuth 2.0 token and runtime API credentials persistence backed by
 * [AndroidKeystoreTokenCipher] (`AES-256-GCM`) and Jetpack DataStore Preferences.
 */
@Singleton
class StravaTokenStore @Inject constructor(
    @param:StravaAuthDataStore private val dataStore: DataStore<Preferences>,
    private val tokenCipher: TokenCipher
) : StravaTokenStorage {

    private val safePreferencesFlow: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    override val connectionState: Flow<StravaConnectionState> = safePreferencesFlow
        .map { prefs ->
            val decoded = decodeTokens(prefs)
            if (decoded == null) {
                StravaConnectionState(isConnected = false)
            } else {
                StravaConnectionState(
                    isConnected = true,
                    athleteId = decoded.athleteId,
                    athleteName = decoded.athleteName,
                    expiresAtEpochSec = decoded.expiresAtEpochSec
                )
            }
        }

    override val customCredentials: Flow<StravaClientCredentials?> = safePreferencesFlow
        .map { prefs -> decodeCustomCredentials(prefs) }

    override suspend fun getTokens(): StravaTokens? {
        val prefs = safePreferencesFlow.first()
        return decodeTokens(prefs)
    }

    override suspend fun saveTokens(tokens: StravaTokens) {
        val encryptedAccess = tokenCipher.encrypt(tokens.accessToken)
        val encryptedRefresh = tokenCipher.encrypt(tokens.refreshToken)
        dataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_ACCESS_TOKEN] = encryptedAccess
            prefs[Keys.ENCRYPTED_REFRESH_TOKEN] = encryptedRefresh
            prefs[Keys.EXPIRES_AT_EPOCH_SEC] = tokens.expiresAtEpochSec
            if (tokens.athleteId != null) {
                prefs[Keys.ATHLETE_ID] = tokens.athleteId
            } else {
                prefs.remove(Keys.ATHLETE_ID)
            }
            if (!tokens.athleteName.isNullOrBlank()) {
                prefs[Keys.ATHLETE_NAME] = tokens.athleteName
            } else {
                prefs.remove(Keys.ATHLETE_NAME)
            }
        }
    }

    override suspend fun clearTokens() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_ACCESS_TOKEN)
            prefs.remove(Keys.ENCRYPTED_REFRESH_TOKEN)
            prefs.remove(Keys.EXPIRES_AT_EPOCH_SEC)
            prefs.remove(Keys.ATHLETE_ID)
            prefs.remove(Keys.ATHLETE_NAME)
            prefs.remove(Keys.PENDING_OAUTH_STATE)
        }
    }

    override suspend fun savePendingOAuthState(state: String) {
        dataStore.edit { prefs ->
            prefs[Keys.PENDING_OAUTH_STATE] = state
        }
    }

    override suspend fun consumePendingOAuthState(): String? {
        var storedState: String? = null
        dataStore.edit { prefs ->
            storedState = prefs[Keys.PENDING_OAUTH_STATE]
            prefs.remove(Keys.PENDING_OAUTH_STATE)
        }
        return storedState
    }

    override suspend fun getCustomCredentials(): StravaClientCredentials? {
        val prefs = safePreferencesFlow.first()
        return decodeCustomCredentials(prefs)
    }

    override suspend fun saveCustomCredentials(clientId: String, clientSecret: String) {
        val sanitizedId = clientId.trim()
        val sanitizedSecret = clientSecret.trim()
        if (sanitizedId.isEmpty() || sanitizedSecret.isEmpty()) return

        val encryptedId = tokenCipher.encrypt(sanitizedId)
        val encryptedSecret = tokenCipher.encrypt(sanitizedSecret)
        dataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_CUSTOM_CLIENT_ID] = encryptedId
            prefs[Keys.ENCRYPTED_CUSTOM_CLIENT_SECRET] = encryptedSecret
        }
    }

    override suspend fun clearCustomCredentials() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ENCRYPTED_CUSTOM_CLIENT_ID)
            prefs.remove(Keys.ENCRYPTED_CUSTOM_CLIENT_SECRET)
        }
    }

    private fun decodeTokens(prefs: Preferences): StravaTokens? {
        val encAccess = prefs[Keys.ENCRYPTED_ACCESS_TOKEN] ?: return null
        val encRefresh = prefs[Keys.ENCRYPTED_REFRESH_TOKEN] ?: return null
        val expiresAt = prefs[Keys.EXPIRES_AT_EPOCH_SEC] ?: return null

        val accessToken = tokenCipher.decrypt(encAccess)?.takeIf { it.isNotBlank() } ?: return null
        val refreshToken = tokenCipher.decrypt(encRefresh)?.takeIf { it.isNotBlank() } ?: return null

        return StravaTokens(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochSec = expiresAt,
            athleteId = prefs[Keys.ATHLETE_ID],
            athleteName = prefs[Keys.ATHLETE_NAME]
        )
    }

    private fun decodeCustomCredentials(prefs: Preferences): StravaClientCredentials? {
        val encId = prefs[Keys.ENCRYPTED_CUSTOM_CLIENT_ID] ?: return null
        val encSecret = prefs[Keys.ENCRYPTED_CUSTOM_CLIENT_SECRET] ?: return null

        val plainId = tokenCipher.decrypt(encId)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val plainSecret = tokenCipher.decrypt(encSecret)?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        return StravaClientCredentials(
            clientId = plainId,
            clientSecret = plainSecret
        )
    }

    private object Keys {
        val ENCRYPTED_ACCESS_TOKEN = stringPreferencesKey("enc_access_token")
        val ENCRYPTED_REFRESH_TOKEN = stringPreferencesKey("enc_refresh_token")
        val EXPIRES_AT_EPOCH_SEC = longPreferencesKey("expires_at_epoch_sec")
        val ATHLETE_ID = longPreferencesKey("athlete_id")
        val ATHLETE_NAME = stringPreferencesKey("athlete_name")
        val PENDING_OAUTH_STATE = stringPreferencesKey("pending_oauth_state")
        val ENCRYPTED_CUSTOM_CLIENT_ID = stringPreferencesKey("enc_custom_client_id")
        val ENCRYPTED_CUSTOM_CLIENT_SECRET = stringPreferencesKey("enc_custom_client_secret")
    }
}
