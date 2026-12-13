package app.pistelab.android.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import app.pistelab.android.R
import app.pistelab.android.data.remote.update.ApkInstallLaunchResult
import app.pistelab.android.data.remote.update.AppUpdateInstaller
import app.pistelab.android.domain.engine.ApkIntegrityVerifier
import app.pistelab.android.domain.engine.AppUpdateDownloadState
import app.pistelab.android.domain.engine.UpdateDownloadErrorKind
import app.pistelab.android.ui.i18n.UnitFormatter
import java.io.File

/**
 * Maps pure-domain [UpdateDownloadErrorKind] values to localized Android string resources.
 */
@StringRes
fun updateErrorMessageRes(kind: UpdateDownloadErrorKind): Int = when (kind) {
    UpdateDownloadErrorKind.INVALID_APK -> R.string.update_error_invalid_apk
    UpdateDownloadErrorKind.CHECKSUM_MISMATCH -> R.string.update_error_checksum_mismatch
    UpdateDownloadErrorKind.INSTALL_LAUNCH_FAILED -> R.string.update_error_install_failed
    UpdateDownloadErrorKind.INVALID_URL,
    UpdateDownloadErrorKind.NETWORK_FAILED,
    UpdateDownloadErrorKind.HTTP_ERROR,
    UpdateDownloadErrorKind.STORAGE_ERROR -> R.string.update_error_download_failed
}

/**
 * Formats live APK download progress in localized MB / percentage text.
 */
@Composable
fun formatDownloadProgressText(state: AppUpdateDownloadState.Downloading): String {
    val downloadedMb = UnitFormatter.formatDecimal(
        value = ApkIntegrityVerifier.bytesToMegabytes(state.bytesDownloaded),
        fractionDigits = 1
    )
    return if (!state.isIndeterminate && state.totalBytes > 0L) {
        val totalMb = UnitFormatter.formatDecimal(
            value = ApkIntegrityVerifier.bytesToMegabytes(state.totalBytes),
            fractionDigits = 1
        )
        stringResource(
            R.string.update_downloading_progress_known,
            downloadedMb,
            totalMb,
            state.percent.coerceIn(0, 100)
        )
    } else {
        stringResource(
            R.string.update_downloading_progress_unknown,
            downloadedMb
        )
    }
}

fun shortSha256Fingerprint(sha256: String): String {
    val clean = sha256.trim()
    return if (clean.length > 12) "${clean.take(12)}…" else clean
}

/**
 * Returns a callback that installs a verified APK via [AppUpdateInstaller], automatically
 * guiding the user to Android's "Install unknown apps" Settings screen on Android 8+ when
 * permission is not yet granted and resuming installation immediately upon return.
 */
@Composable
fun rememberApkInstallTrigger(
    installer: AppUpdateInstaller?,
    onPermissionHintChanged: (Boolean) -> Unit = {},
    onInstallLaunchFailed: () -> Unit = {}
): (apkFile: File, fallbackBrowserUrl: String) -> Unit {
    val context = LocalContext.current
    var pendingInstall by remember { mutableStateOf<Pair<File, String>?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val pending = pendingInstall
        if (pending != null && installer != null && installer.canRequestPackageInstalls()) {
            pendingInstall = null
            onPermissionHintChanged(false)
            val result = installer.launchApkInstall(
                context = context,
                apkFile = pending.first,
                fallbackBrowserUrl = pending.second
            )
            if (result is ApkInstallLaunchResult.Failed) {
                onInstallLaunchFailed()
            }
        }
    }

    return remember(context, installer, unknownSourcesLauncher, onPermissionHintChanged, onInstallLaunchFailed) {
        { apkFile: File, fallbackBrowserUrl: String ->
            if (installer == null) {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, fallbackBrowserUrl.toUri()))
                }
            } else {
                when (
                    val result = installer.launchApkInstall(
                        context = context,
                        apkFile = apkFile,
                        fallbackBrowserUrl = fallbackBrowserUrl
                    )
                ) {
                    ApkInstallLaunchResult.LaunchedInstaller,
                    ApkInstallLaunchResult.OpenedBrowserFallback -> {
                        pendingInstall = null
                        onPermissionHintChanged(false)
                    }

                    is ApkInstallLaunchResult.NeedsUnknownSourcesPermission -> {
                        pendingInstall = apkFile to fallbackBrowserUrl
                        onPermissionHintChanged(true)
                        val launchedSettings = runCatching {
                            unknownSourcesLauncher.launch(result.settingsIntent)
                            true
                        }.getOrDefault(false)
                        if (!launchedSettings) {
                            installer.openInBrowser(context, fallbackBrowserUrl)
                        }
                    }

                    ApkInstallLaunchResult.Failed -> {
                        pendingInstall = null
                        onPermissionHintChanged(false)
                        onInstallLaunchFailed()
                    }
                }
            }
        }
    }
}
