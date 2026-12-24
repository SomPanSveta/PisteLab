package app.pistelab.android.ui.compare

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.pistelab.android.R
import app.pistelab.android.data.map.HistoryMapThumbnailRepository
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.engine.ComparableMatchTier
import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.GhostAltitudeSample
import app.pistelab.android.domain.engine.GhostComparator
import app.pistelab.android.domain.engine.GhostComparisonResult
import app.pistelab.android.domain.engine.RunCandidateDescriptor
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.history.HistoryMapViewportSpec
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.navigation.RunCompareRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ActiveRunPickerSlot {
    RUN_A,
    RUN_B
}

@Immutable
data class CompareRunOptionUi(
    val segmentId: String,
    val sessionId: String,
    val runNumber: Int,
    val title: UiText,
    val sessionDateAndNameText: String,
    val distance: FormattedQuantity,
    val verticalDrop: FormattedQuantity,
    val maxSpeed: FormattedQuantity,
    val pisteSpec: PisteVisualSpec?,
    val tierBadge: UiText?
)

@Immutable
data class GhostVerdictUi(
    val verdictHeadline: UiText,
    val isRunAFaster: Boolean?,
    val sharedDrop: FormattedQuantity,
    val topAltitude: FormattedQuantity,
    val bottomAltitude: FormattedQuantity,
    val speedEdgeAText: UiText?,
    val speedEdgeBText: UiText?,
    val samples: List<GhostAltitudeSample>
)

@Immutable
data class RunCompareUiState(
    val isLoading: Boolean = true,
    val hasEnoughRuns: Boolean = false,
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val runA: CompareRunOptionUi? = null,
    val runB: CompareRunOptionUi? = null,
    val pickerSlot: ActiveRunPickerSlot? = null,
    val pickerOptions: List<CompareRunOptionUi> = emptyList(),
    val verdict: GhostVerdictUi? = null,
    val isInsufficientOverlap: Boolean = false
)

private data class LoadedCatalogState(
    val isLoaded: Boolean = false,
    val descriptors: List<RunCandidateDescriptor> = emptyList(),
    val selectedRunASegmentId: String? = null,
    val selectedRunBSegmentId: String? = null,
    val activePickerSlot: ActiveRunPickerSlot? = null
)

@HiltViewModel
class RunCompareViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val skiSessionRepository: SkiSessionRepository,
    userPreferencesRepository: UserPreferencesRepository,
    private val ghostComparator: GhostComparator,
    private val mapThumbnailRepository: HistoryMapThumbnailRepository,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    fun getCachedMapThumbnail(
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? = mapThumbnailRepository.getCachedThumbnail(viewport, isDarkTheme)

    suspend fun loadMapThumbnail(
        viewport: HistoryMapViewportSpec,
        isDarkTheme: Boolean
    ): Bitmap? = mapThumbnailRepository.loadThumbnail(viewport, isDarkTheme)

    private val routeArgs: RunCompareRoute = runCatching {
        savedStateHandle.toRoute<RunCompareRoute>()
    }.getOrElse {
        RunCompareRoute(
            sessionId = savedStateHandle.get<String>("sessionId").orEmpty(),
            initialSegmentId = savedStateHandle.get<String>("initialSegmentId").orEmpty(),
            targetSegmentBId = savedStateHandle.get<String>("targetSegmentBId").orEmpty()
        )
    }

    private val catalogState = MutableStateFlow(LoadedCatalogState())
    private val segmentPointsCache = ConcurrentHashMap<String, List<TrackPoint>>()

    private suspend fun getOrLoadPointsForRun(descriptor: RunCandidateDescriptor): List<TrackPoint> {
        segmentPointsCache[descriptor.segment.id]?.let { return it }
        val seg = descriptor.segment
        val loaded = skiSessionRepository.getTrackPointsInRange(
            sessionId = seg.sessionId,
            startEpochMs = seg.startTimeEpochMs,
            endEpochMs = seg.endTimeEpochMs
        ).ifEmpty {
            skiSessionRepository.getTrackPoints(seg.sessionId).filter { pt ->
                pt.segmentId == seg.id ||
                    pt.timestampEpochMs in seg.startTimeEpochMs..seg.endTimeEpochMs
            }
        }
        if (segmentPointsCache.size >= 16) {
            segmentPointsCache.clear()
        }
        segmentPointsCache[seg.id] = loaded
        return loaded
    }

    val uiState: StateFlow<RunCompareUiState> = combine(
        catalogState,
        userPreferencesRepository.userPreferences
    ) { catalog, prefs ->
        if (!catalog.isLoaded) {
            return@combine RunCompareUiState(isLoading = true)
        }

        val measurement = prefs.measurementSystem
        val schemePref = prefs.pisteColorScheme
        val descriptors = catalog.descriptors

        if (descriptors.size < 2) {
            return@combine RunCompareUiState(
                isLoading = false,
                hasEnoughRuns = false,
                measurementSystem = measurement
            )
        }

        val descriptorById = descriptors.associateBy { it.segment.id }
        val descA = catalog.selectedRunASegmentId?.let { descriptorById[it] }
            ?: descriptors.first()
        val rankedAgainstA = ghostComparator.rankComparableCandidates(
            reference = descA,
            candidates = descriptors
        )
        val descB = catalog.selectedRunBSegmentId
            ?.takeIf { it != descA.segment.id }
            ?.let { descriptorById[it] }
            ?: rankedAgainstA.firstOrNull()?.descriptor

        val runAUi = toOptionUi(
            descriptor = descA,
            tier = null,
            measurement = measurement,
            schemePref = schemePref
        )
        val tierMapForA = rankedAgainstA.associate { it.descriptor.segment.id to it.matchTier }
        val runBUi = descB?.let {
            toOptionUi(
                descriptor = it,
                tier = tierMapForA[it.segment.id],
                measurement = measurement,
                schemePref = schemePref
            )
        }

        val pickerOptions = when (catalog.activePickerSlot) {
            ActiveRunPickerSlot.RUN_A -> {
                descriptors.map { d ->
                    toOptionUi(
                        descriptor = d,
                        tier = null,
                        measurement = measurement,
                        schemePref = schemePref
                    )
                }
            }

            ActiveRunPickerSlot.RUN_B -> {
                rankedAgainstA.map { ranked ->
                    toOptionUi(
                        descriptor = ranked.descriptor,
                        tier = ranked.matchTier,
                        measurement = measurement,
                        schemePref = schemePref
                    )
                }
            }

            null -> emptyList()
        }

        val ptsA = getOrLoadPointsForRun(descA)
        val ptsB = descB?.let { getOrLoadPointsForRun(it) }.orEmpty()

        val comparison = if (descB != null && ptsA.size >= 2 && ptsB.size >= 2) {
            ghostComparator.compare(pointsA = ptsA, pointsB = ptsB)
        } else {
            null
        }

        val verdictUi = (comparison as? GhostComparisonResult.Available)?.let { avail ->
            buildVerdictUi(avail, measurement)
        }

        RunCompareUiState(
            isLoading = false,
            hasEnoughRuns = true,
            measurementSystem = measurement,
            runA = runAUi,
            runB = runBUi,
            pickerSlot = catalog.activePickerSlot,
            pickerOptions = pickerOptions,
            verdict = verdictUi,
            isInsufficientOverlap = comparison is GhostComparisonResult.InsufficientOverlap
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = RunCompareUiState()
        )

    init {
        loadAllComparableRuns()
    }

    private fun loadAllComparableRuns() {
        viewModelScope.launch {
            val allSessions = skiSessionRepository.observeAllSessions().first()
            val sessionById = allSessions.associateBy { it.id }
            val allValidRuns = skiSessionRepository.getAllValidSkiRuns()
            val projectedEndpoints = skiSessionRepository.getValidSkiRunEndpoints()

            val fallbackSessionPoints = HashMap<String, List<TrackPoint>>()
            val descriptors = ArrayList<RunCandidateDescriptor>(allValidRuns.size)

            for (seg in allValidRuns) {
                val parentSession = sessionById[seg.sessionId] ?: continue
                if (projectedEndpoints != null) {
                    val endpoints = projectedEndpoints[seg.id] ?: continue
                    descriptors.add(
                        RunCandidateDescriptor(
                            segment = seg,
                            sessionTitle = parentSession.resortName ?: parentSession.title,
                            sessionStartEpochMs = parentSession.startTimeEpochMs,
                            startCoordinate = GeoCoordinate(
                                endpoints.startLatitude,
                                endpoints.startLongitude
                            ),
                            endCoordinate = GeoCoordinate(
                                endpoints.endLatitude,
                                endpoints.endLongitude
                            )
                        )
                    )
                } else {
                    val sessionPts = fallbackSessionPoints.getOrPut(seg.sessionId) {
                        skiSessionRepository.getTrackPoints(seg.sessionId)
                    }
                    val segPts = sessionPts.filter { pt ->
                        pt.segmentId == seg.id ||
                            pt.timestampEpochMs in seg.startTimeEpochMs..seg.endTimeEpochMs
                    }
                    if (segPts.size < 2) continue
                    if (segmentPointsCache.size < 16) {
                        segmentPointsCache[seg.id] = segPts
                    }
                    val firstPt = segPts.first()
                    val lastPt = segPts.last()
                    descriptors.add(
                        RunCandidateDescriptor(
                            segment = seg,
                            sessionTitle = parentSession.resortName ?: parentSession.title,
                            sessionStartEpochMs = parentSession.startTimeEpochMs,
                            startCoordinate = GeoCoordinate(firstPt.latitude, firstPt.longitude),
                            endCoordinate = GeoCoordinate(lastPt.latitude, lastPt.longitude)
                        )
                    )
                }
            }

            val orderedDescriptors = withContext(defaultDispatcher) {
                descriptors.sortedWith(
                    compareByDescending<RunCandidateDescriptor> {
                        it.segment.sessionId == routeArgs.sessionId
                    }
                        .thenByDescending { it.sessionStartEpochMs }
                        .thenBy { it.segment.orderIndex }
                )
            }

            val initialA = orderedDescriptors.firstOrNull {
                it.segment.id == routeArgs.initialSegmentId
            } ?: orderedDescriptors.firstOrNull()

            val explicitTargetB = routeArgs.targetSegmentBId
                .takeIf { it.isNotBlank() && it != initialA?.segment?.id }
                ?.let { targetId -> orderedDescriptors.firstOrNull { it.segment.id == targetId } }

            val initialB = explicitTargetB ?: if (initialA != null && orderedDescriptors.size >= 2) {
                withContext(defaultDispatcher) {
                    ghostComparator.rankComparableCandidates(
                        reference = initialA,
                        candidates = orderedDescriptors
                    ).firstOrNull()?.descriptor
                }
            } else {
                null
            }

            catalogState.value = LoadedCatalogState(
                isLoaded = true,
                descriptors = orderedDescriptors,
                selectedRunASegmentId = initialA?.segment?.id,
                selectedRunBSegmentId = initialB?.segment?.id
            )
        }
    }

    fun onOpenRunPicker(slot: ActiveRunPickerSlot) {
        catalogState.update { it.copy(activePickerSlot = slot) }
    }

    fun onDismissRunPicker() {
        catalogState.update { it.copy(activePickerSlot = null) }
    }

    fun onSelectRunOption(segmentId: String) {
        catalogState.update { current ->
            when (current.activePickerSlot) {
                ActiveRunPickerSlot.RUN_A -> {
                    val nextB = if (current.selectedRunBSegmentId == segmentId) {
                        val newRef = current.descriptors.firstOrNull { it.segment.id == segmentId }
                        if (newRef != null) {
                            ghostComparator.rankComparableCandidates(newRef, current.descriptors)
                                .firstOrNull()?.descriptor?.segment?.id
                        } else {
                            null
                        }
                    } else {
                        current.selectedRunBSegmentId
                    }
                    current.copy(
                        selectedRunASegmentId = segmentId,
                        selectedRunBSegmentId = nextB,
                        activePickerSlot = null
                    )
                }

                ActiveRunPickerSlot.RUN_B -> current.copy(
                    selectedRunBSegmentId = segmentId,
                    activePickerSlot = null
                )

                null -> current
            }
        }
    }

    private fun toOptionUi(
        descriptor: RunCandidateDescriptor,
        tier: ComparableMatchTier?,
        measurement: MeasurementSystem,
        schemePref: PisteColorScheme
    ): CompareRunOptionUi {
        val seg = descriptor.segment
        val runNum = seg.runNumber ?: 1
        val titleUi = if (!seg.featureName.isNullOrBlank()) {
            UiText.StringResource(
                resId = R.string.detail_run_named_title,
                args = listOf(runNum, seg.featureName)
            )
        } else {
            UiText.StringResource(
                resId = R.string.detail_run_default_title,
                args = listOf(runNum)
            )
        }

        val pisteSpec = seg.pisteDifficulty?.takeIf { it.isNotBlank() }?.let { rawTag ->
            PisteDifficultyMapper.map(
                rawOsmTag = rawTag,
                schemePreference = schemePref,
                latitude = descriptor.startCoordinate?.latitude,
                longitude = descriptor.startCoordinate?.longitude
            )
        }

        val tierUi = when (tier) {
            ComparableMatchTier.SAME_OSM_PISTE -> {
                UiText.StringResource(R.string.compare_tier_same_piste)
            }
            ComparableMatchTier.ELEVATION_OR_SPATIAL_OVERLAP -> {
                UiText.StringResource(R.string.compare_tier_overlap)
            }
            ComparableMatchTier.OTHER_RUN -> {
                UiText.StringResource(R.string.compare_tier_other)
            }
            null -> null
        }

        val dateText = UnitFormatter.formatDate(seg.startTimeEpochMs)
        val dateAndSession = "$dateText • ${descriptor.sessionTitle}"

        return CompareRunOptionUi(
            segmentId = seg.id,
            sessionId = seg.sessionId,
            runNumber = runNum,
            title = titleUi,
            sessionDateAndNameText = dateAndSession,
            distance = UnitFormatter.formatDistance(
                meters = seg.distanceMeters,
                preference = measurement,
                allowSubKilometerMeters = true
            ),
            verticalDrop = UnitFormatter.formatAltitude(
                meters = seg.elevationLossMeters,
                preference = measurement
            ),
            maxSpeed = UnitFormatter.formatDetailSpeed(
                speedMps = seg.maxSpeedMps,
                preference = measurement
            ),
            pisteSpec = pisteSpec,
            tierBadge = tierUi
        )
    }

    private fun buildVerdictUi(
        avail: GhostComparisonResult.Available,
        measurement: MeasurementSystem
    ): GhostVerdictUi {
        val delta = avail.finalDeltaTimeSec
        val absDeltaFormatted = UnitFormatter.formatDecimal(abs(delta), fractionDigits = 1)

        val (headline, isAFaster) = when {
            delta < -0.05 -> {
                UiText.StringResource(
                    resId = R.string.compare_verdict_a_faster,
                    args = listOf(absDeltaFormatted)
                ) to true
            }
            delta > 0.05 -> {
                UiText.StringResource(
                    resId = R.string.compare_verdict_b_faster,
                    args = listOf(absDeltaFormatted)
                ) to false
            }
            else -> {
                UiText.StringResource(
                    resId = R.string.compare_verdict_tie,
                    args = listOf(UnitFormatter.formatDecimal(0.0, fractionDigits = 1))
                ) to null
            }
        }

        val edgeAUi = if (avail.maxSpeedAdvantageAMps > 0.2f) {
            val spd = UnitFormatter.formatDetailSpeed(avail.maxSpeedAdvantageAMps, measurement)
                .toUiText()
            UiText.StringResource(
                resId = R.string.compare_max_speed_advantage_a,
                args = listOf(spd)
            )
        } else {
            null
        }

        val edgeBUi = if (avail.maxSpeedAdvantageBMps > 0.2f) {
            val spd = UnitFormatter.formatDetailSpeed(avail.maxSpeedAdvantageBMps, measurement)
                .toUiText()
            UiText.StringResource(
                resId = R.string.compare_max_speed_advantage_b,
                args = listOf(spd)
            )
        } else {
            null
        }

        return GhostVerdictUi(
            verdictHeadline = headline,
            isRunAFaster = isAFaster,
            sharedDrop = UnitFormatter.formatAltitude(avail.overlapDropMeters, measurement),
            topAltitude = UnitFormatter.formatAltitude(avail.topAltitudeMeters, measurement),
            bottomAltitude = UnitFormatter.formatAltitude(avail.bottomAltitudeMeters, measurement),
            speedEdgeAText = edgeAUi,
            speedEdgeBText = edgeBUi,
            samples = avail.samples
        )
    }
}
