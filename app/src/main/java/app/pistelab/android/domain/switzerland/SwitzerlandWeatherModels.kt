package app.pistelab.android.domain.switzerland

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * Official Swiss mountain weather telemetry source.
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
enum class SwitzerlandWeatherSource {
    SLF_IMIS,
    METEOSWISS
}

/**
 * Official Swiss mountain weather station metadata (MeteoSwiss SwissMetNet or SLF IMIS) in SI
 * meters. Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class SwissStationSpec(
    val code: String,
    val name: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val cantonCode: String? = null,
    val source: SwitzerlandWeatherSource = SwitzerlandWeatherSource.METEOSWISS,
    val stationType: String? = null,
    val avalancheRegionCode: String? = null
)

/**
 * Real-time measured mountain weather observation from SLF IMIS
 * (`measurement-api.slf.ch/public/api/imis/measurements`) or MeteoSwiss SwissMetNet
 * (`data.geo.admin.ch/ch.meteoschweiz.messwerte-aktuell/VQHA80.csv`).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth / 24h new snow) with
 * zero `android.*` dependencies.
 */
@Serializable
data class SwitzerlandStationReading(
    val stationId: String,
    val stationName: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val observedAtEpochMs: Long,
    val source: SwitzerlandWeatherSource,
    val temperatureC: Float? = null,
    val windSpeedMps: Float? = null,
    val windGustMps: Float? = null,
    val windDirectionDeg: Float? = null,
    val snowDepthMeters: Float? = null,
    val newSnow24hMeters: Float? = null,
    val snowSurfaceTempC: Float? = null,
    val relativeHumidityPct: Int? = null,
    val pressureHpa: Float? = null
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
 * Cached collection of official Swiss mountain weather station readings (SLF IMIS high-alpine
 * snow/wind stations and MeteoSwiss SwissMetNet alpine stations).
 */
@Serializable
data class SwitzerlandStationsSnapshot(
    val fetchedAtEpochMs: Long,
    val readings: List<SwitzerlandStationReading> = emptyList(),
    val isStale: Boolean = false
)
