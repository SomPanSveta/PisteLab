package app.pistelab.android.domain.switzerland

import app.pistelab.android.domain.regional.EawsCaamlv6AvalancheParser
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwissAvalancheIntegrationTest {

    private val slfCaamlv6Sample = """
        {
          "bulletins": [
            {
              "bulletinID": "CH-2026-12-14-01",
              "lang": "en",
              "publicationTime": "2026-12-14T07:00:00Z",
              "validTime": {
                "startTime": "2026-12-13T16:00:00Z",
                "endTime": "2026-12-14T16:00:00Z"
              },
              "regions": [
                { "regionID": "CH-4222", "name": "Zermatt" },
                { "regionID": "CH-4223", "name": "Saas Fee" },
                { "regionID": "IT-21-TO-01", "name": "Valle d'Aosta Neighbor" }
              ],
              "dangerRatings": [
                { "mainValue": "considerable" }
              ],
              "avalancheProblems": [
                {
                  "problemType": "wind_slab",
                  "aspects": ["N", "NE", "E"],
                  "elevation": { "lowerBound": "2200" },
                  "comment": "<p>Fresh wind slabs&nbsp;can be released easily by a single winter sport participant.</p>",
                  "customData": {
                    "CH": {
                      "coreZoneText": "<b>Steep slopes above 2200 m</b>"
                    }
                  }
                }
              ],
              "snowpackStructure": {
                "comment": "<p>Wind-drifted snow rests on faceted old snow &amp; weak layers.</p>"
              },
              "tendency": [
                {
                  "comment": "<h2>Dry avalanches</h2><p>Danger will persist.<br/>Careful route selection required.</p>"
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `parses SLF CAAMLv6 with CH- filter, HTML stripping, and problem comment and coreZoneText fallbacks`() {
        val docResult = EawsCaamlv6AvalancheParser.parseCaamlv6Document(
            caamlJson = slfCaamlv6Sample,
            statePrefixFilter = SwissAvalancheCatalog.STATE_PREFIX,
            defaultLanguage = "en"
        )
        assertTrue(docResult.isSuccess)
        val doc = docResult.getOrThrow()

        // IT-21-TO-01 must be excluded by CH- statePrefixFilter
        assertEquals(setOf("CH-4222", "CH-4223"), doc.bulletinsByRegion.keys)

        val zermatt = doc.bulletinsByRegion["CH-4222"]!!
        assertEquals(3, zermatt.maxDangerLevel)
        assertEquals("Zermatt", zermatt.regionName)
        assertEquals(1, zermatt.ratings.size)
        assertEquals(ElevationBandKind.ALL, zermatt.ratings[0].bandKind)

        // Problems parsed accurately
        assertEquals(1, zermatt.problems.size)
        assertEquals(AvalancheProblemType.WIND_SLAB, zermatt.problems[0].type)
        assertEquals(setOf(CompassAspect.N, CompassAspect.NE, CompassAspect.E), zermatt.problems[0].aspects)
        assertEquals(ElevationBandKind.ABOVE_METERS, zermatt.problems[0].bandKind)
        assertEquals(2200, zermatt.problems[0].thresholdMeters)

        // Fallback highlights from customData.CH.coreZoneText with HTML stripped
        assertEquals("Steep slopes above 2200 m", zermatt.highlights)

        // Fallback activityComment from avalancheProblems[0].comment with HTML & &nbsp; stripped
        assertEquals(
            "Fresh wind slabs can be released easily by a single winter sport participant.",
            zermatt.activityComment
        )

        // HTML tags and entities stripped in snowpackStructure.comment and tendency.comment
        assertEquals(
            "Wind-drifted snow rests on faceted old snow & weak layers.",
            zermatt.snowpackComment
        )
        assertEquals(
            "Dry avalanches Danger will persist. Careful route selection required.",
            zermatt.tendencyComment
        )
        assertFalse(zermatt.tendencyComment!!.contains("<"))
        assertFalse(zermatt.tendencyComment!!.contains(">"))
    }

    @Test
    fun `SwissAvalancheCatalog resolves languages, URLs, coordinates, and expiration`() {
        assertEquals("de", SwissAvalancheCatalog.resolveLanguage("de-CH"))
        assertEquals("fr", SwissAvalancheCatalog.resolveLanguage("fr_CH"))
        assertEquals("it", SwissAvalancheCatalog.resolveLanguage("it-CH"))
        assertEquals("en", SwissAvalancheCatalog.resolveLanguage("sk-SK"))
        assertEquals(
            "https://aws.slf.ch/api/bulletin/caaml/de/json",
            SwissAvalancheCatalog.caamlUrl("de-CH")
        )

        val zermattRegion = SwissAvalancheCatalog.resolveRegionForCoordinate(46.0207, 7.7491)
        assertNotNull(zermattRegion)
        assertEquals("CH-4222", zermattRegion!!.code)

        val davosRegion = SwissAvalancheCatalog.resolveRegionForCoordinate(46.8027, 9.8360)
        assertNotNull(davosRegion)
        assertEquals("CH-5123", davosRegion!!.code)

        // Outside Switzerland -> null
        assertNull(SwissAvalancheCatalog.resolveRegionForCoordinate(48.8566, 2.3522))

        val validUntil = Instant.parse("2026-12-14T16:00:00Z").toEpochMilli()
        assertFalse(SwissAvalancheCatalog.isBulletinExpired(validUntil, validUntil - 1000L))
        assertTrue(SwissAvalancheCatalog.isBulletinExpired(validUntil, validUntil + 1000L))
    }
}
