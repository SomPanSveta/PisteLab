package app.pistelab.android.ui.history

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.export.GpxImportOutcome
import app.pistelab.android.data.export.GpxSessionImporter
import app.pistelab.android.data.map.HistoryMapThumbnailRepository
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.strava.PreparedStravaWebUpload
import app.pistelab.android.data.remote.strava.StravaWebUploadCoordinator
import app.pistelab.android.data.remote.strava.StravaWebUploadPrepOutcome
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.engine.RunGroupingEngine
import app.pistelab.android.domain.engine.SeasonStatsCalculator
import app.pistelab.android.domain.engine.WinterSeason
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.detail.StravaWebDialogPhase
import app.pistelab.android.ui.detail.StravaWebUploadDialogUi
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.SnowConditionUiMapper
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class HistoryModeFilter {
    ALL,
    ALPINE,
    SKITOUR
}

object HistoryFilterEngine {
    fun extractResorts(sessions: List<SkiSession>): List<String> {
        return sessions.mapNotNull { it.resortName?.trim()?.takeIf { r -> r.isNotEmpty() } }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
    }

    fun filterSessions(
        sessions: List<SkiSession>,
        modeFilter: HistoryModeFilter,
        resortFilter: String?
    ): List<SkiSession> {
        val normalizedResort = resortFilter?.trim()?.takeIf { it.isNotEmpty() }
        return sessions.filter { session ->
            val modeMatches = when (modeFilter) {
                HistoryModeFilter.ALL -> true
                HistoryModeFilter.ALPINE -> session.mode == SkiMode.ALPINE
                HistoryModeFilter.SKITOUR -> session.mode == SkiMode.SKITOUR
            }
            val resortMatches = normalizedResort == null ||
                session.resortName?.trim()?.equals(normalizedResort, ignoreCase = true) == true
            modeMatches && resortMatches
        }
    }
}

sealed interface HistoryEvent {
    data class OpenImportedSessionDetail(val sessionId: String) : HistoryEvent
    data class LaunchSafCreateGpxDocument(val suggestedFileName: String) : HistoryEvent
    data class OpenExternalUrl(val url: String) : HistoryEvent
    data class ShowSnackbar(val message: UiText) : HistoryEvent
}

enum class PersonalBestKind {
    MAX_SPEED,
    LONGEST_DAY,
    MAX_DESCENT_DAY,
    LONGEST_RUN,
    MAX_SLOPE,
    TOP_RESORT
}

@Immutable
data class PersonalBestItemUi(
    val kind: PersonalBestKind,
    val label: UiText,
    val valueText: UiText,
    val subtitleText: UiText? = null,
    val targetSessionId: String? = null,
    val targetResortName: String? = null
)

@Immutable
data class SeasonOptionUi(
    val season: WinterSeason?, // null = All Seasons
    val label: UiText,
    val isSelected: Boolean
)

@Immutable
data class SeasonStatsCardUi(
    val cardTitle: UiText = UiText.StringResource(R.string.history_season_card_all_title),
    val skiDaysText: UiText = UiText.pluralResource(R.plurals.sessions_count, 0, 0),
    val totalCleanDistance: FormattedQuantity = UnitFormatter.formatDistance(0.0, MeasurementSystem.METRIC),
    val totalVerticalDrop: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val totalRunsText: UiText = UiText.pluralResource(R.plurals.runs_count, 0, 0),
    val maxSpeedRecord: FormattedQuantity = UnitFormatter.formatDetailSpeed(0f, MeasurementSystem.METRIC),
    val longestDayRecord: FormattedQuantity = UnitFormatter.formatDistance(0.0, MeasurementSystem.METRIC)
)

@Immutable
data class HistorySessionItemUi(
    val id: String,
    val rawTitle: String,
    val title: UiText,
    val resortSubtitle: String?,
    val dateText: String,
    val cleanDistance: FormattedQuantity,
    val verticalDrop: FormattedQuantity,
    val maxSpeed: FormattedQuantity,
    val runsCountText: UiText,
    val snowConditionLabel: UiText?,
    val runsAndSnowChipText: UiText,
    val silhouette: TrackSilhouetteUi?,
    val isMatchingOsm: Boolean = false,
    val isUploadedToStrava: Boolean = false,
    val isDirectStravaActivity: Boolean = false,
    val stravaTargetUrl: String? = null
)

@Immutable
data class HistoryUiState(
    val title: UiText = UiText.StringResource(R.string.history_screen_title),
    val totalSessionsText: UiText = UiText.pluralResource(R.plurals.sessions_count, 0, 0),
    val isImportingGpx: Boolean = false,
    val importProgressText: UiText? = null,
    val hasAnyRecordedSessions: Boolean = false,
    val canOpenGhostCompare: Boolean = false,
    val selectedModeFilter: HistoryModeFilter = HistoryModeFilter.ALL,
    val availableResorts: List<String> = emptyList(),
    val selectedResortFilter: String? = null,
    val hasActiveListFilter: Boolean = false,
    val seasonOptions: List<SeasonOptionUi> = emptyList(),
    val seasonStats: SeasonStatsCardUi = SeasonStatsCardUi(),
    val personalBests: List<PersonalBestItemUi> = emptyList(),
    val sessions: List<HistorySessionItemUi> = emptyList(),
    val pendingDeleteSession: HistorySessionItemUi? = null,
    val pendingRenameSession: HistorySessionItemUi? = null,
    val isPreparingStravaUpload: Boolean = false,
    val stravaWebSkipGuide: Boolean = false,
    val webUploadDialog: StravaWebUploadDialogUi? = null,
    val emptyTitle: UiText = UiText.StringResource(R.string.history_empty_title),
    val emptySubtitle: UiText = UiText.StringResource(R.string.history_empty_subtitle)
)

private sealed interface SeasonFilterSelection {
    data object DefaultLatest : SeasonFilterSelection
    data object AllSeasons : SeasonFilterSelection
    data class Specific(val season: WinterSeason) : SeasonFilterSelection
}

private data class LocalHistoryControls(
    val seasonSelection: SeasonFilterSelection = SeasonFilterSelection.DefaultLatest,
    val modeFilter: HistoryModeFilter = HistoryModeFilter.ALL,
    val resortFilter: String? = null,
    val pendingDeleteId: String? = null,
    val pendingRenameId: String? = null,
    val isImportingGpx: Boolean = false,
    val importProgressText: UiText? = null,
    val isPreparingStravaUpload: Boolean = false,
    val webUploadTargetSessionId: String? = null,
    val webUploadDialog: StravaWebUploadDialogUi? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val skiSessionRepository: SkiSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val gpxSessionImporter: GpxSessionImporter,
    private val osmPisteMatchingService: OsmPisteMatchingService,
    private val mapThumbnailRepository: HistoryMapThumbnailRepository,
    private val stravaWebUploadCoordinator: StravaWebUploadCoordinator,
    @DefaultDispatcher defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    private var pendingSafStravaUpload: Pair<String, StravaWebUploadPrepOutcome.RequiresSafDocument>? = null

    fun getCachedMapThumbnail(
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? = mapThumbnailRepository.getCachedThumbnail(viewport, isDarkTheme)

    suspend fun loadMapThumbnail(
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? = mapThumbnailRepository.loadThumbnail(viewport, isDarkTheme)

    private val localControlsFlow = MutableStateFlow(LocalHistoryControls())

    private val eventChannel = Channel<HistoryEvent>(capacity = Channel.BUFFERED)
    val events: Flow<HistoryEvent> = eventChannel.receiveAsFlow()

    private val runCountChecked = mutableSetOf<String>()

    init {
        // One-time repair: older saved sessions stored the fragmented per-piste run count.
        // Recompute the full top-to-bottom descent count from stored segments (no schema change).
        viewModelScope.launch(defaultDispatcher) {
            skiSessionRepository.observeAllSessions().collect { sessions ->
                for (s in sessions) {
                    if (s.isRecording || !runCountChecked.add(s.id)) continue
                    runCatching {
                        val segments = skiSessionRepository.getSegmentsForSession(s.id)
                        if (segments.isEmpty()) return@runCatching
                        val full = RunGroupingEngine.groupIntoFullDescents(segments).size
                        if (full != s.runCount) {
                            val fresh = skiSessionRepository.getSessionById(s.id) ?: return@runCatching
                            skiSessionRepository.upsertSession(fresh.copy(runCount = full))
                        }
                    }
                }
            }
        }
    }

    private val allValidRunsFlow: Flow<List<SessionSegment>> = skiSessionRepository
        .observeAllSessions()
        .mapLatest { skiSessionRepository.getAllValidSkiRuns() }

    val uiState: StateFlow<HistoryUiState> = combine(
        combine(
            skiSessionRepository.observeAllSessions(),
            skiSessionRepository.observeAllSessionSilhouettePoints(),
            allValidRunsFlow
        ) { sessions, silhouettes, validRuns ->
            Triple(sessions, silhouettes, validRuns)
        },
        userPreferencesRepository.userPreferences,
        osmPisteMatchingService.matchingSessionIds,
        localControlsFlow
    ) { (allSessions, silhouettesBySession, allValidRuns), prefs, matchingOsmIds, controls ->
        buildHistoryUiState(
            allSessions = allSessions,
            silhouettesBySession = silhouettesBySession,
            allValidRuns = allValidRuns,
            measurement = prefs.measurementSystem,
            slopeUnit = prefs.slopeUnit,
            stravaWebSkipGuide = prefs.stravaWebSkipGuide,
            matchingOsmIds = matchingOsmIds,
            controls = controls
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HistoryUiState()
        )

    private fun buildHistoryUiState(
        allSessions: List<SkiSession>,
        silhouettesBySession: Map<String, List<SessionSilhouetteSample>>,
        allValidRuns: List<SessionSegment>,
        measurement: MeasurementSystem,
        slopeUnit: SlopeUnit,
        stravaWebSkipGuide: Boolean,
        matchingOsmIds: Set<String>,
        controls: LocalHistoryControls
    ): HistoryUiState {
        val completedSessions = allSessions.filter { !it.isRecording }
        val totalValidRunsAcrossHistory = completedSessions.sumOf { it.runCount }

        val availableSeasons = SeasonStatsCalculator.availableSeasons(
            sessions = completedSessions,
            fallbackEpochMs = System.currentTimeMillis()
        )

        val resolvedSeason: WinterSeason? = when (val selection = controls.seasonSelection) {
            SeasonFilterSelection.DefaultLatest -> availableSeasons.firstOrNull()
            SeasonFilterSelection.AllSeasons -> null
            is SeasonFilterSelection.Specific -> {
                if (selection.season in availableSeasons) {
                    selection.season
                } else {
                    availableSeasons.firstOrNull()
                }
            }
        }

        val seasonOptions = buildList {
            availableSeasons.forEach { ws ->
                add(
                    SeasonOptionUi(
                        season = ws,
                        label = UiText.DynamicString(ws.label),
                        isSelected = resolvedSeason == ws
                    )
                )
            }
            if (availableSeasons.size > 1) {
                add(
                    SeasonOptionUi(
                        season = null,
                        label = UiText.StringResource(R.string.history_season_all),
                        isSelected = resolvedSeason == null
                    )
                )
            }
        }

        val summary = SeasonStatsCalculator.summarize(
            sessions = completedSessions,
            season = resolvedSeason,
            allValidRuns = allValidRuns
        )
        val sessionsById = summary.sessions.associateBy { it.id }
        val personalBestsUi = buildPersonalBestsUi(
            pb = summary.personalBests,
            sessionsById = sessionsById,
            measurement = measurement,
            slopeUnit = slopeUnit
        )

        val availableResorts = HistoryFilterEngine.extractResorts(summary.sessions)
        val activeResortFilter = controls.resortFilter?.takeIf { selected ->
            availableResorts.any { it.equals(selected, ignoreCase = true) }
        }
        val filteredSessions = HistoryFilterEngine.filterSessions(
            sessions = summary.sessions,
            modeFilter = controls.modeFilter,
            resortFilter = activeResortFilter
        )

        val cardTitle = if (resolvedSeason != null) {
            UiText.StringResource(
                resId = R.string.history_season_card_title,
                args = listOf(resolvedSeason.label)
            )
        } else {
            UiText.StringResource(R.string.history_season_card_all_title)
        }

        val statsUi = SeasonStatsCardUi(
            cardTitle = cardTitle,
            skiDaysText = UiText.pluralResource(
                R.plurals.sessions_count,
                summary.skiDaysCount,
                summary.skiDaysCount
            ),
            totalCleanDistance = UnitFormatter.formatDistance(
                meters = summary.totalSkiDistanceMeters,
                preference = measurement
            ),
            totalVerticalDrop = UnitFormatter.formatAltitude(
                meters = summary.totalDescentMeters,
                preference = measurement
            ),
            totalRunsText = UiText.pluralResource(
                R.plurals.runs_count,
                summary.totalRunCount,
                summary.totalRunCount
            ),
            maxSpeedRecord = UnitFormatter.formatDetailSpeed(
                speedMps = summary.maxSpeedMps,
                preference = measurement
            ),
            longestDayRecord = UnitFormatter.formatDistance(
                meters = summary.longestDayDistanceMeters,
                preference = measurement
            )
        )

        val items = filteredSessions.map { session ->
            val displayTitle = session.title.trim().ifBlank {
                session.resortName?.trim().orEmpty()
            }
            val resortSub = session.resortName?.trim()?.takeIf {
                it.isNotEmpty() && !it.equals(displayTitle, ignoreCase = true)
            }

            val runsText = UiText.pluralResource(
                R.plurals.runs_count,
                session.runCount,
                session.runCount
            )
            val snowLabel = session.snowCondition?.let {
                SnowConditionUiMapper.labelFor(it)
            }
            val chipText = if (snowLabel != null) {
                UiText.StringResource(
                    resId = R.string.history_runs_snow_chip_format,
                    args = listOf(runsText, snowLabel)
                )
            } else {
                runsText
            }

            val samples = silhouettesBySession[session.id].orEmpty()
            val silhouette = TrackSilhouetteBuilder.build(
                samples = samples,
                referenceMaxSpeedMps = session.maxSpeedMps
            )

            HistorySessionItemUi(
                id = session.id,
                rawTitle = displayTitle,
                title = UiText.DynamicString(displayTitle),
                resortSubtitle = resortSub,
                dateText = UnitFormatter.formatDate(session.startTimeEpochMs),
                cleanDistance = UnitFormatter.formatDistance(
                    meters = session.skiDistanceMeters,
                    preference = measurement
                ),
                verticalDrop = UnitFormatter.formatAltitude(
                    meters = session.totalDescentMeters,
                    preference = measurement
                ),
                maxSpeed = UnitFormatter.formatDetailSpeed(
                    speedMps = session.maxSpeedMps,
                    preference = measurement
                ),
                runsCountText = runsText,
                snowConditionLabel = snowLabel,
                runsAndSnowChipText = chipText,
                silhouette = silhouette,
                isMatchingOsm = session.id in matchingOsmIds,
                isUploadedToStrava = session.isUploadedToStrava,
                isDirectStravaActivity = session.hasDirectStravaActivityLink,
                stravaTargetUrl = StravaWebUploadCoordinator.resolveStravaTargetUrl(
                    session.stravaActivityId
                )
            )
        }

        val pendingDeleteItem = controls.pendingDeleteId?.let { id ->
            items.firstOrNull { it.id == id }
        }
        val pendingRenameItem = controls.pendingRenameId?.let { id ->
            items.firstOrNull { it.id == id }
        }
        val hasActiveFilter = controls.modeFilter != HistoryModeFilter.ALL || activeResortFilter != null

        return HistoryUiState(
            title = UiText.StringResource(R.string.history_screen_title),
            totalSessionsText = UiText.pluralResource(
                R.plurals.sessions_count,
                completedSessions.size,
                completedSessions.size
            ),
            isImportingGpx = controls.isImportingGpx,
            importProgressText = controls.importProgressText,
            hasAnyRecordedSessions = completedSessions.isNotEmpty(),
            canOpenGhostCompare = totalValidRunsAcrossHistory >= 2,
            selectedModeFilter = controls.modeFilter,
            availableResorts = availableResorts,
            selectedResortFilter = activeResortFilter,
            hasActiveListFilter = hasActiveFilter,
            seasonOptions = seasonOptions,
            seasonStats = statsUi,
            personalBests = personalBestsUi,
            sessions = items,
            pendingDeleteSession = pendingDeleteItem,
            pendingRenameSession = pendingRenameItem,
            isPreparingStravaUpload = controls.isPreparingStravaUpload,
            stravaWebSkipGuide = stravaWebSkipGuide,
            webUploadDialog = controls.webUploadDialog,
            emptyTitle = UiText.StringResource(
                if (hasActiveFilter && completedSessions.isNotEmpty()) {
                    R.string.history_filter_empty_title
                } else {
                    R.string.history_empty_title
                }
            ),
            emptySubtitle = UiText.StringResource(
                if (hasActiveFilter && completedSessions.isNotEmpty()) {
                    R.string.history_filter_empty_subtitle
                } else {
                    R.string.history_empty_subtitle
                }
            )
        )
    }

    fun onImportGpxUris(uris: List<Uri>) {
        if (uris.isEmpty() || localControlsFlow.value.isImportingGpx) return
        if (uris.size == 1) {
            onImportGpxUri(uris.first())
            return
        }
        viewModelScope.launch {
            localControlsFlow.update {
                it.copy(
                    isImportingGpx = true,
                    importProgressText = UiText.StringResource(
                        R.string.gpx_import_batch_progress_format,
                        listOf(1, uris.size)
                    )
                )
            }
            val summary = gpxSessionImporter.importMultipleFromUris(uris) { current, total ->
                localControlsFlow.update {
                    it.copy(
                        importProgressText = UiText.StringResource(
                            R.string.gpx_import_batch_progress_format,
                            listOf(current, total)
                        )
                    )
                }
            }
            localControlsFlow.update {
                it.copy(isImportingGpx = false, importProgressText = null)
            }
            eventChannel.trySend(
                HistoryEvent.ShowSnackbar(
                    UiText.StringResource(
                        resId = R.string.gpx_import_batch_summary_format,
                        args = listOf(
                            summary.importedSessionIds.size,
                            summary.duplicateSkippedCount,
                            summary.failedCount
                        )
                    )
                )
            )
        }
    }

    fun onImportGpxUri(uri: Uri) {
        if (localControlsFlow.value.isImportingGpx) return
        viewModelScope.launch {
            localControlsFlow.update { it.copy(isImportingGpx = true, importProgressText = null) }
            val outcome = gpxSessionImporter.importFromUri(uri)
            localControlsFlow.update { it.copy(isImportingGpx = false, importProgressText = null) }
            when (outcome) {
                is GpxImportOutcome.Success -> {
                    eventChannel.trySend(HistoryEvent.OpenImportedSessionDetail(outcome.sessionId))
                }
                GpxImportOutcome.DuplicateSkipped -> {
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.gpx_import_duplicate_skipped))
                    )
                }
                GpxImportOutcome.FileTooLarge -> {
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.gpx_import_error_too_large))
                    )
                }
                GpxImportOutcome.InvalidOrEmptyGpx -> {
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.gpx_import_error_invalid))
                    )
                }
                GpxImportOutcome.ReadFailure -> {
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.gpx_import_error_read))
                    )
                }
            }
        }
    }

    fun onSelectSeason(season: WinterSeason?) {
        val next = if (season == null) {
            SeasonFilterSelection.AllSeasons
        } else {
            SeasonFilterSelection.Specific(season)
        }
        localControlsFlow.update { it.copy(seasonSelection = next, resortFilter = null) }
    }

    fun onSelectModeFilter(modeFilter: HistoryModeFilter) {
        localControlsFlow.update { it.copy(modeFilter = modeFilter) }
    }

    fun onSelectResortFilter(resortName: String?) {
        localControlsFlow.update { current ->
            val next = if (current.resortFilter != null &&
                resortName != null &&
                current.resortFilter.equals(resortName, ignoreCase = true)
            ) {
                null
            } else {
                resortName
            }
            current.copy(resortFilter = next)
        }
    }

    fun onClearListFilters() {
        localControlsFlow.update { it.copy(modeFilter = HistoryModeFilter.ALL, resortFilter = null) }
    }

    fun onRequestRenameSession(sessionId: String) {
        localControlsFlow.update { it.copy(pendingRenameId = sessionId) }
    }

    fun onDismissRenameDialog() {
        localControlsFlow.update { it.copy(pendingRenameId = null) }
    }

    fun onConfirmRenameSession(newTitle: String) {
        val targetId = localControlsFlow.value.pendingRenameId ?: return
        val sanitized = newTitle.trim()
        localControlsFlow.update { it.copy(pendingRenameId = null) }
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            skiSessionRepository.renameSession(targetId, sanitized)
        }
    }

    fun onRequestDeleteSession(sessionId: String) {
        localControlsFlow.update { it.copy(pendingDeleteId = sessionId) }
    }

    fun onDismissDeleteDialog() {
        localControlsFlow.update { it.copy(pendingDeleteId = null) }
    }

    fun onConfirmDeleteSession() {
        val targetId = localControlsFlow.value.pendingDeleteId ?: return
        localControlsFlow.update { it.copy(pendingDeleteId = null) }
        viewModelScope.launch {
            skiSessionRepository.deleteSession(targetId)
        }
    }

    fun onAssistedStravaWebUploadClick(sessionId: String) {
        if (localControlsFlow.value.isPreparingStravaUpload || sessionId.isBlank()) return
        viewModelScope.launch {
            localControlsFlow.update {
                it.copy(isPreparingStravaUpload = true, webUploadTargetSessionId = sessionId)
            }
            val session = skiSessionRepository.getSessionById(sessionId)
            if (session == null) {
                localControlsFlow.update { it.copy(isPreparingStravaUpload = false) }
                return@launch
            }
            val points = skiSessionRepository.getTrackPoints(sessionId)
            val segments = skiSessionRepository.getSegmentsForSession(sessionId)
            val prefs = userPreferencesRepository.userPreferences.first()

            when (
                val outcome = stravaWebUploadCoordinator.prepareAssistedWebUpload(
                    session = session,
                    points = points,
                    segments = segments,
                    mode = GpxExportMode.FULL_DAY,
                    preferences = prefs
                )
            ) {
                is StravaWebUploadPrepOutcome.Ready -> {
                    presentPreparedStravaWebUpload(sessionId, outcome.prepared)
                }

                is StravaWebUploadPrepOutcome.RequiresSafDocument -> {
                    pendingSafStravaUpload = sessionId to outcome
                    localControlsFlow.update { it.copy(isPreparingStravaUpload = false) }
                    eventChannel.trySend(
                        HistoryEvent.LaunchSafCreateGpxDocument(outcome.payload.fileName)
                    )
                }

                StravaWebUploadPrepOutcome.EmptyTrack -> {
                    localControlsFlow.update { it.copy(isPreparingStravaUpload = false) }
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.export_error_empty_track))
                    )
                }

                StravaWebUploadPrepOutcome.PayloadTooLarge -> {
                    localControlsFlow.update { it.copy(isPreparingStravaUpload = false) }
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.export_error_payload_too_large))
                    )
                }

                StravaWebUploadPrepOutcome.SaveFailed -> {
                    localControlsFlow.update { it.copy(isPreparingStravaUpload = false) }
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.export_downloads_save_failed))
                    )
                }
            }
        }
    }

    fun onSafStravaGpxCreated(uri: Uri?) {
        val pending = pendingSafStravaUpload
        pendingSafStravaUpload = null
        if (uri == null || pending == null) return
        val (targetSessionId, req) = pending
        viewModelScope.launch {
            when (val res = stravaWebUploadCoordinator.completeSafWebUpload(uri, req)) {
                is StravaWebUploadPrepOutcome.Ready -> {
                    presentPreparedStravaWebUpload(targetSessionId, res.prepared)
                }
                else -> {
                    eventChannel.trySend(
                        HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.export_downloads_save_failed))
                    )
                }
            }
        }
    }

    private fun presentPreparedStravaWebUpload(
        sessionId: String,
        prepared: PreparedStravaWebUpload
    ) {
        val phase = if (prepared.skipGuideAndOpenDirectly) {
            StravaWebDialogPhase.AWAITING_CONFIRMATION
        } else {
            StravaWebDialogPhase.PRE_LAUNCH_GUIDE
        }
        localControlsFlow.update {
            it.copy(
                isPreparingStravaUpload = false,
                webUploadTargetSessionId = sessionId,
                webUploadDialog = StravaWebUploadDialogUi(
                    phase = phase,
                    savedDisplayPath = prepared.savedGpx.displayPath,
                    copiedDescription = prepared.copiedDescription,
                    uploadUrl = prepared.uploadUrl
                )
            )
        }
        if (prepared.skipGuideAndOpenDirectly) {
            eventChannel.trySend(HistoryEvent.OpenExternalUrl(prepared.uploadUrl))
        }
    }

    fun onToggleWebSkipGuide(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setStravaWebSkipGuide(enabled) }
    }

    fun onLaunchStravaWebUploaderFromDialog() {
        val dlg = localControlsFlow.value.webUploadDialog ?: return
        localControlsFlow.update {
            it.copy(webUploadDialog = dlg.copy(phase = StravaWebDialogPhase.AWAITING_CONFIRMATION))
        }
        eventChannel.trySend(HistoryEvent.OpenExternalUrl(dlg.uploadUrl))
    }

    fun onRecopyWebDescriptionFromDialog() {
        val dlg = localControlsFlow.value.webUploadDialog ?: return
        stravaWebUploadCoordinator.recopySummaryToClipboard(dlg.copiedDescription)
        eventChannel.trySend(
            HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.export_strava_web_copied_check))
        )
    }

    fun onConfirmManualStravaUploaded() {
        val targetId = localControlsFlow.value.webUploadTargetSessionId
        localControlsFlow.update { it.copy(webUploadDialog = null, webUploadTargetSessionId = null) }
        if (targetId.isNullOrBlank()) return
        viewModelScope.launch {
            stravaWebUploadCoordinator.markSessionUploadedManually(targetId)
            eventChannel.trySend(
                HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.export_strava_marked_uploaded_snackbar))
            )
        }
    }

    fun onDismissWebUploadDialog() {
        localControlsFlow.update { it.copy(webUploadDialog = null, webUploadTargetSessionId = null) }
    }

    private fun buildPersonalBestsUi(
        pb: SeasonStatsCalculator.PersonalBestsSummary,
        sessionsById: Map<String, SkiSession>,
        measurement: MeasurementSystem,
        slopeUnit: SlopeUnit
    ): List<PersonalBestItemUi> {
        if (!pb.hasAnyRecord) return emptyList()
        return buildList {
            pb.maxSpeedSessionId?.let { sid ->
                if (pb.maxSpeedMps > 0f) {
                    val s = sessionsById[sid]
                    add(
                        PersonalBestItemUi(
                            kind = PersonalBestKind.MAX_SPEED,
                            label = UiText.StringResource(R.string.history_pb_max_speed),
                            valueText = UnitFormatter.formatDetailSpeed(pb.maxSpeedMps, measurement).toUiText(),
                            subtitleText = s?.let { UiText.DynamicString(UnitFormatter.formatDate(it.startTimeEpochMs)) },
                            targetSessionId = sid
                        )
                    )
                }
            }
            pb.longestSingleRunSessionId?.let { sid ->
                if (pb.longestSingleRunMeters > 100.0) {
                    val s = sessionsById[sid]
                    val sub = pb.longestSingleRunPisteName
                        ?: s?.let { UnitFormatter.formatDate(it.startTimeEpochMs) }
                    add(
                        PersonalBestItemUi(
                            kind = PersonalBestKind.LONGEST_RUN,
                            label = UiText.StringResource(R.string.history_pb_longest_run),
                            valueText = UnitFormatter.formatDistance(
                                meters = pb.longestSingleRunMeters,
                                preference = measurement,
                                allowSubKilometerMeters = true
                            ).toUiText(),
                            subtitleText = sub?.let { UiText.DynamicString(it) },
                            targetSessionId = sid
                        )
                    )
                }
            }
            pb.maxDailyDescentSessionId?.let { sid ->
                if (pb.maxDailyDescentMeters > 0.0) {
                    val s = sessionsById[sid]
                    add(
                        PersonalBestItemUi(
                            kind = PersonalBestKind.MAX_DESCENT_DAY,
                            label = UiText.StringResource(R.string.history_pb_biggest_descent),
                            valueText = UnitFormatter.formatAltitude(pb.maxDailyDescentMeters, measurement).toUiText(),
                            subtitleText = s?.let { UiText.DynamicString(UnitFormatter.formatDate(it.startTimeEpochMs)) },
                            targetSessionId = sid
                        )
                    )
                }
            }
            pb.maxSlopeSessionId?.let { sid ->
                if (pb.maxSlopeDeg >= 5f) {
                    val s = sessionsById[sid]
                    add(
                        PersonalBestItemUi(
                            kind = PersonalBestKind.MAX_SLOPE,
                            label = UiText.StringResource(R.string.history_pb_steepest_slope),
                            valueText = UnitFormatter.formatSlope(pb.maxSlopeDeg, slopeUnit).toUiText(),
                            subtitleText = s?.let { UiText.DynamicString(UnitFormatter.formatDate(it.startTimeEpochMs)) },
                            targetSessionId = sid
                        )
                    )
                }
            }
            if (!pb.topResortName.isNullOrBlank() && pb.topResortDaysCount >= 1) {
                add(
                    PersonalBestItemUi(
                        kind = PersonalBestKind.TOP_RESORT,
                        label = UiText.StringResource(R.string.history_pb_top_resort),
                        valueText = UiText.DynamicString(pb.topResortName),
                        subtitleText = UiText.pluralResource(
                            R.plurals.sessions_count,
                            pb.topResortDaysCount,
                            pb.topResortDaysCount
                        ),
                        targetResortName = pb.topResortName
                    )
                )
            }
        }
    }
}
