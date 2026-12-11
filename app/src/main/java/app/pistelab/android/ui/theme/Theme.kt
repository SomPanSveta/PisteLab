package app.pistelab.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.domain.model.ThemeMode

/** Maps a [PisteLabPalette] onto the Material 3 colour roles. */
fun paletteToColorScheme(p: PisteLabPalette): ColorScheme {
    return if (p.isDark) {
        darkColorScheme(
            primary = p.glacierCyan,
            onPrimary = p.onGlacierCyan,
            primaryContainer = p.glacierCyanContainer,
            onPrimaryContainer = p.onGlacierCyanContainer,
            secondary = p.signalAmber,
            onSecondary = p.onSignalAmber,
            secondaryContainer = p.signalAmberContainer,
            onSecondaryContainer = p.onSignalAmberContainer,
            tertiary = p.queueViolet,
            onTertiary = p.onQueueViolet,
            tertiaryContainer = p.queueVioletContainer,
            onTertiaryContainer = p.onQueueVioletContainer,
            background = p.background,
            onBackground = p.textPrimary,
            surface = p.surfaceCard,
            onSurface = p.textPrimary,
            surfaceVariant = p.surfaceElevated,
            onSurfaceVariant = p.textSecondary,
            surfaceContainerLowest = p.background,
            surfaceContainerLow = p.surfaceCard,
            surfaceContainer = p.surfaceCard,
            surfaceContainerHigh = p.surfaceElevated,
            surfaceContainerHighest = p.surfaceElevated,
            outline = p.borderSubtle,
            outlineVariant = p.borderSubtle,
            error = p.rescueRed,
            onError = p.onRescueRed,
            errorContainer = p.rescueRedContainer,
            onErrorContainer = p.onRescueRedContainer
        )
    } else {
        lightColorScheme(
            primary = p.glacierCyan,
            onPrimary = p.onGlacierCyan,
            primaryContainer = p.glacierCyanContainer,
            onPrimaryContainer = p.onGlacierCyanContainer,
            secondary = p.signalAmber,
            onSecondary = p.onSignalAmber,
            secondaryContainer = p.signalAmberContainer,
            onSecondaryContainer = p.onSignalAmberContainer,
            tertiary = p.queueViolet,
            onTertiary = p.onQueueViolet,
            tertiaryContainer = p.queueVioletContainer,
            onTertiaryContainer = p.onQueueVioletContainer,
            background = p.background,
            onBackground = p.textPrimary,
            surface = p.surfaceCard,
            onSurface = p.textPrimary,
            surfaceVariant = p.surfaceElevated,
            onSurfaceVariant = p.textSecondary,
            surfaceContainerLowest = p.background,
            surfaceContainerLow = p.surfaceCard,
            surfaceContainer = p.surfaceCard,
            surfaceContainerHigh = p.surfaceElevated,
            surfaceContainerHighest = p.surfaceElevated,
            outline = p.borderSubtle,
            outlineVariant = p.borderSubtle,
            error = p.rescueRed,
            onError = p.onRescueRed,
            errorContainer = p.rescueRedContainer,
            onErrorContainer = p.onRescueRedContainer
        )
    }
}

/** Pure resolution of the effective dark/light flag (unit-testable). */
fun resolveDarkTheme(mode: ThemeMode, systemIsDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemIsDark
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

@Composable
fun rememberIsDarkTheme(mode: ThemeMode): Boolean =
    resolveDarkTheme(mode = mode, systemIsDark = isSystemInDarkTheme())

/**
 * Keeps an overlay (e.g. controls floating over map imagery) permanently dark regardless of the
 * app theme, so white-on-translucent-black overlays stay legible on any map style.
 */
@Composable
fun ForceDarkPalette(content: @Composable () -> Unit) {
    val scheme = remember { paletteToColorScheme(DarkPalette) }
    CompositionLocalProvider(LocalPisteLabPalette provides DarkPalette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MaterialTheme.typography,
            content = content
        )
    }
}

/**
 * Winter Bento theme with an OLED dark mode (`#000000` background, `#10151E` cards) and a snow
 * light mode, chosen by [themeMode], plus instant two-tier [DisplayFontScale] telemetry scaling.
 */
@Composable
fun PisteLabTheme(
    displayFontScale: DisplayFontScale = DisplayFontScale.MEDIUM,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemFontScale = LocalDensity.current.fontScale
    val resolvedScale = remember(displayFontScale, systemFontScale) {
        DisplayScaleCalculator.resolve(
            scale = displayFontScale,
            systemFontScale = systemFontScale
        )
    }
    val scaledMaterialTypography = remember(resolvedScale) {
        buildScaledMaterialTypography(PisteLabTypography, resolvedScale)
    }
    val telemetryTypography = remember(resolvedScale) {
        buildTelemetryTypography(resolvedScale)
    }

    val darkTheme = rememberIsDarkTheme(themeMode)
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colorScheme = remember(palette) { paletteToColorScheme(palette) }

    CompositionLocalProvider(
        LocalPisteLabPalette provides palette,
        LocalDisplayFontScale provides displayFontScale,
        LocalResolvedDisplayScale provides resolvedScale,
        LocalTelemetryTypography provides telemetryTypography
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = scaledMaterialTypography,
            content = content
        )
    }
}
