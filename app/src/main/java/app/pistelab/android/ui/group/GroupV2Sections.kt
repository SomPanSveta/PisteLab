package app.pistelab.android.ui.group

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PinDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pistelab.android.R
import app.pistelab.android.domain.group.GroupLeaderboardMetric
import app.pistelab.android.domain.group.GroupQuickStatus
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.map.FloatingMapCircleButton
import app.pistelab.android.ui.map.LiveUserLocationMarker
import app.pistelab.android.ui.map.MapAnnotationPin
import app.pistelab.android.ui.map.MapAttributionButton
import app.pistelab.android.ui.map.MapBasemapPickerButton
import app.pistelab.android.ui.map.SkiMapView
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.ForceDarkPalette
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.OledBlack
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SurfaceCard
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

private val QUICK_STATUS_OPTIONS = listOf(
    GroupQuickStatus.WAITING_AT_BOTTOM,
    GroupQuickStatus.ON_LIFT,
    GroupQuickStatus.COFFEE_BREAK,
    GroupQuickStatus.WAIT_FOR_ME,
    GroupQuickStatus.HEADING_TO_MEETUP
)

private val MeetupAccent = Color(0xFFFF6D00)
private val MedalGold = Color(0xFFFFC107)
private val MedalSilver = Color(0xFFB0BEC5)
private val MedalBronze = Color(0xFFFF8A65)

/**
 * Meet-up Pin action & live navigation section placed directly under the Group Map.
 */
@Composable
internal fun GroupMeetupPinSection(
    meetupBanner: GroupMeetupBannerUi?,
    isPickingOnMap: Boolean,
    onFocusMeetupPin: () -> Unit,
    onOpenDropDialog: () -> Unit,
    onClearMeetupPin: () -> Unit,
    onCancelPickOnMap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isPickingOnMap) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MeetupAccent.copy(alpha = 0.16f),
                border = BorderStroke(1.2.dp, MeetupAccent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PinDrop,
                        contentDescription = null,
                        tint = MeetupAccent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.group_meetup_pick_banner),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onCancelPickOnMap,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.group_meetup_cancel_pick),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (meetupBanner != null) {
            GroupMeetupNavigationBanner(
                meetup = meetupBanner,
                onClick = onFocusMeetupPin,
                onClearClick = onClearMeetupPin,
                compactOverlay = false,
                modifier = Modifier.fillMaxWidth()
            )
            if (meetupBanner.distance == null) {
                Text(
                    text = stringResource(R.string.group_meetup_no_gps_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenDropDialog,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MeetupAccent.copy(alpha = 0.8f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddLocationAlt,
                        contentDescription = null,
                        tint = MeetupAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(R.string.group_meetup_move_action),
                        color = MeetupAccent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onClearMeetupPin,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, RescueRed.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        tint = RescueRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(R.string.group_meetup_clear_action),
                        color = RescueRed,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Button(
                onClick = onOpenDropDialog,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MeetupAccent,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AddLocationAlt,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = stringResource(R.string.group_meetup_drop_action),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Horizontal row of large glove-friendly 1-tap quick status chips.
 */
@Composable
internal fun GroupQuickStatusStrip(
    activeStatus: GroupQuickStatus,
    onStatusClick: (GroupQuickStatus) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.group_quick_status_section_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (activeStatus != GroupQuickStatus.NONE) {
                Text(
                    text = stringResource(R.string.group_quick_status_clear_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            items(QUICK_STATUS_OPTIONS, key = { it.name }) { status ->
                val isSelected = status == activeStatus
                val accent = status.toAccentColor()
                val labelText = status.toUiText()?.asString().orEmpty()
                Surface(
                    onClick = { onStatusClick(status) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) accent else SurfaceElevated,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) accent else BorderSubtle
                    ),
                    modifier = Modifier.heightIn(min = 50.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = status.toIcon(),
                            contentDescription = null,
                            tint = if (isSelected) OledBlack else accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) OledBlack else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean glove-friendly segmented toggle switching between Members and Daily Leaderboard.
 */
@Composable
internal fun GroupPanelSegmentedToggle(
    selectedTab: GroupPanelTab,
    memberCount: Int,
    onSelectTab: (GroupPanelTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val membersSelected = selectedTab == GroupPanelTab.MEMBERS
            Surface(
                onClick = { onSelectTab(GroupPanelTab.MEMBERS) },
                shape = RoundedCornerShape(12.dp),
                color = if (membersSelected) GlacierCyan else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Groups,
                        contentDescription = null,
                        tint = if (membersSelected) OnGlacierCyan else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.group_tab_members, memberCount),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (membersSelected) OnGlacierCyan else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val leaderboardSelected = selectedTab == GroupPanelTab.LEADERBOARD
            Surface(
                onClick = { onSelectTab(GroupPanelTab.LEADERBOARD) },
                shape = RoundedCornerShape(12.dp),
                color = if (leaderboardSelected) GlacierCyan else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EmojiEvents,
                        contentDescription = null,
                        tint = if (leaderboardSelected) OnGlacierCyan else SignalAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.group_tab_leaderboard),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (leaderboardSelected) OnGlacierCyan else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Opt-in toggle card with clear E2EE privacy note for the Daily Group Leaderboard.
 */
@Composable
internal fun GroupLeaderboardOptInCard(
    isSharingEnabled: Boolean,
    onToggleSharing: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BentoCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = AlpineGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.group_leaderboard_opt_in_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = stringResource(R.string.group_leaderboard_opt_in_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = isSharingEnabled,
                onCheckedChange = onToggleSharing,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = OnGlacierCyan,
                    checkedTrackColor = GlacierCyan
                )
            )
        }
    }
}

/**
 * Metric ranking chips (Vertical | Runs | Max Speed) for the daily group leaderboard.
 */
@Composable
internal fun GroupLeaderboardMetricBar(
    selectedMetric: GroupLeaderboardMetric,
    onSelectMetric: (GroupLeaderboardMetric) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        GroupLeaderboardMetric.VERTICAL_DROP to R.string.group_leaderboard_metric_vertical,
        GroupLeaderboardMetric.RUNS to R.string.group_leaderboard_metric_runs,
        GroupLeaderboardMetric.MAX_SPEED to R.string.group_leaderboard_metric_speed
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (metric, labelRes) ->
            val selected = metric == selectedMetric
            Surface(
                onClick = { onSelectMetric(metric) },
                shape = RoundedCornerShape(12.dp),
                color = if (selected) GlacierCyan.copy(alpha = 0.2f) else SurfaceCard,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) GlacierCyan else BorderSubtle
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) GlacierCyan else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Single ranked member card on the opt-in daily group leaderboard.
 */
@Composable
internal fun GroupLeaderboardRowCard(
    entry: GroupLeaderboardRowUi,
    modifier: Modifier = Modifier
) {
    val rankColor = when (entry.rank) {
        1 -> MedalGold
        2 -> MedalSilver
        3 -> MedalBronze
        else -> GlacierCyan
    }

    BentoCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = rankColor.copy(alpha = 0.18f),
                border = BorderStroke(1.2.dp, rankColor),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.group_leaderboard_rank_format, entry.rank),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = rankColor,
                        maxLines = 1
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (entry.isSelf) {
                        stringResource(R.string.group_member_self_format, entry.displayName)
                    } else {
                        entry.displayName
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val summary = stringResource(
                    R.string.group_leaderboard_summary_format,
                    entry.runsText.asString(),
                    entry.skiDistance.toUiText().asString(),
                    entry.maxSpeed.toUiText().asString()
                )
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.primaryMetricText.asString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = rankColor,
                    maxLines = 1
                )
                Text(
                    text = entry.verticalDrop.toUiText().asString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Dialog for selecting a quick preset or custom label and dropping the shared Meet-up Pin either
 * at the user's current GPS position or by tapping any point on the Group Map.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DropMeetupPinDialog(
    initialLabel: String,
    hasGpsLocation: Boolean,
    onDropAtCurrentGps: (String) -> Unit,
    onPickOnMap: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val presetHut = stringResource(R.string.group_meetup_preset_hut)
    val presetTop = stringResource(R.string.group_meetup_preset_top_station)
    val presetBottom = stringResource(R.string.group_meetup_preset_bottom_lift)
    val presetApres = stringResource(R.string.group_meetup_preset_apres_ski)
    val presetParking = stringResource(R.string.group_meetup_preset_parking)
    val defaultLabel = stringResource(R.string.group_meetup_default_label)
    val presets = listOf(presetHut, presetTop, presetBottom, presetApres, presetParking)

    var labelInput by rememberSaveable(initialLabel) {
        mutableStateOf(initialLabel.ifBlank { presetHut })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = stringResource(R.string.group_meetup_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        val selected = labelInput.equals(preset, ignoreCase = true)
                        Surface(
                            onClick = { labelInput = preset },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MeetupAccent else SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MeetupAccent else BorderSubtle
                            ),
                            modifier = Modifier.heightIn(min = 42.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.White else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it.take(48) },
                    label = { Text(stringResource(R.string.group_meetup_label_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onDropAtCurrentGps(labelInput.trim().ifBlank { defaultLabel })
                        },
                        enabled = hasGpsLocation,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MeetupAccent,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.group_meetup_place_at_gps),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            onPickOnMap(labelInput.trim().ifBlank { defaultLabel })
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, GlacierCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PinDrop,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.group_meetup_pick_on_map),
                            color = GlacierCyan,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.group_meetup_cancel_pick),
                    color = TextSecondary
                )
            }
        }
    )
}

/**
 * Fullscreen Group Map Dialog with Meet-up Pin navigation banner, Drop/Clear Pin actions, and
 * tap-to-place support.
 */
@Composable
internal fun GroupFullscreenMapDialog(
    liveUserLocation: LiveUserLocationMarker?,
    mapPins: List<MapAnnotationPin>,
    meetupBanner: GroupMeetupBannerUi?,
    isPickingMeetupOnMap: Boolean,
    onMapTapForMeetup: (Double, Double) -> Unit,
    onOpenDropMeetupDialog: () -> Unit,
    onClearMeetupPin: () -> Unit,
    onCancelPickOnMap: () -> Unit,
    onDismiss: () -> Unit
) {
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var focusCoordinate by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var focusTrigger by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(OledBlack)
        ) {
            SkiMapView(
                allPoints = emptyList(),
                segments = emptyList(),
                referenceMaxSpeedMps = 12f,
                hideLifts = false,
                recenterTrigger = recenterTrigger,
                liveUserLocation = liveUserLocation,
                annotationPins = mapPins,
                focusCoordinate = focusCoordinate,
                focusTrigger = focusTrigger,
                includeFinishMarker = false,
                followUserLocation = false,
                onMapTapCoordinate = if (isPickingMeetupOnMap) onMapTapForMeetup else null,
                modifier = Modifier.fillMaxSize()
            )

            // Top-start pick-on-map banner or quick Drop Pin pill
            ForceDarkPalette {
                if (isPickingMeetupOnMap) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = OledBlack.copy(alpha = 0.88f),
                        border = BorderStroke(1.2.dp, MeetupAccent),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(start = 14.dp, end = 68.dp, top = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PinDrop,
                                contentDescription = null,
                                tint = MeetupAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.group_meetup_pick_banner),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            TextButton(onClick = onCancelPickOnMap) {
                                Text(
                                    text = stringResource(R.string.group_meetup_cancel_pick),
                                    color = MeetupAccent,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        onClick = onOpenDropMeetupDialog,
                        shape = RoundedCornerShape(22.dp),
                        color = OledBlack.copy(alpha = 0.85f),
                        border = BorderStroke(1.2.dp, MeetupAccent),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(14.dp)
                            .heightIn(min = 44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddLocationAlt,
                                contentDescription = null,
                                tint = MeetupAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (meetupBanner != null) {
                                        R.string.group_meetup_move_action
                                    } else {
                                        R.string.group_meetup_drop_action
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Top-end exit fullscreen button
            FloatingMapCircleButton(
                icon = Icons.Outlined.FullscreenExit,
                contentDescription = stringResource(R.string.map_action_exit_fullscreen),
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(14.dp)
            )

            // Right-edge floating controls
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FloatingMapCircleButton(
                    icon = Icons.Outlined.CenterFocusStrong,
                    contentDescription = stringResource(R.string.group_fit_all_map_desc),
                    onClick = {
                        focusCoordinate = null
                        recenterTrigger += 1
                    }
                )
                MapBasemapPickerButton()
            }

            // Bottom attribution
            MapAttributionButton(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(14.dp)
            )

            // Bottom live Meet-up Pin banner when active
            if (meetupBanner != null) {
                ForceDarkPalette {
                    GroupMeetupNavigationBanner(
                        meetup = meetupBanner,
                        onClick = {
                            focusCoordinate = meetupBanner.latitude to meetupBanner.longitude
                            focusTrigger += 1
                        },
                        onClearClick = onClearMeetupPin,
                        compactOverlay = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .fillMaxWidth()
                            .padding(start = 56.dp, end = 14.dp, bottom = 14.dp)
                    )
                }
            }
        }
    }
}
