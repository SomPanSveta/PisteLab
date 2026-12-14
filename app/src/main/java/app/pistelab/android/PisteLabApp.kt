package app.pistelab.android

import android.app.Application
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.remote.SessionEnrichmentWorkScheduler
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.update.AppUpdateChecker
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.ui.map.MapLibreInitializer
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PisteLabApp : Application() {

    @Inject
    lateinit var trackingSessionController: TrackingSessionController

    @Inject
    lateinit var osmPisteMatchingService: OsmPisteMatchingService

    @Inject
    lateinit var sessionEnrichmentWorkScheduler: SessionEnrichmentWorkScheduler

    @Inject
    lateinit var appUpdateChecker: AppUpdateChecker

    @Inject
    lateinit var autoBackupWorkScheduler: AutoBackupWorkScheduler

    override fun onCreate() {
        super.onCreate()
        MapLibreInitializer.ensureInitialized(this)
        // Detect any unfinished session left if Android killed the process mid-recording so
        // LiveTrackingScreen can offer "Resume recording" or "Finish & Save".
        trackingSessionController.detectInterruptedSessionOnStartup()
        // Heals ski days saved offline: matches pistes on launch and schedules WorkManager
        // enrichment (weather + DEM + OSM) that survives app/process exit.
        osmPisteMatchingService.startAutoSync()
        sessionEnrichmentWorkScheduler.enqueuePendingSweep()
        // Reconcile 24h Automatic Cloud Backup periodic WorkManager schedule from persisted config.
        autoBackupWorkScheduler.syncPeriodicScheduleOnStartup()
        // Silently checks GitHub Releases on every app launch (using conditional ETag / 304) and notifies when a newer APK is ready.
        appUpdateChecker.checkOnAppLaunch()
    }
}
