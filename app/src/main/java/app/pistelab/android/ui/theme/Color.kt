package app.pistelab.android.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic PisteLab colour palette. Every themed token exists twice: the original high-contrast
 * OLED dark values and a "snow" light variant whose accents are darkened so they keep readable
 * contrast on white / light-grey surfaces in bright sun.
 */
data class PisteLabPalette(
    val isDark: Boolean,
    val background: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val borderSubtle: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val glacierCyan: Color,
    val onGlacierCyan: Color,
    val glacierCyanContainer: Color,
    val onGlacierCyanContainer: Color,
    val signalAmber: Color,
    val onSignalAmber: Color,
    val signalAmberContainer: Color,
    val onSignalAmberContainer: Color,
    val queueViolet: Color,
    val onQueueViolet: Color,
    val queueVioletContainer: Color,
    val onQueueVioletContainer: Color,
    val idleSlate: Color,
    val alpineGreen: Color,
    val onAlpineGreen: Color,
    val rescueRed: Color,
    val onRescueRed: Color,
    val rescueRedContainer: Color,
    val onRescueRedContainer: Color
)

/** A. Modern Bento OLED palette (pure `#000000` background, `#10151E` cards). */
val DarkPalette = PisteLabPalette(
    isDark = true,
    background = Color(0xFF000000),
    surfaceCard = Color(0xFF10151E),
    surfaceElevated = Color(0xFF171E2B),
    borderSubtle = Color(0xFF1C2430),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA3B0C2),
    textMuted = Color(0xFF64748B),
    glacierCyan = Color(0xFF00E5FF),
    onGlacierCyan = Color(0xFF00141A),
    glacierCyanContainer = Color(0xFF003640),
    onGlacierCyanContainer = Color(0xFF9DF0FF),
    signalAmber = Color(0xFFFFB300),
    onSignalAmber = Color(0xFF1A1100),
    signalAmberContainer = Color(0xFF332400),
    onSignalAmberContainer = Color(0xFFFFE08A),
    queueViolet = Color(0xFFC084FC),
    onQueueViolet = Color(0xFF1A0826),
    queueVioletContainer = Color(0xFF2E1042),
    onQueueVioletContainer = Color(0xFFF3E8FF),
    idleSlate = Color(0xFF8E98A8),
    alpineGreen = Color(0xFF22E58A),
    onAlpineGreen = Color(0xFF001A0D),
    rescueRed = Color(0xFFFF2D2D),
    onRescueRed = Color(0xFFFFFFFF),
    rescueRedContainer = Color(0xFF450A0A),
    onRescueRedContainer = Color(0xFFFFD6D6)
)

/** Light "snow" palette: cool white surfaces with darkened accents for sunlight readability. */
val LightPalette = PisteLabPalette(
    isDark = false,
    background = Color(0xFFF3F6FA),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE8EEF5),
    borderSubtle = Color(0xFFD3DCE8),
    textPrimary = Color(0xFF0B1220),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    glacierCyan = Color(0xFF007A8C),
    onGlacierCyan = Color(0xFFFFFFFF),
    glacierCyanContainer = Color(0xFFCFF4FA),
    onGlacierCyanContainer = Color(0xFF00323B),
    signalAmber = Color(0xFFA85F00),
    onSignalAmber = Color(0xFFFFFFFF),
    signalAmberContainer = Color(0xFFFFEBC2),
    onSignalAmberContainer = Color(0xFF4A2900),
    queueViolet = Color(0xFF7C3AED),
    onQueueViolet = Color(0xFFFFFFFF),
    queueVioletContainer = Color(0xFFEDE3FF),
    onQueueVioletContainer = Color(0xFF2E1065),
    idleSlate = Color(0xFF5B6678),
    alpineGreen = Color(0xFF0B7A45),
    onAlpineGreen = Color(0xFFFFFFFF),
    rescueRed = Color(0xFFC81E1E),
    onRescueRed = Color(0xFFFFFFFF),
    rescueRedContainer = Color(0xFFFFDAD6),
    onRescueRedContainer = Color(0xFF5C0A0A)
)

val LocalPisteLabPalette = staticCompositionLocalOf { DarkPalette }

// Themed tokens: read from the active palette so existing call sites switch automatically.
val OledBlack: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.background
val SurfaceCard: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.surfaceCard
val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.surfaceElevated
val BorderSubtle: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.borderSubtle

val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.textPrimary
val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.textSecondary
val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.textMuted

val GlacierCyan: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.glacierCyan
val OnGlacierCyan: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onGlacierCyan
val GlacierCyanContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.glacierCyanContainer
val OnGlacierCyanContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onGlacierCyanContainer

val SignalAmber: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.signalAmber
val OnSignalAmber: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onSignalAmber
val SignalAmberContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.signalAmberContainer
val OnSignalAmberContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onSignalAmberContainer

val QueueViolet: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.queueViolet
val OnQueueViolet: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onQueueViolet
val QueueVioletContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.queueVioletContainer
val OnQueueVioletContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onQueueVioletContainer

val IdleSlate: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.idleSlate
val AlpineGreen: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.alpineGreen
val OnAlpineGreen: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onAlpineGreen

val RescueRed: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.rescueRed
val OnRescueRed: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onRescueRed
val RescueRedContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.rescueRedContainer
val OnRescueRedContainer: Color @Composable @ReadOnlyComposable get() = LocalPisteLabPalette.current.onRescueRedContainer

// C. MapLibre speed gradient & lift polyline tokens (fixed: they are drawn on map imagery)
val SpeedGradientSlow = Color(0xFF00E5FF)      // #00E5FF (slow / traverse)
val SpeedGradientMedium = Color(0xFF22E58A)    // #22E58A (cruising)
val SpeedGradientFast = Color(0xFFFFB300)      // #FFB300 (fast)
val SpeedGradientPeak = Color(0xFFFF2E54)      // #FF2E54 (peak speed)

val MapLiftLine = Color(0xFFFFB300)            // High-contrast dashed lift line (#FFB300)
const val MAP_LIFT_LINE_ALPHA = 0.90f
