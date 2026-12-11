package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GhostComparatorTest {

    private val comparator = GhostComparator()
    private val baseEpochMs = 1_765_353_600_000L

    @Test
    fun `interpolates speed and cumulative split time every 5 vertical meters on shared elevation`() {
        // Run A: 2000 m -> 1500 m at -10 m/s vertical, constant 22.0 m/s 3D speed (50 s total).
        // Over shared [1950 m .. 1500 m] (450 m drop), Run A takes exactly 45.0 s.
        val pointsA = (0..50).map { sec ->
            samplePoint(
                offsetSec = sec,
                altitudeMeters = 2_000.0 - sec * 10.0,
                speedMps = 22.0f
            )
        }

        // Run B: 1950 m -> 1450 m at -5 m/s vertical, constant 14.0 m/s 3D speed (100 s total).
        // Over shared [1950 m .. 1500 m] (450 m drop), Run B takes exactly 90.0 s.
        val pointsB = (0..100).map { sec ->
            samplePoint(
                offsetSec = 1_000 + sec,
                altitudeMeters = 1_950.0 - sec * 5.0,
                speedMps = 14.0f
            )
        }

        val result = comparator.compare(pointsA = pointsA, pointsB = pointsB, stepMeters = 5.0)
        assertTrue(result is GhostComparisonResult.Available)
        val avail = result as GhostComparisonResult.Available

        assertEquals(1_950.0, avail.topAltitudeMeters, 0.01)
        assertEquals(1_500.0, avail.bottomAltitudeMeters, 0.01)
        assertEquals(450.0, avail.overlapDropMeters, 0.01)

        // 450 m / 5 m + 1 = 91 grid nodes (1950, 1945, ..., 1500)
        assertEquals(91, avail.samples.size)
        assertEquals(1_950.0, avail.samples.first().altitudeMeters, 0.01)
        assertEquals(1_500.0, avail.samples.last().altitudeMeters, 0.01)

        for (i in 1 until avail.samples.size) {
            val step = avail.samples[i - 1].altitudeMeters - avail.samples[i].altitudeMeters
            assertEquals(5.0, step, 0.01)
        }

        // At topAlt (1950 m), both runs are synchronized to 0.0 s elapsed
        assertEquals(0.0, avail.samples.first().elapsedASec, 0.01)
        assertEquals(0.0, avail.samples.first().elapsedBSec, 0.01)
        assertEquals(0.0, avail.samples.first().deltaTimeSec, 0.01)

        // At bottomAlt (1500 m), Run A took 45.0 s vs Run B 90.0 s -> delta = -45.0 s
        assertEquals(45.0, avail.totalTimeASec, 0.05)
        assertEquals(90.0, avail.totalTimeBSec, 0.05)
        assertEquals(-45.0, avail.finalDeltaTimeSec, 0.05)
        assertEquals(8.0f, avail.maxSpeedAdvantageAMps, 0.05f)
        assertEquals(0.0f, avail.maxSpeedAdvantageBMps, 0.05f)
    }

    @Test
    fun `returns InsufficientOverlap when runs have disjoint elevation ranges`() {
        val summitRun = (0..30).map { sec ->
            samplePoint(offsetSec = sec, altitudeMeters = 2_000.0 - sec * 10.0, speedMps = 18f)
        }
        val valleyNurseryRun = (0..30).map { sec ->
            samplePoint(offsetSec = sec, altitudeMeters = 1_250.0 - sec * 5.0, speedMps = 10f)
        }

        val result = comparator.compare(summitRun, valleyNurseryRun)
        assertTrue(result is GhostComparisonResult.InsufficientOverlap)
    }

    @Test
    fun `ranks candidate runs prioritizing identical osmFeatureId before elevation overlap and others`() {
        val ref = descriptor(
            id = "ref",
            osmFeatureId = "way/1a",
            startAlt = 2_000.0,
            endAlt = 1_400.0
        )
        val samePiste = descriptor(
            id = "same-osm",
            osmFeatureId = "way/1a",
            startAlt = 1_990.0,
            endAlt = 1_410.0
        )
        val sharedElevationUnmapped = descriptor(
            id = "overlap-no-osm",
            osmFeatureId = null,
            startAlt = 1_950.0,
            endAlt = 1_450.0
        )
        val disjointRun = descriptor(
            id = "other-disjoint",
            osmFeatureId = "way/99",
            startAlt = 1_250.0,
            endAlt = 1_050.0
        )

        val ranked = comparator.rankComparableCandidates(
            reference = ref,
            candidates = listOf(disjointRun, sharedElevationUnmapped, samePiste, ref)
        )

        assertEquals(3, ranked.size)
        assertEquals("same-osm", ranked[0].descriptor.segment.id)
        assertEquals(ComparableMatchTier.SAME_OSM_PISTE, ranked[0].matchTier)
        assertEquals("overlap-no-osm", ranked[1].descriptor.segment.id)
        assertEquals(ComparableMatchTier.ELEVATION_OR_SPATIAL_OVERLAP, ranked[1].matchTier)
        assertEquals("other-disjoint", ranked[2].descriptor.segment.id)
        assertEquals(ComparableMatchTier.OTHER_RUN, ranked[2].matchTier)
    }

    private fun samplePoint(
        offsetSec: Int,
        altitudeMeters: Double,
        speedMps: Float
    ) = TrackPoint(
        sessionId = "s",
        timestampEpochMs = baseEpochMs + offsetSec * 1_000L,
        latitude = 48.95,
        longitude = 19.59,
        gpsAltitudeMeters = altitudeMeters,
        fusedAltitudeMeters = altitudeMeters,
        horizontalAccuracyMeters = 3.0f,
        speedMps = speedMps,
        bearingDeg = 0f,
        verticalSpeedMps = -5f,
        slopeDeg = 16f,
        rawState = ActivityState.SKIING
    )

    private fun descriptor(
        id: String,
        osmFeatureId: String?,
        startAlt: Double,
        endAlt: Double
    ) = RunCandidateDescriptor(
        segment = SessionSegment(
            id = id,
            sessionId = "s-1",
            orderIndex = 0,
            runNumber = 1,
            type = SegmentType.SKIING,
            startTimeEpochMs = baseEpochMs,
            endTimeEpochMs = baseEpochMs + 60_000L,
            distanceMeters = 1_500.0,
            startAltitudeMeters = startAlt,
            endAltitudeMeters = endAlt,
            elevationGainMeters = 0.0,
            elevationLossMeters = (startAlt - endAlt).coerceAtLeast(0.0),
            maxSpeedMps = 20f,
            avgSpeedMps = 14f,
            maxSlopeDeg = 22f,
            avgSlopeDeg = 15f,
            osmFeatureId = osmFeatureId
        ),
        sessionTitle = "Jasná",
        sessionStartEpochMs = baseEpochMs
    )
}
