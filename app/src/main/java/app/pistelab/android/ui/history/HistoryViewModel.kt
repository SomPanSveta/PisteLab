package app.pistelab.android.ui.history

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.export.GpxImportOutcome
import app.pistelab.android.data.export.GpxSessionImporter
import app.pistelab.android.data.export.SeasonBackupManager
import app.pistelab.android.data.map.HistoryMapThumbnailRepository
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.strava.PreparedStravaWebUpload
import app.pistelab.android.data.remote.strava.StravaWebUploadCoordinator
import app.pistelab.android.data.remote.strava.StravaWebUploadPrepOutcome
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.engine.RunGroupingEngine
import app.pistelab.android.domain.engine.SeasonStatsCalculator
import app.pistelab.android.domain.engine.SessionMerger
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.engine.WinterSeason
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.repository.GearRepository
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
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

object HistoryFilterEngine {
    fun extractResorts(sessions: List<SkiSession>): List<String> {
        return sessions.mapNotNull { it.resortName?.trim()?.takeIf { r -> r.isNotEmpty() } }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
    }

    fun filterSessions(
        sessions: List<SkiSession>,
        selectedMode: SkiMode?,
        resortFilter: String?
    ): List<SkiSession> {
        val normalizedResort = resortFilter?.trim()?.takeIf { it.isNotEmpty() }
        return sessions.filter { session ->
            val modeMatches = selectedMode == null || session.mode == selectedMode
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
data class DisciplineBreakdownItemUi(
    val mode: SkiMode,
    val sessionCountText: UiText,
    val cleanDistance: FormattedQuantity,
    val secondaryLabelResId: Int,
    val secondaryValue: FormattedQuantity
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
    val stravaTargetUrl: String? = null,
    val mode: SkiMode = SkiMode.ALPINE
)

@Immutable
data class PendingEditMetadataUi(
    val sessionId: String,
    val resortName: String?,
    val gearId: String?,
    val mode: SkiMode = SkiMode.ALPINE
)

@Immutable
data class HistoryUiState(
    val isInitialLoading: Boolean = true,
    val title: UiText = UiText.StringResource(R.string.history_screen_title),
    val totalSessionsText: UiText = UiText.pluralResource(R.plurals.sessions_count, 0, 0),
    val isImportingGpx: Boolean = false,
    val importProgressText: UiText? = null,
    val isRestoringBackup: Boolean = false,
    val hasAnyRecordedSessions: Boolean = false,
    val canOpenGhostCompare: Boolean = false,
    val canMergeSessions: Boolean = false,
    val selectedMode: SkiMode? = SkiMode.ALPINE,
    val disciplineBreakdown: List<DisciplineBreakdownItemUi> = emptyList(),
    val availableResorts: List<String> = emptyList(),
    val allKnownResorts: List<String> = emptyList(),
    val availableGears: List<SkiGear> = emptyList(),
    val selectedResortFilter: String? = null,
    val hasActiveListFilter: Boolean = false,
    val seasonOptions: List<SeasonOptionUi> = emptyList(),
    val seasonStats: SeasonStatsCardUi = SeasonStatsCardUi(),
    val personalBests: List<PersonalBestItemUi> = emptyList(),
    val sessions: List<HistorySessionItemUi> = emptyList(),
    val pendingDeleteSession: HistorySessionItemUi? = null,
    val pendingRenameSession: HistorySessionItemUi? = null,
    val pendingEditMetadata: PendingEditMetadataUi? = null,
    val mergeDialog: MergeSessionsDialogUi? = null,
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
    val selectedMode: SkiMode? = SkiMode.ALPINE,
    val resortFilter: String? = null,
    val pendingDeleteId: String? = null,
    val pendingRenameId: String? = null,
    val pendingEditMetadataId: String? = null,
    val mergeAnchorSessionId: String? = null,
    val mergeSelectedIds: Set<String> = emptySet(),
    val isMergingSessions: Boolean = false,
    val isImportingGpx: Boolean = false,
    val importProgressText: UiText? = null,
    val isPreparingStravaUpload: Boolean = false,
    val isRestoringBackup: Boolean = false,
    val webUploadTargetSessionId: String? = null,
    val webUploadDialog: StravaWebUploadDialogUi? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val skiSessionRepository: SkiSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val gearRepository: GearRepository,
    private val gpxSessionImporter: GpxSessionImporter,
    private val seasonBackupManager: SeasonBackupManager,
    private val osmPisteMatchingService: OsmPisteMatchingService,
    private val mapThumbnailRepository: HistoryMapThumbnailRepository,
    private val stravaWebUploadCoordinator: StravaWebUploadCoordinator,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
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

    private val allSessionsFlow: Flow<List<SkiSession>> = skiSessionRepository
        .observeAllSessions()
        .shareIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            replay = 1
        )

    init {
        // Deferred, low-contention one-shot repair: older saved sessions stored fragmented
        // per-piste run counts. Wait until initial History list & thumbnails settle, and check
        // each completed session ID at most once per app process lifetime.
        viewModelScope.launch(defaultDispatcher) {
            val sessions = runCatching { allSessionsFlow.first() }
                .getOrDefault(emptyList())
            val candidates = sessions.filter { !it.isRecording && it.id !in verifiedRunCountSessionIds }
            if (candidates.isEmpty()) return@launch

            delay(DEFERRED_RUN_COUNT_REPAIR_DELAY_MS)
            for (s in candidates) {
                if (s.id in verifiedRunCountSessionIds) continue
                yield()
                runCatching {
                    val segments = skiSessionRepository.getSegmentsForSession(s.id)
                    if (segments.isNotEmpty()) {
                        val full = RunGroupingEngine.groupIntoFullDescents(segments).size
                        if (full != s.runCount) {
                            val fresh = skiSessionRepository.getSessionById(s.id)
                            if (fresh != null && fresh.runCount != full) {
                                skiSessionRepository.upsertSession(fresh.copy(runCount = full))
                            }
                        }
                    }
                    verifiedRunCountSessionIds.add(s.id)
                }
            }
        }
    }

    // Decoupled background flows: emit cached/empty snapshot immediately so session cards and
    // season KPIs render on Frame 1 without blocking on track_points or session_segments queries.
    private val silhouettesFlow: Flow<Map<String, List<SessionSilhouetteSample>>> =
        skiSessionRepository.observeAllSessionSilhouettePoints()
            .onEach { latestSilhouettesSnapshot = it }
            .onStart { emit(latestSilhouettesSnapshot) }
            .distinctUntilChanged()

    private val allValidRunsFlow: Flow<List<SessionSegment>> = allSessionsFlow
        .mapLatest { skiSessionRepository.getAllValidSkiRuns() }
        .onEach { latestValidRunsSnapshot = it }
        .onStart { emit(latestValidRunsSnapshot) }
        .distinctUntilChanged()
        .flowOn(defaultDispatcher)

    private val gearsFlow: Flow<List<SkiGear>> = gearRepository.gearItems
        .onStart { emit(emptyList()) }
        .distinctUntilChanged()

    val uiState: StateFlow<HistoryUiState> = combine(
        combine(
            allSessionsFlow,
            silhouettesFlow,
            allValidRunsFlow
        ) { sessions, silhouettes, validRuns ->
            Triple(sessions, silhouettes, validRuns)
        },
        combine(
            userPreferencesRepository.userPreferences,
            gearsFlow
        ) { prefs, gears ->
            prefs to gears
        },
        osmPisteMatchingService.matchingSessionIds,
        localControlsFlow
    ) { (allSessions, silhouettesBySession, allValidRuns), (prefs, gears), matchingOsmIds, controls ->
        buildHistoryUiState(
            allSessions = allSessions,
            silhouettesBySession = silhouettesBySession,
            allValidRuns = allValidRuns,
            availableGears = gears,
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
        availableGears: List<SkiGear>,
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
            selectedMode = controls.selectedMode,
            resortFilter = activeResortFilter
        )

        val disciplineBreakdownUi = summary.disciplineBreakdown.map { entry ->
            val showAscent = entry.mode.hasHumanPoweredAscent
            DisciplineBreakdownItemUi(
                mode = entry.mode,
                sessionCountText = UiText.pluralResource(
                    R.plurals.history_discipline_sessions_count,
                    entry.sessionCount,
                    entry.sessionCount
                ),
                cleanDistance = UnitFormatter.formatDistance(
                    meters = entry.cleanDistanceMeters,
                    preference = measurement
                ),
                secondaryLabelResId = if (showAscent) {
                    R.string.skitour_metric_ascent
                } else {
                    R.string.history_card_kpi_drop
                },
                secondaryValue = UnitFormatter.formatAltitude(
                    meters = if (showAscent) entry.totalAscentMeters else entry.verticalDropMeters,
                    preference = measurement
                )
            )
        }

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
            val silhouette = TrackSilhouetteBuilder.getOrBuild(
                sessionId = session.id,
                trimStartTimeMs = session.trimStartTimeMs,
                trimEndTimeMs = session.trimEndTimeMs,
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
                ),
                mode = session.mode
            )
        }

        val pendingDeleteItem = controls.pendingDeleteId?.let { id ->
            items.firstOrNull { it.id == id }
        }
        val pendingRenameItem = controls.pendingRenameId?.let { id ->
            items.firstOrNull { it.id == id }
        }
        val pendingEditMeta = controls.pendingEditMetadataId?.let { id ->
            completedSessions.firstOrNull { it.id == id }?.let { session ->
                PendingEditMetadataUi(
                    sessionId = session.id,
                    resortName = session.resortName,
                    gearId = session.gearId,
                    mode = session.mode
                )
            }
        }
        val mergeDialogUi = controls.mergeAnchorSessionId?.let { anchorId ->
            buildMergeDialogUi(
                anchorSessionId = anchorId,
                selectedIds = controls.mergeSelectedIds,
                isMerging = controls.isMergingSessions,
                completedSessions = completedSessions,
                measurement = measurement
            )
        }
        val allKnownResorts = HistoryFilterEngine.extractResorts(completedSessions)
        val hasActiveFilter = controls.selectedMode != null || activeResortFilter != null
        val hasEffectiveListFilter = hasActiveFilter && completedSessions.isNotEmpty()

        return HistoryUiState(
            isInitialLoading = false,
            title = UiText.StringResource(R.string.history_screen_title),
            totalSessionsText = UiText.pluralResource(
                R.plurals.sessions_count,
                completedSessions.size,
                completedSessions.size
            ),
            isImportingGpx = controls.isImportingGpx,
            importProgressText = controls.importProgressText,
            isRestoringBackup = controls.isRestoringBackup,
            hasAnyRecordedSessions = completedSessions.isNotEmpty(),
            canOpenGhostCompare = totalValidRunsAcrossHistory >= 2,
            canMergeSessions = completedSessions.size >= 2,
            selectedMode = controls.selectedMode,
            disciplineBreakdown = disciplineBreakdownUi,
            availableResorts = availableResorts,
            allKnownResorts = allKnownResorts,
            availableGears = availableGears,
            selectedResortFilter = activeResortFilter,
            hasActiveListFilter = hasEffectiveListFilter,
            seasonOptions = seasonOptions,
            seasonStats = statsUi,
            personalBests = personalBestsUi,
            sessions = items,
            pendingDeleteSession = pendingDeleteItem,
            pendingRenameSession = pendingRenameItem,
            pendingEditMetadata = pendingEditMeta,
            mergeDialog = mergeDialogUi,
            isPreparingStravaUpload = controls.isPreparingStravaUpload,
            stravaWebSkipGuide = stravaWebSkipGuide,
            webUploadDialog = controls.webUploadDialog,
            emptyTitle = UiText.StringResource(
                if (hasEffectiveListFilter) {
                    R.string.history_filter_empty_title
                } else {
                    R.string.history_empty_title
                }
            ),
            emptySubtitle = UiText.StringResource(
                if (hasEffectiveListFilter) {
                    R.string.history_filter_empty_subtitle
                } else {
                    R.string.history_empty_subtitle
                }
            )
        )
    }

    /**
     * Restores a PisteLab season backup `.zip` chosen from the empty-history "Have a backup?"
     * offer. Existing ski days are never overwritten (merge restore).
     */
    fun onRestoreBackupFromUri(uri: Uri?) {
        if (uri == null || localControlsFlow.value.isRestoringBackup) return
        viewModelScope.launch {
            localControlsFlow.update { it.copy(isRestoringBackup = true) }
            runCatching {
                seasonBackupManager.restoreFromUri(uri)
            }.onSuccess { summary ->
                eventChannel.trySend(
                    HistoryEvent.ShowSnackbar(
                        UiText.StringResource(
                            resId = R.string.settings_backup_restore_success,
                            args = listOf(
                                summary.importedSessions,
                                summary.skippedSessions,
                                summary.importedGearCount
                            )
                        )
                    )
                )
            }.onFailure {
                eventChannel.trySend(
                    HistoryEvent.ShowSnackbar(
                        UiText.StringResource(R.string.settings_backup_error_failed)
                    )
                )
            }
            localControlsFlow.update { it.copy(isRestoringBackup = false) }
        }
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

    fun onSelectModeFilter(mode: SkiMode?) {
        localControlsFlow.update { it.copy(selectedMode = mode) }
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
        localControlsFlow.update { it.copy(selectedMode = null, resortFilter = null) }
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
        verifiedRunCountSessionIds.remove(targetId)
        viewModelScope.launch {
            skiSessionRepository.deleteSession(targetId)
        }
    }

    fun onRequestEditMetadata(sessionId: String) {
        localControlsFlow.update { it.copy(pendingEditMetadataId = sessionId) }
    }

    fun onDismissEditMetadataDialog() {
        localControlsFlow.update { it.copy(pendingEditMetadataId = null) }
    }

    fun onConfirmEditMetadata(resortName: String?, gearId: String?, mode: SkiMode) {
        val targetId = localControlsFlow.value.pendingEditMetadataId ?: return
        localControlsFlow.update { it.copy(pendingEditMetadataId = null) }
        viewModelScope.launch {
            val existingSession = skiSessionRepository.getSessionById(targetId)
            val sanitizedResort = resortName?.trim()?.takeIf { it.isNotEmpty() }
            if (existingSession != null && existingSession.mode != mode) {
                val points = skiSessionRepository.getTrackPoints(targetId)
                val existingSegments = skiSessionRepository.getSegmentsForSession(targetId)
                if (points.size >= 2) {
                    val updatedBase = existingSession.copy(
                        resortName = sanitizedResort,
                        gearId = gearId,
                        mode = mode
                    )
                    val processed = withContext(defaultDispatcher) {
                        TrimProcessor().processSession(
                            session = updatedBase,
                            originalPoints = points,
                            recomputeElevationFusion = false,
                            existingSegments = existingSegments
                        )
                    }
                    skiSessionRepository.saveRecalculatedSession(
                        session = processed.session,
                        updatedPoints = processed.smoothedAllPoints,
                        segments = processed.segments
                    )
                } else {
                    skiSessionRepository.updateSessionMode(targetId, mode)
                    skiSessionRepository.updateSessionResortName(targetId, sanitizedResort)
                    skiSessionRepository.updateSessionGear(targetId, gearId)
                }
            } else {
                skiSessionRepository.updateSessionResortName(targetId, sanitizedResort)
                skiSessionRepository.updateSessionGear(targetId, gearId)
            }
            eventChannel.trySend(
                HistoryEvent.ShowSnackbar(UiText.StringResource(R.string.session_metadata_saved_snackbar))
            )
        }
    }

    fun onRequestMergeFromSession(sessionId: String) {
        localControlsFlow.update {
            it.copy(
                mergeAnchorSessionId = sessionId,
                mergeSelectedIds = setOf(sessionId),
                isMergingSessions = false
            )
        }
    }

    fun onToggleMergeCandidate(sessionId: String) {
        localControlsFlow.update { current ->
            val nextSelected = if (sessionId in current.mergeSelectedIds) {
                current.mergeSelectedIds - sessionId
            } else {
                current.mergeSelectedIds + sessionId
            }
            current.copy(mergeSelectedIds = nextSelected)
        }
    }

    fun onDismissMergeDialog() {
        if (localControlsFlow.value.isMergingSessions) return
        localControlsFlow.update {
            it.copy(mergeAnchorSessionId = null, mergeSelectedIds = emptySet())
        }
    }

    fun onConfirmMergeSessions() {
        val controls = localControlsFlow.value
        val selectedIds = controls.mergeSelectedIds.toList()
        if (controls.isMergingSessions || selectedIds.size < 2) return
        localControlsFlow.update { it.copy(isMergingSessions = true) }
        viewModelScope.launch {
            val result = skiSessionRepository.mergeSessions(selectedIds)
            localControlsFlow.update {
                it.copy(
                    isMergingSessions = false,
                    mergeAnchorSessionId = null,
                    mergeSelectedIds = emptySet()
                )
            }
            result.onSuccess {
                eventChannel.trySend(
                    HistoryEvent.ShowSnackbar(
                        UiText.StringResource(
                            R.string.merge_sessions_success_snackbar,
                            listOf(selectedIds.size)
                        )
                    )
                )
            }.onFailure {
                eventChannel.trySend(
                    HistoryEvent.ShowSnackbar(
                        UiText.StringResource(R.string.merge_sessions_error_snackbar)
                    )
                )
            }
        }
    }

    private fun buildMergeDialogUi(
        anchorSessionId: String,
        selectedIds: Set<String>,
        isMerging: Boolean,
        completedSessions: List<SkiSession>,
        measurement: MeasurementSystem
    ): MergeSessionsDialogUi? {
        val anchor = completedSessions.firstOrNull { it.id == anchorSessionId } ?: return null
        val zone = ZoneId.systemDefault()
        val anchorDate = Instant.ofEpochMilli(anchor.startTimeEpochMs).atZone(zone).toLocalDate()

        val orderedCandidates = completedSessions.sortedWith(
            compareByDescending<SkiSession> { it.id == anchorSessionId }
                .thenByDescending {
                    Instant.ofEpochMilli(it.startTimeEpochMs).atZone(zone).toLocalDate() == anchorDate
                }
                .thenBy { abs(it.startTimeEpochMs - anchor.startTimeEpochMs) }
        )

        val candidateItems = orderedCandidates.map { session ->
            val sessionDate = Instant.ofEpochMilli(session.startTimeEpochMs).atZone(zone).toLocalDate()
            val displayTitle = session.title.trim().ifBlank {
                session.resortName?.trim().orEmpty()
            }
            MergeCandidateItemUi(
                id = session.id,
                title = displayTitle,
                resortSubtitle = session.resortName?.trim()?.takeIf { it.isNotEmpty() },
                startTimeEpochMs = session.trimStartTimeMs ?: session.startTimeEpochMs,
                endTimeEpochMs = session.trimEndTimeMs ?: session.endTimeEpochMs,
                dateText = UnitFormatter.formatDate(session.startTimeEpochMs),
                runsText = UiText.pluralResource(R.plurals.runs_count, session.runCount, session.runCount),
                cleanDistance = UnitFormatter.formatDistance(session.skiDistanceMeters, measurement),
                isAnchor = session.id == anchorSessionId,
                isSameDayAsAnchor = sessionDate == anchorDate,
                isSelected = session.id in selectedIds
            )
        }

        val selectedSessions = completedSessions.filter { it.id in selectedIds }
        val previewUi = SessionMerger().previewMerge(selectedSessions)?.let { p ->
            MergePreviewSummaryUi(
                selectedCount = p.sessionCount,
                startTimeEpochMs = p.startTimeEpochMs,
                endTimeEpochMs = p.endTimeEpochMs,
                dateText = UnitFormatter.formatDate(p.startTimeEpochMs),
                runsText = UiText.pluralResource(R.plurals.runs_count, p.estimatedRuns, p.estimatedRuns),
                cleanDistance = UnitFormatter.formatDistance(p.estimatedSkiDistanceMeters, measurement),
                verticalDrop = UnitFormatter.formatAltitude(p.estimatedDescentMeters, measurement)
            )
        }

        return MergeSessionsDialogUi(
            candidates = candidateItems,
            selectedCount = selectedSessions.size,
            preview = previewUi,
            isMerging = isMerging
        )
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

    companion object {
        private const val DEFERRED_RUN_COUNT_REPAIR_DELAY_MS = 900L
        private val verifiedRunCountSessionIds: MutableSet<String> =
            ConcurrentHashMap.newKeySet()

        @Volatile
        private var latestSilhouettesSnapshot: Map<String, List<SessionSilhouetteSample>> = emptyMap()

        @Volatile
        private var latestValidRunsSnapshot: List<SessionSegment> = emptyList()
    }
}
