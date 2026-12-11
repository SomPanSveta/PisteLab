package app.pistelab.android.data.remote.strava

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

@Serializable
data class StravaAthleteDto(
    val id: Long? = null,
    val username: String? = null,
    val firstname: String? = null,
    val lastname: String? = null
)

@Serializable
data class StravaTokenResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_at") val expiresAtEpochSec: Long,
    val athlete: StravaAthleteDto? = null
)

@Serializable
data class StravaUploadResponseDto(
    val id: Long? = null,
    @SerialName("id_str") val idStr: String? = null,
    @SerialName("external_id") val externalId: String? = null,
    val error: String? = null,
    val status: String? = null,
    @SerialName("activity_id") val activityId: Long? = null
)

data class StravaClientCredentials(
    val clientId: String,
    val clientSecret: String
) {
    val isConfigured: Boolean
        get() = clientId.isNotBlank() && clientSecret.isNotBlank()
}

interface StravaApi {

    @FormUrlEncoded
    @POST("oauth/token")
    suspend fun exchangeAuthorizationCode(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String,
        @Field("code") code: String,
        @Field("grant_type") grantType: String = GRANT_AUTHORIZATION_CODE
    ): Response<StravaTokenResponseDto>

    @FormUrlEncoded
    @POST("oauth/token")
    suspend fun refreshAccessToken(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String,
        @Field("refresh_token") refreshToken: String,
        @Field("grant_type") grantType: String = GRANT_REFRESH_TOKEN
    ): Response<StravaTokenResponseDto>

    @FormUrlEncoded
    @POST("oauth/revoke")
    suspend fun revokeToken(
        @Field("access_token") accessToken: String
    ): Response<ResponseBody>

    @Multipart
    @POST("api/v3/uploads")
    suspend fun uploadActivity(
        @Header("Authorization") authorization: String,
        @Part file: MultipartBody.Part,
        @Part("data_type") dataType: RequestBody,
        @Part("sport_type") sportType: RequestBody,
        @Part("name") name: RequestBody,
        @Part("description") description: RequestBody,
        @Part("external_id") externalId: RequestBody
    ): Response<StravaUploadResponseDto>

    @GET("api/v3/uploads/{uploadId}")
    suspend fun getUploadStatus(
        @Header("Authorization") authorization: String,
        @Path("uploadId") uploadId: Long
    ): Response<StravaUploadResponseDto>

    companion object {
        const val BASE_URL = "https://www.strava.com/"
        const val GRANT_AUTHORIZATION_CODE = "authorization_code"
        const val GRANT_REFRESH_TOKEN = "refresh_token"
    }
}
