package app.pistelab.android.data.sensor

import app.pistelab.android.domain.engine.ElevationFilter
import app.pistelab.android.domain.engine.SegmentationEngine
import app.pistelab.android.domain.engine.TurnAnalyzer
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.TrackPoint
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DebugSkiDaySimulatorTest {

    @Test
    fun `debug simulator emits realistic Chopok QUEUE to LIFT to SKIING cycle at 10x virtual speed`() = runTest {
        val simulator = DebugSkiDaySimulator()
        assertTrue(simulator.isSupported)

        // Collect first 385 simulated seconds (45s queue + 160s lift + 140s run #1 + 40s queue #2)
        val rawSamples = simulator.generateSimulatedDayStream(speedMultiplier = 10)
            .take(385)
            .toList()

        assertEquals(385, rawSamples.size)

        val filter = ElevationFilter()
        val filteredPoints = rawSamples.mapNotNull { s ->
            filter.process(
                TrackPoint(
                    sessionId = "sim-test",
                    timestampEpochMs = s.timestampEpochMs,
                    latitude = s.latitude,
                    longitude = s.longitude,
                    gpsAltitudeMeters = s.gpsAltitudeMeters,
                    fusedAltitudeMeters = s.gpsAltitudeMeters,
                    horizontalAccuracyMeters = s.horizontalAccuracyMeters,
                    speedMps = s.speedMps,
                    bearingDeg = s.bearingDeg,
                    pressureHpa = s.pressureHpa,
                    verticalSpeedMps = 0f,
                    slopeDeg = 0f,
                    speedAccuracyMps = s.speedAccuracyMps,
                    verticalAccuracyMeters = s.verticalAccuracyMeters,
                    hasDopplerSpeed = s.hasDopplerSpeed
                )
            )
        }

        val analysis = SegmentationEngine().analyze(filteredPoints, "sim-test")
        assertTrue(analysis.segments.any { it.type == SegmentType.QUEUE })
        assertTrue(analysis.segments.any { it.type == SegmentType.LIFT })
        val skiRuns = analysis.segments.filter { it.type == SegmentType.SKIING }
        assertEquals(1, skiRuns.size)
        assertEquals(420.0, skiRuns.single().elevationLossMeters, 10.0)

        // Verify simulated 25 Hz sinusoidal pocket-IMU frames + GNSS yaw-rate cross-validation produce balanced turns
        val turnAnalyzer = TurnAnalyzer()
        rawSamples.forEach { sample ->
            if (sample.simulatedImuSamples.isNotEmpty()) {
                turnAnalyzer.updateGnssKinematics(
                    timestampEpochMs = sample.timestampEpochMs,
                    horizontalSpeedMps = sample.speedMps,
                    bearingDeg = sample.bearingDeg
                )
            }
            sample.simulatedImuSamples.forEach(turnAnalyzer::processSample)
        }
        turnAnalyzer.flushPendingTurn()
        val turnSummary = turnAnalyzer.summarizeAll()
        assertTrue(turnSummary.turnCount >= 50, "Expected >= 50 carved turns on 140s run, got ${turnSummary.turnCount}")
        assertTrue(turnSummary.turnSymmetryPct!! >= 90f)
        assertTrue(turnSummary.maxLateralG!! in 0.45f..0.90f)
    }
}
