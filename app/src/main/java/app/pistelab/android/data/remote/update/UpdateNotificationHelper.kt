package app.pistelab.android.data.remote.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import app.pistelab.android.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts a localized Android system notification when a newer PisteLab GitHub Release APK is
 * available, with direct 1-tap Download and Release Notes actions.
 */
@Singleton
class UpdateNotificationHelper @Inject constructor(
    @param:ApplicationContext private val appContext: Context
) {

    private val notificationManager: NotificationManager? =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun ensureChannelExists() {
        val manager = notificationManager ?: return
        val localized = createLocalizedContext()
        val channel = NotificationChannel(
            CHANNEL_ID,
            localized.getString(R.string.notif_channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = localized.getString(R.string.notif_channel_updates_desc)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun showUpdateAvailableNotification(update: AvailableAppUpdate): Boolean {
        val manager = notificationManager ?: return false
        if (!canPostNotifications()) return false

        ensureChannelExists()
        val ctx = createLocalizedContext()

        val displayVersion = "v${update.versionName}"
        val title = ctx.getString(R.string.update_available_title, displayVersion)
        val defaultBody = ctx.getString(R.string.update_available_notif_body, displayVersion)
        val expandedBody = if (update.releaseSummary.isNotBlank()) {
            "$defaultBody\n${update.releaseSummary}"
        } else {
            defaultBody
        }

        val downloadIntent = Intent(Intent.ACTION_VIEW, update.directApkUrl.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val downloadPendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_DOWNLOAD_APK,
            downloadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notesIntent = Intent(Intent.ACTION_VIEW, update.releasePageUrl.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val notesPendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_RELEASE_NOTES,
            notesIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pistelab)
            .setContentTitle(title)
            .setContentText(defaultBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedBody))
            .setContentIntent(downloadPendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addAction(
                0,
                ctx.getString(R.string.update_download_action),
                downloadPendingIntent
            )
            .addAction(
                0,
                ctx.getString(R.string.update_release_notes_action),
                notesPendingIntent
            )
            .build()

        return runCatching {
            manager.notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return runCatching {
            NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    private fun resolveActiveLocale(): Locale {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        return if (!appLocales.isEmpty) {
            appLocales[0] ?: Locale.getDefault()
        } else {
            Locale.getDefault()
        }
    }

    private fun createLocalizedContext(locale: Locale = resolveActiveLocale()): Context {
        val config = Configuration(appContext.resources.configuration)
        config.setLocale(locale)
        return appContext.createConfigurationContext(config)
    }

    companion object {
        const val CHANNEL_ID = "pistelab_app_updates"
        const val NOTIFICATION_ID = 1002

        private const val REQUEST_CODE_DOWNLOAD_APK = 301
        private const val REQUEST_CODE_RELEASE_NOTES = 302
    }
}
