package app.pistelab.android.data.remote.austria

import app.pistelab.android.domain.austria.AustrianFederalState
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AustriaAvalancheRepositoryTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var server: HttpServer
    private lateinit var albinaBaseUrl: String
    private lateinit var eawsFallbackBaseUrl: String
    private val recordedRequests = CopyOnWriteArrayList<String>()
    private var requestHandler: (String) -> Pair<Int, String> = { 404 to "not found" }

    private val okHttpClient = OkHttpClient.Builder().build()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @BeforeEach
    fun setUp() {
        recordedRequests.clear()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange: HttpExchange ->
            val path = exchange.requestURI.rawPath
            recordedRequests.add(path)
            val (code, body) = requestHandler(path)
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val host = "http://127.0.0.1:${server.address.port}"
        albinaBaseUrl = "$host/albina/latest"
        eawsFallbackBaseUrl = "$host/eaws_bulletins"
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `fetches primary ALBINA with language routing filters neighbor states caches on disk and degrades stale`() =
        runBlocking {
            val clockMs = AtomicLong(Instant.parse("2026-12-14T10:00:00Z").toEpochMilli())
            val offline = AtomicBoolean(true)

            val tirolDePayload = """
                {
                  "bulletins": [
                    {
                      "bulletinID": "it-32-ignore",
                      "lang": "de",
                      "publicationTime": "2026-12-14T07:00:00Z",
                      "validTime": { "startTime": "2026-12-14T00:00:00Z", "endTime": "2026-12-15T00:00:00Z" },
                      "regions": [{ "regionID": "IT-32-BZ-01", "name": "Südtirol Nord" }],
                      "dangerRatings": [{ "mainValue": "high" }]
                    },
                    {
                      "bulletinID": "at-07-oetztal",
                      "lang": "de",
                      "publicationTime": "2026-12-14T07:00:00Z",
                      "validTime": { "startTime": "2026-12-14T00:00:00Z", "endTime": "2026-12-15T00:00:00Z" },
                      "regions": [
                        { "regionID": "AT-07-20-01", "name": "Zentrale Ötztaler Alpen" },
                        { "regionID": "AT-07-17-02", "name": "Kitzbüheler Alpen Ost" }
                      ],
                      "dangerRatings": [
                        { "mainValue": "considerable", "elevation": { "lowerBound": "2200" } },
                        { "mainValue": "moderate", "elevation": { "upperBound": "2200" } }
                      ],
                      "avalancheProblems": [
                        { "problemType": "wind_slab", "aspects": ["N", "NE", "E"], "elevation": { "lowerBound": "2200" } }
                      ],
                      "avalancheActivity": {
                        "highlights": "Frischer Triebschnee in Kammlagen.",
                        "comment": "Vorsicht in steilen Nordhängen."
                      }
                    }
                  ]
                }
            """.trimIndent()

            requestHandler = { path ->
                if (offline.get()) {
                    503 to """{"error":"unavailable"}"""
                } else {
                    when (path) {
                        "/albina/latest/AT-07_de_CAAMLv6.json" -> 200 to tirolDePayload
                        else -> 404 to "not found"
                    }
                }
            }

            val cacheDir = File(tempDir, "austria_avalanche_cache")
            val repo1 = AustriaAvalancheRepository(
                baseOkHttpClient = okHttpClient,
                json = json,
                ioDispatcher = Dispatchers.IO,
                albinaBaseUrlOverride = albinaBaseUrl,
                eawsFallbackBaseUrl = eawsFallbackBaseUrl,
                cacheDir = cacheDir,
                nowProvider = { clockMs.get() }
            )

            // 1. Cold outage MUST fail and MUST NOT poison cache
            val coldFail = repo1.getBulletinForResort(
                state = AustrianFederalState.AT_07,
                preferredRegionCode = "AT-07-20",
                appLanguageTag = "de-AT"
            )
            assertTrue(coldFail.isFailure)

            // 2. Network recovers -> fetches ALBINA DE and resolves prefix AT-07-20 -> AT-07-20-01
            offline.set(false)
            recordedRequests.clear()
            val live = repo1.getBulletinForResort(
                state = AustrianFederalState.AT_07,
                preferredRegionCode = "AT-07-20",
                appLanguageTag = "de-AT"
            ).getOrThrow()

            assertFalse(live.isStale)
            assertEquals(AustrianFederalState.AT_07, live.state)
            assertEquals("AT-07-20-01", live.bulletin.regionCode)
            assertEquals("Zentrale Ötztaler Alpen", live.bulletin.regionName)
            assertEquals(3, live.bulletin.maxDangerLevel)
            assertEquals("de", live.bulletin.language)
            assertEquals(listOf("/albina/latest/AT-07_de_CAAMLv6.json"), recordedRequests.toList())
            assertTrue(File(cacheDir, "avalanche_AT-07_de.json").isFile)

            // 3. Exact match from memory cache (0 HTTP calls)
            recordedRequests.clear()
            val exactCached = repo1.getBulletinForResort(
                state = AustrianFederalState.AT_07,
                preferredRegionCode = "AT-07-17-02",
                appLanguageTag = "de-AT"
            ).getOrThrow()
            assertEquals(0, recordedRequests.size)
            assertEquals("AT-07-17-02", exactCached.bulletin.regionCode)
            assertEquals("Kitzbüheler Alpen Ost", exactCached.bulletin.regionName)

            // 4. Fresh repo instance within 1-hour TTL reads disk cache with 0 HTTP calls
            clockMs.addAndGet(20 * 60 * 1_000L)
            val repo2 = AustriaAvalancheRepository(
                baseOkHttpClient = okHttpClient,
                json = json,
                ioDispatcher = Dispatchers.IO,
                albinaBaseUrlOverride = albinaBaseUrl,
                eawsFallbackBaseUrl = eawsFallbackBaseUrl,
                cacheDir = cacheDir,
                nowProvider = { clockMs.get() }
            )
            val diskHit = repo2.getBulletinForResort(
                state = AustrianFederalState.AT_07,
                preferredRegionCode = "AT-07-20",
                appLanguageTag = "de-AT"
            ).getOrThrow()
            assertEquals(0, recordedRequests.size)
            assertFalse(diskHit.isStale)
            assertEquals("AT-07-20-01", diskHit.bulletin.regionCode)

            // 5. After 1-hour TTL expiry while offline -> graceful stale cache fallback
            clockMs.addAndGet(65 * 60 * 1_000L)
            offline.set(true)
            recordedRequests.clear()
            val stale = repo2.getBulletinForResort(
                state = AustrianFederalState.AT_07,
                preferredRegionCode = "AT-07-20",
                appLanguageTag = "de-AT"
            ).getOrThrow()
            assertTrue(stale.isStale)
            assertEquals("AT-07-20-01", stale.bulletin.regionCode)
            // Attempted primary + today EAWS + yesterday EAWS before degrading to stale cache
            assertEquals(3, recordedRequests.size)
        }

    @Test
    fun `falls back to unified EAWS archive yesterday CET when ALBINA primary fails and today returns 404`() =
        runBlocking {
            val clockMs = AtomicLong(Instant.parse("2026-12-14T06:15:00Z").toEpochMilli())

            val fallbackPayload = """
                {
                  "bulletins": [
                    {
                      "bulletinID": "at-05-fallback",
                      "lang": "en",
                      "publicationTime": "2026-12-13T17:00:00Z",
                      "regions": [
                        { "regionID": "AT-05-08", "name": "Radstädter Tauern" }
                      ],
                      "dangerRatings": [
                        { "mainValue": "moderate" }
                      ],
                      "highlights": "Moderate wind slab above treeline."
                    }
                  ]
                }
            """.trimIndent()

            requestHandler = { path ->
                when (path) {
                    "/albina/latest/AT-05_en_CAAMLv6.json" -> 503 to "albina down"
                    "/eaws_bulletins/2026-12-14/2026-12-14-AT-05.json" -> 404 to "not yet published"
                    "/eaws_bulletins/2026-12-13/2026-12-13-AT-05.json" -> 200 to fallbackPayload
                    else -> 404 to "missing"
                }
            }

            val repo = AustriaAvalancheRepository(
                baseOkHttpClient = okHttpClient,
                json = json,
                ioDispatcher = Dispatchers.IO,
                albinaBaseUrlOverride = albinaBaseUrl,
                eawsFallbackBaseUrl = eawsFallbackBaseUrl,
                cacheDir = File(tempDir, "austria_eaws_fallback_cache"),
                nowProvider = { clockMs.get() }
            )

            // AT-05 only supports de/en so Slovak app language routes to en
            val result = repo.getBulletinForResort(
                state = AustrianFederalState.AT_05,
                preferredRegionCode = "AT-05-08",
                appLanguageTag = "sk-SK"
            ).getOrThrow()

            assertFalse(result.isStale)
            assertEquals(AustrianFederalState.AT_05, result.state)
            assertEquals("AT-05-08", result.bulletin.regionCode)
            assertEquals("Radstädter Tauern", result.bulletin.regionName)
            assertEquals(2, result.bulletin.maxDangerLevel)
            assertEquals(
                listOf(
                    "/albina/latest/AT-05_en_CAAMLv6.json",
                    "/eaws_bulletins/2026-12-14/2026-12-14-AT-05.json",
                    "/eaws_bulletins/2026-12-13/2026-12-13-AT-05.json"
                ),
                recordedRequests.toList()
            )

            // Coordinates outside Austria return null without HTTP requests
            recordedRequests.clear()
            val foreign = repo.getBulletinForCoordinate(48.64, 14.22, "en").getOrThrow()
            assertNull(foreign)
            assertEquals(0, recordedRequests.size)
        }
}
