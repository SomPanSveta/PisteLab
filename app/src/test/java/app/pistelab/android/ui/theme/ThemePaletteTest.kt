package app.pistelab.android.ui.theme

import androidx.compose.ui.graphics.Color
import app.pistelab.android.domain.model.ThemeMode
import kotlin.math.pow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThemePaletteTest {

    private fun channel(v: Float): Double {
        val d = v.toDouble()
        return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(c: Color): Double =
        0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private val palettes = listOf("dark" to DarkPalette, "light" to LightPalette)

    @Test
    fun `theme mode resolves system dark light correctly`() {
        assertTrue(resolveDarkTheme(ThemeMode.DARK, systemIsDark = false))
        assertFalse(resolveDarkTheme(ThemeMode.LIGHT, systemIsDark = true))
        assertTrue(resolveDarkTheme(ThemeMode.SYSTEM, systemIsDark = true))
        assertFalse(resolveDarkTheme(ThemeMode.SYSTEM, systemIsDark = false))
    }

    @Test
    fun `settings order is system then dark then light and default is system`() {
        assertEquals(
            listOf(ThemeMode.SYSTEM, ThemeMode.DARK, ThemeMode.LIGHT),
            ThemeMode.entries.toList()
        )
        assertEquals(ThemeMode.SYSTEM, app.pistelab.android.domain.model.UserPreferences().themeMode)
    }

    @Test
    fun `primary and secondary text are readable on every surface`() {
        for ((name, p) in palettes) {
            for (surface in listOf(p.background, p.surfaceCard, p.surfaceElevated)) {
                assertTrue(contrast(p.textPrimary, surface) >= 7.0, "$name textPrimary")
                assertTrue(contrast(p.textSecondary, surface) >= 4.5, "$name textSecondary")
                assertTrue(contrast(p.textMuted, surface) >= 3.0, "$name textMuted")
            }
        }
    }

    @Test
    fun `accent colours stay visible on cards and background`() {
        for ((name, p) in palettes) {
            val accents = mapOf(
                "cyan" to p.glacierCyan,
                "green" to p.alpineGreen,
                "amber" to p.signalAmber,
                "violet" to p.queueViolet,
                "red" to p.rescueRed,
                "slate" to p.idleSlate
            )
            for ((accentName, color) in accents) {
                assertTrue(contrast(color, p.surfaceCard) >= 3.0, "$name $accentName on card")
                assertTrue(contrast(color, p.background) >= 3.0, "$name $accentName on bg")
            }
        }
    }

    @Test
    fun `content on filled accents is legible`() {
        for ((name, p) in palettes) {
            val pairs = mapOf(
                "cyan" to (p.onGlacierCyan to p.glacierCyan),
                "amber" to (p.onSignalAmber to p.signalAmber),
                "violet" to (p.onQueueViolet to p.queueViolet),
                "green" to (p.onAlpineGreen to p.alpineGreen),
                "red" to (p.onRescueRed to p.rescueRed)
            )
            for ((pairName, pair) in pairs) {
                assertTrue(contrast(pair.first, pair.second) >= 3.0, "$name on-$pairName")
            }
        }
        // Light theme must meet full AA for button labels
        val l = LightPalette
        assertTrue(contrast(l.onGlacierCyan, l.glacierCyan) >= 4.5)
        assertTrue(contrast(l.onRescueRed, l.rescueRed) >= 4.5)
    }

    @Test
    fun `dark palette keeps the original OLED values`() {
        assertEquals(Color(0xFF000000), DarkPalette.background)
        assertEquals(Color(0xFF10151E), DarkPalette.surfaceCard)
        assertEquals(Color(0xFF00E5FF), DarkPalette.glacierCyan)
        assertTrue(DarkPalette.isDark)
        assertFalse(LightPalette.isDark)
    }
}
