package app.pistelab.android.data.sensor

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import app.pistelab.android.R
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.weather.OpenMeteoWeatherService
import app.pistelab.android.domain.engine.ElevationFilter
import app.pistelab.android.domain.engine.GeoMath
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
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    private val openMeteoWeatherService: OpenMeteoWeatherService,
    private val osmPisteMatchingService: OsmPisteMatchingService,
    private val voiceAnnouncer: VoiceAnnouncer
) {

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _snapshot = MutableStateFlow(LiveTelemetrySnapshot())
    val snapshot: StateFlow<LiveTelemetrySnapshot> = _snapshot.asStateFlow()

    private val _liveTrackPoints = MutableStateFlow<List<TrackPoint>>(emptyList())
    val liveTrackPoints: StateFlow<List<TrackPoint>> = _liveTrackPoints.asStateFlow()
    private val livePointsBuffer = ArrayList<TrackPoint>(1024)

    private val _samplingMode = MutableStateFlow(LocationSamplingMode.SKIING)
    val samplingMode: StateFlow<LocationSamplingMode> = _samplingMode.asStateFlow()

    /**
     * Emits `true` while a real session is actively recording (not paused/idle), so the barometer
     * is paused during lodge breaks to save battery.
     */
    val isRecordingActive = _snapshot
        .map { snap ->
            snap.status == RecordingLifecycleStatus.RECORDING && !snap.isSimulation
        }
        .distinctUntilChanged()

    /**
     * Emits `true` exclusively while a real (non-simulated) session is actively recording in the
     * `SKIING` state so [ImuDataSource] registers 50 Hz accelerometer/rotation sensors only during descents.
     */
    val isRealSkiingActive = _snapshot
        .map { snap ->
            snap.status == RecordingLifecycleStatus.RECORDING &&
                !snap.isSimulation &&
                snap.activityState == ActivityState.SKIING
        }
        .distinctUntilChanged()

    private val elevationFilter = ElevationFilter()
    private val segmentationEngine = SegmentationEngine()
    private val metricsCalculator = MetricsCalculator()
    private val trimProcessor = TrimProcessor(
        segmentationEngine = segmentationEngine,
        metricsCalculator = metricsCalculator
    )
    private val turnAnalyzer = TurnAnalyzer()
    private val turnAnalyzerLock = Any()
    private val finalizeMutex = Mutex()

    @Volatile
    private var lastRawSampleWallClockMs: Long = 0L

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
     * Recovers any unfinished `isRecording = true` session left behind if Android killed the
     * process during a ski day. Finalizes and persists its segments/metrics so the day never
     * disappears from History.
     */
    fun recoverInterruptedSessionsIfNeeded() {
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
                if (points.isEmpty()) {
                    runCatching { skiSessionRepository.deleteSession(orphaned.id) }
                    return@repeat
                }

                runCatching {
                    val closedOrphan = orphaned.copy(
                        endTimeEpochMs = points.last().timestampEpochMs,
                        isRecording = false
                    )
                    val processed = TrimProcessor().processSession(
                        session = closedOrphan,
                        originalPoints = points,
                        recomputeElevationFusion = true
                    )
                    skiSessionRepository.saveRecalculatedSession(
                        session = processed.session,
                        updatedPoints = processed.smoothedAllPoints,
                        segments = processed.segments
                    )
                    osmPisteMatchingService.matchSessionAutomatically(processed.session.id)
                }
            }
        }
    }

    fun startTrackingService(
        simulation: Boolean = false,
        mode: SkiMode = SkiMode.ALPINE,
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
        val intent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = if (simulation) {
                TrackingForegroundService.ACTION_START_SIMULATION
            } else {
                TrackingForegroundService.ACTION_START_REAL
            }
            putExtra(TrackingForegroundService.EXTRA_SKI_MODE, mode.dbValue)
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
        mode: SkiMode = SkiMode.ALPINE,
        gearId: String? = null
    ): SkiSession {
        resetPipelineState()
        val now = System.currentTimeMillis()
        val sessionId = UUID.randomUUID().toString()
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
            mode = mode,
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
                activeMode = mode,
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
        return session
    }

    internal fun markPaused() {
        if (_snapshot.value.status != RecordingLifecycleStatus.RECORDING) return
        synchronized(turnAnalyzerLock) {
            turnAnalyzer.flushPendingTurn()
        }
        _samplingMode.value = LocationSamplingMode.PAUSED
        _snapshot.update {
            it.copy(
                status = RecordingLifecycleStatus.PAUSED,
                currentSpeedMps = 0f,
                currentVerticalSpeedMps = 0f
            )
        }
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
        verticalAccuracyMeters: Float? = null
    ) {
        val currentSession = activeSession ?: return
        if (_snapshot.value.status != RecordingLifecycleStatus.RECORDING) return
        lastRawSampleWallClockMs = System.currentTimeMillis()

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
            speedAccuracyMps = speedAccuracyMps,
            verticalAccuracyMeters = verticalAccuracyMeters,
            hasDopplerSpeed = hasDopplerSpeed
        )

        val gpsQuality = if (isSimulation) {
            GpsSignalQuality.SIMULATED
        } else {
            classifyGpsQuality(horizontalAccuracyMeters)
        }

        val filtered = elevationFilter.process(
            rawPoint = rawPoint,
            hasValidGpsAltitude = hasGpsAltitude
        )
        if (filtered == null) {
            _snapshot.update {
                it.copy(
                    gpsQuality = gpsQuality,
                    horizontalAccuracyMeters = horizontalAccuracyMeters,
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
        val displayState = refineLiveDisplayState(filtered, engineState)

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
        skiSessionRepository.insertTrackPoint(persistedPoint)
        synchronized(livePointsBuffer) {
            livePointsBuffer.add(persistedPoint)
            _liveTrackPoints.value = livePointsBuffer.toList()
        }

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
            val dtMs = (persistedPoint.timestampEpochMs - prev.timestampEpochMs).coerceIn(0L, 15_000L)
            if (displayState == ActivityState.SKIING) {
                if (previousDisplayState != ActivityState.SKIING) {
                    liveSkiDescentTracker.reset()
                    liveSkiDescentTracker.update(prev.fusedAltitudeMeters)
                }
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
                stepDescentMeters = liveSkiDescentTracker.update(persistedPoint.fusedAltitudeMeters).second
                stepSkiDurationMs = dtMs
            } else if (displayState == ActivityState.SKINNING || displayState == ActivityState.LIFT) {
                if (previousDisplayState != ActivityState.SKINNING && previousDisplayState != ActivityState.LIFT) {
                    liveClimbTracker.reset()
                    liveClimbTracker.update(prev.fusedAltitudeMeters)
                }
                stepAscentMeters = liveClimbTracker.update(persistedPoint.fusedAltitudeMeters).first
                if (displayState == ActivityState.SKINNING) {
                    stepSkinningDurationMs = dtMs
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
        val nextMaxSpeed = if (displayState == ActivityState.SKIING) {
            max(currentSnap.maxSpeedMps, smoothed3sSpeed)
        } else {
            currentSnap.maxSpeedMps
        }

        val newlyCompletedRun = evaluateCandidateRunLifecycle(
            point = persistedPoint,
            displayState = displayState,
            smoothedSpeedMps = smoothed3sSpeed,
            step3dMeters = step3dMeters,
            existingRunCount = currentSnap.runCount
        )

        val nextRunCount = newlyCompletedRun?.runNumber ?: currentSnap.runCount
        val nextLastRun = newlyCompletedRun ?: currentSnap.lastCompletedRun

        _snapshot.update {
            it.copy(
                gpsQuality = gpsQuality,
                hasValidGpsFix = true,
                horizontalAccuracyMeters = persistedPoint.horizontalAccuracyMeters,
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
                latestBearingDeg = persistedPoint.bearingDeg
            )
        }

        if (newlyCompletedRun != null) {
            voiceAnnouncer.announceCompletedRun(
                runNumber = newlyCompletedRun.runNumber,
                distanceMeters = newlyCompletedRun.distanceMeters,
                maxSpeedMps = newlyCompletedRun.maxSpeedMps,
                verticalDropMeters = newlyCompletedRun.verticalDropMeters
            )
        }
    }

    internal suspend fun finalizeActiveSession() = finalizeMutex.withLock {
        val sessionToFinalize = activeSession
        if (sessionToFinalize == null) {
            if (_snapshot.value.status != RecordingLifecycleStatus.SAVING) {
                _snapshot.value = LiveTelemetrySnapshot()
            }
            return@withLock
        }
        activeSession = null

        _snapshot.update { it.copy(status = RecordingLifecycleStatus.SAVING) }

        val recordedPoints = skiSessionRepository.getTrackPoints(sessionToFinalize.id)
        if (recordedPoints.size < 2) {
            skiSessionRepository.deleteSession(sessionToFinalize.id)
            resetPipelineState()
            _snapshot.value = LiveTelemetrySnapshot()
            return@withLock
        }

        val endEpochMs = max(
            System.currentTimeMillis(),
            recordedPoints.last().timestampEpochMs
        )
        val closedBase = sessionToFinalize.copy(
            isRecording = false,
            endTimeEpochMs = endEpochMs
        )

        val detectedTurns = synchronized(turnAnalyzerLock) {
            turnAnalyzer.flushPendingTurn()
            turnAnalyzer.getDetectedTurns()
        }

        val processed = trimProcessor.processSession(
            session = closedBase,
            originalPoints = recordedPoints,
            recomputeElevationFusion = true
        )

        val segmentsWithTurns = if (detectedTurns.isNotEmpty()) {
            processed.segments.map { segment ->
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
            processed.segments
        }

        val finalSession = if (detectedTurns.isNotEmpty()) {
            metricsCalculator.aggregateSession(
                baseSession = processed.session,
                points = processed.classifiedPoints,
                segments = segmentsWithTurns,
                suggestedTrimEndTimeMs = processed.suggestedTrimEndTimeMs
            )
        } else {
            processed.session
        }

        skiSessionRepository.saveRecalculatedSession(
            session = finalSession,
            updatedPoints = processed.smoothedAllPoints,
            segments = segmentsWithTurns
        )

        resetPipelineState()

        _snapshot.value = LiveTelemetrySnapshot(
            status = RecordingLifecycleStatus.IDLE_READY,
            pendingSnowTagSessionId = finalSession.id
        )

        val hasBarometerSamples = recordedPoints.any { it.pressureHpa != null }
        // Fire-and-forget weather & OSM piste/lift enrichment on IO scope so offline state never blocks save
        backgroundScope.launch {
            val enrichedWeather = openMeteoWeatherService.enrichSessionWeather(
                sessionId = finalSession.id,
                points = processed.classifiedPoints
            )
            if (enrichedWeather && hasBarometerSamples) {
                runCatching {
                    val withWeather = skiSessionRepository.getSessionById(finalSession.id) ?: return@runCatching
                    val freshPoints = skiSessionRepository.getTrackPoints(finalSession.id)
                    val freshSegments = skiSessionRepository.getSegmentsForSession(finalSession.id)
                    val tempRefined = trimProcessor.processSession(
                        session = withWeather,
                        originalPoints = freshPoints,
                        recomputeElevationFusion = true,
                        existingSegments = freshSegments
                    )
                    skiSessionRepository.saveRecalculatedSession(
                        session = tempRefined.session,
                        updatedPoints = tempRefined.smoothedAllPoints,
                        segments = tempRefined.segments
                    )
                }
            }
        }
        osmPisteMatchingService.matchSessionAutomatically(finalSession.id)
    }

    private fun evaluateCandidateRunLifecycle(
        point: TrackPoint,
        displayState: ActivityState,
        smoothedSpeedMps: Float,
        step3dMeters: Double,
        existingRunCount: Int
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
            ActivityState.LIFT, ActivityState.QUEUE, ActivityState.SKINNING -> true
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

        return if (dropMeters >= 25.0 && distMeters >= 150.0) {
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
        engineState: ActivityState
    ): ActivityState {
        if (engineState == ActivityState.UNKNOWN) {
            return ActivityState.UNKNOWN
        }
        if (engineState != ActivityState.IDLE) {
            recentIdleWindow.clear()
            return engineState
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
            recentIdleWindow.map { it.speedMps.toDouble() }.average()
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
                if (sampleEpochMs - idleStart > 120_000L) {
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
            point.timestampEpochMs - liveSpeedWindow.first().timestampEpochMs > 3_000L
        ) {
            liveSpeedWindow.removeFirst()
        }
        return liveSpeedWindow.map { it.speedMps.toDouble() }.average().toFloat()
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

    private fun resetPipelineState() {
        elevationFilter.reset()
        segmentationEngine.resetRealTime()
        synchronized(turnAnalyzerLock) {
            turnAnalyzer.reset()
        }
        lastRawSampleWallClockMs = 0L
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
            _liveTrackPoints.value = emptyList()
        }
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
    }
}
