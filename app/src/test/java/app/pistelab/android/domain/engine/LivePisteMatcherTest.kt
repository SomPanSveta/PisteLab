package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.SegmentType
import kotlin.math.cos
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LivePisteMatcherTest {

    // Base coordinate in Jasná, Slovakia (48.9500° N, 19.5800° E)
    private val baseLat = 48.9500
    private val baseLon = 19.5800
    private val metersPerDegLat = 111_194.9266
    private val metersPerDegLon = metersPerDegLat * cos(Math.toRadians(baseLat))

    private fun coordAtMeters(northMeters: Double, eastMeters: Double): GeoCoordinate =
        GeoCoordinate(
            latitude = baseLat + northMeters / metersPerDegLat,
            longitude = baseLon + eastMeters / metersPerDegLon
        )

    private fun northSouthPiste(
        id: String,
        ref: String?,
        displayName: String,
        difficulty: String,
        eastOffsetMeters: Double
    ): OsmFeature = OsmFeature(
        osmFeatureId = id,
        kind = OsmFeatureKind.PISTE,
        displayName = displayName,
        rawPisteDifficulty = difficulty,
        polyline = listOf(
            coordAtMeters(northMeters = 500.0, eastMeters = eastOffsetMeters),
            coordAtMeters(northMeters = -500.0, eastMeters = eastOffsetMeters)
        ),
        ref = ref
    )

    private fun eastWestPiste(
        id: String,
        ref: String?,
        displayName: String,
        difficulty: String,
        northOffsetMeters: Double
    ): OsmFeature = OsmFeature(
        osmFeatureId = id,
        kind = OsmFeatureKind.PISTE,
        displayName = displayName,
        rawPisteDifficulty = difficulty,
        polyline = listOf(
            coordAtMeters(northMeters = northOffsetMeters, eastMeters = -500.0),
            coordAtMeters(northMeters = northOffsetMeters, eastMeters = 500.0)
        ),
        ref = ref
    )

    private fun aerialwayLift(
        id: String,
        ref: String?,
        displayName: String,
        aerialwayType: String,
        eastOffsetMeters: Double
    ): OsmFeature = OsmFeature(
        osmFeatureId = id,
        kind = OsmFeatureKind.AERIALWAY,
        displayName = displayName,
        aerialwayType = aerialwayType,
        polyline = listOf(
            coordAtMeters(northMeters = -500.0, eastMeters = eastOffsetMeters),
            coordAtMeters(northMeters = 500.0, eastMeters = eastOffsetMeters)
        ),
        ref = ref
    )

    @Test
    fun `matches exact piste during SKIING with ref, name, difficulty, and confidence`() {
        val matcher = LivePisteMatcher()
        val piste14 = northSouthPiste(
            id = "way/14",
            ref = "14",
            displayName = "14 Familienabfahrt",
            difficulty = "intermediate",
            eastOffsetMeters = 0.0
        )
        val distantPiste = northSouthPiste(
            id = "way/99",
            ref = "99",
            displayName = "99 Far Away",
            difficulty = "advanced",
            eastOffsetMeters = 2_000.0
        )
        matcher.setFeatures(listOf(piste14, distantPiste))

        val pt = coordAtMeters(northMeters = 100.0, eastMeters = 5.0)
        val result = matcher.update(pt.latitude, pt.longitude, SegmentType.SKIING)

        assertNotNull(result)
        assertEquals("way/14", result!!.osmFeatureId)
        assertEquals("14", result.ref)
        assertEquals("Familienabfahrt", result.name)
        assertEquals("14 Familienabfahrt", result.displayLabel)
        assertEquals("intermediate", result.rawDifficultyTag)
        assertFalse(result.isLift)
        assertNull(result.aerialwayType)
        assertEquals(5.0, result.distanceMeters, 0.5)
        assertTrue(result.matchConfidence in 0.85f..0.95f)
    }

    @Test
    fun `matches lift during LIFT and QUEUE while ignoring crossing pistes underneath`() {
        val matcher = LivePisteMatcher()
        val pisteUnderneath = northSouthPiste(
            id = "way/1",
            ref = "1",
            displayName = "1 Pretekárska",
            difficulty = "intermediate",
            eastOffsetMeters = 0.0
        )
        val chairlift = aerialwayLift(
            id = "way/lift1",
            ref = "B4",
            displayName = "B4 Záhradky",
            aerialwayType = "chair_lift",
            eastOffsetMeters = 50.0 // Within 55 m lift threshold, outside 45 m piste threshold
        )
        matcher.setFeatures(listOf(pisteUnderneath, chairlift))

        // Skier is directly on piste 1, 50m from lift -> during LIFT must match lift, NOT piste
        val pt = coordAtMeters(northMeters = 0.0, eastMeters = 0.0)
        val liftCtx = matcher.update(pt.latitude, pt.longitude, SegmentType.LIFT)
        assertNotNull(liftCtx)
        assertEquals("way/lift1", liftCtx!!.osmFeatureId)
        assertTrue(liftCtx.isLift)
        assertEquals("chair_lift", liftCtx.aerialwayType)
        assertEquals("B4", liftCtx.ref)
        assertEquals("Záhradky", liftCtx.name)
        assertNull(liftCtx.rawDifficultyTag)

        // Also matches lift in QUEUE
        val queueCtx = matcher.update(pt.latitude, pt.longitude, SegmentType.QUEUE)
        assertNotNull(queueCtx)
        assertEquals("way/lift1", queueCtx!!.osmFeatureId)
        assertTrue(queueCtx.isLift)

        // Switching to SKIING drops lift lock immediately and locks onto piste
        val skiCtx = matcher.update(pt.latitude, pt.longitude, SegmentType.SKIING)
        assertNotNull(skiCtx)
        assertEquals("way/1", skiCtx!!.osmFeatureId)
        assertFalse(skiCtx.isLift)
    }

    @Test
    fun `hysteresis prevents flicker at crossing pistes on a single noisy fix and switches on two consecutive fixes`() {
        val matcher = LivePisteMatcher()
        val pisteA = northSouthPiste(
            id = "way/A",
            ref = "1",
            displayName = "1 Main Run",
            difficulty = "easy",
            eastOffsetMeters = 0.0
        )
        val pisteB = eastWestPiste(
            id = "way/B",
            ref = "2",
            displayName = "2 Crossing Run",
            difficulty = "intermediate",
            northOffsetMeters = 0.0
        )
        matcher.setFeatures(listOf(pisteA, pisteB))

        // 1. Skiing firmly on Piste A (north = 100m, east = 2m)
        val fix1 = coordAtMeters(northMeters = 100.0, eastMeters = 2.0)
        assertEquals("way/A", matcher.update(fix1.latitude, fix1.longitude, SegmentType.SKIING)?.osmFeatureId)

        // 2. Single noisy fix at crossing slightly closer to B (distA = 12m, distB = 6m -> diff 6m < 25m)
        val crossingGlitch = coordAtMeters(northMeters = 6.0, eastMeters = 12.0)
        val afterGlitch = matcher.update(crossingGlitch.latitude, crossingGlitch.longitude, SegmentType.SKIING)
        assertEquals("way/A", afterGlitch?.osmFeatureId, "Single crossing fix must NOT flicker to Piste B")

        // 3. Back on Piste A past the crossing -> resets pending candidate
        val backOnA = coordAtMeters(northMeters = -40.0, eastMeters = 3.0)
        assertEquals("way/A", matcher.update(backOnA.latitude, backOnA.longitude, SegmentType.SKIING)?.osmFeatureId)

        // 4. Now skier genuinely turns onto Piste B: 1st fix holds A, 2nd consecutive fix switches to B
        val turnB1 = coordAtMeters(northMeters = 5.0, eastMeters = 14.0)
        val turnB2 = coordAtMeters(northMeters = 4.0, eastMeters = 22.0)
        assertEquals("way/A", matcher.update(turnB1.latitude, turnB1.longitude, SegmentType.SKIING)?.osmFeatureId)
        assertEquals("way/B", matcher.update(turnB2.latitude, turnB2.longitude, SegmentType.SKIING)?.osmFeatureId)
    }

    @Test
    fun `switches immediately when new piste is significantly closer by configured margin`() {
        val matcher = LivePisteMatcher()
        val pisteA = northSouthPiste("way/A", "1", "1 Left", "easy", eastOffsetMeters = 0.0)
        val pisteB = northSouthPiste("way/B", "2", "2 Right", "advanced", eastOffsetMeters = 40.0)
        matcher.setFeatures(listOf(pisteA, pisteB))

        val onA = coordAtMeters(northMeters = 0.0, eastMeters = 2.0)
        assertEquals("way/A", matcher.update(onA.latitude, onA.longitude, SegmentType.SKIING)?.osmFeatureId)

        // Jump to 38m east: distA = 38m (still <= 45m), distB = 2m -> margin 36m >= 25m -> immediate switch!
        val stronglyOnB = coordAtMeters(northMeters = 0.0, eastMeters = 38.0)
        assertEquals("way/B", matcher.update(stronglyOnB.latitude, stronglyOnB.longitude, SegmentType.SKIING)?.osmFeatureId)
    }

    @Test
    fun `out-of-range coordinates return null for both pistes and lifts`() {
        val matcher = LivePisteMatcher()
        matcher.setFeatures(
            listOf(
                northSouthPiste("way/1", "1", "1 Blue", "easy", eastOffsetMeters = 0.0),
                aerialwayLift("way/L1", "A1", "A1 Gondola", "gondola", eastOffsetMeters = 0.0)
            )
        )

        // 50m away -> outside 45m piste limit, inside 55m lift limit
        val at50m = coordAtMeters(northMeters = 0.0, eastMeters = 50.0)
        assertNull(matcher.update(at50m.latitude, at50m.longitude, SegmentType.SKIING))
        assertEquals("way/L1", matcher.update(at50m.latitude, at50m.longitude, SegmentType.LIFT)?.osmFeatureId)

        // 65m away -> outside both piste and lift thresholds
        val at65m = coordAtMeters(northMeters = 0.0, eastMeters = 65.0)
        assertNull(matcher.update(at65m.latitude, at65m.longitude, SegmentType.SKIING))
        assertNull(matcher.update(at65m.latitude, at65m.longitude, SegmentType.LIFT))
    }

    @Test
    fun `LiveCurrentRunTracker accumulates vertical, distance, max speed, duration and resets cleanly on lift`() {
        val tracker = LiveCurrentRunTracker()
        val t0 = 1_700_000_000_000L

        // Run 1: drop 120 m, dist 600 m, max speed 15 m/s over 30 s
        val s1 = tracker.processSample(t0, 2000.0, 10.0f, 0.0, SegmentType.SKIING)
        val s2 = tracker.processSample(t0 + 10_000L, 1960.0, 15.0f, 200.0, SegmentType.SKIING)
        val s3 = tracker.processSample(t0 + 20_000L, 1920.0, 13.0f, 200.0, SegmentType.SKIING)
        val s4 = tracker.processSample(t0 + 30_000L, 1880.0, 12.0f, 200.0, SegmentType.SKIING)

        assertNotNull(s1)
        assertNotNull(s4)
        assertTrue(s4!!.isActive)
        assertEquals(120.0, s4.verticalDropMeters, 1e-6)
        assertEquals(600.0, s4.distanceMeters, 1e-6)
        assertEquals(15.0f, s4.maxSpeedMps, 1e-5f)
        assertEquals(30_000L, s4.durationMs)
        // First run of the day has no prior run to beat
        assertFalse(s4.isNewSessionMaxSpeed)
        assertFalse(s4.isNewSessionBestVertical)
        assertNull(s4.speedDeltaVsSessionBestMps)

        // Enter LIFT -> finishes Run 1 (valid: 120m drop >= 25m, 600m dist >= 150m) and resets cleanly
        val onLift = tracker.processSample(t0 + 35_000L, 1885.0, 4.0f, 0.0, SegmentType.LIFT)
        assertNull(onLift)
        assertNull(tracker.currentStats)

        // Run 2: starts fresh from 0 and detects beating Run 1's session max speed (15 m/s) and vertical (120 m)
        val r2s1 = tracker.processSample(t0 + 300_000L, 2050.0, 12.0f, 0.0, SegmentType.SKIING)!!
        assertEquals(0.0, r2s1.verticalDropMeters, 1e-6)
        assertEquals(0.0, r2s1.distanceMeters, 1e-6)
        assertEquals(0L, r2s1.durationMs)
        assertFalse(r2s1.isNewSessionMaxSpeed)
        assertEquals(-3.0f, r2s1.speedDeltaVsSessionBestMps!!, 1e-4f)

        val r2s2 = tracker.processSample(t0 + 310_000L, 1980.0, 18.5f, 350.0, SegmentType.SKIING)!!
        assertTrue(r2s2.isNewSessionMaxSpeed)
        assertEquals(3.5f, r2s2.speedDeltaVsSessionBestMps!!, 1e-4f)
        assertFalse(r2s2.isNewSessionBestVertical)

        val r2s3 = tracker.processSample(t0 + 320_000L, 1900.0, 16.0f, 350.0, SegmentType.SKIING)!!
        assertEquals(150.0, r2s3.verticalDropMeters, 1e-6)
        assertTrue(r2s3.isNewSessionMaxSpeed)
        assertTrue(r2s3.isNewSessionBestVertical)
        assertEquals(30.0, r2s3.verticalDeltaVsSessionBestMeters!!, 1e-6)

        // Enter QUEUE -> resets cleanly
        assertNull(tracker.processSample(t0 + 325_000L, 1900.0, 0.2f, 0.0, SegmentType.QUEUE))
        assertNull(tracker.currentStats)
    }

    @Test
    fun `LiveCurrentRunTracker holds stats during brief IDLE micro-pause and resets after prolonged IDLE`() {
        val tracker = LiveCurrentRunTracker(LiveCurrentRunTracker.Config(idleResetDelayMs = 20_000L))
        val t0 = 1_700_000_000_000L

        tracker.processSample(t0, 2000.0, 11.0f, 0.0, SegmentType.SKIING)
        val beforePause = tracker.processSample(t0 + 10_000L, 1950.0, 14.0f, 250.0, SegmentType.SKIING)!!
        assertEquals(50.0, beforePause.verticalDropMeters, 1e-6)

        // Brief 10s stop on piste -> keeps run active without adding duration
        val duringShortPause = tracker.processSample(t0 + 15_000L, 1950.0, 0.0f, 0.0, SegmentType.IDLE)
        assertNotNull(duringShortPause)
        assertEquals(10_000L, duringShortPause!!.durationMs)

        val stillShortPause = tracker.processSample(t0 + 25_000L, 1950.0, 0.0f, 0.0, SegmentType.IDLE)
        assertNotNull(stillShortPause)

        // Prolonged stop (>= 20s since IDLE entered at t0+15s) -> resets cleanly
        val afterLongPause = tracker.processSample(t0 + 36_000L, 1950.0, 0.0f, 0.0, SegmentType.IDLE)
        assertNull(afterLongPause)
        assertNull(tracker.currentStats)
    }
}
