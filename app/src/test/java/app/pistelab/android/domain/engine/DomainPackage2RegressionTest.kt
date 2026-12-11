package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DomainPackage2RegressionTest {

    private fun pt(
        sessionId: String,
        timestampEpochMs: Long,
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        horizontalAccuracyMeters: Float = 5f,
        speedMps: Float = 0f,
        bearingDeg: Float = 180f,
        verticalSpeedMps: Float = 0f,
        slopeDeg: Float = 0f,
        pressureHpa: Float? = null
    ) = TrackPoint(
        sessionId = sessionId,
        timestampEpochMs = timestampEpochMs,
        latitude = latitude,
        longitude = longitude,
        gpsAltitudeMeters = altitudeMeters,
        fusedAltitudeMeters = altitudeMeters,
        horizontalAccuracyMeters = horizontalAccuracyMeters,
        speedMps = speedMps,
        bearingDeg = bearingDeg,
        verticalSpeedMps = verticalSpeedMps,
        slopeDeg = slopeDeg,
        pressureHpa = pressureHpa
    )

    @Test
    fun `MetricsCalculator computes non-zero max speed on 1_6s GPS cadence`() {
        val calc = MetricsCalculator()
        val startMs = 1_700_000_000_000L
        val points = (0..15).map { idx ->
            pt(
                sessionId = "s1",
                timestampEpochMs = startMs + idx * 1_600L,
                latitude = 48.9700 - idx * 0.00025,
                longitude = 19.5876,
                altitudeMeters = 1800.0 - idx * 6.0,
                speedMps = 18.0f,
                verticalSpeedMps = -3.75f,
                slopeDeg = 12f
            )
        }

        val segment = calc.calculateSegment(
            id = "seg-1",
            sessionId = "s1",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            points = points
        )

        assertTrue(
            segment.maxSpeedMps > 17.0f,
            "Expected smoothed max speed ~18 m/s on 1.6s cadence, got ${segment.maxSpeedMps}"
        )
    }

    @Test
    fun `SegmentationEngine does not merge skiing runs across a 10 minute manual pause`() {
        val engine = SegmentationEngine()
        val baseMs = 1_700_000_000_000L
        val points = mutableListOf<TrackPoint>()

        // Run 1: 40s downhill
        for (sec in 0..40) {
            points += pt(
                sessionId = "s-gap",
                timestampEpochMs = baseMs + sec * 1_000L,
                latitude = 48.9700 - sec * 0.00012,
                longitude = 19.5876,
                altitudeMeters = 1800.0 - sec * 3.0,
                speedMps = 14.0f,
                verticalSpeedMps = -3.0f,
                slopeDeg = 12f
            )
        }

        // 10-minute manual pause gap (no points recorded), followed by 10s brief idle before Run 2
        val afterPauseBaseMs = baseMs + 640_000L
        for (sec in 0..10) {
            points += pt(
                sessionId = "s-gap",
                timestampEpochMs = afterPauseBaseMs + sec * 1_000L,
                latitude = 48.9650,
                longitude = 19.5876,
                altitudeMeters = 1680.0,
                speedMps = 0.2f
            )
        }

        // Run 2: 40s downhill
        for (sec in 11..51) {
            val k = sec - 11
            points += pt(
                sessionId = "s-gap",
                timestampEpochMs = afterPauseBaseMs + sec * 1_000L,
                latitude = 48.9650 - k * 0.00012,
                longitude = 19.5876,
                altitudeMeters = 1680.0 - k * 3.0,
                speedMps = 14.0f,
                verticalSpeedMps = -3.0f,
                slopeDeg = 12f
            )
        }

        val analysis = engine.analyze(points, sessionId = "s-gap", mode = SkiMode.ALPINE)
        val skiRuns = analysis.segments.filter { it.type == SegmentType.SKIING }

        assertEquals(
            2,
            skiRuns.size,
            "Expected 2 separate runs across a 10-minute manual pause, got ${skiRuns.size}"
        )
    }

    @Test
    fun `TurnAnalyzer keeps valid turn followed by long straight traverse and ignores NaN sample`() {
        val analyzer = TurnAnalyzer()
        val startMs = 1_700_000_000_000L

        // 1.8s right turn (0.6G peak lateral acceleration to East while heading North)
        for (step in 0 until 90) {
            val t = startMs + step * 20L
            val phase = step / 90.0 * Math.PI
            val accelEast = (Math.sin(phase) * 0.6 * 9.80665).toFloat()
            analyzer.processSample(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = t,
                    linearAccelX = accelEast,
                    linearAccelY = 0f,
                    linearAccelZ = 0f,
                    quatX = 0f,
                    quatY = 0f,
                    quatZ = 0f,
                    quatW = 1f,
                    bearingDeg = 0f
                )
            )
        }

        // Inject a corrupted NaN sample mid-stream (must not poison filter)
        analyzer.processSample(
            TurnAnalyzer.ImuSample(
                timestampEpochMs = startMs + 1_820L,
                linearAccelX = Float.NaN,
                linearAccelY = 0f,
                linearAccelZ = 0f,
                quatX = 0f,
                quatY = 0f,
                quatZ = 0f,
                quatW = 1f,
                bearingDeg = 0f
            )
        )

        // 10s straight traverse (0G) — previously exceeded 8s maxTurnDurationSec and dropped the turn
        for (step in 92 until 600) {
            val t = startMs + step * 20L
            analyzer.processSample(
                TurnAnalyzer.ImuSample(
                    timestampEpochMs = t,
                    linearAccelX = 0f,
                    linearAccelY = 0f,
                    linearAccelZ = 0f,
                    quatX = 0f,
                    quatY = 0f,
                    quatZ = 0f,
                    quatW = 1f,
                    bearingDeg = 0f
                )
            )
        }

        analyzer.flushPendingTurn()
        val turns = analyzer.getDetectedTurns()
        assertEquals(1, turns.size, "Valid turn before straight traverse must be preserved")
        assertTrue(turns.first().isRightTurn)
        assertTrue(turns.first().durationSec < 3.0f, "Turn duration must not be inflated by straight traverse")
    }

    @Test
    fun `OsmPisteMatcher does not reclassify freeride run with turns under surface lift as LIFT`() {
        val matcher = OsmPisteMatcher()
        val startMs = 1_700_000_000_000L
        val points = (0..25).map { idx ->
            pt(
                sessionId = "s-lift",
                timestampEpochMs = startMs + idx * 1_000L,
                latitude = 48.9700 - idx * 0.0001,
                longitude = 19.5876,
                altitudeMeters = 1800.0 - idx * 4.0,
                speedMps = 10f,
                verticalSpeedMps = -4f,
                slopeDeg = 18f
            )
        }
        val skiSeg = SessionSegment(
            id = "seg-1",
            sessionId = "s-lift",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = points.first().timestampEpochMs,
            endTimeEpochMs = points.last().timestampEpochMs,
            distanceMeters = 300.0,
            elevationLossMeters = 100.0,
            elevationGainMeters = 0.0,
            maxSpeedMps = 11.0f,
            avgSpeedMps = 10.0f,
            maxSlopeDeg = 22f,
            avgSlopeDeg = 18f,
            turnCount = 6,
            leftTurnCount = 3,
            rightTurnCount = 3
        )
        val session = SkiSession(
            id = "s-lift",
            title = "Ski Day",
            startTimeEpochMs = points.first().timestampEpochMs,
            endTimeEpochMs = points.last().timestampEpochMs,
            isRecording = false
        )
        val tBarFeature = OsmFeature(
            osmFeatureId = "way/999",
            kind = OsmFeatureKind.AERIALWAY,
            displayName = "T-Bar 1",
            aerialwayType = "t-bar",
            polyline = listOf(
                GeoCoordinate(48.9700, 19.5876),
                GeoCoordinate(48.9670, 19.5876)
            )
        )

        val result = matcher.matchSession(
            session = session,
            points = points,
            segments = listOf(skiSeg),
            dataset = OsmAreaDataset(resortName = "Jasná", features = listOf(tBarFeature))
        )

        assertFalse(result.hasReclassifiedSegments)
        assertEquals(SegmentType.SKIING, result.updatedSegments.first().type)
        assertEquals(OsmPisteMatcher.RAW_DIFFICULTY_FREERIDE, result.updatedSegments.first().pisteDifficulty)
    }

    @Test
    fun `ElevationFilter re-anchors cleanly from 2D baro-only start without fake drift`() {
        val filter = ElevationFilter()
        val baseMs = 1_700_000_000_000L

        // Sample 1: 2D fix (no GPS altitude) with barometer reading ~1500m ISA
        val p1 = filter.process(
            rawPoint = pt(
                sessionId = "s-alt",
                timestampEpochMs = baseMs,
                latitude = 48.9700,
                longitude = 19.5876,
                altitudeMeters = 0.0,
                horizontalAccuracyMeters = 8f,
                pressureHpa = 845.5f
            ),
            hasValidGpsAltitude = false
        )
        assertTrue(p1 != null)

        // Sample 2: 3D GPS fix arrives at 1650m MSL
        val p2 = filter.process(
            rawPoint = pt(
                sessionId = "s-alt",
                timestampEpochMs = baseMs + 1_000L,
                latitude = 48.9700,
                longitude = 19.5876,
                altitudeMeters = 1650.0,
                horizontalAccuracyMeters = 5f,
                pressureHpa = 845.5f
            ),
            hasValidGpsAltitude = true
        )
        assertTrue(p2 != null)
        assertEquals(1650.0, p2!!.fusedAltitudeMeters, 0.5)
        assertEquals(0f, p2.verticalSpeedMps, 0.01f)
    }

    @Test
    fun `TrimProcessor handles out-of-range trim bounds without crashing`() {
        val processor = TrimProcessor()
        val baseMs = 1_700_000_000_000L
        val points = listOf(
            pt(
                sessionId = "s-trim",
                timestampEpochMs = baseMs,
                latitude = 48.9700,
                longitude = 19.5876,
                altitudeMeters = 1800.0
            ),
            pt(
                sessionId = "s-trim",
                timestampEpochMs = baseMs + 5_000L,
                latitude = 48.9698,
                longitude = 19.5876,
                altitudeMeters = 1795.0
            )
        )
        val session = SkiSession(
            id = "s-trim",
            title = "Trim Test",
            startTimeEpochMs = baseMs,
            endTimeEpochMs = baseMs + 5_000L,
            isRecording = false
        )

        val result = processor.applyTrim(
            session = session,
            originalPoints = points,
            trimStartTimeMs = baseMs + 10_000L,
            trimEndTimeMs = baseMs + 20_000L,
            recomputeElevationFusion = false
        )

        assertTrue(result.segments.isEmpty())
        assertTrue(result.classifiedPoints.isEmpty())
    }
}
