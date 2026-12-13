package app.pistelab.android.data.wear

import android.content.Context
import android.os.SystemClock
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
 * Observable status of the paired Wear OS companion watch on the phone side.
 */
data class WearWatchConnectionState(
    val isWearApiAvailable: Boolean = false,
    val isConnected: Boolean = false,
    val connectedNodeName: String? = null,
    val connectedNodeCount: Int = 0,
    val watchHeartRateBpm: Int? = null,
    val watchHeartRateUpdatedAtMs: Long? = null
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

    private val _connectionState = MutableStateFlow(WearWatchConnectionState())
    val connectionState: StateFlow<WearWatchConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var cachedMeasurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT

    @Volatile
    private var lastPublishedMonoMs: Long = 0L

    @Volatile
    private var lastPublishedSnapshot: WearLiveTelemetrySnapshot? = null

    init {
        scope.launch {
            runCatching {
                userPreferencesRepository.userPreferences.collect { prefs ->
                    cachedMeasurementSystem = prefs.measurementSystem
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
     * activity-state, run-count, piste, or unit-system changes, or when [force] is `true`.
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
            previous.currentPisteLabel != wearSnapshot.currentPisteLabel

        if (!force && !isSignificantChange && (nowMono - lastPublishedMonoMs) < PUBLISH_THROTTLE_MS) {
            return
        }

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
            updatedAtEpochMs = nowEpochMs
        )
    }

    private fun isPlayServicesAvailable(): Boolean = runCatching {
        GoogleApiAvailability.getInstance()
            .isGooglePlayServicesAvailable(appContext) == ConnectionResult.SUCCESS
    }.getOrDefault(false)

    private fun nowMonotonicMs(): Long {
        val elapsed = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        return if (elapsed > 0L) elapsed else System.currentTimeMillis()
    }

    companion object {
        private const val PUBLISH_THROTTLE_MS = 1_500L
    }
}
