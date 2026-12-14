package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwissNativeResortStatusParserTest {

    @Test
    fun `parseResort Zermatt parses multi-tab JSON HTML, extracts refs and difficulties, skips misc, and deduplicates`() {
        val tab1Html = """
            <section id="lifts">
              <div id="accordion-facilities" class="accordion">
                <div class="accordion-item facilities-collapse-item">
                  <div class="accordion-header" id="accordion-liftsHeading1">
                    <button class="accordion-button" aria-label="Open" title="Open">
                      <div class="facilities-collapse-item__header d-none d-md-grid">
                        <span class="facilities-collapse-item__name">Zermatt - Furi (Matterhorn-Express)</span>
                        <span class="facilities-collapse-item__dot "></span>
                        <span class="facilities-collapse-item__text">Open</span>
                      </div>
                    </button>
                  </div>
                </div>
                <div class="accordion-item facilities-collapse-item">
                  <div class="accordion-header" id="accordion-liftsHeading2">
                    <button class="accordion-button" aria-label="Closed" title="Closed">
                      <div class="facilities-collapse-item__header d-none d-md-grid">
                        <span class="facilities-collapse-item__name">Trockener Steg - Matterhorn Glacier Paradise</span>
                        <span class="facilities-collapse-item__dot is-closed"></span>
                        <span class="facilities-collapse-item__text">Closed</span>
                      </div>
                    </button>
                  </div>
                </div>
              </div>
            </section>
            <div id="slopes" class="mt-80">
              <ul class="list-unstyled">
                <li class="facilities-pist-item align-items-center">
                  <div>
                    <span class="icon fz24 icon-slope text-danger"></span>
                    <span>Medium-difficulty slope</span>
                  </div>
                  <span class="pe-2 text-nowrap">50</span>
                  <span class="font-default-bold pe-2">Blatten</span>
                  <span>
                    <span class="facilities-collapse-item__dot "></span>
                    <span class="facilities-collapse-item__text">Open</span>
                  </span>
                </li>
                <li class="facilities-pist-item align-items-center">
                  <div>
                    <span class="icon fz24 icon-slope text-primary"></span>
                    <span>Easy slope</span>
                  </div>
                  <span class="pe-2 text-nowrap">62</span>
                  <span class="font-default-bold pe-2">Furgg - Furi</span>
                  <span>
                    <span class="facilities-collapse-item__dot is-closed"></span>
                    <span class="facilities-collapse-item__text">Closed</span>
                  </span>
                </li>
              </ul>
            </div>
            <div id="misc">
              <li class="facilities-pist-item">
                <span class="font-default-bold">Winter Hiking Trail 1</span>
                <span class="facilities-collapse-item__text">Open</span>
              </li>
            </div>
        """.trimIndent()

        // Tab 2 duplicates Zermatt - Furi and adds Gornergratbahn + a difficult slope
        val tab2Html = """
            <section id="lifts">
              <div class="accordion-item facilities-collapse-item">
                <button aria-label="Open" title="Open">
                  <span class="facilities-collapse-item__name">Zermatt - Furi (Matterhorn-Express)</span>
                  <span class="facilities-collapse-item__dot"></span>
                  <span class="facilities-collapse-item__text">Open</span>
                </button>
              </div>
              <div class="accordion-item facilities-collapse-item">
                <button aria-label="Open" title="Open">
                  <span class="facilities-collapse-item__name">Gornergrat Bahn</span>
                  <span class="facilities-collapse-item__dot"></span>
                  <span class="facilities-collapse-item__text">Open</span>
                </button>
              </div>
            </section>
            <div id="slopes">
              <ul class="list-unstyled">
                <li class="facilities-pist-item">
                  <div>
                    <span class="icon icon-slope text-dark"></span>
                    <span>Difficult slope</span>
                  </div>
                  <span class="text-nowrap">39</span>
                  <span class="font-default-bold">Riffelberg</span>
                  <span class="facilities-collapse-item__dot"></span>
                  <span class="facilities-collapse-item__text">Open</span>
                </li>
              </ul>
            </div>
        """.trimIndent()

        val payload1 = """{"success":true,"html":${jsonEscape(tab1Html)}}"""
        val payload2 = """{"success":true,"html":${jsonEscape(tab2Html)}}"""

        val result = SwissNativeResortStatusParser.parseResort(
            key = SwissNativeResortKey.ZERMATT,
            payloads = listOf(payload1, payload2),
            fetchedAtEpochMs = 1_700_000_000_000L
        )

        assertTrue("Expected success, got: ${result.exceptionOrNull()}", result.isSuccess)
        val snapshot = result.getOrThrow()
        assertEquals("Zermatt – Matterhorn Ski Paradise", snapshot.resortName)
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(3, snapshot.totalLiftsCount)
        assertEquals(2, snapshot.openLiftsCount)
        assertEquals(3, snapshot.totalPistesCount)
        assertEquals(2, snapshot.openPistesCount)

        val blatten = snapshot.facilities.first { it.name == "Blatten" }
        assertEquals(OsmFeatureKind.PISTE, blatten.kind)
        assertEquals("50", blatten.ref)
        assertEquals("intermediate", blatten.difficultyTag)
        assertEquals(OperationalStatus.OPEN, blatten.status)

        val furgg = snapshot.facilities.first { it.name == "Furgg - Furi" }
        assertEquals("easy", furgg.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, furgg.status)

        val riffelberg = snapshot.facilities.first { it.name == "Riffelberg" }
        assertEquals("39", riffelberg.ref)
        assertEquals("advanced", riffelberg.difficultyTag)
        assertEquals(OperationalStatus.OPEN, riffelberg.status)

        // Ensure #misc winter hiking trail was excluded
        assertTrue(snapshot.facilities.none { it.name.contains("Hiking") })
    }

    @Test
    fun `parseLaax operations-only JSON uses authoritative networkMetrics and SI lift elevations`() {
        val operationsJson = """
            {
              "mapPublicId": "b09f74b0-e9e6-4683-91fe-1d97efcb104b",
              "publicationVersion": 85,
              "networkMetrics": {
                "metrics": [
                  {"category": "lifts", "totalCount": 33, "openCount": 13, "totalDistanceMeters": 49862, "openDistanceMeters": 19635},
                  {"category": "ski-slopes", "totalCount": 152, "openCount": 25, "totalDistanceMeters": 216003, "openDistanceMeters": 29794},
                  {"category": "restaurants", "totalCount": 51, "openCount": 1}
                ]
              },
              "operatingStates": [
                {
                  "resortObjectPublicId": "0061f20c-eacd-4c71-9d08-6d1184028aa0",
                  "effective": { "status": "open" },
                  "physical": {
                    "distanceMeters": 3366,
                    "liftDetails": {
                      "capacityPeoplePerHour": 2000,
                      "valleyElevationMeters": 1977,
                      "mountainElevationMeters": 2809
                    }
                  }
                },
                {
                  "resortObjectPublicId": "11111111-2222-3333-4444-555555555555",
                  "effective": {
                    "status": "closed",
                    "closureReason": { "en": "Strong wind at summit" }
                  },
                  "physical": {
                    "distanceMeters": 1800,
                    "liftDetails": {
                      "valleyElevationMeters": 2200,
                      "mountainElevationMeters": 3018
                    }
                  }
                },
                {
                  "resortObjectPublicId": "023602bc-63a6-4adb-9524-47dc79271ca7",
                  "effective": { "status": "soon" },
                  "physical": { "distanceMeters": 809 }
                }
              ]
            }
        """.trimIndent()

        val result = SwissNativeResortStatusParser.parseResort(
            key = SwissNativeResortKey.LAAX,
            payloads = listOf(operationsJson),
            fetchedAtEpochMs = 1_700_000_000_000L
        )

        assertTrue(result.isSuccess)
        val snapshot = result.getOrThrow()
        assertEquals("Flims Laax Falera", snapshot.resortName)
        // Authoritative counts from networkMetrics
        assertEquals(13, snapshot.openLiftsCount)
        assertEquals(33, snapshot.totalLiftsCount)
        assertEquals(25, snapshot.openPistesCount)
        assertEquals(152, snapshot.totalPistesCount)

        val openLift = snapshot.facilities.first { it.kind == OsmFeatureKind.AERIALWAY && it.status == OperationalStatus.OPEN }
        assertEquals(3366, openLift.lengthMeters)
        assertEquals(1977, openLift.baseElevationMeters)
        assertEquals(2809, openLift.topElevationMeters)

        val windLift = snapshot.facilities.first { it.status == OperationalStatus.WIND_HOLD }
        assertEquals("Strong wind at summit", windLift.reasonMessage)

        val soonSlope = snapshot.facilities.first { it.kind == OsmFeatureKind.PISTE }
        assertEquals(OperationalStatus.SCHEDULED, soonSlope.status)
        assertEquals(809, soonSlope.lengthMeters)
    }

    @Test
    fun `parseLaax with companion publication JSON resolves names, publicCodes, and skips non-ski objects`() {
        val operationsJson = """
            {
              "networkMetrics": {
                "metrics": [
                  {"category": "lifts", "totalCount": 1, "openCount": 1},
                  {"category": "ski-slopes", "totalCount": 1, "openCount": 1}
                ]
              },
              "operatingStates": [
                {
                  "resortObjectPublicId": "lift-uuid-1",
                  "effective": { "status": "open" },
                  "physical": {
                    "distanceMeters": 2450,
                    "liftDetails": { "valleyElevationMeters": 1100, "mountainElevationMeters": 2252 }
                  }
                },
                {
                  "resortObjectPublicId": "slope-uuid-1",
                  "effective": { "status": "open" },
                  "physical": { "distanceMeters": 4100 }
                },
                {
                  "resortObjectPublicId": "rest-uuid-1",
                  "effective": { "status": "open" },
                  "physical": {}
                }
              ]
            }
        """.trimIndent()

        val publicationJson = """
            {
              "mapPublicId": "b09f74b0-e9e6-4683-91fe-1d97efcb104b",
              "snapshot": {
                "objects": [
                  {
                    "publicId": "lift-uuid-1",
                    "type": "lift",
                    "kind": "lift",
                    "name": { "de": "SB 6 Alp Dado - Crest La Siala", "en": "SB 6 Alp Dado - Crest La Siala" }
                  },
                  {
                    "publicId": "slope-uuid-1",
                    "type": "slope",
                    "kind": "slope",
                    "name": { "en": "Crest la Siala - Crap Sogn Gion" },
                    "publicCode": "49.1"
                  },
                  {
                    "publicId": "rest-uuid-1",
                    "type": "restaurant",
                    "kind": "restaurant",
                    "name": { "en": "GALAAXY" }
                  }
                ]
              }
            }
        """.trimIndent()

        val result = SwissNativeResortStatusParser.parseLaax(
            operationsJson = operationsJson,
            publicationJson = publicationJson,
            fetchedAtEpochMs = 1_700_000_000_000L
        )

        assertTrue(result.isSuccess)
        val snapshot = result.getOrThrow()
        assertEquals(2, snapshot.facilities.size)
        val lift = snapshot.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }
        assertEquals("SB 6 Alp Dado - Crest La Siala", lift.name)
        assertEquals(2450, lift.lengthMeters)

        val slope = snapshot.facilities.first { it.kind == OsmFeatureKind.PISTE }
        assertEquals("Crest la Siala - Crap Sogn Gion", slope.name)
        assertEquals("49.1", slope.ref)
        assertEquals(4100, slope.lengthMeters)
        assertTrue(snapshot.facilities.none { it.name == "GALAAXY" })
    }

    @Test
    fun `parseResort Adelboden-Lenk parses lifts and slopes accordions, extracts refs and difficulties, and skips restaurants`() {
        val html = """
            <div id="tab-accordion-46Collapselifts">
              <div class="facilities-item d-flex align-items-center">
                <div class="facilities-item__type"><span class="facilities-item__type-icon icon icon-facility-9"></span></div>
                <div class="ms-3 w-100">
                  <span class="facilities-item__title">Oey - Bergl&auml;ger</span>
                  <div class="d-flex align-items-baseline">
                    <span class="facilities-item__state-icon bg-success me-2"><span class="icon icon-checkmark"></span></span>
                    <div>Open</div>
                  </div>
                </div>
              </div>
              <div class="facilities-item d-flex align-items-center">
                <div class="facilities-item__type"><span class="facilities-item__type-icon icon icon-facility-6"></span></div>
                <div class="ms-3 w-100">
                  <span class="facilities-item__title">Sillerenbahn</span>
                  <div class="d-flex align-items-baseline">
                    <span class="facilities-item__state-icon bg-warning me-2"><span class="icon icon-clock"></span></span>
                    <div>In preparation</div>
                  </div>
                </div>
              </div>
            </div>
            <div id="tab-accordion-46Collapseslopes">
              <div class="facilities-item d-flex align-items-center">
                <div class="facilities-item__type"><span class="facilities-item__type-icon icon icon-facility-15"></span></div>
                <div class="ms-3 w-100">
                  <div class="facilities-item__title">Lavey Schwarz, No. 51</div>
                  <div class="facilities-item__state d-flex align-items-baseline mt-1">
                    <span class="facilities-item__state-icon bg-danger me-2"><span class="icon icon-close"></span></span>
                    <div>Closed (avalanche danger)</div>
                  </div>
                </div>
              </div>
              <div class="facilities-item d-flex align-items-center">
                <div class="facilities-item__type"><span class="facilities-item__type-icon icon icon-facility-13"></span></div>
                <div class="ms-3 w-100">
                  <div class="facilities-item__title">Bergl&auml;ger - Reh&auml;rti, No. 61</div>
                  <div class="facilities-item__state d-flex align-items-baseline mt-1">
                    <span class="facilities-item__state-icon bg-success me-2"><span class="icon icon-checkmark"></span></span>
                    <div>Open</div>
                  </div>
                </div>
              </div>
            </div>
            <div id="tab-accordion-46Collapserestaurants">
              <div class="facilities-item d-flex align-items-center">
                <div class="ms-3 w-100">
                  <span class="facilities-item__title">Bergrestaurant Sillerenb&uuml;hl</span>
                  <div><span class="facilities-item__state-icon bg-success"></span><div>Open</div></div>
                </div>
              </div>
            </div>
        """.trimIndent()

        val result = SwissNativeResortStatusParser.parseResort(
            key = SwissNativeResortKey.ADELBODEN_LENK,
            payloads = listOf(html),
            fetchedAtEpochMs = 1_700_000_000_000L
        )

        assertTrue(result.isSuccess)
        val snapshot = result.getOrThrow()
        assertEquals("Adelboden–Lenk", snapshot.resortName)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalPistesCount)
        assertEquals(1, snapshot.openPistesCount)

        val oey = snapshot.facilities.first { it.name == "Oey - Bergläger" }
        assertEquals(OperationalStatus.OPEN, oey.status)

        val silleren = snapshot.facilities.first { it.name == "Sillerenbahn" }
        assertEquals(OperationalStatus.SCHEDULED, silleren.status)

        val lavey = snapshot.facilities.first { it.name == "Lavey Schwarz" }
        assertEquals("51", lavey.ref)
        assertEquals("advanced", lavey.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, lavey.status)
        assertEquals("Closed (avalanche danger)", lavey.reasonMessage)

        val berglaegerSlope = snapshot.facilities.first { it.name == "Bergläger - Rehärti" }
        assertEquals("61", berglaegerSlope.ref)
        assertEquals("easy", berglaegerSlope.difficultyTag)
        assertEquals(OperationalStatus.OPEN, berglaegerSlope.status)

        assertTrue(snapshot.facilities.none { it.name.contains("Bergrestaurant") })
    }

    @Test
    fun `parseResort Flumserberg parses lifts and slopes collapse tables, skips legend rows and non-ski sections`() {
        val html = """
            <div class="collapse facility-item__collapse" id="facilities-lifts">
              <table class="table facility-table">
                <thead><tr><th>No.</th><th>Type</th><th>Name</th><th>Status</th></tr></thead>
                <tbody>
                  <tr>
                    <td><div class="facility-table__number">A1</div></td>
                    <td><span class="icon icon-gondola-8" title="8-seater gondola"></span></td>
                    <td>SeeJet Sektion 1 (Unterterzen - Oberterzen)</td>
                    <td><div class="status status--success d-inline-flex status--small"><span class="icon icon-check"></span></div></td>
                  </tr>
                  <tr>
                    <td><div class="facility-table__number">B2</div></td>
                    <td><span class="icon icon-chairlift-4" title="4-seater chairlift"></span></td>
                    <td>Maschgenkamm</td>
                    <td><div class="status status--error d-inline-flex status--small"><span class="icon icon-close"></span></div></td>
                  </tr>
                  <tr>
                    <td colspan="4">
                      <div class="status status--info status--small"></div> in preparation
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="collapse facility-item__collapse" id="facilities-slopes">
              <table class="table facility-table">
                <thead><tr><th>No.</th><th>Type</th><th>Name</th><th>Status</th></tr></thead>
                <tbody>
                  <tr>
                    <td><div class="facility-table__number">01</div></td>
                    <td><span class="status status--red facility-table__type-icon" title="red"></span></td>
                    <td>Spigapiste</td>
                    <td><div class="status status--success d-inline-flex status--small"></div></td>
                  </tr>
                  <tr>
                    <td><div class="facility-table__number">14</div></td>
                    <td><span class="status status--yellow facility-table__type-icon" title="yellow"></span></td>
                    <td>Terza Skiroute</td>
                    <td><div class="status status--info d-inline-flex status--small"></div></td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="collapse facility-item__collapse" id="facilities-restaurant">
              <table class="table facility-table">
                <tbody>
                  <tr>
                    <td>R1</td><td></td><td>Panoramarestaurant Maschgenkamm</td>
                    <td><div class="status status--success"></div></td>
                  </tr>
                </tbody>
              </table>
            </div>
        """.trimIndent()

        val result = SwissNativeResortStatusParser.parseResort(
            key = SwissNativeResortKey.FLUMSERBERG,
            payloads = listOf(html),
            fetchedAtEpochMs = 1_700_000_000_000L
        )

        assertTrue(result.isSuccess)
        val snapshot = result.getOrThrow()
        assertEquals("Flumserberg", snapshot.resortName)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalPistesCount)
        assertEquals(1, snapshot.openPistesCount)

        val seeJet = snapshot.facilities.first { it.ref == "A1" }
        assertEquals("SeeJet Sektion 1 (Unterterzen - Oberterzen)", seeJet.name)
        assertEquals(OperationalStatus.OPEN, seeJet.status)

        val maschgenkamm = snapshot.facilities.first { it.ref == "B2" }
        assertEquals(OperationalStatus.CLOSED, maschgenkamm.status)

        val spiga = snapshot.facilities.first { it.ref == "01" }
        assertEquals("Spigapiste", spiga.name)
        assertEquals("intermediate", spiga.difficultyTag)
        assertEquals(OperationalStatus.OPEN, spiga.status)

        val terza = snapshot.facilities.first { it.ref == "14" }
        assertEquals("freeride", terza.difficultyTag)
        assertEquals(OperationalStatus.SCHEDULED, terza.status)

        assertTrue(snapshot.facilities.none { it.name.contains("Panoramarestaurant") })
    }

    @Test
    fun `parseResort returns failure on empty, blank, or malformed inputs without throwing`() {
        for (key in SwissNativeResortKey.entries) {
            assertTrue(SwissNativeResortStatusParser.parseResort(key, emptyList()).isFailure)
            assertTrue(SwissNativeResortStatusParser.parseResort(key, listOf("   ")).isFailure)
            assertTrue(SwissNativeResortStatusParser.parseResort(key, listOf("<html><body>No data</body></html>")).isFailure)
        }
        assertTrue(
            SwissNativeResortStatusParser.parseResort(
                SwissNativeResortKey.LAAX,
                listOf("{not valid json")
            ).isFailure
        )
        assertTrue(
            SwissNativeResortStatusParser.parseResort(
                SwissNativeResortKey.ZERMATT,
                listOf("""{"success":false,"html":""}""")
            ).isFailure
        )
    }

    @Test
    fun `SwissNativeResortKey exposes valid HTTPS feed URLs for all 4 Tier-1 resorts`() {
        assertEquals(4, SwissNativeResortKey.entries.size)
        assertEquals(5, SwissNativeResortKey.ZERMATT.feedUrls.size)
        assertEquals(1, SwissNativeResortKey.LAAX.feedUrls.size)
        assertEquals(1, SwissNativeResortKey.ADELBODEN_LENK.feedUrls.size)
        assertEquals(1, SwissNativeResortKey.FLUMSERBERG.feedUrls.size)

        for (key in SwissNativeResortKey.entries) {
            assertTrue(key.slug.isNotBlank())
            assertTrue(key.canonicalName.isNotBlank())
            assertTrue(key.providerName.isNotBlank())
            assertNotNull(key.feedUrls.firstOrNull())
            assertTrue(key.feedUrls.all { it.startsWith("https://") })
        }
    }

    private fun jsonEscape(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
