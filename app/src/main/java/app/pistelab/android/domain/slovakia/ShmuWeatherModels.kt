package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlinx.serialization.Serializable
import kotlin.math.max

/**
 * Real-time measured weather observation from an official SHMÚ Open Data automatic mountain station
 * (`https://opendata.shmu.sk/meteorology/climate/now/`).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth, `m` visibility) with zero
 * `android.*` dependencies.
 */
@Serializable
data class ShmuStationReading(
    val stationId: Int,
    val stationName: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val observedAtEpochMs: Long,
    val temperatureC: Float? = null,
    val windSpeedMps: Float? = null,
    val windGustMps: Float? = null,
    val windDirectionDeg: Float? = null,
    val pressureHpa: Float? = null,
    val humidityPct: Int? = null,
    val snowDepthMeters: Float? = null,
    val visibilityMeters: Float? = null
) {
    val peakWindMps: Float?
        get() = when {
            windSpeedMps != null && windGustMps != null -> max(windSpeedMps, windGustMps)
            windGustMps != null -> windGustMps
            else -> windSpeedMps
        }

    val isWindHoldRisk: Boolean
        get() {
            val peak = peakWindMps ?: return false
            return peak.isFinite() && peak >= ResortLiveStatusSnapshot.SUMMIT_WIND_ADVISORY_THRESHOLD_MPS
        }
}

/**
 * Cached collection of SHMÚ Open Data automatic station readings.
 */
@Serializable
data class ShmuStationsSnapshot(
    val fetchedAtEpochMs: Long,
    val sourceFileName: String? = null,
    val readings: List<ShmuStationReading> = emptyList(),
    val isStale: Boolean = false
)
