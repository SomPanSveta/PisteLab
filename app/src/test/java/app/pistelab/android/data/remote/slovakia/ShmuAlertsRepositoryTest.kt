package app.pistelab.android.data.remote.slovakia

import app.pistelab.android.domain.slovakia.ShmuAlertCategory
import app.pistelab.android.domain.slovakia.ShmuAlertSeverity
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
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
import org.junit.jupiter.api.io.TempDir

class ShmuAlertsRepositoryTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val sampleAtomXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
          <entry>
            <cap:identifier>SHMU-LM-1</cap:identifier>
            <cap:event>Vietor na horách</cap:event>
            <cap:severity>Severe</cap:severity>
            <cap:onset>2026-12-14T10:00:00Z</cap:onset>
            <cap:expires>2026-12-15T10:00:00Z</cap:expires>
            <cap:areaDesc>Liptovský Mikuláš</cap:areaDesc>
            <cap:geocode><valueName>EMMA_ID</valueName><value>SK405</value></cap:geocode>
          </entry>
          <entry>
            <cap:identifier>SHMU-PP-1</cap:identifier>
            <cap:event>Snehové jazyky a záveje</cap:event>
            <cap:severity>Moderate</cap:severity>
            <cap:onset>2026-12-14T11:00:00Z</cap:onset>
            <cap:expires>2026-12-15T12:00:00Z</cap:expires>
            <cap:areaDesc>Poprad</cap:areaDesc>
            <cap:geocode><valueName>EMMA_ID</valueName><value>SK707</value></cap:geocode>
          </entry>
        </feed>
    """.trimIndent()

    @Test
    fun `filters by resort districts caches to memory and disk and degrades gracefully offline`(
        @TempDir tempDir: File
    ) = runBlocking {
        val fakeClockMs = AtomicLong(Instant.parse("2026-12-14T12:00:00Z").toEpochMilli())
        val httpCalls = AtomicInteger(0)
        val offline = AtomicBoolean(false)

        val client = mockOkHttpClient { url ->
            httpCalls.incrementAndGet()
            if (offline.get()) {
                httpResponse(url, 503, "Service Unavailable")
            } else {
                httpResponse(url, 200, sampleAtomXml, "application/atom+xml")
            }
        }

        val cacheFile = File(File(tempDir, "slovakia_live_cache"), "shmu_alerts.json")
        val repo1 = ShmuAlertsRepository(
            cacheFileProvider = { cacheFile },
            baseOkHttpClient = client,
            json = json,
            ioDispatcher = Dispatchers.IO,
            clock = { fakeClockMs.get() }
        )

        // 1. Outside Slovakia skips network completely
        val outside = repo1.getAlertsForResort(latitude = 45.92, longitude = 6.87).getOrThrow()
        assertTrue(outside.alerts.isEmpty())
        assertEquals(0, httpCalls.get())

        // 2. Jasná fetches feed once and returns only SK405/SK603 alerts
        val jasna = repo1.getAlertsForResort(presetId = "sk_jasna").getOrThrow()
        assertFalse(jasna.isStale)
        assertEquals(1, jasna.alerts.size)
        assertEquals("SK405", jasna.alerts.single().emmaId)
        assertEquals(ShmuAlertSeverity.ORANGE_2, jasna.alerts.single().severity)
        assertEquals(ShmuAlertCategory.WIND_MOUNTAINS, jasna.alerts.single().category)
        assertEquals(1, httpCalls.get())
        assertTrue(cacheFile.isFile && cacheFile.length() > 0L)

        // 3. Tatranská Lomnica within 15-min TTL hits memory cache (0 extra HTTP calls)
        val lomnica = repo1.getAlertsForResort(presetId = "sk_tatranska_lomnica").getOrThrow()
        assertEquals(1, httpCalls.get())
        assertEquals(1, lomnica.alerts.size)
        assertEquals("SK707", lomnica.alerts.single().emmaId)
        assertEquals(ShmuAlertCategory.SNOW_DRIFTS, lomnica.alerts.single().category)

        // 4. Fresh repository instance loads from disk cache with 0 extra HTTP calls
        val repo2 = ShmuAlertsRepository(
            cacheFileProvider = { cacheFile },
            baseOkHttpClient = client,
            json = json,
            ioDispatcher = Dispatchers.IO,
            clock = { fakeClockMs.get() }
        )
        val fromDisk = repo2.getAlertsForResort(presetId = "sk_jasna").getOrThrow()
        assertFalse(fromDisk.isStale)
        assertEquals(1, httpCalls.get())
        assertEquals("SK405", fromDisk.alerts.single().emmaId)

        // 5. After 15-min TTL expires while offline, returns stale cached alerts gracefully
        fakeClockMs.addAndGet(ShmuAlertsRepository.CACHE_TTL_MS + 60_000L)
        offline.set(true)
        val stale = repo2.getAlertsForResort(presetId = "sk_jasna").getOrThrow()
        assertTrue(stale.isStale)
        assertEquals(2, httpCalls.get())
        assertEquals(1, stale.alerts.size)
        assertEquals("SK405", stale.alerts.single().emmaId)
    }

    @Test
    fun `returns failure when offline with no cached snapshot`(@TempDir tempDir: File) = runBlocking {
        val client = mockOkHttpClient { url ->
            httpResponse(url, 503, "offline")
        }
        val cacheFile = File(tempDir, "shmu_alerts.json")
        val repo = ShmuAlertsRepository(
            cacheFileProvider = { cacheFile },
            baseOkHttpClient = client,
            json = json,
            ioDispatcher = Dispatchers.IO
        )

        val result = repo.getAlertsForResort(presetId = "sk_jasna")
        assertTrue(result.isFailure)
    }

    private fun mockOkHttpClient(handler: (String) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request().url.toString()) })
            .build()
    }

    private fun httpResponse(
        url: String,
        code: Int,
        body: String,
        contentType: String = "text/plain"
    ): Response {
        val req = Request.Builder().url(url).build()
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(body.toResponseBody(contentType.toMediaType()))
            .build()
    }
}
