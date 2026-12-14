package app.pistelab.wear.data

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WearStandaloneSessionCodecTest {

    @Test
    fun `gzip standalone session round-trips with full and nullable sensor fields`() {
        val header = WearStandaloneSessionHeader(
            sessionId = "wear-standalone-001",
            skiMode = "TELEMARK",
            startedAtEpochMs = 1_736_900_000_000L,
            endedAtEpochMs = 1_736_907_200_000L,
            isNativeMslAltitude = false,
            watchModel = "Samsung Galaxy Watch 7"
        )
        val points = listOf(
            WearStandaloneTrackPoint(
                timestampEpochMs = 1_736_900_001_000L,
                latitude = 48.943210,
                longitude = 19.593120,
                altitudeMeters = 2004.5,
                horizontalAccuracyMeters = 4.2f,
                speedMps = 16.4f,
                bearingDeg = 210.5f,
                hasSpeed = true,
                pressureHpa = 798.25f,
                heartRateBpm = 156
            ),
            WearStandaloneTrackPoint(
                timestampEpochMs = 1_736_900_002_000L,
                latitude = 48.943100,
                longitude = 19.593200,
                altitudeMeters = 2001.0,
                horizontalAccuracyMeters = 6.0f,
                speedMps = 0f,
                bearingDeg = 0f,
                hasSpeed = false,
                pressureHpa = null,
                heartRateBpm = null
            )
        )

        val gzipBytes = WearStandaloneSessionCodec.encodeToGzipBytes(header, points)
        val decoded = WearStandaloneSessionCodec.decodeFromGzipBytes(gzipBytes)

        assertNotNull(decoded)
        assertEquals(header, decoded!!.header)
        assertEquals(2, decoded.points.size)
        assertEquals(798.25f, decoded.points[0].pressureHpa!!, 1e-2f)
        assertEquals(156, decoded.points[0].heartRateBpm)
        assertNull(decoded.points[1].pressureHpa)
        assertNull(decoded.points[1].heartRateBpm)
        assertEquals(false, decoded.points[1].hasSpeed)
    }

    @Test
    fun `zip-bomb guard rejects compressed payload exceeding maxUncompressedBytes`() {
        val ndjson = buildString {
            append("""{"v":1,"sessionId":"big","skiMode":"ALPINE","startedAtEpochMs":1,"endedAtEpochMs":2,"isNativeMslAltitude":false,"watchModel":"Watch"}""")
            append('\n')
            repeat(1_500) { idx ->
                append("${1_736_000_000_000L + idx * 1_000L},48.9432,19.5931,1950.5,5.0,12.0,180.0,1,805.0,135\n")
            }
        }
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(ndjson.toByteArray(StandardCharsets.UTF_8)) }
        val compressed = out.toByteArray()

        assertTrue(compressed.size < 12 * 1024)
        assertNull(WearStandaloneSessionCodec.decodeFromGzipBytes(compressed, maxUncompressedBytes = 12 * 1024))
        assertEquals(
            1_500,
            WearStandaloneSessionCodec.decodeFromGzipBytes(compressed, maxUncompressedBytes = 256 * 1024)?.points?.size
        )
    }

    @Test
    fun `ack codec round-trips IMPORTED, DUPLICATE, and FAILED statuses`() {
        for (status in listOf(
            WearStandaloneAck.STATUS_IMPORTED,
            WearStandaloneAck.STATUS_DUPLICATE,
            WearStandaloneAck.STATUS_FAILED
        )) {
            val ack = WearStandaloneAck(sessionId = "s-42", status = status)
            val json = WearStandaloneSessionCodec.encodeAck(ack)
            assertNotNull(json)
            assertEquals(ack, WearStandaloneSessionCodec.decodeAck(json))
        }

        assertNull(WearStandaloneSessionCodec.decodeAck("""{"sessionId":"s-42","status":"INVALID"}"""))
        assertNull(WearStandaloneSessionCodec.decodeAck("malformed"))
    }
}
