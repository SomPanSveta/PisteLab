package app.pistelab.android.ui.forecast

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.weather.WindRiskTier
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.detail.WmoWeatherMapper
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.GlacierCyanContainer
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyanContainer
import app.pistelab.android.ui.theme.OnRescueRedContainer
import app.pistelab.android.ui.theme.OnSignalAmberContainer
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Composable
internal fun SmartMorningBriefCard(
    hero: ForecastHeroUi,
    openLiftsCount: Int?,
    totalLiftsCount: Int?
) {
    val windText = "${hero.summitWindMax.numericText} ${stringResource(hero.summitWindMax.unitResId)}"
    val snow24hText = "${hero.next24hSnowfall.numericText} ${stringResource(hero.next24hSnowfall.unitResId)}"
    val hasLiftCounts = openLiftsCount != null && totalLiftsCount != null && totalLiftsCount > 0
    val isHighWind = hero.windRiskTier == WindRiskTier.HIGH

    val (accent, briefText) = when {
        isHighWind -> SignalAmber to stringResource(
            R.string.snow_forecast_morning_brief_wind,
            windText
        )
        hero.hasPowderAlert && hasLiftCounts -> GlacierCyan to stringResource(
            R.string.snow_forecast_morning_brief_powder_lifts,
            snow24hText,
            windText,
            openLiftsCount!!,
            totalLiftsCount!!
        )
        hero.hasPowderAlert -> GlacierCyan to stringResource(
            R.string.snow_forecast_morning_brief_powder,
            snow24hText,
            windText
        )
        hasLiftCounts -> AlpineGreen to stringResource(
            R.string.snow_forecast_morning_brief_good_lifts,
            windText,
            openLiftsCount!!,
            totalLiftsCount!!
        )
        else -> AlpineGreen to stringResource(
            R.string.snow_forecast_morning_brief_good,
            snow24hText,
            windText
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isHighWind) Icons.Outlined.WarningAmber else Icons.Outlined.AcUnit,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = briefText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun StaleOfflineCacheBanner(
    updatedTimeText: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SignalAmberContainer,
        border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = SignalAmber,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.snow_forecast_stale_banner, updatedTimeText),
                style = MaterialTheme.typography.labelLarge,
                color = OnSignalAmberContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun SnowForecastHeroCard(
    hero: ForecastHeroUi,
    updatedTimeText: String,
    onTogglePin: () -> Unit
) {
    val telemetryType = LocalTelemetryTypography.current
    val daytimeSnowColor = daytimeSnowBarColor()

    BentoCard(
        borderColor = if (hero.hasPowderAlert) GlacierCyan.copy(alpha = 0.7f) else BorderSubtle
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = hero.resortName.asString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!hero.countryCode.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, BorderSubtle)
                            ) {
                                Text(
                                    text = hero.countryCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hero.summitElevationText != null) {
                            Text(
                                text = hero.summitElevationText.asString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = GlacierCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = stringResource(R.string.snow_forecast_updated_at, updatedTimeText),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (hero.canPin) {
                    IconButton(onClick = onTogglePin) {
                        Icon(
                            imageVector = if (hero.isPinned) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = stringResource(
                                if (hero.isPinned) {
                                    R.string.snow_forecast_unpin_desc
                                } else {
                                    R.string.snow_forecast_pin_desc
                                }
                            ),
                            tint = if (hero.isPinned) SignalAmber else TextSecondary
                        )
                    }
                }
            }

            if (hero.hasPowderAlert) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GlacierCyanContainer,
                    border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.7f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AcUnit,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.snow_forecast_powder_alert),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = OnGlacierCyanContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.snow_forecast_next_24h),
                    valueText = hero.next24hSnowfall.numericText,
                    unitText = stringResource(hero.next24hSnowfall.unitResId),
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    icon = Icons.Outlined.AcUnit,
                    valueStyle = telemetryType.heroKpiValue,
                    modifier = Modifier.weight(1f)
                )

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SnowWindowChip(
                        dotColor = GlacierCyan,
                        label = stringResource(R.string.snow_forecast_overnight_label),
                        valueText = hero.todayOvernightSnowfall.toUiText().asString()
                    )
                    SnowWindowChip(
                        dotColor = daytimeSnowColor,
                        label = stringResource(R.string.snow_forecast_daytime_label),
                        valueText = hero.todayDaytimeSnowfall.toUiText().asString()
                    )
                }
            }

            BentoHairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ForecastSummaryTile(
                    label = stringResource(R.string.snow_forecast_next_overnight),
                    value = hero.nextOvernightSnowfall.toUiText().asString(),
                    accent = GlacierCyan,
                    modifier = Modifier.weight(1f)
                )
                ForecastSummaryTile(
                    label = stringResource(R.string.snow_forecast_next_72h),
                    value = hero.next72hSnowfall.toUiText().asString(),
                    accent = daytimeSnowColor,
                    modifier = Modifier.weight(1f)
                )
                ForecastSummaryTile(
                    label = stringResource(R.string.snow_forecast_total_10d),
                    value = hero.total10DaySnowfall.toUiText().asString(),
                    accent = AlpineGreen,
                    modifier = Modifier.weight(1f)
                )
            }

            BentoHairlineDivider()

            // Freezing level vs summit indicator
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Thermostat,
                            contentDescription = null,
                            tint = freezingTierColor(hero.freezingSummitTier),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.snow_forecast_freezing_level_label),
                            style = telemetryType.kpiLabel,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = hero.freezingLevelAvg?.toUiText()?.asString()
                            ?: stringResource(R.string.snow_forecast_metric_unavailable),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }

                if (hero.freezingLevelIndicatorProgress != null) {
                    FreezingLevelVsSummitBar(
                        progress = hero.freezingLevelIndicatorProgress,
                        tier = hero.freezingSummitTier
                    )
                }

                val tierStatusRes = when (hero.freezingSummitTier) {
                    FreezingSummitTier.DRY_SNOW -> R.string.snow_forecast_freezing_dry_snow
                    FreezingSummitTier.MARGINAL -> R.string.snow_forecast_freezing_marginal
                    FreezingSummitTier.ABOVE_FREEZING -> R.string.snow_forecast_freezing_rain_risk
                    FreezingSummitTier.UNKNOWN -> null
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (tierStatusRes != null) {
                        Text(
                            text = stringResource(tierStatusRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = freezingTierColor(hero.freezingSummitTier),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (hero.snowDepth != null) {
                        Text(
                            text = stringResource(
                                R.string.snow_forecast_snow_depth_format,
                                hero.snowDepth.toUiText().asString()
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            BentoHairlineDivider()

            // Summit Wind & Gusts with Wind-Hold Risk badge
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
                        imageVector = if (hero.windRiskTier == WindRiskTier.WIND_HOLD_RISK) {
                            Icons.Outlined.WarningAmber
                        } else {
                            Icons.Outlined.Air
                        },
                        contentDescription = null,
                        tint = windRiskAccentColor(hero.windRiskTier),
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.snow_forecast_summit_wind_label),
                            style = telemetryType.kpiLabel,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                R.string.snow_forecast_wind_gust_format,
                                hero.summitWindMax.toUiText().asString(),
                                hero.summitGustMax.toUiText().asString()
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                WindRiskBadge(tier = hero.windRiskTier)
            }
        }
    }
}

@Composable
private fun SnowWindowChip(
    dotColor: Color,
    label: String,
    valueText: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1
        )
        Text(
            text = valueText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun ForecastSummaryTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = telemetryType.kpiLabel,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FreezingLevelVsSummitBar(
    progress: Float,
    tier: FreezingSummitTier
) {
    val fillColor = freezingTierColor(tier)
    val trackColor = SurfaceElevated
    val markerColor = TextPrimary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0.04f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(5.dp))
                .background(fillColor)
        )
        // Center summit tick marker (0.5 = freezing level equals summit elevation)
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(2.dp)
                .fillMaxHeight()
                .background(markerColor.copy(alpha = 0.85f))
        )
    }
}

@Composable
internal fun WindRiskBadge(tier: WindRiskTier) {
    val (bg, fg, labelRes) = when (tier) {
        WindRiskTier.CALM -> Triple(
            AlpineGreen.copy(alpha = 0.16f),
            AlpineGreen,
            R.string.snow_forecast_wind_risk_calm
        )
        WindRiskTier.MODERATE -> Triple(
            GlacierCyanContainer,
            OnGlacierCyanContainer,
            R.string.snow_forecast_wind_risk_moderate
        )
        WindRiskTier.HIGH -> Triple(
            SignalAmberContainer,
            OnSignalAmberContainer,
            R.string.snow_forecast_wind_risk_high
        )
        WindRiskTier.WIND_HOLD_RISK -> Triple(
            RescueRedContainer,
            OnRescueRedContainer,
            R.string.snow_forecast_wind_risk_hold
        )
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, windRiskAccentColor(tier).copy(alpha = 0.55f))
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
internal fun SnowForecastDayCard(
    day: SnowForecastDayItemUi,
    onClick: () -> Unit
) {
    val weatherVisual = remember(day.weatherCode) { WmoWeatherMapper.map(day.weatherCode) }
    val daytimeColor = daytimeSnowBarColor()
    val cardBorder = when {
        day.isSelected -> GlacierCyan
        day.isPowderAlert -> GlacierCyan.copy(alpha = 0.55f)
        else -> BorderSubtle
    }

    BentoCard(
        borderColor = cardBorder,
        onClick = onClick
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
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (day.hasSnowfall) GlacierCyanContainer else SurfaceElevated,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = weatherVisual.icon,
                                contentDescription = weatherVisual.label.asString(),
                                tint = if (day.hasSnowfall) GlacierCyan else TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = day.dateLabel.asString(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (day.isPowderAlert) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = GlacierCyan
                                ) {
                                    Text(
                                        text = stringResource(R.string.snow_forecast_powder_alert),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = OnGlacierCyan,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = weatherVisual.label.asString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (day.precipProbabilityPct != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WaterDrop,
                                        contentDescription = null,
                                        tint = GlacierCyan,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.snow_forecast_precip_prob,
                                            day.precipProbabilityPct
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = day.totalSnowfall.toUiText().asString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (day.hasSnowfall) GlacierCyan else TextSecondary,
                        maxLines = 1
                    )
                    if (day.snowDepth != null) {
                        Text(
                            text = day.snowDepth.toUiText().asString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SnowWindowChip(
                    dotColor = GlacierCyan,
                    label = stringResource(R.string.snow_forecast_overnight_label),
                    valueText = day.overnightSnowfall.toUiText().asString()
                )
                SnowWindowChip(
                    dotColor = daytimeColor,
                    label = stringResource(R.string.snow_forecast_daytime_label),
                    valueText = day.daytimeSnowfall.toUiText().asString()
                )
            }

            BentoHairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Thermostat,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    val tempText = if (day.tempMin != null && day.tempMax != null) {
                        stringResource(
                            R.string.snow_forecast_temp_range,
                            day.tempMin.toUiText().asString(),
                            day.tempMax.toUiText().asString()
                        )
                    } else {
                        stringResource(R.string.snow_forecast_metric_unavailable)
                    }
                    Text(
                        text = tempText,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Landscape,
                        contentDescription = null,
                        tint = SignalAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = day.freezingLevelAvg?.toUiText()?.asString()
                            ?: stringResource(R.string.snow_forecast_metric_unavailable),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Air,
                        contentDescription = null,
                        tint = windRiskAccentColor(day.windRiskTier),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = day.gustMax.toUiText().asString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    WindRiskBadge(tier = day.windRiskTier)
                }
            }
        }
    }
}

@Composable
internal fun daytimeSnowBarColor(): Color =
    if (LocalPisteLabPalette.current.isDark) Color(0xFF3B82F6) else Color(0xFF1D4ED8)

@Composable
internal fun freezingTierColor(tier: FreezingSummitTier): Color = when (tier) {
    FreezingSummitTier.DRY_SNOW -> GlacierCyan
    FreezingSummitTier.MARGINAL -> SignalAmber
    FreezingSummitTier.ABOVE_FREEZING -> RescueRed
    FreezingSummitTier.UNKNOWN -> TextSecondary
}

@Composable
internal fun windRiskAccentColor(tier: WindRiskTier): Color = when (tier) {
    WindRiskTier.CALM -> AlpineGreen
    WindRiskTier.MODERATE -> GlacierCyan
    WindRiskTier.HIGH -> SignalAmber
    WindRiskTier.WIND_HOLD_RISK -> RescueRed
}
