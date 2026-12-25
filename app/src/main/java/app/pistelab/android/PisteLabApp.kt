package app.pistelab.android

import android.app.Application
import app.pistelab.android.di.StartupPrewarmer
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PisteLabApp : Application() {

    @Inject
    lateinit var startupPrewarmer: StartupPrewarmer

    override fun onCreate() {
        super.onCreate()
        startupPrewarmer.onApplicationCreated()
    }
}
