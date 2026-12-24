package app.pistelab.android.ui.map

import android.annotation.SuppressLint
import android.graphics.RectF
import android.text.format.DateFormat
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.data.remote.status.LiveStatusPreferences
import app.pistelab.android.data.remote.status.LiveStatusPreferencesRepository
import app.pistelab.android.data.remote.status.ResortLiveStatusRepository
import app.pistelab.android.data.remote.weather.PrecipitationRadarRepository
import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.status.LiftQueueAnalyzer
import app.pistelab.android.domain.status.MatchedOsmStatusFeature
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.weather.PrecipitationRadarTimeline
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SkiMapDependenciesEntryPoint {
    fun osmAreaCacheRepository(): OsmAreaCacheRepository
    fun userPreferencesRepository(): UserPreferencesRepository
    fun resortLiveStatusRepository(): ResortLiveStatusRepository
    fun liveStatusPreferencesRepository(): LiveStatusPreferencesRepository
    fun precipitationRadarRepository(): PrecipitationRadarRepository
}

@Immutable
data class MapAnnotationPin(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val accentHex: String = "#FFB300",
    val isMeetupPin: Boolean = false,
    val secondaryLabel: String? = null
)

/**
 * Interactive Bento ski map card used in `TrimSessionScreen` and compact map sections, supporting
 * OpenFreeMap winter vector styles, AWS Terrarium 3D hillshade, `2D / 3D` pitch toggle, Tap-to-Inspect
 * pistes & lifts, speed-gradient `SKIING` polylines, dashed `LIFT` polylines, and `ⓘ` attribution.
 */
@Composable
fun SkiMapCard(
    allPoints: List<TrackPoint>,
    segments: List<SessionSegment>,
    referenceMaxSpeedMps: Float,
    hideLifts: Boolean,
    onToggleHideLifts: () -> Unit,
    modifier: Modifier = Modifier,
    mapHeight: Dp = 280.dp,
    highlightedSegmentId: String? = null,
    highlightedSegmentIds: Set<String> = emptySet(),
    highlightedRunNumber: Int? = null,
    onClearHighlightedRun: (() -> Unit)? = null,
    trimPreviewWindow: TrimPreviewWindow? = null,
    showLegend: Boolean = true,
    enableFullscreen: Boolean = true
) {
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var isFullscreenOpen by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(mapHeight)
                    .clip(
                        if (showLegend) {
                            RoundedCornerShape(
                                topStart = PisteLabDimens.BentoCardCornerRadius,
                                topEnd = PisteLabDimens.BentoCardCornerRadius
                            )
                        } else {
                            RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius)
                        }
                    )
            ) {
                if (allPoints.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.map_empty_no_coordinates),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    SkiMapView(
                        allPoints = allPoints,
                        segments = segments,
                        referenceMaxSpeedMps = referenceMaxSpeedMps,
                        hideLifts = hideLifts,
                        highlightedSegmentId = highlightedSegmentId,
                        highlightedSegmentIds = highlightedSegmentIds,
                        trimPreviewWindow = trimPreviewWindow,
                        recenterTrigger = recenterTrigger,
                        modifier = Modifier.fillMaxSize()
                    )

                    if ((highlightedSegmentId != null || highlightedSegmentIds.isNotEmpty()) &&
                        highlightedRunNumber != null &&
                        onClearHighlightedRun != null
                    ) {
                        HighlightedRunPill(
                            runNumber = highlightedRunNumber,
                            onClear = onClearHighlightedRun,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        )
                    }

                    // Bottom-start discreet map attribution badge (ⓘ)
                    MapAttributionButton(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )

                    // Compact vertical floating circular controls on right edge
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FloatingMapCircleButton(
                            icon = if (hideLifts) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = stringResource(R.string.map_action_hide_lifts),
                            isActive = hideLifts,
                            onClick = onToggleHideLifts
                        )
                        MapBasemapPickerButton()
                        FloatingMapCircleButton(
                            icon = Icons.Outlined.CenterFocusStrong,
                            contentDescription = stringResource(R.string.map_action_center_route),
                            onClick = {
                                onClearHighlightedRun?.invoke()
                                recenterTrigger += 1
                            }
                        )
                        if (enableFullscreen) {
                            FloatingMapCircleButton(
                                icon = Icons.Outlined.Fullscreen,
                                contentDescription = stringResource(R.string.map_action_fullscreen),
                                onClick = { isFullscreenOpen = true }
                            )
                        }
                    }
                }
            }

            if (showLegend) {
                SkiMapLegendBar()
            }
        }
    }

    if (isFullscreenOpen) {
        SkiMapFullscreenDialog(
            allPoints = allPoints,
            segments = segments,
            referenceMaxSpeedMps = referenceMaxSpeedMps,
            hideLifts = hideLifts,
            onToggleHideLifts = onToggleHideLifts,
            highlightedSegmentId = highlightedSegmentId,
            highlightedSegmentIds = highlightedSegmentIds,
            highlightedRunNumber = highlightedRunNumber,
            onClearHighlightedRun = onClearHighlightedRun,
            trimPreviewWindow = trimPreviewWindow,
            onDismiss = { isFullscreenOpen = false }
        )
    }
}

/**
 * Full-screen interactive MapLibre dialog preserving lift visibility, `2D / 3D` pitch toggle,
 * basemap picker, route centering / live follow-me, speed-gradient legend, Tap-to-Inspect, and `ⓘ` attribution.
 */
@Composable
fun SkiMapFullscreenDialog(
    allPoints: List<TrackPoint>,
    segments: List<SessionSegment>,
    referenceMaxSpeedMps: Float,
    hideLifts: Boolean,
    onToggleHideLifts: (() -> Unit)?,
    onDismiss: () -> Unit,
    highlightedSegmentId: String? = null,
    highlightedSegmentIds: Set<String> = emptySet(),
    highlightedRunNumber: Int? = null,
    onClearHighlightedRun: (() -> Unit)? = null,
    trimPreviewWindow: TrimPreviewWindow? = null,
    liveUserLocation: LiveUserLocationMarker? = null,
    replayCursor: ReplayCursorPoint? = null,
    annotationPins: List<MapAnnotationPin> = emptyList(),
    focusCoordinate: Pair<Double, Double>? = null,
    focusTrigger: Int = 0,
    includeFinishMarker: Boolean = true,
    initialFollowUser: Boolean = false,
    onMapTapCoordinate: ((Double, Double) -> Unit)? = null
) {
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var isFollowingUser by remember { mutableStateOf(initialFollowUser) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OledBlack)
        ) {
            SkiMapView(
                allPoints = allPoints,
                segments = segments,
                referenceMaxSpeedMps = referenceMaxSpeedMps,
                hideLifts = hideLifts,
                highlightedSegmentId = highlightedSegmentId,
                highlightedSegmentIds = highlightedSegmentIds,
                trimPreviewWindow = trimPreviewWindow,
                recenterTrigger = recenterTrigger,
                liveUserLocation = liveUserLocation,
                replayCursor = replayCursor,
                annotationPins = annotationPins,
                focusCoordinate = focusCoordinate,
                focusTrigger = focusTrigger,
                includeFinishMarker = includeFinishMarker,
                followUserLocation = isFollowingUser,
                onUserMapGesture = {
                    if (isFollowingUser) {
                        isFollowingUser = false
                    }
                },
                onMapTapCoordinate = onMapTapCoordinate,
                modifier = Modifier.fillMaxSize()
            )

            // Top-start: highlighted run chip if active
            if ((highlightedSegmentId != null || highlightedSegmentIds.isNotEmpty()) &&
                highlightedRunNumber != null &&
                onClearHighlightedRun != null
            ) {
                HighlightedRunPill(
                    runNumber = highlightedRunNumber,
                    onClear = onClearHighlightedRun,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(14.dp)
                )
            }

            // Top-end: Close fullscreen button
            FloatingMapCircleButton(
                icon = Icons.Outlined.FullscreenExit,
                contentDescription = stringResource(R.string.map_action_exit_fullscreen),
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(14.dp)
            )

            // Right-edge floating action column (including 2D / 3D pitch toggle)
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onToggleHideLifts != null) {
                    FloatingMapCircleButton(
                        icon = if (hideLifts) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(R.string.map_action_hide_lifts),
                        isActive = hideLifts,
                        onClick = onToggleHideLifts
                    )
                }

                MapBasemapPickerButton()

                if (liveUserLocation != null) {
                    FloatingMapCircleButton(
                        icon = if (isFollowingUser) Icons.Outlined.GpsFixed else Icons.Outlined.GpsNotFixed,
                        contentDescription = stringResource(R.string.map_action_follow_me),
                        isActive = isFollowingUser,
                        onClick = {
                            isFollowingUser = true
                            recenterTrigger += 1
                        }
                    )
                } else {
                    FloatingMapCircleButton(
                        icon = Icons.Outlined.CenterFocusStrong,
                        contentDescription = stringResource(R.string.map_action_center_route),
                        onClick = {
                            onClearHighlightedRun?.invoke()
                            recenterTrigger += 1
                        }
                    )
                }
            }

            // Bottom-start compact overlay legend + discreet attribution icon (ⓘ)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 14.dp, bottom = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SkiMapOverlayLegendPill()
                MapAttributionButton()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("ClickableViewAccessibility")
@Composable
fun SkiMapView(
    allPoints: List<TrackPoint>,
    segments: List<SessionSegment>,
    referenceMaxSpeedMps: Float,
    hideLifts: Boolean,
    modifier: Modifier = Modifier,
    highlightedSegmentId: String? = null,
    highlightedSegmentIds: Set<String> = emptySet(),
    trimPreviewWindow: TrimPreviewWindow? = null,
    recenterTrigger: Int = 0,
    liveUserLocation: LiveUserLocationMarker? = null,
    replayCursor: ReplayCursorPoint? = null,
    annotationPins: List<MapAnnotationPin> = emptyList(),
    focusCoordinate: Pair<Double, Double>? = null,
    focusTrigger: Int = 0,
    includeFinishMarker: Boolean = true,
    followUserLocation: Boolean = false,
    onUserMapGesture: (() -> Unit)? = null,
    onCameraCenterChanged: ((Double, Double) -> Unit)? = null,
    onMapTapCoordinate: ((Double, Double) -> Unit)? = null,
    completedPisteFeatureIds: Set<String> = emptySet(),
    completionPisteFeatures: List<OsmFeature> = emptyList(),
    liveStatusFeatures: List<MatchedOsmStatusFeature>? = null,
    liveStatusSnapshot: ResortLiveStatusSnapshot? = null,
    cameraBoundsCoordinates: List<GeoCoordinate> = emptyList()
) {
    if (LocalInspectionMode.current) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.tracking_mode_map),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    // Defer native MapLibre MapView + EGL surface creation by 2 frames so back-navigation
    // gestures and bottom-bar tab switches paint and commit before MapLibre allocates EGL.
    var isMapReadyToMount by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        isMapReadyToMount = true
    }
    if (!isMapReadyToMount) {
        Box(modifier = modifier.background(SurfaceCard))
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val cameraPaddingPx = remember(density) { with(density) { 48.dp.roundToPx() } }
    val dragSlopPx = remember(density) { with(density) { 18.dp.toPx() } }
    val tapQueryRadiusPx = remember(density) { with(density) { 14.dp.toPx() } }

    remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        true
    }
    val selectedBaseStyle by MapLibreInitializer.selectedBaseStyle.collectAsStateWithLifecycle()
    val is3dPitchEnabled by MapLibreInitializer.is3dPitchEnabled.collectAsStateWithLifecycle()

    val entryPoint = remember(context) {
        runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                SkiMapDependenciesEntryPoint::class.java
            )
        }.getOrNull()
    }
    val userPreferencesFlow = remember(entryPoint) {
        entryPoint?.userPreferencesRepository()?.userPreferences ?: flowOf(UserPreferences())
    }
    val userPreferences by userPreferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())

    val validOsmCachesFlow = remember(entryPoint) {
        entryPoint?.osmAreaCacheRepository()?.observeValidCaches(System.currentTimeMillis())
            ?: flowOf(emptyList<OsmAreaCache>())
    }
    val validOsmCaches by validOsmCachesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val liveStatusPrefsFlow = remember(entryPoint) {
        entryPoint?.liveStatusPreferencesRepository()?.preferences ?: flowOf(LiveStatusPreferences())
    }
    val liveStatusPrefs by liveStatusPrefsFlow.collectAsStateWithLifecycle(initialValue = LiveStatusPreferences())

    val repoLiveStatusFeaturesFlow = remember(entryPoint) {
        entryPoint?.resortLiveStatusRepository()?.matchedStatusFeatures
            ?: flowOf(emptyList<MatchedOsmStatusFeature>())
    }
    val repoLiveStatusFeatures by repoLiveStatusFeaturesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val repoLiveStatusSnapshotFlow = remember(entryPoint) {
        entryPoint?.resortLiveStatusRepository()?.latestSnapshot
            ?: flowOf<ResortLiveStatusSnapshot?>(null)
    }
    val repoLiveStatusSnapshot by repoLiveStatusSnapshotFlow.collectAsStateWithLifecycle(initialValue = null)

    val refCoord = remember(allPoints.firstOrNull(), liveUserLocation) {
        val pt = allPoints.firstOrNull()
        when {
            pt != null -> pt.latitude to pt.longitude
            liveUserLocation != null -> liveUserLocation.latitude to liveUserLocation.longitude
            else -> null
        }
    }
    var cameraIdleCoord by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val activeMapCoord = remember(cameraIdleCoord, refCoord, cameraBoundsCoordinates.firstOrNull()) {
        cameraIdleCoord
            ?: refCoord
            ?: cameraBoundsCoordinates.firstOrNull()?.let { it.latitude to it.longitude }
    }
    val isRepoSnapshotRelevant = remember(repoLiveStatusSnapshot, activeMapCoord) {
        isLiveStatusSnapshotRelevantForCoordinate(
            snapshot = repoLiveStatusSnapshot,
            mapCoordinate = activeMapCoord
        )
    }
    val effectiveLiveStatusFeatures = remember(
        liveStatusFeatures,
        repoLiveStatusFeatures,
        liveStatusPrefs.showStatusOverlayOnMap,
        userPreferences.showLiftStatus,
        userPreferences.showPisteStatus,
        isRepoSnapshotRelevant
    ) {
        val raw = when {
            liveStatusFeatures != null -> liveStatusFeatures
            !liveStatusPrefs.showStatusOverlayOnMap -> emptyList()
            !isRepoSnapshotRelevant -> emptyList()
            else -> repoLiveStatusFeatures
        }
        raw.filter { item ->
            when (item.osmFeature.kind) {
                OsmFeatureKind.AERIALWAY -> userPreferences.showLiftStatus
                OsmFeatureKind.PISTE -> userPreferences.showPisteStatus
            }
        }
    }
    val effectiveLiveStatusSnapshot = remember(
        liveStatusSnapshot,
        repoLiveStatusSnapshot,
        isRepoSnapshotRelevant,
        userPreferences.showLiftStatus,
        userPreferences.showPisteStatus
    ) {
        val base = liveStatusSnapshot ?: repoLiveStatusSnapshot?.takeIf { isRepoSnapshotRelevant }
        if (base == null || (!userPreferences.showLiftStatus && !userPreferences.showPisteStatus)) {
            null
        } else if (userPreferences.showLiftStatus && userPreferences.showPisteStatus) {
            base
        } else {
            base.copy(
                facilities = base.facilities.filter { facility ->
                    when (facility.kind) {
                        OsmFeatureKind.AERIALWAY -> userPreferences.showLiftStatus
                        OsmFeatureKind.PISTE -> userPreferences.showPisteStatus
                    }
                }
            )
        }
    }

    // Automatic raster fallback if OpenFreeMap vector TileJSON cannot load (e.g. offline cold start)
    var vectorFallbackOverride by remember { mutableStateOf<SkiMapBaseStyle?>(null) }
    LaunchedEffect(selectedBaseStyle) {
        vectorFallbackOverride = null
    }
    val effectiveBaseStyle = vectorFallbackOverride ?: selectedBaseStyle

    val autoLivePresetId = remember(activeMapCoord) {
        activeMapCoord?.let { (lat, lon) ->
            RegionalResortCatalog.matchPreset(latitude = lat, longitude = lon)
                ?.takeIf { it.liveFeedTarget != null }
                ?.id
        }
    }
    LaunchedEffect(
        autoLivePresetId,
        liveStatusPrefs.showStatusOverlayOnMap,
        userPreferences.showLiftStatus,
        userPreferences.showPisteStatus,
        validOsmCaches.size
    ) {
        val preset = RegionalResortCatalog.findById(autoLivePresetId) ?: return@LaunchedEffect
        if (!liveStatusPrefs.showStatusOverlayOnMap) return@LaunchedEffect
        if (!userPreferences.showLiftStatus && !userPreferences.showPisteStatus) return@LaunchedEffect
        runCatching {
            entryPoint?.resortLiveStatusRepository()?.getLiveStatus(
                resortName = preset.name,
                latitude = preset.latitude,
                longitude = preset.longitude,
                forceRefresh = false,
                publishToMapOverlay = true
            )
        }
    }
    val resolvedPisteScheme = remember(userPreferences.pisteColorScheme, refCoord) {
        PisteDifficultyMapper.resolveColorScheme(
            preference = userPreferences.pisteColorScheme,
            latitude = refCoord?.first,
            longitude = refCoord?.second
        )
    }

    val currentGestureCallback = remember { mutableStateOf(onUserMapGesture) }
    currentGestureCallback.value = onUserMapGesture
    val currentCameraCenterCallback = remember { mutableStateOf(onCameraCenterChanged) }
    currentCameraCenterCallback.value = onCameraCenterChanged
    val currentMapTapCallback = remember { mutableStateOf(onMapTapCoordinate) }
    currentMapTapCallback.value = onMapTapCoordinate
    val currentSegmentsRef = remember { mutableStateOf(segments) }
    currentSegmentsRef.value = segments
    val currentPrefsRef = remember { mutableStateOf(userPreferences) }
    currentPrefsRef.value = userPreferences
    val currentLiveStatusFeaturesRef = remember { mutableStateOf(effectiveLiveStatusFeatures) }
    currentLiveStatusFeaturesRef.value = effectiveLiveStatusFeatures
    val currentLiveStatusSnapshotRef = remember { mutableStateOf(effectiveLiveStatusSnapshot) }
    currentLiveStatusSnapshotRef.value = effectiveLiveStatusSnapshot

    var inspectedFeature by remember { mutableStateOf<InspectedSkiFeature?>(null) }

    val lifecycleHolder = remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        var touchDownX = 0f
        var touchDownY = 0f
        var dragReported = false

        val mapOptions = MapLibreMapOptions.createFromAttributes(context, null)
            .textureMode(true)

        MapViewLifecycleHolder(
            MapView(context, mapOptions).apply {
                onCreate(null)
                setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            touchDownX = event.x
                            touchDownY = event.y
                            dragReported = false
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                            if (!dragReported) {
                                dragReported = true
                                currentGestureCallback.value?.invoke()
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                            if (!dragReported &&
                                (abs(event.x - touchDownX) > dragSlopPx ||
                                    abs(event.y - touchDownY) > dragSlopPx)
                            ) {
                                dragReported = true
                                currentGestureCallback.value?.invoke()
                            }
                        }
                        MotionEvent.ACTION_UP,
                        MotionEvent.ACTION_CANCEL -> {
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    false
                }
            }
        )
    }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReadyEpoch by remember { mutableIntStateOf(0) }
    var appliedStyleSignature by remember { mutableStateOf<String?>(null) }
    var initialCameraFitted by remember { mutableStateOf(false) }
    var lastAppliedHighlightIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var lastAppliedRecenter by remember { mutableIntStateOf(0) }
    var lastApplied3dPitch by remember { mutableStateOf<Boolean?>(null) }

    val currentEffectiveBaseStyle by rememberUpdatedState(effectiveBaseStyle)
    val currentFallbackOverride by rememberUpdatedState(vectorFallbackOverride)

    DisposableEffect(lifecycleOwner, lifecycleHolder) {
        val failListener = MapView.OnDidFailLoadingMapListener {
            val baseStyle = currentEffectiveBaseStyle
            if (baseStyle.isVectorStyle && currentFallbackOverride == null) {
                vectorFallbackOverride = baseStyle.rasterFallback()
            }
        }
        lifecycleHolder.mapView.addOnDidFailLoadingMapListener(failListener)

        val observer = LifecycleEventObserver { _, event ->
            lifecycleHolder.dispatch(event)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        lifecycleHolder.syncToCurrentState(lifecycleOwner.lifecycle.currentState)

        onDispose {
            lifecycleHolder.mapView.removeOnDidFailLoadingMapListener(failListener)
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapLibreMap = null
            lifecycleHolder.destroy()
        }
    }

    val effectiveHighlightIds = remember(highlightedSegmentId, highlightedSegmentIds) {
        when {
            highlightedSegmentIds.isNotEmpty() -> highlightedSegmentIds
            highlightedSegmentId != null -> setOf(highlightedSegmentId)
            else -> emptySet()
        }
    }

    // Build GeoJSON track layers off the main thread
    var builtLayers by remember { mutableStateOf<BuiltSkiMapLayers?>(null) }
    LaunchedEffect(
        allPoints,
        segments,
        referenceMaxSpeedMps,
        effectiveHighlightIds,
        trimPreviewWindow,
        includeFinishMarker
    ) {
        builtLayers = withContext(Dispatchers.Default) {
            SkiMapTrackBuilder.build(
                allPoints = allPoints,
                segments = segments,
                referenceMaxSpeedMps = referenceMaxSpeedMps,
                highlightedSegmentIds = effectiveHighlightIds,
                trimPreviewWindow = trimPreviewWindow,
                includeFinishMarker = includeFinishMarker
            )
        }
    }

    // Build local interactive OSM GeoJSON ski pistes & lifts off the main thread, with an
    // in-memory cache so returning from Weather / History / Settings never re-parses GeoJSON.
    var localOsmOverlays by remember { mutableStateOf<LocalOsmOverlayCollections?>(null) }
    LaunchedEffect(validOsmCaches, resolvedPisteScheme, effectiveBaseStyle.isDarkTheme) {
        if (BuildConfig.SKI_PMTILES_URL.isNotBlank() || validOsmCaches.isEmpty()) {
            localOsmOverlays = null
            return@LaunchedEffect
        }
        val cacheSignature = SkiMapOverlayMemoryCache.buildLocalOsmSignature(
            caches = validOsmCaches,
            resolvedScheme = resolvedPisteScheme,
            isDarkMap = effectiveBaseStyle.isDarkTheme
        )
        SkiMapOverlayMemoryCache.getLocalOsmOverlays(cacheSignature)?.let { cached ->
            localOsmOverlays = cached
            return@LaunchedEffect
        }
        val payloads = validOsmCaches.map { it.geoJsonPayload }
        val built = withContext(Dispatchers.Default) {
            SkiFeatureInspector.buildLocalOsmOverlayCollections(
                cachedGeoJsonPayloads = payloads,
                resolvedScheme = resolvedPisteScheme,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
        }
        SkiMapOverlayMemoryCache.putLocalOsmOverlays(cacheSignature, built)
        localOsmOverlays = built
    }

    // Build Resort Explorer completion highlight layers off main thread (constant-paint separate layers)
    var completionOverlays by remember { mutableStateOf<PisteCompletionOverlayCollections?>(null) }
    LaunchedEffect(completedPisteFeatureIds, completionPisteFeatures, validOsmCaches) {
        if (completedPisteFeatureIds.isEmpty() && completionPisteFeatures.isEmpty()) {
            completionOverlays = null
            return@LaunchedEffect
        }
        val payloads = validOsmCaches.map { it.geoJsonPayload }
        completionOverlays = withContext(Dispatchers.Default) {
            SkiFeatureInspector.buildPisteCompletionOverlayCollections(
                completedPisteFeatureIds = completedPisteFeatureIds,
                cachedGeoJsonPayloads = payloads,
                explicitPisteFeatures = completionPisteFeatures
            )
        }
    }

    // Build 3-layer live operational status collections (OPEN / WIND_HOLD / CLOSED) off main thread
    var liveStatusOverlays by remember { mutableStateOf<LiveStatusOverlayCollections?>(null) }
    LaunchedEffect(effectiveLiveStatusFeatures) {
        if (effectiveLiveStatusFeatures.isEmpty()) {
            liveStatusOverlays = null
            return@LaunchedEffect
        }
        liveStatusOverlays = withContext(Dispatchers.Default) {
            SkiFeatureInspector.buildLiveStatusOverlayCollections(effectiveLiveStatusFeatures)
        }
    }

    // Acquire MapLibreMap instance once, enabling 2-finger rotate + tilt gestures & Tap-to-Inspect
    LaunchedEffect(lifecycleHolder) {
        lifecycleHolder.mapView.getMapAsync { map ->
            map.uiSettings.apply {
                isCompassEnabled = true
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
                isLogoEnabled = false
                isAttributionEnabled = false
            }
            map.addOnCameraIdleListener {
                val target = map.cameraPosition.target
                if (target != null && target.latitude.isFinite() && target.longitude.isFinite()) {
                    cameraIdleCoord = target.latitude to target.longitude
                    currentCameraCenterCallback.value?.invoke(target.latitude, target.longitude)
                }
            }
            map.addOnMapClickListener { latLng ->
                val mapTapCallback = currentMapTapCallback.value
                if (mapTapCallback != null) {
                    mapTapCallback(latLng.latitude, latLng.longitude)
                    return@addOnMapClickListener true
                }
                val activeStyle = map.style ?: return@addOnMapClickListener false
                val screenPt = map.projection.toScreenLocation(latLng)
                val queryBox = RectF(
                    screenPt.x - tapQueryRadiusPx,
                    screenPt.y - tapQueryRadiusPx,
                    screenPt.x + tapQueryRadiusPx,
                    screenPt.y + tapQueryRadiusPx
                )

                val matchedPair = queryTopSkiFeature(
                    map = map,
                    style = activeStyle,
                    tapBox = queryBox
                ) ?: return@addOnMapClickListener false

                val prefs = currentPrefsRef.value
                val inspected = SkiFeatureInspector.inspectFeature(
                    feature = matchedPair.first,
                    layerIdHint = matchedPair.second,
                    segments = currentSegmentsRef.value,
                    pisteColorScheme = prefs.pisteColorScheme,
                    measurementSystem = prefs.measurementSystem,
                    referenceLatitude = latLng.latitude,
                    referenceLongitude = latLng.longitude,
                    liveStatusSnapshot = currentLiveStatusSnapshotRef.value,
                    matchedStatusFeatures = currentLiveStatusFeaturesRef.value
                )
                if (inspected != null) {
                    inspectedFeature = inspected
                    true
                } else {
                    false
                }
            }
            mapLibreMap = map
        }
    }

    // Load or switch vector / raster basemap style (cached off-main-thread JSON)
    LaunchedEffect(mapLibreMap, effectiveBaseStyle, resolvedPisteScheme) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val signature = "${effectiveBaseStyle.name}|${resolvedPisteScheme.name}"
        if (appliedStyleSignature == signature) return@LaunchedEffect
        appliedStyleSignature = signature

        val styleJson = SkiMapOverlayMemoryCache.getOrBuildStyleJson(signature) {
            withContext(Dispatchers.Default) {
                SkiMapStyleBuilder.buildStyleJson(
                    baseStyle = effectiveBaseStyle,
                    resolvedPisteScheme = resolvedPisteScheme
                )
            }
        }
        map.setStyle(Style.Builder().fromJson(styleJson)) { loadedStyle ->
            ensureOverlayLayersInstalled(
                style = loadedStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            styleReadyEpoch += 1
        }
    }

    // Smoothly animate 2D (0°) <-> 3D (52°) camera pitch toggle
    LaunchedEffect(mapLibreMap, styleReadyEpoch, is3dPitchEnabled) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val prev = lastApplied3dPitch
        lastApplied3dPitch = is3dPitchEnabled
        val targetTilt = if (is3dPitchEnabled) PITCH_3D_DEGREES else PITCH_2D_DEGREES
        if (abs(map.cameraPosition.tilt - targetTilt) < 0.5) return@LaunchedEffect

        val updatedPos = CameraPosition.Builder(map.cameraPosition)
            .tilt(targetTilt)
            .build()
        val update = CameraUpdateFactory.newCameraPosition(updatedPos)
        lifecycleHolder.mapView.post {
            runCatching {
                if (prev != null) {
                    map.easeCamera(update, 420)
                } else {
                    map.moveCamera(update)
                }
            }
        }
    }

    // Push cached local interactive OSM pistes & lifts strictly below user GPS track layers
    var hadLocalOsmApplied by remember { mutableStateOf(false) }
    LaunchedEffect(mapLibreMap, styleReadyEpoch, localOsmOverlays, effectiveBaseStyle.isDarkTheme) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val overlays = localOsmOverlays
        if (overlays == null && !hadLocalOsmApplied) return@LaunchedEffect
        hadLocalOsmApplied = overlays != null

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LOCAL_OSM_RUNS)
                ?.setGeoJson(overlays?.runsCollection ?: EMPTY_FEATURE_COLLECTION)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LOCAL_OSM_LIFTS)
                ?.setGeoJson(overlays?.liftsCollection ?: EMPTY_FEATURE_COLLECTION)
        }
    }

    // Push Resort Explorer completed vs unskied piste overlay layers (constant-paint separate sources)
    var hadCompletionApplied by remember { mutableStateOf(false) }
    LaunchedEffect(mapLibreMap, styleReadyEpoch, completionOverlays) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val overlays = completionOverlays
        if (overlays == null && !hadCompletionApplied) return@LaunchedEffect
        hadCompletionApplied = overlays != null

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_COMPLETION_UNSKIED)
                ?.setGeoJson(overlays?.unskiedCollection ?: EMPTY_FEATURE_COLLECTION)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_COMPLETION_DONE)
                ?.setGeoJson(overlays?.completedCollection ?: EMPTY_FEATURE_COLLECTION)
        }
    }

    // Push 3-layer Live Operational Status overlay (OPEN / WIND_HOLD / CLOSED) strictly below user tracks
    var hadLiveStatusApplied by remember { mutableStateOf(false) }
    LaunchedEffect(mapLibreMap, styleReadyEpoch, liveStatusOverlays) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val overlays = liveStatusOverlays
        if (overlays == null && !hadLiveStatusApplied) return@LaunchedEffect
        hadLiveStatusApplied = overlays != null

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_STATUS_OPEN)
                ?.setGeoJson(overlays?.openCollection ?: EMPTY_FEATURE_COLLECTION)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_STATUS_WIND_HOLD)
                ?.setGeoJson(overlays?.windHoldCollection ?: EMPTY_FEATURE_COLLECTION)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_STATUS_CLOSED)
                ?.setGeoJson(overlays?.closedCollection ?: EMPTY_FEATURE_COLLECTION)
        }
    }

    // Push Live Lift Queue Wait Badges at each open matched lift's bottom station (minZoom 12.0)
    var hadQueueBadgesApplied by remember { mutableStateOf(false) }
    LaunchedEffect(
        mapLibreMap,
        styleReadyEpoch,
        effectiveLiveStatusFeatures,
        liveStatusPrefs.showStatusOverlayOnMap,
        userPreferences.showLiftStatus
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val showQueueBadges = liveStatusPrefs.showStatusOverlayOnMap && userPreferences.showLiftStatus
        val badges = if (showQueueBadges && effectiveLiveStatusFeatures.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                LiftQueueAnalyzer.extractMapBadges(effectiveLiveStatusFeatures)
            }
        } else {
            emptyList()
        }
        if (badges.isEmpty() && !hadQueueBadgesApplied) return@LaunchedEffect
        hadQueueBadgesApplied = badges.isNotEmpty()

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            if (badges.isEmpty()) {
                activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LIFT_QUEUE_BADGES)
                    ?.setGeoJson(EMPTY_FEATURE_COLLECTION)
                return@getStyle
            }
            val features = badges.map { badge ->
                val iconId = "pistelab-queue-${badge.severity.name}-${badge.compactLabel}"
                if (activeStyle.getImage(iconId) == null) {
                    activeStyle.addImage(
                        iconId,
                        SkiMapOverlayMemoryCache.getOrCreateLiftQueueBadgeBitmap(
                            label = badge.compactLabel,
                            severity = badge.severity
                        )
                    )
                }
                Feature.fromGeometry(Point.fromLngLat(badge.longitude, badge.latitude)).apply {
                    addStringProperty(PROP_QUEUE_ICON_ID, iconId)
                }
            }
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LIFT_QUEUE_BADGES)
                ?.setGeoJson(FeatureCollection.fromFeatures(features))
        }
    }

    // Animated Precipitation Radar Overlay (RainViewer, OFF by default, respects showWeatherInfo)
    val isRadarEnabled by MapLibreInitializer.radarOverlayEnabled.collectAsStateWithLifecycle()
    var isRadarPlaying by rememberSaveable { mutableStateOf(true) }
    var isRadarLoading by remember { mutableStateOf(false) }
    var radarLoadFailed by remember { mutableStateOf(false) }
    var radarTimeline by remember { mutableStateOf<PrecipitationRadarTimeline?>(null) }
    var radarFrameIndex by remember { mutableIntStateOf(0) }
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    LaunchedEffect(userPreferences.showWeatherInfo, isRadarEnabled) {
        if (!userPreferences.showWeatherInfo && isRadarEnabled) {
            MapLibreInitializer.setRadarOverlayEnabled(false)
        }
    }

    LaunchedEffect(isRadarEnabled, userPreferences.showWeatherInfo, entryPoint) {
        if (!isRadarEnabled || !userPreferences.showWeatherInfo) return@LaunchedEffect
        val repo = entryPoint?.precipitationRadarRepository() ?: return@LaunchedEffect
        isRadarLoading = true
        radarLoadFailed = false
        val result = repo.getRadarTimeline()
        isRadarLoading = false
        result.fold(
            onSuccess = { timeline ->
                radarTimeline = timeline
                radarFrameIndex = timeline.frames.lastIndex.coerceAtLeast(0)
                radarLoadFailed = timeline.frames.isEmpty()
            },
            onFailure = {
                if (radarTimeline == null) {
                    radarLoadFailed = true
                }
            }
        )
    }

    LaunchedEffect(isRadarEnabled, userPreferences.showWeatherInfo, isRadarPlaying, radarTimeline) {
        val frames = radarTimeline?.frames.orEmpty()
        if (!isRadarEnabled || !userPreferences.showWeatherInfo || !isRadarPlaying || frames.size <= 1) {
            return@LaunchedEffect
        }
        while (true) {
            delay(RADAR_FRAME_INTERVAL_MS)
            radarFrameIndex = (radarFrameIndex + 1) % frames.size
        }
    }

    // Install one RasterSource + RasterLayer per radar timeline frame when enabled so 700ms loop
    // playback only toggles `rasterOpacity` without destroying GPU textures in MapLibre Native C++.
    var installedRadarFrameCount by remember { mutableIntStateOf(0) }
    var installedRadarSignature by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(
        mapLibreMap,
        styleReadyEpoch,
        isRadarEnabled,
        userPreferences.showWeatherInfo,
        radarTimeline
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val activeRadar = isRadarEnabled && userPreferences.showWeatherInfo
        val frames = if (activeRadar) radarTimeline?.frames.orEmpty() else emptyList()
        if (frames.isEmpty() && installedRadarFrameCount == 0) return@LaunchedEffect

        val nextSignature = if (frames.isEmpty()) {
            null
        } else {
            "$styleReadyEpoch|${frames.joinToString("|") { it.tileUrlTemplate }}"
        }

        if (nextSignature != installedRadarSignature) {
            val prevCount = installedRadarFrameCount
            map.getStyle { activeStyle ->
                for (i in 0 until prevCount) {
                    val layerId = "$LAYER_RADAR-$i"
                    val sourceId = "$SOURCE_RADAR-$i"
                    if (activeStyle.getLayer(layerId) != null) activeStyle.removeLayer(layerId)
                    if (activeStyle.getSource(sourceId) != null) activeStyle.removeSource(sourceId)
                }
                if (frames.isNotEmpty()) {
                    val belowAnchor = when {
                        activeStyle.getLayer(LAYER_LOCAL_OSM_RUNS_CASING) != null -> LAYER_LOCAL_OSM_RUNS_CASING
                        activeStyle.getLayer(LAYER_STATUS_OPEN) != null -> LAYER_STATUS_OPEN
                        else -> null
                    }
                    frames.forEachIndexed { idx, frame ->
                        val sourceId = "$SOURCE_RADAR-$idx"
                        val layerId = "$LAYER_RADAR-$idx"
                        val tileSet = TileSet("2.2.0", frame.tileUrlTemplate).apply {
                            maxZoom = 7f
                        }
                        activeStyle.addSource(RasterSource(sourceId, tileSet, 256))
                        val opacity = if (idx == radarFrameIndex) 0.62f else 0f
                        val radarLayer = RasterLayer(layerId, sourceId).withProperties(
                            PropertyFactory.rasterFadeDuration(0f),
                            PropertyFactory.rasterOpacity(opacity)
                        )
                        if (belowAnchor != null) {
                            activeStyle.addLayerBelow(radarLayer, belowAnchor)
                        } else {
                            activeStyle.addLayer(radarLayer)
                        }
                    }
                }
            }
            installedRadarFrameCount = frames.size
            installedRadarSignature = nextSignature
        }
    }

    LaunchedEffect(
        mapLibreMap,
        styleReadyEpoch,
        installedRadarSignature,
        installedRadarFrameCount,
        radarFrameIndex
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0 || installedRadarFrameCount <= 0) return@LaunchedEffect
        val count = installedRadarFrameCount
        val activeIdx = radarFrameIndex.coerceIn(0, count - 1)
        map.getStyle { activeStyle ->
            for (idx in 0 until count) {
                activeStyle.getLayer("$LAYER_RADAR-$idx")?.setProperties(
                    PropertyFactory.rasterOpacity(if (idx == activeIdx) 0.62f else 0f)
                )
            }
        }
    }

    // Fit camera to explicit resort bounds (e.g. Resort Explorer completion preview) when no GPS track is active
    LaunchedEffect(mapLibreMap, styleReadyEpoch, cameraBoundsCoordinates, recenterTrigger) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0 || cameraBoundsCoordinates.isEmpty()) return@LaunchedEffect
        if (allPoints.isNotEmpty() || followUserLocation || annotationPins.isNotEmpty()) return@LaunchedEffect

        val recenterRequested = lastAppliedRecenter != recenterTrigger
        if (!initialCameraFitted || recenterRequested) {
            val desiredTilt = if (is3dPitchEnabled) PITCH_3D_DEGREES else PITCH_2D_DEGREES
            val animate = initialCameraFitted
            fitGeoCoordinatesAfterLayout(
                mapView = lifecycleHolder.mapView,
                map = map,
                coords = cameraBoundsCoordinates,
                paddingPx = cameraPaddingPx,
                targetTilt = desiredTilt,
                animate = animate
            )
            initialCameraFitted = true
            lastAppliedRecenter = recenterTrigger
        }
    }

    // Reliably push GeoJSON user GPS track features at highest Z-order whenever style or DB data updates
    LaunchedEffect(mapLibreMap, styleReadyEpoch, builtLayers) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val layers = builtLayers ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )

            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_TRIMMED)
                ?.setGeoJson(layers.trimmedCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_CONNECTOR)
                ?.setGeoJson(layers.connectorCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LIFTS)
                ?.setGeoJson(layers.liftCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_SKINNING)
                ?.setGeoJson(layers.skinningCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_SKI_DIM)
                ?.setGeoJson(layers.dimmedSkiCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_SKI_ACTIVE)
                ?.setGeoJson(layers.activeSkiCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_START_MARKER)
                ?.setGeoJson(layers.startMarkerCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_END_MARKER)
                ?.setGeoJson(layers.endMarkerCollection)
        }

        val highlightChanged = lastAppliedHighlightIds != effectiveHighlightIds
        val recenterRequested = lastAppliedRecenter != recenterTrigger

        if (!followUserLocation && layers.cameraTargetPoints.isNotEmpty()) {
            if (!initialCameraFitted || highlightChanged || recenterRequested) {
                val animate = initialCameraFitted
                val desiredTilt = if (is3dPitchEnabled) PITCH_3D_DEGREES else PITCH_2D_DEGREES
                fitCameraAfterLayout(
                    mapView = lifecycleHolder.mapView,
                    map = map,
                    points = layers.cameraTargetPoints,
                    paddingPx = cameraPaddingPx,
                    targetTilt = desiredTilt,
                    animate = animate
                )
                initialCameraFitted = true
                lastAppliedHighlightIds = effectiveHighlightIds
                lastAppliedRecenter = recenterTrigger
            }
        }
    }

    // Push live user location puck & follow camera when enabled
    var hadUserLocationApplied by remember { mutableStateOf(false) }
    LaunchedEffect(
        mapLibreMap,
        styleReadyEpoch,
        liveUserLocation,
        followUserLocation,
        recenterTrigger
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        if (liveUserLocation == null && !hadUserLocationApplied) return@LaunchedEffect
        hadUserLocationApplied = liveUserLocation != null

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            val userCollection = buildUserLocationCollection(liveUserLocation)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_USER_LOCATION)
                ?.setGeoJson(userCollection)
            activeStyle.getLayer(LAYER_USER_HEADING)?.setProperties(
                PropertyFactory.visibility(
                    if (liveUserLocation?.isMoving == true && liveUserLocation.bearingDeg != null) {
                        Property.VISIBLE
                    } else {
                        Property.NONE
                    }
                )
            )
        }

        if (liveUserLocation != null && (followUserLocation || annotationPins.isEmpty())) {
            val recenterRequested = lastAppliedRecenter != recenterTrigger
            if (followUserLocation || !initialCameraFitted || recenterRequested) {
                val target = LatLng(liveUserLocation.latitude, liveUserLocation.longitude)
                val targetZoom = max(map.cameraPosition.zoom, 15.2)
                val desiredTilt = if (is3dPitchEnabled) PITCH_3D_DEGREES else PITCH_2D_DEGREES
                val update = CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(map.cameraPosition)
                        .target(target)
                        .zoom(if (!initialCameraFitted) 15.4 else targetZoom)
                        .tilt(desiredTilt)
                        .build()
                )
                val animate = initialCameraFitted
                lifecycleHolder.mapView.post {
                    runCatching {
                        if (animate) {
                            map.easeCamera(update, 380)
                        } else {
                            map.moveCamera(update)
                        }
                    }
                }
                initialCameraFitted = true
                lastAppliedRecenter = recenterTrigger
            }
        }
    }

    // Update Photo & Group Member Annotation Pins independently of track/replay updates
    var hadAnnotationPinsApplied by remember { mutableStateOf(false) }
    LaunchedEffect(mapLibreMap, styleReadyEpoch, annotationPins, liveUserLocation, recenterTrigger) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        if (annotationPins.isNotEmpty() || hadAnnotationPinsApplied) {
            hadAnnotationPinsApplied = annotationPins.isNotEmpty()
            map.getStyle { activeStyle ->
                ensureOverlayLayersInstalled(
                    style = activeStyle,
                    hideLifts = hideLifts,
                    isDarkMap = effectiveBaseStyle.isDarkTheme
                )
                val (meetupPins, standardPins) = annotationPins.partition { it.isMeetupPin }
                activeStyle.getSourceAs<GeoJsonSource>(SOURCE_CUSTOM_PINS)
                    ?.setGeoJson(buildAnnotationPinCollection(standardPins))
                activeStyle.getSourceAs<GeoJsonSource>(SOURCE_MEETUP_PINS)
                    ?.setGeoJson(buildAnnotationPinCollection(meetupPins))
            }
        }

        // Fit group/photo pins into camera when no GPS track is displayed and user isn't locked on self
        if (allPoints.isEmpty() && !followUserLocation && annotationPins.isNotEmpty()) {
            val recenterRequested = lastAppliedRecenter != recenterTrigger
            if (!initialCameraFitted || recenterRequested) {
                val allCoords = buildList {
                    annotationPins.forEach { add(LatLng(it.latitude, it.longitude)) }
                    if (liveUserLocation != null) {
                        add(LatLng(liveUserLocation.latitude, liveUserLocation.longitude))
                    }
                }
                val desiredTilt = if (is3dPitchEnabled) PITCH_3D_DEGREES else PITCH_2D_DEGREES
                val animate = initialCameraFitted
                lifecycleHolder.mapView.post {
                    runCatching {
                        if (allCoords.size == 1) {
                            val single = allCoords.first()
                            val update = CameraUpdateFactory.newCameraPosition(
                                CameraPosition.Builder(map.cameraPosition)
                                    .target(single)
                                    .zoom(15.2)
                                    .tilt(desiredTilt)
                                    .build()
                            )
                            if (animate) map.easeCamera(update, 420) else map.moveCamera(update)
                        } else {
                            val boundsBuilder = LatLngBounds.Builder()
                            allCoords.forEach { boundsBuilder.include(it) }
                            val bounds = boundsBuilder.build()
                            val update = CameraUpdateFactory.newLatLngBounds(bounds, cameraPaddingPx)
                            if (animate) map.easeCamera(update, 480) else map.moveCamera(update)
                        }
                    }
                }
                initialCameraFitted = true
                lastAppliedRecenter = recenterTrigger
            }
        }
    }

    // Fly camera directly onto a tapped group member or photo pin
    LaunchedEffect(mapLibreMap, styleReadyEpoch, focusCoordinate, focusTrigger) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val targetCoord = focusCoordinate ?: return@LaunchedEffect
        if (styleReadyEpoch == 0 || focusTrigger <= 0) return@LaunchedEffect
        val desiredTilt = if (is3dPitchEnabled) PITCH_3D_DEGREES else PITCH_2D_DEGREES
        val update = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder(map.cameraPosition)
                .target(LatLng(targetCoord.first, targetCoord.second))
                .zoom(max(map.cameraPosition.zoom, 15.6))
                .tilt(desiredTilt)
                .build()
        )
        lifecycleHolder.mapView.post {
            runCatching { map.easeCamera(update, 450) }
        }
        initialCameraFitted = true
    }

    // O(1) Lift layer visibility toggle (hides ONLY user GPS lift casing + lift dashed line)
    LaunchedEffect(mapLibreMap, styleReadyEpoch, hideLifts) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        map.getStyle { activeStyle ->
            val vis = if (hideLifts) Property.NONE else Property.VISIBLE
            activeStyle.getLayer(LAYER_LIFTS_CASING)
                ?.setProperties(PropertyFactory.visibility(vis))
            activeStyle.getLayer(LAYER_LIFTS)
                ?.setProperties(PropertyFactory.visibility(vis))
        }
    }

    // Synchronized Run Replay rider puck driven by scrubbing/playing ElevationSpeedProfileChart
    var hadReplayCursorApplied by remember { mutableStateOf(false) }
    LaunchedEffect(mapLibreMap, styleReadyEpoch, replayCursor) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        if (replayCursor == null && !hadReplayCursorApplied) return@LaunchedEffect
        hadReplayCursorApplied = replayCursor != null

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            val replayCollection = if (replayCursor == null) {
                EMPTY_FEATURE_COLLECTION
            } else {
                val feat = Feature.fromGeometry(
                    Point.fromLngLat(replayCursor.longitude, replayCursor.latitude)
                ).apply {
                    addStringProperty(PROP_REPLAY_ACCENT, replayCursor.accentHex)
                }
                FeatureCollection.fromFeature(feat)
            }
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_REPLAY_CURSOR)
                ?.setGeoJson(replayCollection)
        }

        if (replayCursor != null) {
            runCatching {
                val mvWidth = lifecycleHolder.mapView.width
                val mvHeight = lifecycleHolder.mapView.height
                if (mvWidth > 0 && mvHeight > 0) {
                    val target = LatLng(replayCursor.latitude, replayCursor.longitude)
                    val screenPt = map.projection.toScreenLocation(target)
                    val marginX = mvWidth * 0.16f
                    val marginY = mvHeight * 0.18f
                    val insideSafeViewport =
                        screenPt.x in marginX..(mvWidth - marginX) &&
                            screenPt.y in marginY..(mvHeight - marginY)
                    if (!insideSafeViewport) {
                        map.easeCamera(
                            CameraUpdateFactory.newLatLng(target),
                            180
                        )
                    }
                }
            }
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { lifecycleHolder.mapView },
            onRelease = {
                mapLibreMap = null
                lifecycleHolder.destroy()
            },
            modifier = Modifier.fillMaxSize()
        )

        if (userPreferences.showWeatherInfo && isRadarEnabled) {
            ForceDarkPalette {
                val frames = radarTimeline?.frames.orEmpty()
                val safeIdx = radarFrameIndex.coerceIn(0, (frames.lastIndex).coerceAtLeast(0))
                val activeFrame = frames.getOrNull(safeIdx)
                RadarPlaybackBar(
                    frameCount = frames.size,
                    activeFrameIndex = safeIdx,
                    frameTimestampText = activeFrame?.let { frame ->
                        UnitFormatter.formatTime(
                            epochMs = frame.timestampEpochSec * 1_000L,
                            is24Hour = is24Hour
                        )
                    },
                    isPlaying = isRadarPlaying,
                    isLoading = isRadarLoading,
                    hasError = radarLoadFailed && frames.isEmpty(),
                    onTogglePlay = { isRadarPlaying = !isRadarPlaying },
                    onSelectFrame = { idx ->
                        isRadarPlaying = false
                        radarFrameIndex = idx
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 48.dp, end = 56.dp, bottom = 10.dp)
                )
            }
        }
    }

    val currentInspected = inspectedFeature
    if (currentInspected != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectedFeature = null },
            sheetState = sheetState,
            containerColor = SurfaceElevated,
            contentColor = TextPrimary
        ) {
            SkiFeatureDetailSheet(feature = currentInspected)
        }
    }
}
