package app.pistelab.android.data.sensor

import android.annotation.SuppressLint
import android.util.Log
import app.pistelab.android.BuildConfig

/**
 * Release-safe application logger that silences diagnostic output in release builds and keeps
 * Android Lint (`LogNotTimber`) clean without adding third-party logging dependencies.
 */
object AppLogger {

    @SuppressLint("LogNotTimber")
    fun error(tag: String, message: String, throwable: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            if (throwable != null) {
                Log.e(tag, message, throwable)
            } else {
                Log.e(tag, message)
            }
        }
    }
}
