package app.pistelab.android.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.engine.WinterSeason
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Composable
internal fun PersonalBestsBentoCard(
    items: List<PersonalBestItemUi>,
    onOpenSession: (String) -> Unit,
    onSelectResort: (String?) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    BentoCard(onClick = { expanded = !expanded }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        imageVector = Icons.Outlined.EmojiEvents,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.history_personal_bests_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { pb ->
                                PersonalBestTile(
                                    item = pb,
                                    onClick = {
                                        when {
                                            pb.targetSessionId != null -> onOpenSession(pb.targetSessionId)
                                            pb.targetResortName != null -> onSelectResort(pb.targetResortName)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Box(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalBestTile(
    item: PersonalBestItemUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current
    val (icon, accent) = when (item.kind) {
        PersonalBestKind.MAX_SPEED -> Icons.Outlined.Speed to GlacierCyan
        PersonalBestKind.LONGEST_RUN -> Icons.Outlined.Route to AlpineGreen
        PersonalBestKind.MAX_DESCENT_DAY -> Icons.Outlined.Landscape to SignalAmber
        PersonalBestKind.MAX_SLOPE -> Icons.Outlined.Terrain to RescueRed
        PersonalBestKind.LONGEST_DAY -> Icons.Outlined.EmojiEvents to AlpineGreen
        PersonalBestKind.TOP_RESORT -> Icons.Outlined.Place to GlacierCyan
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = item.label.asString(),
                    style = telemetryType.kpiLabel,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = item.valueText.asString(),
                style = telemetryType.secondaryKpiValue,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitleText != null) {
                Text(
                    text = item.subtitleText.asString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun SeasonStatsBentoCard(
    stats: SeasonStatsCardUi,
    seasonOptions: List<SeasonOptionUi>,
    onSelectSeason: (WinterSeason?) -> Unit,
    onOpenSeasonPassport: () -> Unit
) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stats.cardTitle.asString(),
                        style = MaterialTheme.typography.titleSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )

                    Surface(
                        onClick = onOpenSeasonPassport,
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = AlpineGreen,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = stringResource(R.string.history_season_passport_action),
                                style = MaterialTheme.typography.labelMedium,
                                color = AlpineGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (seasonOptions.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = seasonOptions,
                            key = { it.season?.startYear?.toString() ?: "all" },
                            contentType = { "season_chip" }
                        ) { option ->
                            FilterChip(
                                selected = option.isSelected,
                                onClick = { onSelectSeason(option.season) },
                                label = {
                                    Text(
                                        text = option.label.asString(),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SurfaceElevated,
                                    labelColor = TextSecondary,
                                    selectedContainerColor = GlacierCyan,
                                    selectedLabelColor = OnGlacierCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = option.isSelected,
                                    borderColor = BorderSubtle,
                                    selectedBorderColor = GlacierCyan
                                )
                            )
                        }
                    }
                }
            }

            // 2 dominant side-by-side Hero KPIs (Season Clean Distance | Total Vertical Drop)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_distance),
                    valueText = stats.totalCleanDistance.numericText,
                    unitText = stringResource(stats.totalCleanDistance.unitResId),
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.history_season_metric_descent),
                    valueText = stats.totalVerticalDrop.numericText,
                    unitText = stringResource(stats.totalVerticalDrop.unitResId),
                    accentColor = AlpineGreen,
                    valueColor = TextPrimary,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )
            }

            BentoHairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactSeasonStatItem(
                    icon = Icons.Outlined.CalendarToday,
                    accentColor = GlacierCyan,
                    label = stringResource(R.string.history_season_metric_days),
                    value = stats.skiDaysText.asString(),
                    modifier = Modifier.weight(1f)
                )
                CompactSeasonStatItem(
                    icon = Icons.Outlined.DownhillSkiing,
                    accentColor = SignalAmber,
                    label = stringResource(R.string.history_season_metric_runs),
                    value = stats.totalRunsText.asString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompactSeasonStatItem(
                    icon = Icons.Outlined.Speed,
                    accentColor = GlacierCyan,
                    label = stringResource(R.string.history_season_record_max_speed),
                    value = stats.maxSpeedRecord.toUiText().asString(),
                    modifier = Modifier.weight(1f)
                )
                CompactSeasonStatItem(
                    icon = Icons.Outlined.EmojiEvents,
                    accentColor = AlpineGreen,
                    label = stringResource(R.string.history_season_record_longest_day),
                    value = stats.longestDayRecord.toUiText().asString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CompactSeasonStatItem(
    icon: ImageVector,
    accentColor: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(16.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = telemetryType.kpiLabel,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = telemetryType.secondaryKpiValue,
                color = TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DisciplineBreakdownBentoCard(
    items: List<DisciplineBreakdownItemUi>,
    selectedMode: SkiMode?,
    onSelectMode: (SkiMode) -> Unit
) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.history_by_discipline_title),
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            items.forEachIndexed { index, entry ->
                val accent = SkiModeUiMapper.accentColorFor(entry.mode)
                val isSelected = selectedMode == entry.mode
                if (index > 0) {
                    BentoHairlineDivider()
                }
                Surface(
                    onClick = { onSelectMode(entry.mode) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, accent.copy(alpha = 0.55f)) else null
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = SkiModeUiMapper.iconFor(entry.mode),
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = stringResource(SkiModeUiMapper.labelResId(entry.mode)),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.sessionCountText.asString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${entry.cleanDistance.numericText} ${stringResource(entry.cleanDistance.unitResId)}",
                                    style = telemetryType.secondaryKpiValue,
                                    color = accent,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(R.string.history_card_kpi_skiing),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${entry.secondaryValue.numericText} ${stringResource(entry.secondaryValue.unitResId)}",
                                    style = telemetryType.secondaryKpiValue,
                                    color = TextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(entry.secondaryLabelResId),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
