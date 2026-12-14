package app.pistelab.android.ui.i18n

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.FilterHdr
import androidx.compose.material.icons.outlined.NordicWalking
import androidx.compose.material.icons.outlined.Snowboarding
import androidx.compose.material.icons.outlined.Snowshoeing
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import app.pistelab.android.R
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.GearCategory
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.theme.LocalPisteLabPalette

/**
 * Centralized visual and i18n presentation mapper for all 6 winter disciplines ([SkiMode]) and
 * [GearCategory] labels.
 */
object SkiModeUiMapper {

    private val TelemarkDarkAccent = Color(0xFFFF7A45)
    private val TelemarkDarkOnAccent = Color(0xFF1A0900)
    private val TelemarkLightAccent = Color(0xFFC2410C)

    private val SnowshoeDarkAccent = Color(0xFF60A5FA)
    private val SnowshoeDarkOnAccent = Color(0xFF06162B)
    private val SnowshoeLightAccent = Color(0xFF1D4ED8)

    @StringRes
    fun labelResId(mode: SkiMode): Int = when (mode) {
        SkiMode.ALPINE -> R.string.ski_mode_alpine
        SkiMode.SNOWBOARD -> R.string.ski_mode_snowboard
        SkiMode.TELEMARK -> R.string.ski_mode_telemark
        SkiMode.SKITOUR -> R.string.ski_mode_skitour
        SkiMode.CROSS_COUNTRY -> R.string.ski_mode_cross_country
        SkiMode.SNOWSHOE -> R.string.ski_mode_snowshoe
    }

    fun labelFor(mode: SkiMode): UiText = UiText.StringResource(labelResId(mode))

    fun iconFor(mode: SkiMode): ImageVector = when (mode) {
        SkiMode.ALPINE -> Icons.Outlined.DownhillSkiing
        SkiMode.SNOWBOARD -> Icons.Outlined.Snowboarding
        SkiMode.TELEMARK -> Icons.Outlined.FilterHdr
        SkiMode.SKITOUR -> Icons.Outlined.Terrain
        SkiMode.CROSS_COUNTRY -> Icons.Outlined.NordicWalking
        SkiMode.SNOWSHOE -> Icons.Outlined.Snowshoeing
    }

    @Composable
    @ReadOnlyComposable
    fun accentColorFor(mode: SkiMode): Color {
        val palette = LocalPisteLabPalette.current
        return when (mode) {
            SkiMode.ALPINE -> palette.glacierCyan
            SkiMode.SNOWBOARD -> palette.queueViolet
            SkiMode.TELEMARK -> if (palette.isDark) TelemarkDarkAccent else TelemarkLightAccent
            SkiMode.SKITOUR -> palette.alpineGreen
            SkiMode.CROSS_COUNTRY -> palette.signalAmber
            SkiMode.SNOWSHOE -> if (palette.isDark) SnowshoeDarkAccent else SnowshoeLightAccent
        }
    }

    @Composable
    @ReadOnlyComposable
    fun onAccentColorFor(mode: SkiMode): Color {
        val palette = LocalPisteLabPalette.current
        return when (mode) {
            SkiMode.ALPINE -> palette.onGlacierCyan
            SkiMode.SNOWBOARD -> palette.onQueueViolet
            SkiMode.TELEMARK -> if (palette.isDark) TelemarkDarkOnAccent else Color.White
            SkiMode.SKITOUR -> palette.onAlpineGreen
            SkiMode.CROSS_COUNTRY -> palette.onSignalAmber
            SkiMode.SNOWSHOE -> if (palette.isDark) SnowshoeDarkOnAccent else Color.White
        }
    }

    /** High-contrast ARGB accent for dark-canvas share cards (1080x1920 & 1080x1080). */
    fun cardAccentArgb(mode: SkiMode): Int = when (mode) {
        SkiMode.ALPINE -> 0xFF00E5FF.toInt()
        SkiMode.SNOWBOARD -> 0xFFC084FC.toInt()
        SkiMode.TELEMARK -> 0xFFFF7A45.toInt()
        SkiMode.SKITOUR -> 0xFF22E58A.toInt()
        SkiMode.CROSS_COUNTRY -> 0xFFFFB300.toInt()
        SkiMode.SNOWSHOE -> 0xFF60A5FA.toInt()
    }

    @StringRes
    fun activeStateBadgeResId(mode: SkiMode, state: ActivityState): Int = when (state) {
        ActivityState.SKIING -> when (mode) {
            SkiMode.SNOWBOARD -> R.string.discipline_state_riding
            SkiMode.CROSS_COUNTRY -> R.string.discipline_state_nordic
            SkiMode.SNOWSHOE -> R.string.discipline_state_snowshoeing
            SkiMode.ALPINE, SkiMode.TELEMARK, SkiMode.SKITOUR -> R.string.state_badge_skiing
        }
        ActivityState.SKINNING -> if (mode.isContinuousEndurance) {
            R.string.discipline_state_climbing
        } else {
            R.string.state_badge_skinning
        }
        ActivityState.LIFT -> R.string.state_badge_lift
        ActivityState.QUEUE -> R.string.state_badge_queue
        ActivityState.IDLE, ActivityState.UNKNOWN -> R.string.state_badge_idle
    }

    @StringRes
    fun gearCategoryLabelResId(category: GearCategory): Int = when (category) {
        GearCategory.ALPINE -> R.string.gear_category_alpine
        GearCategory.ALL_MOUNTAIN -> R.string.gear_category_all_mountain
        GearCategory.FREERIDE -> R.string.gear_category_freeride
        GearCategory.SKITOUR -> R.string.gear_category_skitour
        GearCategory.SNOWBOARD -> R.string.gear_category_snowboard
        GearCategory.TELEMARK -> R.string.gear_category_telemark
        GearCategory.CROSS_COUNTRY -> R.string.gear_category_cross_country
        GearCategory.SNOWSHOE -> R.string.gear_category_snowshoe
    }

    fun gearCategoryLabelFor(category: GearCategory): UiText =
        UiText.StringResource(gearCategoryLabelResId(category))
}
