package app.pistelab.android.data.remote.osm

import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmPisteMatcher
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

sealed interface OsmSyncOutcome {
    data class Matched(
        val matchedSkiRuns: Int,
        val matchedLifts: Int,
        val resortName: String?,
        val fromLocalCache: Boolean
    ) : OsmSyncOutcome

    data object NoFeaturesMatched : OsmSyncOutcome
    data object EmptySession : OsmSyncOutcome
    data class NoInternet(val debugDetail: String? = null) : OsmSyncOutcome
    data class RateLimited(val debugDetail: String? = null) : OsmSyncOutcome
    data class ServerOverloaded(val debugDetail: String? = null) : OsmSyncOutcome
    data class BadRequest(val debugDetail: String? = null) : OsmSyncOutcome
    data class ParseError(val debugDetail: String? = null) : OsmSyncOutcome
    data class ServerError(val debugDetail: String? = null) : OsmSyncOutcome
}

/**
 * Coordinates 30-day cached Overpass API lookups (`OsmAreaCacheRepository`), pure domain map
 * matching ([OsmPisteMatcher]), and Room persistence of piste/lift names and difficulty breakdown.
 */
@Singleton
class OsmPisteMatchingService @Inject constructor(
    private val overpassApiClient: OverpassApiClient,
    private val osmAreaCacheRepository: OsmAreaCacheRepository,
    private val skiSessionRepository: SkiSessionRepository,
    private val osmPisteMatcher: OsmPisteMatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    suspend fun matchSession(
        sessionId: String,
        forceNetworkRefresh: Boolean = false
    ): OsmSyncOutcome = withContext(ioDispatcher) {
        val session = skiSessionRepository.getSessionById(sessionId)
            ?: return@withContext OsmSyncOutcome.EmptySession
        val points = skiSessionRepository.getTrackPoints(sessionId)
        val segments = skiSessionRepository.getSegmentsForSession(sessionId)

        if (points.isEmpty() || segments.isEmpty()) {
            return@withContext OsmSyncOutcome.EmptySession
        }

        val queryBox = osmPisteMatcher.computeBufferedBoundingBox(
            points = points,
            bufferMeters = SESSION_BUFFER_METERS
        ) ?: return@withContext OsmSyncOutcome.EmptySession

        val nowMs = System.currentTimeMillis()
        runCatching { osmAreaCacheRepository.purgeExpiredCaches(nowMs) }

        val existingCache = if (!forceNetworkRefresh) {
            osmAreaCacheRepository.findValidContainingCache(
                minLat = queryBox.minLat,
                maxLat = queryBox.maxLat,
                minLon = queryBox.minLon,
                maxLon = queryBox.maxLon,
                nowEpochMs = nowMs
            ) ?: osmAreaCacheRepository.getValidCacheByKey(
                areaKey = queryBox.toRoundedAreaKey(),
                nowEpochMs = nowMs
            )
        } else {
            null
        }

        val cachedDataset = existingCache?.let { cache ->
            runCatching {
                overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload)
            }.getOrNull()?.takeIf { it.features.isNotEmpty() }
        }

        val (dataset, fromCache) = if (cachedDataset != null) {
            cachedDataset to true
        } else {
            when (val fetchOutcome = fetchAndCacheArea(points, nowMs)) {
                is FetchOutcome.Success -> fetchOutcome.dataset to false
                is FetchOutcome.Failure -> return@withContext fetchOutcome.syncOutcome
            }
        }

        val matchResult = withContext(defaultDispatcher) {
            osmPisteMatcher.matchSession(
                session = session,
                points = points,
                segments = segments,
                dataset = dataset
            )
        }

        skiSessionRepository.saveOsmMatchResult(
            sessionId = session.id,
            resortName = matchResult.updatedSession.resortName,
            easyDistanceMeters = matchResult.updatedSession.easyDistanceMeters,
            intermediateDistanceMeters = matchResult.updatedSession.intermediateDistanceMeters,
            advancedDistanceMeters = matchResult.updatedSession.advancedDistanceMeters,
            freerideDistanceMeters = matchResult.updatedSession.freerideDistanceMeters,
            segmentUpdates = matchResult.segmentUpdates
        )

        if (matchResult.matchedSkiRunCount == 0 && matchResult.matchedLiftCount == 0) {
            OsmSyncOutcome.NoFeaturesMatched
        } else {
            OsmSyncOutcome.Matched(
                matchedSkiRuns = matchResult.matchedSkiRunCount,
                matchedLifts = matchResult.matchedLiftCount,
                resortName = matchResult.updatedSession.resortName,
                fromLocalCache = fromCache
            )
        }
    }

    private sealed interface FetchOutcome {
        data class Success(val dataset: OsmAreaDataset) : FetchOutcome
        data class Failure(val syncOutcome: OsmSyncOutcome) : FetchOutcome
    }

    private suspend fun fetchAndCacheArea(
        points: List<TrackPoint>,
        nowMs: Long
    ): FetchOutcome {
        val fetchBox = osmPisteMatcher.computeBufferedBoundingBox(
            points = points,
            bufferMeters = CACHE_FETCH_BUFFER_METERS
        ) ?: return FetchOutcome.Failure(OsmSyncOutcome.EmptySession)

        val result = overpassApiClient.fetchAreaDataset(fetchBox)
        val fetchedDataset = result.getOrElse { error ->
            return FetchOutcome.Failure(mapThrowableToOutcome(error))
        }

        // Only persist non-empty resort feature sets so transient empty areas never poison 30-day cache
        if (fetchedDataset.features.isNotEmpty()) {
            val geoJson = overpassApiClient.encodeDatasetToGeoJson(fetchedDataset)
            osmAreaCacheRepository.saveCache(
                OsmAreaCache(
                    areaKey = fetchBox.toRoundedAreaKey(),
                    fetchedAtEpochMs = nowMs,
                    minLat = fetchBox.minLat,
                    maxLat = fetchBox.maxLat,
                    minLon = fetchBox.minLon,
                    maxLon = fetchBox.maxLon,
                    geoJsonPayload = geoJson
                )
            )
        }
        return FetchOutcome.Success(fetchedDataset)
    }

    private fun mapThrowableToOutcome(error: Throwable): OsmSyncOutcome {
        val apiError = error as? OverpassApiException
        val detail = apiError?.toDebugSummary()
            ?: error.message?.take(96)
        return when (apiError?.kind) {
            OverpassFailureKind.NO_INTERNET -> OsmSyncOutcome.NoInternet(detail)
            OverpassFailureKind.RATE_LIMITED -> OsmSyncOutcome.RateLimited(detail)
            OverpassFailureKind.SERVER_OVERLOADED -> OsmSyncOutcome.ServerOverloaded(detail)
            OverpassFailureKind.BAD_REQUEST -> OsmSyncOutcome.BadRequest(detail)
            OverpassFailureKind.PARSE_ERROR -> OsmSyncOutcome.ParseError(detail)
            OverpassFailureKind.SERVER_ERROR, null -> OsmSyncOutcome.ServerError(detail)
        }
    }

    companion object {
        private const val SESSION_BUFFER_METERS = 300.0
        private const val CACHE_FETCH_BUFFER_METERS = 600.0
    }
}
