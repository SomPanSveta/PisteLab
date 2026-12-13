package app.pistelab.android.ui.replay

import android.annotation.SuppressLint
import android.view.MotionEvent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.replay.ReplayFrame
import app.pistelab.android.domain.replay.ReplaySamplePoint
import app.pistelab.android.domain.replay.ReplayTimeline
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.map.MapLibreInitializer
import app.pistelab.android.ui.map.SkiMapBaseStyle
import app.pistelab.android.ui.map.SkiMapDependenciesEntryPoint
import app.pistelab.android.ui.map.SkiMapStyleBuilder
import app.pistelab.android.ui.map.SpeedColorInterpolator
import dagger.hilt.android.EntryPointAccessors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.flowOf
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
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val REPLAY_SOURCE_GHOST = "pistelab-replay-ghost-source"
private const val REPLAY_LAYER_GHOST = "pistelab-replay-ghost-layer"

private const val REPLAY_SOURCE_LIFT_TRAIL = "pistelab-replay-lift-trail-source"
private const val REPLAY_LAYER_LIFT_TRAIL = "pistelab-replay-lift-trail-layer"

private const val REPLAY_SOURCE_SKI_TRAIL = "pistelab-replay-ski-trail-source"
private const val REPLAY_LAYER_SKI_TRAIL_CASING = "pistelab-replay-ski-trail-casing-layer"
private const val REPLAY_LAYER_SKI_TRAIL = "pistelab-replay-ski-trail-layer"

private const val REPLAY_SOURCE_START = "pistelab-replay-start-source"
private const val REPLAY_LAYER_START = "pistelab-replay-start-layer"

private const val REPLAY_SOURCE_SKIER = "pistelab-replay-skier-source"
private const val REPLAY_LAYER_SKIER_HALO = "pistelab-replay-skier-halo-layer"
private const val REPLAY_LAYER_SKIER_PUCK = "pistelab-replay-skier-puck-layer"

private const val PROP_TRAIL_COLOR = "trailColor"
private const val PROP_SKIER_ACCENT = "skierAccent"
private const val PROP_SKIER_HALO_RADIUS = "skierHaloRadius"

/**
 * Interactive MapLibre 2D/3D Flyover map for [RunReplayScreen].
 *
 * Uses PisteLab's API-key-free OpenFreeMap winter style + AWS Terrarium hillshade, renders a faint
 * ghost preview of the entire route, animates a progressive speed-colored trail behind the pulsing
 * skier marker, and smoothly tracks the skier camera with automatic 2D/3D pitch & bearing flyover.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
internal fun RunReplayMapView(
    timeline: ReplayTimeline,
    frame: ReplayFrame?,
    is3dFlyover: Boolean,
    isFollowingCamera: Boolean,
    onUserMapGesture: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (LocalInspectionMode.current) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.replay_screen_title),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val dragSlopPx = remember(density) { with(density) { 18.dp.toPx() } }
    val boundsPaddingPx = remember(density) { with(density) { 64.dp.roundToPx() } }

    remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        true
    }
    val selectedBaseStyle by MapLibreInitializer.selectedBaseStyle.collectAsStateWithLifecycle()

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

    var vectorFallbackOverride by remember { mutableStateOf<SkiMapBaseStyle?>(null) }
    LaunchedEffect(selectedBaseStyle) {
        vectorFallbackOverride = null
    }
    val effectiveBaseStyle = vectorFallbackOverride ?: selectedBaseStyle

    val refSample = timeline.samples.firstOrNull()
    val resolvedPisteScheme = remember(userPreferences.pisteColorScheme, refSample) {
        PisteDifficultyMapper.resolveColorScheme(
            preference = userPreferences.pisteColorScheme,
            latitude = refSample?.latitude,
            longitude = refSample?.longitude
        )
    }

    val currentGestureCallback by rememberUpdatedState(onUserMapGesture)
    val currentEffectiveStyle by rememberUpdatedState(effectiveBaseStyle)
    val currentFallbackOverride by rememberUpdatedState(vectorFallbackOverride)

    val pulseTransition = rememberInfiniteTransition(label = "replaySkierPulse")
    val haloRadius by pulseTransition.animateFloat(
        initialValue = 13f,
        targetValue = 25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "replaySkierHaloRadius"
    )

    val lifecycleHolder = remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        var touchDownX = 0f
        var touchDownY = 0f
        var dragReported = false

        val options = MapLibreMapOptions.createFromAttributes(context, null)
            .textureMode(true)

        ReplayMapLifecycleHolder(
            MapView(context, options).apply {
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
                                currentGestureCallback()
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                            if (!dragReported &&
                                (abs(event.x - touchDownX) > dragSlopPx ||
                                    abs(event.y - touchDownY) > dragSlopPx)
                            ) {
                                dragReported = true
                                currentGestureCallback()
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
    var lastApplied3d by remember { mutableStateOf<Boolean?>(null) }
    var initialCameraSet by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, lifecycleHolder) {
        val failListener = MapView.OnDidFailLoadingMapListener {
            val baseStyle = currentEffectiveStyle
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

    LaunchedEffect(lifecycleHolder) {
        lifecycleHolder.mapView.getMapAsync { map ->
            map.uiSettings.apply {
                isCompassEnabled = false
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
                isLogoEnabled = false
                isAttributionEnabled = false
            }
            mapLibreMap = map
        }
    }

    // Load OpenFreeMap winter style + Terrarium hillshade + ski pistes
    LaunchedEffect(mapLibreMap, effectiveBaseStyle, resolvedPisteScheme) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val signature = "${effectiveBaseStyle.name}|${resolvedPisteScheme.name}"
        if (appliedStyleSignature == signature) return@LaunchedEffect
        appliedStyleSignature = signature

        val styleJson = SkiMapStyleBuilder.buildStyleJson(
            baseStyle = effectiveBaseStyle,
            resolvedPisteScheme = resolvedPisteScheme
        )
        map.setStyle(Style.Builder().fromJson(styleJson)) { loadedStyle ->
            ensureReplayLayersInstalled(
                style = loadedStyle,
                isDarkMap = effectiveBaseStyle.isDarkTheme
            )
            styleReadyEpoch += 1
        }
    }

    // Precompute full-route ghost polyline & start marker once per timeline
    val ghostAndStart = remember(timeline) {
        val samples = timeline.samples
        val ghostCollection = if (samples.size >= 2) {
            val stride = max(1, samples.size / 400)
            val coords = ArrayList<Point>((samples.size / stride) + 2)
            var idx = 0
            while (idx < samples.lastIndex) {
                coords.add(Point.fromLngLat(samples[idx].longitude, samples[idx].latitude))
                idx += stride
            }
            coords.add(Point.fromLngLat(samples.last().longitude, samples.last().latitude))
            FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(coords)))
        } else {
            FeatureCollection.fromFeatures(emptyList())
        }

        val startCollection = samples.firstOrNull()?.let { first ->
            FeatureCollection.fromFeature(
                Feature.fromGeometry(Point.fromLngLat(first.longitude, first.latitude))
            )
        } ?: FeatureCollection.fromFeatures(emptyList())

        ghostCollection to startCollection
    }

    // Push static ghost track + start dot when style becomes ready
    LaunchedEffect(mapLibreMap, styleReadyEpoch, ghostAndStart) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect
        map.getStyle { style ->
            ensureReplayLayersInstalled(style, effectiveBaseStyle.isDarkTheme)
            style.getSourceAs<GeoJsonSource>(REPLAY_SOURCE_GHOST)?.setGeoJson(ghostAndStart.first)
            style.getSourceAs<GeoJsonSource>(REPLAY_SOURCE_START)?.setGeoJson(ghostAndStart.second)
        }
    }

    // Update progressive speed-colored trail & pulsing skier marker as frame advances
    LaunchedEffect(mapLibreMap, styleReadyEpoch, frame, haloRadius) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val currentFrame = frame ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect

        val (skiTrailCollection, liftTrailCollection) = buildProgressiveTrailCollections(
            timeline = timeline,
            frame = currentFrame
        )
        val skierAccentHex = resolveReplayAccentHex(
            state = currentFrame.activityState,
            speedMps = currentFrame.speedMps,
            peakSpeedMps = max(timeline.maxSpeedMps, 12f)
        )
        val skierFeature = Feature.fromGeometry(
            Point.fromLngLat(currentFrame.longitude, currentFrame.latitude)
        ).apply {
            addStringProperty(PROP_SKIER_ACCENT, skierAccentHex)
            addNumberProperty(PROP_SKIER_HALO_RADIUS, haloRadius)
        }
        val skierCollection = FeatureCollection.fromFeature(skierFeature)

        map.getStyle { style ->
            style.getSourceAs<GeoJsonSource>(REPLAY_SOURCE_SKI_TRAIL)?.setGeoJson(skiTrailCollection)
            style.getSourceAs<GeoJsonSource>(REPLAY_SOURCE_LIFT_TRAIL)?.setGeoJson(liftTrailCollection)
            style.getSourceAs<GeoJsonSource>(REPLAY_SOURCE_SKIER)?.setGeoJson(skierCollection)
        }
    }

    // Smooth camera flyover tracking (3D pitch + downhill bearing OR 2D top-down)
    LaunchedEffect(mapLibreMap, styleReadyEpoch, frame, is3dFlyover, isFollowingCamera) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val currentFrame = frame ?: return@LaunchedEffect
        if (styleReadyEpoch == 0) return@LaunchedEffect

        val modeChanged = lastApplied3d != null && lastApplied3d != is3dFlyover
        lastApplied3d = is3dFlyover

        if (!isFollowingCamera && initialCameraSet) {
            if (modeChanged) {
                val updated = CameraPosition.Builder(map.cameraPosition)
                    .tilt(if (is3dFlyover) currentFrame.cameraTarget.pitchDeg else 0.0)
                    .build()
                runCatching { map.easeCamera(CameraUpdateFactory.newCameraPosition(updated), 380) }
            }
            return@LaunchedEffect
        }

        val target = currentFrame.cameraTarget
        val cameraPosition = CameraPosition.Builder()
            .target(LatLng(target.latitude, target.longitude))
            .zoom(target.zoom)
            .tilt(target.pitchDeg)
            .bearing(target.bearingDeg)
            .build()
        val update = CameraUpdateFactory.newCameraPosition(cameraPosition)

        if (!initialCameraSet) {
            initialCameraSet = true
            // Frame initial camera immediately (fallback to bounds if non-follow)
            if (timeline.samples.size >= 2 && !is3dFlyover) {
                val boundsBuilder = LatLngBounds.Builder()
                timeline.samples.forEach { boundsBuilder.include(LatLng(it.latitude, it.longitude)) }
                runCatching {
                    map.moveCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), boundsPaddingPx))
                }.onFailure {
                    runCatching { map.moveCamera(update) }
                }
            } else {
                runCatching { map.moveCamera(update) }
            }
        } else if (modeChanged) {
            runCatching { map.easeCamera(update, 420) }
        } else {
            runCatching { map.moveCamera(update) }
        }
    }

    AndroidView(
        factory = { lifecycleHolder.mapView },
        modifier = modifier.fillMaxSize()
    )
}

private fun ensureReplayLayersInstalled(
    style: Style,
    isDarkMap: Boolean
) {
    if (style.getSource(REPLAY_SOURCE_GHOST) == null) {
        style.addSource(GeoJsonSource(REPLAY_SOURCE_GHOST))
    }
    if (style.getSource(REPLAY_SOURCE_LIFT_TRAIL) == null) {
        style.addSource(GeoJsonSource(REPLAY_SOURCE_LIFT_TRAIL))
    }
    if (style.getSource(REPLAY_SOURCE_SKI_TRAIL) == null) {
        style.addSource(GeoJsonSource(REPLAY_SOURCE_SKI_TRAIL))
    }
    if (style.getSource(REPLAY_SOURCE_START) == null) {
        style.addSource(GeoJsonSource(REPLAY_SOURCE_START))
    }
    if (style.getSource(REPLAY_SOURCE_SKIER) == null) {
        style.addSource(GeoJsonSource(REPLAY_SOURCE_SKIER))
    }

    if (style.getLayer(REPLAY_LAYER_GHOST) == null) {
        style.addLayer(
            LineLayer(REPLAY_LAYER_GHOST, REPLAY_SOURCE_GHOST).withProperties(
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor(if (isDarkMap) "#FFFFFF" else "#1E293B"),
                PropertyFactory.lineOpacity(if (isDarkMap) 0.22f else 0.24f),
                PropertyFactory.lineWidth(3.2f)
            )
        )
    }

    if (style.getLayer(REPLAY_LAYER_LIFT_TRAIL) == null) {
        style.addLayer(
            LineLayer(REPLAY_LAYER_LIFT_TRAIL, REPLAY_SOURCE_LIFT_TRAIL).withProperties(
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor("#FFB300"),
                PropertyFactory.lineOpacity(0.9f),
                PropertyFactory.lineWidth(3.0f),
                PropertyFactory.lineDasharray(arrayOf(2.2f, 1.8f))
            )
        )
    }

    if (style.getLayer(REPLAY_LAYER_SKI_TRAIL_CASING) == null) {
        style.addLayer(
            LineLayer(REPLAY_LAYER_SKI_TRAIL_CASING, REPLAY_SOURCE_SKI_TRAIL).withProperties(
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor("#000000"),
                PropertyFactory.lineOpacity(0.88f),
                PropertyFactory.lineWidth(8.0f)
            )
        )
    }

    if (style.getLayer(REPLAY_LAYER_SKI_TRAIL) == null) {
        style.addLayer(
            LineLayer(REPLAY_LAYER_SKI_TRAIL, REPLAY_SOURCE_SKI_TRAIL).withProperties(
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor(Expression.toColor(Expression.get(PROP_TRAIL_COLOR))),
                PropertyFactory.lineOpacity(1.0f),
                PropertyFactory.lineWidth(4.8f)
            )
        )
    }

    if (style.getLayer(REPLAY_LAYER_START) == null) {
        style.addLayer(
            CircleLayer(REPLAY_LAYER_START, REPLAY_SOURCE_START).withProperties(
                PropertyFactory.circleColor("#22E58A"),
                PropertyFactory.circleRadius(6.0f),
                PropertyFactory.circleStrokeColor("#000000"),
                PropertyFactory.circleStrokeWidth(2.2f)
            )
        )
    }

    if (style.getLayer(REPLAY_LAYER_SKIER_HALO) == null) {
        style.addLayer(
            CircleLayer(REPLAY_LAYER_SKIER_HALO, REPLAY_SOURCE_SKIER).withProperties(
                PropertyFactory.circleColor(Expression.toColor(Expression.get(PROP_SKIER_ACCENT))),
                PropertyFactory.circleOpacity(0.32f),
                PropertyFactory.circleRadius(Expression.get(PROP_SKIER_HALO_RADIUS)),
                PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP)
            )
        )
    }

    if (style.getLayer(REPLAY_LAYER_SKIER_PUCK) == null) {
        style.addLayer(
            CircleLayer(REPLAY_LAYER_SKIER_PUCK, REPLAY_SOURCE_SKIER).withProperties(
                PropertyFactory.circleColor(Expression.toColor(Expression.get(PROP_SKIER_ACCENT))),
                PropertyFactory.circleRadius(8.5f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(3.0f),
                PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP)
            )
        )
    }
}

private fun buildProgressiveTrailCollections(
    timeline: ReplayTimeline,
    frame: ReplayFrame
): Pair<FeatureCollection, FeatureCollection> {
    val samples = timeline.samples
    if (samples.size < 2) {
        val empty = FeatureCollection.fromFeatures(emptyList())
        return empty to empty
    }

    val endIdx = frame.activeTrailIndex.coerceIn(0, samples.lastIndex)
    val peakSpeed = max(timeline.maxSpeedMps, 12f)

    // Keep MapLibre GeoJSON lightweight at 30fps by bounding sub-segment count (~96 max chunks)
    val stride = max(1, (endIdx + 1) / 96)
    val skiFeatures = ArrayList<Feature>(96)
    val liftFeatures = ArrayList<Feature>(16)

    var idx = 0
    while (idx < endIdx) {
        val nextIdx = min(idx + stride, endIdx)
        val sliceStart = samples[idx]
        val isLift = sliceStart.activityState == ActivityState.LIFT
        val pts = ArrayList<Point>(nextIdx - idx + 1)
        var speedSum = 0f
        for (j in idx..nextIdx) {
            val s = samples[j]
            pts.add(Point.fromLngLat(s.longitude, s.latitude))
            speedSum += s.speedMps
        }
        val avgSpeed = speedSum / pts.size.toFloat()
        if (isLift) {
            liftFeatures.add(Feature.fromGeometry(LineString.fromLngLats(pts)))
        } else {
            val colorHex = resolveReplayAccentHex(sliceStart.activityState, avgSpeed, peakSpeed)
            skiFeatures.add(
                Feature.fromGeometry(LineString.fromLngLats(pts)).apply {
                    addStringProperty(PROP_TRAIL_COLOR, colorHex)
                }
            )
        }
        idx = nextIdx
    }

    // Bridge last vertex smoothly to the live interpolated skier coordinate
    val anchor: ReplaySamplePoint = samples[endIdx]
    val tailPts = listOf(
        Point.fromLngLat(anchor.longitude, anchor.latitude),
        Point.fromLngLat(frame.longitude, frame.latitude)
    )
    if (frame.activityState == ActivityState.LIFT) {
        liftFeatures.add(Feature.fromGeometry(LineString.fromLngLats(tailPts)))
    } else {
        val tailColor = resolveReplayAccentHex(frame.activityState, frame.speedMps, peakSpeed)
        skiFeatures.add(
            Feature.fromGeometry(LineString.fromLngLats(tailPts)).apply {
                addStringProperty(PROP_TRAIL_COLOR, tailColor)
            }
        )
    }

    return FeatureCollection.fromFeatures(skiFeatures) to FeatureCollection.fromFeatures(liftFeatures)
}

private fun resolveReplayAccentHex(
    state: ActivityState,
    speedMps: Float,
    peakSpeedMps: Float
): String = when (state) {
    ActivityState.LIFT -> "#FFB300"
    ActivityState.SKINNING -> "#22E58A"
    else -> SpeedColorInterpolator.colorHexForSpeed(speedMps, peakSpeedMps)
}

private class ReplayMapLifecycleHolder(val mapView: MapView) {
    private var started = false
    private var resumed = false
    private var destroyed = false

    fun syncToCurrentState(current: Lifecycle.State) {
        if (destroyed) return
        if (current.isAtLeast(Lifecycle.State.STARTED) && !started) {
            mapView.onStart()
            started = true
        }
        if (current.isAtLeast(Lifecycle.State.RESUMED) && !resumed) {
            mapView.onResume()
            resumed = true
        }
    }

    fun dispatch(event: Lifecycle.Event) {
        if (destroyed) return
        when (event) {
            Lifecycle.Event.ON_START -> {
                if (!started) {
                    mapView.onStart()
                    started = true
                }
            }
            Lifecycle.Event.ON_RESUME -> {
                if (!started) {
                    mapView.onStart()
                    started = true
                }
                if (!resumed) {
                    mapView.onResume()
                    resumed = true
                }
            }
            Lifecycle.Event.ON_PAUSE -> {
                if (resumed) {
                    mapView.onPause()
                    resumed = false
                }
            }
            Lifecycle.Event.ON_STOP -> {
                if (resumed) {
                    mapView.onPause()
                    resumed = false
                }
                if (started) {
                    mapView.onStop()
                    started = false
                }
            }
            else -> Unit
        }
    }

    fun destroy() {
        if (destroyed) return
        if (resumed) {
            runCatching { mapView.onPause() }
            resumed = false
        }
        if (started) {
            runCatching { mapView.onStop() }
            started = false
        }
        runCatching { mapView.onDestroy() }
        destroyed = true
    }
}
