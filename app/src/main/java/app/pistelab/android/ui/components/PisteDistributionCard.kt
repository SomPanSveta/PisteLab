package app.pistelab.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.engine.PisteDifficultyDistribution
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.ui.detail.PisteShapeMarker
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.i18n.adaptPisteColorForSurface
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Immutable
data class PisteDistributionItemUi(
    val key: String,
    val visualSpec: PisteVisualSpec,
    val distance: FormattedQuantity,
    val avgSpeed: FormattedQuantity?,
    val maxSpeed: FormattedQuantity?,
    val runCount: Int,
    val fraction: Float,
    val percentage: Int
)

@Immutable
data class PisteDistributionUi(
    val totalDistance: FormattedQuantity,
    val items: List<PisteDistributionItemUi>
) {
    val isEmpty: Boolean
        get() = items.isEmpty()
}

fun PisteDifficultyDistribution.toUi(
    measurement: MeasurementSystem,
    schemePreference: PisteColorScheme,
    latitude: Double? = null,
    longitude: Double? = null
): PisteDistributionUi? {
    if (isEmpty) return null
    val mappedItems = buckets.map { bucket ->
        PisteDistributionItemUi(
            key = bucket.rawDifficultyKey,
            visualSpec = PisteDifficultyMapper.map(
                rawOsmTag = bucket.rawDifficultyKey,
                schemePreference = schemePreference,
                latitude = latitude,
                longitude = longitude
            ),
            distance = UnitFormatter.formatDistance(
                meters = bucket.distanceMeters,
                preference = measurement
            ),
            avgSpeed = bucket.avgSpeedMps?.let {
                UnitFormatter.formatDetailSpeed(speedMps = it, preference = measurement)
            },
            maxSpeed = bucket.maxSpeedMps?.let {
                UnitFormatter.formatDetailSpeed(speedMps = it, preference = measurement)
            },
            runCount = bucket.runCount,
            fraction = bucket.fraction,
            percentage = bucket.percentage
        )
    }
    return PisteDistributionUi(
        totalDistance = UnitFormatter.formatDistance(
            meters = totalClassifiedDistanceMeters,
            preference = measurement
        ),
        items = mappedItems
    )
}

/**
 * High-contrast OLED bento card displaying a circular donut chart of classified ski distance
 * alongside per-difficulty distance, average speed, and peak speed.
 */
@Composable
fun PisteDistributionBentoCard(
    distribution: PisteDistributionUi,
    title: String,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefreshClick: (() -> Unit)? = null,
    refreshContentDescription: String? = null,
    footerText: String? = null
) {
    val isDark = LocalPisteLabPalette.current.isDark

    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (onRefreshClick != null) {
                    IconButton(
                        onClick = onRefreshClick,
                        enabled = !isRefreshing,
                        modifier = Modifier.size(34.dp)
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = refreshContentDescription,
                                tint = GlacierCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PisteDistributionDonutChart(
                    distribution = distribution,
                    isDark = isDark,
                    diameter = 108.dp,
                    strokeWidth = 13.dp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    distribution.items.forEach { item ->
                        PisteDistributionRow(item = item)
                    }
                }
            }

            if (!footerText.isNullOrBlank()) {
                BentoHairlineDivider()
                Text(
                    text = footerText,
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
private fun PisteDistributionDonutChart(
    distribution: PisteDistributionUi,
    isDark: Boolean,
    diameter: Dp,
    strokeWidth: Dp
) {
    val trackColor = SurfaceElevated
    val slices: List<Pair<Color, Float>> = distribution.items.map { item ->
        adaptPisteColorForSurface(item.visualSpec.chartColor, isDark) to item.fraction
    }

    Box(
        modifier = Modifier.size(diameter),
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val strokePx = strokeWidth.toPx()
                    val inset = strokePx / 2f
                    val arcSize = Size(
                        width = (size.width - strokePx).coerceAtLeast(1f),
                        height = (size.height - strokePx).coerceAtLeast(1f)
                    )
                    val topLeft = Offset(inset, inset)
                    val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    val gapDegrees = if (slices.size > 1) 3.5f else 0f

                    onDrawBehind {
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = strokeStyle
                        )

                        var startAngle = -90f
                        for ((color, fraction) in slices) {
                            if (fraction <= 0f) continue
                            val rawSweep = (fraction * 360f).coerceIn(0f, 360f)
                            val sweep = (rawSweep - gapDegrees).coerceAtLeast(2f)
                            drawArc(
                                color = color,
                                startAngle = startAngle + gapDegrees / 2f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = strokeStyle
                            )
                            startAngle += rawSweep
                        }
                    }
                }
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = distribution.totalDistance.numericText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(distribution.totalDistance.unitResId),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PisteDistributionRow(item: PisteDistributionItemUi) {
    val distanceText = item.distance.toUiText().asString()
    val avgText = item.avgSpeed?.toUiText()?.asString()
    val maxText = item.maxSpeed?.toUiText()?.asString()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                PisteShapeMarker(
                    spec = item.visualSpec,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = item.visualSpec.label.asString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = stringResource(R.string.piste_distribution_percent_format, item.percentage),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (avgText != null) {
                    stringResource(R.string.piste_distribution_dist_avg_format, distanceText, avgText)
                } else {
                    distanceText
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (maxText != null) {
                Text(
                    text = stringResource(R.string.detail_run_header_max_speed_format, maxText),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1
                )
            }
        }
    }
}
