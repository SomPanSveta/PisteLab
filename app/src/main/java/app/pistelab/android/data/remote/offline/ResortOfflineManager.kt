package app.pistelab.android.data.remote.offline

import android.content.Context
import app.pistelab.android.BuildConfig
import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.ui.map.MapLibreInitializer
import app.pistelab.android.ui.map.SkiMapStyleBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

@Serializable
data class OfflinePackMetadata(
    val name: String,
    val downloadedAtEpochMs: Long,
    val centerLat: Double,
    val centerLon: Double
)

data class DownloadedResortPack(
    val regionId: Long,
    val name: String,
    val downloadedAtEpochMs: Long,
    val sizeBytes: Long,
    val centerLat: Double? = null,
    val centerLon: Double? = null
)

sealed interface OfflineDownloadProgressState {
    data object Idle : OfflineDownloadProgressState
    data class Downloading(val progressPercent: Int, val label: String) : OfflineDownloadProgressState
    data class Completed(val label: String) : OfflineDownloadProgressState
    data class Failed(val reason: String? = null) : OfflineDownloadProgressState
}

/**
 * Coordinates one-tap offline preparation for a ski resort bounding box (~8 x 8 km, zoom 11..15):
 * 1. Downloads MapLibre raster base + OpenSkiMap piste/lift overlay tiles via [OfflineManager].
 * 2. Downloads and caches Overpass OSM pistes and aerialways for 30 days into [OsmAreaCacheRepository]
 *    so piste matching and SOS nearest-piste lookup work 100% offline in alpine valleys.
 */
@Singleton
class ResortOfflineManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val overpassApiClient: OverpassApiClient,
    private val osmAreaCacheRepository: OsmAreaCacheRepository,
    private val terrariumDemSampler: TerrariumDemElevationSampler,
    private val json: Json,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _downloadState = MutableStateFlow<OfflineDownloadProgressState>(
        OfflineDownloadProgressState.Idle
    )
    val downloadState: StateFlow<OfflineDownloadProgressState> = _downloadState.asStateFlow()

    private val _downloadedPacks = MutableStateFlow<List<DownloadedResortPack>>(emptyList())
    val downloadedPacks: StateFlow<List<DownloadedResortPack>> = _downloadedPacks.asStateFlow()

    @Volatile
    private var hasLoadedPacksOnce = false
    private val isRefreshingPacks = AtomicBoolean(false)

    fun refreshDownloadedPacks(force: Boolean = false) {
        if (!force && hasLoadedPacksOnce) return
        if (!isRefreshingPacks.compareAndSet(false, true)) return
        scope.launch {
            try {
                if (!force) {
                    // Let initial screen frames render before initializing MapLibre native manager
                    yield()
                }
                val manager = obtainOfflineManagerOnMain() ?: return@launch
                val regions = listRegionsSuspend(manager)
                val rawEntries = ArrayList<Triple<Long, ByteArray?, Long>>(regions.size)
                for (region in regions) {
                    val status = getRegionStatusSuspend(region)
                    rawEntries.add(
                        Triple(
                            region.id,
                            region.metadata,
                            status?.completedResourceSize ?: 0L
                        )
                    )
                }
                val summaries = withContext(ioDispatcher) {
                    rawEntries.map { (id, metadataBytes, sizeBytes) ->
                        val meta = decodeMetadata(metadataBytes)
                        DownloadedResortPack(
                            regionId = id,
                            name = meta?.name ?: defaultAreaTitle(0.0, 0.0),
                            downloadedAtEpochMs = meta?.downloadedAtEpochMs ?: 0L,
                            sizeBytes = sizeBytes,
                            centerLat = meta?.centerLat,
                            centerLon = meta?.centerLon
                        )
                    }.sortedByDescending { it.downloadedAtEpochMs }
                }
                _downloadedPacks.value = summaries
                hasLoadedPacksOnce = true
            } finally {
                isRefreshingPacks.set(false)
            }
        }
    }

    fun downloadAreaAround(
        centerLat: Double,
        centerLon: Double,
        areaDisplayName: String? = null
    ) {
        if (_downloadState.value is OfflineDownloadProgressState.Downloading) return

        scope.launch {
            val bbox = buildResortBoundingBox(centerLat = centerLat, centerLon = centerLon)
            val initialTitle = areaDisplayName?.trim()?.takeIf { it.isNotEmpty() }
                ?: defaultAreaTitle(centerLat, centerLon)

            _downloadState.value = OfflineDownloadProgressState.Downloading(
                progressPercent = 5,
                label = initialTitle
            )

            // 1. Kick off Overpass OSM pistes/lifts caching IN PARALLEL (non-blocking, 15 s cap)
            //    so a slow Overpass mirror never delays or stalls map tile downloading.
            val osmJob = launch(ioDispatcher) {
                withTimeoutOrNull(15_000L) {
                    runCatching {
                        val nowMs = System.currentTimeMillis()
                        val osmResult = overpassApiClient.fetchAreaDataset(bbox)
                        val dataset = osmResult.getOrNull()
                        if (dataset != null && dataset.features.isNotEmpty()) {
                            val encodedGeoJson = overpassApiClient.encodeDatasetToGeoJson(dataset)
                            osmAreaCacheRepository.saveCache(
                                OsmAreaCache(
                                    areaKey = bbox.toRoundedAreaKey(),
                                    fetchedAtEpochMs = nowMs,
                                    minLat = bbox.minLat,
                                    maxLat = bbox.maxLat,
                                    minLon = bbox.minLon,
                                    maxLon = bbox.maxLon,
                                    geoJsonPayload = encodedGeoJson
                                )
                            )
                        }
                    }
                }
            }

            // 1b. Pre-fetch AWS Terrarium DEM tiles (zoom 13 & 14) IN PARALLEL so post-session
            //     DEM ground anchoring works 100% offline in alpine valleys.
            val demJob = launch(ioDispatcher) {
                withTimeoutOrNull(20_000L) {
                    runCatching {
                        terrariumDemSampler.prefetchTilesForBoundingBox(bbox)
                    }
                }
            }

            // 2. Register offline style JSON on MapLibre's virtual HTTPS host (MapLibre Native
            //    OfflineDownload uses HTTPFileSource which rejects file:// URLs and stalls!).
            MapLibreInitializer.ensureInitialized(context)
            val activeBaseStyle = MapLibreInitializer.selectedBaseStyle.value
            val styleJson = SkiMapStyleBuilder.buildStyleJson(
                baseStyle = activeBaseStyle,
                skiPmTilesUrl = BuildConfig.SKI_PMTILES_URL,
                includeFairUseRestrictedRasterOverlays = false
            )
            MapLibreInitializer.registerOfflineStyleJson(styleJson)
            withContext(ioDispatcher) {
                runCatching {
                    File(context.filesDir, MapLibreInitializer.OFFLINE_STYLE_FILENAME)
                        .writeText(styleJson, Charsets.UTF_8)
                }
            }

            val manager = obtainOfflineManagerOnMain()
            if (manager == null) {
                osmJob.cancel()
                demJob.cancel()
                _downloadState.value = OfflineDownloadProgressState.Failed()
                return@launch
            }

            val latLngBounds = LatLngBounds.from(
                bbox.maxLat,
                bbox.maxLon,
                bbox.minLat,
                bbox.minLon
            )
            // includeIdeographs = false avoids downloading ~768 unused CJK glyph PBF ranges,
            // making offline resort downloads 10x faster and much smaller.
            val definition = OfflineTilePyramidRegionDefinition(
                MapLibreInitializer.OFFLINE_STYLE_VIRTUAL_URL,
                latLngBounds,
                OFFLINE_MIN_ZOOM,
                OFFLINE_MAX_ZOOM,
                1.0f,
                false
            )
            val metadataBytes = json.encodeToString(
                OfflinePackMetadata.serializer(),
                OfflinePackMetadata(
                    name = initialTitle,
                    downloadedAtEpochMs = System.currentTimeMillis(),
                    centerLat = centerLat,
                    centerLon = centerLon
                )
            ).toByteArray(Charsets.UTF_8)

            _downloadState.value = OfflineDownloadProgressState.Downloading(
                progressPercent = 10,
                label = initialTitle
            )

            manager.createOfflineRegion(
                definition,
                metadataBytes,
                object : OfflineManager.CreateOfflineRegionCallback {
                    override fun onCreate(offlineRegion: OfflineRegion) {
                        var lastCompletedCount = -1L
                        var lastProgressEpochMs = System.currentTimeMillis()
                        var consecutiveTransientErrors = 0
                        var finished = false
                        var watchdogJob: Job? = null

                        fun finishWithFailure(reason: String?) {
                            if (finished) return
                            finished = true
                            watchdogJob?.cancel()
                            offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                            offlineRegion.setObserver(null)
                            _downloadState.value = OfflineDownloadProgressState.Failed(reason)
                            // Delete the partial/broken region so it does not leak orphaned packs
                            // or consume the 12,000-tile offline quota.
                            offlineRegion.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                                override fun onDelete() {
                                    refreshDownloadedPacks(force = true)
                                }

                                override fun onError(error: String) {
                                    refreshDownloadedPacks(force = true)
                                }
                            })
                        }

                        watchdogJob = scope.launch {
                            while (!finished) {
                                delay(5_000L)
                                if (!finished &&
                                    System.currentTimeMillis() - lastProgressEpochMs > DOWNLOAD_STALL_TIMEOUT_MS
                                ) {
                                    finishWithFailure("Download timed out")
                                }
                            }
                        }

                        offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                            override fun onStatusChanged(status: OfflineRegionStatus) {
                                if (finished) return
                                if (status.isComplete) {
                                    finished = true
                                    watchdogJob?.cancel()
                                    offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                    offlineRegion.setObserver(null)
                                    _downloadState.value = OfflineDownloadProgressState.Completed(
                                        label = initialTitle
                                    )
                                    refreshDownloadedPacks(force = true)
                                    return
                                }

                                val required = status.requiredResourceCount
                                val completed = status.completedResourceCount
                                if (completed > lastCompletedCount) {
                                    lastCompletedCount = completed
                                    lastProgressEpochMs = System.currentTimeMillis()
                                    consecutiveTransientErrors = 0
                                }
                                val tilePct = if (required > 0L) {
                                    ((completed.toDouble() / required.toDouble()) * 88.0).toInt()
                                        .coerceIn(0, 88)
                                } else {
                                    5
                                }
                                _downloadState.value = OfflineDownloadProgressState.Downloading(
                                    progressPercent = (10 + tilePct).coerceIn(10, 98),
                                    label = initialTitle
                                )
                            }

                            override fun onError(error: OfflineRegionError) {
                                if (finished) return
                                consecutiveTransientErrors++
                                if (consecutiveTransientErrors >= MAX_CONSECUTIVE_TRANSIENT_ERRORS) {
                                    finishWithFailure(error.message)
                                }
                            }

                            override fun mapboxTileCountLimitExceeded(limit: Long) {
                                finishWithFailure("Tile limit $limit")
                            }
                        })
                        offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    }

                    override fun onError(error: String) {
                        _downloadState.value = OfflineDownloadProgressState.Failed(error)
                    }
                }
            )
        }
    }

    fun deleteOfflinePack(regionId: Long) {
        scope.launch {
            val manager = obtainOfflineManagerOnMain() ?: return@launch
            val regions = listRegionsSuspend(manager)
            val target = regions.firstOrNull { it.id == regionId } ?: return@launch
            suspendCancellableCoroutine { cont ->
                target.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                    override fun onDelete() {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(error: String) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                })
            }
            refreshDownloadedPacks(force = true)
        }
    }

    fun clearTransientDownloadBanner() {
        val curr = _downloadState.value
        if (curr is OfflineDownloadProgressState.Completed ||
            curr is OfflineDownloadProgressState.Failed
        ) {
            _downloadState.value = OfflineDownloadProgressState.Idle
        }
    }

    private fun obtainOfflineManagerOnMain(): OfflineManager? {
        return runCatching {
            MapLibreInitializer.ensureInitialized(context)
            OfflineManager.getInstance(context).also {
                it.setOfflineMapboxTileCountLimit(12_000L)
            }
        }.getOrNull()
    }

    private suspend fun listRegionsSuspend(manager: OfflineManager): List<OfflineRegion> =
        suspendCancellableCoroutine { cont ->
            manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
                override fun onList(offlineRegions: Array<OfflineRegion>?) {
                    if (cont.isActive) {
                        cont.resume(offlineRegions?.toList().orEmpty())
                    }
                }

                override fun onError(error: String) {
                    if (cont.isActive) {
                        cont.resume(emptyList())
                    }
                }
            })
        }

    private suspend fun getRegionStatusSuspend(region: OfflineRegion): OfflineRegionStatus? =
        suspendCancellableCoroutine { cont ->
            region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                override fun onStatus(status: OfflineRegionStatus?) {
                    if (cont.isActive) cont.resume(status)
                }

                override fun onError(error: String?) {
                    if (cont.isActive) cont.resume(null)
                }
            })
        }

    private fun decodeMetadata(bytes: ByteArray?): OfflinePackMetadata? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching {
            json.decodeFromString(
                OfflinePackMetadata.serializer(),
                String(bytes, Charsets.UTF_8)
            )
        }.getOrNull()
    }

    private fun buildResortBoundingBox(centerLat: Double, centerLon: Double): GeoBoundingBox =
        GeoBoundingBox.aroundPoint(
            latitude = centerLat.coerceIn(-80.0, 80.0),
            longitude = centerLon.coerceIn(-179.9, 179.9),
            radiusMeters = RESORT_HALF_SPAN_METERS,
            minCosLat = 0.15,
            maxAbsLat = 85.0,
            maxAbsLon = 179.99
        )

    private fun defaultAreaTitle(lat: Double, lon: Double): String =
        String.format(Locale.US, "Resort %.2f°, %.2f°", lat, lon)

    companion object {
        private const val RESORT_HALF_SPAN_METERS = 3_800.0 // ~7.6 x 7.6 km resort box
        private const val METERS_PER_DEGREE_LAT = 111_194.9266
        private const val OFFLINE_MIN_ZOOM = 11.0
        private const val OFFLINE_MAX_ZOOM = 14.0
        private const val DOWNLOAD_STALL_TIMEOUT_MS = 45_000L
        private const val MAX_CONSECUTIVE_TRANSIENT_ERRORS = 5
    }
}
