package app.pistelab.android.data.sensor

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@AndroidEntryPoint
class TrackingForegroundService : Service() {

    @Inject
    lateinit var sessionController: TrackingSessionController

    @Inject
    lateinit var locationDataSource: LocationDataSource

    @Inject
    lateinit var barometerDataSource: BarometerDataSource

    @Inject
    lateinit var imuDataSource: ImuDataSource

    @Inject
    lateinit var bleHeartRateDataSource: BleHeartRateDataSource

    @Inject
    lateinit var enduranceMonitor: EnduranceMonitor

    @Inject
    lateinit var skiDaySimulator: SkiDaySimulator

    @Inject
    lateinit var notificationHelper: TrackingNotificationHelper

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        AppLogger.error(TAG, "Unhandled error in TrackingForegroundService", throwable)
    }
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + serviceExceptionHandler
    )
    private var telemetryCollectionJob: Job? = null
    private var notificationSyncJob: Job? = null
    private var carDriveAlertJob: Job? = null
    private var stopJob: Job? = null

    @Volatile
    private var latestBarometerHpa: Float? = null

    @Volatile
    private var latestHeartRateBpm: Int? = null

    @Volatile
    private var latestAccelVarianceMps4: Float? = null

    override fun onCreate() {
        super.onCreate()
        notificationHelper.ensureChannelExists()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == null) {
            // Process was killed and restarted without an active pipeline; stop cleanly
            // instead of lingering without foreground promotion.
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val requestedMode = intent.getStringExtra(EXTRA_SKI_MODE)
            ?.let(SkiMode::fromDbValue)
            ?: SkiMode.ALPINE
        val requestedGearId = intent.getStringExtra(EXTRA_GEAR_ID)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val recoverSessionId = intent.getStringExtra(EXTRA_SESSION_ID)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        when (intent.action) {
            ACTION_START_REAL -> startRecordingPipeline(
                isSimulation = false,
                mode = requestedMode,
                gearId = requestedGearId
            )
            ACTION_RESUME_RECOVERED -> {
                if (recoverSessionId != null) {
                    startRecordingPipeline(
                        isSimulation = false,
                        mode = requestedMode,
                        gearId = requestedGearId,
                        recoverExistingSessionId = recoverSessionId
                    )
                }
            }
            ACTION_START_SIMULATION -> {
                if (skiDaySimulator.isSupported) {
                    startRecordingPipeline(
                        isSimulation = true,
                        mode = requestedMode,
                        gearId = requestedGearId
                    )
                }
            }
            ACTION_PAUSE -> sessionController.markPaused()
            ACTION_RESUME -> sessionController.markResumed()
            ACTION_STOP -> stopRecordingPipelineAndSelf()
            ACTION_STOP_AND_TRIM_CAR_DRIVE -> {
                val trimStartMs = intent.getLongExtra(EXTRA_CAR_DRIVE_START_MS, -1L)
                    .takeIf { it > 0L }
                    ?: sessionController.snapshot.value.carDriveAlertStartTimestampMs
                notificationHelper.cancelCarDriveAlertNotification()
                stopRecordingPipelineAndSelf(hardTrimEndTimestampMs = trimStartMs)
            }
            ACTION_KEEP_RECORDING_CAR_DRIVE -> {
                notificationHelper.cancelCarDriveAlertNotification()
                sessionController.dismissCarDriveAlertAndKeepRecording()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        sessionController.flushPendingTrackPointsAsync()
        super.onTaskRemoved(rootIntent)
    }

    override fun onTrimMemory(level: Int) {
        sessionController.flushPendingTrackPointsAsync()
        super.onTrimMemory(level)
    }

    override fun onLowMemory() {
        sessionController.flushPendingTrackPointsAsync()
        super.onLowMemory()
    }

    override fun onDestroy() {
        notificationHelper.cancelCarDriveAlertNotification()
        sessionController.flushPendingTrackPointsAsync()
        telemetryCollectionJob?.cancel()
        notificationSyncJob?.cancel()
        carDriveAlertJob?.cancel()
        stopJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startRecordingPipeline(
        isSimulation: Boolean,
        mode: SkiMode = SkiMode.ALPINE,
        gearId: String? = null,
        recoverExistingSessionId: String? = null
    ) {
        // Guard against glove double-taps or duplicate start intents while already active or saving
        if (telemetryCollectionJob?.isActive == true ||
            stopJob?.isActive == true ||
            sessionController.snapshot.value.status != RecordingLifecycleStatus.IDLE_READY
        ) {
            return
        }

        if (!promoteToForegroundSafely()) {
            stopSelf()
            return
        }

        telemetryCollectionJob?.cancel()
        notificationSyncJob?.cancel()
        carDriveAlertJob?.cancel()

        carDriveAlertJob = serviceScope.launch {
            launch {
                userPreferencesRepository.userPreferences
                    .map { it.liveCarDriveProtectionEnabled }
                    .distinctUntilChanged()
                    .collect { enabled ->
                        sessionController.setLiveCarDriveProtectionEnabled(enabled)
                    }
            }
            sessionController.snapshot
                .map { it.carDriveAlertStartTimestampMs }
                .distinctUntilChanged()
                .collect { carDriveStartMs ->
                    if (carDriveStartMs != null) {
                        notificationHelper.showCarDriveAlertNotification(carDriveStartMs)
                    } else {
                        notificationHelper.cancelCarDriveAlertNotification()
                    }
                }
        }

        notificationSyncJob = serviceScope.launch {
            var lastNotifiedElapsedMs = 0L
            var lastLifecycleStatus: RecordingLifecycleStatus? = null
            var lastActivityState: ActivityState? = null
            var lastRunCount = -1
            var lastPrefs: UserPreferences? = null
            var lastPisteId: String? = null

            combine(
                sessionController.snapshot,
                userPreferencesRepository.userPreferences
            ) { snap, prefs -> snap to prefs }
                .collectLatest { (snap, prefs) ->
                    if (snap.status == RecordingLifecycleStatus.IDLE_READY) return@collectLatest
                    val nowMs = SystemClock.elapsedRealtime()
                    val effectiveThrottleMs = if (snap.enduranceStatus.isActive) {
                        NOTIFICATION_THROTTLE_ENDURANCE_MS
                    } else {
                        NOTIFICATION_THROTTLE_MS
                    }
                    val currentPisteId = snap.livePisteContext?.osmFeatureId
                    if (!shouldEmitTrackingNotification(
                            nowElapsedMs = nowMs,
                            lastNotifiedElapsedMs = lastNotifiedElapsedMs,
                            throttleMs = effectiveThrottleMs,
                            currentStatus = snap.status,
                            lastStatus = lastLifecycleStatus,
                            currentActivityState = snap.activityState,
                            lastActivityState = lastActivityState,
                            currentRunCount = snap.runCount,
                            lastRunCount = lastRunCount,
                            currentPrefs = prefs,
                            lastPrefs = lastPrefs,
                            currentPisteId = currentPisteId,
                            lastPisteId = lastPisteId
                        )
                    ) {
                        return@collectLatest
                    }
                    lastNotifiedElapsedMs = nowMs
                    lastLifecycleStatus = snap.status
                    lastActivityState = snap.activityState
                    lastRunCount = snap.runCount
                    lastPrefs = prefs
                    lastPisteId = currentPisteId
                    notificationHelper.updateNotification(snap, prefs)
                }
        }

        telemetryCollectionJob = serviceScope.launch {
            if (recoverExistingSessionId != null) {
                val attached = sessionController.attachAndResumeExistingSession(recoverExistingSessionId)
                if (attached == null) {
                    ServiceCompat.stopForeground(
                        this@TrackingForegroundService,
                        ServiceCompat.STOP_FOREGROUND_REMOVE
                    )
                    stopSelf()
                    return@launch
                }
            } else {
                sessionController.initializeNewSession(
                    isSimulation = isSimulation,
                    mode = mode,
                    gearId = gearId
                )
            }

            if (isSimulation) {
                skiDaySimulator.generateSimulatedDayStream().collect { sample ->
                    sessionController.onIncomingRawSample(
                        timestampEpochMs = sample.timestampEpochMs,
                        latitude = sample.latitude,
                        longitude = sample.longitude,
                        gpsAltitudeMeters = sample.gpsAltitudeMeters,
                        horizontalAccuracyMeters = sample.horizontalAccuracyMeters,
                        speedMps = sample.speedMps,
                        bearingDeg = sample.bearingDeg,
                        pressureHpa = sample.pressureHpa,
                        isSimulation = true,
                        simulatedImuSamples = sample.simulatedImuSamples,
                        hasDopplerSpeed = sample.hasDopplerSpeed,
                        speedAccuracyMps = sample.speedAccuracyMps,
                        verticalAccuracyMeters = sample.verticalAccuracyMeters
                    )
                }
            } else {
                // Endurance status observer (battery < 15%, cold <= -5°C, thermal >= MODERATE, manual)
                launch {
                    enduranceMonitor.status.collect { endurance ->
                        sessionController.onEnduranceStatusUpdate(endurance)
                    }
                }
                // Auto-connect saved BLE Heart Rate strap (0x180D) if paired and permitted
                launch {
                    userPreferencesRepository.userPreferences.collectLatest { prefs ->
                        val addr = prefs.pairedHrDeviceAddress
                        if (!addr.isNullOrBlank()) {
                            bleHeartRateDataSource.connectToDevice(addr, prefs.pairedHrDeviceName)
                        }
                    }
                }
                launch {
                    bleHeartRateDataSource.state.collect { hrState ->
                        latestHeartRateBpm = hrState.currentBpm
                        sessionController.onHeartRateUpdate(hrState.currentBpm)
                    }
                }
                launch {
                    sessionController.isBarometerActive
                        .flatMapLatest { active ->
                            if (active) barometerDataSource.observePressureHpa() else emptyFlow()
                        }
                        .collect { hpa ->
                            latestBarometerHpa = hpa
                        }
                }
                launch {
                    sessionController.isBarometerActive
                        .flatMapLatest { active ->
                            if (active) locationDataSource.observeGnssStatus() else emptyFlow()
                        }
                        .collect { gnss ->
                            sessionController.onGnssStatusUpdate(gnss)
                        }
                }
                launch {
                    imuDataSource.observeStationaryAccelVariance(sessionController.isRecordingActive)
                        .collect { variance ->
                            latestAccelVarianceMps4 = variance
                        }
                }
                launch {
                    imuDataSource.observeSkiingImu(sessionController.isRealSkiingActive)
                        .collect { frame ->
                            sessionController.onIncomingImuFrame(frame)
                        }
                }
                launch {
                    while (isActive) {
                        delay(GPS_STALENESS_CHECK_INTERVAL_MS)
                        sessionController.checkGpsStaleness()
                    }
                }
                locationDataSource.observeAdaptiveLocations(sessionController.samplingMode)
                    .collect { fix ->
                        sessionController.onIncomingRawSample(
                            timestampEpochMs = fix.timestampEpochMs,
                            latitude = fix.latitude,
                            longitude = fix.longitude,
                            gpsAltitudeMeters = fix.gpsAltitudeMeters,
                            horizontalAccuracyMeters = fix.horizontalAccuracyMeters,
                            speedMps = fix.speedMps,
                            bearingDeg = fix.bearingDeg,
                            pressureHpa = latestBarometerHpa,
                            isSimulation = false,
                            hasGpsAltitude = fix.hasAltitude,
                            hasDopplerSpeed = fix.hasSpeed,
                            speedAccuracyMps = fix.speedAccuracyMps,
                            verticalAccuracyMeters = fix.verticalAccuracyMeters,
                            elapsedRealtimeNanos = fix.elapsedRealtimeNanos,
                            heartRateBpm = latestHeartRateBpm,
                            accelMagnitudeVarianceMps4 = latestAccelVarianceMps4
                        )
                    }
            }
        }
    }

    private fun stopRecordingPipelineAndSelf(
        hardTrimEndTimestampMs: Long? = null
    ) {
        // Guard against a second ACTION_STOP cancelling an in-progress save
        if (stopJob?.isActive == true) return

        notificationHelper.cancelCarDriveAlertNotification()
        val activeTelemetryJob = telemetryCollectionJob
        telemetryCollectionJob = null
        val activeCarDriveJob = carDriveAlertJob
        carDriveAlertJob = null

        stopJob = serviceScope.launch {
            activeCarDriveJob?.cancelAndJoin()
            activeTelemetryJob?.cancelAndJoin()
            sessionController.finalizeActiveSession(
                hardTrimEndTimestampMs = hardTrimEndTimestampMs
            )
            val activeNotifJob = notificationSyncJob
            notificationSyncJob = null
            activeNotifJob?.cancelAndJoin()
            ServiceCompat.stopForeground(
                this@TrackingForegroundService,
                ServiceCompat.STOP_FOREGROUND_REMOVE
            )
            stopSelf()
        }
    }

    private fun promoteToForegroundSafely(): Boolean {
        val initialNotification = notificationHelper.buildNotification(
            snapshot = sessionController.snapshot.value,
            prefs = UserPreferences()
        )
        return try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val hasBtConnect = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
                if (hasBtConnect) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                TrackingNotificationHelper.NOTIFICATION_ID,
                initialNotification,
                fgsType
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        private const val TAG = "TrackingFgService"
        internal const val NOTIFICATION_THROTTLE_MS = 3_000L
        internal const val NOTIFICATION_THROTTLE_ENDURANCE_MS = 10_000L
        private const val GPS_STALENESS_CHECK_INTERVAL_MS = 5_000L
        const val ACTION_START_REAL = "app.pistelab.android.action.START_REAL"
        const val ACTION_RESUME_RECOVERED = "app.pistelab.android.action.RESUME_RECOVERED"
        const val ACTION_START_SIMULATION = "app.pistelab.android.action.START_SIMULATION"
        const val ACTION_PAUSE = "app.pistelab.android.action.PAUSE"
        const val ACTION_RESUME = "app.pistelab.android.action.RESUME"
        const val ACTION_STOP = "app.pistelab.android.action.STOP"
        const val ACTION_STOP_AND_TRIM_CAR_DRIVE = "app.pistelab.android.action.STOP_AND_TRIM_CAR_DRIVE"
        const val ACTION_KEEP_RECORDING_CAR_DRIVE = "app.pistelab.android.action.KEEP_RECORDING_CAR_DRIVE"
        const val EXTRA_SKI_MODE = "app.pistelab.android.extra.SKI_MODE"
        const val EXTRA_GEAR_ID = "app.pistelab.android.extra.GEAR_ID"
        const val EXTRA_SESSION_ID = "app.pistelab.android.extra.SESSION_ID"
        const val EXTRA_CAR_DRIVE_START_MS = "app.pistelab.android.extra.CAR_DRIVE_START_MS"
    }
}

/**
 * Pure throttling gate for foreground notification updates so high-frequency 1 Hz GPS or 10×
 * simulation updates never trigger Android 12+ NotificationManagerService enqueue rate limits,
 * while important state transitions (recording/paused, skiing/lift/queue, new completed run, or
 * preference change) bypass the throttle immediately.
 */
internal fun shouldEmitTrackingNotification(
    nowElapsedMs: Long,
    lastNotifiedElapsedMs: Long,
    throttleMs: Long,
    currentStatus: RecordingLifecycleStatus,
    lastStatus: RecordingLifecycleStatus?,
    currentActivityState: ActivityState,
    lastActivityState: ActivityState?,
    currentRunCount: Int,
    lastRunCount: Int,
    currentPrefs: UserPreferences,
    lastPrefs: UserPreferences?,
    currentPisteId: String? = null,
    lastPisteId: String? = null
): Boolean {
    val isImportantChange = currentStatus != lastStatus ||
        currentActivityState != lastActivityState ||
        currentRunCount != lastRunCount ||
        currentPrefs != lastPrefs ||
        currentPisteId != lastPisteId
    if (isImportantChange) return true
    return (nowElapsedMs - lastNotifiedElapsedMs) >= throttleMs
}
