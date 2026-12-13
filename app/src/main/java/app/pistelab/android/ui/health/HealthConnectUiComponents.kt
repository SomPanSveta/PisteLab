package app.pistelab.android.ui.health

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.data.health.HealthConnectAvailability
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary

@Composable
fun HealthConnectSettingsSectionCard(
    availability: HealthConnectAvailability,
    hasWritePermissions: Boolean,
    autoSyncEnabled: Boolean,
    onRequestPermissionsClick: () -> Unit,
    onOpenHealthConnectOrStoreClick: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showRationaleDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.health_connect_section_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )

        BentoCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val (statusDotColor, statusLabelRes) = when {
                    availability == HealthConnectAvailability.AVAILABLE && hasWritePermissions -> {
                        AlpineGreen to R.string.health_connect_status_connected
                    }
                    availability == HealthConnectAvailability.AVAILABLE -> {
                        SignalAmber to R.string.health_connect_status_permissions_needed
                    }
                    availability == HealthConnectAvailability.UPDATE_REQUIRED -> {
                        SignalAmber to R.string.health_connect_status_update_required
                    }
                    else -> {
                        IdleSlate to R.string.health_connect_status_unavailable
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.health_connect_card_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(statusLabelRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasWritePermissions && availability == HealthConnectAvailability.AVAILABLE) {
                                    AlpineGreen
                                } else {
                                    TextSecondary
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TextButton(onClick = { showRationaleDialog = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.health_connect_privacy_info_action),
                            style = MaterialTheme.typography.labelMedium,
                            color = GlacierCyan,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.health_connect_card_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                when {
                    availability != HealthConnectAvailability.AVAILABLE -> {
                        OutlinedButton(
                            onClick = onOpenHealthConnectOrStoreClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                            border = BorderStroke(1.dp, GlacierCyan)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = stringResource(R.string.health_connect_install_or_open_action),
                                style = MaterialTheme.typography.labelLarge,
                                color = GlacierCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }

                    !hasWritePermissions -> {
                        Button(
                            onClick = onRequestPermissionsClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GlacierCyan,
                                contentColor = OnGlacierCyan
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.health_connect_grant_permissions_action),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }

                    else -> {
                        OutlinedButton(
                            onClick = onOpenHealthConnectOrStoreClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                            shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = stringResource(R.string.health_connect_open_settings_action),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }

                BentoHairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.health_connect_auto_sync_label),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.health_connect_auto_sync_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    PisteLabSwitch(
                        checked = autoSyncEnabled,
                        onCheckedChange = onToggleAutoSync
                    )
                }
            }
        }
    }

    if (showRationaleDialog) {
        HealthConnectRationaleDialog(
            onDismiss = { showRationaleDialog = false }
        )
    }
}

@Composable
fun HealthConnectSessionSyncRow(
    isSynced: Boolean,
    isSyncing: Boolean,
    onSyncClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = if (isSynced) AlpineGreen else GlacierCyan
    OutlinedButton(
        onClick = onSyncClick,
        enabled = !isSyncing,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.75f))
    ) {
        if (isSyncing) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = accentColor
            )
        } else {
            Icon(
                imageVector = if (isSynced) Icons.Outlined.CheckCircle else Icons.Outlined.Sync,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = stringResource(
                when {
                    isSyncing -> R.string.health_connect_syncing_action
                    isSynced -> R.string.health_connect_synced_resync_action
                    else -> R.string.health_connect_sync_session_action
                }
            ),
            style = MaterialTheme.typography.labelLarge,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
