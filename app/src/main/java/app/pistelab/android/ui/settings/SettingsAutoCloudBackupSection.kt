package app.pistelab.android.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.pistelab.android.R
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.backup.AutoCloudBackupException
import app.pistelab.android.data.backup.AutoCloudBackupManager
import app.pistelab.android.data.backup.AutoCloudBackupRepository
import app.pistelab.android.domain.backup.AutoBackupErrorKind
import app.pistelab.android.domain.backup.AutoBackupPolicy
import app.pistelab.android.domain.backup.AutoBackupResult
import app.pistelab.android.domain.backup.AutoBackupState
import app.pistelab.android.domain.backup.CloudBackupDestinationType
import app.pistelab.android.domain.backup.CloudStorageProvider
import app.pistelab.android.domain.backup.WebDavUrlInvalidReason
import app.pistelab.android.domain.backup.WebDavUrlValidation
import app.pistelab.android.ui.components.BentoCard
import app.pistelab.android.ui.components.BentoHairlineDivider
import app.pistelab.android.ui.components.PisteLabSwitch
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.asString
import app.pistelab.android.ui.theme.AlpineGreen
import app.pistelab.android.ui.theme.BorderSubtle
import app.pistelab.android.ui.theme.GlacierCyan
import app.pistelab.android.ui.theme.GlacierCyanContainer
import app.pistelab.android.ui.theme.IdleSlate
import app.pistelab.android.ui.theme.OnGlacierCyan
import app.pistelab.android.ui.theme.OnGlacierCyanContainer
import app.pistelab.android.ui.theme.OnRescueRedContainer
import app.pistelab.android.ui.theme.OnSignalAmberContainer
import app.pistelab.android.ui.theme.PisteLabDimens
import app.pistelab.android.ui.theme.RescueRed
import app.pistelab.android.ui.theme.RescueRedContainer
import app.pistelab.android.ui.theme.SignalAmber
import app.pistelab.android.ui.theme.SignalAmberContainer
import app.pistelab.android.ui.theme.SurfaceElevated
import app.pistelab.android.ui.theme.TextPrimary
import app.pistelab.android.ui.theme.TextSecondary
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CloudBackupFeedbackSeverity {
    SUCCESS,
    WARNING,
    ERROR
}

data class AutoCloudBackupUiState(
    val backupState: AutoBackupState = AutoBackupState(),
    val isManualOperationRunning: Boolean = false,
    val feedbackMessage: UiText? = null,
    val feedbackSeverity: CloudBackupFeedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
    val feedbackErrorKind: AutoBackupErrorKind? = null,
    val showDrivePickerDialog: Boolean = false,
    val showWebDavDialog: Boolean = false,
    val showRestoreConfirmDialog: Boolean = false
) {
    val isBusy: Boolean
        get() = backupState.status.isRunning || isManualOperationRunning
}

private data class LocalAutoBackupControlsState(
    val isManualOperationRunning: Boolean = false,
    val feedbackMessage: UiText? = null,
    val feedbackSeverity: CloudBackupFeedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
    val feedbackErrorKind: AutoBackupErrorKind? = null,
    val showDrivePickerDialog: Boolean = false,
    val showWebDavDialog: Boolean = false,
    val showRestoreConfirmDialog: Boolean = false
)

@HiltViewModel
class AutoCloudBackupViewModel @Inject constructor(
    private val repository: AutoCloudBackupRepository,
    private val manager: AutoCloudBackupManager,
    private val scheduler: AutoBackupWorkScheduler
) : ViewModel() {

    private val localControls = MutableStateFlow(LocalAutoBackupControlsState())

    val uiState: StateFlow<AutoCloudBackupUiState> = combine(
        repository.state,
        localControls
    ) { backupState, controls ->
        AutoCloudBackupUiState(
            backupState = backupState,
            isManualOperationRunning = controls.isManualOperationRunning,
            feedbackMessage = controls.feedbackMessage,
            feedbackSeverity = controls.feedbackSeverity,
            feedbackErrorKind = controls.feedbackErrorKind,
            showDrivePickerDialog = controls.showDrivePickerDialog,
            showWebDavDialog = controls.showWebDavDialog,
            showRestoreConfirmDialog = controls.showRestoreConfirmDialog
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AutoCloudBackupUiState()
    )

    fun onToggleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setEnabled(enabled)
            val updated = repository.getState()
            scheduler.syncPeriodicSchedule(updated.config)
            if (enabled && updated.config.isConfigured &&
                (updated.status.hasPendingChanges || updated.status.lastBackupEpochMs == null)
            ) {
                scheduler.markDataDirtyAndSchedule()
            }
        }
    }

    fun onToggleWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            repository.setWifiOnly(wifiOnly)
            val updated = repository.getState()
            scheduler.syncPeriodicSchedule(updated.config)
        }
    }

    fun onOpenDrivePickerDialog() {
        localControls.update { it.copy(showDrivePickerDialog = true) }
    }

    fun onDismissDrivePickerDialog() {
        localControls.update { it.copy(showDrivePickerDialog = false) }
    }

    fun onSafFileSelected(uriString: String, displayName: String) {
        viewModelScope.launch {
            repository.configureSafFile(uri = uriString, displayName = displayName)
            val updated = repository.getState()
            scheduler.syncPeriodicSchedule(updated.config)
            val descriptor = AutoBackupPolicy.describeDestination(
                CloudBackupDestinationType.SAF_FILE,
                uriString
            )
            val locationPath = descriptor.relativePathHint
                ?: updated.config.destinationDisplayName
                ?: displayName
            localControls.update {
                if (descriptor.provider.isLocalOnly) {
                    it.copy(
                        showDrivePickerDialog = false,
                        feedbackMessage = UiText.stringResource(
                            R.string.cloud_backup_destination_saved_local_warning,
                            locationPath
                        ),
                        feedbackSeverity = CloudBackupFeedbackSeverity.WARNING,
                        feedbackErrorKind = null
                    )
                } else {
                    it.copy(
                        showDrivePickerDialog = false,
                        feedbackMessage = UiText.stringResource(
                            R.string.cloud_backup_destination_saved_location_format,
                            UiText.stringResource(providerLabelRes(descriptor.provider)),
                            locationPath
                        ),
                        feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                        feedbackErrorKind = null
                    )
                }
            }
        }
    }

    fun onSafFolderSelected(treeUriString: String, displayName: String) {
        viewModelScope.launch {
            repository.configureSafFolder(treeUri = treeUriString, displayName = displayName)
            val updated = repository.getState()
            scheduler.syncPeriodicSchedule(updated.config)
            val descriptor = AutoBackupPolicy.describeDestination(
                CloudBackupDestinationType.SAF_FOLDER,
                treeUriString
            )
            val locationPath = descriptor.relativePathHint
                ?: updated.config.destinationDisplayName
                ?: displayName
            localControls.update {
                if (descriptor.provider.isLocalOnly) {
                    it.copy(
                        feedbackMessage = UiText.stringResource(
                            R.string.cloud_backup_destination_saved_local_warning,
                            locationPath
                        ),
                        feedbackSeverity = CloudBackupFeedbackSeverity.WARNING,
                        feedbackErrorKind = null
                    )
                } else {
                    it.copy(
                        feedbackMessage = UiText.stringResource(
                            R.string.cloud_backup_destination_saved_location_format,
                            UiText.stringResource(providerLabelRes(descriptor.provider)),
                            locationPath
                        ),
                        feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                        feedbackErrorKind = null
                    )
                }
            }
        }
    }

    fun onSafPermissionGrantFailed() {
        viewModelScope.launch {
            repository.recordFailure(AutoBackupErrorKind.PERMISSION_REVOKED)
            localControls.update {
                it.copy(
                    showDrivePickerDialog = false,
                    feedbackMessage = UiText.stringResource(R.string.cloud_backup_error_permission_revoked),
                    feedbackSeverity = CloudBackupFeedbackSeverity.ERROR,
                    feedbackErrorKind = AutoBackupErrorKind.PERMISSION_REVOKED
                )
            }
        }
    }

    fun onOpenWebDavDialog() {
        localControls.update { it.copy(showWebDavDialog = true) }
    }

    fun onDismissWebDavDialog() {
        localControls.update { it.copy(showWebDavDialog = false) }
    }

    fun onSaveWebDavConfig(
        rawUrl: String,
        username: String,
        password: String
    ): WebDavUrlInvalidReason? {
        val validation = AutoBackupPolicy.validateWebDavUrl(rawUrl)
        if (validation is WebDavUrlValidation.Invalid) {
            return validation.reason
        }
        val currentBackup = uiState.value.backupState
        val keepExistingPassword =
            currentBackup.config.destinationType == CloudBackupDestinationType.WEBDAV &&
                currentBackup.hasWebDavPassword

        viewModelScope.launch {
            repository.configureWebDav(
                url = rawUrl,
                username = username,
                password = password,
                preserveExistingPasswordIfBlank = keepExistingPassword
            )
            val updated = repository.getState()
            scheduler.syncPeriodicSchedule(updated.config)
            localControls.update {
                it.copy(
                    showWebDavDialog = false,
                    feedbackMessage = UiText.stringResource(
                        R.string.cloud_backup_destination_saved_location_format,
                        UiText.stringResource(R.string.cloud_backup_type_webdav),
                        updated.config.destinationDisplayName.orEmpty()
                    ),
                    feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                    feedbackErrorKind = null
                )
            }
        }
        return null
    }

    fun onBackupNowClick() {
        if (uiState.value.isBusy) return
        viewModelScope.launch {
            localControls.update {
                it.copy(
                    isManualOperationRunning = true,
                    feedbackMessage = null,
                    feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                    feedbackErrorKind = null
                )
            }
            val result = manager.runBackupNow(onlyIfDue = false)
            val latestConfig = repository.getState().config
            val descriptor = AutoBackupPolicy.describeDestination(
                latestConfig.destinationType,
                latestConfig.destinationUriOrUrl
            )
            val locationPath = descriptor.relativePathHint
                ?: latestConfig.destinationDisplayName
                ?: AutoBackupPolicy.DEFAULT_SINGLE_FILE_NAME
            localControls.update { current ->
                when (result) {
                    is AutoBackupResult.Success -> current.copy(
                        isManualOperationRunning = false,
                        feedbackMessage = UiText.stringResource(
                            R.string.cloud_backup_success_location_format,
                            UiText.stringResource(providerLabelRes(descriptor.provider)),
                            locationPath,
                            UiText.pluralResource(
                                R.plurals.cloud_backup_sessions_count,
                                result.exportedSessions,
                                result.exportedSessions
                            ),
                            result.exportedGearCount
                        ),
                        feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                        feedbackErrorKind = null
                    )

                    is AutoBackupResult.Failure -> {
                        val severity = if (result.errorKind == AutoBackupErrorKind.EMPTY_HISTORY) {
                            CloudBackupFeedbackSeverity.WARNING
                        } else {
                            CloudBackupFeedbackSeverity.ERROR
                        }
                        current.copy(
                            isManualOperationRunning = false,
                            feedbackMessage = UiText.stringResource(errorMessageRes(result.errorKind)),
                            feedbackSeverity = severity,
                            feedbackErrorKind = result.errorKind
                        )
                    }

                    is AutoBackupResult.Skipped -> current.copy(
                        isManualOperationRunning = false
                    )
                }
            }
        }
    }

    fun onRequestRestoreClick() {
        if (uiState.value.isBusy) return
        localControls.update { it.copy(showRestoreConfirmDialog = true) }
    }

    fun onDismissRestoreConfirmDialog() {
        localControls.update { it.copy(showRestoreConfirmDialog = false) }
    }

    fun onConfirmRestoreClick() {
        if (uiState.value.isBusy) return
        viewModelScope.launch {
            localControls.update {
                it.copy(
                    showRestoreConfirmDialog = false,
                    isManualOperationRunning = true,
                    feedbackMessage = null,
                    feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                    feedbackErrorKind = null
                )
            }
            val restoreResult = manager.restoreFromConfiguredCloud()
            localControls.update { current ->
                restoreResult.fold(
                    onSuccess = { summary ->
                        current.copy(
                            isManualOperationRunning = false,
                            feedbackMessage = UiText.stringResource(
                                R.string.cloud_backup_restore_success_format,
                                summary.importedSessions,
                                summary.skippedSessions,
                                summary.importedGearCount
                            ),
                            feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                            feedbackErrorKind = null
                        )
                    },
                    onFailure = { error ->
                        val kind = (error as? AutoCloudBackupException)?.errorKind
                            ?: AutoBackupErrorKind.IO_ERROR
                        current.copy(
                            isManualOperationRunning = false,
                            feedbackMessage = UiText.stringResource(errorMessageRes(kind)),
                            feedbackSeverity = CloudBackupFeedbackSeverity.ERROR,
                            feedbackErrorKind = kind
                        )
                    }
                )
            }
        }
    }

    fun onDisconnectClick() {
        viewModelScope.launch {
            scheduler.cancelAllScheduledWork()
            repository.clearDestination()
            localControls.update {
                it.copy(
                    showDrivePickerDialog = false,
                    showWebDavDialog = false,
                    showRestoreConfirmDialog = false,
                    feedbackMessage = UiText.stringResource(R.string.cloud_backup_disconnected_feedback),
                    feedbackSeverity = CloudBackupFeedbackSeverity.SUCCESS,
                    feedbackErrorKind = null
                )
            }
        }
    }
}

/**
 * Self-contained Automatic Cloud Backup section for `SettingsScreen`.
 *
 * Supports SAF Google Drive / Cloud File, SAF Synced Folder with 3-snapshot rotation, and
 * HTTPS WebDAV with Android Keystore-encrypted credentials.
 */
@Composable
fun SettingsAutoCloudBackupSection(
    modifier: Modifier = Modifier,
    onImportZipBackupClick: (() -> Unit)? = null,
    viewModel: AutoCloudBackupViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val config = uiState.backupState.config
    val status = uiState.backupState.status
    val destinationDescriptor = remember(config.destinationType, config.destinationUriOrUrl) {
        AutoBackupPolicy.describeDestination(config.destinationType, config.destinationUriOrUrl)
    }

    val handleSafFileResult: (Uri?) -> Unit = { uri ->
        if (uri != null) {
            val granted = takePersistableReadWritePermission(context, uri)
            if (granted) {
                releaseOldSafPermissionIfDifferent(
                    context = context,
                    previousType = config.destinationType,
                    previousUriString = config.destinationUriOrUrl,
                    newUri = uri
                )
                val displayName = resolveSafFileDisplayName(context, uri)
                viewModel.onSafFileSelected(uri.toString(), displayName)
            } else {
                viewModel.onSafPermissionGrantFailed()
            }
        }
    }

    val safCreateFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
        onResult = handleSafFileResult
    )

    val safExistingFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = handleSafFileResult
    )

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        val granted = takePersistableReadWritePermission(context, treeUri)
        if (granted) {
            releaseOldSafPermissionIfDifferent(context, config.destinationType, config.destinationUriOrUrl, treeUri)
            val displayName = resolveSafTreeDisplayName(context, treeUri)
            viewModel.onSafFolderSelected(treeUri.toString(), displayName)
        } else {
            viewModel.onSafPermissionGrantFailed()
        }
    }

    val launchSafCreateFilePicker: () -> Unit = {
        viewModel.onDismissDrivePickerDialog()
        runCatching { safCreateFileLauncher.launch(AutoBackupPolicy.DEFAULT_SINGLE_FILE_NAME) }
    }
    val launchSafExistingFilePicker: () -> Unit = {
        viewModel.onDismissDrivePickerDialog()
        runCatching {
            safExistingFileLauncher.launch(
                arrayOf("application/zip", "application/octet-stream")
            )
        }
    }
    val launchSafFolderPicker: () -> Unit = {
        runCatching { safFolderLauncher.launch(null) }
    }
    val reconnectDestination: () -> Unit = {
        when (config.destinationType) {
            CloudBackupDestinationType.SAF_FILE -> viewModel.onOpenDrivePickerDialog()
            CloudBackupDestinationType.SAF_FOLDER -> launchSafFolderPicker()
            CloudBackupDestinationType.WEBDAV -> viewModel.onOpenWebDavDialog()
            CloudBackupDestinationType.NONE -> Unit
        }
    }

    BentoCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header row + Enable switch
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
                    val hasHardError = status.lastErrorKind != null &&
                        status.lastErrorKind != AutoBackupErrorKind.EMPTY_HISTORY
                    val hasSoftWarning = status.lastErrorKind == AutoBackupErrorKind.EMPTY_HISTORY ||
                        destinationDescriptor.provider.isLocalOnly
                    val headerIcon = when {
                        !config.isConfigured -> Icons.Outlined.CloudOff
                        hasHardError || hasSoftWarning -> Icons.Outlined.WarningAmber
                        config.enabled && status.lastBackupEpochMs != null -> Icons.Outlined.CloudDone
                        else -> Icons.Outlined.CloudSync
                    }
                    val headerTint = when {
                        !config.isConfigured -> IdleSlate
                        hasHardError -> RescueRed
                        hasSoftWarning -> SignalAmber
                        config.enabled && status.lastBackupEpochMs != null -> AlpineGreen
                        else -> GlacierCyan
                    }
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = headerTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.cloud_backup_card_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.cloud_backup_card_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                PisteLabSwitch(
                    checked = config.enabled,
                    enabled = config.isConfigured && !uiState.isBusy,
                    onCheckedChange = viewModel::onToggleEnabled
                )
            }

            if (!config.isConfigured) {
                Text(
                    text = stringResource(R.string.cloud_backup_enable_hint_pick_destination),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            } else {
                BentoHairlineDivider()

                // Live status summary block
                CloudBackupStatusSummaryBlock(
                    uiState = uiState,
                    provider = destinationDescriptor.provider,
                    relativePathHint = destinationDescriptor.relativePathHint,
                    suppressErrorBannerForKind = uiState.feedbackErrorKind,
                    onReconnectClick = reconnectDestination,
                    onRestoreFromCloudClick = viewModel::onRequestRestoreClick,
                    onSwitchToDriveClick = viewModel::onOpenDrivePickerDialog
                )

                // Wi-Fi only toggle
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
                            text = stringResource(R.string.cloud_backup_wifi_only_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.cloud_backup_wifi_only_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    PisteLabSwitch(
                        checked = config.wifiOnly,
                        enabled = !uiState.isBusy,
                        onCheckedChange = viewModel::onToggleWifiOnly
                    )
                }

                // Prominent manual operation feedback banner (success / warning / error)
                if (uiState.feedbackMessage != null) {
                    CloudBackupFeedbackBanner(
                        message = uiState.feedbackMessage!!.asString(),
                        severity = uiState.feedbackSeverity,
                        errorKind = uiState.feedbackErrorKind,
                        enabled = !uiState.isBusy,
                        onReconnectClick = reconnectDestination,
                        onRestoreFromCloudClick = viewModel::onRequestRestoreClick,
                        onImportZipBackupClick = onImportZipBackupClick
                    )
                }

                // Back up now & Restore from cloud buttons
                Button(
                    onClick = viewModel::onBackupNowClick,
                    enabled = !uiState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlacierCyan,
                        contentColor = OnGlacierCyan
                    )
                ) {
                    if (uiState.isBusy) {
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
                        text = stringResource(R.string.cloud_backup_now_action),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                OutlinedButton(
                    onClick = viewModel::onRequestRestoreClick,
                    enabled = !uiState.isBusy,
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
                        text = stringResource(R.string.cloud_backup_restore_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                OutlinedButton(
                    onClick = {
                        releaseOldSafPermissionIfDifferent(
                            context = context,
                            previousType = config.destinationType,
                            previousUriString = config.destinationUriOrUrl,
                            newUri = null
                        )
                        viewModel.onDisconnectClick()
                    },
                    enabled = !uiState.isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(PisteLabDimens.CardCornerRadius),
                    border = BorderStroke(1.dp, RescueRed)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LinkOff,
                        contentDescription = null,
                        tint = RescueRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_disconnect_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = RescueRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            if (!config.isConfigured && uiState.feedbackMessage != null) {
                CloudBackupFeedbackBanner(
                    message = uiState.feedbackMessage!!.asString(),
                    severity = uiState.feedbackSeverity,
                    errorKind = uiState.feedbackErrorKind,
                    enabled = !uiState.isBusy,
                    onReconnectClick = null,
                    onRestoreFromCloudClick = null,
                    onImportZipBackupClick = onImportZipBackupClick
                )
            }

            BentoHairlineDivider()

            // Destination picker options (initial setup or switching destination)
            Text(
                text = stringResource(
                    if (config.isConfigured) {
                        R.string.cloud_backup_destination_change_label
                    } else {
                        R.string.cloud_backup_destination_section_label
                    }
                ),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            CloudDestinationPickerRow(
                icon = Icons.Outlined.CloudUpload,
                title = stringResource(R.string.cloud_backup_pick_drive_file_action),
                subtitle = stringResource(R.string.cloud_backup_pick_drive_file_desc),
                selected = config.destinationType == CloudBackupDestinationType.SAF_FILE,
                enabled = !uiState.isBusy,
                onClick = viewModel::onOpenDrivePickerDialog
            )

            CloudDestinationPickerRow(
                icon = Icons.Outlined.FolderOpen,
                title = stringResource(R.string.cloud_backup_pick_folder_action),
                subtitle = stringResource(R.string.cloud_backup_pick_folder_desc),
                selected = config.destinationType == CloudBackupDestinationType.SAF_FOLDER,
                enabled = !uiState.isBusy,
                onClick = launchSafFolderPicker
            )

            CloudDestinationPickerRow(
                icon = Icons.Outlined.Language,
                title = stringResource(R.string.cloud_backup_pick_webdav_action),
                subtitle = stringResource(R.string.cloud_backup_pick_webdav_desc),
                selected = config.destinationType == CloudBackupDestinationType.WEBDAV,
                enabled = !uiState.isBusy,
                onClick = viewModel::onOpenWebDavDialog
            )

            // New phone / existing .zip backup quick guide
            NewPhoneBackupGuideCard(
                enabled = !uiState.isBusy,
                onImportZipBackupClick = onImportZipBackupClick
            )
        }
    }

    if (uiState.showDrivePickerDialog) {
        DriveFileSetupDialog(
            onCreateNewFileClick = launchSafCreateFilePicker,
            onLinkExistingFileClick = launchSafExistingFilePicker,
            onDismiss = viewModel::onDismissDrivePickerDialog
        )
    }

    if (uiState.showWebDavDialog) {
        WebDavConfigDialog(
            initialUrl = if (config.destinationType == CloudBackupDestinationType.WEBDAV) {
                config.destinationUriOrUrl.orEmpty()
            } else {
                ""
            },
            initialUsername = config.webDavUsername.orEmpty(),
            hasSavedPassword = config.destinationType == CloudBackupDestinationType.WEBDAV &&
                uiState.backupState.hasWebDavPassword,
            onSave = viewModel::onSaveWebDavConfig,
            onDismiss = viewModel::onDismissWebDavDialog
        )
    }

    if (uiState.showRestoreConfirmDialog) {
        AlertDialog(
            onDismissRequest = viewModel::onDismissRestoreConfirmDialog,
            title = {
                Text(
                    text = stringResource(R.string.cloud_backup_restore_confirm_title),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.cloud_backup_restore_confirm_body,
                        config.destinationDisplayName
                            ?: stringResource(destinationTypeLabelRes(config.destinationType))
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::onConfirmRestoreClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GlacierCyan,
                        contentColor = OnGlacierCyan
                    )
                ) {
                    Text(
                        text = stringResource(R.string.cloud_backup_restore_confirm_action),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onDismissRestoreConfirmDialog) {
                    Text(
                        text = stringResource(R.string.cloud_backup_restore_cancel_action),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        )
    }
}

@Composable
private fun CloudBackupStatusSummaryBlock(
    uiState: AutoCloudBackupUiState,
    provider: CloudStorageProvider,
    relativePathHint: String?,
    suppressErrorBannerForKind: AutoBackupErrorKind?,
    onReconnectClick: () -> Unit,
    onRestoreFromCloudClick: () -> Unit,
    onSwitchToDriveClick: () -> Unit
) {
    val config = uiState.backupState.config
    val status = uiState.backupState.status
    val errorKind = status.lastErrorKind

    val dotColor = when {
        uiState.isBusy -> GlacierCyan
        errorKind != null && errorKind != AutoBackupErrorKind.EMPTY_HISTORY -> RescueRed
        errorKind == AutoBackupErrorKind.EMPTY_HISTORY || provider.isLocalOnly -> SignalAmber
        !config.enabled -> IdleSlate
        status.hasPendingChanges -> SignalAmber
        status.lastBackupEpochMs != null -> AlpineGreen
        else -> GlacierCyan
    }

    val providerLabel = stringResource(providerLabelRes(provider))
    val locationDetail = relativePathHint?.takeIf { it.isNotBlank() }
        ?: config.destinationDisplayName.orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = providerLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (provider.isLocalOnly) SignalAmber else GlacierCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = locationDetail,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (status.hasPendingChanges && !uiState.isBusy) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SignalAmberContainer,
                    border = BorderStroke(1.dp, SignalAmber)
                ) {
                    Text(
                        text = stringResource(R.string.cloud_backup_status_pending_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        val timestampText = when {
            uiState.isBusy -> stringResource(R.string.cloud_backup_status_running)
            !config.enabled -> stringResource(R.string.cloud_backup_status_paused)
            status.lastBackupEpochMs != null -> {
                val formattedTime = remember(status.lastBackupEpochMs) {
                    formatLocalTimestamp(status.lastBackupEpochMs)
                }
                val sessionCountText = pluralStringResource(
                    id = R.plurals.cloud_backup_sessions_count,
                    count = status.lastBackedUpSessionCount,
                    status.lastBackedUpSessionCount
                )
                stringResource(
                    R.string.cloud_backup_status_last_backup_format,
                    formattedTime,
                    sessionCountText
                )
            }

            else -> stringResource(R.string.cloud_backup_status_never_backed_up)
        }

        Text(
            text = timestampText,
            style = MaterialTheme.typography.bodySmall,
            color = if (status.lastBackupEpochMs != null && config.enabled && !uiState.isBusy) {
                AlpineGreen
            } else {
                TextSecondary
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (provider.isLocalOnly) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = SignalAmberContainer,
                border = BorderStroke(1.dp, SignalAmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.cloud_backup_local_only_warning_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSignalAmberContainer
                        )
                    }
                    OutlinedButton(
                        onClick = onSwitchToDriveClick,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SignalAmber)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudUpload,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.cloud_backup_switch_to_drive_action),
                            style = MaterialTheme.typography.labelLarge,
                            color = SignalAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }

        if (errorKind != null && errorKind != suppressErrorBannerForKind) {
            val isSoftWarning = errorKind == AutoBackupErrorKind.EMPTY_HISTORY
            CloudBackupFeedbackBanner(
                message = stringResource(errorMessageRes(errorKind)),
                severity = if (isSoftWarning) {
                    CloudBackupFeedbackSeverity.WARNING
                } else {
                    CloudBackupFeedbackSeverity.ERROR
                },
                errorKind = errorKind,
                enabled = !uiState.isBusy,
                onReconnectClick = onReconnectClick,
                onRestoreFromCloudClick = onRestoreFromCloudClick,
                onImportZipBackupClick = null
            )
        }
    }
}

@Composable
private fun CloudBackupFeedbackBanner(
    message: String,
    severity: CloudBackupFeedbackSeverity,
    errorKind: AutoBackupErrorKind?,
    enabled: Boolean,
    onReconnectClick: (() -> Unit)?,
    onRestoreFromCloudClick: (() -> Unit)?,
    onImportZipBackupClick: (() -> Unit)?
) {
    val accentColor = when (severity) {
        CloudBackupFeedbackSeverity.SUCCESS -> AlpineGreen
        CloudBackupFeedbackSeverity.WARNING -> SignalAmber
        CloudBackupFeedbackSeverity.ERROR -> RescueRed
    }
    val containerColor = when (severity) {
        CloudBackupFeedbackSeverity.SUCCESS -> SurfaceElevated
        CloudBackupFeedbackSeverity.WARNING -> SignalAmberContainer
        CloudBackupFeedbackSeverity.ERROR -> RescueRedContainer
    }
    val bodyColor = when (severity) {
        CloudBackupFeedbackSeverity.SUCCESS -> TextPrimary
        CloudBackupFeedbackSeverity.WARNING -> OnSignalAmberContainer
        CloudBackupFeedbackSeverity.ERROR -> OnRescueRedContainer
    }
    val icon = when (severity) {
        CloudBackupFeedbackSeverity.SUCCESS -> Icons.Outlined.CheckCircle
        CloudBackupFeedbackSeverity.WARNING -> Icons.Outlined.WarningAmber
        CloudBackupFeedbackSeverity.ERROR -> Icons.Outlined.ErrorOutline
    }
    val bannerTitleRes = when (severity) {
        CloudBackupFeedbackSeverity.SUCCESS -> null
        CloudBackupFeedbackSeverity.WARNING -> R.string.cloud_backup_warning_banner_title
        CloudBackupFeedbackSeverity.ERROR -> R.string.cloud_backup_error_banner_title
    }
    val needsReconnect = errorKind == AutoBackupErrorKind.PERMISSION_REVOKED ||
        errorKind == AutoBackupErrorKind.AUTH_FAILED ||
        errorKind == AutoBackupErrorKind.INVALID_DESTINATION
    val isEmptyHistory = errorKind == AutoBackupErrorKind.EMPTY_HISTORY

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (bannerTitleRes != null) {
                        Text(
                            text = stringResource(bannerTitleRes),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = bodyColor
                    )
                    if (isEmptyHistory) {
                        Text(
                            text = stringResource(R.string.cloud_backup_empty_history_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = bodyColor
                        )
                    }
                }
            }

            if (needsReconnect && onReconnectClick != null) {
                OutlinedButton(
                    onClick = onReconnectClick,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accentColor)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_reconnect_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }

            if (isEmptyHistory && onRestoreFromCloudClick != null) {
                OutlinedButton(
                    onClick = onRestoreFromCloudClick,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accentColor)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_restore_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            } else if (isEmptyHistory && onImportZipBackupClick != null) {
                OutlinedButton(
                    onClick = onImportZipBackupClick,
                    enabled = enabled,
                    modifier = Modifier.heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accentColor)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_new_phone_import_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun NewPhoneBackupGuideCard(
    enabled: Boolean,
    onImportZipBackupClick: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = GlacierCyanContainer,
        border = BorderStroke(1.dp, GlacierCyan.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = GlacierCyan,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.cloud_backup_new_phone_guide_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = OnGlacierCyanContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_new_phone_guide_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = OnGlacierCyanContainer
                    )
                }
            }
            if (onImportZipBackupClick != null) {
                OutlinedButton(
                    onClick = onImportZipBackupClick,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, GlacierCyan)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        tint = GlacierCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_new_phone_import_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = GlacierCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DriveFileSetupDialog(
    onCreateNewFileClick: () -> Unit,
    onLinkExistingFileClick: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.cloud_backup_drive_picker_dialog_title),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.cloud_backup_drive_picker_dialog_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Button(
                    onClick = onCreateNewFileClick,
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
                        imageVector = Icons.Outlined.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_backup_drive_picker_create_action),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                OutlinedButton(
                    onClick = onLinkExistingFileClick,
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
                        text = stringResource(R.string.cloud_backup_drive_picker_link_existing_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.cloud_backup_webdav_cancel_action),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
}

@Composable
private fun CloudDestinationPickerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) GlacierCyan else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PisteLabDimens.GloveSecondaryControlMinHeight)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) GlacierCyan else TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WebDavConfigDialog(
    initialUrl: String,
    initialUsername: String,
    hasSavedPassword: Boolean,
    onSave: (url: String, username: String, password: String) -> WebDavUrlInvalidReason?,
    onDismiss: () -> Unit
) {
    var urlText by rememberSaveable { mutableStateOf(initialUrl) }
    var usernameText by rememberSaveable { mutableStateOf(initialUsername) }
    var passwordText by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<WebDavUrlInvalidReason?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.cloud_backup_webdav_dialog_title),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        urlError = null
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.cloud_backup_webdav_url_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.cloud_backup_webdav_url_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    isError = urlError != null,
                    supportingText = urlError?.let { reason ->
                        {
                            Text(
                                text = stringResource(webDavInvalidReasonRes(reason)),
                                color = RescueRed
                            )
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = usernameText,
                    onValueChange = { usernameText = it },
                    label = {
                        Text(
                            text = stringResource(R.string.cloud_backup_webdav_username_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = passwordText,
                    onValueChange = { passwordText = it },
                    label = {
                        Text(
                            text = stringResource(R.string.cloud_backup_webdav_password_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    supportingText = if (hasSavedPassword) {
                        {
                            Text(
                                text = stringResource(R.string.cloud_backup_webdav_password_keep_hint),
                                color = TextSecondary
                            )
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = stringResource(
                                    if (showPassword) {
                                        R.string.cloud_backup_webdav_password_toggle_hide
                                    } else {
                                        R.string.cloud_backup_webdav_password_toggle_show
                                    }
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val invalid = onSave(urlText, usernameText, passwordText)
                    urlError = invalid
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = GlacierCyan,
                    contentColor = OnGlacierCyan
                )
            ) {
                Text(
                    text = stringResource(R.string.cloud_backup_webdav_save_action),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.cloud_backup_webdav_cancel_action),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
}

private fun providerLabelRes(provider: CloudStorageProvider): Int = when (provider) {
    CloudStorageProvider.GOOGLE_DRIVE -> R.string.cloud_backup_provider_google_drive
    CloudStorageProvider.ONEDRIVE -> R.string.cloud_backup_provider_onedrive
    CloudStorageProvider.DROPBOX -> R.string.cloud_backup_provider_dropbox
    CloudStorageProvider.NEXTCLOUD -> R.string.cloud_backup_provider_nextcloud
    CloudStorageProvider.LOCAL_DEVICE -> R.string.cloud_backup_provider_local_device
    CloudStorageProvider.WEBDAV -> R.string.cloud_backup_type_webdav
    CloudStorageProvider.OTHER_CLOUD -> R.string.cloud_backup_provider_other_cloud
    CloudStorageProvider.NONE -> R.string.cloud_backup_card_title
}

private fun destinationTypeLabelRes(type: CloudBackupDestinationType): Int = when (type) {
    CloudBackupDestinationType.SAF_FILE -> R.string.cloud_backup_type_saf_file
    CloudBackupDestinationType.SAF_FOLDER -> R.string.cloud_backup_type_saf_folder
    CloudBackupDestinationType.WEBDAV -> R.string.cloud_backup_type_webdav
    CloudBackupDestinationType.NONE -> R.string.cloud_backup_card_title
}

private fun errorMessageRes(errorKind: AutoBackupErrorKind): Int = when (errorKind) {
    AutoBackupErrorKind.AUTH_FAILED -> R.string.cloud_backup_error_auth_failed
    AutoBackupErrorKind.NETWORK_ERROR -> R.string.cloud_backup_error_network
    AutoBackupErrorKind.PERMISSION_REVOKED -> R.string.cloud_backup_error_permission_revoked
    AutoBackupErrorKind.INVALID_DESTINATION -> R.string.cloud_backup_error_invalid_destination
    AutoBackupErrorKind.EMPTY_HISTORY -> R.string.cloud_backup_error_empty_history
    AutoBackupErrorKind.NOT_FOUND -> R.string.cloud_backup_error_not_found
    AutoBackupErrorKind.IO_ERROR -> R.string.cloud_backup_error_io
}

private fun webDavInvalidReasonRes(reason: WebDavUrlInvalidReason): Int = when (reason) {
    WebDavUrlInvalidReason.BLANK -> R.string.cloud_backup_webdav_err_blank
    WebDavUrlInvalidReason.HTTPS_REQUIRED -> R.string.cloud_backup_webdav_err_https_required
    WebDavUrlInvalidReason.INVALID_SYNTAX -> R.string.cloud_backup_webdav_err_invalid_syntax
    WebDavUrlInvalidReason.INVALID_HOST -> R.string.cloud_backup_webdav_err_invalid_host
    WebDavUrlInvalidReason.EMBEDDED_CREDENTIALS_NOT_ALLOWED ->
        R.string.cloud_backup_webdav_err_embedded_creds
}

private fun formatLocalTimestamp(epochMs: Long): String {
    return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMs))
}

private fun takePersistableReadWritePermission(context: Context, uri: Uri): Boolean {
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    return runCatching {
        context.contentResolver.takePersistableUriPermission(uri, flags)
        true
    }.getOrDefault(false)
}

private fun releaseOldSafPermissionIfDifferent(
    context: Context,
    previousType: CloudBackupDestinationType,
    previousUriString: String?,
    newUri: Uri?
) {
    if (previousType != CloudBackupDestinationType.SAF_FILE &&
        previousType != CloudBackupDestinationType.SAF_FOLDER
    ) {
        return
    }
    if (previousUriString.isNullOrBlank()) return
    val oldUri = runCatching { previousUriString.toUri() }.getOrNull() ?: return
    if (newUri != null && oldUri == newUri) return
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching {
        context.contentResolver.releasePersistableUriPermission(oldUri, flags)
    }
}

private fun resolveSafFileDisplayName(context: Context, uri: Uri): String {
    val queried = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
    return queried?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: AutoBackupPolicy.DEFAULT_SINGLE_FILE_NAME
}

private fun resolveSafTreeDisplayName(context: Context, treeUri: Uri): String {
    val queried = runCatching {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        context.contentResolver.query(
            docUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
    return queried?.takeIf { it.isNotBlank() }
        ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri).substringAfterLast(':') }
            .getOrNull()?.takeIf { it.isNotBlank() }
        ?: treeUri.lastPathSegment.orEmpty()
}
