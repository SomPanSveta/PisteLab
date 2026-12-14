package app.pistelab.android.domain.wear

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.GZIPOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WearStandaloneSessionCodecTest {

    @Test
    fun `gzip payload round-trips deterministically with optional barometer and heart rate`() {
        val header = WearStandaloneSessionHeader(
            sessionId = "watch-session-2026-01-15",
            skiMode = "SKITOUR",
            startedAtEpochMs = 1_736_930_000_000L,
            endedAtEpochMs = 1_736_933_600_000L,
            isNativeMslAltitude = false,
            watchModel = "Google Pixel Watch \"3\""
        )
        val points = listOf(
            WearStandaloneTrackPoint(
                timestampEpochMs = 1_736_930_001_000L,
                latitude = 48.943215,
                longitude = 19.593124,
                altitudeMeters = 2024.35,
                horizontalAccuracyMeters = 4.5f,
                speedMps = 14.256f,
                bearingDeg = 182.4f,
                hasSpeed = true,
                pressureHpa = 795.42f,
                heartRateBpm = 148
            ),
            WearStandaloneTrackPoint(
                timestampEpochMs = 1_736_930_002_000L,
                latitude = 48.943090,
                longitude = 19.593210,
                altitudeMeters = 2021.10,
                horizontalAccuracyMeters = 5.0f,
                speedMps = 15.1f,
                bearingDeg = 179.0f,
                hasSpeed = false,
                pressureHpa = null,
                heartRateBpm = null
            )
        )

        val gzipBytes = WearStandaloneSessionCodec.encodeToGzipBytes(header, points)
        assertTrue(gzipBytes.isNotEmpty())

        val decoded = WearStandaloneSessionCodec.decodeFromGzipBytes(gzipBytes)
        assertNotNull(decoded)
        assertEquals(header, decoded!!.header)
        assertEquals(2, decoded.points.size)
        assertEquals(points[0].timestampEpochMs, decoded.points[0].timestampEpochMs)
        assertEquals(points[0].latitude, decoded.points[0].latitude, 1e-6)
        assertEquals(points[0].longitude, decoded.points[0].longitude, 1e-6)
        assertEquals(points[0].altitudeMeters, decoded.points[0].altitudeMeters, 1e-2)
        assertEquals(points[0].horizontalAccuracyMeters, decoded.points[0].horizontalAccuracyMeters, 1e-2f)
        assertEquals(points[0].speedMps, decoded.points[0].speedMps, 1e-3f)
        assertEquals(points[0].bearingDeg, decoded.points[0].bearingDeg, 1e-1f)
        assertEquals(true, decoded.points[0].hasSpeed)
        assertEquals(795.42f, decoded.points[0].pressureHpa!!, 1e-2f)
        assertEquals(148, decoded.points[0].heartRateBpm)

        assertEquals(false, decoded.points[1].hasSpeed)
        assertNull(decoded.points[1].pressureHpa)
        assertNull(decoded.points[1].heartRateBpm)
    }

    @Test
    fun `encoding uses dot decimal separator even under European comma locale`() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("sk-SK"))
            val header = WearStandaloneSessionHeader(
                sessionId = "sk-locale-test",
                skiMode = "ALPINE",
                startedAtEpochMs = 1_736_000_000_000L,
                endedAtEpochMs = 1_736_000_010_000L
            )
            val point = WearStandaloneTrackPoint(
                timestampEpochMs = 1_736_000_001_000L,
                latitude = 49.123456,
                longitude = 20.654321,
                altitudeMeters = 1850.75,
                horizontalAccuracyMeters = 6.25f,
                speedMps = 12.345f,
                bearingDeg = 95.5f,
                hasSpeed = true,
                pressureHpa = 812.34f,
                heartRateBpm = 132
            )
            val line = WearStandaloneSessionCodec.encodePointLine(point)
            assertEquals(10, line.split(',').size)
            val decoded = WearStandaloneSessionCodec.decodeFromGzipBytes(
                WearStandaloneSessionCodec.encodeToGzipBytes(header, listOf(point))
            )
            assertNotNull(decoded)
            assertEquals(1, decoded!!.points.size)
            assertEquals(49.123456, decoded.points[0].latitude, 1e-6)
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `zip-bomb decompression guard rejects oversized uncompressed payloads safely`() {
        val repeatedPayload = buildString(128 * 1024) {
            append("""{"v":1,"sessionId":"bomb","skiMode":"ALPINE","startedAtEpochMs":1000,"endedAtEpochMs":2000,"isNativeMslAltitude":false,"watchModel":"Test"}""")
            append('\n')
            repeat(2_000) { i ->
                append("${1_736_000_000_000L + i * 1_000L},48.943215,19.593124,2000.0,5.0,10.0,180.0,1,800.0,140\n")
            }
        }
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(repeatedPayload.toByteArray(StandardCharsets.UTF_8)) }
        val compressed = out.toByteArray()

        // Compressed payload is tiny, but uncompressed payload is > 100 KB; cap at 16 KB.
        assertTrue(compressed.size < 16 * 1024)
        assertNull(
            WearStandaloneSessionCodec.decodeFromGzipBytes(
                bytes = compressed,
                maxUncompressedBytes = 16 * 1024
            )
        )

        // Succeeds when limit accommodates the payload.
        val decoded = WearStandaloneSessionCodec.decodeFromGzipBytes(
            bytes = compressed,
            maxUncompressedBytes = 512 * 1024
        )
        assertNotNull(decoded)
        assertEquals(2_000, decoded!!.points.size)
    }

    @Test
    fun `malformed gzip, invalid header version, and corrupt bodies return null safely`() {
        assertNull(WearStandaloneSessionCodec.decodeFromGzipBytes(null))
        assertNull(WearStandaloneSessionCodec.decodeFromGzipBytes(ByteArray(0)))
        assertNull(WearStandaloneSessionCodec.decodeFromGzipBytes("not-gzip-bytes".toByteArray()))

        fun gzip(text: String): ByteArray {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(text.toByteArray(StandardCharsets.UTF_8)) }
            return out.toByteArray()
        }

        // Unsupported version
        assertNull(
            WearStandaloneSessionCodec.decodeFromGzipBytes(
                gzip("""{"v":99,"sessionId":"abc","skiMode":"ALPINE","startedAtEpochMs":1,"endedAtEpochMs":2}""")
            )
        )
        // Missing sessionId
        assertNull(
            WearStandaloneSessionCodec.decodeFromGzipBytes(
                gzip("""{"v":1,"sessionId":"","skiMode":"ALPINE","startedAtEpochMs":1,"endedAtEpochMs":2}""")
            )
        )
        // Valid header with exclusively corrupt point lines
        assertNull(
            WearStandaloneSessionCodec.decodeFromGzipBytes(
                gzip(
                    """{"v":1,"sessionId":"bad-body","skiMode":"ALPINE","startedAtEpochMs":1,"endedAtEpochMs":2}""" +
                        "\nthis,is,corrupt\nalso,bad\n"
                )
            )
        )
    }

    @Test
    fun `recovers valid points when trailing NDJSON line was truncated during battery death`() {
        val ndjson = buildString {
            append("""{"v":1,"sessionId":"crash-rec","skiMode":"SNOWBOARD","startedAtEpochMs":1736000000000,"endedAtEpochMs":1736000002000,"isNativeMslAltitude":false,"watchModel":"Galaxy Watch"}""")
            append('\n')
            append("1736000001000,48.9432,19.5931,2000,5,12.5,180,1,800.5,142\n")
            append("1736000002000,48.9430,19.5932,1995,5,13.0,180,1,801.0,145\n")
            append("1736000003000,48.9428,19.59") // truncated mid-line on battery death
        }

        val decoded = WearStandaloneSessionCodec.decodeNdjson(ndjson)
        assertNotNull(decoded)
        assertEquals("SNOWBOARD", decoded!!.header.skiMode)
        assertEquals(2, decoded.points.size)
    }

    @Test
    fun `ack codec round-trips valid statuses and rejects invalid payloads`() {
        for (status in WearStandaloneAck.VALID_STATUSES) {
            val ack = WearStandaloneAck(sessionId = "sess-123", status = status)
            val encoded = WearStandaloneSessionCodec.encodeAck(ack)
            assertNotNull(encoded)
            assertEquals(ack, WearStandaloneSessionCodec.decodeAck(encoded))
        }

        // Case-insensitive status decode
        assertEquals(
            WearStandaloneAck("sess-abc", WearStandaloneAck.STATUS_DUPLICATE),
            WearStandaloneSessionCodec.decodeAck("""{"sessionId":"sess-abc","status":"duplicate"}""")
        )

        assertNull(WearStandaloneSessionCodec.encodeAck(WearStandaloneAck("", WearStandaloneAck.STATUS_IMPORTED)))
        assertNull(WearStandaloneSessionCodec.encodeAck(WearStandaloneAck("sess-1", "UNKNOWN")))
        assertNull(WearStandaloneSessionCodec.decodeAck(null))
        assertNull(WearStandaloneSessionCodec.decodeAck("{bad"))
        assertNull(WearStandaloneSessionCodec.decodeAck("""{"sessionId":"s1","status":"BOGUS"}"""))
    }
}
