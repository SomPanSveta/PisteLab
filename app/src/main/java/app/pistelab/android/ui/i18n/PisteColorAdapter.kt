package app.pistelab.android.ui.i18n

import androidx.compose.ui.graphics.Color

/**
 * "Black" piste colours are near-white (`#E5E7EB` / `#F9FAFB`) so they stay visible on OLED black.
 * On the light theme they would vanish, so they swap to the dark map variant.
 */
fun adaptPisteColorForSurface(color: Color, isDarkTheme: Boolean): Color {
    if (isDarkTheme) return color
    return if (
        color == PisteDifficultyMapper.PisteBlackOledChart ||
        color == PisteDifficultyMapper.PisteBlackOledStroke
    ) {
        PisteDifficultyMapper.PisteBlackLightMap
    } else {
        color
    }
}
