package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SessionMergerTest {

    private val merger = SessionMerger()

    @Test
    fun `merges out-of-order morning and afternoon sessions chronologically and recalculates runs and vertical`() {
        val morningStart = 1_765_353_600_000L
        val morningGen = SyntheticSkiDayGenerator(
            sessionId = "sess-morning",
            startEpochMs = morningStart,
            startAltitudeMeters = 1_100.0
        )
        morningGen
            .appendQueue(durationSec = 40)
            .appendLift(durationSec = 240, elevationGainMeters = 450.0)
            .appendSkiRun(activeDurationSec = 100, elevationLossMeters = 450.0, cruiseHorizSpeedMps = 13.0)
            .appendStandstill(durationSec = 30)

        val morningPoints = morningGen.buildFilteredPoints()
        val morningSession = morningGen.createBaseSession("Morning Chopok").copy(
            resortName = "Jasná",
            gearId = "gear-head-175",
            snowCondition = SnowCondition.CORDUROY,
            peakTempC = -6.0f,
            valleyTempC = -1.0f,
            windSpeedMps = 4.2f,
            weatherCode = 2,
            stravaActivityId = 999L
        )
        val morningProcessed = TrimProcessor().processSession(morningSession, morningPoints)

        // Afternoon starts 45 minutes later at the base
        val afternoonStart = morningGen.currentEpochMs + 45L * 60_000L
        val afternoonGen = SyntheticSkiDayGenerator(
            sessionId = "sess-afternoon",
            startEpochMs = afternoonStart,
            startAltitudeMeters = 1_100.0
        )
        afternoonGen
            .appendQueue(durationSec = 35)
            .appendLift(durationSec = 240, elevationGainMeters = 450.0)
            .appendSkiRun(activeDurationSec = 110, elevationLossMeters = 450.0, cruiseHorizSpeedMps = 14.5)
            .appendStandstill(durationSec = 25)

        val afternoonPoints = afternoonGen.buildFilteredPoints()
        val afternoonSession = afternoonGen.createBaseSession("Afternoon Chopok").copy(
            resortName = "Jasná",
            gearId = null,
            snowCondition = null,
            peakTempC = -4.0f,
            valleyTempC = 1.5f,
            windSpeedMps = 6.0f,
            weatherCode = 3
        )
        val afternoonProcessed = TrimProcessor().processSession(afternoonSession, afternoonPoints)

        // Pass afternoon FIRST to verify chronological sorting
        val result = merger.merge(
            fragments = listOf(
                SessionMerger.FragmentInput(
                    session = afternoonProcessed.session,
                    trackPoints = afternoonPoints,
                    segments = afternoonProcessed.segments
                ),
                SessionMerger.FragmentInput(
                    session = morningProcessed.session,
                    trackPoints = morningPoints,
                    segments = morningProcessed.segments
                )
            ),
            mergedSessionId = "sess-unified",
            recomputeElevationFusion = true
        )

        assertEquals("sess-unified", result.mergedSession.id)
        assertEquals(listOf("sess-morning", "sess-afternoon"), result.replacedSessionIds)
        assertEquals("Morning Chopok", result.mergedSession.title)
        assertEquals("Jasná", result.mergedSession.resortName)
        assertEquals("gear-head-175", result.mergedSession.gearId)
        assertEquals(SnowCondition.CORDUROY, result.mergedSession.snowCondition)
        assertNull(result.mergedSession.stravaActivityId)
        assertEquals(-6.0f, result.mergedSession.peakTempC)
        assertEquals(1.5f, result.mergedSession.valleyTempC)
        assertEquals(6.0f, result.mergedSession.windSpeedMps)

        // Strictly sorted chronologically with merged sessionId
        assertTrue(result.trackPoints.isNotEmpty())
        assertTrue(result.trackPoints.all { it.sessionId == "sess-unified" })
        for (i in 1 until result.trackPoints.size) {
            assertTrue(result.trackPoints[i].timestampEpochMs > result.trackPoints[i - 1].timestampEpochMs)
        }

        // Combined metrics: 2 runs, ~900 m vertical drop, combined distance
        val skiRuns = result.segments.filter { it.type == SegmentType.SKIING && it.runNumber != null }
        assertEquals(2, skiRuns.size)
        assertEquals(2, result.mergedSession.runCount)
        assertTrue(
            result.mergedSession.totalDescentMeters in 820.0..960.0,
            "Expected ~900 m combined descent, got ${result.mergedSession.totalDescentMeters}"
        )
        assertTrue(
            result.mergedSession.skiDistanceMeters > morningProcessed.session.skiDistanceMeters + 800.0,
            "Combined ski distance should reflect both runs"
        )
    }

    @Test
    fun `deduplicates overlapping timestamps keeping higher-accuracy point`() {
        val baseTime = 1_765_400_000_000L
        val gen1 = SyntheticSkiDayGenerator(sessionId = "s1", startEpochMs = baseTime)
            .appendLift(durationSec = 60, elevationGainMeters = 120.0)
            .appendSkiRun(activeDurationSec = 40, elevationLossMeters = 120.0)

        val pts1 = gen1.buildFilteredPoints()
        // Overlap last 15 timestamps with worse horizontal accuracy in fragment 2
        val overlappingFromFrag2 = pts1.takeLast(15).map { pt ->
            pt.copy(
                sessionId = "s2",
                horizontalAccuracyMeters = 22.0f,
                pressureHpa = null
            )
        }
        val extraAfter = SyntheticSkiDayGenerator(
            sessionId = "s2",
            startEpochMs = pts1.last().timestampEpochMs + 1_000L,
            startAltitudeMeters = pts1.last().fusedAltitudeMeters
        ).appendStandstill(durationSec = 20).buildFilteredPoints()

        val result = merger.merge(
            fragments = listOf(
                SessionMerger.FragmentInput(gen1.createBaseSession("Part 1"), pts1),
                SessionMerger.FragmentInput(
                    gen1.createBaseSession("Part 2").copy(
                        id = "s2",
                        startTimeEpochMs = overlappingFromFrag2.first().timestampEpochMs,
                        endTimeEpochMs = extraAfter.last().timestampEpochMs
                    ),
                    overlappingFromFrag2 + extraAfter
                )
            ),
            mergedSessionId = "s-merged",
            recomputeElevationFusion = false
        )

        assertEquals(15, result.deduplicatedPointCount)
        val uniqueTimestamps = result.trackPoints.map { it.timestampEpochMs }.toSet()
        assertEquals(result.trackPoints.size, uniqueTimestamps.size)

        // Verify the kept points at overlapping timestamps retained fragment 1's better accuracy (<= 6 m)
        val overlapTimestamps = overlappingFromFrag2.map { it.timestampEpochMs }.toSet()
        val keptOverlaps = result.trackPoints.filter { it.timestampEpochMs in overlapTimestamps }
        assertEquals(15, keptOverlaps.size)
        assertTrue(keptOverlaps.all { it.horizontalAccuracyMeters <= 6.0f })
    }

    @Test
    fun `preserves existing OSM piste names and IMU turn stats on matched segments`() {
        val t0 = 1_765_450_000_000L
        val gen1 = SyntheticSkiDayGenerator(sessionId = "a", startEpochMs = t0)
            .appendLift(durationSec = 180, elevationGainMeters = 350.0)
            .appendSkiRun(activeDurationSec = 90, elevationLossMeters = 350.0)
        val pts1 = gen1.buildFilteredPoints()
        val proc1 = TrimProcessor().processSession(gen1.createBaseSession("A"), pts1)
        val enrichedSegs1 = proc1.segments.map { seg ->
            if (seg.type == SegmentType.SKIING) {
                seg.copy(
                    osmFeatureId = "way/12345",
                    featureName = "14 Familienabfahrt",
                    pisteDifficulty = "intermediate",
                    turnCount = 24,
                    leftTurnCount = 12,
                    rightTurnCount = 12,
                    turnSymmetryPct = 100f
                )
            } else {
                seg
            }
        }

        val gen2 = SyntheticSkiDayGenerator(
            sessionId = "b",
            startEpochMs = gen1.currentEpochMs + 10L * 60_000L
        )
            .appendLift(durationSec = 180, elevationGainMeters = 350.0)
            .appendSkiRun(activeDurationSec = 90, elevationLossMeters = 350.0)
        val pts2 = gen2.buildFilteredPoints()
        val proc2 = TrimProcessor().processSession(gen2.createBaseSession("B"), pts2)

        val merged = merger.merge(
            fragments = listOf(
                SessionMerger.FragmentInput(proc1.session, pts1, enrichedSegs1),
                SessionMerger.FragmentInput(proc2.session, pts2, proc2.segments)
            ),
            mergedSessionId = "merged-osm",
            recomputeElevationFusion = false
        )

        val firstSkiRun = merged.segments.firstOrNull { it.type == SegmentType.SKIING }
        assertNotNull(firstSkiRun)
        assertEquals("way/12345", firstSkiRun!!.osmFeatureId)
        assertEquals("14 Familienabfahrt", firstSkiRun.featureName)
        assertEquals("intermediate", firstSkiRun.pisteDifficulty)
        assertEquals(24, firstSkiRun.turnCount)
    }

    @Test
    fun `rejects fewer than 2 sessions or actively recording sessions`() {
        val sampleSession = SkiSession(
            id = "only-one",
            title = "Solo",
            mode = SkiMode.ALPINE,
            startTimeEpochMs = 1_765_500_000_000L,
            endTimeEpochMs = 1_765_503_600_000L,
            isRecording = false
        )
        assertThrows(IllegalArgumentException::class.java) {
            merger.merge(
                fragments = listOf(SessionMerger.FragmentInput(sampleSession, emptyList())),
                mergedSessionId = "m1"
            )
        }

        val recordingSession = sampleSession.copy(id = "rec-1", isRecording = true)
        assertThrows(IllegalArgumentException::class.java) {
            merger.merge(
                fragments = listOf(
                    SessionMerger.FragmentInput(sampleSession, emptyList()),
                    SessionMerger.FragmentInput(recordingSession, emptyList())
                ),
                mergedSessionId = "m2"
            )
        }
    }

    @Test
    fun `previewMerge aggregates date span runs distance and descent`() {
        val s1 = SkiSession(
            id = "1",
            title = "Morning",
            resortName = "Chopok",
            startTimeEpochMs = 1_000L,
            endTimeEpochMs = 5_000L,
            isRecording = false,
            runCount = 4,
            skiDistanceMeters = 12_000.0,
            totalDescentMeters = 2_400.0
        )
        val s2 = SkiSession(
            id = "2",
            title = "Afternoon",
            resortName = "Chopok",
            startTimeEpochMs = 10_000L,
            endTimeEpochMs = 20_000L,
            isRecording = false,
            runCount = 3,
            skiDistanceMeters = 8_500.0,
            totalDescentMeters = 1_650.0
        )

        val preview = merger.previewMerge(listOf(s2, s1))
        assertNotNull(preview)
        assertEquals(2, preview!!.sessionCount)
        assertEquals(1_000L, preview.startTimeEpochMs)
        assertEquals(20_000L, preview.endTimeEpochMs)
        assertEquals(7, preview.estimatedRuns)
        assertEquals(20_500.0, preview.estimatedSkiDistanceMeters, 0.01)
        assertEquals(4_050.0, preview.estimatedDescentMeters, 0.01)
        assertEquals("Chopok", preview.suggestedResortName)
    }
}
