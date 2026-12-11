package app.pistelab.android.ui.map

import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-Kotlin 4-stop color interpolator for PisteLab's ski-run speed gradient:
 * - `0.00` -> `#00E5FF` (GlacierCyan – slow / traverse)
 * - `0.35` -> `#22E58A` (AlpineGreen – cruising)
 * - `0.70` -> `#FFB300` (SignalAmber – fast)
 * - `1.00` -> `#FF2E54` (Peak Red – top speed)
 */
object SpeedColorInterpolator {

    private data class RgbStop(
        val position: Float,
        val r: Int,
        val g: Int,
        val b: Int
    )

    private val STOPS = listOf(
        RgbStop(0.00f, 0x00, 0xE5, 0xFF),
        RgbStop(0.35f, 0x22, 0xE5, 0x8A),
        RgbStop(0.70f, 0xFF, 0xB3, 0x00),
        RgbStop(1.00f, 0xFF, 0x2E, 0x54)
    )

    private const val MIN_REFERENCE_PEAK_MPS = 12.0f

    fun colorHexForSpeed(
        speedMps: Float,
        referencePeakSpeedMps: Float
    ): String {
        val denom = max(referencePeakSpeedMps, MIN_REFERENCE_PEAK_MPS)
        val fraction = (speedMps / denom).coerceIn(0f, 1f)
        return colorHexForFraction(fraction)
    }

    fun colorHexForFraction(fraction: Float): String {
        val clamped = fraction.coerceIn(0f, 1f)
        var lower = STOPS.first()
        var upper = STOPS.last()

        for (i in 0 until STOPS.size - 1) {
            val s0 = STOPS[i]
            val s1 = STOPS[i + 1]
            if (clamped in s0.position..s1.position) {
                lower = s0
                upper = s1
                break
            }
        }

        val span = (upper.position - lower.position).coerceAtLeast(1e-5f)
        val localT = ((clamped - lower.position) / span).coerceIn(0f, 1f)

        val r = lerpChannel(lower.r, upper.r, localT)
        val g = lerpChannel(lower.g, upper.g, localT)
        val b = lerpChannel(lower.b, upper.b, localT)

        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    private fun lerpChannel(c0: Int, c1: Int, t: Float): Int =
        (c0 + (c1 - c0) * t).roundToInt().coerceIn(0, 255)
}
