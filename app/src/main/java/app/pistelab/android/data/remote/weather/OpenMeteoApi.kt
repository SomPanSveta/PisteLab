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

/**
 * Free Open-Meteo Forecast API (no API key required). Requests temperatures in `°C` and wind speed
 * directly in SI `m/s` (`wind_speed_unit=ms`).
 */
interface OpenMeteoApi {

    @GET("v1/forecast")
    suspend fun getCurrentWeather(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("elevation") elevationMeters: Int,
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

    companion object {
        const val BASE_URL = "https://api.open-meteo.com/"
    }
}
