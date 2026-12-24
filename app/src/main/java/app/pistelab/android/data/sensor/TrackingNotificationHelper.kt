package app.pistelab.android.data.sensor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.text.format.DateFormat
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import app.pistelab.android.MainActivity
import app.pistelab.android.R
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.UserPreferences
import app.pistelab.android.ui.i18n.OsmPisteDifficulty
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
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

    @Volatile
    private var cachedLocale: Locale? = null

    @Volatile
    private var cachedLocalizedContext: Context? = null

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

        val carDriveChannel = NotificationChannel(
            CAR_DRIVE_CHANNEL_ID,
            localized.getString(R.string.notif_channel_car_drive_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = localized.getString(R.string.notif_channel_car_drive_desc)
            setShowBadge(true)
        }
        manager.createNotificationChannel(carDriveChannel)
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
        val lastRunLine = if (lastRun != null) {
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

        val livePisteLine = formatLivePisteNotificationLine(
            snapshot = snapshot,
            prefs = prefs,
            locale = locale,
            ctx = ctx
        )
        val contentText = livePisteLine ?: lastRunLine
        val bigText = if (livePisteLine != null && lastRun != null) {
            "$livePisteLine\n$lastRunLine"
        } else {
            contentText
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
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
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

    fun showCarDriveAlertNotification(carDriveStartTimestampMs: Long) {
        val manager = notificationManager ?: return
        ensureChannelExists()
        val locale = resolveActiveLocale()
        val ctx = createLocalizedContext(locale)
        val is24Hour = DateFormat.is24HourFormat(appContext)
        val startedAtText = UnitFormatter.formatTime(
            epochMs = carDriveStartTimestampMs,
            is24Hour = is24Hour,
            locale = locale
        )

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
            REQUEST_CODE_CAR_OPEN_TRACKING,
            openTrackingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopAndTrimIntent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_STOP_AND_TRIM_CAR_DRIVE
            putExtra(TrackingForegroundService.EXTRA_CAR_DRIVE_START_MS, carDriveStartTimestampMs)
        }
        val stopAndTrimPendingIntent = PendingIntent.getService(
            appContext,
            REQUEST_CODE_CAR_STOP_AND_TRIM,
            stopAndTrimIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val keepRecordingIntent = Intent(appContext, TrackingForegroundService::class.java).apply {
            action = TrackingForegroundService.ACTION_KEEP_RECORDING_CAR_DRIVE
        }
        val keepRecordingPendingIntent = PendingIntent.getService(
            appContext,
            REQUEST_CODE_CAR_KEEP_RECORDING,
            keepRecordingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = ctx.getString(R.string.car_drive_alert_title)
        val body = ctx.getString(R.string.car_drive_alert_body_format, startedAtText)

        val notification = NotificationCompat.Builder(appContext, CAR_DRIVE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pistelab)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(contentPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(false)
            .addAction(
                0,
                ctx.getString(R.string.car_drive_action_stop_and_trim),
                stopAndTrimPendingIntent
            )
            .addAction(
                0,
                ctx.getString(R.string.car_drive_action_keep_recording),
                keepRecordingPendingIntent
            )
            .build()

        runCatching {
            manager.notify(CAR_DRIVE_NOTIFICATION_ID, notification)
        }
    }

    fun cancelCarDriveAlertNotification() {
        val manager = notificationManager ?: return
        runCatching {
            manager.cancel(CAR_DRIVE_NOTIFICATION_ID)
        }
    }

    private fun formatLivePisteNotificationLine(
        snapshot: LiveTelemetrySnapshot,
        prefs: UserPreferences,
        locale: Locale,
        ctx: Context
    ): String? {
        if (snapshot.status != RecordingLifecycleStatus.RECORDING) return null
        val piste = snapshot.livePisteContext ?: return null

        val speedText = UnitFormatter.formatDetailSpeed(
            speedMps = snapshot.currentSpeedMps,
            preference = prefs.measurementSystem,
            locale = locale
        ).toUiText().asString(ctx)

        if (piste.isLift) {
            val liftName = piste.displayLabel.ifBlank { ctx.getString(R.string.state_badge_lift) }
            val secondary = if (snapshot.currentSpeedMps >= 0.5f) {
                speedText
            } else {
                ctx.getString(R.string.state_badge_lift)
            }
            return ctx.getString(R.string.notif_live_piste_speed_format, liftName, secondary)
        }

        val diffSpec = PisteDifficultyMapper.map(
            rawOsmTag = piste.rawDifficultyTag,
            schemePreference = prefs.pisteColorScheme,
            latitude = snapshot.latestLatitude,
            longitude = snapshot.latestLongitude,
            fallbackLocale = locale
        )
        val hasKnownDifficulty = diffSpec.difficulty != OsmPisteDifficulty.UNKNOWN
        val diffLabel = diffSpec.label.asString(ctx)
        val pisteName = piste.displayLabel

        return when {
            pisteName.isNotBlank() && hasKnownDifficulty -> {
                ctx.getString(
                    R.string.notif_live_piste_with_diff_speed_format,
                    pisteName,
                    diffLabel,
                    speedText
                )
            }
            pisteName.isNotBlank() -> {
                ctx.getString(R.string.notif_live_piste_speed_format, pisteName, speedText)
            }
            hasKnownDifficulty -> {
                ctx.getString(R.string.notif_live_piste_speed_format, diffLabel, speedText)
            }
            else -> null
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
        val existingCtx = cachedLocalizedContext
        if (existingCtx != null && cachedLocale == locale) {
            return existingCtx
        }
        val config = Configuration(appContext.resources.configuration)
        config.setLocale(locale)
        return appContext.createConfigurationContext(config).also { created ->
            cachedLocale = locale
            cachedLocalizedContext = created
        }
    }

    companion object {
        const val CHANNEL_ID = "pistelab_live_tracking"
        const val CAR_DRIVE_CHANNEL_ID = "pistelab_car_drive_alert"
        const val NOTIFICATION_ID = 1001
        const val CAR_DRIVE_NOTIFICATION_ID = 1002
        const val EXTRA_OPEN_SOS = "extra_open_sos"

        private const val REQUEST_CODE_OPEN_TRACKING = 201
        private const val REQUEST_CODE_OPEN_SOS = 202
        private const val REQUEST_CODE_TOGGLE_PAUSE = 203
        private const val REQUEST_CODE_CAR_OPEN_TRACKING = 204
        private const val REQUEST_CODE_CAR_STOP_AND_TRIM = 205
        private const val REQUEST_CODE_CAR_KEEP_RECORDING = 206
    }
}
