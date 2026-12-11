package app.pistelab.android.data.sensor

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.domain.repository.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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
    lateinit var skiDaySimulator: SkiDaySimulator

    @Inject
    lateinit var notificationHelper: TrackingNotificationHelper

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var telemetryCollectionJob: Job? = null
    private var notificationSyncJob: Job? = null

    @Volatile
    private var latestBarometerHpa: Float? = null

    override fun onCreate() {
        super.onCreate()
        notificationHelper.ensureChannelExists()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val requestedMode = intent?.getStringExtra(EXTRA_SKI_MODE)
            ?.let(SkiMode::fromDbValue)
            ?: SkiMode.ALPINE
        val requestedGearId = intent?.getStringExtra(EXTRA_GEAR_ID)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        when (intent?.action) {
            ACTION_START_REAL -> startRecordingPipeline(
                isSimulation = false,
                mode = requestedMode,
                gearId = requestedGearId
            )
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
        }
        return START_STICKY
    }

    override fun onDestroy() {
        telemetryCollectionJob?.cancel()
        notificationSyncJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startRecordingPipeline(
        isSimulation: Boolean,
        mode: SkiMode = SkiMode.ALPINE,
        gearId: String? = null
    ) {
        if (!promoteToForegroundSafely()) {
            stopSelf()
            return
        }

        telemetryCollectionJob?.cancel()
        notificationSyncJob?.cancel()

        notificationSyncJob = serviceScope.launch {
            combine(
                sessionController.snapshot,
                userPreferencesRepository.userPreferences
            ) { snap, prefs -> snap to prefs }
                .collectLatest { (snap, prefs) ->
                    if (snap.status != RecordingLifecycleStatus.IDLE_READY) {
                        notificationHelper.updateNotification(snap, prefs)
                    }
                }
        }

        telemetryCollectionJob = serviceScope.launch {
            sessionController.initializeNewSession(
                isSimulation = isSimulation,
                mode = mode,
                gearId = gearId
            )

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
                        simulatedImuSamples = sample.simulatedImuSamples
                    )
                }
            } else {
                launch {
                    barometerDataSource.observePressureHpa().collect { hpa ->
                        latestBarometerHpa = hpa
                    }
                }
                launch {
                    imuDataSource.observeSkiingImu(sessionController.isRealSkiingActive)
                        .collect { frame ->
                            sessionController.onIncomingImuFrame(frame)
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
                            hasGpsAltitude = fix.hasAltitude
                        )
                    }
            }
        }
    }

    private fun stopRecordingPipelineAndSelf() {
        telemetryCollectionJob?.cancel()
        telemetryCollectionJob = null

        serviceScope.launch {
            sessionController.finalizeActiveSession()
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
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
        const val ACTION_START_REAL = "app.pistelab.android.action.START_REAL"
        const val ACTION_START_SIMULATION = "app.pistelab.android.action.START_SIMULATION"
        const val ACTION_PAUSE = "app.pistelab.android.action.PAUSE"
        const val ACTION_RESUME = "app.pistelab.android.action.RESUME"
        const val ACTION_STOP = "app.pistelab.android.action.STOP"
        const val EXTRA_SKI_MODE = "app.pistelab.android.extra.SKI_MODE"
        const val EXTRA_GEAR_ID = "app.pistelab.android.extra.GEAR_ID"
    }
}
