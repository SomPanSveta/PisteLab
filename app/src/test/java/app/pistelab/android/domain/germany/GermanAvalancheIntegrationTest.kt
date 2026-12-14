package app.pistelab.android.domain.germany

import app.pistelab.android.domain.regional.EawsCaamlv6AvalancheParser
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GermanAvalancheIntegrationTest {

    // Real structure verified from https://static.de-by.lawinen-warnung.eu/bulletins/latest/DE-BY_en_CAAMLv6.json
    private val realDeByCaamlv6Json = """
        {
          "bulletins": [
            {
              "publicationTime": "2026-12-13T16:00:00Z",
              "validTime": {
                "startTime": "2026-12-13T16:00:00Z",
                "endTime": "2026-12-14T16:00:00Z"
              },
              "unscheduled": false,
              "source": { "person": { "name": "Avalanche Service Bavaria" } },
              "avalancheActivity": {
                "highlights": "Dangerous layers within the drift snow in places",
                "comment": "The avalanche risk is considerable above the tree line, and moderate elsewhere."
              },
              "snowpackStructure": {
                "comment": "Following several episodes of precipitation, extensive drifts have formed on east-facing slopes."
              },
              "tendency": [
                {
                  "highlights": "As temperatures rise, the risk of gliding snow avalanches increases at medium altitudes.",
                  "validTime": {
                    "startTime": "2026-12-14T16:00:00Z",
                    "endTime": "2026-12-15T16:00:00Z"
                  }
                }
              ],
              "customData": {
                "ALBINA": { "mainDate": "2026-12-14" },
                "LWD_Tyrol": { "dangerPatterns": [] }
              },
              "avalancheProblems": [
                {
                  "problemType": "wind_slab",
                  "elevation": { "lowerBound": "treeline" },
                  "validTimePeriod": "all_day",
                  "aspects": ["N", "W", "NW", "S", "NE", "SW", "E", "SE"]
                },
                {
                  "problemType": "persistent_weak_layers",
                  "elevation": { "lowerBound": "1600" },
                  "validTimePeriod": "all_day",
                  "aspects": ["N", "W", "NW", "NE", "E"]
                }
              ],
              "bulletinID": "8c9d9ec8-3843-4f78-8c9b-9789f2f83f62",
              "dangerRatings": [
                {
                  "mainValue": "moderate",
                  "elevation": { "upperBound": "treeline" },
                  "validTimePeriod": "all_day"
                },
                {
                  "mainValue": "considerable",
                  "elevation": { "lowerBound": "treeline" },
                  "validTimePeriod": "all_day"
                }
              ],
              "lang": "en",
              "regions": [
                { "name": "Allgäu Prealps", "regionID": "DE-BY-11" },
                { "name": "Allgäu Alps Central", "regionID": "DE-BY-12" },
                { "name": "Ammergau Alps North", "regionID": "DE-BY-20" },
                { "name": "Werdenfels Alps", "regionID": "DE-BY-30" },
                { "name": "Bavarian Prealps West", "regionID": "DE-BY-41" },
                { "name": "Bavarian Prealps Central", "regionID": "DE-BY-42" },
                { "name": "Bavarian Prealps East", "regionID": "DE-BY-43" },
                { "name": "Chiemgau Alps West", "regionID": "DE-BY-51" },
                { "name": "Chiemgau Alps East", "regionID": "DE-BY-52" },
                { "name": "Berchtesgaden Alps", "regionID": "DE-BY-60" }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `EawsCaamlv6AvalancheParser parses all 10 real DE-BY micro-regions directly`() {
        val doc = EawsCaamlv6AvalancheParser.parseCaamlv6Document(
            caamlJson = realDeByCaamlv6Json,
            statePrefixFilter = GermanAvalancheCatalog.STATE_CODE,
            defaultLanguage = "en"
        ).getOrThrow()

        assertEquals("2026-12-14", doc.detectedMainDate)
        assertEquals(10, doc.bulletinsByRegion.size)

        for (region in GermanAvalancheCatalog.ALL_REGIONS) {
            assertNotNull(doc.bulletinsByRegion[region.code], "Missing parsed bulletin for ${region.code}")
        }

        val werdenfels = doc.bulletinsByRegion.getValue("DE-BY-30")
        assertEquals("DE-BY-30", werdenfels.regionCode)
        assertEquals("en", werdenfels.language)
        assertEquals(3, werdenfels.maxDangerLevel)
        assertEquals("Dangerous layers within the drift snow in places", werdenfels.highlights)
        assertEquals(2, werdenfels.ratings.size)
        assertTrue(werdenfels.ratings.any { it.bandKind == ElevationBandKind.BELOW_TREELINE && it.dangerLevel == 2 })
        assertTrue(werdenfels.ratings.any { it.bandKind == ElevationBandKind.ABOVE_TREELINE && it.dangerLevel == 3 })

        assertEquals(2, werdenfels.problems.size)
        val windSlab = werdenfels.problems[0]
        assertEquals(AvalancheProblemType.WIND_SLAB, windSlab.type)
        assertEquals(ElevationBandKind.ABOVE_TREELINE, windSlab.bandKind)
        assertEquals(8, windSlab.aspects.size)

        val pwl = werdenfels.problems[1]
        assertEquals(AvalancheProblemType.PERSISTENT_WEAK_LAYERS, pwl.type)
        assertEquals(1600, pwl.thresholdMeters)
        assertTrue(CompassAspect.N in pwl.aspects)
        assertFalse(CompassAspect.S in pwl.aspects)
    }

    @Test
    fun `GermanAvalancheCatalog resolves URLs languages Bavarian coordinates and off-season expiration`() {
        assertEquals(10, GermanAvalancheCatalog.ALL_REGIONS.size)
        assertEquals("Lawinenwarndienst Bayern", GermanAvalancheCatalog.ATTRIBUTION)
        assertEquals("https://lawinenwarndienst.bayern.de/", GermanAvalancheCatalog.PORTAL_URL)

        assertEquals(
            "https://static.de-by.lawinen-warnung.eu/bulletins/latest/DE-BY_de_CAAMLv6.json",
            GermanAvalancheCatalog.latestUrl("de-DE")
        )
        assertEquals(
            "https://static.de-by.lawinen-warnung.eu/bulletins/latest/DE-BY_en_CAAMLv6.json",
            GermanAvalancheCatalog.latestUrl("sk-SK")
        )
        assertEquals(
            "https://static.avalanche.report/eaws_bulletins/2026-12-14/2026-12-14-DE-BY.json",
            GermanAvalancheCatalog.eawsFallbackUrl("2026-12-14")
        )

        // Bavarian Alps coordinate resolution
        assertEquals(GermanAvalancheCatalog.DE_BY_30, GermanAvalancheCatalog.resolveRegionForCoordinate(47.4105, 10.9850))
        assertEquals(GermanAvalancheCatalog.DE_BY_12, GermanAvalancheCatalog.resolveRegionForCoordinate(47.420, 10.350))
        assertEquals(GermanAvalancheCatalog.DE_BY_60, GermanAvalancheCatalog.resolveRegionForCoordinate(47.577, 13.020))

        // Mittelgebirge must return null (no EAWS avalanche bulletins)
        assertNull(GermanAvalancheCatalog.resolveRegionForCoordinate(47.8610, 8.0330))  // Feldberg
        assertNull(GermanAvalancheCatalog.resolveRegionForCoordinate(49.1125, 13.1360)) // Großer Arber
        assertNull(GermanAvalancheCatalog.resolveRegionForCoordinate(51.1910, 8.5160))  // Winterberg
        assertNull(GermanAvalancheCatalog.resolveRegionForCoordinate(50.4285, 12.9540)) // Fichtelberg

        // Off-season staleness check
        val validUntilMs = Instant.parse("2026-12-14T16:00:00Z").toEpochMilli()
        assertFalse(
            GermanAvalancheCatalog.isBulletinExpired(
                validUntilMs,
                Instant.parse("2026-12-14T12:00:00Z").toEpochMilli()
            )
        )
        assertTrue(
            GermanAvalancheCatalog.isBulletinExpired(
                validUntilMs,
                Instant.parse("2027-07-15T12:00:00Z").toEpochMilli()
            )
        )
    }
}
