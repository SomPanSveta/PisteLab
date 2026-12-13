package app.pistelab.wear.service

import app.pistelab.wear.data.WearSyncCodec
import app.pistelab.wear.data.WearTelemetryRepository
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import java.nio.charset.StandardCharsets

/**
 * Receives live ski telemetry snapshots pushed from the PisteLab phone app on
 * `/pistelab/live_state` via DataClient or MessageClient and updates the companion state & Tile.
 */
class WearWatchListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        runCatching {
            for (event in dataEvents) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                val path = event.dataItem.uri.path ?: continue
                if (path != WearSyncCodec.PATH_LIVE_STATE) continue

                val payload = runCatching {
                    DataMapItem.fromDataItem(event.dataItem)
                        .dataMap
                        .getString(WearSyncCodec.DATA_KEY_PAYLOAD)
                }.getOrNull() ?: continue

                val snapshot = WearSyncCodec.decodeSnapshot(payload) ?: continue
                WearTelemetryRepository.onIncomingSnapshot(applicationContext, snapshot)
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path != WearSyncCodec.PATH_LIVE_STATE) return
        val payload = runCatching {
            String(messageEvent.data, StandardCharsets.UTF_8)
        }.getOrNull() ?: return
        val snapshot = WearSyncCodec.decodeSnapshot(payload) ?: return
        WearTelemetryRepository.onIncomingSnapshot(applicationContext, snapshot)
    }
}
