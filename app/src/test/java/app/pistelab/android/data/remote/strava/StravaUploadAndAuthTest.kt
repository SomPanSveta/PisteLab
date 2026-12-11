package app.pistelab.android.data.remote.strava

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.export.GpxGenerator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.SkiSessionRepository
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.nio.file.Files
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class StravaUploadAndAuthTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testCredentials = StravaClientCredentials(
        clientId = "12345",
        clientSecret = "super_secret_key"
    )

    @Test
    fun `StravaTokenStore encrypts tokens at rest in DataStore and decrypts cleanly`() = runTest {
        val tempDir = Files.createTempDirectory("pistelab_strava_store_test").toFile()
        val storeFile = File(tempDir, "strava_auth.preferences_pb")
        val dataStoreScope = CoroutineScope(SupervisorJob() + testDispatcher)

        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { storeFile }
            )
            val xorCipher = ReversibleTestTokenCipher()
            val tokenStore = StravaTokenStore(dataStore = dataStore, tokenCipher = xorCipher)

            assertFalse(tokenStore.connectionState.first().isConnected)

            val saved = StravaTokens(
                accessToken = "plain_access_token_xyz",
                refreshToken = "plain_refresh_token_abc",
                expiresAtEpochSec = 1_900_000_000L,
                athleteId = 7788L,
                athleteName = "Marek Lyžiar"
            )
            tokenStore.saveTokens(saved)

            val loaded = tokenStore.getTokens()
            assertEquals(saved, loaded)

            val connState = tokenStore.connectionState.first()
            assertTrue(connState.isConnected)
            assertEquals("Marek Lyžiar", connState.athleteName)

            val rawFileBytes = storeFile.readBytes().toString(Charsets.UTF_8)
            assertFalse(rawFileBytes.contains("plain_access_token_xyz"))
            assertFalse(rawFileBytes.contains("plain_refresh_token_abc"))

            tokenStore.clearTokens()
            assertNull(tokenStore.getTokens())
            assertFalse(tokenStore.connectionState.first().isConnected)
        } finally {
            dataStoreScope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `StravaAuthManager validates CSRF state exchanges code and auto refreshes token under 5 minutes`() = runTest {
        val fakeApi = FakeStravaApi()
        val tokenStorage = InMemoryStravaTokenStorage()
        var nowEpochSec = 1_000_000L

        val authManager = StravaAuthManager(
            stravaApi = fakeApi,
            tokenStorage = tokenStorage,
            credentials = testCredentials,
            ioDispatcher = testDispatcher,
            clockEpochSeconds = { nowEpochSec }
        )

        val authUrl = authManager.prepareAuthorizationUrl()
        assertNotNull(authUrl)
        assertEquals("https://www.strava.com/login", StravaAuthManager.STRAVA_LOGIN_URL)
        assertTrue(authUrl!!.startsWith("https://www.strava.com/oauth/authorize?"))
        assertTrue(authUrl.contains("redirect_uri=pistelab%3A%2F%2Fpistelab.app%2Fstrava%2Fcallback"))
        assertTrue(authUrl.contains("scope=activity%3Awrite%2Cread"))

        val generatedState = extractQueryParam(authUrl, "state")
        assertNotNull(generatedState)

        // 1. Mismatched CSRF state must be rejected and consume pending state
        val badStateResult = authManager.handleOAuthCallback(
            code = "auth-code-1",
            state = "tampered-state",
            error = null,
            scope = "read,activity:write"
        )
        assertTrue(badStateResult.isFailure)
        assertEquals(
            StravaAuthError.CsrfStateMismatch,
            (badStateResult.exceptionOrNull() as StravaAuthException).error
        )

        // 2. Valid authorization code exchange
        val secondUrl = authManager.prepareAuthorizationUrl()!!
        val validState = extractQueryParam(secondUrl, "state")!!
        fakeApi.nextTokenExchangeResponse = Response.success(
            StravaTokenResponseDto(
                accessToken = "initial_access_token",
                refreshToken = "initial_refresh_token",
                expiresAtEpochSec = nowEpochSec + 600L, // 10 minutes remaining
                athlete = StravaAthleteDto(id = 42L, firstname = "Petra", lastname = "Vlhová")
            )
        )

        val exchangeResult = authManager.handleOAuthCallback(
            code = "valid-oauth-code",
            state = validState,
            error = null,
            scope = "read,activity:write"
        )
        assertTrue(exchangeResult.isSuccess)
        assertEquals("Petra Vlhová", tokenStorage.getTokens()?.athleteName)

        // 3. With 600 s remaining (>= 300 s), existing token is reused without network refresh
        val reusedToken = authManager.getValidAccessToken().getOrThrow()
        assertEquals("initial_access_token", reusedToken)
        assertEquals(0, fakeApi.refreshCallCount)

        // 4. Advance clock so 299 s remain (< 300 s) -> triggers automatic refresh
        nowEpochSec += 301L
        fakeApi.nextRefreshResponse = Response.success(
            StravaTokenResponseDto(
                accessToken = "refreshed_access_token",
                refreshToken = "rotated_refresh_token",
                expiresAtEpochSec = nowEpochSec + 21_600L,
                athlete = null // Strava refresh endpoint omits athlete object
            )
        )

        val refreshedToken = authManager.getValidAccessToken().getOrThrow()
        assertEquals("refreshed_access_token", refreshedToken)
        assertEquals(1, fakeApi.refreshCallCount)
        assertEquals("rotated_refresh_token", tokenStorage.getTokens()?.refreshToken)
        assertEquals("Petra Vlhová", tokenStorage.getTokens()?.athleteName)

        // 5. Disconnect clears local tokens and calls Strava 2026 /oauth/revoke
        authManager.disconnect()
        assertEquals(1, fakeApi.revokeCallCount)
        assertEquals("refreshed_access_token", fakeApi.capturedRevokedAccessToken)
        assertNull(tokenStorage.getTokens())
    }

    @Test
    fun `StravaTokenStore and StravaAuthManager persist encrypted runtime API keys when BuildConfig is blank`() = runTest {
        val tempDir = Files.createTempDirectory("pistelab_strava_creds_test").toFile()
        val storeFile = File(tempDir, "strava_creds.preferences_pb")
        val dataStoreScope = CoroutineScope(SupervisorJob() + testDispatcher)

        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { storeFile }
            )
            val tokenStore = StravaTokenStore(
                dataStore = dataStore,
                tokenCipher = ReversibleTestTokenCipher()
            )
            val fakeApi = FakeStravaApi()
            val emptyBuildConfigCreds = StravaClientCredentials(clientId = "", clientSecret = "")

            val authManager = StravaAuthManager(
                stravaApi = fakeApi,
                tokenStorage = tokenStore,
                credentials = emptyBuildConfigCreds,
                ioDispatcher = testDispatcher,
                clockEpochSeconds = { 1_000_000L }
            )

            assertFalse(authManager.hasConfiguredCredentials())
            assertFalse(authManager.credentialsStatus.first().isConfigured)
            assertNull(authManager.prepareAuthorizationUrl())

            // Save runtime Client ID & Client Secret via in-app setup dialog flow
            authManager.saveCustomCredentials(
                clientId = "  987654  ",
                clientSecret = "  runtime_secret_xyz_999  "
            )

            assertTrue(authManager.hasConfiguredCredentials())
            val activeStatus = authManager.credentialsStatus.first()
            assertTrue(activeStatus.isConfigured)
            assertTrue(activeStatus.hasCustomOverride)
            assertEquals("987654", activeStatus.activeClientId)

            // Verify credentials are encrypted at rest in DataStore file
            val rawBytesText = storeFile.readBytes().toString(Charsets.UTF_8)
            assertFalse(rawBytesText.contains("runtime_secret_xyz_999"))

            // Authorization URL now uses the saved runtime Client ID and force approval prompt
            val authUrl = authManager.prepareAuthorizationUrl()
            assertNotNull(authUrl)
            assertTrue(authUrl!!.contains("client_id=987654"))
            assertTrue(authUrl.contains("approval_prompt=force"))

            // Exchange code and confirm disconnecting athlete keeps API credentials intact
            val stateParam = extractQueryParam(authUrl, "state")!!
            fakeApi.nextTokenExchangeResponse = Response.success(
                StravaTokenResponseDto(
                    accessToken = "runtime_access_tok",
                    refreshToken = "runtime_refresh_tok",
                    expiresAtEpochSec = 1_020_000L,
                    athlete = StravaAthleteDto(id = 7L, firstname = "Adam", lastname = "Žampa")
                )
            )
            val callbackRes = authManager.handleOAuthCallback(
                code = "code-runtime",
                state = stateParam,
                error = null,
                scope = "read,activity:write"
            )
            assertTrue(callbackRes.isSuccess)
            assertTrue(authManager.connectionState.first().isConnected)

            authManager.disconnect()
            assertFalse(authManager.connectionState.first().isConnected)
            assertTrue(authManager.hasConfiguredCredentials())

            // Explicit clearCustomCredentials resets back to unconfigured when BuildConfig is empty
            authManager.clearCustomCredentials()
            assertFalse(authManager.hasConfiguredCredentials())
            assertFalse(authManager.credentialsStatus.first().isConfigured)
        } finally {
            dataStoreScope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `StravaUploadManager uploads multipart GPX polls exponentially and saves stravaActivityId`() = runTest {
        val fakeApi = FakeStravaApi()
        val tokenStorage = InMemoryStravaTokenStorage().apply {
            saveTokens(
                StravaTokens(
                    accessToken = "active_token_123",
                    refreshToken = "refresh_123",
                    expiresAtEpochSec = 2_000_000L,
                    athleteId = 99L,
                    athleteName = "Test Skier"
                )
            )
        }
        val authManager = StravaAuthManager(
            stravaApi = fakeApi,
            tokenStorage = tokenStorage,
            credentials = testCredentials,
            ioDispatcher = testDispatcher,
            clockEpochSeconds = { 1_000_000L }
        )
        val fakeRepo = RecordingStravaSessionRepository()
        val formatter = StravaDescriptionFormatter(ProjectXmlStravaStringResolver())

        val uploadManager = StravaUploadManager(
            stravaApi = fakeApi,
            authManager = authManager,
            gpxGenerator = GpxGenerator(),
            descriptionFormatter = formatter,
            skiSessionRepository = fakeRepo,
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
            backoffDelayMsProvider = { 0L }
        )

        fakeApi.nextUploadResponse = Response.success(
            StravaUploadResponseDto(
                id = 555_001L,
                status = "Your activity is still being processed.",
                activityId = null
            )
        )
        fakeApi.pollResponsesQueue.addAll(
            listOf(
                Response.success(StravaUploadResponseDto(id = 555_001L, activityId = null)),
                Response.success(StravaUploadResponseDto(id = 555_001L, activityId = null)),
                Response.success(StravaUploadResponseDto(id = 555_001L, activityId = 987_654_321L))
            )
        )

        val progressEvents = mutableListOf<StravaUploadProgress>()
        val outcome = uploadManager.uploadSession(
            session = sampleSession("sess-42"),
            points = sampleTwoRunsPoints(),
            segments = sampleTwoRunsSegments(),
            mode = GpxExportMode.SKIING_ONLY,
            preferences = UserPreferences(
                measurementSystem = MeasurementSystem.METRIC,
                stravaAlwaysEnglish = true
            ),
            onProgress = { progressEvents.add(it) }
        )

        assertEquals(StravaUploadOutcome.Success(987_654_321L), outcome)
        assertEquals("sess-42", fakeRepo.updatedSessionId)
        assertEquals(987_654_321L, fakeRepo.savedStravaActivityId)

        assertEquals("Bearer active_token_123", fakeApi.capturedAuthHeader)
        assertEquals("gpx", fakeApi.capturedDataType)
        assertEquals("AlpineSki", fakeApi.capturedSportType)
        assertEquals("pistelab_sess-42", fakeApi.capturedExternalId)
        assertTrue(fakeApi.capturedDescription!!.contains("Recorded with PisteLab"))
        assertEquals(2, Regex("<trkseg>").findAll(fakeApi.capturedGpxPayload!!).count())
        assertEquals(3, progressEvents.filterIsInstance<StravaUploadProgress.PollingStatus>().size)
    }

    @Test
    fun `StravaUploadManager maps duplicate offline rate limit and unauthorized errors cleanly`() = runTest {
        val fakeApi = FakeStravaApi()
        val tokenStorage = InMemoryStravaTokenStorage().apply {
            saveTokens(
                StravaTokens(
                    accessToken = "active_token",
                    refreshToken = "refresh_token",
                    expiresAtEpochSec = 2_000_000L
                )
            )
        }
        val authManager = StravaAuthManager(
            stravaApi = fakeApi,
            tokenStorage = tokenStorage,
            credentials = testCredentials,
            ioDispatcher = testDispatcher,
            clockEpochSeconds = { 1_000_000L }
        )
        val fakeRepo = RecordingStravaSessionRepository()
        val uploadManager = StravaUploadManager(
            stravaApi = fakeApi,
            authManager = authManager,
            gpxGenerator = GpxGenerator(),
            descriptionFormatter = StravaDescriptionFormatter(ProjectXmlStravaStringResolver()),
            skiSessionRepository = fakeRepo,
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
            backoffDelayMsProvider = { 0L }
        )

        val session = sampleSession("sess-dup")
        val points = sampleTwoRunsPoints()
        val segments = sampleTwoRunsSegments()
        val prefs = UserPreferences()

        // 1. Duplicate upload detected during polling links existing activityId
        fakeApi.nextUploadResponse = Response.success(
            StravaUploadResponseDto(id = 700L, activityId = null)
        )
        fakeApi.pollResponsesQueue.clear()
        fakeApi.pollResponsesQueue.add(
            Response.success(
                StravaUploadResponseDto(
                    id = 700L,
                    error = "pistelab_sess-dup.gpx duplicate of activity 11223344",
                    activityId = null
                )
            )
        )
        val dupOutcome = uploadManager.uploadSession(session, points, segments, GpxExportMode.FULL_DAY, prefs)
        assertEquals(
            StravaUploadOutcome.Failure(StravaUploadError.DuplicateActivity(11223344L)),
            dupOutcome
        )
        assertEquals(11223344L, fakeRepo.savedStravaActivityId)

        // 2. Rate limit 429
        fakeApi.nextUploadResponse = Response.error(
            429,
            """{"message":"Rate Limit Exceeded"}""".toResponseBody("application/json".toMediaType())
        )
        val rateOutcome = uploadManager.uploadSession(session, points, segments, GpxExportMode.FULL_DAY, prefs)
        assertEquals(StravaUploadOutcome.Failure(StravaUploadError.RateLimited), rateOutcome)

        // 3. Unauthorized 401 (also clears revoked local tokens)
        fakeApi.nextUploadResponse = Response.error(
            401,
            """{"message":"Authorization Error"}""".toResponseBody("application/json".toMediaType())
        )
        val unauthOutcome = uploadManager.uploadSession(session, points, segments, GpxExportMode.FULL_DAY, prefs)
        assertEquals(StravaUploadOutcome.Failure(StravaUploadError.Unauthorized), unauthOutcome)
        assertNull(tokenStorage.getTokens())

        // 4. Offline IOException (re-seed valid token after 401 cleared storage)
        tokenStorage.saveTokens(
            StravaTokens(
                accessToken = "active_token",
                refreshToken = "refresh_token",
                expiresAtEpochSec = 2_000_000L
            )
        )
        fakeApi.throwNetworkIoOnUpload = true
        val offlineOutcome = uploadManager.uploadSession(session, points, segments, GpxExportMode.FULL_DAY, prefs)
        assertEquals(StravaUploadOutcome.Failure(StravaUploadError.NetworkOffline), offlineOutcome)
    }

    private fun extractQueryParam(url: String, param: String): String? {
        val query = url.substringAfter('?', "")
        return query.split('&')
            .map { it.split('=', limit = 2) }
            .firstOrNull { it[0] == param }
            ?.getOrNull(1)
            ?.let { URLDecoder.decode(it, Charsets.UTF_8.name()) }
    }

    private fun sampleSession(id: String) = SkiSession(
        id = id,
        title = "Chopok Powder Day",
        resortName = "Jasná",
        startTimeEpochMs = 1_765_353_600_000L,
        endTimeEpochMs = 1_765_360_000_000L,
        isRecording = false,
        skiDistanceMeters = 12_400.0,
        totalDescentMeters = 2_450.0,
        runCount = 2,
        maxSpeedMps = 19.5f,
        avgSkiSpeedMps = 11.2f,
        liftDurationMs = 1_800_000L,
        queueDurationMs = 420_000L,
        snowCondition = SnowCondition.POWDER
    )

    private fun sampleTwoRunsSegments(): List<SessionSegment> = listOf(
        SessionSegment(
            id = "run-1",
            sessionId = "s",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = 1_765_353_610_000L,
            endTimeEpochMs = 1_765_353_630_000L,
            distanceMeters = 1_200.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 300.0,
            maxSpeedMps = 19.5f,
            avgSpeedMps = 12.0f,
            maxSlopeDeg = 24f,
            avgSlopeDeg = 15f
        ),
        SessionSegment(
            id = "lift-1",
            sessionId = "s",
            orderIndex = 1,
            runNumber = null,
            type = SegmentType.LIFT,
            startTimeEpochMs = 1_765_353_640_000L,
            endTimeEpochMs = 1_765_353_660_000L,
            distanceMeters = 1_100.0,
            elevationGainMeters = 300.0,
            elevationLossMeters = 0.0,
            maxSpeedMps = 5.0f,
            avgSpeedMps = 4.5f,
            maxSlopeDeg = 20f,
            avgSlopeDeg = 15f
        ),
        SessionSegment(
            id = "run-2",
            sessionId = "s",
            orderIndex = 2,
            runNumber = 2,
            type = SegmentType.SKIING,
            startTimeEpochMs = 1_765_353_670_000L,
            endTimeEpochMs = 1_765_353_690_000L,
            distanceMeters = 1_300.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 320.0,
            maxSpeedMps = 18.0f,
            avgSpeedMps = 11.0f,
            maxSlopeDeg = 22f,
            avgSlopeDeg = 14f
        )
    )

    private fun sampleTwoRunsPoints(): List<TrackPoint> = listOf(
        sampleTrackPoint(1_765_353_615_000L, 1900.0, "run-1", ActivityState.SKIING),
        sampleTrackPoint(1_765_353_625_000L, 1600.0, "run-1", ActivityState.SKIING),
        sampleTrackPoint(1_765_353_650_000L, 1750.0, "lift-1", ActivityState.LIFT),
        sampleTrackPoint(1_765_353_675_000L, 1900.0, "run-2", ActivityState.SKIING),
        sampleTrackPoint(1_765_353_685_000L, 1580.0, "run-2", ActivityState.SKIING)
    )

    private fun sampleTrackPoint(
        epochMs: Long,
        alt: Double,
        segmentId: String,
        state: ActivityState
    ) = TrackPoint(
        sessionId = "s",
        timestampEpochMs = epochMs,
        latitude = 48.94321,
        longitude = 19.59123,
        gpsAltitudeMeters = alt,
        fusedAltitudeMeters = alt,
        horizontalAccuracyMeters = 4f,
        speedMps = 12f,
        bearingDeg = 180f,
        pressureHpa = 820f,
        verticalSpeedMps = -2f,
        slopeDeg = 15f,
        rawState = state,
        segmentId = segmentId
    )
}

private class ReversibleTestTokenCipher : TokenCipher {
    override fun encrypt(plaintext: String): String {
        val masked = plaintext.toByteArray(Charsets.UTF_8).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        return Base64.getEncoder().encodeToString(masked)
    }

    override fun decrypt(ciphertext: String): String? {
        return runCatching {
            val masked = Base64.getDecoder().decode(ciphertext)
            val plain = masked.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
            String(plain, Charsets.UTF_8)
        }.getOrNull()
    }
}

private class InMemoryStravaTokenStorage : StravaTokenStorage {
    private var tokens: StravaTokens? = null
    private var pendingState: String? = null
    private val stateFlow = MutableStateFlow(StravaConnectionState(isConnected = false))
    private val customCredsFlow = MutableStateFlow<StravaClientCredentials?>(null)

    override val connectionState: Flow<StravaConnectionState> = stateFlow
    override val customCredentials: Flow<StravaClientCredentials?> = customCredsFlow

    override suspend fun getTokens(): StravaTokens? = tokens

    override suspend fun saveTokens(tokens: StravaTokens) {
        this.tokens = tokens
        stateFlow.value = StravaConnectionState(
            isConnected = true,
            athleteId = tokens.athleteId,
            athleteName = tokens.athleteName,
            expiresAtEpochSec = tokens.expiresAtEpochSec
        )
    }

    override suspend fun clearTokens() {
        tokens = null
        pendingState = null
        stateFlow.value = StravaConnectionState(isConnected = false)
    }

    override suspend fun savePendingOAuthState(state: String) {
        pendingState = state
    }

    override suspend fun consumePendingOAuthState(): String? {
        val current = pendingState
        pendingState = null
        return current
    }

    override suspend fun getCustomCredentials(): StravaClientCredentials? = customCredsFlow.value

    override suspend fun saveCustomCredentials(clientId: String, clientSecret: String) {
        customCredsFlow.value = StravaClientCredentials(
            clientId = clientId.trim(),
            clientSecret = clientSecret.trim()
        )
    }

    override suspend fun clearCustomCredentials() {
        customCredsFlow.value = null
    }
}

private class FakeStravaApi : StravaApi {
    var nextTokenExchangeResponse: Response<StravaTokenResponseDto> = Response.error(
        500,
        "unconfigured".toResponseBody()
    )
    var nextRefreshResponse: Response<StravaTokenResponseDto> = Response.error(
        500,
        "unconfigured".toResponseBody()
    )
    var nextUploadResponse: Response<StravaUploadResponseDto> = Response.error(
        500,
        "unconfigured".toResponseBody()
    )
    val pollResponsesQueue = ArrayDeque<Response<StravaUploadResponseDto>>()

    var throwNetworkIoOnUpload: Boolean = false
    var refreshCallCount: Int = 0
    var revokeCallCount: Int = 0
    var capturedRevokedAccessToken: String? = null

    var capturedAuthHeader: String? = null
    var capturedDataType: String? = null
    var capturedSportType: String? = null
    var capturedName: String? = null
    var capturedDescription: String? = null
    var capturedExternalId: String? = null
    var capturedGpxPayload: String? = null

    override suspend fun exchangeAuthorizationCode(
        clientId: String,
        clientSecret: String,
        code: String,
        grantType: String
    ): Response<StravaTokenResponseDto> = nextTokenExchangeResponse

    override suspend fun refreshAccessToken(
        clientId: String,
        clientSecret: String,
        refreshToken: String,
        grantType: String
    ): Response<StravaTokenResponseDto> {
        refreshCallCount += 1
        return nextRefreshResponse
    }

    override suspend fun revokeToken(accessToken: String): Response<ResponseBody> {
        revokeCallCount += 1
        capturedRevokedAccessToken = accessToken
        return Response.success("{}".toResponseBody("application/json".toMediaType()))
    }

    override suspend fun uploadActivity(
        authorization: String,
        file: MultipartBody.Part,
        dataType: RequestBody,
        sportType: RequestBody,
        name: RequestBody,
        description: RequestBody,
        externalId: RequestBody
    ): Response<StravaUploadResponseDto> {
        if (throwNetworkIoOnUpload) {
            throw IOException("Simulated alpine offline network")
        }
        capturedAuthHeader = authorization
        capturedDataType = dataType.readUtf8()
        capturedSportType = sportType.readUtf8()
        capturedName = name.readUtf8()
        capturedDescription = description.readUtf8()
        capturedExternalId = externalId.readUtf8()
        capturedGpxPayload = file.body.readUtf8()
        return nextUploadResponse
    }

    override suspend fun getUploadStatus(
        authorization: String,
        uploadId: Long
    ): Response<StravaUploadResponseDto> {
        return if (pollResponsesQueue.isNotEmpty()) {
            pollResponsesQueue.removeFirst()
        } else {
            Response.success(StravaUploadResponseDto(id = uploadId, activityId = null))
        }
    }

    private fun RequestBody.readUtf8(): String {
        val buffer = Buffer()
        writeTo(buffer)
        return buffer.readUtf8()
    }
}

private class RecordingStravaSessionRepository : SkiSessionRepository {
    var updatedSessionId: String? = null
    var savedStravaActivityId: Long? = null

    override suspend fun updateStravaActivityId(sessionId: String, stravaActivityId: Long?) {
        updatedSessionId = sessionId
        savedStravaActivityId = stravaActivityId
    }

    override fun observeAllSessions(): Flow<List<SkiSession>> = emptyFlow()
    override fun observeSessionById(sessionId: String): Flow<SkiSession?> = emptyFlow()
    override fun observeActiveRecordingSession(): Flow<SkiSession?> = emptyFlow()
    override suspend fun getSessionById(sessionId: String): SkiSession? = null
    override suspend fun getActiveRecordingSession(): SkiSession? = null
    override suspend fun upsertSession(session: SkiSession) = Unit
    override suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?) = Unit
    override suspend fun updateWeatherContext(
        sessionId: String,
        peakTempC: Float?,
        valleyTempC: Float?,
        windSpeedMps: Float?,
        weatherCode: Int?
    ) = Unit
    override suspend fun updateTrimBounds(sessionId: String, trimStartTimeMs: Long?, trimEndTimeMs: Long?) = Unit
    override suspend fun updateSuggestedTrimEnd(sessionId: String, suggestedTrimEndTimeMs: Long?) = Unit
    override suspend fun deleteSession(sessionId: String) = Unit
    override suspend fun insertTrackPoint(point: TrackPoint): Long = 0L
    override suspend fun insertTrackPoints(points: List<TrackPoint>) = Unit
    override fun observeTrackPoints(sessionId: String): Flow<List<TrackPoint>> = emptyFlow()
    override suspend fun getTrackPoints(sessionId: String): List<TrackPoint> = emptyList()
    override suspend fun getTrackPointsInRange(sessionId: String, startEpochMs: Long, endEpochMs: Long): List<TrackPoint> = emptyList()
    override suspend fun getLatestTrackPoint(sessionId: String): TrackPoint? = null
    override suspend fun replaceSegmentsForSession(sessionId: String, segments: List<SessionSegment>) = Unit
    override suspend fun saveTrimmedSession(session: SkiSession, segments: List<SessionSegment>) = Unit
    override fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegment>> = emptyFlow()
    override suspend fun getSegmentsForSession(sessionId: String): List<SessionSegment> = emptyList()
    override suspend fun getMatchingRunsByOsmFeature(osmFeatureId: String): List<SessionSegment> = emptyList()
    override suspend fun getAllValidSkiRuns(): List<SessionSegment> = emptyList()
    override suspend fun saveOsmMatchResult(
        sessionId: String,
        resortName: String?,
        easyDistanceMeters: Double,
        intermediateDistanceMeters: Double,
        advancedDistanceMeters: Double,
        freerideDistanceMeters: Double,
        segmentUpdates: List<SegmentOsmMatchUpdate>
    ) = Unit
}
