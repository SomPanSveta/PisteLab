package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TurnAnalyzerGpsFallbackTest {

    @Test
    fun detectsBalancedLeftAndRightCarvingTurnsFromSinusoidalGpsPath() {
        // Generate a realistic 60-second downhill carving run at ~12 m/s with 6-second turn cycle
        // (left & right turns alternating every 3 seconds).
        val baseLat = 48.9600
        val baseLon = 19.5800
        val metersPerDegLat = 111_320.0
        val metersPerDegLon = 111_320.0 * cos(Math.toRadians(baseLat))

        val points = ArrayList<TrackPoint>(61)
        val baseTimeMs = 1_700_000_000_000L
        for (sec in 0..60) {
            val downMeters = sec * 11.0
            val acrossMeters = 12.0 * sin(2.0 * PI * sec / 6.0)
            val lat = baseLat - downMeters / metersPerDegLat
            val lon = baseLon + acrossMeters / metersPerDegLon
            points.add(
                TrackPoint(
                    id = sec.toLong(),
                    sessionId = "s1",
                    timestampEpochMs = baseTimeMs + sec * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = 2000.0 - sec * 3.0,
                    fusedAltitudeMeters = 2000.0 - sec * 3.0,
                    horizontalAccuracyMeters = 5f,
                    speedMps = 12.0f,
                    bearingDeg = 180f,
                    verticalSpeedMps = -3f,
                    slopeDeg = 15f
                )
            )
        }

        val summary = TurnAnalyzer.estimateTurnsFromGps(points)

        assertTrue(summary.turnCount >= 8, "Expected >= 8 turns, got ${summary.turnCount}")
        assertTrue(summary.leftTurnCount >= 4, "Expected >= 4 left turns, got ${summary.leftTurnCount}")
        assertTrue(summary.rightTurnCount >= 4, "Expected >= 4 right turns, got ${summary.rightTurnCount}")
        assertNotNull(summary.turnSymmetryPct)
        assertTrue((summary.turnSymmetryPct ?: 0f) >= 70f, "Expected high symmetry, got ${summary.turnSymmetryPct}")
        assertNotNull(summary.maxLateralG)
        assertTrue((summary.maxLateralG ?: 0f) in 0.2f..3.5f, "Expected realistic lateral G, got ${summary.maxLateralG}")
        assertNotNull(summary.avgTurnDurationSec)
        assertTrue((summary.avgTurnDurationSec ?: 0f) in 1.0f..5.0f)
    }

    @Test
    fun straightLineDescentProducesZeroTurns() {
        val baseLat = 48.9600
        val baseLon = 19.5800
        val metersPerDegLat = 111_320.0
        val baseTimeMs = 1_700_000_000_000L

        val points = (0..30).map { sec ->
            TrackPoint(
                id = sec.toLong(),
                sessionId = "s2",
                timestampEpochMs = baseTimeMs + sec * 1_000L,
                latitude = baseLat - (sec * 12.0) / metersPerDegLat,
                longitude = baseLon,
                gpsAltitudeMeters = 2000.0 - sec * 3.0,
                fusedAltitudeMeters = 2000.0 - sec * 3.0,
                horizontalAccuracyMeters = 5f,
                speedMps = 12.0f,
                bearingDeg = 180f,
                verticalSpeedMps = -3f,
                slopeDeg = 15f
            )
        }

        val summary = TurnAnalyzer.estimateTurnsFromGps(points)
        assertEquals(0, summary.turnCount)
        assertEquals(0, summary.leftTurnCount)
        assertEquals(0, summary.rightTurnCount)
    }
}
