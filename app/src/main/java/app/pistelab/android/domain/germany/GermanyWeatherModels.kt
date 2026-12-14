package app.pistelab.android.domain.germany

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * Official German mountain weather telemetry source.
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
enum class GermanyWeatherSource {
    LWD_BAYERN,
    DWD_OPEN_DATA
}

/**
 * Official Lawinenwarndienst Bayern (`api-la-dok.bayern.de`) high-alpine mountain weather station
 * metadata (SI meters). Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class LwdBayernStationSpec(
    val stationId: Int,
    val name: String,
    val elevationMeters: Int,
    val snowElevationMeters: Int? = null,
    val windElevationMeters: Int? = null,
    val latitude: Double,
    val longitude: Double,
    val avalancheRegionCode: String,
    val summerMode: Boolean = false
)

/**
 * Official Deutscher Wetterdienst (DWD) Open Data POI station metadata (SI meters).
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class DwdStationSpec(
    val wmoId: String,
    val name: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val regionName: String
)

/**
 * Real-time measured mountain weather observation from Lawinenwarndienst Bayern
 * (`api-la-dok.bayern.de/public/weatherWeb/{stationId}`) or DWD Open Data POI CSV
 * (`opendata.dwd.de/weather/weather_reports/poi/{wmoId}-BEOB.csv`).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth / 24h new snow) with
 * zero `android.*` dependencies.
 */
@Serializable
data class GermanyStationReading(
    val stationId: String,
    val stationName: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val observedAtEpochMs: Long,
    val source: GermanyWeatherSource,
    val temperatureC: Float? = null,
    val snowSurfaceTempC: Float? = null,
    val dewPointC: Float? = null,
    val windSpeedMps: Float? = null,
    val windGustMps: Float? = null,
    val windDirectionDeg: Float? = null,
    val pressureHpa: Float? = null,
    val humidityPct: Int? = null,
    val cloudCoverPct: Int? = null,
    val visibilityKm: Float? = null,
    val snowDepthMeters: Float? = null,
    val newSnow24hMeters: Float? = null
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
 * Cached collection of official German mountain weather station readings (LWD Bayern high-alpine
 * stations and DWD Open Data mountain stations).
 */
@Serializable
data class GermanyStationsSnapshot(
    val fetchedAtEpochMs: Long,
    val readings: List<GermanyStationReading> = emptyList(),
    val isStale: Boolean = false
)
