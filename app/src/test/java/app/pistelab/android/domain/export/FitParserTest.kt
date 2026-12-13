package app.pistelab.android.domain.export

import app.pistelab.android.domain.engine.GhostComparator
import app.pistelab.android.domain.engine.GhostComparisonResult
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.repository.SessionSilhouetteSample
import app.pistelab.android.ui.history.HistoryMapThumbnailMath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FitParserTest {

    private val fitGenerator = FitGenerator()
    private val fitParser = FitParser()

    @Test
    fun `FitParser round-trips FitGenerator binary activity preserving coordinates, altitude, speed, HR and SkiMode`() {
        val baseMs = 1_765_600_000_000L
        val sessionId = "fit-roundtrip-src"
        val points = (0 until 30).map { i ->
            TrackPoint(
                sessionId = sessionId,
                timestampEpochMs = baseMs + i * 1_000L,
                latitude = 46.8700 - i * 0.0004,
                longitude = 12.7900 + i * 0.0003,
                gpsAltitudeMeters = 2_100.0 - i * 8.0,
                fusedAltitudeMeters = 2_100.0 - i * 8.0,
                pressureHpa = 790f,
                horizontalAccuracyMeters = 4.0f,
                speedMps = 12.5f + (i % 5),
                hasDopplerSpeed = true,
                bearingDeg = 145f,
                verticalSpeedMps = -8f,
                slopeDeg = 16f,
                heartRateBpm = 142 + (i % 12),
                rawState = ActivityState.SKIING
            )
        }
        val session = SkiSession(
            id = sessionId,
            title = "Backcountry FIT",
            mode = SkiMode.SKITOUR,
            startTimeEpochMs = baseMs,
            endTimeEpochMs = baseMs + 29_000L,
            isRecording = false
        )
        val segment = SessionSegment(
            id = "seg-1",
            sessionId = sessionId,
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = baseMs,
            endTimeEpochMs = baseMs + 29_000L,
            distanceMeters = 1_450.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 232.0,
            maxSpeedMps = 16.5f,
            avgSpeedMps = 14.0f,
            maxSlopeDeg = 22f,
            avgSlopeDeg = 16f
        )

        val fitDoc = fitGenerator.generate(
            session = session,
            points = points,
            segments = listOf(segment),
            mode = GpxExportMode.FULL_DAY
        )

        assertTrue(FitParser.isFitHeader(fitDoc.bytes))
        assertFalse(FitParser.isFitHeader("<gpx></gpx>".toByteArray()))

        val parsed = fitParser.parseBytes(fitDoc.bytes, targetSessionId = "fit-imported")
        assertEquals(SkiMode.SKITOUR, parsed.detectedMode)
        assertEquals(points.size, parsed.points.size)

        val first = parsed.points.first()
        val last = parsed.points.last()
        assertEquals(points.first().latitude, first.latitude, 1e-4)
        assertEquals(points.first().longitude, first.longitude, 1e-4)
        assertEquals(points.first().fusedAltitudeMeters, first.fusedAltitudeMeters, 0.6)
        assertEquals(points.first().speedMps, first.speedMps, 0.05f)
        assertTrue(first.hasDopplerSpeed)
        assertEquals(points.first().heartRateBpm, first.heartRateBpm)
        assertEquals(points.last().latitude, last.latitude, 1e-4)
        assertEquals(points.last().fusedAltitudeMeters, last.fusedAltitudeMeters, 0.6)
    }

    @Test
    fun `FitParser rejects non-FIT payload cleanly`() {
        assertThrows(FitParseException::class.java) {
            fitParser.parseBytes("not a fit file".toByteArray(), "bad")
        }
    }

    @Test
    fun `GhostComparator interpolates GPS coordinates and HistoryMapThumbnailMath round-trips Mercator bbox`() {
        val baseMs = 1_765_600_000_000L
        val runA = (0..20).map { i ->
            TrackPoint(
                sessionId = "s",
                timestampEpochMs = baseMs + i * 1_000L,
                latitude = 48.9600 - i * 0.0005,
                longitude = 19.5900 + i * 0.0003,
                gpsAltitudeMeters = 1_900.0 - i * 10.0,
                fusedAltitudeMeters = 1_900.0 - i * 10.0,
                horizontalAccuracyMeters = 4f,
                speedMps = 18f,
                bearingDeg = 150f,
                verticalSpeedMps = -10f,
                slopeDeg = 18f,
                rawState = ActivityState.SKIING
            )
        }
        val runB = (0..25).map { i ->
            TrackPoint(
                sessionId = "s",
                timestampEpochMs = baseMs + 60_000L + i * 1_000L,
                latitude = 48.9600 - i * 0.0004,
                longitude = 19.5900 + i * 0.00025,
                gpsAltitudeMeters = 1_900.0 - i * 8.0,
                fusedAltitudeMeters = 1_900.0 - i * 8.0,
                horizontalAccuracyMeters = 4f,
                speedMps = 14f,
                bearingDeg = 150f,
                verticalSpeedMps = -8f,
                slopeDeg = 18f,
                rawState = ActivityState.SKIING
            )
        }

        val result = GhostComparator().compare(runA, runB) as GhostComparisonResult.Available
        assertTrue(result.samples.all { it.hasCoordinates })
        assertEquals(48.9600, result.samples.first().latitudeA, 1e-4)
        assertEquals(48.9500, result.samples.last().latitudeA, 1e-4)

        val vp = HistoryMapThumbnailMath.computeViewport(
            runA.map { SessionSilhouetteSample(it.latitude, it.longitude, it.speedMps) }
        )!!
        val bbox = HistoryMapThumbnailMath.viewportToGeoBoundingBox(vp)
        assertTrue(bbox.minLat < 48.9500 && bbox.maxLat > 48.9600)
        assertTrue(bbox.minLon < 19.5900 && bbox.maxLon > 19.5960)
    }
}
