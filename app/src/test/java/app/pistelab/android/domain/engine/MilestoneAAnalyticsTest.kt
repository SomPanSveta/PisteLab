package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MilestoneAAnalyticsTest {

    @Test
    fun `DayPisteAndLiftSummaryCalculator groups pistes and attributes QUEUE waits to following LIFT`() {
        val base = 1_765_500_000_000L
        val segments = listOf(
            // Queue 1 (90s) directly before Gondola A1
            segment("q1", 0, SegmentType.QUEUE, null, base, base + 90_000L, netMs = 90_000L),
            segment("l1", 1, SegmentType.LIFT, null, base + 95_000L, base + 455_000L, netMs = 360_000L, name = "A1 Gondola", gain = 600.0),
            segment("r1", 2, SegmentType.SKIING, 1, base + 460_000L, base + 700_000L, dist = 2_400.0, loss = 600.0, maxSpd = 18.5f, name = "14 Familienabfahrt", diff = "intermediate"),
            // Queue 2 (150s) directly before Gondola A1 again
            segment("q2", 3, SegmentType.QUEUE, null, base + 710_000L, base + 860_000L, netMs = 150_000L),
            segment("l2", 4, SegmentType.LIFT, null, base + 870_000L, base + 1_230_000L, netMs = 360_000L, name = "A1 Gondola", gain = 600.0),
            segment("r2", 5, SegmentType.SKIING, 2, base + 1_240_000L, base + 1_480_000L, dist = 2_600.0, loss = 600.0, maxSpd = 21.0f, name = "14 Familienabfahrt", diff = "intermediate"),
            // Stray queue followed by SKIING (must NOT be attributed to any lift)
            segment("q3", 6, SegmentType.QUEUE, null, base + 1_490_000L, base + 1_550_000L, netMs = 60_000L),
            segment("r3", 7, SegmentType.SKIING, 3, base + 1_560_000L, base + 1_700_000L, dist = 1_500.0, loss = 300.0, maxSpd = 15.0f, name = "7 Sonnenhang", diff = "easy")
        )

        val summary = DayPisteAndLiftSummaryCalculator.calculate(segments)

        assertEquals(2, summary.pistes.size)
        val topPiste = summary.pistes.first()
        assertEquals("14 Familienabfahrt", topPiste.displayName)
        assertEquals(2, topPiste.runCount)
        assertEquals(5_000.0, topPiste.totalDistanceMeters, 0.1)
        assertEquals(21.0f, topPiste.maxSpeedMps, 0.01f)
        assertEquals("intermediate", topPiste.rawDifficulty)

        assertEquals(1, summary.lifts.size)
        val lift = summary.lifts.single()
        assertEquals("A1 Gondola", lift.displayName)
        assertEquals(2, lift.rideCount)
        assertEquals(240_000L, lift.totalQueueWaitMs)
        assertEquals(2, lift.queueEventsCount)
        assertEquals(120_000L, lift.avgQueueWaitMs)
        assertEquals(240_000L, summary.totalAttributedQueueMs)
    }

    @Test
    fun `HeartRateZoneCalculator classifies 5 zones and separates skiing vs lift average BPM`() {
        val base = 1_765_500_000_000L
        val points = buildList {
            // 20s LIFT at 105 bpm (Z1 < 60% of 190 = 114)
            for (i in 0..20) {
                add(hrPoint(base + i * 1_000L, 105, ActivityState.LIFT))
            }
            // 30s SKIING at 165 bpm (Z4 80-90% of 190 = 152..171)
            for (i in 21..50) {
                add(hrPoint(base + i * 1_000L, 165, ActivityState.SKIING))
            }
            // 10s SKIING at 180 bpm (Z5 >= 90% of 190 = 171+)
            for (i in 51..60) {
                add(hrPoint(base + i * 1_000L, 180, ActivityState.SKIING))
            }
        }

        val result = HeartRateZoneCalculator.calculate(points, configuredMaxHrBpm = 190)
        assertNotNull(result)
        val hr = result!!
        assertEquals(180, hr.maxHrBpm)
        assertEquals(105, hr.avgLiftHrBpm)
        assertNotNull(hr.avgSkiingHrBpm)
        assertTrue(hr.avgSkiingHrBpm!! in 165..175)
        assertEquals(5, hr.buckets.size)
        assertTrue(hr.buckets[0].durationMs >= 19_000L) // Z1
        assertTrue(hr.buckets[3].durationMs >= 28_000L) // Z4
        assertTrue(hr.buckets[4].durationMs >= 9_000L)  // Z5
        assertTrue(hr.buckets.sumOf { it.percentage } in 98..102)
    }

    @Test
    fun `SeasonStatsCalculator computes PersonalBestsSummary with longest run and top resort`() {
        val day1 = 1_765_500_000_000L // Dec 2025 (2025/26 season)
        val day2 = day1 + 86_400_000L
        val day3 = day1 + 2 * 86_400_000L

        val sessions = listOf(
            SkiSession(
                id = "s1",
                title = "Jasna Day 1",
                resortName = "Jasná",
                startTimeEpochMs = day1,
                endTimeEpochMs = day1 + 14_400_000L,
                isRecording = false,
                skiDistanceMeters = 32_000.0,
                totalDescentMeters = 7_500.0,
                maxSpeedMps = 22.0f,
                maxSlopeDeg = 34f,
                runCount = 14
            ),
            SkiSession(
                id = "s2",
                title = "Jasna Day 2",
                resortName = "Jasná",
                startTimeEpochMs = day2,
                endTimeEpochMs = day2 + 14_400_000L,
                isRecording = false,
                skiDistanceMeters = 41_500.0,
                totalDescentMeters = 10_200.0,
                maxSpeedMps = 19.5f,
                maxSlopeDeg = 29f,
                runCount = 19
            ),
            SkiSession(
                id = "s3",
                title = "Zettersfeld",
                resortName = "Zettersfeld",
                startTimeEpochMs = day3,
                endTimeEpochMs = day3 + 14_400_000L,
                isRecording = false,
                skiDistanceMeters = 28_000.0,
                totalDescentMeters = 6_000.0,
                maxSpeedMps = 20.0f,
                maxSlopeDeg = 38f,
                runCount = 11
            )
        )

        val runs = listOf(
            segment("r-s1", 0, SegmentType.SKIING, 1, day1, day1 + 200_000L, dist = 2_800.0, name = "1a Pretekárska", sessionId = "s1"),
            segment("r-s2", 0, SegmentType.SKIING, 1, day2, day2 + 300_000L, dist = 4_350.0, name = "11 Turistická", sessionId = "s2")
        )

        val summary = SeasonStatsCalculator.summarize(
            sessions = sessions,
            season = null,
            allValidRuns = runs
        )

        val pb = summary.personalBests
        assertTrue(pb.hasAnyRecord)
        assertEquals("s1", pb.maxSpeedSessionId)
        assertEquals("s2", pb.longestDaySessionId)
        assertEquals("s2", pb.maxDailyDescentSessionId)
        assertEquals("s3", pb.maxSlopeSessionId)
        assertEquals(38f, pb.maxSlopeDeg, 0.01f)
        assertEquals("s2", pb.longestSingleRunSessionId)
        assertEquals(4_350.0, pb.longestSingleRunMeters, 0.1)
        assertEquals("11 Turistická", pb.longestSingleRunPisteName)
        assertEquals("Jasná", pb.topResortName)
        assertEquals(2, pb.topResortDaysCount)

        assertNull(HeartRateZoneCalculator.calculate(emptyList()))
    }

    private fun segment(
        id: String,
        order: Int,
        type: SegmentType,
        runNumber: Int?,
        startMs: Long,
        endMs: Long,
        netMs: Long = endMs - startMs,
        dist: Double = 0.0,
        gain: Double = 0.0,
        loss: Double = 0.0,
        maxSpd: Float = 0f,
        name: String? = null,
        diff: String? = null,
        sessionId: String = "s-test"
    ) = SessionSegment(
        id = id,
        sessionId = sessionId,
        orderIndex = order,
        runNumber = runNumber,
        type = type,
        startTimeEpochMs = startMs,
        endTimeEpochMs = endMs,
        pausedDurationMs = ((endMs - startMs) - netMs).coerceAtLeast(0L),
        distanceMeters = dist,
        elevationGainMeters = gain,
        elevationLossMeters = loss,
        maxSpeedMps = maxSpd,
        avgSpeedMps = maxSpd * 0.7f,
        maxSlopeDeg = 18f,
        avgSlopeDeg = 12f,
        featureName = name,
        pisteDifficulty = diff
    )

    private fun hrPoint(ts: Long, bpm: Int, state: ActivityState) = TrackPoint(
        sessionId = "s-hr",
        timestampEpochMs = ts,
        latitude = 48.94,
        longitude = 19.59,
        gpsAltitudeMeters = 1800.0,
        fusedAltitudeMeters = 1800.0,
        horizontalAccuracyMeters = 4f,
        speedMps = if (state == ActivityState.SKIING) 14f else 4f,
        bearingDeg = 0f,
        verticalSpeedMps = 0f,
        slopeDeg = 12f,
        heartRateBpm = bpm,
        rawState = state
    )
}
