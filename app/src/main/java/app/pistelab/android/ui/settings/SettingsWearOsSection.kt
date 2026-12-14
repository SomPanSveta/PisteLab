package app.pistelab.android.ui.settings

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.wear.WatchSyncCheckStatus
import app.pistelab.android.data.wear.WearDataLayerBridge
import app.pistelab.android.data.wear.WearStandaloneSessionIngester
import app.pistelab.android.data.wear.WearWatchConnectionState
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.TextSecondary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
internal class WearOsSettingsViewModel @Inject constructor(
    private val wearDataLayerBridge: WearDataLayerBridge,
    private val wearStandaloneSessionIngester: WearStandaloneSessionIngester
) : ViewModel() {
    val connectionState: StateFlow<WearWatchConnectionState> = wearDataLayerBridge.connectionState

    fun refreshConnection() {
        wearDataLayerBridge.refreshConnectedNodes()
    }

    fun checkWatchSync() {
        viewModelScope.launch {
            wearStandaloneSessionIngester.checkPendingWatchSessions()
        }
    }
}

/**
 * Isolated Wear OS Companion & Standalone Watch Sync status section for `SettingsScreen`.
 */
@Composable
internal fun SettingsWearOsSection(
    viewModel: WearOsSettingsViewModel = hiltViewModel()
) {
    val state by viewModel.connectionState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshConnection()
    }

    SettingsWearOsSectionCard(
        state = state,
        onRefreshClick = viewModel::refreshConnection,
        onCheckWatchSyncClick = viewModel::checkWatchSync
    )
}

@Composable
internal fun SettingsWearOsSectionCard(
    state: WearWatchConnectionState,
    onRefreshClick: () -> Unit,
    onCheckWatchSyncClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.wear_settings_section_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )

        BentoCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (state.isConnected) AlpineGreen else IdleSlate)
                        )
                        Icon(
                            imageVector = Icons.Outlined.Watch,
                            contentDescription = null,
                            tint = if (state.isConnected) AlpineGreen else GlacierCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.wear_settings_card_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val statusText = when {
                                state.isConnected && !state.connectedNodeName.isNullOrBlank() ->
                                    stringResource(
                                        R.string.wear_settings_status_connected_named,
                                        state.connectedNodeName
                                    )
                                state.isConnected ->
                                    stringResource(R.string.wear_settings_status_connected)
                                state.isWearApiAvailable ->
                                    stringResource(R.string.wear_settings_status_not_connected)
                                else ->
                                    stringResource(R.string.wear_settings_status_unavailable)
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.isConnected) AlpineGreen else TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(onClick = onRefreshClick) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.wear_settings_refresh_desc),
                            tint = GlacierCyan
                        )
                    }
                }

                if (state.watchHeartRateBpm != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FavoriteBorder,
                            contentDescription = null,
                            tint = RescueRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.wear_settings_hr_streaming_format,
                                state.watchHeartRateBpm
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = AlpineGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Synced standalone watch sessions summary
                if (state.syncedWatchSessionCount > 0 || state.lastSyncedWatchSession != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (state.syncedWatchSessionCount > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = AlpineGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.wear_settings_synced_sessions_count,
                                        state.syncedWatchSessionCount,
                                        state.syncedWatchSessionCount
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AlpineGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        val lastSynced = state.lastSyncedWatchSession
                        if (lastSynced != null) {
                            val is24h = DateFormat.is24HourFormat(context)
                            val syncedTime = UnitFormatter.formatTime(
                                epochMs = lastSynced.syncedAtEpochMs,
                                is24Hour = is24h
                            )
                            Text(
                                text = stringResource(
                                    R.string.wear_settings_last_synced_format,
                                    lastSynced.title,
                                    syncedTime
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Manual on-demand standalone watch session check
                OutlinedButton(
                    onClick = onCheckWatchSyncClick,
                    enabled = !state.isCheckingWatchSync,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isCheckingWatchSync) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(16.dp),
                            strokeWidth = 2.dp,
                            color = GlacierCyan
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = null,
                            tint = GlacierCyan,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(18.dp)
                        )
                    }
                    Text(
                        text = stringResource(
                            if (state.isCheckingWatchSync) {
                                R.string.wear_settings_checking_watch_sync
                            } else {
                                R.string.wear_settings_check_watch_sync
                            }
                        ),
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val checkResult = state.lastWatchSyncCheckStatus
                if (checkResult != null && !state.isCheckingWatchSync) {
                    val (msgRes, msgColor) = when (checkResult) {
                        WatchSyncCheckStatus.SYNCED_NEW ->
                            R.string.wear_settings_sync_result_new to AlpineGreen
                        WatchSyncCheckStatus.UP_TO_DATE ->
                            R.string.wear_settings_sync_result_up_to_date to TextSecondary
                        WatchSyncCheckStatus.UNAVAILABLE ->
                            R.string.wear_settings_sync_result_unavailable to SignalAmber
                        WatchSyncCheckStatus.FAILED ->
                            R.string.wear_settings_sync_result_failed to RescueRed
                    }
                    Text(
                        text = stringResource(msgRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = msgColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = stringResource(R.string.wear_settings_setup_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}
