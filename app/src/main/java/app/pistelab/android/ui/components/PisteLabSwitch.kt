package app.pistelab.android.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.LocalPisteLabPalette
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextSecondary

/**
 * High-contrast winter switch adapted to both OLED Dark and Snow Light themes.
 * - ON: solid [GlacierCyan] track, contrasting thumb and check mark (state is not conveyed by colour only),
 * - OFF: clearly outlined track with distinct thumb contrast against both dark OLED and white snow cards.
 */
@Composable
fun PisteLabSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val pal = LocalPisteLabPalette.current
    val uncheckedTrack = if (pal.isDark) Color(0xFF2A3445) else Color(0xFFD6DFEA)
    val disabledUncheckedTrack = if (pal.isDark) Color(0xFF1A2230) else Color(0xFFE7EDF4)
    val uncheckedThumb = if (pal.isDark) TextSecondary else Color(0xFF475569)
    val uncheckedBorder = if (pal.isDark) TextSecondary else Color(0xFF64748B)

    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = if (checked) {
            {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                    tint = GlacierCyan
                )
            }
        } else {
            null
        },
        colors = SwitchDefaults.colors(
            checkedThumbColor = OnGlacierCyan,
            checkedTrackColor = GlacierCyan,
            checkedBorderColor = GlacierCyan,
            checkedIconColor = GlacierCyan,
            uncheckedThumbColor = uncheckedThumb,
            uncheckedTrackColor = uncheckedTrack,
            uncheckedBorderColor = uncheckedBorder,
            uncheckedIconColor = uncheckedThumb,
            disabledCheckedThumbColor = OnGlacierCyan.copy(alpha = 0.6f),
            disabledCheckedTrackColor = GlacierCyan.copy(alpha = 0.38f),
            disabledCheckedBorderColor = GlacierCyan.copy(alpha = 0.38f),
            disabledUncheckedThumbColor = TextMuted,
            disabledUncheckedTrackColor = disabledUncheckedTrack,
            disabledUncheckedBorderColor = TextMuted
        )
    )
}
