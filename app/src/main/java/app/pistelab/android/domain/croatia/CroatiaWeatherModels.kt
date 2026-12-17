package app.pistelab.android.domain.croatia

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Official DHMZ (Državni hidrometeorološki zavod — `vrijeme.hr`) mountain, highland, or ski-area
 * weather station metadata (SI meters).
 *
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class CroatianWeatherStation(
    val id: String,
    val dhmzName: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Int,
    val mountainRange: String
)

/**
 * Real-time measured weather observation from an official DHMZ station
 * (`hrvatska_n.xml` hourly feed merged with `snijeg_n.xml` daily snow depth feed).
 *
 * Strictly SI units (`°C`, `m/s`, `degrees`, `%`, `hPa`, `m` snow depth)
 * with zero `android.*` dependencies.
 */
@Serializable
data class DhmzStationReading(
    val station: CroatianWeatherStation,
    val temperatureC: Double? = null,
    val windSpeedMs: Double? = null,
    val windDirectionDeg: Int? = null,
    val humidityPercent: Int? = null,
    val pressureHpa: Double? = null,
    val snowDepthMeters: Double? = null,
    val newSnow24hMeters: Double? = null,
    val weatherCondition: String? = null,
    val observedAtEpochMs: Long? = null
) {
    /** Convenience centimeter view derived from SI [snowDepthMeters] for UI/tests. */
    val snowDepthCm: Int?
        get() = snowDepthMeters?.takeIf { it.isFinite() && it >= 0.0 }?.let { (it * 100.0).roundToInt() }

    /** Convenience centimeter view derived from SI [newSnow24hMeters] for UI/tests. */
    val newSnow24hCm: Int?
        get() = newSnow24hMeters?.takeIf { it.isFinite() && it >= 0.0 }?.let { (it * 100.0).roundToInt() }

    val isWindHoldRisk: Boolean
        get() {
            val wind = windSpeedMs ?: return false
            return wind.isFinite() && wind >= ResortLiveStatusSnapshot.SUMMIT_WIND_ADVISORY_THRESHOLD_MPS
        }
}

/**
 * Cached collection of DHMZ mountain and ski-area weather station readings.
 */
@Serializable
data class CroatiaStationsSnapshot(
    val stations: List<DhmzStationReading> = emptyList(),
    val fetchedAtEpochMs: Long,
    val isStale: Boolean = false
)
