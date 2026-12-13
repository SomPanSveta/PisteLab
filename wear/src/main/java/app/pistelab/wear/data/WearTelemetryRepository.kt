package app.pistelab.wear.data

import android.content.Context
import android.net.Uri
import androidx.wear.tiles.TileService
import app.pistelab.wear.tile.PisteLabWearTileService
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class WearCompanionState(
    val snapshot: WearLiveTelemetrySnapshot? = null,
    val isPhoneConnected: Boolean = false,
    val isWatchHrEnabled: Boolean = false,
    val localWatchHrBpm: Int? = null
)

/**
 * Shared singleton repository coordinating Wearable Data Layer sync, persistent last-snapshot
 * cache for the Wear OS Tile, and remote control / heart-rate messaging to the phone.
 */
object WearTelemetryRepository {

    private const val PREFS_NAME = "pistelab_wear_cache"
    private const val KEY_LAST_SNAPSHOT_JSON = "last_snapshot_json"
    private const val KEY_WATCH_HR_ENABLED = "watch_hr_enabled"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(WearCompanionState())
    val state: StateFlow<WearCompanionState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            val cached = loadPersistedSnapshot(appCtx)
            val hrEnabled = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_WATCH_HR_ENABLED, false)
            _state.update {
                it.copy(
                    snapshot = cached ?: it.snapshot,
                    isWatchHrEnabled = hrEnabled
                )
            }
            initialized = true
        }
    }

    fun loadPersistedSnapshot(context: Context): WearLiveTelemetrySnapshot? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LAST_SNAPSHOT_JSON, null) ?: return null
        return WearSyncCodec.decodeSnapshot(raw)
    }

    fun onIncomingSnapshot(context: Context, snapshot: WearLiveTelemetrySnapshot) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)

        val encoded = WearSyncCodec.encodeSnapshot(snapshot)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_SNAPSHOT_JSON, encoded)
            .apply()

        _state.update {
            it.copy(
                snapshot = snapshot,
                isPhoneConnected = true
            )
        }

        runCatching {
            TileService.getUpdater(appCtx).requestUpdate(PisteLabWearTileService::class.java)
        }
    }

    fun setWatchHrEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WATCH_HR_ENABLED, enabled)
            .apply()
        _state.update {
            it.copy(
                isWatchHrEnabled = enabled,
                localWatchHrBpm = if (enabled) it.localWatchHrBpm else null
            )
        }
    }

    fun onLocalWatchHrUpdated(bpm: Int?) {
        _state.update { it.copy(localWatchHrBpm = bpm) }
    }

    fun refreshFromPhone(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        scope.launch {
            val nodes = runCatching {
                Wearable.getNodeClient(appCtx).connectedNodes.await()
            }.getOrDefault(emptyList())

            _state.update { it.copy(isPhoneConnected = nodes.isNotEmpty()) }

            // Read latest persisted DataItem from /pistelab/live_state if present.
            runCatching {
                val uri = Uri.Builder()
                    .scheme("wear")
                    .path(WearSyncCodec.PATH_LIVE_STATE)
                    .build()
                val items = Wearable.getDataClient(appCtx).getDataItems(uri).await()
                try {
                    var latest: WearLiveTelemetrySnapshot? = null
                    for (item in items) {
                        val raw = DataMapItem.fromDataItem(item)
                            .dataMap
                            .getString(WearSyncCodec.DATA_KEY_PAYLOAD)
                        val parsed = WearSyncCodec.decodeSnapshot(raw) ?: continue
                        if (latest == null || parsed.updatedAtEpochMs >= latest.updatedAtEpochMs) {
                            latest = parsed
                        }
                    }
                    if (latest != null) {
                        onIncomingSnapshot(appCtx, latest)
                    }
                } finally {
                    items.release()
                }
            }

            if (nodes.isNotEmpty()) {
                sendCommandInternal(appCtx, WearControlCommand.REQUEST_SYNC)
            }
        }
    }

    fun sendCommand(context: Context, command: WearControlCommand) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        scope.launch {
            sendCommandInternal(appCtx, command)
        }
    }

    fun sendHeartRateSample(context: Context, sample: WearHeartRateSample) {
        val encoded = WearSyncCodec.encodeHeartRateSample(sample) ?: return
        val appCtx = context.applicationContext
        scope.launch {
            sendPayloadToConnectedNodes(
                context = appCtx,
                path = WearSyncCodec.PATH_HEART_RATE,
                payload = encoded
            )
        }
    }

    private suspend fun sendCommandInternal(context: Context, command: WearControlCommand) {
        val encoded = WearSyncCodec.encodeCommand(command)
        sendPayloadToConnectedNodes(
            context = context,
            path = WearSyncCodec.PATH_COMMAND,
            payload = encoded
        )
    }

    private suspend fun sendPayloadToConnectedNodes(
        context: Context,
        path: String,
        payload: String
    ) {
        val nodes = runCatching {
            Wearable.getNodeClient(context).connectedNodes.await()
        }.getOrDefault(emptyList())

        _state.update { it.copy(isPhoneConnected = nodes.isNotEmpty()) }
        if (nodes.isEmpty()) return

        val bytes = payload.toByteArray(StandardCharsets.UTF_8)
        val messageClient = Wearable.getMessageClient(context)
        for (node in nodes) {
            runCatching {
                messageClient.sendMessage(node.id, path, bytes).await()
            }
        }
    }
}
