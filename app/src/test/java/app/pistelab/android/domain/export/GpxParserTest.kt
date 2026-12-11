package app.pistelab.android.domain.export

import app.pistelab.android.domain.engine.ElevationFilter
import app.pistelab.android.domain.engine.MetricsCalculator
import app.pistelab.android.domain.engine.SegmentationEngine
import app.pistelab.android.domain.engine.SyntheticSkiDayGenerator
import app.pistelab.android.domain.model.SkiMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GpxParserTest {

    private val parser = GpxParser()
    private val generator = GpxGenerator()

    @Test
    fun `round-trip GpxGenerator FULL_DAY into GpxParser reconstructs valid ski runs and heart rate`() {
        val sourceSessionId = "orig-session"
        val dayGen = SyntheticSkiDayGenerator(
            sessionId = sourceSessionId,
            startAltitudeMeters = 1_500.0
        )
            .appendLift(durationSec = 180, elevationGainMeters = 420.0)
            .appendSkiRun(
                activeDurationSec = 135,
                elevationLossMeters = 410.0,
                cruiseHorizSpeedMps = 13.5,
                peakHorizSpeedMps = 18.0
            )

        val filtered = dayGen.buildFilteredPoints(ElevationFilter()).mapIndexed { idx, pt ->
            if (idx % 10 == 0) pt.copy(heartRateBpm = 154) else pt
        }
        val segEngine = SegmentationEngine()
        val analysis = segEngine.analyze(filtered, sessionId = sourceSessionId)
        val sourceSession = MetricsCalculator().aggregateSession(
            baseSession = dayGen.createBaseSession(title = "Jasná Chopok GPX").copy(resortName = null),
            points = analysis.classifiedPoints,
            segments = analysis.segments,
            suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs
        )

        val gpxDoc = generator.generate(
            session = sourceSession,
            points = analysis.classifiedPoints,
            segments = analysis.segments,
            mode = GpxExportMode.FULL_DAY
        )

        val importedId = "imported-session"
        val parsed = parser.parseXml(
            xmlContent = gpxDoc.xmlContent,
            targetSessionId = importedId
        )

        assertEquals("Jasná Chopok GPX", parsed.title)
        assertEquals(SkiMode.ALPINE, parsed.detectedMode)
        assertEquals(analysis.classifiedPoints.size, parsed.points.size)
        assertTrue(parsed.points.any { it.heartRateBpm == 154 })

        val reFiltered = ElevationFilter().filterAll(parsed.points)
        val reAnalysis = SegmentationEngine().analyze(
            points = reFiltered,
            sessionId = importedId,
            mode = parsed.detectedMode
        )
        val reAggregated = MetricsCalculator().aggregateSession(
            baseSession = sourceSession.copy(id = importedId),
            points = reAnalysis.classifiedPoints,
            segments = reAnalysis.segments,
            suggestedTrimEndTimeMs = reAnalysis.suggestedTrimEndTimeMs
        )

        assertEquals(1, reAggregated.runCount)
        assertEquals(sourceSession.totalDescentMeters, reAggregated.totalDescentMeters, 25.0)
        assertEquals(sourceSession.skiDistanceMeters, reAggregated.skiDistanceMeters, 55.0)
    }

    @Test
    fun `parses BackcountrySki GPX with timezone offsets and detects SKITOUR mode`() {
        val gpxXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1" creator="Garmin Connect"
                 xmlns="http://www.topografix.com/GPX/1/1"
                 xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
              <metadata>
                <name>Ďumbier Skialp Tour</name>
                <time>2026-02-14T08:30:00+01:00</time>
              </metadata>
              <trk>
                <name>Ďumbier Ridge</name>
                <type>BackcountrySki</type>
                <trkseg>
                  <trkpt lat="48.94000" lon="19.59000">
                    <ele>1420.0</ele>
                    <time>2026-02-14T08:30:00.000+01:00</time>
                    <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>138</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>
                  </trkpt>
                  <trkpt lat="48.94012" lon="19.59010">
                    <ele>1425.5</ele>
                    <time>2026-02-14T08:30:15.250+01:00</time>
                    <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>144</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>
                  </trkpt>
                  <trkpt lat="48.94025" lon="19.59022">
                    <ele>1431.0</ele>
                    <time>2026-02-14T08:30:30.500+01:00</time>
                  </trkpt>
                </trkseg>
              </trk>
            </gpx>
        """.trimIndent()

        val parsed = parser.parseXml(gpxXml, targetSessionId = "skitour-import")
        assertEquals("Ďumbier Ridge", parsed.title)
        assertEquals(SkiMode.SKITOUR, parsed.detectedMode)
        assertEquals(3, parsed.points.size)
        assertEquals(138, parsed.points[0].heartRateBpm)
        assertEquals(144, parsed.points[1].heartRateBpm)
        assertTrue(parsed.points[1].timestampEpochMs > parsed.points[0].timestampEpochMs)
        assertTrue(parsed.points[2].timestampEpochMs > parsed.points[1].timestampEpochMs)
    }

    @Test
    fun `synthesizes monotonic timestamps for timeless rtept GPX routes and rejects non-gpx XML`() {
        val routeGpx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.0" creator="TopoPlanner">
              <rte>
                <name>Planned Couloir Line</name>
                <rtept lat="48.9500" lon="19.6000"><ele>2000.0</ele></rtept>
                <rtept lat="48.9510" lon="19.6010"><ele>1950.0</ele></rtept>
                <rtept lat="48.9520" lon="19.6020"><ele>1900.0</ele></rtept>
              </rte>
            </gpx>
        """.trimIndent()

        val parsed = parser.parseXml(
            xmlContent = routeGpx,
            targetSessionId = "route-import",
            fallbackStartEpochMs = 1_765_000_000_000L
        )
        assertEquals(3, parsed.points.size)
        assertEquals(1_765_000_000_000L, parsed.points[0].timestampEpochMs)
        assertTrue(parsed.points[1].timestampEpochMs > parsed.points[0].timestampEpochMs)
        assertTrue(parsed.points[2].timestampEpochMs > parsed.points[1].timestampEpochMs)

        assertThrows(GpxParseException::class.java) {
            parser.parseXml("<html<body>Not a GPX</body></html>", targetSessionId = "bad")
        }
        assertThrows(GpxParseException::class.java) {
            parser.parseXml("<kml><Document/></kml>", targetSessionId = "bad-root")
        }
    }

    @Test
    fun `parses Ski Tracks Android GPX with UTF-8 BOM, standalone declaration, and +01_00 timestamps`() {
        val skiTracksXml = "\uFEFF" + """
            <?xml version="1.0" encoding="UTF-8" standalone="no" ?>
            <gpx creator="Ski Tracks - Android (634)" version="1.1"
            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns="http://www.topografix.com/GPX/1/1" xsi:schemaLocation="http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd">
            <metadata>
            <link href="http://www.corecoders.com">
            <text>Core Coders Ltd</text>
            </link>
            <time>2025-01-13T14:58:06.348+01:00</time>
            <bounds maxlat="49.16608625" maxlon="20.27055636" minlat="49.16491799" minlon="20.23171172" />
            </metadata>
            <trk>
            <name>Day 9 2024/2025</name>
            <trkseg>
            <trkpt lat="49.16734758" lon="20.26767694">
            <ele>963.5785400390625</ele>
            <time>2025-01-13T08:50:00.000+01:00</time></trkpt>
            <trkpt lat="49.16736638" lon="20.26763809">
            <ele>963.42412109375</ele>
            <time>2025-01-13T08:50:01.000+01:00</time></trkpt>
            <trkpt lat="49.16739523" lon="20.26760537">
            <ele>963.7118408203125</ele>
            <time>2025-01-13T08:50:02.000+01:00</time></trkpt>
            </trkseg>
            </trk>
            </gpx>
        """.trimIndent()

        val parsed = parser.parseXml(skiTracksXml, targetSessionId = "ski-tracks-day9")
        assertEquals("Day 9 2024/2025", parsed.title)
        assertEquals(SkiMode.ALPINE, parsed.detectedMode)
        assertEquals(3, parsed.points.size)
        assertEquals(963.57854, parsed.points[0].gpsAltitudeMeters, 1e-4)
        assertEquals(1_000L, parsed.points[1].timestampEpochMs - parsed.points[0].timestampEpochMs)
    }

    @Test
    fun `GPX elevation cliff glitches do not inflate imported max speed to unrealistic values`() {
        val baseSessionId = "gpx-ele-glitch"
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<gpx version="1.1" creator="PisteLab Android" xmlns="http://www.topografix.com/GPX/1/1">""")
        sb.appendLine("""  <trk><name>Kals-Matrei Glitch Test</name><type>AlpineSki</type><trkseg>""")

        // Simulate a 60s ski descent at ~12 m/s horizontal speed (~43 km/h), -2 m/s descent,
        // with an embedded -250 m elevation dropout and exponential decay (-49.5 m/s tail) in the middle.
        val startEpochMs = 1_796_980_000_000L
        var lat = 46.9903
        val lon = 12.5860
        var trueEle = 2200.0
        val glitchOffsets = mapOf(
            20 to -253.0,
            21 to -443.0,
            22 to -585.0,
            23 to -442.0,
            24 to -334.0,
            25 to -253.0,
            26 to -203.6, // -49.4 m/s tail right under 50 m/s threshold!
            27 to -154.2, // -49.4 m/s tail
            28 to -104.8, // -49.4 m/s tail
            29 to -55.4
        )

        for (sec in 0..60) {
            val ele = trueEle + (glitchOffsets[sec] ?: 0.0)
            val isoTime = java.time.Instant.ofEpochMilli(startEpochMs + sec * 1_000L).toString()
            sb.appendLine(
                String.format(
                    java.util.Locale.US,
                    """    <trkpt lat="%.7f" lon="%.7f"><ele>%.1f</ele><time>%s</time></trkpt>""",
                    lat,
                    lon,
                    ele,
                    isoTime
                )
            )
            // ~12.0 m/s south
            lat -= 12.0 / 111_111.0
            trueEle -= 2.2
        }
        sb.appendLine("""  </trkseg></trk></gpx>""")

        val parsed = parser.parseXml(sb.toString(), targetSessionId = baseSessionId)
        assertEquals(61, parsed.points.size)
        // No single parsed point may have a fabricated 178 km/h (49.4 m/s) speed from vertical glitch
        assertTrue(
            parsed.points.all { it.speedMps < 25.0f },
            "Expected all parsed point speeds < 25 m/s, but max was ${parsed.points.maxOf { it.speedMps }}"
        )

        val filtered = ElevationFilter().filterAll(parsed.points)
        assertEquals(61, filtered.size, "Elevation glitch should not drop valid horizontal skiing points")

        val analysis = SegmentationEngine().analyze(filtered, sessionId = baseSessionId)
        val aggregated = MetricsCalculator().aggregateSession(
            baseSession = app.pistelab.android.domain.model.SkiSession(
                id = baseSessionId,
                title = "Kals-Matrei",
                resortName = null,
                mode = SkiMode.ALPINE,
                startTimeEpochMs = filtered.first().timestampEpochMs,
                endTimeEpochMs = filtered.last().timestampEpochMs,
                isRecording = false
            ),
            points = analysis.classifiedPoints,
            segments = analysis.segments,
            suggestedTrimEndTimeMs = analysis.suggestedTrimEndTimeMs
        )

        assertEquals(1, aggregated.runCount)
        assertTrue(
            aggregated.maxSpeedMps in 10.0f..25.0f,
            "Expected realistic skiing maxSpeedMps in 10..25 m/s, got ${aggregated.maxSpeedMps} m/s (${aggregated.maxSpeedMps * 3.6f} km/h)"
        )
    }
}
