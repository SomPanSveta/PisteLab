package app.pistelab.android.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf

/**
 * Barometric pressure data source (`Sensor.TYPE_PRESSURE`, SI units `hPa`).
 * Applies a 7-sample rolling median window so transient pressure spikes caused by gripping/moving
 * a sealed IP67/IP68 smartphone in the hand or brief wind gusts are rejected before elevation fusion.
 * Safely emits `null` when the device hardware does not include a barometer.
 */
@Singleton
class BarometerDataSource @Inject constructor(
    @param:ApplicationContext private val context: Context
) {

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val pressureSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_PRESSURE)

    val isBarometerAvailable: Boolean
        get() = pressureSensor != null

    fun observePressureHpa(): Flow<Float?> {
        val manager = sensorManager
        val sensor = pressureSensor
        if (manager == null || sensor == null) {
            return flowOf(null)
        }

        return callbackFlow {
            val ringBuffer = FloatArray(PRESSURE_MEDIAN_WINDOW_SIZE)
            val scratchBuffer = FloatArray(PRESSURE_MEDIAN_WINDOW_SIZE)
            var count = 0
            var writeIndex = 0
            var lastSentHpa = Float.NaN

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    val hpa = event?.values?.firstOrNull() ?: return
                    if (hpa.isFinite() && hpa in MIN_VALID_HPA..MAX_VALID_HPA) {
                        ringBuffer[writeIndex] = hpa
                        writeIndex = (writeIndex + 1) % PRESSURE_MEDIAN_WINDOW_SIZE
                        if (count < PRESSURE_MEDIAN_WINDOW_SIZE) count++

                        val median = computeMedianFromArray(ringBuffer, count, scratchBuffer)
                        if (lastSentHpa.isNaN() || abs(median - lastSentHpa) >= DEADBAND_HPA) {
                            lastSentHpa = median
                            trySend(median)
                        }
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            val registered = runCatching {
                manager.registerListener(
                    listener,
                    sensor,
                    SensorManager.SENSOR_DELAY_NORMAL
                )
            }.getOrDefault(false)

            if (!registered) {
                trySend(null)
                close()
                return@callbackFlow
            }

            awaitClose {
                runCatching { manager.unregisterListener(listener) }
            }
        }
    }

    companion object {
        private const val PRESSURE_MEDIAN_WINDOW_SIZE = 7
        private const val MIN_VALID_HPA = 300f
        private const val MAX_VALID_HPA = 1_150f
        private const val DEADBAND_HPA = 0.005f

        internal fun computeMedianFloat(samples: Collection<Float>): Float {
            val size = samples.size
            if (size == 0) return 0f
            val source = FloatArray(size)
            var idx = 0
            for (v in samples) {
                source[idx++] = v
            }
            return computeMedianFromArray(source, size, FloatArray(size))
        }

        private fun computeMedianFromArray(
            source: FloatArray,
            size: Int,
            scratch: FloatArray
        ): Float {
            for (i in 0 until size) {
                val key = source[i]
                var j = i - 1
                while (j >= 0 && scratch[j] > key) {
                    scratch[j + 1] = scratch[j]
                    j--
                }
                scratch[j + 1] = key
            }
            val mid = size / 2
            return if (size % 2 == 1) {
                scratch[mid]
            } else {
                0.5f * (scratch[mid - 1] + scratch[mid])
            }
        }
    }
}
