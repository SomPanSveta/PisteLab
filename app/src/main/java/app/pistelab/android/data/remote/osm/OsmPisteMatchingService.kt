package app.pistelab.android.data.remote.osm

import android.content.Context
import android.location.Geocoder
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import app.pistelab.android.R
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmPisteMatcher
import kotlin.math.cos
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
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

/** Pure, unit-testable policy for the fully automatic background matching. */
object OsmAutoMatchPolicy {
    /** Backoff before the 2nd and 3rd automatic attempt right after a ski day is saved. */
    val RETRY_DELAYS_MS: List<Long> = listOf(15_000L, 60_000L)

    /** Failures worth retrying later (network / server side); never retry empty or parse problems. */
    fun isTransientFailure(outcome: OsmSyncOutcome): Boolean = when (outcome) {
        is OsmSyncOutcome.NoInternet,
        is OsmSyncOutcome.RateLimited,
        is OsmSyncOutcome.ServerOverloaded,
        is OsmSyncOutcome.ServerError -> true
        else -> false
    }

    /** Network-level failures after which an offline sweep should stop immediately. */
    fun shouldAbortSweep(outcome: OsmSyncOutcome): Boolean =
        outcome is OsmSyncOutcome.NoInternet || outcome is OsmSyncOutcome.RateLimited

    /** A session needs matching when it has valid ski runs but none was ever classified. */
    fun needsMatching(skiRunDifficultyTags: List<String?>): Boolean =
        skiRunDifficultyTags.isNotEmpty() && skiRunDifficultyTags.all { it.isNullOrBlank() }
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

    private val autoScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val autoInFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val sweepMutex = Mutex()
    private val autoSyncStarted = AtomicBoolean(false)

    /**
     * Fire-and-forget automatic matching right after a day is saved / imported. Retries transient
     * failures (offline, overloaded server) with backoff; later gaps are healed by [startAutoSync].
     */
    fun matchSessionAutomatically(sessionId: String) {
        autoScope.launch {
            val attempts = listOf(0L) + OsmAutoMatchPolicy.RETRY_DELAYS_MS
            for (waitMs in attempts) {
                if (waitMs > 0L) delay(waitMs)
                val outcome = autoAttempt(sessionId) ?: return@launch
                if (!OsmAutoMatchPolicy.isTransientFailure(outcome)) return@launch
            }
        }
    }

    /** One guarded attempt; returns null when the same session is already being matched. */
    private suspend fun autoAttempt(sessionId: String): OsmSyncOutcome? {
        if (!autoInFlight.add(sessionId)) return null
        _matchingSessionIds.update { it + sessionId }
        return try {
            runCatching { matchSessionInternal(sessionId, forceNetworkRefresh = false) }
                .getOrElse { OsmSyncOutcome.ServerError(it.message) }
        } finally {
            _matchingSessionIds.update { it - sessionId }
            autoInFlight.remove(sessionId)
        }
    }

    /** Matches the most recent saved days that never got piste data (e.g. recorded offline). */
    suspend fun retryUnmatchedSessions(limit: Int = 5) {
        if (!sweepMutex.tryLock()) return
        try {
            val candidates = skiSessionRepository.observeAllSessions().first()
                .filter { !it.isRecording && it.runCount > 0 && it.id !in autoInFlight }
                .sortedByDescending { it.startTimeEpochMs }
            var processed = 0
            for (session in candidates) {
                if (processed >= limit) break
                val tags = skiSessionRepository.getSegmentsForSession(session.id)
                    .filter { it.type == SegmentType.SKIING && it.runNumber != null }
                    .map { it.pisteDifficulty }
                if (!OsmAutoMatchPolicy.needsMatching(tags)) continue
                processed++
                val outcome = autoAttempt(session.id) ?: continue
                if (OsmAutoMatchPolicy.shouldAbortSweep(outcome)) break
                delay(1_500L)
            }
        } finally {
            sweepMutex.unlock()
        }
    }

    /** Call once from `Application.onCreate`: sweep on launch and whenever internet comes back. */
    fun startAutoSync() {
        if (!autoSyncStarted.compareAndSet(false, true)) return
        autoScope.launch {
            delay(4_000L)
            retryUnmatchedSessions()
        }
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    autoScope.launch {
                        delay(2_500L)
                        retryUnmatchedSessions()
                    }
                }
            })
        }
    }

    suspend fun matchSession(
        sessionId: String,
        forceNetworkRefresh: Boolean = false
    ): OsmSyncOutcome = withContext(ioDispatcher) {
        // Wait if an automatic or concurrent match for the same session is already running
        while (!autoInFlight.add(sessionId)) {
            _matchingSessionIds.first { sessionId !in it }
        }
        _matchingSessionIds.update { it + sessionId }
        try {
            matchSessionInternal(sessionId = sessionId, forceNetworkRefresh = forceNetworkRefresh)
        } finally {
            _matchingSessionIds.update { it - sessionId }
            autoInFlight.remove(sessionId)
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

        val existingCache = osmAreaCacheRepository.findValidContainingCache(
            minLat = queryBox.minLat,
            maxLat = queryBox.maxLat,
            minLon = queryBox.minLon,
            maxLon = queryBox.maxLon,
            nowEpochMs = nowMs
        ) ?: osmAreaCacheRepository.getValidCacheByKey(
            areaKey = queryBox.toRoundedAreaKey(),
            nowEpochMs = nowMs
        )

        val cachedDataset = existingCache?.let { cache ->
            runCatching {
                overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload)
            }.getOrNull()?.takeIf { it.features.isNotEmpty() }
        }
        val cacheHasEnrichedPisteNames = existingCache?.let { cache ->
            overpassApiClient.isGeoJsonPisteNamesEnriched(cache.geoJsonPayload)
        } ?: false

        val (dataset, fromCache) = if (!forceNetworkRefresh && cachedDataset != null && cacheHasEnrichedPisteNames) {
            cachedDataset to true
        } else {
            when (val fetchOutcome = fetchAndCacheArea(points, nowMs)) {
                is FetchOutcome.Success -> fetchOutcome.dataset to false
                is FetchOutcome.Failure -> {
                    // Graceful offline fallback: reuse valid local cache if network refresh failed
                    if (cachedDataset != null) {
                        cachedDataset to true
                    } else {
                        return fetchOutcome.syncOutcome
                    }
                }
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

        // Re-read latest session row after potentially slow Overpass I/O so we NEVER clobber
        // concurrent edits (custom title, snow tag, gear, weather, Strava ID, or trim bounds).
        val latestSession = skiSessionRepository.getSessionById(session.id) ?: session

        if (matchResult.hasReclassifiedSegments) {
            val mergedUpdatedSession = latestSession.copy(
                resortName = resolvedResortName ?: latestSession.resortName,
                skiDistanceMeters = matchResult.updatedSession.skiDistanceMeters,
                liftDistanceMeters = matchResult.updatedSession.liftDistanceMeters,
                totalDescentMeters = matchResult.updatedSession.totalDescentMeters,
                totalAscentMeters = matchResult.updatedSession.totalAscentMeters,
                skiDurationMs = matchResult.updatedSession.skiDurationMs,
                liftDurationMs = matchResult.updatedSession.liftDurationMs,
                queueDurationMs = matchResult.updatedSession.queueDurationMs,
                idleDurationMs = matchResult.updatedSession.idleDurationMs,
                maxSpeedMps = matchResult.updatedSession.maxSpeedMps,
                avgSkiSpeedMps = matchResult.updatedSession.avgSkiSpeedMps,
                maxAltitudeMeters = matchResult.updatedSession.maxAltitudeMeters,
                minAltitudeMeters = matchResult.updatedSession.minAltitudeMeters,
                maxSlopeDeg = matchResult.updatedSession.maxSlopeDeg,
                avgSlopeDeg = matchResult.updatedSession.avgSlopeDeg,
                maxLateralG = matchResult.updatedSession.maxLateralG,
                totalTurns = matchResult.updatedSession.totalTurns,
                runCount = matchResult.updatedSession.runCount,
                easyDistanceMeters = matchResult.updatedSession.easyDistanceMeters,
                intermediateDistanceMeters = matchResult.updatedSession.intermediateDistanceMeters,
                advancedDistanceMeters = matchResult.updatedSession.advancedDistanceMeters,
                freerideDistanceMeters = matchResult.updatedSession.freerideDistanceMeters
            )
            skiSessionRepository.saveTrimmedSession(
                session = mergedUpdatedSession,
                segments = matchResult.updatedSegments
            )
        } else {
            skiSessionRepository.saveOsmMatchResult(
                sessionId = session.id,
                resortName = resolvedResortName,
                easyDistanceMeters = matchResult.updatedSession.easyDistanceMeters,
                intermediateDistanceMeters = matchResult.updatedSession.intermediateDistanceMeters,
                advancedDistanceMeters = matchResult.updatedSession.advancedDistanceMeters,
                freerideDistanceMeters = matchResult.updatedSession.freerideDistanceMeters,
                segmentUpdates = matchResult.segmentUpdates
            )
        }

        // Automatically replace generic default title ("Ski Day") with discovered resort name,
        // checking the latest DB title so a user-customized title is never overwritten.
        if (!resolvedResortName.isNullOrBlank() && isGenericDefaultSessionTitle(latestSession.title)) {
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

    /**
     * Offline-first loader of nearby OSM pistes and aerialways for real-time live HUD matching.
     *
     * 1. Queries the local 30-day Room cache first (including downloaded offline resort packs)
     *    and delivers any matching dataset immediately via [onDatasetReady].
     * 2. If no enriched local cache covers `(latitude, longitude)`, opportunistically fetches a
     *    ~4 km radius resort area from Overpass API in the background with a strict timeout,
     *    caches it into Room, and delivers it via [onDatasetReady]. Never throws or blocks GPS.
     */
    suspend fun loadNearbyFeaturesForLiveTracking(
        latitude: Double,
        longitude: Double,
        radiusMeters: Double = LIVE_FETCH_RADIUS_METERS,
        onDatasetReady: (OsmAreaDataset) -> Unit
    ): Boolean = withContext(ioDispatcher) {
        if (!latitude.isFinite() || !longitude.isFinite()) return@withContext false

        val nowMs = System.currentTimeMillis()
        val lookupBox = buildPointBoundingBox(
            latitude = latitude,
            longitude = longitude,
            radiusMeters = LIVE_CACHE_LOOKUP_BUFFER_METERS
        )

        val localCache = runCatching {
            osmAreaCacheRepository.findValidContainingCache(
                minLat = lookupBox.minLat,
                maxLat = lookupBox.maxLat,
                minLon = lookupBox.minLon,
                maxLon = lookupBox.maxLon,
                nowEpochMs = nowMs
            ) ?: osmAreaCacheRepository.observeValidCaches(nowMs).first().firstOrNull { cache ->
                latitude in cache.minLat..cache.maxLat && longitude in cache.minLon..cache.maxLon
            }
        }.getOrNull()

        val cachedDataset = localCache?.let { cache ->
            runCatching {
                overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload)
            }.getOrNull()?.takeIf { it.features.isNotEmpty() }
        }
        val cacheEnriched = localCache?.let { cache ->
            overpassApiClient.isGeoJsonPisteNamesEnriched(cache.geoJsonPayload)
        } ?: false

        var deliveredAny = false
        if (cachedDataset != null) {
            onDatasetReady(cachedDataset)
            deliveredAny = true
            if (cacheEnriched) {
                return@withContext true
            }
        }

        // Opportunistic background Overpass fetch with strict timeout; silent fallback when offline
        val fetchBox = buildPointBoundingBox(
            latitude = latitude,
            longitude = longitude,
            radiusMeters = radiusMeters
        )
        val fetchedDataset = withTimeoutOrNull(LIVE_OVERPASS_TIMEOUT_MS) {
            runCatching {
                overpassApiClient.fetchAreaDataset(fetchBox).getOrNull()
            }.getOrNull()
        }

        if (fetchedDataset != null && fetchedDataset.features.isNotEmpty()) {
            runCatching {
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
            onDatasetReady(fetchedDataset)
            return@withContext true
        }

        deliveredAny
    }

    private fun buildPointBoundingBox(
        latitude: Double,
        longitude: Double,
        radiusMeters: Double
    ): GeoBoundingBox {
        val deltaLat = radiusMeters / METERS_PER_DEGREE_LAT
        val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(0.1)
        val deltaLon = radiusMeters / (METERS_PER_DEGREE_LAT * cosLat)
        return GeoBoundingBox(
            minLat = (latitude - deltaLat).coerceIn(-90.0, 90.0),
            maxLat = (latitude + deltaLat).coerceIn(-90.0, 90.0),
            minLon = (longitude - deltaLon).coerceIn(-180.0, 180.0),
            maxLon = (longitude + deltaLon).coerceIn(-180.0, 180.0)
        )
    }

    companion object {
        private const val SESSION_BUFFER_METERS = 300.0
        private const val CACHE_FETCH_BUFFER_METERS = 600.0
        private const val LIVE_CACHE_LOOKUP_BUFFER_METERS = 400.0
        private const val LIVE_FETCH_RADIUS_METERS = 4_000.0
        private const val LIVE_OVERPASS_TIMEOUT_MS = 15_000L
        private const val METERS_PER_DEGREE_LAT = 111_194.9266
    }
}
