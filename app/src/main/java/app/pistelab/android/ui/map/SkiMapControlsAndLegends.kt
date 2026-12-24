package app.pistelab.android.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.MAP_LIFT_LINE_ALPHA
import app.pistelab.android.ui.theme.MapLiftLine
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SpeedGradientFast
import app.pistelab.android.ui.theme.SpeedGradientMedium
import app.pistelab.android.ui.theme.SpeedGradientPeak
import app.pistelab.android.ui.theme.SpeedGradientSlow
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

private val SPEED_LEGEND_BRUSH: Brush = Brush.horizontalGradient(
    colors = listOf(
        SpeedGradientSlow,
        SpeedGradientMedium,
        SpeedGradientFast,
        SpeedGradientPeak
    )
)
private val OVERLAY_LIFT_DASH_EFFECT: PathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 6f), 0f)
private val BAR_LIFT_DASH_EFFECT: PathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)

@Composable
fun MapPitchToggleButton(
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { MapPitchToggleButtonContent(modifier) }
}

@Composable
private fun MapPitchToggleButtonContent(
    modifier: Modifier
) {
    val context = LocalContext.current
    remember(context) {
        MapLibreInitializer.ensureInitialized(context)
        true
    }
    val is3dEnabled by MapLibreInitializer.is3dPitchEnabled.collectAsStateWithLifecycle()
    val bgColor = if (is3dEnabled) GlacierCyan else OledBlack.copy(alpha = 0.72f)
    val fgColor = if (is3dEnabled) OnGlacierCyan else TextPrimary
    val a11yDesc = stringResource(R.string.map_action_toggle_3d)

    Surface(
        onClick = { MapLibreInitializer.togglePitch3d(context) },
        modifier = modifier
            .size(PisteLabDimens.MapFloatingButtonSize)
            .semantics { contentDescription = a11yDesc },
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (is3dEnabled) GlacierCyan else TextPrimary.copy(alpha = 0.18f)
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(
                    if (is3dEnabled) R.string.map_pitch_3d_label else R.string.map_pitch_2d_label
                ),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun MapAttributionButton(
    modifier: Modifier = Modifier
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }

    ForceDarkPalette {
        Surface(
            onClick = { showDialog = true },
            modifier = modifier.size(28.dp),
            shape = CircleShape,
            color = OledBlack.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.16f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.map_action_attribution),
                    tint = TextPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }

    if (showDialog) {
        SkiMapAttributionDialog(onDismiss = { showDialog = false })
    }
}

private data class AttributionProviderEntry(
    val labelRes: Int,
    val url: String
)

private val ATTRIBUTION_ENTRIES = listOf(
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_osm,
        url = "https://www.openstreetmap.org/copyright"
    ),
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_openfreemap,
        url = "https://openfreemap.org/"
    ),
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_openskidata,
        url = "https://openskimap.org/"
    ),
    AttributionProviderEntry(
        labelRes = R.string.map_attribution_terrarium,
        url = "https://registry.opendata.aws/terrain-tiles/"
    )
)

@Composable
private fun SkiMapAttributionDialog(
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(PisteLabDimens.BentoCardCornerRadius),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.map_attribution_dialog_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.dialog_action_cancel),
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.map_attribution_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                ATTRIBUTION_ENTRIES.forEach { entry ->
                    Surface(
                        onClick = {
                            runCatching { uriHandler.openUri(entry.url) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(entry.labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingMapCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false
) {
    ForceDarkPalette {
        FloatingMapCircleButtonContent(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            modifier = modifier,
            isActive = isActive
        )
    }
}

@Composable
private fun FloatingMapCircleButtonContent(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier,
    isActive: Boolean
) {
    val bgColor = if (isActive) GlacierCyan else OledBlack.copy(alpha = 0.72f)
    val fgColor = if (isActive) OnGlacierCyan else TextPrimary

    Surface(
        modifier = modifier.size(PisteLabDimens.MapFloatingButtonSize),
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) GlacierCyan else TextPrimary.copy(alpha = 0.18f)
        )
    ) {
        IconButton(
            onClick = onClick,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Transparent,
                contentColor = fgColor
            )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun HighlightedRunPill(
    runNumber: Int,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { HighlightedRunPillContent(runNumber, onClear, modifier) }
}

@Composable
private fun HighlightedRunPillContent(
    runNumber: Int,
    onClear: () -> Unit,
    modifier: Modifier
) {
    Surface(
        onClick = onClear,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = OledBlack.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, GlacierCyan)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = stringResource(R.string.map_action_clear_run_focus, runNumber),
                style = MaterialTheme.typography.labelMedium,
                color = GlacierCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun SkiMapOverlayLegendPill(
    modifier: Modifier = Modifier
) {
    ForceDarkPalette { SkiMapOverlayLegendPillContent(modifier) }
}

@Composable
private fun SkiMapOverlayLegendPillContent(
    modifier: Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = OledBlack.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.map_legend_slow),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary.copy(alpha = 0.85f),
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(SPEED_LEGEND_BRUSH)
            )
            Text(
                text = stringResource(R.string.map_legend_peak),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary.copy(alpha = 0.85f),
                maxLines = 1
            )
            Canvas(modifier = Modifier.size(width = 16.dp, height = 5.dp)) {
                drawLine(
                    color = MapLiftLine.copy(alpha = MAP_LIFT_LINE_ALPHA),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = OVERLAY_LIFT_DASH_EFFECT
                )
            }
            Text(
                text = stringResource(R.string.map_legend_lift),
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary.copy(alpha = 0.85f),
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun SkiMapLegendBar() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = stringResource(R.string.map_legend_slow),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(SPEED_LEGEND_BRUSH)
            )
            Text(
                text = stringResource(R.string.map_legend_peak),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(modifier = Modifier.size(width = 24.dp, height = 6.dp)) {
                drawLine(
                    color = MapLiftLine.copy(alpha = MAP_LIFT_LINE_ALPHA),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = BAR_LIFT_DASH_EFFECT
                )
            }
            Text(
                text = stringResource(R.string.map_legend_lift),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun RadarPlaybackBar(
    frameCount: Int,
    activeFrameIndex: Int,
    frameTimestampText: String?,
    isPlaying: Boolean,
    isLoading: Boolean,
    hasError: Boolean,
    onTogglePlay: () -> Unit,
    onSelectFrame: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = OledBlack.copy(alpha = 0.86f),
        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                isLoading && frameCount == 0 -> {
                    Text(
                        text = stringResource(R.string.map_radar_loading),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }
                hasError -> {
                    Text(
                        text = stringResource(R.string.map_radar_unavailable),
                        style = MaterialTheme.typography.labelMedium,
                        color = SignalAmber,
                        maxLines = 1
                    )
                }
                frameCount > 0 -> {
                    Surface(
                        onClick = onTogglePlay,
                        shape = CircleShape,
                        color = GlacierCyan,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.map_radar_pause_desc else R.string.map_radar_play_desc
                                ),
                                tint = OnGlacierCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        for (idx in 0 until frameCount) {
                            val isSelected = idx == activeFrameIndex
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 9.dp else 7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) GlacierCyan else TextSecondary.copy(alpha = 0.45f)
                                    )
                                    .clickable { onSelectFrame(idx) }
                            )
                        }
                    }

                    if (!frameTimestampText.isNullOrBlank()) {
                        Text(
                            text = frameTimestampText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1
                        )
                    }

                    Text(
                        text = stringResource(R.string.map_radar_attribution),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
