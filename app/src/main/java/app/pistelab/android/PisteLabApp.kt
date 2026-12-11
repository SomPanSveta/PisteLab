package app.pistelab.android

import android.app.Application
import app.pistelab.android.ui.map.MapLibreInitializer
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PisteLabApp : Application() {

    override fun onCreate() {
        super.onCreate()
        MapLibreInitializer.ensureInitialized(this)
    }
}
