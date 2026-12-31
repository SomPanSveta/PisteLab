package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PisteDifficultyStatsCalculatorTest {

    private fun skiRun(
        id: String,
        difficulty: String?,
        distanceMeters: Double,
        durationMs: Long,
        avgSpeedMps: Float,
        maxSpeedMps: Float,
        runNumber: Int? = 1,
        type: SegmentType = SegmentType.SKIING
    ): SessionSegment = SessionSegment(
        id = id,
        sessionId = "session-1",
        type = type,
        orderIndex = 0,
        runNumber = runNumber,
        startTimeEpochMs = 1_000L,
        endTimeEpochMs = 1_000L + durationMs,
        distanceMeters = distanceMeters,
        elevationGainMeters = 0.0,
        elevationLossMeters = 250.0,
        maxSpeedMps = maxSpeedMps,
        avgSpeedMps = avgSpeedMps,
        avgSlopeDeg = 12f,
        maxSlopeDeg = 22f,
        pisteDifficulty = difficulty
    )

    @Test
    fun `aggregates distance, duration-weighted avg speed, max speed, and canonical order`() {
        val segments = listOf(
            // Two blue runs (novice + easy normalize to "easy"): 5000 m in 500 s -> 10.0 m/s avg, 18.0 m/s max
            skiRun("r1", "novice", 2_000.0, 250_000L, avgSpeedMps = 8f, maxSpeedMps = 14f, runNumber = 1),
            skiRun("r2", "easy", 3_000.0, 250_000L, avgSpeedMps = 12f, maxSpeedMps = 18f, runNumber = 2),
            // One red run: 3000 m in 200 s -> 15.0 m/s avg, 22.5 m/s max
            skiRun("r3", "intermediate", 3_000.0, 200_000L, avgSpeedMps = 15f, maxSpeedMps = 22.5f, runNumber = 3),
            // One black run (expert -> "advanced"): 2000 m in 100 s -> 20.0 m/s avg, 26.0 m/s max
            skiRun("r4", "expert", 2_000.0, 100_000L, avgSpeedMps = 20f, maxSpeedMps = 26f, runNumber = 4),
            // Lift and untagged segments must be ignored
            skiRun("l1", "intermediate", 4_000.0, 400_000L, avgSpeedMps = 5f, maxSpeedMps = 6f, runNumber = null, type = SegmentType.LIFT),
            skiRun("u1", null, 1_500.0, 100_000L, avgSpeedMps = 15f, maxSpeedMps = 20f, runNumber = 5)
        )

        val dist = PisteDifficultyStatsCalculator.compute(segments)

        assertEquals(10_000.0, dist.totalClassifiedDistanceMeters, 1e-6)
        assertEquals(listOf("easy", "intermediate", "advanced"), dist.buckets.map { it.rawDifficultyKey })

        val easy = dist.buckets[0]
        assertEquals(5_000.0, easy.distanceMeters, 1e-6)
        assertEquals(2, easy.runCount)
        assertEquals(50, easy.percentage)
        assertEquals(10.0f, easy.avgSpeedMps ?: -1f, 0.01f)
        assertEquals(18.0f, easy.maxSpeedMps ?: -1f, 0.01f)

        val red = dist.buckets[1]
        assertEquals(3_000.0, red.distanceMeters, 1e-6)
        assertEquals(30, red.percentage)
        assertEquals(15.0f, red.avgSpeedMps ?: -1f, 0.01f)
        assertEquals(22.5f, red.maxSpeedMps ?: -1f, 0.01f)

        val black = dist.buckets[2]
        assertEquals(2_000.0, black.distanceMeters, 1e-6)
        assertEquals(20, black.percentage)
        assertEquals(20.0f, black.avgSpeedMps ?: -1f, 0.01f)
        assertEquals(26.0f, black.maxSpeedMps ?: -1f, 0.01f)
    }

    @Test
    fun `falls back to pre-aggregated session totals when segments have no difficulty tags`() {
        val dist = PisteDifficultyStatsCalculator.compute(
            segments = emptyList(),
            fallbackEasyMeters = 4_000.0,
            fallbackIntermediateMeters = 6_000.0
        )

        assertEquals(10_000.0, dist.totalClassifiedDistanceMeters, 1e-6)
        assertEquals(2, dist.buckets.size)
        assertEquals("easy", dist.buckets[0].rawDifficultyKey)
        assertEquals(40, dist.buckets[0].percentage)
        assertNull(dist.buckets[0].avgSpeedMps)
        assertNull(dist.buckets[0].maxSpeedMps)
        assertEquals("intermediate", dist.buckets[1].rawDifficultyKey)
        assertEquals(60, dist.buckets[1].percentage)
    }

    @Test
    fun `returns empty distribution when no classified runs exist`() {
        val dist = PisteDifficultyStatsCalculator.compute(emptyList())
        assertTrue(dist.isEmpty)
        assertEquals(0.0, dist.totalClassifiedDistanceMeters, 1e-6)
    }
}
