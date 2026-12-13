package app.pistelab.android.data.sensor

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.UserPreferences
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrackingNotificationThrottleTest {

    private val defaultPrefs = UserPreferences()

    @Test
    fun `throttles repeated ticks within throttle window when state is unchanged`() {
        val allowed = shouldEmitTrackingNotification(
            nowElapsedMs = 11_500L,
            lastNotifiedElapsedMs = 10_000L,
            throttleMs = 3_000L,
            currentStatus = RecordingLifecycleStatus.RECORDING,
            lastStatus = RecordingLifecycleStatus.RECORDING,
            currentActivityState = ActivityState.SKIING,
            lastActivityState = ActivityState.SKIING,
            currentRunCount = 2,
            lastRunCount = 2,
            currentPrefs = defaultPrefs,
            lastPrefs = defaultPrefs
        )

        assertFalse(allowed)
    }

    @Test
    fun `allows update once throttle window has elapsed`() {
        val allowed = shouldEmitTrackingNotification(
            nowElapsedMs = 13_000L,
            lastNotifiedElapsedMs = 10_000L,
            throttleMs = 3_000L,
            currentStatus = RecordingLifecycleStatus.RECORDING,
            lastStatus = RecordingLifecycleStatus.RECORDING,
            currentActivityState = ActivityState.SKIING,
            lastActivityState = ActivityState.SKIING,
            currentRunCount = 2,
            lastRunCount = 2,
            currentPrefs = defaultPrefs,
            lastPrefs = defaultPrefs
        )

        assertTrue(allowed)
    }

    @Test
    fun `bypasses throttle immediately on activity state, lifecycle status, run count, or prefs change`() {
        assertTrue(
            shouldEmitTrackingNotification(
                nowElapsedMs = 10_200L,
                lastNotifiedElapsedMs = 10_000L,
                throttleMs = 3_000L,
                currentStatus = RecordingLifecycleStatus.RECORDING,
                lastStatus = RecordingLifecycleStatus.RECORDING,
                currentActivityState = ActivityState.LIFT,
                lastActivityState = ActivityState.SKIING,
                currentRunCount = 2,
                lastRunCount = 2,
                currentPrefs = defaultPrefs,
                lastPrefs = defaultPrefs
            )
        )

        assertTrue(
            shouldEmitTrackingNotification(
                nowElapsedMs = 10_200L,
                lastNotifiedElapsedMs = 10_000L,
                throttleMs = 3_000L,
                currentStatus = RecordingLifecycleStatus.PAUSED,
                lastStatus = RecordingLifecycleStatus.RECORDING,
                currentActivityState = ActivityState.SKIING,
                lastActivityState = ActivityState.SKIING,
                currentRunCount = 2,
                lastRunCount = 2,
                currentPrefs = defaultPrefs,
                lastPrefs = defaultPrefs
            )
        )

        assertTrue(
            shouldEmitTrackingNotification(
                nowElapsedMs = 10_200L,
                lastNotifiedElapsedMs = 10_000L,
                throttleMs = 3_000L,
                currentStatus = RecordingLifecycleStatus.RECORDING,
                lastStatus = RecordingLifecycleStatus.RECORDING,
                currentActivityState = ActivityState.SKIING,
                lastActivityState = ActivityState.SKIING,
                currentRunCount = 3,
                lastRunCount = 2,
                currentPrefs = defaultPrefs,
                lastPrefs = defaultPrefs
            )
        )

        assertTrue(
            shouldEmitTrackingNotification(
                nowElapsedMs = 10_200L,
                lastNotifiedElapsedMs = 10_000L,
                throttleMs = 3_000L,
                currentStatus = RecordingLifecycleStatus.RECORDING,
                lastStatus = RecordingLifecycleStatus.RECORDING,
                currentActivityState = ActivityState.SKIING,
                lastActivityState = ActivityState.SKIING,
                currentRunCount = 2,
                lastRunCount = 2,
                currentPrefs = defaultPrefs.copy(measurementSystem = MeasurementSystem.IMPERIAL),
                lastPrefs = defaultPrefs
            )
        )

        assertTrue(
            shouldEmitTrackingNotification(
                nowElapsedMs = 10_200L,
                lastNotifiedElapsedMs = 10_000L,
                throttleMs = 3_000L,
                currentStatus = RecordingLifecycleStatus.RECORDING,
                lastStatus = RecordingLifecycleStatus.RECORDING,
                currentActivityState = ActivityState.SKIING,
                lastActivityState = ActivityState.SKIING,
                currentRunCount = 2,
                lastRunCount = 2,
                currentPrefs = defaultPrefs,
                lastPrefs = defaultPrefs,
                currentPisteId = "way/14",
                lastPisteId = "way/12"
            )
        )
    }
}
