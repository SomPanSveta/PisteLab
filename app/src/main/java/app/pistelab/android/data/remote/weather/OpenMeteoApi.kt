package app.pistelab.android.data.remote.weather

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

@Serializable
data class OpenMeteoForecastResponse(
    val current: OpenMeteoCurrentDto? = null,
    val hourly: OpenMeteoHourlyDto? = null
)

@Serializable
data class OpenMeteoCurrentDto(
    @SerialName("temperature_2m")
    val temperatureC: Float? = null,
    @SerialName("wind_speed_10m")
    val windSpeedMps: Float? = null,
    @SerialName("weather_code")
    val weatherCode: Int? = null
)

@Serializable
data class OpenMeteoHourlyDto(
    val time: List<Long> = emptyList(),
    @SerialName("temperature_2m")
    val temperatureC: List<Float?> = emptyList(),
    @SerialName("wind_speed_10m")
    val windSpeedMps: List<Float?> = emptyList(),
    @SerialName("weather_code")
    val weatherCode: List<Int?> = emptyList()
)

@Serializable
data class OpenMeteoMountainForecastResponse(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val elevation: Double? = null,
    val timezone: String? = null,
    val hourly: OpenMeteoMountainHourlyDto? = null
)

@Serializable
data class OpenMeteoMountainHourlyDto(
    val time: List<String> = emptyList(),
    @SerialName("temperature_2m")
    val temperatureC: List<Double?> = emptyList(),
    @SerialName("snowfall")
    val snowfallCm: List<Double?> = emptyList(),
    @SerialName("snow_depth")
    val snowDepthMeters: List<Double?> = emptyList(),
    @SerialName("freezing_level_height")
    val freezingLevelMeters: List<Double?> = emptyList(),
    @SerialName("wind_speed_10m")
    val windSpeedMps: List<Double?> = emptyList(),
    @SerialName("wind_gusts_10m")
    val windGustsMps: List<Double?> = emptyList(),
    @SerialName("weather_code")
    val weatherCode: List<Int?> = emptyList(),
    @SerialName("precipitation_probability")
    val precipProbabilityPct: List<Int?> = emptyList()
)

/**
 * Free Open-Meteo Forecast API (no API key required). Requests temperatures in `°C` and wind speed
 * directly in SI `m/s` (`wind_speed_unit=ms`).
 */
interface OpenMeteoApi {

    @GET("v1/forecast")
    suspend fun getCurrentWeather(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("elevation") elevationMeters: Int? = null,
        @Query("current") currentFields: String = "temperature_2m,wind_speed_10m,weather_code",
        @Query("wind_speed_unit") windSpeedUnit: String = "ms",
        @Query("temperature_unit") temperatureUnit: String = "celsius"
    ): OpenMeteoForecastResponse

    @GET("v1/forecast")
    suspend fun getHourlyWeather(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("elevation") elevationMeters: Int,
        @Query("hourly") hourlyFields: String = "temperature_2m,wind_speed_10m,weather_code",
        @Query("past_days") pastDays: Int = 7,
        @Query("forecast_days") forecastDays: Int = 1,
        @Query("timeformat") timeFormat: String = "unixtime",
        @Query("wind_speed_unit") windSpeedUnit: String = "ms",
        @Query("temperature_unit") temperatureUnit: String = "celsius"
    ): OpenMeteoForecastResponse

    @GET("v1/forecast")
    suspend fun getMountainSnowForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("forecast_days") forecastDays: Int = 10,
        @Query("timezone") timezone: String = "auto",
        @Query("hourly") hourlyFields: String = MOUNTAIN_SNOW_HOURLY_FIELDS,
        @Query("wind_speed_unit") windSpeedUnit: String = "ms",
        @Query("temperature_unit") temperatureUnit: String = "celsius",
        @Query("elevation") elevationMeters: Int? = null
    ): OpenMeteoMountainForecastResponse

    companion object {
        const val BASE_URL = "https://api.open-meteo.com/"
        const val MOUNTAIN_SNOW_HOURLY_FIELDS =
            "temperature_2m,snowfall,snow_depth,freezing_level_height,wind_speed_10m,wind_gusts_10m,weather_code,precipitation_probability"
    }
}
