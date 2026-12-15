package app.pistelab.android

import android.app.Application
import app.pistelab.android.data.backup.AutoBackupWorkScheduler
import app.pistelab.android.data.remote.SessionEnrichmentWorkScheduler
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
import app.pistelab.android.data.remote.update.AppUpdateChecker
import app.pistelab.android.data.sensor.TrackingSessionController
import app.pistelab.android.domain.repository.UserPreferencesRepository
import app.pistelab.android.ui.map.MapLibreInitializer
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    private val appInitScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        MapLibreInitializer.ensureInitialized(this)
        // Record first-install version & early-adopter flag once in DataStore (backed up via Android Auto Backup).
        appInitScope.launch {
            runCatching {
                userPreferencesRepository.recordFirstInstallIfUnset(
                    versionCode = BuildConfig.VERSION_CODE,
                    timestampMs = System.currentTimeMillis()
                )
            }
        }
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
