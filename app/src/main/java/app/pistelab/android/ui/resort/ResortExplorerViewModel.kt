package app.pistelab.android.ui.resort

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.osm.ResortExplorerLoadResult
import app.pistelab.android.data.remote.osm.ResortExplorerRepository
import app.pistelab.android.data.remote.regional.RegionalMountainDataCoordinator
import app.pistelab.android.data.remote.slovakia.WebcamPreviewRepository
import app.pistelab.android.data.remote.status.ResortLiveStatusRepository
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.RegionalSkiResortPreset
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.resort.ResortCompletionFilter
import app.pistelab.android.domain.resort.ResortExplorerTab
import app.pistelab.android.domain.season.GeoCentroid
import app.pistelab.android.domain.season.SkiSeasonKey
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.slovakia.HzsAvalancheCardUi
import app.pistelab.android.ui.slovakia.ShmuStationsCardUi
import app.pistelab.android.ui.slovakia.SlovakLiveStatusCardUi
import app.pistelab.android.ui.slovakia.SlovakiaLiveUiMappers
import app.pistelab.android.ui.slovakia.WebcamItemUi
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ResortExplorerEvent {
    data class ShowSnackbar(val message: UiText) : ResortExplorerEvent
}

@Immutable
data class ResortScopeOptionUi(
    val season: SkiSeasonKey?, // null = All-Time
    val label: UiText,
    val isSelected: Boolean
)

@Immutable
data class DifficultyCompletionBarUi(
    val rawDifficulty: String,
    val visualSpec: PisteVisualSpec,
    val completedCount: Int,
    val totalCount: Int,
    val progress: Float
)

@Immutable
data class ResortPisteRowUi(
    val key: String,
    val title: UiText,
    val refBadge: String?,
    val visualSpec: PisteVisualSpec,
    val lengthText: UiText?,
    val isCompleted: Boolean,
    val runCountText: UiText?,
    val bestSpeedText: UiText?,
    val lastSkiedText: UiText?,
    val focusCoordinate: Pair<Double, Double>?
)

@Immutable
data class ResortLiftRowUi(
    val key: String,
    val title: UiText,
    val refBadge: String?,
    val liftTypeLabel: UiText,
    val lengthText: UiText?,
    val isCompleted: Boolean,
    val rideCountText: UiText?,
    val lastRiddenText: UiText?,
    val focusCoordinate: Pair<Double, Double>?
)

@Immutable
data class ResortExplorerUiState(
    val resortName: String = "",
    val activePresetId: String? = null,
    val selectedCountryFilter: ResortCountry? = null,
    val regionalPresets: List<RegionalSkiResortPreset> = emptyList(),
    val resolvedCentroid: GeoCentroid? = null,
    val isLoading: Boolean = true,
    val isRefreshingOsm: Boolean = false,
    val hasOsmData: Boolean = false,
    val slovakLiveStatus: SlovakLiveStatusCardUi? = null,
    val shmuStations: ShmuStationsCardUi? = null,
    val hzsAvalanche: HzsAvalancheCardUi? = null,
    val webcams: List<WebcamItemUi> = emptyList(),
    val webcamAttribution: UiText? = null,
    val scopeOptions: List<ResortScopeOptionUi> = emptyList(),
    val selectedSeason: SkiSeasonKey? = null,
    val heroSummaryText: UiText? = null,
    val completedPistesCount: Int = 0,
    val totalPistesCount: Int = 0,
    val pisteCompletionPct: Int = 0,
    val pisteCompletionFraction: Float = 0f,
    val completedLiftsCount: Int = 0,
    val totalLiftsCount: Int = 0,
    val liftCompletionPct: Int = 0,
    val completedDistance: FormattedQuantity? = null,
    val totalDistance: FormattedQuantity? = null,
    val difficultyBars: List<DifficultyCompletionBarUi> = emptyList(),
    val selectedTab: ResortExplorerTab = ResortExplorerTab.PISTES,
    val selectedFilter: ResortCompletionFilter = ResortCompletionFilter.ALL,
    val allPistes: List<ResortPisteRowUi> = emptyList(),
    val allLifts: List<ResortLiftRowUi> = emptyList(),
    val visiblePistes: List<ResortPisteRowUi> = filterPisteRows(allPistes, selectedFilter),
    val visibleLifts: List<ResortLiftRowUi> = filterLiftRows(allLifts, selectedFilter),
    val completedPisteFeatureIds: Set<String> = emptySet(),
    val completionPisteFeatures: List<OsmFeature> = emptyList(),
    val mapBoundsCoordinates: List<GeoCoordinate> = emptyList()
) {
    companion object {
        internal fun filterPisteRows(
            allPistes: List<ResortPisteRowUi>,
            filter: ResortCompletionFilter
        ): List<ResortPisteRowUi> = when (filter) {
            ResortCompletionFilter.ALL -> allPistes
            ResortCompletionFilter.UNSKIED -> allPistes.filter { !it.isCompleted }
            ResortCompletionFilter.COMPLETED -> allPistes.filter { it.isCompleted }
        }

        internal fun filterLiftRows(
            allLifts: List<ResortLiftRowUi>,
            filter: ResortCompletionFilter
        ): List<ResortLiftRowUi> = when (filter) {
            ResortCompletionFilter.ALL -> allLifts
            ResortCompletionFilter.UNSKIED -> allLifts.filter { !it.isCompleted }
            ResortCompletionFilter.COMPLETED -> allLifts.filter { it.isCompleted }
        }
    }
}

@HiltViewModel
class ResortExplorerViewModel @Inject constructor(
    private val resortExplorerRepository: ResortExplorerRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val resortLiveStatusRepository: ResortLiveStatusRepository,
    private val regionalMountainDataCoordinator: RegionalMountainDataCoordinator,
    private val webcamPreviewRepository: WebcamPreviewRepository,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(ResortExplorerUiState())
    val uiState: StateFlow<ResortExplorerUiState> = _uiState.asStateFlow()

    private val eventChannel = Channel<ResortExplorerEvent>(capacity = Channel.BUFFERED)
    val events: Flow<ResortExplorerEvent> = eventChannel.receiveAsFlow()

    @Volatile
    private var initializedRequestSignature: String? = null
    @Volatile
    private var initializedKey: String? = null
    @Volatile
    private var activeResortName: String = ""
    @Volatile
    private var explicitCentroid: GeoCentroid? = null
    @Volatile
    private var activeSeason: SkiSeasonKey? = null
    private var initJob: Job? = null
    private var dataLoadJob: Job? = null
    private var regionalLiveJob: Job? = null
    private var webcamRefreshJob: Job? = null

    fun initialize(
        resortName: String,
        latitude: Double? = null,
        longitude: Double? = null
    ) {
        val rawName = resortName.trim()
        val candidateCentroid = if (latitude != null && longitude != null) {
            GeoCentroid(latitude, longitude).takeIf { it.isValid() }
        } else {
            null
        }
        val reqSig = "$rawName|${candidateCentroid?.latitude}|${candidateCentroid?.longitude}"
        if (initializedRequestSignature == reqSig) return
        initializedRequestSignature = reqSig

        if (rawName.isNotEmpty()) {
            _uiState.update { current ->
                if (current.resortName.isEmpty()) current.copy(resortName = rawName) else current
            }
        }

        initJob?.cancel()
        initJob = viewModelScope.launch(defaultDispatcher) {
            val langTag = UnitFormatter.activeAppLocale().toLanguageTag()
            val orderedPresets = RegionalResortCatalog.orderedPresetsForLocale(
                languageTag = langTag,
                countryFilter = _uiState.value.selectedCountryFilter
            )
            val fallbackPreset = if (rawName.isEmpty() && candidateCentroid == null) {
                orderedPresets.firstOrNull() ?: RegionalResortCatalog.ALL_PRESETS.first()
            } else {
                RegionalResortCatalog.matchPreset(
                    resortName = rawName,
                    latitude = candidateCentroid?.latitude,
                    longitude = candidateCentroid?.longitude
                )
            }
            val cleanName = rawName.ifBlank { fallbackPreset?.name.orEmpty() }
            val effectiveCentroid = candidateCentroid
                ?: fallbackPreset?.let { GeoCentroid(it.latitude, it.longitude) }

            val key = "$cleanName|${effectiveCentroid?.latitude}|${effectiveCentroid?.longitude}"
            if (initializedKey == key) {
                if (_uiState.value.regionalPresets.isEmpty()) {
                    _uiState.update { it.copy(regionalPresets = orderedPresets) }
                }
                return@launch
            }
            initializedKey = key
            activeResortName = cleanName
            explicitCentroid = effectiveCentroid
            activeSeason = null
            _uiState.update {
                it.copy(
                    resortName = cleanName,
                    activePresetId = fallbackPreset?.id,
                    resolvedCentroid = effectiveCentroid ?: it.resolvedCentroid,
                    regionalPresets = orderedPresets
                )
            }
            loadData(forceRefreshOsm = false)
            loadRegionalLiveDetails(forceRefresh = false)
        }
    }

    fun onSelectCountryFilter(country: ResortCountry?) {
        viewModelScope.launch(defaultDispatcher) {
            val updatedPresets = RegionalResortCatalog.orderedPresetsForLocale(
                languageTag = UnitFormatter.activeAppLocale().toLanguageTag(),
                countryFilter = country
            )
            _uiState.update {
                it.copy(
                    selectedCountryFilter = country,
                    regionalPresets = updatedPresets
                )
            }
        }
    }

    fun onSelectRegionalPreset(preset: RegionalSkiResortPreset) {
        if (activeResortName == preset.name &&
            _uiState.value.activePresetId == preset.id &&
            !_uiState.value.isLoading
        ) {
            return
        }
        initJob?.cancel()
        webcamRefreshJob?.cancel()
        initializedRequestSignature = "${preset.name}|${preset.latitude}|${preset.longitude}"
        initializedKey = initializedRequestSignature
        activeResortName = preset.name
        explicitCentroid = GeoCentroid(preset.latitude, preset.longitude)
        activeSeason = null
        _uiState.update {
            it.copy(
                resortName = preset.name,
                activePresetId = preset.id,
                resolvedCentroid = explicitCentroid,
                hasOsmData = false,
                isLoading = true,
                slovakLiveStatus = null,
                shmuStations = null,
                hzsAvalanche = null,
                webcams = emptyList(),
                webcamAttribution = null
            )
        }
        loadData(forceRefreshOsm = false)
        loadRegionalLiveDetails(forceRefresh = false)
    }

    fun onRefreshWebcams() {
        val activeId = _uiState.value.activePresetId ?: return
        webcamRefreshJob?.cancel()
        webcamRefreshJob = viewModelScope.launch(defaultDispatcher) {
            val preset = RegionalResortCatalog.findById(activeId) ?: return@launch
            if (preset.webcams.isEmpty()) return@launch
            val prefs = runCatching { userPreferencesRepository.userPreferences.first() }
                .getOrDefault(UserPreferences())
            val locale = UnitFormatter.activeAppLocale()
            val attribution = SlovakiaLiveUiMappers.resolveWebcamAttribution(preset.webcams)
            _uiState.update { current ->
                if (current.activePresetId == preset.id) {
                    current.copy(
                        webcams = SlovakiaLiveUiMappers.mapWebcams(
                            webcams = preset.webcams,
                            bitmapsById = emptyMap(),
                            isLoading = true,
                            measurementSystem = prefs.measurementSystem,
                            locale = locale
                        ),
                        webcamAttribution = attribution
                    )
                } else {
                    current
                }
            }
            val bitmaps = loadWebcamsForPreset(preset, forceRefresh = true)
            _uiState.update { current ->
                if (current.activePresetId == preset.id) {
                    current.copy(
                        webcams = SlovakiaLiveUiMappers.mapWebcams(
                            webcams = preset.webcams,
                            bitmapsById = bitmaps,
                            isLoading = false,
                            measurementSystem = prefs.measurementSystem,
                            locale = locale
                        ),
                        webcamAttribution = attribution
                    )
                } else {
                    current
                }
            }
        }
    }

    private fun loadRegionalLiveDetails(
        forceRefresh: Boolean,
        overrideCentroid: GeoCentroid? = null
    ) {
        regionalLiveJob?.cancel()
        webcamRefreshJob?.cancel()
        val requestedResortName = activeResortName
        val targetLat = overrideCentroid?.latitude
            ?: explicitCentroid?.latitude
            ?: _uiState.value.resolvedCentroid?.latitude
        val targetLon = overrideCentroid?.longitude
            ?: explicitCentroid?.longitude
            ?: _uiState.value.resolvedCentroid?.longitude

        regionalLiveJob = viewModelScope.launch(defaultDispatcher) {
            val matchedPreset = RegionalResortCatalog.matchPreset(
                resortName = requestedResortName,
                latitude = targetLat,
                longitude = targetLon
            )
            val country = RegionalResortCatalog.resolveMountainCountry(
                preset = matchedPreset,
                latitude = targetLat,
                longitude = targetLon
            )

            _uiState.update { it.copy(activePresetId = matchedPreset?.id) }

            if (matchedPreset == null && country == null) {
                _uiState.update {
                    it.copy(
                        slovakLiveStatus = null,
                        shmuStations = null,
                        hzsAvalanche = null,
                        webcams = emptyList(),
                        webcamAttribution = null
                    )
                }
                return@launch
            }

            val prefs = runCatching { userPreferencesRepository.userPreferences.first() }
                .getOrDefault(UserPreferences())
            val measurement = prefs.measurementSystem
            val locale = UnitFormatter.activeAppLocale()
            val langTag = locale.toLanguageTag()

            // Emit 0 ms memory-cached weather & avalanche badges immediately
            if (country != null) {
                val memWx = regionalMountainDataCoordinator.peekCachedWeatherStations(
                    country = country,
                    preset = matchedPreset,
                    latitude = targetLat,
                    longitude = targetLon
                )?.let { SlovakiaLiveUiMappers.mapRegionalStations(it, measurement, locale) }

                val memAv = regionalMountainDataCoordinator.peekCachedAvalancheBulletin(
                    country = country,
                    preset = matchedPreset,
                    latitude = targetLat,
                    longitude = targetLon,
                    languageTag = langTag
                )?.let { SlovakiaLiveUiMappers.mapRegionalAvalanche(it, measurement, locale) }

                if (memWx != null || memAv != null) {
                    _uiState.update { current ->
                        current.copy(
                            shmuStations = memWx ?: current.shmuStations,
                            hzsAvalanche = memAv ?: current.hzsAvalanche
                        )
                    }
                }
            }

            if (matchedPreset?.liveFeedTarget != null) {
                launch {
                    val cachedSnap = runCatching {
                        resortLiveStatusRepository.getCachedLiveStatus(
                            resortName = matchedPreset.name,
                            latitude = matchedPreset.latitude,
                            longitude = matchedPreset.longitude,
                            publishToMapOverlay = false
                        )
                    }.getOrNull()
                    if (cachedSnap != null) {
                        val cachedUi = SlovakiaLiveUiMappers.mapLiveStatusSummary(cachedSnap, measurement, locale)
                        if (cachedUi != null) {
                            _uiState.update { it.copy(slovakLiveStatus = cachedUi) }
                        }
                        if (!forceRefresh && !cachedSnap.isStaleFromCache) {
                            return@launch
                        }
                    }
                    val snap = runCatching {
                        resortLiveStatusRepository.getLiveStatus(
                            resortName = matchedPreset.name,
                            latitude = matchedPreset.latitude,
                            longitude = matchedPreset.longitude,
                            forceRefresh = forceRefresh || cachedSnap?.isStaleFromCache == true,
                            publishToMapOverlay = false
                        )
                    }.getOrNull()
                    val cardUi = snap?.let {
                        SlovakiaLiveUiMappers.mapLiveStatusSummary(it, measurement, locale)
                    }
                    if (cardUi != null) {
                        _uiState.update { it.copy(slovakLiveStatus = cardUi) }
                    }
                }
            }

            if (country != null) {
                launch {
                    val weatherRes = regionalMountainDataCoordinator.getWeatherStations(
                        country = country,
                        preset = matchedPreset,
                        latitude = targetLat,
                        longitude = targetLon,
                        forceRefresh = forceRefresh
                    )
                    val stationsUi = weatherRes?.let {
                        SlovakiaLiveUiMappers.mapRegionalStations(it, measurement, locale)
                    }
                    if (stationsUi != null) {
                        _uiState.update { it.copy(shmuStations = stationsUi) }
                    }
                }
                launch {
                    val avalancheRes = regionalMountainDataCoordinator.getAvalancheBulletin(
                        country = country,
                        preset = matchedPreset,
                        latitude = targetLat,
                        longitude = targetLon,
                        languageTag = langTag,
                        forceRefresh = forceRefresh
                    )
                    val avalancheUi = avalancheRes?.let {
                        SlovakiaLiveUiMappers.mapRegionalAvalanche(it, measurement, locale)
                    }
                    if (avalancheUi != null) {
                        _uiState.update { it.copy(hzsAvalanche = avalancheUi) }
                    }
                }
            }

            if (matchedPreset != null && matchedPreset.webcams.isNotEmpty()) {
                launch {
                    val attribution = SlovakiaLiveUiMappers.resolveWebcamAttribution(matchedPreset.webcams)
                    if (!forceRefresh) {
                        val (cachedBitmaps, hasMissingOrStale) = loadCachedWebcamsForPreset(matchedPreset)
                        val anyCached = cachedBitmaps.values.any { it != null }
                        _uiState.update { current ->
                            if (current.activePresetId == matchedPreset.id) {
                                current.copy(
                                    webcams = SlovakiaLiveUiMappers.mapWebcams(
                                        webcams = matchedPreset.webcams,
                                        bitmapsById = cachedBitmaps,
                                        isLoading = !anyCached && hasMissingOrStale,
                                        measurementSystem = measurement,
                                        locale = locale
                                    ),
                                    webcamAttribution = attribution
                                )
                            } else {
                                current
                            }
                        }
                        if (!hasMissingOrStale) {
                            return@launch
                        }
                    } else {
                        _uiState.update { current ->
                            if (current.activePresetId == matchedPreset.id) {
                                current.copy(
                                    webcams = SlovakiaLiveUiMappers.mapWebcams(
                                        webcams = matchedPreset.webcams,
                                        bitmapsById = emptyMap(),
                                        isLoading = true,
                                        measurementSystem = measurement,
                                        locale = locale
                                    ),
                                    webcamAttribution = attribution
                                )
                            } else {
                                current
                            }
                        }
                    }

                    val bitmaps = loadWebcamsForPreset(matchedPreset, forceRefresh = forceRefresh)
                    _uiState.update { current ->
                        if (current.activePresetId == matchedPreset.id) {
                            current.copy(
                                webcams = SlovakiaLiveUiMappers.mapWebcams(
                                    webcams = matchedPreset.webcams,
                                    bitmapsById = bitmaps,
                                    isLoading = false,
                                    measurementSystem = measurement,
                                    locale = locale
                                ),
                                webcamAttribution = attribution
                            )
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
        for ((id, pair) in entries) {
            if (pair == null) {
                bitmaps[id] = null
                anyMissingOrStale = true
            } else {
                bitmaps[id] = pair.first
                if (pair.second) anyMissingOrStale = true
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

    fun onSelectScope(season: SkiSeasonKey?) {
        if (activeSeason == season && !_uiState.value.isLoading) return
        activeSeason = season
        loadData(forceRefreshOsm = false)
    }

    fun onSelectTab(tab: ResortExplorerTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun onSelectFilter(filter: ResortCompletionFilter) {
        _uiState.update { current ->
            current.copy(
                selectedFilter = filter,
                visiblePistes = ResortExplorerUiState.filterPisteRows(current.allPistes, filter),
                visibleLifts = ResortExplorerUiState.filterLiftRows(current.allLifts, filter)
            )
        }
    }

    fun onRefreshOsmClick() {
        if (_uiState.value.isRefreshingOsm) return
        loadRegionalLiveDetails(forceRefresh = true)
        val targetCentroid = explicitCentroid ?: _uiState.value.resolvedCentroid
        if (targetCentroid == null || !targetCentroid.isValid()) {
            eventChannel.trySend(
                ResortExplorerEvent.ShowSnackbar(
                    UiText.StringResource(R.string.resort_explorer_osm_no_centroid)
                )
            )
            return
        }
        loadData(forceRefreshOsm = true)
    }

    private fun loadData(forceRefreshOsm: Boolean) {
        dataLoadJob?.cancel()
        val hadCentroidBefore = explicitCentroid != null || _uiState.value.resolvedCentroid != null
        val requestedResortName = activeResortName
        val requestedSeason = activeSeason
        val targetCentroid = explicitCentroid ?: _uiState.value.resolvedCentroid

        dataLoadJob = viewModelScope.launch(defaultDispatcher) {
            _uiState.update {
                it.copy(
                    resortName = requestedResortName,
                    isLoading = !forceRefreshOsm && !it.hasOsmData,
                    isRefreshingOsm = forceRefreshOsm
                )
            }
            val prefs = runCatching { userPreferencesRepository.userPreferences.first() }
                .getOrDefault(UserPreferences())

            // Fast Cache-First / Segment-Preview path before full TrackPoint spatial pass
            if (!forceRefreshOsm) {
                val previewPair = runCatching {
                    resortExplorerRepository.loadFastPreviewIfAvailable(
                        resortName = requestedResortName,
                        centroid = targetCentroid,
                        selectedSeason = requestedSeason
                    )
                }.getOrNull()

                if (activeResortName != requestedResortName || activeSeason != requestedSeason) {
                    return@launch
                }

                if (previewPair != null) {
                    val (previewResult, isExact) = previewPair
                    _uiState.update { current ->
                        mapLoadResultToUiState(
                            previous = current,
                            result = previewResult,
                            measurement = prefs.measurementSystem,
                            pisteColorScheme = prefs.pisteColorScheme
                        )
                    }
                    if (!hadCentroidBefore &&
                        previewResult.resolvedCentroid != null &&
                        previewResult.resolvedCentroid.isValid()
                    ) {
                        loadRegionalLiveDetails(
                            forceRefresh = false,
                            overrideCentroid = previewResult.resolvedCentroid
                        )
                    }
                    if (isExact) {
                        return@launch
                    }
                }
            }

            val result = runCatching {
                resortExplorerRepository.loadResortExplorer(
                    resortName = requestedResortName,
                    centroid = explicitCentroid ?: _uiState.value.resolvedCentroid,
                    selectedSeason = requestedSeason,
                    forceRefreshOsm = forceRefreshOsm
                )
            }.getOrNull()

            if (activeResortName != requestedResortName || activeSeason != requestedSeason) {
                return@launch
            }

            if (result == null) {
                _uiState.update { it.copy(isLoading = false, isRefreshingOsm = false) }
                if (forceRefreshOsm) {
                    eventChannel.trySend(
                        ResortExplorerEvent.ShowSnackbar(
                            UiText.StringResource(R.string.resort_explorer_osm_refresh_failed)
                        )
                    )
                }
                return@launch
            }

            if (forceRefreshOsm) {
                if (result.osmFetchError != null) {
                    eventChannel.trySend(
                        ResortExplorerEvent.ShowSnackbar(
                            UiText.StringResource(R.string.resort_explorer_osm_refresh_failed)
                        )
                    )
                } else {
                    eventChannel.trySend(
                        ResortExplorerEvent.ShowSnackbar(
                            UiText.StringResource(
                                R.string.resort_explorer_osm_refresh_success,
                                listOf(result.summary.totalPistesCount, result.summary.totalLiftsCount)
                            )
                        )
                    )
                }
            }

            _uiState.update { current ->
                mapLoadResultToUiState(
                    previous = current,
                    result = result,
                    measurement = prefs.measurementSystem,
                    pisteColorScheme = prefs.pisteColorScheme
                )
            }

            if (!hadCentroidBefore && result.resolvedCentroid != null && result.resolvedCentroid.isValid()) {
                loadRegionalLiveDetails(
                    forceRefresh = false,
                    overrideCentroid = result.resolvedCentroid
                )
            }
        }
    }

    private fun mapLoadResultToUiState(
        previous: ResortExplorerUiState,
        result: ResortExplorerLoadResult,
        measurement: MeasurementSystem,
        pisteColorScheme: PisteColorScheme
    ): ResortExplorerUiState {
        val locale = UnitFormatter.activeAppLocale()
        val summary = result.summary
        val centroid = result.resolvedCentroid
        val lat = centroid?.latitude
        val lon = centroid?.longitude

        val scopeOptions = buildList {
            add(
                ResortScopeOptionUi(
                    season = null,
                    label = UiText.StringResource(R.string.resort_explorer_scope_all_time),
                    isSelected = summary.selectedSeason == null
                )
            )
            summary.availableSeasons.forEach { key ->
                add(
                    ResortScopeOptionUi(
                        season = key,
                        label = UiText.DynamicString(key.label),
                        isSelected = summary.selectedSeason == key
                    )
                )
            }
        }

        val pistePctRounded = summary.pisteCompletionPct.roundToInt().coerceIn(0, 100)
        val liftPctRounded = summary.liftCompletionPct.roundToInt().coerceIn(0, 100)

        val heroText = if (summary.totalPistesCount > 0) {
            UiText.StringResource(
                R.string.resort_explorer_hero_pistes_format,
                listOf(
                    summary.resortName.ifBlank { activeResortName },
                    summary.completedPistesCount,
                    summary.totalPistesCount,
                    pistePctRounded
                )
            )
        } else {
            null
        }

        val difficultyBars = summary.difficultyBreakdown.map { bucket ->
            val visualSpec = PisteDifficultyMapper.map(
                rawOsmTag = bucket.rawDifficulty,
                schemePreference = pisteColorScheme,
                latitude = lat,
                longitude = lon,
                fallbackLocale = locale
            )
            DifficultyCompletionBarUi(
                rawDifficulty = bucket.rawDifficulty,
                visualSpec = visualSpec,
                completedCount = bucket.completedCount,
                totalCount = bucket.totalCount,
                progress = if (bucket.totalCount > 0) {
                    (bucket.completedCount.toFloat() / bucket.totalCount.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
            )
        }

        val pisteRows = summary.pistes.map { item ->
            val visualSpec = PisteDifficultyMapper.map(
                rawOsmTag = item.rawDifficulty,
                schemePreference = pisteColorScheme,
                latitude = lat,
                longitude = lon,
                fallbackLocale = locale
            )
            val titleUi = if (!item.displayName.isNullOrBlank()) {
                UiText.DynamicString(item.displayName)
            } else {
                UiText.StringResource(R.string.resort_explorer_piste_unnamed)
            }
            val lengthUi = if (item.lengthMeters >= 20.0) {
                UnitFormatter.formatDistance(
                    meters = item.lengthMeters,
                    preference = measurement,
                    locale = locale,
                    allowSubKilometerMeters = true
                ).toUiText()
            } else {
                null
            }
            val runCountUi = if (item.runCount > 0) {
                UiText.pluralResource(R.plurals.resort_explorer_piste_runs, item.runCount, item.runCount)
            } else {
                null
            }
            val speedUi = if (item.bestMaxSpeedMps > 0.5f) {
                val formatted = UnitFormatter.formatDetailSpeed(
                    speedMps = item.bestMaxSpeedMps,
                    preference = measurement,
                    locale = locale
                ).toUiText()
                UiText.StringResource(R.string.resort_explorer_best_speed_format, listOf(formatted))
            } else {
                null
            }
            val lastSkiedUi = item.lastSkiedEpochMs?.let { epoch ->
                UiText.StringResource(
                    R.string.resort_explorer_last_skied_format,
                    listOf(UnitFormatter.formatDate(epoch, locale))
                )
            }
            ResortPisteRowUi(
                key = item.key,
                title = titleUi,
                refBadge = item.ref,
                visualSpec = visualSpec,
                lengthText = lengthUi,
                isCompleted = item.isCompleted,
                runCountText = runCountUi,
                bestSpeedText = speedUi,
                lastSkiedText = lastSkiedUi,
                focusCoordinate = item.centerCoordinate?.let { it.latitude to it.longitude }
            )
        }

        val liftRows = summary.lifts.map { item ->
            val titleUi = if (!item.displayName.isNullOrBlank()) {
                UiText.DynamicString(item.displayName)
            } else {
                UiText.StringResource(R.string.resort_explorer_lift_unnamed)
            }
            val lengthUi = if (item.lengthMeters >= 20.0) {
                UnitFormatter.formatDistance(
                    meters = item.lengthMeters,
                    preference = measurement,
                    locale = locale,
                    allowSubKilometerMeters = true
                ).toUiText()
            } else {
                null
            }
            val rideCountUi = if (item.rideCount > 0) {
                UiText.pluralResource(R.plurals.resort_explorer_lift_rides, item.rideCount, item.rideCount)
            } else {
                null
            }
            val lastRiddenUi = item.lastRiddenEpochMs?.let { epoch ->
                UiText.StringResource(
                    R.string.resort_explorer_last_skied_format,
                    listOf(UnitFormatter.formatDate(epoch, locale))
                )
            }
            ResortLiftRowUi(
                key = item.key,
                title = titleUi,
                refBadge = item.ref,
                liftTypeLabel = UiText.StringResource(mapLiftTypeRes(item.aerialwayType)),
                lengthText = lengthUi,
                isCompleted = item.isCompleted,
                rideCountText = rideCountUi,
                lastRiddenText = lastRiddenUi,
                focusCoordinate = item.centerCoordinate?.let { it.latitude to it.longitude }
            )
        }

        val pisteFeatures = result.dataset?.features
            ?.filter { it.kind == OsmFeatureKind.PISTE && it.polyline.size >= 2 }
            .orEmpty()

        val boundsCoords = buildList {
            for (f in pisteFeatures) {
                add(f.polyline.first())
                add(f.polyline[f.polyline.size / 2])
                add(f.polyline.last())
            }
            if (isEmpty() && centroid != null && centroid.isValid()) {
                add(GeoCoordinate(centroid.latitude, centroid.longitude))
            }
        }

        return previous.copy(
            resortName = summary.resortName.ifBlank { activeResortName },
            resolvedCentroid = centroid,
            isLoading = false,
            isRefreshingOsm = false,
            hasOsmData = result.hasCachedOsmData && summary.hasOsmData,
            scopeOptions = scopeOptions,
            selectedSeason = summary.selectedSeason,
            heroSummaryText = heroText,
            completedPistesCount = summary.completedPistesCount,
            totalPistesCount = summary.totalPistesCount,
            pisteCompletionPct = pistePctRounded,
            pisteCompletionFraction = (summary.pisteCompletionPct / 100f).coerceIn(0f, 1f),
            completedLiftsCount = summary.completedLiftsCount,
            totalLiftsCount = summary.totalLiftsCount,
            liftCompletionPct = liftPctRounded,
            completedDistance = UnitFormatter.formatDistance(
                meters = summary.completedPisteDistanceMeters,
                preference = measurement,
                locale = locale,
                allowSubKilometerMeters = false
            ),
            totalDistance = UnitFormatter.formatDistance(
                meters = summary.totalPisteDistanceMeters,
                preference = measurement,
                locale = locale,
                allowSubKilometerMeters = false
            ),
            difficultyBars = difficultyBars,
            allPistes = pisteRows,
            allLifts = liftRows,
            visiblePistes = ResortExplorerUiState.filterPisteRows(pisteRows, previous.selectedFilter),
            visibleLifts = ResortExplorerUiState.filterLiftRows(liftRows, previous.selectedFilter),
            completedPisteFeatureIds = summary.completedPisteFeatureIds,
            completionPisteFeatures = pisteFeatures,
            mapBoundsCoordinates = boundsCoords
        )
    }

    private fun mapLiftTypeRes(aerialwayType: String?): Int {
        return when (aerialwayType?.trim()?.lowercase(Locale.ROOT)?.replace('-', '_')) {
            "cable_car" -> R.string.map_feature_lift_cable_car
            "gondola" -> R.string.map_feature_lift_gondola
            "chair_lift", "chairlift" -> R.string.map_feature_lift_chair_lift
            "mixed_lift", "mixed", "hybrid" -> R.string.map_feature_lift_mixed_lift
            "t_bar", "j_bar", "anchor" -> R.string.map_feature_lift_t_bar
            "platter", "button" -> R.string.map_feature_lift_platter
            "drag_lift", "rope_tow", "tow" -> R.string.map_feature_lift_drag_lift
            "magic_carpet", "carpet" -> R.string.map_feature_lift_magic_carpet
            "funicular", "railway" -> R.string.map_feature_lift_funicular
            else -> R.string.map_feature_unnamed_lift
        }
    }
}
