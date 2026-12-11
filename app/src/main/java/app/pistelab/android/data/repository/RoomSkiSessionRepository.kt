package app.pistelab.android.data.repository

import androidx.room.withTransaction
import app.pistelab.android.data.local.PisteLabDatabase
import app.pistelab.android.data.local.dao.SessionSegmentDao
import app.pistelab.android.data.local.dao.SkiSessionDao
import app.pistelab.android.data.local.dao.TrackPointDao
import app.pistelab.android.data.local.mapper.toDomain
import app.pistelab.android.data.local.mapper.toEntity
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.domain.repository.SkiSessionRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class RoomSkiSessionRepository @Inject constructor(
    private val database: PisteLabDatabase,
    private val skiSessionDao: SkiSessionDao,
    private val trackPointDao: TrackPointDao,
    private val sessionSegmentDao: SessionSegmentDao
) : SkiSessionRepository {

    override fun observeAllSessions(): Flow<List<SkiSession>> =
        skiSessionDao.observeAllSessions().map { list -> list.map { it.toDomain() } }

    override fun observeSessionById(sessionId: String): Flow<SkiSession?> =
        skiSessionDao.observeSessionById(sessionId).map { it?.toDomain() }

    override fun observeActiveRecordingSession(): Flow<SkiSession?> =
        skiSessionDao.observeActiveRecordingSession().map { it?.toDomain() }

    override suspend fun getSessionById(sessionId: String): SkiSession? =
        skiSessionDao.getSessionById(sessionId)?.toDomain()

    override suspend fun getActiveRecordingSession(): SkiSession? =
        skiSessionDao.getActiveRecordingSession()?.toDomain()

    override suspend fun upsertSession(session: SkiSession) {
        skiSessionDao.upsertSession(session.toEntity())
    }

    override suspend fun renameSession(sessionId: String, newTitle: String) {
        val sanitized = newTitle.trim()
        if (sanitized.isEmpty()) return
        skiSessionDao.updateSessionTitle(sessionId = sessionId, title = sanitized)
    }

    override fun observeAllSessionSilhouettePoints(): Flow<Map<String, List<SessionSilhouetteSample>>> =
        trackPointDao.observeAllSilhouettePoints().map { tuples ->
            val grouped = LinkedHashMap<String, MutableList<SessionSilhouetteSample>>()
            for (tuple in tuples) {
                grouped.getOrPut(tuple.sessionId) { ArrayList() }.add(
                    SessionSilhouetteSample(
                        latitude = tuple.latitude,
                        longitude = tuple.longitude,
                        speedMps = tuple.speedMps
                    )
                )
            }
            grouped
        }

    override suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?) {
        skiSessionDao.updateSnowConditionTag(sessionId, snowCondition?.dbValue)
    }

    override suspend fun updateWeatherContext(
        sessionId: String,
        peakTempC: Float?,
        valleyTempC: Float?,
        windSpeedMps: Float?,
        weatherCode: Int?
    ) {
        skiSessionDao.updateWeatherContext(
            sessionId = sessionId,
            peakTempC = peakTempC,
            valleyTempC = valleyTempC,
            windSpeedMps = windSpeedMps,
            weatherCode = weatherCode
        )
    }

    override suspend fun updateTrimBounds(
        sessionId: String,
        trimStartTimeMs: Long?,
        trimEndTimeMs: Long?
    ) {
        skiSessionDao.updateTrimBounds(
            sessionId = sessionId,
            trimStartTimeMs = trimStartTimeMs,
            trimEndTimeMs = trimEndTimeMs
        )
    }

    override suspend fun updateSuggestedTrimEnd(
        sessionId: String,
        suggestedTrimEndTimeMs: Long?
    ) {
        skiSessionDao.updateSuggestedTrimEnd(
            sessionId = sessionId,
            suggestedTrimEndTimeMs = suggestedTrimEndTimeMs
        )
    }

    override suspend fun updateStravaActivityId(
        sessionId: String,
        stravaActivityId: Long?
    ) {
        skiSessionDao.updateStravaActivityId(
            sessionId = sessionId,
            stravaActivityId = stravaActivityId
        )
    }

    override suspend fun updateSessionGear(
        sessionId: String,
        gearId: String?
    ) {
        skiSessionDao.updateSessionGearId(
            sessionId = sessionId,
            gearId = gearId
        )
    }

    override suspend fun deleteSession(sessionId: String) {
        skiSessionDao.deleteSessionById(sessionId)
    }

    override suspend fun insertTrackPoint(point: TrackPoint): Long =
        trackPointDao.insertTrackPoint(point.toEntity())

    override suspend fun insertTrackPoints(points: List<TrackPoint>) {
        if (points.isEmpty()) return
        points.chunked(500).forEach { batch ->
            trackPointDao.insertTrackPoints(batch.map { it.toEntity() })
        }
    }

    override fun observeTrackPoints(sessionId: String): Flow<List<TrackPoint>> =
        trackPointDao.observeTrackPointsForSession(sessionId)
            .map { list -> list.map { it.toDomain() } }

    override suspend fun getTrackPoints(sessionId: String): List<TrackPoint> =
        trackPointDao.getTrackPointsForSession(sessionId).map { it.toDomain() }

    override suspend fun getTrackPointsInRange(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long
    ): List<TrackPoint> =
        trackPointDao.getTrackPointsInRange(sessionId, startEpochMs, endEpochMs)
            .map { it.toDomain() }

    override suspend fun getLatestTrackPoint(sessionId: String): TrackPoint? =
        trackPointDao.getLatestTrackPoint(sessionId)?.toDomain()

    override suspend fun replaceSegmentsForSession(
        sessionId: String,
        segments: List<SessionSegment>
    ) {
        database.withTransaction {
            replaceSegmentsInternal(sessionId, segments)
        }
    }

    override suspend fun saveTrimmedSession(
        session: SkiSession,
        segments: List<SessionSegment>
    ) {
        database.withTransaction {
            skiSessionDao.upsertSession(session.toEntity())
            replaceSegmentsInternal(session.id, segments)
        }
    }

    private suspend fun replaceSegmentsInternal(
        sessionId: String,
        segments: List<SessionSegment>
    ) {
        sessionSegmentDao.replaceSegmentsForSession(
            sessionId = sessionId,
            segments = segments.map { it.toEntity() }
        )
        trackPointDao.clearSegmentAssignmentsForSession(sessionId)
        segments.forEach { segment ->
            trackPointDao.assignSegmentToRange(
                sessionId = sessionId,
                startEpochMs = segment.startTimeEpochMs,
                endEpochMs = segment.endTimeEpochMs,
                segmentId = segment.id
            )
        }
    }

    override fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegment>> =
        sessionSegmentDao.observeSegmentsForSession(sessionId)
            .map { list -> list.map { it.toDomain() } }

    override suspend fun getSegmentsForSession(sessionId: String): List<SessionSegment> =
        sessionSegmentDao.getSegmentsForSession(sessionId).map { it.toDomain() }

    override suspend fun getMatchingRunsByOsmFeature(osmFeatureId: String): List<SessionSegment> =
        sessionSegmentDao.getMatchingRunsByOsmFeature(osmFeatureId).map { it.toDomain() }

    override suspend fun getAllValidSkiRuns(): List<SessionSegment> =
        sessionSegmentDao.getAllValidSkiRuns().map { it.toDomain() }

    override suspend fun saveOsmMatchResult(
        sessionId: String,
        resortName: String?,
        easyDistanceMeters: Double,
        intermediateDistanceMeters: Double,
        advancedDistanceMeters: Double,
        freerideDistanceMeters: Double,
        segmentUpdates: List<SegmentOsmMatchUpdate>
    ) {
        database.withTransaction {
            val existing = skiSessionDao.getSessionById(sessionId)
            val matchedResort = resortName?.trim()?.takeIf { it.isNotEmpty() }

            skiSessionDao.updateOsmMatchingSummary(
                sessionId = sessionId,
                resortName = matchedResort,
                easyDistanceMeters = easyDistanceMeters,
                intermediateDistanceMeters = intermediateDistanceMeters,
                advancedDistanceMeters = advancedDistanceMeters,
                freerideDistanceMeters = freerideDistanceMeters
            )
            if (existing != null && existing.resortName.isNullOrBlank() && matchedResort != null) {
                skiSessionDao.updateSessionTitle(sessionId = sessionId, title = matchedResort)
            }
            segmentUpdates.forEach { update ->
                sessionSegmentDao.updateSegmentOsmMatch(
                    segmentId = update.segmentId,
                    osmFeatureId = update.osmFeatureId,
                    featureName = update.featureName,
                    pisteDifficulty = update.pisteDifficulty
                )
            }
        }
    }
}
