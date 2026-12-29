package app.pistelab.android.data.remote

import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.data.remote.osm.OsmAutoMatchPolicy
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.weather.OpenMeteoWeatherService
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.repository.SkiSessionRepository
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Serializes all post-session online enrichment steps (Open-Meteo weather, Terrarium DEM ground
 * anchoring + temperature-compensated barometric re-fusion, and Overpass OSM piste matching)
 * behind a per-session [Mutex].
 *
 * Eliminates the race condition where parallel weather re-fusion (`saveRecalculatedSession`)
 * could regenerate segment UUIDs while OSM matching (`updateSegmentOsmMatch`) was in flight.
 */
@Singleton
class SessionEnrichmentCoordinator @Inject constructor(
    private val skiSessionRepository: SkiSessionRepository,
    private val openMeteoWeatherService: OpenMeteoWeatherService,
    private val terrariumDemSampler: TerrariumDemElevationSampler,
    private val osmPisteMatchingService: OsmPisteMatchingService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    private val sessionMutexes = ConcurrentHashMap<String, Mutex>()
    private val trimProcessor = TrimProcessor()

    /**
     * Runs weather, DEM, and OSM enrichment sequentially for [sessionId].
     *
     * @return `true` if the session is now fully enriched or no retry is warranted; `false` if a
     *   recoverable transient failure occurred and `WorkManager` should retry with backoff.
     */
    suspend fun enrichSession(sessionId: String): Boolean = withContext(ioDispatcher) {
        val mutex = sessionMutexes.computeIfAbsent(sessionId) { Mutex() }
        mutex.withLock {
            val session = skiSessionRepository.getSessionById(sessionId) ?: return@withLock true
            if (session.isRecording) return@withLock true

            val points = skiSessionRepository.getTrackPoints(sessionId)
            if (points.size < 2) return@withLock true

            val nowMs = System.currentTimeMillis()
            val endMs = session.endTimeEpochMs ?: points.last().timestampEpochMs
            val sessionMidpointMs = (session.startTimeEpochMs + endMs) / 2L

            var needsRefusion = false
            var transientFailure = false

            // 1 & 2. Run Open-Meteo weather enrichment and Terrarium DEM tile preparation in parallel
            // (neither touches segment rows; weather updates only ski_sessions weather columns while
            // DEM prepares PNG tiles on disk).
            val missingWeather = session.weatherCode == null && (nowMs - endMs) <= MAX_WEATHER_AGE_MS
            val hadDemOnDisk = terrariumDemSampler.hasCachedCoverageForPoints(points)

            val (enrichedWeather, demLookup) = coroutineScope {
                val weatherDeferred = if (missingWeather) {
                    async {
                        openMeteoWeatherService.enrichSessionWeather(
                            sessionId = sessionId,
                            points = points,
                            targetEpochMs = sessionMidpointMs
                        )
                    }
                } else {
                    null
                }
                val demDeferred = async {
                    runCatching {
                        terrariumDemSampler.prepareLookupForPoints(points, networkTimeoutMs = 15_000L)
                    }.getOrNull()
                }
                weatherDeferred?.await() to demDeferred.await()
            }

            if (missingWeather) {
                if (enrichedWeather == true) {
                    if (points.any { (it.pressureHpa ?: 0f) > 10f }) {
                        needsRefusion = true
                    }
                } else {
                    transientFailure = true
                }
            }

            if (!hadDemOnDisk && demLookup != null) {
                needsRefusion = true
            } else if (!hadDemOnDisk && demLookup == null) {
                transientFailure = true
            }

            // 3. Re-fuse elevation & metrics once (before OSM matching so segment UUIDs remain stable!)
            if (needsRefusion) {
                val freshSession = skiSessionRepository.getSessionById(sessionId)
                val freshSegments = skiSessionRepository.getSegmentsForSession(sessionId)
                if (freshSession != null && !freshSession.isRecording) {
                    val recomputed = withContext(defaultDispatcher) {
                        trimProcessor.processSession(
                            session = freshSession,
                            originalPoints = points,
                            recomputeElevationFusion = true,
                            existingSegments = freshSegments,
                            demLookup = demLookup
                        )
                    }
                    skiSessionRepository.saveRecalculatedSession(
                        session = recomputed.session,
                        updatedPoints = recomputed.smoothedAllPoints,
                        segments = recomputed.segments
                    )
                }
            }

            // 4. OSM Piste & Lift matching (safe now that segment UUIDs are finalized).
            // Skip automatic alpine piste matching for flat/rolling Nordic disciplines
            // (CROSS_COUNTRY, SNOWSHOE) so long 15-30 km loops do not fire huge Overpass queries.
            val latestSession = skiSessionRepository.getSessionById(sessionId) ?: return@withLock true
            val latestSegments = skiSessionRepository.getSegmentsForSession(sessionId)
            val skiDifficulties = latestSegments
                .filter { it.type == SegmentType.SKIING && it.runNumber != null }
                .map { it.pisteDifficulty }
            val needsOsm = !latestSession.isRecording &&
                !latestSession.mode.isContinuousEndurance &&
                OsmAutoMatchPolicy.needsMatching(skiDifficulties)
            if (needsOsm) {
                val osmResult = osmPisteMatchingService.matchSession(sessionId)
                if (OsmAutoMatchPolicy.isTransientFailure(osmResult)) {
                    transientFailure = true
                }
            }

            !transientFailure
        }
    }

    /**
     * Returns IDs of recent completed sessions (last 14 days, max 8) that are still missing
     * weather context, cached DEM tiles, or OSM piste tags.
     */
    suspend fun findSessionsNeedingEnrichment(limit: Int = 8): List<String> = withContext(ioDispatcher) {
        val nowMs = System.currentTimeMillis()
        val sessions = skiSessionRepository.observeAllSessions().first()
        val candidates = ArrayList<String>(limit)
        for (session in sessions) {
            if (candidates.size >= limit) break
            if (session.isRecording) continue
            val endMs = session.endTimeEpochMs ?: session.startTimeEpochMs
            if (nowMs - endMs > MAX_SWEEP_AGE_MS) continue

            val missingWeather = session.weatherCode == null && (nowMs - endMs) <= MAX_WEATHER_AGE_MS
            val segments = skiSessionRepository.getSegmentsForSession(session.id)
            val skiDifficulties = segments
                .filter { it.type == SegmentType.SKIING && it.runNumber != null }
                .map { it.pisteDifficulty }
            val needsOsm = !session.mode.isContinuousEndurance &&
                OsmAutoMatchPolicy.needsMatching(skiDifficulties)
            if (missingWeather || needsOsm) {
                candidates.add(session.id)
            }
        }
        candidates
    }

    companion object {
        private const val MAX_WEATHER_AGE_MS = 7L * 24L * 3600L * 1_000L
        private const val MAX_SWEEP_AGE_MS = 14L * 24L * 3600L * 1_000L
    }
}
