package app.pistelab.android.domain.replay

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.abs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReplayTimelineEngineTest {

    private fun sampleSession(
        trimStartMs: Long? = null,
        trimEndMs: Long? = null
    ): SkiSession = SkiSession(
        id = "sess-1",
        title = "Jasna Alpine Day",
        resortName = "Jasná",
        startTimeEpochMs = 1_700_000_000_000L,
        endTimeEpochMs = 1_700_000_120_000L,
        isRecording = false,
        trimStartTimeMs = trimStartMs,
        trimEndTimeMs = trimEndMs
    )

    private fun samplePoint(
        tsOffsetSec: Long,
        lat: Double,
        lon: Double,
        altM: Double,
        speedMps: Float,
        bearingDeg: Float = 0f,
        lateralG: Float? = null,
        hrBpm: Int? = null,
        state: ActivityState = ActivityState.SKIING
    ): TrackPoint = TrackPoint(
        sessionId = "sess-1",
        timestampEpochMs = 1_700_000_000_000L + tsOffsetSec * 1_000L,
        latitude = lat,
        longitude = lon,
        gpsAltitudeMeters = altM,
        fusedAltitudeMeters = altM,
        horizontalAccuracyMeters = 3f,
        speedMps = speedMps,
        bearingDeg = bearingDeg,
        verticalSpeedMps = -2f,
        slopeDeg = 18f,
        lateralG = lateralG,
        rawState = state,
        heartRateBpm = hrBpm
    )

    @Test
    fun `heading interpolation crosses 359 to 1 degrees continuously through north`() {
        val midForward = ReplayTimelineEngine.interpolateAngleDegrees(359f, 1f, 0.5f)
        assertTrue(
            midForward < 0.05f || midForward > 359.95f,
            "Expected ~0° when interpolating 359° -> 1° at t=0.5, got $midForward"
        )

        val quarterForward = ReplayTimelineEngine.interpolateAngleDegrees(350f, 10f, 0.25f)
        assertEquals(355f, quarterForward, 0.05f)

        val midReverse = ReplayTimelineEngine.interpolateAngleDegrees(1f, 359f, 0.5f)
        assertTrue(
            midReverse < 0.05f || midReverse > 359.95f,
            "Expected ~0° when interpolating 1° -> 359° at t=0.5, got $midReverse"
        )

        val delta = ReplayTimelineEngine.shortestAngleDeltaDegrees(355f, 5f)
        assertEquals(10f, delta, 0.01f)

        val negDelta = ReplayTimelineEngine.shortestAngleDeltaDegrees(5f, 355f)
        assertEquals(-10f, negDelta, 0.01f)
    }

    @Test
    fun `linear interpolation computes accurate mid-point coordinates altitude speed HR and lateral G`() {
        val points = listOf(
            samplePoint(
                tsOffsetSec = 0,
                lat = 48.9500,
                lon = 19.5800,
                altM = 2000.0,
                speedMps = 10f,
                lateralG = 0.8f,
                hrBpm = 140
            ),
            samplePoint(
                tsOffsetSec = 10,
                lat = 48.9400,
                lon = 19.5900,
                altM = 1800.0,
                speedMps = 20f,
                lateralG = 1.6f,
                hrBpm = 160
            )
        )

        val timeline = ReplayTimelineEngine.buildFromSession(
            session = sampleSession(),
            allPoints = points,
            segments = emptyList()
        )

        assertTrue(timeline.isPlayable)
        assertTrue(timeline.hasLateralG)
        assertTrue(timeline.hasHeartRate)
        assertEquals(10_000L, timeline.totalDurationMs)
        assertEquals(200.0, timeline.totalVerticalDropMeters, 0.01)

        val mid = ReplayTimelineEngine.sampleAt(timeline, progress = 0.5f, is3dFlyover = true)
        assertNotNull(mid)
        assertEquals(48.9450, mid!!.latitude, 1e-6)
        assertEquals(19.5850, mid.longitude, 1e-6)
        assertEquals(1900.0, mid.altitudeMeters, 1e-3)
        assertEquals(15f, mid.speedMps, 1e-3f)
        assertEquals(1.2f, mid.lateralG!!, 1e-3f)
        assertEquals(150, mid.heartRateBpm)
        assertEquals(5_000L, mid.elapsedMs)
        assertEquals(100.0, mid.cumulativeVerticalDropMeters, 0.1)
        assertEquals(timeline.totalDistanceMeters * 0.5, mid.cumulativeDistanceMeters, 0.5)
    }

    @Test
    fun `scrubbing clamps out-of-range progress cleanly to 0 and 1`() {
        val points = listOf(
            samplePoint(0, 48.950, 19.580, 1900.0, 5f),
            samplePoint(20, 48.945, 19.585, 1750.0, 15f),
            samplePoint(40, 48.940, 19.590, 1600.0, 12f)
        )
        val timeline = ReplayTimelineEngine.buildFromSession(
            session = sampleSession(),
            allPoints = points,
            segments = emptyList()
        )

        val belowZero = ReplayTimelineEngine.sampleAt(timeline, -0.5f)!!
        val atZero = ReplayTimelineEngine.sampleAt(timeline, 0f)!!
        assertEquals(0f, belowZero.progress, 1e-6f)
        assertEquals(atZero.latitude, belowZero.latitude, 1e-9)
        assertEquals(1900.0, belowZero.altitudeMeters, 1e-3)

        val aboveOne = ReplayTimelineEngine.sampleAt(timeline, 1.8f)!!
        val atOne = ReplayTimelineEngine.sampleAt(timeline, 1f)!!
        assertEquals(1f, aboveOne.progress, 1e-6f)
        assertEquals(atOne.latitude, aboveOne.latitude, 1e-9)
        assertEquals(1600.0, aboveOne.altitudeMeters, 1e-3)
        assertEquals(300.0, aboveOne.cumulativeVerticalDropMeters, 0.1)
    }

    @Test
    fun `playback speed multipliers advance progress proportionally and stop at 1`() {
        val points = listOf(
            samplePoint(0, 48.950, 19.580, 1900.0, 10f),
            samplePoint(40, 48.940, 19.590, 1600.0, 14f)
        )
        val timeline = ReplayTimelineEngine.buildFromSession(
            session = sampleSession(),
            allPoints = points,
            segments = emptyList()
        )
        // 40s duration is within [8s..60s] -> exact real-time base duration = 40_000 ms
        assertEquals(40_000L, timeline.effectiveBaseDurationMs)

        val p1 = ReplayTimelineEngine.advanceProgress(timeline, 0f, 1_000L, ReplayPlaybackSpeed.X1)
        val p2 = ReplayTimelineEngine.advanceProgress(timeline, 0f, 1_000L, ReplayPlaybackSpeed.X2)
        val p4 = ReplayTimelineEngine.advanceProgress(timeline, 0f, 1_000L, ReplayPlaybackSpeed.X4)
        val p8 = ReplayTimelineEngine.advanceProgress(timeline, 0f, 1_000L, ReplayPlaybackSpeed.X8)
        val p16 = ReplayTimelineEngine.advanceProgress(timeline, 0f, 1_000L, ReplayPlaybackSpeed.X16)

        assertEquals(0.025f, p1, 1e-5f)
        assertEquals(p1 * 2f, p2, 1e-5f)
        assertEquals(p1 * 4f, p4, 1e-5f)
        assertEquals(p1 * 8f, p8, 1e-5f)
        assertEquals(p1 * 16f, p16, 1e-5f)

        val clamped = ReplayTimelineEngine.advanceProgress(timeline, 0.95f, 5_000L, ReplayPlaybackSpeed.X8)
        assertEquals(1f, clamped, 1e-6f)
    }

    @Test
    fun `single run slicing isolates target segment while full day spans all active points and respects trim`() {
        val baseTs = 1_700_000_000_000L
        val points = listOf(
            samplePoint(0, 48.940, 19.580, 1200.0, 4f, state = ActivityState.LIFT),
            samplePoint(30, 48.950, 19.580, 1600.0, 4f, state = ActivityState.LIFT),
            samplePoint(60, 48.950, 19.580, 1600.0, 15f, state = ActivityState.SKIING),
            samplePoint(90, 48.945, 19.585, 1400.0, 18f, state = ActivityState.SKIING),
            samplePoint(120, 48.940, 19.590, 1200.0, 12f, state = ActivityState.SKIING),
            samplePoint(180, 48.930, 19.600, 1180.0, 22f, state = ActivityState.IDLE) // post-trim car tail
        )
        val liftSegment = SessionSegment(
            id = "seg-lift-1",
            sessionId = "sess-1",
            orderIndex = 0,
            type = SegmentType.LIFT,
            startTimeEpochMs = baseTs,
            endTimeEpochMs = baseTs + 30_000L,
            distanceMeters = 1100.0,
            elevationGainMeters = 400.0,
            elevationLossMeters = 0.0,
            maxSpeedMps = 4f,
            avgSpeedMps = 4f,
            maxSlopeDeg = 12f,
            avgSlopeDeg = 10f
        )
        val runSegment = SessionSegment(
            id = "seg-run-1",
            sessionId = "sess-1",
            orderIndex = 1,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = baseTs + 60_000L,
            endTimeEpochMs = baseTs + 120_000L,
            distanceMeters = 1500.0,
            elevationGainMeters = 0.0,
            elevationLossMeters = 400.0,
            maxSpeedMps = 18f,
            avgSpeedMps = 15f,
            maxSlopeDeg = 24f,
            avgSlopeDeg = 16f
        )

        val singleRunTimeline = ReplayTimelineEngine.buildFromSession(
            session = sampleSession(trimEndMs = baseTs + 120_000L),
            allPoints = points,
            segments = listOf(liftSegment, runSegment),
            targetSegmentId = "seg-run-1"
        )
        assertTrue(singleRunTimeline.isSingleRun)
        assertEquals(3, singleRunTimeline.samples.size)
        assertEquals(60_000L, singleRunTimeline.totalDurationMs)
        assertEquals(400.0, singleRunTimeline.totalVerticalDropMeters, 0.1)
        assertTrue(singleRunTimeline.samples.all { it.activityState == ActivityState.SKIING })

        val fullDayTimeline = ReplayTimelineEngine.buildFromSession(
            session = sampleSession(trimEndMs = baseTs + 120_000L),
            allPoints = points,
            segments = listOf(liftSegment, runSegment)
        )
        assertFalse(fullDayTimeline.isSingleRun)
        assertEquals(5, fullDayTimeline.samples.size) // excludes t=180s post-trim point
        assertEquals(120_000L, fullDayTimeline.totalDurationMs)
        assertEquals(ActivityState.LIFT, fullDayTimeline.samples.first().activityState)
        assertEquals(ActivityState.SKIING, fullDayTimeline.samples.last().activityState)
    }

    @Test
    fun `camera target adapts pitch bearing and zoom between 3D flyover and 2D modes`() {
        val points = listOf(
            samplePoint(0, 48.950, 19.580, 1900.0, 12f),
            samplePoint(15, 48.945, 19.585, 1750.0, 16f),
            samplePoint(30, 48.940, 19.590, 1600.0, 14f)
        )
        val timeline = ReplayTimelineEngine.buildFromSegment(
            segment = SessionSegment(
                id = "seg-1",
                sessionId = "sess-1",
                orderIndex = 0,
                runNumber = 1,
                type = SegmentType.SKIING,
                startTimeEpochMs = points.first().timestampEpochMs,
                endTimeEpochMs = points.last().timestampEpochMs,
                distanceMeters = 1400.0,
                elevationGainMeters = 0.0,
                elevationLossMeters = 300.0,
                maxSpeedMps = 16f,
                avgSpeedMps = 14f,
                maxSlopeDeg = 20f,
                avgSlopeDeg = 14f
            ),
            allPoints = points
        )

        val frame3d = ReplayTimelineEngine.sampleAt(timeline, 0.5f, is3dFlyover = true)!!
        val frame2d = ReplayTimelineEngine.sampleAt(timeline, 0.5f, is3dFlyover = false)!!

        assertTrue(frame3d.cameraTarget.pitchDeg >= 50.0)
        assertEquals(0.0, frame2d.cameraTarget.pitchDeg, 1e-6)
        assertEquals(0.0, frame2d.cameraTarget.bearingDeg, 1e-6)
        assertTrue(frame3d.cameraTarget.zoom > frame2d.cameraTarget.zoom)
        // 3D mode offsets camera target slightly ahead of skier along heading
        assertTrue(
            abs(frame3d.cameraTarget.latitude - frame3d.latitude) > 1e-5 ||
                abs(frame3d.cameraTarget.longitude - frame3d.longitude) > 1e-5
        )
    }

    @Test
    fun `empty and single point tracks are handled safely without exceptions`() {
        val emptyTimeline = ReplayTimelineEngine.buildFromSession(
            session = sampleSession(),
            allPoints = emptyList(),
            segments = emptyList()
        )
        assertTrue(emptyTimeline.isEmpty)
        assertFalse(emptyTimeline.isPlayable)
        assertNull(ReplayTimelineEngine.sampleAt(emptyTimeline, 0.5f))

        val duplicatePoints = listOf(
            samplePoint(0, 48.950, 19.580, 1900.0, 8f),
            samplePoint(0, 48.950, 19.580, 1900.0, 8f)
        )
        val singleTimeline = ReplayTimelineEngine.buildFromSession(
            session = sampleSession(),
            allPoints = duplicatePoints,
            segments = emptyList()
        )
        assertEquals(1, singleTimeline.samples.size)
        assertFalse(singleTimeline.isPlayable)
        val frame = ReplayTimelineEngine.sampleAt(singleTimeline, 0.3f)
        assertNotNull(frame)
        assertEquals(1900.0, frame!!.altitudeMeters, 1e-3)
    }
}
