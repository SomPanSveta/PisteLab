package app.pistelab.android.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.regional.RegionalMountainDataCoordinator
import app.pistelab.android.data.remote.regional.RegionalWeatherResult
import app.pistelab.android.data.remote.status.LiveStatusPreferencesRepository
import app.pistelab.android.data.remote.status.ResortLiveStatusRepository
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.regional.RegionalSkiResortPreset
import app.pistelab.android.domain.regional.ResortCountry
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.slovakia.ShmuAlertDistrictMapper
import app.pistelab.android.domain.slovakia.ShmuAlertSeverity
import app.pistelab.android.domain.slovakia.ShmuAlertsSnapshot
import app.pistelab.android.domain.status.LiftQueueAnalyzer
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SnowConditionGrade
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.slovakia.CompactBadgePill
import app.pistelab.android.ui.slovakia.RegionalCountryFilterRow
import app.pistelab.android.ui.slovakia.SlovakiaLiveUiMappers
import app.pistelab.android.ui.slovakia.openExternalWebPage
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalTelemetryTypography
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LiveStatusKindFilter {
    ALL,
    LIFTS,
    PISTES
}

enum class LiveStatusStateFilter {
    ALL,
    OPEN_ONLY,
    ISSUES_ONLY
}

@Immutable
data class LiveSheetShmuSummaryUi(
    val stationName: String,
    val temperatureText: UiText?,
    val windText: UiText?,
    val isWindHoldRisk: Boolean
)

@Immutable
data class ResortLiveStatusUiState(
    val resortName: String = "",
    val activePresetId: String? = null,
    val selectedCountryFilter: ResortCountry? = null,
    val searchQuery: String = "",
    val pinnedPresetIds: Set<String> = emptySet(),
    val recentPresetIds: List<String> = emptyList(),
    val liveFeedPresets: List<RegionalSkiResortPreset> = RegionalResortCatalog.LIVE_FEED_PRESETS,
    val isLoading: Boolean = false,
    val snapshot: ResortLiveStatusSnapshot? = null,
    val showStatusOverlayOnMap: Boolean = true,
    val kindFilter: LiveStatusKindFilter = LiveStatusKindFilter.ALL,
    val stateFilter: LiveStatusStateFilter = LiveStatusStateFilter.ALL,
    val formattedWindSpeed: FormattedQuantity? = null,
    val formattedSnowSummary: UiText? = null,
    val snowConditionGrade: SnowConditionGrade? = null,
    val snowConditionSummary: UiText? = null,
    val shmuSummary: LiveSheetShmuSummaryUi? = null,
    val shmuAlertSeverity: ShmuAlertSeverity? = null,
    val shmuAlertBadgeText: UiText? = null,
    val fastestLiftTipText: UiText? = null,
    val avalancheDangerLevel: Int? = null,
    val avalancheBadgeText: UiText? = null,
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val showWeatherInfo: Boolean = true,
    val showAvalancheInfo: Boolean = true,
    val showLiftStatus: Boolean = true,
    val showPisteStatus: Boolean = true
) {
    val filteredFacilities: List<LiveFacilityStatus>
        get() {
            val all = snapshot?.facilities.orEmpty()
            return all.filter { item ->
                val allowedByPref = when (item.kind) {
                    OsmFeatureKind.AERIALWAY -> showLiftStatus
                    OsmFeatureKind.PISTE -> showPisteStatus
                }
                if (!allowedByPref) return@filter false
                val matchesKind = when (kindFilter) {
                    LiveStatusKindFilter.ALL -> true
                    LiveStatusKindFilter.LIFTS -> item.kind == OsmFeatureKind.AERIALWAY
                    LiveStatusKindFilter.PISTES -> item.kind == OsmFeatureKind.PISTE
                }
                val matchesState = when (stateFilter) {
                    LiveStatusStateFilter.ALL -> true
                    LiveStatusStateFilter.OPEN_ONLY -> item.status == OperationalStatus.OPEN
                    LiveStatusStateFilter.ISSUES_ONLY ->
                        item.status == OperationalStatus.CLOSED || item.status == OperationalStatus.WIND_HOLD
                }
                matchesKind && matchesState
            }
        }
}

@HiltViewModel
class ResortLiveStatusViewModel @Inject constructor(
    private val resortLiveStatusRepository: ResortLiveStatusRepository,
    private val liveStatusPreferencesRepository: LiveStatusPreferencesRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val regionalMountainDataCoordinator: RegionalMountainDataCoordinator
) : ViewModel() {

    private data class CompactStationReading(
        val stationName: String,
        val temperatureC: Float?,
        val windSpeedMps: Float?,
        val isWindHoldRisk: Boolean
    )

    private data class SheetLocalState(
        val resortName: String = "",
        val latitude: Double? = null,
        val longitude: Double? = null,
        val activePresetId: String? = null,
        val activeCountry: ResortCountry? = null,
        val selectedCountryFilter: ResortCountry? = null,
        val hasManualCountryFilter: Boolean = false,
        val searchQuery: String = "",
        val isLoading: Boolean = false,
        val snapshot: ResortLiveStatusSnapshot? = null,
        val primaryStationReading: CompactStationReading? = null,
        val shmuAlertsSnapshot: ShmuAlertsSnapshot? = null,
        val avalancheDangerLevel: Int? = null,
        val avalancheCountry: ResortCountry? = null,
        val kindFilter: LiveStatusKindFilter = LiveStatusKindFilter.ALL,
        val stateFilter: LiveStatusStateFilter = LiveStatusStateFilter.ALL
    )

    private val localState = MutableStateFlow(SheetLocalState())
    private var loadJob: Job? = null

    val uiState: StateFlow<ResortLiveStatusUiState> = combine(
        localState,
        liveStatusPreferencesRepository.preferences,
        userPreferencesRepository.userPreferences,
        resortLiveStatusRepository.matchedStatusFeatures
    ) { local, statusPrefs, userPrefs, matchedFeatures ->
        val locale = UnitFormatter.activeAppLocale()
        val measurement = userPrefs.measurementSystem
        val windFormatted = local.snapshot?.summitWindAdvisoryMps?.let { mps ->
            UnitFormatter.formatLiveSpeed(
                speedMps = mps,
                preference = measurement,
                locale = locale
            )
        }
        val summaryCard = local.snapshot?.let {
            SlovakiaLiveUiMappers.mapLiveStatusSummary(it, measurement, locale)
        }
        val stationSummaryUi = local.primaryStationReading?.let { r ->
            val tempUi = r.temperatureC?.let {
                UnitFormatter.formatTemperature(it, measurement, locale).toUiText()
            }
            val windUi = r.windSpeedMps?.let {
                UnitFormatter.formatLiveSpeed(it, measurement, locale).toUiText()
            }
            LiveSheetShmuSummaryUi(
                stationName = r.stationName,
                temperatureText = tempUi,
                windText = windUi,
                isWindHoldRisk = r.isWindHoldRisk
            )
        }
        val shmuAlertPair = local.shmuAlertsSnapshot?.let {
            SlovakiaLiveUiMappers.mapShmuCompactAlertBadge(it)
        }
        val fastestLiftTipUi = LiftQueueAnalyzer.findLeastCrowdedLift(
            snapshot = local.snapshot,
            matchedFeatures = matchedFeatures,
            userLat = local.latitude,
            userLon = local.longitude
        )?.let { tip ->
            val liftLabel = buildString {
                tip.liftRef?.takeIf { it.isNotBlank() }?.let {
                    append(it)
                    append(' ')
                }
                append(tip.liftName)
            }.trim()
            val waitUi = SlovakiaLiveUiMappers.formatWaitTimeUiText(
                minMinutes = tip.minMinutes,
                maxMinutes = tip.maxMinutes,
                isPlus = tip.isPlus
            )
            if (waitUi != null) {
                val distMeters = tip.distanceMeters
                if (distMeters != null && distMeters.isFinite() && distMeters > 0.0) {
                    val distUi = UnitFormatter.formatDistance(
                        meters = distMeters,
                        preference = measurement,
                        locale = locale
                    ).toUiText()
                    UiText.StringResource(
                        R.string.live_status_fastest_lift_with_distance_format,
                        listOf(liftLabel, waitUi, distUi, tip.comparedMaxWaitMinutes)
                    )
                } else {
                    UiText.StringResource(
                        R.string.live_status_fastest_lift_body_format,
                        listOf(liftLabel, waitUi, tip.comparedMaxWaitMinutes)
                    )
                }
            } else {
                null
            }
        }
        val avalancheBadgeUi = local.avalancheDangerLevel?.let { level ->
            val badgeRes = when (local.avalancheCountry) {
                ResortCountry.CZ -> R.string.hscz_compact_badge_format
                ResortCountry.AT -> R.string.at_avalanche_compact_badge_format
                ResortCountry.DE -> R.string.de_avalanche_compact_badge_format
                ResortCountry.CH -> R.string.ch_avalanche_compact_badge_format
                ResortCountry.IT -> R.string.it_avalanche_compact_badge
                ResortCountry.PL -> R.string.pl_avalanche_compact_badge
                else -> R.string.hzs_compact_badge_format
            }
            UiText.StringResource(badgeRes, listOf(level))
        }

        val pinnedSet = statusPrefs.pinnedPresetIds.toSet()
        val trimmedQuery = local.searchQuery.trim()
        val orderedLiveFeedPresets = if (trimmedQuery.length >= 2) {
            val matches = RegionalResortCatalog.searchPresets(
                query = trimmedQuery,
                countryFilter = null
            ).filter { it.liveFeedTarget != null }
            val matchById = matches.associateBy { it.id }
            val pinnedMatches = statusPrefs.pinnedPresetIds.mapNotNull { matchById[it] }
            val recentMatches = statusPrefs.recentPresetIds
                .filterNot { it in pinnedSet }
                .mapNotNull { matchById[it] }
            val prioritizedIds = (pinnedMatches.map { it.id } + recentMatches.map { it.id }).toSet()
            val remainingMatches = matches.filterNot { it.id in prioritizedIds }
            pinnedMatches + recentMatches + remainingMatches
        } else {
            val localeOrdered = RegionalResortCatalog.orderedLiveFeedPresetsForLocale(
                languageTag = locale.toLanguageTag(),
                countryFilter = local.selectedCountryFilter
            )
            val byId = localeOrdered.associateBy { it.id }
            val pinnedPresets = statusPrefs.pinnedPresetIds.mapNotNull { byId[it] }
            val recentPresets = statusPrefs.recentPresetIds
                .filterNot { it in pinnedSet }
                .mapNotNull { byId[it] }
            val prioritizedIds = (pinnedPresets.map { it.id } + recentPresets.map { it.id }).toSet()
            val remainingPresets = localeOrdered.filterNot { it.id in prioritizedIds }
            pinnedPresets + recentPresets + remainingPresets
        }

        ResortLiveStatusUiState(
            resortName = local.snapshot?.resortName?.ifBlank { local.resortName } ?: local.resortName,
            activePresetId = local.activePresetId,
            selectedCountryFilter = local.selectedCountryFilter,
            searchQuery = local.searchQuery,
            pinnedPresetIds = pinnedSet,
            recentPresetIds = statusPrefs.recentPresetIds,
            liveFeedPresets = orderedLiveFeedPresets,
            isLoading = local.isLoading,
            snapshot = local.snapshot,
            showStatusOverlayOnMap = statusPrefs.showStatusOverlayOnMap,
            kindFilter = local.kindFilter,
            stateFilter = local.stateFilter,
            formattedWindSpeed = windFormatted.takeIf { userPrefs.showWeatherInfo },
            formattedSnowSummary = summaryCard?.snowDepthText,
            snowConditionGrade = summaryCard?.snowConditionGrade,
            snowConditionSummary = summaryCard?.snowConditionLabel,
            shmuSummary = stationSummaryUi.takeIf { userPrefs.showWeatherInfo },
            shmuAlertSeverity = shmuAlertPair?.first.takeIf { userPrefs.showWeatherInfo },
            shmuAlertBadgeText = shmuAlertPair?.second.takeIf { userPrefs.showWeatherInfo },
            fastestLiftTipText = fastestLiftTipUi.takeIf { userPrefs.showLiftStatus },
            avalancheDangerLevel = local.avalancheDangerLevel.takeIf { userPrefs.showAvalancheInfo },
            avalancheBadgeText = avalancheBadgeUi.takeIf { userPrefs.showAvalancheInfo },
            measurementSystem = measurement,
            showWeatherInfo = userPrefs.showWeatherInfo,
            showAvalancheInfo = userPrefs.showAvalancheInfo,
            showLiftStatus = userPrefs.showLiftStatus,
            showPisteStatus = userPrefs.showPisteStatus
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ResortLiveStatusUiState()
    )

    fun load(
        resortName: String,
        latitude: Double?,
        longitude: Double?,
        forceRefresh: Boolean = false,
        autoSeedCountryFilter: Boolean = true
    ) {
        val cleanName = resortName.trim()
        val safeLat = latitude?.takeIf { it.isFinite() }
        val safeLon = longitude?.takeIf { it.isFinite() }
        val matchedPreset = RegionalResortCatalog.matchPreset(
            resortName = cleanName,
            latitude = safeLat,
            longitude = safeLon
        )
        val resolvedCountry = RegionalResortCatalog.resolveMountainCountry(
            preset = matchedPreset,
            latitude = safeLat ?: matchedPreset?.latitude,
            longitude = safeLon ?: matchedPreset?.longitude
        )

        localState.update {
            val switchingPreset = matchedPreset?.id != it.activePresetId || resolvedCountry != it.activeCountry
            val seededCountryFilter = if (autoSeedCountryFilter && !it.hasManualCountryFilter && resolvedCountry != null) {
                resolvedCountry
            } else {
                it.selectedCountryFilter
            }
            it.copy(
                resortName = cleanName.ifBlank { matchedPreset?.name.orEmpty() },
                latitude = safeLat ?: matchedPreset?.latitude,
                longitude = safeLon ?: matchedPreset?.longitude,
                activePresetId = matchedPreset?.id,
                activeCountry = resolvedCountry,
                selectedCountryFilter = seededCountryFilter,
                isLoading = true,
                primaryStationReading = if (switchingPreset) null else it.primaryStationReading,
                shmuAlertsSnapshot = if (switchingPreset) null else it.shmuAlertsSnapshot,
                avalancheDangerLevel = if (switchingPreset) null else it.avalancheDangerLevel,
                avalancheCountry = if (switchingPreset) null else it.avalancheCountry
            )
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val effectiveLat = safeLat ?: matchedPreset?.latitude
            val effectiveLon = safeLon ?: matchedPreset?.longitude
            val appLanguageTag = UnitFormatter.activeAppLocale().toLanguageTag()

            val statusDeferred = async {
                runCatching {
                    resortLiveStatusRepository.getLiveStatus(
                        resortName = cleanName.ifBlank { matchedPreset?.name.orEmpty() },
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        forceRefresh = forceRefresh
                    )
                }.getOrNull()
            }

            val stationDeferred = resolvedCountry?.let { country ->
                async {
                    val weather = regionalMountainDataCoordinator.getWeatherStations(
                        country = country,
                        preset = matchedPreset,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        maxCount = 1,
                        forceRefresh = forceRefresh
                    )
                    when (weather) {
                        is RegionalWeatherResult.Slovakia -> weather.snapshot.readings.firstOrNull()?.let { r ->
                            CompactStationReading(
                                stationName = r.stationName,
                                temperatureC = r.temperatureC,
                                windSpeedMps = r.windSpeedMps,
                                isWindHoldRisk = r.isWindHoldRisk
                            )
                        }
                        is RegionalWeatherResult.Czechia -> weather.snapshot.readings.firstOrNull()?.let { r ->
                            CompactStationReading(
                                stationName = r.stationName,
                                temperatureC = r.temperatureC,
                                windSpeedMps = r.windSpeedMps,
                                isWindHoldRisk = r.isWindHoldRisk
                            )
                        }
                        is RegionalWeatherResult.Austria -> weather.snapshot.readings.firstOrNull()?.let { r ->
                            CompactStationReading(
                                stationName = r.stationName,
                                temperatureC = r.temperatureC,
                                windSpeedMps = r.windSpeedMps,
                                isWindHoldRisk = r.isWindHoldRisk
                            )
                        }
                        is RegionalWeatherResult.Germany -> weather.snapshot.readings.firstOrNull()?.let { r ->
                            CompactStationReading(
                                stationName = r.stationName,
                                temperatureC = r.temperatureC,
                                windSpeedMps = r.windSpeedMps,
                                isWindHoldRisk = r.isWindHoldRisk
                            )
                        }
                        is RegionalWeatherResult.Switzerland -> weather.snapshot.readings.firstOrNull()?.let { r ->
                            CompactStationReading(
                                stationName = r.stationName,
                                temperatureC = r.temperatureC,
                                windSpeedMps = r.windSpeedMps,
                                isWindHoldRisk = r.isWindHoldRisk
                            )
                        }
                        is RegionalWeatherResult.Italy -> weather.snapshot.readings.firstOrNull()?.let { r ->
                            CompactStationReading(
                                stationName = r.stationName,
                                temperatureC = r.temperatureC,
                                windSpeedMps = r.windSpeedMps,
                                isWindHoldRisk = r.isWindHoldRisk
                            )
                        }
                        is RegionalWeatherResult.Poland -> weather.snapshot.stations.firstOrNull()?.let { r ->
                            CompactStationReading(
                                stationName = r.station.name,
                                temperatureC = r.temperatureCelsius,
                                windSpeedMps = r.windSpeedMs,
                                isWindHoldRisk = r.isWindHoldRisk
                            )
                        }
                        null -> null
                    }
                }
            }

            val avalancheDeferred = resolvedCountry?.let { country ->
                async {
                    regionalMountainDataCoordinator.getAvalancheBulletin(
                        country = country,
                        preset = matchedPreset,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        languageTag = appLanguageTag,
                        forceRefresh = forceRefresh
                    )?.let { res ->
                        res.bulletin.maxDangerLevel.takeIf { it in 1..5 }?.let { level ->
                            level to res.country
                        }
                    }
                }
            }

            val shmuAlertsDeferred = if (resolvedCountry == ResortCountry.SK) {
                async {
                    regionalMountainDataCoordinator.getSlovakiaWeatherAlerts(
                        presetId = matchedPreset?.id,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        forceRefresh = forceRefresh
                    )
                }
            } else {
                null
            }

            val snap = statusDeferred.await()
            val primaryStation = stationDeferred?.await()
            val avalanchePair = avalancheDeferred?.await()
            val shmuAlerts = shmuAlertsDeferred?.await()

            localState.update {
                it.copy(
                    isLoading = false,
                    snapshot = snap ?: it.snapshot,
                    primaryStationReading = primaryStation,
                    shmuAlertsSnapshot = shmuAlerts,
                    avalancheDangerLevel = avalanchePair?.first,
                    avalancheCountry = avalanchePair?.second
                )
            }
        }
    }

    fun onSelectCountryFilter(country: ResortCountry?) {
        localState.update {
            it.copy(
                selectedCountryFilter = country,
                hasManualCountryFilter = true
            )
        }
    }

    fun onSearchQueryChange(query: String) {
        localState.update { it.copy(searchQuery = query) }
    }

    fun onTogglePinActivePreset() {
        val activeId = localState.value.activePresetId ?: return
        viewModelScope.launch {
            liveStatusPreferencesRepository.togglePinnedPreset(activeId)
        }
    }

    fun selectRegionalPreset(preset: RegionalSkiResortPreset) {
        viewModelScope.launch {
            liveStatusPreferencesRepository.recordRecentPreset(preset.id)
        }
        load(
            resortName = preset.name,
            latitude = preset.latitude,
            longitude = preset.longitude,
            forceRefresh = false,
            autoSeedCountryFilter = false
        )
    }

    fun refresh() {
        val cur = localState.value
        load(
            resortName = cur.resortName,
            latitude = cur.latitude,
            longitude = cur.longitude,
            forceRefresh = true,
            autoSeedCountryFilter = false
        )
    }

    fun onToggleOverlay(enabled: Boolean) {
        viewModelScope.launch {
            liveStatusPreferencesRepository.setShowStatusOverlayOnMap(enabled)
        }
    }

    fun onSelectKindFilter(filter: LiveStatusKindFilter) {
        localState.update { it.copy(kindFilter = filter) }
    }

    fun onSelectStateFilter(filter: LiveStatusStateFilter) {
        localState.update { it.copy(stateFilter = filter) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResortLiveStatusSheet(
    resortName: String,
    latitude: Double?,
    longitude: Double?,
    onDismiss: () -> Unit,
    viewModel: ResortLiveStatusViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Capture initial coordinates when the sheet opens (or explicit resortName changes) so live
    // 1 Hz GPS updates do not continuously reset a manually tapped Slovak preset chip.
    LaunchedEffect(resortName) {
        viewModel.load(
            resortName = resortName,
            latitude = latitude,
            longitude = longitude,
            forceRefresh = false
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceElevated,
        contentColor = TextPrimary
    ) {
        ResortLiveStatusSheetContent(
            state = state,
            onRefreshClick = viewModel::refresh,
            onToggleOverlay = viewModel::onToggleOverlay,
            onSelectKindFilter = viewModel::onSelectKindFilter,
            onSelectStateFilter = viewModel::onSelectStateFilter,
            onSelectCountryFilter = viewModel::onSelectCountryFilter,
            onSelectRegionalPreset = viewModel::selectRegionalPreset,
            onSearchQueryChange = viewModel::onSearchQueryChange,
            onTogglePinActivePreset = viewModel::onTogglePinActivePreset
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResortLiveStatusSheetContent(
    state: ResortLiveStatusUiState,
    onRefreshClick: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onSelectKindFilter: (LiveStatusKindFilter) -> Unit,
    onSelectStateFilter: (LiveStatusStateFilter) -> Unit,
    onSelectCountryFilter: ((ResortCountry?) -> Unit)? = null,
    onSelectRegionalPreset: ((RegionalSkiResortPreset) -> Unit)? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    onTogglePinActivePreset: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val snapshot = state.snapshot

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        // Fixed compact header row (resort title, freshness, pin & refresh)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = state.resortName.ifBlank { stringResource(R.string.live_status_sheet_title) },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = snapshot?.let { snap ->
                    val ageMin = ((System.currentTimeMillis() - snap.fetchedAtEpochMs).coerceAtLeast(0L) / 60_000L).toInt()
                    val ageStr = when {
                        ageMin < 1 -> stringResource(R.string.live_status_age_just_now)
                        ageMin < 60 -> stringResource(R.string.live_status_age_minutes, ageMin)
                        else -> stringResource(R.string.live_status_age_hours, (ageMin / 60).coerceAtLeast(1))
                    }
                    if (!snap.providerName.isNullOrBlank()) {
                        stringResource(R.string.live_status_source_updated_format, snap.providerName, ageStr)
                    } else {
                        ageStr
                    }
                } ?: stringResource(R.string.live_status_sheet_title)

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val attribution = snapshot?.attributionText?.takeIf { it.isNotBlank() }
                if (attribution != null) {
                    Text(
                        text = attribution,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.activePresetId != null && onTogglePinActivePreset != null) {
                    val isActivePinned = state.activePresetId in state.pinnedPresetIds
                    IconButton(onClick = onTogglePinActivePreset) {
                        Icon(
                            imageVector = if (isActivePinned) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = stringResource(
                                if (isActivePinned) R.string.resort_unpin_cd else R.string.resort_pin_cd
                            ),
                            tint = if (isActivePinned) SignalAmber else TextSecondary
                        )
                    }
                }

                IconButton(
                    onClick = onRefreshClick,
                    enabled = !state.isLoading
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.live_status_refresh_desc),
                            tint = GlacierCyan
                        )
                    }
                }
            }
        }

        // Single unified LazyColumn so the entire sheet scrolls smoothly from top to bottom
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact country filter strip (All / SK / CZ / AT / DE / CH / IT)
            if (onSelectCountryFilter != null) {
                item(key = "country_filter") {
                    RegionalCountryFilterRow(
                        selected = state.selectedCountryFilter,
                        onSelect = onSelectCountryFilter,
                        compact = true
                    )
                }
            }

            if (onSearchQueryChange != null) {
                item(key = "resort_search") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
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
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.resort_search_clear_cd),
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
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
            }

            if (onSelectRegionalPreset != null) {
                item(key = "resort_presets") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val isSearching = state.searchQuery.trim().length >= 2
                        val hasPrioritized = !isSearching && state.liveFeedPresets.any {
                            it.id in state.pinnedPresetIds || it.id in state.recentPresetIds
                        }
                        if (hasPrioritized) {
                            Text(
                                text = stringResource(R.string.resort_section_favorites_recent),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (state.liveFeedPresets.isEmpty()) {
                            Text(
                                text = stringResource(R.string.resort_search_no_results),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        } else {
                            val presetListState = rememberLazyListState()
                            LaunchedEffect(state.activePresetId, state.liveFeedPresets) {
                                val activeId = state.activePresetId ?: return@LaunchedEffect
                                val activeIdx = state.liveFeedPresets.indexOfFirst { it.id == activeId }
                                if (activeIdx >= 0) {
                                    presetListState.animateScrollToItem(activeIdx)
                                }
                            }
                            LazyRow(
                                state = presetListState,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(
                                    items = state.liveFeedPresets,
                                    key = { it.id }
                                ) { preset ->
                                    val selected = state.activePresetId == preset.id
                                    val isPinned = preset.id in state.pinnedPresetIds
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectRegionalPreset(preset) },
                                        leadingIcon = if (isPinned) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Filled.Star,
                                                    contentDescription = null,
                                                    tint = if (selected) Color.Black else SignalAmber,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        label = {
                                            Text(
                                                text = preset.shortName,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = SurfaceCard,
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
                }
            }

            // Compact SHMÚ/ČHMÚ station + SHMÚ alert + HZS/HS ČR avalanche danger badges
            val hasHeaderBadges = state.shmuSummary != null ||
                (state.shmuAlertSeverity != null && state.shmuAlertBadgeText != null) ||
                (state.avalancheDangerLevel != null && state.avalancheBadgeText != null)
            if (hasHeaderBadges) {
                item(key = "header_badges") {
                    val context = LocalContext.current
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.shmuSummary?.let { shmu ->
                            val parts = buildList {
                                add(shmu.stationName)
                                shmu.temperatureText?.let { add(it.asString()) }
                                shmu.windText?.let { add(it.asString()) }
                            }.joinToString(" · ")
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (shmu.isWindHoldRisk) SignalAmber else GlacierCyan.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Thermostat,
                                        contentDescription = null,
                                        tint = if (shmu.isWindHoldRisk) SignalAmber else GlacierCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = parts,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (shmu.isWindHoldRisk) SignalAmber else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        val shmuAlertSeverity = state.shmuAlertSeverity
                        val shmuAlertBadgeText = state.shmuAlertBadgeText
                        if (shmuAlertSeverity != null && shmuAlertBadgeText != null) {
                            CompactBadgePill(
                                text = shmuAlertBadgeText.asString(),
                                accent = SlovakiaLiveUiMappers.shmuAlertSeverityColor(shmuAlertSeverity),
                                modifier = Modifier.clickable {
                                    openExternalWebPage(context, ShmuAlertDistrictMapper.SHMU_ALERTS_PORTAL_URL)
                                }
                            )
                        }

                        val dangerLevel = state.avalancheDangerLevel
                        val badgeText = state.avalancheBadgeText
                        if (dangerLevel != null && badgeText != null) {
                            val dangerColor = SlovakiaLiveUiMappers.eawsDangerColor(dangerLevel)
                            CompactBadgePill(
                                text = badgeText.asString(),
                                accent = dangerColor
                            )
                        }
                    }
                }
            }

            // Fastest Nearby Lift Tip (2.2)
            state.fastestLiftTipText?.let { fastestTipUi ->
                item(key = "fastest_lift_tip") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = AlpineGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AlpineGreen.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DownhillSkiing,
                                contentDescription = null,
                                tint = AlpineGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.live_status_fastest_lift_title),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AlpineGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = fastestTipUi.asString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Map overlay toggle
            item(key = "map_overlay_toggle") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.live_status_map_overlay_toggle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        )
                        PisteLabSwitch(
                            checked = state.showStatusOverlayOnMap,
                            onCheckedChange = onToggleOverlay
                        )
                    }
                }
            }

            if (snapshot?.isStaleFromCache == true) {
                item(key = "stale_cache_banner") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = SignalAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = SignalAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.live_status_stale_cache_banner),
                                style = MaterialTheme.typography.labelMedium,
                                color = SignalAmber,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Open-Meteo Summit Wind Advisory
            if (snapshot != null && state.formattedWindSpeed != null) {
                item(key = "wind_advisory") {
                    val windDisplay = "${state.formattedWindSpeed.numericText} ${stringResource(state.formattedWindSpeed.unitResId)}"
                    if (snapshot.hasHighWindAdvisory) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = SignalAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, SignalAmber)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = SignalAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = stringResource(R.string.live_status_wind_advisory_high_title, windDisplay),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = SignalAmber
                                    )
                                    Text(
                                        text = stringResource(R.string.live_status_wind_advisory_high_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Air,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.live_status_wind_advisory_normal, windDisplay),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Summary counts strip when facilities exist
            if (snapshot != null && snapshot.facilities.isNotEmpty() && (state.showLiftStatus || state.showPisteStatus)) {
                item(key = "summary_tiles") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.showLiftStatus) {
                            StatusSummaryTile(
                                label = stringResource(R.string.live_status_summary_open_lifts),
                                value = "${snapshot.openLiftsCount}/${snapshot.totalLiftsCount}",
                                accent = AlpineGreen,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (state.showPisteStatus && snapshot.totalPistesCount > 0) {
                            StatusSummaryTile(
                                label = stringResource(R.string.live_status_summary_open_pistes),
                                value = "${snapshot.openPistesCount}/${snapshot.totalPistesCount}",
                                accent = GlacierCyan,
                                modifier = Modifier.weight(1f)
                            )
                        } else if (state.showLiftStatus) {
                            StatusSummaryTile(
                                label = stringResource(R.string.live_status_summary_wind_hold),
                                value = snapshot.windHoldCount.toString(),
                                accent = SignalAmber,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                        if (state.formattedSnowSummary != null) {
                            StatusSummaryTile(
                                label = stringResource(R.string.live_status_snow_summary_label),
                                value = state.formattedSnowSummary.asString(),
                                accent = SlovakiaLiveUiMappers.snowConditionColor(state.snowConditionGrade),
                                subtitle = state.snowConditionSummary?.asString(),
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            StatusSummaryTile(
                                label = stringResource(R.string.live_status_summary_closed),
                                value = snapshot.closedCount.toString(),
                                accent = RescueRed,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                    }
                }
            }

            // Honest coverage banner when not backed by a live operator feed
            if (snapshot != null && !snapshot.isLiveOperatorFeed) {
                item(key = "coverage_banner") {
                    val hasOsmTags = snapshot.facilities.isNotEmpty()
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = GlacierCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(
                                        if (hasOsmTags) {
                                            R.string.live_status_osm_tags_only_title
                                        } else {
                                            R.string.live_status_no_operator_feed_title
                                        }
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = stringResource(
                                    if (hasOsmTags) {
                                        R.string.live_status_osm_tags_only_body
                                    } else {
                                        R.string.live_status_no_operator_feed_body
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            // Filterable list of facilities
            if (snapshot != null && snapshot.facilities.isNotEmpty() && (state.showLiftStatus || state.showPisteStatus)) {
                item(key = "facilities_divider") {
                    BentoHairlineDivider()
                }

                item(key = "facilities_filters") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val kindOptions = buildList {
                            if (state.showLiftStatus && state.showPisteStatus) {
                                add(LiveStatusKindFilter.ALL to R.string.live_status_filter_all)
                            }
                            if (state.showLiftStatus) {
                                add(LiveStatusKindFilter.LIFTS to R.string.live_status_filter_lifts)
                            }
                            if (state.showPisteStatus) {
                                add(LiveStatusKindFilter.PISTES to R.string.live_status_filter_pistes)
                            }
                        }
                        items(kindOptions) { (kindOpt, resId) ->
                            val selected = state.kindFilter == kindOpt
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectKindFilter(kindOpt) },
                                label = {
                                    Text(
                                        text = stringResource(resId),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SurfaceCard,
                                    labelColor = TextSecondary,
                                    selectedContainerColor = GlacierCyan,
                                    selectedLabelColor = OnGlacierCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = BorderSubtle,
                                    selectedBorderColor = GlacierCyan
                                )
                            )
                        }

                        val stateOptions = listOf(
                            LiveStatusStateFilter.ALL to R.string.live_status_filter_status_all,
                            LiveStatusStateFilter.OPEN_ONLY to R.string.live_status_filter_status_open,
                            LiveStatusStateFilter.ISSUES_ONLY to R.string.live_status_filter_status_issues
                        )
                        items(stateOptions) { (stOpt, resId) ->
                            val selected = state.stateFilter == stOpt
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectStateFilter(stOpt) },
                                label = {
                                    Text(
                                        text = stringResource(resId),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SurfaceCard,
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

                val rows = state.filteredFacilities
                if (rows.isEmpty()) {
                    item(key = "facilities_empty") {
                        Text(
                            text = stringResource(R.string.live_status_empty_filtered),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    itemsIndexed(
                        items = rows,
                        key = { index, item -> "${index}_${item.kind.name}_${item.ref.orEmpty()}_${item.name}" }
                    ) { _, facility ->
                        LiveFacilityStatusRow(
                            facility = facility,
                            measurementSystem = state.measurementSystem
                        )
                    }
                }
            } else if (state.isLoading) {
                item(key = "loading_indicator") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = GlacierCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusSummaryTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val telemetryType = LocalTelemetryTypography.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveFacilityStatusRow(
    facility: LiveFacilityStatus,
    measurementSystem: MeasurementSystem
) {
    val (statusLabelRes, accent) = when (facility.status) {
        OperationalStatus.OPEN -> R.string.live_status_state_open to AlpineGreen
        OperationalStatus.CLOSED -> R.string.live_status_state_closed to RescueRed
        OperationalStatus.WIND_HOLD -> R.string.live_status_state_wind_hold to SignalAmber
        OperationalStatus.SCHEDULED -> R.string.live_status_state_scheduled to GlacierCyan
        OperationalStatus.UNKNOWN -> R.string.live_status_state_unknown to TextSecondary
    }
    val activeLocale = UnitFormatter.activeAppLocale()
    val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, activeLocale)
    val snowDepthUi = facility.snowDepthMeters?.takeIf { it.isFinite() && it > 0f }?.let { meters ->
        UnitFormatter.formatSnowDepthMeters(meters.toDouble(), resolvedSystem, activeLocale).toUiText()
    }
    val snowCondRes = facility.snowConditionGrade?.let(SlovakiaLiveUiMappers::snowConditionLabelRes)
    val waitTimeUi = SlovakiaLiveUiMappers.formatFacilityWaitTime(facility)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (facility.kind == OsmFeatureKind.AERIALWAY) {
                    Icons.Outlined.Terrain
                } else {
                    Icons.Outlined.DownhillSkiing
                },
                contentDescription = null,
                tint = if (facility.kind == OsmFeatureKind.AERIALWAY) SignalAmber else GlacierCyan,
                modifier = Modifier.size(18.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!facility.ref.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = facility.ref,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = facility.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (snowDepthUi != null || snowCondRes != null || waitTimeUi != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (snowDepthUi != null) {
                            Text(
                                text = snowDepthUi.asString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = GlacierCyan,
                                maxLines = 1
                            )
                        }
                        if (snowCondRes != null) {
                            Text(
                                text = stringResource(snowCondRes),
                                style = MaterialTheme.typography.labelSmall,
                                color = SlovakiaLiveUiMappers.snowConditionColor(facility.snowConditionGrade),
                                maxLines = 1
                            )
                        }
                        if (waitTimeUi != null) {
                            Text(
                                text = waitTimeUi.asString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = SignalAmber,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (!facility.reasonMessage.isNullOrBlank()) {
                    Text(
                        text = facility.reasonMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.75f))
            ) {
                Text(
                    text = stringResource(statusLabelRes),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
