package app.pistelab.android.ui.tracking

import app.pistelab.android.data.sensor.GnssConstellationCounts
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GpsDiagnosticsFormatterTest {

    @Test
    fun `formatCoordinates handles all four hemispheres`() {
        assertEquals(
            "48.94321° N, 19.59124° E",
            GpsDiagnosticsFormatter.formatCoordinates(48.94321, 19.59124)
        )
        assertEquals(
            "39.64030° N, 106.37420° W",
            GpsDiagnosticsFormatter.formatCoordinates(39.6403, -106.3742)
        )
        assertEquals(
            "45.03120° S, 168.66260° E",
            GpsDiagnosticsFormatter.formatCoordinates(-45.0312, 168.6626)
        )
        assertEquals(
            "33.35000° S, 70.25000° W",
            GpsDiagnosticsFormatter.formatCoordinates(-33.35, -70.25)
        )
    }

    @Test
    fun `formatBearingWithCardinal maps angles to 8-point compass`() {
        assertEquals("0° N", GpsDiagnosticsFormatter.formatBearingWithCardinal(0f))
        assertEquals("0° N", GpsDiagnosticsFormatter.formatBearingWithCardinal(359.7f))
        assertEquals("45° NE", GpsDiagnosticsFormatter.formatBearingWithCardinal(45f))
        assertEquals("90° E", GpsDiagnosticsFormatter.formatBearingWithCardinal(90f))
        assertEquals("142° SE", GpsDiagnosticsFormatter.formatBearingWithCardinal(142f))
        assertEquals("180° S", GpsDiagnosticsFormatter.formatBearingWithCardinal(180f))
        assertEquals("225° SW", GpsDiagnosticsFormatter.formatBearingWithCardinal(225f))
        assertEquals("270° W", GpsDiagnosticsFormatter.formatBearingWithCardinal(-90f))
        assertEquals("315° NW", GpsDiagnosticsFormatter.formatBearingWithCardinal(315f))
    }

    @Test
    fun `cn0StrengthFraction clamps cleanly across range`() {
        assertEquals(0f, GpsDiagnosticsFormatter.cn0StrengthFraction(null))
        assertEquals(0f, GpsDiagnosticsFormatter.cn0StrengthFraction(Float.NaN))
        assertEquals(0f, GpsDiagnosticsFormatter.cn0StrengthFraction(10f))
        assertEquals(0.5f, GpsDiagnosticsFormatter.cn0StrengthFraction(30f), 0.001f)
        assertEquals(1f, GpsDiagnosticsFormatter.cn0StrengthFraction(50f))
    }

    @Test
    fun `formatCn0DbHz and formatPressureHpa format one decimal place`() {
        assertEquals("34.5 dB-Hz", GpsDiagnosticsFormatter.formatCn0DbHz(34.52f, Locale.US))
        assertEquals("842.3 hPa", GpsDiagnosticsFormatter.formatPressureHpa(842.31f, Locale.US))
    }

    @Test
    fun `constellation counts aggregate total used`() {
        val counts = GnssConstellationCounts(
            gps = 7,
            galileo = 6,
            glonass = 4,
            beidou = 5,
            qzss = 1
        )
        assertEquals(23, counts.totalUsed)
    }
}
