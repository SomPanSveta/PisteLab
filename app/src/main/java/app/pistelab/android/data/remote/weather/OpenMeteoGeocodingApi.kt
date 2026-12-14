package app.pistelab.android.data.remote.weather

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

@Serializable
data class OpenMeteoGeocodingResponse(
    val results: List<OpenMeteoGeocodingResultDto> = emptyList()
)

@Serializable
data class OpenMeteoGeocodingResultDto(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val elevation: Double? = null,
    @SerialName("country_code")
    val countryCode: String? = null,
    val country: String? = null,
    val admin1: String? = null,
    val admin2: String? = null,
    @SerialName("feature_code")
    val featureCode: String? = null,
    val timezone: String? = null
)

/**
 * Free Open-Meteo Geocoding API (no API key required) for worldwide ski resort, valley, and
 * alpine summit search with terrain elevation metadata.
 */
interface OpenMeteoGeocodingApi {

    @GET("v1/search")
    suspend fun searchLocations(
        @Query("name") query: String,
        @Query("count") count: Int = 15,
        @Query("language") language: String = "en",
        @Query("format") format: String = "json"
    ): OpenMeteoGeocodingResponse

    companion object {
        const val BASE_URL = "https://geocoding-api.open-meteo.com/"
    }
}
