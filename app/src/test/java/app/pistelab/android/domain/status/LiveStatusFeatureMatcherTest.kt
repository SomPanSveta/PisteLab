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

    @Test
    fun `deterministic OSM Way ID matching takes priority over fuzzy names and matches unnamed ways`() {
        val cernaHoraDataset = OsmAreaDataset(
            resortName = "Černá hora",
            features = listOf(
                // OSM feature whose name/ref collides with a different facility,
                // but whose exact way ID points to the official Data Hub slope
                OsmFeature(
                    osmFeatureId = "way/300959380",
                    kind = OsmFeatureKind.PISTE,
                    displayName = "Černohorská stará",
                    rawPisteDifficulty = "intermediate",
                    polyline = sampleLine,
                    ref = "1a"
                ),
                // Unnamed fragmented OSM way that would never match by name/ref alone
                OsmFeature(
                    osmFeatureId = "way/99006698",
                    kind = OsmFeatureKind.PISTE,
                    displayName = null,
                    rawPisteDifficulty = "intermediate",
                    polyline = sampleLine,
                    ref = null
                ),
                // Lift matched by exact way ID even with completely different commercial name
                OsmFeature(
                    osmFeatureId = "way/22932689",
                    kind = OsmFeatureKind.AERIALWAY,
                    displayName = "Kabinová lanovka Janské Lázně",
                    aerialwayType = "gondola",
                    polyline = sampleLine,
                    ref = null
                )
            )
        )

        val facilities = listOf(
            // Fuzzy name competitor that would match "Černohorská stará" ref "1a" if Way ID did not win
            LiveFacilityStatus(
                name = "1a Černohorská stará",
                ref = "1a",
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.CLOSED,
                sourceName = "Fuzzy Competitor"
            ),
            // Official Data Hub facility carrying exact OSM way IDs
            LiveFacilityStatus(
                name = "Ford Černohorská",
                ref = "1a2",
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.OPEN,
                sourceName = "Data Hub SkiResort ČERNÁ HORA – PEC",
                osmWayIds = setOf(300959380L, 99006698L)
            ),
            LiveFacilityStatus(
                name = "Černohorský Express",
                ref = "A1",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.WIND_HOLD,
                reasonMessage = "Wind hold",
                sourceName = "Data Hub SkiResort ČERNÁ HORA – PEC",
                osmWayIds = setOf(22932689L)
            )
        )

        val matched = LiveStatusFeatureMatcher.matchDataset(cernaHoraDataset, facilities)
        val byOsmId = matched.associateBy { it.osmFeature.osmFeatureId }

        assertEquals(3, matched.size)

        val way1 = byOsmId["way/300959380"]
        assertNotNull(way1)
        assertEquals("Ford Černohorská", way1!!.facilityStatus.name)
        assertEquals(OperationalStatus.OPEN, way1.facilityStatus.status)
        assertEquals(1.0f, way1.matchScore, 1e-4f)

        val unnamedWay = byOsmId["way/99006698"]
        assertNotNull(unnamedWay)
        assertEquals("Ford Černohorská", unnamedWay!!.facilityStatus.name)
        assertEquals(1.0f, unnamedWay.matchScore, 1e-4f)

        val liftWay = byOsmId["way/22932689"]
        assertNotNull(liftWay)
        assertEquals("Černohorský Express", liftWay!!.facilityStatus.name)
        assertEquals(OperationalStatus.WIND_HOLD, liftWay.facilityStatus.status)
        assertEquals(1.0f, liftWay.matchScore, 1e-4f)

        // Direct lookup via findBestStatusMatch also prefers OSM Way ID over conflicting name/ref
        val directMatch = LiveStatusFeatureMatcher.findBestStatusMatch(
            kind = OsmFeatureKind.PISTE,
            rawName = "1a Černohorská stará",
            rawRef = "1a",
            facilities = facilities,
            osmFeatureId = "way/300959380"
        )
        assertNotNull(directMatch)
        assertEquals("Ford Černohorská", directMatch!!.name)
        assertEquals(OperationalStatus.OPEN, directMatch.status)
    }

    @Test
    fun `normalizes German eszett to ss and strips German lift and piste stopwords cleanly`() {
        assertEquals("weisssee", LiveStatusFeatureMatcher.normalizeText("Weißsee"))
        assertEquals("weisssee", LiveStatusFeatureMatcher.normalizeText("WEIẞSEE"))
        assertEquals("grossglockner", LiveStatusFeatureMatcher.normalizeText("Großglockner"))

        val austrianFacilities = listOf(
            LiveFacilityStatus(
                name = "Weißsee Talabfahrt",
                ref = null,
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.OPEN,
                sourceName = "Intermaps Live"
            ),
            LiveFacilityStatus(
                name = "Gaislachkogl Abfahrt",
                ref = null,
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.CLOSED,
                reasonMessage = "Avalanche closure",
                sourceName = "Intermaps Live"
            ),
            LiveFacilityStatus(
                name = "Gaislachkogl Gondelbahn",
                ref = null,
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.WIND_HOLD,
                reasonMessage = "Weather / wind hold",
                sourceName = "Intermaps Live"
            )
        )

        val matchedWeisssee = LiveStatusFeatureMatcher.findBestStatusMatch(
            kind = OsmFeatureKind.PISTE,
            rawName = "Weisssee Piste",
            rawRef = null,
            facilities = austrianFacilities
        )
        assertNotNull(matchedWeisssee)
        assertEquals("Weißsee Talabfahrt", matchedWeisssee!!.name)
        assertEquals(OperationalStatus.OPEN, matchedWeisssee.status)

        val matchedGaislachPiste = LiveStatusFeatureMatcher.findBestStatusMatch(
            kind = OsmFeatureKind.PISTE,
            rawName = "Gaislachkogl",
            rawRef = null,
            facilities = austrianFacilities
        )
        assertNotNull(matchedGaislachPiste)
        assertEquals("Gaislachkogl Abfahrt", matchedGaislachPiste!!.name)
        assertEquals(OperationalStatus.CLOSED, matchedGaislachPiste.status)

        val matchedGaislachLift = LiveStatusFeatureMatcher.findBestStatusMatch(
            kind = OsmFeatureKind.AERIALWAY,
            rawName = "Gaislachkogl Kabinenbahn",
            rawRef = null,
            facilities = austrianFacilities
        )
        assertNotNull(matchedGaislachLift)
        assertEquals("Gaislachkogl Gondelbahn", matchedGaislachLift!!.name)
        assertEquals(OperationalStatus.WIND_HOLD, matchedGaislachLift.status)
    }
}
