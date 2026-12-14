package app.pistelab.android.data.remote.austria

import app.pistelab.android.domain.austria.AustriaWeatherSource
import app.pistelab.android.domain.austria.AustrianStationsAndWebcams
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AustriaWeatherRepositoryTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var server: HttpServer
    private lateinit var geoSphereUrl: String
    private lateinit var lwdUrl: String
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
            val pathAndQuery = buildString {
                append(exchange.requestURI.rawPath)
                exchange.requestURI.rawQuery?.let { append('?').append(it) }
            }
            recordedRequests.add(pathAndQuery)
            val (code, body) = requestHandler(pathAndQuery)
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val host = "http://127.0.0.1:${server.address.port}"
        geoSphereUrl = "$host/tawes-v1-10min"
        lwdUrl = "$host/lwd/stations.geojson"
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `batches GeoSphere call merges Tirol LWD stations caches on disk degrades stale and never poisons cold error`() =
        runBlocking {
            val clockMs = AtomicLong(Instant.parse("2026-12-14T10:15:00Z").toEpochMilli())
            val offline = AtomicBoolean(true)

            val geoPayload = """
                {
                  "timestamps": ["2026-12-14T10:00+00:00"],
                  "features": [
                    {
                      "type": "Feature",
                      "geometry": { "type": "Point", "coordinates": [10.86167, 46.91278] },
                      "properties": {
                        "station": "11318",
                        "parameters": {
                          "TL": { "data": [-11.2] },
                          "FF": { "data": [10.4] },
                          "FFX": { "data": [17.8] }
                        }
                      }
                    },
                    {
                      "type": "Feature",
                      "geometry": { "type": "Point", "coordinates": [10.87917, 46.92694] },
                      "properties": {
                        "station": "11316",
                        "parameters": {
                          "TL": { "data": [-8.5] },
                          "SCHNEE": { "data": [160.0] }
                        }
                      }
                    },
                    {
                      "type": "Feature",
                      "geometry": { "type": "Point", "coordinates": [11.02444, 46.86694] },
                      "properties": {
                        "station": "11127",
                        "parameters": {
                          "TL": { "data": [-4.2] },
                          "SCHNEE": { "data": [78.0] }
                        }
                      }
                    }
                  ]
                }
            """.trimIndent()

            val lwdPayload = """
                {
                  "type": "FeatureCollection",
                  "features": [
                    {
                      "type": "Feature",
                      "id": "SCHWARZE_SCHNEID",
                      "geometry": { "type": "Point", "coordinates": [10.9450, 46.9250, 3370] },
                      "properties": {
                        "name": "Schwarze Schneid",
                        "LWD-Region": "AT-07-19 Ötztaler Alpen",
                        "date": "2026-12-14T11:00:00+01:00",
                        "LT": -12.8,
                        "WG": 29.88,
                        "WG_BOE": 42.48
                      }
                    },
                    {
                      "type": "Feature",
                      "id": "PITZTALER_LWD",
                      "geometry": { "type": "Point", "coordinates": [10.87917, 46.92694, 2837] },
                      "properties": {
                        "name": "Pitztaler Gletscher",
                        "LWD-Region": "AT-07-19 Ötztaler Alpen",
                        "date": "2026-12-14T11:00:00+01:00",
                        "LT": -8.4,
                        "HS": 186.4,
                        "HSD24": 12.4
                      }
                    },
                    {
                      "type": "Feature",
                      "id": "DAUNFERNER",
                      "geometry": { "type": "Point", "coordinates": [11.1600, 46.9850, 3120] },
                      "properties": {
                        "name": "Stubaier Daunferner",
                        "LWD-Region": "AT-07-22 Stubaier Alpen Mitte",
                        "date": "2026-12-14T11:00:00+01:00",
                        "LT": -10.1,
                        "HS": 116.4,
                        "HSD24": 15.1
                      }
                    }
                  ]
                }
            """.trimIndent()

            requestHandler = { path ->
                if (offline.get()) {
                    503 to """{"error":"service unavailable"}"""
                } else {
                    when {
                        path.startsWith("/tawes-v1-10min?") -> 200 to geoPayload
                        path == "/lwd/stations.geojson" -> 200 to lwdPayload
                        else -> 404 to "missing"
                    }
                }
            }

            val cacheDir = File(tempDir, "austria_live_cache_test")
            val repo1 = AustriaWeatherRepository(
                baseOkHttpClient = okHttpClient,
                json = json,
                ioDispatcher = Dispatchers.IO,
                geoSphereBaseUrl = geoSphereUrl,
                lwdGeoJsonUrl = lwdUrl,
                cacheDir = cacheDir,
                nowProvider = { clockMs.get() }
            )

            val soeldenLat = 46.965
            val soeldenLon = 11.007
            val preferredIds = listOf("11318", "11316", "11127")

            // 1. Cold outage MUST fail and MUST NOT poison cache
            val coldFail = repo1.getStationsForLocation(
                preferredStationIds = preferredIds,
                latitude = soeldenLat,
                longitude = soeldenLon
            )
            assertTrue(coldFail.isFailure)

            // 2. Network recovers -> immediate call (without forceRefresh) fetches 1 batched GeoSphere + 1 LWD Tirol
            offline.set(false)
            recordedRequests.clear()
            val live = repo1.getStationsForLocation(
                preferredStationIds = preferredIds,
                latitude = soeldenLat,
                longitude = soeldenLon
            ).getOrThrow()

            assertFalse(live.isStale)
            // Exactly 2 HTTP calls: 1 batched GeoSphere + 1 LWD Tirol (auto-triggered for AT-07)
            assertEquals(2, recordedRequests.size)
            val geoReq = recordedRequests.single { it.startsWith("/tawes-v1-10min?") }
            assertTrue(geoReq.contains("station_ids=11127,11316,11318"))
            assertTrue(geoReq.contains("parameters=TL,FF,FFX,DD,RF,P,RR,SCHNEE"))
            assertTrue(recordedRequests.contains("/lwd/stations.geojson"))

            // Merged readings: max 4, ordered highest first, co-located Pitztaler Gletscher deduplicated & enriched
            assertEquals(4, live.readings.size)
            assertEquals("11318", live.readings[0].stationId) // Brunnenkogel 3437m
            assertEquals("lwd_schwarze_schneid", live.readings[1].stationId) // Schwarze Schneid 3370m
            assertEquals(AustriaWeatherSource.LWD_TIROL, live.readings[1].source)
            assertEquals(8.3f, live.readings[1].windSpeedMps!!, 0.05f)
            assertEquals(11.8f, live.readings[1].windGustMps!!, 0.05f)
            // Pitztaler Gletscher enriched with HSD24 (0.124m) instead of duplicated
            val pitztaler = live.readings.single { it.stationName == "Pitztaler Gletscher" }
            assertEquals("11316", pitztaler.stationId)
            assertEquals(1.60f, pitztaler.snowDepthMeters!!, 0.001f)
            assertEquals(0.124f, pitztaler.newSnow24hMeters!!, 0.001f)

            // 3. Fresh repo instance within 5-min TTL reads BOTH disk caches with ZERO HTTP requests
            recordedRequests.clear()
            clockMs.addAndGet(3 * 60 * 1_000L) // +3 min (< 5 min GeoSphere & < 10 min LWD TTL)
            val repo2 = AustriaWeatherRepository(
                baseOkHttpClient = okHttpClient,
                json = json,
                ioDispatcher = Dispatchers.IO,
                geoSphereBaseUrl = geoSphereUrl,
                lwdGeoJsonUrl = lwdUrl,
                cacheDir = cacheDir,
                nowProvider = { clockMs.get() }
            )
            val fromDisk = repo2.getStationsForLocation(
                preferredStationIds = preferredIds,
                latitude = soeldenLat,
                longitude = soeldenLon
            ).getOrThrow()
            assertFalse(fromDisk.isStale)
            assertEquals(0, recordedRequests.size)
            assertEquals(4, fromDisk.readings.size)

            // 4. Advance +4 min (total +7 min: GeoSphere expired, LWD still fresh!) while offline -> stale GeoSphere + fresh LWD
            clockMs.addAndGet(4 * 60 * 1_000L)
            offline.set(true)
            recordedRequests.clear()
            val partiallyStale = repo2.getStationsForLocation(
                preferredStationIds = preferredIds,
                latitude = soeldenLat,
                longitude = soeldenLon
            ).getOrThrow()
            assertTrue(partiallyStale.isStale)
            // Only GeoSphere attempted network refresh; LWD was served fresh from 10-min cache
            assertEquals(1, recordedRequests.size)
            assertTrue(recordedRequests.single().startsWith("/tawes-v1-10min?"))

            // 5. Advance +15 min (both TTLs expired) while offline -> full stale fallback
            clockMs.addAndGet(15 * 60 * 1_000L)
            recordedRequests.clear()
            val fullStale = repo2.getStationsForLocation(
                preferredStationIds = preferredIds,
                latitude = soeldenLat,
                longitude = soeldenLon
            ).getOrThrow()
            assertTrue(fullStale.isStale)
            assertEquals(2, recordedRequests.size)
            assertEquals(4, fullStale.readings.size)
        }

    @Test
    fun `skips LWD Tirol fetch for non-Tirol resorts and handles partial LWD failure gracefully`() =
        runBlocking {
            val clockMs = AtomicLong(Instant.parse("2026-12-14T10:20:00Z").toEpochMilli())

            val obertauernPayload = """
                {
                  "timestamps": ["2026-12-14T10:10+00:00"],
                  "features": [
                    {
                      "type": "Feature",
                      "geometry": { "type": "Point", "coordinates": [13.55972, 47.24889] },
                      "properties": {
                        "station": "11149",
                        "parameters": {
                          "TL": { "data": [-5.0] },
                          "FF": { "data": [7.5] },
                          "SCHNEE": { "data": [110.0] }
                        }
                      }
                    }
                  ]
                }
            """.trimIndent()

            requestHandler = { path ->
                when {
                    path.startsWith("/tawes-v1-10min?") -> 200 to obertauernPayload
                    path == "/lwd/stations.geojson" -> 503 to "lwd down"
                    else -> 404 to "missing"
                }
            }

            val repo = AustriaWeatherRepository(
                baseOkHttpClient = okHttpClient,
                json = json,
                ioDispatcher = Dispatchers.IO,
                geoSphereBaseUrl = geoSphereUrl,
                lwdGeoJsonUrl = lwdUrl,
                cacheDir = File(tempDir, "austria_salzburg_cache"),
                nowProvider = { clockMs.get() }
            )

            // Salzburg (AT-05) should NOT fetch LWD Tirol when includeLwdTirol = false
            val salzburg = repo.getStations(
                stations = listOf(AustrianStationsAndWebcams.STATION_OBERTAUERN),
                latitude = 47.24889,
                longitude = 13.55972,
                includeLwdTirol = false
            ).getOrThrow()

            assertEquals(1, recordedRequests.size)
            assertTrue(recordedRequests.single().startsWith("/tawes-v1-10min?"))
            assertEquals(1, salzburg.readings.size)
            assertEquals("11149", salzburg.readings.single().stationId)

            // When includeLwdTirol = true and LWD fails with 503, GeoSphere reading still succeeds cleanly
            recordedRequests.clear()
            val withFailedLwd = repo.getStations(
                stations = listOf(AustrianStationsAndWebcams.STATION_OBERTAUERN),
                latitude = 47.24889,
                longitude = 13.55972,
                includeLwdTirol = true
            ).getOrThrow()

            assertEquals(1, recordedRequests.size) // GeoSphere was cached; only LWD attempted
            assertEquals("/lwd/stations.geojson", recordedRequests.single())
            assertFalse(withFailedLwd.isStale)
            assertEquals(1, withFailedLwd.readings.size)
        }

    @Test
    fun `caps merged GeoSphere and LWD Tirol readings to max 4 ordered highest first`() = runBlocking {
        val clockMs = AtomicLong(Instant.parse("2026-12-14T10:20:00Z").toEpochMilli())

        val geoPayload = """
            {
              "timestamps": ["2026-12-14T10:10+00:00"],
              "features": [
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [10.86167, 46.91278] },
                  "properties": {
                    "station": "11318",
                    "parameters": { "TL": { "data": [-11.0] } }
                  }
                },
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [10.87917, 46.92694] },
                  "properties": {
                    "station": "11316",
                    "parameters": { "TL": { "data": [-8.0] } }
                  }
                },
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [11.02444, 46.86694] },
                  "properties": {
                    "station": "11127",
                    "parameters": { "TL": { "data": [-4.0] } }
                  }
                }
              ]
            }
        """.trimIndent()

        val lwdPayload = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "id": "SCHWARZE_SCHNEID",
                  "geometry": { "type": "Point", "coordinates": [10.9450, 46.9250, 3370] },
                  "properties": {
                    "name": "Schwarze Schneid",
                    "LWD-Region": "AT-07-19 Ötztaler Alpen",
                    "date": "2026-12-14T11:00:00+01:00",
                    "WG_BOE": 43.2
                  }
                },
                {
                  "type": "Feature",
                  "id": "DAUNFERNER",
                  "geometry": { "type": "Point", "coordinates": [11.1050, 46.9850, 3120] },
                  "properties": {
                    "name": "Stubaier Daunferner",
                    "LWD-Region": "AT-07-22 Stubaier Alpen Mitte",
                    "date": "2026-12-14T11:00:00+01:00",
                    "HS": 120.0,
                    "HSD24": 14.0
                  }
                }
              ]
            }
        """.trimIndent()

        requestHandler = { path ->
            when {
                path.startsWith("/tawes-v1-10min?") -> 200 to geoPayload
                path == "/lwd/stations.geojson" -> 200 to lwdPayload
                else -> 404 to "missing"
            }
        }

        val repo = AustriaWeatherRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            geoSphereBaseUrl = geoSphereUrl,
            lwdGeoJsonUrl = lwdUrl,
            cacheDir = File(tempDir, "austria_cap_cache"),
            nowProvider = { clockMs.get() }
        )

        val snapshot = repo.getStationsForLocation(
            preferredStationIds = listOf("11318", "11316", "11127"),
            latitude = 46.965,
            longitude = 11.007
        ).getOrThrow()

        // 3 GeoSphere + 2 distinct LWD = 5 candidates -> capped at 4 highest stations
        assertEquals(4, snapshot.readings.size)
        assertEquals(
            listOf("11318", "lwd_schwarze_schneid", "lwd_daunferner", "11316"),
            snapshot.readings.map { it.stationId }
        )
    }
}
