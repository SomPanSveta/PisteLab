package app.pistelab.android.ui.theme

import androidx.compose.ui.graphics.Color

// A. Modern Bento OLED Surfaces, Hairlines, and Typography (High-Contrast Winter Sport UI)
val OledBlack = Color(0xFF000000)
val SurfaceCard = Color(0xFF10151E)           // Clean Bento section surface on pure #000000 OLED
val SurfaceElevated = Color(0xFF171E2B)       // Sheets, dialogs, active controls
val BorderSubtle = Color(0xFF1C2430)          // Ultra-subtle Bento outline & inner hairline divider

val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFA3B0C2)
val TextMuted = Color(0xFF64748B)

// B. Semantic Sport Telemetry & State Colors (Apple Fitness / Slopes / WHOOP inspired)
val GlacierCyan = Color(0xFF00E5FF)           // Speed / Skiing / Primary action
val OnGlacierCyan = Color(0xFF00141A)         // High-contrast 12.8:1 dark ink on GlacierCyan
val GlacierCyanContainer = Color(0xFF003640)
val OnGlacierCyanContainer = Color(0xFF9DF0FF)

val SignalAmber = Color(0xFFFFB300)           // Runs / Lift / Ascent / Weak GPS warning
val OnSignalAmber = Color(0xFF1A1100)
val SignalAmberContainer = Color(0xFF332400)
val OnSignalAmberContainer = Color(0xFFFFE08A)

val QueueViolet = Color(0xFFC084FC)           // Queue (lift line waiting)
val OnQueueViolet = Color(0xFF1A0826)
val QueueVioletContainer = Color(0xFF2E1042)
val OnQueueVioletContainer = Color(0xFFF3E8FF)

val IdleSlate = Color(0xFF8E98A8)             // Break / Paused session
val AlpineGreen = Color(0xFF22E58A)           // Vertical drop / Altitude / Skinning / Strong GPS / Ghost (+)
val OnAlpineGreen = Color(0xFF001A0D)         // High-contrast dark ink on AlpineGreen

val RescueRed = Color(0xFFFF2D2D)             // SOS / Mountain Rescue / Long-Press Stop / Ghost (-)
val OnRescueRed = Color(0xFFFFFFFF)
val RescueRedContainer = Color(0xFF450A0A)
val OnRescueRedContainer = Color(0xFFFFD6D6)

// C. MapLibre speed gradient & lift polyline tokens
val SpeedGradientSlow = GlacierCyan           // #00E5FF (slow / traverse)
val SpeedGradientMedium = AlpineGreen         // #22E58A (cruising)
val SpeedGradientFast = SignalAmber           // #FFB300 (fast)
val SpeedGradientPeak = Color(0xFFFF2E54)     // #FF2E54 (peak speed)

val MapLiftLine = SignalAmber                 // High-contrast dashed lift line (#FFB300)
const val MAP_LIFT_LINE_ALPHA = 0.90f
