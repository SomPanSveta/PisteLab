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
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.TextMuted
import app.pistelab.android.ui.theme.TextSecondary

/**
 * High-contrast OLED switch. The default Material 3 colours blend into the dark card surfaces in
 * bright sun, so this variant uses:
 * - ON: solid [GlacierCyan] track, dark thumb and a check mark (state is not conveyed by colour only),
 * - OFF: light-grey outlined track with a light thumb, clearly visible against `#000000` and cards.
 */
@Composable
fun PisteLabSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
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
            uncheckedThumbColor = TextSecondary,
            uncheckedTrackColor = Color(0xFF2A3445),
            uncheckedBorderColor = TextSecondary,
            uncheckedIconColor = TextSecondary,
            disabledCheckedThumbColor = OnGlacierCyan.copy(alpha = 0.6f),
            disabledCheckedTrackColor = GlacierCyan.copy(alpha = 0.38f),
            disabledCheckedBorderColor = GlacierCyan.copy(alpha = 0.38f),
            disabledUncheckedThumbColor = TextMuted,
            disabledUncheckedTrackColor = Color(0xFF1A2230),
            disabledUncheckedBorderColor = TextMuted
        )
    )
}
