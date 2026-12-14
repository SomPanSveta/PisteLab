package app.pistelab.android.data.remote.czechia

import app.pistelab.android.domain.czechia.CzechAvalancheRegion
import app.pistelab.android.domain.czechia.CzechStationsAndWebcams
import app.pistelab.android.domain.slovakia.AvalancheTendency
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

class CzechiaRepositoriesIntegrationTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val recordedPaths = CopyOnWriteArrayList<String>()
    private var requestHandler: (String) -> Pair<Int, String> = { 404 to "not found" }

    private val okHttpClient = OkHttpClient.Builder().build()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @BeforeEach
    fun setUp() {
        recordedPaths.clear()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange: HttpExchange ->
            val path = exchange.requestURI.rawPath
            recordedPaths.add(path)
            val (code, body) = requestHandler(path)
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}/"
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `CHMU repository handles UTC rollover disk cache hit stale fallback and non-poisoning outage`() = runBlocking {
        val clockMs = AtomicLong(Instant.parse("2026-12-14T00:05:00Z").toEpochMilli())
        val offline = AtomicBoolean(true)

        val lucniWsi = CzechStationsAndWebcams.STATION_LUCNI_BOUDA.stationWsi
        val lucniYesterdayPayload = """
            {
              "data": {
                "data": {
                  "header": "STATION,ELEMENT,DT,VAL,FLAG,QUALITY",
                  "values": [
                    ["$lucniWsi", "T", "2026-12-13T23:40:00Z", -7.5, "", 5.0],
                    ["$lucniWsi", "F", "2026-12-13T23:40:00Z", 12.0, "", 5.0],
                    ["$lucniWsi", "Fmax", "2026-12-13T23:40:00Z", 19.5, "", 5.0],
                    ["$lucniWsi", "SCEa", "2026-12-13T23:40:00Z", 84.0, "", 5.0]
                  ]
                }
              }
            }
        """.trimIndent()

        requestHandler = { path ->
            if (offline.get()) {
                503 to """{"error":"outage"}"""
            } else {
                when (path) {
                    // At 00:05Z today's file is not published yet -> HTTP 404 triggers UTC yesterday fallback
                    "/10m-$lucniWsi-20261214.json" -> 404 to "not ready"
                    "/10m-$lucniWsi-20261213.json" -> 200 to lucniYesterdayPayload
                    else -> 404 to "missing"
                }
            }
        }

        val cacheDir = File(tempDir, "chmu_cache_1")
        val repo1 = ChmuWeatherRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            baseUrl = baseUrl,
            cacheDir = cacheDir,
            nowProvider = { clockMs.get() }
        )

        // 1. Cold outage MUST fail and MUST NOT poison the cache
        val coldFail = repo1.getStations(listOf(CzechStationsAndWebcams.STATION_LUCNI_BOUDA))
        assertTrue(coldFail.isFailure)

        // 2. Network recovers -> immediate retry without forceRefresh succeeds via UTC yesterday fallback
        offline.set(false)
        recordedPaths.clear()
        val live = repo1.getStations(listOf(CzechStationsAndWebcams.STATION_LUCNI_BOUDA)).getOrThrow()
        assertFalse(live.isStale)
        assertEquals(1, live.readings.size)
        assertEquals(-7.5f, live.readings.single().temperatureC!!, 0.01f)
        assertEquals(0.84f, live.readings.single().snowDepthMeters!!, 0.001f)
        assertTrue(live.readings.single().isWindHoldRisk)
        assertEquals(
            listOf("/10m-$lucniWsi-20261214.json", "/10m-$lucniWsi-20261213.json"),
            recordedPaths.toList()
        )

        // 3. Fresh repository instance reads disk cache within 5-min TTL with ZERO HTTP requests
        recordedPaths.clear()
        clockMs.addAndGet(2 * 60 * 1_000L) // +2 min
        val repo2 = ChmuWeatherRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            baseUrl = baseUrl,
            cacheDir = cacheDir,
            nowProvider = { clockMs.get() }
        )
        val fromDisk = repo2.getStations(listOf(CzechStationsAndWebcams.STATION_LUCNI_BOUDA)).getOrThrow()
        assertFalse(fromDisk.isStale)
        assertEquals(0, recordedPaths.size)
        assertEquals(-7.5f, fromDisk.readings.single().temperatureC!!, 0.01f)

        // 4. Advance past 5-minute TTL while offline -> degrades gracefully to stale cache
        clockMs.addAndGet(10 * 60 * 1_000L) // +10 min
        offline.set(true)
        val stale = repo2.getStations(listOf(CzechStationsAndWebcams.STATION_LUCNI_BOUDA)).getOrThrow()
        assertTrue(stale.isStale)
        assertEquals(lucniWsi, stale.readings.single().stationWsi)
    }

    @Test
    fun `CHMU repository handles empty-reading rollover and partial station failures`() = runBlocking {
        val clockMs = AtomicLong(Instant.parse("2026-12-14T00:10:00Z").toEpochMilli())
        val snezkaWsi = CzechStationsAndWebcams.STATION_SNEZKA.stationWsi
        val pradedWsi = CzechStationsAndWebcams.STATION_PRADED.stationWsi

        val emptyToday = """{"data":{"data":{"header":"STATION,ELEMENT,DT,VAL","values":[]}}}"""
        val snezkaYesterday = """
            {"data":{"data":{"header":"STATION,ELEMENT,DT,VAL","values":[
              ["$snezkaWsi","T","2026-12-13T23:50:00Z",-11.0]
            ]}}}
        """.trimIndent()

        requestHandler = { path ->
            when (path) {
                "/10m-$snezkaWsi-20261214.json" -> 200 to emptyToday
                "/10m-$snezkaWsi-20261213.json" -> 200 to snezkaYesterday
                "/10m-$pradedWsi-20261214.json" -> 503 to "service unavailable"
                else -> 404 to "not found"
            }
        }

        val repo = ChmuWeatherRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            baseUrl = baseUrl,
            cacheDir = File(tempDir, "chmu_cache_2"),
            nowProvider = { clockMs.get() }
        )

        val snapshot = repo.getStations(
            listOf(
                CzechStationsAndWebcams.STATION_SNEZKA,
                CzechStationsAndWebcams.STATION_PRADED
            )
        ).getOrThrow()

        assertFalse(snapshot.isStale)
        assertEquals(1, snapshot.readings.size)
        assertEquals(snezkaWsi, snapshot.readings.single().stationWsi)
        assertEquals(-11.0f, snapshot.readings.single().temperatureC!!, 0.01f)
    }

    @Test
    fun `HS CR repository handles CET rollover raw JSON 3-day trend disk cache and stale fallback`() = runBlocking {
        // 06:30 CET on 2026-12-14 (before morning publication) -> falls back to 2026-12-13
        val clockMs = AtomicLong(Instant.parse("2026-12-14T05:30:00Z").toEpochMilli())
        val offline = AtomicBoolean(false)
        val rawMissing = AtomicBoolean(false)

        val yesterdayCaaml = """
            {
              "bulletins": [
                {
                  "bulletinID": "4510",
                  "customData": { "ALBINA": { "mainDate": "2026-12-13" } },
                  "publicationTime": "2026-12-13T07:45:00+01:00",
                  "regions": [{ "regionID": "CZ-04" }],
                  "dangerRatings": [{ "mainValue": "moderate" }],
                  "avalancheProblems": [
                    { "problemType": "wind_slab", "aspects": ["E", "SE"], "elevation": { "lowerBound": "1200" } }
                  ],
                  "avalancheActivity": { "comment": "Krkonoše 2. stupeň." }
                }
              ]
            }
        """.trimIndent()

        val yesterdayRaw = """
            [
              {
                "id": "4510",
                "region_id": "04",
                "region_abbr": "MR-CZ-GI",
                "warning_level": 2,
                "warning_level_forecast": 2,
                "warning_level_d1": 2,
                "warning_level_d2": 1,
                "warning_level_d3": 1,
                "danger_patterns": [{"xml_tag": "danger_pattern", "type": "DP6"}]
              }
            ]
        """.trimIndent()

        requestHandler = { path ->
            if (offline.get()) {
                503 to "offline"
            } else {
                when (path) {
                    "/2026-12-14/2026-12-14-CZ.json" -> 404 to "not published yet"
                    "/2026-12-13/2026-12-13-CZ.json" -> 200 to yesterdayCaaml
                    "/2026-12-13/2026-12-13-CZ.raw.json" -> if (rawMissing.get()) 404 to "missing" else 200 to yesterdayRaw
                    else -> 404 to "not found"
                }
            }
        }

        val cacheDir = File(tempDir, "hscz_cache_1")
        val repo1 = HsCzAvalancheRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            baseUrl = baseUrl,
            cacheDir = cacheDir,
            nowProvider = { clockMs.get() }
        )

        // 1. Non-avalanche range (Klínovec) returns null with ZERO network calls
        val nonAvalanche = repo1.getBulletinForCoordinate(50.396, 12.968).getOrThrow()
        assertNull(nonAvalanche)
        assertEquals(0, recordedPaths.size)

        // 2. Krkonoše triggers CET yesterday fallback and enriches 3-day trend + DP6 from raw JSON
        val result = repo1.getBulletinForRegion(CzechAvalancheRegion.CZ_04).getOrThrow()
        assertFalse(result.isStale)
        assertEquals("2026-12-13", result.bulletinDate)
        assertEquals(2, result.bulletin.maxDangerLevel)
        assertEquals(AvalancheTendency.DECREASING, result.bulletin.tendency)
        assertEquals("2 → 1 → 1 · DP6", result.bulletin.tendencyComment)
        assertEquals(
            listOf(
                "/2026-12-14/2026-12-14-CZ.json",
                "/2026-12-13/2026-12-13-CZ.json",
                "/2026-12-13/2026-12-13-CZ.raw.json"
            ),
            recordedPaths.toList()
        )

        // 3. Fresh repository reads 1-hour disk cache with ZERO HTTP requests
        recordedPaths.clear()
        clockMs.addAndGet(30 * 60 * 1_000L) // +30 min
        val repo2 = HsCzAvalancheRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            baseUrl = baseUrl,
            cacheDir = cacheDir,
            nowProvider = { clockMs.get() }
        )
        val cached = repo2.getBulletinForRegion(CzechAvalancheRegion.CZ_04).getOrThrow()
        assertFalse(cached.isStale)
        assertEquals(0, recordedPaths.size)
        assertEquals("2 → 1 → 1 · DP6", cached.bulletin.tendencyComment)

        // 4. Offline forceRefresh degrades gracefully to stale cache
        offline.set(true)
        val stale = repo2.getBulletinForRegion(CzechAvalancheRegion.CZ_04, forceRefresh = true).getOrThrow()
        assertTrue(stale.isStale)
        assertEquals(2, stale.bulletin.maxDangerLevel)

        // 5. Missing raw JSON on refresh still succeeds with CAAMLv6 data
        offline.set(false)
        rawMissing.set(true)
        val caamlOnly = repo2.getBulletinForRegion(CzechAvalancheRegion.CZ_04, forceRefresh = true).getOrThrow()
        assertFalse(caamlOnly.isStale)
        assertEquals(2, caamlOnly.bulletin.maxDangerLevel)
        assertEquals(AvalancheTendency.UNKNOWN, caamlOnly.bulletin.tendency)
        assertNull(caamlOnly.bulletin.tendencyComment)
    }
}
