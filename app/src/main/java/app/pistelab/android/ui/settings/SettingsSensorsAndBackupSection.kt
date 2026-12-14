package app.pistelab.android.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pistelab.android.R
import app.pistelab.android.data.remote.update.AvailableAppUpdate
import app.pistelab.android.data.sensor.BleHrConnectionStatus
import app.pistelab.android.domain.engine.AppUpdateDownloadState
import app.pistelab.android.domain.engine.EnduranceReason
import app.pistelab.android.domain.engine.QrMatrixGenerator
import app.pistelab.android.domain.model.PisteLabConfig
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.components.formatDownloadProgressText
import app.pistelab.android.ui.components.shortSha256Fingerprint
import app.pistelab.android.ui.components.updateErrorMessageRes
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.OnAlpineGreen
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import java.io.File

@Composable
internal fun SettingsSensorsAndBatterySection(
    state: SettingsUiState,
    onToggleEnduranceMode: (Boolean) -> Unit,
    onScanBleHrClick: () -> Unit,
    onStopBleHrScanClick: () -> Unit,
    onConnectDiscoveredHrClick: (address: String, name: String) -> Unit,
    onReconnectPairedHrClick: () -> Unit,
    onForgetPairedHrClick: () -> Unit
) {
    Text(
        text = stringResource(R.string.settings_section_sensors_battery),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.dp)
    )

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // 1. Cold-Weather & Battery Endurance Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BatterySaver,
                        contentDescription = null,
                        tint = if (state.enduranceStatus.isActive) SignalAmber else GlacierCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_endurance_mode_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.settings_endurance_mode_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                PisteLabSwitch(
                    checked = state.enduranceModeEnabled,
                    onCheckedChange = onToggleEnduranceMode
                )
            }

            if (state.enduranceStatus.isActive) {
                val reasonRes = when (state.enduranceStatus.reason) {
                    EnduranceReason.MANUAL -> R.string.settings_endurance_reason_manual
                    EnduranceReason.LOW_BATTERY -> R.string.settings_endurance_reason_low_battery
                    EnduranceReason.COLD_STRESS -> R.string.settings_endurance_reason_cold
                    EnduranceReason.SYSTEM_POWER_SAVER -> R.string.settings_endurance_reason_power_save
                    EnduranceReason.THERMAL_STRESS -> R.string.settings_endurance_reason_thermal
                    EnduranceReason.NONE -> R.string.settings_endurance_reason_manual
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SignalAmberContainer,
                    border = BorderStroke(1.dp, SignalAmber)
                ) {
                    Text(
                        text = stringResource(reasonRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = SignalAmber,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (state.isBleSupported) {
                BentoHairlineDivider()

                // 2. Native BLE Heart-Rate Strap (0x180D / 0x2A37)
                val hrState = state.bleHrState
                val isConnected = hrState.status == BleHrConnectionStatus.CONNECTED
                val isScanning = hrState.status == BleHrConnectionStatus.SCANNING
                val isConnecting = hrState.status == BleHrConnectionStatus.CONNECTING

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
                                .background(
                                    when (hrState.status) {
                                        BleHrConnectionStatus.CONNECTED -> AlpineGreen
                                        BleHrConnectionStatus.CONNECTING,
                                        BleHrConnectionStatus.SCANNING -> GlacierCyan
                                        BleHrConnectionStatus.DISCONNECTED -> IdleSlate
                                    }
                                )
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.settings_ble_hr_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val statusText = when {
                                isConnected && hrState.currentBpm != null -> stringResource(
                                    R.string.settings_ble_hr_connected_bpm_format,
                                    hrState.connectedName ?: state.pairedHrDeviceName.orEmpty(),
                                    hrState.currentBpm
                                )
                                isConnected -> stringResource(
                                    R.string.settings_ble_hr_connected_format,
                                    hrState.connectedName ?: state.pairedHrDeviceName.orEmpty()
                                )
                                isConnecting -> stringResource(R.string.settings_ble_hr_connecting)
                                isScanning -> stringResource(R.string.settings_ble_hr_scanning)
                                !state.pairedHrDeviceName.isNullOrBlank() -> stringResource(
                                    R.string.settings_ble_hr_paired_idle_format,
                                    state.pairedHrDeviceName
                                )
                                else -> stringResource(R.string.settings_ble_hr_not_paired)
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isConnected) AlpineGreen else TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isConnected) RescueRed else TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (state.bleHrFeedbackText != null) {
                    Text(
                        text = state.bleHrFeedbackText.asString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = SignalAmber
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = if (isScanning) onStopBleHrScanClick else onScanBleHrClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                        shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                        border = BorderStroke(1.dp, GlacierCyan)
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = GlacierCyan
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.BluetoothSearching,
                                contentDescription = null,
                                tint = GlacierCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isScanning) {
                                    R.string.settings_ble_hr_stop_scan_action
                                } else {
                                    R.string.settings_ble_hr_scan_action
                                }
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = GlacierCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    if (!state.pairedHrDeviceAddress.isNullOrBlank()) {
                        if (!isConnected && !isConnecting) {
                            TextButton(
                                onClick = onReconnectPairedHrClick,
                                modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_ble_hr_connect_action),
                                    color = AlpineGreen,
                                    maxLines = 1
                                )
                            }
                        }
                        TextButton(
                            onClick = onForgetPairedHrClick,
                            modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_ble_hr_forget_action),
                                color = RescueRed,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (hrState.discoveredDevices.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        hrState.discoveredDevices.take(5).forEach { device ->
                            Surface(
                                onClick = { onConnectDiscoveredHrClick(device.address, device.name) },
                                shape = RoundedCornerShape(12.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${device.address} • ${device.rssi} dBm",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.settings_ble_hr_connect_action),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = GlacierCyan,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSeasonBackupSection(
    state: SettingsUiState,
    onExportBackupClick: () -> Unit,
    onRestoreBackupClick: () -> Unit
) {
    Text(
        text = stringResource(R.string.settings_section_backup_data),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.dp)
    )

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.settings_backup_card_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.settings_backup_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            if (state.backupStatusMessage != null) {
                Text(
                    text = state.backupStatusMessage.asString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.isBackupError) RescueRed else AlpineGreen
                )
            }

            Button(
                onClick = onExportBackupClick,
                enabled = !state.isBackupBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                if (state.isBackupBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = OnGlacierCyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.settings_backup_export_action),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            OutlinedButton(
                onClick = onRestoreBackupClick,
                enabled = !state.isBackupBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudDownload,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.settings_backup_restore_action),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

@Composable
internal fun SettingsAppUpdatesSection(
    state: SettingsUiState,
    showInstallPermissionHint: Boolean = false,
    installLaunchFailed: Boolean = false,
    onCheckForUpdatesClick: () -> Unit,
    onDownloadUpdateClick: (AvailableAppUpdate) -> Unit,
    onCancelDownloadClick: () -> Unit = {},
    onInstallUpdateClick: (File, String) -> Unit = { _, _ -> },
    onOpenInBrowserClick: (String) -> Unit = {},
    onOpenReleaseNotesClick: (String) -> Unit
) {
    val updateState = state.appUpdateState
    val available = updateState.availableUpdate
    val rawDownloadState = state.appUpdateDownloadState
    val downloadState = if (available == null) {
        AppUpdateDownloadState.Idle
    } else {
        when (rawDownloadState) {
            AppUpdateDownloadState.Idle -> AppUpdateDownloadState.Idle
            is AppUpdateDownloadState.Downloading ->
                if (rawDownloadState.versionTag.isEmpty() || rawDownloadState.versionTag == available.tagName) {
                    rawDownloadState
                } else {
                    AppUpdateDownloadState.Idle
                }
            is AppUpdateDownloadState.Verifying ->
                if (rawDownloadState.versionTag.isEmpty() || rawDownloadState.versionTag == available.tagName) {
                    rawDownloadState
                } else {
                    AppUpdateDownloadState.Idle
                }
            is AppUpdateDownloadState.ReadyToInstall ->
                if (rawDownloadState.versionTag.isEmpty() || rawDownloadState.versionTag == available.tagName) {
                    rawDownloadState
                } else {
                    AppUpdateDownloadState.Idle
                }
            is AppUpdateDownloadState.Error ->
                if (rawDownloadState.versionTag.isEmpty() || rawDownloadState.versionTag == available.tagName) {
                    rawDownloadState
                } else {
                    AppUpdateDownloadState.Idle
                }
        }
    }
    val isDownloadBusy = downloadState is AppUpdateDownloadState.Downloading ||
        downloadState is AppUpdateDownloadState.Verifying

    Text(
        text = stringResource(R.string.settings_section_updates),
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.SystemUpdate,
                    contentDescription = null,
                    tint = if (available != null) GlacierCyan else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(
                        R.string.settings_current_version_format,
                        "v${updateState.installedVersion}"
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when {
                available != null -> {
                    val displayVersion = "v${available.versionName}"
                    Text(
                        text = stringResource(
                            R.string.update_available_title,
                            displayVersion
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = GlacierCyan
                    )
                    if (available.releaseSummary.isNotBlank()) {
                        Text(
                            text = available.releaseSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    when (downloadState) {
                        AppUpdateDownloadState.Idle -> {
                            Button(
                                onClick = { onDownloadUpdateClick(available) },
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
                                    imageVector = Icons.Outlined.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.update_download_action),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }

                        is AppUpdateDownloadState.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.update_downloading_title,
                                            displayVersion
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = formatDownloadProgressText(downloadState),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GlacierCyan,
                                        maxLines = 1,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                                if (downloadState.isIndeterminate) {
                                    LinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                        color = GlacierCyan,
                                        trackColor = BorderSubtle
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        progress = { downloadState.percent.coerceIn(0, 100) / 100f },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = GlacierCyan,
                                        trackColor = BorderSubtle
                                    )
                                }
                                OutlinedButton(
                                    onClick = onCancelDownloadClick,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                                    border = BorderStroke(1.dp, BorderSubtle)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = null,
                                        tint = TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.update_cancel_action),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }

                        is AppUpdateDownloadState.Verifying -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.update_verifying_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = GlacierCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = GlacierCyan,
                                    trackColor = BorderSubtle
                                )
                            }
                        }

                        is AppUpdateDownloadState.ReadyToInstall -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = AlpineGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.update_ready_title, displayVersion),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = AlpineGreen,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.update_ready_verified_hint,
                                            shortSha256Fingerprint(downloadState.sha256)
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (showInstallPermissionHint) {
                                Text(
                                    text = stringResource(R.string.update_permission_required_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SignalAmber
                                )
                            }

                            if (installLaunchFailed) {
                                Text(
                                    text = stringResource(R.string.update_error_install_failed),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = RescueRed
                                )
                            }

                            Button(
                                onClick = {
                                    onInstallUpdateClick(downloadState.file, available.directApkUrl)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AlpineGreen,
                                    contentColor = OnAlpineGreen
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.InstallMobile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.update_install_action),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }

                        is AppUpdateDownloadState.Error -> {
                            Text(
                                text = stringResource(updateErrorMessageRes(downloadState.errorKind)),
                                style = MaterialTheme.typography.bodySmall,
                                color = RescueRed
                            )
                            Button(
                                onClick = { onDownloadUpdateClick(available) },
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
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.update_retry_action),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onOpenInBrowserClick(available.directApkUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.update_open_in_browser_action),
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                        TextButton(
                            onClick = { onOpenReleaseNotesClick(available.releasePageUrl) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.update_release_notes_action),
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                updateState.lastCheckFailed -> {
                    Text(
                        text = stringResource(R.string.settings_update_check_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = RescueRed
                    )
                }
                updateState.hasCheckedSuccessfully -> {
                    Text(
                        text = stringResource(R.string.settings_update_up_to_date),
                        style = MaterialTheme.typography.bodySmall,
                        color = AlpineGreen
                    )
                }
            }

            OutlinedButton(
                onClick = onCheckForUpdatesClick,
                enabled = !updateState.isChecking && !isDownloadBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                if (updateState.isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = GlacierCyan
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(
                        if (updateState.isChecking) {
                            R.string.settings_update_checking
                        } else {
                            R.string.settings_update_check_now
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

@Composable
internal fun SettingsSupportDevelopmentSection(
    onOpenSupportUrl: (String) -> Unit,
    showSectionTitle: Boolean = true
) {
    if (!PisteLabConfig.ENABLE_EXTERNAL_TIPS) return

    var showRevolutQr by rememberSaveable { mutableStateOf(false) }
    val revolutQrMatrix = remember {
        QrMatrixGenerator.encode(PisteLabConfig.REVOLUT_SUPPORT_URL)
    }

    if (showSectionTitle) {
        Text(
            text = stringResource(R.string.settings_section_support),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp)
        )
    }

    BentoCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocalCafe,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.settings_support_card_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = stringResource(R.string.settings_support_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Button(
                onClick = { onOpenSupportUrl(PisteLabConfig.KOFI_SUPPORT_URL) },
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
                    imageVector = Icons.Outlined.LocalCafe,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.settings_support_kofi_action),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onOpenSupportUrl(PisteLabConfig.REVOLUT_SUPPORT_URL) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccountBalanceWallet,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.settings_support_revolut_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                OutlinedButton(
                    onClick = { showRevolutQr = !showRevolutQr },
                    modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, if (showRevolutQr) GlacierCyan else BorderSubtle)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QrCode2,
                        contentDescription = stringResource(R.string.settings_support_revolut_qr_desc),
                        tint = if (showRevolutQr) GlacierCyan else TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (PisteLabConfig.PAYPAL_SUPPORT_URL.isNotBlank()) {
                OutlinedButton(
                    onClick = { onOpenSupportUrl(PisteLabConfig.PAYPAL_SUPPORT_URL) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, BorderSubtle)
                ) {
                    Text(
                        text = stringResource(R.string.settings_support_paypal_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (showRevolutQr) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Canvas(
                            modifier = Modifier
                                .padding(14.dp)
                                .size(156.dp)
                        ) {
                            val cellW = size.width / revolutQrMatrix.size
                            val cellH = size.height / revolutQrMatrix.size
                            for (y in 0 until revolutQrMatrix.size) {
                                for (x in 0 until revolutQrMatrix.size) {
                                    if (revolutQrMatrix.isDark(x, y)) {
                                        drawRect(
                                            color = Color.Black,
                                            topLeft = Offset(x * cellW, y * cellH),
                                            size = Size(cellW + 0.5f, cellH + 0.5f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = "revolut.me/markomico",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
