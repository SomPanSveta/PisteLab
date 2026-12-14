package app.pistelab.android.domain.wear

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WearSyncCodecTest {

    @Test
    fun `snapshot round-trips deterministically with all fields and special characters`() {
        val original = WearLiveTelemetrySnapshot(
            isRecording = true,
            isPaused = false,
            activityState = WearLiveTelemetrySnapshot.STATE_SKIING,
            currentSpeedMs = 18.75,
            maxSpeedMs = 24.3,
            verticalDropM = 1_842.5,
            cleanDistanceM = 14_320.25,
            runsCount = 7,
            altitudeM = 2_024.0,
            heartRateBpm = 148,
            currentPisteLabel = "1a Pretekárska \"Chopok\"",
            unitSystem = WearLiveTelemetrySnapshot.UNIT_METRIC,
            updatedAtEpochMs = 1_736_000_123_456L
        )

        val encoded = WearSyncCodec.encodeSnapshot(original)
        val encodedAgain = WearSyncCodec.encodeSnapshot(original)
        assertEquals(encoded, encodedAgain, "Encoding must be deterministic")

        val decoded = WearSyncCodec.decodeSnapshot(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun `snapshot handles missing fields, unknown fields, and nested objects safely`() {
        val partialJson = """
            {
              "isRecording": true,
              "activityState": "skinning",
              "runsCount": 3,
              "unitSystem": "IMPERIAL",
              "unknownFutureField": 999,
              "nestedExtra": {"foo": [1, 2, "bar"]},
              "heartRateBpm": null
            }
        """.trimIndent()

        val decoded = WearSyncCodec.decodeSnapshot(partialJson)
        assertEquals(
            WearLiveTelemetrySnapshot(
                isRecording = true,
                isPaused = false,
                activityState = WearLiveTelemetrySnapshot.STATE_SKINNING,
                currentSpeedMs = 0.0,
                maxSpeedMs = 0.0,
                verticalDropM = 0.0,
                cleanDistanceM = 0.0,
                runsCount = 3,
                altitudeM = 0.0,
                heartRateBpm = null,
                currentPisteLabel = null,
                unitSystem = WearLiveTelemetrySnapshot.UNIT_IMPERIAL,
                updatedAtEpochMs = 0L
            ),
            decoded
        )
    }

    @Test
    fun `snapshot sanitizes out-of-range heart rate, non-finite values, and invalid state`() {
        val dirty = WearLiveTelemetrySnapshot(
            isRecording = true,
            isPaused = false,
            activityState = "TELEPORTING",
            currentSpeedMs = Double.NaN,
            maxSpeedMs = -12.0,
            verticalDropM = Double.POSITIVE_INFINITY,
            cleanDistanceM = -100.0,
            runsCount = -4,
            altitudeM = -50.0,
            heartRateBpm = 295,
            currentPisteLabel = "   ",
            unitSystem = "UNKNOWN_UNIT",
            updatedAtEpochMs = -10L
        )

        val decoded = WearSyncCodec.decodeSnapshot(WearSyncCodec.encodeSnapshot(dirty))
        assertEquals(
            WearLiveTelemetrySnapshot(
                isRecording = true,
                isPaused = false,
                activityState = WearLiveTelemetrySnapshot.STATE_IDLE,
                currentSpeedMs = 0.0,
                maxSpeedMs = 0.0,
                verticalDropM = 0.0,
                cleanDistanceM = 0.0,
                runsCount = 0,
                altitudeM = -50.0,
                heartRateBpm = null,
                currentPisteLabel = null,
                unitSystem = WearLiveTelemetrySnapshot.UNIT_METRIC,
                updatedAtEpochMs = 0L
            ),
            decoded
        )
    }

    @Test
    fun `malformed JSON returns null safely`() {
        assertNull(WearSyncCodec.decodeSnapshot(null))
        assertNull(WearSyncCodec.decodeSnapshot(""))
        assertNull(WearSyncCodec.decodeSnapshot("{not valid json"))
        assertNull(WearSyncCodec.decodeSnapshot("[]"))
        assertNull(WearSyncCodec.decodeCommand("{bad"))
        assertNull(WearSyncCodec.decodeHeartRateSample("{bad"))
    }

    @Test
    fun `control commands round-trip and accept raw or lowercase names`() {
        WearControlCommand.entries.forEach { cmd ->
            val encoded = WearSyncCodec.encodeCommand(cmd)
            assertEquals(cmd, WearSyncCodec.decodeCommand(encoded))
        }
        assertEquals(WearControlCommand.PAUSE, WearSyncCodec.decodeCommand("pause"))
        assertEquals(WearControlCommand.REQUEST_SYNC, WearSyncCodec.decodeCommand("{\"cmd\":\"request_sync\"}"))
        assertNull(WearSyncCodec.decodeCommand("{\"cmd\":\"INVALID\"}"))
    }

    @Test
    fun `heart rate sample validates physiological range 30 to 240 bpm`() {
        assertTrue(WearSyncCodec.isValidHeartRateBpm(30))
        assertTrue(WearSyncCodec.isValidHeartRateBpm(155))
        assertTrue(WearSyncCodec.isValidHeartRateBpm(240))

        assertNull(WearSyncCodec.encodeHeartRateSample(WearHeartRateSample(29, 1_000L)))
        assertNull(WearSyncCodec.encodeHeartRateSample(WearHeartRateSample(241, 1_000L)))
        assertNull(WearSyncCodec.decodeHeartRateSample("{\"bpm\":0,\"timestampEpochMs\":1000}"))
        assertNull(WearSyncCodec.decodeHeartRateSample("{\"bpm\":255,\"timestampEpochMs\":1000}"))

        val sample = WearHeartRateSample(bpm = 162, timestampEpochMs = 1_736_000_555_000L)
        val encoded = WearSyncCodec.encodeHeartRateSample(sample)
        assertEquals(sample, WearSyncCodec.decodeHeartRateSample(encoded))
    }

    @Test
    fun `snapshot skiMode round-trips, defaults to ALPINE when omitted, and exposes standalone constants`() {
        val snowboard = WearLiveTelemetrySnapshot(
            isRecording = true,
            skiMode = "SNOWBOARD"
        )
        val decoded = WearSyncCodec.decodeSnapshot(WearSyncCodec.encodeSnapshot(snowboard))
        assertEquals("SNOWBOARD", decoded?.skiMode)

        val legacyWithoutMode = """{"isRecording":true,"runsCount":2}"""
        assertEquals(
            WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE,
            WearSyncCodec.decodeSnapshot(legacyWithoutMode)?.skiMode
        )

        assertEquals("CROSS_COUNTRY", WearSyncCodec.sanitizeSkiMode(" cross_country "))
        assertEquals(WearLiveTelemetrySnapshot.DEFAULT_SKI_MODE, WearSyncCodec.sanitizeSkiMode("bad;mode"))

        assertEquals("/pistelab/standalone_session/", WearSyncCodec.PATH_STANDALONE_SESSION_PREFIX)
        assertEquals("/pistelab/standalone_ack", WearSyncCodec.PATH_STANDALONE_ACK)
        assertEquals("track_gzip", WearSyncCodec.DATA_KEY_TRACK_ASSET)
        assertEquals("session_id", WearSyncCodec.DATA_KEY_SESSION_ID)
        assertEquals("/pistelab/standalone_session/abc-1", WearSyncCodec.standaloneSessionPath("abc-1"))
    }

    @Test
    fun `safetyAlertText and safetyAlertCritical round-trip and stay backward compatible`() {
        val criticalAlert = WearLiveTelemetrySnapshot(
            isRecording = true,
            safetyAlertText = "Chopok A2 wind hold — return to North!",
            safetyAlertCritical = true
        )
        val encodedCritical = WearSyncCodec.encodeSnapshot(criticalAlert)
        assertTrue(encodedCritical.contains("\"safetyAlertText\""))
        assertTrue(encodedCritical.contains("\"safetyAlertCritical\":true"))
        val decodedCritical = WearSyncCodec.decodeSnapshot(encodedCritical)
        assertEquals("Chopok A2 wind hold — return to North!", decodedCritical?.safetyAlertText)
        assertEquals(true, decodedCritical?.safetyAlertCritical)

        val warningAlert = WearLiveTelemetrySnapshot(
            isRecording = true,
            safetyAlertText = "Last lift in 25 min",
            safetyAlertCritical = false
        )
        val encodedWarning = WearSyncCodec.encodeSnapshot(warningAlert)
        assertTrue(encodedWarning.contains("\"safetyAlertText\""))
        assertTrue(!encodedWarning.contains("safetyAlertCritical"))
        val decodedWarning = WearSyncCodec.decodeSnapshot(encodedWarning)
        assertEquals("Last lift in 25 min", decodedWarning?.safetyAlertText)
        assertEquals(false, decodedWarning?.safetyAlertCritical)

        val noAlert = WearLiveTelemetrySnapshot(isRecording = true)
        val encodedNoAlert = WearSyncCodec.encodeSnapshot(noAlert)
        assertTrue(!encodedNoAlert.contains("safetyAlertText"))
        assertTrue(!encodedNoAlert.contains("safetyAlertCritical"))

        val legacyJson = """{"isRecording":true,"runsCount":1}"""
        val decodedLegacy = WearSyncCodec.decodeSnapshot(legacyJson)
        assertNull(decodedLegacy?.safetyAlertText)
        assertEquals(false, decodedLegacy?.safetyAlertCritical)
    }
}
