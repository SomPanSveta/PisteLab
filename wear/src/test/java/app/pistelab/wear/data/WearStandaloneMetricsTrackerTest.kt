package app.pistelab.wear.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WearStandaloneMetricsTrackerTest {

    private fun point(
        sec: Int,
        lat: Double = 48.9400 + sec * 0.0001,
        lon: Double = 19.5900,
        altM: Double = 2000.0,
        accM: Float = 5.0f,
        speedMps: Float = 10.0f,
        hasSpeed: Boolean = true
    ): WearStandaloneTrackPoint = WearStandaloneTrackPoint(
        timestampEpochMs = 1_736_900_000_000L + sec * 1_000L,
        latitude = lat,
        longitude = lon,
        altitudeMeters = altM,
        horizontalAccuracyMeters = accM,
        speedMps = speedMps,
        bearingDeg = 180f,
        hasSpeed = hasSpeed
    )

    @Test
    fun `max speed 3-point sanity guard blocks 1-point and 2-point GPS spikes while capturing sustained peaks`() {
        val tracker = WearStandaloneMetricsTracker("ALPINE")
        val baseTs = 1_736_900_000_000L
        tracker.start(baseTs)

        // 3 consecutive fixes around 12 m/s establish baseline max speed
        tracker.onLocationFix(point(1, speedMps = 12.0f))
        tracker.onLocationFix(point(2, speedMps = 12.5f))
        tracker.onLocationFix(point(3, speedMps = 12.2f))
        assertEquals(12.0, tracker.snapshot(baseTs + 3_000L).maxSpeedMs, 1e-6)

        // Single-point GPS spike (45 m/s) MUST NOT corrupt maxSpeedMs
        // Window [12.5, 12.2, 45.0] -> guarded min = 12.2 (spike blocked!)
        tracker.onLocationFix(point(4, speedMps = 45.0f))
        tracker.onLocationFix(point(5, speedMps = 12.1f))
        assertEquals(12.2, tracker.snapshot(baseTs + 5_000L).maxSpeedMs, 1e-4)

        // Two-point GPS spike (44, 46 m/s) followed by normal speed MUST NOT corrupt maxSpeedMs
        tracker.onLocationFix(point(6, speedMps = 44.0f))
        tracker.onLocationFix(point(7, speedMps = 46.0f))
        tracker.onLocationFix(point(8, speedMps = 12.3f))
        assertEquals(12.3, tracker.snapshot(baseTs + 8_000L).maxSpeedMs, 1e-4)

        // Sustained 3-second fast carve (21.5, 22.8, 22.0 m/s) updates maxSpeedMs to 21.5 m/s
        tracker.onLocationFix(point(9, speedMps = 21.5f))
        tracker.onLocationFix(point(10, speedMps = 22.8f))
        tracker.onLocationFix(point(11, speedMps = 22.0f))
        assertEquals(21.5, tracker.snapshot(baseTs + 11_000L).maxSpeedMs, 1e-4)
    }

    @Test
    fun `vertical descent uses 10 m directional hysteresis to ignore small jitter and sum real drops`() {
        val tracker = WearStandaloneMetricsTracker("ALPINE")
        val baseTs = 1_736_900_000_000L
        tracker.start(baseTs)

        // Jitter within +-4 m around 2000 m produces zero vertical drop
        val jitterAlts = listOf(2000.0, 2004.0, 1996.0, 2003.0, 1997.0, 2002.0)
        jitterAlts.forEachIndexed { i, alt ->
            tracker.onLocationFix(point(i + 1, altM = alt, speedMps = 0.2f))
        }
        assertEquals(0.0, tracker.snapshot(baseTs + 6_000L).verticalDropM, 1e-6)

        // Real descent from 2000 m -> 1950 m (with minor +4 m noise bounce at 1988 -> 1992)
        tracker.onLocationFix(point(7, altM = 1994.0, speedMps = 10f))
        tracker.onLocationFix(point(8, altM = 1988.0, speedMps = 12f)) // 12 m drop committed
        tracker.onLocationFix(point(9, altM = 1992.0, speedMps = 12f)) // +4 m bounce ignored
        tracker.onLocationFix(point(10, altM = 1985.0, speedMps = 12f)) // +3 m more = 15 m
        // Implausible 1-second 200 m altitude glitch must be rejected
        tracker.onLocationFix(point(11, altM = 1785.0, speedMps = 12f))
        assertEquals(15.0, tracker.snapshot(baseTs + 11_000L).verticalDropM, 1e-6)
        // Physically realistic descent over 5 s (7 m/s vertical) -> 1950 m (+35 m = 50 m total)
        tracker.onLocationFix(point(15, altM = 1950.0, speedMps = 12f))
        assertEquals(50.0, tracker.snapshot(baseTs + 15_000L).verticalDropM, 1e-6)

        // Lift ride back up 1950 -> 2050 m should NOT add vertical descent
        tracker.onLocationFix(point(25, altM = 1970.0, speedMps = 4f))
        tracker.onLocationFix(point(45, altM = 2050.0, speedMps = 4f))
        assertEquals(50.0, tracker.snapshot(baseTs + 45_000L).verticalDropM, 1e-6)

        // Second descent 2050 -> 2000 m adds 50 m (total 100 m)
        tracker.onLocationFix(point(55, altM = 2035.0, speedMps = 12f))
        tracker.onLocationFix(point(65, altM = 2000.0, speedMps = 12f))
        assertEquals(100.0, tracker.snapshot(baseTs + 65_000L).verticalDropM, 1e-6)
    }

    @Test
    fun `counts multiple ski runs separated by lift ascent and tracks clean distance`() {
        val tracker = WearStandaloneMetricsTracker("ALPINE")
        val baseTs = 1_736_900_000_000L
        tracker.start(baseTs)

        var sec = 1
        var lat = 48.9400
        var alt = 2000.0

        // Run 1: 20 s downhill, 10 m/s, -3 m/s vertical -> 60 m drop, ~200 m distance
        repeat(20) {
            lat += 0.00009 // ~10 m north per second
            alt -= 3.0
            tracker.onLocationFix(point(sec++, lat = lat, altM = alt, speedMps = 10.0f))
        }
        val afterRun1 = tracker.snapshot(baseTs + sec * 1_000L)
        assertEquals(1, afterRun1.runsCount)
        assertTrue(afterRun1.cleanDistanceM > 150.0, "Expected clean distance > 150 m, got ${afterRun1.cleanDistanceM}")

        val distBeforeLift = afterRun1.cleanDistanceM

        // Chairlift back up: 30 s, +2 m/s vertical (+60 m ascent), 3 m/s speed
        repeat(30) {
            lat -= 0.000027 // ~3 m south per second
            alt += 2.0
            tracker.onLocationFix(point(sec++, lat = lat, altM = alt, speedMps = 3.0f))
        }
        val afterLift = tracker.snapshot(baseTs + sec * 1_000L)
        assertEquals(1, afterLift.runsCount)
        // Lift segments should not inflate alpine clean ski distance once ascending is confirmed
        assertTrue(afterLift.cleanDistanceM - distBeforeLift < 25.0)

        // Run 2: 20 s downhill, -3 m/s vertical -> 60 m drop
        repeat(20) {
            lat += 0.00009
            alt -= 3.0
            tracker.onLocationFix(point(sec++, lat = lat, altM = alt, speedMps = 11.0f))
        }
        val afterRun2 = tracker.snapshot(baseTs + sec * 1_000L)
        assertEquals(2, afterRun2.runsCount)
        assertTrue(afterRun2.verticalDropM >= 110.0)
    }

    @Test
    fun `elapsed active duration excludes paused periods and GPS quality classifies SEARCHING GOOD POOR`() {
        val tracker = WearStandaloneMetricsTracker("SNOWBOARD")
        val t0 = 1_736_900_000_000L
        tracker.start(t0)

        assertEquals(WearGpsQuality.SEARCHING, tracker.snapshot(t0 + 2_000L).gpsQuality)
        assertEquals(2_000L, tracker.snapshot(t0 + 2_000L).elapsedActiveMs)

        // Poor accuracy fix (> 25 m)
        tracker.onLocationFix(point(3, accM = 45f, speedMps = 5f), nowEpochMs = t0 + 3_000L)
        assertEquals(WearGpsQuality.POOR, tracker.snapshot(t0 + 3_000L).gpsQuality)

        // Good accuracy fix (<= 25 m)
        tracker.onLocationFix(point(5, accM = 6f, speedMps = 10f), nowEpochMs = t0 + 5_000L)
        assertEquals(WearGpsQuality.GOOD, tracker.snapshot(t0 + 5_000L).gpsQuality)

        // Pause for 30 s
        tracker.pause(t0 + 10_000L)
        assertEquals(10_000L, tracker.snapshot(t0 + 25_000L).elapsedActiveMs)
        assertEquals(0.0, tracker.snapshot(t0 + 25_000L).currentSpeedMs, 1e-6)

        // Resume at t0 + 40 s, stop at t0 + 55 s -> active duration = 10 s + 15 s = 25 s
        tracker.resume(t0 + 40_000L)
        val stopped = tracker.stop(t0 + 55_000L)
        assertEquals(25_000L, stopped.elapsedActiveMs)
    }
}
