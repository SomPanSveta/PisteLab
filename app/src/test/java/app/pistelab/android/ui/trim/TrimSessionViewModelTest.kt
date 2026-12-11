package app.pistelab.android.ui.trim

import androidx.lifecycle.SavedStateHandle
import app.pistelab.android.domain.engine.ElevationFilter
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.engine.SyntheticSkiDayGenerator
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrimSessionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `applies suggested car-drive trim recalculates live metrics resets and saves non-destructively`() =
        runTest(testDispatcher) {
            val sessionId = "trim-vm-test-session"
            val generator = SyntheticSkiDayGenerator(sessionId = sessionId)
                .appendQueue(durationSec = 35)
                .appendLift(durationSec = 180, elevationGainMeters = 420.0)
                .appendSkiRun(
                    activeDurationSec = 140,
                    elevationLossMeters = 410.0,
                    cruiseHorizSpeedMps = 13.0,
                    peakHorizSpeedMps = 17.5
                )
                .appendStandstill(durationSec = 25)
                .appendCarDrive(
                    durationSec = 300,
                    cruiseSpeedMps = 25.0,
                    totalElevationDropMeters = 35.0
                )

            val filteredPoints = generator.buildFilteredPoints(ElevationFilter())
            val originalPointCount = filteredPoints.size
            val trimProcessor = TrimProcessor()
            val untrimmed = trimProcessor.processSession(
                session = generator.createBaseSession(),
                originalPoints = filteredPoints
            )
            assertNotNull(untrimmed.suggestedTrimEndTimeMs)

            val fakeSessionRepo = FakeSkiSessionRepository().apply {
                seed(
                    session = untrimmed.session,
                    points = filteredPoints,
                    segments = untrimmed.segments
                )
            }
            val fakePrefsRepo = FakeUserPreferencesRepository()

            val viewModel = TrimSessionViewModel(
                savedStateHandle = SavedStateHandle(mapOf("sessionId" to sessionId)),
                skiSessionRepository = fakeSessionRepo,
                userPreferencesRepository = fakePrefsRepo,
                trimProcessor = trimProcessor,
                computeDispatcher = testDispatcher
            )
            advanceUntilIdle()

            val initialState = viewModel.uiState.value
            assertFalse(initialState.isLoading)
            assertNotNull(initialState.originalSuggestedTrimEndEpochMs)
            assertTrue(initialState.canApplySuggestedTrim)
            // Untrimmed max speed includes the 25 m/s (90 km/h) car ride
            assertTrue(initialState.previewRawMaxSpeedMps > 22.0f)

            // 1. Apply one-tap suggested trim -> car speed disappears, ski run remains intact
            viewModel.applySuggestedTrim()
            advanceUntilIdle()

            val afterSuggested = viewModel.uiState.value
            assertFalse(afterSuggested.canApplySuggestedTrim)
            assertTrue(afterSuggested.canResetToOriginal)
            assertTrue(
                afterSuggested.previewRawMaxSpeedMps < 20.0f,
                "Expected max speed after trimming car drive to return to ski speed (< 20 m/s), got ${afterSuggested.previewRawMaxSpeedMps}"
            )
            assertEquals(1, afterSuggested.previewRawRunCount)

            // 2. Reset back to full original recording -> highway speed returns
            viewModel.resetToOriginal()
            advanceUntilIdle()

            val afterReset = viewModel.uiState.value
            assertFalse(afterReset.canResetToOriginal)
            assertEquals(afterReset.rawMinEpochMs, afterReset.selectedStartEpochMs)
            assertEquals(afterReset.rawMaxEpochMs, afterReset.selectedEndEpochMs)
            assertTrue(afterReset.previewRawMaxSpeedMps > 22.0f)

            // 3. Re-apply suggested trim and save non-destructively to repository
            viewModel.applySuggestedTrim()
            advanceUntilIdle()
            viewModel.saveTrim()
            advanceUntilIdle()

            val savedState = viewModel.uiState.value
            assertTrue(savedState.isSaved)

            val persistedSession = fakeSessionRepo.getSessionById(sessionId)
            assertNotNull(persistedSession)
            assertEquals(
                initialState.originalSuggestedTrimEndEpochMs,
                persistedSession!!.trimEndTimeMs
            )
            assertTrue(persistedSession.maxSpeedMps < 20.0f)
            assertEquals(1, persistedSession.runCount)

            // Verify 100% of raw TrackPoint records remain preserved in repository
            val persistedPoints = fakeSessionRepo.getTrackPoints(sessionId)
            assertEquals(originalPointCount, persistedPoints.size)
        }
}

private class FakeSkiSessionRepository : SkiSessionRepository {

    private val sessionsFlow = MutableStateFlow<Map<String, SkiSession>>(emptyMap())
    private val pointsBySession = HashMap<String, MutableList<TrackPoint>>()
    private val segmentsBySession = HashMap<String, List<SessionSegment>>()

    fun seed(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>
    ) {
        sessionsFlow.value = sessionsFlow.value + (session.id to session)
        pointsBySession[session.id] = points.toMutableList()
        segmentsBySession[session.id] = segments
    }

    override fun observeAllSessions(): Flow<List<SkiSession>> =
        sessionsFlow.map { it.values.toList() }

    override fun observeSessionById(sessionId: String): Flow<SkiSession?> =
        sessionsFlow.map { it[sessionId] }

    override fun observeActiveRecordingSession(): Flow<SkiSession?> =
        sessionsFlow.map { map -> map.values.firstOrNull { it.isRecording } }

    override suspend fun getSessionById(sessionId: String): SkiSession? =
        sessionsFlow.value[sessionId]

    override suspend fun getActiveRecordingSession(): SkiSession? =
        sessionsFlow.value.values.firstOrNull { it.isRecording }

    override suspend fun upsertSession(session: SkiSession) {
        sessionsFlow.value = sessionsFlow.value + (session.id to session)
    }

    override suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?) {
        val current = sessionsFlow.value[sessionId] ?: return
        upsertSession(current.copy(snowCondition = snowCondition))
    }

    override suspend fun updateWeatherContext(
        sessionId: String,
        peakTempC: Float?,
        valleyTempC: Float?,
        windSpeedMps: Float?,
        weatherCode: Int?
    ) {
        val current = sessionsFlow.value[sessionId] ?: return
        upsertSession(
            current.copy(
                peakTempC = peakTempC,
                valleyTempC = valleyTempC,
                windSpeedMps = windSpeedMps,
                weatherCode = weatherCode
            )
        )
    }

    override suspend fun updateTrimBounds(
        sessionId: String,
        trimStartTimeMs: Long?,
        trimEndTimeMs: Long?
    ) {
        val current = sessionsFlow.value[sessionId] ?: return
        upsertSession(
            current.copy(
                trimStartTimeMs = trimStartTimeMs,
                trimEndTimeMs = trimEndTimeMs
            )
        )
    }

    override suspend fun updateSuggestedTrimEnd(
        sessionId: String,
        suggestedTrimEndTimeMs: Long?
    ) {
        val current = sessionsFlow.value[sessionId] ?: return
        upsertSession(current.copy(suggestedTrimEndTimeMs = suggestedTrimEndTimeMs))
    }

    override suspend fun updateStravaActivityId(
        sessionId: String,
        stravaActivityId: Long?
    ) {
        val current = sessionsFlow.value[sessionId] ?: return
        upsertSession(current.copy(stravaActivityId = stravaActivityId))
    }

    override suspend fun deleteSession(sessionId: String) {
        sessionsFlow.value = sessionsFlow.value - sessionId
        pointsBySession.remove(sessionId)
        segmentsBySession.remove(sessionId)
    }

    override suspend fun insertTrackPoint(point: TrackPoint): Long {
        val list = pointsBySession.getOrPut(point.sessionId) { ArrayList() }
        list.add(point)
        return list.size.toLong()
    }

    override suspend fun insertTrackPoints(points: List<TrackPoint>) {
        points.forEach { insertTrackPoint(it) }
    }

    override fun observeTrackPoints(sessionId: String): Flow<List<TrackPoint>> =
        MutableStateFlow(pointsBySession[sessionId].orEmpty())

    override suspend fun getTrackPoints(sessionId: String): List<TrackPoint> =
        pointsBySession[sessionId]?.toList().orEmpty()

    override suspend fun getTrackPointsInRange(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long
    ): List<TrackPoint> =
        getTrackPoints(sessionId).filter { it.timestampEpochMs in startEpochMs..endEpochMs }

    override suspend fun getLatestTrackPoint(sessionId: String): TrackPoint? =
        pointsBySession[sessionId]?.maxByOrNull { it.timestampEpochMs }

    override suspend fun replaceSegmentsForSession(
        sessionId: String,
        segments: List<SessionSegment>
    ) {
        segmentsBySession[sessionId] = segments
    }

    override suspend fun saveTrimmedSession(
        session: SkiSession,
        segments: List<SessionSegment>
    ) {
        upsertSession(session)
        replaceSegmentsForSession(session.id, segments)
    }

    override fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegment>> =
        MutableStateFlow(segmentsBySession[sessionId].orEmpty())

    override suspend fun getSegmentsForSession(sessionId: String): List<SessionSegment> =
        segmentsBySession[sessionId].orEmpty()

    override suspend fun getMatchingRunsByOsmFeature(osmFeatureId: String): List<SessionSegment> =
        segmentsBySession.values.flatten().filter { it.osmFeatureId == osmFeatureId }

    override suspend fun getAllValidSkiRuns(): List<SessionSegment> =
        segmentsBySession.values.flatten().filter { it.runNumber != null }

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

private class FakeUserPreferencesRepository : UserPreferencesRepository {

    private val state = MutableStateFlow(
        UserPreferences(
            measurementSystem = MeasurementSystem.METRIC,
            slopeUnit = SlopeUnit.DEGREES,
            pisteColorScheme = PisteColorScheme.EUROPE,
            ttsEnabled = true,
            ttsFallbackToEnglish = true,
            stravaAlwaysEnglish = false
        )
    )

    override val userPreferences: Flow<UserPreferences> = state

    override suspend fun setMeasurementSystem(system: MeasurementSystem) {
        state.value = state.value.copy(measurementSystem = system)
    }

    override suspend fun setSlopeUnit(unit: SlopeUnit) {
        state.value = state.value.copy(slopeUnit = unit)
    }

    override suspend fun setPisteColorScheme(scheme: PisteColorScheme) {
        state.value = state.value.copy(pisteColorScheme = scheme)
    }

    override suspend fun setTtsEnabled(enabled: Boolean) {
        state.value = state.value.copy(ttsEnabled = enabled)
    }

    override suspend fun setTtsFallbackToEnglish(enabled: Boolean) {
        state.value = state.value.copy(ttsFallbackToEnglish = enabled)
    }

    override suspend fun setStravaAlwaysEnglish(enabled: Boolean) {
        state.value = state.value.copy(stravaAlwaysEnglish = enabled)
    }

    override suspend fun setDisplayFontScale(scale: DisplayFontScale) {
        state.value = state.value.copy(displayFontScale = scale)
    }
}
