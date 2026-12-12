package app.pistelab.android.domain.export

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FitGeneratorTest {

    private val generator = FitGenerator()

    @Test
    fun `generates spec-compliant FIT 2_0 binary with valid header magic and dual CRC-16`() {
        val baseTimeMs = 1_736_935_200_000L // 2025-01-15T10:00:00Z
        val points = buildSampleSkiDayPoints(baseTimeMs)
        val segments = listOf(
            SessionSegment(
                id = "seg-run-1",
                sessionId = "sess-fit-1",
                orderIndex = 0,
                runNumber = 1,
                type = SegmentType.SKIING,
                startTimeEpochMs = baseTimeMs,
                endTimeEpochMs = baseTimeMs + 59_000L,
                distanceMeters = 900.0,
                startAltitudeMeters = 2000.0,
                endAltitudeMeters = 1750.0,
                elevationGainMeters = 0.0,
                elevationLossMeters = 250.0,
                maxSpeedMps = 22.0f,
                avgSpeedMps = 15.0f,
                maxSlopeDeg = 28.0f,
                avgSlopeDeg = 16.0f
            ),
            SessionSegment(
                id = "seg-lift-1",
                sessionId = "sess-fit-1",
                orderIndex = 1,
                runNumber = null,
                type = SegmentType.LIFT,
                startTimeEpochMs = baseTimeMs + 60_000L,
                endTimeEpochMs = baseTimeMs + 119_000L,
                distanceMeters = 600.0,
                startAltitudeMeters = 1750.0,
                endAltitudeMeters = 2000.0,
                elevationGainMeters = 250.0,
                elevationLossMeters = 0.0,
                maxSpeedMps = 4.5f,
                avgSpeedMps = 4.0f,
                maxSlopeDeg = 18.0f,
                avgSlopeDeg = 15.0f
            ),
            SessionSegment(
                id = "seg-run-2",
                sessionId = "sess-fit-1",
                orderIndex = 2,
                runNumber = 2,
                type = SegmentType.SKIING,
                startTimeEpochMs = baseTimeMs + 120_000L,
                endTimeEpochMs = baseTimeMs + 179_000L,
                distanceMeters = 920.0,
                startAltitudeMeters = 2000.0,
                endAltitudeMeters = 1740.0,
                elevationGainMeters = 0.0,
                elevationLossMeters = 260.0,
                maxSpeedMps = 24.0f,
                avgSpeedMps = 15.5f,
                maxSlopeDeg = 30.0f,
                avgSlopeDeg = 17.0f
            )
        )
        val session = SkiSession(
            id = "sess-fit-1",
            title = "Jasna Chopok",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = baseTimeMs,
            endTimeEpochMs = baseTimeMs + 179_000L,
            isRecording = false,
            skiDistanceMeters = 1820.0,
            totalDescentMeters = 510.0,
            totalAscentMeters = 250.0,
            maxSpeedMps = 24.0f,
            runCount = 2,
            peakTempC = -4.0f
        )

        val fullDoc = generator.generate(
            session = session,
            points = points,
            segments = segments,
            mode = GpxExportMode.FULL_DAY,
            zoneId = ZoneOffset.UTC
        )

        assertTrue(fullDoc.fileName.endsWith("_full.fit"))
        assertEquals(180, fullDoc.exportedPointCount)
        assertEquals(2, fullDoc.exportedLapCount)
        assertValidFitBinary(fullDoc.bytes)

        val skiingOnlyDoc = generator.generate(
            session = session,
            points = points,
            segments = segments,
            mode = GpxExportMode.SKIING_ONLY,
            zoneId = ZoneOffset.UTC
        )

        assertTrue(skiingOnlyDoc.fileName.endsWith("_runs.fit"))
        assertEquals(120, skiingOnlyDoc.exportedPointCount)
        assertEquals(2, skiingOnlyDoc.exportedLapCount)
        assertValidFitBinary(skiingOnlyDoc.bytes)
        assertTrue(skiingOnlyDoc.bytes.size < fullDoc.bytes.size)
    }

    @Test
    fun `respects session trim bounds and handles empty points gracefully`() {
        val baseTimeMs = 1_736_935_200_000L
        val points = buildSampleSkiDayPoints(baseTimeMs)
        val trimmedSession = SkiSession(
            id = "sess-trim",
            title = "Trimmed",
            startTimeEpochMs = baseTimeMs,
            endTimeEpochMs = baseTimeMs + 179_000L,
            isRecording = false,
            trimStartTimeMs = baseTimeMs + 10_000L,
            trimEndTimeMs = baseTimeMs + 49_000L
        )

        val trimmedDoc = generator.generate(
            session = trimmedSession,
            points = points,
            segments = emptyList(),
            mode = GpxExportMode.FULL_DAY,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(40, trimmedDoc.exportedPointCount)
        assertEquals(1, trimmedDoc.exportedLapCount)
        assertValidFitBinary(trimmedDoc.bytes)

        val emptyDoc = generator.generate(
            session = trimmedSession,
            points = emptyList(),
            segments = emptyList(),
            mode = GpxExportMode.FULL_DAY,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(0, emptyDoc.exportedPointCount)
        assertEquals(0, emptyDoc.bytes.size)
    }

    @Test
    fun `encodes FIT coordinate semicircles and altitude scaling accurately`() {
        val chopokLatSemi = FitGenerator.degreesToSemicircles(48.9432)
        val decodedLat = chopokLatSemi.toDouble() * (180.0 / 2_147_483_648.0)
        assertEquals(48.9432, decodedLat, 1e-6)

        // Enhanced altitude: (alt + 500) * 5 -> 2000 m => 12500
        assertEquals(12_500L, FitGenerator.encodeEnhancedAltitude(2000.0))
        // Enhanced speed: speedMps * 1000 -> 20.5 m/s => 20500
        assertEquals(20_500L, FitGenerator.encodeEnhancedSpeed(20.5))
    }

    private fun assertValidFitBinary(bytes: ByteArray) {
        assertTrue(bytes.size > 16, "FIT file must exceed 14-byte header + 2-byte CRC")
        assertEquals(14, bytes[0].toInt() and 0xFF, "Header length must be 14 bytes")
        assertEquals(0x20, bytes[1].toInt() and 0xFF, "FIT Protocol version 2.0 expected")
        assertEquals('.'.code, bytes[8].toInt() and 0xFF)
        assertEquals('F'.code, bytes[9].toInt() and 0xFF)
        assertEquals('I'.code, bytes[10].toInt() and 0xFF)
        assertEquals('T'.code, bytes[11].toInt() and 0xFF)

        val dataSize = readUInt32Le(bytes, 4).toInt()
        assertEquals(14 + dataSize + 2, bytes.size, "Data size header must match payload length")

        val expectedHeaderCrc = FitGenerator.computeFitCrc16(bytes, offset = 0, length = 12)
        val actualHeaderCrc = readUInt16Le(bytes, 12)
        assertEquals(expectedHeaderCrc, actualHeaderCrc, "FIT 14-byte header CRC-16 mismatch")

        val expectedFileCrc = FitGenerator.computeFitCrc16(bytes, offset = 0, length = bytes.size - 2)
        val actualFileCrc = readUInt16Le(bytes, bytes.size - 2)
        assertEquals(expectedFileCrc, actualFileCrc, "FIT trailing file CRC-16 mismatch")
    }

    private fun readUInt16Le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readUInt32Le(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)

    private fun buildSampleSkiDayPoints(baseTimeMs: Long): List<TrackPoint> {
        return List(180) { idx ->
            val isLift = idx in 60..119
            val segId = when {
                idx < 60 -> "seg-run-1"
                idx < 120 -> "seg-lift-1"
                else -> "seg-run-2"
            }
            val alt = when {
                idx < 60 -> 2000.0 - idx * 4.2
                idx < 120 -> 1750.0 + (idx - 60) * 4.2
                else -> 2000.0 - (idx - 120) * 4.3
            }
            TrackPoint(
                id = idx.toLong() + 1L,
                sessionId = "sess-fit-1",
                timestampEpochMs = baseTimeMs + idx * 1_000L,
                latitude = 48.9432 + idx * 0.00005,
                longitude = 19.5912 + idx * 0.00003,
                gpsAltitudeMeters = alt + 1.2,
                fusedAltitudeMeters = alt,
                horizontalAccuracyMeters = 3.5f,
                speedMps = if (isLift) 4.0f else 16.0f,
                bearingDeg = 180f,
                pressureHpa = 805.0f,
                verticalSpeedMps = if (isLift) 4.2f else -4.2f,
                slopeDeg = 16.0f,
                rawState = if (isLift) ActivityState.LIFT else ActivityState.SKIING,
                segmentId = segId,
                heartRateBpm = if (isLift) 112 else 156
            )
        }
    }
}
