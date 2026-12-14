package app.pistelab.android.domain.resort

import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.season.SkiSeasonKey
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ResortExplorerCalculatorTest {

    // At 48.95 N: 0.001 deg lat ~ 111.2 m, 0.0001 deg lon ~ 7.3 m
    private val piste1aUpper = listOf(
        GeoCoordinate(48.9500, 19.5900),
        GeoCoordinate(48.9550, 19.5900)
    )
    private val piste1aLower = listOf(
        GeoCoordinate(48.9550, 19.5900),
        GeoCoordinate(48.9600, 19.5900)
    )
    private val piste13Easy = listOf(
        GeoCoordinate(48.9600, 19.5900),
        GeoCoordinate(48.9660, 19.5900)
    )
    private val piste7Black = listOf(
        GeoCoordinate(48.9500, 19.6050),
        GeoCoordinate(48.9580, 19.6050)
    )
    private val unnamedTrailA = listOf(
        GeoCoordinate(48.9520, 19.6120),
        GeoCoordinate(48.9560, 19.6120)
    )
    private val unnamedTrailB = listOf(
        GeoCoordinate(48.9520, 19.6180),
        GeoCoordinate(48.9560, 19.6180)
    )
    private val liftA1Part1 = listOf(
        GeoCoordinate(48.9600, 19.5850),
        GeoCoordinate(48.9550, 19.5850)
    )
    private val liftA1Part2 = listOf(
        GeoCoordinate(48.9550, 19.5850),
        GeoCoordinate(48.9500, 19.5850)
    )
    private val liftB3 = listOf(
        GeoCoordinate(48.9650, 19.5800),
        GeoCoordinate(48.9580, 19.5800)
    )

    private val fragmentedDataset = OsmAreaDataset(
        resortName = "Jasná",
        features = listOf(
            // Fragmented Piste 1a split into 2 OSM ways + duplicate way from overlapping cache
            OsmFeature(
                osmFeatureId = "way/101",
                kind = OsmFeatureKind.PISTE,
                displayName = "1a Pretekárska",
                rawPisteDifficulty = "intermediate",
                polyline = piste1aUpper,
                ref = "1a"
            ),
            OsmFeature(
                osmFeatureId = "way/102",
                kind = OsmFeatureKind.PISTE,
                displayName = "  1A   pretekárska ",
                rawPisteDifficulty = "intermediate",
                polyline = piste1aLower,
                ref = "1a"
            ),
            OsmFeature(
                osmFeatureId = "way/101", // duplicate from overlapping cache box
                kind = OsmFeatureKind.PISTE,
                displayName = "1a Pretekárska",
                rawPisteDifficulty = "intermediate",
                polyline = piste1aUpper,
                ref = "1a"
            ),
            OsmFeature(
                osmFeatureId = "way/103",
                kind = OsmFeatureKind.PISTE,
                displayName = "13 Biela Púť",
                rawPisteDifficulty = "easy",
                polyline = piste13Easy,
                ref = "13"
            ),
            OsmFeature(
                osmFeatureId = "way/104",
                kind = OsmFeatureKind.PISTE,
                displayName = "7 Majstrovská",
                rawPisteDifficulty = "advanced",
                polyline = piste7Black,
                ref = "7"
            ),
            // Two distinct unnamed ways must stay separate
            OsmFeature(
                osmFeatureId = "way/105",
                kind = OsmFeatureKind.PISTE,
                displayName = null,
                rawPisteDifficulty = "easy",
                polyline = unnamedTrailA,
                ref = null
            ),
            OsmFeature(
                osmFeatureId = "way/106",
                kind = OsmFeatureKind.PISTE,
                displayName = null,
                rawPisteDifficulty = "easy",
                polyline = unnamedTrailB,
                ref = null
            ),
            // Fragmented lift A1 split across 2 ways
            OsmFeature(
                osmFeatureId = "way/201",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "A1 Priehyba – Chopok",
                aerialwayType = "gondola",
                polyline = liftA1Part1,
                ref = "A1"
            ),
            OsmFeature(
                osmFeatureId = "way/202",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "A1 Priehyba – Chopok",
                aerialwayType = "gondola",
                polyline = liftA1Part2,
                ref = "A1"
            ),
            OsmFeature(
                osmFeatureId = "way/203",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "B3 Biela Púť",
                aerialwayType = "chair_lift",
                polyline = liftB3,
                ref = "B3"
            )
        )
    )

    @Test
    fun `deduplicates fragmented OSM ways into logical pistes and lifts while keeping unnamed ways distinct`() {
        val logicalPistes = ResortExplorerCalculator.deduplicatePistes(fragmentedDataset.features)
        val logicalLifts = ResortExplorerCalculator.deduplicateLifts(fragmentedDataset.features)

        // 5 logical pistes: 1a (merged 101+102), 13, 7, unnamed 105, unnamed 106
        assertEquals(5, logicalPistes.size)
        val piste1a = logicalPistes.first { it.ref == "1a" }
        assertEquals(setOf("way/101", "way/102"), piste1a.osmFeatureIds)
        assertEquals(2, piste1a.polylines.size)
        // Each 0.005 deg lat ~ 556 m -> merged ~ 1112 m (duplicate way/101 must NOT be double counted)
        assertTrue(piste1a.totalLengthMeters in 1080.0..1150.0, "Got ${piste1a.totalLengthMeters}")

        val unnamedPistes = logicalPistes.filter { it.displayName == null }
        assertEquals(2, unnamedPistes.size)
        assertEquals(setOf("way/105"), unnamedPistes[0].osmFeatureIds)
        assertEquals(setOf("way/106"), unnamedPistes[1].osmFeatureIds)

        // 2 logical lifts: A1 (merged 201+202) and B3 (203)
        assertEquals(2, logicalLifts.size)
        val liftA1 = logicalLifts.first { it.ref == "A1" }
        assertEquals(setOf("way/201", "way/202"), liftA1.osmFeatureIds)
        assertTrue(liftA1.totalLengthMeters in 1080.0..1150.0, "Got ${liftA1.totalLengthMeters}")
    }

    @Test
    fun `hybrid matcher credits both segment-matched pistes and multi-piste spatial continuation without crediting jitter or lifts over pistes`() {
        val baseMs = LocalDate.of(2026, 1, 20).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

        // Single uninterrupted SKIING segment matched only to way/101 (Piste 1a),
        // whose GPS points descend 1a AND continue seamlessly onto Piste 13 (way/103) for > 200 m!
        val continuousDescentPoints = buildLinearTrackPoints(
            sessionId = "s1",
            segmentId = "seg-run-1",
            startMs = baseMs,
            count = 14,
            startLat = 48.9510,
            endLat = 48.9640, // crosses 1a (48.950..48.960) and continues 440 m onto 13 (48.960..48.966)
            lon = 19.5901, // ~7 m east (<= 35 m)
            speedMps = 19.5f,
            state = ActivityState.SKIING
        )

        // Stationary jitter on piste 7 (4 points within 4 m span < 60 m) -> MUST NOT credit piste 7
        val jitterPointsOnPiste7 = (0 until 4).map { idx ->
            TrackPoint(
                sessionId = "s1",
                timestampEpochMs = baseMs + 500_000L + idx * 1_000L,
                latitude = 48.9520 + idx * 0.00001, // ~1.1 m steps -> total span ~3.3 m < 60 m
                longitude = 19.6050,
                gpsAltitudeMeters = 1600.0,
                fusedAltitudeMeters = 1600.0,
                horizontalAccuracyMeters = 4f,
                speedMps = 0.5f,
                bearingDeg = 0f,
                verticalSpeedMps = 0f,
                slopeDeg = 5f,
                rawState = ActivityState.SKIING,
                segmentId = "seg-jitter"
            )
        }

        // Lift ride spatially aligned with B3 (way/203) without segment OSM ID -> spatial lift matcher credits B3!
        val liftB3Points = buildLinearTrackPoints(
            sessionId = "s1",
            segmentId = "seg-lift-b3",
            startMs = baseMs + 700_000L,
            count = 10,
            startLat = 48.9645,
            endLat = 48.9590,
            lon = 19.5801, // ~7 m east (<= 25 m)
            speedMps = 4.5f,
            state = ActivityState.LIFT
        )

        // Segment explicitly matched to Lift A1 (way/202)
        val segments = listOf(
            SessionSegment(
                id = "seg-run-1",
                sessionId = "s1",
                orderIndex = 0,
                runNumber = 1,
                type = SegmentType.SKIING,
                startTimeEpochMs = baseMs,
                endTimeEpochMs = baseMs + 13_000L,
                distanceMeters = 1_500.0,
                elevationGainMeters = 0.0,
                elevationLossMeters = 320.0,
                maxSpeedMps = 22.0f,
                avgSpeedMps = 16.0f,
                maxSlopeDeg = 25f,
                avgSlopeDeg = 16f,
                osmFeatureId = "way/101",
                featureName = "1a Pretekárska",
                pisteDifficulty = "intermediate"
            ),
            SessionSegment(
                id = "seg-lift-a1",
                sessionId = "s1",
                orderIndex = 1,
                runNumber = null,
                type = SegmentType.LIFT,
                startTimeEpochMs = baseMs + 200_000L,
                endTimeEpochMs = baseMs + 420_000L,
                distanceMeters = 1_100.0,
                elevationGainMeters = 320.0,
                elevationLossMeters = 0.0,
                maxSpeedMps = 6.0f,
                avgSpeedMps = 5.0f,
                maxSlopeDeg = 20f,
                avgSlopeDeg = 15f,
                osmFeatureId = "way/202",
                featureName = "A1 Priehyba – Chopok"
            ),
            SessionSegment(
                id = "seg-lift-b3",
                sessionId = "s1",
                orderIndex = 2,
                runNumber = null,
                type = SegmentType.LIFT,
                startTimeEpochMs = baseMs + 700_000L,
                endTimeEpochMs = baseMs + 709_000L,
                distanceMeters = 620.0,
                elevationGainMeters = 140.0,
                elevationLossMeters = 0.0,
                maxSpeedMps = 4.5f,
                avgSpeedMps = 4.2f,
                maxSlopeDeg = 15f,
                avgSlopeDeg = 12f,
                osmFeatureId = null,
                featureName = null
            )
        )

        val session = SkiSession(
            id = "s1",
            title = "Jasná",
            resortName = "Jasná",
            startTimeEpochMs = baseMs,
            endTimeEpochMs = baseMs + 800_000L,
            isRecording = false
        )

        val summary = ResortExplorerCalculator.compute(
            resortName = "Jasná",
            dataset = fragmentedDataset,
            sessionInputs = listOf(
                ResortSessionInput(
                    session = session,
                    segments = segments,
                    trackPoints = continuousDescentPoints + jitterPointsOnPiste7 + liftB3Points
                )
            ),
            selectedSeason = null,
            zoneId = ZoneOffset.UTC
        )

        // 2 of 5 pistes completed: 1a (segment match) + 13 (spatial multi-piste continuation)
        assertEquals(2, summary.completedPistesCount)
        assertEquals(5, summary.totalPistesCount)
        assertEquals(40f, summary.pisteCompletionPct, 0.01f)

        val byRef = summary.pistes.associateBy { it.ref }
        val p1a = byRef.getValue("1a")
        assertTrue(p1a.isCompleted)
        assertEquals(1, p1a.runCount, "Overlapping spatial pass must not double-count segment-matched run")
        assertEquals(22.0f, p1a.bestMaxSpeedMps, 0.01f)

        val p13 = byRef.getValue("13")
        assertTrue(p13.isCompleted, "Uninterrupted continuation onto Piste 13 must credit completion")
        assertEquals(1, p13.runCount)
        assertEquals(19.5f, p13.bestMaxSpeedMps, 0.01f)

        val p7 = byRef.getValue("7")
        assertFalse(p7.isCompleted, "Stationary < 60 m jitter must not credit Piste 7")

        // Both lifts credited: A1 via segment match (way/202), B3 via spatial overlap
        assertEquals(2, summary.completedLiftsCount)
        assertEquals(2, summary.totalLiftsCount)
        assertEquals(100f, summary.liftCompletionPct, 0.01f)

        // Completed feature IDs include ALL fragmented ways of completed pistes (way/101, way/102, way/103)
        assertEquals(setOf("way/101", "way/102", "way/103"), summary.completedPisteFeatureIds)
        assertEquals(setOf("way/104", "way/105", "way/106"), summary.unskiedPisteFeatureIds)
    }

    @Test
    fun `filters completion strictly by winter season versus all-time scope`() {
        val season2425Ms = LocalDate.of(2025, 2, 10).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val season2526Ms = LocalDate.of(2026, 1, 15).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

        val input2425 = ResortSessionInput(
            session = SkiSession(
                id = "s-2425",
                title = "Jasná 2025",
                resortName = "Jasná",
                startTimeEpochMs = season2425Ms,
                endTimeEpochMs = season2425Ms + 3_600_000L,
                isRecording = false
            ),
            segments = listOf(
                SessionSegment(
                    id = "seg-old",
                    sessionId = "s-2425",
                    orderIndex = 0,
                    runNumber = 1,
                    type = SegmentType.SKIING,
                    startTimeEpochMs = season2425Ms,
                    endTimeEpochMs = season2425Ms + 180_000L,
                    distanceMeters = 1_100.0,
                    elevationGainMeters = 0.0,
                    elevationLossMeters = 300.0,
                    maxSpeedMps = 18f,
                    avgSpeedMps = 13f,
                    maxSlopeDeg = 20f,
                    avgSlopeDeg = 14f,
                    osmFeatureId = "way/101",
                    featureName = "1a Pretekárska",
                    pisteDifficulty = "intermediate"
                )
            ),
            trackPoints = emptyList()
        )

        val input2526 = ResortSessionInput(
            session = SkiSession(
                id = "s-2526",
                title = "Jasná 2026",
                resortName = "Jasná",
                startTimeEpochMs = season2526Ms,
                endTimeEpochMs = season2526Ms + 3_600_000L,
                isRecording = false
            ),
            segments = listOf(
                SessionSegment(
                    id = "seg-new",
                    sessionId = "s-2526",
                    orderIndex = 0,
                    runNumber = 1,
                    type = SegmentType.SKIING,
                    startTimeEpochMs = season2526Ms,
                    endTimeEpochMs = season2526Ms + 200_000L,
                    distanceMeters = 900.0,
                    elevationGainMeters = 0.0,
                    elevationLossMeters = 350.0,
                    maxSpeedMps = 24f,
                    avgSpeedMps = 17f,
                    maxSlopeDeg = 32f,
                    avgSlopeDeg = 22f,
                    osmFeatureId = "way/104",
                    featureName = "7 Majstrovská",
                    pisteDifficulty = "advanced"
                )
            ),
            trackPoints = emptyList()
        )

        val allTime = ResortExplorerCalculator.compute(
            resortName = "Jasná",
            dataset = fragmentedDataset,
            sessionInputs = listOf(input2425, input2526),
            selectedSeason = null,
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf(SkiSeasonKey(2025), SkiSeasonKey(2024)), allTime.availableSeasons)
        assertEquals(2, allTime.completedPistesCount)
        assertEquals(40f, allTime.pisteCompletionPct, 0.01f)

        val only2526 = ResortExplorerCalculator.compute(
            resortName = "Jasná",
            dataset = fragmentedDataset,
            sessionInputs = listOf(input2425, input2526),
            selectedSeason = SkiSeasonKey(2025),
            zoneId = ZoneOffset.UTC
        )
        assertEquals(listOf(SkiSeasonKey(2025), SkiSeasonKey(2024)), only2526.availableSeasons)
        assertEquals(1, only2526.completedPistesCount)
        assertEquals(setOf("way/104"), only2526.completedPisteFeatureIds)
        val advancedBucket = only2526.difficultyBreakdown.first { it.rawDifficulty == "advanced" }
        assertEquals(1, advancedBucket.completedCount)
        assertEquals(1, advancedBucket.totalCount)
        assertEquals(100f, advancedBucket.completionPct, 0.01f)
    }

    private fun buildLinearTrackPoints(
        sessionId: String,
        segmentId: String,
        startMs: Long,
        count: Int,
        startLat: Double,
        endLat: Double,
        lon: Double,
        speedMps: Float,
        state: ActivityState
    ): List<TrackPoint> {
        return (0 until count).map { i ->
            val frac = i.toDouble() / (count - 1).coerceAtLeast(1).toDouble()
            val lat = startLat + (endLat - startLat) * frac
            TrackPoint(
                sessionId = sessionId,
                timestampEpochMs = startMs + i * 1_000L,
                latitude = lat,
                longitude = lon,
                gpsAltitudeMeters = 1800.0 - frac * 300.0,
                fusedAltitudeMeters = 1800.0 - frac * 300.0,
                horizontalAccuracyMeters = 3.5f,
                speedMps = speedMps,
                bearingDeg = 0f,
                verticalSpeedMps = if (state == ActivityState.LIFT) 2.5f else -4.0f,
                slopeDeg = 16f,
                rawState = state,
                segmentId = segmentId
            )
        }
    }
}
