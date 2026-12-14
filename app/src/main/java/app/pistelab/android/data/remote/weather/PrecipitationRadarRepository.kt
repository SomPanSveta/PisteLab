package app.pistelab.android.data.remote.weather

import androidx.annotation.VisibleForTesting
import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.weather.PrecipitationRadarTimeline
import app.pistelab.android.domain.weather.RainViewerRadarParser
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches and caches the public RainViewer animated precipitation radar timeline
 * (`https://api.rainviewer.com/public/weather-maps.json`) with a 5-minute memory cache,
 * request coalescing via [Mutex], and graceful stale fallback when offline.
 */
@Singleton
class PrecipitationRadarRepository @VisibleForTesting internal constructor(
    baseOkHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val apiUrl: String = RAINVIEWER_WEATHER_MAPS_URL
) {

    @Inject
    constructor(
        baseOkHttpClient: OkHttpClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        baseOkHttpClient = baseOkHttpClient,
        ioDispatcher = ioDispatcher,
        clock = System::currentTimeMillis,
        apiUrl = RAINVIEWER_WEATHER_MAPS_URL
    )

    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val fetchMutex = Mutex()

    @Volatile
    private var memoryTimeline: PrecipitationRadarTimeline? = null

    suspend fun getRadarTimeline(
        forceRefresh: Boolean = false
    ): Result<PrecipitationRadarTimeline> = withContext(ioDispatcher) {
        val nowMs = clock()
        if (!forceRefresh) {
            memoryTimeline
                ?.takeIf { nowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.frames.isNotEmpty() }
                ?.let { return@withContext Result.success(it.copy(isStale = false)) }
        }

        fetchMutex.withLock {
            val lockedNowMs = clock()
            if (!forceRefresh) {
                memoryTimeline
                    ?.takeIf { lockedNowMs - it.fetchedAtEpochMs <= CACHE_TTL_MS && it.frames.isNotEmpty() }
                    ?.let { return@withLock Result.success(it.copy(isStale = false)) }
            }

            val staleFallback = memoryTimeline
            val fetched = fetchLatestTimeline(lockedNowMs)
            fetched.fold(
                onSuccess = { timeline ->
                    memoryTimeline = timeline
                    Result.success(timeline)
                },
                onFailure = { err ->
                    if (staleFallback != null && staleFallback.frames.isNotEmpty()) {
                        Result.success(staleFallback.copy(isStale = true))
                    } else {
                        Result.failure(err)
                    }
                }
            )
        }
    }

    private fun fetchLatestTimeline(nowMs: Long): Result<PrecipitationRadarTimeline> {
        return try {
            val request = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/json, */*")
                .get()
                .build()
            val rawJson = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(
                        IllegalStateException("RainViewer API returned HTTP ${response.code}")
                    )
                }
                response.body?.string()
                    ?: return Result.failure(IllegalStateException("Empty RainViewer API body"))
            }
            if (rawJson.length > MAX_PAYLOAD_CHARS) {
                return Result.failure(IllegalStateException("RainViewer payload exceeds size guard"))
            }
            RainViewerRadarParser.parseWeatherMapsJson(rawJson = rawJson, fetchedAtEpochMs = nowMs)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    companion object {
        const val RAINVIEWER_WEATHER_MAPS_URL =
            "https://api.rainviewer.com/public/weather-maps.json"
        const val CACHE_TTL_MS = 5L * 60L * 1_000L
        private const val MAX_PAYLOAD_CHARS = 512 * 1024
    }
}
