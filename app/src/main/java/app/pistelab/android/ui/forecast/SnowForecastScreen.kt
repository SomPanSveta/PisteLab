package app.pistelab.android.ui.forecast

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.RegionalResortPickerBottomSheet
import app.pistelab.android.ui.components.ResortHeaderSelectorButton
import app.pistelab.android.ui.components.ResortPickerItemUi
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.slovakia.HzsAvalancheBulletinCard
import app.pistelab.android.ui.slovakia.ResortWebcamsCard
import app.pistelab.android.ui.slovakia.ShmuLiveStationsCard
import app.pistelab.android.ui.slovakia.ShmuWeatherAlertsCard
import app.pistelab.android.ui.slovakia.SlovakLiveStatusSummaryCard
import app.pistelab.android.ui.status.ResortLiveStatusSheet
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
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

private val SNOW_FORECAST_SECTION_TABS: List<Int> = listOf(
    R.string.snow_forecast_tab_forecast,
    R.string.snow_forecast_tab_mountains,
    R.string.snow_forecast_tab_cameras_status
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnowForecastScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    initialResortName: String? = null,
    initialLatitude: Double? = null,
    initialLongitude: Double? = null,
    initialElevationMeters: Int? = null,
    onOpenResortExplorer: ((resortName: String, latitude: Double, longitude: Double) -> Unit)? = null,
    viewModel: SnowForecastViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    var showLiveStatusSheet by rememberSaveable { mutableStateOf(false) }
    var showResortPicker by rememberSaveable { mutableStateOf(false) }
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(initialResortName, initialLatitude, initialLongitude, initialElevationMeters) {
        if ((initialLatitude != null && initialLongitude != null) || !initialResortName.isNullOrBlank()) {
            viewModel.selectOrLoadInitial(
                name = initialResortName,
                lat = initialLatitude,
                lon = initialLongitude,
                elevationM = initialElevationMeters
            )
        }
    }

    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is SnowForecastEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message.asString(context))
                }
            }
        }
    }

    val headerResortTitle = state.selectedResort?.name?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.snow_forecast_title)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = OledBlack,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                title = {
                    ResortHeaderSelectorButton(
                        title = headerResortTitle,
                        onClick = { showResortPicker = true }
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.snow_forecast_back_desc)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = viewModel::onRefresh,
                        enabled = state.selectedResortId != null && !state.isRefreshing && !state.isLoadingForecast
                    ) {
                        if (state.isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.snow_forecast_refresh_desc),
                                tint = TextPrimary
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
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = PisteLabDimens.ScreenHorizontalPadding,
                    end = PisteLabDimens.ScreenHorizontalPadding,
                    top = 8.dp,
                    bottom = 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(PisteLabDimens.CardSpacing)
            ) {
                item(key = "forecast_section_tabs") {
                    val hasMountainAlert = (state.shmuAlerts?.alerts?.isNotEmpty() == true && state.showWeatherInfo) ||
                        ((state.hzsAvalanche?.maxDangerLevel ?: 0) >= 3)
                    SnowForecastSectionTabs(
                        selectedTabIndex = selectedTabIndex,
                        hasMountainAlert = hasMountainAlert,
                        onSelectTab = { selectedTabIndex = it }
                    )
                }

                val hero = state.hero
                when {
                    selectedTabIndex == 1 -> {
                        val hasAlerts = state.shmuAlerts != null && state.showWeatherInfo
                        val hasStations = state.shmuStations != null
                        val hasAvalanche = state.hzsAvalanche != null
                        if (!hasAlerts && !hasStations && !hasAvalanche) {
                            item(key = "mountains_empty") {
                                ForecastTabEmptyCard(
                                    message = stringResource(R.string.snow_forecast_tab_mountains_empty)
                                )
                            }
                        } else {
                            state.shmuAlerts?.takeIf { state.showWeatherInfo }?.let { alertsUi ->
                                item(key = "shmu_weather_alerts_card") {
                                    ShmuWeatherAlertsCard(
                                        alertsCard = alertsUi,
                                        is24Hour = is24Hour
                                    )
                                }
                            }
                            state.shmuStations?.let { shmuUi ->
                                item(key = "shmu_live_stations_card") {
                                    ShmuLiveStationsCard(
                                        shmu = shmuUi,
                                        is24Hour = is24Hour
                                    )
                                }
                            }
                            state.hzsAvalanche?.let { hzsUi ->
                                item(key = "hzs_avalanche_card") {
                                    HzsAvalancheBulletinCard(
                                        bulletin = hzsUi,
                                        is24Hour = is24Hour
                                    )
                                }
                            }
                        }
                    }

                    selectedTabIndex == 2 -> {
                        val hasStatus = state.slovakLiveStatus != null
                        val hasWebcams = state.webcams.isNotEmpty()
                        if (!hasStatus && !hasWebcams) {
                            item(key = "cameras_empty") {
                                ForecastTabEmptyCard(
                                    message = stringResource(R.string.snow_forecast_tab_cameras_empty)
                                )
                            }
                        } else {
                            state.slovakLiveStatus?.let { liveStatusUi ->
                                item(key = "slovak_live_status_card") {
                                    val activeResort = state.selectedResort
                                    SlovakLiveStatusSummaryCard(
                                        status = liveStatusUi,
                                        is24Hour = is24Hour,
                                        onOpenAllStatusClick = { showLiveStatusSheet = true },
                                        showLiftStatus = state.showLiftStatus,
                                        showPisteStatus = state.showPisteStatus,
                                        onOpenResortExplorerClick = if (onOpenResortExplorer != null && activeResort != null) {
                                            {
                                                onOpenResortExplorer(
                                                    activeResort.name,
                                                    activeResort.latitude,
                                                    activeResort.longitude
                                                )
                                            }
                                        } else {
                                            null
                                        }
                                    )
                                }
                            }
                            if (state.webcams.isNotEmpty()) {
                                item(key = "resort_webcams_card") {
                                    ResortWebcamsCard(
                                        webcams = state.webcams,
                                        onRefreshWebcams = viewModel::onRefreshWebcams,
                                        attributionText = state.webcamAttribution
                                    )
                                }
                            }
                        }
                    }

                    state.isLoadingForecast && hero == null -> {
                        item(key = "loading_state") {
                            LoadingForecastCard()
                        }
                    }

                    state.hasLoadError && hero == null -> {
                        item(key = "error_state") {
                            ForecastErrorCard(onRetry = viewModel::onRefresh)
                        }
                    }

                    hero == null -> {
                        item(key = "empty_state") {
                            ForecastEmptyStateCard(
                                onOpenSearch = viewModel::onOpenSearchSheet,
                                onUseCurrentLocation = viewModel::onUseCurrentLocation
                            )
                        }
                    }

                    else -> {
                        if (state.showWeatherInfo) {
                            if (hero.isStale) {
                                item(key = "stale_cache_banner") {
                                    StaleOfflineCacheBanner(
                                        updatedTimeText = UnitFormatter.formatTime(
                                            epochMs = hero.updatedAtEpochMs,
                                            is24Hour = is24Hour
                                        )
                                    )
                                }
                            }

                            item(key = "smart_morning_brief") {
                                SmartMorningBriefCard(
                                    hero = hero,
                                    openLiftsCount = state.slovakLiveStatus?.openLiftsCount,
                                    totalLiftsCount = state.slovakLiveStatus?.totalLiftsCount
                                )
                            }

                            item(key = "hero_bento_card") {
                                SnowForecastHeroCard(
                                    hero = hero,
                                    updatedTimeText = UnitFormatter.formatTime(
                                        epochMs = hero.updatedAtEpochMs,
                                        is24Hour = is24Hour
                                    ),
                                    onTogglePin = { viewModel.onTogglePinResort(hero.resort) }
                                )
                            }
                        }

                        val chart = state.chart
                        if (chart != null) {
                            item(key = "stacked_snowfall_chart") {
                                TenDaySnowfallChartCard(
                                    chart = chart,
                                    onSelectDay = viewModel::onSelectDayIndex
                                )
                            }
                        }

                        if (state.days.isNotEmpty()) {
                            item(key = "daily_section_header") {
                                Text(
                                    text = stringResource(R.string.snow_forecast_daily_section_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }

                            items(
                                items = state.days,
                                key = { it.dateIso },
                                contentType = { "forecast_day" }
                            ) { day ->
                                SnowForecastDayCard(
                                    day = day,
                                    onClick = { viewModel.onSelectDayIndex(day.dayIndex) }
                                )
                            }
                        }

                        item(key = "open_meteo_attribution") {
                            Text(
                                text = stringResource(R.string.snow_forecast_attribution),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResortPicker) {
        val pickerItems = remember(state.resortChips) {
            state.resortChips.map { chip ->
                val sub = listOfNotNull(
                    chip.resort.adminRegion?.takeIf { it.isNotBlank() },
                    chip.resort.countryCode?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                ResortPickerItemUi(
                    id = chip.resort.id,
                    title = chip.resort.name,
                    subtitle = sub.ifBlank { null },
                    isSelected = chip.isSelected,
                    isPinned = chip.isPinned
                )
            }
        }
        RegionalResortPickerBottomSheet(
            title = stringResource(R.string.resort_picker_title),
            selectedCountryFilter = state.selectedCountryFilter,
            searchQuery = state.localSearchQuery,
            items = pickerItems,
            onSelectCountryFilter = viewModel::onSelectCountryFilter,
            onSearchQueryChange = viewModel::onLocalSearchQueryChange,
            onSelectResort = { resortId ->
                state.resortChips.firstOrNull { it.resort.id == resortId }?.resort?.let(viewModel::onSelectResort)
            },
            onTogglePin = { resortId ->
                state.resortChips.firstOrNull { it.resort.id == resortId }?.resort?.let(viewModel::onTogglePinResort)
            },
            showCurrentLocationOption = true,
            isCurrentLocationSelected = state.isCurrentLocationSelected,
            isLocatingGps = state.isLocatingGps,
            onUseCurrentLocation = viewModel::onUseCurrentLocation,
            onOpenWorldwideSearch = viewModel::onOpenSearchSheet,
            onDismiss = { showResortPicker = false }
        )
    }

    if (showLiveStatusSheet) {
        val activeResort = state.selectedResort
        ResortLiveStatusSheet(
            resortName = activeResort?.name.orEmpty(),
            latitude = activeResort?.latitude,
            longitude = activeResort?.longitude,
            onDismiss = { showLiveStatusSheet = false }
        )
    }

    if (state.isSearchSheetOpen) {
        ResortSearchBottomSheet(
            query = state.searchQuery,
            isSearching = state.isSearchingResorts,
            hasError = state.hasSearchError,
            results = state.searchResults,
            onQueryChange = viewModel::onSearchQueryChange,
            onSearchSubmit = viewModel::onSearchSubmit,
            onSelectResult = { resort -> viewModel.onSelectSearchResult(resort, pinToFavorites = true) },
            onDismiss = viewModel::onDismissSearchSheet
        )
    }
}

@Composable
private fun SnowForecastSectionTabs(
    selectedTabIndex: Int,
    hasMountainAlert: Boolean,
    onSelectTab: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SNOW_FORECAST_SECTION_TABS.forEachIndexed { index, labelRes ->
                val isSelected = selectedTabIndex == index
                Surface(
                    onClick = { onSelectTab(index) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) GlacierCyan else Color.Transparent
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) OnGlacierCyan else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (index == 1 && hasMountainAlert) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) OnGlacierCyan else SignalAmber)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForecastTabEmptyCard(
    message: String
) {
    BentoCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp, horizontal = 8.dp)
        )
    }
}

@Composable
private fun LoadingForecastCard() {
    BentoCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(color = GlacierCyan)
            Text(
                text = stringResource(R.string.snow_forecast_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ForecastErrorCard(
    onRetry: () -> Unit
) {
    BentoCard(borderColor = RescueRed.copy(alpha = 0.6f)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = RescueRed,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = stringResource(R.string.snow_forecast_error_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.snow_forecast_error_body),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRetry,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(
                    text = stringResource(R.string.snow_forecast_retry_action),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ForecastEmptyStateCard(
    onOpenSearch: () -> Unit,
    onUseCurrentLocation: () -> Unit
) {
    BentoCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.AcUnit,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = stringResource(R.string.snow_forecast_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.snow_forecast_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onOpenSearch,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GlovePrimaryButtonMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.snow_forecast_empty_search_cta),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            OutlinedButton(
                onClick = onUseCurrentLocation,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Icon(
                    imageVector = Icons.Outlined.MyLocation,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.snow_forecast_empty_gps_cta),
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}
