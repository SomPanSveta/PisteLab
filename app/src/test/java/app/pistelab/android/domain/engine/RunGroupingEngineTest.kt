package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RunGroupingEngineTest {

    private fun segment(
        id: String,
        orderIndex: Int,
        type: SegmentType,
        runNumber: Int? = null,
        startMs: Long,
        durationMs: Long,
        distanceMeters: Double = 0.0,
        elevationLossMeters: Double = 0.0,
        elevationGainMeters: Double = 0.0,
        startAlt: Double = 2000.0,
        endAlt: Double = 1800.0,
        maxSpeedMps: Float = 15f,
        avgSpeedMps: Float = 10f,
        avgSlopeDeg: Float = 14f,
        maxSlopeDeg: Float = 22f,
        featureName: String? = null,
        pisteDifficulty: String? = null,
        turnCount: Int? = null,
        leftTurns: Int? = null,
        rightTurns: Int? = null,
        maxLateralG: Float? = null
    ) = SessionSegment(
        id = id,
        sessionId = "session_1",
        orderIndex = orderIndex,
        type = type,
        runNumber = runNumber,
        startTimeEpochMs = startMs,
        endTimeEpochMs = startMs + durationMs,
        pausedDurationMs = 0L,
        distanceMeters = distanceMeters,
        elevationGainMeters = elevationGainMeters,
        elevationLossMeters = elevationLossMeters,
        startAltitudeMeters = startAlt,
        endAltitudeMeters = endAlt,
        maxSpeedMps = maxSpeedMps,
        avgSpeedMps = avgSpeedMps,
        avgSlopeDeg = avgSlopeDeg,
        maxSlopeDeg = maxSlopeDeg,
        featureName = featureName,
        pisteDifficulty = pisteDifficulty,
        turnCount = turnCount,
        leftTurnCount = leftTurns,
        rightTurnCount = rightTurns,
        maxLateralG = maxLateralG
    )

    @Test
    fun mergesConsecutiveSkiSegmentsAcrossFourPistesIntoOneFullDescent() {
        val base = 1_700_000_000_000L
        val segments = listOf(
            segment(
                id = "lift_1", orderIndex = 0, type = SegmentType.LIFT,
                startMs = base, durationMs = 300_000L, elevationGainMeters = 600.0,
                startAlt = 1400.0, endAlt = 2000.0
            ),
            segment(
                id = "ski_1", orderIndex = 1, type = SegmentType.SKIING, runNumber = 1,
                startMs = base + 320_000L, durationMs = 100_000L, distanceMeters = 1200.0,
                elevationLossMeters = 200.0, startAlt = 2000.0, endAlt = 1800.0,
                maxSpeedMps = 18f, avgSpeedMps = 12f, featureName = "1a Pretekárska",
                pisteDifficulty = "intermediate", turnCount = 20, leftTurns = 10, rightTurns = 10, maxLateralG = 0.72f
            ),
            segment(
                id = "idle_1", orderIndex = 2, type = SegmentType.IDLE,
                startMs = base + 420_000L, durationMs = 90_000L, startAlt = 1800.0, endAlt = 1798.0
            ),
            segment(
                id = "ski_2", orderIndex = 3, type = SegmentType.SKIING, runNumber = 2,
                startMs = base + 510_000L, durationMs = 100_000L, distanceMeters = 1000.0,
                elevationLossMeters = 150.0, startAlt = 1798.0, endAlt = 1648.0,
                maxSpeedMps = 22f, avgSpeedMps = 10f, featureName = "2 Májová",
                pisteDifficulty = "easy", turnCount = 16, leftTurns = 8, rightTurns = 8, maxLateralG = 0.85f
            ),
            segment(
                id = "idle_2", orderIndex = 4, type = SegmentType.IDLE,
                startMs = base + 610_000L, durationMs = 60_000L, startAlt = 1648.0, endAlt = 1648.0
            ),
            segment(
                id = "ski_3", orderIndex = 5, type = SegmentType.SKIING, runNumber = 3,
                startMs = base + 670_000L, durationMs = 80_000L, distanceMeters = 800.0,
                elevationLossMeters = 140.0, startAlt = 1648.0, endAlt = 1508.0,
                maxSpeedMps = 17f, avgSpeedMps = 10f, featureName = "5 Turistická",
                pisteDifficulty = "easy", turnCount = 14, leftTurns = 7, rightTurns = 7, maxLateralG = 0.61f
            ),
            segment(
                id = "ski_4", orderIndex = 6, type = SegmentType.SKIING, runNumber = 4,
                startMs = base + 760_000L, durationMs = 60_000L, distanceMeters = 600.0,
                elevationLossMeters = 108.0, startAlt = 1508.0, endAlt = 1400.0,
                maxSpeedMps = 16f, avgSpeedMps = 10f, featureName = "7 Majstrovská",
                pisteDifficulty = "advanced"
            )
        )

        val result = RunGroupingEngine.groupIntoFullDescents(segments)

        assertEquals(1, result.size)
        val run = result.first()
        assertEquals(1, run.runNumber)
        assertEquals(listOf("ski_1", "ski_2", "ski_3", "ski_4"), run.segmentIds)
        assertEquals("ski_1", run.primarySegmentId)
        assertEquals(3600.0, run.distanceMeters, 0.01)
        assertEquals(598.0, run.elevationLossMeters, 0.01)
        assertEquals(340_000L, run.netDurationMs)
        assertEquals(2000.0, run.startAltitudeMeters)
        assertEquals(1400.0, run.endAltitudeMeters)
        assertEquals(22f, run.maxSpeedMps)
        assertEquals(
            listOf("1a Pretekárska", "2 Májová", "5 Turistická", "7 Majstrovská"),
            run.pisteNames
        )
        assertEquals("easy", run.dominantPisteDifficulty)
        assertEquals(50, run.turnCount)
        assertEquals(100f, run.turnSymmetryPct)
        assertEquals(0.85f, run.maxLateralG)
    }

    @Test
    fun splitsOnRealLiftButIgnoresTinyUphillBump() {
        val base = 1_700_000_000_000L
        val segments = listOf(
            segment(
                id = "ski_1", orderIndex = 0, type = SegmentType.SKIING, runNumber = 1,
                startMs = base, durationMs = 120_000L, distanceMeters = 1500.0,
                elevationLossMeters = 300.0, startAlt = 2200.0, endAlt = 1900.0
            ),
            // Real lift (+400m) -> MUST split
            segment(
                id = "lift_real", orderIndex = 1, type = SegmentType.LIFT,
                startMs = base + 130_000L, durationMs = 300_000L, elevationGainMeters = 400.0,
                startAlt = 1900.0, endAlt = 2300.0
            ),
            segment(
                id = "ski_2a", orderIndex = 2, type = SegmentType.SKIING, runNumber = 2,
                startMs = base + 450_000L, durationMs = 150_000L, distanceMeters = 1800.0,
                elevationLossMeters = 400.0, startAlt = 2300.0, endAlt = 1900.0
            ),
            // Tiny 8m GPS bump misclassified as LIFT -> MUST NOT split
            segment(
                id = "lift_tiny", orderIndex = 3, type = SegmentType.LIFT,
                startMs = base + 605_000L, durationMs = 8_000L, elevationGainMeters = 8.0,
                startAlt = 1900.0, endAlt = 1908.0
            ),
            segment(
                id = "ski_2b", orderIndex = 4, type = SegmentType.SKIING, runNumber = 3,
                startMs = base + 615_000L, durationMs = 100_000L, distanceMeters = 1100.0,
                elevationLossMeters = 208.0, startAlt = 1908.0, endAlt = 1700.0
            )
        )

        val result = RunGroupingEngine.groupIntoFullDescents(segments)

        assertEquals(2, result.size)
        assertEquals(listOf("ski_1"), result[0].segmentIds)
        assertEquals(listOf("ski_2a", "ski_2b"), result[1].segmentIds)
        assertEquals(2900.0, result[1].distanceMeters, 0.01)
    }

    @Test
    fun splitsOnLongLunchBreakOrMissedLiftAltitudeJump() {
        val base = 1_700_000_000_000L
        val segments = listOf(
            segment(
                id = "ski_1", orderIndex = 0, type = SegmentType.SKIING, runNumber = 1,
                startMs = base, durationMs = 100_000L, distanceMeters = 1000.0,
                elevationLossMeters = 200.0, startAlt = 2000.0, endAlt = 1800.0
            ),
            // 20 minute lunch break -> MUST split
            segment(
                id = "lunch", orderIndex = 1, type = SegmentType.IDLE,
                startMs = base + 100_000L, durationMs = 20L * 60L * 1000L,
                startAlt = 1800.0, endAlt = 1795.0
            ),
            segment(
                id = "ski_2", orderIndex = 2, type = SegmentType.SKIING, runNumber = 2,
                startMs = base + 1_300_000L, durationMs = 100_000L, distanceMeters = 1000.0,
                elevationLossMeters = 200.0, startAlt = 1795.0, endAlt = 1595.0
            ),
            // Missed lift classified as IDLE (+350m gain) -> MUST split
            segment(
                id = "missed_lift", orderIndex = 3, type = SegmentType.IDLE,
                startMs = base + 1_400_000L, durationMs = 180_000L,
                elevationGainMeters = 350.0, startAlt = 1595.0, endAlt = 1945.0
            ),
            segment(
                id = "ski_3", orderIndex = 4, type = SegmentType.SKIING, runNumber = 3,
                startMs = base + 1_600_000L, durationMs = 100_000L, distanceMeters = 1000.0,
                elevationLossMeters = 200.0, startAlt = 1945.0, endAlt = 1745.0
            )
        )

        val result = RunGroupingEngine.groupIntoFullDescents(segments)

        assertEquals(3, result.size)
        assertTrue(result.map { it.runNumber } == listOf(1, 2, 3))
    }
}
