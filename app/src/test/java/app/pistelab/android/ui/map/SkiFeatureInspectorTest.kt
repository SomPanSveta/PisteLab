package app.pistelab.android.ui.map

import app.pistelab.android.R
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SnowConditionGrade
import app.pistelab.android.ui.i18n.OsmPisteDifficulty
import app.pistelab.android.ui.i18n.PisteMarkerShape
import app.pistelab.android.ui.i18n.UiText
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

class SkiFeatureInspectorTest {

    private val sampleSegments = listOf(
        sampleSegment(
            id = "run-1",
            order = 0,
            type = SegmentType.SKIING,
            runNumber = 1,
            osmFeatureId = "way/101",
            featureName = "1a Pretekárska",
            pisteDifficulty = "intermediate",
            maxSpeedMps = 20.0f // 72.0 km/h
        ),
        sampleSegment(
            id = "lift-1",
            order = 1,
            type = SegmentType.LIFT,
            runNumber = null,
            osmFeatureId = "way/205",
            featureName = "A1 Priehyba – Chopok",
            pisteDifficulty = null,
            maxSpeedMps = 6.0f
        ),
        sampleSegment(
            id = "run-2",
            order = 2,
            type = SegmentType.SKIING,
            runNumber = 2,
            osmFeatureId = "way/101",
            featureName = "1a Pretekárska",
            pisteDifficulty = "intermediate",
            maxSpeedMps = 23.5f // 84.6 km/h
        ),
        sampleSegment(
            id = "lift-2",
            order = 3,
            type = SegmentType.LIFT,
            runNumber = null,
            osmFeatureId = "way/205",
            featureName = "A1 Priehyba – Chopok",
            pisteDifficulty = null,
            maxSpeedMps = 5.8f
        )
    )

    @Test
    fun `inspectFeature maps tapped piste with EU vs North America difficulty badge and matches day run count and top speed`() {
        val line = LineString.fromLngLats(
            listOf(
                Point.fromLngLat(19.5900, 48.9500),
                Point.fromLngLat(19.5900, 48.9650)
            )
        )
        val pmTilesRunFeature = Feature.fromGeometry(line, null, "101").apply {
            addStringProperty("id", "way/101")
            addStringProperty("ref", "1a")
            addStringProperty("name", "1a Pretekárska")
            addStringProperty("difficulty", "intermediate")
            addStringProperty("uses", "downhill")
        }

        val inspectedEu = SkiFeatureInspector.inspectFeature(
            feature = pmTilesRunFeature,
            layerIdHint = SkiMapStyleBuilder.LAYER_PMTILES_RUNS,
            segments = sampleSegments,
            pisteColorScheme = PisteColorScheme.EUROPE,
            measurementSystem = MeasurementSystem.METRIC,
            locale = Locale.US
        )
        assertTrue(inspectedEu is InspectedSkiFeature.Piste)
        val pisteEu = inspectedEu as InspectedSkiFeature.Piste
        assertEquals("1a", pisteEu.refBadge)
        assertEquals(UiText.DynamicString("Pretekárska"), pisteEu.title)
        assertEquals(OsmPisteDifficulty.INTERMEDIATE, pisteEu.visualSpec.difficulty)
        assertEquals(PisteMarkerShape.CIRCLE, pisteEu.visualSpec.shape)
        assertEquals(UiText.StringResource(R.string.map_feature_piste_type_downhill), pisteEu.pisteTypeLabel)
        assertTrue(pisteEu.hasSessionContext)
        assertEquals(2, pisteEu.dayRunCount)
        assertNotNull(pisteEu.dayMaxSpeed)
        assertEquals("84.6", pisteEu.dayMaxSpeed!!.numericText)
        assertEquals(R.string.unit_kmh, pisteEu.dayMaxSpeed.unitResId)
        assertNotNull(pisteEu.lengthText)

        // North America scheme maps "extreme" -> EXPERT DOUBLE_DIAMOND and formats mph
        val extremeFeature = Feature.fromGeometry(line).apply {
            addStringProperty("name", "Corbet's Couloir")
            addStringProperty("difficulty", "extreme")
            addStringProperty("piste:type", "freeride")
        }
        val inspectedNa = SkiFeatureInspector.inspectFeature(
            feature = extremeFeature,
            layerIdHint = SkiMapStyleBuilder.LAYER_PMTILES_RUNS,
            segments = emptyList(),
            pisteColorScheme = PisteColorScheme.NORTH_AMERICA,
            measurementSystem = MeasurementSystem.IMPERIAL,
            locale = Locale.US
        ) as InspectedSkiFeature.Piste
        assertEquals(OsmPisteDifficulty.EXPERT, inspectedNa.visualSpec.difficulty)
        assertEquals(PisteMarkerShape.DOUBLE_DIAMOND, inspectedNa.visualSpec.shape)
        assertEquals(UiText.StringResource(R.string.map_feature_piste_type_freeride), inspectedNa.pisteTypeLabel)
    }

    @Test
    fun `inspectFeature maps tapped lift type capacity length and matches day lift ride count`() {
        val liftLine = LineString.fromLngLats(
            listOf(
                Point.fromLngLat(19.5910, 48.9700),
                Point.fromLngLat(19.5910, 48.9500)
            )
        )
        val liftFeature = Feature.fromGeometry(liftLine).apply {
            addStringProperty("osmFeatureId", "way/205")
            addStringProperty("ref", "A1")
            addStringProperty("name", "A1 Priehyba – Chopok")
            addStringProperty("liftType", "gondola")
            addNumberProperty("capacity", 2800)
        }

        val inspected = SkiFeatureInspector.inspectFeature(
            feature = liftFeature,
            layerIdHint = SkiMapStyleBuilder.LAYER_PMTILES_LIFTS,
            segments = sampleSegments,
            measurementSystem = MeasurementSystem.METRIC,
            locale = Locale.US
        )
        assertTrue(inspected is InspectedSkiFeature.Lift)
        val lift = inspected as InspectedSkiFeature.Lift
        assertEquals("A1", lift.refBadge)
        assertEquals(UiText.DynamicString("Priehyba – Chopok"), lift.title)
        assertEquals(UiText.StringResource(R.string.map_feature_lift_gondola), lift.liftTypeLabel)
        assertEquals(
            UiText.StringResource(R.string.map_feature_capacity_format, listOf(2800)),
            lift.capacityText
        )
        assertNotNull(lift.lengthText)
        assertEquals(2, lift.dayRideCount)
    }

    @Test
    fun `buildLocalOsmOverlayCollections deduplicates cached resort features and assigns regional contrast colors`() {
        val sampleCachedGeoJson = """
            {
              "type": "FeatureCollection",
              "resortName": "Jasná",
              "features": [
                {
                  "type": "Feature",
                  "id": "way/101",
                  "properties": {
                    "osmFeatureId": "way/101",
                    "featureKind": "PISTE",
                    "name": "7 Majstrovská",
                    "piste:difficulty": "advanced"
                  },
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[19.59, 48.95], [19.59, 48.96]]
                  }
                },
                {
                  "type": "Feature",
                  "id": "way/205",
                  "properties": {
                    "osmFeatureId": "way/205",
                    "featureKind": "AERIALWAY",
                    "name": "B3 Biela Púť",
                    "aerialway": "chair_lift"
                  },
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[19.58, 48.96], [19.58, 48.95]]
                  }
                }
              ]
            }
        """.trimIndent()

        val collections = SkiFeatureInspector.buildLocalOsmOverlayCollections(
            cachedGeoJsonPayloads = listOf(sampleCachedGeoJson, sampleCachedGeoJson),
            resolvedScheme = ResolvedPisteColorScheme.EUROPE,
            isDarkMap = true
        )

        val runs = collections.runsCollection.features().orEmpty()
        val lifts = collections.liftsCollection.features().orEmpty()
        assertEquals(1, runs.size, "Duplicate osmFeatureId across overlapping caches must be deduplicated")
        assertEquals(1, lifts.size)
        // Black run on dark OLED map must get high-contrast light casing #F9FAFB so it never vanishes
        assertEquals("#1F2937", runs.first().getStringProperty(SkiFeatureInspector.PROP_COLOR))
        assertEquals("#F9FAFB", runs.first().getStringProperty(SkiFeatureInspector.PROP_CASING_COLOR))
    }

    @Test
    fun `inspectFeature surfaces TMR snow depth condition grade and lift wait time`() {
        val snapshot = ResortLiveStatusSnapshot(
            resortName = "Štrbské Pleso",
            fetchedAtEpochMs = 1_765_700_000_000L,
            providerName = "TMR Live (vt.sk)",
            isLiveOperatorFeed = true,
            openLiftsCount = 1,
            totalLiftsCount = 1,
            openPistesCount = 1,
            totalPistesCount = 1,
            facilities = listOf(
                LiveFacilityStatus(
                    name = "Solisko",
                    ref = "1",
                    kind = OsmFeatureKind.PISTE,
                    status = OperationalStatus.OPEN,
                    sourceName = "TMR Live (vt.sk)",
                    snowDepthMeters = 0.80f,
                    snowConditionGrade = SnowConditionGrade.VERY_GOOD
                ),
                LiveFacilityStatus(
                    name = "Solisko Expres",
                    ref = "A",
                    kind = OsmFeatureKind.AERIALWAY,
                    status = OperationalStatus.OPEN,
                    sourceName = "TMR Live (vt.sk)",
                    waitTimeMinMinutes = 5,
                    waitTimeMaxMinutes = 10
                )
            )
        )

        val slopeFeature = Feature.fromGeometry(
            LineString.fromLngLats(
                listOf(
                    Point.fromLngLat(20.056, 49.136),
                    Point.fromLngLat(20.062, 49.126)
                )
            )
        ).apply {
            addStringProperty("featureKind", "PISTE")
            addStringProperty("ref", "1")
            addStringProperty("name", "Solisko")
            addStringProperty("piste:difficulty", "intermediate")
        }

        val inspectedSlope = SkiFeatureInspector.inspectFeature(
            feature = slopeFeature,
            measurementSystem = MeasurementSystem.METRIC,
            liveStatusSnapshot = snapshot,
            locale = Locale.US
        ) as InspectedSkiFeature.Piste
        assertEquals(OperationalStatus.OPEN, inspectedSlope.liveStatus?.status)
        assertEquals(SnowConditionGrade.VERY_GOOD, inspectedSlope.liveStatus?.snowConditionGrade)
        assertTrue(inspectedSlope.liveStatus?.snowDepthText != null)
        assertTrue(inspectedSlope.liveStatus?.snowConditionText != null)

        val liftFeature = Feature.fromGeometry(
            LineString.fromLngLats(
                listOf(
                    Point.fromLngLat(20.062, 49.126),
                    Point.fromLngLat(20.056, 49.136)
                )
            )
        ).apply {
            addStringProperty("featureKind", "AERIALWAY")
            addStringProperty("aerialway", "chair_lift")
            addStringProperty("ref", "A")
            addStringProperty("name", "Solisko Expres")
        }

        val inspectedLift = SkiFeatureInspector.inspectFeature(
            feature = liftFeature,
            measurementSystem = MeasurementSystem.METRIC,
            liveStatusSnapshot = snapshot,
            locale = Locale.US
        ) as InspectedSkiFeature.Lift
        assertEquals(OperationalStatus.OPEN, inspectedLift.liveStatus?.status)
        assertTrue(inspectedLift.liveStatus?.waitTimeText != null)
    }

    @Test
    fun `isLiveStatusSnapshotRelevantForCoordinate blocks cross-resort leakage between nearby Tatras resorts and Alps`() {
        val tlSnap = ResortLiveStatusSnapshot(
            resortName = "Tatranská Lomnica",
            fetchedAtEpochMs = 1_765_700_000_000L,
            providerName = "TMR Live (vt.sk)",
            isLiveOperatorFeed = true,
            openLiftsCount = 5,
            totalLiftsCount = 10,
            openPistesCount = 6,
            totalPistesCount = 12,
            centerLatitude = 49.1806,
            centerLongitude = 20.2333
        )
        // Same resort (Tatranská Lomnica) -> relevant
        assertTrue(isLiveStatusSnapshotRelevantForCoordinate(tlSnap, 49.1890 to 20.2340))
        // Nearby Štrbské Pleso (13.7 km away) and Starý Smokovec (2.6 km away) -> MUST NOT leak!
        assertFalse(isLiveStatusSnapshotRelevantForCoordinate(tlSnap, 49.1362 to 20.0569))
        assertFalse(isLiveStatusSnapshotRelevantForCoordinate(tlSnap, 49.1583 to 20.2236))
        // Foreign resort (Zermatt) -> MUST NOT leak!
        assertFalse(isLiveStatusSnapshotRelevantForCoordinate(tlSnap, 46.0207 to 7.7491))
    }

    @Test
    fun `isLiveStatusSnapshotRelevantForCoordinate blocks cross-resort leakage between nearby Czech Krkonose resorts`() {
        val pecSnap = ResortLiveStatusSnapshot(
            resortName = "Pec pod Sněžkou",
            fetchedAtEpochMs = 1_765_700_000_000L,
            providerName = "Data Hub SkiResort ČERNÁ HORA – PEC",
            isLiveOperatorFeed = true,
            openLiftsCount = 8,
            totalLiftsCount = 11,
            openPistesCount = 12,
            totalPistesCount = 14,
            centerLatitude = 50.6925,
            centerLongitude = 15.7310
        )
        assertTrue(isLiveStatusSnapshotRelevantForCoordinate(pecSnap, 50.6925 to 15.7310))
        // Nearby Velká Úpa (~3.1 km) and Černá hora (~6.9 km) must NOT receive Pec snapshot
        assertFalse(isLiveStatusSnapshotRelevantForCoordinate(pecSnap, 50.6880 to 15.7745))
        assertFalse(isLiveStatusSnapshotRelevantForCoordinate(pecSnap, 50.6365 to 15.7740))
        // Špindlerův Mlýn (~9.2 km) must NOT receive Pec snapshot
        assertFalse(isLiveStatusSnapshotRelevantForCoordinate(pecSnap, 50.7259 to 15.6094))
    }

    @Test
    fun `inspectFeature matches live status by deterministic OSM Way ID even when names differ`() {
        val liftFeature = Feature.fromGeometry(
            LineString.fromLngLats(
                listOf(Point.fromLngLat(15.7740, 50.6365), Point.fromLngLat(15.7413, 50.6531))
            )
        ).apply {
            addStringProperty("osmFeatureId", "way/987654321")
            addStringProperty("featureKind", "AERIALWAY")
            addStringProperty("aerialway", "gondola")
            addStringProperty("name", "OSM Alternate Name")
        }
        val snapshot = ResortLiveStatusSnapshot(
            resortName = "Černá hora – Janské Lázně",
            fetchedAtEpochMs = 1_765_700_000_000L,
            providerName = "Data Hub SkiResort ČERNÁ HORA – PEC",
            isLiveOperatorFeed = true,
            openLiftsCount = 1,
            totalLiftsCount = 1,
            openPistesCount = 0,
            totalPistesCount = 0,
            facilities = listOf(
                LiveFacilityStatus(
                    name = "Černohorský Express",
                    ref = "A1",
                    kind = OsmFeatureKind.AERIALWAY,
                    status = OperationalStatus.WIND_HOLD,
                    reasonMessage = "Wind hold",
                    osmWayIds = setOf(987654321L)
                )
            )
        )

        val inspected = SkiFeatureInspector.inspectFeature(
            feature = liftFeature,
            measurementSystem = MeasurementSystem.METRIC,
            liveStatusSnapshot = snapshot,
            locale = Locale.US
        ) as InspectedSkiFeature.Lift

        assertEquals(OperationalStatus.WIND_HOLD, inspected.liveStatus?.status)
        assertEquals("Wind hold", inspected.liveStatus?.reasonMessage)
    }

    private fun sampleSegment(
        id: String,
        order: Int,
        type: SegmentType,
        runNumber: Int?,
        osmFeatureId: String?,
        featureName: String?,
        pisteDifficulty: String?,
        maxSpeedMps: Float
    ) = SessionSegment(
        id = id,
        sessionId = "s-1",
        orderIndex = order,
        runNumber = runNumber,
        type = type,
        startTimeEpochMs = 1_765_353_600_000L + order * 300_000L,
        endTimeEpochMs = 1_765_353_600_000L + (order + 1) * 300_000L,
        distanceMeters = 1850.0,
        elevationGainMeters = if (type == SegmentType.LIFT) 480.0 else 0.0,
        elevationLossMeters = if (type == SegmentType.SKIING) 480.0 else 0.0,
        maxSpeedMps = maxSpeedMps,
        avgSpeedMps = maxSpeedMps * 0.7f,
        maxSlopeDeg = 26f,
        avgSlopeDeg = 17f,
        osmFeatureId = osmFeatureId,
        featureName = featureName,
        pisteDifficulty = pisteDifficulty
    )
}
