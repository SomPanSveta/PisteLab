package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LiftQueueAnalyzerTest {

    @Test
    fun `classifies queue severity boundaries and formats compact labels`() {
        assertEquals(QueueWaitSeverity.SHORT, LiftQueueAnalyzer.classifySeverity(0))
        assertEquals(QueueWaitSeverity.SHORT, LiftQueueAnalyzer.classifySeverity(5))
        assertEquals(QueueWaitSeverity.MODERATE, LiftQueueAnalyzer.classifySeverity(6))
        assertEquals(QueueWaitSeverity.MODERATE, LiftQueueAnalyzer.classifySeverity(15))
        assertEquals(QueueWaitSeverity.HEAVY, LiftQueueAnalyzer.classifySeverity(16))
        assertEquals(QueueWaitSeverity.HEAVY, LiftQueueAnalyzer.classifySeverity(30))

        assertEquals("0-5m", LiftQueueAnalyzer.formatCompactWaitLabel(0, 5, false))
        assertEquals("5-10m", LiftQueueAnalyzer.formatCompactWaitLabel(5, 10, false))
        assertEquals("15m+", LiftQueueAnalyzer.formatCompactWaitLabel(15, null, true))
        assertEquals("15m+", LiftQueueAnalyzer.formatCompactWaitLabel(15, 15, true))
        assertEquals("10m", LiftQueueAnalyzer.formatCompactWaitLabel(10, 10, false))
        assertEquals("10m", LiftQueueAnalyzer.formatCompactWaitLabel(null, 10, false))
    }

    @Test
    fun `extractMapBadges anchors open timed lifts at bottom station and filters non-qualifying features`() {
        val openShortLift = MatchedOsmStatusFeature(
            osmFeature = OsmFeature(
                osmFeatureId = "way/101",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "Biela Púť",
                polyline = listOf(
                    GeoCoordinate(48.9690, 19.5820), // bottom station
                    GeoCoordinate(48.9610, 19.5850) // top station
                ),
                ref = "B3"
            ),
            facilityStatus = LiveFacilityStatus(
                name = "B3 Biela Púť",
                ref = "B3",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN,
                waitTimeMinMinutes = 0,
                waitTimeMaxMinutes = 5,
                waitTimeIsPlus = false
            ),
            matchScore = 1.0f
        )

        val openModerateLift = MatchedOsmStatusFeature(
            osmFeature = OsmFeature(
                osmFeatureId = "way/102",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "Grand Jet",
                polyline = listOf(
                    GeoCoordinate(48.9685, 19.5815),
                    GeoCoordinate(48.9550, 19.5880)
                ),
                ref = "A3"
            ),
            facilityStatus = LiveFacilityStatus(
                name = "A3 Grand Jet",
                ref = "A3",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN,
                waitTimeMinMinutes = 10,
                waitTimeMaxMinutes = 10,
                waitTimeIsPlus = false
            ),
            matchScore = 0.95f
        )

        val openHeavyLift = MatchedOsmStatusFeature(
            osmFeature = OsmFeature(
                osmFeatureId = "way/103",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "Funitel",
                polyline = listOf(
                    GeoCoordinate(48.9580, 19.5870),
                    GeoCoordinate(48.9440, 19.5920)
                ),
                ref = "A1"
            ),
            facilityStatus = LiveFacilityStatus(
                name = "A1 Funitel",
                ref = "A1",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN,
                waitTimeMinMinutes = 20,
                waitTimeMaxMinutes = null,
                waitTimeIsPlus = true
            ),
            matchScore = 0.98f
        )

        val closedLift = MatchedOsmStatusFeature(
            osmFeature = OsmFeature(
                osmFeatureId = "way/104",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "Closed Lift",
                polyline = listOf(GeoCoordinate(48.9600, 19.5800))
            ),
            facilityStatus = LiveFacilityStatus(
                name = "Closed Lift",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.CLOSED,
                waitTimeMinMinutes = 0,
                waitTimeMaxMinutes = 5
            ),
            matchScore = 0.9f
        )

        val noWaitLift = MatchedOsmStatusFeature(
            osmFeature = OsmFeature(
                osmFeatureId = "way/105",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "No Wait Lift",
                polyline = listOf(GeoCoordinate(48.9600, 19.5810))
            ),
            facilityStatus = LiveFacilityStatus(
                name = "No Wait Lift",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN
            ),
            matchScore = 0.9f
        )

        val emptyPolylineLift = MatchedOsmStatusFeature(
            osmFeature = OsmFeature(
                osmFeatureId = "way/106",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "Empty Polyline",
                polyline = emptyList()
            ),
            facilityStatus = LiveFacilityStatus(
                name = "Empty Polyline",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN,
                waitTimeMinMinutes = 5,
                waitTimeMaxMinutes = 5
            ),
            matchScore = 0.9f
        )

        val pisteFeature = MatchedOsmStatusFeature(
            osmFeature = OsmFeature(
                osmFeatureId = "way/201",
                kind = OsmFeatureKind.PISTE,
                displayName = "1a Pretekárska",
                polyline = listOf(GeoCoordinate(48.9500, 19.5900))
            ),
            facilityStatus = LiveFacilityStatus(
                name = "1a Pretekárska",
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.OPEN,
                waitTimeMinMinutes = 0,
                waitTimeMaxMinutes = 5
            ),
            matchScore = 1.0f
        )

        val badges = LiftQueueAnalyzer.extractMapBadges(
            listOf(
                openShortLift,
                openModerateLift,
                openHeavyLift,
                closedLift,
                noWaitLift,
                emptyPolylineLift,
                pisteFeature
            )
        )

        assertEquals(3, badges.size)

        val b3 = badges[0]
        assertEquals("way/101", b3.featureId)
        assertEquals("B3 Biela Púť", b3.liftName)
        assertEquals("B3", b3.liftRef)
        assertEquals(48.9690, b3.latitude, 1e-6)
        assertEquals(19.5820, b3.longitude, 1e-6)
        assertEquals("0-5m", b3.compactLabel)
        assertEquals(QueueWaitSeverity.SHORT, b3.severity)

        val a3 = badges[1]
        assertEquals("10m", a3.compactLabel)
        assertEquals(QueueWaitSeverity.MODERATE, a3.severity)

        val a1 = badges[2]
        assertEquals("20m+", a1.compactLabel)
        assertEquals(QueueWaitSeverity.HEAVY, a1.severity)
        assertTrue(a1.isPlus)
    }

    @Test
    fun `findLeastCrowdedLift returns null when fewer than 2 open timed lifts or waits are uniform`() {
        assertNull(LiftQueueAnalyzer.findLeastCrowdedLift(null))

        val singleLiftSnap = ResortLiveStatusSnapshot(
            resortName = "Jasná",
            fetchedAtEpochMs = 1_765_800_000_000L,
            providerName = "TMR",
            isLiveOperatorFeed = true,
            openLiftsCount = 1,
            totalLiftsCount = 2,
            openPistesCount = 0,
            totalPistesCount = 0,
            facilities = listOf(
                LiveFacilityStatus(
                    name = "A1 Funitel",
                    ref = "A1",
                    kind = OsmFeatureKind.AERIALWAY,
                    status = OperationalStatus.OPEN,
                    waitTimeMinMinutes = 5,
                    waitTimeMaxMinutes = 10
                ),
                LiveFacilityStatus(
                    name = "B1 Záhradky",
                    ref = "B1",
                    kind = OsmFeatureKind.AERIALWAY,
                    status = OperationalStatus.CLOSED,
                    waitTimeMinMinutes = 0,
                    waitTimeMaxMinutes = 5
                )
            )
        )
        assertNull(LiftQueueAnalyzer.findLeastCrowdedLift(singleLiftSnap))

        val equalWaitSnap = singleLiftSnap.copy(
            openLiftsCount = 2,
            facilities = listOf(
                LiveFacilityStatus(
                    name = "A1 Funitel",
                    ref = "A1",
                    kind = OsmFeatureKind.AERIALWAY,
                    status = OperationalStatus.OPEN,
                    waitTimeMinMinutes = 5,
                    waitTimeMaxMinutes = 10
                ),
                LiveFacilityStatus(
                    name = "B1 Záhradky",
                    ref = "B1",
                    kind = OsmFeatureKind.AERIALWAY,
                    status = OperationalStatus.OPEN,
                    waitTimeMinMinutes = 5,
                    waitTimeMaxMinutes = 10
                )
            )
        )
        assertNull(LiftQueueAnalyzer.findLeastCrowdedLift(equalWaitSnap))
    }

    @Test
    fun `findLeastCrowdedLift picks shortest wait and breaks ties by closest bottom station`() {
        val liftFar = LiveFacilityStatus(
            name = "B2 Lúčky",
            ref = "B2",
            kind = OsmFeatureKind.AERIALWAY,
            status = OperationalStatus.OPEN,
            waitTimeMinMinutes = 0,
            waitTimeMaxMinutes = 5
        )
        val liftNear = LiveFacilityStatus(
            name = "B3 Biela Púť",
            ref = "B3",
            kind = OsmFeatureKind.AERIALWAY,
            status = OperationalStatus.OPEN,
            waitTimeMinMinutes = 0,
            waitTimeMaxMinutes = 5
        )
        val liftBusy = LiveFacilityStatus(
            name = "A1 Funitel",
            ref = "A1",
            kind = OsmFeatureKind.AERIALWAY,
            status = OperationalStatus.OPEN,
            waitTimeMinMinutes = 15,
            waitTimeMaxMinutes = 20,
            waitTimeIsPlus = true
        )

        val snapshot = ResortLiveStatusSnapshot(
            resortName = "Jasná",
            fetchedAtEpochMs = 1_765_800_000_000L,
            providerName = "TMR",
            isLiveOperatorFeed = true,
            openLiftsCount = 3,
            totalLiftsCount = 3,
            openPistesCount = 0,
            totalPistesCount = 0,
            facilities = listOf(liftFar, liftNear, liftBusy)
        )

        val matched = listOf(
            MatchedOsmStatusFeature(
                osmFeature = OsmFeature(
                    osmFeatureId = "way/201",
                    kind = OsmFeatureKind.AERIALWAY,
                    displayName = "B2 Lúčky",
                    polyline = listOf(GeoCoordinate(48.9850, 19.6050)) // ~2.5 km away
                ),
                facilityStatus = liftFar,
                matchScore = 1.0f
            ),
            MatchedOsmStatusFeature(
                osmFeature = OsmFeature(
                    osmFeatureId = "way/202",
                    kind = OsmFeatureKind.AERIALWAY,
                    displayName = "B3 Biela Púť",
                    polyline = listOf(GeoCoordinate(48.9692, 19.5822)) // ~30 m away
                ),
                facilityStatus = liftNear,
                matchScore = 1.0f
            ),
            MatchedOsmStatusFeature(
                osmFeature = OsmFeature(
                    osmFeatureId = "way/203",
                    kind = OsmFeatureKind.AERIALWAY,
                    displayName = "A1 Funitel",
                    polyline = listOf(GeoCoordinate(48.9690, 19.5820))
                ),
                facilityStatus = liftBusy,
                matchScore = 1.0f
            )
        )

        val tipWithGps = LiftQueueAnalyzer.findLeastCrowdedLift(
            snapshot = snapshot,
            matchedFeatures = matched,
            userLat = 48.9690,
            userLon = 19.5820
        )

        assertNotNull(tipWithGps)
        assertEquals("B3 Biela Púť", tipWithGps!!.liftName)
        assertEquals("B3", tipWithGps.liftRef)
        assertEquals(0, tipWithGps.minMinutes)
        assertEquals(5, tipWithGps.maxMinutes)
        assertEquals(false, tipWithGps.isPlus)
        assertEquals(20, tipWithGps.comparedMaxWaitMinutes)
        assertNotNull(tipWithGps.distanceMeters)
        assertTrue(tipWithGps.distanceMeters!! in 10.0..100.0)

        // Without user GPS, still returns a valid shortest-wait tip with null distanceMeters
        val tipWithoutGps = LiftQueueAnalyzer.findLeastCrowdedLift(snapshot = snapshot)
        assertNotNull(tipWithoutGps)
        assertEquals(5, tipWithoutGps!!.maxMinutes)
        assertEquals(20, tipWithoutGps.comparedMaxWaitMinutes)
        assertNull(tipWithoutGps.distanceMeters)
    }
}
