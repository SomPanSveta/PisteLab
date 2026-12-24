package app.pistelab.android.ui.resort

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.resort.ResortCompletionFilter
import app.pistelab.android.domain.resort.ResortExplorerTab
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.i18n.adaptPisteColorForSurface
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.MapPitchToggleButton
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.slovakia.HzsAvalancheBulletinCard
import app.pistelab.android.ui.slovakia.RegionalCountryFilterRow
import app.pistelab.android.ui.slovakia.ResortWebcamsCard
import app.pistelab.android.ui.slovakia.ShmuLiveStationsCard
import app.pistelab.android.ui.slovakia.SlovakLiveStatusSummaryCard
import app.pistelab.android.ui.status.ResortLiveStatusSheet
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResortExplorerScreen(
    resortName: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    latitude: Double? = null,
    longitude: Double? = null,
    onOpenForecast: ((resortName: String, latitude: Double, longitude: Double) -> Unit)? = null,
    viewModel: ResortExplorerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var showLiveStatusSheet by rememberSaveable { mutableStateOf(false) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var focusCoordinate by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var focusTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(resortName, latitude, longitude) {
        viewModel.initialize(
            resortName = resortName,
            latitude = latitude,
            longitude = longitude
        )
    }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is ResortExplorerEvent.ShowSnackbar -> {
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
                        text = state.resortName.ifBlank { stringResource(R.string.resort_explorer_title) },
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
                    IconButton(onClick = { showLiveStatusSheet = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Sensors,
                            contentDescription = stringResource(R.string.resort_explorer_open_live_status),
                            tint = AlpineGreen
                        )
                    }
                    IconButton(
                        onClick = viewModel::onRefreshOsmClick,
                        enabled = !state.isRefreshingOsm
                    ) {
                        if (state.isRefreshingOsm) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.resort_explorer_refresh_osm),
                                tint = GlacierCyan
                            )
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
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = GlacierCyan)
            }
        } else {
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
                // Regional SK / CZ country filter + 1-Tap Ski Resorts preset switcher
                item(key = "regional_country_filter") {
                    RegionalCountryFilterRow(
                        selected = state.selectedCountryFilter,
                        onSelect = viewModel::onSelectCountryFilter
                    )
                }

                if (state.regionalPresets.isNotEmpty()) {
                    item(key = "regional_resort_presets") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                items = state.regionalPresets,
                                key = { it.id }
                            ) { preset ->
                                val selected = state.activePresetId == preset.id
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.onSelectRegionalPreset(preset) },
                                    label = {
                                        Text(
                                            text = preset.shortName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = SurfaceElevated,
                                        labelColor = TextSecondary,
                                        selectedContainerColor = AlpineGreen,
                                        selectedLabelColor = Color.Black
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = BorderSubtle,
                                        selectedBorderColor = AlpineGreen
                                    )
                                )
                            }
                        }
                    }
                }

                // Scope chips (All-Time + available winter seasons)
                if (state.scopeOptions.isNotEmpty()) {
                    item(key = "scope_chips") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                items = state.scopeOptions,
                                key = { it.season?.startYear?.toString() ?: "all_time" }
                            ) { option ->
                                FilterChip(
                                    selected = option.isSelected,
                                    onClick = { viewModel.onSelectScope(option.season) },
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

                if (!state.hasOsmData) {
                    item(key = "empty_osm_card") {
                        EmptyOsmTrailMapCard(
                            isRefreshing = state.isRefreshingOsm,
                            onDownloadClick = viewModel::onRefreshOsmClick,
                            onOpenLiveStatusClick = { showLiveStatusSheet = true },
                            onOpenForecastClick = state.resolvedCentroid?.let { c ->
                                onOpenForecast?.let { cb ->
                                    { cb(state.resortName, c.latitude, c.longitude) }
                                }
                            }
                        )
                    }
                    state.slovakLiveStatus?.let { liveStatusUi ->
                        item(key = "explorer_sk_live_status_no_osm") {
                            SlovakLiveStatusSummaryCard(
                                status = liveStatusUi,
                                is24Hour = is24Hour,
                                onOpenAllStatusClick = { showLiveStatusSheet = true }
                            )
                        }
                    }
                    state.shmuStations?.let { shmuUi ->
                        item(key = "explorer_shmu_no_osm") {
                            ShmuLiveStationsCard(shmu = shmuUi, is24Hour = is24Hour)
                        }
                    }
                    state.hzsAvalanche?.let { hzsUi ->
                        item(key = "explorer_hzs_no_osm") {
                            HzsAvalancheBulletinCard(bulletin = hzsUi, is24Hour = is24Hour)
                        }
                    }
                    if (state.webcams.isNotEmpty()) {
                        item(key = "explorer_webcams_no_osm") {
                            ResortWebcamsCard(
                                webcams = state.webcams,
                                onRefreshWebcams = viewModel::onRefreshWebcams,
                                attributionText = state.webcamAttribution
                            )
                        }
                    }
                } else {
                    // 1. Hero Completion BentoCard
                    item(key = "hero_completion") {
                        HeroCompletionCard(
                            state = state,
                            onOpenLiveStatus = { showLiveStatusSheet = true },
                            onOpenForecast = state.resolvedCentroid?.let { c ->
                                onOpenForecast?.let { cb ->
                                    { cb(state.resortName, c.latitude, c.longitude) }
                                }
                            }
                        )
                    }

                    state.slovakLiveStatus?.let { liveStatusUi ->
                        item(key = "explorer_sk_live_status") {
                            SlovakLiveStatusSummaryCard(
                                status = liveStatusUi,
                                is24Hour = is24Hour,
                                onOpenAllStatusClick = { showLiveStatusSheet = true }
                            )
                        }
                    }

                    state.shmuStations?.let { shmuUi ->
                        item(key = "explorer_shmu") {
                            ShmuLiveStationsCard(shmu = shmuUi, is24Hour = is24Hour)
                        }
                    }

                    state.hzsAvalanche?.let { hzsUi ->
                        item(key = "explorer_hzs") {
                            HzsAvalancheBulletinCard(bulletin = hzsUi, is24Hour = is24Hour)
                        }
                    }

                    if (state.webcams.isNotEmpty()) {
                        item(key = "explorer_webcams") {
                            ResortWebcamsCard(
                                webcams = state.webcams,
                                onRefreshWebcams = viewModel::onRefreshWebcams,
                                attributionText = state.webcamAttribution
                            )
                        }
                    }

                    // 2. Interactive Completion Map Preview
                    item(key = "completion_map") {
                        CompletionMapPreviewCard(
                            state = state,
                            recenterTrigger = recenterTrigger,
                            focusCoordinate = focusCoordinate,
                            focusTrigger = focusTrigger,
                            onRecenter = {
                                focusCoordinate = null
                                recenterTrigger += 1
                            }
                        )
                    }

                    // 3. Tabs (Pistes / Lifts) + Filter Chips (All / Unskied / Completed)
                    item(key = "tabs_and_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = state.selectedTab == ResortExplorerTab.PISTES,
                                    onClick = { viewModel.onSelectTab(ResortExplorerTab.PISTES) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = GlacierCyan,
                                        activeContentColor = OnGlacierCyan,
                                        inactiveContainerColor = SurfaceCard,
                                        inactiveContentColor = TextSecondary,
                                        activeBorderColor = GlacierCyan,
                                        inactiveBorderColor = BorderSubtle
                                    )
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.resort_explorer_tab_pistes,
                                            state.totalPistesCount
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                SegmentedButton(
                                    selected = state.selectedTab == ResortExplorerTab.LIFTS,
                                    onClick = { viewModel.onSelectTab(ResortExplorerTab.LIFTS) },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    colors = SegmentedButtonDefaults.colors(
                                        activeContainerColor = GlacierCyan,
                                        activeContentColor = OnGlacierCyan,
                                        inactiveContainerColor = SurfaceCard,
                                        inactiveContentColor = TextSecondary,
                                        activeBorderColor = GlacierCyan,
                                        inactiveBorderColor = BorderSubtle
                                    )
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.resort_explorer_tab_lifts,
                                            state.totalLiftsCount
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val filters = listOf(
                                    ResortCompletionFilter.ALL to R.string.resort_explorer_filter_all,
                                    ResortCompletionFilter.UNSKIED to R.string.resort_explorer_filter_unskied,
                                    ResortCompletionFilter.COMPLETED to R.string.resort_explorer_filter_completed
                                )
                                filters.forEach { (filter, labelRes) ->
                                    val selected = state.selectedFilter == filter
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.onSelectFilter(filter) },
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
                                            selectedContainerColor = GlacierCyan.copy(alpha = 0.22f),
                                            selectedLabelColor = GlacierCyan
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = BorderSubtle,
                                            selectedBorderColor = GlacierCyan
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // 4. Piste or Lift Items
                    when (state.selectedTab) {
                        ResortExplorerTab.PISTES -> {
                            val pistes = state.visiblePistes
                            if (pistes.isEmpty()) {
                                item(key = "empty_piste_filter") {
                                    EmptyFilterBanner(
                                        message = stringResource(R.string.resort_explorer_empty_filter_pistes)
                                    )
                                }
                            } else {
                                items(
                                    items = pistes,
                                    key = { it.key },
                                    contentType = { "piste_row" }
                                ) { piste ->
                                    PisteCompletionRowCard(
                                        item = piste,
                                        onClick = {
                                            piste.focusCoordinate?.let { coord ->
                                                focusCoordinate = coord
                                                focusTrigger += 1
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        ResortExplorerTab.LIFTS -> {
                            val lifts = state.visibleLifts
                            if (lifts.isEmpty()) {
                                item(key = "empty_lift_filter") {
                                    EmptyFilterBanner(
                                        message = stringResource(R.string.resort_explorer_empty_filter_lifts)
                                    )
                                }
                            } else {
                                items(
                                    items = lifts,
                                    key = { it.key },
                                    contentType = { "lift_row" }
                                ) { lift ->
                                    LiftCompletionRowCard(
                                        item = lift,
                                        onClick = {
                                            lift.focusCoordinate?.let { coord ->
                                                focusCoordinate = coord
                                                focusTrigger += 1
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLiveStatusSheet) {
        ResortLiveStatusSheet(
            resortName = state.resortName.ifBlank { resortName },
            latitude = state.resolvedCentroid?.latitude ?: latitude,
            longitude = state.resolvedCentroid?.longitude ?: longitude,
            onDismiss = { showLiveStatusSheet = false }
        )
    }
}

@Composable
private fun HeroCompletionCard(
    state: ResortExplorerUiState,
    onOpenLiveStatus: () -> Unit,
    onOpenForecast: (() -> Unit)?
) {
    val telemetryType = LocalTelemetryTypography.current
    val isDark = LocalPisteLabPalette.current.isDark

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CompletionProgressRing(
                    progress = state.pisteCompletionFraction,
                    pct = state.pisteCompletionPct,
                    modifier = Modifier.size(84.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = state.heroSummaryText?.asString() ?: state.resortName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    LinearProgressIndicator(
                        progress = { state.pisteCompletionFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(CircleShape),
                        color = GlacierCyan,
                        trackColor = SurfaceElevated
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${stringResource(R.string.resort_explorer_metric_lifts)}: " +
                                stringResource(
                                    R.string.resort_explorer_badge_compact_format,
                                    state.completedLiftsCount,
                                    state.totalLiftsCount,
                                    state.liftCompletionPct
                                ),
                            style = MaterialTheme.typography.labelMedium,
                            color = SignalAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            BentoHairlineDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BentoKpiMetric(
                    label = stringResource(R.string.resort_explorer_metric_pistes),
                    valueText = stringResource(
                        R.string.resort_explorer_count_ratio_format,
                        state.completedPistesCount,
                        state.totalPistesCount
                    ),
                    accentColor = GlacierCyan,
                    valueColor = GlacierCyan,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1f)
                )
                BentoKpiMetric(
                    label = stringResource(R.string.resort_explorer_metric_lifts),
                    valueText = stringResource(
                        R.string.resort_explorer_count_ratio_format,
                        state.completedLiftsCount,
                        state.totalLiftsCount
                    ),
                    accentColor = SignalAmber,
                    valueStyle = telemetryType.bentoKpiValue,
                    modifier = Modifier.weight(1f)
                )
                val doneDist = state.completedDistance
                val totalDist = state.totalDistance
                if (doneDist != null && totalDist != null) {
                    BentoKpiMetric(
                        label = stringResource(R.string.resort_explorer_metric_distance),
                        valueText = "${doneDist.numericText}/${totalDist.numericText}",
                        unitText = stringResource(totalDist.unitResId),
                        accentColor = AlpineGreen,
                        valueStyle = telemetryType.secondaryKpiValue,
                        modifier = Modifier.weight(1.25f)
                    )
                }
            }

            if (state.difficultyBars.isNotEmpty()) {
                BentoHairlineDivider()
                Text(
                    text = stringResource(R.string.resort_explorer_difficulty_section_title),
                    style = telemetryType.kpiLabel,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.difficultyBars.forEach { bar ->
                        val barColor = adaptPisteColorForSurface(
                            bar.visualSpec.chartColor,
                            isDarkTheme = isDark
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(barColor)
                                    )
                                    Text(
                                        text = bar.visualSpec.label.asString(),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.resort_explorer_count_ratio_format,
                                        bar.completedCount,
                                        bar.totalCount
                                    ),
                                    style = telemetryType.secondaryKpiValue,
                                    color = if (bar.completedCount == bar.totalCount && bar.totalCount > 0) {
                                        AlpineGreen
                                    } else {
                                        TextSecondary
                                    },
                                    maxLines = 1
                                )
                            }
                            LinearProgressIndicator(
                                progress = { bar.progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = barColor,
                                trackColor = SurfaceElevated
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenLiveStatus,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AlpineGreen)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sensors,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.resort_explorer_open_live_status),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onOpenForecast != null) {
                    OutlinedButton(
                        onClick = onOpenForecast,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = GlacierCyan)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WbSunny,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.resort_explorer_open_forecast),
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
private fun CompletionProgressRing(
    progress: Float,
    pct: Int,
    modifier: Modifier = Modifier
) {
    val telemetryType = LocalTelemetryTypography.current
    val trackColor = SurfaceElevated
    val activeColor = if (pct >= 100) AlpineGreen else GlacierCyan

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 8.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Text(
            text = stringResource(R.string.resort_explorer_pct_format, pct),
            style = telemetryType.bentoKpiValue,
            fontWeight = FontWeight.Bold,
            color = activeColor,
            maxLines = 1
        )
    }
}

@Composable
private fun CompletionMapPreviewCard(
    state: ResortExplorerUiState,
    recenterTrigger: Int,
    focusCoordinate: Pair<Double, Double>?,
    focusTrigger: Int,
    onRecenter: () -> Unit
) {
    BentoCard(contentPadding = PaddingValues(0.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(248.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = PisteLabDimens.BentoCardCornerRadius,
                            topEnd = PisteLabDimens.BentoCardCornerRadius
                        )
                    )
            ) {
                SkiMapView(
                    allPoints = emptyList(),
                    segments = emptyList(),
                    referenceMaxSpeedMps = 20f,
                    hideLifts = false,
                    recenterTrigger = recenterTrigger,
                    focusCoordinate = focusCoordinate,
                    focusTrigger = focusTrigger,
                    includeFinishMarker = false,
                    completedPisteFeatureIds = state.completedPisteFeatureIds,
                    completionPisteFeatures = state.completionPisteFeatures,
                    cameraBoundsCoordinates = state.mapBoundsCoordinates,
                    modifier = Modifier.fillMaxSize()
                )

                ForceDarkPalette {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = OledBlack.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, TextPrimary.copy(alpha = 0.14f))
                    ) {
                        Text(
                            text = stringResource(R.string.resort_explorer_map_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                MapAttributionButton(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MapPitchToggleButton()
                    MapBasemapPickerButton()
                    FloatingMapCircleButton(
                        icon = Icons.Outlined.CenterFocusStrong,
                        contentDescription = stringResource(R.string.map_action_center_route),
                        onClick = onRecenter
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF00E5FF))
                    )
                    Text(
                        text = stringResource(R.string.resort_explorer_legend_completed),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Canvas(modifier = Modifier.size(width = 22.dp, height = 4.dp)) {
                        drawLine(
                            color = Color(0xFF94A3B8),
                            start = Offset(0f, size.height / 2f),
                            end = Offset(size.width, size.height / 2f),
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                        )
                    }
                    Text(
                        text = stringResource(R.string.resort_explorer_legend_unskied),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyOsmTrailMapCard(
    isRefreshing: Boolean,
    onDownloadClick: () -> Unit,
    onOpenLiveStatusClick: () -> Unit,
    onOpenForecastClick: (() -> Unit)?
) {
    BentoCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Terrain,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = stringResource(R.string.resort_explorer_empty_osm_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = stringResource(R.string.resort_explorer_empty_osm_body),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Button(
                onClick = onDownloadClick,
                enabled = !isRefreshing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = OnGlacierCyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.resort_explorer_download_osm_cta),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenLiveStatusClick,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AlpineGreen)
                ) {
                    Text(
                        text = stringResource(R.string.resort_explorer_open_live_status),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onOpenForecastClick != null) {
                    OutlinedButton(
                        onClick = onOpenForecastClick,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = GlacierCyan)
                    ) {
                        Text(
                            text = stringResource(R.string.resort_explorer_open_forecast),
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
private fun PisteCompletionRowCard(
    item: ResortPisteRowUi,
    onClick: () -> Unit
) {
    val isDark = LocalPisteLabPalette.current.isDark
    val diffColor = adaptPisteColorForSurface(item.visualSpec.chartColor, isDarkTheme = isDark)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isCompleted) AlpineGreen.copy(alpha = 0.35f) else BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(diffColor.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center
            ) {
                if (item.refBadge != null && item.refBadge.length <= 3) {
                    Text(
                        text = item.refBadge,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = diffColor,
                        maxLines = 1
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.DownhillSkiing,
                        contentDescription = null,
                        tint = diffColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title.asString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val metaParts = buildList {
                    add(item.visualSpec.label.asString())
                    item.lengthText?.let { add(it.asString()) }
                    if (item.isCompleted) {
                        item.runCountText?.let { add(it.asString()) }
                        item.bestSpeedText?.let { add(it.asString()) }
                    }
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (item.isCompleted && item.lastSkiedText != null) {
                    Text(
                        text = item.lastSkiedText.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = if (item.isCompleted) {
                    Icons.Outlined.CheckCircle
                } else {
                    Icons.Outlined.RadioButtonUnchecked
                },
                contentDescription = stringResource(
                    if (item.isCompleted) {
                        R.string.resort_explorer_completed_badge
                    } else {
                        R.string.resort_explorer_unskied_badge
                    }
                ),
                tint = if (item.isCompleted) AlpineGreen else IdleSlate,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun LiftCompletionRowCard(
    item: ResortLiftRowUi,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isCompleted) SignalAmber.copy(alpha = 0.40f) else BorderSubtle
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(SignalAmber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.refBadge?.take(3) ?: "▲",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = SignalAmber,
                    maxLines = 1
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title.asString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val metaParts = buildList {
                    add(item.liftTypeLabel.asString())
                    item.lengthText?.let { add(it.asString()) }
                    if (item.isCompleted) {
                        item.rideCountText?.let { add(it.asString()) }
                    }
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (item.isCompleted && item.lastRiddenText != null) {
                    Text(
                        text = item.lastRiddenText.asString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = if (item.isCompleted) {
                    Icons.Outlined.CheckCircle
                } else {
                    Icons.Outlined.RadioButtonUnchecked
                },
                contentDescription = stringResource(
                    if (item.isCompleted) {
                        R.string.resort_explorer_ridden_badge
                    } else {
                        R.string.resort_explorer_unridden_badge
                    }
                ),
                tint = if (item.isCompleted) AlpineGreen else IdleSlate,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun EmptyFilterBanner(message: String) {
    BentoCard {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
