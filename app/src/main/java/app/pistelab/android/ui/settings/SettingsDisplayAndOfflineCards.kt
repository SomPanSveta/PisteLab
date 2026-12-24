package app.pistelab.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.ProvideDisplayFontScale
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import app.pistelab.android.ui.theme.rememberAdaptiveKpiColumns

private val DISPLAY_FONT_SCALE_OPTIONS: List<Triple<DisplayFontScale, String, Int>> = listOf(
    Triple(DisplayFontScale.SMALL, "S", R.string.settings_font_scale_small),
    Triple(DisplayFontScale.MEDIUM, "M", R.string.settings_font_scale_medium),
    Triple(DisplayFontScale.LARGE, "L", R.string.settings_font_scale_large)
)

@Composable
internal fun OfflineResortPacksSectionCard(
    packs: List<OfflinePackItemUi>,
    onDeletePack: (Long) -> Unit
) {
    SettingsSectionCard {
        if (packs.isEmpty()) {
            Text(
                text = stringResource(R.string.offline_settings_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        } else {
            packs.forEachIndexed { idx, pack ->
                if (idx > 0) {
                    BentoHairlineDivider(modifier = Modifier.padding(vertical = 4.dp))
                }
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
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pack.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = pack.subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { onDeletePack(pack.regionId) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.session_action_delete),
                            tint = RescueRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DisplayFontScaleCard(
    selectedScale: DisplayFontScale,
    previewSpeed: FormattedQuantity,
    previewDistance: FormattedQuantity,
    previewDrop: FormattedQuantity,
    onSelectScale: (DisplayFontScale) -> Unit
) {
    SettingsSectionCard(title = stringResource(R.string.settings_font_scale_title)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            DISPLAY_FONT_SCALE_OPTIONS.forEachIndexed { index, (scale, code, subtitleRes) ->
                val isSelected = selectedScale == scale
                SegmentedButton(
                    selected = isSelected,
                    onClick = { onSelectScale(scale) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = DISPLAY_FONT_SCALE_OPTIONS.size
                    ),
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(subtitleRes),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Real-time Bento KPI preview card showing live scale & adaptive column reflow
        ProvideDisplayFontScale(displayFontScale = selectedScale) {
            val columns = rememberAdaptiveKpiColumns(preferredColumns = 3)
            val telemetryType = LocalTelemetryTypography.current

            BentoCard(
                containerColor = OledBlack,
                borderColor = BorderSubtle,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_font_scale_preview_label),
                    style = telemetryType.kpiLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (columns >= 3) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_max_speed),
                            valueText = previewSpeed.numericText,
                            unitText = stringResource(previewSpeed.unitResId),
                            accentColor = GlacierCyan,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.history_card_kpi_skiing),
                            valueText = previewDistance.numericText,
                            unitText = stringResource(previewDistance.unitResId),
                            accentColor = GlacierCyan,
                            valueColor = GlacierCyan,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_vertical_drop),
                            valueText = previewDrop.numericText,
                            unitText = stringResource(previewDrop.unitResId),
                            accentColor = AlpineGreen,
                            valueStyle = telemetryType.bentoKpiValue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BentoKpiMetric(
                            label = stringResource(R.string.tracking_metric_max_speed),
                            valueText = previewSpeed.numericText,
                            unitText = stringResource(previewSpeed.unitResId),
                            accentColor = GlacierCyan,
                            valueColor = GlacierCyan,
                            valueStyle = telemetryType.heroKpiValue
                        )
                        BentoHairlineDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            BentoKpiMetric(
                                label = stringResource(R.string.history_card_kpi_skiing),
                                valueText = previewDistance.numericText,
                                unitText = stringResource(previewDistance.unitResId),
                                accentColor = GlacierCyan,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                            BentoKpiMetric(
                                label = stringResource(R.string.tracking_metric_vertical_drop),
                                valueText = previewDrop.numericText,
                                unitText = stringResource(previewDrop.unitResId),
                                accentColor = AlpineGreen,
                                valueStyle = telemetryType.bentoKpiValue,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
