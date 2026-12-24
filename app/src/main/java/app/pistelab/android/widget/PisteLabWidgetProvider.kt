package app.pistelab.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.net.toUri
import app.pistelab.android.MainActivity
import app.pistelab.android.R
import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.data.sensor.TrackingNotificationHelper
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.repository.SkiSessionRepository
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.i18n.UnitFormatter
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PisteLabWidgetEntryPoint {
    fun trackingSessionController(): TrackingSessionController
    fun skiSessionRepository(): SkiSessionRepository
    fun userPreferencesRepository(): UserPreferencesRepository
}

/**
 * Glanceable home-screen summary widget showing live recording status or latest ski day KPIs,
 * with 1-tap shortcuts to Live Tracking and Mountain Rescue SOS.
 */
class PisteLabWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val views = buildRemoteViews(appContext)
                appWidgetIds.forEach { widgetId ->
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun buildRemoteViews(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_pistelab_summary)

        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(context, PisteLabWidgetEntryPoint::class.java)
        }.getOrNull()

        val prefs = runCatching {
            entryPoint?.userPreferencesRepository()?.userPreferences?.firstOrNull()
        }.getOrNull()
        val system = prefs?.measurementSystem ?: MeasurementSystem.METRIC

        val snap = entryPoint?.trackingSessionController()?.snapshot?.value
        val isActive = snap != null && (
            snap.status == RecordingLifecycleStatus.RECORDING ||
                snap.status == RecordingLifecycleStatus.PAUSED
            )

        if (isActive) {
            val activeSnap = snap!!
            val statusText = if (activeSnap.status == RecordingLifecycleStatus.PAUSED) {
                context.getString(R.string.state_badge_paused)
            } else {
                context.getString(R.string.widget_status_recording)
            }
            val dist = UnitFormatter.formatDistance(activeSnap.skiDistanceMeters, system)
            val descent = UnitFormatter.formatAltitude(activeSnap.totalDescentMeters, system)
            views.setTextViewText(R.id.widget_status_badge, statusText)
            views.setTextViewText(
                R.id.widget_kpi_distance_value,
                "${dist.numericText} ${context.getString(dist.unitResId)}"
            )
            views.setTextViewText(
                R.id.widget_kpi_descent_value,
                "${descent.numericText} ${context.getString(descent.unitResId)}"
            )
            views.setTextViewText(R.id.widget_kpi_runs_value, activeSnap.runCount.toString())
            views.setTextViewText(
                R.id.widget_btn_primary,
                context.getString(R.string.widget_action_open_live)
            )
        } else {
            val latestSession = runCatching {
                entryPoint?.skiSessionRepository()?.observeAllSessions()?.firstOrNull()
                    ?.firstOrNull { !it.isRecording }
            }.getOrNull()

            if (latestSession != null) {
                val dist = UnitFormatter.formatDistance(latestSession.skiDistanceMeters, system)
                val descent = UnitFormatter.formatAltitude(latestSession.totalDescentMeters, system)
                views.setTextViewText(
                    R.id.widget_status_badge,
                    latestSession.resortName ?: context.getString(R.string.widget_status_last_day)
                )
                views.setTextViewText(
                    R.id.widget_kpi_distance_value,
                    "${dist.numericText} ${context.getString(dist.unitResId)}"
                )
                views.setTextViewText(
                    R.id.widget_kpi_descent_value,
                    "${descent.numericText} ${context.getString(descent.unitResId)}"
                )
                views.setTextViewText(R.id.widget_kpi_runs_value, latestSession.runCount.toString())
            } else {
                val dash = context.getString(R.string.value_placeholder_dash)
                views.setTextViewText(
                    R.id.widget_status_badge,
                    context.getString(R.string.widget_status_ready)
                )
                views.setTextViewText(R.id.widget_kpi_distance_value, dash)
                views.setTextViewText(R.id.widget_kpi_descent_value, dash)
                views.setTextViewText(R.id.widget_kpi_runs_value, dash)
            }
            views.setTextViewText(
                R.id.widget_btn_primary,
                context.getString(R.string.widget_action_open_tracking)
            )
        }

        val openTrackingIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "pistelab://tracking".toUri()
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openTrackingPi = PendingIntent.getActivity(
            context,
            REQ_OPEN_TRACKING,
            openTrackingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openSosIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "pistelab://sos".toUri()
            putExtra(TrackingNotificationHelper.EXTRA_OPEN_SOS, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openSosPi = PendingIntent.getActivity(
            context,
            REQ_OPEN_SOS,
            openSosIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        views.setOnClickPendingIntent(R.id.widget_root, openTrackingPi)
        views.setOnClickPendingIntent(R.id.widget_btn_primary, openTrackingPi)
        views.setOnClickPendingIntent(R.id.widget_btn_sos, openSosPi)
        return views
    }

    companion object {
        private const val REQ_OPEN_TRACKING = 4101
        private const val REQ_OPEN_SOS = 4102

        fun requestUpdate(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val manager = AppWidgetManager.getInstance(appContext)
                val component = ComponentName(appContext, PisteLabWidgetProvider::class.java)
                val ids = manager.getAppWidgetIds(component)
                if (ids.isEmpty()) return
                val intent = Intent(appContext, PisteLabWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                appContext.sendBroadcast(intent)
            }
        }
    }
}
