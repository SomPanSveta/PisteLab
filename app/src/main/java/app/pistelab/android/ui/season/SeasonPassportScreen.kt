package app.pistelab.android.ui.season

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.data.export.SeasonCardBar
import app.pistelab.android.data.export.SeasonCardRenderSpec
import app.pistelab.android.data.export.SkiCardGenerator
import app.pistelab.android.data.export.SkiCardMetricSlot
import app.pistelab.android.domain.season.SeasonCardSupport
import app.pistelab.android.ui.components.PisteDistributionBentoCard
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeasonPassportScreen(
    onNavigateBack: () -> Unit,
    onOpenSessionDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenResortExplorer: (resortName: String, latitude: Double?, longitude: Double?) -> Unit = { _, _, _ -> },
    onOpenForecast: (resortName: String, latitude: Double?, longitude: Double?) -> Unit = { _, _, _ -> },
    viewModel: SeasonPassportViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var focusedResortCoord by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var focusResortTrigger by remember { mutableIntStateOf(0) }
    var fitAllResortsTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is SeasonPassportEvent.LaunchCsvShareChooser -> {
                    val intent = event.chooserIntent.apply {
                        if (context !is Activity) {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    runCatching { context.startActivity(intent) }
                }

                is SeasonPassportEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message.asString(context))
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = OledBlack,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.season_passport_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.detail_back_desc)
                        )
                    }
                },
                actions = {
                    if (state.canExportCsv) {
                        IconButton(
                            onClick = viewModel::onExportCsvClick,
                            enabled = !state.isExportingCsv
                        ) {
                            if (state.isExportingCsv) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = GlacierCyan
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.FileDownload,
                                    contentDescription = stringResource(R.string.season_export_csv_action),
                                    tint = GlacierCyan
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = OledBlack,
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary
                )
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = SurfaceElevated,
                    contentColor = TextPrimary,
                    actionColor = GlacierCyan
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = PisteLabDimens.ScreenHorizontalPadding,
                end = PisteLabDimens.ScreenHorizontalPadding,
                top = 8.dp,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
        ) {
            if (state.seasonOptions.isNotEmpty()) {
                item(key = "season_selector") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            items = state.seasonOptions,
                            key = { it.season?.startYear?.toString() ?: "all_seasons" }
                        ) { option ->
                            FilterChip(
                                selected = option.isSelected,
                                onClick = {
                                    viewModel.onSelectSeason(option.season)
                                    focusedResortCoord = null
                                    fitAllResortsTrigger += 1
                                },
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

            item(key = "season_summary_and_comparison") {
                SeasonSummaryAndComparisonCard(state = state)
            }

            val seasonDistribution = state.pisteDistribution
            if (seasonDistribution != null && !seasonDistribution.isEmpty) {
                item(key = "season_piste_distribution") {
                    PisteDistributionBentoCard(
                        distribution = seasonDistribution,
                        title = stringResource(R.string.detail_difficulty_card_title)
                    )
                }
            }

            item(key = "monthly_clean_distance_chart") {
                MonthlySeasonBarChartCard(
                    bars = state.monthlyBars,
                    unitLabel = stringResource(state.chartUnitResId)
                )
            }

            item(key = "resort_passport_section") {
                ResortPassportMapAndListCard(
                    resorts = state.resortPassports,
                    mapPins = state.resortMapPins,
                    focusedCoordinate = focusedResortCoord,
                    focusTrigger = focusResortTrigger,
                    fitAllTrigger = fitAllResortsTrigger,
                    onFitAllClick = {
                        focusedResortCoord = null
                        fitAllResortsTrigger += 1
                    },
                    onFocusResort = { lat, lon ->
                        focusedResortCoord = lat to lon
                        focusResortTrigger += 1
                    },
                    onOpenSessionDetail = onOpenSessionDetail,
                    onOpenResortExplorer = onOpenResortExplorer,
                    onOpenForecast = onOpenForecast
                )
            }

            if (state.calendarMonths.isNotEmpty()) {
                item(key = "winter_ski_calendar") {
                    WinterSkiCalendarCard(
                        months = state.calendarMonths,
                        selectedIndex = state.selectedCalendarMonthIndex,
                        onSelectMonth = viewModel::onSelectCalendarMonth,
                        onOpenSessionDetail = onOpenSessionDetail
                    )
                }
            }

            item(key = "share_season_card_cta") {
                val badgeText = stringResource(R.string.history_season_passport_action)
                val seasonTitleText = state.selectedSeasonTitle.asString()
                val daysLabel = stringResource(R.string.history_season_metric_days)
                val distanceLabel = stringResource(R.string.history_season_metric_distance)
                val distanceUnit = stringResource(state.totalCleanDistance.unitResId)
                val descentLabel = stringResource(R.string.history_season_metric_descent)
                val descentUnit = stringResource(state.totalVerticalDrop.unitResId)
                val runsLabel = stringResource(R.string.history_season_metric_runs)
                val topSpeedLabel = stringResource(R.string.history_season_record_max_speed)
                val topSpeedUnit = stringResource(state.maxSpeed.unitResId)
                val activeTimeLabel = stringResource(R.string.season_passport_active_time)
                val activeTimeValue = state.activeSkiDurationText.asString()
                val chartUnitLabel = stringResource(state.chartUnitResId)
                val chartTitleText = stringResource(
                    R.string.season_passport_monthly_chart_title,
                    chartUnitLabel
                )
                Button(
                    onClick = {
                        viewModel.onShareSeasonCardClick(
                            SeasonCardRenderSpec(
                                badgeText = badgeText,
                                seasonTitle = seasonTitleText,
                                resortsLine = SeasonCardSupport.formatResortsLine(
                                    state.resortPassports.map { it.resortName }
                                ),
                                metrics = listOf(
                                    SkiCardMetricSlot(
                                        label = daysLabel,
                                        valueText = state.totalSkiDays.toString(),
                                        unitText = "",
                                        accentColorArgb = SkiCardGenerator.COLOR_GREEN
                                    ),
                                    SkiCardMetricSlot(
                                        label = distanceLabel,
                                        valueText = state.totalCleanDistance.numericText,
                                        unitText = distanceUnit,
                                        accentColorArgb = SkiCardGenerator.COLOR_CYAN
                                    ),
                                    SkiCardMetricSlot(
                                        label = descentLabel,
                                        valueText = state.totalVerticalDrop.numericText,
                                        unitText = descentUnit,
                                        accentColorArgb = SkiCardGenerator.COLOR_AMBER
                                    ),
                                    SkiCardMetricSlot(
                                        label = runsLabel,
                                        valueText = state.totalRuns.toString(),
                                        unitText = "",
                                        accentColorArgb = SkiCardGenerator.COLOR_CYAN
                                    ),
                                    SkiCardMetricSlot(
                                        label = topSpeedLabel,
                                        valueText = state.maxSpeed.numericText,
                                        unitText = topSpeedUnit,
                                        accentColorArgb = SkiCardGenerator.COLOR_RED
                                    ),
                                    SkiCardMetricSlot(
                                        label = activeTimeLabel,
                                        valueText = activeTimeValue,
                                        unitText = "",
                                        accentColorArgb = SkiCardGenerator.COLOR_GREEN
                                    )
                                ),
                                chartTitle = chartTitleText,
                                bars = state.monthlyBars.map { bar ->
                                    SeasonCardBar(
                                        label = bar.monthLabel,
                                        value = bar.distanceDisplayValue
                                    )
                                },
                                fileSlug = seasonTitleText
                            )
                        )
                    },
                    enabled = state.hasSessions && !state.isSharingSeasonCard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlpineGreen,
                        contentColor = OnGlacierCyan
                    )
                ) {
                    if (state.isSharingSeasonCard) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = OnGlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.season_card_share_action),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            item(key = "export_csv_cta") {
                Button(
                    onClick = viewModel::onExportCsvClick,
                    enabled = state.canExportCsv && !state.isExportingCsv,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlacierCyan,
                        contentColor = OnGlacierCyan
                    )
                ) {
                    if (state.isExportingCsv) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = OnGlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.FileDownload,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.season_export_csv_action),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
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
internal fun SeasonSummaryAndComparisonCard(state: SeasonPassportUiState) {
    val telemetryType = LocalTelemetryTypography.current

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = state.selectedSeasonTitle.asString(),
                style = MaterialTheme.typography.titleSmall,
                color = GlacierCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            BentoKpiMetric(
                label = stringResource(R.string.history_season_metric_distance),
                valueText = state.totalCleanDistance.numericText,
                unitText = stringResource(state.totalCleanDistance.unitResId),
                accentColor = GlacierCyan,
                valueColor = GlacierCyan,
                valueStyle = telemetryType.heroKpiValue,
                modifier = Modifier.fillMaxWidth()
            )

            BentoHairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PassportMiniStat(
                    icon = Icons.Outlined.CalendarMonth,
                    accent = GlacierCyan,
                    label = stringResource(R.string.history_season_metric_days),
                    value = state.totalSkiDaysText.asString(),
                    modifier = Modifier.weight(1f)
                )
                PassportMiniStat(
                    icon = Icons.Outlined.DownhillSkiing,
                    accent = SignalAmber,
                    label = stringResource(R.string.history_season_metric_runs),
                    value = state.totalRunsText.asString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PassportMiniStat(
                    icon = Icons.Outlined.Speed,
                    accent = GlacierCyan,
                    label = stringResource(R.string.history_season_record_max_speed),
                    value = state.maxSpeed.toUiText().asString(),
                    modifier = Modifier.weight(1f)
                )
                PassportMiniStat(
                    icon = Icons.Outlined.Schedule,
                    accent = AlpineGreen,
                    label = stringResource(R.string.season_passport_active_time),
                    value = state.activeSkiDurationText.asString(),
                    modifier = Modifier.weight(1f)
                )
            }

            val comp = state.comparison
            if (comp != null) {
                BentoHairlineDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.CompareArrows,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(
                            R.string.season_passport_vs_previous_title,
                            comp.previousSeasonLabel
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!comp.hasPreviousSeasonData) {
                    Text(
                        text = stringResource(R.string.season_passport_no_previous_season),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        comp.deltas.forEach { delta ->
                            val deltaColor = when {
                                delta.isNeutral -> TextSecondary
                                delta.isPositive -> AlpineGreen
                                else -> RescueRed
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = delta.label.asString(),
                                        style = telemetryType.kpiLabel,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = delta.deltaText.asString(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = deltaColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PassportMiniStat(
    icon: ImageVector,
    accent: Color,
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
            tint = accent,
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
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun MonthlySeasonBarChartCard(
    bars: List<MonthlyBarItemUi>,
    unitLabel: String
) {
    val barColor = GlacierCyan
    val gridColor = BorderSubtle

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        imageVector = Icons.Outlined.BarChart,
                        contentDescription = null,
                        tint = barColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.season_passport_monthly_chart_title, unitLabel),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val values = remember(bars) { bars.map { it.distanceDisplayValue } }
            val maxValue = remember(values) { values.maxOrNull()?.coerceAtLeast(1f) ?: 1f }

            if (bars.isEmpty() || values.all { it <= 0f }) {
                Text(
                    text = stringResource(R.string.season_passport_chart_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            } else {
                // Value labels above bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bars.forEach { bar ->
                        val topText = if (bar.distanceDisplayValue > 0f) {
                            bar.distanceCompactText
                        } else {
                            ""
                        }
                        Text(
                            text = topText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                ) {
                    val width = size.width
                    val height = size.height
                    // 3 subtle horizontal reference lines
                    for (step in 0..2) {
                        val y = height * (step / 2f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val count = bars.size.coerceAtLeast(1)
                    val slotWidth = width / count
                    val barWidth = (slotWidth * 0.56f).coerceIn(8.dp.toPx(), 34.dp.toPx())
                    val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())

                    values.forEachIndexed { idx, value ->
                        val fraction = (value / maxValue).coerceIn(0f, 1f)
                        val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                        if (fraction > 0f) {
                            val barHeight = (height * fraction).coerceAtLeast(6.dp.toPx())
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(left, height - barHeight),
                                size = Size(barWidth, barHeight),
                                cornerRadius = corner
                            )
                        } else {
                            val stubHeight = 2.dp.toPx()
                            drawRoundRect(
                                color = gridColor,
                                topLeft = Offset(left, height - stubHeight),
                                size = Size(barWidth, stubHeight),
                                cornerRadius = corner
                            )
                        }
                    }
                }

                // Month abbreviations below bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    bars.forEach { bar ->
                        Text(
                            text = bar.monthLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (bar.skiDays > 0) TextPrimary else TextMuted,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResortPassportMapAndListCard(
    resorts: List<ResortPassportItemUi>,
    mapPins: List<app.pistelab.android.ui.map.MapAnnotationPin>,
    focusedCoordinate: Pair<Double, Double>?,
    focusTrigger: Int,
    fitAllTrigger: Int,
    onFitAllClick: () -> Unit,
    onFocusResort: (Double, Double) -> Unit,
    onOpenSessionDetail: (String) -> Unit,
    onOpenResortExplorer: (String, Double?, Double?) -> Unit,
    onOpenForecast: (String, Double?, Double?) -> Unit
) {
    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        imageVector = Icons.Outlined.Public,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.season_passport_resorts_title, resorts.size),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (mapPins.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                ) {
                    SkiMapView(
                        allPoints = emptyList(),
                        segments = emptyList(),
                        referenceMaxSpeedMps = 12f,
                        hideLifts = false,
                        recenterTrigger = fitAllTrigger,
                        annotationPins = mapPins,
                        focusCoordinate = focusedCoordinate,
                        focusTrigger = focusTrigger,
                        includeFinishMarker = false,
                        followUserLocation = false,
                        modifier = Modifier.fillMaxSize()
                    )

                    MapAttributionButton(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FloatingMapCircleButton(
                            icon = Icons.Outlined.CenterFocusStrong,
                            contentDescription = stringResource(R.string.map_action_center_route),
                            onClick = onFitAllClick
                        )
                        MapBasemapPickerButton()
                    }
                }
            }

            if (resorts.isEmpty()) {
                Text(
                    text = stringResource(R.string.season_passport_resorts_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    resorts.forEach { resort ->
                        Surface(
                            onClick = {
                                val c = resort.centroid
                                if (c != null) {
                                    onFocusResort(c.latitude, c.longitude)
                                }
                                onOpenResortExplorer(
                                    resort.resortName,
                                    c?.latitude,
                                    c?.longitude
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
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
                                            imageVector = Icons.Outlined.Place,
                                            contentDescription = null,
                                            tint = GlacierCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = resort.resortName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        resort.quickCompletionBadge?.let { badge ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = AlpineGreen.copy(alpha = 0.16f),
                                                border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.55f))
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        R.string.resort_explorer_badge_compact_format,
                                                        badge.completedPistesCount,
                                                        badge.totalPistesCount,
                                                        badge.pisteCompletionPct
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AlpineGreen,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = GlacierCyan.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = resort.visitsText.asString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = GlacierCyan,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onOpenSessionDetail(resort.latestSessionId) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                                contentDescription = stringResource(R.string.season_passport_open_latest_session),
                                                tint = TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = resort.cleanDistance.toUiText().asString(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${resort.maxSpeed.toUiText().asString()} • ${resort.lastVisitedText}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Surface(
                                        onClick = {
                                            onOpenForecast(
                                                resort.resortName,
                                                resort.centroid?.latitude,
                                                resort.centroid?.longitude
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = SurfaceCard,
                                        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.55f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.AcUnit,
                                                contentDescription = null,
                                                tint = GlacierCyan,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.resort_explorer_open_forecast),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = GlacierCyan,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WinterSkiCalendarCard(
    months: List<SkiCalendarMonthUi>,
    selectedIndex: Int,
    onSelectMonth: (YearMonth) -> Unit,
    onOpenSessionDetail: (String) -> Unit
) {
    val safeIndex = selectedIndex.coerceIn(0, (months.size - 1).coerceAtLeast(0))
    val activeMonth = months.getOrNull(safeIndex) ?: return
    val locale = Locale.getDefault()
    val weekdayHeaders = remember(locale) {
        DayOfWeek.entries.map { it.getDisplayName(TextStyle.NARROW, locale) }
    }

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.season_passport_calendar_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (safeIndex > 0) onSelectMonth(months[safeIndex - 1].yearMonth)
                        },
                        enabled = safeIndex > 0,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.season_passport_prev_month_desc),
                            tint = if (safeIndex > 0) TextPrimary else TextMuted
                        )
                    }
                    Text(
                        text = activeMonth.monthTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    IconButton(
                        onClick = {
                            if (safeIndex < months.lastIndex) onSelectMonth(months[safeIndex + 1].yearMonth)
                        },
                        enabled = safeIndex < months.lastIndex,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.season_passport_next_month_desc),
                            tint = if (safeIndex < months.lastIndex) TextPrimary else TextMuted
                        )
                    }
                }
            }

            // Mon..Sun header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                weekdayHeaders.forEach { dayLabel ->
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val totalCells = activeMonth.leadingEmptyCells + activeMonth.daysInMonth
            val rows = (totalCells + 6) / 7

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (row in 0 until rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (col in 0 until 7) {
                            val cellIndex = row * 7 + col
                            val dayOfMonth = cellIndex - activeMonth.leadingEmptyCells + 1
                            if (dayOfMonth !in 1..activeMonth.daysInMonth) {
                                Spacer(modifier = Modifier.weight(1f))
                            } else {
                                val skiDay = activeMonth.skiDaysByDay[dayOfMonth]
                                val cellShape = RoundedCornerShape(8.dp)
                                val bgColor = if (skiDay != null) {
                                    GlacierCyan.copy(alpha = (0.22f + 0.72f * skiDay.intensity).coerceIn(0.22f, 0.94f))
                                } else {
                                    SurfaceElevated.copy(alpha = 0.55f)
                                }
                                val textColor = if (skiDay != null && skiDay.intensity >= 0.55f) {
                                    OnGlacierCyan
                                } else if (skiDay != null) {
                                    TextPrimary
                                } else {
                                    TextMuted
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(cellShape)
                                        .background(bgColor)
                                        .then(
                                            if (skiDay != null) {
                                                Modifier
                                                    .border(
                                                        width = 1.dp,
                                                        color = if (skiDay.intensity >= 0.85f) AlpineGreen else GlacierCyan,
                                                        shape = cellShape
                                                    )
                                                    .clickable { onOpenSessionDetail(skiDay.primarySessionId) }
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = dayOfMonth.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (skiDay != null) FontWeight.Bold else FontWeight.Normal,
                                            color = textColor,
                                            maxLines = 1
                                        )
                                        if (skiDay != null && skiDay.sessionCount > 1) {
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(AlpineGreen)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.season_passport_calendar_tap_hint),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}
