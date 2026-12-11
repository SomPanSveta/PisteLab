package app.pistelab.android.data.remote.osm

import android.content.Context
import android.location.Geocoder
import android.os.Build
import app.pistelab.android.R
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmPisteMatcher
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
 * matching ([OsmPisteMatcher]), automatic resort/locality naming fallback, live background
 * progress tracking (`matchingSessionIds`), and Room persistence.
 */
@Singleton
class OsmPisteMatchingService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val overpassApiClient: OverpassApiClient,
    private val osmAreaCacheRepository: OsmAreaCacheRepository,
    private val skiSessionRepository: SkiSessionRepository,
    private val osmPisteMatcher: OsmPisteMatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val _matchingSessionIds = MutableStateFlow<Set<String>>(emptySet())
    val matchingSessionIds: StateFlow<Set<String>> = _matchingSessionIds.asStateFlow()

    suspend fun matchSession(
        sessionId: String,
        forceNetworkRefresh: Boolean = false
    ): OsmSyncOutcome = withContext(ioDispatcher) {
        _matchingSessionIds.update { it + sessionId }
        try {
            matchSessionInternal(sessionId = sessionId, forceNetworkRefresh = forceNetworkRefresh)
        } finally {
            _matchingSessionIds.update { it - sessionId }
        }
    }

    private suspend fun matchSessionInternal(
        sessionId: String,
        forceNetworkRefresh: Boolean
    ): OsmSyncOutcome {
        val session = skiSessionRepository.getSessionById(sessionId)
            ?: return OsmSyncOutcome.EmptySession
        val points = skiSessionRepository.getTrackPoints(sessionId)
        val segments = skiSessionRepository.getSegmentsForSession(sessionId)

        if (points.isEmpty() || segments.isEmpty()) {
            return OsmSyncOutcome.EmptySession
        }

        val queryBox = osmPisteMatcher.computeBufferedBoundingBox(
            points = points,
            bufferMeters = SESSION_BUFFER_METERS
        ) ?: return OsmSyncOutcome.EmptySession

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
                is FetchOutcome.Failure -> return fetchOutcome.syncOutcome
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

        // Resolve resort / mountain locality name if Overpass dataset didn't carry a resort tag
        val midPoint = points[points.size / 2]
        val resolvedResortName = matchResult.updatedSession.resortName?.takeIf { it.isNotBlank() }
            ?: resolveLocalityNameSafely(midPoint.latitude, midPoint.longitude)

        skiSessionRepository.saveOsmMatchResult(
            sessionId = session.id,
            resortName = resolvedResortName,
            easyDistanceMeters = matchResult.updatedSession.easyDistanceMeters,
            intermediateDistanceMeters = matchResult.updatedSession.intermediateDistanceMeters,
            advancedDistanceMeters = matchResult.updatedSession.advancedDistanceMeters,
            freerideDistanceMeters = matchResult.updatedSession.freerideDistanceMeters,
            segmentUpdates = matchResult.segmentUpdates
        )

        // Automatically replace generic default title ("Ski Day") with discovered resort name,
        // without ever overwriting a user-customized title or explicit GPX track title.
        if (!resolvedResortName.isNullOrBlank() && isGenericDefaultSessionTitle(session.title)) {
            runCatching {
                skiSessionRepository.renameSession(session.id, resolvedResortName)
            }
        }

        return if (matchResult.matchedSkiRunCount == 0 && matchResult.matchedLiftCount == 0) {
            OsmSyncOutcome.NoFeaturesMatched
        } else {
            OsmSyncOutcome.Matched(
                matchedSkiRuns = matchResult.matchedSkiRunCount,
                matchedLifts = matchResult.matchedLiftCount,
                resortName = resolvedResortName,
                fromLocalCache = fromCache
            )
        }
    }

    private fun isGenericDefaultSessionTitle(title: String): Boolean {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return true
        val localizedDefault = runCatching {
            context.getString(R.string.tracking_default_session_title).trim()
        }.getOrNull()
        return cleaned.equals("Ski Day", ignoreCase = true) ||
            (localizedDefault != null && cleaned.equals(localizedDefault, ignoreCase = true))
    }

    private suspend fun resolveLocalityNameSafely(
        latitude: Double,
        longitude: Double
    ): String? {
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(3_000L) {
            runCatching {
                val geocoder = Geocoder(context, Locale.getDefault())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                            val addr = addresses.firstOrNull()
                            val label = addr?.subLocality?.takeIf { it.isNotBlank() }
                                ?: addr?.locality?.takeIf { it.isNotBlank() }
                                ?: addr?.subAdminArea?.takeIf { it.isNotBlank() }
                            if (cont.isActive) cont.resume(label)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val addr = geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                    addr?.subLocality?.takeIf { it.isNotBlank() }
                        ?: addr?.locality?.takeIf { it.isNotBlank() }
                        ?: addr?.subAdminArea?.takeIf { it.isNotBlank() }
                }
            }.getOrNull()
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
