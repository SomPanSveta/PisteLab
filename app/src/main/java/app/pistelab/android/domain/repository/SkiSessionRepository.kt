package app.pistelab.android.domain.repository

import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class SessionSilhouetteSample(
    val latitude: Double,
    val longitude: Double,
    val speedMps: Float
)

data class ValidSkiRunEndpointSummary(
    val segmentId: String,
    val startLatitude: Double,
    val startLongitude: Double,
    val endLatitude: Double,
    val endLongitude: Double
)

interface SkiSessionRepository {

    fun observeAllSessions(): Flow<List<SkiSession>>

    fun observeSessionById(sessionId: String): Flow<SkiSession?>

    fun observeActiveRecordingSession(): Flow<SkiSession?>

    suspend fun getSessionById(sessionId: String): SkiSession?

    suspend fun getActiveRecordingSession(): SkiSession?

    suspend fun upsertSession(session: SkiSession)

    suspend fun renameSession(sessionId: String, newTitle: String) {
        val current = getSessionById(sessionId) ?: return
        val sanitized = newTitle.trim()
        if (sanitized.isNotEmpty()) {
            upsertSession(current.copy(title = sanitized))
        }
    }

    fun observeAllSessionSilhouettePoints(): Flow<Map<String, List<SessionSilhouetteSample>>> =
        flowOf(emptyMap())

    suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?)

    suspend fun updateWeatherContext(
        sessionId: String,
        peakTempC: Float?,
        valleyTempC: Float?,
        windSpeedMps: Float?,
        weatherCode: Int?
    )

    suspend fun updateTrimBounds(
        sessionId: String,
        trimStartTimeMs: Long?,
        trimEndTimeMs: Long?
    )

    suspend fun updateSuggestedTrimEnd(
        sessionId: String,
        suggestedTrimEndTimeMs: Long?
    )

    suspend fun updateStravaActivityId(
        sessionId: String,
        stravaActivityId: Long?
    )

    suspend fun updateSessionGear(
        sessionId: String,
        gearId: String?
    ) {
        val current = getSessionById(sessionId) ?: return
        upsertSession(current.copy(gearId = gearId))
    }

    suspend fun updateSessionResortName(
        sessionId: String,
        resortName: String?
    ) {
        val current = getSessionById(sessionId) ?: return
        val sanitized = resortName?.trim()?.takeIf { it.isNotEmpty() }
        upsertSession(current.copy(resortName = sanitized))
    }

    suspend fun updateSessionMode(
        sessionId: String,
        mode: SkiMode
    ) {
        val current = getSessionById(sessionId) ?: return
        upsertSession(current.copy(mode = mode))
    }

    suspend fun deleteTrackPointsFrom(
        sessionId: String,
        fromEpochMs: Long
    ) = Unit

    suspend fun mergeSessions(
        sessionIds: List<String>,
        overrideTitle: String? = null
    ): Result<String> = Result.failure(UnsupportedOperationException("mergeSessions not implemented"))

    suspend fun deleteSession(sessionId: String)

    suspend fun insertTrackPoint(point: TrackPoint): Long

    suspend fun insertTrackPoints(points: List<TrackPoint>)

    fun observeTrackPoints(sessionId: String): Flow<List<TrackPoint>>

    suspend fun getTrackPoints(sessionId: String): List<TrackPoint>

    suspend fun getTrackPointsInRange(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long
    ): List<TrackPoint>

    suspend fun getLatestTrackPoint(sessionId: String): TrackPoint?

    suspend fun replaceSegmentsForSession(
        sessionId: String,
        segments: List<SessionSegment>
    )

    suspend fun saveTrimmedSession(
        session: SkiSession,
        segments: List<SessionSegment>
    )

    suspend fun saveRecalculatedSession(
        session: SkiSession,
        updatedPoints: List<TrackPoint>,
        segments: List<SessionSegment>
    ) {
        saveTrimmedSession(session = session, segments = segments)
    }

    suspend fun saveImportedSession(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>
    ) {
        upsertSession(session)
        insertTrackPoints(points)
        replaceSegmentsForSession(sessionId = session.id, segments = segments)
    }

    fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegment>>

    suspend fun getSegmentsForSession(sessionId: String): List<SessionSegment>

    suspend fun getMatchingRunsByOsmFeature(osmFeatureId: String): List<SessionSegment>

    suspend fun getMatchingRunsByOsmFeatures(osmFeatureIds: Collection<String>): List<SessionSegment> {
        val unique = osmFeatureIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (unique.isEmpty()) return emptyList()
        return unique
            .flatMap { getMatchingRunsByOsmFeature(it) }
            .distinctBy { it.id }
            .sortedByDescending { it.startTimeEpochMs }
    }

    suspend fun getAllValidSkiRuns(): List<SessionSegment>

    suspend fun getMaxValidSkiRunSpeedMps(): Float? =
        getAllValidSkiRuns().maxOfOrNull { it.maxSpeedMps }

    suspend fun getDistinctResortNames(): List<String> = emptyList()

    suspend fun getSessionCentroid(sessionId: String): Pair<Double, Double>? {
        val pts = getTrackPoints(sessionId)
        if (pts.isEmpty()) return null
        return pts.map { it.latitude }.average() to pts.map { it.longitude }.average()
    }

    suspend fun getAllSessionCentroids(): Map<String, Pair<Double, Double>> = emptyMap()

    suspend fun getValidSkiRunEndpoints(): Map<String, ValidSkiRunEndpointSummary>? = null

    suspend fun saveOsmMatchResult(
        sessionId: String,
        resortName: String?,
        easyDistanceMeters: Double,
        intermediateDistanceMeters: Double,
        advancedDistanceMeters: Double,
        freerideDistanceMeters: Double,
        segmentUpdates: List<SegmentOsmMatchUpdate>
    )
}
