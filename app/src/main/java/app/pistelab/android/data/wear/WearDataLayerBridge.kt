package app.pistelab.android.data.wear

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import app.pistelab.android.data.sensor.LiveTelemetrySnapshot
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.ResolvedMeasurementSystem
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.domain.wear.WearHeartRateSample
import app.pistelab.android.domain.wear.WearLiveTelemetrySnapshot
import app.pistelab.android.domain.wear.WearSyncCodec
import app.pistelab.android.ui.i18n.UnitFormatter
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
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
 * Summary of the most recently synced standalone watch ski session.
 */
data class SyncedWatchSessionSummary(
    val sessionId: String,
    val title: String,
    val syncedAtEpochMs: Long,
    val runsCount: Int = 0,
    val verticalDropMeters: Double = 0.0
)

/**
 * Result of a manual "Check watch sync" action triggered from Settings.
 */
enum class WatchSyncCheckStatus {
    SYNCED_NEW,
    UP_TO_DATE,
    UNAVAILABLE,
    FAILED
}

/**
 * Observable status of the paired Wear OS companion watch on the phone side.
 */
data class WearWatchConnectionState(
    val isWearApiAvailable: Boolean = false,
    val isConnected: Boolean = false,
    val connectedNodeName: String? = null,
    val connectedNodeCount: Int = 0,
    val watchHeartRateBpm: Int? = null,
    val watchHeartRateUpdatedAtMs: Long? = null,
    val lastSyncedWatchSession: SyncedWatchSessionSummary? = null,
    val syncedWatchSessionCount: Int = 0,
    val isCheckingWatchSync: Boolean = false,
    val lastWatchSyncCheckStatus: WatchSyncCheckStatus? = null
)

/**
 * Safe, throttled bridge between PisteLab's phone tracking pipeline and the Wear OS Data Layer.
 *
 * All Google Play Services Wearable calls are defensively wrapped so devices without GMS (e.g.
 * F-Droid / LineageOS / microG without Wearable API) never throw or crash.
 */
@Singleton
class WearDataLayerBridge @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val userPreferencesRepository: UserPreferencesRepository
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _connectionState = MutableStateFlow(loadInitialConnectionState())
    val connectionState: StateFlow<WearWatchConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var cachedMeasurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT

    @Volatile
    private var lastPublishedMonoMs: Long = 0L

    @Volatile
    private var lastPublishedSnapshot: WearLiveTelemetrySnapshot? = null

    @Volatile
    private var activeSafetyAlertText: String? = null

    @Volatile
    private var activeSafetyAlertCritical: Boolean = false

    init {
        scope.launch {
            runCatching {
                userPreferencesRepository.userPreferences.collect { userPrefs ->
                    cachedMeasurementSystem = userPrefs.measurementSystem
                }
            }
        }
    }

    /**
     * Queries connected Wear OS nodes safely and updates [connectionState].
     */
    fun refreshConnectedNodes() {
        scope.launch {
            refreshConnectedNodesSuspend()
        }
    }

    suspend fun refreshConnectedNodesSuspend() {
        if (!isPlayServicesAvailable()) {
            _connectionState.update {
                it.copy(
                    isWearApiAvailable = false,
                    isConnected = false,
                    connectedNodeName = null,
                    connectedNodeCount = 0
                )
            }
            return
        }

        val nodes = runCatching {
            Wearable.getNodeClient(appContext).connectedNodes.await()
        }.getOrNull()

        if (nodes == null) {
            _connectionState.update {
                it.copy(
                    isWearApiAvailable = false,
                    isConnected = false,
                    connectedNodeName = null,
                    connectedNodeCount = 0
                )
            }
            return
        }

        val primaryNode = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
        _connectionState.update { prev ->
            prev.copy(
                isWearApiAvailable = true,
                isConnected = nodes.isNotEmpty(),
                connectedNodeName = primaryNode?.displayName?.takeIf { it.isNotBlank() },
                connectedNodeCount = nodes.size,
                watchHeartRateBpm = if (nodes.isNotEmpty()) prev.watchHeartRateBpm else null,
                watchHeartRateUpdatedAtMs = if (nodes.isNotEmpty()) prev.watchHeartRateUpdatedAtMs else null
            )
        }
    }

    /**
     * Publishes live ski telemetry to Wear OS via `DataClient` on `/pistelab/live_state`.
     * Throttled to ~1.5 s during steady-state GPS ticks, but emitted immediately on lifecycle,
     * activity-state, discipline, run-count, piste, or unit-system changes, or when [force] is `true`.
     */
    fun publishTelemetryIfNeeded(
        snapshot: LiveTelemetrySnapshot,
        currentPisteLabel: String? = snapshot.livePisteContext?.displayLabel?.takeIf { it.isNotBlank() },
        force: Boolean = false
    ) {
        if (!isPlayServicesAvailable()) return

        val nowMono = nowMonotonicMs()
        val nowWall = System.currentTimeMillis()
        val wearSnapshot = mapToWearSnapshot(
            snapshot = snapshot,
            currentPisteLabel = currentPisteLabel,
            nowEpochMs = nowWall
        )

        val previous = lastPublishedSnapshot
        val isSignificantChange = previous == null ||
            previous.isRecording != wearSnapshot.isRecording ||
            previous.isPaused != wearSnapshot.isPaused ||
            previous.activityState != wearSnapshot.activityState ||
            previous.runsCount != wearSnapshot.runsCount ||
            previous.unitSystem != wearSnapshot.unitSystem ||
            previous.currentPisteLabel != wearSnapshot.currentPisteLabel ||
            previous.skiMode != wearSnapshot.skiMode ||
            previous.safetyAlertText != wearSnapshot.safetyAlertText ||
            previous.safetyAlertCritical != wearSnapshot.safetyAlertCritical

        if (!force && !isSignificantChange && (nowMono - lastPublishedMonoMs) < PUBLISH_THROTTLE_MS) {
            return
        }

        publishWearSnapshot(wearSnapshot, nowMono)
    }

    /**
     * Updates the active safety alert banner mirrored to the paired Wear OS watch and immediately
     * republishes the latest telemetry snapshot (bypassing the 1.5 s throttle) whenever the alert
     * text or criticality changes.
     */
    fun updateSafetyAlert(alertText: String?, isCritical: Boolean) {
        val normalizedText = alertText?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedCritical = normalizedText != null && isCritical
        val changed = activeSafetyAlertText != normalizedText ||
            activeSafetyAlertCritical != normalizedCritical

        activeSafetyAlertText = normalizedText
        activeSafetyAlertCritical = normalizedCritical
        if (!changed) return

        if (!isPlayServicesAvailable()) return
        val baseSnapshot = lastPublishedSnapshot ?: return
        val updatedSnapshot = baseSnapshot.copy(
            safetyAlertText = normalizedText,
            safetyAlertCritical = normalizedCritical,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        publishWearSnapshot(updatedSnapshot, nowMonotonicMs())
    }

    private fun publishWearSnapshot(wearSnapshot: WearLiveTelemetrySnapshot, nowMono: Long) {
        lastPublishedMonoMs = nowMono
        lastPublishedSnapshot = wearSnapshot

        val encoded = WearSyncCodec.encodeSnapshot(wearSnapshot)
        scope.launch {
            runCatching {
                val request = PutDataMapRequest.create(WearSyncCodec.PATH_LIVE_STATE).apply {
                    dataMap.putString(WearSyncCodec.DATA_KEY_PAYLOAD, encoded)
                    dataMap.putLong(WearSyncCodec.DATA_KEY_UPDATED_AT, wearSnapshot.updatedAtEpochMs)
                }.asPutDataRequest().setUrgent()

                Wearable.getDataClient(appContext).putDataItem(request).await()
            }
        }
    }

    fun onWatchHeartRateSample(sample: WearHeartRateSample) {
        if (!WearSyncCodec.isValidHeartRateBpm(sample.bpm)) return
        val nowMs = System.currentTimeMillis()
        _connectionState.update { prev ->
            prev.copy(
                isWearApiAvailable = true,
                isConnected = true,
                watchHeartRateBpm = sample.bpm,
                watchHeartRateUpdatedAtMs = nowMs
            )
        }
        if (_connectionState.value.connectedNodeName.isNullOrBlank()) {
            refreshConnectedNodes()
        }
    }

    fun clearWatchHeartRate() {
        _connectionState.update { prev ->
            prev.copy(
                watchHeartRateBpm = null,
                watchHeartRateUpdatedAtMs = null
            )
        }
    }

    /**
     * Records a newly ingested standalone watch ski session in observable state and persists
     * the summary across app restarts.
     */
    fun onStandaloneWatchSessionSynced(
        sessionId: String,
        title: String,
        syncedAtEpochMs: Long,
        runsCount: Int,
        verticalDropMeters: Double
    ) {
        val summary = SyncedWatchSessionSummary(
            sessionId = sessionId,
            title = title,
            syncedAtEpochMs = syncedAtEpochMs,
            runsCount = runsCount.coerceAtLeast(0),
            verticalDropMeters = verticalDropMeters.coerceAtLeast(0.0)
        )
        var nextCount = 1
        _connectionState.update { prev ->
            val alreadyCounted = prev.lastSyncedWatchSession?.sessionId == sessionId
            nextCount = if (alreadyCounted) {
                prev.syncedWatchSessionCount.coerceAtLeast(1)
            } else {
                prev.syncedWatchSessionCount + 1
            }
            prev.copy(
                isWearApiAvailable = true,
                lastSyncedWatchSession = summary,
                syncedWatchSessionCount = nextCount
            )
        }
        runCatching {
            prefs.edit {
                putInt(KEY_SYNCED_COUNT, nextCount)
                putString(KEY_LAST_SYNCED_ID, summary.sessionId)
                putString(KEY_LAST_SYNCED_TITLE, summary.title)
                putLong(KEY_LAST_SYNCED_AT_MS, summary.syncedAtEpochMs)
                putInt(KEY_LAST_SYNCED_RUNS, summary.runsCount)
                putFloat(KEY_LAST_SYNCED_VERTICAL_M, summary.verticalDropMeters.toFloat())
            }
        }
    }

    fun setWatchSyncCheckState(
        isChecking: Boolean,
        resultStatus: WatchSyncCheckStatus? = null
    ) {
        _connectionState.update { prev ->
            prev.copy(
                isCheckingWatchSync = isChecking,
                lastWatchSyncCheckStatus = if (isChecking) prev.lastWatchSyncCheckStatus else resultStatus
            )
        }
    }

    fun isPlayServicesAvailable(): Boolean = runCatching {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(appContext) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    private fun loadInitialConnectionState(): WearWatchConnectionState {
        return runCatching {
            val count = prefs.getInt(KEY_SYNCED_COUNT, 0).coerceAtLeast(0)
            val lastId = prefs.getString(KEY_LAST_SYNCED_ID, null)?.takeIf { it.isNotBlank() }
            val lastTitle = prefs.getString(KEY_LAST_SYNCED_TITLE, null)?.takeIf { it.isNotBlank() }
            val lastAt = prefs.getLong(KEY_LAST_SYNCED_AT_MS, 0L)
            val lastRuns = prefs.getInt(KEY_LAST_SYNCED_RUNS, 0).coerceAtLeast(0)
            val lastVert = prefs.getFloat(KEY_LAST_SYNCED_VERTICAL_M, 0f).toDouble().coerceAtLeast(0.0)
            val summary = if (lastId != null && lastTitle != null && lastAt > 0L) {
                SyncedWatchSessionSummary(
                    sessionId = lastId,
                    title = lastTitle,
                    syncedAtEpochMs = lastAt,
                    runsCount = lastRuns,
                    verticalDropMeters = lastVert
                )
            } else {
                null
            }
            WearWatchConnectionState(
                lastSyncedWatchSession = summary,
                syncedWatchSessionCount = count
            )
        }.getOrDefault(WearWatchConnectionState())
    }

    private fun mapToWearSnapshot(
        snapshot: LiveTelemetrySnapshot,
        currentPisteLabel: String?,
        nowEpochMs: Long
    ): WearLiveTelemetrySnapshot {
        val isRecording = snapshot.status == RecordingLifecycleStatus.RECORDING ||
            snapshot.status == RecordingLifecycleStatus.PAUSED
        val isPaused = snapshot.status == RecordingLifecycleStatus.PAUSED
        val stateName = when (snapshot.activityState) {
            ActivityState.SKIING -> WearLiveTelemetrySnapshot.STATE_SKIING
            ActivityState.LIFT -> WearLiveTelemetrySnapshot.STATE_LIFT
            ActivityState.QUEUE -> WearLiveTelemetrySnapshot.STATE_QUEUE
            ActivityState.SKINNING -> WearLiveTelemetrySnapshot.STATE_SKINNING
            ActivityState.IDLE, ActivityState.UNKNOWN -> WearLiveTelemetrySnapshot.STATE_IDLE
        }
        val resolvedUnits = UnitFormatter.resolveMeasurementSystem(cachedMeasurementSystem)
        val unitSystem = if (resolvedUnits == ResolvedMeasurementSystem.IMPERIAL) {
            WearLiveTelemetrySnapshot.UNIT_IMPERIAL
        } else {
            WearLiveTelemetrySnapshot.UNIT_METRIC
        }

        return WearLiveTelemetrySnapshot(
            isRecording = isRecording,
            isPaused = isPaused,
            activityState = stateName,
            currentSpeedMs = snapshot.currentSpeedMps.toDouble().coerceAtLeast(0.0),
            maxSpeedMs = snapshot.maxSpeedMps.toDouble().coerceAtLeast(0.0),
            verticalDropM = snapshot.totalDescentMeters.coerceAtLeast(0.0),
            cleanDistanceM = snapshot.skiDistanceMeters.coerceAtLeast(0.0),
            runsCount = snapshot.runCount.coerceAtLeast(0),
            altitudeM = snapshot.currentAltitudeMeters ?: 0.0,
            heartRateBpm = snapshot.currentHeartRateBpm?.takeIf(WearSyncCodec::isValidHeartRateBpm),
            currentPisteLabel = currentPisteLabel?.trim()?.takeIf { it.isNotEmpty() },
            unitSystem = unitSystem,
            updatedAtEpochMs = nowEpochMs,
            skiMode = snapshot.activeMode.dbValue,
            safetyAlertText = activeSafetyAlertText,
            safetyAlertCritical = activeSafetyAlertCritical
        )
    }

    private fun nowMonotonicMs(): Long {
        val elapsed = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        return if (elapsed > 0L) elapsed else System.currentTimeMillis()
    }

    companion object {
        private const val PUBLISH_THROTTLE_MS = 1_500L
        private const val PREFS_NAME = "pistelab_wear_bridge_prefs"
        private const val KEY_SYNCED_COUNT = "synced_watch_session_count"
        private const val KEY_LAST_SYNCED_ID = "last_synced_watch_id"
        private const val KEY_LAST_SYNCED_TITLE = "last_synced_watch_title"
        private const val KEY_LAST_SYNCED_AT_MS = "last_synced_watch_at_ms"
        private const val KEY_LAST_SYNCED_RUNS = "last_synced_watch_runs"
        private const val KEY_LAST_SYNCED_VERTICAL_M = "last_synced_watch_vertical_m"
    }
}
