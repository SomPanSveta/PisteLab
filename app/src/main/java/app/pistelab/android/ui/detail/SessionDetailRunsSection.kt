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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RunGroupingModeSwitcher(
    selectedMode: RunGroupingMode,
    fullDescentCount: Int,
    segmentRunCount: Int,
    onSelectMode: (RunGroupingMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        RunGroupingMode.FULL_DESCENTS to stringResource(
            R.string.detail_runs_mode_full_format,
            fullDescentCount
        ),
        RunGroupingMode.BY_SEGMENT to stringResource(
            R.string.detail_runs_mode_segments_format,
            segmentRunCount
        )
    )

    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (mode, label) ->
            val selected = selectedMode == mode
            SegmentedButton(
                selected = selected,
                onClick = { onSelectMode(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = GlacierCyan,
                    activeContentColor = OnGlacierCyan,
                    inactiveContainerColor = SurfaceCard,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                    activeBorderColor = GlacierCyan,
                    inactiveBorderColor = BorderSubtle
                )
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun ExpandableRunCard(
    run: RunDetailItemUi,
    isExpanded: Boolean,
    isHighlightedOnMap: Boolean,
    measurementSystem: MeasurementSystem,
    is24Hour: Boolean,
    onToggleExpand: () -> Unit,
    onShowOnMapClick: () -> Unit,
    onCompareGhostClick: () -> Unit,
    onCompareWithPrClick: (String) -> Unit,
    onScrubSampleChanged: (ProfileSample?) -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isHighlightedOnMap) GlacierCyan else BorderSubtle

    BentoCard(
        modifier = modifier,
        containerColor = if (isExpanded) SurfaceElevated else SurfaceCard,
        borderColor = borderColor,
        onClick = onToggleExpand
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    PisteBadgeDot(
                        runNumber = run.runNumber,
                        pisteSpec = run.pisteSpec
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = run.title.asString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (run.routeSummaryText != null) {
                            Text(
                                text = run.routeSummaryText.asString(),
                                style = if (run.isPisteSubtitle) {
                                    MaterialTheme.typography.bodySmall
                                } else {
                                    MaterialTheme.typography.labelSmall
                                },
                                fontWeight = if (run.isPisteSubtitle) {
                                    FontWeight.Medium
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (run.isPisteSubtitle) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    TextSecondary
                                },
                                maxLines = if (run.isPisteSubtitle) 2 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = run.netDurationText.asString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1
                            )
                            if (run.prBadge != null) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (run.prBadge.isPersonalRecord) {
                                        SignalAmber.copy(alpha = 0.18f)
                                    } else {
                                        SurfaceElevated
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (run.prBadge.isPersonalRecord) SignalAmber else BorderSubtle
                                    )
                                ) {
                                    Text(
                                        text = run.prBadge.badgeText.asString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (run.prBadge.isPersonalRecord) SignalAmber else TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Clear right-aligned run summary: "2,48 km • -501 m" + explicit "Max 62,2 km/h"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        val distText = run.distance.toUiText().asString()
                        val dropText = run.verticalDrop.toUiText().asString()
                        Text(
                            text = stringResource(
                                R.string.detail_run_header_dist_drop_format,
                                distText,
                                dropText
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = stringResource(
                                R.string.detail_run_header_max_speed_format,
                                run.maxSpeed.toUiText().asString()
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = GlacierCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Icon(
                        imageVector = if (isExpanded) {
                            Icons.Outlined.ExpandLess
                        } else {
                            Icons.Outlined.ExpandMore
                        },
                        contentDescription = null,
                        tint = TextSecondary
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BentoHairlineDivider()

                    val startClock = UnitFormatter.formatTime(run.startTimeEpochMs, is24Hour)
                    val endClock = UnitFormatter.formatTime(run.endTimeEpochMs, is24Hour)
                    val netDurStr = run.netDurationText.asString()

                    Text(
                        text = stringResource(
                            R.string.detail_run_time_span,
                            startClock,
                            endClock,
                            netDurStr
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (run.profileSamples.size >= 2) {
                        ElevationSpeedProfileChartCard(
                            samples = run.profileSamples,
                            measurementSystem = measurementSystem,
                            axisMode = ProfileAxisMode.DISTANCE,
                            onAxisModeChange = null,
                            titleText = stringResource(R.string.chart_run_profile_title),
                            chartHeight = 136.dp,
                            embeddedInCard = false,
                            onScrubSampleChanged = onScrubSampleChanged
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val maxAvgSpeed = stringResource(
                            R.string.detail_metric_slope_pair_format,
                            run.maxSpeed.toUiText().asString(),
                            run.avgSpeed.toUiText().asString()
                        )
                        val avgMaxSlope = stringResource(
                            R.string.detail_metric_slope_pair_format,
                            run.avgSlope.toUiText().asString(),
                            run.maxSlope.toUiText().asString()
                        )
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_run_metric_speed_max_avg),
                            value = maxAvgSpeed,
                            modifier = Modifier.weight(1f)
                        )
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_run_metric_slope_avg_max),
                            value = avgMaxSlope,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (run.startAltitude != null && run.endAltitude != null) {
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_run_metric_altitudes),
                            value = stringResource(
                                R.string.detail_run_altitude_span,
                                run.startAltitude.toUiText().asString(),
                                run.endAltitude.toUiText().asString()
                            )
                        )
                    }

                    if ((run.turnCount != null && run.turnCount > 0) ||
                        run.maxLateralGFormatted != null
                    ) {
                        RunTurnTechniqueSection(run = run)
                    }

                    if (run.prBadge != null && run.prBadge.prSegmentId != null) {
                        Surface(
                            onClick = { onCompareWithPrClick(run.prBadge.prSegmentId) },
                            shape = RoundedCornerShape(12.dp),
                            color = SignalAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.8f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.EmojiEvents,
                                        contentDescription = null,
                                        tint = SignalAmber,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.piste_pr_action_compare_with_pr),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = SignalAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                    contentDescription = null,
                                    tint = SignalAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Concise 1-line action buttons ("Na mape" | "Porovnať")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onShowOnMapClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isHighlightedOnMap) GlacierCyan else BorderSubtle
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CenterFocusStrong,
                                contentDescription = null,
                                tint = if (isHighlightedOnMap) GlacierCyan else TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.detail_action_on_map_short),
                                color = if (isHighlightedOnMap) GlacierCyan else TextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 5.dp)
                            )
                        }

                        OutlinedButton(
                            onClick = onCompareGhostClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, GlacierCyan),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.detail_action_compare_short),
                                color = GlacierCyan,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun RunTurnTechniqueSection(run: RunDetailItemUi) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = OledBlack,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.detail_turns_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (run.turnCountText != null) {
                    Text(
                        text = run.turnCountText.asString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            if (run.leftTurnCount != null &&
                run.rightTurnCount != null &&
                run.turnSymmetryPct != null
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.detail_turns_lr_split_format,
                                run.leftTurnCount,
                                run.rightTurnCount
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(
                                R.string.detail_turns_symmetry_value_format,
                                run.turnSymmetryPct
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = AlpineGreen,
                            maxLines = 1
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(SurfaceElevated),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val leftWeight = run.leftTurnFraction.coerceIn(0.05f, 0.95f)
                        val rightWeight = (1f - leftWeight).coerceIn(0.05f, 0.95f)
                        Box(
                            modifier = Modifier
                                .weight(leftWeight)
                                .fillMaxHeight()
                                .background(GlacierCyan)
                        )
                        Box(
                            modifier = Modifier
                                .weight(rightWeight)
                                .fillMaxHeight()
                                .background(AlpineGreen)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (run.avgTurnDurationFormatted != null) {
                    RunDetailStatPair(
                        label = stringResource(R.string.detail_turns_avg_duration_label),
                        value = stringResource(
                            R.string.detail_turns_avg_duration_value,
                            run.avgTurnDurationFormatted
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (run.maxLateralGFormatted != null) {
                    RunDetailStatPair(
                        label = stringResource(R.string.detail_turns_max_g_label),
                        value = stringResource(
                            R.string.detail_turns_max_g_value,
                            run.maxLateralGFormatted
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun PisteShapeMarker(
    spec: PisteVisualSpec,
    modifier: Modifier = Modifier
) {
    val pal = LocalPisteLabPalette.current
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokePx = 1.5.dp.toPx()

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
                val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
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
private fun PisteBadgeDot(
    runNumber: Int,
    pisteSpec: PisteVisualSpec?
) {
    Box(
        modifier = Modifier.size(36.dp),
        contentAlignment = Alignment.Center
    ) {
        if (pisteSpec != null) {
            PisteShapeMarker(
                spec = pisteSpec,
                modifier = Modifier.fillMaxSize()
            )
            Text(
                text = runNumber.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(GlacierCyan.copy(alpha = 0.18f))
                    .border(1.5.dp, GlacierCyan, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = runNumber.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = GlacierCyan,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun RunDetailStatPair(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

