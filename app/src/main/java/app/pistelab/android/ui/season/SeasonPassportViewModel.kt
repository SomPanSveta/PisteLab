package app.pistelab.android.ui.season

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.export.GpxShareHelper
import app.pistelab.android.data.export.SeasonCardGenerator
import app.pistelab.android.data.export.SeasonCardRenderSpec
import app.pistelab.android.data.remote.osm.ResortExplorerRepository
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.engine.PisteDifficultyDistribution
import app.pistelab.android.domain.engine.PisteDifficultyStatsCalculator
import app.pistelab.android.domain.export.EncodedGpxPayload
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.resort.ResortQuickCompletionBadge
import app.pistelab.android.domain.season.GeoCentroid
import app.pistelab.android.domain.season.SeasonComparison
import app.pistelab.android.domain.season.SeasonCsvExporter
import app.pistelab.android.domain.season.SeasonPassportCalculator
import app.pistelab.android.domain.season.SeasonPassportReport
import app.pistelab.android.domain.season.SkiSeasonKey
import app.pistelab.android.ui.components.PisteDistributionUi
import app.pistelab.android.ui.components.toUi
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.map.MapAnnotationPin
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SeasonPassportEvent {
    data class LaunchCsvShareChooser(val chooserIntent: Intent) : SeasonPassportEvent
    data class ShowSnackbar(val message: UiText) : SeasonPassportEvent
}

@Immutable
data class SeasonPassportOptionUi(
    val season: SkiSeasonKey?, // null = All Seasons
    val label: UiText,
    val isSelected: Boolean
)

@Immutable
data class SeasonDeltaItemUi(
    val label: UiText,
    val deltaText: UiText,
    val isPositive: Boolean,
    val isNeutral: Boolean
)

@Immutable
data class SeasonComparisonUi(
    val previousSeasonLabel: String,
    val hasPreviousSeasonData: Boolean,
    val deltas: List<SeasonDeltaItemUi>
)

@Immutable
data class MonthlyBarItemUi(
    val key: String,
    val monthLabel: String,
    val verticalDisplayValue: Float,
    val distanceDisplayValue: Float,
    val verticalCompactText: String,
    val distanceCompactText: String,
    val skiDays: Int
)

@Immutable
data class ResortPassportItemUi(
    val key: String,
    val resortName: String,
    val centroid: GeoCentroid?,
    val visitsText: UiText,
    val verticalDrop: FormattedQuantity,
    val cleanDistance: FormattedQuantity,
    val maxSpeed: FormattedQuantity,
    val lastVisitedText: String,
    val latestSessionId: String,
    val quickCompletionBadge: ResortQuickCompletionBadge? = null
)

@Immutable
data class SkiCalendarDayUi(
    val date: LocalDate,
    val dayOfMonth: Int,
    val primarySessionId: String,
    val sessionCount: Int,
    val intensity: Float,
    val verticalDrop: FormattedQuantity
)

@Immutable
data class SkiCalendarMonthUi(
    val yearMonth: YearMonth,
    val monthTitle: String,
    val leadingEmptyCells: Int,
    val daysInMonth: Int,
    val skiDaysByDay: Map<Int, SkiCalendarDayUi>
)

@Immutable
data class SeasonPassportUiState(
    val seasonOptions: List<SeasonPassportOptionUi> = emptyList(),
    val selectedSeasonTitle: UiText = UiText.StringResource(R.string.season_passport_all_seasons),
    val hasSessions: Boolean = false,
    val totalSkiDaysText: UiText = UiText.pluralResource(R.plurals.sessions_count, 0, 0),
    val totalVerticalDrop: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val totalCleanDistance: FormattedQuantity = UnitFormatter.formatDistance(0.0, MeasurementSystem.METRIC),
    val totalRunsText: UiText = UiText.pluralResource(R.plurals.runs_count, 0, 0),
    val maxSpeed: FormattedQuantity = UnitFormatter.formatDetailSpeed(0f, MeasurementSystem.METRIC),
    val activeSkiDurationText: UiText = UnitFormatter.formatDuration(0L),
    val comparison: SeasonComparisonUi? = null,
    val pisteDistribution: PisteDistributionUi? = null,
    val chartUnitResId: Int = R.string.unit_km,
    val monthlyBars: List<MonthlyBarItemUi> = emptyList(),
    val resortPassports: List<ResortPassportItemUi> = emptyList(),
    val resortMapPins: List<MapAnnotationPin> = emptyList(),
    val calendarMonths: List<SkiCalendarMonthUi> = emptyList(),
    val selectedCalendarMonthIndex: Int = 0,
    val isExportingCsv: Boolean = false,
    val canExportCsv: Boolean = false,
    val totalSkiDays: Int = 0,
    val totalRuns: Int = 0,
    val isSharingSeasonCard: Boolean = false
)

private sealed interface PassportSeasonSelection {
    data object DefaultLatest : PassportSeasonSelection
    data object AllSeasons : PassportSeasonSelection
    data class Specific(val season: SkiSeasonKey) : PassportSeasonSelection
}

private data class LocalPassportControls(
    val seasonSelection: PassportSeasonSelection = PassportSeasonSelection.DefaultLatest,
    val selectedCalendarMonth: YearMonth? = null,
    val isExportingCsv: Boolean = false,
    val isSharingSeasonCard: Boolean = false
)

@HiltViewModel
class SeasonPassportViewModel @Inject constructor(
    private val skiSessionRepository: SkiSessionRepository,
    private val gearRepository: GearRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val gpxShareHelper: GpxShareHelper,
    private val seasonCardGenerator: SeasonCardGenerator,
    private val resortExplorerRepository: ResortExplorerRepository,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val controlsFlow = MutableStateFlow(LocalPassportControls())
    private val quickCompletionBadgesFlow = MutableStateFlow<Map<String, ResortQuickCompletionBadge>>(
        cachedQuickCompletionBadgesSnapshot
    )

    private val eventChannel = Channel<SeasonPassportEvent>(capacity = Channel.BUFFERED)
    val events: Flow<SeasonPassportEvent> = eventChannel.receiveAsFlow()

    private data class ComputedPassportSnapshot(
        val resolvedSeason: SkiSeasonKey?,
        val report: SeasonPassportReport,
        val pisteDistribution: PisteDifficultyDistribution
    )

    private val silhouettesFlow: Flow<Map<String, List<SessionSilhouetteSample>>> =
        skiSessionRepository.observeAllSessionSilhouettePoints()
            .onStart { emit(emptyMap()) }
            .distinctUntilChanged()

    private val passportSnapshotFlow: Flow<ComputedPassportSnapshot> = combine(
        skiSessionRepository.observeAllSessions(),
        silhouettesFlow,
        controlsFlow.map { it.seasonSelection }.distinctUntilChanged()
    ) { allSessions, silhouettesBySession, seasonSelection ->
        val completed = allSessions.filter { !it.isRecording }
        val fallbackEpochMs = System.currentTimeMillis()
        val availableSeasons = SeasonPassportCalculator.availableSeasons(
            sessions = completed,
            fallbackEpochMs = fallbackEpochMs
        )
        val resolvedSeason = resolveSelectedSeason(seasonSelection, availableSeasons)
        val centroidsBySession = resolveSessionCentroids(completed, silhouettesBySession)
        val report = SeasonPassportCalculator.compute(
            sessions = completed,
            selectedSeason = resolvedSeason,
            sessionCentroids = centroidsBySession,
            fallbackEpochMs = fallbackEpochMs
        )
        val seasonSessionIds = report.sessions.mapTo(HashSet(report.sessions.size)) { it.id }
        val seasonRuns = if (seasonSessionIds.isNotEmpty()) {
            runCatching { skiSessionRepository.getAllValidSkiRuns() }
                .getOrDefault(emptyList())
                .filter { it.sessionId in seasonSessionIds }
        } else {
            emptyList()
        }
        val pisteDistribution = PisteDifficultyStatsCalculator.compute(
            segments = seasonRuns,
            fallbackEasyMeters = report.sessions.sumOf { it.easyDistanceMeters },
            fallbackIntermediateMeters = report.sessions.sumOf { it.intermediateDistanceMeters },
            fallbackAdvancedMeters = report.sessions.sumOf { it.advancedDistanceMeters },
            fallbackFreerideMeters = report.sessions.sumOf { it.freerideDistanceMeters }
        )
        ComputedPassportSnapshot(
            resolvedSeason = resolvedSeason,
            report = report,
            pisteDistribution = pisteDistribution
        )
    }
        .distinctUntilChanged()
        .flowOn(defaultDispatcher)
        .shareIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            replay = 1
        )

    init {
        viewModelScope.launch(defaultDispatcher) {
            passportSnapshotFlow
                .map { snapshot ->
                    snapshot.resolvedSeason to snapshot.report.resortPassports.map {
                        it.resortName to it.centroid
                    }
                }
                .distinctUntilChanged()
                .collect { (resolvedSeason, resorts) ->
                    if (resorts.isEmpty()) return@collect
                    val badgeResults = coroutineScope {
                        resorts.map { (resortName, centroid) ->
                            async {
                                val badge = runCatching {
                                    resortExplorerRepository.computeQuickCompletionForResort(
                                        resortName = resortName,
                                        centroid = centroid,
                                        selectedSeason = resolvedSeason
                                    )
                                }.getOrNull()
                                quickCompletionKey(resolvedSeason, resortName) to badge
                            }
                        }.awaitAll()
                    }

                    val updated = LinkedHashMap<String, ResortQuickCompletionBadge>(
                        quickCompletionBadgesFlow.value
                    )
                    var changed = false
                    for ((cacheKey, badge) in badgeResults) {
                        if (badge != null) {
                            if (updated[cacheKey] != badge) {
                                updated[cacheKey] = badge
                                changed = true
                            }
                        } else if (updated.remove(cacheKey) != null) {
                            changed = true
                        }
                    }
                    if (changed) {
                        val immutableCopy = updated.toMap()
                        cachedQuickCompletionBadgesSnapshot = immutableCopy
                        quickCompletionBadgesFlow.value = immutableCopy
                    }
                }
        }
    }

    val uiState: StateFlow<SeasonPassportUiState> = combine(
        passportSnapshotFlow,
        userPreferencesRepository.userPreferences,
        controlsFlow,
        quickCompletionBadgesFlow
    ) { snapshot, prefs, controls, quickBadges ->
        buildUiState(
            resolvedSeason = snapshot.resolvedSeason,
            report = snapshot.report,
            pisteDistribution = snapshot.pisteDistribution,
            measurement = prefs.measurementSystem,
            pisteColorScheme = prefs.pisteColorScheme,
            controls = controls,
            quickCompletionBadges = quickBadges
        )
    }
        .onEach { state ->
            if (!state.isExportingCsv && !state.isSharingSeasonCard) {
                lastPassportUiSnapshot = state
            }
        }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = lastPassportUiSnapshot?.copy(
                isExportingCsv = false,
                isSharingSeasonCard = false
            ) ?: SeasonPassportUiState()
        )

    fun onSelectSeason(season: SkiSeasonKey?) {
        val next = if (season == null) {
            PassportSeasonSelection.AllSeasons
        } else {
            PassportSeasonSelection.Specific(season)
        }
        controlsFlow.update {
            it.copy(
                seasonSelection = next,
                selectedCalendarMonth = null
            )
        }
    }

    fun onSelectCalendarMonth(yearMonth: YearMonth) {
        controlsFlow.update { it.copy(selectedCalendarMonth = yearMonth) }
    }

    fun onExportCsvClick() {
        if (controlsFlow.value.isExportingCsv) return
        viewModelScope.launch {
            controlsFlow.update { it.copy(isExportingCsv = true) }
            runCatching {
                val preparedPayload = withContext(defaultDispatcher) {
                    val allSessions = skiSessionRepository.observeAllSessions().first()
                    val gears: List<SkiGear> = gearRepository.gearItems.first()
                    val gearMap = gears.associate { it.id to it.name }
                    val completed = allSessions.filter { !it.isRecording }
                    val available = SeasonPassportCalculator.availableSeasons(
                        sessions = completed,
                        fallbackEpochMs = System.currentTimeMillis()
                    )
                    val resolvedSeason = resolveSelectedSeason(
                        selection = controlsFlow.value.seasonSelection,
                        available = available
                    )
                    val report = SeasonPassportCalculator.compute(
                        sessions = completed,
                        selectedSeason = resolvedSeason,
                        fallbackEpochMs = System.currentTimeMillis()
                    )
                    if (report.sessions.isEmpty()) {
                        null
                    } else {
                        val csvContent = SeasonCsvExporter.export(
                            sessions = report.sessions,
                            gearNameById = gearMap
                        )
                        val fileName = SeasonCsvExporter.suggestedFileName(resolvedSeason)
                        EncodedGpxPayload(
                            fileName = fileName,
                            mimeType = CSV_MIME_TYPE,
                            bytes = csvContent.toByteArray(Charsets.UTF_8),
                            isGzipCompressed = false
                        )
                    }
                }

                if (preparedPayload == null) {
                    eventChannel.trySend(
                        SeasonPassportEvent.ShowSnackbar(
                            UiText.StringResource(R.string.season_export_csv_empty)
                        )
                    )
                    return@runCatching
                }

                val shareIntent = gpxShareHelper.prepareShareChooserIntent(
                    payload = preparedPayload,
                    chooserTitleResId = R.string.season_export_csv_chooser_title
                )
                eventChannel.trySend(SeasonPassportEvent.LaunchCsvShareChooser(shareIntent))
            }.onFailure {
                eventChannel.trySend(
                    SeasonPassportEvent.ShowSnackbar(
                        UiText.StringResource(R.string.season_export_csv_failed)
                    )
                )
            }
            controlsFlow.update { it.copy(isExportingCsv = false) }
        }
    }

    /**
     * Renders the already localized [spec] into a PNG Season Card and opens the Android share sheet.
     */
    fun onShareSeasonCardClick(spec: SeasonCardRenderSpec) {
        if (controlsFlow.value.isSharingSeasonCard) return
        viewModelScope.launch {
            controlsFlow.update { it.copy(isSharingSeasonCard = true) }
            runCatching {
                seasonCardGenerator.prepareShareIntent(spec)
            }.onSuccess { shareIntent ->
                eventChannel.trySend(SeasonPassportEvent.LaunchCsvShareChooser(shareIntent))
            }.onFailure {
                eventChannel.trySend(
                    SeasonPassportEvent.ShowSnackbar(
                        UiText.StringResource(R.string.season_card_share_failed)
                    )
                )
            }
            controlsFlow.update { it.copy(isSharingSeasonCard = false) }
        }
    }

    private fun resolveSessionCentroids(
        completedSessions: List<SkiSession>,
        silhouettesBySession: Map<String, List<SessionSilhouetteSample>>
    ): Map<String, GeoCentroid> {
        if (completedSessions.isEmpty()) return emptyMap()
        val result = HashMap<String, GeoCentroid>(completedSessions.size)
        for (session in completedSessions) {
            val cacheKey = "${session.id}:${session.trimStartTimeMs}:${session.trimEndTimeMs}"
            val cached = cachedCentroidsBySessionKey[cacheKey]
            if (cached != null) {
                result[session.id] = cached
                continue
            }
            val samples = silhouettesBySession[session.id]
            if (samples.isNullOrEmpty()) continue
            val centroid = computeCentroidFast(samples)
            if (centroid != null) {
                if (cachedCentroidsBySessionKey.size >= MAX_CACHED_CENTROIDS) {
                    cachedCentroidsBySessionKey.clear()
                }
                cachedCentroidsBySessionKey[cacheKey] = centroid
                result[session.id] = centroid
            }
        }
        return result
    }

    private fun computeCentroidFast(samples: List<SessionSilhouetteSample>): GeoCentroid? {
        var latSum = 0.0
        var lonSum = 0.0
        var validCount = 0
        for (pt in samples) {
            if (pt.latitude.isFinite() && pt.longitude.isFinite() &&
                pt.latitude in -90.0..90.0 && pt.longitude in -180.0..180.0
            ) {
                latSum += pt.latitude
                lonSum += pt.longitude
                validCount++
            }
        }
        if (validCount == 0) return null
        return GeoCentroid(
            latitude = latSum / validCount.toDouble(),
            longitude = lonSum / validCount.toDouble()
        ).takeIf { it.isValid() }
    }

    private fun buildUiState(
        resolvedSeason: SkiSeasonKey?,
        report: SeasonPassportReport,
        pisteDistribution: PisteDifficultyDistribution,
        measurement: MeasurementSystem,
        pisteColorScheme: PisteColorScheme,
        controls: LocalPassportControls,
        quickCompletionBadges: Map<String, ResortQuickCompletionBadge>
    ): SeasonPassportUiState {
        val locale = Locale.getDefault()

        val seasonOptions = buildList {
            report.availableSeasons.forEach { key ->
                add(
                    SeasonPassportOptionUi(
                        season = key,
                        label = UiText.DynamicString(key.label),
                        isSelected = resolvedSeason == key
                    )
                )
            }
            add(
                SeasonPassportOptionUi(
                    season = null,
                    label = UiText.StringResource(R.string.season_passport_all_seasons),
                    isSelected = resolvedSeason == null
                )
            )
        }

        val resolvedUnits = UnitFormatter.resolveMeasurementSystem(measurement, locale)
        val isImperial = resolvedUnits == ResolvedMeasurementSystem.IMPERIAL

        val monthlyBars = report.monthlyBreakdown.map { bucket ->
            val monthName = Month.of(bucket.month).getDisplayName(TextStyle.SHORT, locale)
            val verticalDisplay = if (isImperial) {
                (bucket.verticalDropMeters * FEET_PER_METER).toFloat()
            } else {
                bucket.verticalDropMeters.toFloat()
            }
            val distanceDisplay = if (isImperial) {
                (bucket.cleanDistanceMeters / METERS_PER_MILE).toFloat()
            } else {
                (bucket.cleanDistanceMeters / METERS_PER_KM).toFloat()
            }
            MonthlyBarItemUi(
                key = "${bucket.year}-${bucket.month}",
                monthLabel = monthName,
                verticalDisplayValue = verticalDisplay,
                distanceDisplayValue = distanceDisplay,
                verticalCompactText = formatCompactVertical(verticalDisplay),
                distanceCompactText = UnitFormatter.formatDecimal(
                    value = distanceDisplay.toDouble(),
                    fractionDigits = if (distanceDisplay >= 100f) 0 else 1,
                    locale = locale
                ),
                skiDays = bucket.skiDays
            )
        }

        val chartUnitResId = if (isImperial) R.string.unit_mi else R.string.unit_km

        val resortPassportsUi = report.resortPassports.map { entry ->
            ResortPassportItemUi(
                key = entry.resortName.lowercase(Locale.ROOT),
                resortName = entry.resortName,
                centroid = entry.centroid,
                visitsText = UiText.pluralResource(
                    R.plurals.season_passport_visits_count,
                    entry.visitCount,
                    entry.visitCount
                ),
                verticalDrop = UnitFormatter.formatAltitude(entry.totalVerticalDropMeters, measurement, locale),
                cleanDistance = UnitFormatter.formatDistance(entry.totalCleanDistanceMeters, measurement, locale),
                maxSpeed = UnitFormatter.formatDetailSpeed(entry.maxSpeedMps, measurement, locale),
                lastVisitedText = UnitFormatter.formatDate(entry.lastVisitedEpochMs, locale),
                latestSessionId = entry.latestSessionId,
                quickCompletionBadge = quickCompletionBadges[quickCompletionKey(resolvedSeason, entry.resortName)]
            )
        }

        val resortMapPins = report.resortPassports.mapIndexedNotNull { idx, entry ->
            val c = entry.centroid ?: return@mapIndexedNotNull null
            MapAnnotationPin(
                id = "resort_${idx}_${entry.resortName}",
                latitude = c.latitude,
                longitude = c.longitude,
                label = "${entry.resortName} (${entry.visitCount})",
                accentHex = PIN_PALETTE[idx % PIN_PALETTE.size]
            )
        }

        val monthTitleFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
        val calendarMonthsUi = report.calendarMonths.map { ym ->
            val firstDay = ym.atDay(1)
            val leadingEmpty = (firstDay.dayOfWeek.value - 1).coerceIn(0, 6) // Monday = 0
            val skiDaysForMonth = buildMap<Int, SkiCalendarDayUi> {
                for (dayNum in 1..ym.lengthOfMonth()) {
                    val date = ym.atDay(dayNum)
                    val entry = report.calendarDays[date] ?: continue
                    put(
                        dayNum,
                        SkiCalendarDayUi(
                            date = date,
                            dayOfMonth = dayNum,
                            primarySessionId = entry.primarySessionId,
                            sessionCount = entry.sessionIds.size,
                            intensity = entry.intensity,
                            verticalDrop = UnitFormatter.formatAltitude(
                                meters = entry.totalVerticalDropMeters,
                                preference = measurement,
                                locale = locale
                            )
                        )
                    )
                }
            }
            SkiCalendarMonthUi(
                yearMonth = ym,
                monthTitle = ym.format(monthTitleFormatter)
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() },
                leadingEmptyCells = leadingEmpty,
                daysInMonth = ym.lengthOfMonth(),
                skiDaysByDay = skiDaysForMonth
            )
        }

        val selectedMonthIdx = resolveCalendarMonthIndex(
            months = calendarMonthsUi,
            explicitSelection = controls.selectedCalendarMonth
        )

        val comparisonUi = report.comparison?.let { comp ->
            buildComparisonUi(comp, measurement, locale)
        }

        val titleText = if (resolvedSeason != null) {
            UiText.StringResource(R.string.history_season_card_title, listOf(resolvedSeason.label))
        } else {
            UiText.StringResource(R.string.season_passport_all_seasons)
        }

        val primaryCentroid = report.resortPassports.firstOrNull()?.centroid
        val pisteDistributionUi = pisteDistribution.toUi(
            measurement = measurement,
            schemePreference = pisteColorScheme,
            latitude = primaryCentroid?.latitude,
            longitude = primaryCentroid?.longitude
        )

        return SeasonPassportUiState(
            seasonOptions = seasonOptions,
            selectedSeasonTitle = titleText,
            hasSessions = report.sessions.isNotEmpty(),
            totalSkiDaysText = UiText.pluralResource(
                R.plurals.sessions_count,
                report.totalSkiDays,
                report.totalSkiDays
            ),
            totalVerticalDrop = UnitFormatter.formatAltitude(report.totalVerticalDropMeters, measurement, locale),
            totalCleanDistance = UnitFormatter.formatDistance(report.totalCleanDistanceMeters, measurement, locale),
            totalRunsText = UiText.pluralResource(R.plurals.runs_count, report.totalRuns, report.totalRuns),
            maxSpeed = UnitFormatter.formatDetailSpeed(report.maxSpeedMps, measurement, locale),
            activeSkiDurationText = UnitFormatter.formatDuration(report.activeSkiDurationMs),
            comparison = comparisonUi,
            pisteDistribution = pisteDistributionUi,
            chartUnitResId = chartUnitResId,
            monthlyBars = monthlyBars,
            resortPassports = resortPassportsUi,
            resortMapPins = resortMapPins,
            calendarMonths = calendarMonthsUi,
            selectedCalendarMonthIndex = selectedMonthIdx,
            isExportingCsv = controls.isExportingCsv,
            canExportCsv = report.sessions.isNotEmpty(),
            totalSkiDays = report.totalSkiDays,
            totalRuns = report.totalRuns,
            isSharingSeasonCard = controls.isSharingSeasonCard
        )
    }

    private fun buildComparisonUi(
        comp: SeasonComparison,
        measurement: MeasurementSystem,
        locale: Locale
    ): SeasonComparisonUi {
        val resolved = UnitFormatter.resolveMeasurementSystem(measurement, locale)
        val isImperial = resolved == ResolvedMeasurementSystem.IMPERIAL

        val daysDeltaStr = when {
            comp.deltaSkiDays > 0 -> "+${comp.deltaSkiDays}"
            else -> comp.deltaSkiDays.toString()
        }

        val distDeltaValue = if (isImperial) {
            comp.deltaCleanDistanceMeters / METERS_PER_MILE
        } else {
            comp.deltaCleanDistanceMeters / METERS_PER_KM
        }
        val distUnit = UiText.StringResource(if (isImperial) R.string.unit_mi else R.string.unit_km)
        val distDeltaText = UiText.StringResource(
            R.string.format_value_with_unit,
            listOf(UnitFormatter.formatSignedDecimal(distDeltaValue, fractionDigits = 1, locale = locale), distUnit)
        )

        val speedDeltaValue = if (isImperial) {
            comp.deltaMaxSpeedMps * MPS_TO_MPH
        } else {
            comp.deltaMaxSpeedMps * MPS_TO_KMH
        }
        val speedUnit = UiText.StringResource(if (isImperial) R.string.unit_mph else R.string.unit_kmh)
        val speedDeltaText = UiText.StringResource(
            R.string.format_value_with_unit,
            listOf(UnitFormatter.formatSignedDecimal(speedDeltaValue, fractionDigits = 1, locale = locale), speedUnit)
        )

        return SeasonComparisonUi(
            previousSeasonLabel = comp.previousSeason.label,
            hasPreviousSeasonData = comp.hasPreviousSeasonData,
            deltas = listOf(
                SeasonDeltaItemUi(
                    label = UiText.StringResource(R.string.history_season_metric_days),
                    deltaText = UiText.DynamicString(daysDeltaStr),
                    isPositive = comp.deltaSkiDays > 0,
                    isNeutral = comp.deltaSkiDays == 0
                ),
                SeasonDeltaItemUi(
                    label = UiText.StringResource(R.string.history_season_metric_distance),
                    deltaText = distDeltaText,
                    isPositive = comp.deltaCleanDistanceMeters > 50.0,
                    isNeutral = abs(comp.deltaCleanDistanceMeters) <= 50.0
                ),
                SeasonDeltaItemUi(
                    label = UiText.StringResource(R.string.history_season_record_max_speed),
                    deltaText = speedDeltaText,
                    isPositive = comp.deltaMaxSpeedMps > 0.05f,
                    isNeutral = abs(comp.deltaMaxSpeedMps) <= 0.05f
                )
            )
        )
    }

    private fun quickCompletionKey(season: SkiSeasonKey?, resortName: String): String =
        "${season?.startYear ?: "all"}::${resortName.trim().lowercase(Locale.ROOT)}"

    private fun resolveSelectedSeason(
        selection: PassportSeasonSelection,
        available: List<SkiSeasonKey>
    ): SkiSeasonKey? = when (selection) {
        PassportSeasonSelection.DefaultLatest -> available.firstOrNull()
        PassportSeasonSelection.AllSeasons -> null
        is PassportSeasonSelection.Specific -> {
            if (selection.season in available) selection.season else available.firstOrNull()
        }
    }

    private fun resolveCalendarMonthIndex(
        months: List<SkiCalendarMonthUi>,
        explicitSelection: YearMonth?
    ): Int {
        if (months.isEmpty()) return 0
        if (explicitSelection != null) {
            val idx = months.indexOfFirst { it.yearMonth == explicitSelection }
            if (idx >= 0) return idx
        }
        val latestWithSkiDays = months.indexOfLast { it.skiDaysByDay.isNotEmpty() }
        if (latestWithSkiDays >= 0) return latestWithSkiDays
        val nowYm = YearMonth.now()
        val nowIdx = months.indexOfFirst { it.yearMonth == nowYm }
        return if (nowIdx >= 0) nowIdx else 0
    }

    private fun formatCompactVertical(displayValue: Float): String {
        if (displayValue <= 0f) return ""
        return if (displayValue >= 10_000f) {
            String.format(Locale.getDefault(), "%.0fk", displayValue / 1_000f)
        } else if (displayValue >= 1_000f) {
            String.format(Locale.getDefault(), "%.1fk", displayValue / 1_000f)
        } else {
            String.format(Locale.getDefault(), "%.0f", displayValue)
        }
    }

    companion object {
        private const val CSV_MIME_TYPE = "text/csv"
        private const val FEET_PER_METER = 3.28084
        private const val METERS_PER_KM = 1_000.0
        private const val METERS_PER_MILE = 1_609.344
        private const val MPS_TO_KMH = 3.6
        private const val MPS_TO_MPH = 2.23694
        private const val MAX_CACHED_CENTROIDS = 512
        private val PIN_PALETTE = listOf("#00E5FF", "#22E58A", "#FFB300", "#C084FC", "#FF5252")

        private val cachedCentroidsBySessionKey = ConcurrentHashMap<String, GeoCentroid>(64)

        @Volatile
        private var cachedQuickCompletionBadgesSnapshot: Map<String, ResortQuickCompletionBadge> =
            emptyMap()

        @Volatile
        private var lastPassportUiSnapshot: SeasonPassportUiState? = null
    }
}
