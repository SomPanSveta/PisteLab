package app.pistelab.android.domain.czechia

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * Official ČHMÚ Open Data automatic mountain weather station metadata (SI meters).
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class ChmuStationSpec(
    val stationWsi: String,
    val name: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val mountainRange: String
)

/**
 * Real-time measured 10-minute weather observation from an official ČHMÚ Open Data station
 * (`https://opendata.chmi.cz/meteorology/climate/now/data/10m-{WSI}-{YYYYMMDD}.json`).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth, `mm` 10-min precipitation)
 * with zero `android.*` dependencies.
 */
@Serializable
data class ChmuStationReading(
    val stationWsi: String,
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
    val precip10mMm: Float? = null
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
 * Cached collection of ČHMÚ Open Data automatic mountain station readings.
 */
@Serializable
data class ChmuStationsSnapshot(
    val fetchedAtEpochMs: Long,
    val readings: List<ChmuStationReading> = emptyList(),
    val isStale: Boolean = false
)
