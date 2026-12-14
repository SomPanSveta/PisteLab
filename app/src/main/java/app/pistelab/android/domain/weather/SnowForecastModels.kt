package app.pistelab.android.domain.weather

import kotlinx.serialization.Serializable

/**
 * Origin of a resort entry presented in the Snow Forecast selector.
 */
@Serializable
enum class ResortSource {
    PINNED,
    VISITED,
    OFFLINE_PACK,
    PRESET,
    CURRENT_LOCATION,
    SEARCH
}

/**
 * Canonical ski resort metadata for 10-day mountain snowfall forecasting.
 * All elevations are strictly in SI meters above sea level.
 */
@Serializable
data class FavoriteResort(
    val id: String,
    val name: String,
    val countryCode: String? = null,
    val latitude: Double,
    val longitude: Double,
    val summitElevationMeters: Int? = null,
    val baseElevationMeters: Int? = null,
    val isPinned: Boolean = false,
    val source: ResortSource = ResortSource.SEARCH,
    val adminRegion: String? = null
)

/**
 * Alpine lift wind-hold risk classification derived from daytime (`08:00..16:00`) summit winds
 * in SI `m/s`.
 */
@Serializable
enum class WindRiskTier {
    CALM,
    MODERATE,
    HIGH,
    WIND_HOLD_RISK
}

/**
 * Aggregated single ski-day forecast in SI units (`cm` snowfall/depth, `°C` temperature, `m`
 * freezing level, `m/s` wind speed & gusts).
 *
 * - [overnightSnowfallCm] sums hourly snowfall from day `(D - 1) 16:00` through day `D 07:59`
 *   (fresh snow accumulating after lifts close for morning first chair).
 * - [daytimeSnowfallCm] sums hourly snowfall from day `D 08:00` through day `D 15:59`.
 * - [totalSnowfallCm] equals `overnightSnowfallCm + daytimeSnowfallCm`.
 */
@Serializable
data class SnowForecastDay(
    val dateIso: String,
    val overnightSnowfallCm: Double,
    val daytimeSnowfallCm: Double,
    val totalSnowfallCm: Double,
    val snowDepthCm: Double? = null,
    val tempMinC: Double? = null,
    val tempMaxC: Double? = null,
    val freezingLevelMinMeters: Double? = null,
    val freezingLevelMaxMeters: Double? = null,
    val freezingLevelDayAvgMeters: Double? = null,
    val summitWindMaxMps: Double = 0.0,
    val summitGustMaxMps: Double = 0.0,
    val weatherCode: Int? = null,
    val precipProbabilityPct: Int? = null,
    val windRiskTier: WindRiskTier = WindRiskTier.CALM,
    val isPowderAlert: Boolean = false
)

/**
 * Complete 7–10 day ski resort snow forecast payload (SI units), serializable for 2-hour offline
 * JSON disk caching.
 */
@Serializable
data class ResortSnowForecast(
    val resort: FavoriteResort,
    val fetchedAtEpochMs: Long,
    val timezoneId: String,
    val summitElevationMeters: Int? = null,
    val next24hSnowfallCm: Double = 0.0,
    val next72hSnowfallCm: Double = 0.0,
    val total10DaySnowfallCm: Double = 0.0,
    val nextOvernightSnowfallCm: Double = 0.0,
    val days: List<SnowForecastDay> = emptyList(),
    val isStale: Boolean = false
)
