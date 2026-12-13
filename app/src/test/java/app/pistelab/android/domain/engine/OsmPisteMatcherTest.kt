package app.pistelab.android.domain.engine

import app.pistelab.android.R
import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.data.remote.osm.OverpassApiException
import app.pistelab.android.data.remote.osm.OverpassFailureKind
import app.pistelab.android.di.NetworkModule
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.ui.detail.SessionDetailViewModel
import app.pistelab.android.ui.i18n.UiText
import java.net.UnknownHostException
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OsmPisteMatcherTest {

    private val matcher = OsmPisteMatcher()
    private val baseEpochMs = 1_765_353_600_000L

    // Approximate Chopok North meridian: 0.0001 deg lon ~ 7.3 m, 0.001 deg lat ~ 111.2 m
    private val piste1aPolyline = listOf(
        GeoCoordinate(48.9500, 19.5900),
        GeoCoordinate(48.9600, 19.5900),
        GeoCoordinate(48.9700, 19.5900)
    )
    private val piste13EasyPolyline = listOf(
        GeoCoordinate(48.9500, 19.5800),
        GeoCoordinate(48.9650, 19.5800)
    )
    private val gondolaPolyline = listOf(
        GeoCoordinate(48.9700, 19.5910),
        GeoCoordinate(48.9500, 19.5910)
    )

    private val chopokDataset = OsmAreaDataset(
        resortName = "Jasná Nízke Tatry",
        features = listOf(
            OsmFeature(
                osmFeatureId = "way/101",
                kind = OsmFeatureKind.PISTE,
                displayName = "1a Pretekárska",
                rawPisteDifficulty = "intermediate",
                polyline = piste1aPolyline
            ),
            OsmFeature(
                osmFeatureId = "way/102",
                kind = OsmFeatureKind.PISTE,
                displayName = "13 Biela Púť",
                rawPisteDifficulty = "easy",
                polyline = piste13EasyPolyline
            ),
            OsmFeature(
                osmFeatureId = "way/201",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "A1 Priehyba – Chopok",
                aerialwayType = "gondola",
                polyline = gondolaPolyline
            )
        )
    )

    @Test
    fun `matches SKIING pistes within 35m and LIFT within 25m and computes difficulty breakdown`() {
        val run1Points = generateLinearPoints(
            segmentId = "seg-run-1",
            startOffsetSec = 0,
            count = 30,
            startLat = 48.9505,
            endLat = 48.9695,
            lon = 19.59015, // ~11 m east of way/101 (<= 35 m)
            state = ActivityState.SKIING
        )
        val liftPoints = generateLinearPoints(
            segmentId = "seg-lift-1",
            startOffsetSec = 100,
            count = 30,
            startLat = 48.9695,
            endLat = 48.9505,
            lon = 19.59112, // ~9 m east of way/201 (<= 25 m)
            state = ActivityState.LIFT
        )
        val run2EasyPoints = generateLinearPoints(
            segmentId = "seg-run-2",
            startOffsetSec = 200,
            count = 25,
            startLat = 48.9505,
            endLat = 48.9645,
            lon = 19.58010, // ~7 m east of way/102 (<= 35 m)
            state = ActivityState.SKIING
        )
        val run3BowlFreeridePoints = generateLinearPoints(
            segmentId = "seg-run-3",
            startOffsetSec = 300,
            count = 25,
            startLat = 48.9505,
            endLat = 48.9645,
            lon = 19.60500, // > 1 km east of marked pistes -> freeride
            state = ActivityState.SKIING
        )

        val segments = listOf(
            sampleSegment("seg-run-1", 0, SegmentType.SKIING, 1, 0, 29, distanceMeters = 2_200.0),
            sampleSegment("seg-lift-1", 1, SegmentType.LIFT, null, 100, 129, distanceMeters = 2_150.0),
            sampleSegment("seg-run-2", 2, SegmentType.SKIING, 2, 200, 224, distanceMeters = 1_600.0),
            sampleSegment("seg-run-3", 3, SegmentType.SKIING, 3, 300, 324, distanceMeters = 1_900.0)
        )

        val session = SkiSession(
            id = "s-osm",
            title = "Ski Day",
            resortName = null,
            startTimeEpochMs = baseEpochMs,
            endTimeEpochMs = baseEpochMs + 400_000L,
            isRecording = false
        )

        val result = matcher.matchSession(
            session = session,
            points = run1Points + liftPoints + run2EasyPoints + run3BowlFreeridePoints,
            segments = segments,
            dataset = chopokDataset
        )

        assertEquals(2, result.matchedSkiRunCount)
        assertEquals(1, result.matchedLiftCount)
        assertEquals("Jasná Nízke Tatry", result.updatedSession.resortName)

        assertEquals(1_600.0, result.updatedSession.easyDistanceMeters, 0.01)
        assertEquals(2_200.0, result.updatedSession.intermediateDistanceMeters, 0.01)
        assertEquals(0.0, result.updatedSession.advancedDistanceMeters, 0.01)
        assertEquals(1_900.0, result.updatedSession.freerideDistanceMeters, 0.01)

        val matchedById = result.updatedSegments.associateBy { it.id }
        assertEquals("way/101", matchedById.getValue("seg-run-1").osmFeatureId)
        assertEquals("1a Pretekárska", matchedById.getValue("seg-run-1").featureName)
        assertEquals("intermediate", matchedById.getValue("seg-run-1").pisteDifficulty)

        assertEquals("way/201", matchedById.getValue("seg-lift-1").osmFeatureId)
        assertEquals("A1 Priehyba – Chopok", matchedById.getValue("seg-lift-1").featureName)

        assertEquals("way/102", matchedById.getValue("seg-run-2").osmFeatureId)
        assertEquals("easy", matchedById.getValue("seg-run-2").pisteDifficulty)

        assertNull(matchedById.getValue("seg-run-3").osmFeatureId)
        assertNull(matchedById.getValue("seg-run-3").featureName)
        assertEquals("freeride", matchedById.getValue("seg-run-3").pisteDifficulty)
    }

    @Test
    fun `classifies ski run as freeride when fewer than 40 percent of sampled points lie on piste`() {
        // 50 points -> 10 sampled points (indices 0, 5, 10, ..., 45).
        // First 15 points (3 sampled indices: 0, 5, 10 -> 30% < 40%) are on way/101;
        // remaining 35 points (7 sampled indices -> 70%) veer 250 m off-piste into freeride terrain.
        val points = (0 until 50).map { idx ->
            val onPiste = idx < 15
            val lon = if (onPiste) 19.59005 else 19.59400 // ~290 m off-piste
            val lat = 48.9505 + (idx / 50.0) * 0.0180
            TrackPoint(
                sessionId = "s",
                timestampEpochMs = baseEpochMs + idx * 1_000L,
                latitude = lat,
                longitude = lon,
                gpsAltitudeMeters = 1900.0 - idx * 6.0,
                fusedAltitudeMeters = 1900.0 - idx * 6.0,
                horizontalAccuracyMeters = 4f,
                speedMps = 14f,
                bearingDeg = 0f,
                verticalSpeedMps = -6f,
                slopeDeg = 18f,
                rawState = ActivityState.SKIING,
                segmentId = "seg-mostly-offpiste"
            )
        }

        val segment = sampleSegment(
            id = "seg-mostly-offpiste",
            orderIndex = 0,
            type = SegmentType.SKIING,
            runNumber = 1,
            startOffsetSec = 0,
            endOffsetSec = 49,
            distanceMeters = 2_050.0
        )
        val session = SkiSession(
            id = "s",
            title = "Freeride Test",
            startTimeEpochMs = baseEpochMs,
            endTimeEpochMs = baseEpochMs + 50_000L,
            isRecording = false
        )

        val result = matcher.matchSession(session, points, listOf(segment), chopokDataset)
        val updatedRun = result.updatedSegments.single()

        assertEquals(0, result.matchedSkiRunCount)
        assertNull(updatedRun.osmFeatureId)
        assertEquals("freeride", updatedRun.pisteDifficulty)
        assertEquals(2_050.0, result.updatedSession.freerideDistanceMeters, 0.01)
    }

    @Test
    fun `OverpassApiClient falls back to mirror on primary HTTP failure and round-trips GeoJSON`() = runTest {
        val attemptedUrls = mutableListOf<String>()
        val sampleOverpassJson = """
            {
              "version": 0.6,
              "elements": [
                {
                  "type": "way",
                  "id": 9901,
                  "tags": {
                    "landuse": "winter_sports",
                    "name": "Jasná Chopok"
                  }
                },
                {
                  "type": "way",
                  "id": 1001,
                  "tags": {
                    "piste:type": "downhill",
                    "ref": "1a",
                    "name": "Pretekárska",
                    "piste:difficulty": "intermediate"
                  },
                  "geometry": [
                    {"lat": 48.9500, "lon": 19.5900},
                    {"lat": 48.9600, "lon": 19.5900}
                  ]
                },
                {
                  "type": "way",
                  "id": 2002,
                  "tags": {
                    "aerialway": "chair_lift",
                    "ref": "B3",
                    "name": "Biela Púť"
                  },
                  "geometry": [
                    {"lat": 48.9700, "lon": 19.5800},
                    {"lat": 48.9600, "lon": 19.5800}
                  ]
                }
              ]
            }
        """.trimIndent()

        val mockOkHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                attemptedUrls.add(url)
                if (url.contains("primary-mirror")) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(504)
                        .message("Gateway Timeout")
                        .body("timeout".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(sampleOverpassJson.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
            .build()

        val client = OverpassApiClient(
            baseOkHttpClient = mockOkHttp,
            json = NetworkModule.provideNetworkJson(),
            ioDispatcher = UnconfinedTestDispatcher(),
            endpointUrls = listOf(
                "https://primary-mirror.example.org/api/interpreter",
                "https://fallback-mirror.example.org/api/interpreter"
            )
        )

        val bbox = GeoBoundingBox(48.94, 48.98, 19.57, 19.61)
        val fetched = client.fetchAreaDataset(bbox).getOrThrow()

        assertEquals(2, attemptedUrls.size)
        assertEquals("Jasná Chopok", fetched.resortName)
        assertEquals(2, fetched.features.size)

        val geoJson = client.encodeDatasetToGeoJson(fetched)
        assertTrue(geoJson.contains("\"FeatureCollection\""))
        val decoded = client.decodeDatasetFromGeoJson(geoJson)

        assertEquals("Jasná Chopok", decoded.resortName)
        val piste = decoded.features.first { it.kind == OsmFeatureKind.PISTE }
        assertEquals("1a Pretekárska", piste.displayName)
        assertEquals("intermediate", piste.rawPisteDifficulty)

        val lift = decoded.features.first { it.kind == OsmFeatureKind.AERIALWAY }
        assertEquals("B3 Biela Púť", lift.displayName)
        assertEquals("chair_lift", lift.aerialwayType)
    }

    @Test
    fun `Overpass QL query enforces Locale US decimal dots under sk_SK locale and omits heavy relations`() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("sk-SK"))
            val bbox = GeoBoundingBox(
                minLat = 49.16492,
                maxLat = 49.19125,
                minLon = 20.23171,
                maxLon = 20.27056
            )
            val query = OverpassApiClient.buildOverpassQlQuery(bbox)
            assertTrue(query.contains("[out:json][timeout:25];"), "Expected [out:json][timeout:25]; header")
            assertTrue(query.contains("(49.16492,20.23171,49.19125,20.27056)"), "Coordinates must use decimal dots under sk-SK locale")
            assertTrue(query.contains("way[\"piste:type\"=\"downhill\"]"))
            assertTrue(query.contains("way[\"aerialway\"~"))
            assertTrue(query.contains("out body geom;"), "Expected fast out body geom; output")
            assertTrue(!query.contains("relation["), "Must not include heavy relation queries")
            assertTrue(!query.contains("49,16492"), "Locale decimal comma must never leak into Overpass QL")
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `OverpassApiClient separates HTTP 400, HTTP 429, HTTP 504, HTML runtime error, and true UnknownHostException`() = runTest {
        val bbox = GeoBoundingBox(48.94, 48.98, 19.57, 19.61)

        fun buildClientWithResponse(
            code: Int,
            body: String,
            contentType: String = "application/json",
            throwError: Exception? = null
        ): OverpassApiClient {
            val mockOkHttp = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    if (throwError != null) throw throwError
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("Mock")
                        .body(body.toResponseBody(contentType.toMediaType()))
                        .build()
                }
                .build()
            return OverpassApiClient(
                baseOkHttpClient = mockOkHttp,
                json = NetworkModule.provideNetworkJson(),
                ioDispatcher = UnconfinedTestDispatcher(),
                endpointUrls = listOf("https://overpass-api.de/api/interpreter")
            )
        }

        val err429 = buildClientWithResponse(429, "Too Many Requests").fetchAreaDataset(bbox)
            .exceptionOrNull() as OverpassApiException
        assertEquals(OverpassFailureKind.RATE_LIMITED, err429.kind)
        assertEquals(429, err429.httpCode)
        assertTrue(err429.toDebugSummary().contains("HTTP 429"))
        assertTrue(err429.toDebugSummary().contains("overpass-api.de"))

        val err400 = buildClientWithResponse(400, "Bad Request").fetchAreaDataset(bbox)
            .exceptionOrNull() as OverpassApiException
        assertEquals(OverpassFailureKind.BAD_REQUEST, err400.kind)
        assertEquals(400, err400.httpCode)

        val err504 = buildClientWithResponse(504, "Gateway Timeout").fetchAreaDataset(bbox)
            .exceptionOrNull() as OverpassApiException
        assertEquals(OverpassFailureKind.SERVER_OVERLOADED, err504.kind)
        assertEquals(504, err504.httpCode)

        val htmlRuntimeErr = buildClientWithResponse(
            200,
            "<html><body><p><strong>Error</strong>: runtime error: open64 failed</p></body></html>",
            contentType = "text/html"
        ).fetchAreaDataset(bbox).exceptionOrNull() as OverpassApiException
        assertEquals(OverpassFailureKind.SERVER_OVERLOADED, htmlRuntimeErr.kind)

        val parseErr = buildClientWithResponse(200, "not-valid-json")
            .fetchAreaDataset(bbox).exceptionOrNull() as OverpassApiException
        assertEquals(OverpassFailureKind.PARSE_ERROR, parseErr.kind)

        val offlineErr = buildClientWithResponse(
            200,
            "",
            throwError = UnknownHostException("overpass-api.de")
        ).fetchAreaDataset(bbox).exceptionOrNull() as OverpassApiException
        assertEquals(OverpassFailureKind.NO_INTERNET, offlineErr.kind)
    }

    @Test
    fun `OverpassApiClient enriches ref-only pistes from parent route relations and sibling ways while keeping ref fallback`() {
        val sampleJson = """
            {
              "version": 0.6,
              "elements": [
                {
                  "type": "way",
                  "id": 3001,
                  "tags": {
                    "piste:type": "downhill",
                    "piste:ref": "14",
                    "piste:difficulty": "intermediate"
                  },
                  "geometry": [
                    {"lat": 46.8700, "lon": 12.7900},
                    {"lat": 46.8600, "lon": 12.7920}
                  ]
                },
                {
                  "type": "relation",
                  "id": 9001,
                  "tags": {
                    "type": "route",
                    "route": "piste",
                    "piste:ref": "14",
                    "piste:name": "Familienabfahrt"
                  },
                  "members": [
                    {"type": "way", "ref": 3001, "role": ""}
                  ]
                },
                {
                  "type": "way",
                  "id": 3002,
                  "tags": {
                    "piste:type": "downhill",
                    "ref": "7",
                    "name": "Sonnenhang",
                    "piste:difficulty": "easy"
                  },
                  "geometry": [
                    {"lat": 46.8680, "lon": 12.7850},
                    {"lat": 46.8610, "lon": 12.7860}
                  ]
                },
                {
                  "type": "way",
                  "id": 3003,
                  "tags": {
                    "piste:type": "downhill",
                    "ref": "7",
                    "piste:difficulty": "easy"
                  },
                  "geometry": [
                    {"lat": 46.8610, "lon": 12.7860},
                    {"lat": 46.8540, "lon": 12.7870}
                  ]
                },
                {
                  "type": "way",
                  "id": 3004,
                  "tags": {
                    "piste:type": "downhill",
                    "ref": "21",
                    "piste:difficulty": "advanced"
                  },
                  "geometry": [
                    {"lat": 46.8720, "lon": 12.8010},
                    {"lat": 46.8650, "lon": 12.8030}
                  ]
                },
                {
                  "type": "way",
                  "id": 3005,
                  "tags": {
                    "aerialway": "gondola",
                    "ref": "A",
                    "name": "Almbahn"
                  },
                  "geometry": [
                    {"lat": 46.8450, "lon": 12.7780},
                    {"lat": 46.8650, "lon": 12.7880}
                  ]
                }
              ]
            }
        """.trimIndent()

        val client = OverpassApiClient(
            baseOkHttpClient = OkHttpClient(),
            json = NetworkModule.provideNetworkJson(),
            ioDispatcher = UnconfinedTestDispatcher(),
            endpointUrls = emptyList()
        )

        val dataset = client.parseOverpassResponse(sampleJson)
        val byId = dataset.features.associateBy { it.osmFeatureId }

        assertEquals("14 Familienabfahrt", byId.getValue("way/3001").displayName)
        assertEquals("7 Sonnenhang", byId.getValue("way/3002").displayName)
        assertEquals("7 Sonnenhang", byId.getValue("way/3003").displayName)
        assertEquals("21", byId.getValue("way/3004").displayName)
        assertEquals("A Almbahn", byId.getValue("way/3005").displayName)

        val geoJson = client.encodeDatasetToGeoJson(dataset)
        assertTrue(client.isGeoJsonPisteNamesEnriched(geoJson))
        val roundTripped = client.decodeDatasetFromGeoJson(geoJson).features.associateBy { it.osmFeatureId }
        assertEquals("14 Familienabfahrt", roundTripped.getValue("way/3001").displayName)
        assertEquals("21", roundTripped.getValue("way/3004").displayName)
    }

    @Test
    fun `formatRunHeaderTexts puts descriptive piste names in subtitle and keeps bare ref inline`() {
        val refOnly = SessionDetailViewModel.formatRunHeaderTexts(
            runNumber = 2,
            pisteNames = listOf("14"),
            constituentSegmentCount = 1
        )
        assertEquals(
            UiText.StringResource(R.string.detail_run_named_title, listOf(2, "14")),
            refOnly.title
        )
        assertNull(refOnly.subtitle)
        assertEquals(false, refOnly.isPisteSubtitle)

        val refAndName = SessionDetailViewModel.formatRunHeaderTexts(
            runNumber = 2,
            pisteNames = listOf("14 Familienabfahrt"),
            constituentSegmentCount = 1
        )
        assertEquals(
            UiText.StringResource(R.string.detail_run_default_title, listOf(2)),
            refAndName.title
        )
        assertEquals(UiText.DynamicString("14 Familienabfahrt"), refAndName.subtitle)
        assertEquals(true, refAndName.isPisteSubtitle)

        val multiPiste = SessionDetailViewModel.formatRunHeaderTexts(
            runNumber = 3,
            pisteNames = listOf("14 Familienabfahrt", "12 Talabfahrt"),
            constituentSegmentCount = 2
        )
        assertEquals(
            UiText.StringResource(R.string.detail_run_default_title, listOf(3)),
            multiPiste.title
        )
        assertEquals(
            UiText.DynamicString("14 Familienabfahrt → 12 Talabfahrt"),
            multiPiste.subtitle
        )
        assertEquals(true, multiPiste.isPisteSubtitle)
    }

    private fun generateLinearPoints(
        segmentId: String,
        startOffsetSec: Int,
        count: Int,
        startLat: Double,
        endLat: Double,
        lon: Double,
        state: ActivityState
    ): List<TrackPoint> {
        return (0 until count).map { i ->
            val frac = i.toDouble() / (count - 1).coerceAtLeast(1).toDouble()
            val lat = startLat + (endLat - startLat) * frac
            val alt = 1950.0 - frac * 450.0
            TrackPoint(
                sessionId = "s-osm",
                timestampEpochMs = baseEpochMs + (startOffsetSec + i) * 1_000L,
                latitude = lat,
                longitude = lon,
                gpsAltitudeMeters = alt,
                fusedAltitudeMeters = alt,
                horizontalAccuracyMeters = 3.5f,
                speedMps = 15f,
                bearingDeg = 0f,
                verticalSpeedMps = -3f,
                slopeDeg = 16f,
                rawState = state,
                segmentId = segmentId
            )
        }
    }

    private fun sampleSegment(
        id: String,
        orderIndex: Int,
        type: SegmentType,
        runNumber: Int?,
        startOffsetSec: Int,
        endOffsetSec: Int,
        distanceMeters: Double
    ) = SessionSegment(
        id = id,
        sessionId = "s-osm",
        orderIndex = orderIndex,
        runNumber = runNumber,
        type = type,
        startTimeEpochMs = baseEpochMs + startOffsetSec * 1_000L,
        endTimeEpochMs = baseEpochMs + endOffsetSec * 1_000L,
        distanceMeters = distanceMeters,
        elevationGainMeters = if (type == SegmentType.LIFT) 450.0 else 0.0,
        elevationLossMeters = if (type == SegmentType.SKIING) 450.0 else 0.0,
        maxSpeedMps = 20f,
        avgSpeedMps = 14f,
        maxSlopeDeg = 25f,
        avgSlopeDeg = 16f
    )
}
