package app.pistelab.android.domain.regional

import app.pistelab.android.domain.czechia.HsCzAvalancheParser
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EawsCaamlv6AvalancheParserTest {

    private val euregioAt07AndIt32Json = """
        {
          "bulletins": [
            {
              "bulletinID": "at-07-04-en",
              "lang": "en",
              "publicationTime": "2026-12-14T16:00:00Z",
              "validTime": {
                "startTime": "2026-12-14T16:00:00Z",
                "endTime": "2026-12-15T16:00:00Z"
              },
              "regions": [
                { "regionID": "AT-07-04", "name": "Stubai Alps" },
                { "regionID": "IT-32-BZ-01", "name": "Ortler Range" }
              ],
              "dangerRatings": [
                {
                  "mainValue": "considerable",
                  "validTimePeriod": "all_day",
                  "elevation": { "lowerBound": "2000" }
                },
                {
                  "mainValue": "moderate",
                  "validTimePeriod": "all_day",
                  "elevation": { "upperBound": "2000" }
                }
              ],
              "avalancheProblems": [
                {
                  "problemType": "wind_slab",
                  "aspects": ["N", "NE", "E"],
                  "elevation": { "lowerBound": "2000" }
                },
                {
                  "problemType": "persistent_weak_layers",
                  "aspects": ["NW", "N"],
                  "elevation": { "lowerBound": "treeline" }
                }
              ],
              "avalancheActivity": {
                "highlights": "Fresh wind slabs at high altitude.",
                "comment": "Triggering is likely on steep shady slopes.<br/>Careful route selection is advised."
              },
              "snowpackStructure": {
                "comment": "Faceted weak layers exist near the ground."
              },
              "tendency": [
                {
                  "tendencyType": "steady",
                  "highlights": "Little change expected on Tuesday."
                }
              ],
              "customData": {
                "ALBINA": { "mainDate": "2026-12-15" },
                "LWD_Tyrol": {
                  "dangerPatterns": ["DP1", "DP6"]
                }
              }
            },
            {
              "bulletinID": "at-07-14-de",
              "lang": "de",
              "publicationTime": "2026-12-14T16:00:00Z",
              "validTime": {
                "startTime": "2026-12-14T16:00:00Z",
                "endTime": "2026-12-15T16:00:00Z"
              },
              "regions": [
                { "regionID": "AT-07-14", "name": "Ötztaler Alpen" }
              ],
              "dangerRatings": [
                { "mainValue": "high", "validTimePeriod": "later", "elevation": { "lowerBound": "2200" } },
                { "mainValue": "considerable", "validTimePeriod": "earlier", "elevation": { "lowerBound": "2200" } }
              ],
              "avalancheActivity": {
                "highlights": "Große Gefahr oberhalb 2200 m."
              },
              "tendency": {
                "tendencyType": "increasing"
              },
              "customData": {
                "LWD_Tyrol": {
                  "dangerPatterns": ["dp2", "DP6"]
                }
              }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `parses AT-07 multi-lang CAAMLv6 with LWD_Tyrol dangerPatterns regionName and statePrefixFilter excluding IT-32`() {
        val bulletins = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
            caamlJson = euregioAt07AndIt32Json,
            statePrefixFilter = "AT-07",
            defaultLanguage = "en"
        )

        assertEquals(2, bulletins.size)
        assertFalse(bulletins.containsKey("IT-32-BZ-01"), "IT-32 must be filtered out when statePrefixFilter is AT-07")

        val stubai = bulletins["AT-07-04"]!!
        assertEquals("AT-07-04", stubai.regionCode)
        assertEquals("Stubai Alps", stubai.regionName)
        assertEquals("en", stubai.language)
        assertEquals(3, stubai.maxDangerLevel)
        assertEquals(2, stubai.ratings.size)
        assertEquals(ElevationBandKind.ABOVE_METERS, stubai.ratings[0].bandKind)
        assertEquals(2000, stubai.ratings[0].thresholdMeters)
        assertEquals(3, stubai.ratings[0].dangerLevel)
        assertEquals(ElevationBandKind.BELOW_METERS, stubai.ratings[1].bandKind)
        assertEquals(2000, stubai.ratings[1].thresholdMeters)
        assertEquals(2, stubai.ratings[1].dangerLevel)

        assertEquals(2, stubai.problems.size)
        assertEquals(AvalancheProblemType.WIND_SLAB, stubai.problems[0].type)
        assertEquals(setOf(CompassAspect.N, CompassAspect.NE, CompassAspect.E), stubai.problems[0].aspects)
        assertEquals(AvalancheProblemType.PERSISTENT_WEAK_LAYERS, stubai.problems[1].type)
        assertEquals(ElevationBandKind.ABOVE_TREELINE, stubai.problems[1].bandKind)

        assertEquals("Fresh wind slabs at high altitude.", stubai.highlights)
        assertEquals(
            "Triggering is likely on steep shady slopes. Careful route selection is advised.",
            stubai.activityComment
        )
        assertEquals("Faceted weak layers exist near the ground.", stubai.snowpackComment)
        assertEquals(AvalancheTendency.STEADY, stubai.tendency)
        assertEquals("Little change expected on Tuesday. · DP1, DP6", stubai.tendencyComment)
        assertNotNull(stubai.reportedAtEpochMs)
        assertNotNull(stubai.validFromEpochMs)
        assertNotNull(stubai.validUntilEpochMs)

        // Second bulletin: German lang, tendency as single JSON object, LWD_Tyrol dangerPatterns without comment,
        // and earlier/later ratings deduplicated to peak danger level (4)
        val oetztal = bulletins["AT-07-14"]!!
        assertEquals("Ötztaler Alpen", oetztal.regionName)
        assertEquals("de", oetztal.language)
        assertEquals(4, oetztal.maxDangerLevel)
        assertEquals(1, oetztal.ratings.size)
        assertEquals(4, oetztal.ratings[0].dangerLevel)
        assertEquals(AvalancheTendency.INCREASING, oetztal.tendency)
        assertEquals("DP2, DP6", oetztal.tendencyComment)
    }

    @Test
    fun `parses AT-05 and AT-02 bulletins cleanly when avalancheProblems are empty or absent`() {
        val json = """
            {
              "bulletins": [
                {
                  "bulletinID": "at-05-01",
                  "regions": [
                    { "regionID": "AT-05-14", "name": "Pongauer Grasberge" }
                  ],
                  "dangerRatings": [
                    { "mainValue": "low", "validTimePeriod": "all_day" }
                  ],
                  "avalancheProblems": [],
                  "avalancheActivity": {
                    "highlights": "Generally safe avalanche conditions."
                  }
                },
                {
                  "bulletinID": "at-02-01",
                  "regions": [
                    { "regionID": "AT-02-01", "name": "Glocknergruppe" }
                  ],
                  "dangerRatings": [
                    { "mainValue": "no_snow", "validTimePeriod": "all_day" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val at05 = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
            caamlJson = json,
            statePrefixFilter = "AT-05",
            defaultLanguage = "de"
        )
        assertEquals(1, at05.size)
        val pongau = at05["AT-05-14"]!!
        assertEquals("Pongauer Grasberge", pongau.regionName)
        assertEquals("de", pongau.language)
        assertEquals(1, pongau.maxDangerLevel)
        assertTrue(pongau.problems.isEmpty())
        assertEquals(AvalancheTendency.UNKNOWN, pongau.tendency)
        assertNull(pongau.tendencyComment)

        val at02 = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
            caamlJson = json,
            statePrefixFilter = "AT-02",
            defaultLanguage = "en"
        )
        assertEquals(1, at02.size)
        val glockner = at02["AT-02-01"]!!
        assertEquals("Glocknergruppe", glockner.regionName)
        assertEquals(0, glockner.maxDangerLevel)
        assertTrue(glockner.problems.isEmpty())
    }

    @Test
    fun `maintains full CZ CAAMLv6 compatibility across EawsCaamlv6AvalancheParser and HsCzAvalancheParser`() {
        val czJson = """
            {
              "bulletins": [
                {
                  "bulletinID": "4513",
                  "customData": { "ALBINA": { "mainDate": "2026-12-14" } },
                  "regions": [{ "regionID": "CZ-04", "name": "Krkonoše" }],
                  "dangerRatings": [{ "mainValue": "moderate", "validTimePeriod": "all_day" }],
                  "avalancheProblems": [
                    { "problemType": "wind_slab", "aspects": ["E", "SE"], "elevation": { "lowerBound": "1200" } }
                  ],
                  "avalancheActivity": { "comment": "Sněhové desky na hřebenech." }
                }
              ]
            }
        """.trimIndent()

        val direct = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
            caamlJson = czJson,
            statePrefixFilter = "CZ",
            defaultLanguage = "cs"
        )
        assertEquals(1, direct.size)
        assertEquals("Krkonoše", direct["CZ-04"]!!.regionName)
        assertEquals(2, direct["CZ-04"]!!.maxDangerLevel)
        assertEquals("cs", direct["CZ-04"]!!.language)

        val hsCz = HsCzAvalancheParser.parseBulletins(caamlJson = czJson).getOrThrow()
        assertEquals("2026-12-14", hsCz.bulletinDate)
        assertEquals("Krkonoše", hsCz.bulletinsByRegion["CZ-04"]!!.regionName)
        assertEquals(2, hsCz.bulletinsByRegion["CZ-04"]!!.maxDangerLevel)
    }

    @Test
    fun `parses Italian AINEVA bounded elevation bands and Livigno treeline-to-treeline band`() {
        val italyCaamlJson = """
            {
              "bulletins": [
                {
                  "bulletinID": "it-23-ao-20-en",
                  "lang": "en",
                  "regions": [
                    { "regionID": "IT-23-AO-20", "name": "Cervinia" }
                  ],
                  "dangerRatings": [
                    {
                      "mainValue": "considerable",
                      "validTimePeriod": "all_day",
                      "elevation": { "lowerBound": "2000", "upperBound": "2300" }
                    }
                  ],
                  "avalancheProblems": [
                    {
                      "problemType": "wind_slab",
                      "aspects": ["N", "NE"],
                      "elevation": { "lowerBound": "1700", "upperBound": "2400" }
                    }
                  ]
                },
                {
                  "bulletinID": "it-25-so-li",
                  "regions": [
                    { "regionID": "IT-25-SO-LI", "name": "Livigno" }
                  ],
                  "dangerRatings": [
                    {
                      "mainValue": "moderate",
                      "validTimePeriod": "all_day",
                      "elevation": { "lowerBound": "treeline", "upperBound": "treeline" }
                    }
                  ],
                  "avalancheProblems": [
                    {
                      "problemType": "wet_snow",
                      "aspects": ["S", "SW"],
                      "elevation": { "lowerBound": "treeline", "upperBound": "treeline" }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val bulletins = EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
            caamlJson = italyCaamlJson,
            statePrefixFilter = "IT-",
            defaultLanguage = "en"
        )

        assertEquals(2, bulletins.size)

        val cervinia = bulletins["IT-23-AO-20"]!!
        assertEquals(1, cervinia.ratings.size)
        assertEquals(ElevationBandKind.ABOVE_METERS, cervinia.ratings[0].bandKind)
        assertEquals(2000, cervinia.ratings[0].thresholdMeters)
        assertEquals(3, cervinia.ratings[0].dangerLevel)

        assertEquals(1, cervinia.problems.size)
        assertEquals(ElevationBandKind.ABOVE_METERS, cervinia.problems[0].bandKind)
        assertEquals(1700, cervinia.problems[0].thresholdMeters)

        val livigno = bulletins["IT-25-SO-LI"]!!
        assertEquals(1, livigno.ratings.size)
        assertEquals(ElevationBandKind.ABOVE_TREELINE, livigno.ratings[0].bandKind)
        assertNull(livigno.ratings[0].thresholdMeters)
        assertEquals(2, livigno.ratings[0].dangerLevel)

        assertEquals(1, livigno.problems.size)
        assertEquals(AvalancheProblemType.WET_SNOW, livigno.problems[0].type)
        assertEquals(ElevationBandKind.ABOVE_TREELINE, livigno.problems[0].bandKind)
        assertNull(livigno.problems[0].thresholdMeters)
    }

    @Test
    fun `handles empty malformed or non-matching CAAMLv6 JSON safely`() {
        assertTrue(EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins("").isEmpty())
        assertTrue(EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins("{broken").isEmpty())
        assertTrue(EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins("""{"bulletins":[]}""").isEmpty())
        assertTrue(
            EawsCaamlv6AvalancheParser.parseCaamlv6Bulletins(
                caamlJson = euregioAt07AndIt32Json,
                statePrefixFilter = "AT-08"
            ).isEmpty()
        )
        assertTrue(EawsCaamlv6AvalancheParser.parseCaamlv6Document("{broken").isFailure)
    }
}
