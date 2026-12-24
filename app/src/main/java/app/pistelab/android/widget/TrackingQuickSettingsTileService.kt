package app.pistelab.android.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.net.toUri
import app.pistelab.android.MainActivity
import app.pistelab.android.R
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import dagger.hilt.android.EntryPointAccessors

/**
 * Android Quick Settings Tile allowing 1-tap start/pause/resume or quick opening of PisteLab
 * live ski tracking straight from the notification shade with ski gloves on.
 */
class TrackingQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisuals()
    }

    override fun onClick() {
        super.onClick()
        val controller = runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext,
                PisteLabWidgetEntryPoint::class.java
            ).trackingSessionController()
        }.getOrNull()

        val status = controller?.snapshot?.value?.status ?: RecordingLifecycleStatus.IDLE_READY
        when (status) {
            RecordingLifecycleStatus.RECORDING -> {
                controller?.pauseTrackingService()
                refreshTileVisuals()
            }
            RecordingLifecycleStatus.PAUSED -> {
                controller?.resumeTrackingService()
                refreshTileVisuals()
            }
            RecordingLifecycleStatus.IDLE_READY,
            RecordingLifecycleStatus.SAVING -> {
                if (controller?.hasFineLocationPermission() == true &&
                    status == RecordingLifecycleStatus.IDLE_READY
                ) {
                    controller.startTrackingService(
                        simulation = false,
                        mode = controller.cachedDefaultSkiModeOrNull()
                    )
                }
                openLiveTrackingActivity()
            }
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openLiveTrackingActivity() {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "pistelab://tracking".toUri()
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                applicationContext,
                REQ_QS_OPEN,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refreshTileVisuals() {
        val tile = qsTile ?: return
        val status = runCatching {
            EntryPointAccessors.fromApplication(
                applicationContext,
                PisteLabWidgetEntryPoint::class.java
            ).trackingSessionController().snapshot.value.status
        }.getOrDefault(RecordingLifecycleStatus.IDLE_READY)

        tile.label = getString(R.string.qs_tile_label)
        when (status) {
            RecordingLifecycleStatus.RECORDING -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.widget_status_recording)
                }
            }
            RecordingLifecycleStatus.PAUSED -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.state_badge_paused)
                }
            }
            RecordingLifecycleStatus.SAVING -> {
                tile.state = Tile.STATE_UNAVAILABLE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.tracking_status_saving)
                }
            }
            RecordingLifecycleStatus.IDLE_READY -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.widget_status_ready)
                }
            }
        }
        tile.updateTile()
    }

    companion object {
        private const val REQ_QS_OPEN = 4103

        fun requestListeningUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, TrackingQuickSettingsTileService::class.java)
                )
            }
        }
    }
}
