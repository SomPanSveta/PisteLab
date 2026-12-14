package app.pistelab.android.ui.slovakia

import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

/**
 * Opens an external web URL in Chrome Custom Tabs with a safe fallback to `ACTION_VIEW`.
 */
fun openExternalWebPage(context: Context, url: String) {
    val uri = runCatching { url.toUri() }.getOrNull() ?: return
    val launchedCustomTab = runCatching {
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, uri)
    }.isSuccess
    if (!launchedCustomTab) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

/**
 * High-contrast OLED country filter strip (`All / SK / CZ`) for switching regional ski resort presets.
 */
@Composable
fun RegionalCountryFilterRow(
    selected: ResortCountry?,
    onSelect: (ResortCountry?) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        null to R.string.regional_country_filter_all,
        ResortCountry.SK to R.string.regional_country_filter_sk,
        ResortCountry.CZ to R.string.regional_country_filter_cz
    )
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(
            items = options,
            key = { it.first?.isoCode ?: "ALL" }
        ) { (country, labelRes) ->
            val isSelected = selected == country
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(country) },
                label = {
                    Text(
                        text = stringResource(labelRes),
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
                    selected = isSelected,
                    borderColor = BorderSubtle,
                    selectedBorderColor = GlacierCyan
                )
            )
        }
    }
}

/**
 * Live SK/CZ Resort operational status summary Bento card (lifts, pistes, snow depth &
 * condition quality, queue waiting time, 1-tap full status sheet & Resort Explorer).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SlovakLiveStatusSummaryCard(
    status: SlovakLiveStatusCardUi,
    is24Hour: Boolean,
    onOpenAllStatusClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenResortExplorerClick: (() -> Unit)? = null
) {
    val telemetryType = LocalTelemetryTypography.current
    val snowConditionAccent = SlovakiaLiveUiMappers.snowConditionColor(status.snowConditionGrade)
    val updatedTimeText = remember(status.updatedAtEpochMs, is24Hour) {
        UnitFormatter.formatTime(status.updatedAtEpochMs, is24Hour = is24Hour)
    }

    BentoCard(
        modifier = modifier,
        borderColor = AlpineGreen.copy(alpha = 0.45f)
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
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sensors,
                        contentDescription = null,
                        tint = AlpineGreen,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.sk_live_status_card_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = if (!status.providerName.isNullOrBlank()) {
                            stringResource(
                                R.string.live_status_source_updated_format,
                                status.providerName,
                                updatedTimeText
                            )
                        } else {
                            updatedTimeText
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (status.isStale) {
                    CompactBadgePill(
                        text = stringResource(R.string.shmu_stale_badge),
                        accent = SignalAmber
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiveMetricTile(
                    label = stringResource(R.string.live_status_summary_open_lifts),
                    value = "${status.openLiftsCount}/${status.totalLiftsCount}",
                    accent = if (status.openLiftsCount > 0) AlpineGreen else RescueRed,
                    modifier = Modifier.weight(1f)
                )
                LiveMetricTile(
                    label = stringResource(R.string.live_status_summary_open_pistes),
                    value = "${status.openPistesCount}/${status.totalPistesCount}",
                    accent = if (status.openPistesCount > 0) GlacierCyan else RescueRed,
                    modifier = Modifier.weight(1f)
                )
                if (status.snowDepthText != null) {
                    LiveMetricTile(
                        label = stringResource(R.string.live_status_snow_summary_label),
                        value = status.snowDepthText.asString(),
                        accent = snowConditionAccent,
                        subtitle = status.snowConditionLabel?.asString(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (status.maxWaitText != null || (status.snowDepthText == null && status.snowConditionLabel != null)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (status.snowDepthText == null && status.snowConditionLabel != null) {
                        CompactBadgePill(
                            text = status.snowConditionLabel.asString(),
                            accent = snowConditionAccent
                        )
                    }
                    if (status.maxWaitText != null) {
                        CompactBadgePill(
                            text = "${stringResource(R.string.sk_live_status_max_wait_label)}: ${status.maxWaitText.asString()}",
                            accent = SignalAmber
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenAllStatusClick,
                    border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sensors,
                        contentDescription = null,
                        tint = AlpineGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.sk_live_status_view_all_action),
                        style = telemetryType.kpiLabel,
                        color = AlpineGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onOpenResortExplorerClick != null) {
                    OutlinedButton(
                        onClick = onOpenResortExplorerClick,
                        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Explore,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.sk_live_status_explore_resort_action),
                            style = telemetryType.kpiLabel,
                            color = GlacierCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!status.attributionText.isNullOrBlank()) {
                Text(
                    text = status.attributionText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Real-time measured high-mountain weather station data from official SHMÚ Open Data.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShmuLiveStationsCard(
    shmu: ShmuStationsCardUi,
    is24Hour: Boolean,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard(modifier = modifier) {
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
                        imageVector = Icons.Outlined.Thermostat,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = shmu.title.asString(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = shmu.sourceAttribution.asString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (shmu.isStale) {
                    CompactBadgePill(
                        text = stringResource(R.string.shmu_stale_badge),
                        accent = SignalAmber
                    )
                }
            }

            shmu.stations.forEachIndexed { index, station ->
                if (index > 0) {
                    BentoHairlineDivider()
                }
                val obsTime = remember(station.observedAtEpochMs, is24Hour) {
                    UnitFormatter.formatTime(station.observedAtEpochMs, is24Hour = is24Hour)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${station.stationName} (${station.elevation.toUiText().asString()})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.shmu_observed_at, obsTime),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (station.temperature != null) {
                            Text(
                                text = station.temperature.toUiText().asString(),
                                style = telemetryType.bentoKpiValue,
                                color = GlacierCyan,
                                maxLines = 1
                            )
                        }
                    }

                    // Wind + gusts row with directional compass & wind-hold highlight
                    if (station.windSpeed != null || station.windGust != null) {
                        val windAccent = if (station.isWindHoldRisk) SignalAmber else TextPrimary
                        val windDirLabel = station.windDirectionResId?.let { stringResource(it) }
                        val windText = when {
                            station.windSpeed != null && windDirLabel != null ->
                                stringResource(
                                    R.string.shmu_wind_with_dir_format,
                                    station.windSpeed.toUiText().asString(),
                                    windDirLabel
                                )
                            station.windSpeed != null -> station.windSpeed.toUiText().asString()
                            else -> null
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = if (station.isWindHoldRisk) SignalAmber.copy(alpha = 0.14f) else SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (station.isWindHoldRisk) SignalAmber.copy(alpha = 0.65f) else BorderSubtle
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (station.isWindHoldRisk) {
                                            Icons.Outlined.WarningAmber
                                        } else {
                                            Icons.Outlined.Air
                                        },
                                        contentDescription = null,
                                        tint = if (station.isWindHoldRisk) SignalAmber else GlacierCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    val combined = when {
                                        windText != null && station.windGust != null ->
                                            stringResource(
                                                R.string.snow_forecast_wind_gust_format,
                                                windText,
                                                station.windGust.toUiText().asString()
                                            )
                                        windText != null -> windText
                                        else -> "${stringResource(R.string.shmu_metric_gusts)}: ${station.windGust!!.toUiText().asString()}"
                                    }
                                    Text(
                                        text = combined,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = windAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (station.isWindHoldRisk) {
                                    Text(
                                        text = stringResource(R.string.snow_forecast_wind_risk_hold),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = SignalAmber,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Secondary meteorological metrics strip (Snow, Pressure, Humidity, Visibility)
                    val hasSecondary = station.snowDepth != null ||
                        station.pressure != null ||
                        station.humidityPct != null ||
                        station.visibility != null
                    if (hasSecondary) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            station.snowDepth?.let { depth ->
                                StationMiniChip(
                                    label = stringResource(R.string.shmu_metric_snow),
                                    value = depth.toUiText().asString(),
                                    accent = GlacierCyan
                                )
                            }
                            station.humidityPct?.let { rh ->
                                StationMiniChip(
                                    label = stringResource(R.string.shmu_metric_humidity),
                                    value = stringResource(R.string.shmu_humidity_format, rh),
                                    accent = TextSecondary
                                )
                            }
                            station.pressure?.let { hpa ->
                                StationMiniChip(
                                    label = stringResource(R.string.shmu_metric_pressure),
                                    value = hpa.toUiText().asString(),
                                    accent = TextSecondary
                                )
                            }
                            station.visibility?.let { vis ->
                                StationMiniChip(
                                    label = stringResource(R.string.shmu_metric_visibility),
                                    value = vis.toUiText().asString(),
                                    accent = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Official daily HZS avalanche bulletin card (`laviny.sk` EAWS CAAML XML) with European danger
 * level badge, elevation band ratings, problem chips, Canvas 8-sector slope aspect compass rose,
 * tendency indicator, and expandable official HZS summary.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HzsAvalancheBulletinCard(
    bulletin: HzsAvalancheCardUi,
    is24Hour: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var expanded by rememberSaveable(bulletin.regionCode) { mutableStateOf(false) }
    val dangerColor = SlovakiaLiveUiMappers.eawsDangerColor(bulletin.maxDangerLevel)

    BentoCard(
        modifier = modifier,
        borderColor = dangerColor.copy(alpha = 0.6f)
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
                    // Official EAWS numeric danger shield
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = dangerColor.copy(alpha = 0.20f),
                        border = BorderStroke(1.5.dp, dangerColor)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (bulletin.maxDangerLevel in 1..5) {
                                    bulletin.maxDangerLevel.toString()
                                } else {
                                    "–"
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = dangerColor,
                                maxLines = 1
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = bulletin.sectionTitle.asString(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${bulletin.regionLabel.asString()} • ${bulletin.dangerLabel.asString()}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = dangerColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (bulletin.isStale) {
                    CompactBadgePill(
                        text = stringResource(R.string.shmu_stale_badge),
                        accent = SignalAmber
                    )
                }
            }

            // Elevation band danger ratings + Compass Aspect Rose side by side
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bulletin.ratings.forEach { rating ->
                        val levelColor = SlovakiaLiveUiMappers.eawsDangerColor(rating.dangerLevel)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = levelColor.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, levelColor),
                                modifier = Modifier.size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = rating.dangerLevel.toString(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = levelColor,
                                        maxLines = 1
                                    )
                                }
                            }
                            Text(
                                text = rating.bandLabel.asString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Trend indicator
                    bulletin.tendencyLabel?.let { trendUi ->
                        val trendIcon = when (bulletin.tendency) {
                            AvalancheTendency.INCREASING -> Icons.AutoMirrored.Outlined.TrendingUp
                            AvalancheTendency.DECREASING -> Icons.AutoMirrored.Outlined.TrendingDown
                            else -> Icons.AutoMirrored.Outlined.TrendingFlat
                        }
                        val trendColor = when (bulletin.tendency) {
                            AvalancheTendency.INCREASING -> RescueRed
                            AvalancheTendency.DECREASING -> AlpineGreen
                            else -> GlacierCyan
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = trendIcon,
                                contentDescription = null,
                                tint = trendColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${stringResource(R.string.hzs_tendency_label)}: ${trendUi.asString()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = trendColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (bulletin.dangerousAspects.isNotEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AvalancheAspectRose(
                            dangerousAspects = bulletin.dangerousAspects,
                            accentColor = dangerColor,
                            modifier = Modifier.size(72.dp)
                        )
                        Text(
                            text = stringResource(R.string.hzs_aspects_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Avalanche problem chips
            if (bulletin.problemLabels.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bulletin.problemLabels.forEach { problemUi ->
                        CompactBadgePill(
                            text = problemUi.asString(),
                            accent = dangerColor
                        )
                    }
                }
            }

            // Official HZS headline highlights
            if (!bulletin.highlights.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(
                        text = bulletin.highlights,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Expandable full official HZS narrative + snowpack comment
            val hasExpandableDetails = !bulletin.activityComment.isNullOrBlank() ||
                !bulletin.snowpackComment.isNullOrBlank() ||
                !bulletin.tendencyComment.isNullOrBlank()
            if (expanded && hasExpandableDetails) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!bulletin.activityComment.isNullOrBlank()) {
                        Text(
                            text = bulletin.activityComment,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    if (!bulletin.snowpackComment.isNullOrBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.hzs_snowpack_label),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = GlacierCyan
                            )
                            Text(
                                text = bulletin.snowpackComment,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                    if (!bulletin.tendencyComment.isNullOrBlank()) {
                        Text(
                            text = "${stringResource(R.string.hzs_tendency_label)}: ${bulletin.tendencyComment}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
            }

            // Footer row: expand toggle + valid-until + laviny.sk link
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasExpandableDetails) {
                    TextButton(
                        onClick = { expanded = !expanded },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (expanded) {
                                stringResource(R.string.hzs_collapse_details)
                            } else {
                                bulletin.expandDetailsLabel.asString()
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    Text(
                        text = bulletin.sourceAttribution.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                TextButton(
                    onClick = { openExternalWebPage(context, bulletin.portalUrl) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = bulletin.openPortalLabel.asString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            val validUntilText = bulletin.validUntilEpochMs?.let { epoch ->
                val datePart = UnitFormatter.formatDate(epoch)
                val timePart = UnitFormatter.formatTime(epoch, is24Hour = is24Hour)
                "$datePart $timePart"
            }
            if (validUntilText != null) {
                Text(
                    text = "${stringResource(R.string.hzs_valid_until_format, validUntilText)} • ${bulletin.sourceAttribution.asString()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Custom Canvas 8-sector compass rose highlighting dangerous avalanche slope aspects
 * (`N, NE, E, SE, S, SW, W, NW`).
 */
@Composable
fun AvalancheAspectRose(
    dangerousAspects: Set<CompassAspect>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val ringColor = BorderSubtle
    val inactiveFill = SurfaceElevated
    val hubColor = SurfaceCard
    val nLabel = stringResource(R.string.group_compass_n)
    val eLabel = stringResource(R.string.group_compass_e)
    val sLabel = stringResource(R.string.group_compass_s)
    val wLabel = stringResource(R.string.group_compass_w)

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val diameter = size.minDimension
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)

            // Draw 8 equal 45-degree wedges centered on each cardinal/intercardinal azimuth
            CompassAspect.entries.forEach { aspect ->
                val isDangerous = aspect in dangerousAspects
                // Canvas 0° is East (3 o'clock); North is -90°
                val startAngle = aspect.azimuthDeg.toFloat() - 90f - 22.5f
                drawArc(
                    color = if (isDangerous) accentColor.copy(alpha = 0.85f) else inactiveFill,
                    startAngle = startAngle,
                    sweepAngle = 45f,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize
                )
                drawArc(
                    color = ringColor,
                    startAngle = startAngle,
                    sweepAngle = 45f,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 1.2f)
                )
            }
            // Inner hub cutout
            drawCircle(
                color = hubColor,
                radius = diameter * 0.22f,
                center = Offset(size.width / 2f, size.height / 2f)
            )
        }

        // Cardinal labels positioned cleanly at compass poles
        Text(
            text = nLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (CompassAspect.N in dangerousAspects) accentColor else TextSecondary,
            modifier = Modifier.align(Alignment.TopCenter)
        )
        Text(
            text = sLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (CompassAspect.S in dangerousAspects) accentColor else TextSecondary,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
        Text(
            text = wLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (CompassAspect.W in dangerousAspects) accentColor else TextSecondary,
            modifier = Modifier.align(Alignment.CenterStart)
        )
        Text(
            text = eLabel,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (CompassAspect.E in dangerousAspects) accentColor else TextSecondary,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

/**
 * Horizontal live webcam strip for Jasná (Chopok, Priehyba, Biela Púť, Kosodrevina, Luková) and
 * Vysoké Tatry (Lomnické sedlo, Skalnaté pleso, Lomnický štít, Štrbské Pleso / Solisko, Hrebienok).
 */
@Composable
fun ResortWebcamsCard(
    webcams: List<WebcamItemUi>,
    modifier: Modifier = Modifier,
    onRefreshWebcams: (() -> Unit)? = null,
    attributionText: UiText? = null
) {
    if (webcams.isEmpty()) return
    val context = LocalContext.current

    BentoCard(modifier = modifier) {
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
                        imageVector = Icons.Outlined.Videocam,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.webcams_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onRefreshWebcams != null) {
                    IconButton(
                        onClick = onRefreshWebcams,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.webcams_refresh_desc),
                            tint = GlacierCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(
                    items = webcams,
                    key = { it.webcam.id }
                ) { item ->
                    WebcamPreviewTile(
                        item = item,
                        onClick = { openExternalWebPage(context, item.webcam.webPageUrl) }
                    )
                }
            }

            if (attributionText != null) {
                Text(
                    text = attributionText.asString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WebcamPreviewTile(
    item: WebcamItemUi,
    onClick: () -> Unit
) {
    val imageBitmap = remember(item.previewBitmap) {
        item.previewBitmap?.asImageBitmap()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier
            .width(196.dp)
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp)
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(OledBlack),
                contentAlignment = Alignment.Center
            ) {
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = stringResource(R.string.webcams_open_live_desc, item.webcam.name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Subtle bottom scrim for legibility
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, OledBlack.copy(alpha = 0.72f))
                                )
                            )
                    )
                } else if (item.isLoadingPreview) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = GlacierCyan
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Videocam,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = stringResource(R.string.webcams_unavailable_preview),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1
                        )
                    }
                }

                // Elevation chip top-end
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = OledBlack.copy(alpha = 0.76f),
                    border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = item.elevation.toUiText().asString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.webcam.name,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.webcams_tap_for_live_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val telemetryType = LocalTelemetryTypography.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = telemetryType.bentoKpiValue,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StationMiniChip(
    label: String,
    value: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
fun CompactBadgePill(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
