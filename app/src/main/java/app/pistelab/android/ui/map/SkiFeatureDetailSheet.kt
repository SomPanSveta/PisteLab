package app.pistelab.android.ui.map

import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.ui.i18n.PisteMarkerShape
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.adaptPisteColorForSurface
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.slovakia.CompactBadgePill
import app.pistelab.android.ui.slovakia.SlovakiaLiveUiMappers
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature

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

private val DASHED_DIAMOND_PATH_EFFECT: PathEffect =
    PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)

internal fun queryTopSkiFeature(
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
internal fun SkiFeatureDetailSheet(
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
    val isDark = LocalPisteLabPalette.current.isDark
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val strokePx = 1.6.dp.toPx()

            val outlineColor = if (isDark) {
                spec.strokeColor ?: Color.White.copy(alpha = 0.85f)
            } else {
                if (spec.strokeColor == null || spec.strokeColor == Color(0xFFF9FAFB)) {
                    Color(0xFF1F2937).copy(alpha = 0.85f)
                } else {
                    spec.strokeColor
                }
            }

            val cachedPath: Path? = when (spec.shape) {
                PisteMarkerShape.DOUBLE_DIAMOND -> {
                    val rx = minOf(w, h) * 0.25f
                    val ry = minOf(w, h) * 0.42f
                    val offset = rx * 0.92f
                    Path().apply {
                        moveTo(cx - offset, cy - ry)
                        lineTo(cx - offset + rx, cy)
                        lineTo(cx - offset, cy + ry)
                        lineTo(cx - offset - rx, cy)
                        close()

                        moveTo(cx + offset, cy - ry)
                        lineTo(cx + offset + rx, cy)
                        lineTo(cx + offset, cy + ry)
                        lineTo(cx + offset - rx, cy)
                        close()
                    }
                }
                PisteMarkerShape.DIAMOND,
                PisteMarkerShape.DIAMOND_EXCLAMATION,
                PisteMarkerShape.DASHED_DIAMOND -> {
                    val r = minOf(w, h) * 0.48f
                    Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r, cy)
                        lineTo(cx, cy + r)
                        lineTo(cx - r, cy)
                        close()
                    }
                }
                PisteMarkerShape.TRIANGLE -> {
                    val r = minOf(w, h) * 0.46f
                    Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r, cy + r * 0.85f)
                        lineTo(cx - r, cy + r * 0.85f)
                        close()
                    }
                }
                PisteMarkerShape.CIRCLE,
                PisteMarkerShape.SQUARE -> null
            }

            val pathStroke = Stroke(
                width = strokePx,
                pathEffect = if (spec.shape == PisteMarkerShape.DASHED_DIAMOND) {
                    DASHED_DIAMOND_PATH_EFFECT
                } else {
                    null
                }
            )
            val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())

            onDrawBehind {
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
                        val path = cachedPath ?: return@onDrawBehind
                        drawPath(path = path, color = spec.fillColor, style = Fill)
                        drawPath(path = path, color = outlineColor, style = pathStroke)
                    }
                    PisteMarkerShape.TRIANGLE -> {
                        val path = cachedPath ?: return@onDrawBehind
                        drawPath(path = path, color = spec.fillColor, style = Fill)
                        spec.strokeColor?.let { stroke ->
                            drawPath(path = path, color = stroke, style = Stroke(width = strokePx))
                        }
                    }
                }
            }
        }
    )
}
