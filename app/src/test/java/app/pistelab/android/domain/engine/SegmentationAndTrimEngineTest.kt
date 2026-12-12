package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SegmentationAndTrimEngineTest {

    private val trimProcessor = TrimProcessor()

    @Test
    fun `classifies standard ski cycle QUEUE to LIFT to SKIING to IDLE with accurate SI metrics`() {
        val generator = SyntheticSkiDayGenerator(startAltitudeMeters = 1_050.0)
            .appendQueue(durationSec = 90, creepSpeedMps = 0.25)
            .appendLift(durationSec = 300, elevationGainMeters = 450.0, horizSpeedMps = 3.8)
            .appendSkiRun(
                activeDurationSec = 200,
                elevationLossMeters = 450.0,
                cruiseHorizSpeedMps = 13.0,
                peakHorizSpeedMps = 17.5
            )
            .appendLodgeBreak(durationSec = 600, walkToLodgeMeters = 180.0)

        val points = generator.buildFilteredPoints()
        val result = trimProcessor.processSession(generator.createBaseSession(), points)

        val segmentTypes = result.segments.map { it.type }
        assertEquals(
            listOf(
                SegmentType.QUEUE,
                SegmentType.LIFT,
                SegmentType.SKIING,
                SegmentType.IDLE
            ),
            segmentTypes
        )

        val session = result.session
        assertEquals(1, session.runCount)
        assertNull(result.suggestedTrimEndTimeMs)

        val skiSegment = result.segments.single { it.type == SegmentType.SKIING }
        assertEquals(1, skiSegment.runNumber)
        assertEquals(450.0, skiSegment.elevationLossMeters, 8.0)
        assertTrue(skiSegment.distanceMeters in 2_500.0..2_800.0)
        assertEquals(17.5f, session.maxSpeedMps, 1.0f)

        assertTrue(session.queueDurationMs in 80_000L..100_000L)
        assertTrue(session.liftDurationMs in 290_000L..310_000L)
        assertTrue(session.skiDurationMs in 190_000L..210_000L)
        assertTrue(session.idleDurationMs >= 580_000L)
    }

    @Test
    fun `merges 30s mid-run stop into single SKIING run while excluding pause from net duration and avg speed`() {
        // Active skiing = 200 s at ~14 m/s horizontal + 400 m vertical drop; mid-run pause = 30 s (< 45 s)
        val generator = SyntheticSkiDayGenerator(startAltitudeMeters = 1_850.0)
            .appendSkiRun(
                activeDurationSec = 200,
                elevationLossMeters = 400.0,
                cruiseHorizSpeedMps = 14.0,
                midPauseAfterSec = 100,
                midPauseDurationSec = 30
            )

        val points = generator.buildFilteredPoints()
        val result = trimProcessor.processSession(generator.createBaseSession(), points)

        val skiRuns = result.segments.filter { it.type == SegmentType.SKIING }
        assertEquals(1, skiRuns.size, "30 s mid-run stop (< 45 s) must not split the ski run")
        assertEquals(1, result.session.runCount)

        val run = skiRuns.single()
        val wallClockDurationMs = run.endTimeEpochMs - run.startTimeEpochMs

        // Total wall-clock span is ~230 s, pausedDurationMs is ~30 s, netDurationMs is ~200 s
        assertTrue(
            wallClockDurationMs in 225_000L..232_000L,
            "Expected wall-clock span ~230 s, got $wallClockDurationMs"
        )
        assertTrue(
            run.pausedDurationMs in 26_000L..34_000L,
            "Expected pausedDurationMs ~30 s, got ${run.pausedDurationMs}"
        )
        assertTrue(
            run.netDurationMs in 196_000L..205_000L,
            "Expected netDurationMs ~200 s (pause excluded), got ${run.netDurationMs}"
        )
        assertEquals(run.netDurationMs, result.session.skiDurationMs)

        // Average speed must reflect pure active skiing (~14.14 m/s 3D), NOT diluted by 30 s pause (~12.3 m/s)
        assertTrue(
            run.avgSpeedMps >= 13.6f,
            "Expected active avgSpeedMps >= 13.6 m/s (undiluted by pause), got ${run.avgSpeedMps}"
        )
    }

    @Test
    fun `splits ski run when mid-run stop is 75s at or above 45s threshold`() {
        val generator = SyntheticSkiDayGenerator(startAltitudeMeters = 1_900.0)
            .appendSkiRun(
                activeDurationSec = 200,
                elevationLossMeters = 400.0,
                cruiseHorizSpeedMps = 14.0,
                midPauseAfterSec = 100,
                midPauseDurationSec = 75
            )

        val points = generator.buildFilteredPoints()
        val result = trimProcessor.processSession(generator.createBaseSession(), points)

        // 75s pause splits into 2 SKIING segments, while session.runCount reports 1 full top-to-bottom descent
        assertEquals(1, result.session.runCount)
        assertEquals(
            listOf(SegmentType.SKIING, SegmentType.IDLE, SegmentType.SKIING),
            result.segments.map { it.type }
        )
    }

    @Test
    fun `merges 60s stopped chairlift mid-ride into a single LIFT segment`() {
        val generator = SyntheticSkiDayGenerator(startAltitudeMeters = 1_100.0)
            .appendQueue(durationSec = 60, creepSpeedMps = 0.25)
            .appendLift(
                durationSec = 300,
                elevationGainMeters = 450.0,
                horizSpeedMps = 3.6,
                midStopAfterSec = 150,
                midStopDurationSec = 60
            )
            .appendSkiRun(
                activeDurationSec = 180,
                elevationLossMeters = 450.0,
                cruiseHorizSpeedMps = 14.0
            )

        val points = generator.buildFilteredPoints()
        val result = trimProcessor.processSession(generator.createBaseSession(), points)

        val liftSegments = result.segments.filter { it.type == SegmentType.LIFT }
        assertEquals(
            1,
            liftSegments.size,
            "60 s stopped chairlift (< 120 s) must remain 1 contiguous LIFT segment"
        )
        assertEquals(450.0, liftSegments.single().elevationGainMeters, 8.0)
        assertEquals(
            listOf(SegmentType.QUEUE, SegmentType.LIFT, SegmentType.SKIING),
            result.segments.map { it.type }
        )
    }

    @Test
    fun `ignores short uphill roller mid-run and rejects short transfer under 25m vertical drop`() {
        // Part A: Short transfer from parking lot to ticket office (14 m drop < 25 m minimum)
        val transferGen = SyntheticSkiDayGenerator(startAltitudeMeters = 1_064.0)
            .appendStandstill(durationSec = 20)
            .appendShortTransfer(
                durationSec = 45,
                elevationLossMeters = 14.0,
                horizDistanceMeters = 220.0
            )
            .appendStandstill(durationSec = 30)

        val transferResult = trimProcessor.processSession(
            transferGen.createBaseSession(),
            transferGen.buildFilteredPoints()
        )
        assertEquals(
            0,
            transferResult.session.runCount,
            "Short transfer (< 25 m drop) must not be counted as a ski run"
        )
        assertTrue(transferResult.segments.all { it.type == SegmentType.IDLE })

        // Part B: Valid 420 m run containing a 10 s / 8 m uphill crest (< 15 m / < 15 s)
        val rollerGen = SyntheticSkiDayGenerator(startAltitudeMeters = 1_900.0)
            .appendSkiRun(
                activeDurationSec = 200,
                elevationLossMeters = 420.0,
                cruiseHorizSpeedMps = 13.5,
                uphillRollerAfterSec = 95,
                uphillRollerDurationSec = 10,
                uphillRollerGainMeters = 8.0
            )

        val rollerResult = trimProcessor.processSession(
            rollerGen.createBaseSession(),
            rollerGen.buildFilteredPoints()
        )
        assertEquals(1, rollerResult.session.runCount)
        assertEquals(listOf(SegmentType.SKIING), rollerResult.segments.map { it.type })
    }

    @Test
    fun `detects forgotten 5-minute 90 kmh car drive and restores exact ski metrics via TrimProcessor`() {
        // 1. Build pure 2-run ski day first to capture ground-truth baseline metrics
        val skiOnlyGen = SyntheticSkiDayGenerator(startAltitudeMeters = 1_050.0)
            .appendQueue(durationSec = 60, creepSpeedMps = 0.25)
            .appendLift(durationSec = 280, elevationGainMeters = 420.0, horizSpeedMps = 3.8)
            .appendSkiRun(
                activeDurationSec = 180,
                elevationLossMeters = 420.0,
                cruiseHorizSpeedMps = 13.0,
                peakHorizSpeedMps = 16.5
            )
            .appendQueue(durationSec = 70, creepSpeedMps = 0.25)
            .appendLift(durationSec = 280, elevationGainMeters = 420.0, horizSpeedMps = 3.8)
            .appendSkiRun(
                activeDurationSec = 190,
                elevationLossMeters = 420.0,
                cruiseHorizSpeedMps = 12.5,
                peakHorizSpeedMps = 15.5
            )
            .appendLodgeBreak(durationSec = 60, walkToLodgeMeters = 150.0)

        val pureSkiEndEpochMs = skiOnlyGen.currentEpochMs
        val baselineResult = trimProcessor.processSession(
            skiOnlyGen.createBaseSession(),
            skiOnlyGen.buildFilteredPoints()
        )
        assertEquals(2, baselineResult.session.runCount)
        assertEquals(16.5f, baselineResult.session.maxSpeedMps, 1.0f)

        // 2. Append forgotten 5-minute (300 s) car drive at 90 km/h (25 m/s) along flat valley road (~0.34° < 4°)
        val withCarGen = skiOnlyGen.appendCarDrive(
            durationSec = 300,
            cruiseSpeedMps = 25.0,
            totalElevationDropMeters = 45.0,
            rampUpSec = 8
        )

        val originalAllPoints = withCarGen.buildFilteredPoints()
        val originalPointCount = originalAllPoints.size
        val untrimmedResult = trimProcessor.processSession(
            withCarGen.createBaseSession(),
            originalAllPoints
        )

        // Untrimmed metrics are polluted by the 90 km/h (25 m/s), ~7.5 km car ride
        assertTrue(
            untrimmedResult.session.maxSpeedMps >= 24.0f,
            "Untrimmed maxSpeedMps should show ~25 m/s (90 km/h) car speed, got ${untrimmedResult.session.maxSpeedMps}"
        )
        assertTrue(
            untrimmedResult.session.skiDistanceMeters > baselineResult.session.skiDistanceMeters + 6_500.0,
            "Untrimmed skiDistanceMeters should be inflated by ~7.4 km car ride"
        )

        // Auto-trim detector flags suggestedTrimEndTimeMs right at the parking-lot car launch
        val suggestedTrimEnd = untrimmedResult.suggestedTrimEndTimeMs
        assertNotNull(suggestedTrimEnd, "Expected suggestedTrimEndTimeMs for 5-min 90 km/h car drive")
        assertTrue(
            kotlin.math.abs(suggestedTrimEnd!! - pureSkiEndEpochMs) <= 5_000L,
            "Expected suggestedTrimEndTimeMs ($suggestedTrimEnd) within 5 s of car launch ($pureSkiEndEpochMs)"
        )

        // 3. Apply non-destructive trim via TrimProcessor
        val trimmedResult = trimProcessor.applyTrim(
            session = untrimmedResult.session,
            originalPoints = originalAllPoints,
            trimStartTimeMs = null,
            trimEndTimeMs = suggestedTrimEnd
        )

        // Non-destructive guarantee: original point list is completely untouched
        assertEquals(originalPointCount, originalAllPoints.size)
        assertEquals(suggestedTrimEnd, trimmedResult.session.trimEndTimeMs)
        assertNull(
            trimmedResult.suggestedTrimEndTimeMs,
            "Trimmed session must no longer report an un-trimmed car drive warning"
        )

        // Max speed, ski distance, and run count return to real ski values
        assertEquals(2, trimmedResult.session.runCount)
        assertEquals(
            baselineResult.session.maxSpeedMps,
            trimmedResult.session.maxSpeedMps,
            0.3f
        )
        assertEquals(
            baselineResult.session.skiDistanceMeters,
            trimmedResult.session.skiDistanceMeters,
            15.0
        )
    }

    @Test
    fun `detects forgotten car drive even on strictly 0-degree dead-flat road`() {
        val gen = SyntheticSkiDayGenerator(startAltitudeMeters = 900.0)
            .appendStandstill(durationSec = 30)
            .appendCarDrive(
                durationSec = 180,
                cruiseSpeedMps = 25.0,
                totalElevationDropMeters = 0.0,
                rampUpSec = 6
            )

        val analysis = SegmentationEngine().analyze(gen.buildFilteredPoints(), "flat-car-test")
        assertNotNull(analysis.suggestedTrimEndTimeMs)
    }

    @Test
    fun `splits lodge break followed by walking into lift queue into IDLE then QUEUE and keeps static 20min break as IDLE`() {
        // Case A: Lodge rest 160 m East (90°), then walk 160 m West (270°) back to lift and shuffle 90 s in queue -> IDLE, QUEUE, LIFT, SKIING
        val lodgeThenQueueGen = SyntheticSkiDayGenerator(startAltitudeMeters = 1_100.0)
            .appendLodgeBreak(durationSec = 500, walkToLodgeMeters = 160.0, bearingDeg = 90f)
            .appendShortTransfer(
                durationSec = 230,
                elevationLossMeters = 0.0,
                horizDistanceMeters = 145.0,
                bearingDeg = 270f
            )
            .appendQueue(durationSec = 80, creepSpeedMps = 0.20, bearingDeg = 270f)
            .appendLift(durationSec = 240, elevationGainMeters = 360.0, horizSpeedMps = 3.6)
            .appendSkiRun(activeDurationSec = 160, elevationLossMeters = 360.0, cruiseHorizSpeedMps = 13.5)

        val resA = trimProcessor.processSession(
            lodgeThenQueueGen.createBaseSession(),
            lodgeThenQueueGen.buildFilteredPoints()
        )
        assertEquals(
            listOf(
                SegmentType.IDLE,
                SegmentType.QUEUE,
                SegmentType.LIFT,
                SegmentType.SKIING
            ),
            resA.segments.map { it.type }
        )

        // Case B: Static 20-minute (> 15 min) standstill right next to base station without creeping forward -> stays IDLE
        val staticBaseBreakGen = SyntheticSkiDayGenerator(startAltitudeMeters = 1_100.0)
            .appendStandstill(durationSec = 20 * 60)
            .appendLift(durationSec = 240, elevationGainMeters = 360.0, horizSpeedMps = 3.6)
            .appendSkiRun(activeDurationSec = 160, elevationLossMeters = 360.0, cruiseHorizSpeedMps = 13.5)

        val resB = trimProcessor.processSession(
            staticBaseBreakGen.createBaseSession(),
            staticBaseBreakGen.buildFilteredPoints()
        )
        assertEquals(
            listOf(
                SegmentType.IDLE,
                SegmentType.LIFT,
                SegmentType.SKIING
            ),
            resB.segments.map { it.type }
        )
    }

    @Test
    fun `supports dual start and end non-destructive trim bounds via TrimProcessor`() {
        val gen = SyntheticSkiDayGenerator(startAltitudeMeters = 1_100.0)
        // Morning parking wait (300 s)
        gen.appendStandstill(durationSec = 300)
        val firstRunWindowStartMs = gen.currentEpochMs

        // Run 1 cycle
        gen.appendQueue(durationSec = 60, creepSpeedMps = 0.25)
            .appendLift(durationSec = 240, elevationGainMeters = 360.0, horizSpeedMps = 3.6)
            .appendSkiRun(activeDurationSec = 160, elevationLossMeters = 360.0, cruiseHorizSpeedMps = 13.5)
        val firstRunWindowEndMs = gen.currentEpochMs

        // Afternoon rest (400 s) to be trimmed out at the end
        gen.appendLodgeBreak(durationSec = 400, walkToLodgeMeters = 150.0)

        val allPoints = gen.buildFilteredPoints()
        val trimmed = trimProcessor.applyTrim(
            session = gen.createBaseSession(),
            originalPoints = allPoints,
            trimStartTimeMs = firstRunWindowStartMs,
            trimEndTimeMs = firstRunWindowEndMs
        )

        assertEquals(firstRunWindowStartMs, trimmed.session.trimStartTimeMs)
        assertEquals(firstRunWindowEndMs, trimmed.session.trimEndTimeMs)
        assertEquals(1, trimmed.session.runCount)
        assertEquals(0L, trimmed.session.idleDurationMs)
        assertEquals(
            listOf(SegmentType.QUEUE, SegmentType.LIFT, SegmentType.SKIING),
            trimmed.segments.map { it.type }
        )
    }

    @Test
    fun `real-time state machine transitions smoothly with hysteresis`() {
        val gen = SyntheticSkiDayGenerator(startAltitudeMeters = 1_100.0)
            .appendStandstill(durationSec = 20)
            .appendLift(durationSec = 60, elevationGainMeters = 90.0, horizSpeedMps = 3.8)
            .appendSkiRun(activeDurationSec = 60, elevationLossMeters = 90.0, cruiseHorizSpeedMps = 13.0)
            .appendStandstill(durationSec = 25)

        val engine = SegmentationEngine()
        val observedStates = ArrayList<ActivityState>()
        for (pt in gen.buildFilteredPoints()) {
            val state = engine.processRealTimePoint(pt)
            if (observedStates.lastOrNull() != state) {
                observedStates.add(state)
            }
        }

        assertEquals(
            listOf(
                ActivityState.UNKNOWN,
                ActivityState.IDLE,
                ActivityState.LIFT,
                ActivityState.SKIING,
                ActivityState.IDLE
            ),
            observedStates
        )
    }

    @Test
    fun `pure domain layer contains zero android framework imports`() {
        val candidates = listOf(
            File("src/main/java/app/pistelab/android/domain"),
            File("app/src/main/java/app/pistelab/android/domain")
        )
        val domainDir = candidates.firstOrNull { it.exists() && it.isDirectory }
        assertNotNull(domainDir, "Could not locate domain/ source directory from working dir")

        val kotlinFiles = domainDir!!.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(kotlinFiles.isNotEmpty(), "Expected Kotlin files inside domain/")

        val forbiddenImports = ArrayList<String>()
        for (file in kotlinFiles) {
            file.useLines { lines ->
                lines.forEachIndexed { lineIdx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("import android.")) {
                        forbiddenImports.add("${file.name}:${lineIdx + 1} -> $trimmed")
                    }
                }
            }
        }

        assertTrue(
            forbiddenImports.isEmpty(),
            "Found forbidden android.* imports in domain/: $forbiddenImports"
        )
    }
}
