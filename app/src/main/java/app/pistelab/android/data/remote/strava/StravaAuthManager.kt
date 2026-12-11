package app.pistelab.android.data.remote.strava

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import app.pistelab.android.di.IoDispatcher
import java.io.IOException
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface StravaAuthError {
    data object MissingCredentials : StravaAuthError
    data object AccessDenied : StravaAuthError
    data object MissingWriteScope : StravaAuthError
    data object CsrfStateMismatch : StravaAuthError
    data object NetworkOffline : StravaAuthError
    data object Unauthorized : StravaAuthError
    data object ServerFailure : StravaAuthError
}

class StravaAuthException(val error: StravaAuthError) : Exception(error.toString())

sealed interface StravaAuthOperationState {
    data object Idle : StravaAuthOperationState
    data object ExchangingCode : StravaAuthOperationState
    data object Disconnecting : StravaAuthOperationState
    data class Error(val error: StravaAuthError) : StravaAuthOperationState
}

data class StravaCredentialsStatus(
    val isConfigured: Boolean = false,
    val hasCustomOverride: Boolean = false,
    val activeClientId: String = ""
)

/**
 * Manages Strava OAuth 2.0 authorization via Chrome Custom Tabs (`pistelab://pistelab.app/strava/callback`),
 * encrypted runtime or `BuildConfig` API credentials, CSRF `state` verification, token exchange,
 * mutex-guarded automatic refresh whenever less than 5 minutes remain before expiry, and clean
 * account deauthorization.
 */
@Singleton
class StravaAuthManager(
    private val stravaApi: StravaApi,
    private val tokenStorage: StravaTokenStorage,
    private val credentials: StravaClientCredentials,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockEpochSeconds: () -> Long
) {

    @Inject
    constructor(
        stravaApi: StravaApi,
        tokenStorage: StravaTokenStorage,
        credentials: StravaClientCredentials,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        stravaApi = stravaApi,
        tokenStorage = tokenStorage,
        credentials = credentials,
        ioDispatcher = ioDispatcher,
        clockEpochSeconds = { System.currentTimeMillis() / 1_000L }
    )

    private val managerScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val refreshMutex = Mutex()
    private val secureRandom = SecureRandom()

    private val _operationState = MutableStateFlow<StravaAuthOperationState>(
        StravaAuthOperationState.Idle
    )
    val operationState: StateFlow<StravaAuthOperationState> = _operationState.asStateFlow()

    /** Compile-time BuildConfig status snapshot (reactive UI observes [credentialsStatus]). */
    val isConfigured: Boolean
        get() = credentials.isConfigured

    val credentialsStatus: Flow<StravaCredentialsStatus> = tokenStorage.customCredentials
        .map { custom ->
            val effective = if (custom != null && custom.isConfigured) {
                custom
            } else {
                credentials
            }
            StravaCredentialsStatus(
                isConfigured = effective.isConfigured,
                hasCustomOverride = custom != null && custom.isConfigured,
                activeClientId = effective.clientId
            )
        }

    val connectionState: Flow<StravaConnectionState>
        get() = tokenStorage.connectionState

    suspend fun resolveActiveCredentials(): StravaClientCredentials {
        val custom = tokenStorage.getCustomCredentials()
        return if (custom != null && custom.isConfigured) {
            custom
        } else {
            credentials
        }
    }

    suspend fun hasConfiguredCredentials(): Boolean = resolveActiveCredentials().isConfigured

    suspend fun saveCustomCredentials(clientId: String, clientSecret: String) = withContext(ioDispatcher) {
        val trimmedId = clientId.trim()
        val trimmedSecret = clientSecret.trim()
        if (trimmedId.isEmpty() || trimmedSecret.isEmpty()) return@withContext

        val previousActive = resolveActiveCredentials()
        tokenStorage.saveCustomCredentials(clientId = trimmedId, clientSecret = trimmedSecret)
        if (previousActive.clientId.isNotBlank() && previousActive.clientId != trimmedId) {
            tokenStorage.clearTokens()
        }
        clearAuthError()
    }

    suspend fun clearCustomCredentials() = withContext(ioDispatcher) {
        tokenStorage.clearCustomCredentials()
        if (!credentials.isConfigured) {
            tokenStorage.clearTokens()
        }
        clearAuthError()
    }

    fun clearAuthError() {
        if (_operationState.value is StravaAuthOperationState.Error) {
            _operationState.value = StravaAuthOperationState.Idle
        }
    }

    suspend fun prepareAuthorizationUrl(): String? {
        val activeCredentials = resolveActiveCredentials()
        if (!activeCredentials.isConfigured) {
            _operationState.value = StravaAuthOperationState.Error(StravaAuthError.MissingCredentials)
            return null
        }

        clearAuthError()
        val stateBytes = ByteArray(STATE_TOKEN_BYTES)
        secureRandom.nextBytes(stateBytes)
        val stateToken = Base64.getUrlEncoder().withoutPadding().encodeToString(stateBytes)
        tokenStorage.savePendingOAuthState(stateToken)

        return buildString {
            append(AUTHORIZE_ENDPOINT)
            append("?client_id=").append(urlEncode(activeCredentials.clientId))
            append("&redirect_uri=").append(urlEncode(CALLBACK_URI))
            append("&response_type=code")
            append("&approval_prompt=force")
            append("&scope=").append(urlEncode(OAUTH_SCOPES))
            append("&state=").append(urlEncode(stateToken))
        }
    }

    fun launchAuthorizationTab(context: Context, authorizationUrl: String) {
        val parsedUri = authorizationUrl.toUri()
        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        if (context !is Activity) {
            customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            customTabsIntent.launchUrl(context, parsedUri)
        }.onFailure {
            val fallbackIntent = Intent(Intent.ACTION_VIEW, parsedUri).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { context.startActivity(fallbackIntent) }
        }
    }

    fun isStravaCallbackUri(uri: Uri?): Boolean {
        if (uri == null) return false
        return uri.scheme.equals(CALLBACK_SCHEME, ignoreCase = true) &&
            uri.host.equals(CALLBACK_HOST, ignoreCase = true) &&
            uri.path == CALLBACK_PATH
    }

    fun onOAuthRedirectUri(uri: Uri) {
        if (!isStravaCallbackUri(uri)) return
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val error = uri.getQueryParameter("error")
        val scope = uri.getQueryParameter("scope")
        managerScope.launch {
            handleOAuthCallback(code = code, state = state, error = error, scope = scope)
        }
    }

    suspend fun handleOAuthCallback(
        code: String?,
        state: String?,
        error: String?,
        scope: String?
    ): Result<StravaTokens> = withContext(ioDispatcher) {
        val expectedState = tokenStorage.consumePendingOAuthState()

        if (!error.isNullOrBlank()) {
            val authErr = StravaAuthError.AccessDenied
            _operationState.value = StravaAuthOperationState.Error(authErr)
            return@withContext Result.failure(StravaAuthException(authErr))
        }

        if (expectedState.isNullOrBlank() || state.isNullOrBlank() || state != expectedState) {
            val authErr = StravaAuthError.CsrfStateMismatch
            _operationState.value = StravaAuthOperationState.Error(authErr)
            return@withContext Result.failure(StravaAuthException(authErr))
        }

        if (!scope.isNullOrBlank()) {
            val grantedScopes = scope.split(',').map { it.trim() }
            if (REQUIRED_WRITE_SCOPE !in grantedScopes) {
                val authErr = StravaAuthError.MissingWriteScope
                _operationState.value = StravaAuthOperationState.Error(authErr)
                return@withContext Result.failure(StravaAuthException(authErr))
            }
        }

        if (code.isNullOrBlank()) {
            val authErr = StravaAuthError.ServerFailure
            _operationState.value = StravaAuthOperationState.Error(authErr)
            return@withContext Result.failure(StravaAuthException(authErr))
        }

        val activeCredentials = resolveActiveCredentials()
        if (!activeCredentials.isConfigured) {
            val authErr = StravaAuthError.MissingCredentials
            _operationState.value = StravaAuthOperationState.Error(authErr)
            return@withContext Result.failure(StravaAuthException(authErr))
        }

        _operationState.value = StravaAuthOperationState.ExchangingCode
        try {
            val response = stravaApi.exchangeAuthorizationCode(
                clientId = activeCredentials.clientId,
                clientSecret = activeCredentials.clientSecret,
                code = code
            )
            val body = response.body()
            if (response.isSuccessful && body != null && body.accessToken.isNotBlank()) {
                val tokens = StravaTokens(
                    accessToken = body.accessToken,
                    refreshToken = body.refreshToken,
                    expiresAtEpochSec = body.expiresAtEpochSec,
                    athleteId = body.athlete?.id,
                    athleteName = formatAthleteDisplayName(body.athlete)
                )
                tokenStorage.saveTokens(tokens)
                _operationState.value = StravaAuthOperationState.Idle
                Result.success(tokens)
            } else {
                val authErr = if (response.code() in listOf(400, 401, 403)) {
                    StravaAuthError.Unauthorized
                } else {
                    StravaAuthError.ServerFailure
                }
                _operationState.value = StravaAuthOperationState.Error(authErr)
                Result.failure(StravaAuthException(authErr))
            }
        } catch (ce: CancellationException) {
            _operationState.value = StravaAuthOperationState.Idle
            throw ce
        } catch (_: IOException) {
            val authErr = StravaAuthError.NetworkOffline
            _operationState.value = StravaAuthOperationState.Error(authErr)
            Result.failure(StravaAuthException(authErr))
        } catch (_: Exception) {
            val authErr = StravaAuthError.ServerFailure
            _operationState.value = StravaAuthOperationState.Error(authErr)
            Result.failure(StravaAuthException(authErr))
        }
    }

    /**
     * Returns a valid Strava access token, automatically refreshing via `grant_type=refresh_token`
     * whenever fewer than 5 minutes ([REFRESH_SAFETY_WINDOW_SEC]) remain before expiry.
     */
    suspend fun getValidAccessToken(): Result<String> = withContext(ioDispatcher) {
        refreshMutex.withLock {
            val current = tokenStorage.getTokens()
                ?: return@withLock Result.failure(StravaAuthException(StravaAuthError.Unauthorized))

            val secondsUntilExpiry = current.expiresAtEpochSec - clockEpochSeconds()
            if (secondsUntilExpiry >= REFRESH_SAFETY_WINDOW_SEC) {
                return@withLock Result.success(current.accessToken)
            }

            val activeCredentials = resolveActiveCredentials()
            if (!activeCredentials.isConfigured) {
                return@withLock Result.failure(
                    StravaAuthException(StravaAuthError.MissingCredentials)
                )
            }

            try {
                val response = stravaApi.refreshAccessToken(
                    clientId = activeCredentials.clientId,
                    clientSecret = activeCredentials.clientSecret,
                    refreshToken = current.refreshToken
                )
                val body = response.body()
                if (response.isSuccessful && body != null && body.accessToken.isNotBlank()) {
                    val refreshed = StravaTokens(
                        accessToken = body.accessToken,
                        refreshToken = body.refreshToken.ifBlank { current.refreshToken },
                        expiresAtEpochSec = body.expiresAtEpochSec,
                        athleteId = body.athlete?.id ?: current.athleteId,
                        athleteName = formatAthleteDisplayName(body.athlete) ?: current.athleteName
                    )
                    tokenStorage.saveTokens(refreshed)
                    Result.success(refreshed.accessToken)
                } else if (response.code() in listOf(400, 401, 403)) {
                    tokenStorage.clearTokens()
                    Result.failure(StravaAuthException(StravaAuthError.Unauthorized))
                } else {
                    Result.failure(StravaAuthException(StravaAuthError.ServerFailure))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
                Result.failure(StravaAuthException(StravaAuthError.NetworkOffline))
            } catch (_: Exception) {
                Result.failure(StravaAuthException(StravaAuthError.ServerFailure))
            }
        }
    }

    suspend fun clearLocalTokens() = withContext(ioDispatcher) {
        refreshMutex.withLock {
            tokenStorage.clearTokens()
        }
    }

    suspend fun disconnect() = withContext(ioDispatcher) {
        _operationState.value = StravaAuthOperationState.Disconnecting
        try {
            refreshMutex.withLock {
                val stored = tokenStorage.getTokens()
                var tokenToRevoke = stored?.accessToken
                if (stored != null) {
                    val secondsUntilExpiry = stored.expiresAtEpochSec - clockEpochSeconds()
                    if (secondsUntilExpiry < REFRESH_SAFETY_WINDOW_SEC && stored.refreshToken.isNotBlank()) {
                        val activeCredentials = resolveActiveCredentials()
                        if (activeCredentials.isConfigured) {
                            val refreshedAccess = runCatching {
                                val resp = stravaApi.refreshAccessToken(
                                    clientId = activeCredentials.clientId,
                                    clientSecret = activeCredentials.clientSecret,
                                    refreshToken = stored.refreshToken
                                )
                                resp.takeIf { it.isSuccessful }?.body()?.accessToken
                                    ?.takeIf { it.isNotBlank() }
                            }.getOrNull()
                            if (refreshedAccess != null) {
                                tokenToRevoke = refreshedAccess
                            }
                        }
                    }
                    if (!tokenToRevoke.isNullOrBlank()) {
                        runCatching { stravaApi.revokeToken(tokenToRevoke) }
                    }
                }
                tokenStorage.clearTokens()
            }
        } finally {
            tokenStorage.clearTokens()
            _operationState.value = StravaAuthOperationState.Idle
        }
    }

    private fun formatAthleteDisplayName(athlete: StravaAthleteDto?): String? {
        if (athlete == null) return null
        val fullName = listOfNotNull(
            athlete.firstname?.trim()?.takeIf { it.isNotEmpty() },
            athlete.lastname?.trim()?.takeIf { it.isNotEmpty() }
        ).joinToString(" ")
        return fullName.ifBlank { athlete.username?.trim()?.takeIf { it.isNotEmpty() } }
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        const val CALLBACK_SCHEME = "pistelab"
        const val CALLBACK_HOST = "pistelab.app"
        const val CALLBACK_PATH = "/strava/callback"
        const val CALLBACK_URI = "pistelab://pistelab.app/strava/callback"
        const val STRAVA_LOGIN_URL = "https://www.strava.com/login"
        const val STRAVA_API_PORTAL_URL = "https://www.strava.com/settings/api"
        const val AUTHORIZE_ENDPOINT = "https://www.strava.com/oauth/authorize"
        const val OAUTH_SCOPES = "activity:write,read"
        const val REQUIRED_WRITE_SCOPE = "activity:write"
        const val REFRESH_SAFETY_WINDOW_SEC = 300L
        private const val STATE_TOKEN_BYTES = 24
    }
}
