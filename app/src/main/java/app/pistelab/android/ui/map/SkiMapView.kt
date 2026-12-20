package app.pistelab.android.ui.map

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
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
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.status.LiftQueueAnalyzer
import app.pistelab.android.domain.status.MatchedOsmStatusFeature
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.QueueWaitSeverity
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.weather.PrecipitationRadarTimeline
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.PisteMarkerShape
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.slovakia.CompactBadgePill
import app.pistelab.android.ui.slovakia.SlovakiaLiveUiMappers
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.MAP_LIFT_LINE_ALPHA
import app.pistelab.android.ui.theme.MapLiftLine
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SpeedGradientFast
import app.pistelab.android.ui.theme.SpeedGradientMedium
import app.pistelab.android.ui.theme.SpeedGradientPeak
import app.pistelab.android.ui.theme.SpeedGradientSlow
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.i18n.adaptPisteColorForSurface
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.TextPrimary
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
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

internal const val SOURCE_LOCAL_OSM_RUNS = "pistelab-local-osm-runs-source"
internal const val LAYER_LOCAL_OSM_RUNS_CASING = "pistelab-local-osm-runs-casing"
internal const val LAYER_LOCAL_OSM_RUNS = "pistelab-local-osm-runs"
internal const val LAYER_LOCAL_OSM_RUNS_LABEL = "pistelab-local-osm-runs-label"

internal const val SOURCE_LOCAL_OSM_LIFTS = "pistelab-local-osm-lifts-source"
internal const val LAYER_LOCAL_OSM_LIFTS_CASING = "pistelab-local-osm-lifts-casing"
internal const val LAYER_LOCAL_OSM_LIFTS = "pistelab-local-osm-lifts"
internal const val LAYER_LOCAL_OSM_LIFTS_LABEL = "pistelab-local-osm-lifts-label"

internal const val SOURCE_COMPLETION_UNSKIED = "pistelab-completion-unskied-source"
internal const val LAYER_COMPLETION_UNSKIED = "pistelab-completion-unskied-layer"
internal const val SOURCE_COMPLETION_DONE = "pistelab-completion-done-source"
internal const val LAYER_COMPLETION_DONE_CASING = "pistelab-completion-done-casing"
internal const val LAYER_COMPLETION_DONE = "pistelab-completion-done-layer"

internal const val SOURCE_STATUS_OPEN = "pistelab-status-open-source"
internal const val LAYER_STATUS_OPEN = "pistelab-status-open-layer"
internal const val SOURCE_STATUS_WIND_HOLD = "pistelab-status-wind-hold-source"
internal const val LAYER_STATUS_WIND_HOLD = "pistelab-status-wind-hold-layer"
internal const val SOURCE_STATUS_CLOSED = "pistelab-status-closed-source"
internal const val LAYER_STATUS_CLOSED = "pistelab-status-closed-layer"

internal const val SOURCE_RADAR = "pistelab-precip-radar-source"
internal const val LAYER_RADAR = "pistelab-precip-radar-layer"

internal const val SOURCE_LIFT_QUEUE_BADGES = "pistelab-lift-queue-badges-source"
internal const val LAYER_LIFT_QUEUE_BADGES = "pistelab-lift-queue-badges-layer"
private const val PROP_QUEUE_ICON_ID = "queueIconId"
private const val RADAR_FRAME_INTERVAL_MS = 700L

private const val SOURCE_TRIMMED = "pistelab-trimmed-source"
private const val LAYER_TRIMMED = "pistelab-trimmed-layer"

private const val SOURCE_CONNECTOR = "pistelab-connector-source"
private const val LAYER_CONNECTOR_CASING = "pistelab-connector-casing-layer"
private const val LAYER_CONNECTOR = "pistelab-connector-layer"

private const val SOURCE_LIFTS = "pistelab-lifts-source"
private const val LAYER_LIFTS_CASING = "pistelab-lifts-casing-layer"
private const val LAYER_LIFTS = "pistelab-lifts-layer"

private const val SOURCE_SKINNING = "pistelab-skinning-source"
private const val LAYER_SKINNING_CASING = "pistelab-skinning-casing-layer"
private const val LAYER_SKINNING = "pistelab-skinning-layer"

private const val SOURCE_SKI_DIM = "pistelab-ski-dim-source"
private const val LAYER_SKI_DIM_CASING = "pistelab-ski-dim-casing-layer"
private const val LAYER_SKI_DIM = "pistelab-ski-dim-layer"

private const val SOURCE_SKI_ACTIVE = "pistelab-ski-active-source"
private const val LAYER_SKI_ACTIVE_CASING = "pistelab-ski-active-casing-layer"
private const val LAYER_SKI_ACTIVE = "pistelab-ski-active-layer"

private const val SOURCE_START_MARKER = "pistelab-start-marker-source"
private const val LAYER_START_MARKER = "pistelab-start-marker-layer"

private const val SOURCE_END_MARKER = "pistelab-end-marker-source"
private const val LAYER_END_MARKER_OUTER = "pistelab-end-marker-outer-layer"
private const val LAYER_END_MARKER_INNER = "pistelab-end-marker-inner-layer"

private const val SOURCE_USER_LOCATION = "pistelab-user-location-source"
private const val LAYER_USER_HALO = "pistelab-user-halo-layer"
private const val LAYER_USER_HEADING = "pistelab-user-heading-layer"
private const val LAYER_USER_PUCK = "pistelab-user-puck-layer"

private const val SOURCE_REPLAY_CURSOR = "pistelab-replay-cursor-source"
private const val LAYER_REPLAY_HALO = "pistelab-replay-halo-layer"
private const val LAYER_REPLAY_PUCK = "pistelab-replay-puck-layer"
private const val PROP_REPLAY_ACCENT = "replayAccent"

private const val SOURCE_CUSTOM_PINS = "pistelab-custom-pins-source"
private const val LAYER_CUSTOM_PINS_CIRCLE = "pistelab-custom-pins-circle-layer"
private const val LAYER_CUSTOM_PINS_LABEL = "pistelab-custom-pins-label-layer"
private const val SOURCE_MEETUP_PINS = "pistelab-meetup-pins-source"
private const val LAYER_MEETUP_PINS_HALO = "pistelab-meetup-pins-halo-layer"
private const val LAYER_MEETUP_PINS_CORE = "pistelab-meetup-pins-core-layer"
private const val LAYER_MEETUP_PINS_LABEL = "pistelab-meetup-pins-label-layer"
private const val PROP_PIN_ACCENT = "pinAccent"
private const val PROP_PIN_LABEL = "pinLabel"

@androidx.compose.runtime.Immutable
data class MapAnnotationPin(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val accentHex: String = "#FFB300",
    val isMeetupPin: Boolean = false,
    val secondaryLabel: String? = null
)

private const val IMAGE_USER_HEADING = "pistelab-user-heading-arrow"
private const val PROP_BEARING = "bearing"
private const val PROP_HALO_RADIUS = "haloRadius"
private const val PITCH_3D_DEGREES = 52.0
private const val PITCH_2D_DEGREES = 0.0

private val INTERACTIVE_PISTE_LAYER_IDS = listOf(
    SkiMapStyleBuilder.LAYER_PMTILES_RUNS,
    SkiMapStyleBuilder.LAYER_PMTILES_RUNS_CASING,
    LAYER_LOCAL_OSM_RUNS,
    LAYER_LOCAL_OSM_RUNS_CASING
)

private val INTERACTIVE_LIFT_LAYER_IDS = listOf(
    SkiMapStyleBuilder.LAYER_PMTILES_LIFTS,
    SkiMapStyleBuilder.LAYER_PMTILES_LIFTS_CASING,
    LAYER_LOCAL_OSM_LIFTS,
    LAYER_LOCAL_OSM_LIFTS_CASING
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

@Composable
fun MapPitchToggleButton(
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { MapPitchToggleButtonContent(modifier) }
}

@Composable
private fun MapPitchToggleButtonContent(
    modifier: Modifier
) {
    val context = LocalContext.current
    remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        true
    }
    val is3dEnabled by MapLibreInitializer.is3dPitchEnabled.collectAsStateWithLifecycle()
    val bgColor = if (is3dEnabled) GlacierCyan else OledBlack.copy(alpha = 0.72f)
    val fgColor = if (is3dEnabled) OnGlacierCyan else TextPrimary
    val a11yDesc = stringResource(R.string.map_action_toggle_3d)

    Surface(
        onClick = { MapLibreInitializer.togglePitch3d(context) },
        modifier = modifier
            .size(PisteLabDimens.MapFloatingButtonSize)
            .semantics { contentDescription = a11yDesc },
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (is3dEnabled) GlacierCyan else TextPrimary.copy(alpha = 0.18f)
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(
                    if (is3dEnabled) R.string.map_pitch_3d_label else R.string.map_pitch_2d_label
                ),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun MapAttributionButton(
    modifier: Modifier = Modifier
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }

    ForceDarkPalette {
    Surface(
        onClick = { showDialog = true },
        modifier = modifier.size(28.dp),
        shape = CircleShape,
        color = OledBlack.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.16f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.map_action_attribution),
                tint = TextPrimary.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
    }

    if (showDialog) {
        SkiMapAttributionDialog(onDismiss = { showDialog = false })
    }
}

private data class AttributionProviderEntry(
    val labelRes: Int,
    val url: String
)

private val ATTRIBUTION_ENTRIES = listOf(
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_osm,
        url = "https://www.openstreetmap.org/copyright"
    ),
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_openfreemap,
        url = "https://openfreemap.org/"
    ),
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_openskidata,
        url = "https://openskimap.org/"
    ),
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_terrarium,
        url = "https://registry.opendata.aws/terrain-tiles/"
    )
)

@Composable
private fun SkiMapAttributionDialog(
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.map_attribution_dialog_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.dialog_action_cancel),
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.map_attribution_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                ATTRIBUTION_ENTRIES.forEach { entry ->
                    Surface(
                        onClick = {
                            runCatching { uriHandler.openUri(entry.url) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(entry.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapBasemapPickerButton(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        true
    }
    val selectedStyle by MapLibreInitializer.selectedBaseStyle.collectAsStateWithLifecycle()
    val is3dPitchEnabled by MapLibreInitializer.is3dPitchEnabled.collectAsStateWithLifecycle()
    val isRadarEnabled by MapLibreInitializer.radarOverlayEnabled.collectAsStateWithLifecycle()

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

    val liveStatusPrefsFlow = remember(entryPoint) {
        entryPoint?.liveStatusPreferencesRepository()?.preferences ?: flowOf(LiveStatusPreferences())
    }
    val liveStatusPrefs by liveStatusPrefsFlow.collectAsStateWithLifecycle(initialValue = LiveStatusPreferences())

    var showPicker by rememberSaveable { mutableStateOf(false) }

    val hasActiveLayer = selectedStyle != SkiMapBaseStyle.WINTER_LIGHT ||
        is3dPitchEnabled ||
        (isRadarEnabled && userPreferences.showWeatherInfo)

    FloatingMapCircleButton(
        icon = Icons.Outlined.Layers,
        contentDescription = stringResource(R.string.map_layers_sheet_title),
        isActive = hasActiveLayer,
        onClick = { showPicker = true },
        modifier = modifier
    )

    if (showPicker) {
        MapLayersBottomSheet(
            selectedStyle = selectedStyle,
            is3dPitchEnabled = is3dPitchEnabled,
            isLiveStatusEnabled = liveStatusPrefs.showStatusOverlayOnMap,
            showWeatherRadarOption = userPreferences.showWeatherInfo,
            isRadarEnabled = isRadarEnabled,
            onSelectStyle = { chosen ->
                MapLibreInitializer.selectBaseStyle(context, chosen)
            },
            onToggle3dPitch = { enabled ->
                MapLibreInitializer.set3dPitchEnabled(context, enabled)
            },
            onToggleLiveStatus = { enabled ->
                coroutineScope.launch {
                    entryPoint?.liveStatusPreferencesRepository()?.setShowStatusOverlayOnMap(enabled)
                }
            },
            onToggleRadar = { enabled ->
                MapLibreInitializer.setRadarOverlayEnabled(enabled)
            },
            onDismiss = { showPicker = false }
        )
    }
}

private data class BasemapOptionItem(
    val style: SkiMapBaseStyle,
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int
)

private val BASEMAP_OPTIONS = listOf(
    BasemapOptionItem(
        style = SkiMapBaseStyle.WINTER_LIGHT,
        icon = Icons.Outlined.DownhillSkiing,
        titleRes = R.string.map_style_winter_light,
        descRes = R.string.map_style_winter_light_desc
    ),
    BasemapOptionItem(
        style = SkiMapBaseStyle.WINTER_DARK,
        icon = Icons.Outlined.DarkMode,
        titleRes = R.string.map_style_winter_dark,
        descRes = R.string.map_style_winter_dark_desc
    ),
    BasemapOptionItem(
        style = SkiMapBaseStyle.SATELLITE,
        icon = Icons.Outlined.Public,
        titleRes = R.string.map_style_satellite,
        descRes = R.string.map_style_satellite_desc
    ),
    BasemapOptionItem(
        style = SkiMapBaseStyle.STANDARD_OSM,
        icon = Icons.Outlined.Map,
        titleRes = R.string.map_style_osm,
        descRes = R.string.map_style_osm_desc
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MapLayersBottomSheet(
    selectedStyle: SkiMapBaseStyle,
    is3dPitchEnabled: Boolean,
    isLiveStatusEnabled: Boolean,
    showWeatherRadarOption: Boolean,
    isRadarEnabled: Boolean,
    onSelectStyle: (SkiMapBaseStyle) -> Unit,
    onToggle3dPitch: (Boolean) -> Unit,
    onToggleLiveStatus: (Boolean) -> Unit,
    onToggleRadar: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceElevated,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Layers,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = stringResource(R.string.map_layers_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.dialog_action_cancel),
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Section 1: Base Map 2x2 Visual Preview Cards
            Text(
                text = stringResource(R.string.map_layers_basemap_section),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BASEMAP_OPTIONS.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { item ->
                            val isSelected = item.style == selectedStyle
                            BasemapVisualPreviewCard(
                                item = item,
                                isSelected = isSelected,
                                onClick = { onSelectStyle(item.style) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderSubtle)

            // Section 2: Overlays & Terrain Switches
            Text(
                text = stringResource(R.string.map_layers_overlays_section),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MapLayerOverlayToggleRow(
                    icon = Icons.Outlined.Terrain,
                    title = stringResource(R.string.map_layers_3d_terrain_title),
                    subtitle = stringResource(R.string.map_layers_3d_terrain_subtitle),
                    checked = is3dPitchEnabled,
                    onCheckedChange = onToggle3dPitch
                )

                MapLayerOverlayToggleRow(
                    icon = Icons.Outlined.Sensors,
                    title = stringResource(R.string.map_layers_live_status_title),
                    subtitle = stringResource(R.string.map_layers_live_status_subtitle),
                    checked = isLiveStatusEnabled,
                    onCheckedChange = onToggleLiveStatus
                )

                if (showWeatherRadarOption) {
                    MapLayerOverlayToggleRow(
                        icon = Icons.Outlined.Radar,
                        title = stringResource(R.string.map_layers_radar_title),
                        subtitle = stringResource(R.string.map_layers_radar_subtitle),
                        checked = isRadarEnabled,
                        onCheckedChange = onToggleRadar
                    )
                }
            }
        }
    }
}

@Composable
private fun MapLayerOverlayToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) GlacierCyan.copy(alpha = 0.5f) else BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) GlacierCyan else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            PisteLabSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun BasemapVisualPreviewCard(
    item: BasemapOptionItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) GlacierCyan.copy(alpha = 0.14f) else SurfaceElevated,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) GlacierCyan else BorderSubtle
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp))
            ) {
                BasemapVisualSwatch(
                    style = item.style,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = if (isSelected) Color(0xFF00E5FF) else Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF00E5FF),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(item.titleRes),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSelected) GlacierCyan else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(item.descRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BasemapVisualSwatch(
    style: SkiMapBaseStyle,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val bgBrush = when (style) {
            SkiMapBaseStyle.WINTER_LIGHT -> Brush.linearGradient(
                colors = listOf(Color(0xFFEEF4FA), Color(0xFFD6E4F0))
            )
            SkiMapBaseStyle.WINTER_DARK -> Brush.linearGradient(
                colors = listOf(Color(0xFF0C1524), Color(0xFF162235))
            )
            SkiMapBaseStyle.SATELLITE -> Brush.linearGradient(
                colors = listOf(Color(0xFF1F382B), Color(0xFF2D4337), Color(0xFF6B7B85))
            )
            SkiMapBaseStyle.STANDARD_OSM -> Brush.linearGradient(
                colors = listOf(Color(0xFFF2EFE9), Color(0xFFDCE8CE))
            )
        }
        drawRect(brush = bgBrush)

        // Subtle mountain / forest patch
        val ridgePath = Path().apply {
            moveTo(0f, h * 0.72f)
            lineTo(w * 0.28f, h * 0.30f)
            lineTo(w * 0.56f, h * 0.62f)
            lineTo(w * 0.80f, h * 0.24f)
            lineTo(w, h * 0.54f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        val ridgeFill = when (style) {
            SkiMapBaseStyle.WINTER_LIGHT -> Color(0xFFCBD9E8).copy(alpha = 0.55f)
            SkiMapBaseStyle.WINTER_DARK -> Color(0xFF1E2D45).copy(alpha = 0.70f)
            SkiMapBaseStyle.SATELLITE -> Color(0xFFCBD5E1).copy(alpha = 0.38f)
            SkiMapBaseStyle.STANDARD_OSM -> Color(0xFFC6DFB3).copy(alpha = 0.72f)
        }
        drawPath(path = ridgePath, color = ridgeFill)

        // Topographic contour arcs
        val contourColor = when (style) {
            SkiMapBaseStyle.WINTER_LIGHT,
            SkiMapBaseStyle.STANDARD_OSM -> Color(0xFF64748B).copy(alpha = 0.28f)
            SkiMapBaseStyle.WINTER_DARK,
            SkiMapBaseStyle.SATELLITE -> Color(0xFF94A3B8).copy(alpha = 0.24f)
        }
        for (i in 1..3) {
            val y = h * (0.24f * i)
            val contour = Path().apply {
                moveTo(0f, y + h * 0.08f)
                quadraticTo(w * 0.35f, y - h * 0.10f, w * 0.68f, y + h * 0.06f)
                quadraticTo(w * 0.86f, y + h * 0.12f, w, y - h * 0.04f)
            }
            drawPath(
                path = contour,
                color = contourColor,
                style = Stroke(width = 1.1.dp.toPx())
            )
        }

        // Stylized ski piste curves (blue + red + cyan highlight)
        val bluePiste = Path().apply {
            moveTo(w * 0.16f, h * 0.18f)
            cubicTo(w * 0.34f, h * 0.36f, w * 0.24f, h * 0.64f, w * 0.46f, h * 0.84f)
        }
        drawPath(
            path = bluePiste,
            color = Color(0xFF3B82F6),
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )

        val redPiste = Path().apply {
            moveTo(w * 0.78f, h * 0.20f)
            cubicTo(w * 0.64f, h * 0.40f, w * 0.72f, h * 0.60f, w * 0.54f, h * 0.84f)
        }
        drawPath(
            path = redPiste,
            color = Color(0xFFEF4444),
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )

        // Dashed lift line
        drawLine(
            color = if (style.isDarkTheme) Color(0xFFFFB300).copy(alpha = 0.85f) else Color(0xFF334155),
            start = Offset(w * 0.48f, h * 0.84f),
            end = Offset(w * 0.78f, h * 0.20f),
            strokeWidth = 1.6.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
        )
    }
}

@Composable
fun FloatingMapCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false
) {
    ForceDarkPalette {
        FloatingMapCircleButtonContent(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            modifier = modifier,
            isActive = isActive
        )
    }
}

@Composable
private fun FloatingMapCircleButtonContent(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier,
    isActive: Boolean
) {
    val bgColor = if (isActive) {
        GlacierCyan
    } else {
        OledBlack.copy(alpha = 0.72f)
    }
    val fgColor = if (isActive) {
        OnGlacierCyan
    } else {
        TextPrimary
    }

    Surface(
        modifier = modifier.size(PisteLabDimens.MapFloatingButtonSize),
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) GlacierCyan else TextPrimary.copy(alpha = 0.18f)
        )
    ) {
        IconButton(
            onClick = onClick,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Transparent,
                contentColor = fgColor
            )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun HighlightedRunPill(
    runNumber: Int,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { HighlightedRunPillContent(runNumber, onClear, modifier) }
}

@Composable
private fun HighlightedRunPillContent(
    runNumber: Int,
    onClear: () -> Unit,
    modifier: Modifier
) {
    Surface(
        onClick = onClear,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = OledBlack.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, GlacierCyan)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.map_action_clear_run_focus, runNumber),
                style = MaterialTheme.typography.labelMedium,
                color = GlacierCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun SkiMapOverlayLegendPill(
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { SkiMapOverlayLegendPillContent(modifier) }
}

@Composable
private fun SkiMapOverlayLegendPillContent(
    modifier: Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = OledBlack.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.map_legend_slow),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary.copy(alpha = 0.85f),
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                SpeedGradientSlow,
                                SpeedGradientMedium,
                                SpeedGradientFast,
                                SpeedGradientPeak
                            )
                        )
                    )
            )
            Text(
                text = stringResource(R.string.map_legend_peak),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary.copy(alpha = 0.85f),
                maxLines = 1
            )
            Canvas(modifier = Modifier.size(width = 16.dp, height = 5.dp)) {
                drawLine(
                    color = MapLiftLine.copy(alpha = MAP_LIFT_LINE_ALPHA),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), 0f)
                )
            }
            Text(
                text = stringResource(R.string.map_legend_lift),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary.copy(alpha = 0.85f),
                maxLines = 1
            )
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
                app.pistelab.android.domain.engine.OsmFeatureKind.AERIALWAY -> userPreferences.showLiftStatus
                app.pistelab.android.domain.engine.OsmFeatureKind.PISTE -> userPreferences.showPisteStatus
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
                        app.pistelab.android.domain.engine.OsmFeatureKind.AERIALWAY -> userPreferences.showLiftStatus
                        app.pistelab.android.domain.engine.OsmFeatureKind.PISTE -> userPreferences.showPisteStatus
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
            val emptyCollection = FeatureCollection.fromFeatures(emptyList())
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LOCAL_OSM_RUNS)
                ?.setGeoJson(overlays?.runsCollection ?: emptyCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LOCAL_OSM_LIFTS)
                ?.setGeoJson(overlays?.liftsCollection ?: emptyCollection)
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
            val emptyCollection = FeatureCollection.fromFeatures(emptyList())
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_COMPLETION_UNSKIED)
                ?.setGeoJson(overlays?.unskiedCollection ?: emptyCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_COMPLETION_DONE)
                ?.setGeoJson(overlays?.completedCollection ?: emptyCollection)
        }
    }

    // Push 3-layer Live Operational Status overlay (OPEN / WIND_HOLD / CLOSED) strictly below user tracks
    LaunchedEffect(mapLibreMap, styleReadyEpoch, liveStatusOverlays) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val overlays = liveStatusOverlays

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            val emptyCollection = FeatureCollection.fromFeatures(emptyList())
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_STATUS_OPEN)
                ?.setGeoJson(overlays?.openCollection ?: emptyCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_STATUS_WIND_HOLD)
                ?.setGeoJson(overlays?.windHoldCollection ?: emptyCollection)
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_STATUS_CLOSED)
                ?.setGeoJson(overlays?.closedCollection ?: emptyCollection)
        }
    }

    // Push Live Lift Queue Wait Badges at each open matched lift's bottom station (minZoom 12.0)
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

        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            if (badges.isEmpty()) {
                activeStyle.getSourceAs<GeoJsonSource>(SOURCE_LIFT_QUEUE_BADGES)
                    ?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
                return@getStyle
            }
            val features = badges.map { badge ->
                val iconId = "pistelab-queue-${badge.severity.name}-${badge.compactLabel}"
                if (activeStyle.getImage(iconId) == null) {
                    activeStyle.addImage(
                        iconId,
                        createLiftQueueBadgeBitmap(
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

    LaunchedEffect(
        mapLibreMap,
        styleReadyEpoch,
        isRadarEnabled,
        userPreferences.showWeatherInfo,
        radarTimeline,
        radarFrameIndex
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        val activeFrame = if (isRadarEnabled && userPreferences.showWeatherInfo) {
            radarTimeline?.frames?.getOrNull(radarFrameIndex)
        } else {
            null
        }
        map.getStyle { activeStyle ->
            if (activeStyle.getLayer(LAYER_RADAR) != null) {
                activeStyle.removeLayer(LAYER_RADAR)
            }
            if (activeStyle.getSource(SOURCE_RADAR) != null) {
                activeStyle.removeSource(SOURCE_RADAR)
            }
            if (activeFrame != null) {
                val tileSet = TileSet("2.2.0", activeFrame.tileUrlTemplate).apply {
                    maxZoom = 7f
                }
                activeStyle.addSource(RasterSource(SOURCE_RADAR, tileSet, 256))
                val radarLayer = RasterLayer(LAYER_RADAR, SOURCE_RADAR).withProperties(
                    PropertyFactory.rasterOpacity(0.62f)
                )
                val belowAnchor = when {
                    activeStyle.getLayer(LAYER_LOCAL_OSM_RUNS_CASING) != null -> LAYER_LOCAL_OSM_RUNS_CASING
                    activeStyle.getLayer(LAYER_STATUS_OPEN) != null -> LAYER_STATUS_OPEN
                    else -> null
                }
                if (belowAnchor != null) {
                    activeStyle.addLayerBelow(radarLayer, belowAnchor)
                } else {
                    activeStyle.addLayer(radarLayer)
                }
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
    LaunchedEffect(
        mapLibreMap,
        styleReadyEpoch,
        liveUserLocation,
        followUserLocation,
        recenterTrigger
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect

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
    LaunchedEffect(mapLibreMap, styleReadyEpoch, annotationPins, liveUserLocation, recenterTrigger) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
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
    LaunchedEffect(mapLibreMap, styleReadyEpoch, replayCursor) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        map.getStyle { activeStyle ->
            ensureOverlayLayersInstalled(
                style = activeStyle,
                hideLifts = hideLifts,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            val replayCollection = if (replayCursor == null) {
                FeatureCollection.fromFeatures(emptyList())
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

            val (meetupPins, standardPins) = annotationPins.partition { it.isMeetupPin }
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_CUSTOM_PINS)
                ?.setGeoJson(buildAnnotationPinCollection(standardPins))
            activeStyle.getSourceAs<GeoJsonSource>(SOURCE_MEETUP_PINS)
                ?.setGeoJson(buildAnnotationPinCollection(meetupPins))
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

private fun queryTopSkiFeature(
    map: MapLibreMap,
    style: Style,
    tapBox: RectF
): Pair<Feature, String>? {
    val activePisteLayers = INTERACTIVE_PISTE_LAYER_IDS.filter { style.getLayer(it) != null }
    if (activePisteLayers.isNotEmpty()) {
        val hits = runCatching {
            map.queryRenderedFeatures(tapBox, *activePisteLayers.toTypedArray())
        }.getOrDefault(emptyList())
        if (hits.isNotEmpty()) {
            return hits.first() to activePisteLayers.first()
        }
    }

    val activeLiftLayers = INTERACTIVE_LIFT_LAYER_IDS.filter { style.getLayer(it) != null }
    if (activeLiftLayers.isNotEmpty()) {
        val hits = runCatching {
            map.queryRenderedFeatures(tapBox, *activeLiftLayers.toTypedArray())
        }.getOrDefault(emptyList())
        if (hits.isNotEmpty()) {
            return hits.first() to activeLiftLayers.first()
        }
    }

    return null
}

@Composable
private fun SkiFeatureDetailSheet(
    feature: InspectedSkiFeature
) {
    val telemetryType = LocalTelemetryTypography.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        when (feature) {
            is InspectedSkiFeature.Piste -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        PisteDifficultyGlyph(
                            spec = feature.visualSpec,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (feature.refBadge != null && feature.refBadge.length <= 3) {
                            Text(
                                text = feature.refBadge,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (feature.refBadge != null && feature.refBadge.length > 3) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SurfaceCard,
                                    border = BorderStroke(1.dp, BorderSubtle)
                                ) {
                                    Text(
                                        text = feature.refBadge,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GlacierCyan,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        maxLines = 1
                                    )
                                }
                            }
                            Text(
                                text = feature.title.asString(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = feature.visualSpec.fillColor.copy(alpha = 0.22f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = adaptPisteColorForSurface(
                                        feature.visualSpec.strokeColor ?: feature.visualSpec.chartColor,
                                        LocalPisteLabPalette.current.isDark
                                    )
                                )
                            ) {
                                Text(
                                    text = feature.visualSpec.label.asString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = feature.pisteTypeLabel.asString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                feature.liveStatus?.let { liveStatus ->
                    InspectedLiveStatusCard(liveStatus = liveStatus)
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeatureMetadataRow(
                        label = stringResource(R.string.map_feature_piste_type_label),
                        value = feature.pisteTypeLabel.asString()
                    )
                    if (feature.lengthText != null) {
                        FeatureMetadataRow(
                            label = stringResource(R.string.map_feature_length_label),
                            value = feature.lengthText.asString()
                        )
                    }
                }

                if (feature.hasSessionContext) {
                    HorizontalDivider(color = BorderSubtle)
                    Text(
                        text = stringResource(R.string.map_feature_day_stats_title),
                        style = telemetryType.kpiLabel,
                        color = TextSecondary
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.map_feature_piste_runs_today,
                                    feature.dayRunCount,
                                    feature.dayRunCount
                                ),
                                style = telemetryType.bentoKpiValue,
                                color = if (feature.dayRunCount > 0) GlacierCyan else TextSecondary,
                                maxLines = 1
                            )

                            if (feature.dayMaxSpeed != null) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = stringResource(R.string.map_feature_your_max_speed_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = feature.dayMaxSpeed.toUiText().asString(),
                                        style = telemetryType.secondaryKpiValue,
                                        color = AlpineGreen,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is InspectedSkiFeature.Lift -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = SignalAmber.copy(alpha = 0.16f),
                        border = BorderStroke(1.5.dp, SignalAmber)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = feature.refBadge?.take(3) ?: "▲",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = SignalAmber,
                                maxLines = 1
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = feature.title.asString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = feature.liftTypeLabel.asString(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SignalAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                feature.liveStatus?.let { liveStatus ->
                    InspectedLiveStatusCard(liveStatus = liveStatus)
                }

                if (feature.lengthText != null || feature.capacityText != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (feature.lengthText != null) {
                            FeatureMetadataRow(
                                label = stringResource(R.string.map_feature_length_label),
                                value = feature.lengthText.asString()
                            )
                        }
                        if (feature.capacityText != null) {
                            FeatureMetadataRow(
                                label = stringResource(R.string.map_feature_capacity_label),
                                value = feature.capacityText.asString()
                            )
                        }
                    }
                }

                if (feature.hasSessionContext) {
                    HorizontalDivider(color = BorderSubtle)
                    Text(
                        text = stringResource(R.string.map_feature_day_stats_title),
                        style = telemetryType.kpiLabel,
                        color = TextSecondary
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.map_feature_lift_type_label),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 1
                            )
                            Text(
                                text = pluralStringResource(
                                    R.plurals.map_feature_lift_rides_today,
                                    feature.dayRideCount,
                                    feature.dayRideCount
                                ),
                                style = telemetryType.bentoKpiValue,
                                color = if (feature.dayRideCount > 0) SignalAmber else TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InspectedLiveStatusCard(
    liveStatus: InspectedOperationalStatus
) {
    val (statusLabelRes, accentColor) = when (liveStatus.status) {
        OperationalStatus.OPEN -> R.string.live_status_state_open to AlpineGreen
        OperationalStatus.CLOSED -> R.string.live_status_state_closed to RescueRed
        OperationalStatus.WIND_HOLD -> R.string.live_status_state_wind_hold to SignalAmber
        OperationalStatus.SCHEDULED -> R.string.live_status_state_scheduled to GlacierCyan
        OperationalStatus.UNKNOWN -> R.string.live_status_state_unknown to TextSecondary
    }
    val ageText = liveStatus.updatedAtEpochMs?.let { updatedMs ->
        val ageMin = ((System.currentTimeMillis() - updatedMs).coerceAtLeast(0L) / 60_000L).toInt()
        when {
            ageMin < 1 -> stringResource(R.string.live_status_age_just_now)
            ageMin < 60 -> stringResource(R.string.live_status_age_minutes, ageMin)
            else -> stringResource(R.string.live_status_age_hours, (ageMin / 60).coerceAtLeast(1))
        }
    }
    val metaText = when {
        !liveStatus.sourceName.isNullOrBlank() && ageText != null ->
            stringResource(R.string.live_status_source_updated_format, liveStatus.sourceName, ageText)
        !liveStatus.sourceName.isNullOrBlank() -> liveStatus.sourceName
        ageText != null -> ageText
        else -> null
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.live_status_inspector_section_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accentColor.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, accentColor)
                ) {
                    Text(
                        text = stringResource(statusLabelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
            if (liveStatus.snowDepthText != null ||
                liveStatus.snowConditionText != null ||
                liveStatus.waitTimeText != null
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    liveStatus.snowDepthText?.let { depthUi ->
                        CompactBadgePill(
                            text = stringResource(
                                R.string.snow_forecast_snow_depth_format,
                                depthUi.asString()
                            ),
                            accent = GlacierCyan
                        )
                    }
                    liveStatus.snowConditionText?.let { condUi ->
                        CompactBadgePill(
                            text = condUi.asString(),
                            accent = SlovakiaLiveUiMappers.snowConditionColor(liveStatus.snowConditionGrade)
                        )
                    }
                    liveStatus.waitTimeText?.let { waitUi ->
                        CompactBadgePill(
                            text = waitUi.asString(),
                            accent = SignalAmber
                        )
                    }
                }
            }
            if (!liveStatus.reasonMessage.isNullOrBlank()) {
                Text(
                    text = liveStatus.reasonMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (metaText != null) {
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

internal fun isLiveStatusSnapshotRelevantForCoordinate(
    snapshot: ResortLiveStatusSnapshot?,
    mapCoordinate: Pair<Double, Double>?
): Boolean {
    if (snapshot == null) return false
    val (mapLat, mapLon) = mapCoordinate ?: return true
    if (!mapLat.isFinite() || !mapLon.isFinite()) return true

    val snapLat = snapshot.centerLatitude
    val snapLon = snapshot.centerLongitude
    val snapPreset = RegionalResortCatalog.matchPreset(
        resortName = snapshot.resortName,
        latitude = snapLat,
        longitude = snapLon
    )
    if (snapPreset != null) {
        val mapPreset = RegionalResortCatalog.matchPreset(latitude = mapLat, longitude = mapLon)
        return mapPreset?.id == snapPreset.id
    }

    if (snapLat != null && snapLon != null && snapLat.isFinite() && snapLon.isFinite()) {
        val distMeters = GeoMath.haversineDistanceMeters(mapLat, mapLon, snapLat, snapLon)
        return distMeters <= 25_000.0
    }

    return true
}

@Composable
private fun FeatureMetadataRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PisteDifficultyGlyph(
    spec: PisteVisualSpec,
    modifier: Modifier = Modifier
) {
    val pal = LocalPisteLabPalette.current
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokePx = 1.6.dp.toPx()

        when (spec.shape) {
            PisteMarkerShape.CIRCLE -> {
                val r = minOf(w, h) * 0.45f
                drawCircle(color = spec.fillColor, radius = r, center = Offset(cx, cy))
                spec.strokeColor?.let { stroke ->
                    drawCircle(
                        color = stroke,
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = strokePx)
                    )
                }
            }

            PisteMarkerShape.SQUARE -> {
                val pad = minOf(w, h) * 0.1f
                val side = minOf(w, h) - pad * 2f
                val topLeft = Offset(cx - side * 0.5f, cy - side * 0.5f)
                val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                drawRoundRect(
                    color = spec.fillColor,
                    topLeft = topLeft,
                    size = Size(side, side),
                    cornerRadius = corner
                )
                spec.strokeColor?.let { stroke ->
                    drawRoundRect(
                        color = stroke,
                        topLeft = topLeft,
                        size = Size(side, side),
                        cornerRadius = corner,
                        style = Stroke(width = strokePx)
                    )
                }
            }

            PisteMarkerShape.DIAMOND,
            PisteMarkerShape.DIAMOND_EXCLAMATION,
            PisteMarkerShape.DOUBLE_DIAMOND,
            PisteMarkerShape.DASHED_DIAMOND -> {
                val r = minOf(w, h) * 0.48f
                val diamond = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                drawPath(path = diamond, color = spec.fillColor, style = Fill)
                val outlineColor = if (pal.isDark) {
                    spec.strokeColor ?: Color.White.copy(alpha = 0.85f)
                } else {
                    if (spec.strokeColor == null || spec.strokeColor == Color(0xFFF9FAFB)) {
                        Color(0xFF1F2937).copy(alpha = 0.85f)
                    } else {
                        spec.strokeColor
                    }
                }
                val pathEffect = if (spec.shape == PisteMarkerShape.DASHED_DIAMOND) {
                    PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
                } else {
                    null
                }
                drawPath(
                    path = diamond,
                    color = outlineColor,
                    style = Stroke(width = strokePx, pathEffect = pathEffect)
                )
            }

            PisteMarkerShape.TRIANGLE -> {
                val r = minOf(w, h) * 0.46f
                val tri = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy + r * 0.85f)
                    lineTo(cx - r, cy + r * 0.85f)
                    close()
                }
                drawPath(path = tri, color = spec.fillColor, style = Fill)
                spec.strokeColor?.let { stroke ->
                    drawPath(path = tri, color = stroke, style = Stroke(width = strokePx))
                }
            }
        }
    }
}

@Composable
private fun SkiMapLegendBar() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = stringResource(R.string.map_legend_slow),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                SpeedGradientSlow,
                                SpeedGradientMedium,
                                SpeedGradientFast,
                                SpeedGradientPeak
                            )
                        )
                    )
            )
            Text(
                text = stringResource(R.string.map_legend_peak),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(modifier = Modifier.size(width = 24.dp, height = 6.dp)) {
                drawLine(
                    color = MapLiftLine.copy(alpha = MAP_LIFT_LINE_ALPHA),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            }
            Text(
                text = stringResource(R.string.map_legend_lift),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Idempotently installs:
 * 0. Local cached OSM interactive GeoJSON pistes & lifts layers (immediately above basemap/hillshade/OpenSnowMap),
 * 1..8. User GPS track, markers, live location puck, and replay cursor strictly ABOVE all map & ski layers.
 */
private fun ensureOverlayLayersInstalled(
    style: Style,
    hideLifts: Boolean,
    isDarkMap: Boolean
) {
    if (style.getSource(SOURCE_SKI_ACTIVE) != null) return

    val emptyCollection = FeatureCollection.fromFeatures(emptyList())
    style.addSource(GeoJsonSource(SOURCE_LOCAL_OSM_RUNS, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_LOCAL_OSM_LIFTS, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_COMPLETION_UNSKIED, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_COMPLETION_DONE, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_STATUS_OPEN, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_STATUS_WIND_HOLD, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_STATUS_CLOSED, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_LIFT_QUEUE_BADGES, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_TRIMMED, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_CONNECTOR, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_LIFTS, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_SKINNING, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_SKI_DIM, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_SKI_ACTIVE, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_START_MARKER, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_END_MARKER, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_USER_LOCATION, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_REPLAY_CURSOR, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_CUSTOM_PINS, emptyCollection))
    style.addSource(GeoJsonSource(SOURCE_MEETUP_PINS, emptyCollection))

    if (style.getImage(IMAGE_USER_HEADING) == null) {
        style.addImage(IMAGE_USER_HEADING, createHeadingArrowBitmap())
    }

    val localLabelTextHex = if (isDarkMap) "#F8FAFC" else "#0F172A"
    val localLabelHaloHex = if (isDarkMap) "#070B12" else "#FFFFFF"
    val localLiftHex = if (isDarkMap) "#CBD5E1" else "#334155"
    val localLiftCasingHex = if (isDarkMap) "#05080D" else "#FFFFFF"

    // 0. Interactive local OsmAreaCache pistes & lifts (strictly BELOW user GPS track layers!)
    style.addLayer(
        LineLayer(LAYER_LOCAL_OSM_RUNS_CASING, SOURCE_LOCAL_OSM_RUNS).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(
                Expression.toColor(Expression.get(SkiFeatureInspector.PROP_CASING_COLOR))
            ),
            PropertyFactory.lineOpacity(0.80f),
            PropertyFactory.lineWidth(5.0f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_LOCAL_OSM_RUNS, SOURCE_LOCAL_OSM_RUNS).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(
                Expression.toColor(Expression.get(SkiFeatureInspector.PROP_COLOR))
            ),
            PropertyFactory.lineOpacity(0.88f),
            PropertyFactory.lineWidth(3.0f)
        )
    )
    style.addLayer(
        SymbolLayer(LAYER_LOCAL_OSM_RUNS_LABEL, SOURCE_LOCAL_OSM_RUNS).withProperties(
            PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
            PropertyFactory.symbolSpacing(260f),
            PropertyFactory.textField(Expression.toString(Expression.get(SkiFeatureInspector.PROP_LABEL))),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(11.0f),
            PropertyFactory.textColor(localLabelTextHex),
            PropertyFactory.textHaloColor(localLabelHaloHex),
            PropertyFactory.textHaloWidth(1.5f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_LOCAL_OSM_LIFTS_CASING, SOURCE_LOCAL_OSM_LIFTS).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(localLiftCasingHex),
            PropertyFactory.lineOpacity(0.70f),
            PropertyFactory.lineWidth(3.6f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_LOCAL_OSM_LIFTS, SOURCE_LOCAL_OSM_LIFTS).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(localLiftHex),
            PropertyFactory.lineOpacity(0.88f),
            PropertyFactory.lineDasharray(arrayOf(2.4f, 1.8f)),
            PropertyFactory.lineWidth(2.0f)
        )
    )
    style.addLayer(
        SymbolLayer(LAYER_LOCAL_OSM_LIFTS_LABEL, SOURCE_LOCAL_OSM_LIFTS).withProperties(
            PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
            PropertyFactory.symbolSpacing(280f),
            PropertyFactory.textField(Expression.toString(Expression.get(SkiFeatureInspector.PROP_LABEL))),
            PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
            PropertyFactory.textSize(10.5f),
            PropertyFactory.textColor(localLiftHex),
            PropertyFactory.textHaloColor(localLabelHaloHex),
            PropertyFactory.textHaloWidth(1.5f)
        )
    )

    // 0b. Resort Explorer Piste Completion Overlay (2 separate constant-paint GeoJSON layers)
    style.addLayer(
        LineLayer(LAYER_COMPLETION_UNSKIED, SOURCE_COMPLETION_UNSKIED).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#94A3B8"),
            PropertyFactory.lineOpacity(0.58f),
            PropertyFactory.lineDasharray(arrayOf(1.8f, 1.8f)),
            PropertyFactory.lineWidth(2.8f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_COMPLETION_DONE_CASING, SOURCE_COMPLETION_DONE).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#001A1F"),
            PropertyFactory.lineOpacity(0.86f),
            PropertyFactory.lineWidth(6.6f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_COMPLETION_DONE, SOURCE_COMPLETION_DONE).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#00E5FF"),
            PropertyFactory.lineOpacity(0.98f),
            PropertyFactory.lineWidth(3.8f)
        )
    )

    // 0c. Live Open/Wind-Hold/Closed Status Overlay (3 separate constant-paint GeoJSON layers;
    // MapLibre C++ does NOT support data-driven line-dasharray! Strictly BELOW user GPS tracks.)
    style.addLayer(
        LineLayer(LAYER_STATUS_OPEN, SOURCE_STATUS_OPEN).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#22C55E"),
            PropertyFactory.lineOpacity(0.90f),
            PropertyFactory.lineGapWidth(3.2f),
            PropertyFactory.lineWidth(2.2f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_STATUS_WIND_HOLD, SOURCE_STATUS_WIND_HOLD).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#F59E0B"),
            PropertyFactory.lineOpacity(0.96f),
            PropertyFactory.lineDasharray(arrayOf(2.0f, 2.0f)),
            PropertyFactory.lineWidth(3.6f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_STATUS_CLOSED, SOURCE_STATUS_CLOSED).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#EF4444"),
            PropertyFactory.lineOpacity(0.72f),
            PropertyFactory.lineDasharray(arrayOf(1.2f, 2.4f)),
            PropertyFactory.lineWidth(3.6f)
        )
    )
    style.addLayer(
        SymbolLayer(LAYER_LIFT_QUEUE_BADGES, SOURCE_LIFT_QUEUE_BADGES).apply {
            minZoom = 12.0f
            setProperties(
                PropertyFactory.iconImage(Expression.get(PROP_QUEUE_ICON_ID)),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER)
            )
        }
    )

    // 1. Trimmed-out preview trace (TrimSessionScreen)
    style.addLayer(
        LineLayer(LAYER_TRIMMED, SOURCE_TRIMMED).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#64748B"),
            PropertyFactory.lineOpacity(0.45f),
            PropertyFactory.lineWidth(3.0f)
        )
    )

    // 2. Continuous gap-free GPS connector trace (IDLE / QUEUE / transfers + dark casing)
    style.addLayer(
        LineLayer(LAYER_CONNECTOR_CASING, SOURCE_CONNECTOR).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#000000"),
            PropertyFactory.lineOpacity(0.76f),
            PropertyFactory.lineWidth(5.0f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_CONNECTOR, SOURCE_CONNECTOR).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#94A3B8"),
            PropertyFactory.lineOpacity(0.88f),
            PropertyFactory.lineWidth(2.4f)
        )
    )

    // 3. Chairlift / Gondola dashed line (#FFB300 + dark casing, toggled by Hide Lifts)
    val liftVisibility = if (hideLifts) Property.NONE else Property.VISIBLE
    style.addLayer(
        LineLayer(LAYER_LIFTS_CASING, SOURCE_LIFTS).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#000000"),
            PropertyFactory.lineOpacity(0.78f),
            PropertyFactory.lineWidth(5.8f),
            PropertyFactory.visibility(liftVisibility)
        )
    )
    style.addLayer(
        LineLayer(LAYER_LIFTS, SOURCE_LIFTS).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#FFB300"),
            PropertyFactory.lineOpacity(0.92f),
            PropertyFactory.lineWidth(3.0f),
            PropertyFactory.lineDasharray(arrayOf(2.2f, 1.8f)),
            PropertyFactory.visibility(liftVisibility)
        )
    )

    // 3b. Skialp / Backcountry SKINNING uphill line (#22E58A dotted/dashed + dark casing)
    style.addLayer(
        LineLayer(LAYER_SKINNING_CASING, SOURCE_SKINNING).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#000000"),
            PropertyFactory.lineOpacity(0.84f),
            PropertyFactory.lineWidth(6.2f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_SKINNING, SOURCE_SKINNING).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#22E58A"),
            PropertyFactory.lineOpacity(0.96f),
            PropertyFactory.lineWidth(3.4f),
            PropertyFactory.lineDasharray(arrayOf(1.2f, 1.5f))
        )
    )

    // 4. Dimmed non-selected ski runs when a specific run is highlighted
    style.addLayer(
        LineLayer(LAYER_SKI_DIM_CASING, SOURCE_SKI_DIM).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#000000"),
            PropertyFactory.lineOpacity(0.28f),
            PropertyFactory.lineWidth(5.8f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_SKI_DIM, SOURCE_SKI_DIM).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(Expression.toColor(Expression.get(SkiMapTrackBuilder.PROP_COLOR))),
            PropertyFactory.lineOpacity(0.32f),
            PropertyFactory.lineWidth(3.2f)
        )
    )

    // 5. Active / highlighted SKIING runs: thick #000000 contrast casing (width + 3dp) + speed gradient
    style.addLayer(
        LineLayer(LAYER_SKI_ACTIVE_CASING, SOURCE_SKI_ACTIVE).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor("#000000"),
            PropertyFactory.lineOpacity(0.92f),
            PropertyFactory.lineWidth(7.6f)
        )
    )
    style.addLayer(
        LineLayer(LAYER_SKI_ACTIVE, SOURCE_SKI_ACTIVE).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(Expression.toColor(Expression.get(SkiMapTrackBuilder.PROP_COLOR))),
            PropertyFactory.lineOpacity(1.0f),
            PropertyFactory.lineWidth(4.6f)
        )
    )

    // 6. Start (#22E58A green) and Finish (#FF2D2D + #FFFFFF target) markers
    style.addLayer(
        CircleLayer(LAYER_START_MARKER, SOURCE_START_MARKER).withProperties(
            PropertyFactory.circleColor("#22E58A"),
            PropertyFactory.circleRadius(6.5f),
            PropertyFactory.circleStrokeColor("#000000"),
            PropertyFactory.circleStrokeWidth(2.5f)
        )
    )
    style.addLayer(
        CircleLayer(LAYER_END_MARKER_OUTER, SOURCE_END_MARKER).withProperties(
            PropertyFactory.circleColor("#FF2D2D"),
            PropertyFactory.circleRadius(7.2f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(2.4f)
        )
    )
    style.addLayer(
        CircleLayer(LAYER_END_MARKER_INNER, SOURCE_END_MARKER).withProperties(
            PropertyFactory.circleColor("#FFFFFF"),
            PropertyFactory.circleRadius(2.6f)
        )
    )

    // 7. Live User Location (topmost z-order): accuracy halo + heading arrow + cyan/white puck
    style.addLayer(
        CircleLayer(LAYER_USER_HALO, SOURCE_USER_LOCATION).withProperties(
            PropertyFactory.circleColor("#00E5FF"),
            PropertyFactory.circleOpacity(0.16f),
            PropertyFactory.circleRadius(Expression.toNumber(Expression.get(PROP_HALO_RADIUS))),
            PropertyFactory.circleStrokeColor("#00E5FF"),
            PropertyFactory.circleStrokeOpacity(0.36f),
            PropertyFactory.circleStrokeWidth(1.2f)
        )
    )
    style.addLayer(
        SymbolLayer(LAYER_USER_HEADING, SOURCE_USER_LOCATION).withProperties(
            PropertyFactory.iconImage(IMAGE_USER_HEADING),
            PropertyFactory.iconSize(0.75f),
            PropertyFactory.iconRotate(Expression.toNumber(Expression.get(PROP_BEARING))),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconOffset(arrayOf(0f, -18f))
        )
    )
    style.addLayer(
        CircleLayer(LAYER_USER_PUCK, SOURCE_USER_LOCATION).withProperties(
            PropertyFactory.circleColor("#00E5FF"),
            PropertyFactory.circleRadius(8.0f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(3.0f)
        )
    )

    // 8. Synchronized Run Replay Rider Puck (topmost interactive chart cursor)
    style.addLayer(
        CircleLayer(LAYER_REPLAY_HALO, SOURCE_REPLAY_CURSOR).withProperties(
            PropertyFactory.circleColor(Expression.toColor(Expression.get(PROP_REPLAY_ACCENT))),
            PropertyFactory.circleOpacity(0.28f),
            PropertyFactory.circleRadius(16.0f),
            PropertyFactory.circleStrokeColor("#000000"),
            PropertyFactory.circleStrokeOpacity(0.75f),
            PropertyFactory.circleStrokeWidth(2.0f)
        )
    )
    style.addLayer(
        CircleLayer(LAYER_REPLAY_PUCK, SOURCE_REPLAY_CURSOR).withProperties(
            PropertyFactory.circleColor("#FFFFFF"),
            PropertyFactory.circleRadius(7.5f),
            PropertyFactory.circleStrokeColor(Expression.toColor(Expression.get(PROP_REPLAY_ACCENT))),
            PropertyFactory.circleStrokeWidth(3.6f)
        )
    )

    // 9. Photo & Group Member Annotation Pins
    style.addLayer(
        CircleLayer(LAYER_CUSTOM_PINS_CIRCLE, SOURCE_CUSTOM_PINS).withProperties(
            PropertyFactory.circleColor(Expression.toColor(Expression.get(PROP_PIN_ACCENT))),
            PropertyFactory.circleRadius(8.0f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(2.6f)
        )
    )
    style.addLayer(
        SymbolLayer(LAYER_CUSTOM_PINS_LABEL, SOURCE_CUSTOM_PINS).withProperties(
            PropertyFactory.textField(Expression.get(PROP_PIN_LABEL)),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(12.0f),
            PropertyFactory.textOffset(arrayOf(0f, 1.45f)),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textColor("#FFFFFF"),
            PropertyFactory.textHaloColor("#070B12"),
            PropertyFactory.textHaloWidth(2.0f),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true)
        )
    )

    // 10. High-Contrast Group Meet-up Pin (rendered above member pins so it never gets hidden)
    style.addLayer(
        CircleLayer(LAYER_MEETUP_PINS_HALO, SOURCE_MEETUP_PINS).withProperties(
            PropertyFactory.circleColor(Expression.toColor(Expression.get(PROP_PIN_ACCENT))),
            PropertyFactory.circleOpacity(0.28f),
            PropertyFactory.circleRadius(20.0f),
            PropertyFactory.circleStrokeColor(Expression.toColor(Expression.get(PROP_PIN_ACCENT))),
            PropertyFactory.circleStrokeOpacity(0.75f),
            PropertyFactory.circleStrokeWidth(1.5f)
        )
    )
    style.addLayer(
        CircleLayer(LAYER_MEETUP_PINS_CORE, SOURCE_MEETUP_PINS).withProperties(
            PropertyFactory.circleColor(Expression.toColor(Expression.get(PROP_PIN_ACCENT))),
            PropertyFactory.circleRadius(10.5f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(3.2f)
        )
    )
    style.addLayer(
        SymbolLayer(LAYER_MEETUP_PINS_LABEL, SOURCE_MEETUP_PINS).withProperties(
            PropertyFactory.textField(Expression.get(PROP_PIN_LABEL)),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(13.5f),
            PropertyFactory.textOffset(arrayOf(0f, 1.75f)),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textColor("#FFFFFF"),
            PropertyFactory.textHaloColor("#070B12"),
            PropertyFactory.textHaloWidth(2.4f),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true)
        )
    )
}

private fun buildAnnotationPinCollection(pins: List<MapAnnotationPin>): FeatureCollection =
    FeatureCollection.fromFeatures(
        pins.map { pin ->
            val combinedLabel = if (!pin.secondaryLabel.isNullOrBlank()) {
                "${pin.label}\n${pin.secondaryLabel}"
            } else {
                pin.label
            }
            Feature.fromGeometry(Point.fromLngLat(pin.longitude, pin.latitude)).apply {
                addStringProperty(PROP_PIN_ACCENT, pin.accentHex)
                addStringProperty(PROP_PIN_LABEL, combinedLabel)
            }
        }
    )

private fun buildUserLocationCollection(marker: LiveUserLocationMarker?): FeatureCollection {
    if (marker == null) return FeatureCollection.fromFeatures(emptyList())
    val haloRadiusDp = ((marker.horizontalAccuracyMeters ?: 12f) * 0.9f).coerceIn(16f, 44f)
    val feature = Feature.fromGeometry(
        Point.fromLngLat(marker.longitude, marker.latitude)
    ).apply {
        addNumberProperty(PROP_HALO_RADIUS, haloRadiusDp)
        addNumberProperty(PROP_BEARING, marker.bearingDeg ?: 0f)
    }
    return FeatureCollection.fromFeature(feature)
}

private fun createHeadingArrowBitmap(): Bitmap {
    val sizePx = 48
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = AndroidCanvas(bitmap)

    val path = AndroidPath().apply {
        moveTo(24f, 4f)
        lineTo(39f, 38f)
        lineTo(24f, 29f)
        lineTo(9f, 38f)
        close()
    }

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF00E5FF.toInt()
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f
        strokeJoin = Paint.Join.ROUND
        color = android.graphics.Color.WHITE
    }

    canvas.drawPath(path, fillPaint)
    canvas.drawPath(path, strokePaint)
    return bitmap
}

private fun fitGeoCoordinatesAfterLayout(
    mapView: MapView,
    map: MapLibreMap,
    coords: List<GeoCoordinate>,
    paddingPx: Int,
    targetTilt: Double,
    animate: Boolean
) {
    if (coords.isEmpty()) return

    val executeFit = {
        runCatching {
            var minLat = Double.POSITIVE_INFINITY
            var maxLat = Double.NEGATIVE_INFINITY
            var minLon = Double.POSITIVE_INFINITY
            var maxLon = Double.NEGATIVE_INFINITY
            for (c in coords) {
                if (c.latitude < minLat) minLat = c.latitude
                if (c.latitude > maxLat) maxLat = c.latitude
                if (c.longitude < minLon) minLon = c.longitude
                if (c.longitude > maxLon) maxLon = c.longitude
            }
            val center = LatLng((minLat + maxLat) / 2.0, (minLon + maxLon) / 2.0)
            val latSpan = maxLat - minLat
            val lonSpan = maxLon - minLon
            val safePadding = if (mapView.width > 0 && mapView.height > 0) {
                paddingPx.coerceAtMost((minOf(mapView.width, mapView.height) / 4).coerceAtLeast(16))
            } else {
                32
            }
            if (latSpan < 0.00035 && lonSpan < 0.00035 || mapView.width <= safePadding * 2) {
                val update = CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(map.cameraPosition)
                        .target(center)
                        .zoom(13.8)
                        .tilt(targetTilt)
                        .build()
                )
                if (animate) map.easeCamera(update, 420) else map.moveCamera(update)
            } else {
                val latPad = max(latSpan * 0.08, 0.0005)
                val lonPad = max(lonSpan * 0.08, 0.0005)
                val bounds = LatLngBounds.from(
                    (maxLat + latPad).coerceAtMost(85.0),
                    (maxLon + lonPad).coerceAtMost(179.999),
                    (minLat - latPad).coerceAtLeast(-85.0),
                    (minLon - lonPad).coerceAtLeast(-179.999)
                )
                val paddingArr = intArrayOf(safePadding, safePadding, safePadding, safePadding)
                val fittedPosition = map.getCameraForLatLngBounds(
                    bounds,
                    paddingArr,
                    map.cameraPosition.bearing,
                    targetTilt
                )
                val update = if (fittedPosition != null) {
                    CameraUpdateFactory.newCameraPosition(fittedPosition)
                } else {
                    CameraUpdateFactory.newLatLngBounds(bounds, safePadding)
                }
                if (animate) map.easeCamera(update, 460) else map.moveCamera(update)
            }
        }
    }

    if (mapView.width > paddingPx * 2 + 24 && mapView.height > paddingPx * 2 + 24) {
        executeFit()
    } else {
        mapView.post { executeFit() }
    }
}

private fun fitCameraAfterLayout(
    mapView: MapView,
    map: MapLibreMap,
    points: List<TrackPoint>,
    paddingPx: Int,
    targetTilt: Double,
    animate: Boolean
) {
    if (points.isEmpty()) return

    val executeFit = {
        runCatching {
            fitCameraSafely(
                mapView = mapView,
                map = map,
                points = points,
                paddingPx = paddingPx,
                targetTilt = targetTilt,
                animate = animate
            )
        }
    }

    if (mapView.width > paddingPx * 2 + 24 && mapView.height > paddingPx * 2 + 24) {
        executeFit()
    } else {
        mapView.post { executeFit() }
    }
}

private fun fitCameraSafely(
    mapView: MapView,
    map: MapLibreMap,
    points: List<TrackPoint>,
    paddingPx: Int,
    targetTilt: Double,
    animate: Boolean
) {
    if (points.isEmpty()) return

    var minLat = Double.POSITIVE_INFINITY
    var maxLat = Double.NEGATIVE_INFINITY
    var minLon = Double.POSITIVE_INFINITY
    var maxLon = Double.NEGATIVE_INFINITY

    for (pt in points) {
        if (pt.latitude < minLat) minLat = pt.latitude
        if (pt.latitude > maxLat) maxLat = pt.latitude
        if (pt.longitude < minLon) minLon = pt.longitude
        if (pt.longitude > maxLon) maxLon = pt.longitude
    }

    val center = LatLng((minLat + maxLat) / 2.0, (minLon + maxLon) / 2.0)
    val latSpan = maxLat - minLat
    val lonSpan = maxLon - minLon

    val safePadding = if (mapView.width > 0 && mapView.height > 0) {
        paddingPx.coerceAtMost((minOf(mapView.width, mapView.height) / 4).coerceAtLeast(16))
    } else {
        32
    }

    if (latSpan < 0.00035 && lonSpan < 0.00035 || mapView.width <= safePadding * 2) {
        val update = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder(map.cameraPosition)
                .target(center)
                .zoom(15.2)
                .tilt(targetTilt)
                .build()
        )
        if (animate) map.easeCamera(update, 420) else map.moveCamera(update)
        return
    }

    val latPad = max(latSpan * 0.08, 0.0003)
    val lonPad = max(lonSpan * 0.08, 0.0003)
    val bounds = LatLngBounds.from(
        (maxLat + latPad).coerceAtMost(85.0),
        (maxLon + lonPad).coerceAtMost(179.999),
        (minLat - latPad).coerceAtLeast(-85.0),
        (minLon - lonPad).coerceAtLeast(-179.999)
    )
    val paddingArr = intArrayOf(safePadding, safePadding, safePadding, safePadding)
    val fittedPosition = map.getCameraForLatLngBounds(
        bounds,
        paddingArr,
        map.cameraPosition.bearing,
        targetTilt
    )
    val update = if (fittedPosition != null) {
        CameraUpdateFactory.newCameraPosition(fittedPosition)
    } else {
        CameraUpdateFactory.newLatLngBounds(bounds, safePadding)
    }
    if (animate) map.easeCamera(update, 460) else map.moveCamera(update)
}

/**
 * Deterministic lifecycle state machine around [MapView] guaranteeing paired
 * `onStart`/`onResume`/`onPause`/`onStop`/`onDestroy` calls and zero native memory leaks.
 */
private class MapViewLifecycleHolder(val mapView: MapView) {

    private enum class Stage {
        CREATED,
        STARTED,
        RESUMED,
        DESTROYED
    }

    private var stage: Stage = Stage.CREATED

    fun syncToCurrentState(state: Lifecycle.State) {
        when {
            state.isAtLeast(Lifecycle.State.RESUMED) -> {
                moveToStarted()
                moveToResumed()
            }
            state.isAtLeast(Lifecycle.State.STARTED) -> {
                moveToStarted()
            }
        }
    }

    fun dispatch(event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_START -> moveToStarted()
            Lifecycle.Event.ON_RESUME -> {
                moveToStarted()
                moveToResumed()
            }
            Lifecycle.Event.ON_PAUSE -> moveToStartedFromResumed()
            Lifecycle.Event.ON_STOP -> {
                moveToStartedFromResumed()
                moveToCreatedFromStarted()
            }
            Lifecycle.Event.ON_DESTROY -> destroy()
            else -> Unit
        }
    }

    fun destroy() {
        if (stage == Stage.DESTROYED) return
        mapView.visibility = View.INVISIBLE
        moveToStartedFromResumed()
        moveToCreatedFromStarted()
        mapView.onDestroy()
        stage = Stage.DESTROYED
    }

    private fun moveToStarted() {
        if (stage == Stage.CREATED) {
            mapView.visibility = View.VISIBLE
            mapView.onStart()
            stage = Stage.STARTED
        }
    }

    private fun moveToResumed() {
        if (stage == Stage.STARTED) {
            mapView.visibility = View.VISIBLE
            mapView.onResume()
            stage = Stage.RESUMED
        }
    }

    private fun moveToStartedFromResumed() {
        if (stage == Stage.RESUMED) {
            mapView.onPause()
            stage = Stage.STARTED
        }
    }

    private fun moveToCreatedFromStarted() {
        if (stage == Stage.STARTED) {
            mapView.visibility = View.INVISIBLE
            mapView.onStop()
            stage = Stage.CREATED
        }
    }
}

@Composable
private fun RadarPlaybackBar(
    frameCount: Int,
    activeFrameIndex: Int,
    frameTimestampText: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    hasError: Boolean,
    onTogglePlay: () -> Unit,
    onSelectFrame: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = OledBlack.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                isLoading && frameCount == 0 -> {
                    Text(
                        text = stringResource(R.string.map_radar_loading),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
                hasError -> {
                    Text(
                        text = stringResource(R.string.map_radar_unavailable),
                        style = MaterialTheme.typography.labelMedium,
                        color = SignalAmber,
                        maxLines = 1
                    )
                }
                frameCount > 0 -> {
                    Surface(
                        onClick = onTogglePlay,
                        shape = CircleShape,
                        color = GlacierCyan,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.map_radar_pause_desc else R.string.map_radar_play_desc
                                ),
                                tint = OnGlacierCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        for (idx in 0 until frameCount) {
                            val isSelected = idx == activeFrameIndex
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 9.dp else 7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) GlacierCyan else TextSecondary.copy(alpha = 0.45f)
                                    )
                                    .clickable { onSelectFrame(idx) }
                            )
                        }
                    }

                    if (!frameTimestampText.isNullOrBlank()) {
                        Text(
                            text = frameTimestampText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1
                        )
                    }

                    Text(
                        text = stringResource(R.string.map_radar_attribution),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun createLiftQueueBadgeBitmap(
    label: String,
    severity: QueueWaitSeverity
): Bitmap {
    val bgColor = when (severity) {
        QueueWaitSeverity.SHORT -> 0xFF16A34A.toInt()
        QueueWaitSeverity.MODERATE -> 0xFFD97706.toInt()
        QueueWaitSeverity.HEAVY -> 0xFFDC2626.toInt()
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textSize = 26f
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    val textWidth = textPaint.measureText(label)
    val horizontalPadding = 16f
    val heightPx = 44
    val widthPx = (textWidth + horizontalPadding * 2f).toInt().coerceAtLeast(64)

    val bitmap = createBitmap(widthPx, heightPx)
    val canvas = AndroidCanvas(bitmap)
    val rect = RectF(2f, 2f, widthPx - 2f, heightPx - 2f)
    val radius = heightPx / 2f

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bgColor
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    canvas.drawRoundRect(rect, radius, radius, fillPaint)
    canvas.drawRoundRect(rect, radius, radius, borderPaint)

    val fm = textPaint.fontMetrics
    val textY = heightPx / 2f - (fm.ascent + fm.descent) / 2f
    canvas.drawText(label, widthPx / 2f, textY, textPaint)
    return bitmap
}

/**
 * Process-wide in-memory cache for parsed offline OSM GeoJSON overlays and generated MapLibre
 * style JSON strings so returning to the Recording screen (e.g. Back from Snow Forecast) never
 * re-parses cached resort GeoJSON files or regenerates style JSON from scratch.
 */
private object SkiMapOverlayMemoryCache {

    private data class CachedLocalOsmOverlays(
        val signature: String,
        val collections: LocalOsmOverlayCollections
    )

    private val styleJsonCache = ConcurrentHashMap<String, String>()
    private val localOsmCache = AtomicReference<CachedLocalOsmOverlays?>(null)

    suspend fun getOrBuildStyleJson(
        signature: String,
        builder: suspend () -> String
    ): String {
        styleJsonCache[signature]?.let { return it }
        val built = builder()
        styleJsonCache[signature] = built
        return built
    }

    fun buildLocalOsmSignature(
        caches: List<OsmAreaCache>,
        resolvedScheme: app.pistelab.android.domain.model.ResolvedPisteColorScheme,
        isDarkMap: Boolean
    ): String = buildString(caches.size * 32 + 24) {
        append(resolvedScheme.name)
        append('|')
        append(isDarkMap)
        for (cache in caches) {
            append('|')
            append(cache.areaKey)
            append(':')
            append(cache.fetchedAtEpochMs)
        }
    }

    fun getLocalOsmOverlays(signature: String): LocalOsmOverlayCollections? {
        val current = localOsmCache.get() ?: return null
        return if (current.signature == signature) current.collections else null
    }

    fun putLocalOsmOverlays(signature: String, collections: LocalOsmOverlayCollections) {
        localOsmCache.set(CachedLocalOsmOverlays(signature, collections))
    }
}
