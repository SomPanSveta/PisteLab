package app.pistelab.android.domain.italy

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * Official Italian regional alpine weather and snow station telemetry sources.
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
enum class ItalyWeatherSource {
    ODH_SOUTH_TYROL,
    METEO_TRENTINO,
    VDA_CENTRO_FUNZIONALE,
    ARPA_LOMBARDIA,
    ARPA_PIEMONTE
}

/**
 * Coarse Italian alpine weather region used by `ItalyWeatherRepository` to fetch only the
 * official regional weather/snow network(s) relevant to a resort or GPS coordinate.
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
@Serializable
enum class ItalyWeatherRegion {
    DOLOMITES_TRENTINO_SOUTH_TYROL,
    LOMBARDY,
    VALLE_DAOSTA,
    PIEDMONT
}

/**
 * Official Italian alpine station metadata (coordinates, elevation in SI meters, source network).
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class ItalyStationSpec(
    val code: String,
    val name: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val provinceCode: String? = null,
    val source: ItalyWeatherSource,
    val avalancheRegionCode: String? = null
)

/**
 * ARPA Lombardia Socrata sensor metadata (`nf78-nj6b`) linking a numeric `sensorId` to its
 * parent weather station and sensor type (`Temperatura`, `Velocità Vento`, `Altezza Neve`, etc.).
 */
@Serializable
data class ArpaLombardiaSensorMeta(
    val sensorId: String,
    val stationId: String,
    val stationName: String,
    val sensorType: String,
    val unit: String? = null,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val provinceCode: String? = null
)

/**
 * Real-time measured alpine weather & snow observation from an official Italian regional network
 * (ODH South Tyrol / SIAG, MeteoTrentino, Centro Funzionale Valle d'Aosta, ARPA Lombardia, or
 * ARPA Piemonte).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `hPa`, `%`, `m` snow depth / 24h new snow) with
 * zero `android.*` dependencies.
 */
@Serializable
data class ItalyStationReading(
    val stationId: String,
    val stationName: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val observedAtEpochMs: Long,
    val source: ItalyWeatherSource,
    val temperatureC: Float? = null,
    val windSpeedMps: Float? = null,
    val windGustMps: Float? = null,
    val windDirectionDeg: Float? = null,
    val snowDepthMeters: Float? = null,
    val newSnow24hMeters: Float? = null,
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
 * Cached collection of official Italian alpine weather station readings.
 */
@Serializable
data class ItalyStationsSnapshot(
    val fetchedAtEpochMs: Long,
    val readings: List<ItalyStationReading> = emptyList(),
    val isStale: Boolean = false
)
