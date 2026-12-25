package app.pistelab.android.ui.detail

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.pistelab.android.BuildConfig
import app.pistelab.android.R
import app.pistelab.android.data.export.SkiCardRenderSpec
import app.pistelab.android.data.health.HealthConnectAvailability
import app.pistelab.android.data.health.HealthConnectManager
import app.pistelab.android.data.health.HealthConnectSyncResult
import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.osm.OsmSyncOutcome
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.data.remote.strava.StravaWebUploadCoordinator
import app.pistelab.android.data.remote.strava.StravaWebUploadPrepOutcome
import app.pistelab.android.data.repository.SessionNoteRepository
import app.pistelab.android.data.repository.SessionPhotoRepository
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.domain.engine.AvalancheSlopeClassifier
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.engine.DayEfficiencyCalculator
import app.pistelab.android.domain.engine.DayEfficiencyCalculator.DayEfficiencyBreakdown
import app.pistelab.android.domain.engine.DayPisteAndLiftSummaryCalculator
import app.pistelab.android.domain.engine.GeoidModel
import app.pistelab.android.domain.engine.HeartRateZone
import app.pistelab.android.domain.engine.HeartRateZoneCalculator
import app.pistelab.android.domain.engine.MetricsCalculator
import app.pistelab.android.domain.engine.PisteLeaderboardCalculator
import app.pistelab.android.domain.engine.RunGroupingEngine
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.engine.TurnAnalyzer
import app.pistelab.android.domain.export.EncodedGpxPayload
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionPhotoPin
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.history.HistoryFilterEngine
import app.pistelab.android.ui.history.TrackSilhouetteBuilder
import app.pistelab.android.ui.history.TrackSilhouetteUi
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.SnowConditionChoiceUi
import app.pistelab.android.ui.i18n.SnowConditionUiMapper
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.map.MapAnnotationPin
import app.pistelab.android.ui.map.ReplayCursorPoint
import app.pistelab.android.ui.map.SpeedColorInterpolator
import app.pistelab.android.ui.navigation.SessionDetailRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import java.util.Locale
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DetailSectionTab {
    OVERVIEW,
    RUNS,
    ANALYTICS
}

enum class RunGroupingMode {
    FULL_DESCENTS,
    BY_SEGMENT
}

enum class StravaWebDialogPhase {
    PRE_LAUNCH_GUIDE,
    AWAITING_CONFIRMATION
}

@Immutable
data class StravaWebUploadDialogUi(
    val phase: StravaWebDialogPhase,
    val savedDisplayPath: String,
    val copiedDescription: String,
    val uploadUrl: String = StravaWebUploadCoordinator.STRAVA_WEB_UPLOAD_URL
)

sealed interface SessionDetailEvent {
    data class LaunchShareChooser(val chooserIntent: Intent) : SessionDetailEvent
    data class LaunchSafCreateGpxDocument(val suggestedFileName: String) : SessionDetailEvent
    data class OpenExternalUrl(val url: String, val preferCustomTab: Boolean = false) : SessionDetailEvent
    data class RequestHealthConnectPermissions(val permissions: Set<String>) : SessionDetailEvent
    data class OpenHealthConnectSettingsOrStore(val intent: Intent) : SessionDetailEvent
    data class ShowSnackbar(val message: UiText) : SessionDetailEvent
    data object NavigateBackAfterDelete : SessionDetailEvent
}

@Immutable
data class DifficultyBreakdownItemUi(
    val key: String,
    val visualSpec: PisteVisualSpec,
    val distance: FormattedQuantity,
    val fraction: Float,
    val percentage: Int
)

@Immutable
data class PisteDaySummaryUi(
    val key: String,
    val displayName: String,
    val visualSpec: PisteVisualSpec?,
    val runCount: Int,
    val distance: FormattedQuantity,
    val maxSpeed: FormattedQuantity
)

@Immutable
data class LiftDaySummaryUi(
    val key: String,
    val displayName: UiText,
    val rideCount: Int,
    val totalLiftDurationText: UiText,
    val totalQueueWaitText: UiText?,
    val avgQueueWaitText: UiText?
)

@Immutable
data class HeartRateZoneBucketUi(
    val zone: HeartRateZone,
    val bpmRangeText: String,
    val durationText: UiText,
    val fraction: Float,
    val percentage: Int
)

@Immutable
data class HeartRateZonesUi(
    val avgHrBpm: Int,
    val maxHrBpm: Int,
    val avgSkiingHrBpm: Int?,
    val avgLiftHrBpm: Int?,
    val buckets: List<HeartRateZoneBucketUi>
)

@Immutable
data class PistePrBadgeUi(
    val isPersonalRecord: Boolean,
    val totalComparableRuns: Int,
    val badgeText: UiText,
    val prSegmentId: String?
)

@Immutable
data class SignalQualityUi(
    val rawGpsPointCount: Int,
    val rawGpsPointCountFormatted: String,
    val medianHorizontalAccuracyMetersFormatted: String,
    val hasBarometer: Boolean,
    val geoidUndulationSignedMetersFormatted: String,
    val isDemAnchored: Boolean,
    val avgHeartRateBpm: Int? = null,
    val maxHeartRateBpm: Int? = null,
    val heartRateCoveragePct: Int? = null
)

@Immutable
data class RunDetailItemUi(
    val segmentId: String,
    val compareSegmentId: String = segmentId,
    val mapHighlightSegmentIds: Set<String> = setOf(segmentId),
    val runNumber: Int,
    val title: UiText,
    val routeSummaryText: UiText? = null,
    val isPisteSubtitle: Boolean = false,
    val pisteSpec: PisteVisualSpec?,
    val prBadge: PistePrBadgeUi? = null,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val netDurationText: UiText,
    val distance: FormattedQuantity,
    val verticalDrop: FormattedQuantity,
    val startAltitude: FormattedQuantity?,
    val endAltitude: FormattedQuantity?,
    val maxSpeed: FormattedQuantity,
    val avgSpeed: FormattedQuantity,
    val avgSlope: FormattedQuantity,
    val maxSlope: FormattedQuantity,
    val profileSamples: List<ProfileSample>,
    val turnCount: Int? = null,
    val turnCountText: UiText? = null,
    val leftTurnCount: Int? = null,
    val rightTurnCount: Int? = null,
    val turnSymmetryPct: Int? = null,
    val leftTurnFraction: Float = 0.5f,
    val avgTurnDurationFormatted: String? = null,
    val maxLateralGFormatted: String? = null
)

@Immutable
data class SessionDetailUiState(
    val isLoading: Boolean = true,
    val isNotFound: Boolean = false,
    val sessionId: String = "",
    val rawTitle: String = "",
    val rawResortName: String? = null,
    val knownResorts: List<String> = emptyList(),
    val title: UiText = UiText.StringResource(R.string.detail_screen_fallback_title),
    val resortSubtitle: String? = null,
    val dateText: String = "",
    val startTimeEpochMs: Long = 0L,
    val endTimeEpochMs: Long? = null,
    val mode: SkiMode = SkiMode.ALPINE,
    val isSkitourMode: Boolean = false,
    val isTrimmed: Boolean = false,
    val suggestedTrimEndEpochMs: Long? = null,
    val showCarTrimWarning: Boolean = false,
    val selectedTab: DetailSectionTab = DetailSectionTab.OVERVIEW,
    val showRenameDialog: Boolean = false,
    val showEditMetadataDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val isRecalculatingMetrics: Boolean = false,
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val activeTrackPoints: List<TrackPoint> = emptyList(),
    val segments: List<SessionSegment> = emptyList(),
    val rawMaxSpeedMps: Float = 0f,
    val hideLifts: Boolean = false,
    val replayCursor: ReplayCursorPoint? = null,
    val trackSilhouette: TrackSilhouetteUi? = null,
    val expandedRunSegmentId: String? = null,
    val highlightedSegmentId: String? = null,
    val highlightedSegmentIds: Set<String> = emptySet(),
    val highlightedRunNumber: Int? = null,
    val runGroupingMode: RunGroupingMode = RunGroupingMode.FULL_DESCENTS,
    val fullDescentCount: Int = 0,
    val segmentRunCount: Int = 0,
    val cleanSkiDistance: FormattedQuantity = UnitFormatter.formatDistance(0.0, MeasurementSystem.METRIC),
    val liftDistanceText: UiText = UiText.DynamicString(""),
    val verticalDrop: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val totalAscent: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val avgVam: FormattedQuantity = UnitFormatter.formatVam(0.0, MeasurementSystem.METRIC),
    val skinningDurationText: UiText = UnitFormatter.formatDuration(0L),
    val hasSkinningSegments: Boolean = false,
    val altitudeRangeText: UiText? = null,
    val maxSpeed: FormattedQuantity = UnitFormatter.formatDetailSpeed(0f, MeasurementSystem.METRIC),
    val avgSkiSpeed: FormattedQuantity = UnitFormatter.formatDetailSpeed(0f, MeasurementSystem.METRIC),
    val avgSlope: FormattedQuantity = UnitFormatter.formatSlope(0f, SlopeUnit.DEGREES),
    val maxSlope: FormattedQuantity = UnitFormatter.formatSlope(0f, SlopeUnit.DEGREES),
    val avalancheSlopeTier: AvalancheSlopeTier = AvalancheSlopeTier.NORMAL,
    val validRunsNumber: Int = 0,
    val validRunsCountText: UiText = UiText.pluralResource(R.plurals.runs_count, 0, 0),
    val totalTurnsNumber: Int? = null,
    val totalTurnsText: UiText? = null,
    val dayLeftTurnCount: Int? = null,
    val dayRightTurnCount: Int? = null,
    val dayTurnSymmetryPct: Int? = null,
    val dayLeftTurnFraction: Float = 0.5f,
    val dayAvgTurnDurationFormatted: String? = null,
    val maxLateralGFormatted: String? = null,
    val maxLateralGSubText: UiText? = null,
    val difficultyBreakdown: List<DifficultyBreakdownItemUi> = emptyList(),
    val topPistes: List<PisteDaySummaryUi> = emptyList(),
    val topLifts: List<LiftDaySummaryUi> = emptyList(),
    val matchedLiftsText: UiText? = null,
    val isMatchingOsm: Boolean = false,
    val osmMatchStatusText: UiText? = null,
    val isOsmMatchError: Boolean = false,
    val efficiency: DayEfficiencyBreakdown = DayEfficiencyCalculator.calculate(0L, 0L, 0L, 0L),
    val skiDurationText: UiText = UnitFormatter.formatDuration(0L),
    val liftDurationText: UiText = UnitFormatter.formatDuration(0L),
    val queueDurationText: UiText = UnitFormatter.formatDuration(0L),
    val idleDurationText: UiText = UnitFormatter.formatDuration(0L),
    val hasWeatherSnapshot: Boolean = false,
    val weatherVisual: WmoWeatherVisual = WmoWeatherMapper.map(null),
    val peakTemp: FormattedQuantity? = null,
    val valleyTemp: FormattedQuantity? = null,
    val windSpeed: FormattedQuantity? = null,
    val snowCondition: SnowCondition? = null,
    val snowConditionLabel: UiText? = null,
    val showSnowPickerSheet: Boolean = false,
    val snowConditionChoices: List<SnowConditionChoiceUi> = SnowConditionUiMapper.allChoices,
    val availableGears: List<SkiGear> = emptyList(),
    val assignedGearId: String? = null,
    val assignedGearName: String? = null,
    val showGearPickerSheet: Boolean = false,
    val chartAxisMode: ProfileAxisMode = ProfileAxisMode.TIME,
    val dayProfileSamples: List<ProfileSample> = emptyList(),
    val heartRateZones: HeartRateZonesUi? = null,
    val signalQuality: SignalQualityUi? = null,
    val runs: List<RunDetailItemUi> = emptyList(),
    val showExportSheet: Boolean = false,
    val showSkiCardDialog: Boolean = false,
    val preselectedSkiCardPhotoUri: String? = null,
    val dayNote: String? = null,
    val showDayNoteDialog: Boolean = false,
    val photoPins: List<SessionPhotoPin> = emptyList(),
    val mapPhotoAnnotations: List<MapAnnotationPin> = emptyList(),
    val selectedExportMode: GpxExportMode = GpxExportMode.FULL_DAY,
    val canExportSkiingOnly: Boolean = false,
    val isGeneratingGpx: Boolean = false,
    val isSavingPublicGpx: Boolean = false,
    val isGeneratingFit: Boolean = false,
    val isSavingPublicFit: Boolean = false,
    val isPreparingWebUpload: Boolean = false,
    val gpxErrorText: UiText? = null,
    val isStravaConfigured: Boolean = false,
    val hasCustomStravaCredentials: Boolean = false,
    val activeStravaClientId: String = "",
    val showStravaCredentialsDialog: Boolean = false,
    val isStravaConnected: Boolean = false,
    val stravaConnectedStatusText: UiText? = null,
    val stravaActivityId: Long? = null,
    val stravaWebSkipGuide: Boolean = false,
    val webUploadDialog: StravaWebUploadDialogUi? = null,
    val isUploadingToStrava: Boolean = false,
    val stravaUploadStatusText: UiText? = null,
    val stravaUploadErrorText: UiText? = null,
    val isSyncedToHealthConnect: Boolean = false,
    val isSyncingHealthConnect: Boolean = false
) {
    val isUploadedToStrava: Boolean
        get() = stravaActivityId != null &&
            (stravaActivityId > 0L || stravaActivityId == StravaWebUploadCoordinator.STRAVA_MANUAL_UPLOAD_ID)

    val hasDirectStravaActivityLink: Boolean
        get() = stravaActivityId != null && stravaActivityId > 0L

    val isManualStravaUpload: Boolean
        get() = stravaActivityId == StravaWebUploadCoordinator.STRAVA_MANUAL_UPLOAD_ID
}

internal sealed interface PendingSafGpxOperation {
    data class AssistedWebUpload(
        val pending: StravaWebUploadPrepOutcome.RequiresSafDocument
    ) : PendingSafGpxOperation

    data class PublicDownloadOnly(
        val payload: EncodedGpxPayload
    ) : PendingSafGpxOperation
}

internal data class LocalDetailControls(
    val selectedTab: DetailSectionTab = DetailSectionTab.OVERVIEW,
    val runGroupingMode: RunGroupingMode = RunGroupingMode.FULL_DESCENTS,
    val showRenameDialog: Boolean = false,
    val showEditMetadataDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val isRecalculatingMetrics: Boolean = false,
    val hideLifts: Boolean = false,
    val expandedRunSegmentId: String? = null,
    val highlightedSegmentId: String? = null,
    val showSnowPickerSheet: Boolean = false,
    val showGearPickerSheet: Boolean = false,
    val chartAxisMode: ProfileAxisMode = ProfileAxisMode.TIME,
    val showExportSheet: Boolean = false,
    val showSkiCardDialog: Boolean = false,
    val preselectedSkiCardPhotoUri: String? = null,
    val dayNote: String? = null,
    val showDayNoteDialog: Boolean = false,
    val photoPins: List<SessionPhotoPin> = emptyList(),
    val showStravaCredentialsDialog: Boolean = false,
    val selectedExportMode: GpxExportMode = GpxExportMode.FULL_DAY,
    val isGeneratingGpx: Boolean = false,
    val isSavingPublicGpx: Boolean = false,
    val isGeneratingFit: Boolean = false,
    val isSavingPublicFit: Boolean = false,
    val isPreparingWebUpload: Boolean = false,
    val gpxErrorText: UiText? = null,
    val webUploadDialog: StravaWebUploadDialogUi? = null,
    val isUploadingToStrava: Boolean = false,
    val stravaUploadStatusText: UiText? = null,
    val stravaUploadErrorText: UiText? = null,
    val isMatchingOsm: Boolean = false,
    val osmMatchStatusText: UiText? = null,
    val isOsmMatchError: Boolean = false,
    val lastDemAnchored: Boolean = false,
    val isSyncingHealthConnect: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val skiSessionRepository: SkiSessionRepository,
    userPreferencesRepository: UserPreferencesRepository,
    gearRepository: GearRepository,
    private val osmPisteMatchingService: OsmPisteMatchingService,
    stravaAuthManager: StravaAuthManager,
    private val terrariumDemSampler: TerrariumDemElevationSampler,
    private val sessionPhotoRepository: SessionPhotoRepository,
    private val sessionNoteRepository: SessionNoteRepository,
    private val exportDelegate: SessionExportDelegate,
    private val stravaDelegate: SessionStravaDelegate,
    private val healthConnectManager: HealthConnectManager,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val parsedRoute: SessionDetailRoute? = runCatching {
        savedStateHandle.toRoute<SessionDetailRoute>()
    }.getOrNull()

    val sessionId: String = parsedRoute?.sessionId
        ?: savedStateHandle.get<String>("sessionId").orEmpty()

    private val localControls = MutableStateFlow(
        LocalDetailControls(
            showSkiCardDialog = parsedRoute?.openSkiCard == true
        )
    )

    init {
        if (sessionId.isNotBlank()) {
            viewModelScope.launch {
                val savedPins = sessionPhotoRepository.getPinsForSession(sessionId)
                val savedNote = sessionNoteRepository.getNoteForSession(sessionId)
                if (savedPins.isNotEmpty() || savedNote != null) {
                    localControls.update {
                        it.copy(
                            photoPins = savedPins,
                            dayNote = savedNote
                        )
                    }
                }
            }
        }
    }
    private val replayCursorFlow = MutableStateFlow<ReplayCursorPoint?>(null)
    private var pendingSafOperation: PendingSafGpxOperation? = null

    private val eventChannel = Channel<SessionDetailEvent>(capacity = Channel.BUFFERED)
    val events: Flow<SessionDetailEvent> = eventChannel.receiveAsFlow()

    private val historicalRunsByOsmFlow: Flow<Pair<Map<String, List<SessionSegment>>, List<String>>> =
        skiSessionRepository.observeSegmentsForSession(sessionId)
            .map { segs ->
                segs.mapNotNull { it.osmFeatureId?.trim()?.takeIf(String::isNotEmpty) }
                    .distinct()
                    .sorted()
            }
            .distinctUntilChanged()
            .mapLatest { osmIds ->
                val runsByOsm = if (osmIds.isEmpty()) {
                    emptyMap()
                } else {
                    skiSessionRepository.getMatchingRunsByOsmFeatures(osmIds)
                        .groupBy { it.osmFeatureId.orEmpty() }
                }
                val knownResorts = skiSessionRepository.getDistinctResortNames()
                runsByOsm to knownResorts
            }

    private data class PrecomputedSessionAnalytics(
        val session: app.pistelab.android.domain.model.SkiSession?,
        val segments: List<SessionSegment> = emptyList(),
        val allPoints: List<TrackPoint> = emptyList(),
        val activePoints: List<TrackPoint> = emptyList(),
        val prefs: app.pistelab.android.domain.model.UserPreferences = app.pistelab.android.domain.model.UserPreferences(),
        val knownResorts: List<String> = emptyList(),
        val isTrimmed: Boolean = false,
        val effectiveStartMs: Long = 0L,
        val effectiveEndMs: Long? = null,
        val suggestedTrimEnd: Long? = null,
        val showCarTrimWarning: Boolean = false,
        val efficiency: DayEfficiencyBreakdown = DayEfficiencyCalculator.calculate(0L, 0L, 0L, 0L),
        val runItems: List<RunDetailItemUi> = emptyList(),
        val fullDescentItems: List<RunDetailItemUi> = emptyList(),
        val canExportSkiingOnly: Boolean = false,
        val difficultyItems: List<DifficultyBreakdownItemUi> = emptyList(),
        val matchedLiftsUi: UiText? = null,
        val totalTurnsNum: Int? = null,
        val totalTurnsUi: UiText? = null,
        val dayLeftTurns: Int? = null,
        val dayRightTurns: Int? = null,
        val daySymmetryPct: Int? = null,
        val dayLeftFrac: Float = 0.5f,
        val dayAvgTurnDurFormatted: String? = null,
        val peakGFormatted: String? = null,
        val maxLateralGSubUi: UiText? = null,
        val altitudeRangeText: UiText? = null,
        val liftDistUi: UiText = UiText.DynamicString(""),
        val hasWeather: Boolean = false,
        val displayTitle: String = "",
        val resortSub: String? = null,
        val isSkitourMode: Boolean = false,
        val skinningDurationMs: Long = 0L,
        val hasSkinningSegments: Boolean = false,
        val avgVamMetersPerHour: Double = 0.0,
        val effectiveDayMaxSlopeDeg: Float = 0f,
        val avalancheTier: AvalancheSlopeTier = AvalancheSlopeTier.NORMAL,
        val baseSignalQualityUi: SignalQualityUi? = null,
        val topPistesUi: List<PisteDaySummaryUi> = emptyList(),
        val topLiftsUi: List<LiftDaySummaryUi> = emptyList(),
        val heartRateZonesUi: HeartRateZonesUi? = null,
        val silhouetteUi: TrackSilhouetteUi? = null,
        val dayProfileSamples: List<ProfileSample> = emptyList()
    )

    private val precomputedAnalyticsFlow: Flow<PrecomputedSessionAnalytics> = combine(
        skiSessionRepository.observeSessionById(sessionId),
        skiSessionRepository.observeSegmentsForSession(sessionId),
        skiSessionRepository.observeTrackPoints(sessionId),
        userPreferencesRepository.userPreferences,
        historicalRunsByOsmFlow
    ) { session, segments, allPoints, prefs, (runsByOsm, knownResorts) ->
        if (session == null) {
            return@combine PrecomputedSessionAnalytics(session = null)
        }

        val measurement = prefs.measurementSystem
        val slopeUnit = prefs.slopeUnit
        val isTrimmed = session.trimStartTimeMs != null || session.trimEndTimeMs != null

        val activePoints = if (isTrimmed && allPoints.isNotEmpty()) {
            val minBound = session.trimStartTimeMs ?: allPoints.first().timestampEpochMs
            val maxBound = session.trimEndTimeMs ?: allPoints.last().timestampEpochMs
            sliceSortedPointsByTime(allPoints, minBound, maxBound)
        } else {
            allPoints
        }

        val effectiveStartMs = session.trimStartTimeMs
            ?: activePoints.firstOrNull()?.timestampEpochMs
            ?: session.startTimeEpochMs
        val effectiveEndMs = session.trimEndTimeMs
            ?: activePoints.lastOrNull()?.timestampEpochMs
            ?: session.endTimeEpochMs

        val suggestedTrimEnd = session.suggestedTrimEndTimeMs
        val showCarTrimWarning = suggestedTrimEnd != null &&
            (effectiveEndMs == null || effectiveEndMs > suggestedTrimEnd)

        val efficiency = DayEfficiencyCalculator.calculate(session)
        val firstPt = activePoints.firstOrNull()

        val metricsCalculator = MetricsCalculator()
        val enrichedSegments = segments.map { seg ->
            if (seg.type == SegmentType.SKIING && seg.runNumber != null) {
                val segPts = sliceSortedPointsByTime(activePoints, seg.startTimeEpochMs, seg.endTimeEpochMs)
                val cleanedMaxSlope = if (segPts.size >= 2) {
                    maxOf(
                        seg.avgSlopeDeg,
                        metricsCalculator.computeRollingMaxSlopeDeg(SegmentType.SKIING, segPts)
                    )
                } else {
                    seg.maxSlopeDeg
                }
                val withCleanSlope = seg.copy(maxSlopeDeg = cleanedMaxSlope)
                if ((withCleanSlope.turnCount ?: 0) <= 0) {
                    val gpsTurns = TurnAnalyzer.estimateTurnsFromGps(segPts)
                    if (gpsTurns.turnCount > 0) {
                        withCleanSlope.copy(
                            turnCount = gpsTurns.turnCount,
                            leftTurnCount = gpsTurns.leftTurnCount,
                            rightTurnCount = gpsTurns.rightTurnCount,
                            avgTurnDurationSec = gpsTurns.avgTurnDurationSec,
                            turnSymmetryPct = gpsTurns.turnSymmetryPct,
                            maxLateralG = withCleanSlope.maxLateralG ?: gpsTurns.maxLateralG
                        )
                    } else {
                        withCleanSlope
                    }
                } else {
                    withCleanSlope
                }
            } else {
                seg
            }
        }

        val validSkiRuns = enrichedSegments
            .filter { it.type == SegmentType.SKIING && it.runNumber != null }
            .sortedBy { it.orderIndex }

        val runItems = validSkiRuns.map { seg ->
            val runNum = seg.runNumber ?: 1
            val segPisteNames = listOfNotNull(seg.featureName?.trim()?.takeIf(String::isNotEmpty))
            val header = formatRunHeaderTexts(
                runNumber = runNum,
                pisteNames = segPisteNames,
                constituentSegmentCount = 1
            )

            val pisteSpec = seg.pisteDifficulty?.takeIf { it.isNotBlank() }?.let { rawTag ->
                PisteDifficultyMapper.map(
                    rawOsmTag = rawTag,
                    schemePreference = prefs.pisteColorScheme,
                    latitude = firstPt?.latitude,
                    longitude = firstPt?.longitude
                )
            }

            val runPts = sliceSortedPointsByTime(activePoints, seg.startTimeEpochMs, seg.endTimeEpochMs)

            val runTurns = seg.turnCount?.takeIf { it > 0 }
            val runLeft = seg.leftTurnCount
            val runRight = seg.rightTurnCount
            val leftFrac = if (runTurns != null && runLeft != null && runTurns > 0) {
                (runLeft.toFloat() / runTurns.toFloat()).coerceIn(0f, 1f)
            } else {
                0.5f
            }

            val prSummary = seg.osmFeatureId?.takeIf { it.isNotBlank() }?.let { osmId ->
                PisteLeaderboardCalculator.evaluateRun(
                    currentSegment = seg,
                    historicalMatches = runsByOsm[osmId].orEmpty()
                )
            }
            val prBadgeUi = prSummary?.takeIf { it.totalComparableRuns >= 2 || it.isPersonalRecord }?.let { pr ->
                val textUi = when {
                    pr.isPersonalRecord && pr.totalComparableRuns >= 2 -> UiText.StringResource(
                        resId = R.string.piste_pr_badge_first_format,
                        args = listOf(pr.totalComparableRuns)
                    )
                    pr.isPersonalRecord -> UiText.StringResource(R.string.piste_pr_badge_solo)
                    else -> UiText.StringResource(
                        resId = R.string.piste_pr_badge_rank_delta_format,
                        args = listOf(
                            pr.rank,
                            pr.totalComparableRuns,
                            UnitFormatter.formatDecimal(pr.deltaToPrSec, fractionDigits = 1)
                        )
                    )
                }
                PistePrBadgeUi(
                    isPersonalRecord = pr.isPersonalRecord,
                    totalComparableRuns = pr.totalComparableRuns,
                    badgeText = textUi,
                    prSegmentId = if (!pr.isPersonalRecord) pr.bestSegmentId else null
                )
            }

            RunDetailItemUi(
                segmentId = seg.id,
                compareSegmentId = seg.id,
                mapHighlightSegmentIds = setOf(seg.id),
                runNumber = runNum,
                title = header.title,
                routeSummaryText = header.subtitle,
                isPisteSubtitle = header.isPisteSubtitle,
                pisteSpec = pisteSpec,
                prBadge = prBadgeUi,
                startTimeEpochMs = seg.startTimeEpochMs,
                endTimeEpochMs = seg.endTimeEpochMs,
                netDurationText = UnitFormatter.formatDuration(seg.netDurationMs),
                distance = UnitFormatter.formatDistance(
                    meters = seg.distanceMeters,
                    preference = measurement,
                    allowSubKilometerMeters = true
                ),
                verticalDrop = UnitFormatter.formatAltitude(
                    meters = seg.elevationLossMeters,
                    preference = measurement
                ),
                startAltitude = seg.startAltitudeMeters?.let {
                    UnitFormatter.formatAltitude(it, measurement)
                },
                endAltitude = seg.endAltitudeMeters?.let {
                    UnitFormatter.formatAltitude(it, measurement)
                },
                maxSpeed = UnitFormatter.formatDetailSpeed(seg.maxSpeedMps, measurement),
                avgSpeed = UnitFormatter.formatDetailSpeed(seg.avgSpeedMps, measurement),
                avgSlope = UnitFormatter.formatSlope(seg.avgSlopeDeg, slopeUnit),
                maxSlope = UnitFormatter.formatSlope(seg.maxSlopeDeg, slopeUnit),
                profileSamples = buildProfileSamples(
                    points = runPts,
                    segments = listOf(seg),
                    maxSamples = 96
                ),
                turnCount = runTurns,
                turnCountText = runTurns?.let {
                    UiText.pluralResource(R.plurals.turns_count, it, it)
                },
                leftTurnCount = runLeft,
                rightTurnCount = runRight,
                turnSymmetryPct = seg.turnSymmetryPct?.roundToInt(),
                leftTurnFraction = leftFrac,
                avgTurnDurationFormatted = seg.avgTurnDurationSec?.let {
                    UnitFormatter.formatDecimal(it.toDouble(), fractionDigits = 1)
                },
                maxLateralGFormatted = seg.maxLateralG?.takeIf { it > 0.05f }?.let {
                    UnitFormatter.formatDecimal(it.toDouble(), fractionDigits = 2)
                }
            )
        }

        val combinedRuns = RunGroupingEngine.groupIntoFullDescents(enrichedSegments)
        val fullDescentItems = combinedRuns.map { combined ->
            val header = formatRunHeaderTexts(
                runNumber = combined.runNumber,
                pisteNames = combined.pisteNames,
                constituentSegmentCount = combined.constituentSegments.size
            )

            val pisteSpec = combined.dominantPisteDifficulty?.takeIf { it.isNotBlank() }?.let { rawTag ->
                PisteDifficultyMapper.map(
                    rawOsmTag = rawTag,
                    schemePreference = prefs.pisteColorScheme,
                    latitude = firstPt?.latitude,
                    longitude = firstPt?.longitude
                )
            }

            val singleUnderlyingPr = if (combined.constituentSegments.size == 1) {
                runItems.firstOrNull { it.segmentId == combined.primarySegmentId }?.prBadge
            } else {
                null
            }

            val runPts = sliceSortedPointsByTime(activePoints, combined.startTimeEpochMs, combined.endTimeEpochMs)

            val runTurns = combined.turnCount?.takeIf { it > 0 }
            val runLeft = combined.leftTurnCount
            val runRight = combined.rightTurnCount
            val leftFrac = if (runTurns != null && runLeft != null && runTurns > 0) {
                (runLeft.toFloat() / runTurns.toFloat()).coerceIn(0f, 1f)
            } else {
                0.5f
            }

            RunDetailItemUi(
                segmentId = combined.id,
                compareSegmentId = combined.primarySegmentId,
                mapHighlightSegmentIds = combined.segmentIds.toSet(),
                runNumber = combined.runNumber,
                title = header.title,
                routeSummaryText = header.subtitle,
                isPisteSubtitle = header.isPisteSubtitle,
                pisteSpec = pisteSpec,
                prBadge = singleUnderlyingPr,
                startTimeEpochMs = combined.startTimeEpochMs,
                endTimeEpochMs = combined.endTimeEpochMs,
                netDurationText = UnitFormatter.formatDuration(combined.netDurationMs),
                distance = UnitFormatter.formatDistance(
                    meters = combined.distanceMeters,
                    preference = measurement,
                    allowSubKilometerMeters = true
                ),
                verticalDrop = UnitFormatter.formatAltitude(
                    meters = combined.elevationLossMeters,
                    preference = measurement
                ),
                startAltitude = combined.startAltitudeMeters?.let {
                    UnitFormatter.formatAltitude(it, measurement)
                },
                endAltitude = combined.endAltitudeMeters?.let {
                    UnitFormatter.formatAltitude(it, measurement)
                },
                maxSpeed = UnitFormatter.formatDetailSpeed(combined.maxSpeedMps, measurement),
                avgSpeed = UnitFormatter.formatDetailSpeed(combined.avgSpeedMps, measurement),
                avgSlope = UnitFormatter.formatSlope(combined.avgSlopeDeg, slopeUnit),
                maxSlope = UnitFormatter.formatSlope(combined.maxSlopeDeg, slopeUnit),
                profileSamples = buildProfileSamples(
                    points = runPts,
                    segments = combined.constituentSegments,
                    maxSamples = 120
                ),
                turnCount = runTurns,
                turnCountText = runTurns?.let {
                    UiText.pluralResource(R.plurals.turns_count, it, it)
                },
                leftTurnCount = runLeft,
                rightTurnCount = runRight,
                turnSymmetryPct = combined.turnSymmetryPct?.roundToInt(),
                leftTurnFraction = leftFrac,
                avgTurnDurationFormatted = combined.avgTurnDurationSec?.let {
                    UnitFormatter.formatDecimal(it.toDouble(), fractionDigits = 1)
                },
                maxLateralGFormatted = combined.maxLateralG?.takeIf { it > 0.05f }?.let {
                    UnitFormatter.formatDecimal(it.toDouble(), fractionDigits = 2)
                }
            )
        }

        val difficultyItems = buildDifficultyBreakdown(
            easyMeters = session.easyDistanceMeters,
            intermediateMeters = session.intermediateDistanceMeters,
            advancedMeters = session.advancedDistanceMeters,
            freerideMeters = session.freerideDistanceMeters,
            measurement = measurement,
            schemePreference = prefs.pisteColorScheme,
            latitude = firstPt?.latitude,
            longitude = firstPt?.longitude
        )

        val matchedLiftNames = segments
            .filter { it.type == SegmentType.LIFT && !it.featureName.isNullOrBlank() }
            .mapNotNull { it.featureName?.trim() }
            .distinct()
        val matchedLiftsUi = if (matchedLiftNames.isNotEmpty()) {
            UiText.StringResource(
                resId = R.string.detail_lifts_matched_label,
                args = listOf(matchedLiftNames.joinToString(", "))
            )
        } else {
            null
        }

        val segmentTotalTurns = validSkiRuns.mapNotNull { it.turnCount?.takeIf { c -> c > 0 } }.sum()
        val totalTurnsNum = (session.totalTurns?.takeIf { it > 0 } ?: segmentTotalTurns).takeIf { it > 0 }
        val totalTurnsUi = totalTurnsNum?.let {
            UiText.pluralResource(R.plurals.turns_count, it, it)
        }
        val dayLeftTurns = validSkiRuns.mapNotNull { it.leftTurnCount }.takeIf { it.isNotEmpty() }?.sum()
        val dayRightTurns = validSkiRuns.mapNotNull { it.rightTurnCount }.takeIf { it.isNotEmpty() }?.sum()
        val daySymmetryPct = if (
            dayLeftTurns != null && dayRightTurns != null && (dayLeftTurns + dayRightTurns) > 0
        ) {
            val lrTotal = (dayLeftTurns + dayRightTurns).toFloat()
            ((1.0f - kotlin.math.abs(dayLeftTurns - dayRightTurns) / lrTotal) * 100f)
                .roundToInt()
                .coerceIn(0, 100)
        } else {
            null
        }
        val dayLeftFrac = if (
            dayLeftTurns != null && dayRightTurns != null && (dayLeftTurns + dayRightTurns) > 0
        ) {
            (dayLeftTurns.toFloat() / (dayLeftTurns + dayRightTurns).toFloat()).coerceIn(0f, 1f)
        } else {
            0.5f
        }
        val dayTurnDurNum = validSkiRuns.sumOf { seg ->
            val cnt = seg.turnCount?.takeIf { it > 0 } ?: 0
            val dur = seg.avgTurnDurationSec?.toDouble() ?: 0.0
            cnt * dur
        }
        val dayTurnDurDen = validSkiRuns.sumOf { seg ->
            if (seg.avgTurnDurationSec != null) (seg.turnCount?.takeIf { it > 0 } ?: 0) else 0
        }
        val dayAvgTurnDurFormatted = if (dayTurnDurDen > 0) {
            UnitFormatter.formatDecimal(dayTurnDurNum / dayTurnDurDen, fractionDigits = 1)
        } else {
            null
        }
        val resolvedPeakG = listOfNotNull(
            session.maxLateralG?.takeIf { it > 0.05f },
            validSkiRuns.mapNotNull { it.maxLateralG?.takeIf { g -> g > 0.05f } }.maxOrNull()
        ).maxOrNull()
        val peakGFormatted = resolvedPeakG?.let {
            UnitFormatter.formatDecimal(it.toDouble(), fractionDigits = 2)
        }
        val maxLateralGSubUi = peakGFormatted?.let { gStr ->
            UiText.StringResource(
                resId = R.string.detail_metric_max_g_sub,
                args = listOf(gStr)
            )
        }

        val altitudeRangeText = if (activePoints.isNotEmpty()) {
            val minAltUi = UnitFormatter.formatAltitude(
                meters = session.minAltitudeMeters,
                preference = measurement
            ).toUiText()
            val maxAltUi = UnitFormatter.formatAltitude(
                meters = session.maxAltitudeMeters,
                preference = measurement
            ).toUiText()
            UiText.StringResource(
                resId = R.string.detail_metric_altitude_range_sub,
                args = listOf(minAltUi, maxAltUi)
            )
        } else {
            null
        }

        val liftDistUi = UnitFormatter.formatDistance(
            meters = session.liftDistanceMeters,
            preference = measurement
        ).toUiText()

        val hasWeather = prefs.showWeatherInfo && (
            session.peakTempC != null ||
                session.valleyTempC != null ||
                session.windSpeedMps != null ||
                session.weatherCode != null
            )

        val canExportSkiingOnly = validSkiRuns.isNotEmpty()

        val displayTitle = session.title.trim().ifBlank {
            session.resortName?.trim().orEmpty()
        }
        val resortSub = session.resortName?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(displayTitle, ignoreCase = true)
        }

        val skinningSegments = segments.filter { it.type == SegmentType.SKINNING }
        val isSkitourMode = session.mode.hasHumanPoweredAscent || skinningSegments.isNotEmpty()
        val skinningDurationMs = skinningSegments.sumOf { it.netDurationMs }
        val skinningGainMeters = if (skinningSegments.isNotEmpty()) {
            skinningSegments.sumOf { it.elevationGainMeters }
        } else {
            session.totalAscentMeters
        }
        val avgVamMetersPerHour = AvalancheSlopeClassifier.computeVamMetersPerHour(
            elevationGainMeters = skinningGainMeters,
            durationMs = skinningDurationMs
        )
        val effectiveDayMaxSlopeDeg = if (activePoints.isNotEmpty() && validSkiRuns.isNotEmpty()) {
            validSkiRuns.maxOf { it.maxSlopeDeg }
        } else {
            session.maxSlopeDeg
        }
        val avalancheTier = AvalancheSlopeClassifier.classify(effectiveDayMaxSlopeDeg)

        val baseSignalQualityUi = buildSignalQualityUi(
            allPoints = allPoints,
            activePoints = activePoints,
            forceDemAnchored = false
        )
        val dayPisteLiftSummary = DayPisteAndLiftSummaryCalculator.calculate(enrichedSegments)
        val topPistesUi = dayPisteLiftSummary.pistes.map { piste ->
            PisteDaySummaryUi(
                key = piste.key,
                displayName = piste.displayName,
                visualSpec = piste.rawDifficulty?.let { rawTag ->
                    PisteDifficultyMapper.map(
                        rawOsmTag = rawTag,
                        schemePreference = prefs.pisteColorScheme,
                        latitude = firstPt?.latitude,
                        longitude = firstPt?.longitude
                    )
                },
                runCount = piste.runCount,
                distance = UnitFormatter.formatDistance(
                    meters = piste.totalDistanceMeters,
                    preference = measurement,
                    allowSubKilometerMeters = true
                ),
                maxSpeed = UnitFormatter.formatDetailSpeed(
                    speedMps = piste.maxSpeedMps,
                    preference = measurement
                )
            )
        }
        val topLiftsUi = dayPisteLiftSummary.lifts.map { lift ->
            val labelUi = if (!lift.displayName.isNullOrBlank()) {
                UiText.DynamicString(lift.displayName)
            } else {
                UiText.StringResource(R.string.map_feature_unnamed_lift)
            }
            LiftDaySummaryUi(
                key = lift.key,
                displayName = labelUi,
                rideCount = lift.rideCount,
                totalLiftDurationText = UnitFormatter.formatDuration(lift.totalLiftDurationMs),
                totalQueueWaitText = lift.totalQueueWaitMs.takeIf { it > 0L }?.let {
                    UnitFormatter.formatDuration(it)
                },
                avgQueueWaitText = lift.avgQueueWaitMs.takeIf { it > 0L && lift.queueEventsCount >= 2 }?.let {
                    UnitFormatter.formatDuration(it)
                }
            )
        }
        val heartRateZonesUi = HeartRateZoneCalculator.calculate(
            points = activePoints,
            segments = enrichedSegments
        )?.let { hr ->
            HeartRateZonesUi(
                avgHrBpm = hr.avgHrBpm,
                maxHrBpm = hr.maxHrBpm,
                avgSkiingHrBpm = hr.avgSkiingHrBpm,
                avgLiftHrBpm = hr.avgLiftHrBpm,
                buckets = hr.buckets.map { b ->
                    val rangeText = if (b.zone == HeartRateZone.Z5_PEAK) {
                        "${b.minBpm}+"
                    } else {
                        "${b.minBpm}–${b.maxBpm}"
                    }
                    HeartRateZoneBucketUi(
                        zone = b.zone,
                        bpmRangeText = rangeText,
                        durationText = UnitFormatter.formatDuration(b.durationMs),
                        fraction = b.fraction,
                        percentage = b.percentage
                    )
                }
            )
        }
        val silhouetteUi = if (activePoints.size >= 2) {
            val silStride = (activePoints.size / 180).coerceAtLeast(1)
            val stridedSamples = ArrayList<SessionSilhouetteSample>((activePoints.size / silStride) + 2)
            var idx = 0
            while (idx < activePoints.size) {
                val pt = activePoints[idx]
                stridedSamples.add(SessionSilhouetteSample(pt.latitude, pt.longitude, pt.speedMps))
                idx += silStride
            }
            if ((idx - silStride) != activePoints.lastIndex) {
                val lastPt = activePoints.last()
                stridedSamples.add(SessionSilhouetteSample(lastPt.latitude, lastPt.longitude, lastPt.speedMps))
            }
            TrackSilhouetteBuilder.build(
                samples = stridedSamples,
                referenceMaxSpeedMps = session.maxSpeedMps,
                maxPoints = 90
            )
        } else {
            null
        }

        PrecomputedSessionAnalytics(
            session = session,
            segments = segments,
            allPoints = allPoints,
            activePoints = activePoints,
            prefs = prefs,
            knownResorts = knownResorts,
            isTrimmed = isTrimmed,
            effectiveStartMs = effectiveStartMs,
            effectiveEndMs = effectiveEndMs,
            suggestedTrimEnd = suggestedTrimEnd,
            showCarTrimWarning = showCarTrimWarning,
            efficiency = efficiency,
            runItems = runItems,
            fullDescentItems = fullDescentItems,
            canExportSkiingOnly = canExportSkiingOnly,
            difficultyItems = difficultyItems,
            matchedLiftsUi = matchedLiftsUi,
            totalTurnsNum = totalTurnsNum,
            totalTurnsUi = totalTurnsUi,
            dayLeftTurns = dayLeftTurns,
            dayRightTurns = dayRightTurns,
            daySymmetryPct = daySymmetryPct,
            dayLeftFrac = dayLeftFrac,
            dayAvgTurnDurFormatted = dayAvgTurnDurFormatted,
            peakGFormatted = peakGFormatted,
            maxLateralGSubUi = maxLateralGSubUi,
            altitudeRangeText = altitudeRangeText,
            liftDistUi = liftDistUi,
            hasWeather = hasWeather,
            displayTitle = displayTitle,
            resortSub = resortSub,
            isSkitourMode = isSkitourMode,
            skinningDurationMs = skinningDurationMs,
            hasSkinningSegments = skinningSegments.isNotEmpty(),
            avgVamMetersPerHour = avgVamMetersPerHour,
            effectiveDayMaxSlopeDeg = effectiveDayMaxSlopeDeg,
            avalancheTier = avalancheTier,
            baseSignalQualityUi = baseSignalQualityUi,
            topPistesUi = topPistesUi,
            topLiftsUi = topLiftsUi,
            heartRateZonesUi = heartRateZonesUi,
            silhouetteUi = silhouetteUi,
            dayProfileSamples = buildProfileSamples(
                points = activePoints,
                segments = segments,
                maxSamples = 320
            )
        )
    }.flowOn(defaultDispatcher)

    private val baseUiStateFlow: Flow<SessionDetailUiState> = combine(
        precomputedAnalyticsFlow,
        combine(
            stravaAuthManager.connectionState,
            stravaAuthManager.credentialsStatus
        ) { stravaConnection, credsStatus ->
            stravaConnection to credsStatus
        },
        gearRepository.gearItems,
        osmPisteMatchingService.matchingSessionIds,
        localControls
    ) { analytics, (stravaConnection, credsStatus), gears, matchingOsmIds, controls ->
        val session = analytics.session
        if (session == null) {
            return@combine SessionDetailUiState(
                isLoading = false,
                isNotFound = true,
                sessionId = sessionId
            )
        }
        val prefs = analytics.prefs
        val measurement = prefs.measurementSystem
        val slopeUnit = prefs.slopeUnit
        val displayedRuns = when (controls.runGroupingMode) {
            RunGroupingMode.FULL_DESCENTS -> analytics.fullDescentItems
            RunGroupingMode.BY_SEGMENT -> analytics.runItems
        }
        val highlightedRunItem = displayedRuns
            .firstOrNull { it.segmentId == controls.highlightedSegmentId }
        val highlightedSegmentIds = highlightedRunItem?.mapHighlightSegmentIds ?: emptySet()
        val highlightedRunNumber = highlightedRunItem?.runNumber
        val effectiveExportMode = if (!analytics.canExportSkiingOnly &&
            controls.selectedExportMode == GpxExportMode.SKIING_ONLY
        ) {
            GpxExportMode.FULL_DAY
        } else {
            controls.selectedExportMode
        }
        val stravaConnectedStatus = if (stravaConnection.isConnected) {
            val athleteName = stravaConnection.athleteName?.takeIf { it.isNotBlank() }
            if (athleteName != null) {
                UiText.StringResource(
                    resId = R.string.settings_strava_status_connected_named,
                    args = listOf(athleteName)
                )
            } else {
                UiText.StringResource(R.string.settings_strava_status_connected)
            }
        } else {
            null
        }
        val assignedGear = gears.firstOrNull { it.id == session.gearId }
        val signalQualityUi = if (controls.lastDemAnchored && analytics.baseSignalQualityUi?.isDemAnchored == false) {
            buildSignalQualityUi(
                allPoints = analytics.allPoints,
                activePoints = analytics.activePoints,
                forceDemAnchored = true
            )
        } else {
            analytics.baseSignalQualityUi
        }

        SessionDetailUiState(
            isLoading = false,
            isNotFound = false,
            sessionId = session.id,
            rawTitle = analytics.displayTitle,
            rawResortName = session.resortName?.trim()?.takeIf { it.isNotEmpty() },
            knownResorts = analytics.knownResorts,
            title = UiText.DynamicString(analytics.displayTitle),
            resortSubtitle = analytics.resortSub,
            dateText = UnitFormatter.formatDate(analytics.effectiveStartMs),
            startTimeEpochMs = analytics.effectiveStartMs,
            endTimeEpochMs = analytics.effectiveEndMs,
            mode = session.mode,
            isSkitourMode = analytics.isSkitourMode,
            isTrimmed = analytics.isTrimmed,
            suggestedTrimEndEpochMs = analytics.suggestedTrimEnd,
            showCarTrimWarning = analytics.showCarTrimWarning,
            selectedTab = controls.selectedTab,
            showRenameDialog = controls.showRenameDialog,
            showEditMetadataDialog = controls.showEditMetadataDialog,
            showDeleteDialog = controls.showDeleteDialog,
            isRecalculatingMetrics = controls.isRecalculatingMetrics,
            measurementSystem = measurement,
            activeTrackPoints = analytics.activePoints,
            segments = analytics.segments,
            rawMaxSpeedMps = session.maxSpeedMps,
            hideLifts = controls.hideLifts,
            replayCursor = null,
            trackSilhouette = analytics.silhouetteUi,
            expandedRunSegmentId = controls.expandedRunSegmentId,
            highlightedSegmentId = controls.highlightedSegmentId,
            highlightedSegmentIds = highlightedSegmentIds,
            highlightedRunNumber = highlightedRunNumber,
            runGroupingMode = controls.runGroupingMode,
            fullDescentCount = analytics.fullDescentItems.size,
            segmentRunCount = analytics.runItems.size,
            cleanSkiDistance = UnitFormatter.formatDistance(
                meters = session.skiDistanceMeters,
                preference = measurement
            ),
            liftDistanceText = UiText.StringResource(
                resId = R.string.detail_metric_lift_distance_sub,
                args = listOf(analytics.liftDistUi)
            ),
            verticalDrop = UnitFormatter.formatAltitude(
                meters = session.totalDescentMeters,
                preference = measurement
            ),
            totalAscent = UnitFormatter.formatAltitude(
                meters = session.totalAscentMeters,
                preference = measurement
            ),
            avgVam = UnitFormatter.formatVam(
                vamMetersPerHour = analytics.avgVamMetersPerHour,
                preference = measurement
            ),
            skinningDurationText = UnitFormatter.formatDuration(analytics.skinningDurationMs),
            hasSkinningSegments = analytics.hasSkinningSegments,
            altitudeRangeText = analytics.altitudeRangeText,
            maxSpeed = UnitFormatter.formatDetailSpeed(
                speedMps = session.maxSpeedMps,
                preference = measurement
            ),
            avgSkiSpeed = UnitFormatter.formatDetailSpeed(
                speedMps = session.avgSkiSpeedMps,
                preference = measurement
            ),
            avgSlope = UnitFormatter.formatSlope(
                slopeDegrees = session.avgSlopeDeg,
                slopeUnit = slopeUnit
            ),
            maxSlope = UnitFormatter.formatSlope(
                slopeDegrees = analytics.effectiveDayMaxSlopeDeg,
                slopeUnit = slopeUnit
            ),
            avalancheSlopeTier = analytics.avalancheTier,
            validRunsNumber = analytics.fullDescentItems.size,
            validRunsCountText = UiText.pluralResource(
                R.plurals.runs_count,
                analytics.fullDescentItems.size,
                analytics.fullDescentItems.size
            ),
            totalTurnsNumber = analytics.totalTurnsNum,
            totalTurnsText = analytics.totalTurnsUi,
            dayLeftTurnCount = analytics.dayLeftTurns,
            dayRightTurnCount = analytics.dayRightTurns,
            dayTurnSymmetryPct = analytics.daySymmetryPct,
            dayLeftTurnFraction = analytics.dayLeftFrac,
            dayAvgTurnDurationFormatted = analytics.dayAvgTurnDurFormatted,
            maxLateralGFormatted = analytics.peakGFormatted,
            maxLateralGSubText = analytics.maxLateralGSubUi,
            difficultyBreakdown = analytics.difficultyItems,
            topPistes = analytics.topPistesUi,
            topLifts = analytics.topLiftsUi,
            matchedLiftsText = analytics.matchedLiftsUi,
            isMatchingOsm = controls.isMatchingOsm || (sessionId in matchingOsmIds),
            osmMatchStatusText = controls.osmMatchStatusText
                ?: if (sessionId in matchingOsmIds) {
                    UiText.StringResource(R.string.detail_osm_matching_progress)
                } else {
                    null
                },
            isOsmMatchError = controls.isOsmMatchError,
            efficiency = analytics.efficiency,
            skiDurationText = UnitFormatter.formatDuration(session.skiDurationMs),
            liftDurationText = UnitFormatter.formatDuration(session.liftDurationMs),
            queueDurationText = UnitFormatter.formatDuration(session.queueDurationMs),
            idleDurationText = UnitFormatter.formatDuration(session.idleDurationMs),
            hasWeatherSnapshot = analytics.hasWeather,
            weatherVisual = WmoWeatherMapper.map(session.weatherCode),
            peakTemp = session.peakTempC?.let {
                UnitFormatter.formatTemperature(it, measurement)
            },
            valleyTemp = session.valleyTempC?.let {
                UnitFormatter.formatTemperature(it, measurement)
            },
            windSpeed = session.windSpeedMps?.let {
                UnitFormatter.formatLiveSpeed(it, measurement)
            },
            snowCondition = session.snowCondition,
            snowConditionLabel = session.snowCondition?.let {
                SnowConditionUiMapper.labelFor(it)
            },
            showSnowPickerSheet = controls.showSnowPickerSheet,
            availableGears = gears,
            assignedGearId = assignedGear?.id ?: session.gearId,
            assignedGearName = assignedGear?.name,
            showGearPickerSheet = controls.showGearPickerSheet,
            chartAxisMode = controls.chartAxisMode,
            dayProfileSamples = analytics.dayProfileSamples,
            heartRateZones = analytics.heartRateZonesUi,
            signalQuality = signalQualityUi,
            runs = displayedRuns,
            showExportSheet = controls.showExportSheet,
            showSkiCardDialog = controls.showSkiCardDialog,
            preselectedSkiCardPhotoUri = controls.preselectedSkiCardPhotoUri,
            dayNote = controls.dayNote,
            showDayNoteDialog = controls.showDayNoteDialog,
            photoPins = controls.photoPins,
            mapPhotoAnnotations = controls.photoPins.mapIndexed { idx, pin ->
                MapAnnotationPin(
                    id = pin.id,
                    latitude = pin.latitude,
                    longitude = pin.longitude,
                    label = "📷 ${idx + 1}",
                    accentHex = "#FFB300"
                )
            },
            selectedExportMode = effectiveExportMode,
            canExportSkiingOnly = analytics.canExportSkiingOnly,
            isGeneratingGpx = controls.isGeneratingGpx,
            isSavingPublicGpx = controls.isSavingPublicGpx,
            isGeneratingFit = controls.isGeneratingFit,
            isSavingPublicFit = controls.isSavingPublicFit,
            isPreparingWebUpload = controls.isPreparingWebUpload,
            gpxErrorText = controls.gpxErrorText,
            isStravaConfigured = credsStatus.isConfigured,
            hasCustomStravaCredentials = credsStatus.hasCustomOverride,
            activeStravaClientId = credsStatus.activeClientId,
            showStravaCredentialsDialog = controls.showStravaCredentialsDialog,
            isStravaConnected = stravaConnection.isConnected,
            stravaConnectedStatusText = stravaConnectedStatus,
            stravaActivityId = session.stravaActivityId,
            stravaWebSkipGuide = prefs.stravaWebSkipGuide,
            webUploadDialog = controls.webUploadDialog,
            isUploadingToStrava = controls.isUploadingToStrava,
            stravaUploadStatusText = controls.stravaUploadStatusText,
            stravaUploadErrorText = controls.stravaUploadErrorText,
            isSyncingHealthConnect = controls.isSyncingHealthConnect
        )
    }.flowOn(defaultDispatcher)

    val uiState: StateFlow<SessionDetailUiState> = combine(
        baseUiStateFlow,
        replayCursorFlow,
        healthConnectManager.status
    ) { base, cursor, hcStatus ->
        val synced = sessionId in hcStatus.syncedSessionIds
        if (base.replayCursor == cursor && base.isSyncedToHealthConnect == synced) {
            base
        } else {
            base.copy(
                replayCursor = cursor,
                isSyncedToHealthConnect = synced
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SessionDetailUiState(sessionId = sessionId)
    )

    fun onSelectTab(tab: DetailSectionTab) {
        localControls.update { it.copy(selectedTab = tab) }
    }

    fun healthConnectPermissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        healthConnectManager.createRequestPermissionsContract()

    fun onSyncToHealthConnectClick() {
        if (sessionId.isBlank() || localControls.value.isSyncingHealthConnect) return
        viewModelScope.launch {
            val status = healthConnectManager.refreshStatus()
            when {
                status.availability != HealthConnectAvailability.AVAILABLE -> {
                    eventChannel.trySend(
                        SessionDetailEvent.ShowSnackbar(
                            UiText.StringResource(R.string.health_connect_sync_unavailable)
                        )
                    )
                    eventChannel.trySend(
                        SessionDetailEvent.OpenHealthConnectSettingsOrStore(
                            healthConnectManager.buildInstallOrSettingsIntent()
                        )
                    )
                }

                !status.hasWritePermissions -> {
                    eventChannel.trySend(
                        SessionDetailEvent.RequestHealthConnectPermissions(
                            HealthConnectManager.REQUIRED_WRITE_PERMISSIONS
                        )
                    )
                }

                else -> {
                    performHealthConnectSync()
                }
            }
        }
    }

    fun onHealthConnectPermissionsResult(granted: Set<String>) {
        viewModelScope.launch {
            healthConnectManager.refreshStatus()
            if (granted.containsAll(HealthConnectManager.REQUIRED_WRITE_PERMISSIONS)) {
                performHealthConnectSync()
            } else {
                eventChannel.trySend(
                    SessionDetailEvent.ShowSnackbar(
                        UiText.StringResource(R.string.health_connect_permissions_denied)
                    )
                )
            }
        }
    }

    private suspend fun performHealthConnectSync() {
        localControls.update { it.copy(isSyncingHealthConnect = true) }
        val result = healthConnectManager.syncSession(sessionId)
        localControls.update { it.copy(isSyncingHealthConnect = false) }
        val msg = when (result) {
            is HealthConnectSyncResult.Success -> {
                UiText.StringResource(R.string.health_connect_sync_success)
            }
            HealthConnectSyncResult.Unavailable -> {
                UiText.StringResource(R.string.health_connect_sync_unavailable)
            }
            HealthConnectSyncResult.MissingPermissions -> {
                UiText.StringResource(R.string.health_connect_permissions_denied)
            }
            HealthConnectSyncResult.SessionNotFound,
            is HealthConnectSyncResult.Failure -> {
                UiText.StringResource(R.string.health_connect_sync_failed)
            }
        }
        eventChannel.trySend(SessionDetailEvent.ShowSnackbar(msg))
    }

    fun onRunGroupingModeChanged(mode: RunGroupingMode) {
        localControls.update { current ->
            if (current.runGroupingMode == mode) {
                current
            } else {
                current.copy(
                    runGroupingMode = mode,
                    expandedRunSegmentId = null,
                    highlightedSegmentId = null
                )
            }
        }
    }

    fun onOpenRenameDialog() {
        localControls.update { it.copy(showRenameDialog = true) }
    }

    fun onRecalculateMetricsClick() {
        if (sessionId.isBlank() || localControls.value.isRecalculatingMetrics) return
        localControls.update { it.copy(isRecalculatingMetrics = true) }
        viewModelScope.launch {
            try {
                val session = skiSessionRepository.getSessionById(sessionId) ?: return@launch
                val allPoints = skiSessionRepository.getTrackPoints(sessionId)
                if (allPoints.size < 2) return@launch
                val existingSegments = skiSessionRepository.getSegmentsForSession(sessionId)

                val demLookup = runCatching {
                    terrariumDemSampler.prepareLookupForPoints(allPoints)
                }.getOrNull()

                val processed = withContext(defaultDispatcher) {
                    TrimProcessor().processSession(
                        session = session,
                        originalPoints = allPoints,
                        recomputeElevationFusion = true,
                        existingSegments = existingSegments,
                        demLookup = demLookup
                    )
                }
                if (processed.demAnchoredPointCount > 0) {
                    localControls.update { it.copy(lastDemAnchored = true) }
                }

                skiSessionRepository.saveRecalculatedSession(
                    session = processed.session,
                    updatedPoints = processed.smoothedAllPoints,
                    segments = processed.segments
                )
                eventChannel.trySend(
                    SessionDetailEvent.ShowSnackbar(
                        UiText.StringResource(R.string.session_recalculate_saved_snackbar)
                    )
                )
            } finally {
                localControls.update { it.copy(isRecalculatingMetrics = false) }
            }
        }
    }

    fun onDismissRenameDialog() {
        localControls.update { it.copy(showRenameDialog = false) }
    }

    fun onConfirmRename(newTitle: String) {
        val sanitized = newTitle.trim()
        localControls.update { it.copy(showRenameDialog = false) }
        if (sanitized.isEmpty() || sessionId.isBlank()) return
        viewModelScope.launch {
            skiSessionRepository.renameSession(sessionId, sanitized)
            eventChannel.trySend(
                SessionDetailEvent.ShowSnackbar(
                    UiText.StringResource(R.string.session_rename_saved_snackbar)
                )
            )
        }
    }

    fun onOpenEditMetadataDialog() {
        localControls.update { it.copy(showEditMetadataDialog = true) }
    }

    fun onDismissEditMetadataDialog() {
        localControls.update { it.copy(showEditMetadataDialog = false) }
    }

    fun onSaveSessionMetadata(resortName: String?, gearId: String?, mode: SkiMode) {
        localControls.update { it.copy(showEditMetadataDialog = false) }
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            val sanitizedResort = resortName?.trim()?.takeIf { it.isNotEmpty() }
            val currentSession = skiSessionRepository.getSessionById(sessionId)
            if (currentSession != null && currentSession.mode != mode) {
                localControls.update { it.copy(isRecalculatingMetrics = true) }
                try {
                    val allPoints = skiSessionRepository.getTrackPoints(sessionId)
                    val existingSegments = skiSessionRepository.getSegmentsForSession(sessionId)
                    if (allPoints.size >= 2) {
                        val updatedBase = currentSession.copy(
                            resortName = sanitizedResort,
                            gearId = gearId,
                            mode = mode
                        )
                        val processed = withContext(defaultDispatcher) {
                            TrimProcessor().processSession(
                                session = updatedBase,
                                originalPoints = allPoints,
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
                        skiSessionRepository.updateSessionMode(sessionId, mode)
                        skiSessionRepository.updateSessionResortName(sessionId, sanitizedResort)
                        skiSessionRepository.updateSessionGear(sessionId, gearId)
                    }
                } finally {
                    localControls.update { it.copy(isRecalculatingMetrics = false) }
                }
            } else {
                skiSessionRepository.updateSessionResortName(sessionId, sanitizedResort)
                skiSessionRepository.updateSessionGear(sessionId, gearId)
            }
            eventChannel.trySend(
                SessionDetailEvent.ShowSnackbar(
                    UiText.StringResource(R.string.session_metadata_saved_snackbar)
                )
            )
        }
    }

    fun onOpenDeleteDialog() {
        localControls.update { it.copy(showDeleteDialog = true) }
    }

    fun onDismissDeleteDialog() {
        localControls.update { it.copy(showDeleteDialog = false) }
    }

    fun onConfirmDeleteSession() {
        localControls.update { it.copy(showDeleteDialog = false) }
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            skiSessionRepository.deleteSession(sessionId)
            sessionNoteRepository.deleteNoteForSession(sessionId)
            eventChannel.trySend(SessionDetailEvent.NavigateBackAfterDelete)
        }
    }

    fun onOpenDayNoteDialog() {
        localControls.update { it.copy(showDayNoteDialog = true) }
    }

    fun onDismissDayNoteDialog() {
        localControls.update { it.copy(showDayNoteDialog = false) }
    }

    fun onSaveDayNote(rawNote: String?) {
        val normalized = SessionNoteRepository.normalizeNote(rawNote)
        localControls.update {
            it.copy(
                dayNote = normalized,
                showDayNoteDialog = false
            )
        }
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            sessionNoteRepository.saveNoteForSession(sessionId, normalized)
        }
    }

    fun onToggleHideLifts() {
        localControls.update { it.copy(hideLifts = !it.hideLifts) }
    }

    fun onToggleRunExpanded(segmentId: String) {
        localControls.update { current ->
            val collapsing = current.expandedRunSegmentId == segmentId
            if (collapsing) {
                current.copy(
                    expandedRunSegmentId = null,
                    highlightedSegmentId = if (current.highlightedSegmentId == segmentId) {
                        null
                    } else {
                        current.highlightedSegmentId
                    }
                )
            } else {
                current.copy(
                    expandedRunSegmentId = segmentId,
                    highlightedSegmentId = segmentId
                )
            }
        }
    }

    fun onHighlightRunOnMap(segmentId: String?) {
        localControls.update { current ->
            val next = if (current.highlightedSegmentId == segmentId) null else segmentId
            current.copy(highlightedSegmentId = next)
        }
    }

    fun onClearHighlightedRun() {
        localControls.update { it.copy(highlightedSegmentId = null) }
    }

    fun onChartAxisModeChanged(mode: ProfileAxisMode) {
        localControls.update { it.copy(chartAxisMode = mode) }
    }

    fun onChartScrubSampleChanged(sample: ProfileSample?) {
        val cursor = sample?.takeIf { it.hasCoordinates }?.let { s ->
            val refMax = max(uiState.value.rawMaxSpeedMps, 12f)
            val colorHex = when (s.activityState) {
                app.pistelab.android.domain.model.ActivityState.SKINNING -> "#22E58A"
                app.pistelab.android.domain.model.ActivityState.LIFT -> "#FFB300"
                else -> SpeedColorInterpolator.colorHexForSpeed(s.speedMps, refMax)
            }
            ReplayCursorPoint(
                latitude = s.latitude,
                longitude = s.longitude,
                accentHex = colorHex
            )
        }
        replayCursorFlow.value = cursor
    }

    fun onOpenSnowPicker() {
        localControls.update { it.copy(showSnowPickerSheet = true) }
    }

    fun onDismissSnowPicker() {
        localControls.update { it.copy(showSnowPickerSheet = false) }
    }

    fun onUpdateSnowCondition(condition: SnowCondition?) {
        localControls.update { it.copy(showSnowPickerSheet = false) }
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            skiSessionRepository.updateSnowCondition(sessionId, condition)
        }
    }

    fun onOpenGearPicker() {
        localControls.update { it.copy(showGearPickerSheet = true) }
    }

    fun onDismissGearPicker() {
        localControls.update { it.copy(showGearPickerSheet = false) }
    }

    fun onUpdateSessionGear(gearId: String?) {
        localControls.update { it.copy(showGearPickerSheet = false) }
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            skiSessionRepository.updateSessionGear(sessionId, gearId)
        }
    }

    fun onOpenSkiCardStudio() {
        localControls.update {
            it.copy(
                showExportSheet = false,
                showSkiCardDialog = true,
                preselectedSkiCardPhotoUri = null
            )
        }
    }

    fun onUsePhotoInSkiCard(contentUri: String) {
        localControls.update {
            it.copy(
                showExportSheet = false,
                showSkiCardDialog = true,
                preselectedSkiCardPhotoUri = contentUri
            )
        }
    }

    fun onDismissSkiCardStudio() {
        localControls.update { it.copy(showSkiCardDialog = false, preselectedSkiCardPhotoUri = null) }
    }

    fun onAttachPhotosFromPicker(uris: List<Uri>) {
        if (uris.isEmpty() || sessionId.isBlank()) return
        viewModelScope.launch {
            val points = skiSessionRepository.getTrackPoints(sessionId)
            val updated = sessionPhotoRepository.attachPickedPhotos(sessionId, uris, points)
            localControls.update { it.copy(photoPins = updated) }
            if (updated.isNotEmpty()) {
                eventChannel.trySend(
                    SessionDetailEvent.ShowSnackbar(
                        UiText.StringResource(R.string.detail_photos_attached_snackbar, listOf(updated.size))
                    )
                )
            }
        }
    }

    fun onRemovePhotoPin(pinId: String) {
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            val updated = sessionPhotoRepository.removePin(sessionId, pinId)
            localControls.update { it.copy(photoPins = updated) }
        }
    }

    fun onFocusPhotoPinOnMap(pin: SessionPhotoPin) {
        replayCursorFlow.value = ReplayCursorPoint(
            latitude = pin.latitude,
            longitude = pin.longitude,
            accentHex = "#FFB300"
        )
    }

    suspend fun decodePhotoThumbnail(contentUri: String): Bitmap? =
        sessionPhotoRepository.decodeThumbnail(contentUri)

    suspend fun renderSkiCardBitmap(spec: SkiCardRenderSpec): Bitmap =
        exportDelegate.renderSkiCardBitmap(spec)

    fun onShareSkiCard(bitmap: Bitmap, spec: SkiCardRenderSpec) {
        exportDelegate.shareSkiCard(viewModelScope, bitmap, spec, eventChannel)
    }

    fun onOpenExportSheet() {
        localControls.update {
            it.copy(
                showExportSheet = true,
                gpxErrorText = null,
                stravaUploadErrorText = null
            )
        }
    }

    fun onDismissExportSheet() {
        localControls.update { it.copy(showExportSheet = false) }
    }

    fun onSelectExportMode(mode: GpxExportMode) {
        localControls.update {
            it.copy(
                selectedExportMode = mode,
                gpxErrorText = null,
                stravaUploadErrorText = null
            )
        }
    }

    fun onExportGpxClick() {
        exportDelegate.exportGpx(
            scope = viewModelScope,
            sessionId = sessionId,
            mode = uiState.value.selectedExportMode,
            localControls = localControls,
            eventChannel = eventChannel
        )
    }

    fun onSaveGpxToDownloadsClick() {
        exportDelegate.saveGpxToDownloads(
            scope = viewModelScope,
            sessionId = sessionId,
            mode = uiState.value.selectedExportMode,
            localControls = localControls,
            eventChannel = eventChannel,
            onPendingSafOperation = { pendingSafOperation = it }
        )
    }

    fun onExportFitClick() {
        exportDelegate.exportFit(
            scope = viewModelScope,
            sessionId = sessionId,
            mode = uiState.value.selectedExportMode,
            localControls = localControls,
            eventChannel = eventChannel
        )
    }

    fun onSaveFitToDownloadsClick() {
        exportDelegate.saveFitToDownloads(
            scope = viewModelScope,
            sessionId = sessionId,
            mode = uiState.value.selectedExportMode,
            localControls = localControls,
            eventChannel = eventChannel,
            onPendingSafOperation = { pendingSafOperation = it }
        )
    }

    fun onAssistedStravaWebUploadClick() {
        stravaDelegate.startAssistedWebUpload(
            scope = viewModelScope,
            sessionId = sessionId,
            mode = uiState.value.selectedExportMode,
            localControls = localControls,
            eventChannel = eventChannel,
            onPendingSafOperation = { pendingSafOperation = it }
        )
    }

    fun onSafGpxDocumentCreated(uri: Uri?) {
        val op = pendingSafOperation
        pendingSafOperation = null
        if (uri == null || op == null) return
        stravaDelegate.handleSafDocumentCreated(
            scope = viewModelScope,
            uri = uri,
            op = op,
            localControls = localControls,
            eventChannel = eventChannel
        )
    }

    fun onToggleWebSkipGuide(enabled: Boolean) {
        stravaDelegate.toggleWebSkipGuide(viewModelScope, enabled)
    }

    fun onLaunchStravaWebUploaderFromDialog() {
        stravaDelegate.launchWebUploaderFromDialog(localControls, eventChannel)
    }

    fun onRecopyWebDescriptionFromDialog() {
        stravaDelegate.recopyWebDescriptionFromDialog(localControls, eventChannel)
    }

    fun onConfirmManualStravaUploaded() {
        stravaDelegate.confirmManualUploaded(viewModelScope, sessionId, localControls, eventChannel)
    }

    fun onDismissWebUploadDialog() {
        localControls.update { it.copy(webUploadDialog = null) }
    }

    fun onConnectStravaDirectApiFromSheet() {
        stravaDelegate.connectDirectApiFromSheet(viewModelScope, localControls, eventChannel)
    }

    fun onDismissStravaCredentialsDialog() {
        localControls.update { it.copy(showStravaCredentialsDialog = false) }
    }

    fun onSaveStravaCredentialsAndConnect(clientId: String, clientSecret: String) {
        stravaDelegate.saveCredentialsAndConnect(
            scope = viewModelScope,
            clientId = clientId,
            clientSecret = clientSecret,
            localControls = localControls,
            eventChannel = eventChannel
        )
    }

    fun onClearCustomStravaCredentials() {
        stravaDelegate.clearCustomCredentials(viewModelScope, localControls)
    }

    fun onUploadToStravaClick() {
        stravaDelegate.uploadDirectApi(
            scope = viewModelScope,
            sessionId = sessionId,
            mode = uiState.value.selectedExportMode,
            localControls = localControls
        )
    }

    fun onOpenOnStravaClick() {
        stravaDelegate.openOnStrava(uiState.value.stravaActivityId, eventChannel)
    }

    fun onMatchOsmPistesClick() {
        if (localControls.value.isMatchingOsm || sessionId.isBlank()) return

        viewModelScope.launch {
            localControls.update {
                it.copy(
                    isMatchingOsm = true,
                    osmMatchStatusText = UiText.StringResource(R.string.detail_osm_matching_progress),
                    isOsmMatchError = false
                )
            }

            val outcome = osmPisteMatchingService.matchSession(
                sessionId = sessionId,
                forceNetworkRefresh = true
            )
            val (statusUi, isError) = when (outcome) {
                is OsmSyncOutcome.Matched -> {
                    UiText.StringResource(
                        resId = R.string.detail_osm_match_success,
                        args = listOf(outcome.matchedSkiRuns, outcome.matchedLifts)
                    ) to false
                }

                OsmSyncOutcome.NoFeaturesMatched -> {
                    UiText.StringResource(R.string.detail_osm_match_no_pistes) to true
                }

                is OsmSyncOutcome.NoInternet -> {
                    appendDebugOsmDetail(
                        base = UiText.StringResource(R.string.detail_osm_match_offline),
                        debugDetail = outcome.debugDetail
                    ) to true
                }

                is OsmSyncOutcome.RateLimited -> {
                    appendDebugOsmDetail(
                        base = UiText.StringResource(R.string.detail_osm_match_rate_limited),
                        debugDetail = outcome.debugDetail
                    ) to true
                }

                is OsmSyncOutcome.ServerOverloaded -> {
                    appendDebugOsmDetail(
                        base = UiText.StringResource(R.string.detail_osm_match_timeout),
                        debugDetail = outcome.debugDetail
                    ) to true
                }

                is OsmSyncOutcome.BadRequest -> {
                    appendDebugOsmDetail(
                        base = UiText.StringResource(R.string.detail_osm_match_bad_request),
                        debugDetail = outcome.debugDetail
                    ) to true
                }

                is OsmSyncOutcome.ParseError -> {
                    appendDebugOsmDetail(
                        base = UiText.StringResource(R.string.detail_osm_match_parse_error),
                        debugDetail = outcome.debugDetail
                    ) to true
                }

                is OsmSyncOutcome.ServerError -> {
                    appendDebugOsmDetail(
                        base = UiText.StringResource(R.string.detail_osm_match_server_error),
                        debugDetail = outcome.debugDetail
                    ) to true
                }

                OsmSyncOutcome.EmptySession -> {
                    UiText.StringResource(R.string.detail_osm_match_empty) to true
                }
            }

            localControls.update {
                it.copy(
                    isMatchingOsm = false,
                    osmMatchStatusText = statusUi,
                    isOsmMatchError = isError
                )
            }
            eventChannel.trySend(SessionDetailEvent.ShowSnackbar(statusUi))
        }
    }

    private fun appendDebugOsmDetail(base: UiText, debugDetail: String?): UiText {
        if (!BuildConfig.DEBUG || debugDetail.isNullOrBlank()) return base
        return UiText.StringResource(
            resId = R.string.detail_osm_debug_error_format,
            args = listOf(base, debugDetail)
        )
    }

    private fun buildDifficultyBreakdown(
        easyMeters: Double,
        intermediateMeters: Double,
        advancedMeters: Double,
        freerideMeters: Double,
        measurement: MeasurementSystem,
        schemePreference: PisteColorScheme,
        latitude: Double?,
        longitude: Double?
    ): List<DifficultyBreakdownItemUi> {
        val rawBuckets = listOf(
            "easy" to easyMeters,
            "intermediate" to intermediateMeters,
            "advanced" to advancedMeters,
            "freeride" to freerideMeters
        ).filter { (_, meters) -> meters > 1.0 }

        val totalClassified = rawBuckets.sumOf { it.second }
        if (totalClassified <= 1.0) return emptyList()

        return rawBuckets.map { (rawTag, meters) ->
            val frac = (meters / totalClassified).toFloat().coerceIn(0f, 1f)
            DifficultyBreakdownItemUi(
                key = rawTag,
                visualSpec = PisteDifficultyMapper.map(
                    rawOsmTag = rawTag,
                    schemePreference = schemePreference,
                    latitude = latitude,
                    longitude = longitude
                ),
                distance = UnitFormatter.formatDistance(
                    meters = meters,
                    preference = measurement
                ),
                fraction = frac,
                percentage = (frac * 100f).roundToInt()
            )
        }
    }

    private fun buildSignalQualityUi(
        allPoints: List<TrackPoint>,
        activePoints: List<TrackPoint>,
        forceDemAnchored: Boolean
    ): SignalQualityUi? {
        if (allPoints.isEmpty()) return null
        val rawCount = allPoints.size
        val formattedCount = NumberFormat.getIntegerInstance(Locale.getDefault()).format(rawCount.toLong())

        val stride = (rawCount / 1_500).coerceAtLeast(1)
        val accuracySamples = ArrayList<Float>((rawCount / stride) + 2)
        var hasBaro = false
        var idx = 0
        while (idx < rawCount) {
            val pt = allPoints[idx]
            if (pt.horizontalAccuracyMeters.isFinite() && pt.horizontalAccuracyMeters > 0f) {
                accuracySamples.add(pt.horizontalAccuracyMeters)
            }
            if (!hasBaro && pt.pressureHpa != null && pt.pressureHpa > 10f) {
                hasBaro = true
            }
            idx += stride
        }
        if (!hasBaro) {
            hasBaro = allPoints.any { it.pressureHpa != null && it.pressureHpa > 10f }
        }

        val medianAccMeters = if (accuracySamples.isEmpty()) {
            0.0
        } else {
            accuracySamples.sort()
            val mid = accuracySamples.size / 2
            if (accuracySamples.size % 2 == 1) {
                accuracySamples[mid].toDouble()
            } else {
                0.5 * (accuracySamples[mid - 1].toDouble() + accuracySamples[mid].toDouble())
            }
        }
        val medianAccFormatted = UnitFormatter.formatDecimal(medianAccMeters, fractionDigits = 1)

        val refPt = activePoints.firstOrNull() ?: allPoints.first()
        val undulationM = GeoidModel.undulationMeters(refPt.latitude, refPt.longitude)
        val signPrefix = if (undulationM >= 0.0) "+" else "-"
        val geoidSignedFormatted = signPrefix + UnitFormatter.formatDecimal(
            kotlin.math.abs(undulationM),
            fractionDigits = 1
        )

        val isDemAvailable = forceDemAnchored ||
            terrariumDemSampler.hasCachedCoverageForPoints(activePoints.ifEmpty { allPoints })

        val hrScopePoints = activePoints.ifEmpty { allPoints }
        var hrSum = 0L
        var hrCount = 0
        var hrMax = 0
        for (pt in hrScopePoints) {
            val bpm = pt.heartRateBpm
            if (bpm != null && bpm in 25..240) {
                hrSum += bpm
                hrCount++
                if (bpm > hrMax) hrMax = bpm
            }
        }
        val avgHr = if (hrCount > 0) (hrSum.toDouble() / hrCount).roundToInt() else null
        val maxHr = if (hrCount > 0) hrMax else null
        val hrCoveragePct = if (hrCount > 0 && hrScopePoints.isNotEmpty()) {
            ((hrCount.toDouble() / hrScopePoints.size) * 100.0).roundToInt().coerceIn(1, 100)
        } else {
            null
        }

        return SignalQualityUi(
            rawGpsPointCount = rawCount,
            rawGpsPointCountFormatted = formattedCount,
            medianHorizontalAccuracyMetersFormatted = medianAccFormatted,
            hasBarometer = hasBaro,
            geoidUndulationSignedMetersFormatted = geoidSignedFormatted,
            isDemAnchored = isDemAvailable,
            avgHeartRateBpm = avgHr,
            maxHeartRateBpm = maxHr,
            heartRateCoveragePct = hrCoveragePct
        )
    }

    private fun sliceSortedPointsByTime(
        sortedPoints: List<TrackPoint>,
        startEpochMs: Long,
        endEpochMs: Long
    ): List<TrackPoint> {
        if (sortedPoints.isEmpty() || startEpochMs > endEpochMs) return emptyList()
        var low = 0
        var high = sortedPoints.lastIndex
        var firstIdx = sortedPoints.size
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (sortedPoints[mid].timestampEpochMs >= startEpochMs) {
                firstIdx = mid
                high = mid - 1
            } else {
                low = mid + 1
            }
        }
        if (firstIdx >= sortedPoints.size) return emptyList()

        low = firstIdx
        high = sortedPoints.lastIndex
        var lastIdx = firstIdx - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (sortedPoints[mid].timestampEpochMs <= endEpochMs) {
                lastIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return if (lastIdx >= firstIdx) sortedPoints.subList(firstIdx, lastIdx + 1) else emptyList()
    }

    internal data class RunHeaderTexts(
        val title: UiText,
        val subtitle: UiText?,
        val isPisteSubtitle: Boolean
    )

    companion object {
        private const val SHORT_INLINE_PISTE_REF_MAX_LEN = 6

        /**
         * Formats the run header title and optional subtitle for both full descents and individual
         * segments:
         * - Bare short piste refs (e.g. `"14"`, `"1a"`) stay compact inline (`"Run #2 – 14"`).
         * - Descriptive piste names (e.g. `"14 Familienabfahrt"`, `"Pretekárska"`) are placed as a
         *   prominent subtitle below `"Run #2"` so long names remain legible without squeezing
         *   right-aligned KPI metrics.
         * - Multi-piste full descents join piste labels with `" → "` in the subtitle.
         */
        internal fun formatRunHeaderTexts(
            runNumber: Int,
            pisteNames: List<String>,
            constituentSegmentCount: Int
        ): RunHeaderTexts {
            val cleaned = pisteNames.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.distinct()
            val defaultTitle = UiText.StringResource(
                resId = R.string.detail_run_default_title,
                args = listOf(runNumber)
            )
            val segmentsSubtitle = if (constituentSegmentCount >= 2) {
                UiText.pluralResource(
                    resId = R.plurals.detail_run_segments_count,
                    quantity = constituentSegmentCount,
                    constituentSegmentCount
                )
            } else {
                null
            }

            return when {
                cleaned.isEmpty() -> RunHeaderTexts(
                    title = defaultTitle,
                    subtitle = segmentsSubtitle,
                    isPisteSubtitle = false
                )

                cleaned.size == 1 -> {
                    val single = cleaned.first()
                    val isCompactRefOnly = single.length <= SHORT_INLINE_PISTE_REF_MAX_LEN &&
                        single.none { it.isWhitespace() }
                    if (isCompactRefOnly) {
                        RunHeaderTexts(
                            title = UiText.StringResource(
                                resId = R.string.detail_run_named_title,
                                args = listOf(runNumber, single)
                            ),
                            subtitle = segmentsSubtitle,
                            isPisteSubtitle = false
                        )
                    } else {
                        RunHeaderTexts(
                            title = defaultTitle,
                            subtitle = UiText.DynamicString(single),
                            isPisteSubtitle = true
                        )
                    }
                }

                else -> RunHeaderTexts(
                    title = defaultTitle,
                    subtitle = UiText.DynamicString(cleaned.joinToString(" → ")),
                    isPisteSubtitle = true
                )
            }
        }
    }
}
