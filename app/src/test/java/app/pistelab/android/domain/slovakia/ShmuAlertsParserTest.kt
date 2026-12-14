package app.pistelab.android.domain.slovakia

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShmuAlertsParserTest {

    private val nowMs = Instant.parse("2026-12-14T12:00:00Z").toEpochMilli()

    @Test
    fun `parses Meteoalarm Atom CAP XML with severity category dedup expiry filter and sorting`() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
              <title>Meteoalarm Slovakia</title>
              <!-- Active Moderate wind on mountains for Poprad -->
              <entry>
                <id>urn:oid:2.49.0.0.703.0.SK.20261214.1</id>
                <title>Yellow Wind on mountains warning for Poprad</title>
                <link type="application/cap+xml" href="https://feeds.meteoalarm.org/cap/1.xml"/>
                <link type="text/html" href="https://meteoalarm.org/en/live/region/SK707"/>
                <cap:identifier>SHMU-1</cap:identifier>
                <cap:event>Vietor na horách</cap:event>
                <cap:severity>Moderate</cap:severity>
                <cap:onset>2026-12-14T10:00:00+01:00</cap:onset>
                <cap:expires>2026-12-14T18:00:00+01:00</cap:expires>
                <cap:areaDesc>Poprad</cap:areaDesc>
                <cap:geocode>
                  <valueName>NUTS3</valueName>
                  <value>SK041</value>
                </cap:geocode>
                <cap:geocode>
                  <valueName>EMMA_ID</valueName>
                  <value>SK707</value>
                </cap:geocode>
              </entry>
              <!-- Higher severity duplicate for Poprad WIND_MOUNTAINS (must win dedup!) -->
              <entry>
                <id>urn:oid:2.49.0.0.703.0.SK.20261214.2</id>
                <title>Orange Wind on mountains warning for Poprad</title>
                <link type="text/html" href="https://meteoalarm.org/en/live/region/SK707#severe"/>
                <cap:identifier>SHMU-2</cap:identifier>
                <cap:event>Wind in mountains</cap:event>
                <cap:severity>Severe</cap:severity>
                <cap:onset>2026-12-14T11:00:00+01:00</cap:onset>
                <cap:expires>2026-12-14T22:00:00+01:00</cap:expires>
                <cap:areaDesc>Poprad</cap:areaDesc>
                <cap:geocode>
                  <valueName>EMMA_ID</valueName>
                  <value>SK707</value>
                </cap:geocode>
              </entry>
              <!-- Extreme red snow drifts for Liptovský Mikuláš and Brezno (multi-EMMA_ID, must sort first) -->
              <entry>
                <id>urn:oid:2.49.0.0.703.0.SK.20261214.3</id>
                <title>Red Snow drifts warning</title>
                <cap:identifier>SHMU-3</cap:identifier>
                <cap:event>Snehové jazyky a záveje</cap:event>
                <cap:severity>Extreme</cap:severity>
                <cap:onset>2026-12-14T08:00:00Z</cap:onset>
                <cap:expires>2026-12-15T06:00:00Z</cap:expires>
                <cap:areaDesc>Liptovský Mikuláš, Brezno</cap:areaDesc>
                <cap:geocode>
                  <valueName>EMMA_ID</valueName>
                  <value>SK405</value>
                </cap:geocode>
                <cap:geocode>
                  <valueName>EMMA_ID</valueName>
                  <value>SK603</value>
                </cap:geocode>
              </entry>
              <!-- Expired alert (must be filtered out) -->
              <entry>
                <id>urn:oid:2.49.0.0.703.0.SK.20261213.9</id>
                <title>Yellow Fog warning</title>
                <cap:identifier>SHMU-EXPIRED</cap:identifier>
                <cap:event>Hmla</cap:event>
                <cap:severity>Moderate</cap:severity>
                <cap:onset>2026-12-13T18:00:00Z</cap:onset>
                <cap:expires>2026-12-14T09:00:00Z</cap:expires>
                <cap:areaDesc>Poprad</cap:areaDesc>
                <cap:geocode>
                  <valueName>EMMA_ID</valueName>
                  <value>SK707</value>
                </cap:geocode>
              </entry>
            </feed>
        """.trimIndent()

        val snapshot = ShmuAlertsParser.parseAtomXml(atomXml, nowEpochMs = nowMs).getOrThrow()
        assertFalse(snapshot.isStale)
        assertEquals(nowMs, snapshot.fetchedAtEpochMs)
        assertEquals(3, snapshot.alerts.size)

        // Sorted by severity descending: RED_3 (SK405, SK603) then ORANGE_2 (SK707)
        assertEquals(ShmuAlertSeverity.RED_3, snapshot.alerts[0].severity)
        assertEquals("SK405", snapshot.alerts[0].emmaId)
        assertEquals(ShmuAlertCategory.SNOW_DRIFTS, snapshot.alerts[0].category)
        assertEquals(ShmuAlertDistrictMapper.SHMU_ALERTS_PORTAL_URL, snapshot.alerts[0].detailUrl)

        assertEquals(ShmuAlertSeverity.RED_3, snapshot.alerts[1].severity)
        assertEquals("SK603", snapshot.alerts[1].emmaId)
        assertEquals(ShmuAlertCategory.SNOW_DRIFTS, snapshot.alerts[1].category)

        assertEquals(ShmuAlertSeverity.ORANGE_2, snapshot.alerts[2].severity)
        assertEquals("SK707", snapshot.alerts[2].emmaId)
        assertEquals(ShmuAlertCategory.WIND_MOUNTAINS, snapshot.alerts[2].category)
        assertEquals("https://meteoalarm.org/en/live/region/SK707#severe", snapshot.alerts[2].detailUrl)
        assertEquals("Poprad", snapshot.alerts[2].districtName)
    }

    @Test
    fun `deduplicates same severity keeping latest expiry`() {
        val atomXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
              <entry>
                <cap:identifier>EARLY-EXP</cap:identifier>
                <cap:event>Poľadovica</cap:event>
                <cap:severity>Moderate</cap:severity>
                <cap:onset>2026-12-14T10:00:00Z</cap:onset>
                <cap:expires>2026-12-14T16:00:00Z</cap:expires>
                <cap:areaDesc>Žilina</cap:areaDesc>
                <cap:geocode><valueName>EMMA_ID</valueName><value>SK511</value></cap:geocode>
              </entry>
              <entry>
                <cap:identifier>LATE-EXP</cap:identifier>
                <cap:event>Snow / Ice</cap:event>
                <cap:severity>Yellow</cap:severity>
                <cap:onset>2026-12-14T12:00:00Z</cap:onset>
                <cap:expires>2026-12-15T06:00:00Z</cap:expires>
                <cap:areaDesc>Žilina</cap:areaDesc>
                <cap:geocode><valueName>EMMA_ID</valueName><value>SK511</value></cap:geocode>
              </entry>
            </feed>
        """.trimIndent()

        val alerts = ShmuAlertsParser.parseAtomXml(atomXml, nowEpochMs = nowMs).getOrThrow().alerts
        assertEquals(1, alerts.size)
        assertEquals("LATE-EXP", alerts.single().id)
        assertEquals(ShmuAlertCategory.SNOW_ICE, alerts.single().category)
        assertEquals(Instant.parse("2026-12-15T06:00:00Z").toEpochMilli(), alerts.single().expiresEpochMs)
    }

    @Test
    fun `maps all severity levels and hazard categories in English and Slovak`() {
        assertEquals(ShmuAlertSeverity.RED_3, ShmuAlertsParser.mapSeverity("Extreme"))
        assertEquals(ShmuAlertSeverity.RED_3, ShmuAlertsParser.mapSeverity("Red"))
        assertEquals(ShmuAlertSeverity.ORANGE_2, ShmuAlertsParser.mapSeverity("Severe"))
        assertEquals(ShmuAlertSeverity.ORANGE_2, ShmuAlertsParser.mapSeverity("Orange"))
        assertEquals(ShmuAlertSeverity.YELLOW_1, ShmuAlertsParser.mapSeverity("Moderate"))
        assertEquals(ShmuAlertSeverity.YELLOW_1, ShmuAlertsParser.mapSeverity("Minor"))
        assertEquals(ShmuAlertSeverity.YELLOW_1, ShmuAlertsParser.mapSeverity("Yellow"))

        assertEquals(ShmuAlertCategory.WIND_MOUNTAINS, ShmuAlertsParser.mapCategory("Vietor na horách", null))
        assertEquals(ShmuAlertCategory.WIND_MOUNTAINS, ShmuAlertsParser.mapCategory("Wind", "Mountain ridge"))
        assertEquals(ShmuAlertCategory.WIND, ShmuAlertsParser.mapCategory("Vietor", "Strong wind"))
        assertEquals(ShmuAlertCategory.SNOW_DRIFTS, ShmuAlertsParser.mapCategory("Snehové jazyky a záveje", null))
        assertEquals(ShmuAlertCategory.SNOW_DRIFTS, ShmuAlertsParser.mapCategory("Blizzard", null))
        assertEquals(ShmuAlertCategory.SNOW_ICE, ShmuAlertsParser.mapCategory("Poľadovica", null))
        assertEquals(ShmuAlertCategory.SNOW_ICE, ShmuAlertsParser.mapCategory("Sneženie", null))
        assertEquals(ShmuAlertCategory.LOW_TEMP, ShmuAlertsParser.mapCategory("Nízke teploty / mráz", null))
        assertEquals(ShmuAlertCategory.LOW_TEMP, ShmuAlertsParser.mapCategory("Low-temperature", null))
        assertEquals(ShmuAlertCategory.FOG, ShmuAlertsParser.mapCategory("Hmla", null))
        assertEquals(ShmuAlertCategory.RAIN, ShmuAlertsParser.mapCategory("Dážď", null))
        assertEquals(ShmuAlertCategory.THUNDERSTORM, ShmuAlertsParser.mapCategory("Búrky", null))
        assertEquals(ShmuAlertCategory.OTHER, ShmuAlertsParser.mapCategory("Avalanche advisory", null))
    }

    @Test
    fun `accepts valid empty feed and rejects malformed or XXE XML`() {
        val emptyFeed = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Meteoalarm Slovakia</title>
            </feed>
        """.trimIndent()
        val parsedEmpty = ShmuAlertsParser.parseAtomXml(emptyFeed, nowEpochMs = nowMs).getOrThrow()
        assertTrue(parsedEmpty.alerts.isEmpty())

        assertTrue(ShmuAlertsParser.parseAtomXml("", nowEpochMs = nowMs).isFailure)
        assertTrue(ShmuAlertsParser.parseAtomXml("<feed><broken", nowEpochMs = nowMs).isFailure)
        assertTrue(ShmuAlertsParser.parseAtomXml("<html/>", nowEpochMs = nowMs).isFailure)

        val xxe = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <feed xmlns="http://www.w3.org/2005/Atom"/>
        """.trimIndent()
        assertTrue(ShmuAlertsParser.parseAtomXml(xxe, nowEpochMs = nowMs).isFailure)
    }

    @Test
    fun `district mapper covers all 15 Slovak presets and coordinate fallback`() {
        // Every preset in SlovakResortCatalog must have an explicit EMMA_ID mapping
        assertEquals(15, SlovakResortCatalog.ALL_PRESETS.size)
        for (preset in SlovakResortCatalog.ALL_PRESETS) {
            val ids = ShmuAlertDistrictMapper.resolveEmmaIds(presetId = preset.id)
            assertTrue(ids.isNotEmpty(), "Missing EMMA_ID mapping for preset ${preset.id}")
        }

        assertEquals(setOf("SK405", "SK603"), ShmuAlertDistrictMapper.resolveEmmaIds("sk_jasna"))
        assertEquals(setOf("SK707"), ShmuAlertDistrictMapper.resolveEmmaIds("sk_tatranska_lomnica"))
        assertEquals(setOf("SK703", "SK707"), ShmuAlertDistrictMapper.resolveEmmaIds("sk_bachledka"))
        assertEquals(setOf("SK601", "SK508"), ShmuAlertDistrictMapper.resolveEmmaIds("sk_donovaly"))
        assertEquals(setOf("SK510"), ShmuAlertDistrictMapper.resolveEmmaIds("sk_rohace_spalena"))
        assertEquals(setOf("SK603"), ShmuAlertDistrictMapper.resolveEmmaIds("sk_telgart"))

        // Coordinate fallback inside High Tatras (Poprad district SK707)
        val tatrasCoords = ShmuAlertDistrictMapper.resolveEmmaIds(
            presetId = null,
            latitude = 49.14,
            longitude = 20.22
        )
        assertEquals(setOf("SK707"), tatrasCoords)

        // Outside Slovakia (Chamonix, France) returns empty set
        val outsideSk = ShmuAlertDistrictMapper.resolveEmmaIds(
            presetId = null,
            latitude = 45.9237,
            longitude = 6.8694
        )
        assertTrue(outsideSk.isEmpty())
    }
}
