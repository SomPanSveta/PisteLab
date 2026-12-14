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
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlinx.coroutines.CoroutineDispatcher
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

        // Load segments & track points only for sessions inside the active scope; keep empty
        // lists for out-of-scope sessions so `availableSeasons` remains complete and fast.
        val sessionInputs = matchingSessions.map { session ->
            if (session.id in scopedSessionIds) {
                val segments = skiSessionRepository.getSegmentsForSession(session.id)
                val points = skiSessionRepository.getTrackPoints(session.id)
                ResortSessionInput(
                    session = session,
                    segments = segments,
                    trackPoints = points
                )
            } else {
                ResortSessionInput(
                    session = session,
                    segments = emptyList(),
                    trackPoints = emptyList()
                )
            }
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

        ResortExplorerLoadResult(
            summary = summary,
            dataset = mergedDataset,
            resolvedCentroid = resolvedCentroid ?: deriveCentroidFromDataset(mergedDataset),
            hasCachedOsmData = mergedDataset != null && mergedDataset.features.isNotEmpty(),
            osmFetchError = fetchError
        )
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
        val mergedDataset = loadMergedLocalOsmDataset(
            resortName = resortName,
            centroid = centroid
        ) ?: return@withContext null
        if (mergedDataset.features.isEmpty()) return@withContext null

        val allSessions = skiSessionRepository.observeAllSessions().first()
        val matchingSessions = filterSessionsForResort(allSessions, resortName)
        val zoneId = ZoneId.systemDefault()
        val scopedSessions = if (selectedSeason == null) {
            matchingSessions
        } else {
            matchingSessions.filter {
                SkiSeasonKey.fromEpochMillis(it.startTimeEpochMs, zoneId) == selectedSeason
            }
        }

        val inputs = scopedSessions.map { session ->
            ResortSessionInput(
                session = session,
                segments = skiSessionRepository.getSegmentsForSession(session.id),
                trackPoints = skiSessionRepository.getTrackPoints(session.id)
            )
        }

        val summary = withContext(defaultDispatcher) {
            ResortExplorerCalculator.compute(
                resortName = resortName,
                dataset = mergedDataset,
                sessionInputs = inputs,
                selectedSeason = selectedSeason,
                zoneId = zoneId
            )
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
            val points = skiSessionRepository.getTrackPoints(latest.id)
            if (points.isNotEmpty()) {
                SeasonPassportCalculator.computeCentroid(points.map { it.latitude to it.longitude })
                    ?.let { return it }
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
        const val RESORT_FETCH_RADIUS_METERS = 6_000.0
        private const val METERS_PER_DEGREE_LAT = 111_194.9266
    }
}
