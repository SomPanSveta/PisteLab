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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import app.pistelab.android.di.DefaultDispatcher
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
import app.pistelab.android.ui.components.RegionalResortPickerBottomSheet
import app.pistelab.android.ui.components.ResortHeaderSelectorButton
import app.pistelab.android.ui.components.ResortPickerItemUi
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.slovakia.CompactBadgePill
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
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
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
    val liveFeedPresets: List<RegionalSkiResortPreset> = emptyList(),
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
    val showPisteStatus: Boolean = true,
    val filteredFacilities: List<LiveFacilityStatus> = computeFilteredFacilities(
        snapshot = snapshot,
        showLiftStatus = showLiftStatus,
        showPisteStatus = showPisteStatus,
        kindFilter = kindFilter,
        stateFilter = stateFilter
    )
) {
    companion object {
        internal fun computeFilteredFacilities(
            snapshot: ResortLiveStatusSnapshot?,
            showLiftStatus: Boolean,
            showPisteStatus: Boolean,
            kindFilter: LiveStatusKindFilter,
            stateFilter: LiveStatusStateFilter
        ): List<LiveFacilityStatus> {
            val all = snapshot?.facilities.orEmpty()
            if (all.isEmpty()) return emptyList()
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
}

@HiltViewModel
class ResortLiveStatusViewModel @Inject constructor(
    private val resortLiveStatusRepository: ResortLiveStatusRepository,
    private val liveStatusPreferencesRepository: LiveStatusPreferencesRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val regionalMountainDataCoordinator: RegionalMountainDataCoordinator,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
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
    private val loadGeneration = AtomicLong(0L)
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
                ResortCountry.SI -> R.string.si_avalanche_compact_badge
                ResortCountry.NO -> R.string.no_avalanche_compact_badge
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
            showPisteStatus = userPrefs.showPisteStatus,
            filteredFacilities = ResortLiveStatusUiState.computeFilteredFacilities(
                snapshot = local.snapshot,
                showLiftStatus = userPrefs.showLiftStatus,
                showPisteStatus = userPrefs.showPisteStatus,
                kindFilter = local.kindFilter,
                stateFilter = local.stateFilter
            )
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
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
        val generation = loadGeneration.incrementAndGet()

        if (cleanName.isNotEmpty() || safeLat != null || safeLon != null) {
            localState.update { current ->
                current.copy(
                    resortName = cleanName.ifBlank { current.resortName },
                    latitude = safeLat ?: current.latitude,
                    longitude = safeLon ?: current.longitude,
                    isLoading = true
                )
            }
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch(defaultDispatcher) {
            val matchedPreset = RegionalResortCatalog.matchPreset(
                resortName = cleanName,
                latitude = safeLat,
                longitude = safeLon
            )
            val effectiveLat = safeLat ?: matchedPreset?.latitude
            val effectiveLon = safeLon ?: matchedPreset?.longitude
            val effectiveName = cleanName.ifBlank { matchedPreset?.name.orEmpty() }
            val resolvedCountry = RegionalResortCatalog.resolveMountainCountry(
                preset = matchedPreset,
                latitude = effectiveLat,
                longitude = effectiveLon
            )
            val appLanguageTag = UnitFormatter.activeAppLocale().toLanguageTag()

            val memSnapshot = resortLiveStatusRepository.peekMemoryLiveStatus(
                resortName = effectiveName,
                latitude = effectiveLat,
                longitude = effectiveLon
            )
            val memStation = resolvedCountry?.let { c ->
                regionalMountainDataCoordinator.peekCachedWeatherStations(
                    country = c,
                    preset = matchedPreset,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    maxCount = 1
                )?.let(::extractCompactStationReading)
            }
            val memAvalanche = resolvedCountry?.let { c ->
                regionalMountainDataCoordinator.peekCachedAvalancheBulletin(
                    country = c,
                    preset = matchedPreset,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    languageTag = appLanguageTag
                )?.let { res ->
                    res.bulletin.maxDangerLevel.takeIf { it in 1..5 }?.let { level ->
                        level to res.country
                    }
                }
            }
            val memAlerts = if (resolvedCountry == ResortCountry.SK) {
                regionalMountainDataCoordinator.peekCachedSlovakiaWeatherAlerts(
                    presetId = matchedPreset?.id,
                    latitude = effectiveLat,
                    longitude = effectiveLon
                )
            } else {
                null
            }

            if (loadGeneration.get() != generation) return@launch

            localState.update { current ->
                val switchingPreset = matchedPreset?.id != current.activePresetId ||
                    resolvedCountry != current.activeCountry
                val seededCountryFilter = if (autoSeedCountryFilter &&
                    !current.hasManualCountryFilter &&
                    resolvedCountry != null
                ) {
                    resolvedCountry
                } else {
                    current.selectedCountryFilter
                }
                val initialSnap = memSnapshot ?: if (switchingPreset) null else current.snapshot
                val needsStatusRevalidation = forceRefresh ||
                    initialSnap == null ||
                    initialSnap.isStaleFromCache
                current.copy(
                    resortName = effectiveName,
                    latitude = effectiveLat,
                    longitude = effectiveLon,
                    activePresetId = matchedPreset?.id,
                    activeCountry = resolvedCountry,
                    selectedCountryFilter = seededCountryFilter,
                    snapshot = initialSnap,
                    isLoading = needsStatusRevalidation,
                    primaryStationReading = memStation
                        ?: if (switchingPreset) null else current.primaryStationReading,
                    shmuAlertsSnapshot = memAlerts
                        ?: if (switchingPreset) null else current.shmuAlertsSnapshot,
                    avalancheDangerLevel = memAvalanche?.first
                        ?: if (switchingPreset) null else current.avalancheDangerLevel,
                    avalancheCountry = memAvalanche?.second
                        ?: if (switchingPreset) null else current.avalancheCountry
                )
            }

            // 1. Live lifts & pistes status: emit disk cache in milliseconds, revalidate silently
            launch {
                val cachedSnap = memSnapshot ?: runCatching {
                    resortLiveStatusRepository.getCachedLiveStatus(
                        resortName = effectiveName,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        publishToMapOverlay = true
                    )
                }.getOrNull()

                if (cachedSnap != null && loadGeneration.get() == generation) {
                    val freshEnough = !forceRefresh && !cachedSnap.isStaleFromCache
                    localState.update { current ->
                        current.copy(
                            snapshot = cachedSnap,
                            isLoading = !freshEnough
                        )
                    }
                    if (freshEnough) {
                        if (memSnapshot != null) {
                            runCatching {
                                resortLiveStatusRepository.getCachedLiveStatus(
                                    resortName = effectiveName,
                                    latitude = effectiveLat,
                                    longitude = effectiveLon,
                                    publishToMapOverlay = true
                                )
                            }
                        }
                        return@launch
                    }
                }

                val snap = runCatching {
                    resortLiveStatusRepository.getLiveStatus(
                        resortName = effectiveName,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        forceRefresh = forceRefresh || cachedSnap?.isStaleFromCache == true
                    )
                }.getOrNull()

                if (loadGeneration.get() == generation) {
                    localState.update { current ->
                        current.copy(
                            isLoading = false,
                            snapshot = snap ?: current.snapshot
                        )
                    }
                }
            }

            // 2. Nearest mountain weather station badge (updates independently without blocking sheet)
            if (resolvedCountry != null) {
                launch {
                    val weather = regionalMountainDataCoordinator.getWeatherStations(
                        country = resolvedCountry,
                        preset = matchedPreset,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        maxCount = 1,
                        forceRefresh = forceRefresh
                    )
                    val primaryStation = extractCompactStationReading(weather)
                    if (loadGeneration.get() == generation) {
                        localState.update { current ->
                            current.copy(
                                primaryStationReading = primaryStation ?: current.primaryStationReading
                            )
                        }
                    }
                }

                // 3. Official EAWS avalanche danger badge (updates independently)
                launch {
                    val avalanchePair = regionalMountainDataCoordinator.getAvalancheBulletin(
                        country = resolvedCountry,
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
                    if (loadGeneration.get() == generation && avalanchePair != null) {
                        localState.update { current ->
                            current.copy(
                                avalancheDangerLevel = avalanchePair.first,
                                avalancheCountry = avalanchePair.second
                            )
                        }
                    }
                }
            }

            // 4. Slovak SHMÚ district weather warnings badge (updates independently)
            if (resolvedCountry == ResortCountry.SK) {
                launch {
                    val shmuAlerts = regionalMountainDataCoordinator.getSlovakiaWeatherAlerts(
                        presetId = matchedPreset?.id,
                        latitude = effectiveLat,
                        longitude = effectiveLon,
                        forceRefresh = forceRefresh
                    )
                    if (loadGeneration.get() == generation) {
                        localState.update { current ->
                            current.copy(shmuAlertsSnapshot = shmuAlerts)
                        }
                    }
                }
            }
        }
    }

    private fun extractCompactStationReading(
        weather: RegionalWeatherResult?
    ): CompactStationReading? = when (weather) {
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
        is RegionalWeatherResult.Slovenia -> weather.snapshot.stations.firstOrNull()?.let { r ->
            CompactStationReading(
                stationName = r.station.name,
                temperatureC = r.temperatureCelsius,
                windSpeedMps = r.windSpeedMs,
                isWindHoldRisk = r.isWindHoldRisk
            )
        }
        is RegionalWeatherResult.Croatia -> weather.snapshot.stations.firstOrNull()?.let { r ->
            CompactStationReading(
                stationName = r.station.name,
                temperatureC = r.temperatureC?.toFloat(),
                windSpeedMps = r.windSpeedMs?.toFloat(),
                isWindHoldRisk = r.isWindHoldRisk
            )
        }
        null -> null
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

private val LIVE_STATUS_STATE_FILTER_OPTIONS: List<Pair<LiveStatusStateFilter, Int>> = listOf(
    LiveStatusStateFilter.ALL to R.string.live_status_filter_status_all,
    LiveStatusStateFilter.OPEN_ONLY to R.string.live_status_filter_status_open,
    LiveStatusStateFilter.ISSUES_ONLY to R.string.live_status_filter_status_issues
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResortLiveStatusSheetContent(
    state: ResortLiveStatusUiState,
    onRefreshClick: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onSelectKindFilter: (LiveStatusKindFilter) -> Unit,
    onSelectStateFilter: (LiveStatusStateFilter) -> Unit,
    modifier: Modifier = Modifier,
    onSelectCountryFilter: ((ResortCountry?) -> Unit)? = null,
    onSelectRegionalPreset: ((RegionalSkiResortPreset) -> Unit)? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    onTogglePinActivePreset: (() -> Unit)? = null
) {
    val snapshot = state.snapshot
    var showResortPicker by rememberSaveable { mutableStateOf(false) }
    val keyedFacilities = remember(state.filteredFacilities) {
        val rows = state.filteredFacilities
        val seenCounts = HashMap<String, Int>(rows.size)
        rows.map { item ->
            val baseKey = "${item.kind.name}_${item.ref.orEmpty()}_${item.name}_${item.osmWayIds.firstOrNull() ?: 0L}"
            val occurrence = (seenCounts[baseKey] ?: 0) + 1
            seenCounts[baseKey] = occurrence
            "$baseKey#$occurrence" to item
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        // Fixed compact header row (clickable resort switcher, map overlay icon, pin & refresh)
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
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val resortTitle = state.resortName.ifBlank { stringResource(R.string.live_status_sheet_title) }
                if (onSelectRegionalPreset != null) {
                    ResortHeaderSelectorButton(
                        title = resortTitle,
                        onClick = { showResortPicker = true }
                    )
                } else {
                    Text(
                        text = resortTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val subtitle = snapshot?.let { snap ->
                    val ageMin = ((System.currentTimeMillis() - snap.fetchedAtEpochMs).coerceAtLeast(0L) / 60_000L).toInt()
                    when {
                        ageMin < 1 -> stringResource(R.string.live_status_age_just_now)
                        ageMin < 60 -> stringResource(R.string.live_status_age_minutes, ageMin)
                        else -> stringResource(R.string.live_status_age_hours, (ageMin / 60).coerceAtLeast(1))
                    }
                } ?: stringResource(R.string.live_status_sheet_title)

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Compact map overlay toggle right in the header (replaces full-width toggle row)
                Surface(
                    onClick = { onToggleOverlay(!state.showStatusOverlayOnMap) },
                    modifier = Modifier.size(36.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = if (state.showStatusOverlayOnMap) GlacierCyan.copy(alpha = 0.16f) else SurfaceCard,
                    border = BorderStroke(
                        1.dp,
                        if (state.showStatusOverlayOnMap) GlacierCyan else BorderSubtle
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Layers,
                            contentDescription = stringResource(R.string.live_status_map_overlay_toggle),
                            tint = if (state.showStatusOverlayOnMap) GlacierCyan else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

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
                            shape = RoundedCornerShape(12.dp),
                            color = SignalAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = SignalAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.live_status_wind_advisory_high_title, windDisplay),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SignalAmber,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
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
                                label = stringResource(R.string.live_status_filter_lifts),
                                value = "${snapshot.openLiftsCount}/${snapshot.totalLiftsCount}",
                                accent = AlpineGreen,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (state.showPisteStatus && snapshot.totalPistesCount > 0) {
                            StatusSummaryTile(
                                label = stringResource(R.string.live_status_filter_pistes),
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
                    val kindOptions = remember(state.showLiftStatus, state.showPisteStatus) {
                        buildList {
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
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            items = kindOptions,
                            key = { (kindOpt, _) -> "kind_${kindOpt.name}" }
                        ) { (kindOpt, resId) ->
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

                        items(
                            items = LIVE_STATUS_STATE_FILTER_OPTIONS,
                            key = { (stOpt, _) -> "state_${stOpt.name}" }
                        ) { (stOpt, resId) ->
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

                if (keyedFacilities.isEmpty()) {
                    item(key = "facilities_empty") {
                        Text(
                            text = stringResource(R.string.live_status_empty_filtered),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                } else {
                    items(
                        items = keyedFacilities,
                        key = { (stableKey, _) -> stableKey },
                        contentType = { "facility_row" }
                    ) { (_, facility) ->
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

    if (showResortPicker && onSelectRegionalPreset != null) {
        val pickerItems = remember(state.liveFeedPresets, state.activePresetId, state.pinnedPresetIds) {
            state.liveFeedPresets.map { preset ->
                ResortPickerItemUi(
                    id = preset.id,
                    title = preset.name,
                    subtitle = "${preset.mountainRange} · ${preset.country.isoCode}",
                    isSelected = preset.id == state.activePresetId,
                    isPinned = preset.id in state.pinnedPresetIds
                )
            }
        }
        RegionalResortPickerBottomSheet(
            title = stringResource(R.string.resort_picker_title),
            selectedCountryFilter = state.selectedCountryFilter,
            searchQuery = state.searchQuery,
            items = pickerItems,
            onSelectCountryFilter = { country -> onSelectCountryFilter?.invoke(country) },
            onSearchQueryChange = { q -> onSearchQueryChange?.invoke(q) },
            onSelectResort = { resortId ->
                state.liveFeedPresets.firstOrNull { it.id == resortId }?.let(onSelectRegionalPreset)
            },
            onDismiss = { showResortPicker = false }
        )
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
    val valueStyle = if (value.length > 7) {
        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    } else {
        telemetryType.bentoKpiValue
    }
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
                style = valueStyle,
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
