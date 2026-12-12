package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnduranceAndImuZuptTest {

    @Test
    fun `endurance policy activates for manual, low battery, cold stress, thermal, and power saver`() {
        val nominal = EndurancePolicy.evaluate(
            manualEnabled = false,
            batteryPercent = 72,
            isCharging = false,
            batteryTempCelsius = 8.0f,
            thermalStatusLevel = 0,
            isSystemPowerSaveMode = false
        )
        assertFalse(nominal.isActive)
        assertEquals(EnduranceReason.NONE, nominal.reason)

        val lowBatt = EndurancePolicy.evaluate(
            manualEnabled = false,
            batteryPercent = 12,
            isCharging = false,
            batteryTempCelsius = 5.0f
        )
        assertTrue(lowBatt.isActive)
        assertEquals(EnduranceReason.LOW_BATTERY, lowBatt.reason)

        // Charging suppresses automatic low-battery & cold triggers
        val chargingLowBatt = EndurancePolicy.evaluate(
            manualEnabled = false,
            batteryPercent = 12,
            isCharging = true,
            batteryTempCelsius = -8.0f
        )
        assertFalse(chargingLowBatt.isActive)

        val coldStress = EndurancePolicy.evaluate(
            manualEnabled = false,
            batteryPercent = 65,
            isCharging = false,
            batteryTempCelsius = -7.5f
        )
        assertTrue(coldStress.isActive)
        assertEquals(EnduranceReason.COLD_STRESS, coldStress.reason)

        val thermal = EndurancePolicy.evaluate(
            manualEnabled = false,
            batteryPercent = 80,
            isCharging = true,
            batteryTempCelsius = 30.0f,
            thermalStatusLevel = EndurancePolicy.THERMAL_MODERATE_LEVEL
        )
        assertTrue(thermal.isActive)
        assertEquals(EnduranceReason.THERMAL_STRESS, thermal.reason)

        val manual = EndurancePolicy.evaluate(
            manualEnabled = true,
            batteryPercent = 100,
            isCharging = true,
            batteryTempCelsius = 20.0f
        )
        assertTrue(manual.isActive)
        assertEquals(EnduranceReason.MANUAL, manual.reason)
    }

    @Test
    fun `IMU-assisted ZUPT clamps multipath speed drift to zero when accelerometer is dead-still`() {
        val filterWithImu = ElevationFilter()
        val filterGpsOnly = ElevationFilter()
        val baseTimeMs = 1_736_935_200_000L

        var imuResult: TrackPoint? = null
        var gpsOnlyResult: TrackPoint? = null

        // Feed 4 seconds of multipath GPS drift at 0.85 m/s (above GPS-only 0.4 m/s ZUPT threshold)
        // while phone sits completely still (accel variance = 0.008 (m/s^2)^2)
        for (sec in 0..3) {
            val pt = TrackPoint(
                id = sec.toLong(),
                sessionId = "zupt-imu-test",
                timestampEpochMs = baseTimeMs + sec * 1_000L,
                latitude = 48.9432 + (if (sec % 2 == 0) 0.0 else 0.000004),
                longitude = 19.5912 + (if (sec % 2 == 0) 0.0 else 0.000004),
                gpsAltitudeMeters = 1500.0,
                fusedAltitudeMeters = 1500.0,
                horizontalAccuracyMeters = 4.0f,
                speedMps = 0.85f,
                bearingDeg = 0f,
                pressureHpa = 845.0f,
                verticalSpeedMps = 0f,
                slopeDeg = 0f
            )
            imuResult = filterWithImu.process(
                rawPoint = pt,
                hasValidGpsAltitude = true,
                accelMagnitudeVarianceMps4 = 0.008f
            )
            gpsOnlyResult = filterGpsOnly.process(
                rawPoint = pt,
                hasValidGpsAltitude = true,
                accelMagnitudeVarianceMps4 = null
            )
        }

        assertNotNull(imuResult)
        assertNotNull(gpsOnlyResult)
        assertEquals(
            0f,
            imuResult!!.speedMps,
            0.01f,
            "Dead-still IMU should engage ZUPT and zero multipath 0.85 m/s speed drift"
        )
        assertTrue(
            gpsOnlyResult!!.speedMps > 0.4f,
            "GPS-only path should not clamp 0.85 m/s speed without IMU confirmation"
        )

        // Dynamic ski/walking motion immediately breaks ZUPT even at low speed
        val movingPt = TrackPoint(
            id = 4L,
            sessionId = "zupt-imu-test",
            timestampEpochMs = baseTimeMs + 4_000L,
            latitude = 48.94328,
            longitude = 19.59125,
            gpsAltitudeMeters = 1498.5,
            fusedAltitudeMeters = 1498.5,
            horizontalAccuracyMeters = 4.0f,
            speedMps = 2.8f,
            bearingDeg = 25f,
            pressureHpa = 845.15f,
            verticalSpeedMps = -0.5f,
            slopeDeg = 8f
        )
        val movingResult = filterWithImu.process(
            rawPoint = movingPt,
            hasValidGpsAltitude = true,
            accelMagnitudeVarianceMps4 = 0.65f
        )
        assertNotNull(movingResult)
        assertTrue(
            movingResult!!.speedMps > 1.0f,
            "Dynamic accelerometer variance must release ZUPT immediately"
        )
    }
}
