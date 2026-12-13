package app.pistelab.wear

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pistelab.wear.data.WearHeartRateMonitor
import app.pistelab.wear.data.WearTelemetryRepository
import app.pistelab.wear.ui.PisteLabWearApp

/**
 * Main Wear OS companion activity rendering PisteLab's live OLED ski HUD, remote controls,
 * and optional watch optical heart-rate streaming to the paired phone.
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

            val bodySensorsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                WearTelemetryRepository.setWatchHrEnabled(applicationContext, granted)
                if (granted && state.snapshot?.isRecording == true && state.snapshot?.isPaused == false) {
                    heartRateMonitor.start()
                } else {
                    heartRateMonitor.stop()
                }
            }

            // Stream watch optical HR strictly while recording is active (not paused) and toggled on.
            val shouldStreamHr = state.isWatchHrEnabled &&
                state.snapshot?.isRecording == true &&
                state.snapshot?.isPaused == false

            LaunchedEffect(shouldStreamHr) {
                if (shouldStreamHr && heartRateMonitor.hasBodySensorsPermission()) {
                    heartRateMonitor.start()
                } else {
                    heartRateMonitor.stop()
                }
            }

            PisteLabWearApp(
                state = state,
                isHrSensorAvailable = heartRateMonitor.isSensorAvailable,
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
}
