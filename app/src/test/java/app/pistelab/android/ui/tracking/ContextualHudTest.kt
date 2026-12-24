package app.pistelab.android.ui.tracking

import app.pistelab.android.data.sensor.RecordingLifecycleStatus
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.ui.sos.buildMapsLink
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ContextualHudTest {

    @Test
    fun `lift served disciplines map activity state to focused hud`() {
        val rec = RecordingLifecycleStatus.RECORDING
        for (mode in listOf(SkiMode.ALPINE, SkiMode.SNOWBOARD, SkiMode.TELEMARK)) {
            assertEquals(HudContext.SKIING, HudContextResolver.resolve(rec, ActivityState.SKIING, mode))
            assertEquals(HudContext.LIFT, HudContextResolver.resolve(rec, ActivityState.LIFT, mode))
            assertEquals(HudContext.QUEUE, HudContextResolver.resolve(rec, ActivityState.QUEUE, mode))
            assertEquals(HudContext.OVERVIEW, HudContextResolver.resolve(rec, ActivityState.IDLE, mode))
        }
    }

    @Test
    fun `paused idle and human powered disciplines always keep the full overview`() {
        assertEquals(
            HudContext.OVERVIEW,
            HudContextResolver.resolve(RecordingLifecycleStatus.PAUSED, ActivityState.SKIING, SkiMode.ALPINE)
        )
        assertEquals(
            HudContext.OVERVIEW,
            HudContextResolver.resolve(RecordingLifecycleStatus.IDLE_READY, ActivityState.UNKNOWN, SkiMode.ALPINE)
        )
        for (mode in listOf(SkiMode.SKITOUR, SkiMode.CROSS_COUNTRY, SkiMode.SNOWSHOE)) {
            assertEquals(
                HudContext.OVERVIEW,
                HudContextResolver.resolve(RecordingLifecycleStatus.RECORDING, ActivityState.SKIING, mode)
            )
        }
    }

    @Test
    fun `run badge distinguishes personal record day best and none`() {
        // Beats all-time record and is the fastest today -> PR
        assertEquals(RunBadge.PERSONAL_RECORD, RunBadgeResolver.resolve(20f, 20f, 18f, 3))
        // Fastest today but history is faster -> day best (run >= 2)
        assertEquals(RunBadge.DAY_BEST, RunBadgeResolver.resolve(16f, 16f, 18f, 2))
        // First ever run of the first ever day is not flagged
        assertEquals(RunBadge.NONE, RunBadgeResolver.resolve(16f, 16f, 0f, 1))
        // Slower than an earlier run today
        assertEquals(RunBadge.NONE, RunBadgeResolver.resolve(12f, 16f, 18f, 4))
    }

    @Test
    fun `hold haptic ramp escalates in strength and length`() {
        val steps = HoldHapticRamp.stepFractions().size
        val amplitudes = (1..steps).map { HoldHapticRamp.amplitudeForStep(it, steps) }
        val durations = (1..steps).map { HoldHapticRamp.durationForStep(it, steps) }
        assertEquals(amplitudes.sorted(), amplitudes)
        assertEquals(durations.sorted(), durations)
        assertTrue(amplitudes.first() < amplitudes.last())
        assertEquals(255, amplitudes.last())
        assertTrue(amplitudes.all { it in 1..255 })
    }

    @Test
    fun `sos maps link always uses decimal dots even in slovak locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("sk-SK"))
            val link = buildMapsLink(49.0231, 19.5876)
            assertEquals("https://maps.google.com/?q=49.023100,19.587600", link)
        } finally {
            Locale.setDefault(previous)
        }
    }
}
