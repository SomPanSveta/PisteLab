package app.pistelab.android.data.sensor

import app.pistelab.android.domain.engine.TurnAnalyzer
import kotlinx.coroutines.flow.Flow

data class SimulatedTelemetrySample(
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val gpsAltitudeMeters: Double,
    val horizontalAccuracyMeters: Float,
    val speedMps: Float,
    val bearingDeg: Float,
    val pressureHpa: Float,
    val simulatedImuSamples: List<TurnAnalyzer.ImuSample> = emptyList(),
    val hasDopplerSpeed: Boolean = true,
    val speedAccuracyMps: Float? = 0.25f,
    val verticalAccuracyMeters: Float? = 6.0f
)

/**
 * Abstraction for the indoor 10x synthetic ski-day simulator.
 * Provided by a real generator in `app/src/debug` and a no-op stub in `app/src/release`.
 */
interface SkiDaySimulator {

    val isSupported: Boolean

    fun generateSimulatedDayStream(
        speedMultiplier: Int = DEFAULT_SPEED_MULTIPLIER
    ): Flow<SimulatedTelemetrySample>

    companion object {
        const val DEFAULT_SPEED_MULTIPLIER = 10
    }
}
