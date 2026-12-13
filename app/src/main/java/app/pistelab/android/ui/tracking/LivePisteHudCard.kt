package app.pistelab.android.ui.tracking

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Tram
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.OsmPisteDifficulty
import app.pistelab.android.ui.i18n.PisteMarkerShape
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnSignalAmber
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Immutable
data class LivePisteHudUi(
    val ref: String?,
    val name: String,
    val displayLabel: String,
    val isLift: Boolean,
    val pisteSpec: PisteVisualSpec?,
    val subtitleLabel: UiText
)

@Immutable
data class LiveCurrentRunUi(
    val verticalDrop: FormattedQuantity,
    val maxSpeed: FormattedQuantity,
    val distance: FormattedQuantity,
    val durationText: UiText,
    val isNewSessionMaxSpeed: Boolean,
    val isNewSessionBestVertical: Boolean
)

/**
 * High-contrast OLED & Light-mode friendly Live Piste / Lift HUD card with an embedded compact
 * current-run telemetry strip when actively `SKIING`.
 */
@Composable
fun LivePisteHudCard(
    piste: LivePisteHudUi?,
    currentRun: LiveCurrentRunUi?,
    modifier: Modifier = Modifier
) {
    if (piste == null && currentRun == null) return

    val pal = LocalPisteLabPalette.current
    val telemetryType = LocalTelemetryTypography.current

    val accentBorderColor = when {
        currentRun?.isNewSessionMaxSpeed == true -> SignalAmber.copy(alpha = 0.85f)
        piste?.isLift == true -> SignalAmber.copy(alpha = 0.55f)
        piste?.pisteSpec != null && piste.pisteSpec.difficulty != OsmPisteDifficulty.UNKNOWN -> {
            if (piste.pisteSpec.strokeColor != null && pal.isDark) {
                piste.pisteSpec.strokeColor.copy(alpha = 0.5f)
            } else {
                piste.pisteSpec.fillColor.copy(alpha = 0.55f)
            }
        }
        else -> BorderSubtle
    }

    BentoCard(
        modifier = modifier,
        borderColor = accentBorderColor,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (piste != null) {
            LivePisteHeaderRow(piste = piste)
        }

        if (piste != null && currentRun != null) {
            BentoHairlineDivider(modifier = Modifier.padding(vertical = 10.dp))
        }

        if (currentRun != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Text(
                            text = stringResource(R.string.live_piste_hud_current_run_label),
                            style = telemetryType.kpiLabel,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentRun.durationText.asString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = GlacierCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    if (currentRun.isNewSessionMaxSpeed) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SignalAmber,
                            modifier = Modifier.padding(start = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.EmojiEvents,
                                    contentDescription = null,
                                    tint = OnSignalAmber,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(R.string.live_piste_hud_new_best_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = OnSignalAmber,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BentoKpiMetric(
                        label = stringResource(R.string.live_piste_hud_drop_label),
                        valueText = currentRun.verticalDrop.numericText,
                        unitText = stringResource(currentRun.verticalDrop.unitResId),
                        accentColor = if (currentRun.isNewSessionBestVertical) SignalAmber else AlpineGreen,
                        valueColor = if (currentRun.isNewSessionBestVertical) SignalAmber else TextPrimary,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.live_piste_hud_max_speed_label),
                        valueText = currentRun.maxSpeed.numericText,
                        unitText = stringResource(currentRun.maxSpeed.unitResId),
                        accentColor = if (currentRun.isNewSessionMaxSpeed) SignalAmber else GlacierCyan,
                        valueColor = if (currentRun.isNewSessionMaxSpeed) SignalAmber else GlacierCyan,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1.1f)
                    )
                    BentoKpiMetric(
                        label = stringResource(R.string.live_piste_hud_distance_label),
                        valueText = currentRun.distance.numericText,
                        unitText = stringResource(currentRun.distance.unitResId),
                        accentColor = GlacierCyan,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Compact single-row translucent pill for the active Live Map overlay so the skier sees the
 * current piste/lift without crowding the map canvas or floating controls.
 */
@Composable
fun LivePisteMapOverlayPill(
    piste: LivePisteHudUi,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = OledBlack.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.18f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LivePisteLeadingBadge(piste = piste, badgeSizeDp = 22)

            if (!piste.ref.isNullOrBlank()) {
                Text(
                    text = piste.ref,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (piste.isLift) SignalAmber else GlacierCyan,
                    maxLines = 1,
                    softWrap = false
                )
            }

            val titleText = resolveDisplayTitle(piste, hasRefPill = !piste.ref.isNullOrBlank())
            if (titleText != null) {
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LivePisteHeaderRow(piste: LivePisteHudUi) {
    val pal = LocalPisteLabPalette.current
    val showSubtitleChip = piste.isLift ||
        (piste.pisteSpec != null && piste.pisteSpec.difficulty != OsmPisteDifficulty.UNKNOWN)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LivePisteLeadingBadge(piste = piste, badgeSizeDp = 30)

        if (!piste.ref.isNullOrBlank()) {
            val pillBg = when {
                piste.isLift -> SignalAmber.copy(alpha = 0.18f)
                piste.pisteSpec != null && piste.pisteSpec.difficulty != OsmPisteDifficulty.UNKNOWN -> {
                    piste.pisteSpec.fillColor.copy(alpha = if (pal.isDark) 0.28f else 0.16f)
                }
                else -> SurfaceElevated
            }
            val pillBorder = when {
                piste.isLift -> SignalAmber.copy(alpha = 0.7f)
                piste.pisteSpec?.strokeColor != null && pal.isDark -> piste.pisteSpec.strokeColor
                piste.pisteSpec != null -> piste.pisteSpec.fillColor
                else -> BorderSubtle
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = pillBg,
                border = BorderStroke(1.dp, pillBorder)
            ) {
                Text(
                    text = piste.ref,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        val headerTitle = resolveDisplayTitle(piste, hasRefPill = !piste.ref.isNullOrBlank())
            ?: if (piste.isLift) {
                stringResource(R.string.live_piste_hud_lift_badge)
            } else {
                stringResource(R.string.live_piste_hud_unnamed_piste)
            }
        Text(
            text = headerTitle,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (showSubtitleChip) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Text(
                    text = piste.subtitleLabel.asString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (piste.isLift) SignalAmber else TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun resolveDisplayTitle(
    piste: LivePisteHudUi,
    hasRefPill: Boolean
): String? {
    if (piste.name.isNotBlank()) return piste.name
    if (hasRefPill) return null
    if (!piste.ref.isNullOrBlank()) return piste.ref
    return if (piste.isLift) {
        stringResource(R.string.live_piste_hud_lift_badge)
    } else if (piste.pisteSpec != null && piste.pisteSpec.difficulty != OsmPisteDifficulty.UNKNOWN) {
        piste.pisteSpec.label.asString()
    } else {
        stringResource(R.string.live_piste_hud_unnamed_piste)
    }
}

@Composable
private fun LivePisteLeadingBadge(
    piste: LivePisteHudUi,
    badgeSizeDp: Int
) {
    if (piste.isLift) {
        Box(
            modifier = Modifier
                .size(badgeSizeDp.dp)
                .clip(CircleShape)
                .background(SignalAmber.copy(alpha = 0.2f))
                .border(1.5.dp, SignalAmber, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Tram,
                contentDescription = null,
                tint = SignalAmber,
                modifier = Modifier.size((badgeSizeDp * 0.6f).dp)
            )
        }
    } else if (piste.pisteSpec != null) {
        LivePisteDifficultyMarker(
            spec = piste.pisteSpec,
            modifier = Modifier.size(badgeSizeDp.dp)
        )
    }
}

/**
 * Renders the regional (EU / North America / Japan) color & shape difficulty marker from
 * [PisteVisualSpec] with high-contrast OLED-safe strokes and colorblind-friendly geometry.
 */
@Composable
fun LivePisteDifficultyMarker(
    spec: PisteVisualSpec,
    modifier: Modifier = Modifier
) {
    val pal = LocalPisteLabPalette.current
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val strokePx = 1.6.dp.toPx()

            fun resolvedDiamondOutline(): Color = if (pal.isDark) {
                spec.strokeColor ?: Color.White.copy(alpha = 0.88f)
            } else {
                if (spec.strokeColor == null || spec.strokeColor == Color(0xFFF9FAFB)) {
                    Color(0xFF1F2937).copy(alpha = 0.88f)
                } else {
                    spec.strokeColor
                }
            }

            when (spec.shape) {
                PisteMarkerShape.CIRCLE -> {
                    val r = minOf(w, h) * 0.44f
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
                    val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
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

                PisteMarkerShape.DOUBLE_DIAMOND -> {
                    val r = minOf(w, h) * 0.34f
                    val offsetX = w * 0.18f
                    val outline = resolvedDiamondOutline()
                    for (dx in listOf(-offsetX, offsetX)) {
                        val dcx = cx + dx
                        val diamond = Path().apply {
                            moveTo(dcx, cy - r)
                            lineTo(dcx + r, cy)
                            lineTo(dcx, cy + r)
                            lineTo(dcx - r, cy)
                            close()
                        }
                        drawPath(path = diamond, color = spec.fillColor, style = Fill)
                        drawPath(path = diamond, color = outline, style = Stroke(width = strokePx))
                    }
                }

                PisteMarkerShape.DIAMOND,
                PisteMarkerShape.DIAMOND_EXCLAMATION,
                PisteMarkerShape.DASHED_DIAMOND -> {
                    val r = minOf(w, h) * 0.46f
                    val diamond = Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r, cy)
                        lineTo(cx, cy + r)
                        lineTo(cx - r, cy)
                        close()
                    }
                    drawPath(path = diamond, color = spec.fillColor, style = Fill)
                    val outline = resolvedDiamondOutline()
                    val pathEffect = if (spec.shape == PisteMarkerShape.DASHED_DIAMOND) {
                        PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
                    } else {
                        null
                    }
                    drawPath(
                        path = diamond,
                        color = outline,
                        style = Stroke(width = strokePx, pathEffect = pathEffect)
                    )
                }

                PisteMarkerShape.TRIANGLE -> {
                    val r = minOf(w, h) * 0.45f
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

        if (spec.shape == PisteMarkerShape.DIAMOND_EXCLAMATION) {
            Text(
                text = "!",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}
