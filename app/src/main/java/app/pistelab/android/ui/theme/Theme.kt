package app.pistelab.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import app.pistelab.android.domain.model.DisplayFontScale

val PisteLabDarkColorScheme = darkColorScheme(
    primary = GlacierCyan,
    onPrimary = OnGlacierCyan,
    primaryContainer = GlacierCyanContainer,
    onPrimaryContainer = OnGlacierCyanContainer,
    secondary = SignalAmber,
    onSecondary = OnSignalAmber,
    secondaryContainer = SignalAmberContainer,
    onSecondaryContainer = OnSignalAmberContainer,
    tertiary = QueueViolet,
    onTertiary = OnQueueViolet,
    tertiaryContainer = QueueVioletContainer,
    onTertiaryContainer = OnQueueVioletContainer,
    background = OledBlack,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = SurfaceCard,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceElevated,
    outline = BorderSubtle,
    outlineVariant = BorderSubtle,
    error = RescueRed,
    onError = OnRescueRed,
    errorContainer = RescueRedContainer,
    onErrorContainer = OnRescueRedContainer
)

/**
 * High-contrast Winter Bento OLED Dark Theme (`#000000` background, `#10151E` cards) with instant
 * two-tier [DisplayFontScale] (`S` / `M` / `L`) telemetry scaling.
 */
@Composable
fun PisteLabTheme(
    displayFontScale: DisplayFontScale = DisplayFontScale.MEDIUM,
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

    CompositionLocalProvider(
        LocalDisplayFontScale provides displayFontScale,
        LocalResolvedDisplayScale provides resolvedScale,
        LocalTelemetryTypography provides telemetryTypography
    ) {
        MaterialTheme(
            colorScheme = PisteLabDarkColorScheme,
            typography = scaledMaterialTypography,
            content = content
        )
    }
}
