package app.pistelab.android.domain.czechia

import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HsCzAvalancheParserTest {

    private val sampleCaamlJson = """
        {
          "bulletins": [
            {
              "avalancheActivity": {
                "comment": "Po poslední periodě sněžení se v Beskydech vytvořilo nebezpečí uvolnění sněhových desek."
              },
              "bulletinID": "4515",
              "customData": { "ALBINA": { "mainDate": "2026-12-14" } },
              "dangerRatings": [
                { "mainValue": "no_snow", "validTimePeriod": "all_day" }
              ],
              "publicationTime": "2026-12-14T08:48:02+01:00",
              "regions": [{ "regionID": "CZ-07" }],
              "validTime": {
                "startTime": "2026-12-14T08:48:02+01:00",
                "endTime": "2026-12-15T08:48:02+01:00"
              }
            },
            {
              "avalancheActivity": {
                "comment": "V Jeseníkách v 1300 m n. m. leží okolo 60 cm sněhu."
              },
              "avalancheProblems": [
                {
                  "problemType": "new_snow",
                  "aspects": ["E", "SE", "S", "SW"]
                },
                {
                  "problemType": "wind_slab",
                  "aspects": ["NE", "E", "SE", "S", "SW"]
                }
              ],
              "bulletinID": "4514",
              "customData": { "ALBINA": { "mainDate": "2026-12-14" } },
              "dangerRatings": [
                { "mainValue": "low", "validTimePeriod": "all_day" }
              ],
              "publicationTime": "2026-12-14T07:57:00+01:00",
              "regions": [{ "regionID": "CZ-06" }],
              "validTime": {
                "startTime": "2026-12-14T07:57:00+01:00",
                "endTime": "2026-12-15T07:57:00+01:00"
              }
            },
            {
              "avalancheActivity": {
                "comment": "Na hřebenech Krkonoš napadlo za 24 hodin ca 15 cm nového sněhu."
              },
              "avalancheProblems": [
                { "problemType": "new_snow" },
                {
                  "problemType": "wind_slab",
                  "aspects": ["NE", "E", "SE", "S", "SW"],
                  "elevation": { "lowerBound": "1200" }
                }
              ],
              "bulletinID": "4513",
              "customData": { "ALBINA": { "mainDate": "2026-12-14" } },
              "dangerRatings": [
                { "mainValue": "moderate", "validTimePeriod": "all_day" }
              ],
              "publicationTime": "2026-12-14T07:42:00+01:00",
              "regions": [{ "regionID": "CZ-04" }],
              "validTime": {
                "startTime": "2026-12-14T07:42:00+01:00",
                "endTime": "2026-12-15T07:42:00+01:00"
              }
            }
          ]
        }
    """.trimIndent()

    private val sampleRawJson = """
        [
          {
            "id": "4515",
            "region_id": "07",
            "region_abbr": "MR-CZ-BE",
            "warning_level": 0,
            "warning_level_forecast": 0,
            "warning_level_d1": 0,
            "warning_level_d2": null,
            "warning_level_d3": null,
            "danger_patterns": []
          },
          {
            "id": "4514",
            "region_id": "06",
            "region_abbr": "MR-CZ-JE",
            "warning_level": 1,
            "warning_level_forecast": 2,
            "warning_level_d1": 1,
            "warning_level_d2": 1,
            "warning_level_d3": 1,
            "danger_patterns": [{"xml_tag": "danger_pattern", "type": "DP6"}]
          },
          {
            "id": "4513",
            "region_id": "04",
            "region_abbr": "MR-CZ-GI",
            "warning_level": 2,
            "warning_level_forecast": 2,
            "warning_level_d1": 2,
            "warning_level_d2": 1,
            "warning_level_d3": 1,
            "danger_patterns": [{"xml_tag": "danger_pattern", "type": "DP6"}]
          }
        ]
    """.trimIndent()

    @Test
    fun `parses EAWS CAAMLv6 JSON with optional HS CR raw JSON 3-day trends and danger patterns`() {
        val snap = HsCzAvalancheParser.parseBulletins(
            caamlJson = sampleCaamlJson,
            rawJson = sampleRawJson
        ).getOrThrow()

        assertEquals("2026-12-14", snap.bulletinDate)
        assertEquals(3, snap.bulletinsByRegion.size)

        // CZ-04 Krkonoše: moderate (2), wind_slab >1200 m, decreasing 2 -> 1 -> 1 + DP6
        val krkonose = snap.bulletinsByRegion["CZ-04"]!!
        assertEquals(2, krkonose.maxDangerLevel)
        assertEquals(1, krkonose.ratings.size)
        assertEquals(ElevationBandKind.ALL, krkonose.ratings[0].bandKind)
        assertEquals(2, krkonose.problems.size)
        assertEquals(AvalancheProblemType.NEW_SNOW, krkonose.problems[0].type)
        val windSlab = krkonose.problems[1]
        assertEquals(AvalancheProblemType.WIND_SLAB, windSlab.type)
        assertEquals(ElevationBandKind.ABOVE_METERS, windSlab.bandKind)
        assertEquals(1200, windSlab.thresholdMeters)
        assertEquals(
            setOf(CompassAspect.NE, CompassAspect.E, CompassAspect.SE, CompassAspect.S, CompassAspect.SW),
            krkonose.allDangerousAspects
        )
        assertEquals(AvalancheTendency.DECREASING, krkonose.tendency)
        assertEquals("2 → 1 → 1 · DP6", krkonose.tendencyComment)
        assertEquals("cs", krkonose.language)
        assertNotNull(krkonose.validFromEpochMs)
        assertNotNull(krkonose.validUntilEpochMs)
        assertNotNull(krkonose.reportedAtEpochMs)

        // CZ-06 Jeseníky: low (1), warning_level_forecast=2 -> INCREASING + 1 -> 1 -> 1 · DP6
        val jeseniky = snap.bulletinsByRegion["CZ-06"]!!
        assertEquals(1, jeseniky.maxDangerLevel)
        assertEquals(AvalancheTendency.INCREASING, jeseniky.tendency)
        assertEquals("1 → 1 → 1 · DP6", jeseniky.tendencyComment)

        // CZ-07 Beskydy: no_snow -> 0, UNKNOWN tendency
        val beskydy = snap.bulletinsByRegion["CZ-07"]!!
        assertEquals(0, beskydy.maxDangerLevel)
        assertEquals(AvalancheTendency.UNKNOWN, beskydy.tendency)
        assertNull(beskydy.tendencyComment)
    }

    @Test
    fun `parses CAAMLv6 cleanly without raw JSON and handles treeline plus all danger levels`() {
        val json = """
            {
              "bulletins": [
                {
                  "bulletinID": "5001",
                  "regions": [{ "regionID": "CZ-04" }],
                  "highlights": "Silný vítr vytváří sněhové desky.",
                  "snowpackStructure": { "comment": "Ve sněhovém profilu jsou slabé vrstvy." },
                  "dangerRatings": [
                    { "mainValue": "very_high", "elevation": { "lowerBound": "treeline" } },
                    { "mainValue": "considerable", "elevation": { "upperBound": "treeline" } }
                  ],
                  "avalancheProblems": [
                    {
                      "problemType": "persistent_weak_layers",
                      "aspects": ["N", "NW"],
                      "elevation": { "upperBound": "1400" }
                    }
                  ],
                  "tendency": [
                    { "tendencyType": "steady", "highlights": "Beze změny." }
                  ]
                }
              ]
            }
        """.trimIndent()

        val snap = HsCzAvalancheParser.parseBulletins(
            caamlJson = json,
            rawJson = "{corrupted raw ignored",
            bulletinDate = "2026-12-14"
        ).getOrThrow()

        val b = snap.bulletinsByRegion["CZ-04"]!!
        assertEquals(5, b.maxDangerLevel)
        assertEquals(2, b.ratings.size)
        assertEquals(ElevationBandKind.ABOVE_TREELINE, b.ratings[0].bandKind)
        assertEquals(5, b.ratings[0].dangerLevel)
        assertEquals(ElevationBandKind.BELOW_TREELINE, b.ratings[1].bandKind)
        assertEquals(3, b.ratings[1].dangerLevel)
        assertEquals(AvalancheProblemType.PERSISTENT_WEAK_LAYERS, b.problems.single().type)
        assertEquals(ElevationBandKind.BELOW_METERS, b.problems.single().bandKind)
        assertEquals(1400, b.problems.single().thresholdMeters)
        assertEquals(AvalancheTendency.STEADY, b.tendency)
        assertEquals("Beze změny.", b.tendencyComment)
        assertEquals("Silný vítr vytváří sněhové desky.", b.highlights)
        assertEquals("Ve sněhovém profilu jsou slabé vrstvy.", b.snowpackComment)
    }

    @Test
    fun `computes CET date fallback strings in Europe Prague timezone`() {
        // 23:30 UTC on Dec 13 is already 00:30 CET on Dec 14 in Prague!
        val cetAfterMidnightMs = Instant.parse("2026-12-13T23:30:00Z").toEpochMilli()
        assertEquals(
            listOf("2026-12-14", "2026-12-13"),
            HsCzAvalancheParser.cetDateStringsForFallback(cetAfterMidnightMs)
        )
    }

    @Test
    fun `rejects empty malformed or empty-bulletins CAAMLv6 payloads cleanly`() {
        assertTrue(HsCzAvalancheParser.parseBulletins("").isFailure)
        assertTrue(HsCzAvalancheParser.parseBulletins("{not json").isFailure)
        assertTrue(HsCzAvalancheParser.parseBulletins("""{"bulletins":[]}""").isFailure)
    }
}
