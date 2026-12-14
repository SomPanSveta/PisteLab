package app.pistelab.android.data.remote.italy

import app.pistelab.android.domain.italy.ItalianAvalancheScope
import app.pistelab.android.domain.italy.ItalyWeatherRegion
import app.pistelab.android.domain.italy.ItalyWeatherSource
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ItalyRepositoriesTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val recordedPaths = CopyOnWriteArrayList<String>()
    private val lastOdhReferer = AtomicReference<String?>(null)
    private var handler: (String) -> Pair<Int, String> = { 404 to "not found" }

    private val okHttpClient = OkHttpClient.Builder().build()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @BeforeEach
    fun setUp() {
        recordedPaths.clear()
        lastOdhReferer.set(null)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange: HttpExchange ->
            val path = exchange.requestURI.rawPath
            recordedPaths.add(path)
            if (path.contains("/odh/mobility")) {
                lastOdhReferer.set(exchange.requestHeaders.getFirst("Referer"))
            }
            val (code, body) = handler(path)
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `ItalyWeatherRepository sends ODH Referer header and targets only requested region`() = runBlocking {
        handler = { path ->
            when {
                path.endsWith("/odh/mobility") -> 200 to """
                    {
                      "data": [
                        {
                          "scode": "BZ_KP",
                          "sname": "Kronplatz Summit",
                          "sorigin": "SIAG",
                          "sactive": true,
                          "scoordinate": {"x": 11.9577, "y": 46.7391},
                          "tname": "air-temperature",
                          "tunit": "°C",
                          "mvalidtime": "2026-12-14 10:00:00.000+0000",
                          "mvalue": -5.2
                        },
                        {
                          "scode": "BZ_KP",
                          "sname": "Kronplatz Summit",
                          "sorigin": "SIAG",
                          "sactive": true,
                          "scoordinate": {"x": 11.9577, "y": 46.7391},
                          "tname": "snow-level",
                          "tunit": "cm",
                          "mvalidtime": "2026-12-14 10:00:00.000+0000",
                          "mvalue": 95
                        }
                      ]
                    }
                """.trimIndent()
                path.endsWith("/odh/tourism") -> 200 to """{"Items":[]}"""
                path.endsWith("/tn/stations") -> 200 to """{"sites":[]}"""
                path.endsWith("/tn/snowfields") -> 200 to """{"listacampineve":[]}"""
                path.endsWith("/tn/snowxml") -> 200 to "<ArrayOfRilievo_neve/>"
                else -> 404 to "not found"
            }
        }

        val repo = ItalyWeatherRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            odhMobilityBaseUrl = "$baseUrl/odh/mobility",
            odhTourismMeasuringPointsUrl = "$baseUrl/odh/tourism",
            meteoTrentinoStationsUrl = "$baseUrl/tn/stations",
            meteoTrentinoSnowFieldsUrl = "$baseUrl/tn/snowfields",
            meteoTrentinoSnowXmlUrl = "$baseUrl/tn/snowxml",
            vdaRegistryCsvUrl = "$baseUrl/vda/anag",
            vdaDataCsvUrl = "$baseUrl/vda/dati",
            arpaLombardiaRegistryUrl = "$baseUrl/lom/reg",
            arpaLombardiaValuesBaseUrl = "$baseUrl/lom/vals",
            arpaPiemonteRegistryUrl = "$baseUrl/pie/reg",
            arpaPiemonteDataBaseUrl = "$baseUrl/pie/data",
            cacheDir = File(tempDir, "weather_cache")
        )

        val snapshot = repo.getStationsForLocation(
            weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
            latitude = 46.7391,
            longitude = 11.9577
        ).getOrThrow()

        assertEquals(ItalyWeatherRepository.ODH_REFERER_HEADER, lastOdhReferer.get())
        assertEquals(1, snapshot.readings.size)
        assertEquals(ItalyWeatherSource.ODH_SOUTH_TYROL, snapshot.readings.first().source)
        assertEquals(0.95f, snapshot.readings.first().snowDepthMeters!!, 0.001f)
        // Verify region-targeted fetching did NOT hit VdA, Lombardy, or Piedmont
        assertFalse(recordedPaths.any { it.startsWith("/vda") || it.startsWith("/lom") || it.startsWith("/pie") })

        // Second call hits memory cache without extra network requests
        val countBefore = recordedPaths.size
        val cached = repo.getStationsForLocation(
            weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
            latitude = 46.7391,
            longitude = 11.9577
        ).getOrThrow()
        assertEquals(countBefore, recordedPaths.size)
        assertFalse(cached.isStale)
    }

    @Test
    fun `ItalyAvalancheRepository falls back from Livigno IT-25-SO-LI to IT-25 and applies fallback region name`() = runBlocking {
        val sampleIt25Caaml = """
            {
              "bulletins": [
                {
                  "bulletinID": "it-25-test",
                  "lang": "en",
                  "publicationTime": "2026-12-14T07:00:00Z",
                  "validTime": {
                    "startTime": "2026-12-14T00:00:00Z",
                    "endTime": "2026-12-15T00:00:00Z"
                  },
                  "regions": [
                    {"regionID": "IT-25-SO-04", "name": "IT-25-SO-04"}
                  ],
                  "dangerRatings": [
                    {"mainValue": "considerable", "elevation": {"lowerBound": "2000"}}
                  ]
                }
              ]
            }
        """.trimIndent()

        handler = { path ->
            when {
                path.contains("IT-25-SO-LI") -> 404 to "not found"
                path.endsWith("/albina/IT-25_en_CAAMLv6.json") -> 200 to sampleIt25Caaml
                else -> 404 to "not found"
            }
        }

        val fixedNow = 1797249600000L // 2026-12-14T12:00:00Z
        val repo = ItalyAvalancheRepository(
            baseOkHttpClient = okHttpClient,
            json = json,
            ioDispatcher = Dispatchers.IO,
            albinaBaseUrlOverride = "$baseUrl/albina",
            eawsBulletinsBaseUrl = "$baseUrl/eaws",
            cacheDir = File(tempDir, "avalanche_cache"),
            nowProvider = { fixedNow }
        )

        val result = repo.getBulletinForResort(
            scope = ItalianAvalancheScope.IT_25_SO_LI,
            preferredRegionCode = "IT-25-SO-04",
            appLanguageTag = "en"
        ).getOrThrow()

        assertEquals(ItalianAvalancheScope.IT_25, result.scope)
        assertEquals(3, result.bulletin.maxDangerLevel)
        assertEquals("Valtellina – Retiche Orientali", result.bulletin.regionName)
        assertFalse(result.isOffSeasonOrExpired)
        assertFalse(result.isStale)

        // Outside Italy returns null with zero network calls
        val beforeOutside = recordedPaths.size
        val outside = repo.getBulletinForCoordinate(46.0207, 7.7491).getOrThrow()
        assertNull(outside)
        assertEquals(beforeOutside, recordedPaths.size)
        assertNotNull(result.bulletin.validUntilEpochMs)
    }
}
