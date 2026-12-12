package app.pistelab.android

import android.app.Application
import app.pistelab.android.data.remote.osm.OsmPisteMatchingService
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

    override fun onCreate() {
        super.onCreate()
        MapLibreInitializer.ensureInitialized(this)
        // Detect any unfinished session left if Android killed the process mid-recording so
        // LiveTrackingScreen can offer "Resume recording" or "Finish & Save".
        trackingSessionController.detectInterruptedSessionOnStartup()
        // Heals ski days saved offline: matches pistes on launch and when internet returns.
        osmPisteMatchingService.startAutoSync()
    }
}
