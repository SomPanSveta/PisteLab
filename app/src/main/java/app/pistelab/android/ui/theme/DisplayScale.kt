package app.pistelab.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.pistelab.android.domain.model.DisplayFontScale

private const val TABULAR_NUMERALS = "tnum"

@Immutable
data class ResolvedDisplayScale(
    val scale: DisplayFontScale,
    val systemFontScale: Float,
    val rawTelemetryMultiplier: Float,
    val rawLabelMultiplier: Float,
    val rawChromeMultiplier: Float,
    val effectiveTelemetryFactor: Float,
    val effectiveLabelFactor: Float,
    val effectiveChromeFactor: Float,
    val spTelemetryMultiplier: Float,
    val spLabelMultiplier: Float,
    val spChromeMultiplier: Float
)

/**
 * Pure two-tier font scale resolver combining user-selected [DisplayFontScale] (`S` / `M` / `L`)
 * with Android's system accessibility `fontScale` while enforcing strict upper bounds so large
 * fonts never break Bento KPI grids or glove controls.
 */
object DisplayScaleCalculator {

    const val MAX_EFFECTIVE_TELEMETRY_SCALE = 1.45f
    const val MAX_EFFECTIVE_LABEL_SCALE = 1.30f
    const val MAX_EFFECTIVE_CHROME_SCALE = 1.15f
    private const val MIN_SAFE_SYSTEM_FONT_SCALE = 0.85f
    private const val REFLOW_TO_TWO_COLUMNS_THRESHOLD = 1.22f

    fun rawMultipliers(scale: DisplayFontScale): Triple<Float, Float, Float> = when (scale) {
        DisplayFontScale.SMALL -> Triple(0.85f, 0.90f, 1.00f)
        DisplayFontScale.MEDIUM -> Triple(1.00f, 1.00f, 1.00f)
        DisplayFontScale.LARGE -> Triple(1.30f, 1.15f, 1.05f)
    }

    fun resolve(
        scale: DisplayFontScale,
        systemFontScale: Float = 1.0f
    ): ResolvedDisplayScale {
        val safeSystem = systemFontScale
            .takeIf { it.isFinite() && it > 0f }
            ?.coerceAtLeast(MIN_SAFE_SYSTEM_FONT_SCALE)
            ?: 1.0f

        val (rawTelemetry, rawLabel, rawChrome) = rawMultipliers(scale)

        val effectiveTelemetry = (rawTelemetry * safeSystem)
            .coerceAtMost(MAX_EFFECTIVE_TELEMETRY_SCALE)
        val effectiveLabel = (rawLabel * safeSystem)
            .coerceAtMost(MAX_EFFECTIVE_LABEL_SCALE)
        val effectiveChrome = (rawChrome * safeSystem)
            .coerceAtMost(MAX_EFFECTIVE_CHROME_SCALE)

        return ResolvedDisplayScale(
            scale = scale,
            systemFontScale = safeSystem,
            rawTelemetryMultiplier = rawTelemetry,
            rawLabelMultiplier = rawLabel,
            rawChromeMultiplier = rawChrome,
            effectiveTelemetryFactor = effectiveTelemetry,
            effectiveLabelFactor = effectiveLabel,
            effectiveChromeFactor = effectiveChrome,
            spTelemetryMultiplier = effectiveTelemetry / safeSystem,
            spLabelMultiplier = effectiveLabel / safeSystem,
            spChromeMultiplier = effectiveChrome / safeSystem
        )
    }

    /**
     * Reflows 3-column KPI rows into spacious 2-column (2+1 / 1+2) rows whenever `LARGE` is active
     * or combined system + display telemetry scale exceeds `1.22x`.
     */
    fun adaptiveKpiColumns(
        scale: DisplayFontScale,
        systemFontScale: Float = 1.0f,
        preferredColumns: Int = 3
    ): Int {
        if (preferredColumns <= 2) return preferredColumns
        val resolved = resolve(scale = scale, systemFontScale = systemFontScale)
        return if (scale == DisplayFontScale.LARGE ||
            resolved.effectiveTelemetryFactor >= REFLOW_TO_TWO_COLUMNS_THRESHOLD
        ) {
            2
        } else {
            preferredColumns
        }
    }
}

@Immutable
data class TelemetryTypography(
    val heroLiveSpeed: TextStyle,
    val heroLiveUnit: TextStyle,
    val heroKpiValue: TextStyle,
    val bentoKpiValue: TextStyle,
    val secondaryKpiValue: TextStyle,
    val kpiUnit: TextStyle,
    val kpiLabel: TextStyle,
    val floatingPillSpeed: TextStyle
)

fun buildTelemetryTypography(resolved: ResolvedDisplayScale): TelemetryTypography {
    val tMult = resolved.spTelemetryMultiplier
    val lMult = resolved.spLabelMultiplier

    return TelemetryTypography(
        heroLiveSpeed = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 72.sp.scaled(tMult),
            lineHeight = 76.sp.scaled(tMult),
            letterSpacing = (-1.5).sp,
            fontFeatureSettings = TABULAR_NUMERALS
        ),
        heroLiveUnit = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp.scaled(lMult),
            lineHeight = 22.sp.scaled(lMult),
            fontFeatureSettings = TABULAR_NUMERALS
        ),
        heroKpiValue = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 27.sp.scaled(tMult),
            lineHeight = 32.sp.scaled(tMult),
            letterSpacing = (-0.5).sp,
            fontFeatureSettings = TABULAR_NUMERALS
        ),
        bentoKpiValue = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp.scaled(tMult),
            lineHeight = 27.sp.scaled(tMult),
            letterSpacing = (-0.3).sp,
            fontFeatureSettings = TABULAR_NUMERALS
        ),
        secondaryKpiValue = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp.scaled(tMult),
            lineHeight = 20.sp.scaled(tMult),
            fontFeatureSettings = TABULAR_NUMERALS
        ),
        kpiUnit = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp.scaled(lMult),
            lineHeight = 16.sp.scaled(lMult),
            fontFeatureSettings = TABULAR_NUMERALS
        ),
        kpiLabel = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp.scaled(lMult),
            lineHeight = 15.sp.scaled(lMult),
            letterSpacing = 0.4.sp
        ),
        floatingPillSpeed = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp.scaled(tMult),
            lineHeight = 22.sp.scaled(tMult),
            fontFeatureSettings = TABULAR_NUMERALS
        )
    )
}

fun buildScaledMaterialTypography(
    base: Typography,
    resolved: ResolvedDisplayScale
): Typography {
    val tMult = resolved.spTelemetryMultiplier
    val lMult = resolved.spLabelMultiplier
    val cMult = resolved.spChromeMultiplier

    return base.copy(
        displayLarge = base.displayLarge.scaledBy(tMult),
        displayMedium = base.displayMedium.scaledBy(tMult),
        headlineMedium = base.headlineMedium.scaledBy(tMult),
        headlineSmall = base.headlineSmall.scaledBy(tMult, ensureTabular = true),
        titleLarge = base.titleLarge.scaledBy(lMult),
        titleMedium = base.titleMedium.scaledBy(lMult),
        titleSmall = base.titleSmall.scaledBy(lMult),
        bodyLarge = base.bodyLarge.scaledBy(lMult),
        bodyMedium = base.bodyMedium.scaledBy(lMult),
        bodySmall = base.bodySmall.scaledBy(lMult),
        labelLarge = base.labelLarge.scaledBy(cMult),
        labelMedium = base.labelMedium.scaledBy(cMult),
        labelSmall = base.labelSmall.scaledBy(cMult)
    )
}

private fun TextUnit.scaled(multiplier: Float): TextUnit = (value * multiplier).sp

private fun TextStyle.scaledBy(
    multiplier: Float,
    ensureTabular: Boolean = false
): TextStyle = copy(
    fontSize = if (fontSize != TextUnit.Unspecified) fontSize.scaled(multiplier) else fontSize,
    lineHeight = if (lineHeight != TextUnit.Unspecified) lineHeight.scaled(multiplier) else lineHeight,
    fontFeatureSettings = if (ensureTabular && fontFeatureSettings == null) {
        TABULAR_NUMERALS
    } else {
        fontFeatureSettings
    }
)

val LocalDisplayFontScale = staticCompositionLocalOf { DisplayFontScale.MEDIUM }

val LocalResolvedDisplayScale = staticCompositionLocalOf {
    DisplayScaleCalculator.resolve(DisplayFontScale.MEDIUM, 1.0f)
}

val LocalTelemetryTypography = staticCompositionLocalOf {
    buildTelemetryTypography(DisplayScaleCalculator.resolve(DisplayFontScale.MEDIUM, 1.0f))
}

@Composable
fun rememberAdaptiveKpiColumns(preferredColumns: Int = 3): Int {
    val scale = LocalDisplayFontScale.current
    val systemFontScale = LocalDensity.current.fontScale
    return remember(scale, systemFontScale, preferredColumns) {
        DisplayScaleCalculator.adaptiveKpiColumns(
            scale = scale,
            systemFontScale = systemFontScale,
            preferredColumns = preferredColumns
        )
    }
}

@Composable
fun ProvideDisplayFontScale(
    displayFontScale: DisplayFontScale,
    content: @Composable () -> Unit
) {
    val systemFontScale = LocalDensity.current.fontScale
    val resolved = remember(displayFontScale, systemFontScale) {
        DisplayScaleCalculator.resolve(
            scale = displayFontScale,
            systemFontScale = systemFontScale
        )
    }
    val telemetryTypography = remember(resolved) { buildTelemetryTypography(resolved) }

    CompositionLocalProvider(
        LocalDisplayFontScale provides displayFontScale,
        LocalResolvedDisplayScale provides resolved,
        LocalTelemetryTypography provides telemetryTypography,
        content = content
    )
}
