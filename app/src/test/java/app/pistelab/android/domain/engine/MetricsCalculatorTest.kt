package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MetricsCalculatorTest {

    private val calculator = MetricsCalculator()

    @Test
    fun `3-second smoothed max speed dampens 1-second GPS speed spike while preserving sustained top speed`() {
        val baseTime = 1_765_353_600_000L
        val points = ArrayList<TrackPoint>()
        var lat = 48.9700
        var alt = 1_800.0

        // 20 seconds of steady 15.0 m/s skiing, with a single 1-second 45.0 m/s Doppler spike at t = 10 s
        for (sec in 0..20) {
            val reportedSpeed = when (sec) {
                0 -> 0f
                10 -> 45.0f // Single 1 s spike (162 km/h)
                else -> 15.0f
            }
            if (sec > 0) {
                lat += 14.5 / 111_194.9266
                alt -= 3.8
            }
            points.add(
                TrackPoint(
                    id = (sec + 1).toLong(),
                    sessionId = "s1",
                    timestampEpochMs = baseTime + sec * 1_000L,
                    latitude = lat,
                    longitude = 19.5800,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    horizontalAccuracyMeters = 4.0f,
                    speedMps = reportedSpeed,
                    bearingDeg = 0f,
                    pressureHpa = 820f,
                    verticalSpeedMps = -3.8f,
                    slopeDeg = 14.7f,
                    lateralG = if (sec == 12) 1.35f else 0.6f
                )
            )
        }

        val segment = calculator.calculateSegment(
            id = "seg-1",
            sessionId = "s1",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            points = points
        )

        // Single 45 m/s spike in 3s window [15, 45, 15] averages to 25.0 m/s (never raw 45.0 m/s!)
        assertTrue(
            segment.maxSpeedMps <= 25.5f,
            "3-second window must dampen 45 m/s spike to ~25 m/s, got ${segment.maxSpeedMps}"
        )
        assertEquals(1.35f, segment.maxLateralG)

        // Now verify sustained 20.0 m/s over >= 4 seconds registers full 20.0 m/s without attenuation
        val sustainedPoints = points.mapIndexed { idx, pt ->
            if (idx in 8..13) pt.copy(speedMps = 20.0f) else pt.copy(speedMps = 15.0f)
        }
        val sustainedSegment = calculator.calculateSegment(
            id = "seg-2",
            sessionId = "s1",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            points = sustainedPoints
        )
        assertEquals(20.0f, sustainedSegment.maxSpeedMps, 0.05f)
    }

    @Test
    fun `aggregates OSM difficulty distances and IMU turn counts across ski runs`() {
        val baseTime = 1_765_353_600_000L
        val baseSession = SkiSession(
            id = "s-agg",
            title = "Chopok",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = baseTime,
            endTimeEpochMs = baseTime + 1_000_000L,
            isRecording = false
        )

        val gen = SyntheticSkiDayGenerator(sessionId = "s-agg", startEpochMs = baseTime)
            .appendSkiRun(activeDurationSec = 100, elevationLossMeters = 200.0, cruiseHorizSpeedMps = 12.0)
        val pts = gen.buildFilteredPoints()

        val segEasy = calculator.calculateSegment(
            id = "r1",
            sessionId = "s-agg",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            points = pts
        ).copy(distanceMeters = 1_500.0, pisteDifficulty = "easy", turnCount = 28, maxLateralG = 1.1f)

        val segRed = segEasy.copy(
            id = "r2",
            orderIndex = 1,
            runNumber = 2,
            distanceMeters = 2_200.0,
            pisteDifficulty = "intermediate",
            turnCount = 42,
            maxLateralG = 1.45f
        )

        val segBlack = segEasy.copy(
            id = "r3",
            orderIndex = 2,
            runNumber = 3,
            distanceMeters = 900.0,
            pisteDifficulty = "expert",
            turnCount = 30,
            maxLateralG = 1.60f
        )

        val segFreeride = segEasy.copy(
            id = "r4",
            orderIndex = 3,
            runNumber = 4,
            distanceMeters = 1_100.0,
            pisteDifficulty = "freeride",
            turnCount = 25,
            maxLateralG = 1.25f
        )

        val aggregated = calculator.aggregateSession(
            baseSession = baseSession,
            points = pts,
            segments = listOf(segEasy, segRed, segBlack, segFreeride)
        )

        assertEquals(4, aggregated.runCount)
        assertEquals(1_500.0, aggregated.easyDistanceMeters, 0.01)
        assertEquals(2_200.0, aggregated.intermediateDistanceMeters, 0.01)
        assertEquals(900.0, aggregated.advancedDistanceMeters, 0.01)
        assertEquals(1_100.0, aggregated.freerideDistanceMeters, 0.01)
        assertEquals(125, aggregated.totalTurns)
        assertEquals(1.60f, aggregated.maxLateralG)
    }
}
