package app.pistelab.android.ui.trim

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.pistelab.android.R
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.navigation.TrimSessionRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class TrimSessionUiState(
    val isLoading: Boolean = true,
    val isNotFound: Boolean = false,
    val isRecalculating: Boolean = false,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    val sessionId: String = "",
    val sessionTitle: UiText = UiText.StringResource(R.string.trim_screen_title),
    val rawMinEpochMs: Long = 0L,
    val rawMaxEpochMs: Long = 0L,
    val selectedStartEpochMs: Long = 0L,
    val selectedEndEpochMs: Long = 0L,
    val sliderStartFraction: Float = 0f,
    val sliderEndFraction: Float = 1f,
    val originalSuggestedTrimEndEpochMs: Long? = null,
    val canApplySuggestedTrim: Boolean = false,
    val canResetToOriginal: Boolean = false,
    val hideLifts: Boolean = false,
    val rawTrackPoints: List<TrackPoint> = emptyList(),
    val previewSegments: List<SessionSegment> = emptyList(),
    val previewRawMaxSpeedMps: Float = 0f,
    val previewRawSkiDistanceMeters: Double = 0.0,
    val previewRawRunCount: Int = 0,
    val selectedDurationText: UiText = UnitFormatter.formatDuration(0L),
    val previewCleanDistance: FormattedQuantity = UnitFormatter.formatDistance(0.0, MeasurementSystem.METRIC),
    val previewMaxSpeed: FormattedQuantity = UnitFormatter.formatDetailSpeed(0f, MeasurementSystem.METRIC),
    val previewVerticalDrop: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val previewValidRunsText: UiText = UiText.pluralResource(R.plurals.runs_count, 0, 0)
)

@HiltViewModel
class TrimSessionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val skiSessionRepository: SkiSessionRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val trimProcessor: TrimProcessor,
    @param:DefaultDispatcher private val computeDispatcher: CoroutineDispatcher
) : ViewModel() {

    val sessionId: String = runCatching {
        savedStateHandle.toRoute<TrimSessionRoute>().sessionId
    }.getOrElse {
        savedStateHandle.get<String>("sessionId").orEmpty()
    }

    private val _uiState = MutableStateFlow(TrimSessionUiState(sessionId = sessionId))
    val uiState: StateFlow<TrimSessionUiState> = _uiState.asStateFlow()

    private var loadedSession: SkiSession? = null
    private var loadedRawPoints: List<TrackPoint> = emptyList()
    private var latestMeasurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT
    private var latestComputedResult: TrimProcessor.SessionProcessingResult? = null
    private var recalculationJob: Job? = null

    init {
        observeMeasurementPreference()
        loadInitialSession()
    }

    private fun observeMeasurementPreference() {
        viewModelScope.launch {
            userPreferencesRepository.userPreferences.collectLatest { prefs ->
                latestMeasurementSystem = prefs.measurementSystem
                val result = latestComputedResult ?: return@collectLatest
                applyFormattedPreviewToState(result, prefs.measurementSystem)
            }
        }
    }

    private fun loadInitialSession() {
        viewModelScope.launch {
            val session = skiSessionRepository.getSessionById(sessionId)
            val points = skiSessionRepository.getTrackPoints(sessionId)
                .sortedBy { it.timestampEpochMs }

            if (session == null || points.size < 2) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isNotFound = true
                    )
                }
                return@launch
            }

            loadedSession = session
            loadedRawPoints = points

            val rawMin = points.first().timestampEpochMs
            val rawMax = points.last().timestampEpochMs

            // Evaluate untrimmed points once on background thread to recover any car-drive suggestion
            val untrimmedAnalysis = withContext(computeDispatcher) {
                trimProcessor.applyTrim(
                    session = session,
                    originalPoints = points,
                    trimStartTimeMs = null,
                    trimEndTimeMs = null
                )
            }
            val suggestedEnd = untrimmedAnalysis.suggestedTrimEndTimeMs
                ?: session.suggestedTrimEndTimeMs

            val initialStart = (session.trimStartTimeMs ?: rawMin).coerceIn(rawMin, rawMax)
            val initialEnd = (session.trimEndTimeMs ?: rawMax).coerceIn(initialStart, rawMax)

            val initialResult = if (initialStart == rawMin && initialEnd == rawMax) {
                untrimmedAnalysis
            } else {
                withContext(computeDispatcher) {
                    trimProcessor.applyTrim(
                        session = session,
                        originalPoints = points,
                        trimStartTimeMs = initialStart.takeIf { it > rawMin },
                        trimEndTimeMs = initialEnd.takeIf { it < rawMax }
                    )
                }
            }
            latestComputedResult = initialResult

            val span = (rawMax - rawMin).coerceAtLeast(1L).toDouble()
            val startFrac = ((initialStart - rawMin).toDouble() / span).toFloat().coerceIn(0f, 1f)
            val endFrac = ((initialEnd - rawMin).toDouble() / span).toFloat().coerceIn(startFrac, 1f)

            _uiState.update { prev ->
                buildPreviewState(
                    base = prev.copy(
                        isLoading = false,
                        isNotFound = false,
                        isRecalculating = false,
                        sessionTitle = UiText.DynamicString(session.resortName ?: session.title),
                        rawMinEpochMs = rawMin,
                        rawMaxEpochMs = rawMax,
                        selectedStartEpochMs = initialStart,
                        selectedEndEpochMs = initialEnd,
                        sliderStartFraction = startFrac,
                        sliderEndFraction = endFrac,
                        originalSuggestedTrimEndEpochMs = suggestedEnd,
                        rawTrackPoints = points
                    ),
                    result = initialResult,
                    measurement = latestMeasurementSystem
                )
            }
        }
    }

    fun onTrimRangeFractionChanged(startFraction: Float, endFraction: Float) {
        val current = _uiState.value
        if (current.isLoading || current.isNotFound) return

        val rawMin = current.rawMinEpochMs
        val rawMax = current.rawMaxEpochMs
        val totalSpan = (rawMax - rawMin).coerceAtLeast(1L)
        val minWindowMs = min(10_000L, totalSpan)

        val clampedStartFrac = startFraction.coerceIn(0f, 1f)
        val clampedEndFrac = endFraction.coerceIn(clampedStartFrac, 1f)

        var newStartMs = rawMin + (clampedStartFrac * totalSpan.toDouble()).roundToLong()
        var newEndMs = rawMin + (clampedEndFrac * totalSpan.toDouble()).roundToLong()

        if (newEndMs - newStartMs < minWindowMs) {
            if (newStartMs + minWindowMs <= rawMax) {
                newEndMs = newStartMs + minWindowMs
            } else {
                newStartMs = (rawMax - minWindowMs).coerceAtLeast(rawMin)
                newEndMs = rawMax
            }
        }

        onTrimBoundsEpochChanged(newStartMs, newEndMs)
    }

    fun onTrimBoundsEpochChanged(newStartEpochMs: Long, newEndEpochMs: Long) {
        val current = _uiState.value
        if (current.isLoading || current.isNotFound) return

        val rawMin = current.rawMinEpochMs
        val rawMax = current.rawMaxEpochMs
        val clampedStart = newStartEpochMs.coerceIn(rawMin, rawMax)
        val clampedEnd = newEndEpochMs.coerceIn(clampedStart, rawMax)

        val span = (rawMax - rawMin).coerceAtLeast(1L).toDouble()
        val startFrac = ((clampedStart - rawMin).toDouble() / span).toFloat().coerceIn(0f, 1f)
        val endFrac = ((clampedEnd - rawMin).toDouble() / span).toFloat().coerceIn(startFrac, 1f)

        _uiState.update { state ->
            state.copy(
                selectedStartEpochMs = clampedStart,
                selectedEndEpochMs = clampedEnd,
                sliderStartFraction = startFrac,
                sliderEndFraction = endFrac,
                selectedDurationText = UnitFormatter.formatDuration(clampedEnd - clampedStart),
                canApplySuggestedTrim = isSuggestedTrimApplicable(
                    suggestedEnd = state.originalSuggestedTrimEndEpochMs,
                    selectedEnd = clampedEnd,
                    selectedStart = clampedStart
                ),
                canResetToOriginal = clampedStart > rawMin || clampedEnd < rawMax
            )
        }

        scheduleRecalculation(clampedStart, clampedEnd)
    }

    fun applySuggestedTrim() {
        val current = _uiState.value
        val suggestedEnd = current.originalSuggestedTrimEndEpochMs ?: return
        val targetEnd = suggestedEnd.coerceIn(current.rawMinEpochMs, current.rawMaxEpochMs)
        val targetStart = min(current.selectedStartEpochMs, targetEnd)
        onTrimBoundsEpochChanged(targetStart, targetEnd)
    }

    fun resetToOriginal() {
        val current = _uiState.value
        if (current.isLoading || current.isNotFound) return
        onTrimBoundsEpochChanged(current.rawMinEpochMs, current.rawMaxEpochMs)
    }

    fun onToggleHideLifts() {
        _uiState.update { it.copy(hideLifts = !it.hideLifts) }
    }

    fun saveTrim(onSaved: () -> Unit = {}) {
        val session = loadedSession ?: return
        val points = loadedRawPoints
        val current = _uiState.value
        if (points.isEmpty() || current.isSaving) return

        recalculationJob?.cancel()
        _uiState.update { it.copy(isSaving = true) }

        val effectiveTrimStart = current.selectedStartEpochMs.takeIf { it > current.rawMinEpochMs }
        val effectiveTrimEnd = current.selectedEndEpochMs.takeIf { it < current.rawMaxEpochMs }

        viewModelScope.launch {
            val existingSegments = skiSessionRepository.getSegmentsForSession(session.id)
            val finalResult = withContext(computeDispatcher) {
                trimProcessor.applyTrim(
                    session = session,
                    originalPoints = points,
                    trimStartTimeMs = effectiveTrimStart,
                    trimEndTimeMs = effectiveTrimEnd,
                    existingSegments = existingSegments
                )
            }
            latestComputedResult = finalResult
            loadedSession = finalResult.session

            skiSessionRepository.saveTrimmedSession(
                session = finalResult.session,
                segments = finalResult.segments
            )

            _uiState.update { prev ->
                buildPreviewState(
                    base = prev.copy(
                        isSaving = false,
                        isSaved = true,
                        isRecalculating = false
                    ),
                    result = finalResult,
                    measurement = latestMeasurementSystem
                )
            }
            onSaved()
        }
    }

    private fun scheduleRecalculation(startMs: Long, endMs: Long) {
        val session = loadedSession ?: return
        val points = loadedRawPoints
        val current = _uiState.value
        val effectiveTrimStart = startMs.takeIf { it > current.rawMinEpochMs }
        val effectiveTrimEnd = endMs.takeIf { it < current.rawMaxEpochMs }

        recalculationJob?.cancel()
        _uiState.update { it.copy(isRecalculating = true) }

        recalculationJob = viewModelScope.launch {
            val result = withContext(computeDispatcher) {
                trimProcessor.applyTrim(
                    session = session,
                    originalPoints = points,
                    trimStartTimeMs = effectiveTrimStart,
                    trimEndTimeMs = effectiveTrimEnd
                )
            }
            latestComputedResult = result
            applyFormattedPreviewToState(result, latestMeasurementSystem)
        }
    }

    private fun applyFormattedPreviewToState(
        result: TrimProcessor.SessionProcessingResult,
        measurement: MeasurementSystem
    ) {
        _uiState.update { prev ->
            buildPreviewState(
                base = prev.copy(isRecalculating = false),
                result = result,
                measurement = measurement
            )
        }
    }

    private fun buildPreviewState(
        base: TrimSessionUiState,
        result: TrimProcessor.SessionProcessingResult,
        measurement: MeasurementSystem
    ): TrimSessionUiState {
        val updated = result.session
        val windowDuration = max(0L, base.selectedEndEpochMs - base.selectedStartEpochMs)
        return base.copy(
            previewSegments = result.segments,
            previewRawMaxSpeedMps = updated.maxSpeedMps,
            previewRawSkiDistanceMeters = updated.skiDistanceMeters,
            previewRawRunCount = updated.runCount,
            selectedDurationText = UnitFormatter.formatDuration(windowDuration),
            previewCleanDistance = UnitFormatter.formatDistance(
                meters = updated.skiDistanceMeters,
                preference = measurement
            ),
            previewMaxSpeed = UnitFormatter.formatDetailSpeed(
                speedMps = updated.maxSpeedMps,
                preference = measurement
            ),
            previewVerticalDrop = UnitFormatter.formatAltitude(
                meters = updated.totalDescentMeters,
                preference = measurement
            ),
            previewValidRunsText = UiText.pluralResource(
                R.plurals.runs_count,
                updated.runCount,
                updated.runCount
            ),
            canApplySuggestedTrim = isSuggestedTrimApplicable(
                suggestedEnd = base.originalSuggestedTrimEndEpochMs,
                selectedEnd = base.selectedEndEpochMs,
                selectedStart = base.selectedStartEpochMs
            ),
            canResetToOriginal = base.selectedStartEpochMs > base.rawMinEpochMs ||
                base.selectedEndEpochMs < base.rawMaxEpochMs ||
                loadedSession?.trimStartTimeMs != null ||
                loadedSession?.trimEndTimeMs != null
        )
    }

    private fun isSuggestedTrimApplicable(
        suggestedEnd: Long?,
        selectedEnd: Long,
        selectedStart: Long
    ): Boolean {
        if (suggestedEnd == null) return false
        return suggestedEnd > selectedStart && selectedEnd != suggestedEnd
    }
}
