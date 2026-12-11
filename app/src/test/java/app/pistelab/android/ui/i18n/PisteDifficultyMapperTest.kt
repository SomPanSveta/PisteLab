package app.pistelab.android.ui.i18n

import androidx.compose.ui.graphics.Color
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class PisteDifficultyMapperTest {

    @Test
    fun `resolves AUTO_BY_GPS scheme across Europe, North America, Oceania, and Japan`() {
        // Jasna, Low Tatras, Slovakia
        assertEquals(
            ResolvedPisteColorScheme.EUROPE,
            PisteDifficultyMapper.resolveColorScheme(
                preference = PisteColorScheme.AUTO_BY_GPS,
                latitude = 48.9714,
                longitude = 19.5806
            )
        )
        // Vail, Colorado, USA
        assertEquals(
            ResolvedPisteColorScheme.NORTH_AMERICA,
            PisteDifficultyMapper.resolveColorScheme(
                preference = PisteColorScheme.AUTO_BY_GPS,
                latitude = 39.6403,
                longitude = -106.3742
            )
        )
        // Queenstown / Remarkables, New Zealand
        assertEquals(
            ResolvedPisteColorScheme.NORTH_AMERICA,
            PisteDifficultyMapper.resolveColorScheme(
                preference = PisteColorScheme.AUTO_BY_GPS,
                latitude = -45.0550,
                longitude = 168.8150
            )
        )
        // Niseko, Hokkaido, Japan
        assertEquals(
            ResolvedPisteColorScheme.JAPAN,
            PisteDifficultyMapper.resolveColorScheme(
                preference = PisteColorScheme.AUTO_BY_GPS,
                latitude = 42.8628,
                longitude = 140.6874
            )
        )
    }

    @Test
    fun `maps intermediate difficulty to red circle in Europe, blue square in US, and red square in Japan`() {
        val eu = PisteDifficultyMapper.map(
            rawOsmTag = "intermediate",
            schemePreference = PisteColorScheme.EUROPE
        )
        assertEquals(PisteDifficultyMapper.PisteRed, eu.fillColor)
        assertEquals(PisteMarkerShape.CIRCLE, eu.shape)

        val us = PisteDifficultyMapper.map(
            rawOsmTag = "intermediate",
            schemePreference = PisteColorScheme.NORTH_AMERICA
        )
        assertEquals(PisteDifficultyMapper.PisteBlue, us.fillColor)
        assertEquals(PisteMarkerShape.SQUARE, us.shape)

        val jp = PisteDifficultyMapper.map(
            rawOsmTag = "intermediate",
            schemePreference = PisteColorScheme.JAPAN
        )
        assertEquals(PisteDifficultyMapper.PisteRed, jp.fillColor)
        assertEquals(PisteMarkerShape.SQUARE, jp.shape)
    }

    @Test
    fun `ensures black pistes never render as invisible pure black on OLED dark background`() {
        val oledBackground = Color(0xFF000000)

        val advancedEu = PisteDifficultyMapper.map(
            rawOsmTag = "advanced",
            schemePreference = PisteColorScheme.EUROPE
        )
        assertNotEquals(oledBackground, advancedEu.fillColor)
        assertNotNull(advancedEu.strokeColor)
        assertEquals(PisteDifficultyMapper.PisteBlackOledStroke, advancedEu.strokeColor)
        assertEquals(PisteMarkerShape.DIAMOND, advancedEu.shape)

        val expertUs = PisteDifficultyMapper.map(
            rawOsmTag = "expert",
            schemePreference = PisteColorScheme.NORTH_AMERICA
        )
        assertNotEquals(oledBackground, expertUs.fillColor)
        assertEquals(PisteMarkerShape.DOUBLE_DIAMOND, expertUs.shape)
    }
}
