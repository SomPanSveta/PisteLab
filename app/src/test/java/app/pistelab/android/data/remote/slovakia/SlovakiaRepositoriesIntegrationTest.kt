package app.pistelab.android.data.remote.slovakia

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.data.remote.croatia.CroatiaResortStatusRepository
import app.pistelab.android.data.remote.france.FranceResortStatusRepository
import app.pistelab.android.data.remote.japan.JapanResortStatusRepository
import app.pistelab.android.data.remote.norway.NorwayResortStatusRepository
import app.pistelab.android.data.remote.slovenia.SloveniaResortStatusRepository
import app.pistelab.android.data.remote.spain.SpainResortStatusRepository
import app.pistelab.android.data.remote.sweden.SwedenResortStatusRepository
import app.pistelab.android.data.remote.status.LiveStatusPreferencesRepository
import app.pistelab.android.data.remote.status.ResortLiveStatusRepository
import app.pistelab.android.data.remote.weather.SnowForecastRepository
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.repository.OsmAreaCacheRepository
import app.pistelab.android.domain.slovakia.EawsAvalancheRegion
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.SnowConditionGrade
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SlovakiaRepositoriesIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var isolatedContext: Context
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Before
    fun setUp() {
        val fakeCacheDir = tempFolder.newFolder("cache")
        val fakeFilesDir = tempFolder.newFolder("files")
        isolatedContext = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getCacheDir(): File = fakeCacheDir
            override fun getFilesDir(): File = fakeFilesDir
        }
    }

    @Test
    fun shmuRepository_handlesMidnightRolloverDiskCacheRoundTripAndStaleFallback() = runBlocking {
        val todayDir = LocalDate.now(ZoneId.of("Europe/Bratislava")).format(DateTimeFormatter.BASIC_ISO_DATE)
        val yesterdayDir = LocalDate.now(ZoneId.of("Europe/Bratislava")).minusDays(1)
            .format(DateTimeFormatter.BASIC_ISO_DATE)
        val networkCalls = AtomicInteger(0)
        val failAll = AtomicBoolean(false)

        val client = mockOkHttpClient { url ->
            networkCalls.incrementAndGet()
            if (failAll.get()) return@mockOkHttpClient httpResponse(url, 503, "offline")
            when {
                // Today's directory exists at 00:01 CET but has no aws1min JSON files yet
                url.endsWith("/$todayDir/") -> httpResponse(url, 200, "<html><body>empty today</body></html>", "text/html")
                url == ShmuWeatherRepository.SHMU_DATA_INDEX_URL -> httpResponse(
                    url,
                    200,
                    """<a href="$yesterdayDir/">$yesterdayDir/</a><a href="$todayDir/">$todayDir/</a>""",
                    "text/html"
                )
                url.endsWith("/$yesterdayDir/") -> httpResponse(
                    url,
                    200,
                    """<a href="aws1min%20-%202026-12-13%2023-55-00.json">latest</a>""",
                    "text/html"
                )
                url.contains("aws1min") -> httpResponse(
                    url,
                    200,
                    """
                    {"data":[
                      {"ind_kli":11916,"minuta":"2026-12-13T22:55:00","t":-7.4,"tlak":788.0,"vie_pr_rych":15.0,"vie_max_rych":20.5,"vie_pr_smer":310.0,"vlh_rel":92.0,"sneh_pokr":null,"dohl":650.0},
                      {"ind_kli":11933,"minuta":"2026-12-13T22:55:00","t":-2.1,"tlak":859.0,"vie_pr_rych":1.2,"vie_max_rych":2.0,"vie_pr_smer":140.0,"vlh_rel":88.0,"sneh_pokr":52.0,"dohl":1800.0}
                    ]}
                    """.trimIndent(),
                    "application/json"
                )
                else -> httpResponse(url, 404, "not found")
            }
        }

        val repo1 = ShmuWeatherRepository(isolatedContext, client, json, Dispatchers.IO)
        val first = repo1.getStationsForResort(preset = SlovakResortCatalog.JASNA).getOrThrow()
        assertFalse(first.isStale)
        assertEquals(1, first.readings.size)
        assertEquals(11916, first.readings.first().stationId)
        assertEquals(-7.4f, first.readings.first().temperatureC!!, 0.01f)
        assertTrue(first.readings.first().isWindHoldRisk)
        val callsAfterFirst = networkCalls.get()
        assertTrue(callsAfterFirst >= 4)

        // Fresh repository instance MUST read from disk cache with ZERO additional HTTP requests
        val repo2 = ShmuWeatherRepository(isolatedContext, client, json, Dispatchers.IO)
        val fromDisk = repo2.getStationsForResort(preset = SlovakResortCatalog.STRBSKE_PLESO).getOrThrow()
        assertEquals(callsAfterFirst, networkCalls.get())
        assertEquals(11933, fromDisk.readings.first().stationId)
        assertEquals(0.52f, fromDisk.readings.first().snowDepthMeters!!, 0.001f)

        // Force refresh while offline MUST degrade gracefully to stale disk/memory cache
        failAll.set(true)
        val stale = repo2.getStationsForResort(preset = SlovakResortCatalog.JASNA, forceRefresh = true).getOrThrow()
        assertTrue(stale.isStale)
        assertEquals(11916, stale.readings.first().stationId)
    }

    @Test
    fun hzsRepository_supportsCrossLanguageFallbackDiskCacheAndStaleFallback() = runBlocking {
        val networkCalls = AtomicInteger(0)
        val failSk = AtomicBoolean(true)
        val failAll = AtomicBoolean(false)

        val enXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ObsCollection xmlns="http://caaml.org/Schemas/V5.0/Profiles/BulletinEAWS"
                xmlns:xlink="http://www.w3.org/1999/xlink" xml:lang="en">
              <observations>
                <Bulletin xml:lang="en">
                  <locRef xlink:href="SK-05"/>
                  <bulletinResultsOf>
                    <BulletinMeasurements>
                      <dangerRatings>
                        <DangerRating>
                          <validElevation xlink:href="ElevationRange_TreelineHi"/>
                          <mainValue>3</mainValue>
                        </DangerRating>
                      </dangerRatings>
                      <avProblems>
                        <AvProblem>
                          <type>drifting snow</type>
                          <validAspect xlink:href="AspectRange_e"/>
                        </AvProblem>
                      </avProblems>
                      <tendency><type>steady</type></tendency>
                      <avActivityHighlights>Strong winds created slabs.</avActivityHighlights>
                    </BulletinMeasurements>
                  </bulletinResultsOf>
                </Bulletin>
              </observations>
            </ObsCollection>
        """.trimIndent()

        val client = mockOkHttpClient { url ->
            networkCalls.incrementAndGet()
            if (failAll.get()) return@mockOkHttpClient httpResponse(url, 503, "offline")
            when (url) {
                HzsAvalancheRepository.HZS_BULLETIN_SK_URL -> {
                    if (failSk.get()) httpResponse(url, 503, "sk unavailable")
                    else httpResponse(url, 200, enXml, "application/xml")
                }
                HzsAvalancheRepository.HZS_BULLETIN_EN_URL -> httpResponse(url, 200, enXml, "application/xml")
                else -> httpResponse(url, 404, "not found")
            }
        }

        val repo1 = HzsAvalancheRepository(isolatedContext, client, json, Dispatchers.IO)
        val fetched = repo1.getBulletinForRegion(EawsAvalancheRegion.SK_05, languageTag = "sk").getOrThrow()
        assertFalse(fetched.isStale)
        assertEquals(3, fetched.bulletin.maxDangerLevel)
        assertEquals("Strong winds created slabs.", fetched.bulletin.highlights)
        val callsAfterFetch = networkCalls.get()
        assertEquals(2, callsAfterFetch) // Tried sk.xml, fell back to en.xml

        // Fresh repo reads from disk cache without hitting network
        val repo2 = HzsAvalancheRepository(isolatedContext, client, json, Dispatchers.IO)
        val fromDisk = repo2.getBulletinForRegion(EawsAvalancheRegion.SK_05, languageTag = "sk").getOrThrow()
        assertEquals(callsAfterFetch, networkCalls.get())
        assertEquals(3, fromDisk.bulletin.maxDangerLevel)

        // Offline forceRefresh returns stale fallback cleanly
        failAll.set(true)
        val stale = repo2.getBulletinForRegion(EawsAvalancheRegion.SK_05, languageTag = "sk", forceRefresh = true).getOrThrow()
        assertTrue(stale.isStale)
        assertEquals(3, stale.bulletin.maxDangerLevel)
    }

    @Test
    fun webcamRepository_validatesImageHeadersCachesToDiskAndFallsBackOffline() = runBlocking {
        val validPngBytes = ByteArrayOutputStream().use { out ->
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.RGB_565)
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray()
        }
        val mode = AtomicInteger(0) // 0 = invalid HTML, 1 = valid PNG, 2 = offline 503
        val networkCalls = AtomicInteger(0)

        val client = mockOkHttpClient { url ->
            networkCalls.incrementAndGet()
            when (mode.get()) {
                0 -> httpResponse(url, 200, "<html><body>Not an image</body></html>", "text/html")
                1 -> httpBytesResponse(url, 200, validPngBytes, "image/png")
                else -> httpResponse(url, 503, "offline")
            }
        }

        val cam = SlovakResortCatalog.JASNA.webcams.first()
        val repo1 = WebcamPreviewRepository(isolatedContext, client, Dispatchers.IO)

        // Rejects HTML error page even on HTTP 200
        assertNull(repo1.loadPreviewBitmap(cam))

        // Accepts valid image, writes disk cache
        mode.set(1)
        val loaded = repo1.loadPreviewBitmap(cam, forceRefresh = true)
        assertNotNull(loaded)
        val callsAfterLoad = networkCalls.get()

        // Fresh repo reads cached image from disk with 0 extra network calls
        val repo2 = WebcamPreviewRepository(isolatedContext, client, Dispatchers.IO)
        assertNotNull(repo2.loadPreviewBitmap(cam))
        assertEquals(callsAfterLoad, networkCalls.get())

        // Offline forceRefresh falls back to stale disk image
        mode.set(2)
        assertNotNull(repo2.loadPreviewBitmap(cam, forceRefresh = true))
    }

    @Test
    fun resortLiveStatusRepository_canonicalizesTmrCacheDoesNotPoisonOnOutageAndRespectsPublishFlag() = runBlocking {
        val tmrOutage = AtomicBoolean(true)
        val slopesFail = AtomicBoolean(false)
        val tmrHttpCalls = AtomicInteger(0)

        val liftsHtml = """
            <table><tbody>
            <tr id="item_1">
                <td class="stav"><img src="/lanovky/prev1.png" alt="Open"></td>
                <td class="typ"></td>
                <td class="cislo"><span>A1</span></td>
                <td class="name">Priehyba - Chopok</td>
                <td class="number">2130</td>
                <td class="number">655</td>
                <td class="number">1349</td>
                <td class="number">2004</td>
                <td class="number">2480</td>
                <td class="number">5-10 min</td>
            </tr>
            </tbody></table>
        """.trimIndent()
        val slopesHtml = """
            <table><tbody>
            <tr id="item_2">
                <td class="stav status-1"><img src="/zjazdovky/prev1.png" alt="Open"></td>
                <td class="typ"><img src="/zjazdovky/xobtiaz2.png" alt="Medium"></td>
                <td class="cislo"><span>1</span></td>
                <td>Petra Vlhová</td>
                <td class="snow"></td>
                <td><img src="/zjazdovky/snow_1.png" title="Very good" /></td>
                <td class="number">75</td>
                <td class="number">2070</td>
                <td class="number">400</td>
                <td class="number">1650</td>
                <td class="number">1250</td>
            </tr>
            </tbody></table>
        """.trimIndent()

        val client = mockOkHttpClient { url ->
            when {
                url.contains("laravel.jasna.sk/api/jasna/lanovky") -> {
                    tmrHttpCalls.incrementAndGet()
                    if (tmrOutage.get()) httpResponse(url, 503, "down")
                    else httpResponse(url, 200, liftsHtml, "text/html")
                }
                url.contains("laravel.jasna.sk/api/jasna/snehove-zjazdovky") -> {
                    tmrHttpCalls.incrementAndGet()
                    if (tmrOutage.get() || slopesFail.get()) httpResponse(url, 503, "down")
                    else httpResponse(url, 200, slopesHtml, "text/html")
                }
                url.contains("api.open-meteo.com") -> httpResponse(
                    url,
                    200,
                    """{"current":{"wind_speed_10m":8.5,"wind_gusts_10m":12.0}}""",
                    "application/json"
                )
                else -> httpResponse(url, 404, "not found")
            }
        }

        val dataStoreFile = File(tempFolder.newFolder("ds"), "live_status_test.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            produceFile = { dataStoreFile }
        )
        val prefsRepo = LiveStatusPreferencesRepository(dataStore)
        val emptyOsmRepo = object : OsmAreaCacheRepository {
            override fun observeValidCaches(nowEpochMs: Long): Flow<List<OsmAreaCache>> = flowOf(emptyList())
            override suspend fun getValidCacheByKey(areaKey: String, nowEpochMs: Long): OsmAreaCache? = null
            override suspend fun findValidContainingCache(
                minLat: Double,
                maxLat: Double,
                minLon: Double,
                maxLon: Double,
                nowEpochMs: Long
            ): OsmAreaCache? = null
            override suspend fun saveCache(entry: OsmAreaCache) = Unit
            override suspend fun purgeExpiredCaches(nowEpochMs: Long) = Unit
        }
        val overpass = OverpassApiClient(client, json, Dispatchers.IO)
        val sloveniaStatusRepo = SloveniaResortStatusRepository(isolatedContext, client, json, Dispatchers.IO)
        val croatiaStatusRepo = CroatiaResortStatusRepository(isolatedContext, client, json, Dispatchers.IO)
        val franceStatusRepo = FranceResortStatusRepository(isolatedContext, client, json, Dispatchers.IO)
        val norwayStatusRepo = NorwayResortStatusRepository(isolatedContext, client, json, Dispatchers.IO)
        val swedenStatusRepo = SwedenResortStatusRepository(isolatedContext, client, json, Dispatchers.IO)
        val spainStatusRepo = SpainResortStatusRepository(isolatedContext, client, json, Dispatchers.IO)
        val japanStatusRepo = JapanResortStatusRepository(isolatedContext, client, json, Dispatchers.IO)

        val repo1 = ResortLiveStatusRepository(
            context = isolatedContext,
            baseOkHttpClient = client,
            osmAreaCacheRepository = emptyOsmRepo,
            overpassApiClient = overpass,
            liveStatusPreferencesRepository = prefsRepo,
            sloveniaResortStatusRepository = sloveniaStatusRepo,
            croatiaResortStatusRepository = croatiaStatusRepo,
            franceResortStatusRepository = franceStatusRepo,
            norwayResortStatusRepository = norwayStatusRepo,
            swedenResortStatusRepository = swedenStatusRepo,
            spainResortStatusRepository = spainStatusRepo,
            japanResortStatusRepository = japanStatusRepo,
            json = json,
            ioDispatcher = Dispatchers.IO,
            defaultDispatcher = Dispatchers.Default
        )

        // 1. Transient outage on empty cache MUST NOT poison the 10-minute cache
        val failedAttempt = repo1.getLiveStatus(
            resortName = "Jasná",
            latitude = 48.969,
            longitude = 19.583,
            publishToMapOverlay = false
        )
        assertFalse(failedAttempt.isLiveOperatorFeed)
        assertNull(repo1.latestSnapshot.value) // publishToMapOverlay = false respected!

        // 2. Network recovers -> immediate retry WITHOUT forceRefresh succeeds!
        tmrOutage.set(false)
        val liveNorth = repo1.getLiveStatus(
            resortName = "Jasná",
            latitude = 48.969,
            longitude = 19.583,
            publishToMapOverlay = false
        )
        assertTrue(liveNorth.isLiveOperatorFeed)
        assertEquals(1, liveNorth.openLiftsCount)
        assertEquals(1, liveNorth.openPistesCount)
        assertEquals(0.75f, liveNorth.maxSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, liveNorth.bestSnowConditionGrade)
        assertEquals(10, liveNorth.maxWaitTimeMinutes)
        assertEquals(12.0f, liveNorth.summitWindAdvisoryMps!!, 0.01f)
        assertNull(repo1.latestSnapshot.value) // Still did not overwrite map overlay!
        val callsAfterLive = tmrHttpCalls.get()

        // 3. Same TMR resort queried from Chopok South (4.5 km away) hits the SAME canonical cache!
        val liveSouth = repo1.getLiveStatus(
            resortName = "",
            latitude = 48.918,
            longitude = 19.595,
            publishToMapOverlay = true
        )
        assertEquals(callsAfterLive, tmrHttpCalls.get())
        assertEquals(liveNorth.resortName, liveSouth.resortName)
        assertNotNull(repo1.latestSnapshot.value) // publishToMapOverlay = true published it!

        // 4. Fresh repository instance deserializes snow depth, condition, wait times & coords from disk cache
        val repo2 = ResortLiveStatusRepository(
            context = isolatedContext,
            baseOkHttpClient = client,
            osmAreaCacheRepository = emptyOsmRepo,
            overpassApiClient = overpass,
            liveStatusPreferencesRepository = prefsRepo,
            sloveniaResortStatusRepository = sloveniaStatusRepo,
            croatiaResortStatusRepository = croatiaStatusRepo,
            franceResortStatusRepository = franceStatusRepo,
            norwayResortStatusRepository = norwayStatusRepo,
            swedenResortStatusRepository = swedenStatusRepo,
            spainResortStatusRepository = spainStatusRepo,
            japanResortStatusRepository = japanStatusRepo,
            json = json,
            ioDispatcher = Dispatchers.IO,
            defaultDispatcher = Dispatchers.Default
        )
        val fromDisk = repo2.getLiveStatus(
            resortName = "Jasná",
            latitude = 48.9438,
            longitude = 19.5924,
            publishToMapOverlay = false
        )
        assertEquals(callsAfterLive, tmrHttpCalls.get())
        assertTrue(fromDisk.isLiveOperatorFeed)
        assertEquals(0.75f, fromDisk.maxSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, fromDisk.bestSnowConditionGrade)
        assertEquals(10, fromDisk.maxWaitTimeMinutes)
        assertNotNull(fromDisk.centerLatitude)
        val lift = fromDisk.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }
        assertEquals(5, lift.waitTimeMinMinutes)
        assertEquals(10, lift.waitTimeMaxMinutes)

        // 5. Partial TMR availability: lifts 200 + slopes 503 still succeeds on forceRefresh
        slopesFail.set(true)
        val partial = repo2.getLiveStatus(
            resortName = "Jasná",
            latitude = 48.9438,
            longitude = 19.5924,
            forceRefresh = true,
            publishToMapOverlay = false
        )
        assertTrue(partial.isLiveOperatorFeed)
        assertEquals(1, partial.openLiftsCount)
        assertEquals(0, partial.totalPistesCount)
    }

    @Test
    fun snowForecastRepository_deduplicatesSlovakResortAliasesWhileKeepingDistinctTatrasResortsSeparate() {
        val visitedChopok = FavoriteResort(
            id = "visited_chopok",
            name = "Chopok",
            latitude = 48.918,
            longitude = 19.595,
            summitElevationMeters = null,
            baseElevationMeters = null,
            source = ResortSource.VISITED
        )
        val presets = SlovakResortCatalog.ALL_PRESETS.map { it.toFavoriteResort() }
        val merged = SnowForecastRepository.mergeAndDeduplicateResorts(
            pinned = emptyList(),
            visited = listOf(visitedChopok),
            offlinePacks = emptyList(),
            presets = presets
        )

        // "Chopok" visited session MUST merge with Jasná preset (not duplicate it) and inherit elevations
        val jasnaEntries = merged.filter {
            SlovakResortCatalog.matchPreset(it.name, it.latitude, it.longitude)?.id == SlovakResortCatalog.JASNA.id
        }
        assertEquals(1, jasnaEntries.size)
        assertEquals(2004, jasnaEntries.single().summitElevationMeters)
        assertEquals(943, jasnaEntries.single().baseElevationMeters)

        // Nearby Tatranská Lomnica and Starý Smokovec (2.6 km apart) MUST remain two distinct resorts
        assertTrue(merged.any { it.id == SlovakResortCatalog.TATRANSKA_LOMNICA.id })
        assertTrue(merged.any { it.id == SlovakResortCatalog.STARY_SMOKOVEC.id })
    }

    private fun mockOkHttpClient(handler: (String) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                handler(chain.request().url.toString())
            })
            .build()
    }

    private fun httpResponse(
        url: String,
        code: Int,
        body: String,
        contentType: String = "text/plain"
    ): Response {
        val req = okhttp3.Request.Builder().url(url).build()
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "Error")
            .body(body.toResponseBody(contentType.toMediaType()))
            .build()
    }

    private fun httpBytesResponse(
        url: String,
        code: Int,
        bytes: ByteArray,
        contentType: String
    ): Response {
        val req = okhttp3.Request.Builder().url(url).build()
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(bytes.toResponseBody(contentType.toMediaType()))
            .build()
    }
}
