package app.pistelab.android.data.sensor

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import app.pistelab.android.R
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.health.HealthConnectManager
import app.pistelab.android.data.map.TerrariumDemElevationSampler
import app.pistelab.android.data.remote.SessionEnrichmentCoordinator
import app.pistelab.android.data.remote.SessionEnrichmentWorkScheduler
import app.pistelab.android.data.remote.group.HttpGroupLocationRepository
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.weather.OpenMeteoWeatherService
import app.pistelab.android.data.wear.WearDataLayerBridge
import app.pistelab.android.domain.wear.WearHeartRateSample
import app.pistelab.android.domain.wear.WearSyncCodec
import app.pistelab.android.widget.PisteLabWidgetProvider
import app.pistelab.android.widget.TrackingQuickSettingsTileService
import app.pistelab.android.domain.engine.ElevationFilter
import app.pistelab.android.domain.engine.EnduranceStatus
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.LiveCarDriveDetector
import app.pistelab.android.domain.engine.LiveCurrentRunStats
import app.pistelab.android.domain.engine.LiveCurrentRunTracker
import app.pistelab.android.domain.engine.LivePisteContext
import app.pistelab.android.domain.engine.LivePisteMatcher
import app.pistelab.android.domain.engine.MetricsCalculator
import app.pistelab.android.domain.engine.SegmentationEngine
import app.pistelab.android.domain.engine.TrimProcessor
import app.pistelab.android.domain.engine.TurnAnalyzer
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.GearRepository
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class RecordingLifecycleStatus {
    IDLE_READY,
    RECORDING,
    PAUSED,
    SAVING
}

enum class GpsSignalQuality {
    SEARCHING,
    POOR,
    GOOD,
    EXCELLENT,
    SIMULATED
}

data class CompletedRunSummary(
    val runNumber: Int,
    val distanceMeters: Double,
    val maxSpeedMps: Float,
    val verticalDropMeters: Double
)

data class UnfinishedSessionInfo(
    val session: SkiSession,
    val pointCount: Int,
    val firstPointEpochMs: Long,
    val lastPointEpochMs: Long
)

data class LiveTelemetrySnapshot(
    val status: RecordingLifecycleStatus = RecordingLifecycleStatus.IDLE_READY,
    val isSimulation: Boolean = false,
    val activeSessionId: String? = null,
    val sessionStartTimeEpochMs: Long? = null,
    val activeMode: SkiMode = SkiMode.ALPINE,
    val activeGearId: String? = null,
    val activityState: ActivityState = ActivityState.UNKNOWN,
    val gpsQuality: GpsSignalQuality = GpsSignalQuality.SEARCHING,
    val hasValidGpsFix: Boolean = false,
    val horizontalAccuracyMeters: Float? = null,
    val verticalAccuracyMeters: Float? = null,
    val latestPressureHpa: Float? = null,
    val lastFixEpochMs: Long? = null,
    val currentSpeedMps: Float = 0f,
    val maxSpeedMps: Float = 0f,
    val currentAltitudeMeters: Double? = null,
    val skiDistanceMeters: Double = 0.0,
    val totalDescentMeters: Double = 0.0,
    val totalAscentMeters: Double = 0.0,
    val accumulatedSkiDurationMs: Long = 0L,
    val accumulatedSkinningDurationMs: Long = 0L,
    val currentVerticalSpeedMps: Float = 0f,
    val currentSlopeDeg: Float = 0f,
    /** Wall-clock time when the current [activityState] began (drives the queue timer). */
    val activityStateSinceMs: Long? = null,
    val runCount: Int = 0,
    val lastCompletedRun: CompletedRunSummary? = null,
    val latestLatitude: Double? = null,
    val latestLongitude: Double? = null,
    val latestBearingDeg: Float? = null,
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val meanCn0DbHz: Float? = null,
    val isDualFrequencyL1L5: Boolean = false,
    val gnssConstellations: GnssConstellationCounts = GnssConstellationCounts(),
    val currentHeartRateBpm: Int? = null,
    val enduranceStatus: EnduranceStatus = EnduranceStatus(),
    val carDriveAlertStartTimestampMs: Long? = null,
    val livePisteContext: LivePisteContext? = null,
    val liveCurrentRunStats: LiveCurrentRunStats? = null,
    val pendingSnowTagSessionId: String? = null,
    val recentlySavedSessionId: String? = null
)

/**
 * Application-scoped telemetry coordinator shared between [TrackingForegroundService],
 * `LiveTrackingViewModel`, `SosViewModel`, and `SettingsViewModel`.
 */
@Singleton
class TrackingSessionController @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val locationDataSource: LocationDataSource,
    private val skiSessionRepository: SkiSessionRepository,
    private val gearRepository: GearRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val openMeteoWeatherService: OpenMeteoWeatherService,
    private val osmPisteMatchingService: OsmPisteMatchingService,
    private val terrariumDemSampler: TerrariumDemElevationSampler,
    private val sessionEnrichmentCoordinator: SessionEnrichmentCoordinator,
    private val sessionEnrichmentWorkScheduler: SessionEnrichmentWorkScheduler,
    private val enduranceMonitor: EnduranceMonitor,
    private val voiceAnnouncer: VoiceAnnouncer,
    private val groupLocationRepository: HttpGroupLocationRepository,
    private val healthConnectManager: HealthConnectManager,
    private val wearDataLayerBridge: WearDataLayerBridge,
    private val autoBackupWorkScheduler: AutoBackupWorkScheduler
) {

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedDefaultSkiMode: SkiMode? = null

    init {
        backgroundScope.launch {
            runCatching {
                userPreferencesRepository.userPreferences
                    .map { it.defaultSkiMode }
                    .distinctUntilChanged()
                    .collect { mode ->
                        cachedDefaultSkiMode = mode
                    }
            }
        }
    }

    fun cachedDefaultSkiModeOrNull(): SkiMode? = cachedDefaultSkiMode

    private val _snapshot = MutableStateFlow(LiveTelemetrySnapshot())
    val snapshot: StateFlow<LiveTelemetrySnapshot> = _snapshot.asStateFlow()

    private val _pendingUnfinishedSession = MutableStateFlow<UnfinishedSessionInfo?>(null)
    val pendingUnfinishedSession: StateFlow<UnfinishedSessionInfo?> = _pendingUnfinishedSession.asStateFlow()

    // Strict O(1) live track point ring/buffer: avoids O(N) list copies on every 1 Hz GPS tick.
    private val livePointsBuffer = ArrayList<TrackPoint>(2048)
    private val _liveTrackVersion = MutableStateFlow(0)
    val liveTrackVersion: StateFlow<Int> = _liveTrackVersion.asStateFlow()
    private val _latestLiveTrackPoint = MutableStateFlow<TrackPoint?>(null)
    val latestLiveTrackPoint: StateFlow<TrackPoint?> = _latestLiveTrackPoint.asStateFlow()

    // Batched Room DB writer buffer (flushed every 20 points or 15 seconds, plus lifecycle events)
    private val pendingDbMutex = Mutex()
    private val pendingDbPointsBuffer = ArrayList<TrackPoint>(32)
    @Volatile
    private var lastDbFlushMonotonicMs: Long = 0L

    private val _samplingMode = MutableStateFlow(LocationSamplingMode.SKIING)
    val samplingMode: StateFlow<LocationSamplingMode> = _samplingMode.asStateFlow()

    /**
     * Emits `true` while a real session is actively recording (not paused/idle).
     */
    val isRecordingActive = _snapshot
        .map { snap ->
            snap.status == RecordingLifecycleStatus.RECORDING && !snap.isSimulation
        }
        .distinctUntilChanged()

    /**
     * Emits `true` when the barometer should sample (paused during `LONG_IDLE` in Endurance mode
     * to save battery while keeping 100% accuracy during active skiing and lift rides).
     */
    val isBarometerActive = kotlinx.coroutines.flow.combine(
        isRecordingActive,
        _samplingMode,
        enduranceMonitor.status
    ) { recording, mode, endurance ->
        recording && !(endurance.isActive && mode == LocationSamplingMode.LONG_IDLE)
    }.distinctUntilChanged()

    /**
     * Emits `true` exclusively while a real (non-simulated) session is actively recording in the
     * `SKIING` state and NOT in Endurance Mode (which falls back automatically to GPS turn analysis).
     */
    val isRealSkiingActive = kotlinx.coroutines.flow.combine(
        _snapshot,
        enduranceMonitor.status
    ) { snap, endurance ->
        snap.status == RecordingLifecycleStatus.RECORDING &&
            !snap.isSimulation &&
            snap.activityState == ActivityState.SKIING &&
            !endurance.isActive
    }.distinctUntilChanged()

    private val elevationFilter = ElevationFilter()
    private val segmentationEngine = SegmentationEngine()
    private val metricsCalculator = MetricsCalculator()
    private val trimProcessor = TrimProcessor(
        segmentationEngine = segmentationEngine,
        metricsCalculator = metricsCalculator
    )
    private val turnAnalyzer = TurnAnalyzer()
    private val turnAnalyzerLock = Any()
    private val liveCarDriveDetector = LiveCarDriveDetector()
    private val carDriveDetectorLock = Any()
    private val livePisteMatcher = LivePisteMatcher()
    private val livePisteMatcherLock = Any()
    private val liveCurrentRunTracker = LiveCurrentRunTracker()
    private val liveCurrentRunLock = Any()
    @Volatile
    private var lastLiveOsmLoadLat: Double? = null
    @Volatile
    private var lastLiveOsmLoadLon: Double? = null
    @Volatile
    private var lastLiveOsmAttemptMonoMs: Long = 0L
    @Volatile
    private var liveOsmHasDataset: Boolean = false
    private var liveOsmLoadJob: Job? = null
    @Volatile
    private var liveCarDriveProtectionEnabled: Boolean = true
    private val finalizeMutex = Mutex()

    @Volatile
    private var lastRawSampleWallClockMs: Long = 0L

    @Volatile
    private var lastGroupPublishMonotonicMs: Long = 0L

    @Volatile
    private var latestBleHeartRateBpm: Int? = null

    @Volatile
    private var latestWatchHeartRateBpm: Int? = null

    @Volatile
    private var latestWatchHeartRateEpochMs: Long = 0L

    private var activeSession: SkiSession? = null
    private var previousAcceptedPoint: TrackPoint? = null
    private var idleEnteredAtSampleEpochMs: Long? = null
    private var lastDisplayState: ActivityState = ActivityState.UNKNOWN

    @Volatile
    private var latestAcceptedBearingDeg: Float = 0f

    // Live 3-second rolling window for smoothed live max speed
    private val liveSpeedWindow = ArrayDeque<TrackPoint>()

    // Live Peak-to-Trough directional hysteresis trackers (eliminates 1 Hz altitude noise on live HUD)
    private var liveSkiDescentTracker = MetricsCalculator.DirectionalHysteresisTracker(
        MetricsCalculator.HYSTERESIS_BARO_METERS
    )
    private var liveClimbTracker = MetricsCalculator.DirectionalHysteresisTracker(
        MetricsCalculator.HYSTERESIS_BARO_METERS
    )
    private var liveHysteresisUsesBaro: Boolean? = null

    // Known lift base coordinates for real-time QUEUE hints
    private val knownLiftBaseCoordinates = ArrayList<Pair<Double, Double>>()
    private val recentIdleWindow = ArrayDeque<TrackPoint>()
    private var lastEngineState: ActivityState = ActivityState.UNKNOWN

    // Active candidate ski run tracker for real-time notification & TTS run-complete trigger
    private var inCandidateSkiRun: Boolean = false
    private var candidateRunStartAlt: Double = 0.0
    private var candidateRunMinAlt: Double = 0.0
    private var candidateRunDistance3dMeters: Double = 0.0
    private var candidateRunMaxSpeedMps: Float = 0f
    private var candidateRunExitedAtEpochMs: Long? = null

    fun hasLocationPermission(): Boolean = locationDataSource.hasLocationPermission()

    fun hasFineLocationPermission(): Boolean = locationDataSource.hasFineLocationPermission()

    /**
     * Thread-safe on-demand snapshot of accumulated live [TrackPoint]s. Invoked only by
     * `LiveTrackingViewModel` while the UI screen is `RESUMED` and throttled, keeping the
     * background 1 Hz sensor loop 100% free of `O(N)` list allocations.
     */
    fun snapshotLiveTrackPoints(): List<TrackPoint> = synchronized(livePointsBuffer) {
        if (livePointsBuffer.isEmpty()) emptyList() else ArrayList(livePointsBuffer)
    }

    /**
     * Immediately flushes any buffered 1 Hz [TrackPoint]s to Room DB in a single `@Transaction`.
     */
    suspend fun flushPendingTrackPoints() {
        val batchToWrite: List<TrackPoint> = pendingDbMutex.withLock {
            if (pendingDbPointsBuffer.isEmpty()) {
                lastDbFlushMonotonicMs = nowMonotonicMs()
                return
            }
            ArrayList(pendingDbPointsBuffer).also {
                pendingDbPointsBuffer.clear()
                lastDbFlushMonotonicMs = nowMonotonicMs()
            }
        }
        runCatching {
            skiSessionRepository.insertTrackPoints(batchToWrite)
        }
    }

    fun flushPendingTrackPointsAsync() {
        backgroundScope.launch {
            flushPendingTrackPoints()
        }
    }

    /**
     * Detects any unfinished `isRecording = true` session left behind if Android killed the
     * process in freezing conditions. Exposes it via [pendingUnfinishedSession] so
     * `LiveTrackingScreen` can offer **Resume recording** or **Finish & Save**.
     */
    fun detectInterruptedSessionOnStartup() {
        backgroundScope.launch {
            repeat(MAX_ORPHAN_RECOVERY_BATCH) {
                if (activeSession != null || _snapshot.value.status != RecordingLifecycleStatus.IDLE_READY) {
                    return@launch
                }
                val orphaned = runCatching { skiSessionRepository.getActiveRecordingSession() }.getOrNull()
                    ?: return@launch
                if (activeSession != null) return@launch

                val points = runCatching { skiSessionRepository.getTrackPoints(orphaned.id) }
                    .getOrDefault(emptyList())
                if (points.size < 2) {
                    runCatching { skiSessionRepository.deleteSession(orphaned.id) }
                    return@repeat
                }

                _pendingUnfinishedSession.value = UnfinishedSessionInfo(
                    session = orphaned,
                    pointCount = points.size,
                    firstPointEpochMs = points.first().timestampEpochMs,
                    lastPointEpochMs = points.last().timestampEpochMs
                )
                return@launch
            }
        }
    }

    fun resumeUnfinishedSessionService(sessionId: String): Boolean {
        if (!locationDataSource.hasFineLocationPermission()) {
            return false
        }
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_RESUME_RECOVERED
            putExtra(TrackingForegroundService.EXTRA_SESSION_ID, sessionId)
        }
        ContextCompat.startForegroundService(appContext, intent)
        return true
    }

    fun finalizeUnfinishedSession(
        sessionId: String,
        onCompleted: (String?) -> Unit = {}
    ) {
        backgroundScope.launch {
            val savedId = finalizeMutex.withLock {
                val target = runCatching { skiSessionRepository.getSessionById(sessionId) }.getOrNull()
                _pendingUnfinishedSession.value = null
                if (target == null) return@withLock null

                val points = runCatching { skiSessionRepository.getTrackPoints(target.id) }
                    .getOrDefault(emptyList())
                if (points.size < 2) {
                    runCatching { skiSessionRepository.deleteSession(target.id) }
                    return@withLock null
                }

                _snapshot.update { it.copy(status = RecordingLifecycleStatus.SAVING) }
                try {
                    val closed = target.copy(
                        endTimeEpochMs = points.last().timestampEpochMs,
                        isRecording = false
                    )
                    val demLookup = runCatching {
                        terrariumDemSampler.prepareLookupForPoints(points)
                    }.getOrNull()
                    val processed = withContext(Dispatchers.Default) {
                        trimProcessor.processSession(
                            session = closed,
                            originalPoints = points,
                            recomputeElevationFusion = true,
                            demLookup = demLookup
                        )
                    }
                    skiSessionRepository.saveRecalculatedSession(
                        session = processed.session,
                        updatedPoints = processed.smoothedAllPoints,
                        segments = processed.segments
                    )
                    autoBackupWorkScheduler.markDataDirtyAndSchedule()
                    launchWeatherAndOsmEnrichment(
                        sessionId = processed.session.id,
                        classifiedPoints = processed.classifiedPoints,
                        hasBarometerSamples = points.any { it.pressureHpa != null }
                    )
                    // Clean up any older leftover orphans silently in background if present
                    closeRemainingStaleOrphansSilently(excludingSessionId = processed.session.id)
                    processed.session.id
                } finally {
                    _snapshot.value = LiveTelemetrySnapshot(
                        status = RecordingLifecycleStatus.IDLE_READY
                    )
                }
            }
            onCompleted(savedId)
        }
    }

    private suspend fun closeRemainingStaleOrphansSilently(excludingSessionId: String) {
        repeat(MAX_ORPHAN_RECOVERY_BATCH) {
            val stale = runCatching { skiSessionRepository.getActiveRecordingSession() }.getOrNull()
                ?: return
            if (stale.id == excludingSessionId || activeSession?.id == stale.id) return
            val pts = runCatching { skiSessionRepository.getTrackPoints(stale.id) }.getOrDefault(emptyList())
            if (pts.size < 2) {
                runCatching { skiSessionRepository.deleteSession(stale.id) }
            } else {
                runCatching {
                    val closed = stale.copy(endTimeEpochMs = pts.last().timestampEpochMs, isRecording = false)
                    val proc = withContext(Dispatchers.Default) {
                        trimProcessor.processSession(closed, pts, recomputeElevationFusion = true)
                    }
                    skiSessionRepository.saveRecalculatedSession(proc.session, proc.smoothedAllPoints, proc.segments)
                }
            }
        }
    }

    fun startTrackingService(
        simulation: Boolean = false,
        mode: SkiMode? = null,
        gearId: String? = null
    ): Boolean {
        val hasRequiredPermission = if (simulation) {
            locationDataSource.hasLocationPermission()
        } else {
            locationDataSource.hasFineLocationPermission()
        }
        if (!hasRequiredPermission) {
            return false
        }
        val resolvedMode = mode ?: cachedDefaultSkiMode
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = if (simulation) {
                TrackingForegroundService.ACTION_START_SIMULATION
            } else {
                TrackingForegroundService.ACTION_START_REAL
            }
            if (resolvedMode != null) {
                putExtra(TrackingForegroundService.EXTRA_SKI_MODE, resolvedMode.dbValue)
            }
            if (!gearId.isNullOrBlank()) {
                putExtra(TrackingForegroundService.EXTRA_GEAR_ID, gearId)
            }
        }
        ContextCompat.startForegroundService(appContext, intent)
        return true
    }

    /**
     * Toggles between [RecordingLifecycleStatus.RECORDING] and [RecordingLifecycleStatus.PAUSED]
     * (used by hardware volume key double-press in pocket). Returns `true` when toggled.
     */
    fun togglePauseResume(): Boolean {
        return when (_snapshot.value.status) {
            RecordingLifecycleStatus.RECORDING -> {
                pauseTrackingService()
                true
            }
            RecordingLifecycleStatus.PAUSED -> {
                resumeTrackingService()
                true
            }
            else -> false
        }
    }

    fun pauseTrackingService() {
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_PAUSE
        }
        appContext.startService(intent)
    }

    fun resumeTrackingService() {
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_RESUME
        }
        appContext.startService(intent)
    }

    fun stopTrackingService() {
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_STOP
        }
        appContext.startService(intent)
    }

    fun stopAndTrimCarDriveTrackingService(trimEndTimestampMs: Long) {
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_STOP_AND_TRIM_CAR_DRIVE
            putExtra(TrackingForegroundService.EXTRA_CAR_DRIVE_START_MS, trimEndTimestampMs)
        }
        appContext.startService(intent)
    }

    fun dismissCarDriveAlertKeepRecording() {
        dismissCarDriveAlertAndKeepRecording()
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_KEEP_RECORDING_CAR_DRIVE
        }
        runCatching { appContext.startService(intent) }
    }

    internal fun setLiveCarDriveProtectionEnabled(enabled: Boolean) {
        liveCarDriveProtectionEnabled = enabled
        if (!enabled) {
            synchronized(carDriveDetectorLock) {
                liveCarDriveDetector.reset()
            }
            if (_snapshot.value.carDriveAlertStartTimestampMs != null) {
                _snapshot.update { it.copy(carDriveAlertStartTimestampMs = null) }
            }
        }
    }

    internal fun dismissCarDriveAlertAndKeepRecording(nowEpochMs: Long = System.currentTimeMillis()) {
        synchronized(carDriveDetectorLock) {
            liveCarDriveDetector.suppressForCooldown(nowEpochMs)
        }
        _snapshot.update { it.copy(carDriveAlertStartTimestampMs = null) }
    }

    fun selectPostSessionSnowCondition(snowCondition: SnowCondition?) {
        val targetSessionId = _snapshot.value.pendingSnowTagSessionId
        _snapshot.update {
            it.copy(
                pendingSnowTagSessionId = null,
                recentlySavedSessionId = targetSessionId
            )
        }
        if (targetSessionId != null && snowCondition != null) {
            backgroundScope.launch {
                skiSessionRepository.updateSnowCondition(targetSessionId, snowCondition)
            }
        }
    }

    fun dismissSnowConditionPrompt() {
        val targetSessionId = _snapshot.value.pendingSnowTagSessionId
        _snapshot.update {
            it.copy(
                pendingSnowTagSessionId = null,
                recentlySavedSessionId = targetSessionId ?: it.recentlySavedSessionId
            )
        }
    }

    fun dismissRecentlySavedSessionBanner() {
        _snapshot.update { it.copy(recentlySavedSessionId = null) }
    }

    internal suspend fun initializeNewSession(
        isSimulation: Boolean,
        mode: SkiMode? = null,
        gearId: String? = null
    ): SkiSession {
        resetPipelineState()
        val now = System.currentTimeMillis()
        val sessionId = UUID.randomUUID().toString()
        val resolvedMode = mode ?: runCatching {
            userPreferencesRepository.userPreferences.first().defaultSkiMode
        }.getOrDefault(SkiMode.ALPINE)
        cachedDefaultSkiMode = resolvedMode
        val localizedCtx = localizedAppContext()
        val defaultTitle = if (isSimulation) {
            localizedCtx.getString(R.string.tracking_simulated_session_title)
        } else {
            localizedCtx.getString(R.string.tracking_default_session_title)
        }
        val resolvedGearId = gearId?.takeIf { it.isNotBlank() }
            ?: runCatching {
                gearRepository.getGearList().firstOrNull { it.isDefault }?.id
            }.getOrNull()

        val session = SkiSession(
            id = sessionId,
            title = defaultTitle,
            resortName = if (isSimulation) "Jasná" else null,
            mode = resolvedMode,
            startTimeEpochMs = now,
            endTimeEpochMs = null,
            isRecording = true,
            gearId = resolvedGearId
        )
        skiSessionRepository.upsertSession(session)
        activeSession = session
        _samplingMode.value = LocationSamplingMode.SKIING

        _snapshot.update { prev ->
            LiveTelemetrySnapshot(
                status = RecordingLifecycleStatus.RECORDING,
                isSimulation = isSimulation,
                activeSessionId = sessionId,
                sessionStartTimeEpochMs = now,
                activeMode = resolvedMode,
                activeGearId = resolvedGearId,
                activityState = ActivityState.UNKNOWN,
                gpsQuality = if (isSimulation) {
                    GpsSignalQuality.SIMULATED
                } else {
                    GpsSignalQuality.SEARCHING
                },
                pendingSnowTagSessionId = prev.pendingSnowTagSessionId
            )
        }
        notifyExternalSurfaces()
        return session
    }

    internal suspend fun attachAndResumeExistingSession(sessionId: String): SkiSession? {
        val existing = runCatching { skiSessionRepository.getSessionById(sessionId) }.getOrNull()
            ?: return null
        val storedPoints = runCatching { skiSessionRepository.getTrackPoints(sessionId) }
            .getOrDefault(emptyList())

        resetPipelineState()
        _pendingUnfinishedSession.value = null

        val reopened = existing.copy(
            isRecording = true,
            endTimeEpochMs = null
        )
        skiSessionRepository.upsertSession(reopened)
        activeSession = reopened
        lastDbFlushMonotonicMs = nowMonotonicMs()
        _samplingMode.value = LocationSamplingMode.SKIING

        val interimProcessed = if (storedPoints.size >= 2) {
            withContext(Dispatchers.Default) {
                trimProcessor.processSession(
                    session = reopened,
                    originalPoints = storedPoints,
                    recomputeElevationFusion = false
                )
            }
        } else {
            null
        }

        val lastPt = storedPoints.lastOrNull()
        if (storedPoints.isNotEmpty()) {
            synchronized(livePointsBuffer) {
                livePointsBuffer.clear()
                livePointsBuffer.addAll(storedPoints)
            }
            _latestLiveTrackPoint.value = lastPt
            _liveTrackVersion.update { it + 1 }
        }

        val validSkiSegments = interimProcessed?.segments
            ?.filter { it.type == SegmentType.SKIING && it.runNumber != null }
            .orEmpty()
        val lastSkiSeg = validSkiSegments.lastOrNull()
        val restoredBestSpeed = validSkiSegments.maxOfOrNull { it.maxSpeedMps } ?: 0f
        val restoredBestVertical = validSkiSegments.maxOfOrNull { it.elevationLossMeters } ?: 0.0
        synchronized(liveCurrentRunLock) {
            liveCurrentRunTracker.seedSessionBests(
                bestMaxSpeedMps = restoredBestSpeed,
                bestVerticalDropMeters = restoredBestVertical
            )
        }
        if (lastPt != null) {
            triggerLiveOsmLoadIfNeeded(lastPt.latitude, lastPt.longitude)
        }
        val restoredLastRun = lastSkiSeg?.let { seg ->
            CompletedRunSummary(
                runNumber = seg.runNumber ?: 1,
                distanceMeters = seg.distanceMeters,
                maxSpeedMps = seg.maxSpeedMps,
                verticalDropMeters = seg.elevationLossMeters
            )
        }

        // Leave previousAcceptedPoint = null so the first fresh GPS fix after crash recovery does
        // not integrate distance or speed across the crash downtime gap.
        previousAcceptedPoint = null

        val restoredSession = interimProcessed?.session
        _snapshot.update { prev ->
            LiveTelemetrySnapshot(
                status = RecordingLifecycleStatus.RECORDING,
                isSimulation = false,
                activeSessionId = reopened.id,
                sessionStartTimeEpochMs = reopened.startTimeEpochMs,
                activeMode = reopened.mode,
                activeGearId = reopened.gearId,
                activityState = ActivityState.IDLE,
                gpsQuality = GpsSignalQuality.SEARCHING,
                hasValidGpsFix = lastPt != null,
                horizontalAccuracyMeters = lastPt?.horizontalAccuracyMeters,
                currentSpeedMps = 0f,
                maxSpeedMps = restoredSession?.maxSpeedMps ?: 0f,
                currentAltitudeMeters = lastPt?.fusedAltitudeMeters,
                skiDistanceMeters = restoredSession?.skiDistanceMeters ?: 0.0,
                totalDescentMeters = restoredSession?.totalDescentMeters ?: 0.0,
                totalAscentMeters = restoredSession?.totalAscentMeters ?: 0.0,
                accumulatedSkiDurationMs = restoredSession?.skiDurationMs ?: 0L,
                runCount = restoredSession?.runCount ?: 0,
                lastCompletedRun = restoredLastRun,
                latestLatitude = lastPt?.latitude,
                latestLongitude = lastPt?.longitude,
                latestBearingDeg = lastPt?.bearingDeg,
                pendingSnowTagSessionId = prev.pendingSnowTagSessionId
            )
        }
        backgroundScope.launch {
            closeRemainingStaleOrphansSilently(excludingSessionId = reopened.id)
        }
        notifyExternalSurfaces()
        return reopened
    }

    internal fun markPaused() {
        if (_snapshot.value.status != RecordingLifecycleStatus.RECORDING) return
        synchronized(turnAnalyzerLock) {
            turnAnalyzer.flushPendingTurn()
        }
        flushPendingTrackPointsAsync()
        _samplingMode.value = LocationSamplingMode.PAUSED
        _snapshot.update {
            it.copy(
                status = RecordingLifecycleStatus.PAUSED,
                currentSpeedMps = 0f,
                currentVerticalSpeedMps = 0f
            )
        }
        notifyExternalSurfaces()
    }

    internal fun markResumed() {
        if (_snapshot.value.status != RecordingLifecycleStatus.PAUSED) return
        previousAcceptedPoint = null
        idleEnteredAtSampleEpochMs = null
        lastRawSampleWallClockMs = System.currentTimeMillis()
        _samplingMode.value = LocationSamplingMode.SKIING
        _snapshot.update {
            it.copy(status = RecordingLifecycleStatus.RECORDING)
        }
        notifyExternalSurfaces()
    }

    internal fun checkGpsStaleness(nowWallClockMs: Long = System.currentTimeMillis()) {
        val snap = _snapshot.value
        if (snap.status != RecordingLifecycleStatus.RECORDING || snap.isSimulation) return
        val lastMs = lastRawSampleWallClockMs
        if (lastMs <= 0L) return
        if (nowWallClockMs - lastMs > GPS_STALE_TIMEOUT_MS &&
            (snap.gpsQuality != GpsSignalQuality.SEARCHING || snap.currentSpeedMps > 0f)
        ) {
            _snapshot.update {
                it.copy(
                    gpsQuality = GpsSignalQuality.SEARCHING,
                    currentSpeedMps = 0f,
                    currentVerticalSpeedMps = 0f
                )
            }
        }
    }

    internal fun onIncomingImuFrame(frame: RawImuFrame) {
        val snap = _snapshot.value
        if (snap.status != RecordingLifecycleStatus.RECORDING ||
            snap.activityState != ActivityState.SKIING
        ) {
            return
        }
        synchronized(turnAnalyzerLock) {
            turnAnalyzer.processSample(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = frame.timestampEpochMs,
                    linearAccelX = frame.linearAccelX,
                    linearAccelY = frame.linearAccelY,
                    linearAccelZ = frame.linearAccelZ,
                    quatX = frame.quatX,
                    quatY = frame.quatY,
                    quatZ = frame.quatZ,
                    quatW = frame.quatW,
                    bearingDeg = latestAcceptedBearingDeg
                )
            )
        }
    }

    internal fun onGnssStatusUpdate(gnss: GnssStatusSnapshot) {
        _snapshot.update {
            it.copy(
                satellitesUsed = gnss.satellitesUsed,
                satellitesVisible = gnss.satellitesVisible,
                meanCn0DbHz = gnss.meanCn0DbHz,
                isDualFrequencyL1L5 = gnss.isDualFrequencyL1L5,
                gnssConstellations = gnss.constellations
            )
        }
    }

    internal fun onHeartRateUpdate(bpm: Int?) {
        latestBleHeartRateBpm = bpm
        _snapshot.update { it.copy(currentHeartRateBpm = resolveEffectiveHeartRateBpm(bpm)) }
    }

    fun onWatchHeartRateSample(sample: WearHeartRateSample) {
        if (!WearSyncCodec.isValidHeartRateBpm(sample.bpm)) return
        latestWatchHeartRateBpm = sample.bpm
        latestWatchHeartRateEpochMs = System.currentTimeMillis()
        _snapshot.update { it.copy(currentHeartRateBpm = resolveEffectiveHeartRateBpm()) }
        val currentSnap = _snapshot.value
        wearDataLayerBridge.publishTelemetryIfNeeded(
            snapshot = currentSnap,
            currentPisteLabel = currentSnap.livePisteContext?.displayLabel?.takeIf { it.isNotBlank() }
        )
    }

    fun requestWearSync() {
        val currentSnap = _snapshot.value
        wearDataLayerBridge.publishTelemetryIfNeeded(
            snapshot = currentSnap,
            currentPisteLabel = currentSnap.livePisteContext?.displayLabel?.takeIf { it.isNotBlank() },
            force = true
        )
    }

    private fun resolveEffectiveHeartRateBpm(
        explicitBleBpm: Int? = latestBleHeartRateBpm,
        nowMs: Long = System.currentTimeMillis()
    ): Int? {
        if (explicitBleBpm != null) return explicitBleBpm
        val watchBpm = latestWatchHeartRateBpm ?: return null
        return if (nowMs - latestWatchHeartRateEpochMs <= WATCH_HR_STALENESS_MS) {
            watchBpm
        } else {
            null
        }
    }

    internal fun onEnduranceStatusUpdate(status: EnduranceStatus) {
        _snapshot.update { it.copy(enduranceStatus = status) }
    }

    internal suspend fun onIncomingRawSample(
        timestampEpochMs: Long,
        latitude: Double,
        longitude: Double,
        gpsAltitudeMeters: Double,
        horizontalAccuracyMeters: Float,
        speedMps: Float,
        bearingDeg: Float,
        pressureHpa: Float?,
        isSimulation: Boolean,
        simulatedImuSamples: List<TurnAnalyzer.ImuSample> = emptyList(),
        hasGpsAltitude: Boolean = true,
        hasDopplerSpeed: Boolean = false,
        speedAccuracyMps: Float? = null,
        verticalAccuracyMeters: Float? = null,
        elapsedRealtimeNanos: Long? = null,
        heartRateBpm: Int? = null,
        accelMagnitudeVarianceMps4: Float? = null
    ) {
        val currentSession = activeSession ?: return
        if (_snapshot.value.status != RecordingLifecycleStatus.RECORDING) return
        lastRawSampleWallClockMs = System.currentTimeMillis()

        val effectiveHeartRateBpm = resolveEffectiveHeartRateBpm(heartRateBpm ?: latestBleHeartRateBpm)
        val rawPoint = TrackPoint(
            sessionId = currentSession.id,
            timestampEpochMs = timestampEpochMs,
            latitude = latitude,
            longitude = longitude,
            gpsAltitudeMeters = gpsAltitudeMeters,
            fusedAltitudeMeters = gpsAltitudeMeters,
            horizontalAccuracyMeters = horizontalAccuracyMeters,
            speedMps = speedMps,
            bearingDeg = bearingDeg,
            pressureHpa = pressureHpa,
            verticalSpeedMps = 0f,
            slopeDeg = 0f,
            heartRateBpm = effectiveHeartRateBpm,
            speedAccuracyMps = speedAccuracyMps,
            verticalAccuracyMeters = verticalAccuracyMeters,
            hasDopplerSpeed = hasDopplerSpeed,
            elapsedRealtimeNanos = elapsedRealtimeNanos
        )

        val gpsQuality = if (isSimulation) {
            GpsSignalQuality.SIMULATED
        } else {
            classifyGpsQuality(horizontalAccuracyMeters)
        }

        val filtered = elevationFilter.process(
            rawPoint = rawPoint,
            hasValidGpsAltitude = hasGpsAltitude,
            accelMagnitudeVarianceMps4 = accelMagnitudeVarianceMps4
        )
        if (filtered == null) {
            _snapshot.update {
                it.copy(
                    gpsQuality = gpsQuality,
                    horizontalAccuracyMeters = horizontalAccuracyMeters,
                    verticalAccuracyMeters = verticalAccuracyMeters,
                    latestPressureHpa = pressureHpa ?: it.latestPressureHpa,
                    lastFixEpochMs = timestampEpochMs,
                    latestLatitude = latitude,
                    latestLongitude = longitude
                )
            }
            return
        }

        val engineState = segmentationEngine.processRealTimePoint(
            point = filtered,
            mode = currentSession.mode
        )
        val displayState = refineLiveDisplayState(filtered, engineState, currentSession.mode)

        // Remember lift boarding coordinates when transitioning into LIFT
        if (engineState == ActivityState.LIFT && lastEngineState != ActivityState.LIFT) {
            rememberLiftStartCoordinate(filtered.latitude, filtered.longitude)
        }
        lastEngineState = engineState

        // Update adaptive GPS sampling mode (1s SKIING, 2s LIFT/QUEUE, 5s IDLE > 2 min; instant wake on motion)
        updateAdaptiveSamplingMode(
            displayState = displayState,
            sampleEpochMs = filtered.timestampEpochMs,
            currentSpeedMps = filtered.speedMps
        )

        latestAcceptedBearingDeg = filtered.bearingDeg

        val drainedPeakLateralG = synchronized(turnAnalyzerLock) {
            if (displayState == ActivityState.SKIING) {
                val horizApprox = kotlin.math.sqrt(
                    (filtered.speedMps * filtered.speedMps -
                        filtered.verticalSpeedMps * filtered.verticalSpeedMps)
                        .coerceAtLeast(0f)
                )
                turnAnalyzer.updateGnssKinematics(
                    timestampEpochMs = filtered.timestampEpochMs,
                    horizontalSpeedMps = horizApprox,
                    bearingDeg = filtered.bearingDeg,
                    speed3dMps = filtered.speedMps
                )
            }
            if (isSimulation && displayState == ActivityState.SKIING && simulatedImuSamples.isNotEmpty()) {
                for (imuSample in simulatedImuSamples) {
                    turnAnalyzer.processSample(imuSample)
                }
            } else if (lastDisplayState == ActivityState.SKIING && displayState != ActivityState.SKIING) {
                turnAnalyzer.flushPendingTurn()
            }
            turnAnalyzer.consumeWindowPeakLateralG()
        }
        val previousDisplayState = lastDisplayState
        lastDisplayState = displayState
        val persistedLateralG = if (displayState == ActivityState.SKIING) {
            drainedPeakLateralG
        } else {
            null
        }

        val persistedPoint = filtered.copy(
            rawState = displayState,
            lateralG = persistedLateralG
        )
        enqueueTrackPointForBatchedDbWrite(persistedPoint)
        synchronized(livePointsBuffer) {
            livePointsBuffer.add(persistedPoint)
        }
        _latestLiveTrackPoint.value = persistedPoint
        _liveTrackVersion.update { it + 1 }

        // Incremental live metrics (smoothed ENU 3D distance + Peak-to-Trough directional hysteresis)
        val hasBaroNow = persistedPoint.pressureHpa != null && persistedPoint.pressureHpa > 10f
        if (liveHysteresisUsesBaro == null) {
            liveHysteresisUsesBaro = hasBaroNow
            val threshold = if (hasBaroNow) {
                MetricsCalculator.HYSTERESIS_BARO_METERS
            } else {
                MetricsCalculator.HYSTERESIS_GPS_ONLY_METERS
            }
            liveSkiDescentTracker = MetricsCalculator.DirectionalHysteresisTracker(threshold)
            liveClimbTracker = MetricsCalculator.DirectionalHysteresisTracker(threshold)
        }

        val prev = previousAcceptedPoint
        var step3dMeters = 0.0
        var stepDescentMeters = 0.0
        var stepAscentMeters = 0.0
        var stepSkiDurationMs = 0L
        var stepSkinningDurationMs = 0L
        if (prev != null) {
            val dtMs = (persistedPoint.deltaTimeSecondsFrom(prev) * 1_000.0)
                .toLong()
                .coerceIn(0L, 15_000L)
            val isEnduranceClimb = currentSession.mode.isContinuousEndurance &&
                displayState == ActivityState.SKINNING
            if (displayState == ActivityState.SKIING || isEnduranceClimb) {
                val horiz = if (prev.smoothedEastMeters != null && prev.smoothedNorthMeters != null &&
                    persistedPoint.smoothedEastMeters != null && persistedPoint.smoothedNorthMeters != null
                ) {
                    kotlin.math.hypot(
                        persistedPoint.smoothedEastMeters - prev.smoothedEastMeters,
                        persistedPoint.smoothedNorthMeters - prev.smoothedNorthMeters
                    )
                } else {
                    GeoMath.haversineDistanceMeters(
                        prev.latitude,
                        prev.longitude,
                        persistedPoint.latitude,
                        persistedPoint.longitude
                    )
                }
                step3dMeters = GeoMath.clampedDistance3dMeters(
                    horiz,
                    prev.fusedAltitudeMeters,
                    persistedPoint.fusedAltitudeMeters
                )
                stepSkiDurationMs = dtMs
            }

            if (displayState == ActivityState.SKIING) {
                if (previousDisplayState != ActivityState.SKIING) {
                    liveSkiDescentTracker.reset()
                    liveSkiDescentTracker.update(prev.fusedAltitudeMeters)
                }
                val (dGain, dLoss) = liveSkiDescentTracker.update(persistedPoint.fusedAltitudeMeters)
                stepDescentMeters = dLoss
                if (currentSession.mode.hasHumanPoweredAscent) {
                    stepAscentMeters = dGain
                }
            } else if (displayState == ActivityState.SKINNING || displayState == ActivityState.LIFT) {
                if (previousDisplayState != ActivityState.SKINNING && previousDisplayState != ActivityState.LIFT) {
                    liveClimbTracker.reset()
                    liveClimbTracker.update(prev.fusedAltitudeMeters)
                }
                val (dGain, dLoss) = liveClimbTracker.update(persistedPoint.fusedAltitudeMeters)
                stepAscentMeters = dGain
                if (displayState == ActivityState.SKINNING) {
                    stepSkinningDurationMs = dtMs
                    if (currentSession.mode.hasHumanPoweredAscent) {
                        stepDescentMeters = dLoss
                    }
                }
            }
        } else {
            liveSkiDescentTracker.update(persistedPoint.fusedAltitudeMeters)
            liveClimbTracker.update(persistedPoint.fusedAltitudeMeters)
        }
        previousAcceptedPoint = persistedPoint

        val smoothed3sSpeed = updateSmoothed3sLiveSpeed(persistedPoint)
        val currentSnap = _snapshot.value
        val nextSkiDist = currentSnap.skiDistanceMeters + step3dMeters
        val nextDescent = currentSnap.totalDescentMeters + stepDescentMeters
        val nextAscent = currentSnap.totalAscentMeters + stepAscentMeters
        val nextSkiDurationMs = currentSnap.accumulatedSkiDurationMs + stepSkiDurationMs
        val nextSkinningDurationMs = currentSnap.accumulatedSkinningDurationMs + stepSkinningDurationMs
        val countsTowardMaxSpeed = displayState == ActivityState.SKIING ||
            (currentSession.mode.isContinuousEndurance && displayState == ActivityState.SKINNING)
        val nextMaxSpeed = if (countsTowardMaxSpeed) {
            max(currentSnap.maxSpeedMps, smoothed3sSpeed)
        } else {
            currentSnap.maxSpeedMps
        }

        val newlyCompletedRun = evaluateCandidateRunLifecycle(
            point = persistedPoint,
            displayState = displayState,
            smoothedSpeedMps = smoothed3sSpeed,
            step3dMeters = step3dMeters,
            existingRunCount = currentSnap.runCount,
            mode = currentSession.mode
        )

        val nextRunCount = newlyCompletedRun?.runNumber ?: currentSnap.runCount
        val nextLastRun = newlyCompletedRun ?: currentSnap.lastCompletedRun

        // Opportunistic offline-first live OSM area load (on start & when moving > 2 km away)
        triggerLiveOsmLoadIfNeeded(
            latitude = persistedPoint.latitude,
            longitude = persistedPoint.longitude
        )

        val liveSegmentType = LivePisteMatcher.mapActivityState(displayState)
        val livePisteContext = synchronized(livePisteMatcherLock) {
            livePisteMatcher.update(
                latitude = persistedPoint.latitude,
                longitude = persistedPoint.longitude,
                segmentType = liveSegmentType
            )
        }
        val liveCurrentRunStats = synchronized(liveCurrentRunLock) {
            liveCurrentRunTracker.processSample(
                timestampEpochMs = persistedPoint.timestampEpochMs,
                altitudeMeters = persistedPoint.fusedAltitudeMeters,
                speedMps = smoothed3sSpeed,
                stepDistanceMeters = step3dMeters,
                segmentType = liveSegmentType,
                stepDurationMs = if (displayState == ActivityState.SKIING) stepSkiDurationMs else 0L
            )
        }

        val detectedCarDriveStartMs: Long? = if (!isSimulation && liveCarDriveProtectionEnabled) {
            val event = synchronized(carDriveDetectorLock) {
                liveCarDriveDetector.processTrackPoint(persistedPoint)
            }
            (event as? LiveCarDriveDetector.DetectionEvent.CarDriveDetected)?.carDriveStartTimestampMs
        } else {
            null
        }

        _snapshot.update {
            it.copy(
                gpsQuality = gpsQuality,
                hasValidGpsFix = true,
                horizontalAccuracyMeters = persistedPoint.horizontalAccuracyMeters,
                verticalAccuracyMeters = persistedPoint.verticalAccuracyMeters,
                latestPressureHpa = persistedPoint.pressureHpa ?: it.latestPressureHpa,
                lastFixEpochMs = persistedPoint.timestampEpochMs,
                activityState = displayState,
                activityStateSinceMs = if (it.activityState != displayState || it.activityStateSinceMs == null) {
                    System.currentTimeMillis()
                } else {
                    it.activityStateSinceMs
                },
                currentSpeedMps = persistedPoint.speedMps,
                maxSpeedMps = nextMaxSpeed,
                currentAltitudeMeters = persistedPoint.fusedAltitudeMeters,
                skiDistanceMeters = nextSkiDist,
                totalDescentMeters = nextDescent,
                totalAscentMeters = nextAscent,
                accumulatedSkiDurationMs = nextSkiDurationMs,
                accumulatedSkinningDurationMs = nextSkinningDurationMs,
                currentVerticalSpeedMps = persistedPoint.verticalSpeedMps,
                currentSlopeDeg = persistedPoint.slopeDeg,
                runCount = nextRunCount,
                lastCompletedRun = nextLastRun,
                latestLatitude = persistedPoint.latitude,
                latestLongitude = persistedPoint.longitude,
                latestBearingDeg = persistedPoint.bearingDeg,
                currentHeartRateBpm = effectiveHeartRateBpm,
                carDriveAlertStartTimestampMs = detectedCarDriveStartMs ?: it.carDriveAlertStartTimestampMs,
                livePisteContext = livePisteContext,
                liveCurrentRunStats = liveCurrentRunStats
            )
        }

        val updatedSnap = _snapshot.value
        wearDataLayerBridge.publishTelemetryIfNeeded(
            snapshot = updatedSnap,
            currentPisteLabel = updatedSnap.livePisteContext?.displayLabel?.takeIf { it.isNotBlank() }
        )

        if (newlyCompletedRun != null) {
            voiceAnnouncer.announceCompletedRun(
                runNumber = newlyCompletedRun.runNumber,
                distanceMeters = newlyCompletedRun.distanceMeters,
                maxSpeedMps = newlyCompletedRun.maxSpeedMps,
                verticalDropMeters = newlyCompletedRun.verticalDropMeters
            )
            PisteLabWidgetProvider.requestUpdate(appContext)
        }

        val activeGroupRoom = groupLocationRepository.activeRoomCode.value
        if (!activeGroupRoom.isNullOrBlank()) {
            val nowMono = nowMonotonicMs()
            if (nowMono - lastGroupPublishMonotonicMs >= GROUP_PUBLISH_CHECK_INTERVAL_MS) {
                lastGroupPublishMonotonicMs = nowMono
                backgroundScope.launch {
                    groupLocationRepository.publishLocationIfNeeded(
                        roomCode = activeGroupRoom,
                        latitude = persistedPoint.latitude,
                        longitude = persistedPoint.longitude,
                        altitudeMeters = persistedPoint.fusedAltitudeMeters,
                        state = displayState,
                        timestampEpochMs = persistedPoint.timestampEpochMs
                    )
                }
            }
        }
    }

    internal suspend fun finalizeActiveSession(
        hardTrimEndTimestampMs: Long? = null
    ) = finalizeMutex.withLock {
        flushPendingTrackPoints()
        val sessionToFinalize = activeSession
        if (sessionToFinalize == null) {
            if (_snapshot.value.status != RecordingLifecycleStatus.SAVING) {
                _snapshot.value = LiveTelemetrySnapshot()
            }
            return@withLock
        }
        activeSession = null

        _snapshot.update {
            it.copy(
                status = RecordingLifecycleStatus.SAVING,
                carDriveAlertStartTimestampMs = null
            )
        }

        if (hardTrimEndTimestampMs != null) {
            runCatching {
                skiSessionRepository.deleteTrackPointsFrom(
                    sessionId = sessionToFinalize.id,
                    fromEpochMs = hardTrimEndTimestampMs
                )
            }
        }

        val recordedPoints = skiSessionRepository.getTrackPoints(sessionToFinalize.id)
            .let { pts ->
                if (hardTrimEndTimestampMs != null) {
                    pts.filter { it.timestampEpochMs < hardTrimEndTimestampMs }
                } else {
                    pts
                }
            }
        if (recordedPoints.size < 2) {
            skiSessionRepository.deleteSession(sessionToFinalize.id)
            resetPipelineState()
            _snapshot.value = LiveTelemetrySnapshot()
            return@withLock
        }

        val endEpochMs = if (hardTrimEndTimestampMs != null) {
            recordedPoints.last().timestampEpochMs
        } else {
            max(
                System.currentTimeMillis(),
                recordedPoints.last().timestampEpochMs
            )
        }
        val closedBase = sessionToFinalize.copy(
            isRecording = false,
            endTimeEpochMs = endEpochMs
        )

        val detectedTurns = synchronized(turnAnalyzerLock) {
            turnAnalyzer.flushPendingTurn()
            turnAnalyzer.getDetectedTurns()
        }

        val demLookup = runCatching {
            terrariumDemSampler.prepareLookupForPoints(recordedPoints)
        }.getOrNull()

        val (processed, segmentsWithTurns, finalSession) = withContext(Dispatchers.Default) {
            val proc = trimProcessor.processSession(
                session = closedBase,
                originalPoints = recordedPoints,
                recomputeElevationFusion = true,
                demLookup = demLookup
            )

            val segsWithTurns = if (detectedTurns.isNotEmpty()) {
                proc.segments.map { segment ->
                    if (segment.type == SegmentType.SKIING && segment.runNumber != null) {
                        val summary = synchronized(turnAnalyzerLock) {
                            turnAnalyzer.summarizeForTimeRange(
                                startEpochMs = segment.startTimeEpochMs,
                                endEpochMs = segment.endTimeEpochMs,
                                pointPeakLateralG = segment.maxLateralG
                            )
                        }
                        segment.copy(
                            turnCount = summary.turnCount,
                            leftTurnCount = summary.leftTurnCount,
                            rightTurnCount = summary.rightTurnCount,
                            maxLateralG = summary.maxLateralG ?: segment.maxLateralG,
                            avgTurnDurationSec = summary.avgTurnDurationSec,
                            turnSymmetryPct = summary.turnSymmetryPct
                        )
                    } else {
                        segment
                    }
                }
            } else {
                proc.segments
            }

            val aggSession = if (detectedTurns.isNotEmpty()) {
                metricsCalculator.aggregateSession(
                    baseSession = proc.session,
                    points = proc.classifiedPoints,
                    segments = segsWithTurns,
                    suggestedTrimEndTimeMs = proc.suggestedTrimEndTimeMs
                )
            } else {
                proc.session
            }
            Triple(proc, segsWithTurns, aggSession)
        }

        skiSessionRepository.saveRecalculatedSession(
            session = finalSession,
            updatedPoints = processed.smoothedAllPoints,
            segments = segmentsWithTurns
        )
        autoBackupWorkScheduler.markDataDirtyAndSchedule()

        resetPipelineState()

        _snapshot.value = LiveTelemetrySnapshot(
            status = RecordingLifecycleStatus.IDLE_READY,
            pendingSnowTagSessionId = finalSession.id
        )
        notifyExternalSurfaces()

        val hasBarometerSamples = recordedPoints.any { it.pressureHpa != null }
        launchWeatherAndOsmEnrichment(
            sessionId = finalSession.id,
            classifiedPoints = processed.classifiedPoints,
            hasBarometerSamples = hasBarometerSamples
        )
        backgroundScope.launch {
            // Allow foreground service teardown, sensor unregistration, UI sheet render,
            // and GC to settle before kicking off Health Connect sync.
            delay(POST_SAVE_ENRICHMENT_DELAY_MS)
            healthConnectManager.autoSyncSessionIfEnabled(finalSession.id)
        }
    }

    private fun launchWeatherAndOsmEnrichment(
        sessionId: String,
        @Suppress("UNUSED_PARAMETER") classifiedPoints: List<TrackPoint>,
        @Suppress("UNUSED_PARAMETER") hasBarometerSamples: Boolean
    ) {
        // 1. Deferred serialized enrichment (weather + DEM + OSM behind per-session mutex)
        //    so long sessions do not trigger a second full-track Room read/write and Overpass
        //    query on the exact millisecond foreground sensors and UI are tearing down.
        backgroundScope.launch {
            delay(POST_SAVE_ENRICHMENT_DELAY_MS)
            val fullyEnriched = runCatching {
                sessionEnrichmentCoordinator.enrichSession(sessionId)
            }.getOrDefault(false)
            // 2. If offline or partial failure, enqueue WorkManager Connected job surviving process exit
            if (!fullyEnriched) {
                sessionEnrichmentWorkScheduler.enqueueForSession(sessionId)
            }
        }
    }

    private suspend fun enqueueTrackPointForBatchedDbWrite(point: TrackPoint) {
        val nowMs = nowMonotonicMs()
        val isEndurance = enduranceMonitor.status.value.isActive
        val maxBatchPoints = if (isEndurance) DB_BATCH_MAX_POINTS_ENDURANCE else DB_BATCH_MAX_POINTS
        val maxBatchIntervalMs = if (isEndurance) DB_BATCH_MAX_INTERVAL_ENDURANCE_MS else DB_BATCH_MAX_INTERVAL_MS
        val batchToFlush: List<TrackPoint>? = pendingDbMutex.withLock {
            if (pendingDbPointsBuffer.isEmpty()) {
                lastDbFlushMonotonicMs = nowMs
            }
            pendingDbPointsBuffer.add(point)
            val shouldFlush = pendingDbPointsBuffer.size >= maxBatchPoints ||
                (nowMs - lastDbFlushMonotonicMs) >= maxBatchIntervalMs
            if (shouldFlush) {
                ArrayList(pendingDbPointsBuffer).also {
                    pendingDbPointsBuffer.clear()
                    lastDbFlushMonotonicMs = nowMs
                }
            } else {
                null
            }
        }
        if (batchToFlush != null) {
            skiSessionRepository.insertTrackPoints(batchToFlush)
        }
    }

    private fun nowMonotonicMs(): Long {
        val elapsed = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        return if (elapsed > 0L) elapsed else System.currentTimeMillis()
    }

    private fun notifyExternalSurfaces() {
        PisteLabWidgetProvider.requestUpdate(appContext)
        TrackingQuickSettingsTileService.requestListeningUpdate(appContext)
        val currentSnap = _snapshot.value
        wearDataLayerBridge.publishTelemetryIfNeeded(
            snapshot = currentSnap,
            currentPisteLabel = currentSnap.livePisteContext?.displayLabel?.takeIf { it.isNotBlank() },
            force = true
        )
    }

    private fun evaluateCandidateRunLifecycle(
        point: TrackPoint,
        displayState: ActivityState,
        smoothedSpeedMps: Float,
        step3dMeters: Double,
        existingRunCount: Int,
        mode: SkiMode = SkiMode.ALPINE
    ): CompletedRunSummary? {
        if (displayState == ActivityState.SKIING) {
            if (!inCandidateSkiRun) {
                inCandidateSkiRun = true
                candidateRunStartAlt = point.fusedAltitudeMeters
                candidateRunMinAlt = point.fusedAltitudeMeters
                candidateRunDistance3dMeters = 0.0
                candidateRunMaxSpeedMps = smoothedSpeedMps
            } else {
                candidateRunStartAlt = max(candidateRunStartAlt, point.fusedAltitudeMeters)
                candidateRunMinAlt = min(candidateRunMinAlt, point.fusedAltitudeMeters)
                candidateRunDistance3dMeters += step3dMeters
                candidateRunMaxSpeedMps = max(candidateRunMaxSpeedMps, smoothedSpeedMps)
            }
            candidateRunExitedAtEpochMs = null
            return null
        }

        if (!inCandidateSkiRun) return null

        val shouldConfirmExit = when (displayState) {
            ActivityState.SKIING -> false
            ActivityState.LIFT, ActivityState.QUEUE -> true
            ActivityState.SKINNING -> !mode.isContinuousEndurance
            ActivityState.IDLE, ActivityState.UNKNOWN -> {
                val exitStart = candidateRunExitedAtEpochMs
                if (exitStart == null) {
                    candidateRunExitedAtEpochMs = point.timestampEpochMs
                    false
                } else {
                    point.timestampEpochMs - exitStart >= 20_000L
                }
            }
        }

        if (!shouldConfirmExit) return null

        val dropMeters = (candidateRunStartAlt - candidateRunMinAlt).coerceAtLeast(0.0)
        val distMeters = candidateRunDistance3dMeters
        val peakMps = candidateRunMaxSpeedMps

        inCandidateSkiRun = false
        candidateRunExitedAtEpochMs = null

        val isValidRun = if (mode.isContinuousEndurance) {
            distMeters >= 100.0
        } else {
            dropMeters >= 25.0 && distMeters >= 150.0
        }
        return if (isValidRun) {
            CompletedRunSummary(
                runNumber = existingRunCount + 1,
                distanceMeters = distMeters,
                maxSpeedMps = peakMps,
                verticalDropMeters = dropMeters
            )
        } else {
            null
        }
    }

    private fun refineLiveDisplayState(
        point: TrackPoint,
        engineState: ActivityState,
        mode: SkiMode = SkiMode.ALPINE
    ): ActivityState {
        if (engineState == ActivityState.UNKNOWN) {
            return ActivityState.UNKNOWN
        }
        if (engineState != ActivityState.IDLE) {
            recentIdleWindow.clear()
            return engineState
        }
        if (mode.isContinuousEndurance) {
            recentIdleWindow.clear()
            return ActivityState.IDLE
        }

        recentIdleWindow.addLast(point)
        while (recentIdleWindow.size > 1 &&
            point.timestampEpochMs - recentIdleWindow.first().timestampEpochMs > 15_000L
        ) {
            recentIdleWindow.removeFirst()
        }

        val nearKnownLift = knownLiftBaseCoordinates.any { (liftLat, liftLon) ->
            GeoMath.haversineDistanceMeters(
                point.latitude,
                point.longitude,
                liftLat,
                liftLon
            ) <= 95.0
        }

        val idleSpanSec = if (recentIdleWindow.size >= 5) {
            (recentIdleWindow.last().timestampEpochMs -
                recentIdleWindow.first().timestampEpochMs) / 1_000.0
        } else {
            0.0
        }

        val avgIdleSpeed = if (recentIdleWindow.isNotEmpty()) {
            var sum = 0.0
            for (p in recentIdleWindow) {
                sum += p.speedMps.toDouble()
            }
            sum / recentIdleWindow.size.toDouble()
        } else {
            0.0
        }

        val isSlowQueueShuffle = idleSpanSec >= 10.0 && avgIdleSpeed in 0.12..0.75
        return if (nearKnownLift || isSlowQueueShuffle) {
            ActivityState.QUEUE
        } else {
            ActivityState.IDLE
        }
    }

    private fun updateAdaptiveSamplingMode(
        displayState: ActivityState,
        sampleEpochMs: Long,
        currentSpeedMps: Float
    ) {
        val nextMode = when {
            // Wake immediately from 5 s LONG_IDLE as soon as GPS reports real movement
            currentSpeedMps >= 1.2f -> {
                idleEnteredAtSampleEpochMs = null
                if (displayState == ActivityState.LIFT || displayState == ActivityState.SKINNING) {
                    LocationSamplingMode.LIFT
                } else {
                    LocationSamplingMode.SKIING
                }
            }
            displayState == ActivityState.SKIING || displayState == ActivityState.UNKNOWN -> {
                idleEnteredAtSampleEpochMs = null
                LocationSamplingMode.SKIING
            }
            displayState == ActivityState.LIFT ||
                displayState == ActivityState.QUEUE ||
                displayState == ActivityState.SKINNING -> {
                idleEnteredAtSampleEpochMs = null
                LocationSamplingMode.LIFT
            }
            else -> {
                val idleStart = idleEnteredAtSampleEpochMs ?: sampleEpochMs.also {
                    idleEnteredAtSampleEpochMs = it
                }
                val longIdleDelayMs = if (enduranceMonitor.status.value.isActive) {
                    LONG_IDLE_DELAY_ENDURANCE_MS
                } else {
                    LONG_IDLE_DELAY_NORMAL_MS
                }
                if (sampleEpochMs - idleStart > longIdleDelayMs) {
                    LocationSamplingMode.LONG_IDLE
                } else {
                    LocationSamplingMode.LIFT
                }
            }
        }
        if (_samplingMode.value != nextMode) {
            _samplingMode.value = nextMode
        }
    }

    private fun updateSmoothed3sLiveSpeed(point: TrackPoint): Float {
        liveSpeedWindow.addLast(point)
        while (liveSpeedWindow.size > 1 &&
            point.deltaTimeSecondsFrom(liveSpeedWindow.first()) > 3.0
        ) {
            liveSpeedWindow.removeFirst()
        }
        var sum = 0.0
        for (p in liveSpeedWindow) {
            sum += p.speedMps.toDouble()
        }
        return (sum / liveSpeedWindow.size.toDouble()).toFloat()
    }

    private fun rememberLiftStartCoordinate(lat: Double, lon: Double) {
        val alreadyKnown = knownLiftBaseCoordinates.any { (kLat, kLon) ->
            GeoMath.haversineDistanceMeters(lat, lon, kLat, kLon) <= 50.0
        }
        if (!alreadyKnown) {
            knownLiftBaseCoordinates.add(lat to lon)
        }
    }

    private fun classifyGpsQuality(accuracyMeters: Float): GpsSignalQuality = when {
        accuracyMeters <= 10.0f -> GpsSignalQuality.EXCELLENT
        accuracyMeters <= 20.0f -> GpsSignalQuality.GOOD
        else -> GpsSignalQuality.POOR
    }

    private fun triggerLiveOsmLoadIfNeeded(latitude: Double, longitude: Double) {
        if (!latitude.isFinite() || !longitude.isFinite()) return
        if (liveOsmLoadJob?.isActive == true) return

        val prevLat = lastLiveOsmLoadLat
        val prevLon = lastLiveOsmLoadLon
        val nowMono = nowMonotonicMs()
        val movedBeyondThreshold = prevLat == null || prevLon == null ||
            GeoMath.haversineDistanceMeters(prevLat, prevLon, latitude, longitude) >
            LIVE_OSM_RELOAD_DISTANCE_METERS
        val shouldRetryMissingDataset = !liveOsmHasDataset &&
            (nowMono - lastLiveOsmAttemptMonoMs) >= LIVE_OSM_RETRY_COOLDOWN_MS

        if (!movedBeyondThreshold && !shouldRetryMissingDataset) return

        lastLiveOsmAttemptMonoMs = nowMono
        liveOsmLoadJob = backgroundScope.launch {
            val loaded = runCatching {
                osmPisteMatchingService.loadNearbyFeaturesForLiveTracking(
                    latitude = latitude,
                    longitude = longitude
                ) { dataset ->
                    synchronized(livePisteMatcherLock) {
                        livePisteMatcher.setFeatures(dataset.features)
                    }
                    lastLiveOsmLoadLat = latitude
                    lastLiveOsmLoadLon = longitude
                    liveOsmHasDataset = true

                    // Re-evaluate immediately against latest live fix so HUD updates without waiting
                    val snap = _snapshot.value
                    val curLat = snap.latestLatitude
                    val curLon = snap.latestLongitude
                    if (snap.status == RecordingLifecycleStatus.RECORDING &&
                        curLat != null && curLon != null
                    ) {
                        val updatedContext = synchronized(livePisteMatcherLock) {
                            livePisteMatcher.update(
                                latitude = curLat,
                                longitude = curLon,
                                activityState = snap.activityState
                            )
                        }
                        if (updatedContext != snap.livePisteContext) {
                            _snapshot.update { it.copy(livePisteContext = updatedContext) }
                            val updatedSnap = _snapshot.value
                            wearDataLayerBridge.publishTelemetryIfNeeded(
                                snapshot = updatedSnap,
                                currentPisteLabel = updatedSnap.livePisteContext?.displayLabel?.takeIf { it.isNotBlank() }
                            )
                        }
                    }
                }
            }.getOrDefault(false)
            if (loaded) {
                lastLiveOsmLoadLat = latitude
                lastLiveOsmLoadLon = longitude
                liveOsmHasDataset = true
            }
        }
    }

    private fun resetPipelineState() {
        elevationFilter.reset()
        segmentationEngine.resetRealTime()
        synchronized(turnAnalyzerLock) {
            turnAnalyzer.reset()
        }
        synchronized(carDriveDetectorLock) {
            liveCarDriveDetector.reset()
        }
        liveOsmLoadJob?.cancel()
        liveOsmLoadJob = null
        lastLiveOsmLoadLat = null
        lastLiveOsmLoadLon = null
        lastLiveOsmAttemptMonoMs = 0L
        liveOsmHasDataset = false
        synchronized(livePisteMatcherLock) {
            livePisteMatcher.clear()
        }
        synchronized(liveCurrentRunLock) {
            liveCurrentRunTracker.reset()
        }
        lastRawSampleWallClockMs = 0L
        latestWatchHeartRateBpm = null
        latestWatchHeartRateEpochMs = 0L
        wearDataLayerBridge.clearWatchHeartRate()
        previousAcceptedPoint = null
        idleEnteredAtSampleEpochMs = null
        lastDisplayState = ActivityState.UNKNOWN
        latestAcceptedBearingDeg = 0f
        liveSpeedWindow.clear()
        liveSkiDescentTracker.reset()
        liveClimbTracker.reset()
        liveHysteresisUsesBaro = null
        recentIdleWindow.clear()
        knownLiftBaseCoordinates.clear()
        lastEngineState = ActivityState.UNKNOWN
        inCandidateSkiRun = false
        candidateRunExitedAtEpochMs = null
        synchronized(livePointsBuffer) {
            livePointsBuffer.clear()
        }
        _latestLiveTrackPoint.value = null
        _liveTrackVersion.update { it + 1 }
    }

    private fun localizedAppContext(): Context {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val activeLocale = if (!appLocales.isEmpty) {
            appLocales[0] ?: Locale.getDefault()
        } else {
            Locale.getDefault()
        }
        val config = Configuration(appContext.resources.configuration)
        config.setLocale(activeLocale)
        return appContext.createConfigurationContext(config)
    }

    companion object {
        private const val GPS_STALE_TIMEOUT_MS = 15_000L
        private const val MAX_ORPHAN_RECOVERY_BATCH = 10
        internal const val DB_BATCH_MAX_POINTS = 20
        internal const val DB_BATCH_MAX_INTERVAL_MS = 15_000L
        internal const val DB_BATCH_MAX_POINTS_ENDURANCE = 60
        internal const val DB_BATCH_MAX_INTERVAL_ENDURANCE_MS = 45_000L
        private const val LONG_IDLE_DELAY_NORMAL_MS = 120_000L
        private const val LONG_IDLE_DELAY_ENDURANCE_MS = 30_000L
        private const val GROUP_PUBLISH_CHECK_INTERVAL_MS = 5_000L
        private const val LIVE_OSM_RELOAD_DISTANCE_METERS = 2_000.0
        private const val LIVE_OSM_RETRY_COOLDOWN_MS = 60_000L
        private const val WATCH_HR_STALENESS_MS = 15_000L
        private const val POST_SAVE_ENRICHMENT_DELAY_MS = 3_000L
    }
}
