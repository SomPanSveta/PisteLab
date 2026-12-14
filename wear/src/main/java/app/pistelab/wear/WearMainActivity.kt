package app.pistelab.wear

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.wear.data.WearHeartRateMonitor
import app.pistelab.wear.data.WearTelemetryRepository
import app.pistelab.wear.service.WearStandaloneTrackingService
import app.pistelab.wear.ui.PisteLabWearApp

/**
 * Main Wear OS activity supporting both:
 * 1. Standalone phone-free watch GPS ski recording ([WearStandaloneTrackingService]) with automatic
 *    offline queue & sync back to the paired phone, and
 * 2. Companion live OLED ski HUD, remote controls, and wrist heart-rate streaming for phone sessions.
 */
class WearMainActivity : ComponentActivity() {

    private lateinit var heartRateMonitor: WearHeartRateMonitor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WearTelemetryRepository.ensureInitialized(applicationContext)
        heartRateMonitor = WearHeartRateMonitor(
            context = applicationContext,
            onLocalBpmUpdate = { bpm -> WearTelemetryRepository.onLocalWatchHrUpdated(bpm) },
            onSendSampleToPhone = { sample ->
                WearTelemetryRepository.sendHeartRateSample(applicationContext, sample)
            }
        )

        setContent {
            val state by WearTelemetryRepository.state.collectAsStateWithLifecycle()
            var locationPermissionDenied by remember { mutableStateOf(false) }

            val bodySensorsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                WearTelemetryRepository.setWatchHrEnabled(applicationContext, granted)
                val phoneRecording = !state.standalone.isActive &&
                    state.snapshot?.isRecording == true &&
                    state.snapshot?.isPaused == false
                if (granted && phoneRecording) {
                    heartRateMonitor.start()
                } else {
                    heartRateMonitor.stop()
                }
            }

            val standalonePermissionsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    hasFineLocationPermission()
                if (locationGranted) {
                    locationPermissionDenied = false
                    WearStandaloneTrackingService.startRecording(
                        context = applicationContext,
                        skiMode = state.selectedSkiMode
                    )
                } else {
                    locationPermissionDenied = true
                }
            }

            // Stream watch optical HR to the phone strictly during companion phone recordings;
            // during standalone watch recording, WearStandaloneTrackingService owns the HR sensor.
            val shouldStreamCompanionHr = state.isWatchHrEnabled &&
                !state.standalone.isActive &&
                state.snapshot?.isRecording == true &&
                state.snapshot?.isPaused == false

            LaunchedEffect(shouldStreamCompanionHr) {
                if (shouldStreamCompanionHr && heartRateMonitor.hasBodySensorsPermission()) {
                    heartRateMonitor.start()
                } else {
                    heartRateMonitor.stop()
                }
            }

            PisteLabWearApp(
                state = state,
                isHrSensorAvailable = heartRateMonitor.isSensorAvailable,
                locationPermissionDenied = locationPermissionDenied,
                onStartStandalone = {
                    val missing = buildRequiredStandalonePermissions()
                    if (missing.isEmpty()) {
                        locationPermissionDenied = false
                        WearStandaloneTrackingService.startRecording(
                            context = applicationContext,
                            skiMode = state.selectedSkiMode
                        )
                    } else {
                        standalonePermissionsLauncher.launch(missing)
                    }
                },
                onPauseStandalone = {
                    WearStandaloneTrackingService.pauseRecording(applicationContext)
                },
                onResumeStandalone = {
                    WearStandaloneTrackingService.resumeRecording(applicationContext)
                },
                onStopStandalone = {
                    WearStandaloneTrackingService.stopRecording(applicationContext)
                },
                onCycleSkiMode = {
                    WearTelemetryRepository.cycleSelectedSkiMode(applicationContext)
                },
                onSyncPendingStandalone = {
                    WearTelemetryRepository.retryPendingStandaloneSyncs(applicationContext)
                },
                onSendCommand = { cmd ->
                    WearTelemetryRepository.sendCommand(applicationContext, cmd)
                },
                onToggleWatchHr = { enable ->
                    if (!enable) {
                        WearTelemetryRepository.setWatchHrEnabled(applicationContext, false)
                        heartRateMonitor.stop()
                    } else if (heartRateMonitor.hasBodySensorsPermission()) {
                        WearTelemetryRepository.setWatchHrEnabled(applicationContext, true)
                    } else {
                        bodySensorsLauncher.launch(Manifest.permission.BODY_SENSORS)
                    }
                },
                onRefreshSync = {
                    WearTelemetryRepository.refreshFromPhone(applicationContext)
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        WearTelemetryRepository.refreshFromPhone(applicationContext)
    }

    override fun onDestroy() {
        if (::heartRateMonitor.isInitialized) {
            heartRateMonitor.stop()
        }
        super.onDestroy()
    }

    private fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    private fun buildRequiredStandalonePermissions(): Array<String> {
        val needed = ArrayList<String>(2)
        if (!hasFineLocationPermission()) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        return needed.toTypedArray()
    }
}
