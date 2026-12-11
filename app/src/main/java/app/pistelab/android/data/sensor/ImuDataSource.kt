package app.pistelab.android.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest

data class RawImuFrame(
    val timestampEpochMs: Long,
    val linearAccelX: Float,
    val linearAccelY: Float,
    val linearAccelZ: Float,
    val quatX: Float,
    val quatY: Float,
    val quatZ: Float,
    val quatW: Float
)

/**
 * Streams linear acceleration (`TYPE_LINEAR_ACCELERATION`) and 3D orientation quaternions
 * (`TYPE_ROTATION_VECTOR` / fallback `TYPE_GAME_ROTATION_VECTOR`) at ~50 Hz **exclusively** while
 * the user is actively skiing (`SKIING`).
 *
 * Immediately unregisters hardware listeners during `LIFT`, `QUEUE`, `IDLE`, pause, or stop to
 * preserve battery in cold alpine conditions, and safely degrades to an empty stream on devices
 * lacking gyroscope/rotation-vector hardware.
 */
@Singleton
class ImuDataSource @Inject constructor(
    @ApplicationContext context: Context
) {

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val linearAccelSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)

    private val rotationVectorSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    val isAvailable: Boolean
        get() = sensorManager != null &&
            linearAccelSensor != null &&
            rotationVectorSensor != null

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeSkiingImu(isSkiingActive: Flow<Boolean>): Flow<RawImuFrame> {
        if (!isAvailable) return emptyFlow()

        return isSkiingActive
            .distinctUntilChanged()
            .flatMapLatest { active ->
                if (active) {
                    streamRegisteredImuSensors()
                } else {
                    emptyFlow()
                }
            }
    }

    private fun streamRegisteredImuSensors(): Flow<RawImuFrame> = callbackFlow {
        val manager = sensorManager
        val linSensor = linearAccelSensor
        val rotSensor = rotationVectorSensor
        if (manager == null || linSensor == null || rotSensor == null) {
            close()
            return@callbackFlow
        }

        var hasOrientation = false
        var latestQx = 0f
        var latestQy = 0f
        var latestQz = 0f
        var latestQw = 1f
        var lastEmittedWallMs = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event == null) return
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR,
                    Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                        if (event.values.size >= 3) {
                            val qx = event.values[0]
                            val qy = event.values[1]
                            val qz = event.values[2]
                            val qw = if (event.values.size >= 4) {
                                event.values[3]
                            } else {
                                sqrt((1f - qx * qx - qy * qy - qz * qz).coerceAtLeast(0f))
                            }
                            latestQx = qx
                            latestQy = qy
                            latestQz = qz
                            latestQw = qw
                            hasOrientation = true
                        }
                    }

                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        if (!hasOrientation || event.values.size < 3) return
                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastEmittedWallMs < MIN_FRAME_INTERVAL_MS) return
                        lastEmittedWallMs = nowMs

                        trySend(
                            RawImuFrame(
                                timestampEpochMs = nowMs,
                                linearAccelX = event.values[0],
                                linearAccelY = event.values[1],
                                linearAccelZ = event.values[2],
                                quatX = latestQx,
                                quatY = latestQy,
                                quatZ = latestQz,
                                quatW = latestQw
                            )
                        )
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registeredRot = manager.registerListener(
            listener,
            rotSensor,
            SensorManager.SENSOR_DELAY_GAME
        )
        val registeredLin = manager.registerListener(
            listener,
            linSensor,
            SensorManager.SENSOR_DELAY_GAME
        )

        if (!registeredRot || !registeredLin) {
            manager.unregisterListener(listener)
            close()
            return@callbackFlow
        }

        awaitClose {
            manager.unregisterListener(listener)
        }
    }

    companion object {
        private const val MIN_FRAME_INTERVAL_MS = 18L // ~50 Hz cap
    }
}
