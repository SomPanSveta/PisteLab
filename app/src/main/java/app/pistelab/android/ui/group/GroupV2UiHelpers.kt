package app.pistelab.android.ui.group

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.DownhillSkiing
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.FrontHand
import androidx.compose.material.icons.outlined.Navigation
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Tram
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.domain.group.CompassCardinal
import app.pistelab.android.domain.group.GroupMeetupNavigator
import app.pistelab.android.domain.group.GroupMeetupPin
import app.pistelab.android.domain.group.GroupQuickStatus
import app.pistelab.android.domain.group.GroupRoomExpiryCalculator
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.MapAnnotationPin
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.QueueViolet
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import kotlin.math.roundToInt

const val MEETUP_PIN_MAP_ID = "pistelab-group-meetup-pin"
const val MEETUP_PIN_ACCENT_HEX = "#FF6D00"

@Immutable
data class GroupMeetupBannerUi(
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val setByName: String,
    val updatedAtEpochMs: Long,
    val freshnessText: UiText,
    val distance: FormattedQuantity?,
    val bearingDegrees: Float?,
    val cardinalText: UiText?
)

fun buildMeetupBannerUi(
    pin: GroupMeetupPin?,
    userLat: Double?,
    userLon: Double?,
    measurementSystem: MeasurementSystem,
    nowEpochMs: Long
): GroupMeetupBannerUi? {
    if (pin == null) return null
    val vector = if (userLat != null && userLon != null) {
        GroupMeetupNavigator.calculateVector(userLat, userLon, pin)
    } else {
        null
    }
    return GroupMeetupBannerUi(
        latitude = pin.latitude,
        longitude = pin.longitude,
        label = pin.label,
        setByName = pin.setByName,
        updatedAtEpochMs = pin.updatedAtEpochMs,
        freshnessText = formatFreshnessUiText(pin.updatedAtEpochMs, nowEpochMs),
        distance = vector?.let {
            UnitFormatter.formatDistance(
                meters = it.distanceMeters,
                preference = measurementSystem,
                allowSubKilometerMeters = true
            )
        },
        bearingDegrees = vector?.bearingDegrees,
        cardinalText = vector?.cardinal?.toUiText()
    )
}

fun buildMeetupMapPin(
    pin: GroupMeetupPin
): MapAnnotationPin {
    val trimmed = pin.label.trim().take(20)
    val label = if (trimmed.isNotEmpty()) "★ $trimmed" else "★"
    return MapAnnotationPin(
        id = MEETUP_PIN_MAP_ID,
        latitude = pin.latitude,
        longitude = pin.longitude,
        label = label,
        accentHex = MEETUP_PIN_ACCENT_HEX,
        isMeetupPin = true
    )
}

fun GroupQuickStatus.toUiText(): UiText? = when (this) {
    GroupQuickStatus.NONE -> null
    GroupQuickStatus.WAITING_AT_BOTTOM -> UiText.StringResource(R.string.group_quick_status_waiting_bottom)
    GroupQuickStatus.ON_LIFT -> UiText.StringResource(R.string.group_quick_status_on_lift)
    GroupQuickStatus.COFFEE_BREAK -> UiText.StringResource(R.string.group_quick_status_coffee_break)
    GroupQuickStatus.WAIT_FOR_ME -> UiText.StringResource(R.string.group_quick_status_wait_for_me)
    GroupQuickStatus.HEADING_TO_MEETUP -> UiText.StringResource(R.string.group_quick_status_heading_meetup)
}

fun GroupQuickStatus.toIcon(): ImageVector = when (this) {
    GroupQuickStatus.NONE -> Icons.Outlined.DownhillSkiing
    GroupQuickStatus.WAITING_AT_BOTTOM -> Icons.Outlined.Flag
    GroupQuickStatus.ON_LIFT -> Icons.Outlined.Tram
    GroupQuickStatus.COFFEE_BREAK -> Icons.Outlined.Coffee
    GroupQuickStatus.WAIT_FOR_ME -> Icons.Outlined.FrontHand
    GroupQuickStatus.HEADING_TO_MEETUP -> Icons.Outlined.NearMe
}

@Composable
fun GroupQuickStatus.toAccentColor(): Color = when (this) {
    GroupQuickStatus.NONE -> GlacierCyan
    GroupQuickStatus.WAITING_AT_BOTTOM -> GlacierCyan
    GroupQuickStatus.ON_LIFT -> SignalAmber
    GroupQuickStatus.COFFEE_BREAK -> QueueViolet
    GroupQuickStatus.WAIT_FOR_ME -> RescueRed
    GroupQuickStatus.HEADING_TO_MEETUP -> AlpineGreen
}

fun GroupQuickStatus.toMapSymbolTag(): String? = when (this) {
    GroupQuickStatus.NONE -> null
    GroupQuickStatus.WAITING_AT_BOTTOM -> "⚑"
    GroupQuickStatus.ON_LIFT -> "🚡"
    GroupQuickStatus.COFFEE_BREAK -> "☕"
    GroupQuickStatus.WAIT_FOR_ME -> "✋"
    GroupQuickStatus.HEADING_TO_MEETUP -> "➔★"
}

fun CompassCardinal.toUiText(): UiText = when (this) {
    CompassCardinal.N -> UiText.StringResource(R.string.group_compass_n)
    CompassCardinal.NE -> UiText.StringResource(R.string.group_compass_ne)
    CompassCardinal.E -> UiText.StringResource(R.string.group_compass_e)
    CompassCardinal.SE -> UiText.StringResource(R.string.group_compass_se)
    CompassCardinal.S -> UiText.StringResource(R.string.group_compass_s)
    CompassCardinal.SW -> UiText.StringResource(R.string.group_compass_sw)
    CompassCardinal.W -> UiText.StringResource(R.string.group_compass_w)
    CompassCardinal.NW -> UiText.StringResource(R.string.group_compass_nw)
}

fun formatFreshnessUiText(updatedAtEpochMs: Long, nowEpochMs: Long): UiText {
    val ageMs = (nowEpochMs - updatedAtEpochMs).coerceAtLeast(0L)
    val minutes = (ageMs / 60_000L).toInt()
    return when {
        minutes < 1 -> UiText.StringResource(R.string.group_freshness_just_now)
        minutes < 60 -> UiText.StringResource(R.string.group_freshness_minutes_ago, listOf(minutes))
        else -> {
            val hours = (minutes / 60).coerceAtLeast(1)
            UiText.StringResource(R.string.group_freshness_hours_ago, listOf(hours))
        }
    }
}

fun formatRoomRemainingUiText(expiresAtEpochMs: Long?, nowEpochMs: Long): UiText? {
    if (expiresAtEpochMs == null) return null
    val remainingMs = GroupRoomExpiryCalculator.remainingMs(expiresAtEpochMs, nowEpochMs)
    val totalMinutes = (remainingMs / 60_000L).toInt()
    return when {
        totalMinutes < 1 -> UiText.StringResource(R.string.group_room_expires_less_than_min)
        totalMinutes < 60 -> UiText.StringResource(R.string.group_room_expires_in_minutes, listOf(totalMinutes))
        totalMinutes < 24 * 60 -> {
            val hours = totalMinutes / 60
            val mins = totalMinutes % 60
            UiText.StringResource(R.string.group_room_expires_in_hours_minutes, listOf(hours, mins))
        }
        else -> {
            val days = totalMinutes / (24 * 60)
            val hours = (totalMinutes % (24 * 60)) / 60
            UiText.StringResource(R.string.group_room_expires_in_days_hours, listOf(days, hours))
        }
    }
}

/**
 * Compact high-contrast live meet-up pin banner used both on the Group map and on the main
 * LiveTrackingScreen map overlay.
 */
@Composable
fun GroupMeetupNavigationBanner(
    meetup: GroupMeetupBannerUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClearClick: (() -> Unit)? = null,
    compactOverlay: Boolean = false
) {
    val accent = Color(0xFFFF6D00)
    val displayLabel = meetup.label.ifBlank { stringResource(R.string.group_meetup_default_label) }
    val bgColor = if (compactOverlay) OledBlack.copy(alpha = 0.86f) else MaterialTheme.colorScheme.surfaceVariant
    val primaryTextColor = if (compactOverlay) Color.White else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (compactOverlay) Color(0xFFCBD5E1) else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.85f))
    ) {
        Row(
            modifier = Modifier.padding(
                start = 12.dp,
                end = if (onClearClick != null) 4.dp else 12.dp,
                top = 9.dp,
                bottom = 9.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                val bearing = meetup.bearingDegrees
                if (bearing != null) {
                    Icon(
                        imageVector = Icons.Outlined.Navigation,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(bearing)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Flag,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = primaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = if (meetup.setByName.isNotBlank()) {
                    "${stringResource(R.string.group_meetup_set_by_format, meetup.setByName)} • ${meetup.freshnessText.asString()}"
                } else {
                    meetup.freshnessText.asString()
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (meetup.distance != null && meetup.bearingDegrees != null && meetup.cardinalText != null) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = meetup.distance.toUiText().asString(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent,
                        maxLines = 1
                    )
                    Text(
                        text = stringResource(
                            R.string.group_meetup_bearing_format,
                            meetup.cardinalText.asString(),
                            meetup.bearingDegrees.roundToInt()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryTextColor,
                        maxLines = 1
                    )
                }
            }

            if (onClearClick != null) {
                IconButton(
                    onClick = onClearClick,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.group_meetup_clear_action),
                        tint = secondaryTextColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
