package app.pistelab.android.ui.tracking

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure formatting utilities for the GPS & Signal diagnostics sheet.
 */
object GpsDiagnosticsFormatter {

    private val CARDINAL_DIRECTIONS = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    fun formatCoordinates(latitude: Double, longitude: Double): String {
        val latDir = if (latitude >= 0.0) "N" else "S"
        val lonDir = if (longitude >= 0.0) "E" else "W"
        return String.format(
            Locale.US,
            "%.5f° %s, %.5f° %s",
            abs(latitude),
            latDir,
            abs(longitude),
            lonDir
        )
    }

    fun formatBearingWithCardinal(bearingDeg: Float): String {
        val normalized = ((bearingDeg % 360f) + 360f) % 360f
        val index = ((normalized + 22.5f) / 45f).toInt() % CARDINAL_DIRECTIONS.size
        return String.format(
            Locale.US,
            "%d° %s",
            normalized.roundToInt() % 360,
            CARDINAL_DIRECTIONS[index]
        )
    }

    fun formatCn0DbHz(cn0DbHz: Float, locale: Locale = Locale.getDefault()): String {
        return String.format(locale, "%.1f dB-Hz", cn0DbHz)
    }

    fun formatPressureHpa(pressureHpa: Float, locale: Locale = Locale.getDefault()): String {
        return String.format(locale, "%.1f hPa", pressureHpa)
    }

    /**
     * Normalizes C/N0 signal density (typical GNSS range 15..45 dB-Hz) to a 0..1 progress fraction.
     */
    fun cn0StrengthFraction(cn0DbHz: Float?): Float {
        if (cn0DbHz == null || !cn0DbHz.isFinite()) return 0f
        return ((cn0DbHz - 15f) / 30f).coerceIn(0f, 1f)
    }
}
