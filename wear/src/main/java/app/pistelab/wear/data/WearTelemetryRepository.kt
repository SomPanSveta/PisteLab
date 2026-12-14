package app.pistelab.wear.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.wear.tiles.TileService
import app.pistelab.wear.tile.PisteLabWearTileService
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Live state of a standalone watch GPS recording session driven by `WearStandaloneTrackingService`.
 */
data class WearStandaloneLiveState(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val sessionId: String? = null,
    val skiMode: String = WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE,
    val gpsQuality: WearGpsQuality = WearGpsQuality.SEARCHING,
    val currentSpeedMs: Double = 0.0,
    val maxSpeedMs: Double = 0.0,
    val verticalDropM: Double = 0.0,
    val cleanDistanceM: Double = 0.0,
    val runsCount: Int = 0,
    val altitudeM: Double = 0.0,
    val heartRateBpm: Int? = null,
    val elapsedActiveMs: Long = 0L,
    val activityState: String = WearLiveTelemetrySnapshot.STATE_IDLE,
    val pointCount: Int = 0
)

/**
 * Tile snapshot wrapper distinguishing whether the active/latest telemetry originates from
 * standalone watch GPS recording or the paired phone companion.
 */
data class WearTileDisplayState(
    val snapshot: WearLiveTelemetrySnapshot?,
    val isStandaloneWatch: Boolean
)

data class WearCompanionState(
    val snapshot: WearLiveTelemetrySnapshot? = null,
    val isPhoneConnected: Boolean = false,
    val isWatchHrEnabled: Boolean = false,
    val localWatchHrBpm: Int? = null,
    val standalone: WearStandaloneLiveState = WearStandaloneLiveState(),
    val selectedSkiMode: String = WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE,
    val pendingSyncCount: Int = 0,
    val isSyncingPending: Boolean = false,
    val unitSystem: String = WearLiveTelemetrySnapshot.UNIT_METRIC
)

/**
 * Shared singleton repository coordinating Wearable Data Layer sync, persistent last-snapshot
 * cache for the Wear OS Tile, standalone watch GPS state, pending offline session uploads,
 * and remote control / heart-rate messaging to the phone.
 */
object WearTelemetryRepository {

    private const val PREFS_NAME = "pistelab_wear_cache"
    private const val KEY_LAST_SNAPSHOT_JSON = "last_snapshot_json"
    private const val KEY_LAST_SNAPSHOT_IS_STANDALONE = "last_snapshot_is_standalone"
    private const val KEY_WATCH_HR_ENABLED = "watch_hr_enabled"
    private const val KEY_SELECTED_SKI_MODE = "selected_ski_mode"
    private const val KEY_UNIT_SYSTEM = "unit_system"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(WearCompanionState())
    val state: StateFlow<WearCompanionState> = _state.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var lastVibratedAlertText: String? = null

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cached = loadPersistedSnapshot(appCtx)
            val hrEnabled = prefs.getBoolean(KEY_WATCH_HR_ENABLED, false)
            val storedMode = WearSyncCodec.sanitizeSkiMode(
                prefs.getString(KEY_SELECTED_SKI_MODE, WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE)
            )
            val storedUnit = prefs.getString(KEY_UNIT_SYSTEM, null)
                ?.let(WearSyncCodec::sanitizeUnitSystem)
                ?: cached?.unitSystem
                ?: defaultUnitSystemForLocale()

            _state.update {
                it.copy(
                    snapshot = cached ?: it.snapshot,
                    isWatchHrEnabled = hrEnabled,
                    selectedSkiMode = storedMode,
                    unitSystem = storedUnit,
                    pendingSyncCount = WearStandaloneStore.pendingSyncCount.value
                )
            }
            initialized = true

            scope.launch {
                WearStandaloneStore.pendingSyncCount.collect { count ->
                    _state.update { prev -> prev.copy(pendingSyncCount = count) }
                }
            }
            scope.launch {
                WearStandaloneStore.recoverInterruptedSessions(appCtx)
            }
        }
    }

    fun loadPersistedSnapshot(context: Context): WearLiveTelemetrySnapshot? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LAST_SNAPSHOT_JSON, null) ?: return null
        return WearSyncCodec.decodeSnapshot(raw)
    }

    fun loadTileDisplayState(context: Context): WearTileDisplayState {
        val current = _state.value
        if (current.standalone.isActive) {
            return WearTileDisplayState(
                snapshot = standaloneToSnapshot(current.standalone, current.unitSystem),
                isStandaloneWatch = true
            )
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LAST_SNAPSHOT_JSON, null)
        val parsed = WearSyncCodec.decodeSnapshot(raw)
        val isStandalone = prefs.getBoolean(KEY_LAST_SNAPSHOT_IS_STANDALONE, false)
        return WearTileDisplayState(
            snapshot = parsed,
            isStandaloneWatch = isStandalone
        )
    }

    fun onIncomingSnapshot(context: Context, snapshot: WearLiveTelemetrySnapshot) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)

        val unitSystem = WearSyncCodec.sanitizeUnitSystem(snapshot.unitSystem)
        val encoded = WearSyncCodec.encodeSnapshot(snapshot)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_SNAPSHOT_JSON, encoded)
            .putBoolean(KEY_LAST_SNAPSHOT_IS_STANDALONE, false)
            .putString(KEY_UNIT_SYSTEM, unitSystem)
            .apply()

        _state.update {
            it.copy(
                snapshot = snapshot,
                isPhoneConnected = true,
                unitSystem = unitSystem
            )
        }

        val incomingAlert = snapshot.safetyAlertText?.trim()?.takeIf { it.isNotEmpty() }
        if (incomingAlert == null) {
            lastVibratedAlertText = null
        } else if (incomingAlert != lastVibratedAlertText) {
            lastVibratedAlertText = incomingAlert
            vibrateForSafetyAlert(appCtx, isCritical = snapshot.safetyAlertCritical)
        }

        requestTileUpdate(appCtx)
    }

    fun updateStandaloneState(
        context: Context,
        standalone: WearStandaloneLiveState,
        requestTileRefresh: Boolean = false
    ) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)

        val unitSystem = _state.value.unitSystem
        _state.update { prev ->
            prev.copy(
                standalone = standalone,
                localWatchHrBpm = if (standalone.isActive) standalone.heartRateBpm else prev.localWatchHrBpm
            )
        }

        if (requestTileRefresh) {
            val tileSnapshot = standaloneToSnapshot(standalone, unitSystem)
            val encoded = WearSyncCodec.encodeSnapshot(tileSnapshot)
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_SNAPSHOT_JSON, encoded)
                .putBoolean(KEY_LAST_SNAPSHOT_IS_STANDALONE, true)
                .apply()
            requestTileUpdate(appCtx)
        }
    }

    fun onStandaloneSessionFinished(
        context: Context,
        finalMetrics: WearStandaloneLiveState
    ) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)

        val unitSystem = _state.value.unitSystem
        val finishedSnapshot = standaloneToSnapshot(
            finalMetrics.copy(isActive = false, isPaused = false),
            unitSystem
        )
        val encoded = WearSyncCodec.encodeSnapshot(finishedSnapshot)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_SNAPSHOT_JSON, encoded)
            .putBoolean(KEY_LAST_SNAPSHOT_IS_STANDALONE, true)
            .apply()

        _state.update { prev ->
            prev.copy(
                standalone = WearStandaloneLiveState(
                    isActive = false,
                    skiMode = prev.selectedSkiMode
                ),
                localWatchHrBpm = null
            )
        }

        requestTileUpdate(appCtx)
    }

    fun cycleSelectedSkiMode(context: Context): String {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        val modes = WearLiveTelemetrySnapshot.SUPPORTED_SKI_MODES
        val current = _state.value.selectedSkiMode
        val idx = modes.indexOf(current)
        val next = modes[(idx + 1).mod(modes.size)]
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_SKI_MODE, next)
            .apply()
        _state.update { it.copy(selectedSkiMode = next) }
        return next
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

    fun onStandaloneAckReceived(context: Context, ack: WearStandaloneAck) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        scope.launch {
            WearStandaloneStore.onAckReceived(appCtx, ack)
            _state.update { it.copy(isPhoneConnected = true) }
        }
    }

    fun retryPendingStandaloneSyncs(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        scope.launch {
            _state.update { it.copy(isSyncingPending = true) }
            try {
                val nodes = runCatching {
                    Wearable.getNodeClient(appCtx).connectedNodes.await()
                }.getOrDefault(emptyList())
                _state.update { it.copy(isPhoneConnected = nodes.isNotEmpty()) }
                WearStandaloneStore.retryPendingSyncs(appCtx)
            } finally {
                _state.update { it.copy(isSyncingPending = false) }
            }
        }
    }

    fun refreshFromPhone(context: Context) {
        val appCtx = context.applicationContext
        ensureInitialized(appCtx)
        scope.launch {
            WearStandaloneStore.refreshPendingCount(appCtx)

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
                if (WearStandaloneStore.pendingSyncCount.value > 0) {
                    WearStandaloneStore.retryPendingSyncs(appCtx)
                }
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

    private fun standaloneToSnapshot(
        standalone: WearStandaloneLiveState,
        unitSystem: String
    ): WearLiveTelemetrySnapshot = WearLiveTelemetrySnapshot(
        isRecording = standalone.isActive,
        isPaused = standalone.isPaused,
        activityState = standalone.activityState,
        currentSpeedMs = standalone.currentSpeedMs,
        maxSpeedMs = standalone.maxSpeedMs,
        verticalDropM = standalone.verticalDropM,
        cleanDistanceM = standalone.cleanDistanceM,
        runsCount = standalone.runsCount,
        altitudeM = standalone.altitudeM,
        heartRateBpm = standalone.heartRateBpm,
        currentPisteLabel = null,
        unitSystem = unitSystem,
        updatedAtEpochMs = System.currentTimeMillis(),
        skiMode = standalone.skiMode
    )

    private fun requestTileUpdate(appContext: Context) {
        runCatching {
            TileService.getUpdater(appContext).requestUpdate(PisteLabWearTileService::class.java)
        }
    }

    private fun vibrateForSafetyAlert(appContext: Context, isCritical: Boolean) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return@runCatching

            val timings = if (isCritical) {
                longArrayOf(0L, 220L, 110L, 220L, 110L, 360L)
            } else {
                longArrayOf(0L, 180L, 120L, 180L)
            }
            val effect = if (vibrator.hasAmplitudeControl()) {
                val amplitudes = if (isCritical) {
                    intArrayOf(0, 255, 0, 255, 0, 255)
                } else {
                    intArrayOf(0, 200, 0, 200)
                }
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            vibrator.vibrate(effect)
        }
    }

    private fun defaultUnitSystemForLocale(): String {
        val country = Locale.getDefault().country.uppercase(Locale.ROOT)
        return if (country == "US" || country == "LR" || country == "MM") {
            WearLiveTelemetrySnapshot.UNIT_IMPERIAL
        } else {
            WearLiveTelemetrySnapshot.UNIT_METRIC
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
