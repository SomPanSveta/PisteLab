package app.pistelab.android.domain.engine

import kotlin.math.tan
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LiveCarDriveDetectorTest {

    @Test
    fun `fast steep downhill skiing at 80 kmh on 15 degree slope never triggers`() {
        val detector = LiveCarDriveDetector()
        val speedMps = 80.0 / 3.6 // 22.22 m/s
        val dropPerSec = speedMps * tan(Math.toRadians(15.0)) // ~5.95 m/s descent
        var alt = 2_400.0
        val startMs = 1_765_400_000_000L

        for (sec in 0..180) {
            val event = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = startMs + sec * 1_000L,
                    speedMs = speedMps.toFloat(),
                    altitudeM = alt,
                    accuracyM = 5.0f
                )
            )
            assertEquals(
                LiveCarDriveDetector.DetectionEvent.None,
                event,
                "Steep downhill skiing must never trigger car-drive alert at sec=$sec"
            )
            alt -= dropPerSec
        }
    }

    @Test
    fun `flat 65 kmh car drive for 100 seconds triggers with accurate carDriveStartTimestampMs`() {
        val detector = LiveCarDriveDetector()
        val t0 = 1_765_410_000_000L
        var alt = 1_020.0

        // 30 seconds stationary in resort parking lot
        for (sec in 0 until 30) {
            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = t0 + sec * 1_000L,
                    speedMs = 0.0f,
                    altitudeM = alt,
                    accuracyM = 4.0f
                )
            )
            assertEquals(LiveCarDriveDetector.DetectionEvent.None, ev)
        }

        val driveStartMs = t0 + 30_000L
        val carSpeedMps = (65.0 / 3.6).toFloat() // 18.06 m/s
        var detected: LiveCarDriveDetector.DetectionEvent.CarDriveDetected? = null

        // 100 seconds flat valley road driving (~0.5% gentle downgrade)
        for (sec in 0..100) {
            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = driveStartMs + sec * 1_000L,
                    speedMs = carSpeedMps,
                    altitudeM = alt,
                    accuracyM = 5.0f
                )
            )
            if (ev is LiveCarDriveDetector.DetectionEvent.CarDriveDetected) {
                detected = ev
            }
            alt -= 0.08 // ~0.44% road grade
        }

        assertInstanceOf(LiveCarDriveDetector.DetectionEvent.CarDriveDetected::class.java, detected)
        assertEquals(driveStartMs, detected!!.carDriveStartTimestampMs)
        assertTrue(detected.detectedAtTimestampMs - driveStartMs >= 90_000L)
        assertTrue(detected.avgSpeedMps > 15.3f)
        assertTrue(detected.avgAbsGradient < 0.04)
    }

    @Test
    fun `brief 30 second highway ramp does not trigger`() {
        val detector = LiveCarDriveDetector()
        val t0 = 1_765_420_000_000L
        val carSpeedMps = (75.0 / 3.6).toFloat()

        // 30 seconds at 75 km/h flat
        for (sec in 0..30) {
            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = t0 + sec * 1_000L,
                    speedMs = carSpeedMps,
                    altitudeM = 950.0,
                    accuracyM = 5.0f
                )
            )
            assertEquals(LiveCarDriveDetector.DetectionEvent.None, ev)
        }

        // Slows down to 10 km/h
        for (sec in 31..60) {
            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = t0 + sec * 1_000L,
                    speedMs = 2.8f,
                    altitudeM = 950.0,
                    accuracyM = 5.0f
                )
            )
            assertEquals(LiveCarDriveDetector.DetectionEvent.None, ev)
        }
    }

    @Test
    fun `ignores brief low-accuracy glitches and short tunnel gaps during sustained car drive`() {
        val detector = LiveCarDriveDetector()
        val driveStartMs = 1_765_430_000_000L
        val carSpeedMps = (70.0 / 3.6).toFloat()
        var detected: LiveCarDriveDetector.DetectionEvent.CarDriveDetected? = null

        for (sec in 0..105) {
            // Simulate a 10-second tunnel (no GPS fixes) at sec 40..49
            if (sec in 40..49) continue

            // Simulate low-accuracy GPS multipath glitch at sec 65..67
            val accuracy = if (sec in 65..67) 85.0f else 5.0f
            val altitude = if (sec in 65..67) 1_400.0 else 900.0

            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = driveStartMs + sec * 1_000L,
                    speedMs = carSpeedMps,
                    altitudeM = altitude,
                    accuracyM = accuracy
                )
            )
            if (ev is LiveCarDriveDetector.DetectionEvent.CarDriveDetected) {
                detected = ev
            }
        }

        assertInstanceOf(LiveCarDriveDetector.DetectionEvent.CarDriveDetected::class.java, detected)
        assertEquals(driveStartMs, detected!!.carDriveStartTimestampMs)
    }

    @Test
    fun `cooldown prevents repeated alerts after trigger or manual keep-recording dismissal`() {
        val detector = LiveCarDriveDetector(
            LiveCarDriveDetector.Config(cooldownDurationMs = 20L * 60_000L)
        )
        val t0 = 1_765_440_000_000L
        val carSpeedMps = (68.0 / 3.6).toFloat()
        var triggerCount = 0

        // Drive continuously for 15 minutes (900 seconds): should trigger exactly ONCE at ~90s
        for (sec in 0..900) {
            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = t0 + sec * 1_000L,
                    speedMs = carSpeedMps,
                    altitudeM = 880.0,
                    accuracyM = 4.0f
                )
            )
            if (ev is LiveCarDriveDetector.DetectionEvent.CarDriveDetected) {
                triggerCount += 1
            }
        }
        assertEquals(1, triggerCount)

        // Manual Keep Recording dismissal refreshes cooldown for another 20 minutes
        val dismissTimeMs = t0 + 900_000L
        detector.suppressForCooldown(dismissTimeMs)

        // Drive 18 more minutes -> still suppressed
        for (sec in 901..1980) {
            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = t0 + sec * 1_000L,
                    speedMs = carSpeedMps,
                    altitudeM = 880.0,
                    accuracyM = 4.0f
                )
            )
            assertEquals(LiveCarDriveDetector.DetectionEvent.None, ev)
        }

        // After 20 min cooldown expires (at t0 + 2100s), sustained 90s drive triggers again
        var reTriggered = false
        for (sec in 2101..2210) {
            val ev = detector.processSample(
                LiveCarDriveDetector.Sample(
                    timestampMs = t0 + sec * 1_000L,
                    speedMs = carSpeedMps,
                    altitudeM = 880.0,
                    accuracyM = 4.0f
                )
            )
            if (ev is LiveCarDriveDetector.DetectionEvent.CarDriveDetected) {
                reTriggered = true
            }
        }
        assertTrue(reTriggered, "Detector should re-arm cleanly after 20-minute cooldown expires")
    }
}
