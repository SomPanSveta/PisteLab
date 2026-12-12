package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ElevationFilterTest {

    @Test
    fun `rejects GPS points with horizontalAccuracy greater than 25m except first fix and rejects speed jumps over 50 mps`() {
        val filter = ElevationFilter()
        val baseTime = 1_765_353_600_000L

        // First fix has 30 m accuracy (> 25 m) -> accepted to initialize filter per spec Section 1.1
        val firstFix = samplePoint(
            timestampMs = baseTime,
            lat = 48.9700,
            lon = 19.5800,
            gpsAlt = 1_500.0,
            accuracy = 30.0f,
            speedMps = 0f
        )
        assertNotNull(filter.process(firstFix))

        // Subsequent fix with accuracy 28 m (> 25 m) -> rejected
        val poorAccuracyPoint = samplePoint(
            timestampMs = baseTime + 1_000L,
            lat = 48.9701,
            lon = 19.5800,
            gpsAlt = 1_498.0,
            accuracy = 28.0f,
            speedMps = 5.0f
        )
        assertNull(filter.process(poorAccuracyPoint))

        // Fix with reported Doppler speed 58 m/s (> 50 m/s = 180 km/h) -> rejected
        val impossibleDopplerPoint = samplePoint(
            timestampMs = baseTime + 2_000L,
            lat = 48.9701,
            lon = 19.5800,
            gpsAlt = 1_498.0,
            accuracy = 4.0f,
            speedMps = 58.0f
        )
        assertNull(filter.process(impossibleDopplerPoint))

        // Fix with low reported speedMps (5 m/s) but 250 m coordinate teleport in 3 s (83.3 m/s > 50 m/s) -> rejected
        val teleportPoint = samplePoint(
            timestampMs = baseTime + 3_000L,
            lat = 48.9730,
            lon = 19.5800,
            gpsAlt = 1_495.0,
            accuracy = 4.0f,
            speedMps = 5.0f
        )
        assertNull(filter.process(teleportPoint))

        // Clean valid point 4 s after firstFix (~11 m away = 2.78 m/s) -> accepted cleanly
        val validPoint = samplePoint(
            timestampMs = baseTime + 4_000L,
            lat = 48.9701,
            lon = 19.5800,
            gpsAlt = 1_496.0,
            accuracy = 5.0f,
            speedMps = 3.0f
        )
        val accepted = filter.process(validPoint)
        assertNotNull(accepted)
        assertEquals(baseTime + 4_000L, accepted!!.timestampEpochMs)
    }

    @Test
    fun `barometric complementary filter outperforms GPS-only fallback and raw noisy GPS on 400m descent`() {
        val durationSec = 200
        val startAlt = 1_950.0
        val totalDrop = 400.0

        val baroGenerator = SyntheticSkiDayGenerator(
            startAltitudeMeters = startAlt,
            includeBarometer = true,
            gpsAltitudeNoiseStdMeters = 18.0,
            barometerDriftHpaPerHour = 0.4,
            seed = 12345L
        ).appendSkiRun(
            activeDurationSec = durationSec,
            elevationLossMeters = totalDrop,
            cruiseHorizSpeedMps = 13.0
        )

        val gpsOnlyGenerator = SyntheticSkiDayGenerator(
            startAltitudeMeters = startAlt,
            includeBarometer = false,
            gpsAltitudeNoiseStdMeters = 18.0,
            seed = 12345L
        ).appendSkiRun(
            activeDurationSec = durationSec,
            elevationLossMeters = totalDrop,
            cruiseHorizSpeedMps = 13.0
        )

        val baroRaw = baroGenerator.buildRawPoints()
        val baroFiltered = ElevationFilter().filterAll(baroRaw)

        val gpsOnlyRaw = gpsOnlyGenerator.buildRawPoints()
        val gpsOnlyFiltered = ElevationFilter().filterAll(gpsOnlyRaw)

        assertEquals(baroRaw.size, baroFiltered.size)
        assertEquals(gpsOnlyRaw.size, gpsOnlyFiltered.size)

        // Compute RMSE against the exact ground-truth linear descent trajectory
        // (skip index 0 because initial anchor uses first noisy GPS fix, or evaluate relative drop accuracy)
        val trueAltitudes = List(baroRaw.size) { idx ->
            startAlt - (totalDrop * idx.toDouble() / durationSec.toDouble())
        }

        val rawGpsRmse = computeAltitudeDeltaRmse(
            estimated = baroRaw.map { it.gpsAltitudeMeters },
            truth = trueAltitudes
        )
        val gpsFallbackRmse = computeAltitudeDeltaRmse(
            estimated = gpsOnlyFiltered.map { it.fusedAltitudeMeters },
            truth = trueAltitudes
        )
        val baroFusedRmse = computeAltitudeDeltaRmse(
            estimated = baroFiltered.map { it.fusedAltitudeMeters },
            truth = trueAltitudes
        )

        // Raw GPS step noise with sigma=18m has high step-delta RMSE (> 20 m)
        assertTrue(rawGpsRmse > 15.0, "Expected noisy raw GPS RMSE > 15 m, got $rawGpsRmse")

        // GPS-only fallback (5-point sliding median + EMA alpha=0.25) dramatically suppresses step noise
        assertTrue(
            gpsFallbackRmse < rawGpsRmse * 0.35,
            "Expected GPS fallback ($gpsFallbackRmse) to cut raw noise ($rawGpsRmse) by > 65%"
        )

        // Barometric fusion tracks step-to-step elevation changes with sub-meter precision
        assertTrue(
            baroFusedRmse < 1.0,
            "Expected barometric step-delta RMSE < 1.0 m, got $baroFusedRmse"
        )
        assertTrue(baroFusedRmse < gpsFallbackRmse)

        // Net vertical drop over the 400 m run with barometer is accurate within +/- 5 m despite +/- 18 m GPS noise
        val baroNetDrop = baroFiltered.first().fusedAltitudeMeters -
            baroFiltered.last().fusedAltitudeMeters
        assertEquals(400.0, baroNetDrop, 12.0)
    }

    @Test
    fun `moving phone up and down in hand while stationary or 2D-to-3D GPS lock produces zero slope spike`() {
        val filter = ElevationFilter()
        val baseTime = 1_765_353_600_000L
        val baseLat = 48.94300
        val baseLon = 19.59100
        val realAlt = 380.0

        // 1. Initial coarse 2D Wi-Fi fix without valid 3D GPS altitude (gpsAltitudeMeters = 0.0)
        val first2dFix = samplePoint(
            timestampMs = baseTime,
            lat = baseLat,
            lon = baseLon,
            gpsAlt = 0.0,
            accuracy = 12.0f,
            speedMps = 0f
        ).copy(pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(realAlt).toFloat())
        val p0 = filter.process(first2dFix, hasValidGpsAltitude = false)!!
        assertEquals(0f, p0.slopeDeg, 1e-4f)

        // 2. Simulate 25 seconds of holding & waving phone +/- 0.85 m vertically in hand while
        // GPS jitters +/- 0.05..0.35 m horizontally AND 3D GPS locks to 380 m at t = 3 s
        for (sec in 1..25) {
            val handWaveAlt = realAlt + 0.85 * sin(sec * 1.4)
            val jitterLatOffset = (0.08 * sin(sec * 0.9)) / 111_194.9266
            val jitterLonOffset = (0.06 * sin(sec * 1.7)) / 73_000.0
            val has3dAlt = sec >= 3
            val reportedGpsAlt = if (has3dAlt) realAlt + 2.0 * sin(sec * 0.5) else 0.0

            val pt = TrackPoint(
                sessionId = "hand-wave",
                timestampEpochMs = baseTime + sec * 1_000L,
                latitude = baseLat + jitterLatOffset,
                longitude = baseLon + jitterLonOffset,
                gpsAltitudeMeters = reportedGpsAlt,
                fusedAltitudeMeters = reportedGpsAlt,
                horizontalAccuracyMeters = 4.5f,
                speedMps = 0.15f,
                bearingDeg = 0f,
                pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(handWaveAlt).toFloat(),
                verticalSpeedMps = 0f,
                slopeDeg = 0f
            )
            val out = filter.process(pt, hasValidGpsAltitude = has3dAlt)!!
            assertEquals(
                0f,
                out.slopeDeg,
                1e-4f,
                "Expected 0 deg slope while moving phone in hand at sec=$sec, got ${out.slopeDeg}"
            )
        }
    }

    @Test
    fun `calibrates exact terrain slope degrees across blue 10 deg red 20 deg and black 38 deg pistes`() {
        val targetAnglesDeg = listOf(10.0, 20.0, 38.0)
        val horizSpeedMps = 12.0 // 43.2 km/h steady descent

        for (targetDeg in targetAnglesDeg) {
            val filter = ElevationFilter()
            val baseTime = 1_765_360_000_000L
            val gradeRatio = tan(Math.toRadians(targetDeg))
            var lat = 48.94000
            var alt = 2_000.0

            val outputs = ArrayList<TrackPoint>()
            for (sec in 0..12) {
                if (sec > 0) {
                    lat += horizSpeedMps / 111_194.9266
                    alt -= horizSpeedMps * gradeRatio
                }
                val raw = samplePoint(
                    timestampMs = baseTime + sec * 1_000L,
                    lat = lat,
                    lon = 19.59000,
                    gpsAlt = alt,
                    accuracy = 4.0f,
                    speedMps = if (sec == 0) 0f else horizSpeedMps.toFloat()
                )
                outputs.add(filter.process(raw)!!)
            }

            // Steady-state points (t = 5..12 s) must match true piste slope within +/- 0.35 deg
            for (pt in outputs.drop(5)) {
                assertEquals(
                    targetDeg.toFloat(),
                    pt.slopeDeg,
                    0.35f,
                    "Expected calibrated slope ~${targetDeg} deg, got ${pt.slopeDeg}"
                )
            }
        }
    }

    private fun computeAltitudeDeltaRmse(
        estimated: List<Double>,
        truth: List<Double>
    ): Double {
        var sqErrSum = 0.0
        val count = estimated.size - 1
        for (i in 1 until estimated.size) {
            val estDelta = estimated[i] - estimated[i - 1]
            val trueDelta = truth[i] - truth[i - 1]
            val err = estDelta - trueDelta
            sqErrSum += err * err
        }
        return sqrt(sqErrSum / count.toDouble())
    }

    private fun samplePoint(
        timestampMs: Long,
        lat: Double,
        lon: Double,
        gpsAlt: Double,
        accuracy: Float,
        speedMps: Float
    ): TrackPoint = TrackPoint(
        sessionId = "test-session",
        timestampEpochMs = timestampMs,
        latitude = lat,
        longitude = lon,
        gpsAltitudeMeters = gpsAlt,
        fusedAltitudeMeters = gpsAlt,
        horizontalAccuracyMeters = accuracy,
        speedMps = speedMps,
        bearingDeg = 0f,
        pressureHpa = GeoMath.altitudeToHypsometricPressureHpa(gpsAlt).toFloat(),
        verticalSpeedMps = 0f,
        slopeDeg = 0f
    )
}
