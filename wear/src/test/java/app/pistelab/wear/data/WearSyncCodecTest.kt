package app.pistelab.wear.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WearSyncCodecTest {

    @Test
    fun `decodes phone snapshot payload with all fields accurately`() {
        val phoneJson = """
            {"isRecording":true,"isPaused":false,"activityState":"SKIING","currentSpeedMs":15.5,"maxSpeedMs":22.2,"verticalDropM":1250,"cleanDistanceM":8420.5,"runsCount":5,"altitudeM":1950,"heartRateBpm":154,"currentPisteLabel":"11 FIS","unitSystem":"METRIC","updatedAtEpochMs":1736000000000}
        """.trimIndent()

        val decoded = WearSyncCodec.decodeSnapshot(phoneJson)
        assertEquals(
            WearLiveTelemetrySnapshot(
                isRecording = true,
                isPaused = false,
                activityState = WearLiveTelemetrySnapshot.STATE_SKIING,
                currentSpeedMs = 15.5,
                maxSpeedMs = 22.2,
                verticalDropM = 1250.0,
                cleanDistanceM = 8420.5,
                runsCount = 5,
                altitudeM = 1950.0,
                heartRateBpm = 154,
                currentPisteLabel = "11 FIS",
                unitSystem = WearLiveTelemetrySnapshot.UNIT_METRIC,
                updatedAtEpochMs = 1736000000000L
            ),
            decoded
        )
    }

    @Test
    fun `handles missing fields and unknown future keys safely`() {
        val partial = """{"isRecording":false,"runsCount":2,"futureNested":{"a":1},"unitSystem":"imperial"}"""
        val decoded = WearSyncCodec.decodeSnapshot(partial)
        assertEquals(false, decoded?.isRecording)
        assertEquals(2, decoded?.runsCount)
        assertEquals(WearLiveTelemetrySnapshot.UNIT_IMPERIAL, decoded?.unitSystem)
        assertEquals(WearLiveTelemetrySnapshot.STATE_IDLE, decoded?.activityState)
        assertNull(decoded?.heartRateBpm)
    }

    @Test
    fun `round-trips commands and validates physiological heart rate range`() {
        WearControlCommand.entries.forEach { cmd ->
            assertEquals(cmd, WearSyncCodec.decodeCommand(WearSyncCodec.encodeCommand(cmd)))
        }

        assertNull(WearSyncCodec.encodeHeartRateSample(WearHeartRateSample(25, 1_000L)))
        assertNull(WearSyncCodec.encodeHeartRateSample(WearHeartRateSample(245, 1_000L)))
        val valid = WearHeartRateSample(bpm = 138, timestampEpochMs = 1_736_111_222_000L)
        assertEquals(valid, WearSyncCodec.decodeHeartRateSample(WearSyncCodec.encodeHeartRateSample(valid)))
    }

    @Test
    fun `round-trips skiMode backward-compatibly and exposes standalone sync constants`() {
        val snap = WearLiveTelemetrySnapshot(
            isRecording = true,
            skiMode = "SKITOUR"
        )
        val decoded = WearSyncCodec.decodeSnapshot(WearSyncCodec.encodeSnapshot(snap))
        assertEquals("SKITOUR", decoded?.skiMode)
        assertEquals(
            WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE,
            WearSyncCodec.decodeSnapshot("""{"isRecording":false}""")?.skiMode
        )

        assertEquals("/pistelab/standalone_session/", WearSyncCodec.PATH_STANDALONE_SESSION_PREFIX)
        assertEquals("/pistelab/standalone_ack", WearSyncCodec.PATH_STANDALONE_ACK)
        assertEquals("track_gzip", WearSyncCodec.DATA_KEY_TRACK_ASSET)
        assertEquals("session_id", WearSyncCodec.DATA_KEY_SESSION_ID)
    }

    @Test
    fun `round-trips safetyAlertText and safetyAlertCritical with backward compatibility`() {
        val critical = WearLiveTelemetrySnapshot(
            isRecording = true,
            safetyAlertText = "Chopok A2 wind hold",
            safetyAlertCritical = true
        )
        val encodedCritical = WearSyncCodec.encodeSnapshot(critical)
        val decodedCritical = WearSyncCodec.decodeSnapshot(encodedCritical)
        assertEquals("Chopok A2 wind hold", decodedCritical?.safetyAlertText)
        assertEquals(true, decodedCritical?.safetyAlertCritical)

        val warning = WearLiveTelemetrySnapshot(
            isRecording = true,
            safetyAlertText = "Last lift in 20 min",
            safetyAlertCritical = false
        )
        val encodedWarning = WearSyncCodec.encodeSnapshot(warning)
        assertEquals(false, encodedWarning.contains("safetyAlertCritical"))
        val decodedWarning = WearSyncCodec.decodeSnapshot(encodedWarning)
        assertEquals("Last lift in 20 min", decodedWarning?.safetyAlertText)
        assertEquals(false, decodedWarning?.safetyAlertCritical)

        val legacy = WearSyncCodec.decodeSnapshot("""{"isRecording":true}""")
        assertNull(legacy?.safetyAlertText)
        assertEquals(false, legacy?.safetyAlertCritical)
    }
}
