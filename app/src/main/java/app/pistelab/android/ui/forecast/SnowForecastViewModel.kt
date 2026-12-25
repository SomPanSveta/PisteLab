package app.pistelab.android.ui.forecast

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.regional.RegionalAvalancheResult
import app.pistelab.android.data.remote.regional.RegionalMountainDataCoordinator
import app.pistelab.android.data.remote.regional.RegionalWeatherResult
import app.pistelab.android.data.remote.slovakia.WebcamPreviewRepository
import app.pistelab.android.data.remote.status.LiveStatusPreferences
import app.pistelab.android.data.remote.status.LiveStatusPreferencesRepository
import app.pistelab.android.data.remote.status.ResortLiveStatusRepository
import app.pistelab.android.data.remote.weather.SnowForecastRepository
import app.pistelab.android.data.sensor.LocationDataSource
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.RegionalSkiResortPreset
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.slovakia.ShmuAlertsSnapshot
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSnowForecast
import app.pistelab.android.domain.weather.ResortSource
import app.pistelab.android.domain.weather.SnowForecastCalculator
import app.pistelab.android.domain.weather.SnowForecastDay
import app.pistelab.android.domain.weather.WindRiskTier
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.slovakia.HzsAvalancheCardUi
import app.pistelab.android.ui.slovakia.ShmuStationsCardUi
import app.pistelab.android.ui.slovakia.ShmuWeatherAlertsCardUi
import app.pistelab.android.ui.slovakia.SlovakLiveStatusCardUi
import app.pistelab.android.ui.slovakia.SlovakiaLiveUiMappers
import app.pistelab.android.ui.slovakia.WebcamItemUi
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SnowForecastEvent {
    data class ShowSnackbar(val message: UiText) : SnowForecastEvent
}

enum class FreezingSummitTier {
    DRY_SNOW,
    MARGINAL,
    ABOVE_FREEZING,
    UNKNOWN
}

@Immutable
data class ResortChipUi(
    val resort: FavoriteResort,
    val label: UiText,
    val isSelected: Boolean,
    val isPinned: Boolean,
    val isCurrentLocation: Boolean
)

@Immutable
data class ForecastHeroUi(
    val resort: FavoriteResort,
    val resortName: UiText,
    val countryCode: String?,
    val canPin: Boolean,
    val isPinned: Boolean,
    val summitElevationText: UiText?,
    val isStale: Boolean,
    val updatedAtEpochMs: Long,
    val hasPowderAlert: Boolean,
    val next24hSnowfall: FormattedQuantity,
    val todayOvernightSnowfall: FormattedQuantity,
    val todayDaytimeSnowfall: FormattedQuantity,
    val nextOvernightSnowfall: FormattedQuantity,
    val next72hSnowfall: FormattedQuantity,
    val total10DaySnowfall: FormattedQuantity,
    val snowDepth: FormattedQuantity?,
    val freezingLevelAvg: FormattedQuantity?,
    val freezingLevelIndicatorProgress: Float?,
    val freezingSummitTier: FreezingSummitTier,
    val summitWindMax: FormattedQuantity,
    val summitGustMax: FormattedQuantity,
    val windRiskTier: WindRiskTier
)

@Immutable
data class SnowChartDayUi(
    val dayIndex: Int,
    val dateIso: String,
    val shortDayLabel: String,
    val fullDayLabel: UiText,
    val overnightDisplay: Float,
    val daytimeDisplay: Float,
    val totalDisplay: Float,
    val totalCompactLabel: String,
    val overnightFormatted: FormattedQuantity,
    val daytimeFormatted: FormattedQuantity,
    val freezingLevelMeters: Float?,
    val freezingLevelFormatted: FormattedQuantity?,
    val isPowderAlert: Boolean
)

@Immutable
data class SnowForecastChartUi(
    val days: List<SnowChartDayUi>,
    val maxSnowDisplay: Float,
    val maxSnowFormatted: FormattedQuantity,
    val summitElevationMeters: Float?,
    val summitElevationFormatted: FormattedQuantity?,
    val minFreezingMeters: Float?,
    val maxFreezingMeters: Float?,
    val minFreezingFormatted: FormattedQuantity?,
    val maxFreezingFormatted: FormattedQuantity?,
    val selectedDayIndex: Int
)

@Immutable
data class SnowForecastDayItemUi(
    val dayIndex: Int,
    val dateIso: String,
    val dateLabel: UiText,
    val weatherCode: Int?,
    val overnightSnowfall: FormattedQuantity,
    val daytimeSnowfall: FormattedQuantity,
    val totalSnowfall: FormattedQuantity,
    val hasSnowfall: Boolean,
    val snowDepth: FormattedQuantity?,
    val tempMin: FormattedQuantity?,
    val tempMax: FormattedQuantity?,
    val freezingLevelAvg: FormattedQuantity?,
    val windMax: FormattedQuantity,
    val gustMax: FormattedQuantity,
    val precipProbabilityPct: Int?,
    val windRiskTier: WindRiskTier,
    val isPowderAlert: Boolean,
    val isSelected: Boolean
)

@Immutable
data class ResortSearchResultUi(
    val resort: FavoriteResort,
    val subtitle: String?,
    val elevation: FormattedQuantity?,
    val isPinned: Boolean
)

@Immutable
data class SnowForecastUiState(
    val selectedCountryFilter: ResortCountry? = null,
    val localSearchQuery: String = "",
    val hasPrioritizedResorts: Boolean = false,
    val resortChips: List<ResortChipUi> = emptyList(),
    val selectedResortId: String? = null,
    val selectedResort: FavoriteResort? = null,
    val isCurrentLocationSelected: Boolean = false,
    val isLoadingForecast: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLocatingGps: Boolean = false,
    val hasLoadError: Boolean = false,
    val hero: ForecastHeroUi? = null,
    val slovakLiveStatus: SlovakLiveStatusCardUi? = null,
    val shmuAlerts: ShmuWeatherAlertsCardUi? = null,
    val shmuStations: ShmuStationsCardUi? = null,
    val hzsAvalanche: HzsAvalancheCardUi? = null,
    val webcams: List<WebcamItemUi> = emptyList(),
    val webcamAttribution: UiText? = null,
    val chart: SnowForecastChartUi? = null,
    val days: List<SnowForecastDayItemUi> = emptyList(),
    val isSearchSheetOpen: Boolean = false,
    val searchQuery: String = "",
    val isSearchingResorts: Boolean = false,
    val hasSearchError: Boolean = false,
    val searchResults: List<ResortSearchResultUi> = emptyList(),
    val showWeatherInfo: Boolean = true,
    val showAvalancheInfo: Boolean = true,
    val showLiftStatus: Boolean = true,
    val showPisteStatus: Boolean = true
)

private data class RegionalLivePanelState(
    val targetKey: String? = null,
    val country: ResortCountry? = null,
    val matchedPreset: RegionalSkiResortPreset? = null,
    val liveStatusSnapshot: ResortLiveStatusSnapshot? = null,
    val weatherResult: RegionalWeatherResult? = null,
    val shmuAlertsSnapshot: ShmuAlertsSnapshot? = null,
    val avalancheResult: RegionalAvalancheResult? = null,
    val webcamBitmaps: Map<String, Bitmap?> = emptyMap(),
    val isLoadingWebcams: Boolean = false
)

private data class ForecastScreenControls(
    val selectedCountryFilter: ResortCountry? = null,
    val localSearchQuery: String = "",
    val selectedResort: FavoriteResort? = null,
    val transientResort: FavoriteResort? = null,
    val forecast: ResortSnowForecast? = null,
    val isLoadingForecast: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLocatingGps: Boolean = false,
    val hasLoadError: Boolean = false,
    val selectedDayIndex: Int = 0
)

private data class SearchSheetControls(
    val isOpen: Boolean = false,
    val query: String = "",
    val isSearching: Boolean = false,
    val hasError: Boolean = false,
    val rawResults: List<FavoriteResort> = emptyList()
)

@HiltViewModel
class SnowForecastViewModel @Inject constructor(
    private val snowForecastRepository: SnowForecastRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val liveStatusPreferencesRepository: LiveStatusPreferencesRepository,
    private val locationDataSource: LocationDataSource,
    private val resortLiveStatusRepository: ResortLiveStatusRepository,
    private val regionalMountainDataCoordinator: RegionalMountainDataCoordinator,
    private val webcamPreviewRepository: WebcamPreviewRepository,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val availableResortsFlow = MutableStateFlow(
        snowForecastRepository.peekAvailableResorts()
    )
    private val controlsFlow = MutableStateFlow(ForecastScreenControls())
    private val searchFlow = MutableStateFlow(SearchSheetControls())
    private val regionalLiveFlow = MutableStateFlow(RegionalLivePanelState())

    private val eventChannel = Channel<SnowForecastEvent>(capacity = Channel.BUFFERED)
    val events: Flow<SnowForecastEvent> = eventChannel.receiveAsFlow()

    private var forecastLoadJob: Job? = null
    private var regionalLiveJob: Job? = null
    private var webcamRefreshJob: Job? = null
    private var searchJob: Job? = null
    private var pendingInitialGeocodeJob: Job? = null
    @Volatile
    private var appliedInitialKey: String? = null
    @Volatile
    private var pendingInitialResortName: String? = null
    @Volatile
    private var hasReceivedAvailableResorts = false
    @Volatile
    private var hasAttemptedAutoSelect = false

    val uiState: StateFlow<SnowForecastUiState> = combine(
        availableResortsFlow,
        controlsFlow,
        searchFlow,
        regionalLiveFlow,
        combine(
            userPreferencesRepository.userPreferences,
            liveStatusPreferencesRepository.preferences,
            ::Pair
        )
    ) { available, controls, search, regionalLive, (prefs, liveStatusPrefs) ->
        buildUiState(
            availableResorts = available,
            controls = controls,
            search = search,
            regionalLive = regionalLive,
            prefs = prefs,
            liveStatusPrefs = liveStatusPrefs
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SnowForecastUiState()
        )

    init {
        snowForecastRepository.refreshOfflinePacks()
        val warmResorts = availableResortsFlow.value
        if (warmResorts.isNotEmpty()) {
            hasReceivedAvailableResorts = true
            hasAttemptedAutoSelect = true
            val first = warmResorts.first()
            val warmForecast = snowForecastRepository.peekMemoryForecast(first)
            if (warmForecast != null) {
                controlsFlow.value = ForecastScreenControls(
                    selectedResort = first.copy(
                        summitElevationMeters = first.summitElevationMeters
                            ?: warmForecast.summitElevationMeters
                    ),
                    forecast = warmForecast,
                    isLoadingForecast = false,
                    isRefreshing = warmForecast.isStale
                )
            }
            selectResortAndFetch(first, forceRefresh = false)
        }
        viewModelScope.launch(defaultDispatcher) {
            snowForecastRepository.observeAvailableResorts().collect { resorts ->
                hasReceivedAvailableResorts = true
                availableResortsFlow.value = resorts
                syncSelectedResortMetadata(resorts)

                val pendingName = pendingInitialResortName
                if (pendingName != null) {
                    pendingInitialResortName = null
                    hasAttemptedAutoSelect = true
                    val matchedByName = findResortByName(resorts, pendingName)
                    if (matchedByName != null) {
                        selectResortAndFetch(matchedByName, forceRefresh = false)
                    } else {
                        resolveInitialResortByNameFallback(
                            targetName = pendingName,
                            currentResorts = resorts,
                            expectedKey = appliedInitialKey
                        )
                    }
                    return@collect
                }

                if (!hasAttemptedAutoSelect &&
                    appliedInitialKey == null &&
                    controlsFlow.value.selectedResort == null
                ) {
                    hasAttemptedAutoSelect = true
                    val first = resorts.firstOrNull()
                    if (first != null) {
                        selectResortAndFetch(first, forceRefresh = false)
                    } else {
                        loadCurrentLocationForecast(silent = true)
                    }
                }
            }
        }
    }

    /**
     * Optional navigation entry helper allowing callers (e.g. Session Detail, Season Passport, or
     * deep links) to open Snow Forecast directly focused on a specific resort coordinate.
     */
    fun selectOrLoadInitial(
        name: String?,
        lat: Double?,
        lon: Double?,
        elevationM: Int? = null
    ) {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val hasValidCoords = lat != null && lon != null &&
            lat.isFinite() && lon.isFinite() &&
            lat in -90.0..90.0 && lon in -180.0..180.0 &&
            !(lat == 0.0 && lon == 0.0)

        if (!hasValidCoords) {
            if (cleanName == null) return
            val nameKey = "name:$cleanName"
            if (appliedInitialKey == nameKey) return
            appliedInitialKey = nameKey
            pendingInitialGeocodeJob?.cancel()
            pendingInitialGeocodeJob = viewModelScope.launch(defaultDispatcher) {
                val currentResorts = availableResortsFlow.value
                val matchedByName = findResortByName(currentResorts, cleanName)
                if (matchedByName != null) {
                    pendingInitialResortName = null
                    hasAttemptedAutoSelect = true
                    selectResortAndFetch(matchedByName, forceRefresh = false)
                } else if (hasReceivedAvailableResorts) {
                    pendingInitialResortName = null
                    hasAttemptedAutoSelect = true
                    resolveInitialResortByNameFallback(
                        targetName = cleanName,
                        currentResorts = currentResorts,
                        expectedKey = nameKey
                    )
                } else {
                    pendingInitialResortName = cleanName
                }
            }
            return
        }

        val safeLat = lat!!
        val safeLon = lon!!
        val key = "${cleanName.orEmpty()}:$safeLat:$safeLon:$elevationM"
        if (appliedInitialKey == key) return
        appliedInitialKey = key
        pendingInitialResortName = null
        pendingInitialGeocodeJob?.cancel()
        hasAttemptedAutoSelect = true

        val trimmedName = cleanName ?: String.format(Locale.US, "%.2f°, %.2f°", safeLat, safeLon)
        val candidate = FavoriteResort(
            id = "initial_${SnowForecastRepository.buildSafeCacheId(
                FavoriteResort(
                    id = "",
                    name = trimmedName,
                    latitude = safeLat,
                    longitude = safeLon
                )
            )}",
            name = trimmedName,
            latitude = safeLat,
            longitude = safeLon,
            summitElevationMeters = elevationM?.takeIf { it > 0 },
            isPinned = false,
            source = ResortSource.SEARCH
        )

        pendingInitialGeocodeJob = viewModelScope.launch(defaultDispatcher) {
            val matchedExisting = availableResortsFlow.value.firstOrNull { existing ->
                SnowForecastRepository.areSameResort(existing, candidate)
            }
            if (matchedExisting != null) {
                selectResortAndFetch(matchedExisting, forceRefresh = false)
            } else {
                controlsFlow.update { it.copy(transientResort = candidate) }
                selectResortAndFetch(candidate, forceRefresh = false)
            }
        }
    }

    fun onSelectCountryFilter(country: ResortCountry?) {
        controlsFlow.update { it.copy(selectedCountryFilter = country) }
    }

    fun onLocalSearchQueryChange(query: String) {
        controlsFlow.update { it.copy(localSearchQuery = query) }
    }

    fun onSelectResort(resort: FavoriteResort) {
        pendingInitialGeocodeJob?.cancel()
        if (resort.source == ResortSource.CURRENT_LOCATION) {
            onUseCurrentLocation()
            return
        }
        recordRecentPresetIfMatched(resort)
        val currentId = controlsFlow.value.selectedResort?.id
        if (currentId == resort.id && controlsFlow.value.forecast != null) return
        selectResortAndFetch(resort, forceRefresh = false)
    }

    private fun resolveMatchedPresetId(resort: FavoriteResort): String? =
        RegionalResortCatalog.findById(resort.id)?.id
            ?: RegionalResortCatalog.matchPreset(
                resortName = resort.name,
                latitude = resort.latitude,
                longitude = resort.longitude
            )?.id

    private fun recordRecentPresetIfMatched(resort: FavoriteResort) {
        viewModelScope.launch(defaultDispatcher) {
            val presetId = resolveMatchedPresetId(resort) ?: return@launch
            liveStatusPreferencesRepository.recordRecentPreset(presetId)
        }
    }

    fun onUseCurrentLocation() {
        pendingInitialGeocodeJob?.cancel()
        loadCurrentLocationForecast(silent = false)
    }

    private fun findResortByName(
        resorts: List<FavoriteResort>,
        targetName: String
    ): FavoriteResort? {
        val exact = resorts.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
        if (exact != null) return exact
        val normalizedTarget = SnowForecastRepository.normalizeResortName(targetName)
        if (normalizedTarget.isEmpty()) return null
        resorts.firstOrNull {
            SnowForecastRepository.normalizeResortName(it.name) == normalizedTarget
        }?.let { return it }

        val targetPreset = RegionalResortCatalog.matchPreset(resortName = targetName) ?: return null
        return resorts.firstOrNull { candidate ->
            candidate.id == targetPreset.id ||
                RegionalResortCatalog.matchPreset(
                    resortName = candidate.name,
                    latitude = candidate.latitude,
                    longitude = candidate.longitude
                )?.id == targetPreset.id
        }
    }

    private fun resolveInitialResortByNameFallback(
        targetName: String,
        currentResorts: List<FavoriteResort>,
        expectedKey: String?
    ) {
        pendingInitialGeocodeJob?.cancel()
        pendingInitialGeocodeJob = viewModelScope.launch(defaultDispatcher) {
            controlsFlow.update { it.copy(isLoadingForecast = true, hasLoadError = false) }
            val geocoded = runCatching {
                snowForecastRepository.searchResorts(targetName).getOrNull()
            }.getOrNull().orEmpty()

            if (appliedInitialKey != expectedKey) return@launch

            val bestGeocoded = findResortByName(geocoded, targetName) ?: geocoded.firstOrNull()
            if (bestGeocoded != null) {
                val existing = availableResortsFlow.value.firstOrNull {
                    SnowForecastRepository.areSameResort(it, bestGeocoded)
                }
                if (existing != null) {
                    selectResortAndFetch(existing, forceRefresh = false)
                } else {
                    controlsFlow.update { it.copy(transientResort = bestGeocoded) }
                    selectResortAndFetch(bestGeocoded, forceRefresh = false)
                }
                return@launch
            }

            val fallback = availableResortsFlow.value.firstOrNull() ?: currentResorts.firstOrNull()
            if (fallback != null) {
                selectResortAndFetch(fallback, forceRefresh = false)
            } else {
                controlsFlow.update { it.copy(isLoadingForecast = false) }
                loadCurrentLocationForecast(silent = true)
            }
        }
    }

    fun onRefresh() {
        val active = controlsFlow.value.selectedResort ?: return
        if (active.source == ResortSource.CURRENT_LOCATION) {
            loadCurrentLocationForecast(silent = false, forceRefresh = true)
        } else {
            selectResortAndFetch(active, forceRefresh = true)
        }
    }

    fun onRefreshWebcams() {
        val preset = regionalLiveFlow.value.matchedPreset ?: return
        if (preset.webcams.isEmpty()) return
        webcamRefreshJob?.cancel()
        webcamRefreshJob = viewModelScope.launch {
            regionalLiveFlow.update { it.copy(isLoadingWebcams = true) }
            val refreshed = loadWebcamsForPreset(preset, forceRefresh = true)
            regionalLiveFlow.update { current ->
                if (current.matchedPreset?.id == preset.id) {
                    current.copy(webcamBitmaps = refreshed, isLoadingWebcams = false)
                } else {
                    current
                }
            }
        }
    }

    fun onSelectDayIndex(index: Int) {
        controlsFlow.update { current ->
            val maxIdx = (current.forecast?.days?.lastIndex ?: 0).coerceAtLeast(0)
            current.copy(selectedDayIndex = index.coerceIn(0, maxIdx))
        }
    }

    fun onTogglePinResort(resort: FavoriteResort) {
        if (resort.source == ResortSource.CURRENT_LOCATION) return
        viewModelScope.launch(defaultDispatcher) {
            val matchedPresetId = resolveMatchedPresetId(resort)
            if (resort.isPinned) {
                snowForecastRepository.unpinFavoriteResort(resort.id)
                if (matchedPresetId != null) {
                    liveStatusPreferencesRepository.setPinnedPreset(matchedPresetId, pinned = false)
                }
                controlsFlow.update { state ->
                    val updatedSelected = if (state.selectedResort?.id == resort.id) {
                        state.selectedResort.copy(isPinned = false)
                    } else {
                        state.selectedResort
                    }
                    state.copy(selectedResort = updatedSelected)
                }
                eventChannel.trySend(
                    SnowForecastEvent.ShowSnackbar(
                        UiText.StringResource(
                            R.string.snow_forecast_unpinned_toast,
                            listOf(resort.name)
                        )
                    )
                )
            } else {
                snowForecastRepository.pinFavoriteResort(resort)
                if (matchedPresetId != null) {
                    liveStatusPreferencesRepository.setPinnedPreset(matchedPresetId, pinned = true)
                }
                val pinned = resort.copy(isPinned = true, source = ResortSource.PINNED)
                controlsFlow.update { state ->
                    val updatedSelected = if (state.selectedResort?.id == resort.id) {
                        pinned
                    } else {
                        state.selectedResort
                    }
                    state.copy(
                        selectedResort = updatedSelected,
                        transientResort = if (state.transientResort?.id == resort.id) {
                            null
                        } else {
                            state.transientResort
                        }
                    )
                }
                eventChannel.trySend(
                    SnowForecastEvent.ShowSnackbar(
                        UiText.StringResource(
                            R.string.snow_forecast_pinned_toast,
                            listOf(resort.name)
                        )
                    )
                )
            }
        }
    }

    fun onOpenSearchSheet() {
        searchFlow.update { it.copy(isOpen = true) }
    }

    fun onDismissSearchSheet() {
        searchFlow.update { it.copy(isOpen = false) }
    }

    fun onSearchQueryChange(query: String) {
        searchFlow.update {
            it.copy(
                query = query,
                hasError = false,
                rawResults = if (query.trim().length < 2) emptyList() else it.rawResults
            )
        }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            searchFlow.update { it.copy(isSearching = false, rawResults = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            executeSearch(trimmed)
        }
    }

    fun onSearchSubmit() {
        val trimmed = searchFlow.value.query.trim()
        if (trimmed.length < 2) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(trimmed)
        }
    }

    fun onSelectSearchResult(resort: FavoriteResort, pinToFavorites: Boolean = true) {
        searchFlow.update { it.copy(isOpen = false) }
        recordRecentPresetIfMatched(resort)
        viewModelScope.launch {
            val target = if (pinToFavorites) {
                snowForecastRepository.pinFavoriteResort(resort)
                eventChannel.trySend(
                    SnowForecastEvent.ShowSnackbar(
                        UiText.StringResource(
                            R.string.snow_forecast_pinned_toast,
                            listOf(resort.name)
                        )
                    )
                )
                resort.copy(isPinned = true, source = ResortSource.PINNED)
            } else {
                controlsFlow.update { it.copy(transientResort = resort) }
                resort
            }
            selectResortAndFetch(target, forceRefresh = false)
        }
    }

    private suspend fun executeSearch(query: String) {
        searchFlow.update { it.copy(isSearching = true, hasError = false) }
        val result = snowForecastRepository.searchResorts(query)
        result.fold(
            onSuccess = { matches ->
                searchFlow.update {
                    it.copy(
                        isSearching = false,
                        hasError = false,
                        rawResults = matches
                    )
                }
            },
            onFailure = {
                searchFlow.update {
                    it.copy(
                        isSearching = false,
                        hasError = true,
                        rawResults = emptyList()
                    )
                }
            }
        )
    }

    private fun loadCurrentLocationForecast(
        silent: Boolean,
        forceRefresh: Boolean = false
    ) {
        forecastLoadJob?.cancel()
        forecastLoadJob = viewModelScope.launch {
            controlsFlow.update {
                it.copy(
                    isLocatingGps = true,
                    isRefreshing = forceRefresh
                )
            }
            val fix = locationDataSource.getCurrentOrLastLocation()
            if (fix == null || !fix.latitude.isFinite() || !fix.longitude.isFinite()) {
                controlsFlow.update {
                    it.copy(
                        isLocatingGps = false,
                        isRefreshing = false
                    )
                }
                if (!silent) {
                    eventChannel.trySend(
                        SnowForecastEvent.ShowSnackbar(
                            UiText.StringResource(R.string.snow_forecast_location_unavailable)
                        )
                    )
                }
                return@launch
            }

            val gpsResort = FavoriteResort(
                id = CURRENT_LOCATION_ID,
                name = "",
                latitude = fix.latitude,
                longitude = fix.longitude,
                summitElevationMeters = fix.gpsAltitudeMeters
                    .takeIf { fix.hasAltitude && it.isFinite() && it > 50.0 }
                    ?.roundToInt(),
                isPinned = false,
                source = ResortSource.CURRENT_LOCATION
            )
            controlsFlow.update { it.copy(isLocatingGps = false) }
            fetchForecastInternal(gpsResort, forceRefresh = forceRefresh)
        }
    }

    private fun selectResortAndFetch(
        resort: FavoriteResort,
        forceRefresh: Boolean
    ) {
        forecastLoadJob?.cancel()
        forecastLoadJob = viewModelScope.launch(defaultDispatcher) {
            fetchForecastInternal(resort, forceRefresh = forceRefresh)
        }
    }

    private suspend fun fetchForecastInternal(
        resort: FavoriteResort,
        forceRefresh: Boolean
    ) {
        val switchingResort = controlsFlow.value.selectedResort?.id != resort.id
        val memCached = snowForecastRepository.peekMemoryForecast(resort)

        if (memCached != null) {
            val enrichedResort = resort.copy(
                summitElevationMeters = resort.summitElevationMeters
                    ?: memCached.summitElevationMeters
            )
            controlsFlow.update { current ->
                val baseIdx = if (switchingResort) 0 else current.selectedDayIndex
                val clampedIdx = baseIdx.coerceIn(0, (memCached.days.lastIndex).coerceAtLeast(0))
                current.copy(
                    selectedResort = enrichedResort,
                    forecast = memCached,
                    isLoadingForecast = false,
                    isRefreshing = forceRefresh || memCached.isStale,
                    hasLoadError = false,
                    selectedDayIndex = clampedIdx
                )
            }
            launchRegionalLiveFetch(
                resort = enrichedResort,
                switchingResort = switchingResort,
                forceRefresh = forceRefresh
            )
            if (!forceRefresh && !memCached.isStale) {
                return
            }
        } else {
            controlsFlow.update { current ->
                current.copy(
                    selectedResort = resort,
                    forecast = if (switchingResort) null else current.forecast,
                    isLoadingForecast = switchingResort || current.forecast == null,
                    isRefreshing = forceRefresh,
                    hasLoadError = false,
                    selectedDayIndex = if (switchingResort) 0 else current.selectedDayIndex
                )
            }
            launchRegionalLiveFetch(
                resort = resort,
                switchingResort = switchingResort,
                forceRefresh = forceRefresh
            )

            // Instant Stale-While-Revalidate disk-cache emission before network wait
            val diskCached = snowForecastRepository.getCachedForecast(resort)
            if (diskCached != null) {
                val enrichedResort = resort.copy(
                    summitElevationMeters = resort.summitElevationMeters
                        ?: diskCached.summitElevationMeters
                )
                controlsFlow.update { current ->
                    val clampedIdx = current.selectedDayIndex
                        .coerceIn(0, (diskCached.days.lastIndex).coerceAtLeast(0))
                    current.copy(
                        selectedResort = enrichedResort,
                        forecast = diskCached,
                        isLoadingForecast = false,
                        isRefreshing = forceRefresh || diskCached.isStale,
                        hasLoadError = false,
                        selectedDayIndex = clampedIdx
                    )
                }
                if (!forceRefresh && !diskCached.isStale) {
                    return
                }
            }
        }

        val result = snowForecastRepository.getForecast(
            resort = resort,
            forceRefresh = forceRefresh || memCached?.isStale == true
        )
        result.fold(
            onSuccess = { loaded ->
                controlsFlow.update { current ->
                    val clampedIdx = current.selectedDayIndex
                        .coerceIn(0, (loaded.days.lastIndex).coerceAtLeast(0))
                    current.copy(
                        selectedResort = resort.copy(
                            summitElevationMeters = resort.summitElevationMeters
                                ?: loaded.summitElevationMeters
                        ),
                        forecast = loaded,
                        isLoadingForecast = false,
                        isRefreshing = false,
                        hasLoadError = false,
                        selectedDayIndex = clampedIdx
                    )
                }
            },
            onFailure = {
                controlsFlow.update { current ->
                    current.copy(
                        isLoadingForecast = false,
                        isRefreshing = false,
                        hasLoadError = current.forecast == null
                    )
                }
            }
        )
    }

    private fun launchRegionalLiveFetch(
        resort: FavoriteResort,
        switchingResort: Boolean,
        forceRefresh: Boolean
    ) {
        regionalLiveJob?.cancel()
        webcamRefreshJob?.cancel()
        val appLocale = UnitFormatter.activeAppLocale()
        val appLangTag = appLocale.toLanguageTag()

        regionalLiveJob = viewModelScope.launch(defaultDispatcher) {
            val matchedPreset = RegionalResortCatalog.findById(resort.id)
                ?: RegionalResortCatalog.matchPreset(
                    resortName = resort.name,
                    latitude = resort.latitude,
                    longitude = resort.longitude
                )
            val country = RegionalResortCatalog.resolveMountainCountry(
                preset = matchedPreset,
                latitude = resort.latitude,
                longitude = resort.longitude,
                countryCodeHint = resort.countryCode
            )

            if (matchedPreset == null && country == null) {
                regionalLiveFlow.value = RegionalLivePanelState()
                return@launch
            }

            val targetKey = matchedPreset?.id
                ?: String.format(
                    Locale.US,
                    "coord_%s_%.2f_%.2f",
                    country?.isoCode.orEmpty(),
                    resort.latitude,
                    resort.longitude
                )

            val memLiveSnap = matchedPreset?.liveFeedTarget?.let {
                resortLiveStatusRepository.peekMemoryLiveStatus(
                    resortName = matchedPreset.name,
                    latitude = matchedPreset.latitude,
                    longitude = matchedPreset.longitude
                )
            }
            val memWeather = country?.let { c ->
                regionalMountainDataCoordinator.peekCachedWeatherStations(
                    country = c,
                    preset = matchedPreset,
                    latitude = resort.latitude,
                    longitude = resort.longitude
                )
            }
            val memAvalanche = country?.let { c ->
                regionalMountainDataCoordinator.peekCachedAvalancheBulletin(
                    country = c,
                    preset = matchedPreset,
                    latitude = resort.latitude,
                    longitude = resort.longitude,
                    languageTag = appLangTag
                )
            }
            val memAlerts = if (country == ResortCountry.SK) {
                regionalMountainDataCoordinator.peekCachedSlovakiaWeatherAlerts(
                    presetId = matchedPreset?.id,
                    latitude = resort.latitude,
                    longitude = resort.longitude
                )
            } else {
                null
            }

            regionalLiveFlow.update { previous ->
                val keepExisting = !switchingResort && previous.targetKey == targetKey
                if (keepExisting) {
                    previous.copy(
                        liveStatusSnapshot = previous.liveStatusSnapshot ?: memLiveSnap,
                        weatherResult = previous.weatherResult ?: memWeather,
                        avalancheResult = previous.avalancheResult ?: memAvalanche,
                        shmuAlertsSnapshot = previous.shmuAlertsSnapshot ?: memAlerts,
                        isLoadingWebcams = matchedPreset?.webcams?.isNotEmpty() == true &&
                            previous.webcamBitmaps.isEmpty()
                    )
                } else {
                    RegionalLivePanelState(
                        targetKey = targetKey,
                        country = country,
                        matchedPreset = matchedPreset,
                        liveStatusSnapshot = memLiveSnap,
                        weatherResult = memWeather,
                        shmuAlertsSnapshot = memAlerts,
                        avalancheResult = memAvalanche,
                        isLoadingWebcams = matchedPreset?.webcams?.isNotEmpty() == true
                    )
                }
            }

            val prefs = runCatching { userPreferencesRepository.userPreferences.first() }.getOrNull()
            val allowLiveFacilities = forceRefresh || prefs == null || prefs.showLiftStatus || prefs.showPisteStatus
            val allowWeather = forceRefresh || prefs == null || prefs.showWeatherInfo
            val allowAvalanche = forceRefresh || prefs == null || prefs.showAvalancheInfo

            // 1. Built-in live lifts/slopes/snow/wait status (cache-first Stale-While-Revalidate)
            if (matchedPreset?.liveFeedTarget != null && allowLiveFacilities) {
                launch {
                    val cachedSnap = memLiveSnap ?: runCatching {
                        resortLiveStatusRepository.getCachedLiveStatus(
                            resortName = matchedPreset.name,
                            latitude = matchedPreset.latitude,
                            longitude = matchedPreset.longitude,
                            publishToMapOverlay = false
                        )
                    }.getOrNull()
                    if (cachedSnap != null) {
                        regionalLiveFlow.update { current ->
                            if (current.targetKey == targetKey) {
                                current.copy(liveStatusSnapshot = cachedSnap)
                            } else {
                                current
                            }
                        }
                        if (!forceRefresh && !cachedSnap.isStaleFromCache) {
                            return@launch
                        }
                    }
                    val liveSnap = runCatching {
                        resortLiveStatusRepository.getLiveStatus(
                            resortName = matchedPreset.name,
                            latitude = matchedPreset.latitude,
                            longitude = matchedPreset.longitude,
                            forceRefresh = forceRefresh || cachedSnap?.isStaleFromCache == true,
                            publishToMapOverlay = false
                        )
                    }.getOrNull()
                    if (liveSnap != null) {
                        regionalLiveFlow.update { current ->
                            if (current.targetKey == targetKey) current.copy(liveStatusSnapshot = liveSnap) else current
                        }
                    }
                }
            }

            // 2. Country-routed real-time mountain weather stations + EAWS avalanche bulletin
            if (country != null) {
                if (allowWeather) {
                    launch {
                        val weatherResult = regionalMountainDataCoordinator.getWeatherStations(
                            country = country,
                            preset = matchedPreset,
                            latitude = resort.latitude,
                            longitude = resort.longitude,
                            forceRefresh = forceRefresh
                        )
                        if (weatherResult != null) {
                            regionalLiveFlow.update { current ->
                                if (current.targetKey == targetKey) current.copy(weatherResult = weatherResult) else current
                            }
                        }
                    }
                }
                if (allowAvalanche) {
                    launch {
                        val avalancheResult = regionalMountainDataCoordinator.getAvalancheBulletin(
                            country = country,
                            preset = matchedPreset,
                            latitude = resort.latitude,
                            longitude = resort.longitude,
                            languageTag = appLangTag,
                            forceRefresh = forceRefresh
                        )
                        if (avalancheResult != null) {
                            regionalLiveFlow.update { current ->
                                if (current.targetKey == targetKey) current.copy(avalancheResult = avalancheResult) else current
                            }
                        }
                    }
                }
                if (country == ResortCountry.SK && allowWeather) {
                    launch {
                        val shmuAlerts = regionalMountainDataCoordinator.getSlovakiaWeatherAlerts(
                            presetId = matchedPreset?.id,
                            latitude = resort.latitude,
                            longitude = resort.longitude,
                            forceRefresh = forceRefresh
                        )
                        regionalLiveFlow.update { current ->
                            if (current.targetKey == targetKey) current.copy(shmuAlertsSnapshot = shmuAlerts) else current
                        }
                    }
                }
            }

            // 3. Live webcam previews (emit memory/disk cached bitmaps immediately, revalidate stale)
            if (matchedPreset != null && matchedPreset.webcams.isNotEmpty()) {
                launch {
                    if (!forceRefresh) {
                        val (cachedBitmaps, hasMissingOrStale) = loadCachedWebcamsForPreset(matchedPreset)
                        if (cachedBitmaps.values.any { it != null }) {
                            regionalLiveFlow.update { current ->
                                if (current.targetKey == targetKey && current.matchedPreset?.id == matchedPreset.id) {
                                    current.copy(
                                        webcamBitmaps = cachedBitmaps,
                                        isLoadingWebcams = false
                                    )
                                } else {
                                    current
                                }
                            }
                        }
                        if (!hasMissingOrStale) {
                            return@launch
                        }
                    }
                    val bitmaps = loadWebcamsForPreset(matchedPreset, forceRefresh = forceRefresh)
                    regionalLiveFlow.update { current ->
                        if (current.targetKey == targetKey && current.matchedPreset?.id == matchedPreset.id) {
                            current.copy(webcamBitmaps = bitmaps, isLoadingWebcams = false)
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    private suspend fun loadCachedWebcamsForPreset(
        preset: RegionalSkiResortPreset
    ): Pair<Map<String, Bitmap?>, Boolean> = coroutineScope {
        val entries = preset.webcams.map { cam ->
            async {
                cam.id to webcamPreviewRepository.getCachedPreviewBitmap(cam)
            }
        }.awaitAll()
        val bitmaps = LinkedHashMap<String, Bitmap?>(entries.size)
        var anyMissingOrStale = false
        for ((id, cachedPair) in entries) {
            if (cachedPair == null) {
                bitmaps[id] = null
                anyMissingOrStale = true
            } else {
                bitmaps[id] = cachedPair.first
                if (cachedPair.second) anyMissingOrStale = true
            }
        }
        bitmaps to anyMissingOrStale
    }

    private suspend fun loadWebcamsForPreset(
        preset: RegionalSkiResortPreset,
        forceRefresh: Boolean
    ): Map<String, Bitmap?> = coroutineScope {
        preset.webcams.map { cam ->
            async {
                cam.id to webcamPreviewRepository.loadPreviewBitmap(cam, forceRefresh = forceRefresh)
            }
        }.awaitAll().toMap()
    }

    private fun syncSelectedResortMetadata(available: List<FavoriteResort>) {
        val currentSelected = controlsFlow.value.selectedResort ?: return
        if (currentSelected.source == ResortSource.CURRENT_LOCATION) return
        val matching = available.firstOrNull {
            it.id == currentSelected.id || SnowForecastRepository.areSameResort(it, currentSelected)
        } ?: return
        if (matching.isPinned != currentSelected.isPinned ||
            matching.summitElevationMeters != currentSelected.summitElevationMeters
        ) {
            controlsFlow.update { state ->
                state.copy(
                    selectedResort = currentSelected.copy(
                        id = matching.id,
                        isPinned = matching.isPinned,
                        source = matching.source,
                        summitElevationMeters = matching.summitElevationMeters
                            ?: currentSelected.summitElevationMeters,
                        baseElevationMeters = matching.baseElevationMeters
                            ?: currentSelected.baseElevationMeters
                    )
                )
            }
        }
    }

    private fun buildUiState(
        availableResorts: List<FavoriteResort>,
        controls: ForecastScreenControls,
        search: SearchSheetControls,
        regionalLive: RegionalLivePanelState,
        prefs: app.pistelab.android.domain.model.UserPreferences,
        liveStatusPrefs: LiveStatusPreferences
    ): SnowForecastUiState {
        val measurementSystem = prefs.measurementSystem
        val locale = UnitFormatter.activeAppLocale()
        val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)

        val selected = controls.selectedResort
        val isGpsSelected = selected?.source == ResortSource.CURRENT_LOCATION

        val localePresetOrder = RegionalResortCatalog.localePresetOrderIndex(locale.toLanguageTag())

        val pinnedPresetIdSet = liveStatusPrefs.pinnedPresetIds.toSet()
        val pinnedOrderMap = liveStatusPrefs.pinnedPresetIds
            .withIndex()
            .associate { it.value to it.index }
        val recentOrderMap = liveStatusPrefs.recentPresetIds
            .withIndex()
            .associate { it.value to it.index }

        val localQuery = controls.localSearchQuery.trim()
        val isLocalSearching = localQuery.length >= 2

        val chips = buildList {
            val transient = controls.transientResort
            val mergedResorts = if (transient != null &&
                availableResorts.none {
                    it.id == transient.id || SnowForecastRepository.areSameResort(it, transient)
                }
            ) {
                listOf(transient) + availableResorts
            } else {
                availableResorts
            }

            val candidateResorts = if (isLocalSearching) {
                val availableById = mergedResorts.associateBy { it.id }
                val catalogMatches = RegionalResortCatalog.searchPresets(
                    query = localQuery,
                    countryFilter = null
                ).map { preset ->
                    availableById[preset.id] ?: preset.toFavoriteResort()
                }
                val catalogMatchIds = catalogMatches.mapTo(HashSet()) { it.id }
                val normQuery = RegionalResortCatalog.normalize(localQuery)
                val extraMatches = mergedResorts.filter { resort ->
                    resort.id !in catalogMatchIds &&
                        RegionalResortCatalog.normalize(resort.name).contains(normQuery)
                }
                val allMatches = catalogMatches + extraMatches
                val pinnedMatches = allMatches
                    .filter { it.isPinned || it.id in pinnedPresetIdSet }
                    .sortedBy { pinnedOrderMap[it.id] ?: Int.MAX_VALUE }
                val pinnedMatchIds = pinnedMatches.mapTo(HashSet()) { it.id }
                val recentMatches = allMatches
                    .filter { it.id !in pinnedMatchIds && it.id in recentOrderMap }
                    .sortedBy { recentOrderMap[it.id] ?: Int.MAX_VALUE }
                val prioritizedIds = pinnedMatchIds + recentMatches.map { it.id }
                val remainingMatches = allMatches.filterNot { it.id in prioritizedIds }
                pinnedMatches + recentMatches + remainingMatches
            } else {
                val (presetEntries, nonPresetEntries) = mergedResorts.partition {
                    it.source == ResortSource.PRESET
                }
                val orderedPresets = presetEntries.sortedBy { localePresetOrder[it.id] ?: Int.MAX_VALUE }
                val combinedOrdered = nonPresetEntries + orderedPresets

                val countryFilter = controls.selectedCountryFilter
                val filteredResorts = if (countryFilter == null) {
                    combinedOrdered
                } else {
                    combinedOrdered.filter { resort ->
                        val resortCountry = ResortCountry.fromIsoCode(resort.countryCode)
                            ?: RegionalResortCatalog.findById(resort.id)?.country
                            ?: RegionalResortCatalog.matchPreset(
                                resortName = resort.name,
                                latitude = resort.latitude,
                                longitude = resort.longitude
                            )?.country
                        resortCountry == countryFilter
                    }
                }

                val pinnedEntries = filteredResorts
                    .filter { it.isPinned || it.id in pinnedPresetIdSet }
                    .sortedBy { pinnedOrderMap[it.id] ?: Int.MAX_VALUE }
                val pinnedEntryIds = pinnedEntries.mapTo(HashSet()) { it.id }
                val recentEntries = filteredResorts
                    .filter { it.id !in pinnedEntryIds && it.id in recentOrderMap }
                    .sortedBy { recentOrderMap[it.id] ?: Int.MAX_VALUE }
                val prioritizedIds = pinnedEntryIds + recentEntries.map { it.id }
                val remainingEntries = filteredResorts.filterNot { it.id in prioritizedIds }
                pinnedEntries + recentEntries + remainingEntries
            }

            candidateResorts.forEach { resort ->
                val effectivePinned = resort.isPinned || resort.id in pinnedPresetIdSet
                add(
                    ResortChipUi(
                        resort = resort.copy(isPinned = effectivePinned),
                        label = UiText.DynamicString(resort.name),
                        isSelected = !isGpsSelected && selected?.id == resort.id,
                        isPinned = effectivePinned,
                        isCurrentLocation = false
                    )
                )
            }
        }

        val hasPrioritizedResorts = !isLocalSearching && chips.any {
            it.isPinned || it.resort.id in recentOrderMap
        }

        val forecast = controls.forecast
        val heroUi = if (forecast != null && selected != null) {
            val effectiveSelected = if (selected.id in pinnedPresetIdSet && !selected.isPinned) {
                selected.copy(isPinned = true)
            } else {
                selected
            }
            buildHeroUi(
                selectedResort = effectiveSelected,
                forecast = forecast,
                measurementSystem = measurementSystem,
                resolvedSystem = resolvedSystem,
                locale = locale
            )
        } else {
            null
        }

        val zoneId = forecast?.timezoneId?.let { tz ->
            runCatching { ZoneId.of(tz) }.getOrNull()
        } ?: ZoneId.systemDefault()
        val todayLocal = LocalDate.now(zoneId)

        val chartUi = forecast?.takeIf { it.days.isNotEmpty() }?.let { loaded ->
            buildChartUi(
                forecast = loaded,
                selectedDayIndex = controls.selectedDayIndex,
                todayLocal = todayLocal,
                measurementSystem = measurementSystem,
                resolvedSystem = resolvedSystem,
                locale = locale
            )
        }

        val dayItemsUi = forecast?.days?.mapIndexed { idx, day ->
            buildDayItemUi(
                index = idx,
                day = day,
                isSelected = idx == controls.selectedDayIndex,
                todayLocal = todayLocal,
                measurementSystem = measurementSystem,
                resolvedSystem = resolvedSystem,
                locale = locale
            )
        }.orEmpty()

        val pinnedResortsOnly = availableResorts.filter { it.isPinned }
        val pinnedIds = pinnedResortsOnly.mapTo(HashSet()) { it.id }
        val searchResultsUi = search.rawResults.map { item ->
            val isPinnedNow = item.id in pinnedIds || pinnedResortsOnly.any { existing ->
                SnowForecastRepository.areSameResort(existing, item)
            }
            val elevationFormatted = item.summitElevationMeters?.let { elev ->
                UnitFormatter.formatAltitude(elev.toDouble(), measurementSystem, locale)
            }
            ResortSearchResultUi(
                resort = item.copy(isPinned = isPinnedNow),
                subtitle = item.adminRegion ?: item.countryCode,
                elevation = elevationFormatted,
                isPinned = isPinnedNow
            )
        }

        val slovakLiveStatusUi = regionalLive.liveStatusSnapshot?.let {
            SlovakiaLiveUiMappers.mapLiveStatusSummary(it, measurementSystem, locale)
        }
        val shmuAlertsUi = regionalLive.shmuAlertsSnapshot?.let {
            SlovakiaLiveUiMappers.mapShmuAlerts(it)
        }
        val stationsCardUi = regionalLive.weatherResult?.let {
            SlovakiaLiveUiMappers.mapRegionalStations(it, measurementSystem, locale)
        }
        val avalancheCardUi = regionalLive.avalancheResult?.let {
            SlovakiaLiveUiMappers.mapRegionalAvalanche(it, measurementSystem, locale)
        }
        val presetWebcams = regionalLive.matchedPreset?.webcams.orEmpty()
        val webcamsUi = presetWebcams.takeIf { it.isNotEmpty() }?.let { cams ->
            SlovakiaLiveUiMappers.mapWebcams(
                webcams = cams,
                bitmapsById = regionalLive.webcamBitmaps,
                isLoading = regionalLive.isLoadingWebcams,
                measurementSystem = measurementSystem,
                locale = locale
            )
        }.orEmpty()
        val webcamAttributionUi = SlovakiaLiveUiMappers.resolveWebcamAttribution(presetWebcams)

        return SnowForecastUiState(
            selectedCountryFilter = controls.selectedCountryFilter,
            localSearchQuery = controls.localSearchQuery,
            hasPrioritizedResorts = hasPrioritizedResorts,
            resortChips = chips,
            selectedResortId = selected?.id,
            selectedResort = selected,
            isCurrentLocationSelected = isGpsSelected,
            isLoadingForecast = controls.isLoadingForecast,
            isRefreshing = controls.isRefreshing,
            isLocatingGps = controls.isLocatingGps,
            hasLoadError = controls.hasLoadError,
            hero = heroUi,
            slovakLiveStatus = slovakLiveStatusUi.takeIf { prefs.showLiftStatus || prefs.showPisteStatus },
            shmuAlerts = shmuAlertsUi.takeIf { prefs.showWeatherInfo },
            shmuStations = stationsCardUi.takeIf { prefs.showWeatherInfo },
            hzsAvalanche = avalancheCardUi.takeIf { prefs.showAvalancheInfo },
            webcams = webcamsUi,
            webcamAttribution = webcamAttributionUi,
            chart = chartUi.takeIf { prefs.showWeatherInfo },
            days = if (prefs.showWeatherInfo) dayItemsUi else emptyList(),
            isSearchSheetOpen = search.isOpen,
            searchQuery = search.query,
            isSearchingResorts = search.isSearching,
            hasSearchError = search.hasError,
            searchResults = searchResultsUi,
            showWeatherInfo = prefs.showWeatherInfo,
            showAvalancheInfo = prefs.showAvalancheInfo,
            showLiftStatus = prefs.showLiftStatus,
            showPisteStatus = prefs.showPisteStatus
        )
    }

    private fun buildHeroUi(
        selectedResort: FavoriteResort,
        forecast: ResortSnowForecast,
        measurementSystem: MeasurementSystem,
        resolvedSystem: ResolvedMeasurementSystem,
        locale: Locale
    ): ForecastHeroUi {
        val firstDay = forecast.days.firstOrNull()
        val summitElevM = forecast.summitElevationMeters ?: selectedResort.summitElevationMeters
        val summitText = summitElevM?.takeIf { it > 0 }?.let { elev ->
            val formatted = UnitFormatter.formatAltitude(elev.toDouble(), measurementSystem, locale)
            UiText.StringResource(
                R.string.snow_forecast_summit_badge,
                listOf(formatted.toUiText())
            )
        }

        val freezingAvgM = firstDay?.freezingLevelDayAvgMeters
        val freezingTier = classifyFreezingVsSummit(
            freezingLevelMeters = freezingAvgM,
            summitElevationMeters = summitElevM
        )
        val freezingProgress = computeFreezingGaugeProgress(
            freezingLevelMeters = freezingAvgM,
            summitElevationMeters = summitElevM
        )

        val hasPowderAlert = SnowForecastCalculator.isPowderAlert(
            overnightSnowfallCm = forecast.nextOvernightSnowfallCm,
            totalSnowfallCm = forecast.next24hSnowfallCm
        ) || forecast.days.take(3).any { it.isPowderAlert }

        val resortNameText = if (selectedResort.source == ResortSource.CURRENT_LOCATION) {
            UiText.StringResource(R.string.snow_forecast_current_location)
        } else {
            UiText.DynamicString(selectedResort.name)
        }

        return ForecastHeroUi(
            resort = selectedResort,
            resortName = resortNameText,
            countryCode = selectedResort.countryCode,
            canPin = selectedResort.source != ResortSource.CURRENT_LOCATION,
            isPinned = selectedResort.isPinned,
            summitElevationText = summitText,
            isStale = forecast.isStale,
            updatedAtEpochMs = forecast.fetchedAtEpochMs,
            hasPowderAlert = hasPowderAlert,
            next24hSnowfall = UnitFormatter.formatSnowfall(
                forecast.next24hSnowfallCm,
                resolvedSystem,
                locale
            ),
            todayOvernightSnowfall = UnitFormatter.formatSnowfall(
                firstDay?.overnightSnowfallCm ?: 0.0,
                resolvedSystem,
                locale
            ),
            todayDaytimeSnowfall = UnitFormatter.formatSnowfall(
                firstDay?.daytimeSnowfallCm ?: 0.0,
                resolvedSystem,
                locale
            ),
            nextOvernightSnowfall = UnitFormatter.formatSnowfall(
                forecast.nextOvernightSnowfallCm,
                resolvedSystem,
                locale
            ),
            next72hSnowfall = UnitFormatter.formatSnowfall(
                forecast.next72hSnowfallCm,
                resolvedSystem,
                locale
            ),
            total10DaySnowfall = UnitFormatter.formatSnowfall(
                forecast.total10DaySnowfallCm,
                resolvedSystem,
                locale
            ),
            snowDepth = firstDay?.snowDepthCm?.let { depthCm ->
                UnitFormatter.formatSnowDepth(depthCm, resolvedSystem, locale)
            },
            freezingLevelAvg = freezingAvgM?.let { fl ->
                UnitFormatter.formatAltitude(fl, measurementSystem, locale)
            },
            freezingLevelIndicatorProgress = freezingProgress,
            freezingSummitTier = freezingTier,
            summitWindMax = UnitFormatter.formatLiveSpeed(
                (firstDay?.summitWindMaxMps ?: 0.0).toFloat(),
                measurementSystem,
                locale
            ),
            summitGustMax = UnitFormatter.formatLiveSpeed(
                (firstDay?.summitGustMaxMps ?: 0.0).toFloat(),
                measurementSystem,
                locale
            ),
            windRiskTier = firstDay?.windRiskTier ?: WindRiskTier.CALM
        )
    }

    private fun buildChartUi(
        forecast: ResortSnowForecast,
        selectedDayIndex: Int,
        todayLocal: LocalDate,
        measurementSystem: MeasurementSystem,
        resolvedSystem: ResolvedMeasurementSystem,
        locale: Locale
    ): SnowForecastChartUi {
        val chartDays = forecast.days.mapIndexed { idx, day ->
            val parsedDate = runCatching { LocalDate.parse(day.dateIso) }.getOrNull()
            val shortLabel = parsedDate?.dayOfWeek?.getDisplayName(TextStyle.SHORT, locale)
                ?.take(3)
                ?: day.dateIso.takeLast(2)
            val fullLabel = formatDayHeading(parsedDate, todayLocal, day.dateIso, locale)

            val overnightDisp = UnitFormatter.cmToDisplaySnowfall(day.overnightSnowfallCm, resolvedSystem).toFloat()
            val daytimeDisp = UnitFormatter.cmToDisplaySnowfall(day.daytimeSnowfallCm, resolvedSystem).toFloat()
            val totalDisp = overnightDisp + daytimeDisp
            val compactLabel = if (totalDisp >= 0.45f) {
                UnitFormatter.formatSnowfall(day.totalSnowfallCm, resolvedSystem, locale).numericText
            } else {
                ""
            }

            SnowChartDayUi(
                dayIndex = idx,
                dateIso = day.dateIso,
                shortDayLabel = shortLabel,
                fullDayLabel = fullLabel,
                overnightDisplay = overnightDisp,
                daytimeDisplay = daytimeDisp,
                totalDisplay = totalDisp,
                totalCompactLabel = compactLabel,
                overnightFormatted = UnitFormatter.formatSnowfall(
                    day.overnightSnowfallCm,
                    resolvedSystem,
                    locale
                ),
                daytimeFormatted = UnitFormatter.formatSnowfall(
                    day.daytimeSnowfallCm,
                    resolvedSystem,
                    locale
                ),
                freezingLevelMeters = day.freezingLevelDayAvgMeters?.toFloat(),
                freezingLevelFormatted = day.freezingLevelDayAvgMeters?.let { fl ->
                    UnitFormatter.formatAltitude(fl, measurementSystem, locale)
                },
                isPowderAlert = day.isPowderAlert
            )
        }

        val maxSnowCm = forecast.days.maxOfOrNull { it.totalSnowfallCm } ?: 0.0
        val maxSnowDisp = chartDays.maxOfOrNull { it.totalDisplay }?.coerceAtLeast(1f) ?: 1f

        val validFreezing = chartDays.mapNotNull { it.freezingLevelMeters }
        val summitM = forecast.summitElevationMeters?.takeIf { it > 0 }?.toFloat()
        val minFreezing = validFreezing.minOrNull()
        val maxFreezing = validFreezing.maxOrNull()

        return SnowForecastChartUi(
            days = chartDays,
            maxSnowDisplay = maxSnowDisp,
            maxSnowFormatted = UnitFormatter.formatSnowfall(maxSnowCm, resolvedSystem, locale),
            summitElevationMeters = summitM,
            summitElevationFormatted = summitM?.let {
                UnitFormatter.formatAltitude(it.toDouble(), measurementSystem, locale)
            },
            minFreezingMeters = minFreezing,
            maxFreezingMeters = maxFreezing,
            minFreezingFormatted = minFreezing?.let {
                UnitFormatter.formatAltitude(it.toDouble(), measurementSystem, locale)
            },
            maxFreezingFormatted = maxFreezing?.let {
                UnitFormatter.formatAltitude(it.toDouble(), measurementSystem, locale)
            },
            selectedDayIndex = selectedDayIndex.coerceIn(0, (chartDays.lastIndex).coerceAtLeast(0))
        )
    }

    private fun buildDayItemUi(
        index: Int,
        day: SnowForecastDay,
        isSelected: Boolean,
        todayLocal: LocalDate,
        measurementSystem: MeasurementSystem,
        resolvedSystem: ResolvedMeasurementSystem,
        locale: Locale
    ): SnowForecastDayItemUi {
        val parsedDate = runCatching { LocalDate.parse(day.dateIso) }.getOrNull()
        return SnowForecastDayItemUi(
            dayIndex = index,
            dateIso = day.dateIso,
            dateLabel = formatDayHeading(parsedDate, todayLocal, day.dateIso, locale),
            weatherCode = day.weatherCode,
            overnightSnowfall = UnitFormatter.formatSnowfall(
                day.overnightSnowfallCm,
                resolvedSystem,
                locale
            ),
            daytimeSnowfall = UnitFormatter.formatSnowfall(
                day.daytimeSnowfallCm,
                resolvedSystem,
                locale
            ),
            totalSnowfall = UnitFormatter.formatSnowfall(
                day.totalSnowfallCm,
                resolvedSystem,
                locale
            ),
            hasSnowfall = day.totalSnowfallCm >= 0.1,
            snowDepth = day.snowDepthCm?.let { depth ->
                UnitFormatter.formatSnowDepth(depth, resolvedSystem, locale)
            },
            tempMin = day.tempMinC?.let { t ->
                UnitFormatter.formatTemperature(t.toFloat(), measurementSystem, locale)
            },
            tempMax = day.tempMaxC?.let { t ->
                UnitFormatter.formatTemperature(t.toFloat(), measurementSystem, locale)
            },
            freezingLevelAvg = day.freezingLevelDayAvgMeters?.let { fl ->
                UnitFormatter.formatAltitude(fl, measurementSystem, locale)
            },
            windMax = UnitFormatter.formatLiveSpeed(
                day.summitWindMaxMps.toFloat(),
                measurementSystem,
                locale
            ),
            gustMax = UnitFormatter.formatLiveSpeed(
                day.summitGustMaxMps.toFloat(),
                measurementSystem,
                locale
            ),
            precipProbabilityPct = day.precipProbabilityPct,
            windRiskTier = day.windRiskTier,
            isPowderAlert = day.isPowderAlert,
            isSelected = isSelected
        )
    }

    private fun formatDayHeading(
        date: LocalDate?,
        todayLocal: LocalDate,
        fallbackIso: String,
        locale: Locale
    ): UiText {
        if (date == null) return UiText.DynamicString(fallbackIso)
        return when (date) {
            todayLocal -> UiText.StringResource(R.string.snow_forecast_today)
            todayLocal.plusDays(1) -> UiText.StringResource(R.string.snow_forecast_tomorrow)
            else -> {
                val isUs = locale.country.equals("US", ignoreCase = true)
                val formatter = cachedDayHeadingFormatters.computeIfAbsent("${locale.toLanguageTag()}|$isUs") {
                    DateTimeFormatter.ofPattern(if (isUs) "EEE, MMM d" else "EEE, d MMM", locale)
                }
                val formatted = date.format(formatter)
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                UiText.DynamicString(formatted)
            }
        }
    }

    private fun classifyFreezingVsSummit(
        freezingLevelMeters: Double?,
        summitElevationMeters: Int?
    ): FreezingSummitTier {
        if (freezingLevelMeters == null || summitElevationMeters == null || summitElevationMeters <= 0) {
            return FreezingSummitTier.UNKNOWN
        }
        val delta = freezingLevelMeters - summitElevationMeters.toDouble()
        return when {
            delta <= -FREEZING_MARGIN_METERS -> FreezingSummitTier.DRY_SNOW
            delta <= FREEZING_MARGIN_METERS -> FreezingSummitTier.MARGINAL
            else -> FreezingSummitTier.ABOVE_FREEZING
        }
    }

    /**
     * Maps `(freezingLevel - summit)` across `[-1000 m, +1000 m]` into `0f..1f` so `0.5f` marks the
     * exact summit elevation on the visual freezing-level bar.
     */
    private fun computeFreezingGaugeProgress(
        freezingLevelMeters: Double?,
        summitElevationMeters: Int?
    ): Float? {
        if (freezingLevelMeters == null || summitElevationMeters == null || summitElevationMeters <= 0) {
            return null
        }
        val delta = freezingLevelMeters - summitElevationMeters.toDouble()
        return ((delta + FREEZING_GAUGE_HALF_SPAN_METERS) / (2.0 * FREEZING_GAUGE_HALF_SPAN_METERS))
            .toFloat()
            .coerceIn(0.04f, 0.96f)
    }

    companion object {
        private const val CURRENT_LOCATION_ID = "current_gps_location"
        private const val SEARCH_DEBOUNCE_MS = 350L
        private const val FREEZING_MARGIN_METERS = 200.0
        private const val FREEZING_GAUGE_HALF_SPAN_METERS = 1_000.0
        private val cachedDayHeadingFormatters = java.util.concurrent.ConcurrentHashMap<String, DateTimeFormatter>()
    }
}
