package app.pistelab.android.ui.tracking

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.group.GroupMeetupNavigationBanner
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnRescueRedContainer
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


@Composable
internal fun OverviewHudBody(state: LiveTrackingUiState) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current
    val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)
    val isHumanPowered = state.selectedSkiMode.hasHumanPoweredAscent

    val slopeAccentColor = SignalAmber
    val slopeValueColor = TextPrimary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        if (state.livePisteHud != null || state.liveCurrentRun != null) {
            LivePisteHudCard(
                piste = state.livePisteHud,
                currentRun = state.liveCurrentRun
            )
        }

        // 1. Dominant Hero Live Speed Display + Clean Ski / Total Elapsed Time
        BentoCard(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isHumanPowered && state.activityState == ActivityState.SKINNING) AlpineGreen else GlacierCyan)
                    )
                    Text(
                        text = stringResource(R.string.tracking_metric_speed),
                        style = telemetryType.kpiLabel,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.heartRateBpm != null || state.isHrSensorPaired) {
                        val hrText = state.heartRateBpm?.let { bpm ->
                            stringResource(R.string.tracking_hr_bpm_format, bpm)
                        } ?: stringResource(R.string.tracking_hr_waiting_short)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = RescueRedContainer,
                            border = BorderStroke(1.dp, RescueRed.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = "♥ $hrText",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = RescueRed,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(
                            R.string.tracking_active_time_split_format,
                            state.activeSkiTimeText.asString(),
                            state.totalElapsedTimeText.asString()
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Text(
                    text = if (state.hasValidGpsFix) state.currentSpeed.numericText else dash,
                    style = telemetryType.heroLiveSpeed,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.hasValidGpsFix) {
                    Text(
                        text = stringResource(state.currentSpeed.unitResId),
                        style = telemetryType.heroLiveUnit,
                        color = GlacierCyan,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp, bottom = 12.dp)
                    )
                }
            }

            if (state.lastCompletedRunText != null) {
                BentoHairlineDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = state.lastCompletedRunText.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. Borderless Bento Hero KPI Strip
        BentoCard(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
        ) {
            if (isHumanPowered) {
                // Skialp primary metrics: Ascent (↑) | VAM (m/h) | Clean Ski Distance
                if (columns >= 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.skitour_metric_ascent),
                            valueText = state.totalAscent.numericText,
                            unitText = stringResource(state.totalAscent.unitResId),
                            accentColor = AlpineGreen,
                            valueColor = AlpineGreen,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.skitour_metric_vam),
                            valueText = state.liveVam.numericText,
                            unitText = stringResource(state.liveVam.unitResId),
                            accentColor = AlpineGreen,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.history_season_metric_distance),
                            valueText = state.skiDistance.numericText,
                            unitText = stringResource(state.skiDistance.unitResId),
                            accentColor = GlacierCyan,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoKpiMetric(
                                label = stringResource(R.string.skitour_metric_ascent),
                                valueText = state.totalAscent.numericText,
                                unitText = stringResource(state.totalAscent.unitResId),
                                accentColor = AlpineGreen,
                                valueColor = AlpineGreen,
                                valueStyle = telemetryType.heroKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                            BentoKpiMetric(
                                label = stringResource(R.string.skitour_metric_vam),
                                valueText = state.liveVam.numericText,
                                unitText = stringResource(state.liveVam.unitResId),
                                accentColor = AlpineGreen,
                                valueStyle = telemetryType.heroKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        BentoHairlineDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoKpiMetric(
                                label = stringResource(R.string.history_season_metric_distance),
                                valueText = state.skiDistance.numericText,
                                unitText = stringResource(state.skiDistance.unitResId),
                                accentColor = GlacierCyan,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                            BentoKpiMetric(
                                label = stringResource(R.string.tracking_metric_vertical_drop),
                                valueText = state.verticalDrop.numericText,
                                unitText = stringResource(state.verticalDrop.unitResId),
                                accentColor = GlacierCyan,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else if (columns >= 3) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_distance),
                        valueText = state.skiDistance.numericText,
                        unitText = stringResource(state.skiDistance.unitResId),
                        accentColor = GlacierCyan,
                        valueColor = GlacierCyan,
                        valueStyle = telemetryType.heroKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_vertical_drop),
                        valueText = state.verticalDrop.numericText,
                        unitText = stringResource(state.verticalDrop.unitResId),
                        accentColor = AlpineGreen,
                        valueStyle = telemetryType.heroKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_runs),
                        valueText = state.runCountNumber.toString(),
                        unitText = null,
                        accentColor = SignalAmber,
                        valueStyle = telemetryType.heroKpiValue,
                        modifier = Modifier.weight(0.75f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.history_season_metric_distance),
                            valueText = state.skiDistance.numericText,
                            unitText = stringResource(state.skiDistance.unitResId),
                            accentColor = GlacierCyan,
                            valueColor = GlacierCyan,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_vertical_drop),
                            valueText = state.verticalDrop.numericText,
                            unitText = stringResource(state.verticalDrop.unitResId),
                            accentColor = AlpineGreen,
                            valueStyle = telemetryType.heroKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    BentoHairlineDivider()
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_runs),
                        valueText = state.runCountText.asString(),
                        unitText = null,
                        accentColor = SignalAmber,
                        valueStyle = telemetryType.bentoKpiValue
                    )
                }
            }

            BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Compact secondary strip: Max speed / Descent • Elevation • Slope (color-coded for avalanche tiers)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isHumanPowered) {
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_vertical_drop),
                        valueText = state.verticalDrop.numericText,
                        unitText = stringResource(state.verticalDrop.unitResId),
                        accentColor = GlacierCyan,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    BentoKpiMetric(
                        label = stringResource(R.string.tracking_metric_max_speed),
                        valueText = state.maxSpeed.numericText,
                        unitText = stringResource(state.maxSpeed.unitResId),
                        accentColor = GlacierCyan,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                }
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_altitude),
                    valueText = if (state.hasValidAltitudeFix) state.altitude.numericText else dash,
                    unitText = if (state.hasValidAltitudeFix) {
                        stringResource(state.altitude.unitResId)
                    } else {
                        null
                    },
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.tracking_metric_slope),
                    valueText = if (state.hasValidGpsFix) state.slope.numericText else dash,
                    unitText = if (state.hasValidGpsFix) {
                        stringResource(state.slope.unitResId)
                    } else {
                        null
                    },
                    compactUnit = state.slope.compactUnit,
                    accentColor = slopeAccentColor,
                    valueColor = slopeValueColor,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(0.85f)
                )
            }
        }

        // 3. Live Day Elevation Profile + Max/Min Altitude & Max Slope
        if (state.maxAltitude != null || state.liveElevationProfileMeters.size >= 2) {
            LiveDayElevationProfileCard(
                samples = state.liveElevationProfileMeters,
                maxSlope = state.maxSlope,
                maxAltitude = state.maxAltitude,
                minAltitude = state.minAltitude
            )
        }
    }
}

@Composable
private fun LiveDayElevationProfileCard(
    samples: List<Float>,
    maxSlope: FormattedQuantity?,
    maxAltitude: FormattedQuantity?,
    minAltitude: FormattedQuantity?
) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.tracking_elevation_profile_title),
                style = telemetryType.kpiLabel,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            maxSlope?.let { slope ->
                val unit = stringResource(slope.unitResId)
                val formatted = if (slope.compactUnit) {
                    "${slope.numericText}$unit"
                } else {
                    "${slope.numericText} $unit"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(SignalAmber)
                    )
                    Text(
                        text = "${stringResource(R.string.tracking_metric_max_slope)} $formatted",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = SignalAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (samples.size >= 2) {
            val gridColor = BorderSubtle.copy(alpha = 0.55f)
            val chartColor = GlacierCyan
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .height(84.dp)
                    .drawWithCache {
                        val minVal = samples.minOrNull()
                        val maxVal = samples.maxOrNull()
                        if (minVal == null || maxVal == null) {
                            return@drawWithCache onDrawBehind {}
                        }
                        val span = (maxVal - minVal).coerceAtLeast(10f)
                        val topPad = 6.dp.toPx()
                        val bottomPad = 6.dp.toPx()
                        val drawHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                        val gridStroke = 1.dp.toPx()
                        val dotRadius = 3.5.dp.toPx()

                        val linePath = Path()
                        val fillPath = Path()
                        var lastX = 0f
                        var lastY = topPad + drawHeight

                        samples.forEachIndexed { index, alt ->
                            val x = index * stepX
                            val normalized = ((alt - minVal) / span).coerceIn(0f, 1f)
                            val y = topPad + drawHeight * (1f - normalized)
                            if (index == 0) {
                                linePath.moveTo(x, y)
                                fillPath.moveTo(x, size.height)
                                fillPath.lineTo(x, y)
                            } else {
                                linePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                            lastX = x
                            lastY = y
                        }
                        fillPath.lineTo(lastX, size.height)
                        fillPath.close()

                        val fillBrush = Brush.verticalGradient(
                            colors = listOf(
                                chartColor.copy(alpha = 0.28f),
                                chartColor.copy(alpha = 0.02f)
                            ),
                            startY = topPad,
                            endY = size.height
                        )
                        val lineStroke = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )

                        onDrawBehind {
                            for (i in 0..2) {
                                val y = topPad + (drawHeight * i / 2f)
                                drawLine(
                                    color = gridColor,
                                    start = Offset(0f, y),
                                    end = Offset(size.width, y),
                                    strokeWidth = gridStroke
                                )
                            }
                            drawPath(path = fillPath, brush = fillBrush)
                            drawPath(path = linePath, color = chartColor, style = lineStroke)
                            drawCircle(
                                color = chartColor,
                                radius = dotRadius,
                                center = Offset(lastX, lastY)
                            )
                        }
                    }
            )
        }

        if (maxAltitude != null || minAltitude != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                maxAltitude?.let { maxAlt ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(AlpineGreen)
                        )
                        Text(
                            text = "${stringResource(R.string.tracking_altitude_max_short)} ${maxAlt.numericText} ${stringResource(maxAlt.unitResId)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                minAltitude?.let { minAlt ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(TextSecondary)
                        )
                        Text(
                            text = "${stringResource(R.string.tracking_altitude_min_short)} ${minAlt.numericText} ${stringResource(minAlt.unitResId)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActiveLiveMapBody(
    state: LiveTrackingUiState,
    isFollowingUser: Boolean,
    recenterTrigger: Int,
    onFollowMeClick: () -> Unit,
    onUserMapGesture: () -> Unit,
    onOpenFullscreenMap: () -> Unit,
    onOpenGroupClick: () -> Unit = {},
    onOpenLiveStatusClick: () -> Unit = {},
    onDismissChopokLinkAlert: (String) -> Unit = {}
) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius))
            .background(SurfaceCard)
            .border(
                width = 1.dp,
                color = BorderSubtle,
                shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius)
            )
    ) {
        SkiMapView(
            allPoints = state.liveTrackPoints,
            segments = emptyList(),
            referenceMaxSpeedMps = state.liveReferenceMaxSpeedMps,
            hideLifts = false,
            recenterTrigger = recenterTrigger,
            liveUserLocation = state.liveUserLocation,
            annotationPins = state.groupPins,
            includeFinishMarker = false,
            followUserLocation = isFollowingUser,
            onUserMapGesture = onUserMapGesture,
            modifier = Modifier.fillMaxSize()
        )

        // Floating dark translucent HUD pill at top of live map (Speed + State + Clean km / Ascent)
        // plus optional compact Live Piste / Lift pill underneath.
        ForceDarkPalette {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = OledBlack.copy(alpha = 0.84f),
                    border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.16f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (state.hasValidGpsFix) {
                                "${state.currentSpeed.numericText} ${stringResource(state.currentSpeed.unitResId)}"
                            } else {
                                dash
                            },
                            style = telemetryType.floatingPillSpeed,
                            color = GlacierCyan,
                            maxLines = 1
                        )

                        ActivityStateBadge(
                            lifecycleStatus = state.lifecycleStatus,
                            activityState = state.activityState,
                            label = state.stateBadgeText.asString(),
                            mode = state.selectedSkiMode
                        )

                        Text(
                            text = if (state.selectedSkiMode.hasHumanPoweredAscent && state.activityState == ActivityState.SKINNING) {
                                "↑ ${state.totalAscent.toUiText().asString()}"
                            } else {
                                state.skiDistance.toUiText().asString()
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            maxLines = 1
                        )

                        if (state.heartRateBpm != null) {
                            Text(
                                text = "♥ ${state.heartRateBpm}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = RescueRed,
                                maxLines = 1
                            )
                        }
                    }
                }

                state.livePisteHud?.let { pisteHud ->
                    LivePisteMapOverlayPill(piste = pisteHud)
                }

                state.chopokLinkAlert?.let { chopokAlert ->
                    ChopokLinkAlertBanner(
                        alert = chopokAlert,
                        onDismiss = { onDismissChopokLinkAlert(chopokAlert.alertKey) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }
            }
        }

        // Bottom-start discreet map attribution icon (ⓘ)
        MapAttributionButton(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )

        // Compact live Meet-up Pin navigation banner when active in group room
        state.groupMeetupBanner?.let { meetup ->
            ForceDarkPalette {
                GroupMeetupNavigationBanner(
                    meetup = meetup,
                    onClick = onOpenGroupClick,
                    compactOverlay = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 50.dp, end = 60.dp, bottom = 10.dp)
                )
            }
        }

        // Right-edge floating circular controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FloatingMapCircleButton(
                icon = if (isFollowingUser) Icons.Outlined.GpsFixed else Icons.Outlined.GpsNotFixed,
                contentDescription = stringResource(R.string.map_action_follow_me),
                isActive = isFollowingUser,
                onClick = onFollowMeClick
            )
            MapBasemapPickerButton()
            FloatingMapCircleButton(
                icon = Icons.Outlined.Sensors,
                contentDescription = stringResource(R.string.live_status_sheet_title),
                onClick = onOpenLiveStatusClick
            )
            FloatingMapCircleButton(
                icon = Icons.Outlined.Fullscreen,
                contentDescription = stringResource(R.string.map_action_fullscreen),
                onClick = onOpenFullscreenMap
            )
        }
    }
}

@Composable
internal fun ChopokLinkAlertBanner(
    alert: ChopokLinkAlertUi,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (alert.isCritical) RescueRed else SignalAmber
    val bgColor = if (alert.isCritical) RescueRedContainer else SignalAmberContainer
    val contentTint = if (alert.isCritical) OnRescueRedContainer else TextPrimary

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.5.dp, accent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = alert.title.asString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = alert.body.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = contentTint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.chopok_guard_dismiss_desc),
                    tint = contentTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

