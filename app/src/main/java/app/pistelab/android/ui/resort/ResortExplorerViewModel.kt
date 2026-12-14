package app.pistelab.android.ui.resort

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.osm.ResortExplorerLoadResult
import app.pistelab.android.data.remote.osm.ResortExplorerRepository
import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.UserPreferences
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
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel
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
    val resolvedCentroid: GeoCentroid? = null,
    val isLoading: Boolean = true,
    val isRefreshingOsm: Boolean = false,
    val hasOsmData: Boolean = false,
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
    val completedPisteFeatureIds: Set<String> = emptySet(),
    val completionPisteFeatures: List<OsmFeature> = emptyList(),
    val mapBoundsCoordinates: List<GeoCoordinate> = emptyList()
) {
    val visiblePistes: List<ResortPisteRowUi>
        get() = when (selectedFilter) {
            ResortCompletionFilter.ALL -> allPistes
            ResortCompletionFilter.UNSKIED -> allPistes.filter { !it.isCompleted }
            ResortCompletionFilter.COMPLETED -> allPistes.filter { it.isCompleted }
        }

    val visibleLifts: List<ResortLiftRowUi>
        get() = when (selectedFilter) {
            ResortCompletionFilter.ALL -> allLifts
            ResortCompletionFilter.UNSKIED -> allLifts.filter { !it.isCompleted }
            ResortCompletionFilter.COMPLETED -> allLifts.filter { it.isCompleted }
        }
}

@HiltViewModel
class ResortExplorerViewModel @Inject constructor(
    private val resortExplorerRepository: ResortExplorerRepository,
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ResortExplorerUiState())
    val uiState: StateFlow<ResortExplorerUiState> = _uiState.asStateFlow()

    private val eventChannel = Channel<ResortExplorerEvent>(capacity = Channel.BUFFERED)
    val events: Flow<ResortExplorerEvent> = eventChannel.receiveAsFlow()

    private var initializedKey: String? = null
    private var activeResortName: String = ""
    private var explicitCentroid: GeoCentroid? = null
    private var activeSeason: SkiSeasonKey? = null

    fun initialize(
        resortName: String,
        latitude: Double? = null,
        longitude: Double? = null
    ) {
        val cleanName = resortName.trim()
        val candidateCentroid = if (latitude != null && longitude != null) {
            GeoCentroid(latitude, longitude).takeIf { it.isValid() }
        } else {
            null
        }
        val key = "$cleanName|${candidateCentroid?.latitude}|${candidateCentroid?.longitude}"
        if (initializedKey == key) return
        initializedKey = key
        activeResortName = cleanName
        explicitCentroid = candidateCentroid
        activeSeason = null
        loadData(forceRefreshOsm = false)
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
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun onRefreshOsmClick() {
        if (_uiState.value.isRefreshingOsm) return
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
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    resortName = activeResortName,
                    isLoading = !forceRefreshOsm && !it.hasOsmData,
                    isRefreshingOsm = forceRefreshOsm
                )
            }
            val prefs = runCatching { userPreferencesRepository.userPreferences.first() }
                .getOrDefault(UserPreferences())
            val result = runCatching {
                resortExplorerRepository.loadResortExplorer(
                    resortName = activeResortName,
                    centroid = explicitCentroid ?: _uiState.value.resolvedCentroid,
                    selectedSeason = activeSeason,
                    forceRefreshOsm = forceRefreshOsm
                )
            }.getOrNull()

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

            val mapped = mapLoadResultToUiState(
                previous = _uiState.value,
                result = result,
                measurement = prefs.measurementSystem,
                pisteColorScheme = prefs.pisteColorScheme
            )
            _uiState.value = mapped
        }
    }

    private fun mapLoadResultToUiState(
        previous: ResortExplorerUiState,
        result: ResortExplorerLoadResult,
        measurement: MeasurementSystem,
        pisteColorScheme: PisteColorScheme
    ): ResortExplorerUiState {
        val locale = Locale.getDefault()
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
