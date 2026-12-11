package app.pistelab.android.data

import app.pistelab.android.data.export.GpxSessionImporter
import app.pistelab.android.data.map.PmTilesBinaryParser
import app.pistelab.android.data.map.PmTilesDirectoryEntry
import app.pistelab.android.data.remote.strava.ProjectXmlStravaStringResolver
import app.pistelab.android.data.remote.strava.StravaApi
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.data.remote.strava.StravaClientCredentials
import app.pistelab.android.data.remote.strava.StravaConnectionState
import app.pistelab.android.data.remote.strava.StravaDescriptionFormatter
import app.pistelab.android.data.remote.strava.StravaTokenResponseDto
import app.pistelab.android.data.remote.strava.StravaTokenStorage
import app.pistelab.android.data.remote.strava.StravaTokens
import app.pistelab.android.data.remote.strava.StravaUploadError
import app.pistelab.android.data.remote.strava.StravaUploadManager
import app.pistelab.android.data.remote.strava.StravaUploadOutcome
import app.pistelab.android.data.remote.strava.StravaUploadResponseDto
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.export.GpxGenerator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.SkiSessionRepository
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class Package3HardeningTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Test
    fun `PmTilesBinaryParser findEntry returns null in gap instead of scanning back into earlier leaf directory`() {
        val entries = listOf(
            PmTilesDirectoryEntry(tileId = 10L, offset = 0L, length = 64, runLength = 0),
            PmTilesDirectoryEntry(tileId = 100L, offset = 128L, length = 50, runLength = 2)
        )

        // Tile 100 and 101 hit the direct entry
        assertEquals(entries[1], PmTilesBinaryParser.findEntry(entries, 100L))
        assertEquals(entries[1], PmTilesBinaryParser.findEntry(entries, 101L))

        // Tile 105 is in the gap after tileId=100 (runLength=2); must NOT fall back to leaf at tileId=10
        assertNull(PmTilesBinaryParser.findEntry(entries, 105L))

        // Tile 50 IS inside the leaf directory starting at tileId=10 (before tileId=100)
        assertEquals(entries[0], PmTilesBinaryParser.findEntry(entries, 50L))
    }

    @Test
    fun `GpxSessionImporter readBoundedBytes enforces byte ceiling without reading oversized stream`() {
        val smallPayload = "valid-gpx-bytes".toByteArray(Charsets.UTF_8)
        val ok = GpxSessionImporter.readBoundedBytes(ByteArrayInputStream(smallPayload), maxBytes = 64)
        assertArrayEquals(smallPayload, ok)

        val oversized = ByteArray(100) { 'A'.code.toByte() }
        val rejected = GpxSessionImporter.readBoundedBytes(ByteArrayInputStream(oversized), maxBytes = 64)
        assertNull(rejected)
    }

    @Test
    fun `GpxGenerator escapeXml preserves valid Unicode emoji surrogate pairs while escaping XML entities`() {
        val input = "Jasná 🎿 & Chopok 🏔️ <Peak>\u0000\u0007"
        val escaped = GpxGenerator.escapeXml(input)
        assertEquals("Jasná 🎿 &amp; Chopok 🏔️ &lt;Peak&gt;", escaped)
    }

    @Test
    fun `StravaDescriptionFormatter prefers custom user session title over resortName`() {
        val formatter = StravaDescriptionFormatter(ProjectXmlStravaStringResolver())
        val prefs = UserPreferences(stravaAlwaysEnglish = false)
        val skLocale = Locale.forLanguageTag("sk-SK")

        val customTitled = SkiSession(
            id = "s-custom",
            title = "Ranný mančester s partiou",
            resortName = "Jasná – Chopok",
            startTimeEpochMs = 1_765_353_600_000L,
            endTimeEpochMs = 1_765_375_200_000L,
            isRecording = false
        )
        assertEquals(
            "Ranný mančester s partiou",
            formatter.formatActivityTitle(customTitled, prefs, skLocale)
        )

        val defaultTitled = customTitled.copy(title = "Lyžiarsky deň")
        assertEquals(
            "Jasná – Chopok",
            formatter.formatActivityTitle(defaultTitled, prefs, skLocale)
        )
    }

    @Test
    fun `StravaAuthManager disconnect refreshes expired access token before revoking and clears storage`() = runTest {
        val api = RecordingStravaApi()
        val storage = SimpleInMemoryTokenStorage(
            initial = StravaTokens(
                accessToken = "expired_access",
                refreshToken = "valid_refresh",
                expiresAtEpochSec = 900L // already expired at clock=1000
            )
        )
        val authManager = StravaAuthManager(
            stravaApi = api,
            tokenStorage = storage,
            credentials = StravaClientCredentials("123", "secret"),
            ioDispatcher = testDispatcher,
            clockEpochSeconds = { 1_000L }
        )

        authManager.disconnect()

        assertEquals(1, api.refreshCalls)
        assertEquals("fresh_access_from_refresh", api.lastRevokedToken)
        assertNull(storage.getTokens())
    }

    @Test
    fun `StravaUploadManager clears stored tokens when Strava API responds with HTTP 401`() = runTest {
        val api = RecordingStravaApi(uploadHttpCode = 401)
        val storage = SimpleInMemoryTokenStorage(
            initial = StravaTokens(
                accessToken = "revoked_on_server",
                refreshToken = "refresh_tok",
                expiresAtEpochSec = 9_999_999L
            )
        )
        val authManager = StravaAuthManager(
            stravaApi = api,
            tokenStorage = storage,
            credentials = StravaClientCredentials("123", "secret"),
            ioDispatcher = testDispatcher,
            clockEpochSeconds = { 1_000L }
        )
        val uploadManager = StravaUploadManager(
            stravaApi = api,
            authManager = authManager,
            gpxGenerator = GpxGenerator(),
            descriptionFormatter = StravaDescriptionFormatter(ProjectXmlStravaStringResolver()),
            skiSessionRepository = NoOpSkiSessionRepository(),
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
            backoffDelayMsProvider = { 0L }
        )

        val session = SkiSession(
            id = "s-401",
            title = "Ski Day",
            resortName = "Chopok",
            startTimeEpochMs = 1_765_353_600_000L,
            endTimeEpochMs = 1_765_353_610_000L,
            isRecording = false
        )
        val points = listOf(
            TrackPoint(
                sessionId = session.id,
                timestampEpochMs = 1_765_353_600_000L,
                latitude = 48.943,
                longitude = 19.592,
                gpsAltitudeMeters = 2000.0,
                fusedAltitudeMeters = 2000.0,
                horizontalAccuracyMeters = 5f,
                speedMps = 10f,
                verticalSpeedMps = -4f,
                bearingDeg = 180f,
                slopeDeg = -18f,
                rawState = ActivityState.SKIING
            ),
            TrackPoint(
                sessionId = session.id,
                timestampEpochMs = 1_765_353_605_000L,
                latitude = 48.942,
                longitude = 19.592,
                gpsAltitudeMeters = 1980.0,
                fusedAltitudeMeters = 1980.0,
                horizontalAccuracyMeters = 5f,
                speedMps = 12f,
                verticalSpeedMps = -4f,
                bearingDeg = 180f,
                slopeDeg = -18f,
                rawState = ActivityState.SKIING
            )
        )

        val outcome = uploadManager.uploadSession(
            session = session,
            points = points,
            segments = emptyList(),
            mode = GpxExportMode.FULL_DAY,
            preferences = UserPreferences()
        )

        assertTrue(outcome is StravaUploadOutcome.Failure)
        assertEquals(
            StravaUploadError.Unauthorized,
            (outcome as StravaUploadOutcome.Failure).error
        )
        assertNull(storage.getTokens())
    }

    private class RecordingStravaApi(
        private val uploadHttpCode: Int = 201
    ) : StravaApi {
        var refreshCalls: Int = 0
        var lastRevokedToken: String? = null

        override suspend fun exchangeAuthorizationCode(
            clientId: String,
            clientSecret: String,
            code: String,
            grantType: String
        ): Response<StravaTokenResponseDto> = error("Not used")

        override suspend fun refreshAccessToken(
            clientId: String,
            clientSecret: String,
            refreshToken: String,
            grantType: String
        ): Response<StravaTokenResponseDto> {
            refreshCalls++
            return Response.success(
                StravaTokenResponseDto(
                    accessToken = "fresh_access_from_refresh",
                    refreshToken = refreshToken,
                    expiresAtEpochSec = 9_999_999L
                )
            )
        }

        override suspend fun revokeToken(accessToken: String): Response<ResponseBody> {
            lastRevokedToken = accessToken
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
            return if (uploadHttpCode == 401) {
                Response.error(401, "Unauthorized".toResponseBody("application/json".toMediaType()))
            } else {
                Response.success(StravaUploadResponseDto(id = 1L, activityId = 42L))
            }
        }

        override suspend fun getUploadStatus(
            authorization: String,
            uploadId: Long
        ): Response<StravaUploadResponseDto> = error("Not used")
    }

    private class SimpleInMemoryTokenStorage(
        initial: StravaTokens? = null
    ) : StravaTokenStorage {
        private var tokens: StravaTokens? = initial
        private val _state = MutableStateFlow(StravaConnectionState(isConnected = initial != null))
        override val connectionState: Flow<StravaConnectionState> = _state

        override suspend fun getTokens(): StravaTokens? = tokens

        override suspend fun saveTokens(tokens: StravaTokens) {
            this.tokens = tokens
            _state.value = StravaConnectionState(isConnected = true)
        }

        override suspend fun clearTokens() {
            tokens = null
            _state.value = StravaConnectionState(isConnected = false)
        }

        override suspend fun savePendingOAuthState(state: String) = Unit
        override suspend fun consumePendingOAuthState(): String? = null
    }

    private class NoOpSkiSessionRepository : SkiSessionRepository {
        override fun observeAllSessions(): Flow<List<SkiSession>> = emptyFlow()
        override fun observeSessionById(sessionId: String): Flow<SkiSession?> = emptyFlow()
        override fun observeActiveRecordingSession(): Flow<SkiSession?> = emptyFlow()
        override suspend fun getSessionById(sessionId: String): SkiSession? = null
        override suspend fun getActiveRecordingSession(): SkiSession? = null
        override suspend fun upsertSession(session: SkiSession) = Unit
        override suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?) = Unit
        override suspend fun updateWeatherContext(sessionId: String, peakTempC: Float?, valleyTempC: Float?, windSpeedMps: Float?, weatherCode: Int?) = Unit
        override suspend fun updateTrimBounds(sessionId: String, trimStartTimeMs: Long?, trimEndTimeMs: Long?) = Unit
        override suspend fun updateSuggestedTrimEnd(sessionId: String, suggestedTrimEndTimeMs: Long?) = Unit
        override suspend fun updateStravaActivityId(sessionId: String, stravaActivityId: Long?) = Unit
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
}
