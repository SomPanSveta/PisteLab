package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.ui.map.InspectedSkiFeature
import app.pistelab.android.ui.map.SkiFeatureInspector
import app.pistelab.android.ui.map.SkiMapStyleBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

class LiveStatusFeatureMatcherTest {

    private val sampleLine = listOf(
        GeoCoordinate(48.9500, 19.5900),
        GeoCoordinate(48.9600, 19.5900)
    )

    private val sampleDataset = OsmAreaDataset(
        resortName = "Jasná",
        features = listOf(
            // Fragmented lift A1 across two OSM ways
            OsmFeature(
                osmFeatureId = "way/201",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "A1 Priehyba – Chopok",
                aerialwayType = "gondola",
                polyline = sampleLine,
                ref = "A1"
            ),
            OsmFeature(
                osmFeatureId = "way/202",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "A1 Priehyba – Chopok",
                aerialwayType = "gondola",
                polyline = sampleLine,
                ref = "A1"
            ),
            OsmFeature(
                osmFeatureId = "way/203",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "A2 Kosodrevina – Chopok",
                aerialwayType = "gondola",
                polyline = sampleLine,
                ref = "A2"
            ),
            OsmFeature(
                osmFeatureId = "way/204",
                kind = OsmFeatureKind.AERIALWAY,
                displayName = "B3 Biela Púť",
                aerialwayType = "chair_lift",
                polyline = sampleLine,
                ref = "B3"
            ),
            OsmFeature(
                osmFeatureId = "way/101",
                kind = OsmFeatureKind.PISTE,
                displayName = "1a Pretekárska",
                rawPisteDifficulty = "intermediate",
                polyline = sampleLine,
                ref = "1a"
            ),
            OsmFeature(
                osmFeatureId = "way/102",
                kind = OsmFeatureKind.PISTE,
                displayName = "13 Biela Púť",
                rawPisteDifficulty = "easy",
                polyline = sampleLine,
                ref = "13"
            )
        )
    )

    @Test
    fun `matches diacritic-insensitive names, refs, token overlap, and fragmented ways without kind or ref collisions`() {
        val facilities = listOf(
            LiveFacilityStatus(
                name = "A1 Funitel Priehyba - Chopok",
                ref = "A1",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.WIND_HOLD,
                reasonMessage = "Ridge gusts 22 m/s",
                sourceName = "Liftie"
            ),
            LiveFacilityStatus(
                name = "Biela Put Express",
                ref = null,
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN,
                sourceName = "Liftie"
            ),
            LiveFacilityStatus(
                name = "Pretekarska",
                ref = "1a",
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.CLOSED,
                reasonMessage = "Race training",
                sourceName = "Resort Feed"
            )
        )

        val matched = LiveStatusFeatureMatcher.matchDataset(sampleDataset, facilities)
        val byOsmId = matched.associateBy { it.osmFeature.osmFeatureId }

        // Both fragmented ways of A1 receive WIND_HOLD
        assertEquals(OperationalStatus.WIND_HOLD, byOsmId["way/201"]?.facilityStatus?.status)
        assertEquals(OperationalStatus.WIND_HOLD, byOsmId["way/202"]?.facilityStatus?.status)

        // Conflicting ref A2 must NOT match A1
        assertNull(byOsmId["way/203"], "A2 must never match A1 despite shared Chopok token")

        // Diacritic-stripped Biela Put Express matches lift B3 Biela Púť, NOT piste 13 Biela Púť
        assertEquals(OperationalStatus.OPEN, byOsmId["way/204"]?.facilityStatus?.status)
        assertNull(byOsmId["way/102"], "Lift status must never leak onto same-named piste")

        // Piste 1a matches CLOSED
        assertEquals(OperationalStatus.CLOSED, byOsmId["way/101"]?.facilityStatus?.status)

        // Verify 3-layer constant-paint GeoJSON partitioning in SkiFeatureInspector
        val overlays = SkiFeatureInspector.buildLiveStatusOverlayCollections(matched)
        assertEquals(1, overlays.openCollection.features().orEmpty().size)
        assertEquals(2, overlays.windHoldCollection.features().orEmpty().size)
        assertEquals(1, overlays.closedCollection.features().orEmpty().size)
    }

    @Test
    fun `SkiFeatureInspector attaches matched live operational status pill on tapped lift and piste`() {
        val snapshot = LiftieAndResortStatusParser.buildSnapshot(
            resortName = "Jasná",
            fetchedAtEpochMs = 1_765_400_000_000L,
            providerName = "Liftie",
            isLiveOperatorFeed = true,
            facilities = listOf(
                LiveFacilityStatus(
                    name = "A1 Priehyba - Chopok",
                    ref = "A1",
                    kind = OsmFeatureKind.AERIALWAY,
                    status = OperationalStatus.WIND_HOLD,
                    reasonMessage = "High wind on Chopok",
                    updatedAtEpochMs = 1_765_400_000_000L,
                    sourceName = "Liftie"
                )
            )
        )

        val liftLine = LineString.fromLngLats(
            listOf(Point.fromLngLat(19.5900, 48.9500), Point.fromLngLat(19.5900, 48.9600))
        )
        val pmTilesLiftFeature = Feature.fromGeometry(liftLine, null, "999").apply {
            addStringProperty("ref", "A1")
            addStringProperty("name", "A1 Priehyba – Chopok")
            addStringProperty("liftType", "gondola")
        }

        val inspected = SkiFeatureInspector.inspectFeature(
            feature = pmTilesLiftFeature,
            layerIdHint = SkiMapStyleBuilder.LAYER_PMTILES_LIFTS,
            liveStatusSnapshot = snapshot
        ) as InspectedSkiFeature.Lift

        assertNotNull(inspected.liveStatus)
        assertEquals(OperationalStatus.WIND_HOLD, inspected.liveStatus!!.status)
        assertEquals("High wind on Chopok", inspected.liveStatus!!.reasonMessage)
        assertEquals("Liftie", inspected.liveStatus!!.sourceName)
        assertTrue(inspected.liveStatus!!.updatedAtEpochMs == 1_765_400_000_000L)
    }
}
