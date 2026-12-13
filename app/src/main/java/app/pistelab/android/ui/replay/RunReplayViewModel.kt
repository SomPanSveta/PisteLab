package app.pistelab.android.ui.replay

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.pistelab.android.R
import app.pistelab.android.data.export.ReplayVideoExportSpec
import app.pistelab.android.data.export.ReplayVideoExporter
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.replay.ReplayFrame
import app.pistelab.android.domain.replay.ReplayPlaybackSpeed
import app.pistelab.android.domain.replay.ReplayTimeline
import app.pistelab.android.domain.replay.ReplayTimelineEngine
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.navigation.RunReplayRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface RunReplayEvent {
    data class LaunchVideoShare(val chooserIntent: Intent) : RunReplayEvent
    data class ShowSnackbar(val message: UiText) : RunReplayEvent
}

@Immutable
data class RunReplayUiState(
    val isLoading: Boolean = true,
    val isNotFound: Boolean = false,
    val title: UiText = UiText.StringResource(R.string.replay_screen_title),
    val subtitle: UiText? = null,
    val dateText: String = "",
    val isSingleRun: Boolean = false,
    val isSkitourMode: Boolean = false,
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val timeline: ReplayTimeline? = null,
    val currentFrame: ReplayFrame? = null,
    val progress: Float = 0f,
    val isPlaying: Boolean = false,
    val playbackSpeed: ReplayPlaybackSpeed = ReplayPlaybackSpeed.X2,
    val is3dFlyover: Boolean = true,
    val isFollowingCamera: Boolean = true,
    val speedFormatted: FormattedQuantity = UnitFormatter.formatLiveSpeed(0f),
    val altitudeFormatted: FormattedQuantity = UnitFormatter.formatAltitude(0.0),
    val verticalDropFormatted: FormattedQuantity = UnitFormatter.formatAltitude(0.0),
    val distanceFormatted: FormattedQuantity = UnitFormatter.formatDistance(0.0),
    val lateralGFormatted: String? = null,
    val heartRateBpm: Int? = null,
    val elapsedDurationText: UiText = UnitFormatter.formatDuration(0L),
    val totalDurationText: UiText = UnitFormatter.formatDuration(0L),
    val stateBadgeText: UiText = UiText.StringResource(R.string.state_badge_skiing),
    val activityState: ActivityState = ActivityState.SKIING,
    val isExportingVideo: Boolean = false,
    val exportProgressPercent: Int = 0,
    val exportErrorMessage: UiText? = null
)

@HiltViewModel
class RunReplayViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @param:ApplicationContext private val appContext: Context,
    private val sessionRepository: SkiSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val videoExporter: ReplayVideoExporter,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val route: RunReplayRoute = savedStateHandle.toRoute()

    private val _uiState = MutableStateFlow(RunReplayUiState())
    val uiState: StateFlow<RunReplayUiState> = _uiState.asStateFlow()

    private val eventChannel = Channel<RunReplayEvent>(Channel.BUFFERED)
    val events: Flow<RunReplayEvent> = eventChannel.receiveAsFlow()

    private var playbackJob: Job? = null
    private var exportJob: Job? = null
    private var wasPlayingBeforeScrub: Boolean = false

    private var rawTitleText: String = ""
    private var rawBadgeText: String = ""
    private var rawFileSlug: String = "ski_day"

    init {
        loadReplayData()
    }

    private fun loadReplayData() {
        viewModelScope.launch {
            val prefs = runCatching { userPreferencesRepository.userPreferences.first() }
                .getOrNull()
            val measurementSystem = prefs?.measurementSystem ?: MeasurementSystem.SYSTEM_DEFAULT

            val session = sessionRepository.getSessionById(route.sessionId)
            if (session == null) {
                _uiState.update { it.copy(isLoading = false, isNotFound = true) }
                return@launch
            }

            val allPoints = sessionRepository.getTrackPoints(route.sessionId)
            val segments = sessionRepository.getSegmentsForSession(route.sessionId)

            val parsedIds = route.segmentIdsCsv
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()

            val targetSegId = route.segmentId.takeIf { it.isNotBlank() }

            val timeline = withContext(defaultDispatcher) {
                ReplayTimelineEngine.buildFromSession(
                    session = session,
                    allPoints = allPoints,
                    segments = segments,
                    targetSegmentId = targetSegId,
                    targetSegmentIds = parsedIds
                )
            }

            if (!timeline.isPlayable) {
                _uiState.update { it.copy(isLoading = false, isNotFound = true) }
                return@launch
            }

            val matchedSegs = if (parsedIds.isNotEmpty()) {
                segments.filter { it.id in parsedIds }.sortedBy { it.startTimeEpochMs }
            } else if (targetSegId != null) {
                segments.filter { it.id == targetSegId }
            } else {
                emptyList()
            }

            val primarySeg = matchedSegs.firstOrNull()
            val dateText = UnitFormatter.formatDate(session.startTimeEpochMs)
            val baseResortOrTitle = session.resortName?.takeIf { it.isNotBlank() }
                ?: session.title.takeIf { it.isNotBlank() }
                ?: appContext.getString(R.string.detail_screen_fallback_title)

            val displayTitleUi: UiText
            val displaySubtitleUi: UiText?
            if (timeline.isSingleRun && primarySeg != null) {
                val runNum = primarySeg.runNumber ?: (primarySeg.orderIndex + 1)
                val pisteName = primarySeg.featureName?.takeIf { it.isNotBlank() }
                displayTitleUi = if (pisteName != null) {
                    UiText.StringResource(R.string.detail_run_named_title, listOf(runNum, pisteName))
                } else {
                    UiText.StringResource(R.string.detail_run_default_title, listOf(runNum))
                }
                displaySubtitleUi = UiText.DynamicString(baseResortOrTitle)
                rawTitleText = if (pisteName != null) {
                    appContext.getString(R.string.detail_run_named_title, runNum, pisteName)
                } else {
                    appContext.getString(R.string.detail_run_default_title, runNum)
                }
                rawBadgeText = appContext.getString(R.string.replay_badge_single_run, runNum)
                rawFileSlug = "${baseResortOrTitle}_run_$runNum"
            } else {
                displayTitleUi = UiText.DynamicString(baseResortOrTitle)
                displaySubtitleUi = UiText.StringResource(R.string.replay_scope_full_day)
                rawTitleText = baseResortOrTitle
                rawBadgeText = if (session.mode == SkiMode.SKITOUR) {
                    appContext.getString(R.string.ski_mode_skitour)
                } else {
                    appContext.getString(R.string.replay_scope_full_day)
                }
                rawFileSlug = baseResortOrTitle
            }

            val initialSpeed = if (timeline.isSingleRun) {
                ReplayPlaybackSpeed.X2
            } else {
                ReplayPlaybackSpeed.X4
            }

            val initialFrame = ReplayTimelineEngine.sampleAt(
                timeline = timeline,
                progress = 0f,
                is3dFlyover = true
            )

            _uiState.update { current ->
                applyFrameMetrics(
                    state = current.copy(
                        isLoading = false,
                        isNotFound = false,
                        title = displayTitleUi,
                        subtitle = displaySubtitleUi,
                        dateText = dateText,
                        isSingleRun = timeline.isSingleRun,
                        isSkitourMode = session.mode == SkiMode.SKITOUR,
                        measurementSystem = measurementSystem,
                        timeline = timeline,
                        playbackSpeed = initialSpeed,
                        totalDurationText = UnitFormatter.formatDuration(timeline.totalDurationMs),
                        progress = 0f,
                        is3dFlyover = true,
                        isFollowingCamera = true
                    ),
                    frame = initialFrame,
                    measurementSystem = measurementSystem
                )
            }

            startPlayback()
        }
    }

    fun onTogglePlayPause() {
        val current = _uiState.value
        val timeline = current.timeline ?: return
        if (!timeline.isPlayable) return

        if (current.isPlaying) {
            pausePlayback()
        } else {
            if (current.progress >= 0.999f) {
                seekToProgress(0f)
            }
            startPlayback()
        }
    }

    fun onRestartClick() {
        seekToProgress(0f)
        _uiState.update { it.copy(isFollowingCamera = true) }
        startPlayback()
    }

    fun onScrubStarted() {
        wasPlayingBeforeScrub = _uiState.value.isPlaying
        pausePlayback()
    }

    fun onScrubChanged(progress: Float) {
        seekToProgress(progress.coerceIn(0f, 1f))
    }

    fun onScrubFinished() {
        if (wasPlayingBeforeScrub && _uiState.value.progress < 0.999f) {
            startPlayback()
        }
        wasPlayingBeforeScrub = false
    }

    fun onCyclePlaybackSpeed() {
        _uiState.update { it.copy(playbackSpeed = it.playbackSpeed.next()) }
    }

    fun onSelectPlaybackSpeed(speed: ReplayPlaybackSpeed) {
        _uiState.update { it.copy(playbackSpeed = speed) }
    }

    fun onToggle3dFlyover() {
        val current = _uiState.value
        val next3d = !current.is3dFlyover
        val timeline = current.timeline
        val updatedFrame = if (timeline != null) {
            ReplayTimelineEngine.sampleAt(
                timeline = timeline,
                progress = current.progress,
                is3dFlyover = next3d
            )
        } else {
            current.currentFrame
        }
        _uiState.update { state ->
            applyFrameMetrics(
                state = state.copy(is3dFlyover = next3d),
                frame = updatedFrame,
                measurementSystem = state.measurementSystem
            )
        }
    }

    fun onUserMapGesture() {
        if (_uiState.value.isFollowingCamera) {
            _uiState.update { it.copy(isFollowingCamera = false) }
        }
    }

    fun onToggleCameraFollow() {
        _uiState.update { it.copy(isFollowingCamera = !it.isFollowingCamera) }
    }

    fun onExportVideoClick() {
        val current = _uiState.value
        val timeline = current.timeline ?: return
        if (current.isExportingVideo || !timeline.isPlayable) return

        pausePlayback()
        _uiState.update {
            it.copy(
                isExportingVideo = true,
                exportProgressPercent = 0,
                exportErrorMessage = null
            )
        }

        val spec = ReplayVideoExportSpec(
            title = rawTitleText.ifBlank { appContext.getString(R.string.replay_screen_title) },
            subtitleDate = current.dateText,
            badgeLabel = rawBadgeText.ifBlank { appContext.getString(R.string.replay_screen_title) },
            timeline = timeline,
            measurementSystem = current.measurementSystem,
            fileSlug = rawFileSlug,
            speedLabel = appContext.getString(R.string.replay_hud_speed),
            altitudeLabel = appContext.getString(R.string.tracking_metric_altitude),
            verticalDropLabel = appContext.getString(R.string.tracking_metric_vertical_drop),
            maxSpeedLabel = appContext.getString(R.string.tracking_metric_max_speed),
            distanceLabel = appContext.getString(R.string.history_season_metric_distance),
            heartRateLabel = appContext.getString(R.string.replay_hud_heart_rate),
            lateralGLabel = appContext.getString(R.string.replay_hud_lateral_g),
            bpmUnitLabel = appContext.getString(R.string.unit_bpm)
        )

        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            try {
                val result = videoExporter.exportReplayVideo(spec) { percent ->
                    _uiState.update { it.copy(exportProgressPercent = percent.coerceIn(0, 100)) }
                }
                result.fold(
                    onSuccess = { mp4File ->
                        _uiState.update {
                            it.copy(
                                isExportingVideo = false,
                                exportProgressPercent = 100,
                                exportErrorMessage = null
                            )
                        }
                        val shareIntent = videoExporter.buildShareIntent(mp4File)
                        eventChannel.send(RunReplayEvent.LaunchVideoShare(shareIntent))
                    },
                    onFailure = {
                        _uiState.update {
                            it.copy(
                                isExportingVideo = false,
                                exportErrorMessage = UiText.StringResource(R.string.replay_export_error_generic)
                            )
                        }
                    }
                )
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExportingVideo = false,
                        exportProgressPercent = 0
                    )
                }
                eventChannel.send(
                    RunReplayEvent.ShowSnackbar(UiText.StringResource(R.string.replay_export_cancelled))
                )
                throw ce
            }
        }
    }

    fun onCancelVideoExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update {
            it.copy(
                isExportingVideo = false,
                exportProgressPercent = 0
            )
        }
    }

    fun onDismissExportError() {
        _uiState.update { it.copy(exportErrorMessage = null) }
    }

    private fun startPlayback() {
        playbackJob?.cancel()
        _uiState.update { it.copy(isPlaying = true) }

        playbackJob = viewModelScope.launch {
            var lastTickNs = System.nanoTime()
            while (isActive) {
                delay(PLAYBACK_TICK_MS)
                val nowNs = System.nanoTime()
                val deltaMs = ((nowNs - lastTickNs) / 1_000_000L).coerceIn(1L, 120L)
                lastTickNs = nowNs

                val state = _uiState.value
                val timeline = state.timeline ?: break
                val nextProgress = ReplayTimelineEngine.advanceProgress(
                    timeline = timeline,
                    currentProgress = state.progress,
                    deltaWallMs = deltaMs,
                    speed = state.playbackSpeed
                )
                val nextFrame = ReplayTimelineEngine.sampleAt(
                    timeline = timeline,
                    progress = nextProgress,
                    is3dFlyover = state.is3dFlyover
                )
                val reachedEnd = nextProgress >= 1f
                _uiState.update { current ->
                    applyFrameMetrics(
                        state = current.copy(
                            progress = nextProgress,
                            isPlaying = !reachedEnd
                        ),
                        frame = nextFrame,
                        measurementSystem = current.measurementSystem
                    )
                }
                if (reachedEnd) break
            }
        }
    }

    private fun pausePlayback() {
        playbackJob?.cancel()
        playbackJob = null
        _uiState.update { it.copy(isPlaying = false) }
    }

    private fun seekToProgress(targetProgress: Float) {
        val current = _uiState.value
        val timeline = current.timeline ?: return
        val clamped = targetProgress.coerceIn(0f, 1f)
        val frame = ReplayTimelineEngine.sampleAt(
            timeline = timeline,
            progress = clamped,
            is3dFlyover = current.is3dFlyover
        )
        _uiState.update { state ->
            applyFrameMetrics(
                state = state.copy(progress = clamped),
                frame = frame,
                measurementSystem = state.measurementSystem
            )
        }
    }

    private fun applyFrameMetrics(
        state: RunReplayUiState,
        frame: ReplayFrame?,
        measurementSystem: MeasurementSystem
    ): RunReplayUiState {
        if (frame == null) return state.copy(currentFrame = null)

        return state.copy(
            currentFrame = frame,
            speedFormatted = UnitFormatter.formatLiveSpeed(frame.speedMps, measurementSystem),
            altitudeFormatted = UnitFormatter.formatAltitude(frame.altitudeMeters, measurementSystem),
            verticalDropFormatted = UnitFormatter.formatAltitude(
                frame.cumulativeVerticalDropMeters,
                measurementSystem
            ),
            distanceFormatted = UnitFormatter.formatDistance(
                meters = frame.cumulativeDistanceMeters,
                preference = measurementSystem,
                allowSubKilometerMeters = true
            ),
            lateralGFormatted = frame.lateralG?.let { g ->
                UnitFormatter.formatDecimal(g.toDouble(), fractionDigits = 2)
            },
            heartRateBpm = frame.heartRateBpm,
            elapsedDurationText = UnitFormatter.formatDuration(frame.elapsedMs),
            activityState = frame.activityState,
            stateBadgeText = activityStateToUiText(frame.activityState)
        )
    }

    private fun activityStateToUiText(state: ActivityState): UiText = when (state) {
        ActivityState.SKIING -> UiText.StringResource(R.string.state_badge_skiing)
        ActivityState.SKINNING -> UiText.StringResource(R.string.state_badge_skinning)
        ActivityState.LIFT -> UiText.StringResource(R.string.state_badge_lift)
        ActivityState.QUEUE -> UiText.StringResource(R.string.state_badge_queue)
        ActivityState.IDLE,
        ActivityState.UNKNOWN -> UiText.StringResource(R.string.state_badge_idle)
    }

    override fun onCleared() {
        playbackJob?.cancel()
        exportJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val PLAYBACK_TICK_MS = 32L
    }
}
