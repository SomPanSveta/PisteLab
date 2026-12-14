package app.pistelab.android.domain.weather

import app.pistelab.android.data.remote.weather.PrecipitationRadarRepository
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RainViewerRadarParserTest {

    private fun buildRainViewerJson(frameCount: Int): String {
        val baseTime = 1_765_700_000L
        val entries = (0 until frameCount).joinToString(",") { idx ->
            val ts = baseTime + idx * 600L
            """{"time":$ts,"path":"/v2/radar/$ts"}"""
        }
        return """
            {
              "version": "2.0",
              "generated": 1765710000,
              "host": "https://tilecache.rainviewer.com",
              "radar": {
                "past": [$entries],
                "nowcast": []
              }
            }
        """.trimIndent()
    }

    @Test
    fun `parses RainViewer weather-maps json keeps latest 8 past frames and builds MapLibre tile URLs`() {
        val rawJson = buildRainViewerJson(frameCount = 12)
        val fetchedAt = 1_765_710_123_000L

        val timeline = RainViewerRadarParser.parseWeatherMapsJson(rawJson, fetchedAtEpochMs = fetchedAt)
            .getOrThrow()

        assertFalse(timeline.isStale)
        assertEquals(fetchedAt, timeline.fetchedAtEpochMs)
        assertEquals("https://tilecache.rainviewer.com", timeline.host)
        assertEquals(RainViewerRadarParser.MAX_PAST_FRAMES, timeline.frames.size)

        // Oldest kept frame is index 4 (12 - 8 = 4), newest is index 11
        val expectedFirstTs = 1_765_700_000L + 4 * 600L
        val expectedLastTs = 1_765_700_000L + 11 * 600L
        assertEquals(expectedFirstTs, timeline.frames.first().timestampEpochSec)
        assertEquals(expectedLastTs, timeline.frames.last().timestampEpochSec)
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/$expectedLastTs/256/{z}/{x}/{y}/2/1_1.png",
            timeline.frames.last().tileUrlTemplate
        )
    }

    @Test
    fun `normalizes host trailing slash and path leading slash and sorts ascending`() {
        val rawJson = """
            {
              "host": "https://tilecache.rainviewer.com/",
              "radar": {
                "past": [
                  {"time": 1765701200, "path": "v2/radar/1765701200"},
                  {"time": 1765700600, "path": "/v2/radar/1765700600"},
                  {"time": 0, "path": "/v2/radar/invalid"},
                  {"time": 1765701800, "path": ""}
                ]
              }
            }
        """.trimIndent()

        val timeline = RainViewerRadarParser.parseWeatherMapsJson(rawJson, fetchedAtEpochMs = 1_000L)
            .getOrThrow()

        assertEquals("https://tilecache.rainviewer.com", timeline.host)
        assertEquals(2, timeline.frames.size)
        assertEquals(1765700600L, timeline.frames[0].timestampEpochSec)
        assertEquals(1765701200L, timeline.frames[1].timestampEpochSec)
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/1765701200/256/{z}/{x}/{y}/2/1_1.png",
            timeline.frames[1].tileUrlTemplate
        )
    }

    @Test
    fun `rejects empty malformed missing host or empty past frames payloads`() {
        assertTrue(RainViewerRadarParser.parseWeatherMapsJson("").isFailure)
        assertTrue(RainViewerRadarParser.parseWeatherMapsJson("{bad json").isFailure)
        assertTrue(
            RainViewerRadarParser.parseWeatherMapsJson("""{"host":"","radar":{"past":[{"time":100,"path":"/p"}]}}""").isFailure
        )
        assertTrue(
            RainViewerRadarParser.parseWeatherMapsJson("""{"host":"https://tilecache.rainviewer.com","radar":{"past":[]}}""").isFailure
        )
    }

    @Test
    fun `repository caches radar timeline for 5 minutes and falls back to stale cache offline`() = runBlocking {
        val fakeClockMs = AtomicLong(1_765_710_000_000L)
        val httpCalls = AtomicInteger(0)
        val offline = AtomicBoolean(false)

        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                httpCalls.incrementAndGet()
                val req = chain.request()
                val code = if (offline.get()) 503 else 200
                val body = if (offline.get()) "offline" else buildRainViewerJson(10)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Error")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val repo = PrecipitationRadarRepository(
            baseOkHttpClient = client,
            ioDispatcher = Dispatchers.IO,
            clock = { fakeClockMs.get() }
        )

        val first = repo.getRadarTimeline().getOrThrow()
        assertFalse(first.isStale)
        assertEquals(8, first.frames.size)
        assertEquals(1, httpCalls.get())

        // Within 5-minute TTL -> memory cache hit (0 extra network calls)
        fakeClockMs.addAndGet(2L * 60L * 1_000L)
        val cached = repo.getRadarTimeline().getOrThrow()
        assertFalse(cached.isStale)
        assertEquals(1, httpCalls.get())

        // Past 5-minute TTL while offline -> stale fallback
        fakeClockMs.addAndGet(PrecipitationRadarRepository.CACHE_TTL_MS)
        offline.set(true)
        val stale = repo.getRadarTimeline().getOrThrow()
        assertTrue(stale.isStale)
        assertEquals(8, stale.frames.size)
        assertEquals(2, httpCalls.get())
    }
}
