package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IntermapsResortStatusParserTest {

    private val sampleSoeldenJson = """
        {
          "lastUpdate": "2026-12-14 08:30:00",
          "lifts": [
            {
              "status": "open",
              "number": "C30",
              "subtitle": "8-person gondola",
              "popup": {
                "title": "Gaislachkoglbahn I",
                "number": "C30",
                "status": "open",
                "warning-messages": [],
                "additional-info": {
                  "length": "2.130 m",
                  "altitude-valley": "1363 m",
                  "altitude-mountain": "2174 m"
                },
                "info": {
                  "opening-hours-from": "08:00",
                  "opening-hours-to": "16:00"
                }
              }
            },
            {
              "status": "closed_atmos",
              "number": "C31",
              "popup": {
                "title": "Gaislachkoglbahn II",
                "number": "C31",
                "status": "closed_atmos",
                "additional-info": {
                  "length": "1.96 km",
                  "altitude-valley": "2174",
                  "altitude-mountain": "3040"
                }
              }
            },
            {
              "status": "in_preparation",
              "number": "D50",
              "popup": {
                "title": "Schwarze Schneid Bahn I",
                "number": "D50",
                "status": "in_preparation",
                "info": {
                  "opening-hours-from": "09:00",
                  "opening-hours-to": "15:30"
                }
              }
            },
            {
              "status": "closed_outoforder",
              "number": "B20",
              "popup": {
                "title": "Giggijochbahn",
                "number": "B20",
                "status": "closed_outoforder"
              }
            },
            {
              "status": "unknown",
              "number": "X1",
              "popup": {
                "title": "Practice Carpet",
                "number": "X1",
                "status": "unknown"
              }
            }
          ],
          "slopes": [
            {
              "status": "open_groomed",
              "number": "1",
              "popup": {
                "title": "Gaislachkogl Abfahrt",
                "number": "1",
                "status": "open_groomed",
                "difficulty": "medium",
                "additional-info": {
                  "length": "3800 m",
                  "altitude-valley": "2174 m",
                  "altitude-mountain": "3040 m"
                }
              }
            },
            {
              "status": "partially_open",
              "number": "7",
              "popup": {
                "title": "Talabfahrt Sölden",
                "number": "7",
                "status": "partially_open",
                "clients-sub-id": 2614
              }
            },
            {
              "status": "closed_avalanche",
              "number": "14",
              "popup": {
                "title": "Rettenbach Steilhang",
                "number": "14",
                "status": "closed_avalanche",
                "difficulty": "difficult"
              }
            },
            {
              "status": "open_ungroomed",
              "number": "R2",
              "popup": {
                "title": "Wasserkar Skiroute",
                "number": "R2",
                "status": "open_ungroomed",
                "clients-sub-id": "2630",
                "warning-messages": ["Ungroomed alpine ski route"]
              }
            },
            {
              "status": "open_waitingtimes",
              "number": "11",
              "popup": {
                "title": "Anfängerhang",
                "number": "11",
                "status": "open_waitingtimes",
                "difficulty": "very-easy"
              }
            },
            {
              "status": "closed",
              "number": "22",
              "popup": {
                "title": "Schwarzkogl",
                "number": "22",
                "status": "closed",
                "clients-sub-id": "2616"
              }
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `parses real Intermaps lifts and slopes with status mappings reasons difficulty and Vienna lastUpdate`() {
        val fallbackMs = 1_700_000_000_000L
        val snap = IntermapsResortStatusParser.parse(
            target = BuiltInLiveFeedTarget.IntermapsResort.SOELDEN,
            rawJson = sampleSoeldenJson,
            fetchedAtEpochMs = fallbackMs
        ).getOrThrow()

        val expectedUpdatedMs = LocalDateTime.of(2026, 12, 14, 8, 30, 0)
            .atZone(ZoneId.of("Europe/Vienna"))
            .toInstant()
            .toEpochMilli()

        assertEquals("Sölden", snap.resortName)
        assertEquals("Intermaps Live", snap.providerName)
        assertEquals(IntermapsResortStatusParser.ATTRIBUTION_TEXT, snap.attributionText)
        assertEquals(expectedUpdatedMs, snap.fetchedAtEpochMs)
        assertTrue(snap.isLiveOperatorFeed)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(5, snap.totalLiftsCount)
        assertEquals(4, snap.openPistesCount)
        assertEquals(6, snap.totalPistesCount)
        assertEquals(1, snap.windHoldCount)
        assertEquals(1, snap.scheduledCount)

        val c30 = snap.facilities.first { it.ref == "C30" }
        assertEquals(OsmFeatureKind.AERIALWAY, c30.kind)
        assertEquals("Gaislachkoglbahn I", c30.name)
        assertEquals(OperationalStatus.OPEN, c30.status)
        assertEquals("08:00–16:00", c30.reasonMessage)
        assertEquals(2130, c30.lengthMeters)
        assertEquals(1363, c30.baseElevationMeters)
        assertEquals(2174, c30.topElevationMeters)

        val c31 = snap.facilities.first { it.ref == "C31" }
        assertEquals(OperationalStatus.WIND_HOLD, c31.status)
        assertEquals("Weather / wind hold", c31.reasonMessage)
        assertEquals(1960, c31.lengthMeters)
        assertEquals(3040, c31.topElevationMeters)

        val d50 = snap.facilities.first { it.ref == "D50" }
        assertEquals(OperationalStatus.SCHEDULED, d50.status)
        assertEquals("09:00–15:30", d50.reasonMessage)

        val b20 = snap.facilities.first { it.ref == "B20" }
        assertEquals(OperationalStatus.CLOSED, b20.status)
        assertEquals("Technical maintenance", b20.reasonMessage)

        val x1 = snap.facilities.first { it.ref == "X1" }
        assertEquals(OperationalStatus.UNKNOWN, x1.status)

        val slope1 = snap.facilities.first { it.ref == "1" }
        assertEquals(OsmFeatureKind.PISTE, slope1.kind)
        assertEquals(OperationalStatus.OPEN, slope1.status)
        assertEquals("intermediate", slope1.difficultyTag)
        assertEquals(3800, slope1.lengthMeters)

        val slope7 = snap.facilities.first { it.ref == "7" }
        assertEquals(OperationalStatus.OPEN, slope7.status)
        assertEquals("Partially open", slope7.reasonMessage)
        assertEquals("easy", slope7.difficultyTag)

        val slope14 = snap.facilities.first { it.ref == "14" }
        assertEquals(OperationalStatus.CLOSED, slope14.status)
        assertEquals("Avalanche closure", slope14.reasonMessage)
        assertEquals("advanced", slope14.difficultyTag)

        val routeR2 = snap.facilities.first { it.ref == "R2" }
        assertEquals(OperationalStatus.OPEN, routeR2.status)
        assertEquals("freeride", routeR2.difficultyTag)
        assertEquals("Ungroomed alpine ski route", routeR2.reasonMessage)

        val slope11 = snap.facilities.first { it.ref == "11" }
        assertEquals(OperationalStatus.OPEN, slope11.status)
        assertEquals("novice", slope11.difficultyTag)

        val slope22 = snap.facilities.first { it.ref == "22" }
        assertEquals(OperationalStatus.CLOSED, slope22.status)
        assertEquals("advanced", slope22.difficultyTag)
        assertNull(slope22.reasonMessage)
    }

    @Test
    fun `falls back to fetchedAtEpochMs when Ski Arlberg lastUpdate is empty and maps remaining clients-sub-id codes`() {
        val skiArlbergJson = """
            {
              "lastUpdate": "",
              "lifts": [
                {
                  "status": "open",
                  "number": "G1",
                  "popup": { "title": "Galzigbahn" }
                }
              ],
              "slopes": [
                {
                  "status": "open",
                  "number": "50",
                  "popup": { "title": "Kandahar", "clients-sub-id": "2615" }
                },
                {
                  "status": "open",
                  "number": "R9",
                  "popup": { "title": "Schindlerkar", "clients-sub-id": 2617 }
                },
                {
                  "status": "open",
                  "number": "R10",
                  "popup": { "title": "Mattun", "clients-sub-id": 2631 }
                }
              ]
            }
        """.trimIndent()

        val fallbackMs = 1_765_900_000_000L
        val snap = IntermapsResortStatusParser.parse(
            target = BuiltInLiveFeedTarget.IntermapsResort.SKI_ARLBERG,
            rawJson = skiArlbergJson,
            fetchedAtEpochMs = fallbackMs
        ).getOrThrow()

        assertEquals("Ski Arlberg", snap.resortName)
        assertEquals(fallbackMs, snap.fetchedAtEpochMs)
        assertEquals("intermediate", snap.facilities.first { it.ref == "50" }.difficultyTag)
        assertEquals("freeride", snap.facilities.first { it.ref == "R9" }.difficultyTag)
        assertEquals("freeride", snap.facilities.first { it.ref == "R10" }.difficultyTag)
    }

    @Test
    fun `rejects empty malformed or zero-facility Intermaps payloads cleanly`() {
        assertTrue(
            IntermapsResortStatusParser.parse(
                target = BuiltInLiveFeedTarget.IntermapsResort.STUHLECK,
                rawJson = ""
            ).isFailure
        )
        assertTrue(
            IntermapsResortStatusParser.parse(
                target = BuiltInLiveFeedTarget.IntermapsResort.STUHLECK,
                rawJson = "{malformed json"
            ).isFailure
        )
        assertTrue(
            IntermapsResortStatusParser.parse(
                target = BuiltInLiveFeedTarget.IntermapsResort.STUHLECK,
                rawJson = """{"lastUpdate":"2026-12-14 08:00:00","lifts":[],"slopes":[]}"""
            ).isFailure
        )
    }

    @Test
    fun `exposes verified Austrian Intermaps and TMR targets on BuiltInLiveFeedTarget`() {
        assertEquals(21, BuiltInLiveFeedTarget.IntermapsResort.ALL_AUSTRIAN.size)
        assertEquals("at_intermaps_stuhleck", BuiltInLiveFeedTarget.IntermapsResort.STUHLECK.cacheKeySlug)
        assertEquals(
            "https://zillertal.intermaps.com/zillertalarena/data?lang=en",
            BuiltInLiveFeedTarget.IntermapsResort.ZILLERTAL_ARENA.dataUrl
        )
        assertEquals("at_intermaps_skiwelt", BuiltInLiveFeedTarget.IntermapsResort.SKIWELT.cacheKeySlug)

        assertEquals("tmr_moelltaler", BuiltInLiveFeedTarget.TmrSite.MOELLTALER_GLETSCHER.cacheKeySlug)
        assertEquals(
            "https://laravel.moelltaler-gletscher.at/api/molltaler/lanovky",
            BuiltInLiveFeedTarget.TmrSite.MOELLTALER_GLETSCHER.liftsUrl
        )
        assertEquals("tmr_ankogel", BuiltInLiveFeedTarget.TmrSite.ANKOGEL.cacheKeySlug)
        assertEquals("tmr_muttereralm", BuiltInLiveFeedTarget.TmrSite.MUTTERERALM.cacheKeySlug)
        assertEquals(
            "https://laravel.muttereralm.at/api/muttereralm/snehove-zjazdovky",
            BuiltInLiveFeedTarget.TmrSite.MUTTERERALM.slopesUrl
        )
    }
}
