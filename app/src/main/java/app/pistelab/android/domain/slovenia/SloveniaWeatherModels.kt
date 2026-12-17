package app.pistelab.android.domain.slovenia

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Official ARSO (Agencija Republike Slovenije za okolje) automatic mountain or ski-region
 * weather station metadata (SI meters).
 *
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class SlovenianWeatherStation(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Int,
    val mountainRange: String
)

/**
 * Real-time measured weather observation from an official ARSO station
 * (`observationAms_si_latest.xml` 10-min AMS feed and/or `observation_si_latest.xml` synoptic feed).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `%`, `hPa`, `m` snow depth, `mm` precipitation)
 * with zero `android.*` dependencies.
 */
@Serializable
data class ArsoStationReading(
    val station: SlovenianWeatherStation,
    val observedAtEpochMs: Long,
    val temperatureCelsius: Float? = null,
    val dewPointCelsius: Float? = null,
    val relativeHumidityPercent: Int? = null,
    val windSpeedMs: Float? = null,
    val windGustMs: Float? = null,
    val windDirectionDegrees: Float? = null,
    val pressureHpa: Float? = null,
    val snowDepthMeters: Float? = null,
    val precipitationMm: Float? = null
) {
    /** Convenience centimeter view derived from SI [snowDepthMeters] for UI/tests. */
    val snowDepthCm: Int?
        get() = snowDepthMeters?.takeIf { it.isFinite() && it >= 0f }?.let { (it * 100f).roundToInt() }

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
 * Cached collection of ARSO mountain and ski-region weather station readings.
 */
@Serializable
data class SloveniaStationsSnapshot(
    val stations: List<ArsoStationReading> = emptyList(),
    val fetchedAtEpochMs: Long,
    val isStale: Boolean = false
)
