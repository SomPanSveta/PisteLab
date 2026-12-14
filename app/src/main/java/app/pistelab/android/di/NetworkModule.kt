package app.pistelab.android.di

import app.pistelab.android.BuildConfig
import app.pistelab.android.data.export.GpxPublicSaver
import app.pistelab.android.data.export.PublicGpxExporter
import app.pistelab.android.data.remote.strava.AndroidStravaClipboardHelper
import app.pistelab.android.data.remote.strava.AndroidStravaStringResolver
import app.pistelab.android.data.remote.strava.StravaApi
import app.pistelab.android.data.remote.strava.StravaClientCredentials
import app.pistelab.android.data.remote.strava.StravaClipboardHelper
import app.pistelab.android.data.remote.strava.StravaStringResolver
import app.pistelab.android.data.remote.weather.OpenMeteoApi
import app.pistelab.android.data.remote.weather.OpenMeteoGeocodingApi
import app.pistelab.android.domain.model.PisteLabConfig
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideNetworkJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", PisteLabConfig.HTTP_USER_AGENT)
                    .build()
                chain.proceed(request)
            }
            .build()
    }

    @Provides
    @Singleton
    fun provideOpenMeteoApi(
        okHttpClient: OkHttpClient,
        networkJson: Json
    ): OpenMeteoApi {
        val contentType = "application/json; charset=UTF-8".toMediaType()
        return Retrofit.Builder()
            .baseUrl(OpenMeteoApi.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(networkJson.asConverterFactory(contentType))
            .build()
            .create(OpenMeteoApi::class.java)
    }

    @Provides
    @Singleton
    fun provideOpenMeteoGeocodingApi(
        okHttpClient: OkHttpClient,
        networkJson: Json
    ): OpenMeteoGeocodingApi {
        val contentType = "application/json; charset=UTF-8".toMediaType()
        return Retrofit.Builder()
            .baseUrl(OpenMeteoGeocodingApi.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(networkJson.asConverterFactory(contentType))
            .build()
            .create(OpenMeteoGeocodingApi::class.java)
    }

    @Provides
    @Singleton
    fun provideStravaApi(
        okHttpClient: OkHttpClient,
        networkJson: Json
    ): StravaApi {
        val contentType = "application/json; charset=UTF-8".toMediaType()
        return Retrofit.Builder()
            .baseUrl(StravaApi.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(networkJson.asConverterFactory(contentType))
            .build()
            .create(StravaApi::class.java)
    }

    @Provides
    @Singleton
    fun provideStravaClientCredentials(): StravaClientCredentials {
        return StravaClientCredentials(
            clientId = BuildConfig.STRAVA_CLIENT_ID,
            clientSecret = BuildConfig.STRAVA_CLIENT_SECRET
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StravaFormattingBindingsModule {

    @Binds
    @Singleton
    abstract fun bindStravaStringResolver(
        impl: AndroidStravaStringResolver
    ): StravaStringResolver

    @Binds
    @Singleton
    abstract fun bindGpxPublicSaver(
        impl: PublicGpxExporter
    ): GpxPublicSaver

    @Binds
    @Singleton
    abstract fun bindStravaClipboardHelper(
        impl: AndroidStravaClipboardHelper
    ): StravaClipboardHelper
}
