package app.pistelab.android.data.sensor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import app.pistelab.android.MainActivity
import app.pistelab.android.R
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.i18n.asString
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TrackingNotificationHelper @Inject constructor(
    @param:ApplicationContext private val appContext: Context
) {

    private val notificationManager: NotificationManager? =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    fun ensureChannelExists() {
        val manager = notificationManager ?: return
        val localized = createLocalizedContext()
        val channel = NotificationChannel(
            CHANNEL_ID,
            localized.getString(R.string.notif_channel_tracking_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = localized.getString(R.string.notif_channel_tracking_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun buildNotification(
        snapshot: LiveTelemetrySnapshot,
        prefs: UserPreferences
    ): Notification {
        val locale = resolveActiveLocale()
        val ctx = createLocalizedContext(locale)

        val stateLabel = when (snapshot.status) {
            RecordingLifecycleStatus.PAUSED -> ctx.getString(R.string.state_badge_paused)
            RecordingLifecycleStatus.SAVING -> ctx.getString(R.string.state_badge_saving)
            RecordingLifecycleStatus.IDLE_READY -> ctx.getString(R.string.state_badge_ready)
            RecordingLifecycleStatus.RECORDING -> when (snapshot.activityState) {
                ActivityState.SKIING -> ctx.getString(R.string.state_badge_skiing)
                ActivityState.SKINNING -> ctx.getString(R.string.state_badge_skinning)
                ActivityState.LIFT -> ctx.getString(R.string.state_badge_lift)
                ActivityState.QUEUE -> ctx.getString(R.string.state_badge_queue)
                ActivityState.IDLE, ActivityState.UNKNOWN -> ctx.getString(R.string.state_badge_idle)
            }
        }

        val distText = UnitFormatter.formatDistance(
            meters = snapshot.skiDistanceMeters,
            preference = prefs.measurementSystem,
            locale = locale
        ).toUiText().asString(ctx)

        val dropText = UnitFormatter.formatAltitude(
            meters = snapshot.totalDescentMeters,
            preference = prefs.measurementSystem,
            locale = locale
        ).toUiText().asString(ctx)

        val title = ctx.getString(R.string.notif_title_active, stateLabel, distText, dropText)

        val lastRun = snapshot.lastCompletedRun
        val body = if (lastRun != null) {
            val runDist = UnitFormatter.formatDistance(
                meters = lastRun.distanceMeters,
                preference = prefs.measurementSystem,
                locale = locale
            ).toUiText().asString(ctx)
            val runMaxSpeed = UnitFormatter.formatLiveSpeed(
                speedMps = lastRun.maxSpeedMps,
                preference = prefs.measurementSystem,
                locale = locale
            ).toUiText().asString(ctx)
            val runDrop = UnitFormatter.formatAltitude(
                meters = lastRun.verticalDropMeters,
                preference = prefs.measurementSystem,
                locale = locale
            ).toUiText().asString(ctx)
            ctx.getString(
                R.string.notif_body_last_run,
                lastRun.runNumber,
                runDist,
                runMaxSpeed,
                runDrop
            )
        } else {
            ctx.getString(R.string.notif_body_waiting_first_run)
        }

        val openTrackingIntent = Intent(
            Intent.ACTION_VIEW,
            "pistelab://tracking".toUri(),
            appContext,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_OPEN_TRACKING,
            openTrackingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openSosIntent = Intent(
            Intent.ACTION_VIEW,
            "pistelab://sos".toUri(),
            appContext,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SOS, true)
        }
        val sosPendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_OPEN_SOS,
            openSosIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isPaused = snapshot.status == RecordingLifecycleStatus.PAUSED
        val togglePauseIntent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = if (isPaused) {
                TrackingForegroundService.ACTION_RESUME
            } else {
                TrackingForegroundService.ACTION_PAUSE
            }
        }
        val togglePausePendingIntent = PendingIntent.getService(
            appContext,
            REQUEST_CODE_TOGGLE_PAUSE,
            togglePauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseActionLabel = if (isPaused) {
            ctx.getString(R.string.notif_action_resume)
        } else {
            ctx.getString(R.string.notif_action_pause)
        }

        return NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pistelab)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                0,
                pauseActionLabel,
                togglePausePendingIntent
            )
            .addAction(
                0,
                ctx.getString(R.string.notif_action_sos),
                sosPendingIntent
            )
            .build()
    }

    fun updateNotification(
        snapshot: LiveTelemetrySnapshot,
        prefs: UserPreferences
    ) {
        val manager = notificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildNotification(snapshot, prefs))
        }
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
        const val CHANNEL_ID = "pistelab_live_tracking"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_OPEN_SOS = "extra_open_sos"

        private const val REQUEST_CODE_OPEN_TRACKING = 201
        private const val REQUEST_CODE_OPEN_SOS = 202
        private const val REQUEST_CODE_TOGGLE_PAUSE = 203
    }
}
