package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PolishNativeResortStatusParserTest {

    private val fixedNowMs = 1_765_780_000_000L

    @Test
    fun `catalog covers all 19 Polish native resorts and all 10 feed formats`() {
        val keys = PolishNativeResortKey.entries
        assertEquals(19, keys.size)
        assertEquals(19, keys.map { it.slug }.distinct().size)
        assertEquals(PolishNativeFeedFormat.entries.toSet(), keys.map { it.format }.toSet())

        for (key in keys) {
            assertTrue(key.primaryUrl.startsWith("https://"), "Expected HTTPS primaryUrl for ${key.name}")
            key.secondaryUrl?.let { sec ->
                assertTrue(sec.startsWith("https://"), "Expected HTTPS secondaryUrl for ${key.name}")
            }
        }
    }

    @Test
    fun `parses TATRY_SUPER_SKI_JSON lifts runs difficulty snow depth and elevations`() {
        val json = """
            {
              "skiStationName": "Kotelnica Białczańska",
              "skiStationOpen": true,
              "lifts": [
                {
                  "id": "l1",
                  "name": "I - Kotelnica Express",
                  "status": "OPEN",
                  "liftType": "CHAIRLIFT",
                  "length": 1350,
                  "openHours": { "from": "09:00", "to": "22:00" },
                  "operatorStations": [
                    { "heightValue": 680 },
                    { "heightValue": 910 }
                  ]
                },
                {
                  "id": "l2",
                  "name": "II - Pasieka Express",
                  "status": "TEMPORARILY_CLOSED",
                  "liftType": "CHAIRLIFT",
                  "length": 1090
                },
                {
                  "id": "l3",
                  "name": "III - Remiaszów",
                  "status": "CLOSED",
                  "liftType": "CHAIRLIFT",
                  "length": 900
                }
              ],
              "runs": [
                {
                  "id": "r1",
                  "name": "1 - Trasa Bania",
                  "state": "OPEN",
                  "category": "GREEN",
                  "snowCoverThickness": 65,
                  "length": 350,
                  "artificialLight": true
                },
                {
                  "id": "r2",
                  "name": "4 - Trasa Kotelnica",
                  "state": "OPEN",
                  "category": "BLUE",
                  "snowCoverThickness": 80,
                  "length": 1430,
                  "artificialLight": true
                },
                {
                  "id": "r3",
                  "name": "6 - Trasa FIS",
                  "state": "IN_PREPARATION",
                  "category": "RED",
                  "snowCoverThickness": 50,
                  "length": 900,
                  "artificialLight": false
                },
                {
                  "id": "r4",
                  "name": "6a - Czarna",
                  "state": "CLOSED",
                  "category": "BLACK",
                  "snowCoverThickness": 40,
                  "length": 820,
                  "artificialLight": false
                }
              ],
              "weather": {
                "temperature": -3.5,
                "minSnowCoverThickness": 45,
                "maxSnowCoverThickness": 95
              }
            }
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.KOTELNICA_BIALCZANSKA,
            primaryBody = json,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals("Białka Tatrzańska – Kotelnica", snapshot.resortName)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(3, snapshot.totalLiftsCount)
        assertEquals(2, snapshot.openPistesCount)
        assertEquals(4, snapshot.totalPistesCount)
        assertEquals(0.45f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.95f, snapshot.maxSnowDepthMeters!!, 0.001f)

        val kotelnicaLift = snapshot.facilities.first { it.name == "Kotelnica Express" }
        assertEquals(OsmFeatureKind.AERIALWAY, kotelnicaLift.kind)
        assertEquals(OperationalStatus.OPEN, kotelnicaLift.status)
        assertEquals(1350, kotelnicaLift.lengthMeters)
        assertEquals(680, kotelnicaLift.baseElevationMeters)
        assertEquals(910, kotelnicaLift.topElevationMeters)

        val tempClosed = snapshot.facilities.first { it.name == "Pasieka Express" }
        assertEquals(OperationalStatus.CLOSED, tempClosed.status)
        assertNotNull(tempClosed.reasonMessage)

        val greenRun = snapshot.facilities.first { it.name == "Trasa Bania" }
        assertEquals("novice", greenRun.difficultyTag)
        assertEquals(0.65f, greenRun.snowDepthMeters!!, 0.001f)

        val blueRun = snapshot.facilities.first { it.name == "Trasa Kotelnica" }
        assertEquals("easy", blueRun.difficultyTag)

        val redRun = snapshot.facilities.first { it.name == "Trasa FIS" }
        assertEquals(OperationalStatus.SCHEDULED, redRun.status)
        assertEquals("intermediate", redRun.difficultyTag)

        val blackRun = snapshot.facilities.first { it.name == "Czarna" }
        assertEquals(OperationalStatus.CLOSED, blackRun.status)
        assertEquals("advanced", blackRun.difficultyTag)
    }

    @Test
    fun `parses PKL_HTML combined table for Kasprowy Wierch`() {
        val html = """
            <html><body>
              <h2>Koleje i trasy</h2>
              <table>
                <thead><tr><th>Nazwa</th><th>Status</th><th>Poziom</th><th>Śnieg</th><th>Długość</th></tr></thead>
                <tbody>
                  <tr>
                    <td>Kolej krzesełkowa Gąsienicowa <small>Czynna 08:30-15:30</small></td>
                    <td><span class="icon icon-confirm"></span>Czynna</td>
                    <td>-</td>
                    <td>-</td>
                    <td>1180 m</td>
                  </tr>
                  <tr>
                    <td>Kolej krzesełkowa Goryczkowa</td>
                    <td><span class="icon icon-decrease"></span>Nieczynna</td>
                    <td>-</td>
                    <td>-</td>
                    <td>1624 m</td>
                  </tr>
                  <tr>
                    <td>Trasa Gąsienicowa</td>
                    <td><span class="icon icon-confirm"></span>Czynna</td>
                    <td><span class="poziom poziom-trudny">Trudna</span></td>
                    <td>30-60cm</td>
                    <td>1200 m</td>
                  </tr>
                  <tr>
                    <td>Nartostrada Gąsienicowa</td>
                    <td><span class="icon icon-decrease"></span>Nieczynna</td>
                    <td><span class="poziom poziom-sredni">Średnia</span></td>
                    <td>20-40cm</td>
                    <td>8,5 km</td>
                  </tr>
                </tbody>
              </table>
            </body></html>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.KASPROWY_WIERCH,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)
        assertEquals(0.20f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.60f, snapshot.maxSnowDepthMeters!!, 0.001f)

        val trasaGas = snapshot.facilities.first { it.name == "Trasa Gąsienicowa" }
        assertEquals(OsmFeatureKind.PISTE, trasaGas.kind)
        assertEquals(OperationalStatus.OPEN, trasaGas.status)
        assertEquals("advanced", trasaGas.difficultyTag)
        assertEquals(1200, trasaGas.lengthMeters)

        val nartostrada = snapshot.facilities.first { it.name == "Nartostrada Gąsienicowa" }
        assertEquals("intermediate", nartostrada.difficultyTag)
        assertEquals(8500, nartostrada.lengthMeters)
    }

    @Test
    fun `parses PKL_HTML split lifts and slopes pages for Jaworzyna Krynicka`() {
        val liftsHtml = """
            <table>
              <tr><td>Kolej gondolowa</td><td><span class="icon icon-confirm"></span>Czynna</td></tr>
              <tr><td>Kolej nr 2</td><td><span class="icon icon-decrease"></span>Nieczynna</td></tr>
            </table>
        """.trimIndent()
        val slopesHtml = """
            <table>
              <tr>
                <td>Trasa 1</td>
                <td><span class="icon icon-confirm"></span>Czynna</td>
                <td><span class="poziom poziom-sredni"></span></td>
                <td>40-70cm</td>
              </tr>
              <tr>
                <td>Trasa 3</td>
                <td><span class="icon icon-confirm"></span>Czynna</td>
                <td><span class="poziom poziom-latwy"></span></td>
                <td>50cm</td>
              </tr>
            </table>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.JAWORZYNA_KRYNICKA,
            primaryBody = liftsHtml,
            secondaryBody = slopesHtml,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(2, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)
        assertEquals(0.40f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.70f, snapshot.maxSnowDepthMeters!!, 0.001f)
        assertEquals("easy", snapshot.facilities.first { it.name == "Trasa 3" }.difficultyTag)
    }

    @Test
    fun `parses ZIELENIEC_HTML ignoring w-condition-invisible badges and extracting snow range`() {
        val html = """
            <div class="snow-box">
              <div>Pokrywa śnieżna, cm</div>
              <div>55 - 90</div>
            </div>
            <div role="listitem" class="w-dyn-item">
              <h3>W3 Gryglówka</h3>
              <div class="lift-status is-open">Czynny</div>
              <div class="lift-status is-closed w-condition-invisible">Nieczynny</div>
            </div>
            <div role="listitem" class="w-dyn-item">
              <h3>N1 Nartorama Skyway</h3>
              <div class="lift-status is-open w-condition-invisible">Czynny</div>
              <div class="lift-status is-closed">Nieczynny</div>
            </div>
            <div role="listitem" class="w-dyn-item">
              <h3>Trasa 22 – Mieszko</h3>
              <div class="tag green">OTWARTA</div>
              <div class="tag red w-condition-invisible">ZAMKNIĘTA</div>
              <span class="diff">niebieska</span>
              <span>750 m</span>
            </div>
            <div role="listitem" class="w-dyn-item">
              <h3>Trasa 5 – Czarna</h3>
              <div class="tag green w-condition-invisible">OTWARTA</div>
              <div class="tag red">ZAMKNIĘTA</div>
              <span class="diff">czerwona</span>
            </div>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.ZIELENIEC,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)
        assertEquals(0.55f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.90f, snapshot.maxSnowDepthMeters!!, 0.001f)

        val mieszko = snapshot.facilities.first { it.name.contains("Mieszko") }
        assertEquals(OsmFeatureKind.PISTE, mieszko.kind)
        assertEquals(OperationalStatus.OPEN, mieszko.status)
        assertEquals("easy", mieszko.difficultyTag)
        assertEquals(750, mieszko.lengthMeters)
    }

    @Test
    fun `parses CZARNA_GORA_HTML four SSR tables with markers and row classes`() {
        val html = """
            <table>
              <thead><tr><th>Nazwa</th><th>Status</th><th>Godziny</th><th>Pokrywa śnieżna (cm)</th><th>Długość</th></tr></thead>
              <tbody>
                <tr class="skiingAlertRowOpen">
                  <td><span class="skiingAlertMarker_lift"></span>Luxtorpeda</td>
                  <td>Czynna</td><td>09:00-16:00</td><td>-</td><td>1370 m</td>
                </tr>
                <tr class="skiingAlertRowClosed">
                  <td><span class="skiingAlertMarker_lift"></span>Żmija</td>
                  <td>Nieczynna</td><td>-</td><td>-</td><td>1060 m</td>
                </tr>
              </tbody>
            </table>
            <table>
              <thead><tr><th>Nazwa</th><th>Status</th><th>Godziny</th><th>Pokrywa śnieżna (cm)</th><th>Długość</th></tr></thead>
              <tbody>
                <tr class="skiingAlertRowOpen">
                  <td><span class="skiingAlertMarker_advanced"></span>A – Czarna</td>
                  <td>Czynna</td><td>09:00-16:00</td><td>60-90</td><td>1600 m</td>
                </tr>
                <tr class="skiingAlertRowClosed">
                  <td><span class="skiingAlertMarker_intermediate"></span>B – Fis</td>
                  <td>Zamknięta</td><td>-</td><td>40</td><td>1680 m</td>
                </tr>
              </tbody>
            </table>
            <table>
              <tbody>
                <tr class="skiingAlertRowOpen">
                  <td><span class="skiingAlertMarker_beginner"></span>Polana Bartusiowa</td>
                  <td>Czynna</td><td>09:00-16:00</td><td>50</td><td>350 m</td>
                </tr>
              </tbody>
            </table>
            <table>
              <tbody>
                <tr class="skiingAlertRowOpen">
                  <td><span class="skiingAlertMarker_lift"></span>Taśma Kubuś</td>
                  <td>Czynny</td><td>09:00-16:00</td><td>-</td><td>120 m</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.CZARNA_GORA,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(2, snapshot.openLiftsCount)
        assertEquals(3, snapshot.totalLiftsCount)
        assertEquals(2, snapshot.openPistesCount)
        assertEquals(3, snapshot.totalPistesCount)
        assertEquals(0.40f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.90f, snapshot.maxSnowDepthMeters!!, 0.001f)

        assertEquals("advanced", snapshot.facilities.first { it.name == "Czarna" }.difficultyTag)
        assertEquals("intermediate", snapshot.facilities.first { it.name == "Fis" }.difficultyTag)
        assertEquals("easy", snapshot.facilities.first { it.name == "Polana Bartusiowa" }.difficultyTag)
    }

    @Test
    fun `parses KARPACZ_KOPA_HTML lifts and slopes tables`() {
        val html = """
            <h3>Wyciągi</h3>
            <table>
              <tr><td>Zbyszek</td><td><div class="czynny">Czynny</div></td><td>2229 m</td></tr>
              <tr><td>Liczykrupa</td><td><div class="nieczynny">Nieczynny</div></td><td>924 m</td></tr>
            </table>
            <h3>Trasy narciarskie</h3>
            <table>
              <tr><td>Euro</td><td><div class="czynny">Otwarta</div></td><td>Łatwa</td><td>705 m</td></tr>
              <tr><td>Liczyrzepa</td><td><div class="nieczynny">Zamknięta</div></td><td>Trudna</td><td>1030 m</td></tr>
            </table>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.KARPACZ_KOPA,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)
        assertEquals("easy", snapshot.facilities.first { it.name == "Euro" }.difficultyTag)
        assertEquals("advanced", snapshot.facilities.first { it.name == "Liczyrzepa" }.difficultyTag)
    }

    @Test
    fun `parses SZRENICA_HTML Elementor h2 facility blocks`() {
        val html = """
            <section>
              <h2>Kolej Karkonosz Express</h2>
              <p>Status: Czynna</p>
              <h2>Wyciąg Świąteczny Kamień</h2>
              <p>Status: Nieczynny</p>
              <h2>Puchatek</h2>
              <p>TRASA ŁATWA</p>
              <p>Czynna · 1470 m · 50 cm</p>
              <h2>Lolobrygida</h2>
              <p>TRASA TRUDNA</p>
              <p>Czynna · 4400 m</p>
              <h2>Ściana FIS</h2>
              <p>TRASA BARDZO TRUDNA</p>
              <p>Nieczynna · 2000 m</p>
            </section>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.SZRENICA,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(2, snapshot.openPistesCount)
        assertEquals(3, snapshot.totalPistesCount)
        assertEquals(0.50f, snapshot.maxSnowDepthMeters!!, 0.001f)

        assertEquals("easy", snapshot.facilities.first { it.name == "Puchatek" }.difficultyTag)
        assertEquals("intermediate", snapshot.facilities.first { it.name == "Lolobrygida" }.difficultyTag)
        assertEquals("advanced", snapshot.facilities.first { it.name == "Ściana FIS" }.difficultyTag)
    }

    @Test
    fun `parses SWIERADOW_SKISUN_HTML status-stacji items`() {
        val html = """
            <div class="status-stacji">
              <div class="czynna"><p><span class="dot"></span> Kolej gondolowa 09:00-16:00</p></div>
              <div class="czynna"><p><span class="dot"></span> Trasa narciarska główna 09:00-16:00</p></div>
              <div class="nieczynna"><p><span class="dot"></span> Wyciąg orczykowy</p></div>
            </div>
            <p>Pokrywa śnieżna: 45-70 cm</p>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.SWIERADOW_SKISUN,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(1, snapshot.totalPistesCount)
        assertEquals(0.45f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.70f, snapshot.maxSnowDepthMeters!!, 0.001f)
        assertTrue(snapshot.facilities.any { it.name == "Kolej gondolowa" && it.status == OperationalStatus.OPEN })
    }

    @Test
    fun `parses WISLA_SOSZOW_HTML lifts and slopes tables`() {
        val html = """
            <h2>Wyciągi</h2>
            <table>
              <tr><td>Kolej linowa Soszów</td><td><div class="czynny">Czynny</div></td></tr>
              <tr><td>Wyciąg H2</td><td><div class="nieczynny">Nieczynny</div></td></tr>
            </table>
            <h2>Trasy</h2>
            <table>
              <tr><td>Trasa 1 niebieska</td><td><div class="czynny">Czynna</div></td><td>60 cm</td></tr>
              <tr><td>Trasa 2 czerwona</td><td><div class="czynny">Czynna</div></td><td>50 cm</td></tr>
              <tr><td>Trasa 5 czarna</td><td><div class="nieczynny">Nieczynna</div></td><td>30 cm</td></tr>
            </table>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.WISLA_SOSZOW,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(1, snapshot.openLiftsCount)
        assertEquals(2, snapshot.totalLiftsCount)
        assertEquals(2, snapshot.openPistesCount)
        assertEquals(3, snapshot.totalPistesCount)
        assertEquals(0.30f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.60f, snapshot.maxSnowDepthMeters!!, 0.001f)
    }

    @Test
    fun `parses WISLANSKI_SKIPASS_HTML summary row matching stationQuery`() {
        val html = """
            <table>
              <thead>
                <tr><th>Stacja</th><th>Wyciągi</th><th>Trasy</th><th>Śnieg</th></tr>
              </thead>
              <tbody>
                <tr><td>Cieńków</td><td>2/5</td><td>3/6</td><td>40 cm</td></tr>
                <tr><td>Wisła – Nowa Osada</td><td>3/4</td><td>4/6</td><td>45-70 cm</td></tr>
                <tr><td>Złoty Groń</td><td>2/2</td><td>3/3</td><td>60 cm</td></tr>
              </tbody>
            </table>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.WISLA_NOWA_OSADA,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(3, snapshot.openLiftsCount)
        assertEquals(4, snapshot.totalLiftsCount)
        assertEquals(4, snapshot.openPistesCount)
        assertEquals(6, snapshot.totalPistesCount)
        assertEquals(0.45f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.70f, snapshot.maxSnowDepthMeters!!, 0.001f)
    }

    @Test
    fun `parses PILSKO_HTML slopes and lifts tables with gif status icons`() {
        val html = """
            <table>
              <tr><td>Trasa nr 1</td><td>Czerwona</td><td><img src="/img/czynny.gif" alt="Czynna" /></td><td>70 cm</td></tr>
              <tr><td>Trasa nr 5</td><td>Niebieska</td><td><img src="/img/nieczynny.gif" alt="Nieczynna" /></td><td>40 cm</td></tr>
            </table>
            <table>
              <tr><td>Kolej Baba</td><td><img src="/img/czynny.gif" /></td></tr>
              <tr><td>Wyciąg II Solisko</td><td><img src="/img/czynny.gif" /></td></tr>
              <tr><td>Wyciąg V Kopiec</td><td><img src="/img/nieczynny.gif" /></td></tr>
            </table>
        """.trimIndent()

        val snapshot = PolishNativeResortStatusParser.parse(
            key = PolishNativeResortKey.PILSKO,
            primaryBody = html,
            fetchedAtEpochMs = fixedNowMs
        )

        assertTrue(snapshot.isLiveOperatorFeed)
        assertEquals(2, snapshot.openLiftsCount)
        assertEquals(3, snapshot.totalLiftsCount)
        assertEquals(1, snapshot.openPistesCount)
        assertEquals(2, snapshot.totalPistesCount)
        assertEquals(0.40f, snapshot.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.70f, snapshot.maxSnowDepthMeters!!, 0.001f)
        assertEquals("intermediate", snapshot.facilities.first { it.name == "Trasa nr 1" }.difficultyTag)
        assertEquals("easy", snapshot.facilities.first { it.name == "Trasa nr 5" }.difficultyTag)
    }

    @Test
    fun `decodes Polish HTML entities and normalizes Polish diacritics including ł`() {
        val decoded = PolishNativeResortStatusParser.decodeHtmlEntities(
            "G&aogon;sienicowa &amp; Ma&#322;a &#x15A;nie&#380;ka &oacute;w &cacute;&eogon;&nacute;&zacute;"
        )
        assertEquals("Gąsienicowa & Mała Śnieżka ów ćęńź", decoded)
        assertEquals("mala sniezka gasienicowa dlugosc", PolishNativeResortStatusParser.normalizeText("Mała Śnieżka Gąsienicowa Długość"))
    }

    @Test
    fun `returns safe non-live fallback on empty or malformed payloads across all formats`() {
        val sampleKeyPerFormat = PolishNativeFeedFormat.entries.map { fmt ->
            PolishNativeResortKey.entries.first { it.format == fmt }
        }
        for (key in sampleKeyPerFormat) {
            val emptySnap = PolishNativeResortStatusParser.parse(key, "", null, fixedNowMs)
            assertFalse(emptySnap.isLiveOperatorFeed, "Expected non-live snapshot on empty input for ${key.name}")
            assertEquals(0, emptySnap.totalLiftsCount)
            assertEquals(0, emptySnap.totalPistesCount)
            assertNull(emptySnap.maxSnowDepthMeters)

            val brokenSnap = PolishNativeResortStatusParser.parse(key, "<<<not valid {json or html", null, fixedNowMs)
            assertFalse(brokenSnap.isLiveOperatorFeed, "Expected non-live snapshot on malformed input for ${key.name}")
            assertTrue(PolishNativeResortStatusParser.parseResort(key, "", null, fixedNowMs).isFailure)
        }
    }
}
