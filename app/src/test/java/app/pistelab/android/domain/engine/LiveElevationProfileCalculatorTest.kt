package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LiveElevationProfileCalculatorTest {

    private fun testPoint(
        timestampEpochMs: Long,
        lat: Double,
        lon: Double,
        altMeters: Double,
        speedMps: Float = 8f,
        slopeDeg: Float = 0f
    ) = TrackPoint(
        sessionId = "s1",
        timestampEpochMs = timestampEpochMs,
        latitude = lat,
        longitude = lon,
        gpsAltitudeMeters = altMeters,
        fusedAltitudeMeters = altMeters,
        horizontalAccuracyMeters = 5f,
        speedMps = speedMps,
        bearingDeg = 0f,
        verticalSpeedMps = -2f,
        slopeDeg = slopeDeg
    )

    @Test
    fun `empty points with no current altitude returns empty summary`() {
        val summary = LiveElevationProfileCalculator.calculate(emptyList())
        assertNull(summary.minAltitudeMeters)
        assertNull(summary.maxAltitudeMeters)
        assertNull(summary.maxSlopeDegrees)
        assertTrue(summary.elevationSamplesMeters.isEmpty())
    }

    @Test
    fun `computes min max altitude and max slope from track points`() {
        val baseLat = 48.9400
        val baseLon = 19.5900
        val points = listOf(
            testPoint(1_000L, baseLat, baseLon, 2000.0, 8f),
            testPoint(4_000L, baseLat + 0.0002, baseLon, 1990.0, 10f),
            testPoint(7_000L, baseLat + 0.0004, baseLon, 1975.0, 12f)
        )

        val summary = LiveElevationProfileCalculator.calculate(points)
        assertEquals(1975.0, summary.minAltitudeMeters!!, 0.01)
        assertEquals(2000.0, summary.maxAltitudeMeters!!, 0.01)
        assertNotNull(summary.maxSlopeDegrees)
        assertTrue(summary.maxSlopeDegrees!! in 30f..38f, "Expected ~34 deg, got ${summary.maxSlopeDegrees}")
        assertEquals(3, summary.elevationSamplesMeters.size)
    }

    @Test
    fun `downsamples long ski day while preserving peak and valley extrema`() {
        val points = (0 until 400).map { i ->
            val alt = when {
                i == 100 -> 2620.0
                i == 250 -> 1697.0
                else -> 1900.0 + ((i % 50) * 10.0)
            }
            testPoint(
                timestampEpochMs = i * 1_000L,
                lat = 48.94 + i * 0.00005,
                lon = 19.59,
                altMeters = alt,
                speedMps = 6f
            )
        }

        val summary = LiveElevationProfileCalculator.calculate(points, maxSamples = 60)
        assertEquals(1697.0, summary.minAltitudeMeters!!, 0.01)
        assertEquals(2620.0, summary.maxAltitudeMeters!!, 0.01)
        assertTrue(summary.elevationSamplesMeters.size <= 60)
        assertTrue(summary.elevationSamplesMeters.contains(2620f))
        assertTrue(summary.elevationSamplesMeters.contains(1697f))
    }
}
