package app.pistelab.android.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.engine.HeartRateZone
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary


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
internal fun HeartRateZonesBentoCard(
    hrZones: HeartRateZonesUi,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = RescueRed,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.detail_hr_zones_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.detail_hr_avg_label),
                    valueText = hrZones.avgHrBpm.toString(),
                    unitText = stringResource(R.string.unit_bpm),
                    accentColor = RescueRed,
                    valueColor = RescueRed,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.detail_hr_max_label),
                    valueText = hrZones.maxHrBpm.toString(),
                    unitText = stringResource(R.string.unit_bpm),
                    accentColor = SignalAmber,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }

            if (hrZones.avgSkiingHrBpm != null || hrZones.avgLiftHrBpm != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (hrZones.avgSkiingHrBpm != null) {
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_hr_skiing_avg_label),
                            value = stringResource(R.string.chart_hr_bpm_format, hrZones.avgSkiingHrBpm),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (hrZones.avgLiftHrBpm != null) {
                        RunDetailStatPair(
                            label = stringResource(R.string.detail_hr_lift_avg_label),
                            value = stringResource(R.string.chart_hr_bpm_format, hrZones.avgLiftHrBpm),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            val nonZeroBuckets = hrZones.buckets.filter { it.fraction > 0.005f }
            if (nonZeroBuckets.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(SurfaceElevated),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    nonZeroBuckets.forEach { bucket ->
                        Box(
                            modifier = Modifier
                                .weight(bucket.fraction.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .background(hrZoneColor(bucket.zone))
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                hrZones.buckets.forEach { bucket ->
                    val zColor = hrZoneColor(bucket.zone)
                    val zName = stringResource(hrZoneLabelRes(bucket.zone))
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
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(zColor)
                            )
                            Text(
                                text = "Z${bucket.zone.number} $zName (${bucket.bpmRangeText})",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${bucket.durationText.asString()} • ${bucket.percentage}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun hrZoneColor(zone: HeartRateZone): Color = when (zone) {
    HeartRateZone.Z1_RECOVERY -> IdleSlate
    HeartRateZone.Z2_ENDURANCE -> GlacierCyan
    HeartRateZone.Z3_TEMPO -> AlpineGreen
    HeartRateZone.Z4_THRESHOLD -> SignalAmber
    HeartRateZone.Z5_PEAK -> RescueRed
}

private fun hrZoneLabelRes(zone: HeartRateZone): Int = when (zone) {
    HeartRateZone.Z1_RECOVERY -> R.string.detail_hr_zone_1
    HeartRateZone.Z2_ENDURANCE -> R.string.detail_hr_zone_2
    HeartRateZone.Z3_TEMPO -> R.string.detail_hr_zone_3
    HeartRateZone.Z4_THRESHOLD -> R.string.detail_hr_zone_4
    HeartRateZone.Z5_PEAK -> R.string.detail_hr_zone_5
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
