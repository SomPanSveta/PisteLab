package app.pistelab.android.domain.poland

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * Official IMGW-PIB automatic mountain or ski-region weather station metadata (SI meters).
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class ImgwStationSpec(
    val id: String,
    val meteoCode: String,
    val synopId: String? = null,
    val name: String,
    val region: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double
)

/**
 * Real-time measured weather observation from an official IMGW-PIB station
 * (`/api/data/synop` and/or `/api/data/meteo/id/{kod}`).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `%`, `hPa`, `mm`) with zero `android.*` dependencies.
 */
@Serializable
data class ImgwStationReading(
    val station: ImgwStationSpec,
    val observedAtEpochMs: Long,
    val temperatureCelsius: Float? = null,
    val windSpeedMs: Float? = null,
    val windGustMs: Float? = null,
    val windDirectionDegrees: Float? = null,
    val relativeHumidityPercent: Int? = null,
    val pressureHpa: Float? = null,
    val precipitationMm: Float? = null
) {
    val peakWindMs: Float?
        get() = when {
            windSpeedMs != null && windGustMs != null -> max(windSpeedMs, windGustMs)
            windGustMs != null -> windGustMs
            else -> windSpeedMs
        }

    val isWindHoldRisk: Boolean
        get() {
            val peak = peakWindMs ?: return false
            return peak.isFinite() && peak >= ResortLiveStatusSnapshot.SUMMIT_WIND_ADVISORY_THRESHOLD_MPS
        }
}

/**
 * Cached collection of IMGW-PIB mountain and ski-region weather station readings.
 */
@Serializable
data class PolandStationsSnapshot(
    val stations: List<ImgwStationReading> = emptyList(),
    val fetchedAtEpochMs: Long,
    val isStale: Boolean = false
)
