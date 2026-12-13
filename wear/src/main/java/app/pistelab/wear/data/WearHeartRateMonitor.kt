package app.pistelab.wear.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure, testable battery-friendly heart-rate sample validator and throttler.
 *
 * Filters non-physiological BPM values (`< 30` or `> 240`) and emits at most once every
 * [minIntervalMs] unless the BPM changes by at least [significantDeltaBpm] after a short guard,
 * or once every [maxHeartbeatIntervalMs] as a liveness heartbeat.
 */
class WearHeartRateThrottler(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val significantDeltaBpm: Int = DEFAULT_SIGNIFICANT_DELTA_BPM,
    private val deltaMinIntervalMs: Long = DEFAULT_DELTA_MIN_INTERVAL_MS,
    private val maxHeartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS
) {
    private var lastEmittedBpm: Int? = null
    private var lastEmittedEpochMs: Long = 0L

    fun accept(rawBpmFloat: Float, nowEpochMs: Long): WearHeartRateSample? {
        if (!rawBpmFloat.isFinite()) return null
        val bpm = rawBpmFloat.roundToInt()
        return accept(bpm, nowEpochMs)
    }

    fun accept(bpm: Int, nowEpochMs: Long): WearHeartRateSample? {
        if (!WearSyncCodec.isValidHeartRateBpm(bpm)) return null
        val prevBpm = lastEmittedBpm
        val elapsed = nowEpochMs - lastEmittedEpochMs

        val shouldEmit = when {
            prevBpm == null -> true
            elapsed >= maxHeartbeatIntervalMs -> true
            elapsed >= minIntervalMs && bpm != prevBpm -> true
            elapsed >= deltaMinIntervalMs && abs(bpm - prevBpm) >= significantDeltaBpm -> true
            else -> false
        }

        if (!shouldEmit) return null

        lastEmittedBpm = bpm
        lastEmittedEpochMs = nowEpochMs
        return WearHeartRateSample(bpm = bpm, timestampEpochMs = nowEpochMs)
    }

    fun reset() {
        lastEmittedBpm = null
        lastEmittedEpochMs = 0L
    }

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 3_000L
        const val DEFAULT_SIGNIFICANT_DELTA_BPM = 4
        const val DEFAULT_DELTA_MIN_INTERVAL_MS = 1_500L
        const val DEFAULT_HEARTBEAT_INTERVAL_MS = 8_000L
    }
}

/**
 * Battery-friendly optical heart-rate sensor listener (`Sensor.TYPE_HEART_RATE`,
 * `SENSOR_DELAY_NORMAL`) that streams validated, throttled HR samples to the paired phone.
 */
class WearHeartRateMonitor(
    private val context: Context,
    private val onLocalBpmUpdate: (Int?) -> Unit,
    private val onSendSampleToPhone: (WearHeartRateSample) -> Unit
) {
    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val heartRateSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_HEART_RATE)

    private val throttler = WearHeartRateThrottler()
    private var isListening = false

    val isSensorAvailable: Boolean
        get() = heartRateSensor != null

    fun hasBodySensorsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BODY_SENSORS
        ) == PackageManager.PERMISSION_GRANTED

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val raw = event?.values?.firstOrNull() ?: return
            if (!raw.isFinite()) return
            val rounded = raw.roundToInt()
            if (!WearSyncCodec.isValidHeartRateBpm(rounded)) return

            onLocalBpmUpdate(rounded)
            val sample = throttler.accept(rounded, System.currentTimeMillis())
            if (sample != null) {
                onSendSampleToPhone(sample)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            if (accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT) {
                onLocalBpmUpdate(null)
            }
        }
    }

    fun start(): Boolean {
        if (isListening) return true
        val sensor = heartRateSensor ?: return false
        val mgr = sensorManager ?: return false
        if (!hasBodySensorsPermission()) return false

        throttler.reset()
        val registered = runCatching {
            mgr.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }.getOrDefault(false)
        isListening = registered
        return registered
    }

    fun stop() {
        if (!isListening) return
        isListening = false
        runCatching { sensorManager?.unregisterListener(listener) }
        throttler.reset()
        onLocalBpmUpdate(null)
    }
}
