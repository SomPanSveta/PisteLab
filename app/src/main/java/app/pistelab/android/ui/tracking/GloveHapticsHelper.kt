package app.pistelab.android.ui.tracking

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    /**
     * Progressively stronger pulse while a long-press button is held: each [step] (1-based) of
     * [totalSteps] is longer and, on devices with amplitude control, stronger than the last.
     */
    fun holdRampTick(context: Context, step: Int, totalSteps: Int) {
        val durationMs = HoldHapticRamp.durationForStep(step, totalSteps)
        val amplitude = HoldHapticRamp.amplitudeForStep(step, totalSteps)
        runCatching {
            val vibrator = obtainVibrator(context) ?: return
            if (!vibrator.hasVibrator()) return
            val effect = if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(durationMs, amplitude)
            } else {
                VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            vibrator.vibrate(effect)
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

/** Pure description of the escalating hold-to-confirm vibration pattern (unit-testable). */
object HoldHapticRamp {
    private const val MIN_AMPLITUDE = 80
    private const val MAX_AMPLITUDE = 255
    private const val BASE_DURATION_MS = 30L
    private const val DURATION_STEP_MS = 15L

    /** Fractions of the hold time at which a tick fires (25 %, 50 %, 75 %). */
    fun stepFractions(): List<Float> = listOf(0.25f, 0.5f, 0.75f)

    fun amplitudeForStep(step: Int, totalSteps: Int): Int {
        if (totalSteps <= 1) return MAX_AMPLITUDE
        val clamped = step.coerceIn(1, totalSteps)
        return MIN_AMPLITUDE + (MAX_AMPLITUDE - MIN_AMPLITUDE) * (clamped - 1) / (totalSteps - 1)
    }

    fun durationForStep(step: Int, totalSteps: Int): Long {
        val clamped = step.coerceIn(1, totalSteps.coerceAtLeast(1))
        return BASE_DURATION_MS + DURATION_STEP_MS * (clamped - 1)
    }
}

/** Launches the escalating tick pattern for a hold gesture lasting [holdMs]; cancel on release. */
fun CoroutineScope.launchHoldHapticRamp(context: Context, holdMs: Long): Job = launch {
    val fractions = HoldHapticRamp.stepFractions()
    var elapsedMs = 0L
    fractions.forEachIndexed { index, fraction ->
        val targetMs = (holdMs * fraction).toLong()
        delay((targetMs - elapsedMs).coerceAtLeast(0L))
        elapsedMs = targetMs
        GloveHapticsHelper.holdRampTick(context, index + 1, fractions.size)
    }
}