package app.pistelab.wear.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.pistelab.wear.R
import app.pistelab.wear.WearMainActivity
import app.pistelab.wear.data.WearHeartRateMonitor
import app.pistelab.wear.data.WearLiveTelemetrySnapshot
import app.pistelab.wear.data.WearStandaloneLiveMetrics
import app.pistelab.wear.data.WearStandaloneLiveState
import app.pistelab.wear.data.WearStandaloneMetricsTracker
import app.pistelab.wear.data.WearStandaloneStore
import app.pistelab.wear.data.WearStandaloneTrackPoint
import app.pistelab.wear.data.WearSyncCodec
import app.pistelab.wear.data.WearTelemetryRepository
import app.pistelab.wear.data.WearUnitFormatter
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground location service for 100% phone-free standalone Wear OS GPS recording.
 *
 * Acquires 1 Hz high-accuracy fixes from [FusedLocationProviderClient] with automatic fallback to
 * Android [LocationManager] (`GPS_PROVIDER`), optionally reads the watch barometer
 * (`Sensor.TYPE_PRESSURE`) and optical heart-rate sensor ([WearHeartRateMonitor]), persists every
 * fix incrementally via [WearStandaloneStore], and publishes live HUD metrics & Tile updates
 * through [WearTelemetryRepository].
 */
class WearStandaloneTrackingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var fusedClient: FusedLocationProviderClient? = null
    private var fusedCallback: LocationCallback? = null
    private var locationManager: LocationManager? = null
    private var fallbackLocationListener: LocationListener? = null
    private var sensorManager: SensorManager? = null
    private var barometerListener: SensorEventListener? = null
    private var heartRateMonitor: WearHeartRateMonitor? = null

    private var metricsTracker: WearStandaloneMetricsTracker? = null
    private var pointWriteChannel: Channel<WearStandaloneTrackPoint>? = null
    private var pointWriterJob: Job? = null
    private var tickerJob: Job? = null
    private var fallbackWatchdogJob: Job? = null
    private var hrPrefObserverJob: Job? = null
    private var stopJob: Job? = null

    @Volatile
    private var isRecording: Boolean = false

    @Volatile
    private var isPaused: Boolean = false

    @Volatile
    private var activeSessionId: String? = null

    @Volatile
    private var activeSkiMode: String = WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE

    @Volatile
    private var latestPressureHpa: Float? = null

    @Volatile
    private var latestHeartRateBpm: Int? = null

    @Volatile
    private var latestHeartRateMonoMs: Long = 0L

    @Volatile
    private var lastProcessedFixEpochMs: Long = 0L

    @Volatile
    private var receivedFusedFix: Boolean = false

    @Volatile
    private var lastNotificationMonoMs: Long = 0L

    @Volatile
    private var lastTileUpdateMonoMs: Long = 0L

    @Volatile
    private var lastTileRunsCount: Int = 0

    @Volatile
    private var lastLiveStatePublishMonoMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        WearTelemetryRepository.ensureInitialized(applicationContext)
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == null) {
            if (!isRecording) {
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_START -> {
                val mode = WearSyncCodec.sanitizeSkiMode(intent.getStringExtra(EXTRA_SKI_MODE))
                startRecordingSession(mode)
            }
            ACTION_PAUSE -> pauseRecordingSession()
            ACTION_RESUME -> resumeRecordingSession()
            ACTION_STOP -> stopRecordingSession()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        serviceScope.launch { WearStandaloneStore.flushActiveSession() }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        unregisterAllSensorsAndLocation()
        pointWriteChannel?.close()
        pointWriterJob?.cancel()
        tickerJob?.cancel()
        fallbackWatchdogJob?.cancel()
        hrPrefObserverJob?.cancel()
        stopJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startRecordingSession(skiMode: String) {
        if (isRecording || stopJob?.isActive == true) return
        if (!hasLocationPermission()) {
            stopSelf()
            return
        }

        val sessionId = UUID.randomUUID().toString()
        val nowWall = System.currentTimeMillis()
        activeSessionId = sessionId
        activeSkiMode = skiMode
        isRecording = true
        isPaused = false
        latestPressureHpa = null
        latestHeartRateBpm = null
        latestHeartRateMonoMs = 0L
        lastProcessedFixEpochMs = 0L
        receivedFusedFix = false
        lastNotificationMonoMs = 0L
        lastTileUpdateMonoMs = 0L
        lastTileRunsCount = 0
        lastLiveStatePublishMonoMs = SystemClock.elapsedRealtime()

        val tracker = WearStandaloneMetricsTracker(skiMode = skiMode).also {
            it.start(nowWall)
        }
        metricsTracker = tracker

        val initialState = buildLiveState(tracker.snapshot(nowWall))
        if (!promoteToForegroundSafely(initialState)) {
            isRecording = false
            activeSessionId = null
            metricsTracker = null
            stopSelf()
            return
        }

        WearTelemetryRepository.updateStandaloneState(
            context = applicationContext,
            standalone = initialState,
            requestTileRefresh = true
        )

        val writeChannel = Channel<WearStandaloneTrackPoint>(Channel.UNLIMITED)
        pointWriteChannel = writeChannel
        pointWriterJob?.cancel()
        pointWriterJob = serviceScope.launch(Dispatchers.IO) {
            WearStandaloneStore.beginSession(
                context = applicationContext,
                sessionId = sessionId,
                skiMode = skiMode,
                startedAtEpochMs = nowWall,
                // Always store uniform WGS-84 altitude from Location.getAltitude() so the phone
                // converts every point consistently via PisteLab's offline EGM96 GeoidModel.
                isNativeMslAltitude = false
            )
            for (pt in writeChannel) {
                WearStandaloneStore.appendPoint(pt)
            }
        }

        registerBarometerSensor()
        setupHeartRateObserver()
        startLocationUpdates()
        startElapsedTicker()
    }

    private fun pauseRecordingSession() {
        if (!isRecording || isPaused) return
        val nowWall = System.currentTimeMillis()
        isPaused = true
        metricsTracker?.pause(nowWall)
        heartRateMonitor?.stop()
        latestHeartRateBpm = null

        serviceScope.launch { WearStandaloneStore.flushActiveSession() }

        val liveState = buildLiveState(metricsTracker?.snapshot(nowWall) ?: WearStandaloneLiveMetrics())
        WearTelemetryRepository.updateStandaloneState(
            context = applicationContext,
            standalone = liveState,
            requestTileRefresh = true
        )
        updateNotification(liveState, force = true)
    }

    private fun resumeRecordingSession() {
        if (!isRecording || !isPaused) return
        val nowWall = System.currentTimeMillis()
        isPaused = false
        metricsTracker?.resume(nowWall)
        if (WearTelemetryRepository.state.value.isWatchHrEnabled) {
            startHeartRateIfPermitted()
        }

        val liveState = buildLiveState(metricsTracker?.snapshot(nowWall) ?: WearStandaloneLiveMetrics())
        WearTelemetryRepository.updateStandaloneState(
            context = applicationContext,
            standalone = liveState,
            requestTileRefresh = true
        )
        updateNotification(liveState, force = true)
    }

    private fun stopRecordingSession() {
        if (!isRecording || stopJob?.isActive == true) {
            if (!isRecording) stopSelf()
            return
        }

        val nowWall = System.currentTimeMillis()
        isRecording = false
        isPaused = false
        tickerJob?.cancel()
        fallbackWatchdogJob?.cancel()
        hrPrefObserverJob?.cancel()
        unregisterAllSensorsAndLocation()

        val finalMetrics = metricsTracker?.stop(nowWall) ?: WearStandaloneLiveMetrics()
        val finalState = buildLiveState(finalMetrics)
        metricsTracker = null
        activeSessionId = null

        val writerToAwait = pointWriterJob
        pointWriteChannel?.close()
        pointWriteChannel = null
        pointWriterJob = null

        stopJob = serviceScope.launch {
            try {
                writerToAwait?.join()
                WearStandaloneStore.finishSession(
                    context = applicationContext,
                    endedAtEpochMs = nowWall
                )
            } finally {
                WearTelemetryRepository.onStandaloneSessionFinished(
                    context = applicationContext,
                    finalMetrics = finalState
                )
                runCatching {
                    ServiceCompat.stopForeground(
                        this@WearStandaloneTrackingService,
                        ServiceCompat.STOP_FOREGROUND_REMOVE
                    )
                }
                stopSelf()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (!hasLocationPermission()) return

        val client = LocationServices.getFusedLocationProviderClient(this)
        fusedClient = client

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, LOCATION_INTERVAL_MS)
            .setMinUpdateIntervalMillis(LOCATION_MIN_INTERVAL_MS)
            .setWaitForAccurateLocation(false)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    receivedFusedFix = true
                    onRawLocation(location)
                }
            }
        }
        fusedCallback = callback

        val fusedStarted = runCatching {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener {
                    startLocationManagerFallback()
                }
            true
        }.getOrDefault(false)

        if (!fusedStarted) {
            startLocationManagerFallback()
            return
        }

        // Watchdog: if Fused produces no fix within 12 s on a phone-free watch, also attach
        // Android LocationManager GPS_PROVIDER directly (duplicates filtered by timestamp).
        fallbackWatchdogJob?.cancel()
        fallbackWatchdogJob = serviceScope.launch {
            delay(FUSED_FALLBACK_WATCHDOG_MS)
            if (isActive && isRecording && !receivedFusedFix) {
                startLocationManagerFallback()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationManagerFallback() {
        if (!hasLocationPermission() || fallbackLocationListener != null) return
        val manager = (getSystemService(Context.LOCATION_SERVICE) as? LocationManager) ?: return
        locationManager = manager

        val gpsAvailable = runCatching {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
        if (!gpsAvailable) return

        val listener = LocationListener { location ->
            onRawLocation(location)
        }
        fallbackLocationListener = listener

        runCatching {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                LOCATION_INTERVAL_MS,
                0f,
                listener,
                Looper.getMainLooper()
            )
        }
    }

    private fun onRawLocation(location: Location) {
        if (!isRecording || isPaused) return
        val tracker = metricsTracker ?: return

        val tsMs = if (location.time > 0L) location.time else System.currentTimeMillis()
        // Deduplicate if both Fused and LocationManager fallback are active.
        if (tsMs <= lastProcessedFixEpochMs) return
        lastProcessedFixEpochMs = tsMs

        val nowMono = SystemClock.elapsedRealtime()
        val hrBpm = latestHeartRateBpm?.takeIf {
            (nowMono - latestHeartRateMonoMs) <= HR_STALE_TIMEOUT_MS
        }

        val point = WearStandaloneTrackPoint(
            timestampEpochMs = tsMs,
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = if (location.hasAltitude()) location.altitude else 0.0,
            horizontalAccuracyMeters = if (location.hasAccuracy()) location.accuracy.coerceAtLeast(0f) else 25f,
            speedMps = if (location.hasSpeed()) location.speed.coerceAtLeast(0f) else 0f,
            bearingDeg = if (location.hasBearing()) location.bearing else 0f,
            hasSpeed = location.hasSpeed(),
            pressureHpa = latestPressureHpa,
            heartRateBpm = hrBpm
        )

        val metrics = tracker.onLocationFix(point, nowEpochMs = System.currentTimeMillis())
        val liveState = buildLiveState(metrics)

        val shouldRefreshTile = (metrics.runsCount != lastTileRunsCount) ||
            (nowMono - lastTileUpdateMonoMs) >= TILE_UPDATE_THROTTLE_MS
        if (shouldRefreshTile) {
            lastTileUpdateMonoMs = nowMono
            lastTileRunsCount = metrics.runsCount
        }

        lastLiveStatePublishMonoMs = nowMono
        WearTelemetryRepository.updateStandaloneState(
            context = applicationContext,
            standalone = liveState,
            requestTileRefresh = shouldRefreshTile
        )
        updateNotification(liveState, force = false)

        pointWriteChannel?.trySend(point)
    }

    private fun registerBarometerSensor() {
        val mgr = (getSystemService(Context.SENSOR_SERVICE) as? SensorManager) ?: return
        sensorManager = mgr
        val pressureSensor = mgr.getDefaultSensor(Sensor.TYPE_PRESSURE) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val hpa = event?.values?.firstOrNull() ?: return
                if (hpa.isFinite() && hpa in MIN_VALID_PRESSURE_HPA..MAX_VALID_PRESSURE_HPA) {
                    latestPressureHpa = hpa
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        barometerListener = listener
        runCatching {
            mgr.registerListener(listener, pressureSensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    private fun setupHeartRateObserver() {
        val monitor = WearHeartRateMonitor(
            context = applicationContext,
            onLocalBpmUpdate = { bpm ->
                latestHeartRateBpm = bpm
                if (bpm != null) {
                    latestHeartRateMonoMs = SystemClock.elapsedRealtime()
                }
                WearTelemetryRepository.onLocalWatchHrUpdated(bpm)
            },
            onSendSampleToPhone = { /* Standalone recording stores HR locally into the session track */ }
        )
        heartRateMonitor = monitor

        hrPrefObserverJob?.cancel()
        hrPrefObserverJob = serviceScope.launch {
            WearTelemetryRepository.state.collect { companionState ->
                if (isRecording && !isPaused && companionState.isWatchHrEnabled) {
                    startHeartRateIfPermitted()
                } else {
                    monitor.stop()
                    latestHeartRateBpm = null
                }
            }
        }
    }

    private fun startHeartRateIfPermitted() {
        val monitor = heartRateMonitor ?: return
        if (monitor.isSensorAvailable && monitor.hasBodySensorsPermission()) {
            monitor.start()
        }
    }

    private fun startElapsedTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive && isRecording) {
                delay(1_000L)
                val tracker = metricsTracker ?: break
                val nowMono = SystemClock.elapsedRealtime()
                if (!isPaused && (nowMono - lastLiveStatePublishMonoMs) >= 950L) {
                    lastLiveStatePublishMonoMs = nowMono
                    val liveState = buildLiveState(tracker.snapshot(System.currentTimeMillis()))
                    WearTelemetryRepository.updateStandaloneState(
                        context = applicationContext,
                        standalone = liveState,
                        requestTileRefresh = false
                    )
                    updateNotification(liveState, force = false)
                }
            }
        }
    }

    private fun unregisterAllSensorsAndLocation() {
        fusedCallback?.let { cb ->
            runCatching { fusedClient?.removeLocationUpdates(cb) }
        }
        fusedCallback = null

        fallbackLocationListener?.let { listener ->
            runCatching { locationManager?.removeUpdates(listener) }
        }
        fallbackLocationListener = null

        barometerListener?.let { listener ->
            runCatching { sensorManager?.unregisterListener(listener) }
        }
        barometerListener = null

        heartRateMonitor?.stop()
        heartRateMonitor = null
    }

    private fun buildLiveState(metrics: WearStandaloneLiveMetrics): WearStandaloneLiveState {
        val nowMono = SystemClock.elapsedRealtime()
        val hrBpm = latestHeartRateBpm?.takeIf {
            (nowMono - latestHeartRateMonoMs) <= HR_STALE_TIMEOUT_MS
        }
        return WearStandaloneLiveState(
            isActive = isRecording,
            isPaused = isPaused,
            sessionId = activeSessionId,
            skiMode = activeSkiMode,
            gpsQuality = metrics.gpsQuality,
            currentSpeedMs = metrics.currentSpeedMs,
            maxSpeedMs = metrics.maxSpeedMs,
            verticalDropM = metrics.verticalDropM,
            cleanDistanceM = metrics.cleanDistanceM,
            runsCount = metrics.runsCount,
            altitudeM = metrics.altitudeM,
            heartRateBpm = hrBpm,
            elapsedActiveMs = metrics.elapsedActiveMs,
            activityState = metrics.activityState,
            pointCount = metrics.pointCount
        )
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.wear_notif_channel_recording_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.wear_notif_channel_recording_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun promoteToForegroundSafely(state: WearStandaloneLiveState): Boolean {
        return runCatching {
            ensureNotificationChannel()
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(state),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
            lastNotificationMonoMs = SystemClock.elapsedRealtime()
            true
        }.getOrDefault(false)
    }

    private fun updateNotification(state: WearStandaloneLiveState, force: Boolean) {
        val nowMono = SystemClock.elapsedRealtime()
        if (!force && (nowMono - lastNotificationMonoMs) < NOTIFICATION_UPDATE_THROTTLE_MS) {
            return
        }
        lastNotificationMonoMs = nowMono
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun buildNotification(state: WearStandaloneLiveState): Notification {
        val openAppIntent = Intent(this, WearMainActivity::class.java)
        val contentPi = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val unitSystem = WearTelemetryRepository.state.value.unitSystem
        val isImperial = WearUnitFormatter.isImperial(unitSystem)
        val verticalUnit = getString(if (isImperial) R.string.wear_unit_ft else R.string.wear_unit_m)
        val verticalText = "${WearUnitFormatter.formatVerticalValue(state.verticalDropM, unitSystem)} $verticalUnit"
        val elapsedText = WearUnitFormatter.formatElapsedDuration(state.elapsedActiveMs)

        val title = getString(
            if (state.isPaused) R.string.wear_notif_paused_title else R.string.wear_notif_recording_title
        )
        val body = getString(R.string.wear_notif_recording_body_format, verticalText, elapsedText)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_wear_stat_recording)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    companion object {
        const val CHANNEL_ID = "pistelab_wear_recording"
        const val NOTIFICATION_ID = 2001

        const val ACTION_START = "app.pistelab.wear.action.STANDALONE_START"
        const val ACTION_PAUSE = "app.pistelab.wear.action.STANDALONE_PAUSE"
        const val ACTION_RESUME = "app.pistelab.wear.action.STANDALONE_RESUME"
        const val ACTION_STOP = "app.pistelab.wear.action.STANDALONE_STOP"
        const val EXTRA_SKI_MODE = "extra_ski_mode"

        private const val REQUEST_CODE_OPEN_APP = 2101
        private const val LOCATION_INTERVAL_MS = 1_000L
        private const val LOCATION_MIN_INTERVAL_MS = 500L
        private const val FUSED_FALLBACK_WATCHDOG_MS = 12_000L
        private const val HR_STALE_TIMEOUT_MS = 15_000L
        private const val NOTIFICATION_UPDATE_THROTTLE_MS = 5_000L
        private const val TILE_UPDATE_THROTTLE_MS = 15_000L
        private const val MIN_VALID_PRESSURE_HPA = 250f
        private const val MAX_VALID_PRESSURE_HPA = 1_200f

        fun startRecording(context: Context, skiMode: String) {
            val intent = Intent(context, WearStandaloneTrackingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SKI_MODE, WearSyncCodec.sanitizeSkiMode(skiMode))
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pauseRecording(context: Context) {
            val intent = Intent(context, WearStandaloneTrackingService::class.java).apply {
                action = ACTION_PAUSE
            }
            runCatching { context.startService(intent) }
        }

        fun resumeRecording(context: Context) {
            val intent = Intent(context, WearStandaloneTrackingService::class.java).apply {
                action = ACTION_RESUME
            }
            runCatching { context.startService(intent) }
        }

        fun stopRecording(context: Context) {
            val intent = Intent(context, WearStandaloneTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
