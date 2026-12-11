package app.pistelab.android.data.remote.offline

import android.content.Context
import android.net.Uri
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
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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
    val sizeBytes: Long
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

    fun refreshDownloadedPacks() {
        scope.launch {
            val manager = obtainOfflineManagerOnMain() ?: return@launch
            val regions = listRegionsSuspend(manager)
            val summaries = ArrayList<DownloadedResortPack>(regions.size)
            for (region in regions) {
                val meta = decodeMetadata(region.metadata)
                val status = getRegionStatusSuspend(region)
                summaries.add(
                    DownloadedResortPack(
                        regionId = region.id,
                        name = meta?.name ?: defaultAreaTitle(0.0, 0.0),
                        downloadedAtEpochMs = meta?.downloadedAtEpochMs ?: 0L,
                        sizeBytes = status?.completedResourceSize ?: 0L
                    )
                )
            }
            _downloadedPacks.value = summaries.sortedByDescending { it.downloadedAtEpochMs }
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

            // 1. Download & cache Overpass OSM pistes/lifts into Room 30-day cache on IO thread
            val matchedResortTitle = withContext(ioDispatcher) {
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
                    dataset.resortName?.trim()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            }

            val resolvedTitle = matchedResortTitle ?: initialTitle
            _downloadState.value = OfflineDownloadProgressState.Downloading(
                progressPercent = 20,
                label = resolvedTitle
            )

            // 2. Write local MapLibre style JSON file so C++ FileSource receives a valid file:// URL
            //    (excluding fair-use restricted third-party raster overlays like tiles.opensnowmap.org)
            MapLibreInitializer.ensureInitialized(context)
            val activeBaseStyle = MapLibreInitializer.selectedBaseStyle.value
            val styleFileUrl = withContext(ioDispatcher) {
                runCatching {
                    val styleFile = File(context.filesDir, OFFLINE_STYLE_FILENAME)
                    styleFile.writeText(
                        SkiMapStyleBuilder.buildStyleJson(
                            baseStyle = activeBaseStyle,
                            skiPmTilesUrl = "",
                            includeFairUseRestrictedRasterOverlays = false
                        ),
                        Charsets.UTF_8
                    )
                    Uri.fromFile(styleFile).toString()
                }.getOrNull()
            }

            if (styleFileUrl == null) {
                _downloadState.value = OfflineDownloadProgressState.Failed()
                return@launch
            }

            val manager = obtainOfflineManagerOnMain()
            if (manager == null) {
                _downloadState.value = OfflineDownloadProgressState.Failed()
                return@launch
            }

            val latLngBounds = LatLngBounds.from(
                bbox.maxLat,
                bbox.maxLon,
                bbox.minLat,
                bbox.minLon
            )
            val definition = OfflineTilePyramidRegionDefinition(
                styleFileUrl,
                latLngBounds,
                OFFLINE_MIN_ZOOM,
                OFFLINE_MAX_ZOOM,
                1.0f
            )
            val metadataBytes = json.encodeToString(
                OfflinePackMetadata.serializer(),
                OfflinePackMetadata(
                    name = resolvedTitle,
                    downloadedAtEpochMs = System.currentTimeMillis(),
                    centerLat = centerLat,
                    centerLon = centerLon
                )
            ).toByteArray(Charsets.UTF_8)

            manager.createOfflineRegion(
                definition,
                metadataBytes,
                object : OfflineManager.CreateOfflineRegionCallback {
                    override fun onCreate(offlineRegion: OfflineRegion) {
                        offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                            override fun onStatusChanged(status: OfflineRegionStatus) {
                                if (status.isComplete) {
                                    offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                    offlineRegion.setObserver(null)
                                    _downloadState.value = OfflineDownloadProgressState.Completed(
                                        label = resolvedTitle
                                    )
                                    refreshDownloadedPacks()
                                    return
                                }

                                val required = status.requiredResourceCount
                                val completed = status.completedResourceCount
                                val tilePct = if (required > 0L) {
                                    ((completed.toDouble() / required.toDouble()) * 80.0).toInt()
                                        .coerceIn(0, 79)
                                } else {
                                    10
                                }
                                _downloadState.value = OfflineDownloadProgressState.Downloading(
                                    progressPercent = (20 + tilePct).coerceIn(20, 99),
                                    label = resolvedTitle
                                )
                            }

                            override fun onError(error: OfflineRegionError) {
                                offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                offlineRegion.setObserver(null)
                                _downloadState.value = OfflineDownloadProgressState.Failed(error.message)
                            }

                            override fun mapboxTileCountLimitExceeded(limit: Long) {
                                offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                offlineRegion.setObserver(null)
                                _downloadState.value = OfflineDownloadProgressState.Failed("Tile limit $limit")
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
            refreshDownloadedPacks()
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

    private fun buildResortBoundingBox(centerLat: Double, centerLon: Double): GeoBoundingBox {
        val safeLat = centerLat.coerceIn(-80.0, 80.0)
        val safeLon = centerLon.coerceIn(-179.9, 179.9)
        val deltaLat = RESORT_HALF_SPAN_METERS / METERS_PER_DEGREE_LAT
        val lonCos = cos(Math.toRadians(safeLat)).coerceAtLeast(0.15)
        val deltaLon = RESORT_HALF_SPAN_METERS / (METERS_PER_DEGREE_LAT * lonCos)

        val southWest = LatLng((safeLat - deltaLat).coerceIn(-85.0, 85.0), (safeLon - deltaLon).coerceIn(-179.99, 179.99))
        val northEast = LatLng((safeLat + deltaLat).coerceIn(-85.0, 85.0), (safeLon + deltaLon).coerceIn(-179.99, 179.99))
        return GeoBoundingBox(
            minLat = southWest.latitude,
            maxLat = northEast.latitude,
            minLon = southWest.longitude,
            maxLon = northEast.longitude
        )
    }

    private fun defaultAreaTitle(lat: Double, lon: Double): String =
        String.format(Locale.US, "Resort %.2f°, %.2f°", lat, lon)

    companion object {
        private const val OFFLINE_STYLE_FILENAME = "pistelab_offline_ski_style.json"
        private const val RESORT_HALF_SPAN_METERS = 3_800.0 // ~7.6 x 7.6 km resort box
        private const val METERS_PER_DEGREE_LAT = 111_194.9266
        private const val OFFLINE_MIN_ZOOM = 11.0
        private const val OFFLINE_MAX_ZOOM = 15.0
    }
}
