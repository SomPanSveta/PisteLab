package app.pistelab.android.ui.detail

import android.app.Activity
import android.content.Intent
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import app.pistelab.android.ui.components.PisteLabSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.engine.DayEfficiencyCalculator.DayEfficiencyBreakdown
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.components.DeleteSessionConfirmDialog
import app.pistelab.android.ui.components.RenameSessionDialog
import app.pistelab.android.ui.components.StravaCredentialsSetupDialog
import app.pistelab.android.ui.i18n.PisteMarkerShape
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.SnowConditionChoiceUi
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.HighlightedRunPill
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.MapPitchToggleButton
import app.pistelab.android.ui.map.SkiMapFullscreenDialog
import app.pistelab.android.ui.map.SkiMapOverlayLegendPill
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.settings.launchStravaCustomTab
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnSignalAmber
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.QueueViolet
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns
import app.pistelab.android.ui.i18n.adaptPisteColorForSurface
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.TextPrimary
import kotlinx.coroutines.launch


@Composable
internal fun SessionTitleBlock(
    title: String,
    resortSubtitle: String?,
    dateText: String,
    startTimeEpochMs: Long,
    endTimeEpochMs: Long?,
    isSkitourMode: Boolean,
    isTrimmed: Boolean,
    isUploadedToStrava: Boolean,
    onOpenStravaClick: () -> Unit,
    is24Hour: Boolean
) {
    val startTimeText = UnitFormatter.formatTime(startTimeEpochMs, is24Hour = is24Hour)
    val timeRangeText = if (endTimeEpochMs != null) {
        val endTimeText = UnitFormatter.formatTime(endTimeEpochMs, is24Hour = is24Hour)
        stringResource(R.string.detail_time_range_format, dateText, startTimeText, endTimeText)
    } else {
        dateText
    }
    val subtitle = if (!resortSubtitle.isNullOrBlank()) {
        "$resortSubtitle • $timeRangeText"
    } else {
        timeRangeText
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (isUploadedToStrava) {
                Surface(
                    onClick = onOpenStravaClick,
                    shape = RoundedCornerShape(8.dp),
                    color = AlpineGreen.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, AlpineGreen)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = AlpineGreen,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = stringResource(R.string.strava_uploaded_badge_short),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AlpineGreen,
                            maxLines = 1
                        )
                    }
                }
            }
            if (isSkitourMode) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AlpineGreen,
                    border = BorderStroke(1.dp, AlpineGreen)
                ) {
                    Text(
                        text = stringResource(R.string.ski_mode_skitour),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = OnAlpineGreen,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (isTrimmed) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    Text(
                        text = stringResource(R.string.detail_trimmed_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun ThinWeatherAndSnowPillBar(
    state: SessionDetailUiState,
    onEditSnowClick: () -> Unit,
    onEditGearClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.hasWeatherSnapshot) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = state.weatherVisual.icon,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    val tempPair = when {
                        state.peakTemp != null && state.valleyTemp != null -> {
                            "${state.peakTemp.numericText}° / ${state.valleyTemp.toUiText().asString()}"
                        }
                        state.peakTemp != null -> state.peakTemp.toUiText().asString()
                        state.valleyTemp != null -> state.valleyTemp.toUiText().asString()
                        else -> state.weatherVisual.label.asString()
                    }
                    Text(
                        text = tempPair,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )

                    if (state.windSpeed != null) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.labelMedium,
                            color = IdleSlate
                        )
                        Icon(
                            imageVector = Icons.Outlined.Air,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = state.windSpeed.toUiText().asString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Clickable Snow Condition Pill
        val hasSnow = state.snowConditionLabel != null
        Surface(
            onClick = onEditSnowClick,
            shape = RoundedCornerShape(20.dp),
            color = if (hasSnow) GlacierCyan.copy(alpha = 0.14f) else SurfaceCard,
            border = BorderStroke(
                width = 1.dp,
                color = if (hasSnow) GlacierCyan.copy(alpha = 0.7f) else BorderSubtle
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AcUnit,
                    contentDescription = null,
                    tint = if (hasSnow) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = state.snowConditionLabel?.asString()
                        ?: stringResource(R.string.detail_snow_untagged),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasSnow) GlacierCyan else TextSecondary,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = if (hasSnow) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Clickable Ski Gear Pill (shown when user has skis in Gear Locker or assigned gear)
        if (state.availableGears.isNotEmpty() || state.assignedGearName != null) {
            val hasGear = state.assignedGearName != null
            Surface(
                onClick = { if (state.availableGears.isNotEmpty()) onEditGearClick() },
                shape = RoundedCornerShape(20.dp),
                color = if (hasGear) AlpineGreen.copy(alpha = 0.14f) else SurfaceCard,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (hasGear) AlpineGreen.copy(alpha = 0.7f) else BorderSubtle
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DownhillSkiing,
                        contentDescription = null,
                        tint = if (hasGear) AlpineGreen else TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = state.assignedGearName ?: stringResource(R.string.gear_assign_action),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasGear) AlpineGreen else TextSecondary,
                        maxLines = 1
                    )
                    if (state.availableGears.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = if (hasGear) AlpineGreen else TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HeroDayKpiBentoStrip(
    state: SessionDetailUiState,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current
    val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)

    BentoCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp)
    ) {
        if (columns >= 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_distance),
                    valueText = state.cleanSkiDistance.numericText,
                    unitText = stringResource(state.cleanSkiDistance.unitResId),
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
                    label = stringResource(R.string.tracking_metric_max_speed),
                    valueText = state.maxSpeed.numericText,
                    unitText = stringResource(state.maxSpeed.unitResId),
                    accentColor = GlacierCyan,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.history_season_metric_distance),
                        valueText = state.cleanSkiDistance.numericText,
                        unitText = stringResource(state.cleanSkiDistance.unitResId),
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
                    label = stringResource(R.string.tracking_metric_max_speed),
                    valueText = state.maxSpeed.numericText,
                    unitText = stringResource(state.maxSpeed.unitResId),
                    accentColor = GlacierCyan,
                    valueStyle = telemetryType.bentoKpiValue
                )
            }
        }

        BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))

        val slopeAccentColor = SignalAmber
        val slopeValueColor = TextPrimary

        // Secondary 4-stat compact strip: Runs • Ski Time • Avg Speed • Max Slope
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BentoKpiMetric(
                label = stringResource(R.string.history_season_metric_runs),
                valueText = state.validRunsNumber.toString(),
                accentColor = SignalAmber,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(0.75f)
            )
            BentoKpiMetric(
                label = stringResource(R.string.detail_run_metric_duration),
                valueText = state.skiDurationText.asString(),
                accentColor = GlacierCyan,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(1.1f)
            )
            BentoKpiMetric(
                label = stringResource(R.string.detail_metric_avg_speed),
                valueText = state.avgSkiSpeed.numericText,
                unitText = stringResource(state.avgSkiSpeed.unitResId),
                accentColor = GlacierCyan,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(1.1f)
            )
            BentoKpiMetric(
                label = stringResource(R.string.tracking_metric_slope),
                valueText = state.maxSlope.numericText,
                unitText = stringResource(state.maxSlope.unitResId),
                compactUnit = state.maxSlope.compactUnit,
                accentColor = slopeAccentColor,
                valueColor = slopeValueColor,
                valueStyle = telemetryType.secondaryKpiValue,
                modifier = Modifier.weight(0.8f)
            )
        }

        if (state.isSkitourMode) {
            BentoHairlineDivider(modifier = Modifier.padding(vertical = 12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.skitour_metric_ascent),
                    valueText = state.totalAscent.numericText,
                    unitText = stringResource(state.totalAscent.unitResId),
                    accentColor = AlpineGreen,
                    valueColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.skitour_metric_vam),
                    valueText = state.avgVam.numericText,
                    unitText = stringResource(state.avgVam.unitResId),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.state_badge_skinning),
                    valueText = state.skinningDurationText.asString(),
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.secondaryKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun SlimCarDriveTrimBanner(
    suggestedTimeText: String,
    onTrimClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, SignalAmber)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DirectionsCar,
                    contentDescription = null,
                    tint = SignalAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.detail_car_trim_slim_format, suggestedTimeText),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onTrimClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalAmber,
                    contentColor = OnSignalAmber
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text(
                    text = stringResource(R.string.detail_action_trim_short),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)

@Composable
internal fun DayEfficiencyBentoCard(
    efficiency: DayEfficiencyBreakdown,
    skiDuration: String,
    liftDuration: String,
    queueDuration: String,
    idleDuration: String,
    modifier: Modifier = Modifier
) {
    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.detail_efficiency_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.detail_efficiency_ski_share_format,
                        efficiency.efficiencyPercent
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(SurfaceElevated),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (efficiency.totalDurationMs > 0L) {
                    if (efficiency.skiFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.skiFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(GlacierCyan)
                        )
                    }
                    if (efficiency.liftFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.liftFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(SignalAmber)
                        )
                    }
                    if (efficiency.queueFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.queueFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(QueueViolet)
                        )
                    }
                    if (efficiency.idleFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(efficiency.idleFraction.coerceAtLeast(0.01f))
                                .fillMaxHeight()
                                .background(IdleSlate)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EfficiencyStateItem(
                    color = GlacierCyan,
                    label = stringResource(R.string.detail_time_skiing),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        skiDuration,
                        efficiency.skiPercent
                    ),
                    modifier = Modifier.weight(1f)
                )
                EfficiencyStateItem(
                    color = SignalAmber,
                    label = stringResource(R.string.detail_time_lift),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        liftDuration,
                        efficiency.liftPercent
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EfficiencyStateItem(
                    color = QueueViolet,
                    label = stringResource(R.string.detail_time_queue),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        queueDuration,
                        efficiency.queuePercent
                    ),
                    modifier = Modifier.weight(1f)
                )
                EfficiencyStateItem(
                    color = IdleSlate,
                    label = stringResource(R.string.detail_time_idle),
                    value = stringResource(
                        R.string.detail_time_percent_format,
                        idleDuration,
                        efficiency.idlePercent
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun EfficiencyStateItem(
    color: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CompactOsmBentoCard(
    breakdown: List<DifficultyBreakdownItemUi>,
    matchedLiftsText: String?,
    isMatchingOsm: Boolean,
    osmStatusText: String?,
    isOsmError: Boolean,
    onMatchOsmClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (breakdown.isEmpty()) {
        // Slim 1-row interactive CTA bar when not yet OSM-matched
        BentoCard(
            modifier = modifier,
            borderColor = GlacierCyan.copy(alpha = 0.45f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            onClick = if (!isMatchingOsm) onMatchOsmClick else null
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isMatchingOsm) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = if (isMatchingOsm) {
                            stringResource(R.string.detail_osm_matching_progress)
                        } else {
                            stringResource(R.string.detail_osm_cta_slim)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!isMatchingOsm) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!osmStatusText.isNullOrBlank() && isOsmError) {
                Text(
                    text = osmStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = SignalAmber,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        return
    }

    // Full regional difficulty breakdown once matched
    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.detail_difficulty_card_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onMatchOsmClick,
                    enabled = !isMatchingOsm,
                    modifier = Modifier.size(34.dp)
                ) {
                    if (isMatchingOsm) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.detail_osm_match_action),
                            tint = GlacierCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(SurfaceElevated),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                breakdown.forEach { item ->
                    if (item.fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .weight(item.fraction.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .background(
                                    adaptPisteColorForSurface(
                                        item.visualSpec.chartColor,
                                        LocalPisteLabPalette.current.isDark
                                    )
                                )
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                breakdown.forEach { item ->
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
                            PisteShapeMarker(
                                spec = item.visualSpec,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = item.visualSpec.label.asString(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = stringResource(
                                R.string.detail_time_percent_format,
                                item.distance.toUiText().asString(),
                                item.percentage
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            if (!matchedLiftsText.isNullOrBlank()) {
                BentoHairlineDivider()
                Text(
                    text = matchedLiftsText,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun OverviewBottomActionRow(
    hasTrackPoints: Boolean,
    isUploadedToStrava: Boolean,
    onTrimClick: () -> Unit,
    onExportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val exportAccent = if (isUploadedToStrava) AlpineGreen else GlacierCyan

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onTrimClick,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentCut,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.detail_action_trim_short),
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        Button(
            onClick = onExportClick,
            enabled = hasTrackPoints,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = exportAccent,
                contentColor = OnGlacierCyan
            )
        ) {
            Icon(
                imageVector = if (isUploadedToStrava) {
                    Icons.Outlined.CheckCircle
                } else {
                    Icons.Outlined.IosShare
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.detail_action_export_short),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}
