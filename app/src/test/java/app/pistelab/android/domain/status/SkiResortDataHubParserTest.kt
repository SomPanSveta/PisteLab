package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkiResortDataHubParserTest {

    private val sampleStatusJson = """
        {
          "meta": {
            "schemaVersion": "2.3.0",
            "snapshotAt": "2026-12-14T10:00:22+01:00",
            "attribution": [
              "Data Hub SkiResort ČERNÁ HORA – PEC",
              "Zdroj dat: www.holidayinfo.cz, (c) Sitour CZ"
            ]
          },
          "data": [
            {
              "areaId": "area:cerna-hora",
              "name": "Černá hora",
              "items": [
                {
                  "entityId": "attraction:cerna-hora:sankovani-panorama",
                  "entityType": "attraction",
                  "name": "Sáňkování Panorama",
                  "session": "day",
                  "status": "open"
                },
                {
                  "entityId": "lift:cerna-hora:a1",
                  "entityType": "lift",
                  "name": "Černohorský Express",
                  "session": "day",
                  "status": "open",
                  "reason": null,
                  "observedAt": "2026-12-14T08:30:00+01:00",
                  "todayHours": { "opens": "08:30", "closes": "16:00" },
                  "note": null
                },
                {
                  "entityId": "lift:cerna-hora:a2",
                  "entityType": "lift",
                  "name": "Protěž",
                  "session": "day",
                  "status": "hold",
                  "reason": "weather-wind",
                  "observedAt": "2026-12-14T09:15:00+01:00",
                  "todayHours": null,
                  "note": "Silný vítr na hřebeni"
                },
                {
                  "entityId": "lift:cerna-hora:a2",
                  "entityType": "lift",
                  "name": "Protěž",
                  "session": "evening",
                  "status": "closed",
                  "reason": "schedule",
                  "observedAt": "2026-11-19T14:30:17+01:00"
                },
                {
                  "entityId": "lift:cerna-hora:a3",
                  "entityType": "lift",
                  "name": "Anděl",
                  "session": "day",
                  "status": "hold",
                  "reason": "technical",
                  "note": null
                },
                {
                  "entityId": "lift:cerna-hora:a4",
                  "entityType": "lift",
                  "name": "Hofmanky Express",
                  "session": "day",
                  "status": "scheduled",
                  "reason": null,
                  "todayHours": { "opens": "09:00", "closes": "16:00" }
                },
                {
                  "entityId": "slope:cerna-hora:1a2",
                  "entityType": "slope",
                  "name": "Ford Černohorská",
                  "session": "day",
                  "status": "open",
                  "reason": null,
                  "observedAt": "2026-12-14T08:00:00+01:00"
                },
                {
                  "entityId": "slope:cerna-hora:3a",
                  "entityType": "slope",
                  "name": "Anděl",
                  "session": "day",
                  "status": "partial",
                  "reason": "snowmaking",
                  "note": "Horní úsek"
                },
                {
                  "entityId": "slope:cerna-hora:2a",
                  "entityType": "slope",
                  "name": "Protěž",
                  "session": "day",
                  "status": "closed",
                  "reason": null
                }
              ]
            },
            {
              "areaId": "area:pec",
              "name": "Pec pod Sněžkou",
              "items": [
                {
                  "entityId": "lift:pec:b1",
                  "entityType": "lift",
                  "name": "Javor 1",
                  "session": "day",
                  "status": "open"
                },
                {
                  "entityId": "slope:pec:1b",
                  "entityType": "slope",
                  "name": "Javor 1",
                  "session": "day",
                  "status": "open"
                }
              ]
            }
          ]
        }
    """.trimIndent()

    private val sampleLiftsJson = """
        {
          "data": [
            {
              "id": "lift:cerna-hora:a1",
              "name": "Černohorský Express",
              "designation": "A1",
              "lengthMeters": 2303,
              "bottomStationElevationMeters": 698,
              "topStationElevationMeters": 1260,
              "externalIds": {
                "osm": ["way/22932689"]
              }
            },
            {
              "id": "lift:cerna-hora:a2",
              "name": "Protěž",
              "designation": "A2",
              "lengthMeters": 1300,
              "bottomStationElevationMeters": 702,
              "topStationElevationMeters": 1001,
              "externalIds": {
                "osm": ["way/99006708"]
              }
            },
            {
              "id": "lift:cerna-hora:a3",
              "name": "Anděl",
              "designation": "A3",
              "lengthMeters": 1250
            },
            {
              "id": "lift:cerna-hora:a4",
              "name": "Hofmanky Express",
              "designation": "A4",
              "lengthMeters": 1445
            }
          ]
        }
    """.trimIndent()

    private val sampleSlopesJson = """
        {
          "data": [
            {
              "id": "slope:cerna-hora:1a2",
              "name": "Ford Černohorská",
              "designation": "1a2",
              "difficulty": "intermediate",
              "lengthMeters": 1400,
              "topElevationMeters": 1016,
              "bottomElevationMeters": 697,
              "externalIds": {
                "osm": ["way/300959380", "way/99006698", "relation/12345"]
              }
            },
            {
              "id": "slope:cerna-hora:3a",
              "name": "Anděl",
              "designation": "3a",
              "difficulty": "easy",
              "lengthMeters": 1300,
              "topElevationMeters": 1260,
              "bottomElevationMeters": 1005,
              "externalIds": {
                "osm": ["way/99006704"]
              }
            },
            {
              "id": "slope:cerna-hora:2a",
              "name": "Protěž",
              "designation": "2a",
              "difficulty": "intermediate-difficult",
              "lengthMeters": 1450,
              "externalIds": {
                "osm": ["way/32612290"]
              }
            }
          ]
        }
    """.trimIndent()

    private val sampleWeatherJson = """
        {
          "data": [
            { "areaId": "area:cerna-hora", "property": "snow-depth-min", "value": 80, "unit": "cm" },
            { "areaId": "area:cerna-hora", "property": "snow-depth-max", "value": 115, "unit": "cm" },
            { "areaId": "area:cerna-hora", "property": "air-temperature", "value": -4.8, "unit": "°C" },
            { "areaId": "area:pec", "property": "snow-depth-min", "value": 90, "unit": "cm" },
            { "areaId": "area:pec", "property": "snow-depth-max", "value": 140, "unit": "cm" }
          ]
        }
    """.trimIndent()

    @Test
    fun `joins status lifts slopes and weather for target area with OSM way IDs SI snow depth and attribution`() {
        val result = SkiResortDataHubParser.parse(
            target = BuiltInLiveFeedTarget.SkiResortDataHub.CERNA_HORA,
            statusJson = sampleStatusJson,
            liftsJson = sampleLiftsJson,
            slopesJson = sampleSlopesJson,
            weatherJson = sampleWeatherJson,
            fetchedAtEpochMs = 1_765_700_000_000L
        )
        assertTrue(result.isSuccess)
        val snap = result.getOrThrow()

        assertEquals("Černá hora – Janské Lázně", snap.resortName)
        assertEquals(BuiltInLiveFeedTarget.SkiResortDataHub.DEFAULT_PROVIDER_NAME, snap.providerName)
        assertEquals(SkiResortDataHubParser.ATTRIBUTION_TEXT, snap.attributionText)
        assertTrue(snap.isLiveOperatorFeed)

        // Evening duplicate of Protěž is deduplicated; non-lift/slope attraction excluded; Pec excluded
        assertEquals(4, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount) // open + partial
        assertEquals(1, snap.windHoldCount)
        assertEquals(1, snap.scheduledCount)

        // Snow depth converted cm -> SI m
        assertEquals(0.80f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(1.15f, snap.maxSnowDepthMeters!!, 0.001f)

        val a1 = snap.facilities.first { it.ref == "A1" }
        assertEquals(OsmFeatureKind.AERIALWAY, a1.kind)
        assertEquals(OperationalStatus.OPEN, a1.status)
        assertEquals("08:30–16:00", a1.reasonMessage)
        assertEquals(setOf(22932689L), a1.osmWayIds)
        assertEquals(2303, a1.lengthMeters)
        assertEquals(698, a1.baseElevationMeters)
        assertEquals(1260, a1.topElevationMeters)

        val a2 = snap.facilities.first { it.ref == "A2" }
        assertEquals(OperationalStatus.WIND_HOLD, a2.status)
        assertEquals("Wind hold · Silný vítr na hřebeni", a2.reasonMessage)
        assertEquals(setOf(99006708L), a2.osmWayIds)

        val a3 = snap.facilities.first { it.ref == "A3" }
        assertEquals(OperationalStatus.CLOSED, a3.status)
        assertEquals("Maintenance", a3.reasonMessage)

        val a4 = snap.facilities.first { it.ref == "A4" }
        assertEquals(OperationalStatus.SCHEDULED, a4.status)
        assertEquals("09:00–16:00", a4.reasonMessage)

        val slope1a2 = snap.facilities.first { it.ref == "1a2" }
        assertEquals(OsmFeatureKind.PISTE, slope1a2.kind)
        assertEquals(OperationalStatus.OPEN, slope1a2.status)
        assertEquals("intermediate", slope1a2.difficultyTag)
        assertEquals(setOf(300959380L, 99006698L), slope1a2.osmWayIds) // relation/12345 ignored
        assertEquals(1400, slope1a2.lengthMeters)

        val slope3a = snap.facilities.first { it.ref == "3a" }
        assertEquals(OperationalStatus.OPEN, slope3a.status)
        assertEquals("Partial operation · Snowmaking · Horní úsek", slope3a.reasonMessage)
        assertEquals("easy", slope3a.difficultyTag)

        val slope2a = snap.facilities.first { it.ref == "2a" }
        assertEquals(OperationalStatus.CLOSED, slope2a.status)
        assertEquals("advanced", slope2a.difficultyTag)
        assertNull(slope2a.reasonMessage)

        // End-to-end deterministic OSM Way ID matching on unnamed way
        val osmDataset = OsmAreaDataset(
            resortName = "Černá hora",
            features = listOf(
                OsmFeature(
                    osmFeatureId = "way/99006698",
                    kind = OsmFeatureKind.PISTE,
                    displayName = null,
                    polyline = listOf(GeoCoordinate(50.65, 15.74), GeoCoordinate(50.64, 15.75))
                )
            )
        )
        val matched = LiveStatusFeatureMatcher.matchDataset(osmDataset, snap.facilities)
        assertEquals(1, matched.size)
        assertEquals("Ford Černohorská", matched.single().facilityStatus.name)
        assertEquals(1.0f, matched.single().matchScore, 1e-4f)
    }

    @Test
    fun `isolates Pec pod Snezkou area and handles missing optional metadata gracefully`() {
        val pecSnap = SkiResortDataHubParser.parse(
            statusJson = sampleStatusJson,
            liftsJson = null,
            slopesJson = "{invalid json",
            weatherJson = sampleWeatherJson,
            areaId = "area:pec",
            canonicalName = "Pec pod Sněžkou",
            fetchedAtEpochMs = 1_765_700_000_000L
        ).getOrThrow()

        assertEquals(1, pecSnap.totalLiftsCount)
        assertEquals(1, pecSnap.totalPistesCount)
        assertEquals("B1", pecSnap.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }.ref)
        assertEquals(0.90f, pecSnap.minSnowDepthMeters!!, 0.001f)
        assertEquals(1.40f, pecSnap.maxSnowDepthMeters!!, 0.001f)
        assertNotNull(pecSnap.attributionText)
    }

    @Test
    fun `supports flat status array format and rejects empty or unknown area payloads`() {
        val flatJson = """
            {
              "data": [
                { "areaId": "area:svoboda", "entityId": "lift:svoboda:d1", "entityType": "lift", "name": "Duncan", "status": "open" }
              ]
            }
        """.trimIndent()
        val svoboda = SkiResortDataHubParser.parse(
            statusJson = flatJson,
            liftsJson = null,
            slopesJson = null,
            weatherJson = null,
            areaId = "area:svoboda",
            canonicalName = "Svoboda nad Úpou"
        ).getOrThrow()
        assertEquals(1, svoboda.openLiftsCount)
        assertEquals("Duncan", svoboda.facilities.single().name)

        assertTrue(
            SkiResortDataHubParser.parse(
                statusJson = sampleStatusJson,
                liftsJson = null,
                slopesJson = null,
                weatherJson = null,
                areaId = "area:nonexistent",
                canonicalName = "Unknown"
            ).isFailure
        )
        assertTrue(
            SkiResortDataHubParser.parse(
                statusJson = "not-json",
                liftsJson = null,
                slopesJson = null,
                weatherJson = null,
                areaId = "area:cerna-hora",
                canonicalName = "Černá hora"
            ).isFailure
        )
    }

    @Test
    fun `built-in live feed target presets expose stable cache key slugs and URLs`() {
        assertEquals("tmr_spindleruv_mlyn", BuiltInLiveFeedTarget.TmrSite.SPINDLERUV_MLYN.cacheKeySlug)
        assertEquals(
            "https://laravel.skiareal.cz/api/spindleruv-mlyn/lanovky",
            BuiltInLiveFeedTarget.TmrSite.SPINDLERUV_MLYN.liftsUrl
        )
        assertEquals("tmr_jested", BuiltInLiveFeedTarget.TmrSite.JESTED.cacheKeySlug)
        assertEquals(
            "https://laravel.skijested.cz/api/jested/snehove-zjazdovky",
            BuiltInLiveFeedTarget.TmrSite.JESTED.slopesUrl
        )

        assertEquals(5, BuiltInLiveFeedTarget.SkiResortDataHub.ALL_AREAS.size)
        assertEquals("cz_skiresort_cerna_hora", BuiltInLiveFeedTarget.SkiResortDataHub.CERNA_HORA.cacheKeySlug)
        assertEquals("area:pec", BuiltInLiveFeedTarget.SkiResortDataHub.PEC_POD_SNEZKOU.areaId)
        assertEquals("area:velka-upa", BuiltInLiveFeedTarget.SkiResortDataHub.VELKA_UPA.areaId)
        assertEquals("area:cerny-dul", BuiltInLiveFeedTarget.SkiResortDataHub.CERNY_DUL.areaId)
        assertEquals("area:svoboda", BuiltInLiveFeedTarget.SkiResortDataHub.SVOBODA_NAD_UPOU.areaId)

        assertEquals(5, CzechHtmlResortKey.entries.size)
        val klinovecTarget = BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.KLINOVEC)
        assertEquals("cz_html_klinovec", klinovecTarget.cacheKeySlug)
        assertEquals("Klínovec", klinovecTarget.canonicalName)
        assertEquals("https://www.dolnimorava.cz/pocasi", CzechHtmlResortKey.DOLNI_MORAVA.snowUrl)
    }
}
