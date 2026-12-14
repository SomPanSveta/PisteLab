package app.pistelab.android.ui.forecast

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.android.R
import app.pistelab.android.domain.weather.ResortSource
import app.pistelab.android.domain.weather.WindRiskTier
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.BentoKpiMetric
import app.pistelab.android.ui.detail.WmoWeatherMapper
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.slovakia.HzsAvalancheBulletinCard
import app.pistelab.android.ui.slovakia.RegionalCountryFilterRow
import app.pistelab.android.ui.slovakia.ResortWebcamsCard
import app.pistelab.android.ui.slovakia.ShmuLiveStationsCard
import app.pistelab.android.ui.slovakia.ShmuWeatherAlertsCard
import app.pistelab.android.ui.slovakia.SlovakLiveStatusSummaryCard
import app.pistelab.android.ui.status.ResortLiveStatusSheet
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.GlacierCyanContainer
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyanContainer
import app.pistelab.android.ui.theme.OnRescueRedContainer
import app.pistelab.android.ui.theme.OnSignalAmberContainer
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnowForecastScreen(
    onNavigateBack: () -> Unit,
    initialResortName: String? = null,
    initialLatitude: Double? = null,
    initialLongitude: Double? = null,
    initialElevationMeters: Int? = null,
    onOpenResortExplorer: ((resortName: String, latitude: Double, longitude: Double) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: SnowForecastViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    var showLiveStatusSheet by rememberSaveable { mutableStateOf(false) }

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = OledBlack,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.snow_forecast_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.snow_forecast_back_desc)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::onOpenSearchSheet) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.snow_forecast_search_desc),
                            tint = GlacierCyan
                        )
                    }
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
                item(key = "regional_country_filter") {
                    RegionalCountryFilterRow(
                        selected = state.selectedCountryFilter,
                        onSelect = viewModel::onSelectCountryFilter
                    )
                }

                item(key = "local_resort_instant_search") {
                    LocalResortInstantSearchField(
                        query = state.localSearchQuery,
                        onQueryChange = viewModel::onLocalSearchQueryChange
                    )
                }

                item(key = "resort_selector_chips") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.hasPrioritizedResorts) {
                            Text(
                                text = stringResource(R.string.resort_section_favorites_recent),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (state.localSearchQuery.trim().length >= 2 && state.resortChips.isEmpty()) {
                            Text(
                                text = stringResource(R.string.resort_search_no_results),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        } else {
                            ResortSelectorRow(
                                chips = state.resortChips,
                                isCurrentLocationSelected = state.isCurrentLocationSelected,
                                isLocatingGps = state.isLocatingGps,
                                onUseCurrentLocation = viewModel::onUseCurrentLocation,
                                onSelectResort = viewModel::onSelectResort
                            )
                        }
                    }
                }

                val hero = state.hero
                when {
                    state.isLoadingForecast && hero == null -> {
                        item(key = "loading_state") {
                            LoadingForecastCard()
                        }
                    }

                    state.hasLoadError && hero == null -> {
                        item(key = "error_state") {
                            ForecastErrorCard(onRetry = viewModel::onRefresh)
                        }
                        state.slovakLiveStatus?.let { liveStatusUi ->
                            item(key = "slovak_live_status_card_fallback") {
                                val fallbackResort = state.selectedResort
                                SlovakLiveStatusSummaryCard(
                                    status = liveStatusUi,
                                    is24Hour = is24Hour,
                                    onOpenAllStatusClick = { showLiveStatusSheet = true },
                                    showLiftStatus = state.showLiftStatus,
                                    showPisteStatus = state.showPisteStatus,
                                    onOpenResortExplorerClick = if (onOpenResortExplorer != null && fallbackResort != null) {
                                        {
                                            onOpenResortExplorer(
                                                fallbackResort.name,
                                                fallbackResort.latitude,
                                                fallbackResort.longitude
                                            )
                                        }
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                        state.shmuAlerts?.takeIf { state.showWeatherInfo }?.let { alertsUi ->
                            item(key = "shmu_weather_alerts_card_fallback") {
                                ShmuWeatherAlertsCard(alertsCard = alertsUi, is24Hour = is24Hour)
                            }
                        }
                        state.shmuStations?.let { shmuUi ->
                            item(key = "shmu_live_stations_card_fallback") {
                                ShmuLiveStationsCard(shmu = shmuUi, is24Hour = is24Hour)
                            }
                        }
                        state.hzsAvalanche?.let { hzsUi ->
                            item(key = "hzs_avalanche_card_fallback") {
                                HzsAvalancheBulletinCard(bulletin = hzsUi, is24Hour = is24Hour)
                            }
                        }
                        if (state.webcams.isNotEmpty()) {
                            item(key = "resort_webcams_card_fallback") {
                                ResortWebcamsCard(
                                    webcams = state.webcams,
                                    onRefreshWebcams = viewModel::onRefreshWebcams,
                                    attributionText = state.webcamAttribution
                                )
                            }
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

                        state.slovakLiveStatus?.let { liveStatusUi ->
                            item(key = "slovak_live_status_card") {
                                SlovakLiveStatusSummaryCard(
                                    status = liveStatusUi,
                                    is24Hour = is24Hour,
                                    onOpenAllStatusClick = { showLiveStatusSheet = true },
                                    showLiftStatus = state.showLiftStatus,
                                    showPisteStatus = state.showPisteStatus,
                                    onOpenResortExplorerClick = onOpenResortExplorer?.let { openExplorer ->
                                        {
                                            openExplorer(
                                                hero.resort.name,
                                                hero.resort.latitude,
                                                hero.resort.longitude
                                            )
                                        }
                                    }
                                )
                            }
                        }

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

                        if (state.webcams.isNotEmpty()) {
                            item(key = "resort_webcams_card") {
                                ResortWebcamsCard(
                                    webcams = state.webcams,
                                    onRefreshWebcams = viewModel::onRefreshWebcams,
                                    attributionText = state.webcamAttribution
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
                                key = { it.dateIso }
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
private fun LocalResortInstantSearchField(
    query: String,
    onQueryChange: (String) -> Unit
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
        placeholder = {
            Text(
                text = stringResource(R.string.resort_search_placeholder),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = GlacierCyan,
                modifier = Modifier.size(18.dp)
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.resort_search_clear_cd),
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SurfaceCard,
            unfocusedContainerColor = SurfaceCard,
            focusedBorderColor = GlacierCyan,
            unfocusedBorderColor = BorderSubtle,
            cursorColor = GlacierCyan,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ResortSelectorRow(
    chips: List<ResortChipUi>,
    isCurrentLocationSelected: Boolean,
    isLocatingGps: Boolean,
    onUseCurrentLocation: () -> Unit,
    onSelectResort: (app.pistelab.android.domain.weather.FavoriteResort) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "current_gps_chip") {
            FilterChip(
                selected = isCurrentLocationSelected,
                onClick = onUseCurrentLocation,
                leadingIcon = {
                    if (isLocatingGps) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = if (isCurrentLocationSelected) OnGlacierCyan else GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                label = {
                    Text(
                        text = stringResource(R.string.snow_forecast_current_location),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = SurfaceElevated,
                    labelColor = TextSecondary,
                    iconColor = GlacierCyan,
                    selectedContainerColor = GlacierCyan,
                    selectedLabelColor = OnGlacierCyan,
                    selectedLeadingIconColor = OnGlacierCyan
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isCurrentLocationSelected,
                    borderColor = BorderSubtle,
                    selectedBorderColor = GlacierCyan
                )
            )
        }

        items(
            items = chips,
            key = { it.resort.id }
        ) { chip ->
            val iconVector = when {
                chip.isPinned -> Icons.Filled.Star
                chip.resort.source == ResortSource.OFFLINE_PACK -> Icons.Outlined.OfflinePin
                chip.resort.source == ResortSource.PRESET -> Icons.Outlined.Landscape
                else -> Icons.Outlined.DownhillSkiing
            }
            val iconTint = when {
                chip.isSelected -> OnGlacierCyan
                chip.isPinned -> SignalAmber
                else -> GlacierCyan
            }
            FilterChip(
                selected = chip.isSelected,
                onClick = { onSelectResort(chip.resort) },
                leadingIcon = {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = chip.label.asString(),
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
                    selected = chip.isSelected,
                    borderColor = BorderSubtle,
                    selectedBorderColor = GlacierCyan
                )
            )
        }
    }
}

@Composable
private fun StaleOfflineCacheBanner(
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
private fun SnowForecastHeroCard(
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
private fun WindRiskBadge(tier: WindRiskTier) {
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

                Canvas(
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
                                    onSelectDay(tappedIdx)
                                }
                            }
                        }
                ) {
                    val width = size.width
                    val height = size.height
                    val topPad = 8.dp.toPx()
                    val bottomPad = 4.dp.toPx()
                    val plotHeight = (height - topPad - bottomPad).coerceAtLeast(1f)
                    val baselineY = height - bottomPad

                    // 3 subtle horizontal gridlines
                    for (step in 0..2) {
                        val y = topPad + plotHeight * (step / 2f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    val count = chart.days.size.coerceAtLeast(1)
                    val slotWidth = width / count
                    val barWidth = (slotWidth * 0.54f).coerceIn(8.dp.toPx(), 26.dp.toPx())
                    val cornerPx = 4.dp.toPx()
                    val corner = CornerRadius(cornerPx, cornerPx)

                    // Highlight selected day column
                    val selIdx = chart.selectedDayIndex.coerceIn(0, count - 1)
                    drawRoundRect(
                        color = selectionTint,
                        topLeft = Offset(selIdx * slotWidth + 2.dp.toPx(), topPad),
                        size = Size((slotWidth - 4.dp.toPx()).coerceAtLeast(1f), plotHeight),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                    )

                    // Stacked snowfall bars (bottom = overnight fresh snow, top = daytime snow)
                    val snowScaleMax = chart.maxSnowDisplay.coerceAtLeast(1f)
                    chart.days.forEachIndexed { idx, day ->
                        val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                        val overnightFrac = (day.overnightDisplay / snowScaleMax).coerceIn(0f, 1f)
                        val daytimeFrac = (day.daytimeDisplay / snowScaleMax).coerceIn(0f, 1f)
                        val totalFrac = (overnightFrac + daytimeFrac).coerceIn(0f, 1f)

                        if (totalFrac <= 0f) {
                            val stubH = 2.dp.toPx()
                            drawRoundRect(
                                color = gridColor,
                                topLeft = Offset(left, baselineY - stubH),
                                size = Size(barWidth, stubH),
                                cornerRadius = corner
                            )
                        } else {
                            val totalPx = (plotHeight * totalFrac * 0.88f).coerceAtLeast(4.dp.toPx())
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

                    // Freezing level scale (incorporating summit elevation if present)
                    val freezingVals = chart.days.mapNotNull { it.freezingLevelMeters }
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

                        // Dashed summit elevation reference line
                        chart.summitElevationMeters?.let { summitM ->
                            val summitY = altitudeToY(summitM)
                            drawLine(
                                color = summitLineColor,
                                start = Offset(0f, summitY),
                                end = Offset(width, summitY),
                                strokeWidth = 1.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                                    0f
                                )
                            )
                        }

                        // Freezing level polyline + data points
                        val linePath = Path()
                        val pointOffsets = ArrayList<Pair<Int, Offset>>(chart.days.size)
                        var started = false
                        chart.days.forEachIndexed { idx, day ->
                            val fl = day.freezingLevelMeters ?: return@forEachIndexed
                            val x = idx * slotWidth + slotWidth / 2f
                            val y = altitudeToY(fl)
                            pointOffsets.add(idx to Offset(x, y))
                            if (!started) {
                                linePath.moveTo(x, y)
                                started = true
                            } else {
                                linePath.lineTo(x, y)
                            }
                        }

                        if (pointOffsets.size >= 2) {
                            drawPath(
                                path = linePath,
                                color = freezingLineColor,
                                style = Stroke(
                                    width = 2.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }

                        pointOffsets.forEach { (idx, pt) ->
                            val isSelected = idx == selIdx
                            drawCircle(
                                color = freezingLineColor,
                                radius = if (isSelected) 4.8.dp.toPx() else 3.2.dp.toPx(),
                                center = pt
                            )
                            drawCircle(
                                color = dotCenterColor,
                                radius = if (isSelected) 2.dp.toPx() else 1.2.dp.toPx(),
                                center = pt
                            )
                        }
                    }
                }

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

@Composable
private fun SnowForecastDayCard(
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
            // Header row: Date + WMO icon & label + Powder badge + total snowfall pill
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

            // Overnight vs Daytime snowfall breakdown strip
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

            // Alpine telemetry strip: Temp min/max, Freezing level, Wind/gusts + Risk badge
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResortSearchBottomSheet(
    query: String,
    isSearching: Boolean,
    hasError: Boolean,
    results: List<ResortSearchResultUi>,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectResult: (app.pistelab.android.domain.weather.FavoriteResort) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PisteLabDimens.ScreenHorizontalPadding)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.snow_forecast_search_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.snow_forecast_search_field_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = GlacierCyan
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.snow_forecast_search_clear_desc),
                                tint = TextSecondary
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                modifier = Modifier.fillMaxWidth()
            )

            when {
                isSearching -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = GlacierCyan)
                    }
                }

                hasError -> {
                    Text(
                        text = stringResource(R.string.snow_forecast_search_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = RescueRed,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                query.trim().length < 2 -> {
                    Text(
                        text = stringResource(R.string.snow_forecast_search_empty_prompt),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                results.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.snow_forecast_search_no_results, query.trim()),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = results,
                            key = { it.resort.id }
                        ) { item ->
                            Surface(
                                onClick = { onSelectResult(item.resort) },
                                shape = RoundedCornerShape(14.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (item.isPinned) SignalAmber.copy(alpha = 0.6f) else BorderSubtle
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = item.resort.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (!item.resort.countryCode.isNullOrBlank()) {
                                                Text(
                                                    text = item.resort.countryCode,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = GlacierCyan,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        if (!item.subtitle.isNullOrBlank()) {
                                            Text(
                                                text = item.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        if (item.elevation != null) {
                                            Text(
                                                text = item.elevation.toUiText().asString(),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = GlacierCyan,
                                                maxLines = 1
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (item.isPinned) {
                                                    Icons.Filled.Star
                                                } else {
                                                    Icons.Outlined.StarOutline
                                                },
                                                contentDescription = null,
                                                tint = if (item.isPinned) SignalAmber else TextSecondary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = stringResource(
                                                    if (item.isPinned) {
                                                        R.string.snow_forecast_search_pinned_label
                                                    } else {
                                                        R.string.snow_forecast_search_pin_action
                                                    }
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (item.isPinned) SignalAmber else TextSecondary,
                                                maxLines = 1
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
private fun daytimeSnowBarColor(): Color =
    if (LocalPisteLabPalette.current.isDark) Color(0xFF3B82F6) else Color(0xFF1D4ED8)

@Composable
private fun freezingTierColor(tier: FreezingSummitTier): Color = when (tier) {
    FreezingSummitTier.DRY_SNOW -> GlacierCyan
    FreezingSummitTier.MARGINAL -> SignalAmber
    FreezingSummitTier.ABOVE_FREEZING -> RescueRed
    FreezingSummitTier.UNKNOWN -> TextSecondary
}

@Composable
private fun windRiskAccentColor(tier: WindRiskTier): Color = when (tier) {
    WindRiskTier.CALM -> AlpineGreen
    WindRiskTier.MODERATE -> GlacierCyan
    WindRiskTier.HIGH -> SignalAmber
    WindRiskTier.WIND_HOLD_RISK -> RescueRed
}
