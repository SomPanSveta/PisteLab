package app.pistelab.android.data.remote.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Outcome of attempting to launch the Android package installer for a downloaded PisteLab APK.
 */
sealed interface ApkInstallLaunchResult {
    data object LaunchedInstaller : ApkInstallLaunchResult
    data class NeedsUnknownSourcesPermission(val settingsIntent: Intent) : ApkInstallLaunchResult
    data object OpenedBrowserFallback : ApkInstallLaunchResult
    data object Failed : ApkInstallLaunchResult
}

/**
 * Launches Android's package installer via [FileProvider] (`ACTION_VIEW` with
 * `application/vnd.android.package-archive` and `FLAG_GRANT_READ_URI_PERMISSION`),
 * handles Android 8+ `canRequestPackageInstalls()` permission guidance, and provides
 * a clean browser fallback if the installer cannot be launched.
 */
@Singleton
class AppUpdateInstaller @Inject constructor(
    @param:ApplicationContext private val appContext: Context
) {

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${appContext.packageName}".toUri()
        )
    }

    fun createInstallApkIntent(apkFile: File): Intent {
        val contentUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Checks Android 8+ unknown-app-sources permission and launches the APK package installer.
     *
     * When [canRequestPackageInstalls] is false, returns [ApkInstallLaunchResult.NeedsUnknownSourcesPermission]
     * so the UI can launch the Settings intent via `ActivityResultLauncher` and auto-resume installation
     * once the user returns. If the install intent fails to launch, opens [fallbackBrowserUrl] in the
     * browser when provided.
     */
    fun launchApkInstall(
        context: Context,
        apkFile: File,
        fallbackBrowserUrl: String? = null
    ): ApkInstallLaunchResult {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return openBrowserFallbackOrFail(context, fallbackBrowserUrl)
        }

        if (!canRequestPackageInstalls()) {
            return ApkInstallLaunchResult.NeedsUnknownSourcesPermission(
                settingsIntent = createUnknownSourcesSettingsIntent()
            )
        }

        val launched = runCatching {
            val installIntent = createInstallApkIntent(apkFile).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)

        return if (launched) {
            ApkInstallLaunchResult.LaunchedInstaller
        } else {
            openBrowserFallbackOrFail(context, fallbackBrowserUrl)
        }
    }

    fun openInBrowser(context: Context, url: String): Boolean {
        if (url.isBlank()) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun openBrowserFallbackOrFail(
        context: Context,
        fallbackBrowserUrl: String?
    ): ApkInstallLaunchResult {
        if (!fallbackBrowserUrl.isNullOrBlank() && openInBrowser(context, fallbackBrowserUrl)) {
            return ApkInstallLaunchResult.OpenedBrowserFallback
        }
        return ApkInstallLaunchResult.Failed
    }

    companion object {
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
