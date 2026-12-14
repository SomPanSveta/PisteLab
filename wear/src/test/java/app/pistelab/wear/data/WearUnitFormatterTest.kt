package app.pistelab.wear.data

import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WearUnitFormatterTest {

    @Test
    fun `formats metric speed, vertical, distance, and altitude accurately`() {
        assertFalse(WearUnitFormatter.isImperial(WearLiveTelemetrySnapshot.UNIT_METRIC))
        assertEquals("54", WearUnitFormatter.formatLiveSpeedValue(15.0, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
        assertEquals("72", WearUnitFormatter.formatMaxSpeedValue(20.0, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
        assertEquals("1,250", WearUnitFormatter.formatVerticalValue(1_250.0, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
        assertEquals("12.5", WearUnitFormatter.formatDistanceValue(12_500.0, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
        assertEquals("2,024", WearUnitFormatter.formatAltitudeValue(2_024.0, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
    }

    @Test
    fun `formats imperial speed, vertical, distance, and altitude accurately`() {
        assertTrue(WearUnitFormatter.isImperial(WearLiveTelemetrySnapshot.UNIT_IMPERIAL))
        // 20 m/s * 2.23694 = 44.7388 -> 45 mph
        assertEquals("45", WearUnitFormatter.formatLiveSpeedValue(20.0, WearLiveTelemetrySnapshot.UNIT_IMPERIAL, Locale.US))
        // 1000 m * 3.28084 = 3280.84 -> 3,281 ft
        assertEquals("3,281", WearUnitFormatter.formatVerticalValue(1_000.0, WearLiveTelemetrySnapshot.UNIT_IMPERIAL, Locale.US))
        // 1609.344 m = 1.0 mi
        assertEquals("1.0", WearUnitFormatter.formatDistanceValue(1_609.344, WearLiveTelemetrySnapshot.UNIT_IMPERIAL, Locale.US))
        // 2000 m * 3.28084 = 6561.68 -> 6,562 ft
        assertEquals("6,562", WearUnitFormatter.formatAltitudeValue(2_000.0, WearLiveTelemetrySnapshot.UNIT_IMPERIAL, Locale.US))
    }

    @Test
    fun `sanitizes negative and non-finite inputs safely`() {
        assertEquals("0", WearUnitFormatter.formatLiveSpeedValue(Double.NaN, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
        assertEquals("0", WearUnitFormatter.formatLiveSpeedValue(-5.0, WearLiveTelemetrySnapshot.UNIT_IMPERIAL, Locale.US))
        assertEquals("0", WearUnitFormatter.formatVerticalValue(Double.POSITIVE_INFINITY, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
        assertEquals("0.0", WearUnitFormatter.formatDistanceValue(-200.0, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
        assertEquals("-10", WearUnitFormatter.formatAltitudeValue(-10.0, WearLiveTelemetrySnapshot.UNIT_METRIC, Locale.US))
    }

    @Test
    fun `formats elapsed standalone recording duration cleanly`() {
        assertEquals("00:00", WearUnitFormatter.formatElapsedDuration(-500L))
        assertEquals("00:45", WearUnitFormatter.formatElapsedDuration(45_000L))
        assertEquals("12:09", WearUnitFormatter.formatElapsedDuration(729_000L))
        assertEquals("1:05:03", WearUnitFormatter.formatElapsedDuration(3_903_000L))
    }
}
