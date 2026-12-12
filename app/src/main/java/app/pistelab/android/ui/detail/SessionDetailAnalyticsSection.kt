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
internal fun DayTurnsAnalyticsBentoCard(
    state: SessionDetailUiState,
    modifier: Modifier = Modifier
) {
    val dash = stringResource(R.string.value_placeholder_dash)
    val telemetryType = LocalTelemetryTypography.current

    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.detail_turns_section_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.detail_metric_total_turns),
                    valueText = state.totalTurnsNumber?.toString() ?: dash,
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.detail_turns_max_g_label),
                    valueText = state.maxLateralGFormatted ?: dash,
                    unitText = if (state.maxLateralGFormatted != null) "G" else null,
                    accentColor = AlpineGreen,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }

            if (state.dayLeftTurnCount != null &&
                state.dayRightTurnCount != null &&
                state.dayTurnSymmetryPct != null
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
                                state.dayLeftTurnCount,
                                state.dayRightTurnCount
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(
                                R.string.detail_turns_symmetry_value_format,
                                state.dayTurnSymmetryPct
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
                        val leftWeight = state.dayLeftTurnFraction.coerceIn(0.05f, 0.95f)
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

            if (state.dayAvgTurnDurationFormatted != null) {
                RunDetailStatPair(
                    label = stringResource(R.string.detail_turns_avg_duration_label),
                    value = stringResource(
                        R.string.detail_turns_avg_duration_value,
                        state.dayAvgTurnDurationFormatted
                    )
                )
            }
        }
    }
}

@Composable
internal fun GhostCompareEntryBentoCard(
    runsCount: Int,
    onOpenCompare: () -> Unit,
    modifier: Modifier = Modifier
) {
    BentoCard(
        modifier = modifier,
        borderColor = GlacierCyan.copy(alpha = 0.55f),
        onClick = onOpenCompare
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(24.dp)
                )
                Column {
                    Text(
                        text = stringResource(R.string.compare_screen_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (runsCount >= 2) {
                            stringResource(R.string.compare_chart_title)
                        } else {
                            stringResource(R.string.compare_not_enough_runs)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                tint = GlacierCyan
            )
        }
    }
}


@Composable
internal fun SignalSensorQualityBentoCard(
    quality: SignalQualityUi,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val baroStatusText = if (quality.hasBarometer) {
        stringResource(R.string.detail_sensor_quality_baro_active)
    } else {
        stringResource(R.string.detail_sensor_quality_baro_gps_only)
    }
    val accuracyValueText = stringResource(
        R.string.detail_sensor_quality_median_acc_value,
        quality.medianHorizontalAccuracyMetersFormatted
    )

    BentoCard(
        modifier = modifier,
        containerColor = if (expanded) SurfaceElevated else SurfaceCard,
        onClick = { expanded = !expanded }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GpsFixed,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.detail_sensor_quality_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (quality.hasBarometer) {
                            AlpineGreen.copy(alpha = 0.16f)
                        } else {
                            SurfaceElevated
                        },
                        border = BorderStroke(
                            1.dp,
                            if (quality.hasBarometer) AlpineGreen.copy(alpha = 0.7f) else BorderSubtle
                        )
                    ) {
                        Text(
                            text = "$baroStatusText • $accuracyValueText",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (quality.hasBarometer) AlpineGreen else TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Outlined.ExpandLess
                        } else {
                            Icons.Outlined.ExpandMore
                        },
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BentoHairlineDivider()
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_raw_points_label),
                        value = quality.rawGpsPointCountFormatted,
                        valueColor = TextPrimary
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_median_acc_label),
                        value = accuracyValueText,
                        valueColor = GlacierCyan
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_baro_label),
                        value = baroStatusText,
                        valueColor = if (quality.hasBarometer) AlpineGreen else TextSecondary
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_geoid_label),
                        value = stringResource(
                            R.string.detail_sensor_quality_geoid_active_format,
                            quality.geoidUndulationSignedMetersFormatted
                        ),
                        valueColor = AlpineGreen
                    )
                    SensorDiagnosticRow(
                        label = stringResource(R.string.detail_sensor_quality_dem_label),
                        value = if (quality.isDemAnchored) {
                            stringResource(R.string.detail_sensor_quality_dem_anchored)
                        } else {
                            stringResource(R.string.detail_sensor_quality_dem_unavailable)
                        },
                        valueColor = if (quality.isDemAnchored) AlpineGreen else TextSecondary
                    )
                    if (quality.avgHeartRateBpm != null && quality.maxHeartRateBpm != null) {
                        SensorDiagnosticRow(
                            label = stringResource(R.string.detail_sensor_quality_hr_label),
                            value = stringResource(
                                R.string.detail_sensor_quality_hr_value_format,
                                quality.avgHeartRateBpm,
                                quality.maxHeartRateBpm,
                                quality.heartRateCoveragePct ?: 100
                            ),
                            valueColor = RescueRed
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SensorDiagnosticRow(
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
