package app.pistelab.android.ui.trim

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.SkiMapCard
import app.pistelab.android.ui.map.TrimPreviewWindow
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnSignalAmber
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceElevated

@Composable
fun TrimSessionScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TrimSessionViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }

    when {
        state.isLoading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(OledBlack),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = GlacierCyan)
            }
        }

        state.isNotFound -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(OledBlack)
                    .padding(PisteLabDimens.ScreenHorizontalPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.detail_not_found),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(onClick = onNavigateBack) {
                    Text(text = stringResource(R.string.detail_back_desc))
                }
            }
        }

        else -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .background(OledBlack)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = PisteLabDimens.ScreenHorizontalPadding,
                        end = PisteLabDimens.ScreenHorizontalPadding,
                        top = PisteLabDimens.ScreenVerticalPadding,
                        bottom = 28.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
            ) {
                // Top Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.detail_back_desc),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.trim_screen_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.sessionTitle.asString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Live Map Preview (dimmed trimmed-out segments + vibrant kept ski day)
                SkiMapCard(
                    allPoints = state.rawTrackPoints,
                    segments = state.previewSegments,
                    referenceMaxSpeedMps = state.previewRawMaxSpeedMps,
                    hideLifts = state.hideLifts,
                    onToggleHideLifts = viewModel::onToggleHideLifts,
                    trimPreviewWindow = TrimPreviewWindow(
                        startEpochMs = state.selectedStartEpochMs,
                        endEpochMs = state.selectedEndEpochMs
                    ),
                    mapHeight = 260.dp
                )

                // RangeSlider & Suggested / Reset Controls Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(PisteLabDimens.CardInnerPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.trim_range_card_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.trim_selected_duration_format,
                                    state.selectedDurationText.asString()
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = GlacierCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.trim_start_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = UnitFormatter.formatTimeWithSeconds(
                                        epochMs = state.selectedStartEpochMs,
                                        is24Hour = is24Hour
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = stringResource(R.string.trim_end_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = UnitFormatter.formatTimeWithSeconds(
                                        epochMs = state.selectedEndEpochMs,
                                        is24Hour = is24Hour
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }

                        RangeSlider(
                            value = state.sliderStartFraction..state.sliderEndFraction,
                            onValueChange = { range ->
                                viewModel.onTrimRangeFractionChanged(
                                    startFraction = range.start,
                                    endFraction = range.endInclusive
                                )
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = GlacierCyan,
                                activeTrackColor = GlacierCyan,
                                inactiveTrackColor = SurfaceElevated
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (state.canApplySuggestedTrim && state.originalSuggestedTrimEndEpochMs != null) {
                            val suggestedClock = UnitFormatter.formatTime(
                                epochMs = state.originalSuggestedTrimEndEpochMs!!,
                                is24Hour = is24Hour
                            )
                            Button(
                                onClick = viewModel::applySuggestedTrim,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SignalAmber,
                                    contentColor = OnSignalAmber
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoFixHigh,
                                    contentDescription = null
                                )
                                Text(
                                    text = stringResource(
                                        R.string.trim_action_apply_suggested,
                                        suggestedClock
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = viewModel::resetToOriginal,
                            enabled = state.canResetToOriginal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (state.canResetToOriginal) {
                                    MaterialTheme.colorScheme.outline
                                } else {
                                    BorderSubtle.copy(alpha = 0.5f)
                                }
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = null
                            )
                            Text(
                                text = stringResource(R.string.trim_action_reset_original),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }

                // Live Recalculated Metrics Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.trim_preview_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.isRecalculating) {
                        Text(
                            text = stringResource(R.string.trim_recalculating_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
                ) {
                    TrimPreviewMetricCard(
                        label = stringResource(R.string.detail_metric_clean_distance),
                        valueText = state.previewCleanDistance.numericText,
                        unitText = stringResource(state.previewCleanDistance.unitResId),
                        accentColor = GlacierCyan,
                        modifier = Modifier.weight(1f)
                    )
                    TrimPreviewMetricCard(
                        label = stringResource(R.string.detail_metric_max_speed),
                        valueText = state.previewMaxSpeed.numericText,
                        unitText = stringResource(state.previewMaxSpeed.unitResId),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
                ) {
                    TrimPreviewMetricCard(
                        label = stringResource(R.string.detail_metric_valid_runs),
                        valueText = state.previewValidRunsText.asString(),
                        unitText = null,
                        modifier = Modifier.weight(1f)
                    )
                    TrimPreviewMetricCard(
                        label = stringResource(R.string.detail_metric_vertical_drop),
                        valueText = state.previewVerticalDrop.numericText,
                        unitText = stringResource(state.previewVerticalDrop.unitResId),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = stringResource(R.string.trim_non_destructive_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = { viewModel.saveTrim(onSaved = onNavigateBack) },
                    enabled = !state.isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlacierCyan,
                        contentColor = OnGlacierCyan
                    )
                ) {
                    if (state.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = OnGlacierCyan,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null
                        )
                    }
                    Text(
                        text = stringResource(R.string.trim_action_save),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrimPreviewMetricCard(
    label: String,
    valueText: String,
    unitText: String?,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PisteLabDimens.CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.headlineSmall,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!unitText.isNullOrBlank()) {
                    Text(
                        text = unitText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 5.dp, bottom = 2.dp)
                    )
                }
            }
        }
    }
}
