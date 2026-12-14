package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GermanHtmlResortStatusParserTest {

    @Test
    fun `parses Winklmoosalm-Steinplatte 4 Tailwind tables with umlauts eszett refs and difficulty`() {
        val html = """
            <table>
              <thead><tr><th>Winklmoosalm</th><th>Typ</th><th>Status</th></tr></thead>
              <tbody>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> Gondelbahn Winklmoosalm </td>
                  <td class="text-center"><p>Gondelbahn</p><p class="text-gray-500 text-xs">8 Personen</p></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-red-400"></div></td>
                </tr>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> Ro&szlig;almbahn </td>
                  <td class="text-center"><p>Sesselbahn</p><p class="text-gray-500 text-xs">4 Personen</p></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-amber-400"></div></td>
                </tr>
              </tbody>
            </table>
            <table>
              <thead><tr><th><img src="/images/logo_steinplatte.png"></th><th>Typ</th><th>Status</th></tr></thead>
              <tbody>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> Gondelbahn Steinplatte </td>
                  <td class="text-center"><p>Gondelbahn</p><p class="text-gray-500 text-xs">15 Personen</p></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-emerald-400"></div></td>
                </tr>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> M&ouml;sernbahn </td>
                  <td class="text-center"><p>Sesselbahn</p><p class="text-gray-500 text-xs">4 Personen</p></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-emerald-400"></div></td>
                </tr>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> B&auml;reckbahn </td>
                  <td class="text-center"><p>Sesselbahn</p><p class="text-gray-500 text-xs">6 Personen</p></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-red-400"></div></td>
                </tr>
              </tbody>
            </table>
            <table>
              <thead><tr><th>Winklmoosalm</th><th>Typ</th><th>Status</th></tr></thead>
              <tbody>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> Roßalm </td>
                  <td class="text-center"><span class="text-white px-2 rounded-full bg-blue-400">leicht</span></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-red-400"></div></td>
                </tr>
              </tbody>
            </table>
            <table>
              <thead><tr><th><img src="/images/logo_steinplatte.png"></th><th>Typ</th><th>Status</th></tr></thead>
              <tbody>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> Kammerk&ouml;r-Abfahrt (#3) </td>
                  <td class="text-center"><span class="text-white px-2 rounded-full bg-red-400">mittel</span></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-emerald-400"></div></td>
                </tr>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> Kammerkör-Abfahrt (#4) </td>
                  <td class="text-center"><span class="text-white px-2 rounded-full bg-blue-400">leicht</span></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-emerald-400"></div></td>
                </tr>
                <tr class="text-gray-800">
                  <td class="px-4 py-4"> Nordhang </td>
                  <td class="text-center"><span class="text-white px-2 rounded-full bg-gray-800">schwer</span></td>
                  <td class="text-center"><div class="mx-auto rounded-full h-4 w-4 bg-red-400"></div></td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val snap = GermanHtmlResortStatusParser.parseResort(
            key = GermanHtmlResortKey.WINKLMOOSALM,
            statusHtml = html,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Winklmoosalm – Steinplatte", snap.resortName)
        assertEquals(5, snap.totalLiftsCount)
        assertEquals(2, snap.openLiftsCount)
        assertEquals(1, snap.scheduledCount)
        assertEquals(4, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)

        val rossalmbahn = snap.facilities.first { it.kind == OsmFeatureKind.AERIALWAY && it.name == "Roßalmbahn" }
        assertEquals(OperationalStatus.SCHEDULED, rossalmbahn.status)

        val moesern = snap.facilities.first { it.name == "Mösernbahn" }
        assertEquals(OperationalStatus.OPEN, moesern.status)

        val baereck = snap.facilities.first { it.name == "Bäreckbahn" }
        assertEquals(OperationalStatus.CLOSED, baereck.status)

        val kammerkoer3 = snap.facilities.first { it.ref == "3" }
        assertEquals("Kammerkör-Abfahrt (#3)", kammerkoer3.name)
        assertEquals("intermediate", kammerkoer3.difficultyTag)
        assertEquals(OperationalStatus.OPEN, kammerkoer3.status)

        val kammerkoer4 = snap.facilities.first { it.ref == "4" }
        assertEquals("easy", kammerkoer4.difficultyTag)

        val nordhang = snap.facilities.first { it.name == "Nordhang" }
        assertEquals("advanced", nordhang.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, nordhang.status)
    }

    @Test
    fun `parses Oberjoch lifts and skiruns stripping soft hyphens and skipping huts box`() {
        val html = """
            <div class="status status-box lifts bg-white-border">
              <h3>Bahnen</h3>
              <ul class="lifts">
                <li class="lift"> <span class="status-icon open" title="geöffnet">&nbsp;</span> Iseler&shy;bahn </li>
                <li class="lift"> <span class="status-icon open" title="ge&ouml;ffnet">&nbsp;</span> Wiedhag&shy;bahn </li>
                <li class="lift"> <span class="status-icon closed" title="geschlossen">&nbsp;</span> Grenzwies&shy;bahn </li>
                <li class="lift"> <span class="status-icon closed" title="geschlossen">&nbsp;</span> Idealhang&shy;lift </li>
                <li class="lift"> <span class="status-icon closed" title="geschlossen">&nbsp;</span> Schwanden&shy;bahn </li>
              </ul>
            </div>
            <div class="status status-box skiruns bg-white-border ">
              <h3>Pisten</h3>
              <ul class="skiruns">
                <li class="skirun"> <span class="status-icon open" title="geöffnet">&nbsp;</span> <a href="/pisten/"> Grenzwiesen </a> </li>
                <li class="skirun"> <span class="status-icon closed" title="geschlossen">&nbsp;</span> <a href="/pisten/"> K&uuml;hgund Ost </a> </li>
                <li class="skirun"> <span class="status-icon open" title="geöffnet">&nbsp;</span> <a href="/pisten/"> Wiedhag Osthang </a> </li>
              </ul>
            </div>
            <div class="status status-box huts bg-white-border ">
              <h3>Gastronomie</h3>
              <ul class="huts">
                <li class="hut"> <span class="status-icon open" title="geöffnet">&nbsp;</span> <a href="/gastro/"> Moorhütte </a> </li>
                <li class="hut"> <span class="status-icon closed" title="geschlossen">&nbsp;</span> <a href="/gastro/"> Wiedhagalpe </a> </li>
              </ul>
            </div>
        """.trimIndent()

        val snap = GermanHtmlResortStatusParser.parseResort(
            key = GermanHtmlResortKey.OBERJOCH,
            statusHtml = html,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Oberjoch – Bad Hindelang", snap.resortName)
        assertEquals(5, snap.totalLiftsCount)
        assertEquals(2, snap.openLiftsCount)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)
        assertTrue(snap.facilities.none { it.name.contains("Moorhütte") || it.name.contains("Wiedhagalpe") })

        val iseler = snap.facilities.first { it.name == "Iselerbahn" }
        assertEquals(OsmFeatureKind.AERIALWAY, iseler.kind)
        assertEquals(OperationalStatus.OPEN, iseler.status)

        val kuehgund = snap.facilities.first { it.name == "Kühgund Ost" }
        assertEquals(OsmFeatureKind.PISTE, kuehgund.kind)
        assertEquals(OperationalStatus.CLOSED, kuehgund.status)
    }

    @Test
    fun `parses Willingen unclosed tr and td rows snow depth floodlight and skips toboggan and summer tables`() {
        val html = """
            <table>
              <tr>
                <th>Nr.</th><th>Lift-<br>typ</th><th>Liftanlagen</th><th>Lift-<br>status</th>
                <th>Heute<br>Flutlicht</th><th>Schnee-<br />höhe</th><th>Schneeart</th><th>Info</th><th>Pisten-<br>typ</th>
              </tr>
              <tr>
                <td class="text-center"><strong>A</strong></td>
                <td><div data-tooltip="Schlepplift"><img src="/pic-schlepplift.png" /></div></td>
                <td>Oberer Wilddieblift<a href="/cam.jpg"><img alt="Webcam" src="/webcam.png"></a></td>
                <td><div data-tooltip="Anlage in Betrieb"><img alt="Anlage in Betrieb" src="/button-r-gruen.png" /></div></td>
                <td><div data-tooltip="Heute Flutlicht-Skifahren"><img alt="Flutlicht" src="/button-f-gruen.png" /></div></td>
                <td>55 cm</td>
                <td>Kunst-/Naturschnee</td>
                <td></td>
                <td><div data-tooltip="Rote Piste (Mittlerer Schwierigkeitsgrad)"><img src="/pic-ski-r.png" alt="Rot" /></div>
              <tr>
                <td class="text-center"><strong>C</strong></td>
                <td><div data-tooltip="Förderband"><img src="/pic-foerderband.png" /></div></td>
                <td>Förderband Dorfwiese 1</td>
                <td><div data-tooltip="Anlage in Betrieb"><img alt="Anlage in Betrieb" src="/button-r-gruen.png" /></div></td>
                <td><div data-tooltip="Heute kein Flutlicht-Skifahren"><img alt="kein Flutlicht" src="/button-f-rot.png" /></div></td>
                <td>40 cm</td>
                <td>Kunst-/Naturschnee</td>
                <td><a class="infobox"><div class="infobox-content">Gute Pistenbedingungen.</div></a></td>
                <td><div data-tooltip="Blaue Piste (Leichter Schwierigkeitsgrad)"><img src="/pic-ski-b.png" alt="Blau" /></div>
              <tr>
                <td class="text-center"><strong>G</strong></td>
                <td><div data-tooltip="8er Kabinen-Seilbahn"></div></td>
                <td>Ettelsberg Seilbahn (Skibetrieb)</td>
                <td><div data-tooltip="Nicht in Betrieb"><img alt="Nicht in Betrieb" src="/button-r-rot.png" /></div></td>
                <td><div data-tooltip="Heute kein Flutlicht-Skifahren"><img src="/button-f-rot.png" /></div></td>
                <td>0 cm</td>
                <td>kein Schnee</td>
                <td></td>
                <td><div data-tooltip="Rote Piste (Mittlerer Schwierigkeitsgrad)"><img src="/pic-ski-r.png" alt="Rot" /></div>
              <tr>
                <td class="text-center"><strong>K1</strong></td>
                <td><div data-tooltip="Schlepplift"></div></td>
                <td>Kinderland Dorfwiese</td>
                <td><div data-tooltip="Nicht in Betrieb"><img alt="Nicht in Betrieb" src="/button-r-rot.png" /></div></td>
                <td><div data-tooltip="Kein Flutlicht-Skifahren möglich"></div></td>
                <td>0 cm</td>
                <td>Kunstskipiste</td>
                <td></td>
                <td><div data-tooltip="Kinderland"></div>
              <tr>
                <td class="text-center"><strong>R1</strong></td>
                <td><div data-tooltip="Förderband"></div></td>
                <td>Rodelpiste Dorfwiese</td>
                <td><div data-tooltip="Nicht in Betrieb"><img alt="Nicht in Betrieb" src="/button-r-rot.png" /></div></td>
                <td><div data-tooltip="Heute kein Flutlicht-Skifahren und Rodeln"></div></td>
                <td>40 cm</td>
                <td>Kunst-/Naturschnee</td>
                <td></td>
                <td><div data-tooltip="Rodelbahn"></div>
              <tr><td colspan="9">&nbsp;</td></tr>
              <tr><th>Nr.</th><th>Lift-typ</th><th>Liftanlagen in Usseln</th><th>Lift-status</th><th>Heute Flutlicht</th><th>Schneehöhe</th><th>Schneeart</th><th>Info</th><th>Pisten-typ</th></tr>
              <tr>
                <td class="text-center"><strong>U1</strong></td>
                <td><div data-tooltip="Schlepplift"></div></td>
                <td>Skilift Kahler Pön</td>
                <td><div data-tooltip="Nicht in Betrieb"><img alt="Nicht in Betrieb" src="/button-r-rot.png" /></div></td>
                <td><div data-tooltip="Kein Flutlicht-Skifahren möglich"></div></td>
                <td>0 cm</td>
                <td>kein Schnee</td>
                <td></td>
                <td><div data-tooltip="Blaue Piste (Leichter Schwierigkeitsgrad)"></div>
              </tr>
            </table>
            <table>
              <tr><th>Nr.</th><th>Typ</th><th>Sommerbahnen im Winterbetrieb</th><th>Betriebsstatus</th><th>Info</th></tr>
              <tr>
                <td><strong>G</strong></td>
                <td><div data-tooltip="8er Kabinen-Seilbahn"></div></td>
                <td>Ettelsberg Seilbahn</td>
                <td><div data-tooltip="Anlage in Betrieb"><img src="/button-r-gruen.png" /></div></td>
                <td>Fußgängerbetrieb</td>
              </tr>
              <tr>
                <td><strong>M</strong></td>
                <td><div data-tooltip="Sommer-Rodelbahn"></div></td>
                <td>Alpine Coaster Ritz Racer</td>
                <td><div data-tooltip="Nicht in Betrieb"></div></td>
                <td></td>
              </tr>
            </table>
        """.trimIndent()

        val snap = GermanHtmlResortStatusParser.parseResort(
            key = GermanHtmlResortKey.WILLINGEN,
            statusHtml = html,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Willingen (Sauerland)", snap.resortName)
        assertEquals(5, snap.totalLiftsCount) // A, C, G, K1, U1 (R1 Rodelbahn & Table 1 Sommerbahnen skipped)
        assertEquals(2, snap.openLiftsCount)
        assertEquals(0.40f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.55f, snap.maxSnowDepthMeters!!, 0.001f)

        val liftA = snap.facilities.first { it.ref == "A" }
        assertEquals("Oberer Wilddieblift", liftA.name)
        assertEquals(OperationalStatus.OPEN, liftA.status)
        assertEquals(0.55f, liftA.snowDepthMeters!!, 0.001f)
        assertEquals("intermediate", liftA.difficultyTag)
        assertEquals("Heute Flutlicht-Skifahren", liftA.reasonMessage)

        val liftC = snap.facilities.first { it.ref == "C" }
        assertEquals(OperationalStatus.OPEN, liftC.status)
        assertEquals(0.40f, liftC.snowDepthMeters!!, 0.001f)
        assertEquals("easy", liftC.difficultyTag)
        assertEquals("Gute Pistenbedingungen.", liftC.reasonMessage)

        val liftG = snap.facilities.first { it.ref == "G" }
        assertEquals(OperationalStatus.CLOSED, liftG.status) // Ski operation closed, not overwritten by summer table!
        assertNull(liftG.snowDepthMeters) // 0 cm -> null

        val liftK1 = snap.facilities.first { it.ref == "K1" }
        assertEquals("novice", liftK1.difficultyTag)

        val liftU1 = snap.facilities.first { it.ref == "U1" }
        assertEquals("Skilift Kahler Pön", liftU1.name)
        assertEquals(OperationalStatus.CLOSED, liftU1.status)
    }

    @Test
    fun `parses Wurmberg lifts and slopes with leading refs difficulties and freeride skiroute while skipping summary`() {
        val html = """
            <table>
              <tr><th></th><th>Anzahl</th><th>davon geöffnet</th></tr>
              <tr><td>Lifte</td><td>3</td><td>1</td></tr>
              <tr><td>Pisten</td><td>4</td><td>2</td></tr>
            </table>
            <table>
              <tr><th>Name</th><th>Typ</th><th>Status</th></tr>
              <tr><td>A Wurmbergseilbahn</td><td>EUB (Einseil-Umlauf-Bahn)</td><td><span class="status-badge status-open">✅ geöffnet</span></td></tr>
              <tr><td>B Hexenexpress</td><td>4er Sesselbahn</td><td><span class="status-badge status-closed">⛔ geschlossen</span></td></tr>
              <tr><td>D Zauberteppich</td><td>Förderband</td><td><span class="status-badge status-closed">⛔ geschlossen</span></td></tr>
            </table>
            <table>
              <tr><th>Name</th><th>Typ</th><th>Status</th></tr>
              <tr><td>Panoramaabfahrt</td><td>Piste mittel</td><td><span class="status-badge status-open">✅ geöffnet</span></td></tr>
              <tr><td>Obere große Wurmbergabfahrt</td><td>Piste leicht</td><td><span class="status-badge status-open">✅ teilweise geöffnet</span></td></tr>
              <tr><td>Hexenrittpiste</td><td>Piste schwer</td><td><span class="status-badge status-closed">⛔ geschlossen</span></td></tr>
              <tr><td>Skiroute Hexenritt</td><td>Skiroute (unpräpariert, keine Aussage über Schwierigkeitsgrad)</td><td><span class="status-badge status-closed">⛔ geschlossen</span></td></tr>
            </table>
        """.trimIndent()

        val snap = GermanHtmlResortStatusParser.parseResort(
            key = GermanHtmlResortKey.WURMBERG,
            statusHtml = html,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Wurmberg – Braunlage", snap.resortName)
        assertEquals(3, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(4, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)

        val liftA = snap.facilities.first { it.ref == "A" }
        assertEquals("Wurmbergseilbahn", liftA.name)
        assertEquals(OsmFeatureKind.AERIALWAY, liftA.kind)
        assertEquals(OperationalStatus.OPEN, liftA.status)

        val liftB = snap.facilities.first { it.ref == "B" }
        assertEquals("Hexenexpress", liftB.name)
        assertEquals(OperationalStatus.CLOSED, liftB.status)

        val panorama = snap.facilities.first { it.name == "Panoramaabfahrt" }
        assertEquals("intermediate", panorama.difficultyTag)
        assertEquals(OperationalStatus.OPEN, panorama.status)

        val obere = snap.facilities.first { it.name == "Obere große Wurmbergabfahrt" }
        assertEquals("easy", obere.difficultyTag)
        assertEquals(OperationalStatus.OPEN, obere.status)
        assertNotNull(obere.reasonMessage)

        val hexenritt = snap.facilities.first { it.name == "Hexenrittpiste" }
        assertEquals("advanced", hexenritt.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, hexenritt.status)

        val skiroute = snap.facilities.first { it.name == "Skiroute Hexenritt" }
        assertEquals("freeride", skiroute.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, skiroute.status)
    }

    @Test
    fun `parses Wendelstein railways wind hold revision and SI snow depth while skipping non-lift POIs`() {
        val html = """
            <h2>Betriebsinfo</h2>
            <p>Montag, 14. Dezember 2026, 09:45 Uhr</p>
            <ul>
              <li>
                <span class="listIcon icon-close"></span>
                <div class="informationListText">
                  <h3>Seilbahn</h3>
                  <p>Heute, Montag 14.12. nicht in Betrieb wegen Sturm. Tel.: +49 (0) 8023 782.</p>
                </div>
              </li>
              <li>
                <span class="listIcon icon-close"></span>
                <div class="informationListText">
                  <h3>Zahnradbahn</h3>
                  <p>nicht in Betrieb vom 16.11.2026 bis einschließlich 22.12.2026 wegen Revision.</p>
                </div>
              </li>
              <li>
                <span class="listIcon icon-checkmark"></span>
                <div class="informationListText">
                  <h3>Wendelsteinstüberl</h3>
                  <p>Mittwoch Ruhetag</p>
                </div>
              </li>
              <li>
                <span class="listIcon icon-close"></span>
                <div class="informationListText">
                  <h3>Gipfelweg</h3>
                  <p>geschlossen</p>
                </div>
              </li>
            </ul>
            <div id="anchor-weather">
              <h3>Schneeinfo</h3>
              <p>Gesamtschneehöhe: <span class="bold">63 cm lt. Messstation Soin</span><br/>Neuschnee: <span class="bold">keiner</span></p>
            </div>
        """.trimIndent()

        val snap = GermanHtmlResortStatusParser.parseResort(
            key = GermanHtmlResortKey.WENDELSTEIN,
            statusHtml = html,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Wendelstein", snap.resortName)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(0, snap.openLiftsCount)
        assertEquals(1, snap.windHoldCount)
        assertEquals(0.63f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.63f, snap.maxSnowDepthMeters!!, 0.001f)

        val seilbahn = snap.facilities.first { it.name == "Seilbahn" }
        assertEquals(OperationalStatus.WIND_HOLD, seilbahn.status)
        assertTrue(seilbahn.reasonMessage!!.contains("Sturm"))

        val zahnradbahn = snap.facilities.first { it.name == "Zahnradbahn" }
        assertEquals(OperationalStatus.CLOSED, zahnradbahn.status)
        assertTrue(zahnradbahn.reasonMessage!!.contains("Revision"))

        // Operating state when icon-checkmark and "in Betrieb"
        val openHtml = """
            <h2>Betriebsinfo</h2>
            <ul>
              <li><span class="listIcon icon-checkmark"></span><div class="informationListText"><h3>Seilbahn</h3><p>in Betrieb</p></div></li>
              <li><span class="listIcon icon-checkmark"></span><div class="informationListText"><h3>Zahnradbahn</h3><p>Fahrbetrieb laut Fahrplan</p></div></li>
            </ul>
        """.trimIndent()
        val openSnap = GermanHtmlResortStatusParser.parseResort(
            key = GermanHtmlResortKey.WENDELSTEIN,
            statusHtml = openHtml,
            snowHtml = "<p>Gesamtschneehöhe: <span class=\"bold\">80 - 110 cm</span></p>"
        ).getOrThrow()
        assertEquals(2, openSnap.openLiftsCount)
        assertEquals(0.80f, openSnap.minSnowDepthMeters!!, 0.001f)
        assertEquals(1.10f, openSnap.maxSnowDepthMeters!!, 0.001f)
    }

    @Test
    fun `handles closed season cleanly with zero open counts`() {
        val closedOberjoch = """
            <div class="status status-box lifts">
              <ul class="lifts">
                <li class="lift"><span class="status-icon closed" title="geschlossen">&nbsp;</span> Iseler&shy;bahn</li>
                <li class="lift"><span class="status-icon closed" title="geschlossen">&nbsp;</span> Wiedhag&shy;bahn</li>
              </ul>
            </div>
            <div class="status status-box skiruns">
              <ul class="skiruns">
                <li class="skirun"><span class="status-icon closed" title="geschlossen">&nbsp;</span> <a href="#">Grenzwiesen</a></li>
              </ul>
            </div>
        """.trimIndent()

        val snap = GermanHtmlResortStatusParser.parseResort(
            key = GermanHtmlResortKey.OBERJOCH,
            statusHtml = closedOberjoch
        ).getOrThrow()

        assertEquals(2, snap.totalLiftsCount)
        assertEquals(0, snap.openLiftsCount)
        assertEquals(1, snap.totalPistesCount)
        assertEquals(0, snap.openPistesCount)
        assertEquals(3, snap.closedCount)
    }

    @Test
    fun `parses German status labels difficulty and SI snow depth helpers accurately`() {
        assertEquals(OperationalStatus.OPEN, GermanHtmlResortStatusParser.parseGermanStatus("geöffnet").first)
        assertEquals(OperationalStatus.OPEN, GermanHtmlResortStatusParser.parseGermanStatus("in Betrieb").first)
        assertEquals(OperationalStatus.OPEN, GermanHtmlResortStatusParser.parseGermanStatus("teilweise geöffnet").first)
        assertEquals(OperationalStatus.CLOSED, GermanHtmlResortStatusParser.parseGermanStatus("geschlossen").first)
        assertEquals(OperationalStatus.CLOSED, GermanHtmlResortStatusParser.parseGermanStatus("nicht in Betrieb").first)
        assertEquals(OperationalStatus.CLOSED, GermanHtmlResortStatusParser.parseGermanStatus("außer Betrieb").first)
        assertEquals(OperationalStatus.SCHEDULED, GermanHtmlResortStatusParser.parseGermanStatus("in Vorbereitung").first)
        assertEquals(OperationalStatus.SCHEDULED, GermanHtmlResortStatusParser.parseGermanStatus("Standby").first)
        assertEquals(OperationalStatus.WIND_HOLD, GermanHtmlResortStatusParser.parseGermanStatus("Wegen Sturm geschlossen").first)

        assertEquals("easy", GermanHtmlResortStatusParser.parseGermanDifficulty("Piste leicht"))
        assertEquals("intermediate", GermanHtmlResortStatusParser.parseGermanDifficulty("Rote Piste (Mittlerer Schwierigkeitsgrad)"))
        assertEquals("advanced", GermanHtmlResortStatusParser.parseGermanDifficulty("Piste schwer"))
        assertEquals("freeride", GermanHtmlResortStatusParser.parseGermanDifficulty("Skiroute (unpräpariert)"))
        assertEquals("novice", GermanHtmlResortStatusParser.parseGermanDifficulty("Kinderland"))

        assertEquals(0.45f to 0.75f, GermanHtmlResortStatusParser.parseSnowDepthRangeMeters("45 - 75 cm"))
        assertEquals(0.63f to 0.63f, GermanHtmlResortStatusParser.parseSnowDepthRangeMeters("63 cm lt. Messstation Soin"))
        assertEquals(null to null, GermanHtmlResortStatusParser.parseSnowDepthRangeMeters("0 cm"))
        assertEquals(null to null, GermanHtmlResortStatusParser.parseSnowDepthRangeMeters("999 cm"))
    }

    @Test
    fun `never crashes on empty or malformed HTML and returns failure for all resorts`() {
        for (key in GermanHtmlResortKey.entries) {
            assertTrue(GermanHtmlResortStatusParser.parseResort(key, "").isFailure)
            assertTrue(GermanHtmlResortStatusParser.parseResort(key, "   \n\t  ").isFailure)
            assertTrue(GermanHtmlResortStatusParser.parseResort(key, "<html><body><table<tr>broken").isFailure)
            assertTrue(
                GermanHtmlResortStatusParser.parseResort(
                    key,
                    "<table><tr><th>Impressum</th></tr><tr><td>Kontakt</td></tr></table>"
                ).isFailure
            )
        }
    }
}
