package app.pistelab.android.data.wear

import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.wear.WearControlCommand
import app.pistelab.android.domain.wear.WearSyncCodec
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import java.nio.charset.StandardCharsets
import javax.inject.Inject

/**
 * Receives Wear OS remote control commands (`/pistelab/cmd`) and watch optical heart-rate samples
 * (`/pistelab/hr`) from a paired Wear OS watch and routes them into [TrackingSessionController].
 */
@AndroidEntryPoint
class WearPhoneListenerService : WearableListenerService() {

    @Inject
    lateinit var trackingSessionController: TrackingSessionController

    @Inject
    lateinit var wearDataLayerBridge: WearDataLayerBridge

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val payload = runCatching {
            String(messageEvent.data, StandardCharsets.UTF_8)
        }.getOrNull() ?: return

        handleIncomingPayload(path = messageEvent.path, payload = payload)
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        runCatching {
            for (event in dataEvents) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                val path = event.dataItem.uri.path ?: continue
                val payload = runCatching {
                    DataMapItem.fromDataItem(event.dataItem)
                        .dataMap
                        .getString(WearSyncCodec.DATA_KEY_PAYLOAD)
                }.getOrNull() ?: continue
                handleIncomingPayload(path = path, payload = payload)
            }
        }
    }

    private fun handleIncomingPayload(path: String, payload: String) {
        when (path) {
            WearSyncCodec.PATH_COMMAND -> {
                val command = WearSyncCodec.decodeCommand(payload) ?: return
                dispatchCommand(command)
            }
            WearSyncCodec.PATH_HEART_RATE -> {
                val sample = WearSyncCodec.decodeHeartRateSample(payload) ?: return
                wearDataLayerBridge.onWatchHeartRateSample(sample)
                trackingSessionController.onWatchHeartRateSample(sample)
            }
        }
    }

    private fun dispatchCommand(command: WearControlCommand) {
        when (command) {
            WearControlCommand.START -> {
                if (trackingSessionController.snapshot.value.status == RecordingLifecycleStatus.IDLE_READY) {
                    trackingSessionController.startTrackingService()
                }
                trackingSessionController.requestWearSync()
            }
            WearControlCommand.PAUSE -> {
                trackingSessionController.pauseTrackingService()
            }
            WearControlCommand.RESUME -> {
                trackingSessionController.resumeTrackingService()
            }
            WearControlCommand.STOP -> {
                trackingSessionController.stopTrackingService()
            }
            WearControlCommand.REQUEST_SYNC -> {
                wearDataLayerBridge.refreshConnectedNodes()
                trackingSessionController.requestWearSync()
            }
        }
    }
}
