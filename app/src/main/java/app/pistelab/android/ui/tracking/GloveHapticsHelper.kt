package app.pistelab.android.ui.tracking

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Tactile haptic helper tailored for winter glove operation and blind pocket feedback.
 */
object GloveHapticsHelper {

    fun tickAction(context: Context) {
        vibrateSafely(context) {
            VibrationEffect.createOneShot(38L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
    }

    fun tickHoldMidpoint(context: Context) {
        vibrateSafely(context) {
            VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
    }

    fun confirmStrongDoublePulse(context: Context) {
        vibrateSafely(context) {
            VibrationEffect.createWaveform(longArrayOf(0L, 65L, 70L, 95L), -1)
        }
    }

    private inline fun vibrateSafely(
        context: Context,
        effectProvider: () -> VibrationEffect
    ) {
        runCatching {
            val vibrator = obtainVibrator(context) ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(effectProvider())
        }
    }

    private fun obtainVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}
