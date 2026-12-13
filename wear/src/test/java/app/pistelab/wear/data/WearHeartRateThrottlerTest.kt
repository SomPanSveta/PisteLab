package app.pistelab.wear.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WearHeartRateThrottlerTest {

    @Test
    fun `rejects non-physiological and non-finite BPM readings`() {
        val throttler = WearHeartRateThrottler()
        assertNull(throttler.accept(Float.NaN, 1_000L))
        assertNull(throttler.accept(0f, 1_000L))
        assertNull(throttler.accept(29, 1_000L))
        assertNull(throttler.accept(241, 1_000L))
    }

    @Test
    fun `throttles steady HR, bypasses on significant delta, and emits periodic heartbeat`() {
        val throttler = WearHeartRateThrottler(
            minIntervalMs = 3_000L,
            significantDeltaBpm = 4,
            deltaMinIntervalMs = 1_500L,
            maxHeartbeatIntervalMs = 8_000L
        )

        // First valid reading emits immediately
        val first = throttler.accept(120, 10_000L)
        assertEquals(WearHeartRateSample(120, 10_000L), first)

        // Small change within min interval is throttled
        assertNull(throttler.accept(121, 11_000L))

        // Large jump (>= 4 bpm) after deltaMinIntervalMs emits early
        val jump = throttler.accept(126, 11_600L)
        assertEquals(WearHeartRateSample(126, 11_600L), jump)

        // Identical BPM at minIntervalMs still throttled until heartbeat interval
        assertNull(throttler.accept(126, 15_000L))

        // Heartbeat emits once maxHeartbeatIntervalMs elapses even if BPM unchanged
        val heartbeat = throttler.accept(126, 19_700L)
        assertEquals(WearHeartRateSample(126, 19_700L), heartbeat)

        // Different BPM after minIntervalMs emits
        val next = throttler.accept(128, 22_800L)
        assertEquals(WearHeartRateSample(128, 22_800L), next)

        // Reset allows immediate re-emission
        throttler.reset()
        assertNotNull(throttler.accept(128, 22_900L))
    }
}
