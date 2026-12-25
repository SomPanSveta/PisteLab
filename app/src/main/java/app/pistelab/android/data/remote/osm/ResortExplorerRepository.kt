package app.pistelab.android.data.remote.osm

import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.resort.ResortCompletionSummary
import app.pistelab.android.domain.resort.ResortExplorerCalculator
import app.pistelab.android.domain.resort.ResortQuickCompletionBadge
import app.pistelab.android.domain.resort.ResortSessionInput
import app.pistelab.android.domain.season.GeoCentroid
import app.pistelab.android.domain.season.SeasonPassportCalculator
import app.pistelab.android.domain.season.SkiSeasonKey
import app.pistelab.android.domain.regional.RegionalResortCatalog
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

data class ResortExplorerLoadResult(
    val summary: ResortCompletionSummary,
    val dataset: OsmAreaDataset?,
    val resolvedCentroid: GeoCentroid?,
    val hasCachedOsmData: Boolean,
    val osmFetchError: Throwable? = null
)

/**
 * Coordinates local 30-day cached OSM resort datasets, explicit 1-tap Overpass refreshes
 * (~6 km radius around resort centroid), and pure-domain [ResortExplorerCalculator] evaluation.
 *
 * Uses existing [OsmAreaCacheRepository], [OverpassApiClient], and [SkiSessionRepository]
 * without any Room schema or DAO modifications.
 */
@Singleton
class ResortExplorerRepository @Inject constructor(
    private val osmAreaCacheRepository: OsmAreaCacheRepository,
    private val overpassApiClient: OverpassApiClient,
    private val skiSessionRepository: SkiSessionRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    private data class SessionDataVersion(
        val endTimeEpochMs: Long?,
        val runCount: Int,
        val skiDistanceBits: Long,
        val trimStartTimeMs: Long?,
        val trimEndTimeMs: Long?
    )

    private data class CachedSessionTrackData(
        val version: SessionDataVersion,
        val segments: List<app.pistelab.android.domain.model.SessionSegment>,
        val trackPoints: List<app.pistelab.android.domain.model.TrackPoint>
    )

    private data class ExplorerCacheKey(
        val normalizedResort: String,
        val latBucket: Long?,
        val lonBucket: Long?,
        val seasonStartYear: Int?
    )

    private data class CachedExplorerEntry(
        val sessionsSignature: String,
        val osmCachesSignature: String,
        val result: ResortExplorerLoadResult
    )

    private val sessionTrackCache = ConcurrentHashMap<String, CachedSessionTrackData>()
    private val explorerResultCache = ConcurrentHashMap<ExplorerCacheKey, CachedExplorerEntry>()

    private fun buildExplorerCacheKey(
        resortName: String,
        centroid: GeoCentroid?,
        selectedSeason: SkiSeasonKey?
    ): ExplorerCacheKey {
        val presetId = RegionalResortCatalog.matchPreset(
            resortName = resortName,
            latitude = centroid?.latitude,
            longitude = centroid?.longitude
        )?.id
        val normName = presetId ?: resortName.trim().lowercase(Locale.ROOT)
        val validCentroid = centroid?.takeIf { it.isValid() }
        return ExplorerCacheKey(
            normalizedResort = normName,
            latBucket = validCentroid?.let { (it.latitude * 1_000.0).roundToLong() },
            lonBucket = validCentroid?.let { (it.longitude * 1_000.0).roundToLong() },
            seasonStartYear = selectedSeason?.startYear
        )
    }

    private fun buildSessionsSignature(sessions: List<SkiSession>): String {
        if (sessions.isEmpty()) return ""
        return buildString(sessions.size * 48) {
            for (s in sessions) {
                append(s.id)
                append(':')
                append(s.endTimeEpochMs ?: -1L)
                append(':')
                append(s.runCount)
                append(':')
                append(s.trimStartTimeMs ?: -1L)
                append(':')
                append(s.trimEndTimeMs ?: -1L)
                append(';')
            }
        }
    }

    private suspend fun buildValidOsmSignature(
        centroid: GeoCentroid?,
        radiusMeters: Double = RESORT_FETCH_RADIUS_METERS
    ): String {
        val nowMs = System.currentTimeMillis()
        val validCaches = runCatching {
            osmAreaCacheRepository.observeValidCaches(nowMs).first()
        }.getOrDefault(emptyList())
        if (validCaches.isEmpty()) return ""
        val queryBox = centroid?.takeIf { it.isValid() }?.let {
            buildPointBoundingBox(it.latitude, it.longitude, radiusMeters)
        }
        return buildString {
            for (cache in validCaches) {
                if (queryBox != null && !boxesOverlap(cache, queryBox)) continue
                append(cache.areaKey)
                append('@')
                append(cache.fetchedAtEpochMs)
                append(';')
            }
        }
    }

    /**
     * Returns an instant cached [ResortExplorerLoadResult] (`second = true` when exact full spatial
     * result is already memoized in memory; `second = false` when a fast `< 5 ms` segment-matched
     * preview was built from cached OSM trails while full spatial `TrackPoint` matching runs in
     * the background).
     */
    suspend fun loadFastPreviewIfAvailable(
        resortName: String,
        centroid: GeoCentroid? = null,
        selectedSeason: SkiSeasonKey? = null
    ): Pair<ResortExplorerLoadResult, Boolean>? = withContext(ioDispatcher) {
        val allSessions = skiSessionRepository.observeAllSessions().first()
        val matchingSessions = filterSessionsForResort(allSessions, resortName)
        val resolvedCentroid = resolveCentroid(
            resortName = resortName,
            explicitCentroid = centroid,
            resortSessions = matchingSessions
        )
        val cacheKey = buildExplorerCacheKey(resortName, resolvedCentroid, selectedSeason)
        val sessionsSig = buildSessionsSignature(matchingSessions)
        val osmSig = buildValidOsmSignature(resolvedCentroid)

        explorerResultCache[cacheKey]
            ?.takeIf { it.sessionsSignature == sessionsSig && it.osmCachesSignature == osmSig }
            ?.let { return@withContext it.result to true }

        val mergedDataset = loadMergedLocalOsmDataset(
            resortName = resortName,
            centroid = resolvedCentroid
        ) ?: return@withContext null
        if (mergedDataset.features.isEmpty()) return@withContext null

        val zoneId = ZoneId.systemDefault()
        val scopedSessionIds = if (selectedSeason == null) {
            matchingSessions.mapTo(HashSet()) { it.id }
        } else {
            matchingSessions
                .filter { SkiSeasonKey.fromEpochMillis(it.startTimeEpochMs, zoneId) == selectedSeason }
                .mapTo(HashSet()) { it.id }
        }

        // If every scoped session's trackPoints are already cached (or there are 0 scoped sessions),
        // let full loadResortExplorer compute the exact result directly in milliseconds.
        val allTrackPointsWarm = matchingSessions.all { session ->
            session.id !in scopedSessionIds || isSessionTrackCacheValid(session)
        }
        if (allTrackPointsWarm) return@withContext null

        val fastSegmentInputs = coroutineScope {
            matchingSessions.map { session ->
                async {
                    if (session.id in scopedSessionIds) {
                        val cached = getValidCachedSessionData(session)
                        val segments = cached?.segments
                            ?: skiSessionRepository.getSegmentsForSession(session.id)
                        ResortSessionInput(
                            session = session,
                            segments = segments,
                            trackPoints = cached?.trackPoints.orEmpty()
                        )
                    } else {
                        ResortSessionInput(
                            session = session,
                            segments = emptyList(),
                            trackPoints = emptyList()
                        )
                    }
                }
            }.awaitAll()
        }

        val previewSummary = withContext(defaultDispatcher) {
            ResortExplorerCalculator.compute(
                resortName = resortName,
                dataset = mergedDataset,
                sessionInputs = fastSegmentInputs,
                selectedSeason = selectedSeason,
                zoneId = zoneId
            )
        }

        ResortExplorerLoadResult(
            summary = previewSummary,
            dataset = mergedDataset,
            resolvedCentroid = resolvedCentroid ?: deriveCentroidFromDataset(mergedDataset),
            hasCachedOsmData = true,
            osmFetchError = null
        ) to false
    }

    private fun versionFor(session: SkiSession): SessionDataVersion = SessionDataVersion(
        endTimeEpochMs = session.endTimeEpochMs,
        runCount = session.runCount,
        skiDistanceBits = session.skiDistanceMeters.toRawBits(),
        trimStartTimeMs = session.trimStartTimeMs,
        trimEndTimeMs = session.trimEndTimeMs
    )

    private fun getValidCachedSessionData(session: SkiSession): CachedSessionTrackData? {
        val expected = versionFor(session)
        return sessionTrackCache[session.id]?.takeIf { it.version == expected }
    }

    private fun isSessionTrackCacheValid(session: SkiSession): Boolean =
        getValidCachedSessionData(session) != null

    private suspend fun loadSessionInputCached(session: SkiSession): ResortSessionInput {
        getValidCachedSessionData(session)?.let { cached ->
            return ResortSessionInput(
                session = session,
                segments = cached.segments,
                trackPoints = cached.trackPoints
            )
        }
        val (segments, points) = coroutineScope {
            val segDef = async { skiSessionRepository.getSegmentsForSession(session.id) }
            val ptsDef = async { skiSessionRepository.getTrackPoints(session.id) }
            segDef.await() to ptsDef.await()
        }
        if (!session.isRecording) {
            if (sessionTrackCache.size >= MAX_CACHED_SESSION_TRACKS) {
                sessionTrackCache.clear()
            }
            sessionTrackCache[session.id] = CachedSessionTrackData(
                version = versionFor(session),
                segments = segments,
                trackPoints = points
            )
        }
        return ResortSessionInput(
            session = session,
            segments = segments,
            trackPoints = points
        )
    }

    /**
     * Loads merged local OSM features (or performs an explicit ~6 km Overpass fetch when
     * [forceRefreshOsm] is true) and computes full piste & lift completion for [resortName].
     */
    suspend fun loadResortExplorer(
        resortName: String,
        centroid: GeoCentroid? = null,
        selectedSeason: SkiSeasonKey? = null,
        forceRefreshOsm: Boolean = false
    ): ResortExplorerLoadResult = withContext(ioDispatcher) {
        val allSessions = skiSessionRepository.observeAllSessions().first()
        val matchingSessions = filterSessionsForResort(allSessions, resortName)
        val resolvedCentroid = resolveCentroid(
            resortName = resortName,
            explicitCentroid = centroid,
            resortSessions = matchingSessions
        )

        val cacheKey = buildExplorerCacheKey(resortName, resolvedCentroid, selectedSeason)
        val sessionsSig = buildSessionsSignature(matchingSessions)
        if (!forceRefreshOsm) {
            val osmSigBefore = buildValidOsmSignature(resolvedCentroid)
            explorerResultCache[cacheKey]
                ?.takeIf { it.sessionsSignature == sessionsSig && it.osmCachesSignature == osmSigBefore }
                ?.let { return@withContext it.result }
        }

        var fetchError: Throwable? = null
        if (forceRefreshOsm && resolvedCentroid != null) {
            fetchAndCacheResortOsm(resolvedCentroid).onFailure { err ->
                fetchError = err
            }
        }

        val mergedDataset = loadMergedLocalOsmDataset(
            resortName = resortName,
            centroid = resolvedCentroid
        )

        val zoneId = ZoneId.systemDefault()
        val scopedSessionIds = if (selectedSeason == null) {
            matchingSessions.mapTo(HashSet()) { it.id }
        } else {
            matchingSessions
                .filter { SkiSeasonKey.fromEpochMillis(it.startTimeEpochMs, zoneId) == selectedSeason }
                .mapTo(HashSet()) { it.id }
        }

        // Load segments & track points concurrently for sessions inside the active scope; keep empty
        // lists for out-of-scope sessions so `availableSeasons` remains complete and fast.
        val sessionInputs = coroutineScope {
            matchingSessions.map { session ->
                async {
                    if (session.id in scopedSessionIds) {
                        loadSessionInputCached(session)
                    } else {
                        ResortSessionInput(
                            session = session,
                            segments = emptyList(),
                            trackPoints = emptyList()
                        )
                    }
                }
            }.awaitAll()
        }

        val summary = withContext(defaultDispatcher) {
            ResortExplorerCalculator.compute(
                resortName = resortName,
                dataset = mergedDataset,
                sessionInputs = sessionInputs,
                selectedSeason = selectedSeason,
                zoneId = zoneId
            )
        }

        val finalResult = ResortExplorerLoadResult(
            summary = summary,
            dataset = mergedDataset,
            resolvedCentroid = resolvedCentroid ?: deriveCentroidFromDataset(mergedDataset),
            hasCachedOsmData = mergedDataset != null && mergedDataset.features.isNotEmpty(),
            osmFetchError = fetchError
        )
        if (fetchError == null) {
            if (explorerResultCache.size >= MAX_CACHED_EXPLORER_RESULTS) {
                explorerResultCache.clear()
            }
            explorerResultCache[cacheKey] = CachedExplorerEntry(
                sessionsSignature = sessionsSig,
                osmCachesSignature = buildValidOsmSignature(resolvedCentroid),
                result = finalResult
            )
        }
        finalResult
    }

    /**
     * Explicit 1-tap Overpass fetch (~6 km radius around [centroid]) persisted to Room cache.
     */
    suspend fun fetchAndCacheResortOsm(
        centroid: GeoCentroid,
        radiusMeters: Double = RESORT_FETCH_RADIUS_METERS
    ): Result<OsmAreaDataset> = withContext(ioDispatcher) {
        if (!centroid.isValid()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid resort centroid"))
        }
        val fetchBox = buildPointBoundingBox(
            latitude = centroid.latitude,
            longitude = centroid.longitude,
            radiusMeters = radiusMeters
        )
        val result = overpassApiClient.fetchAreaDataset(fetchBox)
        val dataset = result.getOrElse { return@withContext Result.failure(it) }

        if (dataset.features.isNotEmpty()) {
            val nowMs = System.currentTimeMillis()
            runCatching { osmAreaCacheRepository.purgeExpiredCaches(nowMs) }
            val geoJson = overpassApiClient.encodeDatasetToGeoJson(dataset)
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
        Result.success(dataset)
    }

    /**
     * Fast cached-only completion lookup so `SeasonPassportScreen` can display `"19/32 · 59%"`
     * badges without ever hitting the network. Returns `null` when no overlapping local OSM cache
     * covers the resort.
     */
    suspend fun computeQuickCompletionForResort(
        resortName: String,
        centroid: GeoCentroid?,
        selectedSeason: SkiSeasonKey? = null
    ): ResortQuickCompletionBadge? = withContext(ioDispatcher) {
        val allSessions = skiSessionRepository.observeAllSessions().first()
        val matchingSessions = filterSessionsForResort(allSessions, resortName)
        val resolvedCentroid = resolveCentroid(
            resortName = resortName,
            explicitCentroid = centroid,
            resortSessions = matchingSessions
        )
        val cacheKey = buildExplorerCacheKey(resortName, resolvedCentroid, selectedSeason)
        val sessionsSig = buildSessionsSignature(matchingSessions)
        val osmSig = buildValidOsmSignature(resolvedCentroid)

        val cachedResult = explorerResultCache[cacheKey]
            ?.takeIf { it.sessionsSignature == sessionsSig && it.osmCachesSignature == osmSig }
            ?.result

        val summary = if (cachedResult != null) {
            cachedResult.summary
        } else {
            val mergedDataset = loadMergedLocalOsmDataset(
                resortName = resortName,
                centroid = resolvedCentroid
            ) ?: return@withContext null
            if (mergedDataset.features.isEmpty()) return@withContext null

            val zoneId = ZoneId.systemDefault()
            val scopedSessionIds = if (selectedSeason == null) {
                matchingSessions.mapTo(HashSet()) { it.id }
            } else {
                matchingSessions.filter {
                    SkiSeasonKey.fromEpochMillis(it.startTimeEpochMs, zoneId) == selectedSeason
                }.mapTo(HashSet()) { it.id }
            }

            val inputs = coroutineScope {
                matchingSessions.map { session ->
                    async {
                        if (session.id in scopedSessionIds) {
                            loadSessionInputCached(session)
                        } else {
                            ResortSessionInput(
                                session = session,
                                segments = emptyList(),
                                trackPoints = emptyList()
                            )
                        }
                    }
                }.awaitAll()
            }

            val computed = withContext(defaultDispatcher) {
                ResortExplorerCalculator.compute(
                    resortName = resortName,
                    dataset = mergedDataset,
                    sessionInputs = inputs,
                    selectedSeason = selectedSeason,
                    zoneId = zoneId
                )
            }

            if (explorerResultCache.size >= MAX_CACHED_EXPLORER_RESULTS) {
                explorerResultCache.clear()
            }
            explorerResultCache[cacheKey] = CachedExplorerEntry(
                sessionsSignature = sessionsSig,
                osmCachesSignature = osmSig,
                result = ResortExplorerLoadResult(
                    summary = computed,
                    dataset = mergedDataset,
                    resolvedCentroid = resolvedCentroid ?: deriveCentroidFromDataset(mergedDataset),
                    hasCachedOsmData = true,
                    osmFetchError = null
                )
            )
            computed
        }

        if (summary.totalPistesCount <= 0) return@withContext null

        ResortQuickCompletionBadge(
            resortName = summary.resortName,
            completedPistesCount = summary.completedPistesCount,
            totalPistesCount = summary.totalPistesCount,
            pisteCompletionPct = summary.pisteCompletionPct,
            completedLiftsCount = summary.completedLiftsCount,
            totalLiftsCount = summary.totalLiftsCount
        )
    }

    /**
     * Merges all overlapping valid local OSM caches around [centroid] (or matching [resortName])
     * into a single deduplicated [OsmAreaDataset].
     */
    suspend fun loadMergedLocalOsmDataset(
        resortName: String?,
        centroid: GeoCentroid?,
        radiusMeters: Double = RESORT_FETCH_RADIUS_METERS
    ): OsmAreaDataset? = withContext(ioDispatcher) {
        val nowMs = System.currentTimeMillis()
        val validCaches = runCatching {
            osmAreaCacheRepository.observeValidCaches(nowMs).first()
        }.getOrDefault(emptyList())
        if (validCaches.isEmpty()) return@withContext null

        val queryBox = centroid?.takeIf { it.isValid() }?.let {
            buildPointBoundingBox(
                latitude = it.latitude,
                longitude = it.longitude,
                radiusMeters = radiusMeters
            )
        }
        val cleanTargetResort = resortName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

        val mergedFeatures = ArrayList<OsmFeature>()
        val seenIds = HashSet<String>()
        var resolvedResortName: String? = resortName?.trim()?.takeIf { it.isNotEmpty() }

        for (cache in validCaches) {
            val overlapsGeo = queryBox != null && boxesOverlap(cache, queryBox)
            if (queryBox != null && !overlapsGeo) continue

            val decoded = runCatching {
                overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload)
            }.getOrNull() ?: continue

            if (queryBox == null) {
                val cacheResort = decoded.resortName?.trim()?.lowercase(Locale.ROOT)
                if (cleanTargetResort == null || cacheResort == null ||
                    (!cacheResort.contains(cleanTargetResort) && !cleanTargetResort.contains(cacheResort))
                ) {
                    continue
                }
            }

            if (resolvedResortName == null && !decoded.resortName.isNullOrBlank()) {
                resolvedResortName = decoded.resortName
            }
            for (feature in decoded.features) {
                if (seenIds.add(feature.osmFeatureId)) {
                    mergedFeatures.add(feature)
                }
            }
        }

        if (mergedFeatures.isEmpty()) return@withContext null
        OsmAreaDataset(
            resortName = resolvedResortName,
            features = mergedFeatures
        )
    }

    private fun filterSessionsForResort(
        allSessions: List<SkiSession>,
        resortName: String
    ): List<SkiSession> {
        val target = resortName.trim().lowercase(Locale.ROOT)
        if (target.isEmpty()) return emptyList()
        val targetPresetId = RegionalResortCatalog.matchPreset(resortName = resortName)?.id
        return allSessions.filter { session ->
            if (session.isRecording) return@filter false
            val sessionResort = session.resortName?.trim() ?: return@filter false
            if (sessionResort.lowercase(Locale.ROOT) == target) return@filter true
            targetPresetId != null &&
                RegionalResortCatalog.matchPreset(resortName = sessionResort)?.id == targetPresetId
        }.sortedByDescending { it.startTimeEpochMs }
    }

    private suspend fun resolveCentroid(
        resortName: String,
        explicitCentroid: GeoCentroid?,
        resortSessions: List<SkiSession>
    ): GeoCentroid? {
        if (explicitCentroid != null && explicitCentroid.isValid()) {
            return explicitCentroid
        }
        val latest = resortSessions.firstOrNull()
        if (latest != null) {
            skiSessionRepository.getSessionCentroid(latest.id)?.let { (lat, lon) ->
                val centroid = GeoCentroid(lat, lon)
                if (centroid.isValid()) return centroid
            }
        }
        return RegionalResortCatalog.matchPreset(resortName = resortName)?.let { preset ->
            GeoCentroid(preset.latitude, preset.longitude)
        }
    }

    private fun deriveCentroidFromDataset(dataset: OsmAreaDataset?): GeoCentroid? {
        val coords = dataset?.features
            ?.flatMap { it.polyline }
            ?.map { it.latitude to it.longitude }
            .orEmpty()
        if (coords.isEmpty()) return null
        return SeasonPassportCalculator.computeCentroid(coords)
    }

    private fun boxesOverlap(cache: OsmAreaCache, box: GeoBoundingBox): Boolean =
        cache.maxLat >= box.minLat &&
            cache.minLat <= box.maxLat &&
            cache.maxLon >= box.minLon &&
            cache.minLon <= box.maxLon

    private fun buildPointBoundingBox(
        latitude: Double,
        longitude: Double,
        radiusMeters: Double
    ): GeoBoundingBox = GeoBoundingBox.aroundPoint(latitude, longitude, radiusMeters)

    companion object {
        const val RESORT_FETCH_RADIUS_METERS = 6_000.0
        private const val METERS_PER_DEGREE_LAT = 111_194.9266
        private const val MAX_CACHED_SESSION_TRACKS = 24
        private const val MAX_CACHED_EXPLORER_RESULTS = 24
    }
}
