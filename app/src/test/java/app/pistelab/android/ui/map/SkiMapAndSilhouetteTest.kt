package app.pistelab.android.ui.map

import app.pistelab.android.data.map.HistoryMapThumbnailRepository
import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.engine.SegmentOsmMatchUpdate
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.ui.history.HistoryMapThumbnailMath
import app.pistelab.android.ui.history.TrackSilhouetteBuilder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

@OptIn(ExperimentalCoroutinesApi::class)
class SkiMapAndSilhouetteTest {

    @Test
    fun `SkiMapTrackBuilder builds non-empty LineString coordinates from Start to Finish with speed colors and gap-free connector`() {
        val baseMs = 1_738_000_000_000L
        val sessionId = "map-track-session"

        // Run #1 (0..10s) -> Queue/Idle (11..15s) -> Lift (16..25s) -> Run #2 (26..35s)
        val points = buildList {
            for (i in 0..10) {
                add(
                    sampleTrackPoint(
                        sessionId = sessionId,
                        timestampMs = baseMs + i * 1_000L,
                        lat = 48.9430 + i * 0.0004,
                        lon = 19.5910 + i * 0.0003,
                        alt = 2000.0 - i * 12.0,
                        speedMps = 4f + i * 1.8f,
                        state = ActivityState.SKIING
                    )
                )
            }
            for (i in 11..15) {
                add(
                    sampleTrackPoint(
                        sessionId = sessionId,
                        timestampMs = baseMs + i * 1_000L,
                        lat = 48.9470 + (i - 10) * 0.00005,
                        lon = 19.5940 + (i - 10) * 0.00005,
                        alt = 1880.0,
                        speedMps = 0.4f,
                        state = ActivityState.QUEUE
                    )
                )
            }
            for (i in 16..25) {
                add(
                    sampleTrackPoint(
                        sessionId = sessionId,
                        timestampMs = baseMs + i * 1_000L,
                        lat = 48.9473 - (i - 15) * 0.0004,
                        lon = 19.5943 - (i - 15) * 0.0003,
                        alt = 1880.0 + (i - 15) * 14.0,
                        speedMps = 4.5f,
                        state = ActivityState.LIFT
                    )
                )
            }
            for (i in 26..35) {
                add(
                    sampleTrackPoint(
                        sessionId = sessionId,
                        timestampMs = baseMs + i * 1_000L,
                        lat = 48.9433 + (i - 25) * 0.00045,
                        lon = 19.5913 + (i - 25) * 0.00035,
                        alt = 2020.0 - (i - 25) * 15.0,
                        speedMps = 18f,
                        state = ActivityState.SKIING
                    )
                )
            }
        }

        val segments = listOf(
            sampleSegment(
                id = "seg-run-1",
                sessionId = sessionId,
                order = 0,
                type = SegmentType.SKIING,
                runNumber = 1,
                startMs = baseMs,
                endMs = baseMs + 10_000L,
                maxSpeed = 22f
            ),
            sampleSegment(
                id = "seg-lift-1",
                sessionId = sessionId,
                order = 1,
                type = SegmentType.LIFT,
                runNumber = null,
                startMs = baseMs + 16_000L,
                endMs = baseMs + 25_000L,
                maxSpeed = 5f
            ),
            sampleSegment(
                id = "seg-run-2",
                sessionId = sessionId,
                order = 2,
                type = SegmentType.SKIING,
                runNumber = 2,
                startMs = baseMs + 26_000L,
                endMs = baseMs + 35_000L,
                maxSpeed = 21f
            )
        )

        val layers = SkiMapTrackBuilder.build(
            allPoints = points,
            segments = segments,
            referenceMaxSpeedMps = 22f
        )

        val connectorFeatures = layers.connectorCollection.features().orEmpty()
        assertEquals(1, connectorFeatures.size)
        val connectorLine = connectorFeatures.single().geometry() as LineString
        assertEquals(points.size, connectorLine.coordinates().size)

        val startPoint = layers.startMarkerCollection.features()!!.single().geometry() as Point
        val finishPoint = layers.endMarkerCollection.features()!!.single().geometry() as Point
        assertEquals(points.first().longitude, startPoint.longitude(), 1e-6)
        assertEquals(points.first().latitude, startPoint.latitude(), 1e-6)
        assertEquals(points.last().longitude, finishPoint.longitude(), 1e-6)
        assertEquals(points.last().latitude, finishPoint.latitude(), 1e-6)

        val liftFeatures = layers.liftCollection.features().orEmpty()
        assertEquals(1, liftFeatures.size)
        assertTrue((liftFeatures.single().geometry() as LineString).coordinates().size >= 10)

        val activeSkiFeatures = layers.activeSkiCollection.features().orEmpty()
        assertTrue(activeSkiFeatures.isNotEmpty())
        val colors = activeSkiFeatures.map { it.getStringProperty(SkiMapTrackBuilder.PROP_COLOR) }.toSet()
        assertTrue(colors.all { it.startsWith("#") && it.length == 7 })
        assertTrue(colors.size >= 2, "Expected multi-stop speed gradient colors, got $colors")

        // Highlighting Run #2 moves Run #1 into dimmedSkiCollection
        val highlighted = SkiMapTrackBuilder.build(
            allPoints = points,
            segments = segments,
            referenceMaxSpeedMps = 22f,
            highlightedSegmentId = "seg-run-2"
        )
        assertTrue(highlighted.dimmedSkiCollection.features().orEmpty().isNotEmpty())
        assertTrue(highlighted.activeSkiCollection.features().orEmpty().isNotEmpty())
        assertTrue(highlighted.cameraTargetPoints.size < points.size)
    }

    @Test
    fun `SkiMapTrackBuilder groups live rawState points when finalized segments are empty`() {
        val baseMs = 1_738_005_000_000L
        val livePoints = listOf(
            sampleTrackPoint("live", baseMs, 48.940, 19.590, 1500.0, 4f, ActivityState.LIFT),
            sampleTrackPoint("live", baseMs + 1_000L, 48.941, 19.591, 1510.0, 4.2f, ActivityState.LIFT),
            sampleTrackPoint("live", baseMs + 2_000L, 48.942, 19.592, 1520.0, 12f, ActivityState.SKIING),
            sampleTrackPoint("live", baseMs + 3_000L, 48.943, 19.593, 1505.0, 16f, ActivityState.SKIING)
        )

        val layers = SkiMapTrackBuilder.build(
            allPoints = livePoints,
            segments = emptyList(),
            referenceMaxSpeedMps = 18f,
            includeFinishMarker = false
        )

        assertEquals(1, layers.liftCollection.features().orEmpty().size)
        assertTrue(layers.activeSkiCollection.features().orEmpty().isNotEmpty())
        assertTrue(layers.endMarkerCollection.features().orEmpty().isEmpty())
    }

    @Test
    fun `TrackSilhouetteBuilder downsamples dense GPS trace to at most 60 normalized vertices with speed gradient`() {
        val samples = (0 until 360).map { idx ->
            SessionSilhouetteSample(
                latitude = 48.9300 + (idx % 90) * 0.00025,
                longitude = 19.5800 + idx * 0.00010,
                speedMps = ((idx % 45) * 0.55f)
            )
        }

        val silhouette = TrackSilhouetteBuilder.build(
            samples = samples,
            referenceMaxSpeedMps = 22f
        )

        assertNotNull(silhouette)
        assertTrue(silhouette!!.vertices.size <= TrackSilhouetteBuilder.DEFAULT_MAX_POINTS)
        assertEquals(silhouette.vertices.size - 1, silhouette.segments.size)
        assertTrue(silhouette.vertices.all { it.x in 0f..1f && it.y in 0f..1f })

        val distinctColors = silhouette.segments.map { it.colorHex }.toSet()
        assertTrue(distinctColors.size >= 3, "Expected speed-gradient colors across silhouette, got $distinctColors")

        val viewport = silhouette.mapViewport
        assertNotNull(viewport)
        assertTrue(viewport!!.tiles.isNotEmpty())
        assertTrue(viewport.tiles.size <= HistoryMapThumbnailMath.MAX_TILES_PER_THUMBNAIL)
        assertEquals(silhouette.vertices.size, silhouette.mapAlignedVertices.size)
        assertEquals(silhouette.segments.size, silhouette.mapAlignedSegments.size)
    }

    @Test
    fun `HistoryMapThumbnailMath centers track with padding, covers viewport without gaps, and selects light or dark tiles`() {
        val samples = listOf(
            SessionSilhouetteSample(latitude = 46.8420, longitude = 12.7760, speedMps = 4f),
            SessionSilhouetteSample(latitude = 46.8580, longitude = 12.7940, speedMps = 14f),
            SessionSilhouetteSample(latitude = 46.8750, longitude = 12.8110, speedMps = 19f)
        )

        val viewport = HistoryMapThumbnailMath.computeViewport(samples)
        assertNotNull(viewport)
        val vp = viewport!!
        assertTrue(vp.zoom in HistoryMapThumbnailMath.MIN_ZOOM..HistoryMapThumbnailMath.MAX_ZOOM)
        assertTrue(vp.tiles.size in 1..HistoryMapThumbnailMath.MAX_TILES_PER_THUMBNAIL)

        // Tile grid must span the full [0, 1] viewport horizontally and vertically with no blank gaps
        assertTrue(vp.tiles.minOf { it.destLeftNorm } <= 0.001f)
        assertTrue(vp.tiles.maxOf { it.destRightNorm } >= 0.999f)
        assertTrue(vp.tiles.minOf { it.destTopNorm } <= 0.001f)
        assertTrue(vp.tiles.maxOf { it.destBottomNorm } >= 0.999f)

        // Projected track coordinates must stay centered with padding inside [0.10, 0.90]
        val projected = HistoryMapThumbnailMath.projectToViewport(samples, vp)
        assertEquals(samples.size, projected.size)
        assertTrue(projected.all { it.x in 0.10f..0.90f && it.y in 0.10f..0.90f })

        val sampleTile = vp.tiles.first()
        val topoUrl = HistoryMapThumbnailRepository.buildOpenTopoTileUrl(sampleTile)
        val osmUrl = HistoryMapThumbnailRepository.buildOsmFallbackTileUrl(sampleTile)
        val pisteUrl = HistoryMapThumbnailRepository.buildOpenSnowMapPistesTileUrl(sampleTile)
        val waymarkedUrl = HistoryMapThumbnailRepository.buildWaymarkedSlopesFallbackTileUrl(sampleTile)
        assertTrue(topoUrl.contains(".tile.opentopomap.org/"))
        assertTrue(osmUrl.startsWith("https://tile.openstreetmap.org/"))
        assertTrue(pisteUrl.startsWith("https://tiles.opensnowmap.org/pistes/"))
        assertTrue(waymarkedUrl.startsWith("https://tile.waymarkedtrails.org/slopes/"))
        assertTrue(listOf(topoUrl, osmUrl, pisteUrl, waymarkedUrl).none { it.contains("cartocdn") || it.contains("key=") })
        assertTrue(vp.cacheKey(isDarkTheme = false) != vp.cacheKey(isDarkTheme = true))
    }

    @Test
    fun `OverpassApiClient detects HTTP 200 remark timeout and falls back to secondary mirror`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var requestedUrls = emptyList<String>()

        val fakeInterceptor = Interceptor { chain ->
            val url = chain.request().url.toString()
            requestedUrls = requestedUrls + url
            val bodyJson = if (url.contains("mirror-one")) {
                """{"version":0.6,"remark":"runtime error: Query timed out in \"query\" at line 4 after 25 seconds.","elements":[]}"""
            } else {
                """
                {
                  "version": 0.6,
                  "elements": [
                    {
                      "type": "way",
                      "id": 101,
                      "tags": {
                        "piste:type": "downhill",
                        "piste:difficulty": "intermediate",
                        "name": "1a Pretekarska"
                      },
                      "geometry": [
                        {"lat": 48.9430, "lon": 19.5910},
                        {"lat": 48.9460, "lon": 19.5940}
                      ]
                    }
                  ]
                }
                """.trimIndent()
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(bodyJson.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val okHttp = OkHttpClient.Builder()
            .addInterceptor(fakeInterceptor)
            .build()
        val client = OverpassApiClient(
            baseOkHttpClient = okHttp,
            json = Json { ignoreUnknownKeys = true },
            ioDispatcher = dispatcher,
            endpointUrls = listOf(
                "https://mirror-one.example/api/interpreter",
                "https://mirror-two.example/api/interpreter"
            )
        )

        val result = client.fetchAreaDataset(
            GeoBoundingBox(
                minLat = 48.940,
                maxLat = 48.950,
                minLon = 19.588,
                maxLon = 19.598
            )
        )

        assertTrue(result.isSuccess)
        assertEquals(2, requestedUrls.size)
        val dataset = result.getOrThrow()
        assertEquals(1, dataset.features.size)
        assertEquals(OsmFeatureKind.PISTE, dataset.features.single().kind)
        assertEquals("1a Pretekarska", dataset.features.single().displayName)
    }

    @Test
    fun `SkiSessionRepository renameSession trims title and ignores blank input`() = runTest {
        val repo = InMemoryRenameRepository(
            SkiSession(
                id = "s-1",
                title = "Ski Day",
                resortName = "Jasna Chopok",
                startTimeEpochMs = 1_738_000_000_000L,
                endTimeEpochMs = 1_738_010_000_000L,
                isRecording = false
            )
        )

        repo.renameSession("s-1", "   ")
        assertEquals("Ski Day", repo.getSessionById("s-1")?.title)

        repo.renameSession("s-1", "  Chopok Powder Morning  ")
        assertEquals("Chopok Powder Morning", repo.getSessionById("s-1")?.title)
    }

    private fun sampleTrackPoint(
        sessionId: String,
        timestampMs: Long,
        lat: Double,
        lon: Double,
        alt: Double,
        speedMps: Float,
        state: ActivityState
    ) = TrackPoint(
        sessionId = sessionId,
        timestampEpochMs = timestampMs,
        latitude = lat,
        longitude = lon,
        gpsAltitudeMeters = alt,
        pressureHpa = 800f,
        fusedAltitudeMeters = alt,
        horizontalAccuracyMeters = 4f,
        speedMps = speedMps,
        bearingDeg = 15f,
        verticalSpeedMps = if (state == ActivityState.LIFT) 2.5f else -4.0f,
        slopeDeg = -14f,
        lateralG = null,
        heartRateBpm = null,
        rawState = state
    )

    private fun sampleSegment(
        id: String,
        sessionId: String,
        order: Int,
        type: SegmentType,
        runNumber: Int?,
        startMs: Long,
        endMs: Long,
        maxSpeed: Float
    ) = SessionSegment(
        id = id,
        sessionId = sessionId,
        orderIndex = order,
        type = type,
        runNumber = runNumber,
        startTimeEpochMs = startMs,
        endTimeEpochMs = endMs,
        pausedDurationMs = 0L,
        distanceMeters = 600.0,
        elevationGainMeters = if (type == SegmentType.LIFT) 140.0 else 0.0,
        elevationLossMeters = if (type == SegmentType.SKIING) 140.0 else 0.0,
        startAltitudeMeters = 2000.0,
        endAltitudeMeters = 1860.0,
        maxSpeedMps = maxSpeed,
        avgSpeedMps = maxSpeed * 0.7f,
        avgSlopeDeg = 14f,
        maxSlopeDeg = 24f
    )

    private class InMemoryRenameRepository(initial: SkiSession) : SkiSessionRepository {
        private val flow = MutableStateFlow(mapOf(initial.id to initial))

        override fun observeAllSessions(): Flow<List<SkiSession>> =
            MutableStateFlow(flow.value.values.toList())
        override fun observeSessionById(sessionId: String): Flow<SkiSession?> =
            MutableStateFlow(flow.value[sessionId])
        override fun observeActiveRecordingSession(): Flow<SkiSession?> = MutableStateFlow(null)
        override suspend fun getSessionById(sessionId: String): SkiSession? = flow.value[sessionId]
        override suspend fun getActiveRecordingSession(): SkiSession? = null
        override suspend fun upsertSession(session: SkiSession) {
            flow.value = flow.value + (session.id to session)
        }
        override suspend fun updateSnowCondition(sessionId: String, snowCondition: SnowCondition?) = Unit
        override suspend fun updateWeatherContext(
            sessionId: String,
            peakTempC: Float?,
            valleyTempC: Float?,
            windSpeedMps: Float?,
            weatherCode: Int?
        ) = Unit
        override suspend fun updateTrimBounds(
            sessionId: String,
            trimStartTimeMs: Long?,
            trimEndTimeMs: Long?
        ) = Unit
        override suspend fun updateSuggestedTrimEnd(
            sessionId: String,
            suggestedTrimEndTimeMs: Long?
        ) = Unit
        override suspend fun updateStravaActivityId(sessionId: String, stravaActivityId: Long?) = Unit
        override suspend fun deleteSession(sessionId: String) = Unit
        override suspend fun insertTrackPoint(point: TrackPoint): Long = 1L
        override suspend fun insertTrackPoints(points: List<TrackPoint>) = Unit
        override fun observeTrackPoints(sessionId: String): Flow<List<TrackPoint>> =
            MutableStateFlow(emptyList())
        override suspend fun getTrackPoints(sessionId: String): List<TrackPoint> = emptyList()
        override suspend fun getTrackPointsInRange(
            sessionId: String,
            startEpochMs: Long,
            endEpochMs: Long
        ): List<TrackPoint> = emptyList()
        override suspend fun getLatestTrackPoint(sessionId: String): TrackPoint? = null
        override suspend fun replaceSegmentsForSession(
            sessionId: String,
            segments: List<SessionSegment>
        ) = Unit
        override suspend fun saveTrimmedSession(
            session: SkiSession,
            segments: List<SessionSegment>
        ) = Unit
        override fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegment>> =
            MutableStateFlow(emptyList())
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
