package app.pistelab.android.ui.forecast

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Composable
internal fun TenDaySnowfallChartCard(
    chart: SnowForecastChartUi,
    onSelectDay: (Int) -> Unit
) {
    val overnightColor = GlacierCyan
    val daytimeColor = daytimeSnowBarColor()
    val freezingLineColor = SignalAmber
    val summitLineColor = TextSecondary.copy(alpha = 0.55f)
    val gridColor = BorderSubtle
    val selectionTint = GlacierCyan.copy(alpha = 0.12f)
    val dotCenterColor = SurfaceCard

    val currentOnSelectDay by rememberUpdatedState(onSelectDay)
    val selectedIdxState = rememberUpdatedState(chart.selectedDayIndex)
    val selectedDay = chart.days.getOrNull(chart.selectedDayIndex)

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.snow_forecast_chart_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // Legend row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChartLegendItem(
                    color = overnightColor,
                    label = stringResource(R.string.snow_forecast_chart_legend_overnight)
                )
                ChartLegendItem(
                    color = daytimeColor,
                    label = stringResource(R.string.snow_forecast_chart_legend_daytime)
                )
                ChartLegendItem(
                    color = freezingLineColor,
                    label = stringResource(R.string.snow_forecast_chart_legend_freezing),
                    isLine = true
                )
                if (chart.summitElevationMeters != null) {
                    ChartLegendItem(
                        color = summitLineColor,
                        label = stringResource(R.string.snow_forecast_chart_legend_summit),
                        isLine = true
                    )
                }
            }

            if (selectedDay != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.snow_forecast_chart_selected_summary,
                                selectedDay.fullDayLabel.asString(),
                                selectedDay.overnightFormatted.toUiText().asString(),
                                selectedDay.daytimeFormatted.toUiText().asString()
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedDay.freezingLevelFormatted != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = selectedDay.freezingLevelFormatted.toUiText().asString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = freezingLineColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (chart.days.isEmpty()) {
                Text(
                    text = stringResource(R.string.snow_forecast_chart_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            } else {
                // Compact snowfall values above each bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    chart.days.forEach { day ->
                        Text(
                            text = day.totalCompactLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (day.isPowderAlert) FontWeight.Bold else FontWeight.Normal,
                            color = if (day.isPowderAlert) GlacierCyan else TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                        .pointerInput(chart.days.size) {
                            detectTapGestures { offset ->
                                val count = chart.days.size
                                if (count > 0 && size.width > 0) {
                                    val tappedIdx = ((offset.x / size.width) * count)
                                        .toInt()
                                        .coerceIn(0, count - 1)
                                    currentOnSelectDay(tappedIdx)
                                }
                            }
                        }
                        .drawWithCache {
                            val width = size.width
                            val height = size.height
                            val topPad = 8.dp.toPx()
                            val bottomPad = 4.dp.toPx()
                            val plotHeight = (height - topPad - bottomPad).coerceAtLeast(1f)
                            val baselineY = height - bottomPad
                            val count = chart.days.size.coerceAtLeast(1)
                            val slotWidth = width / count
                            val barWidth = (slotWidth * 0.54f).coerceIn(8.dp.toPx(), 26.dp.toPx())
                            val cornerPx = 4.dp.toPx()
                            val corner = CornerRadius(cornerPx, cornerPx)
                            val selCorner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            val selInset = 2.dp.toPx()
                            val stubH = 2.dp.toPx()
                            val minBarPx = 4.dp.toPx()
                            val gridStroke = 1.dp.toPx()
                            val summitStroke = 1.2.dp.toPx()
                            val summitDash = PathEffect.dashPathEffect(
                                floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                                0f
                            )
                            val freezingStroke = Stroke(
                                width = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                            val selOuterRadius = 4.8.dp.toPx()
                            val unselOuterRadius = 3.2.dp.toPx()
                            val selInnerRadius = 2.dp.toPx()
                            val unselInnerRadius = 1.2.dp.toPx()

                            val freezingVals = chart.days.mapNotNull { it.freezingLevelMeters }
                            var summitLineY: Float? = null
                            val freezingLinePath = Path()
                            val pointOffsets = ArrayList<Pair<Int, Offset>>(chart.days.size)
                            if (freezingVals.isNotEmpty()) {
                                val allAltitudes = buildList {
                                    addAll(freezingVals)
                                    chart.summitElevationMeters?.let { add(it) }
                                }
                                val minAlt = (allAltitudes.minOrNull() ?: 0f) - 250f
                                val maxAlt = (allAltitudes.maxOrNull() ?: 3_000f) + 250f
                                val altSpan = (maxAlt - minAlt).coerceAtLeast(500f)

                                fun altitudeToY(meters: Float): Float {
                                    val norm = ((meters - minAlt) / altSpan).coerceIn(0f, 1f)
                                    return topPad + plotHeight * (1f - norm)
                                }

                                summitLineY = chart.summitElevationMeters?.let(::altitudeToY)

                                var started = false
                                chart.days.forEachIndexed { idx, day ->
                                    val fl = day.freezingLevelMeters ?: return@forEachIndexed
                                    val x = idx * slotWidth + slotWidth / 2f
                                    val y = altitudeToY(fl)
                                    pointOffsets.add(idx to Offset(x, y))
                                    if (!started) {
                                        freezingLinePath.moveTo(x, y)
                                        started = true
                                    } else {
                                        freezingLinePath.lineTo(x, y)
                                    }
                                }
                            }

                            onDrawBehind {
                                for (step in 0..2) {
                                    val y = topPad + plotHeight * (step / 2f)
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(0f, y),
                                        end = Offset(width, y),
                                        strokeWidth = gridStroke
                                    )
                                }

                                val selIdx = selectedIdxState.value.coerceIn(0, count - 1)
                                drawRoundRect(
                                    color = selectionTint,
                                    topLeft = Offset(selIdx * slotWidth + selInset, topPad),
                                    size = Size((slotWidth - selInset * 2f).coerceAtLeast(1f), plotHeight),
                                    cornerRadius = selCorner
                                )

                                val snowScaleMax = chart.maxSnowDisplay.coerceAtLeast(1f)
                                chart.days.forEachIndexed { idx, day ->
                                    val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                                    val overnightFrac = (day.overnightDisplay / snowScaleMax).coerceIn(0f, 1f)
                                    val daytimeFrac = (day.daytimeDisplay / snowScaleMax).coerceIn(0f, 1f)
                                    val totalFrac = (overnightFrac + daytimeFrac).coerceIn(0f, 1f)

                                    if (totalFrac <= 0f) {
                                        drawRoundRect(
                                            color = gridColor,
                                            topLeft = Offset(left, baselineY - stubH),
                                            size = Size(barWidth, stubH),
                                            cornerRadius = corner
                                        )
                                    } else {
                                        val totalPx = (plotHeight * totalFrac * 0.88f).coerceAtLeast(minBarPx)
                                        val overnightPx = if (day.overnightDisplay > 0f) {
                                            totalPx * (day.overnightDisplay / day.totalDisplay.coerceAtLeast(0.001f))
                                        } else {
                                            0f
                                        }
                                        val daytimePx = (totalPx - overnightPx).coerceAtLeast(0f)

                                        if (overnightPx > 0.5f) {
                                            drawRoundRect(
                                                color = overnightColor,
                                                topLeft = Offset(left, baselineY - overnightPx),
                                                size = Size(barWidth, overnightPx),
                                                cornerRadius = corner
                                            )
                                        }
                                        if (daytimePx > 0.5f) {
                                            drawRoundRect(
                                                color = daytimeColor,
                                                topLeft = Offset(left, baselineY - overnightPx - daytimePx),
                                                size = Size(barWidth, daytimePx),
                                                cornerRadius = corner
                                            )
                                        }
                                    }
                                }

                                summitLineY?.let { summitY ->
                                    drawLine(
                                        color = summitLineColor,
                                        start = Offset(0f, summitY),
                                        end = Offset(width, summitY),
                                        strokeWidth = summitStroke,
                                        pathEffect = summitDash
                                    )
                                }

                                if (pointOffsets.size >= 2) {
                                    drawPath(
                                        path = freezingLinePath,
                                        color = freezingLineColor,
                                        style = freezingStroke
                                    )
                                }

                                pointOffsets.forEach { (idx, pt) ->
                                    val isSelected = idx == selIdx
                                    drawCircle(
                                        color = freezingLineColor,
                                        radius = if (isSelected) selOuterRadius else unselOuterRadius,
                                        center = pt
                                    )
                                    drawCircle(
                                        color = dotCenterColor,
                                        radius = if (isSelected) selInnerRadius else unselInnerRadius,
                                        center = pt
                                    )
                                }
                            }
                        }
                )

                // Day abbreviations below bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    chart.days.forEach { day ->
                        val isSelected = day.dayIndex == chart.selectedDayIndex
                        Text(
                            text = day.shortDayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) GlacierCyan else TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Scale metadata footer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            R.string.snow_forecast_chart_scale_snow,
                            chart.maxSnowFormatted.toUiText().asString()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (chart.minFreezingFormatted != null && chart.maxFreezingFormatted != null) {
                        Text(
                            text = stringResource(
                                R.string.snow_forecast_chart_scale_freezing,
                                chart.minFreezingFormatted.toUiText().asString(),
                                chart.maxFreezingFormatted.toUiText().asString()
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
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
private fun ChartLegendItem(
    color: Color,
    label: String,
    isLine: Boolean = false
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (isLine) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
