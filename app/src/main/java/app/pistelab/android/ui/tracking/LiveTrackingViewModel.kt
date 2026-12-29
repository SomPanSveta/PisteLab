package app.pistelab.android.ui.tracking

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.data.remote.offline.OfflineDownloadProgressState
import app.pistelab.android.data.remote.offline.ResortOfflineManager
import app.pistelab.android.data.remote.slovakia.ShmuWeatherRepository
import app.pistelab.android.data.remote.status.ResortLiveStatusRepository
import app.pistelab.android.data.remote.strava.PreparedStravaWebUpload
import app.pistelab.android.data.remote.strava.StravaAuthManager
import app.pistelab.android.data.remote.strava.StravaUploadError
import app.pistelab.android.data.remote.strava.StravaUploadManager
import app.pistelab.android.data.remote.strava.StravaUploadOutcome
import app.pistelab.android.data.remote.strava.StravaUploadProgress
import app.pistelab.android.data.remote.strava.StravaWebUploadCoordinator
import app.pistelab.android.data.remote.strava.StravaWebUploadPrepOutcome
import app.pistelab.android.data.remote.weather.OpenMeteoApi
import app.pistelab.android.data.sensor.BarometerDataSource
import app.pistelab.android.data.sensor.BleHeartRateDataSource
import app.pistelab.android.data.sensor.BleHeartRateState
import app.pistelab.android.data.sensor.BleHrConnectionStatus
import app.pistelab.android.data.sensor.EnduranceMonitor
import app.pistelab.android.data.sensor.GnssConstellationCounts
import app.pistelab.android.data.sensor.GnssStatusSnapshot
import app.pistelab.android.data.sensor.GpsSignalQuality
import app.pistelab.android.data.sensor.LiveTelemetrySnapshot
import app.pistelab.android.data.sensor.LocationDataSource
import app.pistelab.android.data.sensor.NetworkConnectionType
import app.pistelab.android.data.sensor.NetworkStatusDataSource
import app.pistelab.android.data.sensor.RawLocationFix
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.data.sensor.UnfinishedSessionInfo
import app.pistelab.android.data.wear.WearDataLayerBridge
import app.pistelab.android.data.wear.WearWatchConnectionState
import app.pistelab.android.di.DefaultDispatcher
import app.pistelab.android.di.StartupPrewarmer
import app.pistelab.android.domain.engine.AvalancheSlopeClassifier
import app.pistelab.android.domain.engine.AvalancheSlopeTier
import app.pistelab.android.domain.engine.EnduranceReason
import app.pistelab.android.domain.engine.EnduranceStatus
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.LiveDayProfileSummary
import app.pistelab.android.domain.engine.LiveElevationProfileCalculator
import app.pistelab.android.domain.export.GpxExportMode
import app.pistelab.android.domain.group.GroupLeaderboardCalculator
import app.pistelab.android.domain.group.GroupMeetupPin
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.regional.RegionalResortCatalog
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.slovakia.ChopokGuardReason
import app.pistelab.android.domain.slovakia.ChopokGuardSeverity
import app.pistelab.android.domain.slovakia.ChopokLinkAlert
import app.pistelab.android.domain.slovakia.ChopokLinkGuard
import app.pistelab.android.domain.slovakia.ChopokSide
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.ui.detail.StravaWebDialogPhase
import app.pistelab.android.ui.detail.StravaWebUploadDialogUi
import app.pistelab.android.ui.group.GroupMeetupBannerUi
import app.pistelab.android.ui.group.buildMeetupBannerUi
import app.pistelab.android.ui.group.buildMeetupMapPin
import app.pistelab.android.ui.group.toMapSymbolTag
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.SkiModeUiMapper
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.LiveUserLocationMarker
import app.pistelab.android.ui.map.MapAnnotationPin
import dagger.Lazy as DaggerLazy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ActiveTrackingViewMode {
    HUD,
    MAP
}

enum class AltitudeSourceKind {
    BAROMETER_FUSED,
    NATIVE_MSL_GPS,
    GEOID_GPS,
    NONE
}

@Immutable
data class GpsDiagnosticsUiState(
    val gpsQuality: GpsSignalQuality = GpsSignalQuality.SEARCHING,
    val isSimulation: Boolean = false,
    val isGpsProviderEnabled: Boolean = true,
    val hasFineLocationPermission: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasValidGpsFix: Boolean = false,
    val horizontalAccuracyText: UiText? = null,
    val verticalAccuracyText: UiText? = null,
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val meanCn0DbHz: Float? = null,
    val isDualFrequencyL1L5: Boolean = false,
    val constellations: GnssConstellationCounts = GnssConstellationCounts(),
    val fixAgeSeconds: Long? = null,
    val formattedCoordinates: String? = null,
    val altitude: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val hasValidAltitudeFix: Boolean = false,
    val altitudeSource: AltitudeSourceKind = AltitudeSourceKind.NONE,
    val currentSpeed: FormattedQuantity = UnitFormatter.formatLiveSpeed(0f, MeasurementSystem.METRIC),
    val bearingDeg: Float? = null,
    val hasBarometerSensor: Boolean = false,
    val pressureHpa: Float? = null,
    val networkType: NetworkConnectionType = NetworkConnectionType.OFFLINE,
    val bleHrStatus: BleHrConnectionStatus = BleHrConnectionStatus.DISCONNECTED,
    val bleHrDeviceName: String? = null,
    val bleHrBpm: Int? = null,
    val isBleHrPaired: Boolean = false,
    val isWearApiAvailable: Boolean = false,
    val isWearConnected: Boolean = false,
    val wearNodeName: String? = null,
    val wearHeartRateBpm: Int? = null,
    val activeGroupRoomCode: String? = null,
    val groupPeerCount: Int = 0,
    val isRefreshing: Boolean = false
)

@Immutable
data class SnowConditionOptionUi(
    val condition: SnowCondition,
    val label: UiText
)

@Immutable
data class PostSessionSummaryUi(
    val sessionId: String,
    val cleanDistance: FormattedQuantity,
    val verticalDrop: FormattedQuantity,
    val maxSpeed: FormattedQuantity,
    val runsCountText: UiText,
    val selectedSnowCondition: SnowCondition?,
    val isUploadedToStrava: Boolean = false,
    val isDirectStravaActivity: Boolean = false,
    val stravaTargetUrl: String? = null
)

@Immutable
data class PostSessionStravaUiState(
    val isBusy: Boolean = false,
    val statusText: UiText? = null,
    val errorText: UiText? = null,
    val webUploadDialog: StravaWebUploadDialogUi? = null,
    val webUploadTargetSessionId: String? = null
)

@Immutable
data class OfflineResortButtonUi(
    val isDownloading: Boolean = false,
    val isCompleted: Boolean = false,
    val isFailed: Boolean = false,
    val progressPercent: Int = 0,
    val label: UiText = UiText.StringResource(R.string.offline_map_download_action)
)

@Immutable
data class UnfinishedSessionPromptUi(
    val sessionId: String,
    val title: String,
    val recordedDurationText: UiText,
    val pointCount: Int
)

@Immutable
data class ChopokLinkAlertUi(
    val alertKey: String,
    val isCritical: Boolean,
    val title: UiText,
    val body: UiText
)

@Immutable
data class PreStartNearestResortUi(
    val resortName: String,
    val openLiftsCount: Int?,
    val totalLiftsCount: Int?,
    val hasWindHold: Boolean = false
)

sealed interface LiveTrackingEvent {
    data class OpenRecoveredSessionDetail(val sessionId: String) : LiveTrackingEvent
    data class LaunchSafCreateGpxDocument(val suggestedFileName: String) : LiveTrackingEvent
    data class OpenExternalUrl(val url: String, val preferCustomTab: Boolean = true) : LiveTrackingEvent
    data class ShowSnackbar(val message: UiText) : LiveTrackingEvent
}

@Immutable
data class LiveTrackingUiState(
    val lifecycleStatus: RecordingLifecycleStatus = RecordingLifecycleStatus.IDLE_READY,
    val viewMode: ActiveTrackingViewMode = ActiveTrackingViewMode.HUD,
    val selectedSkiMode: SkiMode = SkiMode.ALPINE,
    val availableGears: List<SkiGear> = emptyList(),
    val selectedGearId: String? = null,
    val selectedGearName: String? = null,
    val isPocketLocked: Boolean = false,
    val offlineResortUi: OfflineResortButtonUi = OfflineResortButtonUi(),
    val activityState: ActivityState = ActivityState.UNKNOWN,
    val stateBadgeText: UiText = UiText.StringResource(R.string.state_badge_ready),
    val statusSubtitle: UiText = UiText.StringResource(R.string.tracking_status_ready),
    val isSimulation: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasBarometerSensor: Boolean = false,
    val hasValidGpsFix: Boolean = false,
    val hasValidAltitudeFix: Boolean = false,
    val gpsQuality: GpsSignalQuality = GpsSignalQuality.SEARCHING,
    val sensorPillText: UiText = UiText.StringResource(R.string.gps_quality_searching),
    val gpsAccuracyText: UiText? = null,
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val isDualFrequencyL1L5: Boolean = false,
    val heartRateBpm: Int? = null,
    val isHrSensorPaired: Boolean = false,
    val isEnduranceModeActive: Boolean = false,
    val enduranceReason: EnduranceReason = EnduranceReason.NONE,
    val elapsedClockText: String = "00:00",
    val activeSkiTimeText: UiText = UnitFormatter.formatDuration(0L),
    val totalElapsedTimeText: UiText = UnitFormatter.formatDuration(0L),
    val ttsEnabled: Boolean = true,
    val showPermissionPrompt: Boolean = false,
    val currentSpeed: FormattedQuantity = UnitFormatter.formatLiveSpeed(0f, MeasurementSystem.METRIC),
    val maxSpeed: FormattedQuantity = UnitFormatter.formatDetailSpeed(0f, MeasurementSystem.METRIC),
    val altitude: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val maxAltitude: FormattedQuantity? = null,
    val minAltitude: FormattedQuantity? = null,
    val maxSlope: FormattedQuantity? = null,
    val liveElevationProfileMeters: List<Float> = emptyList(),
    val verticalDrop: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val totalAscent: FormattedQuantity = UnitFormatter.formatAltitude(0.0, MeasurementSystem.METRIC),
    val liveVam: FormattedQuantity = UnitFormatter.formatVam(0.0, MeasurementSystem.METRIC),
    val skiDistance: FormattedQuantity = UnitFormatter.formatDistance(0.0, MeasurementSystem.METRIC),
    val slope: FormattedQuantity = UnitFormatter.formatSlope(0f, SlopeUnit.DEGREES),
    val avalancheSlopeTier: AvalancheSlopeTier = AvalancheSlopeTier.NORMAL,
    val runCountNumber: Int = 0,
    val runCountText: UiText = UiText.pluralResource(R.plurals.runs_count, 0, 0),
    val lastCompletedRunText: UiText? = null,
    val hudContext: HudContext = HudContext.OVERVIEW,
    val queueElapsedText: String = "00:00",
    val lastRunCard: LastRunCardUi? = null,
    val livePisteHud: LivePisteHudUi? = null,
    val liveCurrentRun: LiveCurrentRunUi? = null,
    val liveUserLocation: LiveUserLocationMarker? = null,
    val liveTrackPoints: List<TrackPoint> = emptyList(),
    val liveReferenceMaxSpeedMps: Float = 12f,
    val activeGroupRoomCode: String? = null,
    val groupPeerCount: Int = 0,
    val groupPins: List<MapAnnotationPin> = emptyList(),
    val groupMeetupBanner: GroupMeetupBannerUi? = null,
    val showSnowConditionSheet: Boolean = false,
    val postSessionSummary: PostSessionSummaryUi? = null,
    val postSessionStrava: PostSessionStravaUiState = PostSessionStravaUiState(),
    val stravaWebSkipGuide: Boolean = false,
    val recentlySavedSessionId: String? = null,
    val carDriveAlertStartTimestampMs: Long? = null,
    val chopokLinkAlert: ChopokLinkAlertUi? = null,
    val unfinishedSessionPrompt: UnfinishedSessionPromptUi? = null,
    val isFinalizingRecovery: Boolean = false,
    val gpsDiagnostics: GpsDiagnosticsUiState = GpsDiagnosticsUiState(),
    val measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
    val showWeatherInfo: Boolean = true,
    val slopeWeatherTemp: FormattedQuantity? = null,
    val slopeWeatherWind: FormattedQuantity? = null,
    val isSlopeWeatherHighWind: Boolean = false,
    val preStartNearestResort: PreStartNearestResortUi? = null,
    val snowConditionOptions: List<SnowConditionOptionUi> = DEFAULT_SNOW_OPTIONS
) {
    companion object {
        val DEFAULT_SNOW_OPTIONS: List<SnowConditionOptionUi> = listOf(
            SnowConditionOptionUi(
                SnowCondition.CORDUROY,
                UiText.StringResource(R.string.snow_condition_corduroy)
            ),
            SnowConditionOptionUi(
                SnowCondition.ICE,
                UiText.StringResource(R.string.snow_condition_ice)
            ),
            SnowConditionOptionUi(
                SnowCondition.POWDER,
                UiText.StringResource(R.string.snow_condition_powder)
            ),
            SnowConditionOptionUi(
                SnowCondition.CHOPPY,
                UiText.StringResource(R.string.snow_condition_choppy)
            ),
            SnowConditionOptionUi(
                SnowCondition.SLUSH,
                UiText.StringResource(R.string.snow_condition_slush)
            )
        )
    }
}

private data class PreStartSlopeWeatherSnapshot(
    val temperatureC: Float?,
    val windSpeedMps: Float?,
    val latitude: Double,
    val longitude: Double,
    val fetchedAtMs: Long
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LiveTrackingViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val startupPrewarmer: StartupPrewarmer,
    private val trackingController: TrackingSessionController,
    private val locationDataSource: LocationDataSource,
    private val barometerDataSource: DaggerLazy<BarometerDataSource>,
    private val networkStatusDataSource: NetworkStatusDataSource,
    private val wearDataLayerBridge: WearDataLayerBridge,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val skiSessionRepository: DaggerLazy<SkiSessionRepository>,
    private val gearRepository: GearRepository,
    private val resortOfflineManager: DaggerLazy<ResortOfflineManager>,
    private val bleHeartRateDataSource: BleHeartRateDataSource,
    private val enduranceMonitor: EnduranceMonitor,
    private val groupLocationRepository: HttpGroupLocationRepository,
    private val resortLiveStatusRepository: DaggerLazy<ResortLiveStatusRepository>,
    private val shmuWeatherRepository: DaggerLazy<ShmuWeatherRepository>,
    private val openMeteoApi: DaggerLazy<OpenMeteoApi>,
    private val stravaAuthManager: DaggerLazy<StravaAuthManager>,
    private val stravaUploadManager: DaggerLazy<StravaUploadManager>,
    private val stravaWebUploadCoordinator: DaggerLazy<StravaWebUploadCoordinator>,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val hasHardwareBarometerFlow = MutableStateFlow(cachedHasHardwareBarometer ?: false)

    @Volatile
    private var offlineManagerTouched: Boolean = false

    private val isScreenResumedFlow = MutableStateFlow(false)
    private val isGpsDetailSheetOpenFlow = MutableStateFlow(false)
    private val isRefreshingDiagnosticsFlow = MutableStateFlow(false)
    private val hasLocationPermissionFlow = MutableStateFlow(locationDataSource.hasLocationPermission())
    private val hasFineLocationPermissionFlow = MutableStateFlow(locationDataSource.hasFineLocationPermission())
    private val isGpsProviderEnabledFlow = MutableStateFlow(true)
    private val showPermissionBannerFlow = MutableStateFlow(false)
    private val viewModeFlow = MutableStateFlow(ActiveTrackingViewMode.HUD)
    private val selectedModeFlow = MutableStateFlow<SkiMode?>(null)
    private val selectedGearIdOverrideFlow = MutableStateFlow<String?>(null)
    private val isPocketLockedFlow = MutableStateFlow(false)
    private val mapCameraCenterFlow = MutableStateFlow<Pair<Double, Double>?>(null)
    private val previewLocationFixFlow = MutableStateFlow<RawLocationFix?>(
        cachedPreviewLocationFix?.takeIf {
            System.currentTimeMillis() - it.timestampEpochMs <= PREVIEW_FIX_CACHE_TTL_MS
        }
    )
    private val previewGnssStatusFlow = MutableStateFlow(GnssStatusSnapshot())
    private val previewPressureHpaFlow = MutableStateFlow<Float?>(null)
    private val networkConnectionTypeFlow = MutableStateFlow(NetworkConnectionType.OFFLINE)
    private val throttledMapPointsFlow = MutableStateFlow<List<TrackPoint>>(emptyList())
    private val historicalMaxRunSpeedFlow = MutableStateFlow(cachedHistoricalMaxRunSpeedMps)
    private val isFinalizingRecoveryFlow = MutableStateFlow(false)

    private val chopokLinkAlertFlow = MutableStateFlow<ChopokLinkAlertUi?>(null)
    private val preStartSlopeWeatherFlow = MutableStateFlow<PreStartSlopeWeatherSnapshot?>(
        cachedSlopeWeatherSnapshot?.takeIf {
            System.currentTimeMillis() - it.fetchedAtMs <= SLOPE_WEATHER_CACHE_TTL_MS
        }
    )
    private val preStartNearestResortFlow = MutableStateFlow<PreStartNearestResortUi?>(cachedNearestResortUi)
    private var lastNearestResortPresetId: String? = cachedNearestResortPresetId
    private var lastNearestResortFetchMs: Long = cachedNearestResortFetchedAtMs
    private val dismissedChopokAlertKeysFlow = MutableStateFlow<Set<String>>(emptySet())
    private val postSessionStravaFlow = MutableStateFlow(PostSessionStravaUiState())
    private var pendingSafStravaUpload: Pair<String, StravaWebUploadPrepOutcome.RequiresSafDocument>? = null
    private var chopokSessionHomeSide: ChopokSide? = null
    private var cachedJasnaLiveSnapshot: ResortLiveStatusSnapshot? = null
    private var cachedChopokWindMps: Float? = null
    private var lastChopokRemoteFetchMs: Long = 0L
    private var lastPublishedWearAlertKey: String? = null

    private val _events = Channel<LiveTrackingEvent>(capacity = Channel.BUFFERED)
    val events: Flow<LiveTrackingEvent> = _events.receiveAsFlow()

    private val elapsedClockTickFlow: Flow<Long> = combine(
        trackingController.snapshot.map { it.status }.distinctUntilChanged(),
        isGpsDetailSheetOpenFlow
    ) { status, sheetOpen ->
        status == RecordingLifecycleStatus.RECORDING ||
            status == RecordingLifecycleStatus.PAUSED ||
            sheetOpen
    }
        .distinctUntilChanged()
        .flatMapLatest { shouldTick ->
            if (shouldTick) {
                flow {
                    while (true) {
                        emit(System.currentTimeMillis())
                        delay(1_000L)
                    }
                }
            } else {
                flowOf(System.currentTimeMillis())
            }
        }
        .onStart { emit(System.currentTimeMillis()) }

    private data class LocalUiSlice(
        val hasPermission: Boolean,
        val showPermissionBanner: Boolean,
        val viewMode: ActiveTrackingViewMode,
        val selectedMode: SkiMode?,
        val selectedGearOverrideId: String?,
        val isPocketLocked: Boolean,
        val previewFix: RawLocationFix?,
        val mapPoints: List<TrackPoint>,
        val baseDayProfile: LiveDayProfileSummary,
        val nowEpochMs: Long
    )

    private data class ExternalMetaSlice(
        val gears: List<SkiGear>,
        val offlineState: OfflineDownloadProgressState,
        val pendingSummarySession: app.pistelab.android.domain.model.SkiSession?,
        val historicalMaxRunSpeedMps: Float,
        val unfinishedInfo: UnfinishedSessionInfo?,
        val isFinalizingRecovery: Boolean,
        val liveHrBpm: Int?,
        val enduranceStatus: EnduranceStatus,
        val activeGroupRoomCode: String?,
        val groupPeerCount: Int,
        val groupPins: List<MapAnnotationPin>,
        val activeMeetupPin: GroupMeetupPin?
    )

    private val localControlsFlow = combine(
        hasLocationPermissionFlow,
        showPermissionBannerFlow,
        viewModeFlow,
        selectedModeFlow,
        selectedGearIdOverrideFlow
    ) { hasPerm, showPerm, mode, skiMode, gearOverride ->
        LocalControlsTuple(hasPerm, showPerm, mode, skiMode, gearOverride)
    }

    private data class LocalControlsTuple(
        val hasPermission: Boolean,
        val showPermissionBanner: Boolean,
        val viewMode: ActiveTrackingViewMode,
        val selectedMode: SkiMode?,
        val selectedGearOverrideId: String?
    )

    private val baseDayProfileFlow: Flow<LiveDayProfileSummary> =
        throttledMapPointsFlow
            .map { pts ->
                if (pts.isEmpty()) {
                    LiveDayProfileSummary()
                } else {
                    LiveElevationProfileCalculator.calculate(points = pts)
                }
            }
            .distinctUntilChanged()
            .flowOn(defaultDispatcher)
            .onStart { emit(LiveDayProfileSummary()) }

    private val localTelemetryFlow = combine(
        isPocketLockedFlow,
        previewLocationFixFlow,
        throttledMapPointsFlow,
        baseDayProfileFlow,
        elapsedClockTickFlow
    ) { pocketLocked, previewFix, mapPts, baseProfile, nowMs ->
        LocalTelemetryTuple(pocketLocked, previewFix, mapPts, baseProfile, nowMs)
    }

    private data class LocalTelemetryTuple(
        val isPocketLocked: Boolean,
        val previewFix: RawLocationFix?,
        val mapPoints: List<TrackPoint>,
        val baseDayProfile: LiveDayProfileSummary,
        val nowEpochMs: Long
    )

    private val localUiSliceFlow: Flow<LocalUiSlice> = combine(
        localControlsFlow,
        localTelemetryFlow
    ) { ctrl, tel ->
        LocalUiSlice(
            hasPermission = ctrl.hasPermission,
            showPermissionBanner = ctrl.showPermissionBanner,
            viewMode = ctrl.viewMode,
            selectedMode = ctrl.selectedMode,
            selectedGearOverrideId = ctrl.selectedGearOverrideId,
            isPocketLocked = tel.isPocketLocked,
            previewFix = tel.previewFix,
            mapPoints = tel.mapPoints,
            baseDayProfile = tel.baseDayProfile,
            nowEpochMs = tel.nowEpochMs
        )
    }

    private val pendingSummarySessionFlow = trackingController.snapshot
        .map { it.pendingSnowTagSessionId }
        .distinctUntilChanged()
        .flatMapLatest { sessionId ->
            if (sessionId.isNullOrBlank()) {
                flowOf(null)
            } else {
                skiSessionRepository.get().observeSessionById(sessionId)
            }
        }
        .onStart { emit(null) }

    private data class GroupOverlayState(
        val activeGroupRoomCode: String?,
        val peerCount: Int,
        val groupPins: List<MapAnnotationPin>,
        val activeMeetupPin: GroupMeetupPin?
    )

    private data class RecoveryAndHardwareTuple(
        val unfinished: UnfinishedSessionInfo?,
        val finalizing: Boolean,
        val liveHrBpm: Int?,
        val enduranceStatus: EnduranceStatus,
        val groupOverlay: GroupOverlayState
    )

    private val groupOverlayFlow: Flow<GroupOverlayState> =
        groupLocationRepository.activeRoomCode.flatMapLatest { code ->
            if (code.isNullOrBlank()) {
                flowOf(GroupOverlayState(null, 0, emptyList(), null))
            } else {
                combine(
                    groupLocationRepository.observeRoomMembers(code),
                    groupLocationRepository.observeMeetupPin(code)
                ) { members, meetupPin ->
                    val peers = members.filterNot { groupLocationRepository.isSelfMember(it.memberId) }
                    val peerPins = peers.map { m ->
                        val accent = when (m.state) {
                            ActivityState.SKIING -> "#00E5FF"
                            ActivityState.SKINNING -> "#2BD97A"
                            ActivityState.LIFT -> "#FFB300"
                            ActivityState.QUEUE -> "#A855F7"
                            ActivityState.IDLE,
                            ActivityState.UNKNOWN -> "#94A3B8"
                        }
                        MapAnnotationPin(
                            id = m.memberId,
                            latitude = m.latitude,
                            longitude = m.longitude,
                            label = m.displayName.take(8),
                            accentHex = accent,
                            secondaryLabel = m.quickStatus.toMapSymbolTag()
                        )
                    }
                    val allPins = if (meetupPin != null) {
                        peerPins + buildMeetupMapPin(meetupPin)
                    } else {
                        peerPins
                    }
                    GroupOverlayState(
                        activeGroupRoomCode = code,
                        peerCount = peers.size,
                        groupPins = allPins,
                        activeMeetupPin = meetupPin
                    )
                }
            }
        }

    private val recoverySliceFlow: Flow<RecoveryAndHardwareTuple> = combine(
        trackingController.pendingUnfinishedSession,
        isFinalizingRecoveryFlow,
        bleHeartRateDataSource.state.map { it.currentBpm }.distinctUntilChanged(),
        enduranceMonitor.status,
        groupOverlayFlow
    ) { unfinished, finalizing, hrBpm, endurance, groupOverlay ->
        RecoveryAndHardwareTuple(unfinished, finalizing, hrBpm, endurance, groupOverlay)
    }

    private val fastPreferencesFlow: Flow<UserPreferences> =
        if (startupPrewarmer.startupSnapshot.value != null) {
            startupPrewarmer.latestPreferences
        } else {
            userPreferencesRepository.userPreferences.onStart {
                emit(startupPrewarmer.latestPreferences.value)
            }
        }

    private val fastGearItemsFlow: Flow<List<SkiGear>> =
        if (startupPrewarmer.hasPrewarmedGears.value) {
            startupPrewarmer.latestGears
        } else {
            gearRepository.gearItems.onStart {
                emit(startupPrewarmer.latestGears.value)
            }
        }

    private val offlineDownloadStateFlow: Flow<OfflineDownloadProgressState> =
        isScreenResumedFlow
            .flatMapLatest { resumed ->
                if (resumed || offlineManagerTouched) {
                    flow {
                        offlineManagerTouched = true
                        emitAll(resortOfflineManager.get().downloadState)
                    }.flowOn(defaultDispatcher)
                } else {
                    flowOf(OfflineDownloadProgressState.Idle)
                }
            }
            .onStart { emit(OfflineDownloadProgressState.Idle) }
            .distinctUntilChanged()

    private val externalMetaFlow: Flow<ExternalMetaSlice> = combine(
        fastGearItemsFlow,
        offlineDownloadStateFlow,
        pendingSummarySessionFlow,
        historicalMaxRunSpeedFlow,
        recoverySliceFlow
    ) { gears, offlineState, pendingSummarySession, historicalMax, hw ->
        ExternalMetaSlice(
            gears = gears,
            offlineState = offlineState,
            pendingSummarySession = pendingSummarySession,
            historicalMaxRunSpeedMps = historicalMax,
            unfinishedInfo = hw.unfinished,
            isFinalizingRecovery = hw.finalizing,
            liveHrBpm = hw.liveHrBpm,
            enduranceStatus = hw.enduranceStatus,
            activeGroupRoomCode = hw.groupOverlay.activeGroupRoomCode,
            groupPeerCount = hw.groupOverlay.peerCount,
            groupPins = hw.groupOverlay.groupPins,
            activeMeetupPin = hw.groupOverlay.activeMeetupPin
        )
    }

    private data class DiagnosticsSlice(
        val previewGnss: GnssStatusSnapshot,
        val previewPressureHpa: Float?,
        val networkType: NetworkConnectionType,
        val wearState: WearWatchConnectionState,
        val bleHrState: BleHeartRateState,
        val isGpsProviderEnabled: Boolean,
        val hasFineLocationPermission: Boolean,
        val isRefreshing: Boolean,
        val hasHardwareBarometer: Boolean
    )

    private data class DiagnosticsSensorsTuple(
        val previewGnss: GnssStatusSnapshot,
        val previewPressureHpa: Float?,
        val networkType: NetworkConnectionType,
        val wearState: WearWatchConnectionState,
        val bleHrState: BleHeartRateState
    )

    private data class DiagnosticsFlagsTuple(
        val isGpsProviderEnabled: Boolean,
        val hasFineLocationPermission: Boolean,
        val isRefreshing: Boolean,
        val hasHardwareBarometer: Boolean
    )

    private val diagnosticsSensorsFlow = combine(
        previewGnssStatusFlow,
        previewPressureHpaFlow,
        networkConnectionTypeFlow,
        wearDataLayerBridge.connectionState,
        bleHeartRateDataSource.state
    ) { gnss, pressure, net, wear, ble ->
        DiagnosticsSensorsTuple(gnss, pressure, net, wear, ble)
    }

    private val diagnosticsFlagsFlow = combine(
        isGpsProviderEnabledFlow,
        hasFineLocationPermissionFlow,
        isRefreshingDiagnosticsFlow,
        hasHardwareBarometerFlow
    ) { gpsOn, finePerm, refreshing, hasBaro ->
        DiagnosticsFlagsTuple(gpsOn, finePerm, refreshing, hasBaro)
    }

    private val diagnosticsSliceFlow: Flow<DiagnosticsSlice> = combine(
        diagnosticsSensorsFlow,
        diagnosticsFlagsFlow
    ) { sensors, flags ->
        DiagnosticsSlice(
            previewGnss = sensors.previewGnss,
            previewPressureHpa = sensors.previewPressureHpa,
            networkType = sensors.networkType,
            wearState = sensors.wearState,
            bleHrState = sensors.bleHrState,
            isGpsProviderEnabled = flags.isGpsProviderEnabled,
            hasFineLocationPermission = flags.hasFineLocationPermission,
            isRefreshing = flags.isRefreshing,
            hasHardwareBarometer = flags.hasHardwareBarometer
        )
    }

    val uiState: StateFlow<LiveTrackingUiState> = combine(
        trackingController.snapshot,
        fastPreferencesFlow,
        localUiSliceFlow,
        externalMetaFlow,
        diagnosticsSliceFlow
    ) { snap, prefs, local, ext, diag ->
        val measurement = prefs.measurementSystem
        val isIdle = snap.status == RecordingLifecycleStatus.IDLE_READY
        val hasBaro = diag.hasHardwareBarometer || snap.isSimulation
        val effectiveMode = if (isIdle) {
            local.selectedMode ?: prefs.defaultSkiMode
        } else {
            snap.activeMode
        }

        val activeGear = if (isIdle) {
            ext.gears.firstOrNull { it.id == local.selectedGearOverrideId }
                ?: ext.gears.firstOrNull { it.isDefault }
                ?: ext.gears.firstOrNull()
        } else {
            ext.gears.firstOrNull { it.id == snap.activeGearId }
        }

        val offlineButtonUi = when (val dl = ext.offlineState) {
            OfflineDownloadProgressState.Idle -> OfflineResortButtonUi(
                label = UiText.StringResource(R.string.offline_map_download_action)
            )
            is OfflineDownloadProgressState.Downloading -> OfflineResortButtonUi(
                isDownloading = true,
                progressPercent = dl.progressPercent,
                label = UiText.StringResource(
                    R.string.offline_map_downloading_pct,
                    listOf(dl.progressPercent)
                )
            )
            is OfflineDownloadProgressState.Completed -> OfflineResortButtonUi(
                isCompleted = true,
                progressPercent = 100,
                label = UiText.StringResource(R.string.offline_map_completed_short)
            )
            is OfflineDownloadProgressState.Failed -> OfflineResortButtonUi(
                isFailed = true,
                label = UiText.StringResource(R.string.offline_map_failed_short)
            )
        }

        val stateBadgeRes = when (snap.status) {
            RecordingLifecycleStatus.IDLE_READY -> R.string.state_badge_ready
            RecordingLifecycleStatus.PAUSED -> R.string.state_badge_paused
            RecordingLifecycleStatus.SAVING -> R.string.state_badge_saving
            RecordingLifecycleStatus.RECORDING -> if (snap.activityState == ActivityState.UNKNOWN) {
                R.string.state_badge_ready
            } else {
                SkiModeUiMapper.activeStateBadgeResId(effectiveMode, snap.activityState)
            }
        }

        val subtitleRes = when (snap.status) {
            RecordingLifecycleStatus.IDLE_READY -> R.string.tracking_status_ready
            RecordingLifecycleStatus.RECORDING -> R.string.tracking_status_recording
            RecordingLifecycleStatus.PAUSED -> R.string.tracking_status_paused
            RecordingLifecycleStatus.SAVING -> R.string.tracking_status_saving
        }

        val effectivePreviewFix = if (isIdle) local.previewFix else null
        val effectiveHasFix = if (isIdle) {
            effectivePreviewFix != null
        } else {
            snap.hasValidGpsFix
        }
        val effectiveHasAltitude = if (isIdle) {
            effectivePreviewFix?.hasAltitude == true
        } else {
            snap.currentAltitudeMeters != null
        }

        val effectiveAccuracyMeters: Float? = if (isIdle) {
            effectivePreviewFix?.horizontalAccuracyMeters
        } else {
            snap.horizontalAccuracyMeters
        }

        val effectiveGpsQuality = when {
            snap.isSimulation -> GpsSignalQuality.SIMULATED
            !local.hasPermission || !effectiveHasFix -> GpsSignalQuality.SEARCHING
            effectiveAccuracyMeters != null && effectiveAccuracyMeters <= 10f -> GpsSignalQuality.EXCELLENT
            effectiveAccuracyMeters != null && effectiveAccuracyMeters <= 22f -> GpsSignalQuality.GOOD
            else -> GpsSignalQuality.POOR
        }

        val satUsed = if (isIdle) diag.previewGnss.satellitesUsed else snap.satellitesUsed
        val satVisible = if (isIdle) diag.previewGnss.satellitesVisible else snap.satellitesVisible
        val meanCn0 = if (isIdle) diag.previewGnss.meanCn0DbHz else snap.meanCn0DbHz
        val hasL5 = if (isIdle) diag.previewGnss.isDualFrequencyL1L5 else snap.isDualFrequencyL1L5
        val constellations = if (isIdle) diag.previewGnss.constellations else snap.gnssConstellations
        val roundedAcc = effectiveAccuracyMeters?.roundToInt()?.coerceAtLeast(1)

        val sensorPillUi = when {
            snap.isSimulation -> UiText.StringResource(R.string.gps_quality_simulated)
            else -> when (effectiveGpsQuality) {
                GpsSignalQuality.EXCELLENT -> UiText.StringResource(R.string.gps_quality_excellent)
                GpsSignalQuality.GOOD -> UiText.StringResource(R.string.gps_quality_good)
                GpsSignalQuality.POOR -> UiText.StringResource(R.string.gps_quality_poor)
                GpsSignalQuality.SIMULATED -> UiText.StringResource(R.string.gps_quality_simulated)
                GpsSignalQuality.SEARCHING -> UiText.StringResource(R.string.gps_quality_searching)
            }
        }

        val liveHeartRateBpm = if (isIdle) ext.liveHrBpm else (snap.currentHeartRateBpm ?: ext.liveHrBpm)
        val isHrPaired = !prefs.pairedHrDeviceAddress.isNullOrBlank() || liveHeartRateBpm != null
        val enduranceActive = snap.enduranceStatus.isActive || ext.enduranceStatus.isActive
        val enduranceReason = if (snap.enduranceStatus.isActive) {
            snap.enduranceStatus.reason
        } else {
            ext.enduranceStatus.reason
        }

        val accuracyUi = effectiveAccuracyMeters?.let { acc ->
            UiText.StringResource(
                resId = R.string.sos_accuracy_format,
                args = listOf(acc.roundToInt().coerceAtLeast(1))
            )
        }

        val totalElapsedMs = if (!isIdle && snap.sessionStartTimeEpochMs != null) {
            (local.nowEpochMs - snap.sessionStartTimeEpochMs).coerceAtLeast(0L)
        } else {
            0L
        }

        val liveUserMarker: LiveUserLocationMarker? = if (isIdle) {
            effectivePreviewFix?.let { fix ->
                LiveUserLocationMarker(
                    latitude = fix.latitude,
                    longitude = fix.longitude,
                    horizontalAccuracyMeters = fix.horizontalAccuracyMeters,
                    bearingDeg = fix.bearingDeg,
                    isMoving = fix.hasSpeed && fix.speedMps >= 0.9f
                )
            }
        } else if (snap.latestLatitude != null && snap.latestLongitude != null) {
            LiveUserLocationMarker(
                latitude = snap.latestLatitude,
                longitude = snap.latestLongitude,
                horizontalAccuracyMeters = snap.horizontalAccuracyMeters,
                bearingDeg = snap.latestBearingDeg,
                isMoving = snap.currentSpeedMps >= 0.9f
            )
        } else {
            null
        }

        val lastRunBanner = snap.lastCompletedRun?.let { run ->
            val distUi = UnitFormatter.formatDistance(
                meters = run.distanceMeters,
                preference = measurement
            ).toUiText()
            val maxSpdUi = UnitFormatter.formatLiveSpeed(
                speedMps = run.maxSpeedMps,
                preference = measurement
            ).toUiText()
            val dropUi = UnitFormatter.formatAltitude(
                meters = run.verticalDropMeters,
                preference = measurement
            ).toUiText()
            UiText.StringResource(
                resId = R.string.tracking_last_run_banner,
                args = listOf(run.runNumber, distUi, maxSpdUi, dropUi)
            )
        }

        val effectiveAltMeters = if (isIdle) {
            effectivePreviewFix?.gpsAltitudeMeters ?: 0.0
        } else {
            snap.currentAltitudeMeters ?: 0.0
        }
        val effectiveSpeedMps = if (isIdle) {
            effectivePreviewFix?.speedMps ?: 0f
        } else {
            snap.currentSpeedMps
        }
        val minLiveSlopeSpeedMps = if (snap.activityState == ActivityState.SKINNING) 0.40f else 1.20f
        val effectiveLiveSlopeDeg = if (
            isIdle ||
            snap.status == RecordingLifecycleStatus.PAUSED ||
            snap.activityState == ActivityState.IDLE ||
            snap.activityState == ActivityState.QUEUE ||
            effectiveSpeedMps < minLiveSlopeSpeedMps
        ) {
            0f
        } else {
            snap.currentSlopeDeg
        }

        val liveVamMetersPerHour = when {
            isIdle -> 0.0
            snap.activityState == ActivityState.SKINNING &&
                snap.accumulatedSkinningDurationMs >= 20_000L &&
                snap.totalAscentMeters >= 3.0 -> {
                AvalancheSlopeClassifier.computeVamMetersPerHour(
                    elevationGainMeters = snap.totalAscentMeters,
                    durationMs = snap.accumulatedSkinningDurationMs
                )
            }
            snap.activityState == ActivityState.SKINNING && snap.currentVerticalSpeedMps > 0.04f -> {
                AvalancheSlopeClassifier.computeInstantVamMetersPerHour(snap.currentVerticalSpeedMps)
            }
            snap.accumulatedSkinningDurationMs > 0L && snap.totalAscentMeters > 0.0 -> {
                AvalancheSlopeClassifier.computeVamMetersPerHour(
                    elevationGainMeters = snap.totalAscentMeters,
                    durationMs = snap.accumulatedSkinningDurationMs
                )
            }
            else -> 0.0
        }

        val avalancheTier = if (!isIdle && effectiveHasFix) {
            AvalancheSlopeClassifier.classify(effectiveLiveSlopeDeg)
        } else {
            AvalancheSlopeTier.NORMAL
        }

        val postSessionSummaryUi = snap.pendingSnowTagSessionId?.let { pendingId ->
            val saved = ext.pendingSummarySession
            if (saved != null) {
                val stravaId = saved.stravaActivityId
                PostSessionSummaryUi(
                    sessionId = saved.id,
                    cleanDistance = UnitFormatter.formatDistance(
                        meters = saved.skiDistanceMeters,
                        preference = measurement
                    ),
                    verticalDrop = UnitFormatter.formatAltitude(
                        meters = saved.totalDescentMeters,
                        preference = measurement
                    ),
                    maxSpeed = UnitFormatter.formatDetailSpeed(
                        speedMps = saved.maxSpeedMps,
                        preference = measurement
                    ),
                    runsCountText = UiText.pluralResource(
                        R.plurals.runs_count,
                        saved.runCount,
                        saved.runCount
                    ),
                    selectedSnowCondition = saved.snowCondition,
                    isUploadedToStrava = stravaId != null,
                    isDirectStravaActivity = stravaId != null &&
                        stravaId != StravaWebUploadCoordinator.STRAVA_MANUAL_UPLOAD_ID,
                    stravaTargetUrl = stravaId?.let { StravaWebUploadCoordinator.resolveStravaTargetUrl(it) }
                )
            } else {
                PostSessionSummaryUi(
                    sessionId = pendingId,
                    cleanDistance = UnitFormatter.formatDistance(
                        meters = snap.skiDistanceMeters,
                        preference = measurement
                    ),
                    verticalDrop = UnitFormatter.formatAltitude(
                        meters = snap.totalDescentMeters,
                        preference = measurement
                    ),
                    maxSpeed = UnitFormatter.formatDetailSpeed(
                        speedMps = snap.maxSpeedMps,
                        preference = measurement
                    ),
                    runsCountText = UiText.pluralResource(
                        R.plurals.runs_count,
                        snap.runCount,
                        snap.runCount
                    ),
                    selectedSnowCondition = null
                )
            }
        }

        val hudContextValue = HudContextResolver.resolve(
            status = snap.status,
            activityState = snap.activityState,
            mode = effectiveMode
        )
        val queueElapsedMs = if (snap.activityState == ActivityState.QUEUE) {
            snap.activityStateSinceMs?.let { (local.nowEpochMs - it).coerceAtLeast(0L) } ?: 0L
        } else {
            0L
        }
        val lastRunCardUi = snap.lastCompletedRun?.let { run ->
            LastRunCardUi(
                title = UiText.StringResource(
                    resId = R.string.detail_run_default_title,
                    args = listOf(run.runNumber)
                ),
                distance = UnitFormatter.formatDistance(
                    meters = run.distanceMeters,
                    preference = measurement
                ),
                maxSpeed = UnitFormatter.formatDetailSpeed(
                    speedMps = run.maxSpeedMps,
                    preference = measurement
                ),
                verticalDrop = UnitFormatter.formatAltitude(
                    meters = run.verticalDropMeters,
                    preference = measurement
                ),
                badge = RunBadgeResolver.resolve(
                    runMaxSpeedMps = run.maxSpeedMps,
                    dayMaxSpeedMps = snap.maxSpeedMps,
                    historicalMaxSpeedMps = ext.historicalMaxRunSpeedMps,
                    runNumber = run.runNumber
                )
            )
        }

        val livePisteHudUi = if (!isIdle && snap.livePisteContext != null) {
            val ctx = snap.livePisteContext
            if (ctx.isLift) {
                LivePisteHudUi(
                    ref = ctx.ref,
                    name = ctx.name,
                    displayLabel = ctx.displayLabel,
                    isLift = true,
                    pisteSpec = null,
                    subtitleLabel = UiText.StringResource(R.string.live_piste_hud_lift_badge)
                )
            } else {
                val spec = PisteDifficultyMapper.map(
                    rawOsmTag = ctx.rawDifficultyTag,
                    schemePreference = prefs.pisteColorScheme,
                    latitude = snap.latestLatitude,
                    longitude = snap.latestLongitude
                )
                LivePisteHudUi(
                    ref = ctx.ref,
                    name = ctx.name,
                    displayLabel = ctx.displayLabel,
                    isLift = false,
                    pisteSpec = spec,
                    subtitleLabel = spec.label
                )
            }
        } else {
            null
        }

        val liveCurrentRunUi = if (
            snap.status == RecordingLifecycleStatus.RECORDING &&
            snap.activityState == ActivityState.SKIING &&
            snap.liveCurrentRunStats?.isActive == true
        ) {
            val runStats = snap.liveCurrentRunStats
            LiveCurrentRunUi(
                verticalDrop = UnitFormatter.formatAltitude(
                    meters = runStats.verticalDropMeters,
                    preference = measurement
                ),
                maxSpeed = UnitFormatter.formatDetailSpeed(
                    speedMps = runStats.maxSpeedMps,
                    preference = measurement
                ),
                distance = UnitFormatter.formatDistance(
                    meters = runStats.distanceMeters,
                    preference = measurement,
                    allowSubKilometerMeters = true
                ),
                durationText = UnitFormatter.formatDuration(runStats.durationMs),
                isNewSessionMaxSpeed = runStats.isNewSessionMaxSpeed,
                isNewSessionBestVertical = runStats.isNewSessionBestVertical
            )
        } else {
            null
        }

        val unfinishedPromptUi = if (isIdle || snap.status == RecordingLifecycleStatus.SAVING) {
            ext.unfinishedInfo?.let { info ->
                val spanMs = (info.lastPointEpochMs - info.firstPointEpochMs).coerceAtLeast(0L)
                UnfinishedSessionPromptUi(
                    sessionId = info.session.id,
                    title = info.session.title,
                    recordedDurationText = UnitFormatter.formatDuration(spanMs),
                    pointCount = info.pointCount
                )
            }
        } else {
            null
        }

        val effectiveVerticalAccuracyMeters: Float? = if (isIdle) {
            effectivePreviewFix?.verticalAccuracyMeters
        } else {
            snap.verticalAccuracyMeters
        }
        val effectivePressureHpa: Float? = if (isIdle) {
            diag.previewPressureHpa
        } else {
            snap.latestPressureHpa ?: diag.previewPressureHpa
        }
        val effectiveLastFixEpochMs: Long? = if (isIdle) {
            effectivePreviewFix?.timestampEpochMs
        } else {
            snap.lastFixEpochMs
        }
        val fixAgeSeconds: Long? = effectiveLastFixEpochMs?.let { ts ->
            ((local.nowEpochMs - ts) / 1_000L).coerceAtLeast(0L)
        }
        val effectiveLat = if (isIdle) effectivePreviewFix?.latitude else snap.latestLatitude
        val effectiveLon = if (isIdle) effectivePreviewFix?.longitude else snap.latestLongitude
        val effectiveBearing = if (isIdle) {
            effectivePreviewFix?.bearingDeg?.takeIf { it > 0f || effectivePreviewFix.hasSpeed }
        } else {
            snap.latestBearingDeg
        }
        val horizontalAccLocalizedUi = effectiveAccuracyMeters?.let { acc ->
            val formatted = UnitFormatter.formatAltitude(
                meters = acc.toDouble().coerceAtLeast(1.0),
                preference = measurement
            )
            UiText.StringResource(
                resId = R.string.gps_detail_plus_minus_format,
                args = listOf(formatted.toUiText())
            )
        }
        val verticalAccLocalizedUi = effectiveVerticalAccuracyMeters?.let { acc ->
            val formatted = UnitFormatter.formatAltitude(
                meters = acc.toDouble().coerceAtLeast(1.0),
                preference = measurement
            )
            UiText.StringResource(
                resId = R.string.gps_detail_plus_minus_format,
                args = listOf(formatted.toUiText())
            )
        }
        val altitudeSourceKind = when {
            !effectiveHasAltitude -> AltitudeSourceKind.NONE
            !isIdle && (snap.latestPressureHpa != null || hasBaro) -> AltitudeSourceKind.BAROMETER_FUSED
            isIdle && effectivePreviewFix?.isNativeMslAltitude == true -> AltitudeSourceKind.NATIVE_MSL_GPS
            else -> AltitudeSourceKind.GEOID_GPS
        }
        val gpsDiagnosticsUi = GpsDiagnosticsUiState(
            gpsQuality = effectiveGpsQuality,
            isSimulation = snap.isSimulation,
            isGpsProviderEnabled = diag.isGpsProviderEnabled,
            hasFineLocationPermission = diag.hasFineLocationPermission,
            hasLocationPermission = local.hasPermission,
            hasValidGpsFix = effectiveHasFix,
            horizontalAccuracyText = horizontalAccLocalizedUi,
            verticalAccuracyText = verticalAccLocalizedUi,
            satellitesUsed = satUsed,
            satellitesVisible = satVisible,
            meanCn0DbHz = meanCn0,
            isDualFrequencyL1L5 = hasL5,
            constellations = constellations,
            fixAgeSeconds = fixAgeSeconds,
            formattedCoordinates = if (effectiveLat != null && effectiveLon != null) {
                GpsDiagnosticsFormatter.formatCoordinates(effectiveLat, effectiveLon)
            } else {
                null
            },
            altitude = UnitFormatter.formatAltitude(
                meters = effectiveAltMeters,
                preference = measurement
            ),
            hasValidAltitudeFix = effectiveHasAltitude,
            altitudeSource = altitudeSourceKind,
            currentSpeed = UnitFormatter.formatLiveSpeed(
                speedMps = effectiveSpeedMps,
                preference = measurement
            ),
            bearingDeg = effectiveBearing,
            hasBarometerSensor = hasBaro,
            pressureHpa = effectivePressureHpa,
            networkType = diag.networkType,
            bleHrStatus = diag.bleHrState.status,
            bleHrDeviceName = diag.bleHrState.connectedName ?: prefs.pairedHrDeviceName,
            bleHrBpm = diag.bleHrState.currentBpm,
            isBleHrPaired = !prefs.pairedHrDeviceAddress.isNullOrBlank(),
            isWearApiAvailable = diag.wearState.isWearApiAvailable,
            isWearConnected = diag.wearState.isConnected,
            wearNodeName = diag.wearState.connectedNodeName,
            wearHeartRateBpm = diag.wearState.watchHeartRateBpm,
            activeGroupRoomCode = ext.activeGroupRoomCode,
            groupPeerCount = ext.groupPeerCount,
            isRefreshing = diag.isRefreshing
        )

        val dayProfile = if (isIdle) {
            null
        } else {
            mergeLiveDayProfile(
                base = local.baseDayProfile,
                currentAltitudeMeters = if (effectiveHasAltitude) effectiveAltMeters else null,
                currentSlopeDeg = if (snap.hasValidGpsFix) effectiveLiveSlopeDeg else null
            )
        }

        LiveTrackingUiState(
            lifecycleStatus = snap.status,
            viewMode = if (isIdle) ActiveTrackingViewMode.HUD else local.viewMode,
            selectedSkiMode = effectiveMode,
            availableGears = ext.gears,
            selectedGearId = activeGear?.id,
            selectedGearName = activeGear?.name,
            isPocketLocked = !isIdle && local.isPocketLocked,
            offlineResortUi = offlineButtonUi,
            activityState = snap.activityState,
            stateBadgeText = UiText.StringResource(stateBadgeRes),
            statusSubtitle = UiText.StringResource(subtitleRes),
            isSimulation = snap.isSimulation,
            hasLocationPermission = local.hasPermission,
            hasBarometerSensor = hasBaro,
            hasValidGpsFix = effectiveHasFix,
            hasValidAltitudeFix = effectiveHasAltitude,
            gpsQuality = effectiveGpsQuality,
            sensorPillText = sensorPillUi,
            gpsAccuracyText = accuracyUi,
            satellitesUsed = satUsed,
            satellitesVisible = satVisible,
            isDualFrequencyL1L5 = hasL5,
            heartRateBpm = liveHeartRateBpm,
            isHrSensorPaired = isHrPaired,
            isEnduranceModeActive = enduranceActive,
            enduranceReason = enduranceReason,
            elapsedClockText = formatLiveClock(totalElapsedMs),
            activeSkiTimeText = UnitFormatter.formatDuration(snap.accumulatedSkiDurationMs),
            totalElapsedTimeText = UnitFormatter.formatDuration(totalElapsedMs),
            ttsEnabled = prefs.ttsEnabled,
            showPermissionPrompt = local.showPermissionBanner && !trackingController.hasFineLocationPermission(),
            currentSpeed = UnitFormatter.formatLiveSpeed(
                speedMps = effectiveSpeedMps,
                preference = measurement
            ),
            maxSpeed = UnitFormatter.formatDetailSpeed(
                speedMps = snap.maxSpeedMps,
                preference = measurement
            ),
            altitude = UnitFormatter.formatAltitude(
                meters = effectiveAltMeters,
                preference = measurement
            ),
            maxAltitude = dayProfile?.maxAltitudeMeters?.let {
                UnitFormatter.formatAltitude(meters = it, preference = measurement)
            },
            minAltitude = dayProfile?.minAltitudeMeters?.let {
                UnitFormatter.formatAltitude(meters = it, preference = measurement)
            },
            maxSlope = dayProfile?.maxSlopeDegrees?.let {
                UnitFormatter.formatSlope(slopeDegrees = it, slopeUnit = prefs.slopeUnit)
            },
            liveElevationProfileMeters = dayProfile?.elevationSamplesMeters.orEmpty(),
            verticalDrop = UnitFormatter.formatAltitude(
                meters = snap.totalDescentMeters,
                preference = measurement
            ),
            totalAscent = UnitFormatter.formatAltitude(
                meters = snap.totalAscentMeters,
                preference = measurement
            ),
            liveVam = UnitFormatter.formatVam(
                vamMetersPerHour = liveVamMetersPerHour,
                preference = measurement
            ),
            skiDistance = UnitFormatter.formatDistance(
                meters = snap.skiDistanceMeters,
                preference = measurement
            ),
            slope = UnitFormatter.formatSlope(
                slopeDegrees = effectiveLiveSlopeDeg,
                slopeUnit = prefs.slopeUnit
            ),
            avalancheSlopeTier = avalancheTier,
            runCountNumber = snap.runCount,
            runCountText = UiText.pluralResource(
                R.plurals.runs_count,
                snap.runCount,
                snap.runCount
            ),
            lastCompletedRunText = lastRunBanner,
            hudContext = hudContextValue,
            queueElapsedText = formatLiveClock(queueElapsedMs),
            lastRunCard = lastRunCardUi,
            livePisteHud = livePisteHudUi,
            liveCurrentRun = liveCurrentRunUi,
            liveUserLocation = liveUserMarker,
            liveTrackPoints = if (isIdle) emptyList() else local.mapPoints,
            liveReferenceMaxSpeedMps = snap.maxSpeedMps.coerceAtLeast(12f),
            activeGroupRoomCode = ext.activeGroupRoomCode,
            groupPeerCount = ext.groupPeerCount,
            groupPins = ext.groupPins,
            groupMeetupBanner = buildMeetupBannerUi(
                pin = ext.activeMeetupPin,
                userLat = liveUserMarker?.latitude,
                userLon = liveUserMarker?.longitude,
                measurementSystem = measurement,
                nowEpochMs = local.nowEpochMs
            ),
            showSnowConditionSheet = snap.pendingSnowTagSessionId != null,
            postSessionSummary = postSessionSummaryUi,
            stravaWebSkipGuide = prefs.stravaWebSkipGuide,
            recentlySavedSessionId = snap.recentlySavedSessionId,
            carDriveAlertStartTimestampMs = snap.carDriveAlertStartTimestampMs,
            unfinishedSessionPrompt = unfinishedPromptUi,
            isFinalizingRecovery = ext.isFinalizingRecovery,
            gpsDiagnostics = gpsDiagnosticsUi,
            measurementSystem = measurement,
            showWeatherInfo = prefs.showWeatherInfo
        )
    }
        .combine(chopokLinkAlertFlow) { state, chopokAlert ->
            state.copy(chopokLinkAlert = chopokAlert)
        }
        .combine(preStartSlopeWeatherFlow) { state, weather ->
            val locale = UnitFormatter.activeAppLocale()
            val measurement = state.measurementSystem
            state.copy(
                slopeWeatherTemp = weather?.temperatureC?.takeIf { state.showWeatherInfo }?.let {
                    UnitFormatter.formatTemperature(it, measurement, locale)
                },
                slopeWeatherWind = weather?.windSpeedMps?.takeIf { state.showWeatherInfo }?.let {
                    UnitFormatter.formatLiveSpeed(it, measurement, locale)
                },
                isSlopeWeatherHighWind = state.showWeatherInfo &&
                    (weather?.windSpeedMps ?: 0f) >= SLOPE_WEATHER_HIGH_WIND_MPS
            )
        }
        .combine(preStartNearestResortFlow) { state, nearestResort ->
            state.copy(preStartNearestResort = nearestResort)
        }
        .combine(postSessionStravaFlow) { state, stravaState ->
            state.copy(postSessionStrava = stravaState)
        }
        .flowOn(defaultDispatcher)
        .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = buildInitialFrameUiState(
            snap = trackingController.snapshot.value,
            prefs = startupPrewarmer.latestPreferences.value,
            gears = startupPrewarmer.latestGears.value,
            previewFix = previewLocationFixFlow.value,
            weather = preStartSlopeWeatherFlow.value,
            nearestResort = preStartNearestResortFlow.value,
            hasLocationPerm = hasLocationPermissionFlow.value,
            hasBarometer = hasHardwareBarometerFlow.value
        )
    )

    // Keep init strictly below all Flow property declarations so background coroutines
    // launched on defaultDispatcher (e.g. observeChopokLinkGuard -> fastPreferencesFlow)
    // can never observe an uninitialized (null) Flow reference during construction.
    init {
        refreshHardwareAndSystemFlagsAsync()
        loadHistoricalMaxRunSpeed()
        observePassivePreviewLocationWhileIdleAndResumed()
        observePassivePreviewGnssWhileIdleAndResumed()
        observeSheetDiagnosticsWhileOpen()
        observeThrottledLiveMapPointsWhileResumed()
        observeDailyStatsForGroupLeaderboard()
        observeSessionStatusToResetPocketLock()
        observeChopokLinkGuard()
        observePreStartSlopeWeather()
        observePreStartNearestResort()
    }

    private fun buildInitialFrameUiState(
        snap: LiveTelemetrySnapshot,
        prefs: UserPreferences,
        gears: List<SkiGear>,
        previewFix: RawLocationFix?,
        weather: PreStartSlopeWeatherSnapshot?,
        nearestResort: PreStartNearestResortUi?,
        hasLocationPerm: Boolean,
        hasBarometer: Boolean
    ): LiveTrackingUiState {
        val measurement = prefs.measurementSystem
        val isIdle = snap.status == RecordingLifecycleStatus.IDLE_READY
        val hasBaro = hasBarometer || snap.isSimulation
        val effectiveMode = if (isIdle) prefs.defaultSkiMode else snap.activeMode
        val activeGear = if (isIdle) {
            gears.firstOrNull { it.isDefault } ?: gears.firstOrNull()
        } else {
            gears.firstOrNull { it.id == snap.activeGearId }
        }
        val stateBadgeRes = when (snap.status) {
            RecordingLifecycleStatus.IDLE_READY -> R.string.state_badge_ready
            RecordingLifecycleStatus.PAUSED -> R.string.state_badge_paused
            RecordingLifecycleStatus.SAVING -> R.string.state_badge_saving
            RecordingLifecycleStatus.RECORDING -> if (snap.activityState == ActivityState.UNKNOWN) {
                R.string.state_badge_ready
            } else {
                SkiModeUiMapper.activeStateBadgeResId(effectiveMode, snap.activityState)
            }
        }
        val subtitleRes = when (snap.status) {
            RecordingLifecycleStatus.IDLE_READY -> R.string.tracking_status_ready
            RecordingLifecycleStatus.RECORDING -> R.string.tracking_status_recording
            RecordingLifecycleStatus.PAUSED -> R.string.tracking_status_paused
            RecordingLifecycleStatus.SAVING -> R.string.tracking_status_saving
        }
        val effectivePreview = if (isIdle) previewFix else null
        val effectiveHasFix = if (isIdle) effectivePreview != null else snap.hasValidGpsFix
        val effectiveHasAltitude = if (isIdle) {
            effectivePreview?.hasAltitude == true
        } else {
            snap.currentAltitudeMeters != null
        }
        val effectiveAccuracyMeters = if (isIdle) {
            effectivePreview?.horizontalAccuracyMeters
        } else {
            snap.horizontalAccuracyMeters
        }
        val effectiveGpsQuality = when {
            snap.isSimulation -> GpsSignalQuality.SIMULATED
            !hasLocationPerm || !effectiveHasFix -> GpsSignalQuality.SEARCHING
            effectiveAccuracyMeters != null && effectiveAccuracyMeters <= 10f -> GpsSignalQuality.EXCELLENT
            effectiveAccuracyMeters != null && effectiveAccuracyMeters <= 22f -> GpsSignalQuality.GOOD
            else -> GpsSignalQuality.POOR
        }
        val sensorPillUi = when {
            snap.isSimulation -> UiText.StringResource(R.string.gps_quality_simulated)
            else -> when (effectiveGpsQuality) {
                GpsSignalQuality.EXCELLENT -> UiText.StringResource(R.string.gps_quality_excellent)
                GpsSignalQuality.GOOD -> UiText.StringResource(R.string.gps_quality_good)
                GpsSignalQuality.POOR -> UiText.StringResource(R.string.gps_quality_poor)
                GpsSignalQuality.SIMULATED -> UiText.StringResource(R.string.gps_quality_simulated)
                GpsSignalQuality.SEARCHING -> UiText.StringResource(R.string.gps_quality_searching)
            }
        }
        val nowMs = System.currentTimeMillis()
        val totalElapsedMs = if (!isIdle && snap.sessionStartTimeEpochMs != null) {
            (nowMs - snap.sessionStartTimeEpochMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val effectiveAltMeters = if (isIdle) {
            effectivePreview?.gpsAltitudeMeters ?: 0.0
        } else {
            snap.currentAltitudeMeters ?: 0.0
        }
        val effectiveSpeedMps = if (isIdle) {
            effectivePreview?.speedMps ?: 0f
        } else {
            snap.currentSpeedMps
        }
        val minLiveSlopeSpeedMps = if (snap.activityState == ActivityState.SKINNING) 0.40f else 1.20f
        val effectiveLiveSlopeDeg = if (
            isIdle ||
            snap.status == RecordingLifecycleStatus.PAUSED ||
            snap.activityState == ActivityState.IDLE ||
            snap.activityState == ActivityState.QUEUE ||
            effectiveSpeedMps < minLiveSlopeSpeedMps
        ) {
            0f
        } else {
            snap.currentSlopeDeg
        }
        val liveUserMarker: LiveUserLocationMarker? = if (isIdle) {
            effectivePreview?.let { fix ->
                LiveUserLocationMarker(
                    latitude = fix.latitude,
                    longitude = fix.longitude,
                    horizontalAccuracyMeters = fix.horizontalAccuracyMeters,
                    bearingDeg = fix.bearingDeg,
                    isMoving = fix.hasSpeed && fix.speedMps >= 0.9f
                )
            }
        } else if (snap.latestLatitude != null && snap.latestLongitude != null) {
            LiveUserLocationMarker(
                latitude = snap.latestLatitude,
                longitude = snap.latestLongitude,
                horizontalAccuracyMeters = snap.horizontalAccuracyMeters,
                bearingDeg = snap.latestBearingDeg,
                isMoving = snap.currentSpeedMps >= 0.9f
            )
        } else {
            null
        }
        val locale = UnitFormatter.activeAppLocale()
        val showWeather = prefs.showWeatherInfo
        return LiveTrackingUiState(
            lifecycleStatus = snap.status,
            viewMode = ActiveTrackingViewMode.HUD,
            selectedSkiMode = effectiveMode,
            availableGears = gears,
            selectedGearId = activeGear?.id,
            selectedGearName = activeGear?.name,
            activityState = snap.activityState,
            stateBadgeText = UiText.StringResource(stateBadgeRes),
            statusSubtitle = UiText.StringResource(subtitleRes),
            isSimulation = snap.isSimulation,
            hasLocationPermission = hasLocationPerm,
            hasBarometerSensor = hasBaro,
            hasValidGpsFix = effectiveHasFix,
            hasValidAltitudeFix = effectiveHasAltitude,
            gpsQuality = effectiveGpsQuality,
            sensorPillText = sensorPillUi,
            heartRateBpm = snap.currentHeartRateBpm,
            isHrSensorPaired = !prefs.pairedHrDeviceAddress.isNullOrBlank() || snap.currentHeartRateBpm != null,
            isEnduranceModeActive = snap.enduranceStatus.isActive,
            enduranceReason = snap.enduranceStatus.reason,
            elapsedClockText = formatLiveClock(totalElapsedMs),
            activeSkiTimeText = UnitFormatter.formatDuration(snap.accumulatedSkiDurationMs),
            totalElapsedTimeText = UnitFormatter.formatDuration(totalElapsedMs),
            ttsEnabled = prefs.ttsEnabled,
            currentSpeed = UnitFormatter.formatLiveSpeed(
                speedMps = effectiveSpeedMps,
                preference = measurement
            ),
            maxSpeed = UnitFormatter.formatDetailSpeed(
                speedMps = snap.maxSpeedMps,
                preference = measurement
            ),
            altitude = UnitFormatter.formatAltitude(
                meters = effectiveAltMeters,
                preference = measurement
            ),
            verticalDrop = UnitFormatter.formatAltitude(
                meters = snap.totalDescentMeters,
                preference = measurement
            ),
            totalAscent = UnitFormatter.formatAltitude(
                meters = snap.totalAscentMeters,
                preference = measurement
            ),
            liveVam = UnitFormatter.formatVam(
                vamMetersPerHour = 0.0,
                preference = measurement
            ),
            skiDistance = UnitFormatter.formatDistance(
                meters = snap.skiDistanceMeters,
                preference = measurement
            ),
            slope = UnitFormatter.formatSlope(
                slopeDegrees = effectiveLiveSlopeDeg,
                slopeUnit = prefs.slopeUnit
            ),
            runCountNumber = snap.runCount,
            runCountText = UiText.pluralResource(
                R.plurals.runs_count,
                snap.runCount,
                snap.runCount
            ),
            hudContext = HudContextResolver.resolve(
                status = snap.status,
                activityState = snap.activityState,
                mode = effectiveMode
            ),
            liveUserLocation = liveUserMarker,
            liveReferenceMaxSpeedMps = snap.maxSpeedMps.coerceAtLeast(12f),
            showSnowConditionSheet = snap.pendingSnowTagSessionId != null,
            recentlySavedSessionId = snap.recentlySavedSessionId,
            carDriveAlertStartTimestampMs = snap.carDriveAlertStartTimestampMs,
            measurementSystem = measurement,
            showWeatherInfo = showWeather,
            slopeWeatherTemp = weather?.temperatureC?.takeIf { showWeather }?.let {
                UnitFormatter.formatTemperature(it, measurement, locale)
            },
            slopeWeatherWind = weather?.windSpeedMps?.takeIf { showWeather }?.let {
                UnitFormatter.formatLiveSpeed(it, measurement, locale)
            },
            isSlopeWeatherHighWind = showWeather &&
                (weather?.windSpeedMps ?: 0f) >= SLOPE_WEATHER_HIGH_WIND_MPS,
            preStartNearestResort = nearestResort
        )
    }

    private fun refreshHardwareAndSystemFlagsAsync() {
        viewModelScope.launch(defaultDispatcher) {
            if (cachedHasHardwareBarometer == null) {
                val available = runCatching { barometerDataSource.get().isBarometerAvailable }
                    .getOrDefault(false)
                cachedHasHardwareBarometer = available
                hasHardwareBarometerFlow.value = available
            }
            isGpsProviderEnabledFlow.value = locationDataSource.isGpsProviderEnabled()
            networkConnectionTypeFlow.value = networkStatusDataSource.currentConnectionType()
        }
    }

    private fun mergeLiveDayProfile(
        base: LiveDayProfileSummary,
        currentAltitudeMeters: Double?,
        currentSlopeDeg: Float?
    ): LiveDayProfileSummary {
        val validAlt = currentAltitudeMeters?.takeIf { it.isFinite() && it in -500.0..9_000.0 }
        val minAlt = when {
            base.minAltitudeMeters != null && validAlt != null -> min(base.minAltitudeMeters, validAlt)
            else -> base.minAltitudeMeters ?: validAlt
        }
        val maxAlt = when {
            base.maxAltitudeMeters != null && validAlt != null -> max(base.maxAltitudeMeters, validAlt)
            else -> base.maxAltitudeMeters ?: validAlt
        }
        val validSlope = currentSlopeDeg?.let(::abs)?.takeIf { it.isFinite() && it in 1f..65f }
        val maxSlope = when {
            base.maxSlopeDegrees != null && validSlope != null -> max(base.maxSlopeDegrees, validSlope)
            else -> base.maxSlopeDegrees ?: validSlope
        }
        val samples = if (base.elevationSamplesMeters.isNotEmpty()) {
            base.elevationSamplesMeters
        } else if (validAlt != null) {
            listOf(validAlt.toFloat())
        } else {
            emptyList()
        }
        return LiveDayProfileSummary(
            minAltitudeMeters = minAlt,
            maxAltitudeMeters = maxAlt,
            maxSlopeDegrees = maxSlope,
            elevationSamplesMeters = samples
        )
    }

    private fun loadHistoricalMaxRunSpeed() {
        viewModelScope.launch(defaultDispatcher) {
            runCatching {
                skiSessionRepository.get().getMaxValidSkiRunSpeedMps() ?: 0f
            }.onSuccess {
                cachedHistoricalMaxRunSpeedMps = it
                historicalMaxRunSpeedFlow.value = it
            }
        }
    }

    fun hasLocationPermission(): Boolean {
        val granted = trackingController.hasLocationPermission()
        val fine = trackingController.hasFineLocationPermission()
        hasLocationPermissionFlow.value = granted
        hasFineLocationPermissionFlow.value = fine
        if (granted && fine) {
            showPermissionBannerFlow.value = false
        }
        return granted
    }

    fun hasFineLocationPermission(): Boolean {
        val fine = trackingController.hasFineLocationPermission()
        hasLocationPermissionFlow.value = trackingController.hasLocationPermission()
        hasFineLocationPermissionFlow.value = fine
        if (fine) {
            showPermissionBannerFlow.value = false
        }
        return fine
    }

    fun onScreenResumedChanged(isResumed: Boolean) {
        if (isScreenResumedFlow.value == isResumed) return
        isScreenResumedFlow.value = isResumed
        if (isResumed) {
            hasLocationPermission()
            viewModelScope.launch(defaultDispatcher) {
                isGpsProviderEnabledFlow.value = locationDataSource.isGpsProviderEnabled()
                networkConnectionTypeFlow.value = networkStatusDataSource.currentConnectionType()
            }
        } else if (offlineManagerTouched) {
            resortOfflineManager.get().clearTransientDownloadBanner()
        }
    }

    fun onGpsDetailSheetVisibilityChanged(isOpen: Boolean) {
        isGpsDetailSheetOpenFlow.value = isOpen
        if (isOpen) {
            hasLocationPermission()
            viewModelScope.launch(defaultDispatcher) {
                isGpsProviderEnabledFlow.value = locationDataSource.isGpsProviderEnabled()
                networkConnectionTypeFlow.value = networkStatusDataSource.currentConnectionType()
            }
            wearDataLayerBridge.refreshConnectedNodes()
        }
    }

    fun onRefreshGpsDiagnostics() {
        if (isRefreshingDiagnosticsFlow.value) return
        viewModelScope.launch(defaultDispatcher) {
            isRefreshingDiagnosticsFlow.value = true
            try {
                hasLocationPermission()
                isGpsProviderEnabledFlow.value = locationDataSource.isGpsProviderEnabled()
                networkConnectionTypeFlow.value = networkStatusDataSource.currentConnectionType()
                wearDataLayerBridge.refreshConnectedNodesSuspend()
                if (trackingController.snapshot.value.status == RecordingLifecycleStatus.IDLE_READY &&
                    locationDataSource.hasLocationPermission()
                ) {
                    locationDataSource.getFreshCurrentLocation()?.let { fresh ->
                        cachedPreviewLocationFix = fresh
                        previewLocationFixFlow.value = fresh
                    }
                }
            } finally {
                isRefreshingDiagnosticsFlow.value = false
            }
        }
    }

    fun onLocationPermissionGrantedForPreview() {
        hasLocationPermissionFlow.value = true
        hasFineLocationPermissionFlow.value = trackingController.hasFineLocationPermission()
        showPermissionBannerFlow.value = false
        viewModelScope.launch(defaultDispatcher) {
            isGpsProviderEnabledFlow.value = locationDataSource.isGpsProviderEnabled()
        }
    }

    fun onSelectViewMode(mode: ActiveTrackingViewMode) {
        viewModeFlow.value = mode
    }

    fun onSelectSkiMode(mode: SkiMode) {
        selectedModeFlow.value = mode
        viewModelScope.launch {
            userPreferencesRepository.setDefaultSkiMode(mode)
        }
    }

    fun onSelectGear(gearId: String?) {
        selectedGearIdOverrideFlow.value = gearId
    }

    fun onSetPocketLocked(locked: Boolean) {
        isPocketLockedFlow.value = locked
    }

    fun onMapCameraCenterChanged(latitude: Double, longitude: Double) {
        mapCameraCenterFlow.value = latitude to longitude
    }

    fun currentMapOrGpsCoordinates(): Pair<Double, Double>? {
        val loc = uiState.value.liveUserLocation
        return mapCameraCenterFlow.value
            ?: loc?.let { it.latitude to it.longitude }
    }

    fun onDownloadOfflineAreaClicked() {
        val target = mapCameraCenterFlow.value
            ?: uiState.value.liveUserLocation?.let { it.latitude to it.longitude }
            ?: (DEFAULT_ALPINE_CENTER_LAT to DEFAULT_ALPINE_CENTER_LON)
        offlineManagerTouched = true
        resortOfflineManager.get().downloadAreaAround(
            centerLat = target.first,
            centerLon = target.second
        )
    }

    fun onStartConfirmedWithPermissions() {
        hasLocationPermissionFlow.value = true
        loadHistoricalMaxRunSpeed()
        val currentState = uiState.value
        val started = trackingController.startTrackingService(
            simulation = false,
            mode = currentState.selectedSkiMode,
            gearId = currentState.selectedGearId
        )
        showPermissionBannerFlow.value = !started
    }

    fun onPermissionsDenied() {
        hasLocationPermissionFlow.value = trackingController.hasLocationPermission()
        showPermissionBannerFlow.value = true
    }

    fun onPauseClicked() {
        trackingController.pauseTrackingService()
    }

    fun onResumeClicked() {
        trackingController.resumeTrackingService()
    }

    fun onLongPressStopConfirmed() {
        val carDriveStartMs = uiState.value.carDriveAlertStartTimestampMs
        isPocketLockedFlow.value = false
        if (carDriveStartMs != null) {
            trackingController.stopAndTrimCarDriveTrackingService(carDriveStartMs)
        } else {
            trackingController.stopTrackingService()
        }
        viewModeFlow.value = ActiveTrackingViewMode.HUD
    }

    fun onStopAndTrimCarDrive() {
        val trimEndMs = uiState.value.carDriveAlertStartTimestampMs ?: return
        isPocketLockedFlow.value = false
        trackingController.stopAndTrimCarDriveTrackingService(trimEndMs)
        viewModeFlow.value = ActiveTrackingViewMode.HUD
    }

    fun onDismissCarDriveAlertKeepRecording() {
        trackingController.dismissCarDriveAlertKeepRecording()
    }

    fun onToggleTts() {
        val nextValue = !uiState.value.ttsEnabled
        viewModelScope.launch {
            userPreferencesRepository.setTtsEnabled(nextValue)
        }
    }

    fun onSelectSnowCondition(condition: SnowCondition) {
        val pendingSessionId = trackingController.snapshot.value.pendingSnowTagSessionId
        if (!pendingSessionId.isNullOrBlank()) {
            viewModelScope.launch(defaultDispatcher) {
                runCatching {
                    skiSessionRepository.get().updateSnowCondition(pendingSessionId, condition)
                }
            }
        } else {
            trackingController.selectPostSessionSnowCondition(condition)
        }
    }

    fun onSkipSnowCondition() {
        postSessionStravaFlow.update {
            it.copy(errorText = null, statusText = null)
        }
        trackingController.dismissSnowConditionPrompt()
    }

    fun onClosePostSessionSummaryAndOpenDetail() {
        postSessionStravaFlow.update {
            it.copy(errorText = null, statusText = null)
        }
        trackingController.dismissSnowConditionPrompt()
        trackingController.dismissRecentlySavedSessionBanner()
    }

    /**
     * 1-click Strava export directly from the post-save summary sheet:
     * - Already uploaded -> opens the activity on Strava immediately.
     * - Direct Strava OAuth API connected -> uploads directly via API with inline progress.
     * - Otherwise -> runs the free Assisted Strava Web GPX upload (saves clean GPX, copies
     *   localized summary to clipboard, and opens Strava upload page).
     */
    fun onQuickExportToStrava(sessionId: String) {
        if (sessionId.isBlank() || postSessionStravaFlow.value.isBusy) return
        viewModelScope.launch(defaultDispatcher) {
            val repo = skiSessionRepository.get()
            val session = repo.getSessionById(sessionId) ?: return@launch
            val existingStravaId = session.stravaActivityId
            if (existingStravaId != null) {
                val targetUrl = StravaWebUploadCoordinator.resolveStravaTargetUrl(existingStravaId)
                if (!targetUrl.isNullOrBlank()) {
                    val useCustomTab = existingStravaId == StravaWebUploadCoordinator.STRAVA_MANUAL_UPLOAD_ID
                    _events.trySend(
                        LiveTrackingEvent.OpenExternalUrl(
                            url = targetUrl,
                            preferCustomTab = useCustomTab
                        )
                    )
                }
                return@launch
            }

            postSessionStravaFlow.update {
                it.copy(
                    isBusy = true,
                    statusText = UiText.StringResource(R.string.export_strava_progress_generating),
                    errorText = null
                )
            }

            val points = repo.getTrackPoints(sessionId)
            val segments = repo.getSegmentsForSession(sessionId)
            val prefs = userPreferencesRepository.userPreferences.first()
            val isDirectApiConnected = runCatching {
                stravaAuthManager.get().connectionState.first().isConnected
            }.getOrDefault(false)

            if (isDirectApiConnected) {
                val outcome = stravaUploadManager.get().uploadSession(
                    session = session,
                    points = points,
                    segments = segments,
                    mode = GpxExportMode.FULL_DAY,
                    preferences = prefs,
                    onProgress = { progress ->
                        val statusUi = when (progress) {
                            StravaUploadProgress.GeneratingGpx -> UiText.StringResource(
                                R.string.export_strava_progress_generating
                            )
                            StravaUploadProgress.UploadingGpx -> UiText.StringResource(
                                R.string.export_strava_progress_uploading
                            )
                            is StravaUploadProgress.PollingStatus -> UiText.StringResource(
                                resId = R.string.export_strava_progress_polling,
                                args = listOf(progress.attempt, progress.maxAttempts)
                            )
                        }
                        postSessionStravaFlow.update { it.copy(statusText = statusUi) }
                    }
                )
                when (outcome) {
                    is StravaUploadOutcome.Success -> {
                        postSessionStravaFlow.update {
                            it.copy(isBusy = false, statusText = null, errorText = null)
                        }
                        _events.trySend(
                            LiveTrackingEvent.ShowSnackbar(
                                UiText.StringResource(R.string.export_strava_uploaded_status)
                            )
                        )
                    }
                    is StravaUploadOutcome.Failure -> {
                        postSessionStravaFlow.update {
                            it.copy(
                                isBusy = false,
                                statusText = null,
                                errorText = mapStravaUploadError(outcome.error)
                            )
                        }
                    }
                }
            } else {
                when (
                    val outcome = stravaWebUploadCoordinator.get().prepareAssistedWebUpload(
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
                        postSessionStravaFlow.update {
                            it.copy(isBusy = false, statusText = null, errorText = null)
                        }
                        _events.trySend(
                            LiveTrackingEvent.LaunchSafCreateGpxDocument(outcome.payload.fileName)
                        )
                    }
                    StravaWebUploadPrepOutcome.EmptyTrack -> {
                        postSessionStravaFlow.update {
                            it.copy(
                                isBusy = false,
                                statusText = null,
                                errorText = UiText.StringResource(R.string.export_error_empty_track)
                            )
                        }
                    }
                    StravaWebUploadPrepOutcome.PayloadTooLarge -> {
                        postSessionStravaFlow.update {
                            it.copy(
                                isBusy = false,
                                statusText = null,
                                errorText = UiText.StringResource(R.string.export_error_payload_too_large)
                            )
                        }
                    }
                    StravaWebUploadPrepOutcome.SaveFailed -> {
                        postSessionStravaFlow.update {
                            it.copy(
                                isBusy = false,
                                statusText = null,
                                errorText = UiText.StringResource(R.string.export_downloads_save_failed)
                            )
                        }
                    }
                }
            }
        }
    }

    fun onSafStravaGpxCreated(uri: Uri?) {
        val pending = pendingSafStravaUpload
        pendingSafStravaUpload = null
        if (uri == null || pending == null) return
        val (targetSessionId, req) = pending
        viewModelScope.launch(defaultDispatcher) {
            when (val res = stravaWebUploadCoordinator.get().completeSafWebUpload(uri, req)) {
                is StravaWebUploadPrepOutcome.Ready -> {
                    presentPreparedStravaWebUpload(targetSessionId, res.prepared)
                }
                else -> {
                    _events.trySend(
                        LiveTrackingEvent.ShowSnackbar(
                            UiText.StringResource(R.string.export_downloads_save_failed)
                        )
                    )
                }
            }
        }
    }

    private fun presentPreparedStravaWebUpload(
        sessionId: String,
        prepared: PreparedStravaWebUpload
    ) {
        val initialPhase = if (prepared.skipGuideAndOpenDirectly) {
            StravaWebDialogPhase.AWAITING_CONFIRMATION
        } else {
            StravaWebDialogPhase.PRE_LAUNCH_GUIDE
        }
        postSessionStravaFlow.update {
            it.copy(
                isBusy = false,
                statusText = null,
                errorText = null,
                webUploadTargetSessionId = sessionId,
                webUploadDialog = StravaWebUploadDialogUi(
                    phase = initialPhase,
                    savedDisplayPath = prepared.savedGpx.displayPath,
                    copiedDescription = prepared.copiedDescription,
                    uploadUrl = prepared.uploadUrl
                )
            )
        }
        if (prepared.skipGuideAndOpenDirectly) {
            _events.trySend(
                LiveTrackingEvent.OpenExternalUrl(
                    url = prepared.uploadUrl,
                    preferCustomTab = true
                )
            )
        }
    }

    fun onToggleStravaWebSkipGuide(enabled: Boolean) {
        viewModelScope.launch(defaultDispatcher) {
            userPreferencesRepository.setStravaWebSkipGuide(enabled)
        }
    }

    fun onLaunchStravaWebUploaderFromDialog() {
        val currentDialog = postSessionStravaFlow.value.webUploadDialog ?: return
        postSessionStravaFlow.update {
            it.copy(
                webUploadDialog = currentDialog.copy(
                    phase = StravaWebDialogPhase.AWAITING_CONFIRMATION
                )
            )
        }
        _events.trySend(
            LiveTrackingEvent.OpenExternalUrl(
                url = currentDialog.uploadUrl,
                preferCustomTab = true
            )
        )
    }

    fun onRecopyStravaWebDescriptionFromDialog() {
        val currentDialog = postSessionStravaFlow.value.webUploadDialog ?: return
        stravaWebUploadCoordinator.get().recopySummaryToClipboard(currentDialog.copiedDescription)
        _events.trySend(
            LiveTrackingEvent.ShowSnackbar(
                UiText.StringResource(R.string.export_strava_web_copied_check)
            )
        )
    }

    fun onConfirmManualStravaUploaded() {
        val targetId = postSessionStravaFlow.value.webUploadTargetSessionId ?: return
        postSessionStravaFlow.update {
            it.copy(webUploadDialog = null, webUploadTargetSessionId = null)
        }
        viewModelScope.launch(defaultDispatcher) {
            stravaWebUploadCoordinator.get().markSessionUploadedManually(targetId)
            _events.trySend(
                LiveTrackingEvent.ShowSnackbar(
                    UiText.StringResource(R.string.export_strava_marked_uploaded_snackbar)
                )
            )
        }
    }

    fun onDismissStravaWebUploadDialog() {
        postSessionStravaFlow.update {
            it.copy(webUploadDialog = null, webUploadTargetSessionId = null)
        }
    }

    private fun mapStravaUploadError(error: StravaUploadError): UiText = when (error) {
        StravaUploadError.MissingCredentials -> UiText.StringResource(R.string.settings_strava_missing_keys_note)
        StravaUploadError.Unauthorized -> UiText.StringResource(R.string.export_error_unauthorized)
        StravaUploadError.NetworkOffline -> UiText.StringResource(R.string.export_error_offline)
        StravaUploadError.RateLimited -> UiText.StringResource(R.string.export_error_rate_limited)
        StravaUploadError.EmptyTrack -> UiText.StringResource(R.string.export_error_empty_track)
        is StravaUploadError.DuplicateActivity -> UiText.StringResource(R.string.export_error_duplicate)
        is StravaUploadError.ProcessingTimeout -> UiText.StringResource(R.string.export_error_timeout)
        is StravaUploadError.ProcessingFailed -> {
            val msg = error.serverMessage?.trim()?.takeIf { it.isNotEmpty() }
            if (msg != null) {
                UiText.StringResource(
                    resId = R.string.export_error_processing_failed_detail,
                    args = listOf(msg)
                )
            } else {
                UiText.StringResource(R.string.export_error_processing_failed)
            }
        }
    }

    fun onDismissSavedSessionBanner() {
        trackingController.dismissRecentlySavedSessionBanner()
    }

    fun onResumeUnfinishedSessionConfirmed(): Boolean {
        val targetId = trackingController.pendingUnfinishedSession.value?.session?.id ?: return false
        hasLocationPermissionFlow.value = trackingController.hasLocationPermission()
        loadHistoricalMaxRunSpeed()
        val resumed = trackingController.resumeUnfinishedSessionService(targetId)
        showPermissionBannerFlow.value = !resumed
        return resumed
    }

    fun onFinalizeUnfinishedSessionClicked() {
        val targetId = trackingController.pendingUnfinishedSession.value?.session?.id ?: return
        if (isFinalizingRecoveryFlow.value) return
        isFinalizingRecoveryFlow.value = true
        trackingController.finalizeUnfinishedSession(targetId) { savedId ->
            isFinalizingRecoveryFlow.value = false
            if (!savedId.isNullOrBlank()) {
                _events.trySend(LiveTrackingEvent.OpenRecoveredSessionDetail(savedId))
            }
        }
    }

    private fun observeSessionStatusToResetPocketLock() {
        viewModelScope.launch(defaultDispatcher) {
            trackingController.snapshot.collect { snap ->
                if (snap.status == RecordingLifecycleStatus.IDLE_READY ||
                    snap.status == RecordingLifecycleStatus.SAVING
                ) {
                    isPocketLockedFlow.value = false
                }
            }
        }
    }

    private data class DailyLeaderboardSnapshotKey(
        val status: RecordingLifecycleStatus,
        val activeSessionId: String?,
        val runCount: Int,
        val descentMetersInt: Int,
        val maxSpeedDeciMps: Int,
        val skiDistanceMetersInt: Int
    )

    private fun observeDailyStatsForGroupLeaderboard() {
        viewModelScope.launch(defaultDispatcher) {
            val projectedSnapshotFlow = trackingController.snapshot
                .map { snap ->
                    DailyLeaderboardSnapshotKey(
                        status = snap.status,
                        activeSessionId = snap.activeSessionId,
                        runCount = snap.runCount,
                        descentMetersInt = snap.totalDescentMeters.toInt(),
                        maxSpeedDeciMps = (snap.maxSpeedMps * 10f).roundToInt(),
                        skiDistanceMetersInt = snap.skiDistanceMeters.toInt()
                    )
                }
                .distinctUntilChanged()

            groupLocationRepository.shareDailyStatsWithGroup
                .flatMapLatest { shareEnabled ->
                    if (!shareEnabled) {
                        flowOf(null)
                    } else {
                        combine(
                            skiSessionRepository.get().observeAllSessions(),
                            projectedSnapshotFlow
                        ) { sessions, snap ->
                            val zone = ZoneId.systemDefault()
                            val today = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).toLocalDate()
                            val startOfDayMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
                            val endOfDayMs = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                            val isActive = snap.status == RecordingLifecycleStatus.RECORDING ||
                                snap.status == RecordingLifecycleStatus.PAUSED
                            GroupLeaderboardCalculator.computeTodayDailyStats(
                                sessions = sessions,
                                startOfDayEpochMs = startOfDayMs,
                                endOfDayEpochMs = endOfDayMs,
                                activeSessionId = snap.activeSessionId,
                                isRecordingOrPaused = isActive,
                                activeRunsCount = snap.runCount,
                                activeVerticalDropMeters = snap.descentMetersInt.toDouble(),
                                activeMaxSpeedMps = snap.maxSpeedDeciMps / 10f,
                                activeSkiDistanceMeters = snap.skiDistanceMetersInt.toDouble()
                            )
                        }
                    }
                }
                .distinctUntilChanged()
                .flowOn(defaultDispatcher)
                .collect { stats ->
                    groupLocationRepository.updateLocalDailyStats(stats)
                }
        }
    }

    private fun observePreStartSlopeWeather() {
        viewModelScope.launch(defaultDispatcher) {
            combine(
                isScreenResumedFlow,
                trackingController.snapshot.map { it.status == RecordingLifecycleStatus.IDLE_READY }.distinctUntilChanged(),
                fastPreferencesFlow.map { it.showWeatherInfo }.distinctUntilChanged(),
                previewLocationFixFlow,
                mapCameraCenterFlow
            ) { resumed, isIdle, showWeather, fix, mapCenter ->
                if (!resumed || !isIdle || !showWeather) {
                    null
                } else if (fix != null && fix.latitude.isFinite() && fix.longitude.isFinite()) {
                    Triple(fix.latitude, fix.longitude, fix.gpsAltitudeMeters?.roundToInt()?.coerceAtLeast(0))
                } else if (mapCenter != null && mapCenter.first.isFinite() && mapCenter.second.isFinite()) {
                    Triple(mapCenter.first, mapCenter.second, null)
                } else {
                    null
                }
            }.collect { target ->
                val (lat, lon, altMeters) = target ?: return@collect
                val nowMs = System.currentTimeMillis()
                val cached = preStartSlopeWeatherFlow.value
                val needsFetch = cached == null ||
                    (nowMs - cached.fetchedAtMs) >= SLOPE_WEATHER_CACHE_TTL_MS ||
                    GeoMath.haversineDistanceMeters(cached.latitude, cached.longitude, lat, lon) >= SLOPE_WEATHER_MIN_MOVE_METERS
                if (!needsFetch) return@collect

                val current = runCatching {
                    openMeteoApi.get().getCurrentWeather(
                        latitude = lat,
                        longitude = lon,
                        elevationMeters = altMeters
                    ).current
                }.getOrNull() ?: return@collect

                if (current.temperatureC != null || current.windSpeedMps != null) {
                    val snapshot = PreStartSlopeWeatherSnapshot(
                        temperatureC = current.temperatureC,
                        windSpeedMps = current.windSpeedMps,
                        latitude = lat,
                        longitude = lon,
                        fetchedAtMs = nowMs
                    )
                    cachedSlopeWeatherSnapshot = snapshot
                    preStartSlopeWeatherFlow.value = snapshot
                }
            }
        }
    }

    private fun observePreStartNearestResort() {
        viewModelScope.launch(defaultDispatcher) {
            combine(
                isScreenResumedFlow,
                trackingController.snapshot.map { it.status == RecordingLifecycleStatus.IDLE_READY }.distinctUntilChanged(),
                fastPreferencesFlow.map { it.showLiftStatus }.distinctUntilChanged(),
                previewLocationFixFlow,
                mapCameraCenterFlow
            ) { resumed, isIdle, showLiftStatus, fix, mapCenter ->
                if (!resumed || !isIdle) {
                    null
                } else {
                    val latLon = when {
                        fix != null && fix.latitude.isFinite() && fix.longitude.isFinite() ->
                            fix.latitude to fix.longitude
                        mapCenter != null && mapCenter.first.isFinite() && mapCenter.second.isFinite() ->
                            mapCenter
                        else -> null
                    }
                    latLon?.let { Triple(it.first, it.second, showLiftStatus) }
                }
            }.collect { target ->
                val (lat, lon, showLiftStatus) = target ?: return@collect
                val nearest = RegionalResortCatalog.LIVE_FEED_PRESETS.minByOrNull { preset ->
                    GeoMath.haversineDistanceMeters(lat, lon, preset.latitude, preset.longitude)
                } ?: return@collect
                val distanceMeters = GeoMath.haversineDistanceMeters(lat, lon, nearest.latitude, nearest.longitude)
                if (distanceMeters > NEAREST_RESORT_MAX_DISTANCE_METERS) {
                    cachedNearestResortUi = null
                    cachedNearestResortPresetId = null
                    preStartNearestResortFlow.value = null
                    return@collect
                }

                val nowMs = System.currentTimeMillis()
                val switchedPreset = lastNearestResortPresetId != nearest.id
                if (switchedPreset) {
                    val placeholder = PreStartNearestResortUi(
                        resortName = nearest.shortName,
                        openLiftsCount = null,
                        totalLiftsCount = null
                    )
                    cachedNearestResortUi = placeholder
                    preStartNearestResortFlow.value = placeholder
                }

                if (!showLiftStatus) {
                    val resortOnly = PreStartNearestResortUi(
                        resortName = nearest.shortName,
                        openLiftsCount = null,
                        totalLiftsCount = null
                    )
                    lastNearestResortPresetId = nearest.id
                    cachedNearestResortPresetId = nearest.id
                    cachedNearestResortUi = resortOnly
                    preStartNearestResortFlow.value = resortOnly
                    return@collect
                }

                val needsFetch = switchedPreset ||
                    (nowMs - lastNearestResortFetchMs) >= SLOPE_WEATHER_CACHE_TTL_MS ||
                    preStartNearestResortFlow.value?.totalLiftsCount == null
                if (!needsFetch) return@collect

                lastNearestResortPresetId = nearest.id
                lastNearestResortFetchMs = nowMs
                cachedNearestResortPresetId = nearest.id
                cachedNearestResortFetchedAtMs = nowMs

                val snap = runCatching {
                    resortLiveStatusRepository.get().getLiveStatus(
                        resortName = nearest.name,
                        latitude = nearest.latitude,
                        longitude = nearest.longitude,
                        forceRefresh = false
                    )
                }.getOrNull()

                val resolved = PreStartNearestResortUi(
                    resortName = nearest.shortName,
                    openLiftsCount = snap?.openLiftsCount?.takeIf { snap.totalLiftsCount > 0 },
                    totalLiftsCount = snap?.totalLiftsCount?.takeIf { it > 0 },
                    hasWindHold = (snap?.windHoldCount ?: 0) > 0
                )
                cachedNearestResortUi = resolved
                preStartNearestResortFlow.value = resolved
            }
        }
    }

    private fun observePassivePreviewLocationWhileIdleAndResumed() {
        viewModelScope.launch {
            combine(
                isScreenResumedFlow,
                hasLocationPermissionFlow,
                trackingController.snapshot
            ) { resumed, hasPerm, snap ->
                resumed && hasPerm && snap.status == RecordingLifecycleStatus.IDLE_READY
            }
                .distinctUntilChanged()
                .flatMapLatest { shouldCollectPreview ->
                    if (shouldCollectPreview) {
                        locationDataSource.observeForegroundPreviewLocations()
                    } else {
                        emptyFlow()
                    }
                }
                .collect { fix ->
                    cachedPreviewLocationFix = fix
                    previewLocationFixFlow.value = fix
                    val activeRoom = groupLocationRepository.activeRoomCode.value
                    if (!activeRoom.isNullOrBlank()) {
                        groupLocationRepository.publishLocationIfNeeded(
                            roomCode = activeRoom,
                            latitude = fix.latitude,
                            longitude = fix.longitude,
                            altitudeMeters = fix.gpsAltitudeMeters,
                            state = ActivityState.IDLE,
                            timestampEpochMs = System.currentTimeMillis()
                        )
                    }
                }
        }
    }

    private fun observePassivePreviewGnssWhileIdleAndResumed() {
        viewModelScope.launch {
            combine(
                isScreenResumedFlow,
                hasFineLocationPermissionFlow,
                trackingController.snapshot.map { it.status }.distinctUntilChanged()
            ) { resumed, hasFinePerm, status ->
                resumed && hasFinePerm && status == RecordingLifecycleStatus.IDLE_READY
            }
                .distinctUntilChanged()
                .flatMapLatest { shouldCollectGnss ->
                    if (shouldCollectGnss) {
                        locationDataSource.observeGnssStatus()
                    } else {
                        emptyFlow()
                    }
                }
                .collect { gnss ->
                    previewGnssStatusFlow.value = gnss
                }
        }
    }

    private fun observeSheetDiagnosticsWhileOpen() {
        // Stream live barometer pressure only while the GPS detail sheet is open in IDLE mode
        viewModelScope.launch(defaultDispatcher) {
            combine(
                isGpsDetailSheetOpenFlow,
                hasHardwareBarometerFlow,
                trackingController.snapshot.map { it.status }.distinctUntilChanged()
            ) { sheetOpen, hasBaro, status ->
                sheetOpen && hasBaro && status == RecordingLifecycleStatus.IDLE_READY
            }
                .distinctUntilChanged()
                .flatMapLatest { shouldCollectPressure ->
                    if (shouldCollectPressure) {
                        barometerDataSource.get().observePressureHpa()
                    } else {
                        emptyFlow()
                    }
                }
                .collect { hpa ->
                    previewPressureHpaFlow.value = hpa
                }
        }

        // Stream live network connectivity while the GPS detail sheet is open
        viewModelScope.launch(defaultDispatcher) {
            isGpsDetailSheetOpenFlow
                .flatMapLatest { sheetOpen ->
                    if (sheetOpen) {
                        networkStatusDataSource.observeConnectionType()
                    } else {
                        emptyFlow()
                    }
                }
                .collect { type ->
                    networkConnectionTypeFlow.value = type
                }
        }
    }

    private fun observeThrottledLiveMapPointsWhileResumed() {
        viewModelScope.launch(defaultDispatcher) {
            var lastEmitTimeMs = 0L
            var lastEmittedPoint: TrackPoint? = null

            combine(
                isScreenResumedFlow,
                viewModeFlow,
                trackingController.snapshot.map { it.status }.distinctUntilChanged(),
                trackingController.liveTrackVersion
            ) { resumed, mode, status, version ->
                LiveMapObservationTick(resumed, mode, status, version)
            }.collect { tick ->
                if (tick.status == RecordingLifecycleStatus.IDLE_READY) {
                    lastEmitTimeMs = 0L
                    lastEmittedPoint = null
                    if (throttledMapPointsFlow.value.isNotEmpty()) {
                        throttledMapPointsFlow.value = emptyList()
                    }
                    return@collect
                }
                // Zero allocations while screen is off in pocket; gentle 5s refresh for HUD sparkline
                if (!tick.resumed) {
                    return@collect
                }

                val newest = trackingController.latestLiveTrackPoint.value
                if (newest == null) {
                    lastEmitTimeMs = 0L
                    lastEmittedPoint = null
                    throttledMapPointsFlow.value = emptyList()
                    return@collect
                }

                val nowMs = System.currentTimeMillis()
                val prev = lastEmittedPoint
                val movedMeters = if (prev != null) {
                    GeoMath.haversineDistanceMeters(
                        prev.latitude,
                        prev.longitude,
                        newest.latitude,
                        newest.longitude
                    )
                } else {
                    Double.POSITIVE_INFINITY
                }

                val enduranceActive = enduranceMonitor.status.value.isActive
                val isHudMode = tick.viewMode != ActiveTrackingViewMode.MAP
                val throttleMs = when {
                    isHudMode -> HUD_PROFILE_REFRESH_THROTTLE_MS
                    enduranceActive -> ENDURANCE_LIVE_MAP_THROTTLE_MS
                    else -> LIVE_MAP_THROTTLE_MS
                }
                val minDisplacementMeters = when {
                    isHudMode -> Double.POSITIVE_INFINITY
                    enduranceActive -> ENDURANCE_LIVE_MAP_MIN_DISPLACEMENT_METERS
                    else -> LIVE_MAP_MIN_DISPLACEMENT_METERS
                }

                if (prev == null ||
                    nowMs - lastEmitTimeMs >= throttleMs ||
                    movedMeters >= minDisplacementMeters ||
                    throttledMapPointsFlow.value.isEmpty()
                ) {
                    lastEmitTimeMs = nowMs
                    lastEmittedPoint = newest
                    throttledMapPointsFlow.value = trackingController.snapshotLiveTrackPoints()
                }
            }
        }
    }

    private data class LiveMapObservationTick(
        val resumed: Boolean,
        val viewMode: ActiveTrackingViewMode,
        val status: RecordingLifecycleStatus,
        val version: Int
    )

    fun dismissChopokLinkAlert(alertKey: String) {
        dismissedChopokAlertKeysFlow.value = dismissedChopokAlertKeysFlow.value + alertKey
        if (chopokLinkAlertFlow.value?.alertKey == alertKey) {
            chopokLinkAlertFlow.value = null
        }
        if (lastPublishedWearAlertKey == alertKey) {
            wearDataLayerBridge.updateSafetyAlert(null, false)
            lastPublishedWearAlertKey = null
        }
    }

    private data class ChopokPositionSlice(
        val status: RecordingLifecycleStatus,
        val latestLatitude: Double?,
        val latestLongitude: Double?
    )

    private fun observeChopokLinkGuard() {
        viewModelScope.launch(defaultDispatcher) {
            val positionFlow = trackingController.snapshot
                .map { ChopokPositionSlice(it.status, it.latestLatitude, it.latestLongitude) }
                .distinctUntilChanged()

            combine(
                positionFlow,
                fastPreferencesFlow,
                dismissedChopokAlertKeysFlow
            ) { snap, prefs, dismissedKeys ->
                Triple(snap, prefs, dismissedKeys)
            }.collect { (snap, prefs, dismissedKeys) ->
                val isRecordingOrPaused = snap.status == RecordingLifecycleStatus.RECORDING ||
                    snap.status == RecordingLifecycleStatus.PAUSED
                if (!isRecordingOrPaused) {
                    chopokSessionHomeSide = null
                    if (dismissedChopokAlertKeysFlow.value.isNotEmpty()) {
                        dismissedChopokAlertKeysFlow.value = emptySet()
                    }
                    if (chopokLinkAlertFlow.value != null) {
                        chopokLinkAlertFlow.value = null
                    }
                    if (lastPublishedWearAlertKey != null) {
                        wearDataLayerBridge.updateSafetyAlert(null, false)
                        lastPublishedWearAlertKey = null
                    }
                    return@collect
                }

                val lat = snap.latestLatitude
                val lon = snap.latestLongitude
                if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) {
                    return@collect
                }

                val currentSide = ChopokLinkGuard.classifySide(lat, lon)
                if (chopokSessionHomeSide == null &&
                    (currentSide == ChopokSide.NORTH || currentSide == ChopokSide.SOUTH)
                ) {
                    chopokSessionHomeSide = currentSide
                }
                val homeSide = chopokSessionHomeSide
                if (homeSide == null || currentSide == ChopokSide.OUTSIDE_JASNA) {
                    if (chopokLinkAlertFlow.value != null) {
                        chopokLinkAlertFlow.value = null
                    }
                    if (lastPublishedWearAlertKey != null) {
                        wearDataLayerBridge.updateSafetyAlert(null, false)
                        lastPublishedWearAlertKey = null
                    }
                    return@collect
                }

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastChopokRemoteFetchMs >= CHOPOK_GUARD_REFRESH_INTERVAL_MS) {
                    lastChopokRemoteFetchMs = nowMs
                    launch {
                        runCatching {
                            resortLiveStatusRepository.get().getLiveStatus(
                                resortName = JASNA_CANONICAL_NAME,
                                latitude = lat,
                                longitude = lon,
                                forceRefresh = false,
                                publishToMapOverlay = false
                            )
                        }.onSuccess { cachedJasnaLiveSnapshot = it }

                        runCatching {
                            shmuWeatherRepository.get().getStationsForResort(
                                latitude = lat,
                                longitude = lon,
                                forceRefresh = false
                            ).getOrNull()
                        }.onSuccess { shmuSnap ->
                            val chopokReading = shmuSnap?.readings?.firstOrNull { it.stationId == CHOPOK_SHMU_STATION_ID }
                                ?: shmuSnap?.readings?.firstOrNull()
                            val wind = listOfNotNull(
                                chopokReading?.windGustMps,
                                chopokReading?.windSpeedMps
                            ).maxOrNull()
                            if (wind != null && wind.isFinite()) {
                                cachedChopokWindMps = wind
                            }
                        }
                    }
                }

                val localBratislavaMinutesOfDay = runCatching {
                    val zoned = ZonedDateTime.now(BRATISLAVA_ZONE)
                    zoned.hour * 60 + zoned.minute
                }.getOrNull()

                val rawAlert = ChopokLinkGuard.evaluate(
                    homeSide = homeSide,
                    currentLat = lat,
                    currentLon = lon,
                    snapshot = cachedJasnaLiveSnapshot ?: resortLiveStatusRepository.get().latestSnapshot.value,
                    chopokWindMps = cachedChopokWindMps,
                    localMinutesOfDay = localBratislavaMinutesOfDay
                )

                if (rawAlert == null || rawAlert.alertKey in dismissedKeys) {
                    if (chopokLinkAlertFlow.value != null) {
                        chopokLinkAlertFlow.value = null
                    }
                    if (lastPublishedWearAlertKey != null) {
                        wearDataLayerBridge.updateSafetyAlert(null, false)
                        lastPublishedWearAlertKey = null
                    }
                } else {
                    val alertUi = mapChopokAlertToUi(rawAlert, prefs.measurementSystem)
                    chopokLinkAlertFlow.value = alertUi
                    if (lastPublishedWearAlertKey != rawAlert.alertKey) {
                        val wearText = buildWearChopokAlertText(rawAlert, prefs.measurementSystem)
                            .asString(appContext)
                        wearDataLayerBridge.updateSafetyAlert(
                            alertText = wearText,
                            isCritical = rawAlert.severity == ChopokGuardSeverity.CRITICAL
                        )
                        lastPublishedWearAlertKey = rawAlert.alertKey
                    }
                }
            }
        }
    }

    private fun chopokSideLabel(side: ChopokSide): UiText = when (side) {
        ChopokSide.NORTH -> UiText.StringResource(R.string.chopok_side_north)
        ChopokSide.SOUTH -> UiText.StringResource(R.string.chopok_side_south)
        else -> UiText.StringResource(R.string.chopok_side_north)
    }

    private fun mapChopokAlertToUi(
        alert: ChopokLinkAlert,
        measurementSystem: MeasurementSystem
    ): ChopokLinkAlertUi {
        val isCritical = alert.severity == ChopokGuardSeverity.CRITICAL
        val title = UiText.StringResource(
            if (isCritical) R.string.chopok_guard_title_critical else R.string.chopok_guard_title_warning
        )
        val fromSide = chopokSideLabel(alert.currentSide)
        val toSide = chopokSideLabel(alert.homeSide)
        val body = when (alert.reason) {
            ChopokGuardReason.LINK_WIND_HOLD_OPPOSITE_SIDE -> UiText.StringResource(
                R.string.chopok_guard_reason_wind_hold,
                listOf(fromSide, toSide)
            )
            ChopokGuardReason.LINK_CLOSED_OPPOSITE_SIDE -> UiText.StringResource(
                R.string.chopok_guard_reason_closed,
                listOf(fromSide, toSide)
            )
            ChopokGuardReason.HIGH_WIND_OPPOSITE_SIDE -> {
                val windUi = UnitFormatter.formatLiveSpeed(
                    speedMps = alert.chopokWindMps ?: ChopokLinkGuard.WARNING_WIND_MPS,
                    preference = measurementSystem
                ).toUiText()
                UiText.StringResource(
                    R.string.chopok_guard_reason_high_wind,
                    listOf(windUi, fromSide, toSide)
                )
            }
            ChopokGuardReason.LAST_LIFT_APPROACHING_OPPOSITE_SIDE -> UiText.StringResource(
                R.string.chopok_guard_reason_last_lift,
                listOf(fromSide, toSide, (alert.minutesToLastLift ?: 0).coerceAtLeast(0))
            )
        }
        return ChopokLinkAlertUi(
            alertKey = alert.alertKey,
            isCritical = isCritical,
            title = title,
            body = body
        )
    }

    private fun buildWearChopokAlertText(
        alert: ChopokLinkAlert,
        measurementSystem: MeasurementSystem
    ): UiText {
        val fromSide = chopokSideLabel(alert.currentSide)
        val toSide = chopokSideLabel(alert.homeSide)
        return when (alert.reason) {
            ChopokGuardReason.LINK_WIND_HOLD_OPPOSITE_SIDE -> UiText.StringResource(
                R.string.chopok_guard_wear_wind_hold,
                listOf(fromSide, toSide)
            )
            ChopokGuardReason.LINK_CLOSED_OPPOSITE_SIDE -> UiText.StringResource(
                R.string.chopok_guard_wear_closed,
                listOf(fromSide, toSide)
            )
            ChopokGuardReason.HIGH_WIND_OPPOSITE_SIDE -> {
                val windUi = UnitFormatter.formatLiveSpeed(
                    speedMps = alert.chopokWindMps ?: ChopokLinkGuard.WARNING_WIND_MPS,
                    preference = measurementSystem
                ).toUiText()
                UiText.StringResource(
                    R.string.chopok_guard_wear_high_wind,
                    listOf(windUi, fromSide, toSide)
                )
            }
            ChopokGuardReason.LAST_LIFT_APPROACHING_OPPOSITE_SIDE -> UiText.StringResource(
                R.string.chopok_guard_wear_last_lift,
                listOf(fromSide, toSide, (alert.minutesToLastLift ?: 0).coerceAtLeast(0))
            )
        }
    }

    companion object {
        private val BRATISLAVA_ZONE: ZoneId = ZoneId.of("Europe/Bratislava")
        private const val CHOPOK_GUARD_REFRESH_INTERVAL_MS = 180_000L
        private const val CHOPOK_SHMU_STATION_ID = 11916
        private const val JASNA_CANONICAL_NAME = "Jasná Nízke Tatry"
        private const val LIVE_MAP_THROTTLE_MS = 1_500L
        private const val LIVE_MAP_MIN_DISPLACEMENT_METERS = 3.0
        private const val ENDURANCE_LIVE_MAP_THROTTLE_MS = 5_000L
        private const val ENDURANCE_LIVE_MAP_MIN_DISPLACEMENT_METERS = 10.0
        private const val HUD_PROFILE_REFRESH_THROTTLE_MS = 5_000L
        private const val DEFAULT_ALPINE_CENTER_LAT = 48.9432
        private const val DEFAULT_ALPINE_CENTER_LON = 19.5912
        private const val SLOPE_WEATHER_CACHE_TTL_MS = 10 * 60_000L
        private const val PREVIEW_FIX_CACHE_TTL_MS = 15 * 60_000L
        private const val SLOPE_WEATHER_MIN_MOVE_METERS = 2_000.0
        private const val SLOPE_WEATHER_HIGH_WIND_MPS = 12f
        private const val NEAREST_RESORT_MAX_DISTANCE_METERS = 250_000.0

        @Volatile
        private var cachedHasHardwareBarometer: Boolean? = null

        @Volatile
        private var cachedHistoricalMaxRunSpeedMps: Float = 0f

        @Volatile
        private var cachedPreviewLocationFix: RawLocationFix? = null

        @Volatile
        private var cachedSlopeWeatherSnapshot: PreStartSlopeWeatherSnapshot? = null

        @Volatile
        private var cachedNearestResortUi: PreStartNearestResortUi? = null

        @Volatile
        private var cachedNearestResortPresetId: String? = null

        @Volatile
        private var cachedNearestResortFetchedAtMs: Long = 0L

        internal fun formatLiveClock(elapsedMs: Long): String {
            val totalSec = (elapsedMs.coerceAtLeast(0L) / 1_000L).toInt()
            val hours = totalSec / 3_600
            val minutes = (totalSec % 3_600) / 60
            val seconds = totalSec % 60
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
