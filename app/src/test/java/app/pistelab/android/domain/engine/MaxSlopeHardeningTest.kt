package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Verifies hardened rolling max-slope calculation against GPS altitude jumps, EMA convergence
 * tails, uphill altitude glitches during downhill skiing, and real steep alpine pistes.
 */
class MaxSlopeHardeningTest {

    private val calculator = MetricsCalculator()

    @Test
    fun `rejects GPS altitude jump and EMA decay tail inside skiing segment`() {
        // Simulates a gentle ~12 deg piste where GPS altitude jumps +100 m and EMA decays back down
        // over 10 s (-25 m/s, -19 m/s, -14 m/s...) while moving ~4 m/s horizontally.
        val points = mutableListOf<TrackPoint>()
        var lat = 46.9930
        val lon = 12.5950
        var alt = 2100.0
        val baseTime = 1_700_000_000_000L

        for (i in 0 until 40) {
            lat += 0.000045 // ~5 m/s horizontally
            alt = when {
                i < 10 -> 2100.0 - i * 1.1 // ~12 deg real slope
                i == 10 -> 2210.0 // raw GPS altitude spike (+110 m)
                i in 11..20 -> 2089.0 + (2210.0 - 2089.0) * Math.pow(0.75, (i - 10).toDouble()) // EMA decay tail
                else -> 2089.0 - (i - 20) * 1.1 // ~12 deg real slope
            }
            points.add(
                TrackPoint(
                    id = i.toLong(),
                    sessionId = "s-glitch",
                    timestampEpochMs = baseTime + i * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    speedMps = 5.0f,
                    verticalSpeedMps = -1.1f,
                    horizontalAccuracyMeters = 4.0f,
                    bearingDeg = 0f,
                    slopeDeg = 12f
                )
            )
        }

        val maxSlope = calculator.computeRollingMaxSlopeDeg(SegmentType.SKIING, points)
        assertTrue(
            maxSlope in 10.0f..22.0f,
            "Expected realistic ~12 deg slope after rejecting GPS/EMA spike, got $maxSlope deg"
        )
    }

    @Test
    fun `measures real steep 32 degree alpine piste accurately`() {
        // Real 32 deg slope: tan(32 deg) = 0.6249 -> ~3.12 m drop per 5 m horizontal (vSpeed = -3.12 m/s)
        val points = mutableListOf<TrackPoint>()
        var lat = 46.9960
        val lon = 12.5650
        var alt = 1900.0
        val baseTime = 1_700_000_000_000L

        for (i in 0 until 20) {
            lat += 0.000045 // ~5.0 m horizontal per second
            alt -= 3.12 // ~32 deg downhill slope
            points.add(
                TrackPoint(
                    id = i.toLong(),
                    sessionId = "s-steep",
                    timestampEpochMs = baseTime + i * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    speedMps = 5.9f,
                    verticalSpeedMps = -3.12f,
                    horizontalAccuracyMeters = 4.0f,
                    bearingDeg = 0f,
                    slopeDeg = 32f
                )
            )
        }

        val maxSlope = calculator.computeRollingMaxSlopeDeg(SegmentType.SKIING, points)
        assertTrue(
            maxSlope in 30.0f..34.0f,
            "Expected ~32 deg slope on real steep piste, got $maxSlope deg"
        )
    }

    @Test
    fun `ignores uphill altitude spikes during SKIING segment`() {
        val points = mutableListOf<TrackPoint>()
        var lat = 46.9960
        val lon = 12.5650
        var alt = 1400.0
        val baseTime = 1_700_000_000_000L

        for (i in 0 until 15) {
            lat += 0.000045 // ~5.0 m/s
            alt += 3.5 // uphill altitude drift inside a SKIING segment
            points.add(
                TrackPoint(
                    id = i.toLong(),
                    sessionId = "s-uphill",
                    timestampEpochMs = baseTime + i * 1_000L,
                    latitude = lat,
                    longitude = lon,
                    gpsAltitudeMeters = alt,
                    fusedAltitudeMeters = alt,
                    speedMps = 5.0f,
                    verticalSpeedMps = 3.5f,
                    horizontalAccuracyMeters = 4.0f,
                    bearingDeg = 0f,
                    slopeDeg = 0f
                )
            )
        }

        val maxSlope = calculator.computeRollingMaxSlopeDeg(SegmentType.SKIING, points)
        assertTrue(
            maxSlope == 0f,
            "Expected 0 deg max slope when segment only climbs uphill, got $maxSlope deg"
        )
    }
}
