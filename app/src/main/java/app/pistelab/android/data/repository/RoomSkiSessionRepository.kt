package app.pistelab.android.data.repository

import androidx.room.withTransaction
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.local.PisteLabDatabase
import app.pistelab.android.data.local.dao.SessionSegmentDao
import app.pistelab.android.data.local.dao.SkiSessionDao
import app.pistelab.android.data.local.dao.TrackPointDao
import app.pistelab.android.data.local.mapper.toDomain
import app.pistelab.android.data.local.mapper.toEntity
import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.engine.SessionMerger
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.ValidSkiRunEndpointSummary
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class RoomSkiSessionRepository @Inject constructor(
    private val database: PisteLabDatabase,
    private val skiSessionDao: SkiSessionDao,
    private val trackPointDao: TrackPointDao,
    private val sessionSegmentDao: SessionSegmentDao,
    private val sessionPhotoRepository: SessionPhotoRepository,
    private val terrariumDemSampler: TerrariumDemElevationSampler,
    private val autoBackupWorkScheduler: AutoBackupWorkScheduler
) : SkiSessionRepository {

    override fun observeAllSessions(): Flow<List<SkiSession>> =
        skiSessionDao.observeAllSessions()
            .map { list -> list.map { it.toDomain() } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override fun observeSessionById(sessionId: String): Flow<SkiSession?> =
        skiSessionDao.observeSessionById(sessionId)
            .map { it?.toDomain() }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override fun observeActiveRecordingSession(): Flow<SkiSession?> =
        skiSessionDao.observeActiveRecordingSession()
            .map { it?.toDomain() }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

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
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
    }

    private val silhouetteCache = ConcurrentHashMap<String, List<SessionSilhouetteSample>>()
    private val silhouetteMutex = Mutex()

    private fun invalidateSilhouetteCacheForSession(sessionId: String) {
        if (sessionId.isBlank()) return
        val prefix = "$sessionId:"
        silhouetteCache.keys.removeIf { it.startsWith(prefix) }
    }

    private data class SilhouetteQueryKey(
        val cacheKey: String,
        val sessionId: String,
        val startEpochMs: Long,
        val endEpochMs: Long
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAllSessionSilhouettePoints(): Flow<Map<String, List<SessionSilhouetteSample>>> =
        skiSessionDao.observeAllSessions()
            .map { sessions ->
                sessions
                    .filter { !it.isRecording }
                    .map {
                        SilhouetteQueryKey(
                            cacheKey = "${it.id}:${it.trimStartTimeMs}:${it.trimEndTimeMs}",
                            sessionId = it.id,
                            startEpochMs = it.trimStartTimeMs ?: Long.MIN_VALUE,
                            endEpochMs = it.trimEndTimeMs ?: Long.MAX_VALUE
                        )
                    }
            }
            .distinctUntilChanged()
            .transformLatest { completedKeys ->
                if (completedKeys.isEmpty()) {
                    silhouetteCache.clear()
                    emit(emptyMap())
                    return@transformLatest
                }

                // Lock-free fast path: emit any already-cached silhouettes immediately (0 ms on revisit).
                val warmSnapshot = LinkedHashMap<String, List<SessionSilhouetteSample>>(completedKeys.size)
                var hasMissing = false
                for (entry in completedKeys) {
                    val cached = silhouetteCache[entry.cacheKey]
                    if (cached == null) {
                        hasMissing = true
                    } else if (cached.isNotEmpty()) {
                        warmSnapshot[entry.sessionId] = cached
                    }
                }
                if (!hasMissing) {
                    emit(warmSnapshot)
                    return@transformLatest
                }
                if (warmSnapshot.isNotEmpty()) {
                    emit(LinkedHashMap(warmSnapshot))
                }

                silhouetteMutex.withLock {
                    val activeCacheKeys = completedKeys.mapTo(HashSet(completedKeys.size * 2)) { it.cacheKey }
                    silhouetteCache.keys.retainAll(activeCacheKeys)

                    val uncachedUntrimmedIds = completedKeys
                        .filter {
                            !silhouetteCache.containsKey(it.cacheKey) &&
                                it.startEpochMs == Long.MIN_VALUE &&
                                it.endEpochMs == Long.MAX_VALUE
                        }
                        .map { it.sessionId }
                        .distinct()

                    val batchedUntrimmedCounts = if (uncachedUntrimmedIds.isNotEmpty()) {
                        val map = HashMap<String, Int>(uncachedUntrimmedIds.size)
                        uncachedUntrimmedIds.chunked(500).forEach { chunk ->
                            trackPointDao.getPointCountsForSessions(chunk).forEach { tuple ->
                                map[tuple.sessionId] = tuple.pointCount
                            }
                        }
                        map
                    } else {
                        emptyMap()
                    }

                    val result = LinkedHashMap<String, List<SessionSilhouetteSample>>(completedKeys.size)
                    var newlyLoadedCount = 0
                    var emittedFirstVisibleBatch = warmSnapshot.isNotEmpty()

                    for (entry in completedKeys) {
                        val cached = silhouetteCache[entry.cacheKey]
                        val samples = if (cached != null) {
                            cached
                        } else {
                            val isUntrimmed = entry.startEpochMs == Long.MIN_VALUE &&
                                entry.endEpochMs == Long.MAX_VALUE
                            val totalCount = if (isUntrimmed) {
                                batchedUntrimmedCounts[entry.sessionId] ?: 0
                            } else {
                                trackPointDao.getSilhouettePointCount(
                                    sessionId = entry.sessionId,
                                    startEpochMs = entry.startEpochMs,
                                    endEpochMs = entry.endEpochMs
                                )
                            }
                            val raw = if (totalCount > 144) {
                                val stride = (totalCount / 72).coerceAtLeast(1)
                                val strided = if (isUntrimmed) {
                                    trackPointDao.getUntrimmedStridedSilhouettePointsForSession(
                                        sessionId = entry.sessionId,
                                        stride = stride
                                    )
                                } else {
                                    trackPointDao.getStridedSilhouettePointsForSession(
                                        sessionId = entry.sessionId,
                                        startEpochMs = entry.startEpochMs,
                                        endEpochMs = entry.endEpochMs,
                                        stride = stride
                                    )
                                }
                                strided.ifEmpty {
                                    if (isUntrimmed) {
                                        trackPointDao.getUntrimmedSilhouettePointsForSession(
                                            sessionId = entry.sessionId
                                        )
                                    } else {
                                        trackPointDao.getSilhouettePointsForSession(
                                            sessionId = entry.sessionId,
                                            startEpochMs = entry.startEpochMs,
                                            endEpochMs = entry.endEpochMs
                                        )
                                    }
                                }
                            } else if (totalCount > 0) {
                                if (isUntrimmed) {
                                    trackPointDao.getUntrimmedSilhouettePointsForSession(
                                        sessionId = entry.sessionId
                                    )
                                } else {
                                    trackPointDao.getSilhouettePointsForSession(
                                        sessionId = entry.sessionId,
                                        startEpochMs = entry.startEpochMs,
                                        endEpochMs = entry.endEpochMs
                                    )
                                }
                            } else {
                                emptyList()
                            }
                            val decimated = decimateSilhouettePoints(raw, maxPoints = 72)
                            silhouetteCache[entry.cacheKey] = decimated
                            newlyLoadedCount++
                            decimated
                        }
                        if (samples.isNotEmpty()) {
                            result[entry.sessionId] = samples
                        }
                        // Emit the top visible screenful early when cold-loading a large history.
                        if (!emittedFirstVisibleBatch &&
                            newlyLoadedCount >= INITIAL_VISIBLE_SILHOUETTE_BATCH &&
                            completedKeys.size > INITIAL_VISIBLE_SILHOUETTE_BATCH
                        ) {
                            emittedFirstVisibleBatch = true
                            emit(LinkedHashMap(result))
                        }
                    }
                    emit(result)
                }
            }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    private fun decimateSilhouettePoints(
        tuples: List<app.pistelab.android.data.local.dao.SessionSilhouettePointTuple>,
        maxPoints: Int
    ): List<SessionSilhouetteSample> {
        if (tuples.isEmpty()) return emptyList()
        if (tuples.size <= maxPoints) {
            return tuples.map {
                SessionSilhouetteSample(it.latitude, it.longitude, it.speedMps)
            }
        }
        val step = (tuples.size - 1).toDouble() / (maxPoints - 1).toDouble()
        return List(maxPoints) { i ->
            val idx = (i * step).toInt().coerceIn(0, tuples.lastIndex)
            val t = tuples[idx]
            SessionSilhouetteSample(t.latitude, t.longitude, t.speedMps)
        }
    }

    override suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?) {
        skiSessionDao.updateSnowConditionTag(sessionId, snowCondition?.dbValue)
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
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
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
    }

    override suspend fun updateSessionResortName(
        sessionId: String,
        resortName: String?
    ) {
        val sanitized = resortName?.trim()?.takeIf { it.isNotEmpty() }
        skiSessionDao.updateSessionResortName(
            sessionId = sessionId,
            resortName = sanitized
        )
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
    }

    override suspend fun updateSessionMode(
        sessionId: String,
        mode: SkiMode
    ) {
        skiSessionDao.updateSessionMode(
            sessionId = sessionId,
            mode = mode.dbValue
        )
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
    }

    override suspend fun deleteTrackPointsFrom(
        sessionId: String,
        fromEpochMs: Long
    ) {
        trackPointDao.deleteTrackPointsFrom(
            sessionId = sessionId,
            fromEpochMs = fromEpochMs
        )
        invalidateSilhouetteCacheForSession(sessionId)
    }

    override suspend fun mergeSessions(
        sessionIds: List<String>,
        overrideTitle: String?
    ): Result<String> = runCatching {
        val distinctIds = sessionIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        require(distinctIds.size >= 2) {
            "At least 2 distinct sessions are required to merge"
        }

        val fragments = distinctIds.map { id ->
            val session = skiSessionDao.getSessionById(id)?.toDomain()
                ?: error("Session $id not found")
            require(!session.isRecording) {
                "Cannot merge actively recording session $id"
            }
            val points = trackPointDao.getTrackPointsForSession(id).map { it.toDomain() }
            val segments = sessionSegmentDao.getSegmentsForSession(id).map { it.toDomain() }
            SessionMerger.FragmentInput(
                session = session,
                trackPoints = points,
                segments = segments
            )
        }

        val allPointsForDem = fragments.flatMap { it.trackPoints }
        val demLookup = runCatching {
            if (allPointsForDem.isNotEmpty()) {
                terrariumDemSampler.prepareLookupForPoints(allPointsForDem)
            } else {
                null
            }
        }.getOrNull()

        val mergedSessionId = UUID.randomUUID().toString()
        val mergedResult = withContext(Dispatchers.Default) {
            SessionMerger().merge(
                fragments = fragments,
                mergedSessionId = mergedSessionId,
                overrideTitle = overrideTitle,
                recomputeElevationFusion = true,
                demLookup = demLookup
            )
        }

        database.withTransaction {
            skiSessionDao.upsertSession(mergedResult.mergedSession.toEntity())
            mergedResult.trackPoints.chunked(500).forEach { batch ->
                trackPointDao.insertTrackPoints(batch.map { it.toEntity() })
            }
            replaceSegmentsInternal(
                sessionId = mergedSessionId,
                segments = mergedResult.segments,
                reassignPointSegmentsByTime = false
            )
            mergedResult.replacedSessionIds.forEach { replacedId ->
                skiSessionDao.deleteSessionById(replacedId)
            }
        }

        runCatching {
            sessionPhotoRepository.mergeSessionPhotos(
                sourceSessionIds = mergedResult.replacedSessionIds,
                targetSessionId = mergedSessionId
            )
        }

        autoBackupWorkScheduler.markDataDirtyAndSchedule()
        mergedSessionId
    }

    override suspend fun deleteSession(sessionId: String) {
        skiSessionDao.deleteSessionById(sessionId)
        invalidateSilhouetteCacheForSession(sessionId)
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
    }

    override suspend fun insertTrackPoint(point: TrackPoint): Long {
        invalidateSilhouetteCacheForSession(point.sessionId)
        return trackPointDao.insertTrackPoint(point.toEntity())
    }

    override suspend fun insertTrackPoints(points: List<TrackPoint>) {
        if (points.isEmpty()) return
        points.asSequence().map { it.sessionId }.distinct().forEach(::invalidateSilhouetteCacheForSession)
        database.withTransaction {
            points.chunked(500).forEach { batch ->
                trackPointDao.insertTrackPoints(batch.map { it.toEntity() })
            }
        }
    }

    override fun observeTrackPoints(sessionId: String): Flow<List<TrackPoint>> =
        trackPointDao.observeTrackPointsForSession(sessionId)
            .map { list -> list.map { it.toDomain() } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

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
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
    }

    override suspend fun saveRecalculatedSession(
        session: SkiSession,
        updatedPoints: List<TrackPoint>,
        segments: List<SessionSegment>
    ) {
        val validSegmentIds = segments.mapTo(HashSet()) { it.id }
        val persistedUpdates = updatedPoints
            .filter { it.id > 0L }
            .map { pt ->
                if (pt.segmentId != null && pt.segmentId !in validSegmentIds) {
                    pt.copy(segmentId = null)
                } else {
                    pt
                }
            }
        database.withTransaction {
            skiSessionDao.upsertSession(session.toEntity())
            persistedUpdates
                .chunked(500)
                .forEach { batch ->
                    trackPointDao.updateTrackPoints(batch.map { it.toEntity() })
                }
            replaceSegmentsInternal(
                sessionId = session.id,
                segments = segments,
                reassignPointSegmentsByTime = persistedUpdates.isEmpty()
            )
        }
        invalidateSilhouetteCacheForSession(session.id)
        autoBackupWorkScheduler.markDataDirtyAndSchedule()
    }

    override suspend fun saveImportedSession(
        session: SkiSession,
        points: List<TrackPoint>,
        segments: List<SessionSegment>
    ) {
        invalidateSilhouetteCacheForSession(session.id)
        val validSegmentIds = segments.mapTo(HashSet()) { it.id }
        val normalizedPoints = points.map { pt ->
            if (pt.segmentId != null && pt.segmentId !in validSegmentIds) {
                pt.copy(segmentId = null)
            } else {
                pt
            }
        }
        val allAssigned = segments.isEmpty() || normalizedPoints.any { it.segmentId != null }
        database.withTransaction {
            skiSessionDao.upsertSession(session.toEntity())
            normalizedPoints.chunked(500).forEach { batch ->
                trackPointDao.insertTrackPoints(batch.map { it.toEntity() })
            }
            replaceSegmentsInternal(
                sessionId = session.id,
                segments = segments,
                reassignPointSegmentsByTime = !allAssigned
            )
        }
    }

    private suspend fun replaceSegmentsInternal(
        sessionId: String,
        segments: List<SessionSegment>,
        reassignPointSegmentsByTime: Boolean = true
    ) {
        sessionSegmentDao.replaceSegmentsForSession(
            sessionId = sessionId,
            segments = segments.map { it.toEntity() }
        )
        if (reassignPointSegmentsByTime) {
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
    }

    override fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegment>> =
        sessionSegmentDao.observeSegmentsForSession(sessionId)
            .map { list -> list.map { it.toDomain() } }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override suspend fun getSegmentsForSession(sessionId: String): List<SessionSegment> =
        sessionSegmentDao.getSegmentsForSession(sessionId).map { it.toDomain() }

    override suspend fun getMatchingRunsByOsmFeature(osmFeatureId: String): List<SessionSegment> =
        sessionSegmentDao.getMatchingRunsByOsmFeature(osmFeatureId).map { it.toDomain() }

    override suspend fun getMatchingRunsByOsmFeatures(
        osmFeatureIds: Collection<String>
    ): List<SessionSegment> {
        val unique = osmFeatureIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (unique.isEmpty()) return emptyList()
        return unique
            .chunked(500)
            .flatMap { chunk -> sessionSegmentDao.getMatchingRunsByOsmFeatures(chunk) }
            .map { it.toDomain() }
            .sortedByDescending { it.startTimeEpochMs }
    }

    override suspend fun getAllValidSkiRuns(): List<SessionSegment> =
        sessionSegmentDao.getAllValidSkiRuns().map { it.toDomain() }

    override suspend fun getMaxValidSkiRunSpeedMps(): Float? =
        sessionSegmentDao.getMaxValidSkiRunSpeedMps()

    override suspend fun getDistinctResortNames(): List<String> =
        skiSessionDao.getDistinctResortNames()

    override suspend fun getSessionCentroid(sessionId: String): Pair<Double, Double>? =
        trackPointDao.getSessionCentroid(sessionId)?.let { it.latitude to it.longitude }

    override suspend fun getAllSessionCentroids(): Map<String, Pair<Double, Double>> =
        trackPointDao.getAllSessionCentroids().associate { it.sessionId to (it.latitude to it.longitude) }

    override suspend fun getValidSkiRunEndpoints(): Map<String, ValidSkiRunEndpointSummary> =
        trackPointDao.getValidSkiRunEndpoints()
            .mapNotNull { row ->
                if (row.sampleCount < 2 ||
                    row.startLatitude == null ||
                    row.startLongitude == null ||
                    row.endLatitude == null ||
                    row.endLongitude == null
                ) {
                    null
                } else {
                    ValidSkiRunEndpointSummary(
                        segmentId = row.segmentId,
                        startLatitude = row.startLatitude,
                        startLongitude = row.startLongitude,
                        endLatitude = row.endLatitude,
                        endLongitude = row.endLongitude
                    )
                }
            }
            .associateBy { it.segmentId }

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
            val matchedResort = resortName?.trim()?.takeIf { it.isNotEmpty() }

            skiSessionDao.updateOsmMatchingSummary(
                sessionId = sessionId,
                resortName = matchedResort,
                easyDistanceMeters = easyDistanceMeters,
                intermediateDistanceMeters = intermediateDistanceMeters,
                advancedDistanceMeters = advancedDistanceMeters,
                freerideDistanceMeters = freerideDistanceMeters
            )
            // Never unconditionally overwrite user-renamed session titles here;
            // OsmPisteMatchingService safely renames only generic default "Ski Day" titles.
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

    companion object {
        private const val INITIAL_VISIBLE_SILHOUETTE_BATCH = 8
    }
}
