package app.pistelab.android.domain.austria

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * Official Austrian mountain weather telemetry source.
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
enum class AustriaWeatherSource {
    GEOSPHERE_TAWES,
    LWD_TIROL
}

/**
 * Official GeoSphere Austria TAWES automatic mountain weather station metadata (SI meters).
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class GeoSphereStationSpec(
    val stationId: String,
    val name: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val stateCode: String
)

/**
 * Real-time measured mountain weather observation from GeoSphere Austria TAWES (`tawes-v1-10min`)
 * or LWD Tirol (`static.avalanche.report/weather_stations/stations.geojson`).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth / 24h new snow, `mm`
 * 10-min precipitation) with zero `android.*` dependencies.
 */
@Serializable
data class AustriaStationReading(
    val stationId: String,
    val stationName: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val observedAtEpochMs: Long,
    val source: AustriaWeatherSource,
    val temperatureC: Float? = null,
    val windSpeedMps: Float? = null,
    val windGustMps: Float? = null,
    val windDirectionDeg: Float? = null,
    val pressureHpa: Float? = null,
    val humidityPct: Int? = null,
    val snowDepthMeters: Float? = null,
    val newSnow24hMeters: Float? = null,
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
 * Cached collection of official Austrian mountain weather station readings (GeoSphere TAWES
 * and optionally merged LWD Tirol summit stations).
 */
@Serializable
data class AustriaStationsSnapshot(
    val fetchedAtEpochMs: Long,
    val readings: List<AustriaStationReading> = emptyList(),
    val isStale: Boolean = false
)
