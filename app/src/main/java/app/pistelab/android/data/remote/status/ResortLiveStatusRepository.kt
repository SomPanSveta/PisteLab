package app.pistelab.android.data.remote.status

import android.content.Context
import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.data.remote.croatia.CroatiaResortStatusRepository
import app.pistelab.android.data.remote.france.FranceResortStatusRepository
import app.pistelab.android.data.remote.japan.JapanResortStatusRepository
import app.pistelab.android.data.remote.norway.NorwayResortStatusRepository
import app.pistelab.android.data.remote.slovenia.SloveniaResortStatusRepository
import app.pistelab.android.data.remote.spain.SpainResortStatusRepository
import app.pistelab.android.data.remote.sweden.SwedenResortStatusRepository
import app.pistelab.android.data.remote.weather.OpenMeteoApi
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.CzechHtmlResortStatusParser
import app.pistelab.android.domain.status.GermanHtmlResortStatusParser
import app.pistelab.android.domain.status.IntermapsResortStatusParser
import app.pistelab.android.domain.status.ItalianNativeResortStatusParser
import app.pistelab.android.domain.status.PolishNativeResortStatusParser
import app.pistelab.android.domain.status.LiftieAndResortStatusParser
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.LiveStatusFeatureMatcher
import app.pistelab.android.domain.status.MatchedOsmStatusFeature
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SkiResortDataHubParser
import app.pistelab.android.domain.status.SlovakHtmlResortKey
import app.pistelab.android.domain.status.SlovakHtmlResortStatusParser
import app.pistelab.android.domain.status.SnowConditionGrade
import app.pistelab.android.domain.status.SwissNativeResortKey
import app.pistelab.android.domain.status.SwissNativeResortStatusParser
import app.pistelab.android.domain.status.TmrResortStatusParser
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.cos
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches, caches (10-minute memory + disk cache), and maps resort lift & piste operational status
 * onto cached OSM geometries.
 *
 * Provider chain (100% honest — NEVER fabricates fake open/closed states):
 * 1. User-configured custom Liftie / Resort JSON feed URL (with `{resort}` slug substitution),
 * 2. Built-in SK + CZ Live Providers:
 *    - TMR Live HTML tables (`jasna.sk`, `vt.sk`, `skiareal.cz`, `skijested.cz`),
 *    - SkiResort ČERNÁ HORA – PEC Data Hub v2 JSON API (`data.skiresort.cz/api/v2/`),
 *    - Official Czech resort HTML parsers (Klínovec, Dolní Morava, Lipno, Tanvaldský Špičák, Bílá),
 * 3. Explicit OSM operational tags (`piste:status`, `aerialway:status`, `disused:*`) from local
 *    `OsmAreaCache`,
 * 4. Honest "No live operator feed for this resort" snapshot enriched with Open-Meteo summit wind
 *    speed / gusts advisory (`>= 18 m/s`).
 */
@Singleton
class ResortLiveStatusRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val osmAreaCacheRepository: OsmAreaCacheRepository,
    private val overpassApiClient: OverpassApiClient,
    private val liveStatusPreferencesRepository: LiveStatusPreferencesRepository,
    private val sloveniaResortStatusRepository: SloveniaResortStatusRepository,
    private val croatiaResortStatusRepository: CroatiaResortStatusRepository,
    private val franceResortStatusRepository: FranceResortStatusRepository,
    private val norwayResortStatusRepository: NorwayResortStatusRepository,
    private val swedenResortStatusRepository: SwedenResortStatusRepository,
    private val spainResortStatusRepository: SpainResortStatusRepository,
    private val japanResortStatusRepository: JapanResortStatusRepository,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) {

    private data class CachedRawPayload(
        val fetchedAtEpochMs: Long,
        val body: String,
        val etag: String? = null
    )

    private val statusHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val cacheDir: File by lazy {
        File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
    }

    private val memoryCache = ConcurrentHashMap<String, ResortLiveStatusSnapshot>()
    private val rawPayloadCache = ConcurrentHashMap<String, CachedRawPayload>()
    private val rawPayloadLocks = ConcurrentHashMap<String, Mutex>()
    private val fetchLocks = ConcurrentHashMap<String, Mutex>()

    private val _latestSnapshot = MutableStateFlow<ResortLiveStatusSnapshot?>(null)
    val latestSnapshot: StateFlow<ResortLiveStatusSnapshot?> = _latestSnapshot.asStateFlow()

    private val _matchedStatusFeatures = MutableStateFlow<List<MatchedOsmStatusFeature>>(emptyList())
    val matchedStatusFeatures: StateFlow<List<MatchedOsmStatusFeature>> = _matchedStatusFeatures.asStateFlow()

    @Volatile
    private var lastPublishedSnapshotRef: ResortLiveStatusSnapshot? = null

    @Volatile
    private var lastPublishedOsmSignature: String? = null

    /**
     * Lock-free 0 ms memory-cache peek for instant UI rendering before background revalidation.
     */
    fun peekMemoryLiveStatus(
        resortName: String,
        latitude: Double? = null,
        longitude: Double? = null
    ): ResortLiveStatusSnapshot? {
        val trimmedInputName = resortName.trim()
        val safeLat = latitude?.takeIf { it.isFinite() }
        val safeLon = longitude?.takeIf { it.isFinite() }
        val matchedPreset = RegionalResortCatalog.matchPreset(
            resortName = trimmedInputName,
            latitude = safeLat,
            longitude = safeLon
        )
        val effectiveName = trimmedInputName.ifEmpty { matchedPreset?.name.orEmpty() }
        val effectiveLat = safeLat ?: matchedPreset?.latitude
        val effectiveLon = safeLon ?: matchedPreset?.longitude
        val resolvedTarget = matchedPreset?.liveFeedTarget
        if (effectiveName.isEmpty() && resolvedTarget == null && effectiveLat == null) return null
        val cacheKey = buildCacheKey(
            resortName = resolvedTarget?.canonicalName ?: effectiveName,
            latitude = effectiveLat,
            longitude = effectiveLon,
            liveFeedTarget = resolvedTarget
        )
        val cached = memoryCache[cacheKey] ?: return null
        val isStale = System.currentTimeMillis() - cached.fetchedAtEpochMs > CACHE_TTL_MS
        return if (isStale && !cached.isStaleFromCache) {
            cached.copy(isStaleFromCache = true)
        } else {
            cached
        }
    }

    /**
     * Returns any memory- or disk-cached [ResortLiveStatusSnapshot] immediately on [ioDispatcher]
     * without network I/O (`isStaleFromCache = true` when older than [CACHE_TTL_MS]), enabling
     * Stale-While-Revalidate screen rendering in milliseconds.
     */
    suspend fun getCachedLiveStatus(
        resortName: String,
        latitude: Double? = null,
        longitude: Double? = null,
        publishToMapOverlay: Boolean = false
    ): ResortLiveStatusSnapshot? = withContext(ioDispatcher) {
        val nowMs = System.currentTimeMillis()
        val trimmedInputName = resortName.trim()
        val safeLat = latitude?.takeIf { it.isFinite() }
        val safeLon = longitude?.takeIf { it.isFinite() }
        val matchedPreset = RegionalResortCatalog.matchPreset(
            resortName = trimmedInputName,
            latitude = safeLat,
            longitude = safeLon
        )
        val effectiveName = trimmedInputName.ifEmpty { matchedPreset?.name.orEmpty() }
        val effectiveLat = safeLat ?: matchedPreset?.latitude
        val effectiveLon = safeLon ?: matchedPreset?.longitude
        val resolvedTarget = matchedPreset?.liveFeedTarget
        if (effectiveName.isEmpty() && resolvedTarget == null && effectiveLat == null) {
            return@withContext null
        }

        val cacheKey = buildCacheKey(
            resortName = resolvedTarget?.canonicalName ?: effectiveName,
            latitude = effectiveLat,
            longitude = effectiveLon,
            liveFeedTarget = resolvedTarget
        )

        val directCached = memoryCache[cacheKey] ?: readDiskCache(cacheKey)?.also { disk ->
            memoryCache[cacheKey] = disk
        } ?: when (resolvedTarget) {
            is BuiltInLiveFeedTarget.SlovenianResort ->
                sloveniaResortStatusRepository.getCachedStatus(resolvedTarget.key)
            is BuiltInLiveFeedTarget.CroatianResort ->
                croatiaResortStatusRepository.getCachedStatus(resolvedTarget.key)
            is BuiltInLiveFeedTarget.FrenchResort ->
                franceResortStatusRepository.getCachedStatus(resolvedTarget.key)
            is BuiltInLiveFeedTarget.NorwegianResort ->
                norwayResortStatusRepository.getCachedStatus(resolvedTarget.key)
            is BuiltInLiveFeedTarget.SwedishResort ->
                swedenResortStatusRepository.getCachedStatus(resolvedTarget.key)
            is BuiltInLiveFeedTarget.SpanishResort ->
                spainResortStatusRepository.getCachedStatus(resolvedTarget.key)
            is BuiltInLiveFeedTarget.JapaneseResort ->
                japanResortStatusRepository.getCachedStatus(resolvedTarget.key)
            else -> null
        } ?: return@withContext null

        val isStale = nowMs - directCached.fetchedAtEpochMs > CACHE_TTL_MS
        val resolvedSnapshot = if (isStale && !directCached.isStaleFromCache) {
            directCached.copy(isStaleFromCache = true)
        } else {
            directCached
        }
        if (publishToMapOverlay) {
            publishSnapshot(resolvedSnapshot, effectiveLat, effectiveLon)
        }
        resolvedSnapshot
    }

    suspend fun getLiveStatus(
        resortName: String,
        latitude: Double? = null,
        longitude: Double? = null,
        forceRefresh: Boolean = false,
        publishToMapOverlay: Boolean = true
    ): ResortLiveStatusSnapshot = withContext(ioDispatcher) {
        val nowMs = System.currentTimeMillis()
        val trimmedInputName = resortName.trim()
        var preloadedOverlappingCaches: List<OsmAreaCache>? = null
        val matchedRegionalPreset = RegionalResortCatalog.matchPreset(
            resortName = trimmedInputName,
            latitude = latitude,
            longitude = longitude
        )
        val effectiveResortName = when {
            trimmedInputName.isNotEmpty() -> trimmedInputName
            matchedRegionalPreset != null -> matchedRegionalPreset.name
            latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite() -> {
                val geoCaches = loadOverlappingCaches("", latitude, longitude, nowMs)
                preloadedOverlappingCaches = geoCaches
                resolveResortNameFromCaches(geoCaches).orEmpty()
            }
            else -> ""
        }
        val effectiveLat = latitude?.takeIf { it.isFinite() } ?: matchedRegionalPreset?.latitude
        val effectiveLon = longitude?.takeIf { it.isFinite() } ?: matchedRegionalPreset?.longitude
        val resolvedPreset = matchedRegionalPreset
            ?: RegionalResortCatalog.matchPreset(
                resortName = effectiveResortName,
                latitude = effectiveLat,
                longitude = effectiveLon
            )
        val resolvedLiveTarget = resolvedPreset?.liveFeedTarget
        val snapshotCenterLat = resolvedLiveTarget?.let {
            RegionalResortCatalog.findByLiveFeedTarget(it)?.latitude
        } ?: effectiveLat
        val snapshotCenterLon = resolvedLiveTarget?.let {
            RegionalResortCatalog.findByLiveFeedTarget(it)?.longitude
        } ?: effectiveLon

        val cacheKey = buildCacheKey(
            resortName = resolvedLiveTarget?.canonicalName ?: effectiveResortName,
            latitude = effectiveLat,
            longitude = effectiveLon,
            liveFeedTarget = resolvedLiveTarget
        )

        if (!forceRefresh) {
            val freshMem = memoryCache[cacheKey]?.takeIf { nowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
            if (freshMem != null) {
                if (publishToMapOverlay) {
                    publishSnapshot(freshMem, effectiveLat, effectiveLon, preloadedOverlappingCaches)
                }
                return@withContext freshMem
            }
        }

        val lock = fetchLocks.computeIfAbsent(cacheKey) { Mutex() }
        lock.withLock {
            val lockedNowMs = System.currentTimeMillis()
            if (!forceRefresh) {
                val freshMem = memoryCache[cacheKey]?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                if (freshMem != null) {
                    if (publishToMapOverlay) {
                        publishSnapshot(freshMem, effectiveLat, effectiveLon, preloadedOverlappingCaches)
                    }
                    return@withLock freshMem
                }

                val freshDisk = readDiskCache(cacheKey)?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS }
                if (freshDisk != null) {
                    memoryCache[cacheKey] = freshDisk
                    if (publishToMapOverlay) {
                        publishSnapshot(freshDisk, effectiveLat, effectiveLon, preloadedOverlappingCaches)
                    }
                    return@withLock freshDisk
                }
            }

            val staleFallback = memoryCache[cacheKey] ?: readDiskCache(cacheKey)

            coroutineScope {
                // Best-effort summit wind advisory from Open-Meteo (m/s) fetched in parallel so it
                // never stalls TMR or custom live operator tables.
                val summitWindDeferred = if (snapshotCenterLat != null && snapshotCenterLon != null) {
                    async(ioDispatcher) { fetchSummitWindAdvisoryMps(snapshotCenterLat, snapshotCenterLon) }
                } else {
                    null
                }

                // 1. Built-in Regional Live Provider (SK / CZ / AT / DE / CH / IT)
                if (resolvedLiveTarget != null) {
                    val builtInResult = fetchBuiltInLiveTargetSnapshot(
                        target = resolvedLiveTarget,
                        nowMs = lockedNowMs,
                        forceRefresh = forceRefresh
                    )
                    if (builtInResult.isSuccess) {
                        val windMps = summitWindDeferred?.let { deferred ->
                            withTimeoutOrNull(SUMMIT_WIND_TIMEOUT_MS) { deferred.await() }
                        } ?: staleFallback?.summitWindAdvisoryMps
                        val snapshot = builtInResult.getOrThrow().copy(
                            summitWindAdvisoryMps = windMps,
                            centerLatitude = snapshotCenterLat,
                            centerLongitude = snapshotCenterLon
                        )
                        persistAndPublish(
                            cacheKey = cacheKey,
                            snapshot = snapshot,
                            latitude = effectiveLat,
                            longitude = effectiveLon,
                            preloadedCaches = preloadedOverlappingCaches,
                            publishToMapOverlay = publishToMapOverlay
                        )
                        return@coroutineScope snapshot
                    } else if (staleFallback != null && staleFallback.isLiveOperatorFeed) {
                        val summitWindMps = summitWindDeferred?.await()
                        val offlineStale = staleFallback.copy(
                            isStaleFromCache = true,
                            summitWindAdvisoryMps = summitWindMps ?: staleFallback.summitWindAdvisoryMps,
                            centerLatitude = staleFallback.centerLatitude ?: snapshotCenterLat,
                            centerLongitude = staleFallback.centerLongitude ?: snapshotCenterLon
                        )
                        if (publishToMapOverlay) {
                            publishSnapshot(offlineStale, effectiveLat, effectiveLon, preloadedOverlappingCaches)
                        }
                        return@coroutineScope offlineStale
                    }
                }

                val summitWindMps = summitWindDeferred?.await()

                // 3. OSM operational tags from cached OsmAreaDataset
                val overlappingCaches = preloadedOverlappingCaches
                    ?: loadOverlappingCaches(effectiveResortName, effectiveLat, effectiveLon, lockedNowMs)
                val osmStatuses = extractMergedOsmStatuses(overlappingCaches)
                val hadConfiguredLiveSource = resolvedLiveTarget != null
                if (osmStatuses.isNotEmpty()) {
                    val osmSnapshot = LiftieAndResortStatusParser.buildSnapshot(
                        resortName = effectiveResortName,
                        fetchedAtEpochMs = lockedNowMs,
                        providerName = "OpenStreetMap",
                        isLiveOperatorFeed = false,
                        facilities = osmStatuses,
                        summitWindAdvisoryMps = summitWindMps
                    ).copy(
                        centerLatitude = snapshotCenterLat,
                        centerLongitude = snapshotCenterLon
                    )
                    if (!hadConfiguredLiveSource) {
                        persistAndPublish(
                            cacheKey = cacheKey,
                            snapshot = osmSnapshot,
                            latitude = effectiveLat,
                            longitude = effectiveLon,
                            preloadedCaches = overlappingCaches,
                            publishToMapOverlay = publishToMapOverlay
                        )
                    } else if (publishToMapOverlay) {
                        publishSnapshot(osmSnapshot, effectiveLat, effectiveLon, overlappingCaches)
                    }
                    return@coroutineScope osmSnapshot
                }

                // 4. Honest fallback: no live operator feed available (enriched with summit wind advisory)
                val honestFallback = if (staleFallback != null && staleFallback.facilities.isNotEmpty()) {
                    staleFallback.copy(
                        isStaleFromCache = true,
                        summitWindAdvisoryMps = summitWindMps ?: staleFallback.summitWindAdvisoryMps,
                        centerLatitude = staleFallback.centerLatitude ?: snapshotCenterLat,
                        centerLongitude = staleFallback.centerLongitude ?: snapshotCenterLon
                    )
                } else {
                    ResortLiveStatusSnapshot(
                        resortName = effectiveResortName,
                        fetchedAtEpochMs = lockedNowMs,
                        providerName = null,
                        isLiveOperatorFeed = false,
                        openLiftsCount = 0,
                        totalLiftsCount = 0,
                        openPistesCount = 0,
                        totalPistesCount = 0,
                        summitWindAdvisoryMps = summitWindMps,
                        facilities = emptyList(),
                        isStaleFromCache = false,
                        centerLatitude = snapshotCenterLat,
                        centerLongitude = snapshotCenterLon
                    )
                }
                // Never poison the 10-minute cache with an empty fallback when a live operator feed
                // (TMR or Custom URL) was expected and simply failed due to a transient outage.
                if (!hadConfiguredLiveSource) {
                    persistAndPublish(
                        cacheKey = cacheKey,
                        snapshot = honestFallback,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        preloadedCaches = overlappingCaches,
                        publishToMapOverlay = publishToMapOverlay
                    )
                } else if (publishToMapOverlay) {
                    publishSnapshot(honestFallback, effectiveLat, effectiveLon, overlappingCaches)
                }
                honestFallback
            }
        }
    }

    private fun resolveResortNameFromCaches(caches: List<OsmAreaCache>): String? {
        for (cache in caches) {
            val decodedName = runCatching {
                overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload).resortName
            }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            if (decodedName != null) return decodedName
        }
        return null
    }

    /**
     * Re-computes matched OSM features when cached OSM areas update while a live status snapshot
     * is already loaded.
     */
    suspend fun rematchCurrentSnapshotWithCaches(
        latitude: Double? = null,
        longitude: Double? = null
    ) = withContext(ioDispatcher) {
        val current = _latestSnapshot.value ?: return@withContext
        publishSnapshot(current, latitude, longitude)
    }

    private suspend fun persistAndPublish(
        cacheKey: String,
        snapshot: ResortLiveStatusSnapshot,
        latitude: Double?,
        longitude: Double?,
        preloadedCaches: List<OsmAreaCache>? = null,
        publishToMapOverlay: Boolean = true
    ) {
        memoryCache[cacheKey] = snapshot
        writeDiskCache(cacheKey, snapshot)
        if (publishToMapOverlay) {
            publishSnapshot(snapshot, latitude, longitude, preloadedCaches)
        }
    }

    private suspend fun publishSnapshot(
        snapshot: ResortLiveStatusSnapshot,
        latitude: Double?,
        longitude: Double?,
        preloadedCaches: List<OsmAreaCache>? = null
    ) {
        _latestSnapshot.value = snapshot
        if (snapshot.facilities.isEmpty()) {
            lastPublishedSnapshotRef = snapshot
            lastPublishedOsmSignature = ""
            _matchedStatusFeatures.value = emptyList()
            return
        }
        val caches = preloadedCaches
            ?: loadOverlappingCaches(snapshot.resortName, latitude, longitude, System.currentTimeMillis())
        val osmSignature = buildOsmCachesSignature(caches)
        if (lastPublishedSnapshotRef === snapshot && lastPublishedOsmSignature == osmSignature) {
            return
        }
        val mergedDataset = decodeMergedDataset(caches, snapshot.resortName)
        if (mergedDataset == null) {
            lastPublishedSnapshotRef = snapshot
            lastPublishedOsmSignature = osmSignature
            _matchedStatusFeatures.value = emptyList()
            return
        }
        val matched = withContext(defaultDispatcher) {
            LiveStatusFeatureMatcher.matchDataset(
                dataset = mergedDataset,
                facilities = snapshot.facilities
            )
        }
        lastPublishedSnapshotRef = snapshot
        lastPublishedOsmSignature = osmSignature
        _matchedStatusFeatures.value = matched
    }

    private fun buildOsmCachesSignature(caches: List<OsmAreaCache>): String {
        if (caches.isEmpty()) return ""
        return buildString(caches.size * 32) {
            for (cache in caches) {
                append(cache.areaKey)
                append('@')
                append(cache.fetchedAtEpochMs)
                append(';')
            }
        }
    }

    private suspend fun fetchBuiltInLiveTargetSnapshot(
        target: BuiltInLiveFeedTarget,
        nowMs: Long,
        forceRefresh: Boolean
    ): Result<ResortLiveStatusSnapshot> = when (target) {
        is BuiltInLiveFeedTarget.TmrSite -> fetchTmrSiteSnapshot(target, nowMs)
        is BuiltInLiveFeedTarget.SkiResortDataHub -> fetchSkiResortDataHubSnapshot(target, nowMs, forceRefresh)
        is BuiltInLiveFeedTarget.CzechHtmlResort -> fetchCzechHtmlResortSnapshot(target, nowMs)
        is BuiltInLiveFeedTarget.SlovakHtmlResort -> fetchSlovakHtmlResortSnapshot(target, nowMs)
        is BuiltInLiveFeedTarget.GermanHtmlResort -> fetchGermanHtmlResortSnapshot(target, nowMs)
        is BuiltInLiveFeedTarget.SwissNativeResort -> fetchSwissNativeResortSnapshot(target, nowMs, forceRefresh)
        is BuiltInLiveFeedTarget.ItalianNativeResort -> fetchItalianNativeResortSnapshot(target, nowMs)
        is BuiltInLiveFeedTarget.PolishNativeResort -> fetchPolishNativeResortSnapshot(target, nowMs)
        is BuiltInLiveFeedTarget.SlovenianResort -> sloveniaResortStatusRepository.getStatus(
            key = target.key,
            forceRefresh = forceRefresh
        )
        is BuiltInLiveFeedTarget.CroatianResort -> croatiaResortStatusRepository.getStatus(
            key = target.key,
            forceRefresh = forceRefresh
        )
        is BuiltInLiveFeedTarget.FrenchResort -> franceResortStatusRepository.getStatus(
            key = target.key,
            forceRefresh = forceRefresh
        )
        is BuiltInLiveFeedTarget.NorwegianResort -> norwayResortStatusRepository.getStatus(
            key = target.key,
            forceRefresh = forceRefresh
        )
        is BuiltInLiveFeedTarget.SwedishResort -> swedenResortStatusRepository.getStatus(
            key = target.key,
            forceRefresh = forceRefresh
        )
        is BuiltInLiveFeedTarget.SpanishResort -> spainResortStatusRepository.getStatus(
            key = target.key,
            forceRefresh = forceRefresh
        )
        is BuiltInLiveFeedTarget.JapaneseResort -> japanResortStatusRepository.getStatus(
            key = target.key,
            forceRefresh = forceRefresh
        )
        is BuiltInLiveFeedTarget.IntermapsResort -> fetchIntermapsResortSnapshot(target, nowMs, forceRefresh)
    }

    private suspend fun fetchTmrSiteSnapshot(
        site: BuiltInLiveFeedTarget.TmrSite,
        nowMs: Long
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val liftsDeferred = async(ioDispatcher) { fetchHtmlTable(site.liftsUrl) }
        val slopesDeferred = async(ioDispatcher) { fetchHtmlTable(site.slopesUrl) }
        val liftsHtml = liftsDeferred.await()
        val slopesHtml = slopesDeferred.await()

        if (liftsHtml == null && slopesHtml == null) {
            return@coroutineScope Result.failure(
                IllegalStateException("TMR live tables unreachable for ${site.canonicalName}")
            )
        }

        TmrResortStatusParser.parseTmrSite(
            site = site,
            liftsHtml = liftsHtml,
            slopesHtml = slopesHtml,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchSkiResortDataHubSnapshot(
        target: BuiltInLiveFeedTarget.SkiResortDataHub,
        nowMs: Long,
        forceRefresh: Boolean
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val statusDeferred = async(ioDispatcher) {
            fetchCachedJsonPayload(
                cacheKey = "skiresort_v2_status",
                url = BuiltInLiveFeedTarget.SkiResortDataHub.STATUS_URL,
                ttlMs = CACHE_TTL_MS,
                nowMs = nowMs,
                forceRefresh = forceRefresh,
                persistToDisk = false
            )
        }
        val liftsDeferred = async(ioDispatcher) {
            fetchCachedJsonPayload(
                cacheKey = "skiresort_v2_lifts",
                url = BuiltInLiveFeedTarget.SkiResortDataHub.LIFTS_URL,
                ttlMs = METADATA_CACHE_TTL_MS,
                nowMs = nowMs,
                forceRefresh = false,
                persistToDisk = true
            )
        }
        val slopesDeferred = async(ioDispatcher) {
            fetchCachedJsonPayload(
                cacheKey = "skiresort_v2_slopes",
                url = BuiltInLiveFeedTarget.SkiResortDataHub.SLOPES_URL,
                ttlMs = METADATA_CACHE_TTL_MS,
                nowMs = nowMs,
                forceRefresh = false,
                persistToDisk = true
            )
        }
        val weatherDeferred = async(ioDispatcher) {
            fetchCachedJsonPayload(
                cacheKey = "skiresort_v2_weather",
                url = BuiltInLiveFeedTarget.SkiResortDataHub.WEATHER_URL,
                ttlMs = CACHE_TTL_MS,
                nowMs = nowMs,
                forceRefresh = forceRefresh,
                persistToDisk = false
            )
        }

        val statusJson = statusDeferred.await()
        val liftsJson = liftsDeferred.await()
        val slopesJson = slopesDeferred.await()
        val weatherJson = weatherDeferred.await()

        if (statusJson.isNullOrBlank()) {
            return@coroutineScope Result.failure(
                IllegalStateException("SkiResort Data Hub status API unreachable for ${target.canonicalName}")
            )
        }

        SkiResortDataHubParser.parse(
            target = target,
            statusJson = statusJson,
            liftsJson = liftsJson,
            slopesJson = slopesJson,
            weatherJson = weatherJson,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchCzechHtmlResortSnapshot(
        target: BuiltInLiveFeedTarget.CzechHtmlResort,
        nowMs: Long
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val statusDeferred = async(ioDispatcher) { fetchHtmlTable(target.key.statusUrl) }
        val snowDeferred = target.key.snowUrl?.let { snowUrl ->
            async(ioDispatcher) { fetchHtmlTable(snowUrl) }
        }
        val statusHtml = statusDeferred.await()
        val snowHtml = snowDeferred?.await()

        if (statusHtml.isNullOrBlank()) {
            return@coroutineScope Result.failure(
                IllegalStateException("Czech resort status page unreachable for ${target.canonicalName}")
            )
        }

        CzechHtmlResortStatusParser.parseResort(
            key = target.key,
            statusHtml = statusHtml,
            snowHtml = snowHtml,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchSlovakHtmlResortSnapshot(
        target: BuiltInLiveFeedTarget.SlovakHtmlResort,
        nowMs: Long
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val key = target.key
        if (key == SlovakHtmlResortKey.VRATNA) {
            val pasekyDeferred = async(ioDispatcher) { fetchHtmlTable(key.statusUrl) }
            val chlebDeferred = key.liftsUrl?.let { chlebUrl ->
                async(ioDispatcher) { fetchHtmlTable(chlebUrl) }
            }
            val poludnovyGrunDeferred = key.snowUrl?.let { grunUrl ->
                async(ioDispatcher) { fetchHtmlTable(grunUrl) }
            }

            val pasekyHtml = pasekyDeferred.await()
            val chlebHtml = chlebDeferred?.await()
            val poludnovyGrunHtml = poludnovyGrunDeferred?.await()

            if (pasekyHtml.isNullOrBlank() &&
                chlebHtml.isNullOrBlank() &&
                poludnovyGrunHtml.isNullOrBlank()
            ) {
                return@coroutineScope Result.failure(
                    IllegalStateException("Vrátna 3-sector status pages unreachable for ${target.canonicalName}")
                )
            }

            return@coroutineScope SlovakHtmlResortStatusParser.parseVratnaHolidayInfo(
                pasekyHtml = pasekyHtml,
                chlebHtml = chlebHtml,
                poludnovyGrunHtml = poludnovyGrunHtml,
                fetchedAtEpochMs = nowMs
            )
        }

        val statusDeferred = async(ioDispatcher) { fetchHtmlTable(key.statusUrl) }
        val snowDeferred = key.snowUrl?.let { snowUrl ->
            async(ioDispatcher) { fetchHtmlTable(snowUrl) }
        }
        val liftsDeferred = key.liftsUrl?.let { liftsUrl ->
            async(ioDispatcher) { fetchHtmlTable(liftsUrl) }
        }

        val statusPayload = statusDeferred.await()
        val snowPayload = snowDeferred?.await()
        val liftsPayload = liftsDeferred?.await()

        if (statusPayload.isNullOrBlank() && liftsPayload.isNullOrBlank()) {
            return@coroutineScope Result.failure(
                IllegalStateException("Slovak resort status page unreachable for ${target.canonicalName}")
            )
        }

        SlovakHtmlResortStatusParser.parseResort(
            key = key,
            statusPayload = statusPayload.orEmpty(),
            snowPayload = snowPayload,
            liftsPayload = liftsPayload,
            sourceName = key.providerName,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchGermanHtmlResortSnapshot(
        target: BuiltInLiveFeedTarget.GermanHtmlResort,
        nowMs: Long
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val key = target.key
        val statusDeferred = async(ioDispatcher) { fetchHtmlTable(key.statusUrl) }
        val snowDeferred = key.snowUrl?.let { snowUrl ->
            async(ioDispatcher) { fetchHtmlTable(snowUrl) }
        }
        val statusHtml = statusDeferred.await()
        val snowHtml = snowDeferred?.await()

        if (statusHtml.isNullOrBlank()) {
            return@coroutineScope Result.failure(
                IllegalStateException("German resort status page unreachable for ${target.canonicalName}")
            )
        }

        GermanHtmlResortStatusParser.parseResort(
            key = key,
            statusHtml = statusHtml,
            snowHtml = snowHtml,
            sourceName = key.providerName,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchSwissNativeResortSnapshot(
        target: BuiltInLiveFeedTarget.SwissNativeResort,
        nowMs: Long,
        forceRefresh: Boolean
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val key = target.key
        val payloads: List<String> = when (key) {
            SwissNativeResortKey.ZERMATT -> {
                key.feedUrls.map { url ->
                    async(ioDispatcher) { fetchHtmlTable(url) }
                }.mapNotNull { deferred ->
                    deferred.await()?.takeIf { it.isNotBlank() }
                }
            }
            SwissNativeResortKey.LAAX -> {
                val opsDeferred = async(ioDispatcher) {
                    fetchCachedJsonPayload(
                        cacheKey = "${target.cacheKeySlug}_ops",
                        url = key.feedUrls.first(),
                        ttlMs = CACHE_TTL_MS,
                        nowMs = nowMs,
                        forceRefresh = forceRefresh,
                        persistToDisk = false
                    )
                }
                val pubDeferred = async(ioDispatcher) {
                    fetchCachedJsonPayload(
                        cacheKey = "${target.cacheKeySlug}_pub",
                        url = SwissNativeResortStatusParser.LAAX_PUBLICATION_URL,
                        ttlMs = METADATA_CACHE_TTL_MS,
                        nowMs = nowMs,
                        forceRefresh = false,
                        persistToDisk = true
                    )
                }
                val opsJson = opsDeferred.await()
                val pubJson = pubDeferred.await()
                if (opsJson.isNullOrBlank()) {
                    emptyList()
                } else {
                    listOfNotNull(opsJson, pubJson?.takeIf { it.isNotBlank() })
                }
            }
            SwissNativeResortKey.ADELBODEN_LENK,
            SwissNativeResortKey.FLUMSERBERG -> {
                listOfNotNull(fetchHtmlTable(key.feedUrls.first())?.takeIf { it.isNotBlank() })
            }
        }

        if (payloads.isEmpty()) {
            return@coroutineScope Result.failure(
                IllegalStateException("Swiss native resort status feed unreachable for ${target.canonicalName}")
            )
        }

        SwissNativeResortStatusParser.parseResort(
            key = key,
            payloads = payloads,
            sourceName = key.providerName,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchItalianNativeResortSnapshot(
        target: BuiltInLiveFeedTarget.ItalianNativeResort,
        nowMs: Long
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val key = target.key
        val payloads = key.fetchUrls.map { url ->
            async(ioDispatcher) { fetchHtmlTable(url) }
        }.mapNotNull { deferred ->
            deferred.await()?.takeIf { it.isNotBlank() }
        }

        if (payloads.isEmpty()) {
            return@coroutineScope Result.failure(
                IllegalStateException("Italian native resort status feed unreachable for ${target.canonicalName}")
            )
        }

        ItalianNativeResortStatusParser.parseResort(
            key = key,
            payloads = payloads,
            fetchedAtEpochMs = nowMs,
            sourceName = key.providerName
        )
    }

    private suspend fun fetchPolishNativeResortSnapshot(
        target: BuiltInLiveFeedTarget.PolishNativeResort,
        nowMs: Long
    ): Result<ResortLiveStatusSnapshot> = coroutineScope {
        val key = target.key
        val primaryDeferred = async(ioDispatcher) { fetchHtmlTable(key.primaryUrl) }
        val secondaryDeferred = key.secondaryUrl?.let { url ->
            async(ioDispatcher) { fetchHtmlTable(url) }
        }
        val primaryBody = primaryDeferred.await()
        val secondaryBody = secondaryDeferred?.await()

        if (primaryBody.isNullOrBlank()) {
            return@coroutineScope Result.failure(
                IllegalStateException("Polish native resort status feed unreachable for ${target.canonicalName}")
            )
        }

        PolishNativeResortStatusParser.parseResort(
            key = key,
            primaryBody = primaryBody,
            secondaryBody = secondaryBody,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchIntermapsResortSnapshot(
        target: BuiltInLiveFeedTarget.IntermapsResort,
        nowMs: Long,
        forceRefresh: Boolean
    ): Result<ResortLiveStatusSnapshot> = withContext(ioDispatcher) {
        val rawJson = fetchCachedJsonPayload(
            cacheKey = target.cacheKeySlug,
            url = target.dataUrl,
            ttlMs = CACHE_TTL_MS,
            nowMs = nowMs,
            forceRefresh = forceRefresh,
            persistToDisk = false
        )
        if (rawJson.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Intermaps status feed unreachable for ${target.canonicalName}")
            )
        }
        IntermapsResortStatusParser.parse(
            target = target,
            rawJson = rawJson,
            fetchedAtEpochMs = nowMs
        )
    }

    private suspend fun fetchCachedJsonPayload(
        cacheKey: String,
        url: String,
        ttlMs: Long,
        nowMs: Long,
        forceRefresh: Boolean,
        persistToDisk: Boolean
    ): String? {
        if (!forceRefresh) {
            rawPayloadCache[cacheKey]?.takeIf { nowMs - it.fetchedAtEpochMs in 0..ttlMs }?.let {
                return it.body
            }
        }
        val lock = rawPayloadLocks.computeIfAbsent(cacheKey) { Mutex() }
        return lock.withLock {
            val lockedNowMs = System.currentTimeMillis()
            if (!forceRefresh) {
                rawPayloadCache[cacheKey]?.takeIf { lockedNowMs - it.fetchedAtEpochMs in 0..ttlMs }?.let {
                    return@withLock it.body
                }
                if (persistToDisk) {
                    val diskEntry = readRawDiskCache(cacheKey)
                    if (diskEntry != null && lockedNowMs - diskEntry.fetchedAtEpochMs in 0..ttlMs) {
                        rawPayloadCache[cacheKey] = diskEntry
                        return@withLock diskEntry.body
                    }
                }
            }

            val existing = rawPayloadCache[cacheKey] ?: if (persistToDisk) readRawDiskCache(cacheKey) else null
            val fetched = executeGetJsonWithEtag(url, existing?.etag)
            when {
                fetched.notModified && existing != null -> {
                    val refreshed = existing.copy(fetchedAtEpochMs = lockedNowMs)
                    rawPayloadCache[cacheKey] = refreshed
                    if (persistToDisk) writeRawDiskCache(cacheKey, refreshed)
                    refreshed.body
                }
                !fetched.body.isNullOrBlank() -> {
                    val fresh = CachedRawPayload(
                        fetchedAtEpochMs = lockedNowMs,
                        body = fetched.body,
                        etag = fetched.etag ?: existing?.etag
                    )
                    rawPayloadCache[cacheKey] = fresh
                    if (persistToDisk) writeRawDiskCache(cacheKey, fresh)
                    fresh.body
                }
                else -> existing?.body
            }
        }
    }

    private data class EtagFetchResponse(
        val body: String? = null,
        val etag: String? = null,
        val notModified: Boolean = false
    )

    private fun executeGetJsonWithEtag(url: String, previousEtag: String?): EtagFetchResponse {
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json, */*")
                .get()
            if (!previousEtag.isNullOrBlank()) {
                reqBuilder.header("If-None-Match", previousEtag)
            }
            statusHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (response.code == 304) {
                    return EtagFetchResponse(notModified = true, etag = response.header("ETag") ?: previousEtag)
                }
                if (!response.isSuccessful) return EtagFetchResponse()
                val body = response.body?.string() ?: return EtagFetchResponse()
                if (body.length > MAX_FEED_BODY_CHARS || body.isBlank()) return EtagFetchResponse()
                EtagFetchResponse(
                    body = body,
                    etag = response.header("ETag")
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            EtagFetchResponse()
        }
    }

    private fun readRawDiskCache(cacheKey: String): CachedRawPayload? {
        val file = File(cacheDir, "raw_$cacheKey.json")
        if (!file.isFile || file.length() == 0L) return null
        return runCatching {
            val dto = json.decodeFromString(CachedRawPayloadDto.serializer(), file.readText(Charsets.UTF_8))
            CachedRawPayload(
                fetchedAtEpochMs = dto.fetchedAtEpochMs,
                body = dto.body,
                etag = dto.etag
            )
        }.getOrNull()
    }

    private fun writeRawDiskCache(cacheKey: String, entry: CachedRawPayload) {
        runCatching {
            val file = File(cacheDir, "raw_$cacheKey.json")
            val payload = json.encodeToString(
                CachedRawPayloadDto.serializer(),
                CachedRawPayloadDto(
                    fetchedAtEpochMs = entry.fetchedAtEpochMs,
                    body = entry.body,
                    etag = entry.etag
                )
            )
            val tmp = File(cacheDir, "raw_$cacheKey.json.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun fetchHtmlTable(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "text/html, application/xhtml+xml, */*")
                .get()
                .build()
            statusHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                if (body.length > MAX_FEED_BODY_CHARS) return null
                body.takeIf { it.isNotBlank() }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun fetchSummitWindAdvisoryMps(latitude: Double, longitude: Double): Float? {
        val url = String.format(
            Locale.US,
            "%sv1/forecast?latitude=%.5f&longitude=%.5f&current=wind_speed_10m,wind_gusts_10m&wind_speed_unit=ms",
            OpenMeteoApi.BASE_URL,
            latitude,
            longitude
        )
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            statusHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val raw = response.body?.string() ?: return null
                val root = json.parseToJsonElement(raw).jsonObject
                val current = root["current"]?.jsonObject ?: return null
                val wind = current["wind_speed_10m"]?.jsonPrimitive?.floatOrNull
                val gusts = current["wind_gusts_10m"]?.jsonPrimitive?.floatOrNull
                when {
                    wind != null && gusts != null -> max(wind, gusts)
                    gusts != null -> gusts
                    else -> wind
                }?.takeIf { it.isFinite() && it >= 0f }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun loadOverlappingCaches(
        resortName: String,
        latitude: Double?,
        longitude: Double?,
        nowMs: Long
    ): List<OsmAreaCache> {
        val valid = runCatching {
            osmAreaCacheRepository.observeValidCaches(nowMs).first()
        }.getOrDefault(emptyList())
        if (valid.isEmpty()) return emptyList()

        val hasCoords = latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()
        if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
            val box = buildPointBoundingBox(latitude, longitude, OSM_MATCH_RADIUS_METERS)
            val geoMatched = valid.filter { cache ->
                cache.maxLat >= box.minLat &&
                    cache.minLat <= box.maxLat &&
                    cache.maxLon >= box.minLon &&
                    cache.minLon <= box.maxLon
            }
            if (geoMatched.isNotEmpty()) return geoMatched
        }

        val cleanResort = resortName.trim().lowercase(Locale.ROOT)
        if (cleanResort.isEmpty()) {
            return if (hasCoords) emptyList() else valid
        }
        return valid.filter { cache ->
            val decodedResort = runCatching {
                overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload).resortName
            }.getOrNull()?.trim()?.lowercase(Locale.ROOT)
            decodedResort != null &&
                (decodedResort.contains(cleanResort) || cleanResort.contains(decodedResort))
        }.ifEmpty { valid }
    }

    private fun extractMergedOsmStatuses(caches: List<OsmAreaCache>): List<LiveFacilityStatus> {
        if (caches.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val result = ArrayList<LiveFacilityStatus>()
        for (cache in caches) {
            val extracted = overpassApiClient.extractOperationalStatusesFromGeoJson(cache.geoJsonPayload)
            for (item in extracted) {
                val key = "${item.kind.name}|${item.name.lowercase(Locale.ROOT)}"
                if (seen.add(key)) {
                    result.add(item)
                }
            }
        }
        return result
    }

    private fun decodeMergedDataset(
        caches: List<OsmAreaCache>,
        resortName: String
    ): OsmAreaDataset? {
        if (caches.isEmpty()) return null
        val features = ArrayList<OsmFeature>()
        val seenIds = HashSet<String>()
        for (cache in caches) {
            val decoded = runCatching {
                overpassApiClient.decodeDatasetFromGeoJson(cache.geoJsonPayload)
            }.getOrNull() ?: continue
            for (feature in decoded.features) {
                if (seenIds.add(feature.osmFeatureId)) {
                    features.add(feature)
                }
            }
        }
        if (features.isEmpty()) return null
        return OsmAreaDataset(resortName = resortName.ifBlank { null }, features = features)
    }

    private fun readDiskCache(cacheKey: String): ResortLiveStatusSnapshot? {
        val file = File(cacheDir, "$cacheKey.json")
        if (!file.isFile) return null
        return runCatching {
            val dto = json.decodeFromString(CachedStatusSnapshotDto.serializer(), file.readText())
            dto.toDomain()
        }.getOrNull()
    }

    private fun writeDiskCache(cacheKey: String, snapshot: ResortLiveStatusSnapshot) {
        runCatching {
            val file = File(cacheDir, "$cacheKey.json")
            val payload = json.encodeToString(
                CachedStatusSnapshotDto.serializer(),
                snapshot.toCacheDto()
            )
            val tmp = File(cacheDir, "$cacheKey.json.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun buildCacheKey(
        resortName: String,
        latitude: Double?,
        longitude: Double?,
        liveFeedTarget: BuiltInLiveFeedTarget? = null
    ): String {
        if (liveFeedTarget != null) {
            return "status_${liveFeedTarget.cacheKeySlug}"
        }
        val slug = toResortSlug(resortName).ifEmpty { "area" }
        val coordPart = if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
            String.format(Locale.US, "%.2f_%.2f", latitude, longitude).replace('.', 'p').replace('-', 'm')
        } else {
            "nocoord"
        }
        return "status_${slug}_$coordPart".take(96)
    }

    private fun buildPointBoundingBox(
        latitude: Double,
        longitude: Double,
        radiusMeters: Double
    ): GeoBoundingBox = GeoBoundingBox.aroundPoint(latitude, longitude, radiusMeters)

    @Serializable
    private data class CachedRawPayloadDto(
        val fetchedAtEpochMs: Long,
        val body: String,
        val etag: String? = null
    )

    @Serializable
    private data class CachedFacilityDto(
        val name: String,
        val ref: String? = null,
        val kind: String,
        val status: String,
        val reasonMessage: String? = null,
        val updatedAtEpochMs: Long? = null,
        val sourceName: String? = null,
        val snowDepthMeters: Float? = null,
        val snowConditionGrade: String? = null,
        val waitTimeMinMinutes: Int? = null,
        val waitTimeMaxMinutes: Int? = null,
        val waitTimeIsPlus: Boolean = false,
        val difficultyTag: String? = null,
        val lengthMeters: Int? = null,
        val topElevationMeters: Int? = null,
        val baseElevationMeters: Int? = null,
        val osmWayIds: List<Long> = emptyList()
    )

    @Serializable
    private data class CachedStatusSnapshotDto(
        val resortName: String,
        val fetchedAtEpochMs: Long,
        val providerName: String? = null,
        val isLiveOperatorFeed: Boolean,
        val openLiftsCount: Int,
        val totalLiftsCount: Int,
        val openPistesCount: Int,
        val totalPistesCount: Int,
        val summitWindAdvisoryMps: Float? = null,
        val facilities: List<CachedFacilityDto> = emptyList(),
        val maxSnowDepthMeters: Float? = null,
        val minSnowDepthMeters: Float? = null,
        val bestSnowConditionGrade: String? = null,
        val maxWaitTimeMinutes: Int? = null,
        val centerLatitude: Double? = null,
        val centerLongitude: Double? = null,
        val attributionText: String? = null
    ) {
        fun toDomain(): ResortLiveStatusSnapshot = ResortLiveStatusSnapshot(
            resortName = resortName,
            fetchedAtEpochMs = fetchedAtEpochMs,
            providerName = providerName,
            isLiveOperatorFeed = isLiveOperatorFeed,
            openLiftsCount = openLiftsCount,
            totalLiftsCount = totalLiftsCount,
            openPistesCount = openPistesCount,
            totalPistesCount = totalPistesCount,
            summitWindAdvisoryMps = summitWindAdvisoryMps,
            maxSnowDepthMeters = maxSnowDepthMeters,
            minSnowDepthMeters = minSnowDepthMeters,
            bestSnowConditionGrade = bestSnowConditionGrade?.let { raw ->
                runCatching { SnowConditionGrade.valueOf(raw) }.getOrNull()
            },
            maxWaitTimeMinutes = maxWaitTimeMinutes,
            centerLatitude = centerLatitude,
            centerLongitude = centerLongitude,
            attributionText = attributionText,
            facilities = facilities.mapNotNull { dto ->
                val kind = runCatching { OsmFeatureKind.valueOf(dto.kind) }.getOrNull() ?: return@mapNotNull null
                val status = runCatching { OperationalStatus.valueOf(dto.status) }.getOrNull()
                    ?: OperationalStatus.UNKNOWN
                LiveFacilityStatus(
                    name = dto.name,
                    ref = dto.ref,
                    kind = kind,
                    status = status,
                    reasonMessage = dto.reasonMessage,
                    updatedAtEpochMs = dto.updatedAtEpochMs,
                    sourceName = dto.sourceName,
                    snowDepthMeters = dto.snowDepthMeters,
                    snowConditionGrade = dto.snowConditionGrade?.let { raw ->
                        runCatching { SnowConditionGrade.valueOf(raw) }.getOrNull()
                    },
                    waitTimeMinMinutes = dto.waitTimeMinMinutes,
                    waitTimeMaxMinutes = dto.waitTimeMaxMinutes,
                    waitTimeIsPlus = dto.waitTimeIsPlus,
                    difficultyTag = dto.difficultyTag,
                    lengthMeters = dto.lengthMeters,
                    topElevationMeters = dto.topElevationMeters,
                    baseElevationMeters = dto.baseElevationMeters,
                    osmWayIds = dto.osmWayIds.toSet()
                )
            }
        )
    }

    private fun ResortLiveStatusSnapshot.toCacheDto(): CachedStatusSnapshotDto = CachedStatusSnapshotDto(
        resortName = resortName,
        fetchedAtEpochMs = fetchedAtEpochMs,
        providerName = providerName,
        isLiveOperatorFeed = isLiveOperatorFeed,
        openLiftsCount = openLiftsCount,
        totalLiftsCount = totalLiftsCount,
        openPistesCount = openPistesCount,
        totalPistesCount = totalPistesCount,
        summitWindAdvisoryMps = summitWindAdvisoryMps,
        maxSnowDepthMeters = maxSnowDepthMeters,
        minSnowDepthMeters = minSnowDepthMeters,
        bestSnowConditionGrade = bestSnowConditionGrade?.name,
        maxWaitTimeMinutes = maxWaitTimeMinutes,
        centerLatitude = centerLatitude,
        centerLongitude = centerLongitude,
        attributionText = attributionText,
        facilities = facilities.map { f ->
            CachedFacilityDto(
                name = f.name,
                ref = f.ref,
                kind = f.kind.name,
                status = f.status.name,
                reasonMessage = f.reasonMessage,
                updatedAtEpochMs = f.updatedAtEpochMs,
                sourceName = f.sourceName,
                snowDepthMeters = f.snowDepthMeters,
                snowConditionGrade = f.snowConditionGrade?.name,
                waitTimeMinMinutes = f.waitTimeMinMinutes,
                waitTimeMaxMinutes = f.waitTimeMaxMinutes,
                waitTimeIsPlus = f.waitTimeIsPlus,
                difficultyTag = f.difficultyTag,
                lengthMeters = f.lengthMeters,
                topElevationMeters = f.topElevationMeters,
                baseElevationMeters = f.baseElevationMeters,
                osmWayIds = f.osmWayIds.toList()
            )
        }
    )

    companion object {
        const val CACHE_TTL_MS: Long = 10L * 60L * 1_000L
        const val METADATA_CACHE_TTL_MS: Long = 6L * 60L * 60L * 1_000L
        private const val SUMMIT_WIND_TIMEOUT_MS: Long = 3_500L
        private const val CACHE_DIR_NAME = "live_status_cache"
        private const val OSM_MATCH_RADIUS_METERS = 8_000.0
        private const val METERS_PER_DEGREE_LAT = 111_194.9266
        private const val MAX_FEED_BODY_CHARS = 2 * 1024 * 1024
        private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
        private val SLUG_SEP_REGEX = Regex("""[^a-z0-9]+""")

        /**
         * Substitutes `{resort}` in [rawUrlTemplate] with a URL-safe ASCII slug of [resortName].
         */
        fun resolveFeedUrl(rawUrlTemplate: String, resortName: String): String? {
            val trimmed = rawUrlTemplate.trim()
            if (trimmed.isEmpty()) return null
            val slug = toResortSlug(resortName).ifEmpty { "resort" }
            val substituted = trimmed.replace("{resort}", slug, ignoreCase = true)
            return substituted.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        }

        fun toResortSlug(resortName: String): String {
            val decomposed = Normalizer.normalize(resortName.trim(), Normalizer.Form.NFD)
            val ascii = DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
            return SLUG_SEP_REGEX.replace(ascii, "-").trim('-')
        }
    }
}
