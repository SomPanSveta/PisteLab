package app.pistelab.android.domain.engine

import app.pistelab.android.data.remote.osm.OverpassApiClient
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReviewFixesRegressionTest {

    @Test
    fun `sparse 5-second GPS cadence exits IDLE and detects ski runs without deadlock`() {
        val engine = SegmentationEngine()
        val startMs = 1_700_000_000_000L
        val points = ArrayList<TrackPoint>()

        // 3 minutes stationary at 5-second cadence (LONG_IDLE)
        for (sec in 0..180 step 5) {
            points.add(
                TrackPoint(
                    sessionId = "s-sparse",
                    timestampEpochMs = startMs + sec * 1_000L,
                    latitude = 48.9700,
                    longitude = 19.5800,
                    gpsAltitudeMeters = 2000.0,
                    fusedAltitudeMeters = 2000.0,
                    horizontalAccuracyMeters = 6f,
                    speedMps = 0.1f,
                    bearingDeg = 0f,
                    verticalSpeedMps = 0f,
                    slopeDeg = 0f
                )
            )
        }

        // 120-second ski descent at 5-second cadence (~12 m/s, -3 m/s vertical -> 360 m drop, ~1440 m)
        var lat = 48.9700
        var alt = 2000.0
        for (sec in 185..305 step 5) {
            lat += (12.0 * 5.0) / 111_132.0
            alt -= 3.0 * 5.0
            points.add(
                TrackPoint(
                    sessionId = "s-sparse",
                    timestampEpochMs = startMs + sec * 1_000L,
                    latitude = lat,
                    longitude = 19.5800,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    horizontalAccuracyMeters = 6f,
                    speedMps = 12.0f,
                    bearingDeg = 0f,
                    verticalSpeedMps = -3.0f,
                    slopeDeg = -14.0f
                )
            )
        }

        // Real-time classifier must wake up from IDLE to SKIING even at 5 s spacing
        val rtEngine = SegmentationEngine()
        var sawSkiingRealtime = false
        for (pt in points) {
            if (rtEngine.processRealTimePoint(pt, SkiMode.ALPINE) == ActivityState.SKIING) {
                sawSkiingRealtime = true
            }
        }
        assertTrue(sawSkiingRealtime, "Real-time engine must transition out of 5 s LONG_IDLE to SKIING")

        // Batch analyzer (also used for sparse GPX imports) must detect the valid ski run
        val analysis = engine.analyze(points, sessionId = "s-sparse", mode = SkiMode.ALPINE)
        val validRuns = analysis.segments.filter { it.type == SegmentType.SKIING && it.runNumber != null }
        assertEquals(1, validRuns.size, "Sparse 5 s GPX descent should yield 1 valid ski run")
        assertTrue(validRuns.first().elevationLossMeters >= 250.0)
    }

    @Test
    fun `manual 45-minute lunch pause gap is never counted into skiing duration`() {
        val engine = SegmentationEngine()
        val calc = MetricsCalculator()
        val startMs = 1_700_000_000_000L
        val points = ArrayList<TrackPoint>()

        // Run 1: 60 seconds skiing
        var lat = 48.9700
        var alt = 2000.0
        for (sec in 0..60) {
            lat += 10.0 / 111_132.0
            alt -= 2.5
            points.add(
                TrackPoint(
                    sessionId = "s-pause",
                    timestampEpochMs = startMs + sec * 1_000L,
                    latitude = lat,
                    longitude = 19.5800,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    horizontalAccuracyMeters = 5f,
                    speedMps = 10.0f,
                    bearingDeg = 0f,
                    verticalSpeedMps = -2.5f,
                    slopeDeg = -14.0f
                )
            )
        }

        // 45-minute manual pause (2700 s gap with zero points)
        val afterLunchStartMs = startMs + (60 + 2700) * 1_000L
        for (sec in 0..60) {
            lat += 10.0 / 111_132.0
            alt -= 2.5
            points.add(
                TrackPoint(
                    sessionId = "s-pause",
                    timestampEpochMs = afterLunchStartMs + sec * 1_000L,
                    latitude = lat,
                    longitude = 19.5800,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    horizontalAccuracyMeters = 5f,
                    speedMps = 10.0f,
                    bearingDeg = 0f,
                    verticalSpeedMps = -2.5f,
                    slopeDeg = -14.0f
                )
            )
        }

        val analysis = engine.analyze(points, sessionId = "s-pause", mode = SkiMode.ALPINE)
        val session = calc.aggregateSession(
            baseSession = SkiSession(
                id = "s-pause",
                startTimeEpochMs = startMs,
                endTimeEpochMs = points.last().timestampEpochMs,
                title = "Ski Day",
                isRecording = false
            ),
            points = analysis.classifiedPoints,
            segments = analysis.segments,
            suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs
        )

        val validRuns = analysis.segments.filter { it.type == SegmentType.SKIING && it.runNumber != null }
        assertEquals(2, validRuns.size, "Manual lunch pause must split into 2 distinct runs")
        assertTrue(
            session.skiDurationMs in 90_000L..150_000L,
            "Ski duration (${session.skiDurationMs} ms) must exclude 45-minute lunch pause"
        )
    }

    @Test
    fun `fast 3S gondola over 30 kmh is classified as LIFT`() {
        val engine = SegmentationEngine()
        val startMs = 1_700_000_000_000L
        val points = ArrayList<TrackPoint>()

        // 120 seconds uphill at 10.5 m/s (~37.8 km/h) and +2.2 m/s vertical
        var lat = 47.0000
        var alt = 1400.0
        for (sec in 0..120) {
            lat += 10.5 / 111_132.0
            alt += 2.2
            points.add(
                TrackPoint(
                    sessionId = "s-gondola",
                    timestampEpochMs = startMs + sec * 1_000L,
                    latitude = lat,
                    longitude = 10.2900,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    horizontalAccuracyMeters = 5f,
                    speedMps = 10.5f,
                    bearingDeg = 0f,
                    verticalSpeedMps = 2.2f,
                    slopeDeg = 11.8f
                )
            )
        }

        val analysis = engine.analyze(points, sessionId = "s-gondola", mode = SkiMode.ALPINE)
        val lifts = analysis.segments.filter { it.type == SegmentType.LIFT }
        assertEquals(1, lifts.size, "Fast 37.8 km/h 3S gondola must be classified as LIFT")
    }

    @Test
    fun `downhill gondola ride matched to OSM aerialway is reclassified from SKIING to LIFT`() {
        val matcher = OsmPisteMatcher()
        val startMs = 1_700_000_000_000L
        val points = (0..60).map { sec ->
            TrackPoint(
                sessionId = "s-down-gondola",
                timestampEpochMs = startMs + sec * 1_000L,
                latitude = 47.0100 + sec * 0.00005,
                longitude = 10.2900,
                gpsAltitudeMeters = 2000.0 - sec * 3.0,
                fusedAltitudeMeters = 2000.0 - sec * 3.0,
                horizontalAccuracyMeters = 5f,
                speedMps = 6.0f,
                bearingDeg = 0f,
                verticalSpeedMps = -3.0f,
                slopeDeg = -18.0f
            )
        }
        val seg = app.pistelab.android.domain.model.SessionSegment(
            id = "seg-1",
            sessionId = "s-down-gondola",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = points.first().timestampEpochMs,
            endTimeEpochMs = points.last().timestampEpochMs,
            distanceMeters = 380.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 180.0,
            maxSpeedMps = 6.5f,
            avgSpeedMps = 6.0f,
            maxSlopeDeg = -18.0f,
            avgSlopeDeg = -18.0f
        )
        val aerialway = OsmFeature(
            osmFeatureId = "way/999",
            kind = OsmFeatureKind.AERIALWAY,
            displayName = "Silvrettabahn A1",
            rawPisteDifficulty = null,
            aerialwayType = "gondola",
            polyline = listOf(
                GeoCoordinate(47.0100, 10.2900),
                GeoCoordinate(47.0130, 10.2900)
            )
        )
        val session = SkiSession(
            id = "s-down-gondola",
            startTimeEpochMs = startMs,
            endTimeEpochMs = points.last().timestampEpochMs,
            title = "Ischgl",
            runCount = 1,
            skiDistanceMeters = 380.0,
            isRecording = false
        )

        val res = matcher.matchSession(
            session = session,
            points = points,
            segments = listOf(seg),
            dataset = OsmAreaDataset(resortName = "Ischgl", features = listOf(aerialway))
        )

        assertTrue(res.hasReclassifiedSegments)
        assertEquals(SegmentType.LIFT, res.updatedSegments.first().type)
        assertEquals(null, res.updatedSegments.first().runNumber)
        assertEquals(0, res.updatedSession.runCount)
    }

    @Test
    fun `alpine border resorts resolve to correct offline emergency numbers`() {
        // Ischgl (Austria) -> 140
        val ischgl = EmergencyResolver.resolve(latitude = 47.013, longitude = 10.290)
        assertEquals("AT", ischgl.countryIsoCode)
        assertEquals("140", ischgl.primaryNumber)

        // Val d'Isère (France) -> 112
        val valDisere = EmergencyResolver.resolve(latitude = 45.448, longitude = 6.980)
        assertEquals("FR", valDisere.countryIsoCode)
        assertEquals("112", valDisere.primaryNumber)

        // Oberstdorf (Germany) -> 112
        val oberstdorf = EmergencyResolver.resolve(latitude = 47.410, longitude = 10.279)
        assertEquals("DE", oberstdorf.countryIsoCode)
        assertEquals("112", oberstdorf.primaryNumber)

        // Samnaun (Switzerland, right across the ridge from Ischgl) -> 1414
        val samnaun = EmergencyResolver.resolve(latitude = 46.944, longitude = 10.362)
        assertEquals("CH", samnaun.countryIsoCode)
        assertEquals("1414", samnaun.primaryNumber)
    }

    @Test
    fun `geoid offset model corrects WGS84 ellipsoidal height to MSL in Alps, Tatras and Rockies`() {
        val alpsN = GeoidOffsetModel.geoidUndulationMeters(47.01, 10.29)
        assertTrue(alpsN in 43.0..52.0, "Alps geoid undulation should be ~+48 m, got $alpsN")

        val tatrasN = GeoidOffsetModel.geoidUndulationMeters(48.97, 19.58)
        assertTrue(tatrasN in 39.0..48.0, "Tatras geoid undulation should be ~+43 m, got $tatrasN")

        val rockiesN = GeoidOffsetModel.geoidUndulationMeters(39.19, -106.82)
        assertTrue(rockiesN in -24.0..-12.0, "Rockies geoid undulation should be ~-17 m, got $rockiesN")
    }

    @Test
    fun `overpass default mirrors exclude mail ru`() {
        assertFalse(
            OverpassApiClient.DEFAULT_OVERPASS_MIRRORS.any { it.contains("mail.ru", ignoreCase = true) }
        )
    }
}
