package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CzechHtmlResortStatusParserTest {

    @Test
    fun `parses Klinovec lifts and slopes while deduplicating responsive tables and handling weekend schedule`() {
        val klinovecHtml = """
            <table class="tableApi " id="liftsdata2">
            <thead><tr><th>Ozn.</th><th>Název</th><th>Typ.</th><th>Stav</th><th>Délka</th><th>Kapacita</th><th>Večerní lyž.</th></tr></thead>
            <tbody>
            <tr class="statusA"><td>A</td><td>LD Mapy.com Express</td><td><img src="data:image/svg+xml;base64,AAA"></td><td class="tdCenter status2">mimo provoz</td><td class="tdRight textDelka">2168</td><td class="tdRight textKapacita">2400</td><td class="tdCenter"><span class="tableDisplay">ne</span></td></tr>
            <tr class="statusB"><td>B</td><td>LD CineStar Express</td><td><img src="data:image/svg+xml;base64,BBB"></td><td class="tdCenter status1">v provozu</td><td class="tdRight textDelka">1250</td><td class="tdRight textKapacita">2400</td><td class="tdCenter"><span class="tableDisplay">ne</span></td></tr>
            <tr class="statusE"><td>E</td><td>LD Suzuki</td><td><img src="data:image/svg+xml;base64,EEE"></td><td class="tdCenter status4">provoz so-ne</td><td class="tdRight textDelka">1100</td><td class="tdRight textKapacita">2400</td><td class="tdCenter"><span class="tableDisplay">ne</span></td></tr>
            </tbody></table>

            <table class="tableApi ano" id="liftsdata2ano">
            <thead><tr><th>Ozn.</th><th>Název</th><th>Typ.</th><th>Stav</th><th>Délka</th><th>Kapacita</th><th>Večerní lyž.</th></tr></thead>
            <tbody>
            <tr class="statusA"><td>A</td><td>LD Mapy.com Express</td><td><img src="data:image/svg+xml;base64,AAA"></td><td class="tdCenter status2">mimo provoz</td><td class="tdRight textDelka">2168</td><td class="tdRight textKapacita">2400</td><td class="tdCenter"><span class="tableDisplay">ne</span></td></tr>
            <tr class="statusB"><td>B</td><td>LD CineStar Express</td><td><img src="data:image/svg+xml;base64,BBB"></td><td class="tdCenter status1">v provozu</td><td class="tdRight textDelka">1250</td><td class="tdRight textKapacita">2400</td><td class="tdCenter"><span class="tableDisplay">ne</span></td></tr>
            </tbody></table>

            <table class="tableApi tableApiSlopes" id="slopesdata2">
            <thead><tr><th>Ozn.</th><th>Název</th><th>Délka</th><th>Stav</th><th>Převýšení</th><th>Obtížnost</th><th>Večerní lyž.</th><th>Zasněžování</th></tr></thead>
            <tbody>
            <tr class="trClass-1"><td>1</td><td>Jáchymovská</td><td class="tdRight textDelka">2950</td><td class="tdCenter  status3">Zavřena</td><td class="tdRight textDelka">490</td><td class="tdCenter"><div class="diff2"></div><span class="tableDisplay">střední</span></td><td class="tdCenter">ne</td><td class="tdCenter">ano</td></tr>
            <tr class="trClass-2"><td>2</td><td>Dámská</td><td class="tdRight textDelka">1450</td><td class="tdCenter  status2">Otevřena</td><td class="tdRight textDelka">230</td><td class="tdCenter"><div class="diff1"></div><span class="tableDisplay">lehká</span></td><td class="tdCenter">ne</td><td class="tdCenter">ano</td></tr>
            <tr class="trClass-5"><td>5</td><td>U zabitého</td><td class="tdRight textDelka">950</td><td class="tdCenter  status7">provoz so-ne</td><td class="tdRight textDelka">210</td><td class="tdCenter"><div class="diff3"></div><span class="tableDisplay">těžká</span></td><td class="tdCenter">ne</td><td class="tdCenter">ano</td></tr>
            </tbody></table>
        """.trimIndent()

        val snap = CzechHtmlResortStatusParser.parseResort(
            key = CzechHtmlResortKey.KLINOVEC,
            statusHtml = klinovecHtml,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Klínovec", snap.resortName)
        assertEquals(3, snap.totalLiftsCount) // Duplicate liftsdata2ano deduplicated!
        assertEquals(1, snap.openLiftsCount)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(1, snap.openPistesCount)
        assertEquals(2, snap.scheduledCount)

        val liftB = snap.facilities.first { it.ref == "B" }
        assertEquals(OsmFeatureKind.AERIALWAY, liftB.kind)
        assertEquals(OperationalStatus.OPEN, liftB.status)
        assertEquals(1250, liftB.lengthMeters)

        val liftE = snap.facilities.first { it.ref == "E" }
        assertEquals(OperationalStatus.SCHEDULED, liftE.status)
        assertEquals("provoz so-ne", liftE.reasonMessage)

        val damska = snap.facilities.first { it.ref == "2" }
        assertEquals(OsmFeatureKind.PISTE, damska.kind)
        assertEquals(OperationalStatus.OPEN, damska.status)
        assertEquals("easy", damska.difficultyTag)
        assertEquals(1450, damska.lengthMeters)

        val slope5 = snap.facilities.first { it.ref == "5" }
        assertEquals(OperationalStatus.SCHEDULED, slope5.status)
        assertEquals("advanced", slope5.difficultyTag)
    }

    @Test
    fun `parses Dolni Morava slopes and extracts SI snow depth and lift counts from pocasi page`() {
        val dmStatusHtml = """
            <table class="text-centered">
                <tr><th>Provoz</th><th>Název</th><th>Obtížnost</th><th>Délka [m]</th><th>Převýšení [m]</th><th>Zasněžování</th><th>Večerní lyžování</th></tr>
                <tr><td><span class="status status--3" title="Zavřena"></span></td><td>1 - Ondráš</td><td><span class="diff diff--1" title="lehká"></span></td><td>600</td><td>110</td><td>ano</td><td>ne</td></tr>
                <tr><td><span class="status status--2" title="Otevřena"></span></td><td>2a - Kamila</td><td><span class="diff diff--2" title="střední"></span></td><td>600</td><td>140</td><td>ano</td><td>ano</td></tr>
                <tr><td><span class="status status--3" title="Zavřena"></span></td><td>2 - Sněžník A</td><td><span class="diff diff--5" title="střední - těžká"></span></td><td>1200</td><td>369</td><td>ano</td><td>ne</td></tr>
                <tr><td><span class="status status--3" title="Mimo provoz"></span></td><td colspan="6">Snow fun trail</td></tr>
            </table>
        """.trimIndent()

        val dmPocasiHtml = """
            <div class="snow-report" id="snehove-zpravodajstvi">
                <h2>Sněhové zpravodajství</h2>
                <span class="snow-report__item">Sníh <strong>70 - 120 cm</strong></span>
                <span class="snow-report__item">Lanovky a&nbsp;vleky <strong><span class="blue">5 v&nbsp;provozu</span> / <span class="thin">8</span></strong></span>
            </div>
        """.trimIndent()

        val snap = CzechHtmlResortStatusParser.parseResort(
            key = CzechHtmlResortKey.DOLNI_MORAVA,
            statusHtml = dmStatusHtml,
            snowHtml = dmPocasiHtml,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Dolní Morava", snap.resortName)
        assertEquals(4, snap.totalPistesCount)
        assertEquals(1, snap.openPistesCount)
        assertEquals(5, snap.openLiftsCount)
        assertEquals(8, snap.totalLiftsCount)
        assertEquals(0.70f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(1.20f, snap.maxSnowDepthMeters!!, 0.001f)

        val kamila = snap.facilities.first { it.ref == "2a" }
        assertEquals("Kamila", kamila.name)
        assertEquals(OperationalStatus.OPEN, kamila.status)
        assertEquals("intermediate", kamila.difficultyTag)
        assertEquals(600, kamila.lengthMeters)

        val sneznikA = snap.facilities.first { it.ref == "2" }
        assertEquals("advanced", sneznikA.difficultyTag)

        val funTrail = snap.facilities.first { it.name == "Snow fun trail" }
        assertNull(funTrail.ref)
        assertEquals(OperationalStatus.CLOSED, funTrail.status)
    }

    @Test
    fun `parses Lipno slopes difficulty and sidebar snow depth in SI meters`() {
        val lipnoHtml = """
            <div class="sidebar">
                <img src="/icons/vlocka.svg" width="15" alt="Sníh"> 105 <small>cm</small>
            </div>
            <table class="table table-striped tableProvoz">
            <thead><tr><th>Stav</th><th>#</th><th>Obtížnost</th><th>Sjezdovka</th><th>Převýšení</th><th>Délka</th></tr></thead>
            <tbody>
            <tr><td><span title="Otevřeno" class="provoz__sjezdovky provoz__sjezdovky--otevrena">&nbsp;</span></td><td>1</td><td><span title="lehká - střední" class="provoz__sjezdovkyObtiznost provoz__sjezdovkyObtiznost--4">&nbsp;</span></td><td>Promenádní</td><td>172 m</td><td>930 m</td></tr>
            <tr><td><span title="Otevřeno" class="provoz__sjezdovky provoz__sjezdovky--otevrena">&nbsp;</span></td><td>10</td><td><span title="lehká" class="provoz__sjezdovkyObtiznost provoz__sjezdovkyObtiznost--1">&nbsp;</span></td><td>K Yettimu</td><td>110 m</td><td>500 m</td></tr>
            <tr><td><span title="Zavřeno" class="provoz__sjezdovky provoz__sjezdovky--zavrena">&nbsp;</span></td><td>11</td><td><span title="střední" class="provoz__sjezdovkyObtiznost provoz__sjezdovkyObtiznost--2">&nbsp;</span></td><td>Vyhlídka</td><td>185 m</td><td>1200 m</td></tr>
            </tbody></table>
        """.trimIndent()

        val snap = CzechHtmlResortStatusParser.parseResort(
            key = CzechHtmlResortKey.LIPNO,
            statusHtml = lipnoHtml
        ).getOrThrow()

        assertEquals("Skiareál Lipno", snap.resortName)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)
        assertEquals(1.05f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(1.05f, snap.maxSnowDepthMeters!!, 0.001f)

        val promenadni = snap.facilities.first { it.ref == "1" }
        assertEquals("Promenádní", promenadni.name)
        assertEquals(OperationalStatus.OPEN, promenadni.status)
        assertEquals("intermediate", promenadni.difficultyTag)
        assertEquals(930, promenadni.lengthMeters)
    }

    @Test
    fun `parses Tanvaldsky Spicak lifts slopes and snow depth in SI meters`() {
        val tanvaldHtml = """
            <div class="ai-cb">
                <a class="ai-bar"><i><b>120 cm</b>Výška sněhu</i></a>
            </div>
            <table>
                <tr><th class="c">Stav</th><th class="c">Kód</th><th>&nbsp; Název</th><th class="c">Délka</th><th>&nbsp; Typ</th><th class="c">Kapacita</th></tr>
                <tr><td class="c tg-stav">v provozu</td><td class="c">A</td><td>Špičák I - Lanová dráha</td><td class="r">1179 m</td><td>čtyřsedačka</td><td class="r">2400 os./h</td></tr>
                <tr><td class="c tg-stav">mimo provoz</td><td class="c">B</td><td>Špičák II - Lanová dráha</td><td class="r">900 m</td><td>čtyřsedačka</td><td class="r">2200 os./h</td></tr>
            </table>
            <table>
                <tr><th class="c">Stav</th><th class="c">Kód</th><th>&nbsp; Název</th><th>&nbsp; Obtížnost</th><th class="c">Délka</th><th class="c">Převýšení</th></tr>
                <tr><td class="c tg-stav">Otevřena</td><td class="c">1</td><td>Turistická</td><td><img src="/s1.png" alt="lehká" /> &nbsp;lehká</td><td class="r">1750 m</td><td class="r">280 m</td></tr>
                <tr><td class="c tg-stav">Zavřena</td><td class="c">3,5</td><td>Slalomák do Rukávu</td><td><img src="/s5.png" alt="střední - těžká" /> &nbsp;střední - těžká</td><td class="r">1480 m</td><td class="r">270 m</td></tr>
            </table>
        """.trimIndent()

        val snap = CzechHtmlResortStatusParser.parseResort(
            key = CzechHtmlResortKey.TANVALDSKY_SPICAK,
            statusHtml = tanvaldHtml
        ).getOrThrow()

        assertEquals("Tanvaldský Špičák", snap.resortName)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(2, snap.totalPistesCount)
        assertEquals(1, snap.openPistesCount)
        assertEquals(1.20f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(1.20f, snap.maxSnowDepthMeters!!, 0.001f)

        val slalomak = snap.facilities.first { it.ref == "3,5" }
        assertEquals("advanced", slalomak.difficultyTag)
        assertEquals(1480, slalomak.lengthMeters)
    }

    @Test
    fun `parses Ski Bila snow range lifts and slopes while ignoring opening hours and cross-country tables`() {
        val bilaHtml = """
            <table><tbody>
                <tr><td class="h6">Sníh na sjezdovkách</td><td>35-60 cm</td></tr>
                <tr><td class="h6">Sníh mimo sjezdovky</td><td>24-28 cm</td></tr>
            </tbody></table>
            <table class="c-state-detail__table c-state-detail__table--opening">
                <thead><tr class="c-state-detail__tr-head"><th>&nbsp;</th><th>Pondělí</th></tr></thead>
                <tbody><tr><td>Denní</td><td class="c-state-detail__open">8:30-16:00</td></tr></tbody>
            </table>
            <table class="c-state-detail__table c-state-detail__table--base">
                <thead><tr class="c-state-detail__tr-head"><th>Stav</th><th>Označení</th><th>Název</th><th>Délka</th><th>Kapacity</th></tr></thead>
                <tbody>
                <tr class="c-state-detail__tr-spacer"><td colspan="5"></td></tr>
                <tr><td class="c-state-detail__open"><img data-src="/check-text-base.svg" alt="x" /></td><td><b>A</b></td><td><span>Lanovka Zbojník II.</span></td><td><span>900 m</span></td><td><span>2400 osob/ hod</span></td></tr>
                <tr><td class="c-state-detail__close"><img data-src="/cross-white.svg" alt="x" /></td><td><b>B</b></td><td><span>Kotva Javořinka</span></td><td><span>780 m</span></td><td><span>1050 osob/ hod</span></td></tr>
                <tr><td class="c-state-detail__open"><span>600 m </span></td><td><b>C</b></td><td><span>Kotva jih Zalomený</span></td><td><span>700 m</span></td><td><span>1050 osob/ hod</span></td></tr>
                </tbody>
            </table>
            <table class="c-state-detail__table c-state-detail__table--base">
                <thead><tr class="c-state-detail__tr-head"><th>Stav</th><th>Označení</th><th>Název</th><th>Obtížnost</th><th>Délka</th></tr></thead>
                <tbody>
                <tr class="c-state-detail__tr-spacer"><td colspan="5"></td></tr>
                <tr><td class="c-state-detail__open"><img data-src="/check-text-base.svg" alt="x" /></td><td><b>1</b></td><td><span>Červená FIS</span></td><td class="c-state-detail__diff-medium"><span>Středně těžká</span></td><td><span>950 m</span></td></tr>
                <tr><td class="c-state-detail__close"><img data-src="/cross-white.svg" alt="x" /></td><td><b>4</b></td><td><span>Modrá Jih</span></td><td class="c-state-detail__diff-easy"><span>Lehká</span></td><td><span>1100 m</span></td></tr>
                </tbody>
            </table>
            <table class="c-state-detail__table c-state-detail__table--base">
                <thead><tr class="c-state-detail__tr-head"><th>Stav</th><th>Název</th><th>Délka</th><th>Trasa</th></tr></thead>
                <tbody>
                <tr><td class="c-state-detail__open"><span>Projeto rolbou</span></td><td><span>2. Modrá trasa</span></td><td><span>19,8 km</span></td><td><span>Bílá - Mezivodí</span></td></tr>
                </tbody>
            </table>
        """.trimIndent()

        val snap = CzechHtmlResortStatusParser.parseResort(
            key = CzechHtmlResortKey.BILA,
            statusHtml = bilaHtml
        ).getOrThrow()

        assertEquals("Ski Bílá", snap.resortName)
        assertEquals(3, snap.totalLiftsCount)
        assertEquals(2, snap.openLiftsCount)
        assertEquals(2, snap.totalPistesCount) // Cross-country table ignored!
        assertEquals(1, snap.openPistesCount)
        assertEquals(0.35f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.60f, snap.maxSnowDepthMeters!!, 0.001f)

        val liftC = snap.facilities.first { it.ref == "C" }
        assertEquals(OperationalStatus.OPEN, liftC.status)
        assertEquals("600 m", liftC.reasonMessage)

        val slope1 = snap.facilities.first { it.ref == "1" }
        assertEquals("intermediate", slope1.difficultyTag)
        assertEquals(950, slope1.lengthMeters)
    }

    @Test
    fun `never crashes on malformed or empty HTML and returns failure`() {
        for (key in CzechHtmlResortKey.entries) {
            assertTrue(CzechHtmlResortStatusParser.parseResort(key, "").isFailure)
            assertTrue(CzechHtmlResortStatusParser.parseResort(key, "<html><body><table<tr>broken").isFailure)
            assertTrue(CzechHtmlResortStatusParser.parseResort(key, "<table><tr><th>Other</th></tr><tr><td>X</td></tr></table>").isFailure)
        }
    }
}
