package app.pistelab.wear.service

import app.pistelab.wear.data.WearStandaloneSessionCodec
import app.pistelab.wear.data.WearSyncCodec
import app.pistelab.wear.data.WearTelemetryRepository
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import java.nio.charset.StandardCharsets

/**
 * Receives live ski telemetry snapshots (`/pistelab/live_state`) and standalone watch session
 * sync acknowledgements (`/pistelab/standalone_ack`) pushed from the PisteLab phone app.
 */
class WearWatchListenerService : WearableListenerService() {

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

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val payload = runCatching {
            String(messageEvent.data, StandardCharsets.UTF_8)
        }.getOrNull() ?: return
        handleIncomingPayload(path = messageEvent.path, payload = payload)
    }

    private fun handleIncomingPayload(path: String, payload: String) {
        when (path) {
            WearSyncCodec.PATH_LIVE_STATE -> {
                val snapshot = WearSyncCodec.decodeSnapshot(payload) ?: return
                WearTelemetryRepository.onIncomingSnapshot(applicationContext, snapshot)
            }
            WearSyncCodec.PATH_STANDALONE_ACK -> {
                val ack = WearStandaloneSessionCodec.decodeAck(payload) ?: return
                WearTelemetryRepository.onStandaloneAckReceived(applicationContext, ack)
            }
        }
    }
}
