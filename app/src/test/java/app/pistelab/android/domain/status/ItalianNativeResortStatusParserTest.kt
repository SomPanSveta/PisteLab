package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ItalianNativeResortStatusParserTest {

    private val fixedNowMs = 1_765_720_000_000L

    @Test
    fun `catalog covers all 19 non-Intermaps Italian resorts with valid slugs and fetchUrls`() {
        val keys = ItalianNativeResortKey.entries
        assertEquals(19, keys.size)
        assertEquals(19, keys.map { it.slug }.distinct().size)

        // 9 ODH DSS + 2 ODH LTS = 11 ODH_JSON keys
        val odhKeys = keys.filter { it.feedFormat == ItalianNativeResortKey.FeedFormat.ODH_JSON }
        assertEquals(11, odhKeys.size)
        assertEquals(1, ItalianNativeResortKey.VAL_GARDENA.fetchUrls.size)
        assertEquals(2, ItalianNativeResortKey.SCHNALSTAL.fetchUrls.size)
        assertEquals(2, ItalianNativeResortKey.SKIWORLD_AHRNTAL.fetchUrls.size)
        assertEquals(4, ItalianNativeResortKey.LA_THUILE.fetchUrls.size)

        for (key in keys) {
            assertTrue(key.fetchUrls.isNotEmpty(), "Expected non-empty fetchUrls for ${key.name}")
            assertTrue(key.fetchUrls.all { it.startsWith("https://") }, "Expected HTTPS URLs for ${key.name}")
        }
    }

    @Test
    fun `parses ODH Dolomiti Superski CC0 JSON with flat Detail en Title and SI metrics`() {
        val odhDssJson = """
            {
              "TotalResults": 3,
              "Items": [
                {
                  "Id": "urn:odhactivitypoi:dss:slope:4_216161",
                  "Detail.en.Title": "Saslong A",
                  "IsOpen": false,
                  "Difficulty": "6",
                  "DistanceLength": 3446.0,
                  "AltitudeLowestPoint": 1410.0,
                  "AltitudeHighestPoint": 2249.0,
                  "TagIds": ["activity", "alpine skiing", "slopes", "winter"],
                  "Mapping.dss.regionId": "4"
                },
                {
                  "Id": "urn:odhactivitypoi:dss:slope:4_216078",
                  "Detail.en.Title": "Bamby",
                  "IsOpen": true,
                  "Difficulty": "4",
                  "DistanceLength": 420.0,
                  "AltitudeLowestPoint": 1906.0,
                  "AltitudeHighestPoint": 1970.0,
                  "TagIds": ["activity", "slopes", "winter"],
                  "Mapping.dss.regionId": "4"
                },
                {
                  "Id": "urn:odhactivitypoi:dss:lift:4_435",
                  "Detail.en.Title": "Ciampinoi Gondola",
                  "IsOpen": true,
                  "Difficulty": null,
                  "DistanceLength": 1520.0,
                  "AltitudeLowestPoint": 1563.0,
                  "AltitudeHighestPoint": 2254.0,
                  "TagIds": ["activity", "gondola", "lifts"],
                  "Mapping.dss.regionId": "4"
                }
              ]
            }
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.VAL_GARDENA,
            payloads = listOf(odhDssJson),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals("Val Gardena – Alpe di Siusi", snapshot.resortName)
        assertEquals("Open Data Hub / Dolomiti Superski", snapshot.providerName)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(1, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)

        val saslong = snapshot.facilities.first { it.name == "Saslong A" }
        assertEquals(OsmFeatureKind.PISTE, saslong.kind)
        assertEquals(OperationalStatus.CLOSED, saslong.status)
        assertEquals("advanced", saslong.difficultyTag)
        assertEquals(3446, saslong.lengthMeters)
        assertEquals(1410, saslong.baseElevationMeters)
        assertEquals(2249, saslong.topElevationMeters)

        val bamby = snapshot.facilities.first { it.name == "Bamby" }
        assertEquals(OperationalStatus.OPEN, bamby.status)
        assertEquals("intermediate", bamby.difficultyTag)

        val lift = snapshot.facilities.first { it.name == "Ciampinoi Gondola" }
        assertEquals(OsmFeatureKind.AERIALWAY, lift.kind)
        assertEquals(OperationalStatus.OPEN, lift.status)
        assertNull(lift.difficultyTag)
    }

    @Test
    fun `parses ODH LTS South Tyrol two-payload JSON with nested Detail and SmgTags`() {
        val ltsLiftsJson = """
            {
              "Items": [
                {
                  "Id": "smgpoi-lift-1",
                  "Detail": {
                    "de": { "Title": "Lazaun Umlaufbahn" },
                    "en": { "Title": "Gondola lift Lazaun" }
                  },
                  "IsOpen": true,
                  "SmgTags": ["aufstiegsanlagen"],
                  "TagIds": ["lifts", "other lifts"]
                },
                {
                  "Id": "smgpoi-lift-2",
                  "Detail": {
                    "en": { "Title": "Glacier Cable Car" }
                  },
                  "IsOpen": false,
                  "SmgTags": ["aufstiegsanlagen"]
                }
              ]
            }
        """.trimIndent()

        val ltsSlopesJson = """
            {
              "Items": [
                {
                  "Id": "smgpoi-slope-1",
                  "Detail": {
                    "en": { "Title": "Grawand Glacier Run" }
                  },
                  "IsOpen": true,
                  "SmgTags": ["pisten", "blau"],
                  "DistanceLength": 2100.0
                }
              ]
            }
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.SCHNALSTAL,
            payloads = listOf(ltsLiftsJson, ltsSlopesJson),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(1, snapshot.totalPistesCount)
        val slope = snapshot.facilities.first { it.kind == OsmFeatureKind.PISTE }
        assertEquals("easy", slope.difficultyTag)
        assertEquals(2100, slope.lengthMeters)
    }

    @Test
    fun `parses Madonna di Campiglio ski it HTML for lifts and slopes`() {
        val liftsHtml = """
            <table><tbody>
              <tr class="py-3 tr-data" data-index="2236">
                <td class="py-3 border p-3">45</td>
                <td class="py-3 border p-3"><img src="/imgfiles/icon-cabinovia.svg" alt="Cable car"> Cable car</td>
                <td class="py-3 border p-3">Groste&#039; 1</td>
                <td class="py-3 border p-3 td-state" data-state="1"><span class="state-icon-wrapper">Open</span></td>
                <td class="py-3 border p-3">08:30 - 16:10</td>
              </tr>
              <tr class="py-3 tr-data" data-index="2237">
                <td class="py-3 border p-3">46</td>
                <td class="py-3 border p-3"><img src="/imgfiles/icon-seggiovia.svg" alt="Chairlift"> Chairlift</td>
                <td class="py-3 border p-3">Spinale Express</td>
                <td class="py-3 border p-3 td-state" data-state="0"><span class="state-icon-wrapper">Closed</span></td>
                <td class="py-3 border p-3">-</td>
              </tr>
            </tbody></table>
        """.trimIndent()

        val slopesHtml = """
            <table><tbody>
              <tr class="py-3 tr-data" data-index="2265">
                <td class="py-3 border p-3">60</td>
                <td class="py-3 border p-3"><img src="/imgfiles/icon-pista-azzurra.svg" alt="Blue ski run"> Blue ski run</td>
                <td class="py-3 border p-3">Graffer</td>
                <td class="py-3 border p-3 td-state" data-state="1">Open</td>
                <td class="py-3 border p-3">4830 m</td>
                <td class="py-3 border p-3">610 m</td>
              </tr>
              <tr class="py-3 tr-data" data-index="2266">
                <td class="py-3 border p-3">73</td>
                <td class="py-3 border p-3"><img src="/imgfiles/icon-pista-nera.svg" alt="Black ski run"> Black ski run</td>
                <td class="py-3 border p-3">Spinale Direttissima</td>
                <td class="py-3 border p-3 td-state" data-state="0">Closed</td>
                <td class="py-3 border p-3">2400 m</td>
                <td class="py-3 border p-3">600 m</td>
              </tr>
            </tbody></table>
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.MADONNA_DI_CAMPIGLIO,
            payloads = listOf(liftsHtml, slopesHtml),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)

        val groste = snapshot.facilities.first { it.ref == "45" }
        assertEquals("Groste' 1", groste.name)
        assertEquals(OsmFeatureKind.AERIALWAY, groste.kind)
        assertEquals(OperationalStatus.OPEN, groste.status)

        val graffer = snapshot.facilities.first { it.name == "Graffer" }
        assertEquals("easy", graffer.difficultyTag)
        assertEquals(4830, graffer.lengthMeters)

        val direttissima = snapshot.facilities.first { it.name == "Spinale Direttissima" }
        assertEquals("advanced", direttissima.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, direttissima.status)
    }

    @Test
    fun `parses Pontedilegno-Tonale HTML using data-label and green SVG stroke`() {
        val liftsHtml = """
            <table><tbody>
              <tr class="pagina-live-overview__row is-open" data-live-item-id="2027">
                <td data-label="Status"><svg><circle stroke="#48BB78"></circle></svg></td>
                <td data-label="Name">Roccolo Ventura</td>
                <td data-label="Type"><svg></svg></td>
                <td data-label="Bottom station">1255 m</td>
                <td data-label="Top Station">1880 m</td>
                <td data-label="Length">1620 m</td>
              </tr>
              <tr class="pagina-live-overview__row is-closed" data-live-item-id="2028">
                <td data-label="Status"><svg><circle stroke="#0B2341"></circle></svg></td>
                <td data-label="Name">Paradiso Cable Car</td>
                <td data-label="Type"><svg></svg></td>
                <td data-label="Bottom station">1885 m</td>
                <td data-label="Top Station">2585 m</td>
                <td data-label="Length">1600 m</td>
              </tr>
            </tbody></table>
        """.trimIndent()

        val runsHtml = """
            <table><tbody>
              <tr class="pagina-live-overview__row is-closed" data-live-item-id="2673">
                <td data-label="Status"><svg><circle stroke="#0B2341"></circle></svg></td>
                <td data-label="Name">Tem&#xF9;</td>
                <td data-label="Type"><svg class="pagina-live-overview__type-icon--difficulty"><circle fill="#0B2341"></circle></svg></td>
                <td data-label="Length">2.5 km</td>
                <td data-label="Vertical drop">550 m</td>
              </tr>
              <tr class="pagina-live-overview__row is-open" data-live-item-id="2674">
                <td data-label="Status"><svg><circle stroke="#48BB78"></circle></svg></td>
                <td data-label="Name">Alpino</td>
                <td data-label="Type"><svg class="pagina-live-overview__type-icon--difficulty"><circle fill="#e53e3e"></circle></svg></td>
                <td data-label="Length">4.5 km</td>
                <td data-label="Vertical drop">725 m</td>
              </tr>
            </tbody></table>
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.PONTEDILEGNO_TONALE,
            payloads = listOf(liftsHtml, runsHtml),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)

        val roccolo = snapshot.facilities.first { it.name == "Roccolo Ventura" }
        assertEquals(OperationalStatus.OPEN, roccolo.status)
        assertEquals(1255, roccolo.baseElevationMeters)
        assertEquals(1880, roccolo.topElevationMeters)
        assertEquals(1620, roccolo.lengthMeters)

        val temu = snapshot.facilities.first { it.name == "Temù" }
        assertEquals(OsmFeatureKind.PISTE, temu.kind)
        assertEquals(OperationalStatus.CLOSED, temu.status)
        assertEquals("advanced", temu.difficultyTag)
        assertEquals(2500, temu.lengthMeters)

        val alpino = snapshot.facilities.first { it.name == "Alpino" }
        assertEquals(OperationalStatus.OPEN, alpino.status)
        assertEquals("intermediate", alpino.difficultyTag)
    }

    @Test
    fun `parses Paganella HTML with nested connected-slopes tables and SI elevation pairs`() {
        val liftsHtml = """
            <table>
              <tr>
                <td>1</td>
                <td>Andalo - Doss Pelà</td>
                <td><img src="https://www.paganella.net/files/getbyname/icon-open.svg" title="Open" alt="Open"/></td>
                <td>8-seater detachable gondola</td>
                <td>1033 - 1782 mt.</td>
                <td>7 min.</td>
                <td>
                  <table>
                    <tr><td>Cacciatori 1</td></tr>
                    <tr><td>Cacciatori 2</td></tr>
                  </table>
                </td>
              </tr>
              <tr>
                <td>2</td>
                <td>Albi de Mez - Cima Paganella</td>
                <td><img src="https://www.paganella.net/files/getbyname/icon-closed.svg" title="Closed" alt="Closed"/></td>
                <td>4-seater chairlift</td>
                <td>1782 - 2125 mt.</td>
                <td>5 min.</td>
                <td></td>
              </tr>
            </table>
        """.trimIndent()

        val slopesHtml = """
            <table>
              <tr>
                <td></td>
                <td>A</td>
                <td>La Rocca</td>
                <td><img src="https://www.paganella.net/files/getbyname/icon-closed.svg" title="Closed" alt="Closed"/></td>
                <td><img src="https://www.paganella.net/files/getbyname/icon-rossa.svg" title="Red" alt="Red"/></td>
                <td>1,9 km</td>
                <td>40 mt</td>
                <td>1423 - 1034 mt</td>
                <td>389 mt</td>
              </tr>
              <tr>
                <td></td>
                <td>B</td>
                <td>Meriz</td>
                <td><img src="https://www.paganella.net/files/getbyname/icon-open.svg" title="Open" alt="Open"/></td>
                <td><img src="https://www.paganella.net/files/getbyname/icon-azzurra.svg" title="Blue" alt="Blue"/></td>
                <td>0,8 km</td>
                <td>35 mt</td>
                <td>1450 - 1350 mt</td>
                <td>100 mt</td>
              </tr>
            </table>
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.PAGANELLA,
            payloads = listOf(liftsHtml, slopesHtml),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)

        val dossPela = snapshot.facilities.first { it.name == "Andalo - Doss Pelà" }
        assertEquals("1", dossPela.ref)
        assertEquals(1033, dossPela.baseElevationMeters)
        assertEquals(1782, dossPela.topElevationMeters)

        val laRocca = snapshot.facilities.first { it.name == "La Rocca" }
        assertEquals("A", laRocca.ref)
        assertEquals("intermediate", laRocca.difficultyTag)
        assertEquals(1900, laRocca.lengthMeters)
        assertEquals(1034, laRocca.baseElevationMeters)
        assertEquals(1423, laRocca.topElevationMeters)
    }

    @Test
    fun `parses Livigno HTML lift cards with opened and closed states`() {
        val livignoHtml = """
            <div class="one-col-title-text-resorts-table__resorts">
              <div class="one-col-title-text-resorts-table__resort">
                <div class="one-col-title-text-resorts-table__resort-number bold">N.&nbsp;1</div>
                <i class="one-col-title-text-resorts-table__resort-icon icon-seggiovie"></i>
                <div class="one-col-title-text-resorts-table__resort-name uppercase bold">Teola Pianoni bassi chair lift</div>
                <div class="one-col-title-text-resorts-table__resort-state one-col-title-text-resorts-table__resort-state--opened">
                  <i class="icon-check"></i>
                </div>
              </div>
              <div class="one-col-title-text-resorts-table__resort">
                <div class="one-col-title-text-resorts-table__resort-number bold">N.&nbsp;2</div>
                <i class="one-col-title-text-resorts-table__resort-icon icon-skilift"></i>
                <div class="one-col-title-text-resorts-table__resort-name uppercase bold">Planon drag lift</div>
                <div class="one-col-title-text-resorts-table__resort-state one-col-title-text-resorts-table__resort-state--closed">
                  <i class="icon-close"></i>
                </div>
              </div>
            </div>
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.LIVIGNO,
            payloads = listOf(livignoHtml),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(0, snapshot.totalPistesCount)
        val teola = snapshot.facilities.first { it.ref == "1" }
        assertEquals("Teola Pianoni bassi chair lift", teola.name)
        assertEquals(OperationalStatus.OPEN, teola.status)
    }

    @Test
    fun `parses Bormio HTML lifts and slopes with Italian labels and difficulties`() {
        val bormioHtml = """
            <table><tbody>
              <tr>
                <td data-label="Stato"><span class="gp-impianti__badge gp-impianti__badge--open">Aperto</span></td>
                <td data-label="Nome impianto">1 Bormio - Bormio 2000</td>
                <td data-label="Tipo">Cabinovia</td>
              </tr>
              <tr>
                <td data-label="Nome Pista">A1 Stelvio</td>
                <td data-label="Difficoltà"><span>Rossa</span></td>
                <td data-label="Stato"><span class="gp-badge gp-closed">Chiuso</span></td>
                <td data-label="Lunghezza">3250 m</td>
                <td data-label="Quota Monte / Quota Valle">2255 / 1245</td>
              </tr>
            </tbody></table>
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.BORMIO,
            payloads = listOf(bormioHtml),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(1, snapshot.totalLiftsCount)
        assertEquals(0, snapshot.openPistesCount)
        assertEquals(1, snapshot.totalPistesCount)

        val stelvio = snapshot.facilities.first { it.kind == OsmFeatureKind.PISTE }
        assertEquals("A1", stelvio.ref)
        assertEquals("Stelvio", stelvio.name)
        assertEquals("intermediate", stelvio.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, stelvio.status)
        assertEquals(3250, stelvio.lengthMeters)
        assertEquals(1245, stelvio.baseElevationMeters)
        assertEquals(2255, stelvio.topElevationMeters)
    }

    @Test
    fun `parses Breuil-Cervinia via Matterhorn Ski Paradise tab delegation`() {
        val tabHtml = """
            <section id="lifts">
              <div class="accordion-item facilities-collapse-item">
                <button aria-label="Open" title="Open">
                  <span class="facilities-collapse-item__name">Cervinia - Plan Maison</span>
                  <span class="facilities-collapse-item__dot"></span>
                  <span class="facilities-collapse-item__text">Open</span>
                </button>
              </div>
            </section>
            <div id="slopes">
              <ul>
                <li class="facilities-pist-item">
                  <div><span class="icon icon-slope text-danger"></span><span>Medium-difficulty slope</span></div>
                  <span class="text-nowrap">7</span>
                  <span class="font-default-bold">Ventina</span>
                  <span class="facilities-collapse-item__dot"></span>
                  <span class="facilities-collapse-item__text">Open</span>
                </li>
              </ul>
            </div>
        """.trimIndent()
        val jsonPayload = """{"success":true,"html":${jsonEscape(tabHtml)}}"""

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.CERVINIA,
            payloads = listOf(jsonPayload),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals("Breuil-Cervinia – Valtournenche", snapshot.resortName)
        assertEquals("Matterhorn Ski Paradise (matterhornparadise.ch)", snapshot.providerName)
        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertNotNull(snapshot.facilities.firstOrNull { it.name == "Ventina" && it.ref == "7" })
    }

    @Test
    fun `parses La Thuile sector JSON wrapping poi-table HTML`() {
        val sectorHtml = """
            <table class="table poi-table">
              <thead><tr><td colspan="7">Ski lifts</td></tr></thead>
              <tbody>
                <tr>
                  <td title="Gondola"><svg></svg></td>
                  <td>1 - DMC Les Suches</td>
                  <td><span class="slope-status OPEN">OPEN</span></td>
                  <td>1441 - 2200 m</td>
                  <td>2450 m</td>
                  <td>759 m</td>
                  <td>-</td>
                </tr>
              </tbody>
            </table>
            <table class="table">
              <thead><tr><td colspan="6">Slopes</td></tr></thead>
              <tbody>
                <tr>
                  <td title="Alpine ski - Difficult" style="color:#000000"><svg></svg></td>
                  <td>3 - Franco Berthod</td>
                  <td><span class="slope-status CLOSE">CLOSE</span></td>
                  <td>3700 m</td>
                  <td>750 m</td>
                  <td>Yes</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()
        val sectorJson = """{"content":${jsonEscape(sectorHtml)}}"""

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.LA_THUILE,
            payloads = listOf(sectorJson),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(1, snapshot.totalLiftsCount)
        assertEquals(0, snapshot.openPistesCount)
        assertEquals(1, snapshot.totalPistesCount)

        val lift = snapshot.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }
        assertEquals("1", lift.ref)
        assertEquals("DMC Les Suches", lift.name)
        assertEquals(1441, lift.baseElevationMeters)
        assertEquals(2200, lift.topElevationMeters)
        assertEquals(2450, lift.lengthMeters)

        val slope = snapshot.facilities.first { it.kind == OsmFeatureKind.PISTE }
        assertEquals("3", slope.ref)
        assertEquals("Franco Berthod", slope.name)
        assertEquals("advanced", slope.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, slope.status)
    }

    @Test
    fun `parses Pila desktop HTML lifts and slopes while ignoring duplicate mobile table`() {
        val pilaHtml = """
            <table class="cdh-lift-table table cdh-table-desktop cdh-table-styled">
              <thead><tr><th>Lift</th><th>Status</th><th>Type</th></tr></thead>
              <tbody>
                <tr>
                  <td><div> 1 - Aosta - Pila </div></td>
                  <td><span class="svg16 svg--checkmark--circle"></span> Open</td>
                  <td>gondola</td>
                </tr>
                <tr>
                  <td><div> 2 - Pila - Gorraz </div></td>
                  <td><span class="svg16 svg--close--circle"></span> Closed</td>
                  <td>chairlift</td>
                </tr>
              </tbody>
            </table>
            <table class="cdh-lift-table table cdh-table-mobile">
              <tbody><tr><th>Lift: 1 - Aosta - Pila</th></tr></tbody>
            </table>
            <table class="table cdh-table-desktop">
              <thead><tr><th>Slope</th><th>N°</th><th>Status</th></tr></thead>
              <tbody>
                <tr>
                  <td>Chamolé</td>
                  <td><span class="cdh-slope-difficult cdh-slope-difficult-red"> 1</span></td>
                  <td><span class="svg16 svg--checkmark--circle"></span> Open</td>
                </tr>
                <tr>
                  <td>Leissé</td>
                  <td><span class="cdh-slope-difficult cdh-slope-difficult-blue"> 9</span></td>
                  <td><span class="svg16 svg--close--circle"></span> Closed</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val snapshot = ItalianNativeResortStatusParser.parseResort(
            key = ItalianNativeResortKey.PILA,
            payloads = listOf(pilaHtml),
            fetchedAtEpochMs = fixedNowMs
        ).getOrThrow()

        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)

        val chamole = snapshot.facilities.first { it.name == "Chamolé" }
        assertEquals("1", chamole.ref)
        assertEquals("intermediate", chamole.difficultyTag)
        assertEquals(OperationalStatus.OPEN, chamole.status)

        val leisse = snapshot.facilities.first { it.name == "Leissé" }
        assertEquals("9", leisse.ref)
        assertEquals("easy", leisse.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, leisse.status)
    }

    @Test
    fun `returns failure on empty or malformed payloads without fabricating facilities`() {
        for (key in ItalianNativeResortKey.entries) {
            assertTrue(
                ItalianNativeResortStatusParser.parseResort(key, emptyList(), fixedNowMs).isFailure,
                "Expected failure on empty list for ${key.name}"
            )
            assertTrue(
                ItalianNativeResortStatusParser.parseResort(key, listOf("   ", "<html>no data</html>"), fixedNowMs).isFailure,
                "Expected failure on unparseable payload for ${key.name}"
            )
        }
    }

    private fun jsonEscape(value: String): String =
        buildString(value.length + 16) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
            append('"')
        }
}
