package app.pistelab.android.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.status.QueueWaitSeverity
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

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
internal const val PROP_QUEUE_ICON_ID = "queueIconId"
internal const val RADAR_FRAME_INTERVAL_MS = 700L

internal const val SOURCE_TRIMMED = "pistelab-trimmed-source"
internal const val LAYER_TRIMMED = "pistelab-trimmed-layer"

internal const val SOURCE_CONNECTOR = "pistelab-connector-source"
internal const val LAYER_CONNECTOR_CASING = "pistelab-connector-casing-layer"
internal const val LAYER_CONNECTOR = "pistelab-connector-layer"

internal const val SOURCE_LIFTS = "pistelab-lifts-source"
internal const val LAYER_LIFTS_CASING = "pistelab-lifts-casing-layer"
internal const val LAYER_LIFTS = "pistelab-lifts-layer"

internal const val SOURCE_SKINNING = "pistelab-skinning-source"
internal const val LAYER_SKINNING_CASING = "pistelab-skinning-casing-layer"
internal const val LAYER_SKINNING = "pistelab-skinning-layer"

internal const val SOURCE_SKI_DIM = "pistelab-ski-dim-source"
internal const val LAYER_SKI_DIM_CASING = "pistelab-ski-dim-casing-layer"
internal const val LAYER_SKI_DIM = "pistelab-ski-dim-layer"

internal const val SOURCE_SKI_ACTIVE = "pistelab-ski-active-source"
internal const val LAYER_SKI_ACTIVE_CASING = "pistelab-ski-active-casing-layer"
internal const val LAYER_SKI_ACTIVE = "pistelab-ski-active-layer"

internal const val SOURCE_START_MARKER = "pistelab-start-marker-source"
internal const val LAYER_START_MARKER = "pistelab-start-marker-layer"

internal const val SOURCE_END_MARKER = "pistelab-end-marker-source"
internal const val LAYER_END_MARKER_OUTER = "pistelab-end-marker-outer-layer"
internal const val LAYER_END_MARKER_INNER = "pistelab-end-marker-inner-layer"

internal const val SOURCE_USER_LOCATION = "pistelab-user-location-source"
internal const val LAYER_USER_HALO = "pistelab-user-halo-layer"
internal const val LAYER_USER_HEADING = "pistelab-user-heading-layer"
internal const val LAYER_USER_PUCK = "pistelab-user-puck-layer"

internal const val SOURCE_REPLAY_CURSOR = "pistelab-replay-cursor-source"
internal const val LAYER_REPLAY_HALO = "pistelab-replay-halo-layer"
internal const val LAYER_REPLAY_PUCK = "pistelab-replay-puck-layer"
internal const val PROP_REPLAY_ACCENT = "replayAccent"

internal const val SOURCE_CUSTOM_PINS = "pistelab-custom-pins-source"
internal const val LAYER_CUSTOM_PINS_CIRCLE = "pistelab-custom-pins-circle-layer"
internal const val LAYER_CUSTOM_PINS_LABEL = "pistelab-custom-pins-label-layer"
internal const val SOURCE_MEETUP_PINS = "pistelab-meetup-pins-source"
internal const val LAYER_MEETUP_PINS_HALO = "pistelab-meetup-pins-halo-layer"
internal const val LAYER_MEETUP_PINS_CORE = "pistelab-meetup-pins-core-layer"
internal const val LAYER_MEETUP_PINS_LABEL = "pistelab-meetup-pins-label-layer"
internal const val PROP_PIN_ACCENT = "pinAccent"
internal const val PROP_PIN_LABEL = "pinLabel"

internal const val IMAGE_USER_HEADING = "pistelab-user-heading-arrow"
internal const val PROP_BEARING = "bearing"
internal const val PROP_HALO_RADIUS = "haloRadius"
internal const val PITCH_3D_DEGREES = 52.0
internal const val PITCH_2D_DEGREES = 0.0

internal val EMPTY_FEATURE_COLLECTION: FeatureCollection =
    FeatureCollection.fromFeatures(emptyList())

/**
 * Idempotently installs:
 * 0. Local cached OSM interactive GeoJSON pistes & lifts layers (immediately above basemap/hillshade/OpenSnowMap),
 * 1..10. User GPS track, markers, live location puck, replay cursor, and annotation pins strictly ABOVE all map & ski layers.
 */
internal fun ensureOverlayLayersInstalled(
    style: Style,
    hideLifts: Boolean,
    isDarkMap: Boolean
) {
    if (style.getSource(SOURCE_SKI_ACTIVE) != null) return

    style.addSource(GeoJsonSource(SOURCE_LOCAL_OSM_RUNS, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_LOCAL_OSM_LIFTS, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_COMPLETION_UNSKIED, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_COMPLETION_DONE, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_STATUS_OPEN, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_STATUS_WIND_HOLD, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_STATUS_CLOSED, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_LIFT_QUEUE_BADGES, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_TRIMMED, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_CONNECTOR, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_LIFTS, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_SKINNING, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_SKI_DIM, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_SKI_ACTIVE, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_START_MARKER, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_END_MARKER, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_USER_LOCATION, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_REPLAY_CURSOR, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_CUSTOM_PINS, EMPTY_FEATURE_COLLECTION))
    style.addSource(GeoJsonSource(SOURCE_MEETUP_PINS, EMPTY_FEATURE_COLLECTION))

    if (style.getImage(IMAGE_USER_HEADING) == null) {
        style.addImage(IMAGE_USER_HEADING, SkiMapOverlayMemoryCache.getOrCreateHeadingArrowBitmap())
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

    // 0c. Live Open/Wind-Hold/Closed Status Overlay (3 separate constant-paint GeoJSON layers)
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

    // 5. Active / highlighted SKIING runs: thick #000000 contrast casing + speed gradient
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

internal fun buildAnnotationPinCollection(pins: List<MapAnnotationPin>): FeatureCollection {
    if (pins.isEmpty()) return EMPTY_FEATURE_COLLECTION
    return FeatureCollection.fromFeatures(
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
}

internal fun buildUserLocationCollection(marker: LiveUserLocationMarker?): FeatureCollection {
    if (marker == null) return EMPTY_FEATURE_COLLECTION
    val haloRadiusDp = ((marker.horizontalAccuracyMeters ?: 12f) * 0.9f).coerceIn(16f, 44f)
    val feature = Feature.fromGeometry(
        Point.fromLngLat(marker.longitude, marker.latitude)
    ).apply {
        addNumberProperty(PROP_HALO_RADIUS, haloRadiusDp)
        addNumberProperty(PROP_BEARING, marker.bearingDeg ?: 0f)
    }
    return FeatureCollection.fromFeature(feature)
}

internal fun createHeadingArrowBitmap(): Bitmap {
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

internal fun createLiftQueueBadgeBitmap(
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

internal fun fitGeoCoordinatesAfterLayout(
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

internal fun fitCameraAfterLayout(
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
internal class MapViewLifecycleHolder(val mapView: MapView) {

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

/**
 * Process-wide in-memory cache for parsed offline OSM GeoJSON overlays, generated MapLibre style
 * JSON strings, and small immutable icon/badge bitmaps so navigating across screens or switching
 * map styles never repeats GeoJSON parsing or Android `Bitmap` rasterization on the UI thread.
 */
internal object SkiMapOverlayMemoryCache {

    private data class CachedLocalOsmOverlays(
        val signature: String,
        val collections: LocalOsmOverlayCollections
    )

    private val styleJsonCache = ConcurrentHashMap<String, String>()
    private val localOsmCache = AtomicReference<CachedLocalOsmOverlays?>(null)
    private val headingArrowRef = AtomicReference<Bitmap?>(null)
    private val queueBadgeCache = ConcurrentHashMap<String, Bitmap>()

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
        resolvedScheme: ResolvedPisteColorScheme,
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

    fun getOrCreateHeadingArrowBitmap(): Bitmap {
        headingArrowRef.get()?.takeIf { !it.isRecycled }?.let { return it }
        val created = createHeadingArrowBitmap()
        headingArrowRef.set(created)
        return created
    }

    fun getOrCreateLiftQueueBadgeBitmap(
        label: String,
        severity: QueueWaitSeverity
    ): Bitmap {
        val key = "${severity.name}|$label"
        queueBadgeCache[key]?.takeIf { !it.isRecycled }?.let { return it }
        if (queueBadgeCache.size >= 64) {
            queueBadgeCache.clear()
        }
        val created = createLiftQueueBadgeBitmap(label = label, severity = severity)
        queueBadgeCache[key] = created
        return created
    }
}
