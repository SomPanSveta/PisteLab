package app.pistelab.android.data.remote.strava

import android.net.Uri
import app.pistelab.android.data.export.GpxPublicSaver
import app.pistelab.android.data.export.SavedGpxResult
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.export.EncodedGpxPayload
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.export.GpxGenerator
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.SkiSessionRepository
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.http.POST

@OptIn(ExperimentalCoroutinesApi::class)
class StravaWebUploadTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val bratislavaZone = ZoneId.of("Europe/Bratislava")
    private val baseEpochMs = 1_765_353_600_000L // 2025-12-10T08:00:00Z -> 09:00 CET

    @Test
    fun `prepareAssistedWebUpload saves recognizable GPX in Downloads PisteLab and copies Slovak or forced English summary`() = runTest {
        val fakeSaver = FakeGpxPublicSaver()
        val fakeClipboard = RecordingClipboardHelper()
        val fakeRepo = InMemorySingleSessionRepository()
        val formatter = StravaDescriptionFormatter(ProjectXmlStravaStringResolver())

        val coordinator = StravaWebUploadCoordinator(
            gpxGenerator = GpxGenerator(),
            publicSaver = fakeSaver,
            descriptionFormatter = formatter,
            clipboardHelper = fakeClipboard,
            skiSessionRepository = fakeRepo,
            defaultDispatcher = testDispatcher
        )

        val session = sampleSession(id = "web-1")
        val points = samplePoints()
        val segments = sampleSegments()
        val skLocale = Locale.forLanguageTag("sk-SK")

        // 1. Default Slovak summary + show guide dialog
        val skOutcome = coordinator.prepareAssistedWebUpload(
            session = session,
            points = points,
            segments = segments,
            mode = GpxExportMode.SKIING_ONLY,
            preferences = UserPreferences(
                measurementSystem = MeasurementSystem.METRIC,
                stravaAlwaysEnglish = false,
                stravaWebSkipGuide = false
            ),
            zoneId = bratislavaZone,
            activeAppLocale = skLocale
        )
        assertTrue(skOutcome is StravaWebUploadPrepOutcome.Ready)
        val skPrepared = (skOutcome as StravaWebUploadPrepOutcome.Ready).prepared

        assertEquals("PisteLab_2025-12-10_0900_runs.gpx", skPrepared.savedGpx.fileName)
        assertEquals(
            "Downloads/PisteLab/PisteLab_2025-12-10_0900_runs.gpx",
            skPrepared.savedGpx.displayPath
        )
        assertEquals("https://www.strava.com/upload/select", skPrepared.uploadUrl)
        assertFalse(skPrepared.skipGuideAndOpenDirectly)
        assertTrue(fakeClipboard.lastCopiedText!!.contains("Čisté lyžovanie: 18,40 km"))
        assertTrue(fakeClipboard.lastCopiedText!!.contains("Zaznamenané cez PisteLab"))

        val savedXml = fakeSaver.lastSavedPayload!!.bytes.toString(Charsets.UTF_8)
        assertTrue(savedXml.contains("<type>2</type>"))
        assertTrue(savedXml.contains("<desc>"))

        // 2. Forced English summary + skip guide enabled + FULL_DAY filename
        val enOutcome = coordinator.prepareAssistedWebUpload(
            session = session.copy(mode = SkiMode.SKITOUR),
            points = points,
            segments = segments,
            mode = GpxExportMode.FULL_DAY,
            preferences = UserPreferences(
                measurementSystem = MeasurementSystem.METRIC,
                stravaAlwaysEnglish = true,
                stravaWebSkipGuide = true
            ),
            zoneId = bratislavaZone,
            activeAppLocale = skLocale
        )
        val enPrepared = (enOutcome as StravaWebUploadPrepOutcome.Ready).prepared
        assertEquals("PisteLab_2025-12-10_0900_full.gpx", enPrepared.savedGpx.fileName)
        assertTrue(enPrepared.skipGuideAndOpenDirectly)
        assertTrue(fakeClipboard.lastCopiedText!!.contains("Ski distance: 18.40 km"))
        assertTrue(fakeClipboard.lastCopiedText!!.contains("Recorded with PisteLab"))
        assertTrue(fakeSaver.lastSavedPayload!!.bytes.toString(Charsets.UTF_8).contains("<type>3</type>"))
    }

    @Test
    fun `STRAVA_MANUAL_UPLOAD_ID sentinel marks session uploaded without overwriting direct positive API activity ID`() = runTest {
        val fakeRepo = InMemorySingleSessionRepository()
        val coordinator = StravaWebUploadCoordinator(
            gpxGenerator = GpxGenerator(),
            publicSaver = FakeGpxPublicSaver(),
            descriptionFormatter = StravaDescriptionFormatter(ProjectXmlStravaStringResolver()),
            clipboardHelper = RecordingClipboardHelper(),
            skiSessionRepository = fakeRepo,
            defaultDispatcher = testDispatcher
        )

        val unuploaded = sampleSession(id = "sess-manual", stravaActivityId = null)
        assertFalse(unuploaded.isUploadedToStrava)
        assertFalse(unuploaded.isManualStravaUpload)
        assertFalse(unuploaded.hasDirectStravaActivityLink)
        assertNull(StravaWebUploadCoordinator.resolveStravaTargetUrl(null))

        fakeRepo.currentSession = unuploaded
        coordinator.markSessionUploadedManually("sess-manual")

        assertEquals(-1L, StravaWebUploadCoordinator.STRAVA_MANUAL_UPLOAD_ID)
        assertEquals(-1L, fakeRepo.currentSession?.stravaActivityId)
        val manualSession = fakeRepo.currentSession!!
        assertTrue(manualSession.isUploadedToStrava)
        assertTrue(manualSession.isManualStravaUpload)
        assertFalse(manualSession.hasDirectStravaActivityLink)
        assertEquals(
            "https://www.strava.com/athlete/training",
            StravaWebUploadCoordinator.resolveStravaTargetUrl(manualSession.stravaActivityId)
        )

        // If a session already has a positive API activity ID, manual confirmation must not overwrite it
        fakeRepo.currentSession = sampleSession(id = "sess-api", stravaActivityId = 88990011L)
        coordinator.markSessionUploadedManually("sess-api")
        assertEquals(88990011L, fakeRepo.currentSession?.stravaActivityId)
        assertTrue(fakeRepo.currentSession!!.hasDirectStravaActivityLink)
        assertEquals(
            "https://www.strava.com/activities/88990011",
            StravaWebUploadCoordinator.resolveStravaTargetUrl(88990011L)
        )
    }

    @Test
    fun `StravaApi disconnect method targets June 2026 oauth revoke endpoint`() {
        val revokeMethod = StravaApi::class.java.declaredMethods.firstOrNull {
            it.name == "revokeToken"
        }
        assertTrue(revokeMethod != null, "Expected StravaApi.revokeToken method")
        val postAnnotation = revokeMethod!!.getAnnotation(POST::class.java)
        assertEquals("oauth/revoke", postAnnotation?.value)
    }

    private fun sampleSession(
        id: String,
        stravaActivityId: Long? = null
    ) = SkiSession(
        id = id,
        title = "Chopok Slnečný Deň",
        resortName = "Jasná – Chopok",
        startTimeEpochMs = baseEpochMs,
        endTimeEpochMs = baseEpochMs + 14_400_000L,
        isRecording = false,
        skiDistanceMeters = 18_400.0,
        totalDescentMeters = 3_620.0,
        runCount = 8,
        maxSpeedMps = 20.0f,
        avgSkiSpeedMps = 12.0f,
        liftDurationMs = 2_400_000L,
        queueDurationMs = 480_000L,
        snowCondition = SnowCondition.CORDUROY,
        stravaActivityId = stravaActivityId
    )

    private fun sampleSegments(): List<SessionSegment> = listOf(
        SessionSegment(
            id = "seg-run-1",
            sessionId = "web-1",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = baseEpochMs + 10_000L,
            endTimeEpochMs = baseEpochMs + 60_000L,
            distanceMeters = 1_500.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 380.0,
            maxSpeedMps = 20f,
            avgSpeedMps = 13f,
            maxSlopeDeg = 24f,
            avgSlopeDeg = 16f
        )
    )

    private fun samplePoints(): List<TrackPoint> = listOf(
        TrackPoint(
            sessionId = "web-1",
            timestampEpochMs = baseEpochMs + 15_000L,
            latitude = 48.9432,
            longitude = 19.5912,
            gpsAltitudeMeters = 1980.0,
            fusedAltitudeMeters = 1980.0,
            horizontalAccuracyMeters = 3.5f,
            speedMps = 14f,
            bearingDeg = 180f,
            pressureHpa = 805f,
            verticalSpeedMps = -3.0f,
            slopeDeg = 17f,
            rawState = ActivityState.SKIING,
            segmentId = "seg-run-1"
        ),
        TrackPoint(
            sessionId = "web-1",
            timestampEpochMs = baseEpochMs + 45_000L,
            latitude = 48.9510,
            longitude = 19.5890,
            gpsAltitudeMeters = 1600.0,
            fusedAltitudeMeters = 1600.0,
            horizontalAccuracyMeters = 3.5f,
            speedMps = 16f,
            bearingDeg = 185f,
            pressureHpa = 842f,
            verticalSpeedMps = -3.5f,
            slopeDeg = 18f,
            rawState = ActivityState.SKIING,
            segmentId = "seg-run-1"
        )
    )
}

private class FakeGpxPublicSaver(
    private val needsSaf: Boolean = false
) : GpxPublicSaver {
    var lastSavedPayload: EncodedGpxPayload? = null

    override fun requiresSafCreateDocument(): Boolean = needsSaf

    override suspend fun saveToPublicDownloads(payload: EncodedGpxPayload): SavedGpxResult {
        lastSavedPayload = payload
        return SavedGpxResult(
            fileName = payload.fileName,
            displayPath = "Downloads/PisteLab/${payload.fileName}",
            contentUri = null,
            sizeBytes = payload.sizeBytes,
            isGzipCompressed = payload.isGzipCompressed
        )
    }

    override suspend fun saveToSafDocumentUri(
        targetUri: Uri,
        payload: EncodedGpxPayload
    ): SavedGpxResult {
        lastSavedPayload = payload
        return SavedGpxResult(
            fileName = payload.fileName,
            displayPath = "Downloads/PisteLab/${payload.fileName}",
            contentUri = targetUri,
            sizeBytes = payload.sizeBytes,
            isGzipCompressed = payload.isGzipCompressed
        )
    }
}

private class RecordingClipboardHelper : StravaClipboardHelper {
    var lastLabel: String? = null
    var lastCopiedText: String? = null

    override fun copyPlainText(label: String, text: String) {
        lastLabel = label
        lastCopiedText = text
    }
}

private class InMemorySingleSessionRepository : SkiSessionRepository {
    var currentSession: SkiSession? = null

    override suspend fun getSessionById(sessionId: String): SkiSession? =
        currentSession?.takeIf { it.id == sessionId }

    override suspend fun updateStravaActivityId(sessionId: String, stravaActivityId: Long?) {
        val existing = currentSession
        if (existing != null && existing.id == sessionId) {
            currentSession = existing.copy(stravaActivityId = stravaActivityId)
        }
    }

    override fun observeAllSessions(): Flow<List<SkiSession>> = emptyFlow()
    override fun observeSessionById(sessionId: String): Flow<SkiSession?> = emptyFlow()
    override fun observeActiveRecordingSession(): Flow<SkiSession?> = emptyFlow()
    override suspend fun getActiveRecordingSession(): SkiSession? = null
    override suspend fun upsertSession(session: SkiSession) {
        currentSession = session
    }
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
