package app.pistelab.android.data.remote.weather

import app.pistelab.android.di.NetworkModule
import app.pistelab.android.domain.model.PisteLabConfig
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SkiSessionRepository
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class OpenMeteoWeatherServiceTest {

    @Test
    fun `fetches summit and valley temperatures and SI wind speed and persists into SkiSessionRepository`() = runTest {
        val capturedUrls = ArrayList<String>()
        val okHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", PisteLabConfig.HTTP_USER_AGENT)
                    .build()
                capturedUrls.add(req.url.toString())
                assertEquals(PisteLabConfig.HTTP_USER_AGENT, req.header("User-Agent"))
                assertEquals("ms", req.url.queryParameter("wind_speed_unit"))

                val elevation = req.url.queryParameter("elevation")?.toIntOrNull() ?: 0
                val payload = if (elevation >= 1500) {
                    """{"current":{"temperature_2m":-8.5,"wind_speed_10m":7.4,"weather_code":71}}"""
                } else {
                    """{"current":{"temperature_2m":-1.5,"wind_speed_10m":2.1,"weather_code":3}}"""
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val json = NetworkModule.provideNetworkJson()
        val api = Retrofit.Builder()
            .baseUrl(OpenMeteoApi.BASE_URL)
            .client(okHttp)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(OpenMeteoApi::class.java)

        val fakeRepo = RecordingWeatherSessionRepository()
        val service = OpenMeteoWeatherService(api, fakeRepo)

        val points = listOf(
            samplePoint(altMeters = 1_050.0, lat = 48.9714, lon = 19.5806),
            samplePoint(altMeters = 2_004.0, lat = 48.9432, lon = 19.5912)
        )

        val succeeded = service.enrichSessionWeather("session-chopok", points)

        assertTrue(succeeded)
        assertEquals(2, capturedUrls.size)
        assertEquals("session-chopok", fakeRepo.updatedSessionId)
        assertEquals(-8.5f, fakeRepo.savedPeakTempC)
        assertEquals(-1.5f, fakeRepo.savedValleyTempC)
        assertEquals(7.4f, fakeRepo.savedWindSpeedMps)
        assertEquals(71, fakeRepo.savedWeatherCode)
    }

    @Test
    fun `fails silently without throwing when device is offline`() = runTest {
        val offlineOkHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Offline in alpine valley") }
            .build()

        val json = NetworkModule.provideNetworkJson()
        val api = Retrofit.Builder()
            .baseUrl(OpenMeteoApi.BASE_URL)
            .client(offlineOkHttp)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(OpenMeteoApi::class.java)

        val fakeRepo = RecordingWeatherSessionRepository()
        val service = OpenMeteoWeatherService(api, fakeRepo)

        val points = listOf(
            samplePoint(altMeters = 1_100.0, lat = 48.97, lon = 19.58),
            samplePoint(altMeters = 1_900.0, lat = 48.95, lon = 19.59)
        )

        val succeeded = service.enrichSessionWeather("session-offline", points)
        assertFalse(succeeded)
        assertNull(fakeRepo.updatedSessionId)
    }

    private fun samplePoint(altMeters: Double, lat: Double, lon: Double) = TrackPoint(
        sessionId = "s",
        timestampEpochMs = 1_765_353_600_000L,
        latitude = lat,
        longitude = lon,
        gpsAltitudeMeters = altMeters,
        fusedAltitudeMeters = altMeters,
        horizontalAccuracyMeters = 4f,
        speedMps = 10f,
        bearingDeg = 0f,
        pressureHpa = 800f,
        verticalSpeedMps = 0f,
        slopeDeg = 0f
    )

    private class RecordingWeatherSessionRepository : SkiSessionRepository {
        var updatedSessionId: String? = null
        var savedPeakTempC: Float? = null
        var savedValleyTempC: Float? = null
        var savedWindSpeedMps: Float? = null
        var savedWeatherCode: Int? = null

        override suspend fun updateWeatherContext(
            sessionId: String,
            peakTempC: Float?,
            valleyTempC: Float?,
            windSpeedMps: Float?,
            weatherCode: Int?
        ) {
            updatedSessionId = sessionId
            savedPeakTempC = peakTempC
            savedValleyTempC = valleyTempC
            savedWindSpeedMps = windSpeedMps
            savedWeatherCode = weatherCode
        }

        override fun observeAllSessions(): Flow<List<SkiSession>> = emptyFlow()
        override fun observeSessionById(sessionId: String): Flow<SkiSession?> = emptyFlow()
        override fun observeActiveRecordingSession(): Flow<SkiSession?> = emptyFlow()
        override suspend fun getSessionById(sessionId: String): SkiSession? = null
        override suspend fun getActiveRecordingSession(): SkiSession? = null
        override suspend fun upsertSession(session: SkiSession) = Unit
        override suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?) = Unit
        override suspend fun updateTrimBounds(sessionId: String, trimStartTimeMs: Long?, trimEndTimeMs: Long?) = Unit
        override suspend fun updateSuggestedTrimEnd(sessionId: String, suggestedTrimEndTimeMs: Long?) = Unit
        override suspend fun updateStravaActivityId(sessionId: String, stravaActivityId: Long?) = Unit
        override suspend fun deleteSession(sessionId: String) = Unit
        override suspend fun insertTrackPoint(point: TrackPoint): Long = 0L
        override suspend fun insertTrackPoints(points: List<TrackPoint>) = Unit
        override fun observeTrackPoints(sessionId: String): Flow<List<TrackPoint>> = emptyFlow()
        override suspend fun getTrackPoints(sessionId: String): List<TrackPoint> = emptyList()
        override suspend fun getTrackPointsInRange(sessionId: String, startEpochMs: Long, endEpochMs: Long): List<TrackPoint> = emptyList()
        override suspend fun getLatestTrackPoint(sessionId: String): TrackPoint? = null
        override suspend fun replaceSegmentsForSession(sessionId: String, segments: List<SessionSegment>) = Unit
        override suspend fun saveTrimmedSession(session: SkiSession, segments: List<SessionSegment>) = Unit
        override fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegment>> = emptyFlow()
        override suspend fun getSegmentsForSession(sessionId: String): List<SessionSegment> = emptyList()
        override suspend fun getMatchingRunsByOsmFeature(osmFeatureId: String): List<SessionSegment> = emptyList()
        override suspend fun getAllValidSkiRuns(): List<SessionSegment> = emptyList()
        override suspend fun saveOsmMatchResult(
            sessionId: String,
            resortName: String?,
            easyDistanceMeters: Double,
            intermediateDistanceMeters: Double,
            advancedDistanceMeters: Double,
            freerideDistanceMeters: Double,
            segmentUpdates: List<SegmentOsmMatchUpdate>
        ) = Unit
    }
}
