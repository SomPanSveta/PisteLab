package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SlovakHtmlResortStatusParserTest {

    @Test
    fun `parses Donovaly JSON slopes and lifts and handles dual-payload partial failure`() {
        val slopesJson = """
            {
              "total": 3,
              "open": 2,
              "closed": 1,
              "slopes": {
                "1": { "id": 1, "name": "1", "difficulty": "easy", "length": 1100, "status": 1 },
                "2": { "id": 2, "name": "2", "difficulty": "medium", "length": 2100, "status": 1 },
                "3": { "id": 3, "name": "Patočiny", "difficulty": "hard", "length": 900, "status": 0 }
              }
            }
        """.trimIndent()
        val liftsJson = """
            {
              "total": 2,
              "open": 1,
              "closed": 1,
              "devices": {
                "1": { "id": 1, "name": "A1 Telemix Nová hoľa", "status": 1 },
                "2": { "id": 2, "name": "Buly Expres", "status": 0 }
              }
            }
        """.trimIndent()

        val fullSnap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.DONOVALY,
            statusPayload = slopesJson,
            liftsPayload = liftsJson,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Donovaly", fullSnap.resortName)
        assertEquals(3, fullSnap.totalPistesCount)
        assertEquals(2, fullSnap.openPistesCount)
        assertEquals(2, fullSnap.totalLiftsCount)
        assertEquals(1, fullSnap.openLiftsCount)

        val slope1 = fullSnap.facilities.first { it.kind == OsmFeatureKind.PISTE && it.name == "1" }
        assertEquals("1", slope1.ref)
        assertEquals("easy", slope1.difficultyTag)
        assertEquals(1100, slope1.lengthMeters)
        assertEquals(OperationalStatus.OPEN, slope1.status)

        val slope2 = fullSnap.facilities.first { it.kind == OsmFeatureKind.PISTE && it.name == "2" }
        assertEquals("intermediate", slope2.difficultyTag)

        val slope3 = fullSnap.facilities.first { it.kind == OsmFeatureKind.PISTE && it.name == "Patočiny" }
        assertNull(slope3.ref)
        assertEquals("advanced", slope3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, slope3.status)

        val liftA1 = fullSnap.facilities.first { it.kind == OsmFeatureKind.AERIALWAY && it.ref == "A1" }
        assertEquals(OperationalStatus.OPEN, liftA1.status)
        val liftBuly = fullSnap.facilities.first { it.kind == OsmFeatureKind.AERIALWAY && it.name == "Buly Expres" }
        assertEquals(OperationalStatus.CLOSED, liftBuly.status)

        // Partial resilience: slopes only (lifts failed)
        val slopesOnly = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.DONOVALY,
            statusPayload = slopesJson,
            liftsPayload = null
        ).getOrThrow()
        assertEquals(3, slopesOnly.totalPistesCount)
        assertEquals(0, slopesOnly.totalLiftsCount)

        // Partial resilience: lifts only (slopes failed / blank)
        val liftsOnly = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.DONOVALY,
            statusPayload = "",
            liftsPayload = liftsJson
        ).getOrThrow()
        assertEquals(0, liftsOnly.totalPistesCount)
        assertEquals(2, liftsOnly.totalLiftsCount)

        // Both blank/empty -> Result.failure
        assertTrue(SlovakHtmlResortStatusParser.parseResort(SlovakHtmlResortKey.DONOVALY, "", null).isFailure)
        assertTrue(SlovakHtmlResortStatusParser.parseResort(SlovakHtmlResortKey.DONOVALY, "{}", "{}").isFailure)
    }

    @Test
    fun `parses Rohace Spalena lifts slopes and optional SI snow depth`() {
        val statusHtml = """
            <table class="wd-el-table">
              <thead><tr><th>Stav</th><th>Obtiažnosť</th><th>Zjazdovka</th><th>Prevýšenie</th><th>Dĺžka</th></tr></thead>
              <tbody>
                <tr>
                  <td><span class="status-green">V prevádzke</span></td>
                  <td>Ľahká</td>
                  <td>Spálená 1</td>
                  <td>270 m</td>
                  <td>1350 m</td>
                </tr>
                <tr>
                  <td><span class="status-green">V prevádzke</span></td>
                  <td>Stredná</td>
                  <td>Spálená 2</td>
                  <td>420 m</td>
                  <td>1800 m</td>
                </tr>
                <tr>
                  <td><span class="status-red">Mimo prevádzky</span></td>
                  <td>Ťažká</td>
                  <td>Čierna</td>
                  <td>310 m</td>
                  <td>950 m</td>
                </tr>
              </tbody>
            </table>
            <table class="wd-el-table">
              <thead><tr><th>Stav</th><th>Typ</th><th>Názov</th><th>Dĺžka</th><th>Kapacita</th></tr></thead>
              <tbody>
                <tr>
                  <td><span class="status-green">V prevádzke</span></td>
                  <td>Lanovka</td>
                  <td>Sedačka CD6</td>
                  <td>1450 m</td>
                  <td>2400 os/h</td>
                </tr>
                <tr>
                  <td><span class="status-red">Mimo prevádzky</span></td>
                  <td>Vlek</td>
                  <td>Tatrapoma H130</td>
                  <td>750 m</td>
                  <td>900 os/h</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()
        val snowHtml = """
            <table class="wd-el-table">
              <tr><th>Výška snehu</th><td>85 - 115 cm</td></tr>
            </table>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.ROHACE_SPALENA,
            statusPayload = statusHtml,
            snowPayload = snowHtml
        ).getOrThrow()

        assertEquals("Roháče – Spálená", snap.resortName)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(0.85f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(1.15f, snap.maxSnowDepthMeters!!, 0.001f)

        val s1 = snap.facilities.first { it.name == "Spálená 1" }
        assertEquals("easy", s1.difficultyTag)
        assertEquals(1350, s1.lengthMeters)
        assertEquals(OperationalStatus.OPEN, s1.status)

        val s2 = snap.facilities.first { it.name == "Spálená 2" }
        assertEquals("intermediate", s2.difficultyTag)

        val s3 = snap.facilities.first { it.name == "Čierna" }
        assertEquals("advanced", s3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, s3.status)

        // Optional snow page omitted still parses cleanly
        val withoutSnow = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.ROHACE_SPALENA,
            statusPayload = statusHtml,
            snowPayload = null
        ).getOrThrow()
        assertEquals(5, withoutSnow.facilities.size)
        assertNull(withoutSnow.minSnowDepthMeters)
    }

    @Test
    fun `parses Bachledka lifts slopes and SI snow depth while skipping cross-country and sledding tables`() {
        val html = """
            <table class="slopes-table slopes-table--rich">
              <thead><tr><th>Označenie</th><th>Zjazdovka</th><th>Dĺžka</th><th>Prevýšenie</th><th>Výška snehu</th><th>Stav</th></tr></thead>
              <tbody>
                <tr>
                  <td><span class="track-code track-diff--blue">1</span></td>
                  <td><a href="/zjazdovky/bachledka-i">Bachledka I</a></td>
                  <td data-label="Dĺžka">1150 m</td>
                  <td data-label="Prevýšenie">260 m</td>
                  <td data-label="Výška snehu">65 cm</td>
                  <td><span class="status-badge status-badge--open">V prevádzke</span></td>
                </tr>
                <tr>
                  <td><span class="track-code track-diff--red">2</span></td>
                  <td><a href="/zjazdovky/furmanec">Furmanec I</a></td>
                  <td data-label="Dĺžka">980 m</td>
                  <td data-label="Prevýšenie">210 m</td>
                  <td data-label="Výška snehu">80 cm</td>
                  <td><span class="status-badge status-badge--open">V prevádzke</span></td>
                </tr>
                <tr>
                  <td><span class="track-code track-diff--black">3</span></td>
                  <td><a href="/zjazdovky/slalomak">Slalomák</a></td>
                  <td data-label="Dĺžka">700 m</td>
                  <td data-label="Prevýšenie">200 m</td>
                  <td data-label="Výška snehu">40 cm</td>
                  <td><span class="status-badge status-badge--closed">Mimo prevádzky</span></td>
                </tr>
              </tbody>
            </table>
            <table class="slopes-table slopes-table--rich">
              <thead><tr><th>Kód</th><th>Lanovka / Vlek</th><th>Dĺžka</th><th>Kapacita</th><th>Stav</th></tr></thead>
              <tbody>
                <tr>
                  <td><span class="track-code">A</span></td>
                  <td>Gondola Bachledka<small>2400 os/h</small></td>
                  <td data-label="Dĺžka">1711 m</td>
                  <td data-label="Kapacita">2400 os/h</td>
                  <td><span class="status-badge status-badge--open">V prevádzke</span></td>
                </tr>
                <tr>
                  <td><span class="track-code">B</span></td>
                  <td>Vlek Hrebeň<small>900 os/h</small></td>
                  <td data-label="Dĺžka">500 m</td>
                  <td data-label="Kapacita">900 os/h</td>
                  <td><span class="status-badge status-badge--closed">Mimo prevádzky</span></td>
                </tr>
              </tbody>
            </table>
            <table class="slopes-table slopes-table--rich">
              <thead><tr><th>Kód</th><th>Bežkárske trate</th><th>Dĺžka</th><th>Prevýšenie</th><th>Výška snehu</th><th>Stav</th></tr></thead>
              <tbody>
                <tr>
                  <td><span class="track-code track-diff--blue">B1</span></td>
                  <td><a href="/bezkovanie/hreben">Hrebeňová stopa</a></td>
                  <td>5000 m</td><td>80 m</td><td>50 cm</td>
                  <td><span class="status-badge status-badge--open">V prevádzke</span></td>
                </tr>
              </tbody>
            </table>
            <table class="slopes-table slopes-table--rich">
              <thead><tr><th>Kód</th><th>Sánkarska dráha</th><th>Dĺžka</th><th>Kapacita</th><th>Stav</th></tr></thead>
              <tbody>
                <tr>
                  <td><span class="track-code">S1</span></td>
                  <td><a href="/sankovanie/bachledka">Sánkarská dráha</a></td>
                  <td>2500 m</td><td>1000 os/h</td>
                  <td><span class="status-badge status-badge--open">V prevádzke</span></td>
                </tr>
              </tbody>
            </table>
            <table class="slopes-table slopes-table--rich">
              <thead><tr><th>Kód</th><th>Skialpové trasy</th><th>Dĺžka</th><th>Prevýšenie</th><th>Výška snehu</th><th>Stav</th></tr></thead>
              <tbody>
                <tr>
                  <td><span class="track-code track-diff--red">SK1</span></td>
                  <td><a href="/skialping/bachledka">Skialpová trasa</a></td>
                  <td>3200 m</td><td>340 m</td><td>55 cm</td>
                  <td><span class="status-badge status-badge--open">V prevádzke</span></td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.BACHLEDKA,
            statusPayload = html
        ).getOrThrow()

        assertEquals("Bachledka", snap.resortName)
        assertEquals(3, snap.totalPistesCount) // Bežkárske, Sánkarska & Skialpové skipped!
        assertEquals(2, snap.openPistesCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(0.65f, snap.minSnowDepthMeters!!, 0.001f) // Computed from OPEN pistes
        assertEquals(0.80f, snap.maxSnowDepthMeters!!, 0.001f)

        val p1 = snap.facilities.first { it.ref == "1" }
        assertEquals("easy", p1.difficultyTag)
        assertEquals(0.65f, p1.snowDepthMeters!!, 0.001f)
        assertEquals(1150, p1.lengthMeters)

        val p2 = snap.facilities.first { it.ref == "2" }
        assertEquals("intermediate", p2.difficultyTag)

        val p3 = snap.facilities.first { it.ref == "3" }
        assertEquals("advanced", p3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, p3.status)
        assertEquals(0.40f, p3.snowDepthMeters!!, 0.001f)

        val liftA = snap.facilities.first { it.ref == "A" }
        assertEquals("Gondola Bachledka", liftA.name)
        assertEquals(OperationalStatus.OPEN, liftA.status)
    }

    @Test
    fun `parses Kubinska Hola div tables and handles dual-payload partial resilience`() {
        val slopesHtml = """
            <div class="kubinska--table">
              <div class="kubinska--table__row">
                <div>1a. Pretekárska Super G I.</div>
                <div><img src="/img/icon-green-tick.svg" alt="Tick" /></div>
                <div><span class="kubinska--table__narocnost-tazka">Ťažká</span></div>
                <div>1200 m</div>
                <div>75 cm</div>
                <div>Veľmi dobré</div>
                <div>300 m</div>
                <div>Technický sneh</div>
              </div>
              <div class="kubinska--table__row">
                <div>2. Turistická</div>
                <div><img src="/img/icon-green-tick.svg" alt="Tick" /></div>
                <div><span class="kubinska--table__narocnost-stredna">Stredná</span></div>
                <div>1550 m</div>
                <div>60 cm</div>
                <div>Dobré</div>
                <div>250 m</div>
                <div>Prírodný</div>
              </div>
              <div class="kubinska--table__row">
                <div>5. Školská</div>
                <div><img src="/img/icon-cross-red.svg" alt="Cross" /></div>
                <div><span class="kubinska--table__narocnost-lahka">Ľahká</span></div>
                <div>400 m</div>
                <div>25 cm</div>
                <div>Obmedzené</div>
                <div>80 m</div>
                <div>Technický</div>
              </div>
            </div>
        """.trimIndent()
        val liftsHtml = """
            <div class="kubinska--table">
              <div class="kubinska--table__row">
                <div>A. Sedačková lanovka TSF 4 - UNIFIX</div>
                <div><img src="/img/icon-green-tick.svg" alt="Tick" /></div>
                <div>Sedačková</div>
                <div>2400 os/h</div>
                <div>1350 m</div>
              </div>
              <div class="kubinska--table__row">
                <div>C. Vlek Dedina</div>
                <div><img src="/img/icon-cross-red.svg" alt="Cross" /></div>
                <div>Vlek</div>
                <div>900 os/h</div>
                <div>450 m</div>
              </div>
            </div>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.KUBINSKA_HOLA,
            statusPayload = slopesHtml,
            liftsPayload = liftsHtml
        ).getOrThrow()

        assertEquals("Kubínska hoľa", snap.resortName)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(0.60f, snap.minSnowDepthMeters!!, 0.001f) // Computed from OPEN pistes
        assertEquals(0.75f, snap.maxSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, snap.bestSnowConditionGrade)

        val p1a = snap.facilities.first { it.ref == "1a" }
        assertEquals("advanced", p1a.difficultyTag)
        assertEquals(0.75f, p1a.snowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, p1a.snowConditionGrade)
        assertEquals(OperationalStatus.OPEN, p1a.status)

        val p2 = snap.facilities.first { it.ref == "2" }
        assertEquals("intermediate", p2.difficultyTag)
        assertEquals(SnowConditionGrade.GOOD, p2.snowConditionGrade)

        val p5 = snap.facilities.first { it.ref == "5" }
        assertEquals("easy", p5.difficultyTag)
        assertEquals(SnowConditionGrade.LIMITED, p5.snowConditionGrade)
        assertEquals(OperationalStatus.CLOSED, p5.status)
        assertEquals(0.25f, p5.snowDepthMeters!!, 0.001f)

        val liftA = snap.facilities.first { it.ref == "A" }
        assertEquals(OsmFeatureKind.AERIALWAY, liftA.kind)
        assertEquals(OperationalStatus.OPEN, liftA.status)
        assertEquals(1350, liftA.lengthMeters)

        // Partial resilience: lifts blank -> slopes succeed
        val slopesOnly = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.KUBINSKA_HOLA,
            statusPayload = slopesHtml,
            liftsPayload = null
        ).getOrThrow()
        assertEquals(3, slopesOnly.totalPistesCount)
        assertEquals(0, slopesOnly.totalLiftsCount)

        // Partial resilience: slopes blank -> lifts succeed
        val liftsOnly = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.KUBINSKA_HOLA,
            statusPayload = "",
            liftsPayload = liftsHtml
        ).getOrThrow()
        assertEquals(0, liftsOnly.totalPistesCount)
        assertEquals(2, liftsOnly.totalLiftsCount)

        assertTrue(SlovakHtmlResortStatusParser.parseResort(SlovakHtmlResortKey.KUBINSKA_HOLA, "", "").isFailure)
    }

    @Test
    fun `parses Velka Raca lifts slopes off class difficulty and SI snow depth`() {
        val html = """
            <section class="sp-stav">
              <div class="sp-karta"><span class="sp-k-nadpis">Sneh</span><strong>50 - 70 cm</strong></div>
            </section>
            <table>
              <thead><tr><th>Ozn.</th><th>Zjazdovka</th><th>Podmienky</th><th>Sneh (cm)</th></tr></thead>
              <tbody>
                <tr><td>1</td><td>Košariská I</td><td>Veľmi dobré</td><td>70</td></tr>
                <tr><td>2</td><td>Pretekárska</td><td>Dobré</td><td>55</td></tr>
              </tbody>
            </table>
            <div class="sp-blok">
              <h3>Lanovky a vleky</h3>
              <ul class="sp-zoznam">
                <li class="sp-r"><span class="sp-zn">L1</span><span class="sp-r-nazov">4-sedačka Dedovka<small>1300 m</small></span><span class="sp-r-stav">V prevádzke</span></li>
                <li class="sp-r off"><span class="sp-zn">L2</span><span class="sp-r-nazov">6-sedačka Lalíky<small>1900 m</small></span><span class="sp-r-stav">Mimo prevádzky</span></li>
              </ul>
            </div>
            <div class="sp-blok">
              <h3>Zjazdovky</h3>
              <ul class="sp-zoznam">
                <li class="sp-r"><span class="sp-zn nar-modra">1</span><span class="sp-r-nazov">Košariská I<small>1350 m</small></span><span class="sp-r-stav">V prevádzke</span></li>
                <li class="sp-r"><span class="sp-zn nar-cervena">2</span><span class="sp-r-nazov">Pretekárska<small>1100 m</small></span><span class="sp-r-stav">V prevádzke</span></li>
                <li class="sp-r off"><span class="sp-zn nar-cierna">3</span><span class="sp-r-nazov">Čierna<small>800 m</small></span><span class="sp-r-stav">V prevádzke</span></li>
              </ul>
            </div>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.VELKA_RACA,
            statusPayload = html
        ).getOrThrow()

        assertEquals("Snowparadise Veľká Rača", snap.resortName)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)
        assertEquals(0.55f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.70f, snap.maxSnowDepthMeters!!, 0.001f)

        val p1 = snap.facilities.first { it.ref == "1" }
        assertEquals("easy", p1.difficultyTag)
        assertEquals(1350, p1.lengthMeters)
        assertEquals(0.70f, p1.snowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, p1.snowConditionGrade)

        val p2 = snap.facilities.first { it.ref == "2" }
        assertEquals("intermediate", p2.difficultyTag)

        val p3 = snap.facilities.first { it.ref == "3" }
        assertEquals("advanced", p3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, p3.status) // sp-r off overrides
    }

    @Test
    fun `parses Malino Brdo bootstrap tables and homepage snow depth while skipping legend table`() {
        val statusHtml = """
            <table class="table">
              <thead><tr><th>Stav</th><th>Ozn.</th><th>Lanové dráhy</th><th>Kapacita</th><th>Dĺžka</th></tr></thead>
              <tbody>
                <tr><td><i class="fa fa-check-circle"></i></td><td>LD</td><td>Kabínková lanovka Hrabovo</td><td>1500</td><td>1770 m</td></tr>
                <tr><td><i class="fa fa-times-circle-o"></i></td><td>SL</td><td>Sedačková lanovka</td><td>2400</td><td>1150 m</td></tr>
              </tbody>
            </table>
            <table class="table">
              <thead><tr><th>Stav</th><th>Ozn.</th><th>Vleky</th><th>Kapacita</th><th>Dĺžka</th></tr></thead>
              <tbody>
                <tr><td><i class="fa fa-check-circle-o"></i></td><td>V1</td><td>Vlek Poma</td><td>800</td><td>450 m</td></tr>
              </tbody>
            </table>
            <table class="table">
              <thead><tr><th>Stav</th><th>Ozn.</th><th>Zjazdovky</th><th>Obtiažnosť</th><th>Prevýšenie</th><th>Dĺžka</th></tr></thead>
              <tbody>
                <tr><td><i class="fa fa-check-circle"></i></td><td>1</td><td>Majstrák</td><td><i class="fa fa-circle-o fa-2x lahk"></i></td><td>250 m</td><td>1100 m</td></tr>
                <tr><td><i class="fa fa-check-circle"></i></td><td>2</td><td>Vlčia</td><td><i class="fa fa-circle-o fa-2x stred"></i></td><td>320 m</td><td>1400 m</td></tr>
                <tr><td><i class="fa fa-times-circle"></i></td><td>3</td><td>Strmá</td><td><i class="fa fa-circle-o fa-2x"></i></td><td>280 m</td><td>750 m</td></tr>
              </tbody>
            </table>
            <table class="table">
              <thead><tr><th>Legenda</th><th>Popis</th></tr></thead>
              <tbody>
                <tr><td><i class="fa fa-circle-o fa-2x lahk"></i></td><td>Ľahká, Stredná, Ťažká, Umelé zasnežovanie</td></tr>
              </tbody>
            </table>
        """.trimIndent()
        val snowHtml = """
            <div class="inf-item skipark">Malinô Brdo <strong>65 cm</strong></div>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.MALINO_BRDO,
            statusPayload = statusHtml,
            snowPayload = snowHtml
        ).getOrThrow()

        assertEquals("Malinô Brdo – Ružomberok", snap.resortName)
        assertEquals(3, snap.totalLiftsCount)
        assertEquals(2, snap.openLiftsCount)
        assertEquals(3, snap.totalPistesCount) // Legend table skipped!
        assertEquals(2, snap.openPistesCount)
        assertEquals(0.65f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.65f, snap.maxSnowDepthMeters!!, 0.001f)

        val p1 = snap.facilities.first { it.ref == "1" }
        assertEquals("easy", p1.difficultyTag)
        assertEquals(1100, p1.lengthMeters)

        val p2 = snap.facilities.first { it.ref == "2" }
        assertEquals("intermediate", p2.difficultyTag)

        val p3 = snap.facilities.first { it.ref == "3" }
        assertEquals("advanced", p3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, p3.status)
    }

    @Test
    fun `parses Martinky dcf-table slopes lifts and snow depth in SI meters`() {
        val html = """
            <div id="snow-conditions"><p>85 CM</p></div>
            <table class="dcf-table">
              <thead><tr><th>Zjazdovka</th><th>Dĺžka</th><th>Obtiažnosť</th><th>Prevýšenie</th><th>Zasnežovanie</th><th>Šírka</th><th>Far. označenie</th><th>Stav</th></tr></thead>
              <tbody>
                <tr>
                  <th scope="row">Rekreačná</th>
                  <td>1150 m</td><td>ľahká</td><td>240 m</td><td>áno</td><td>40 m</td><td>modrá</td>
                  <td data-label="Stav">🟢 v prevádzke</td>
                </tr>
                <tr>
                  <th scope="row">Flochová</th>
                  <td>1300 m</td><td>stredne ťažká</td><td>290 m</td><td>áno</td><td>45 m</td><td>červená</td>
                  <td data-label="Stav">🟢</td>
                </tr>
                <tr>
                  <th scope="row">Javorina</th>
                  <td>800 m</td><td>ťažká</td><td>260 m</td><td>nie</td><td>35 m</td><td>čierna</td>
                  <td data-label="Stav">🔴 mimo prevádzky</td>
                </tr>
              </tbody>
            </table>
            <table class="dcf-table">
              <thead><tr><th>Lanovka / Vlek</th><th>Dĺžka</th><th>Prevýšenie</th><th>Kapacita</th><th>Typ</th><th>Rýchlosť</th><th>Čas</th><th>Stav</th></tr></thead>
              <tbody>
                <tr>
                  <th scope="row">6-sedačka</th>
                  <td>1380 m</td><td>280 m</td><td>2400</td><td>sedačková lanovka</td><td>5 m/s</td><td>5 min</td>
                  <td data-label="Stav">🟢</td>
                </tr>
                <tr>
                  <th scope="row">Vlek Javorina</th>
                  <td>750 m</td><td>210 m</td><td>900</td><td>vlek</td><td>3 m/s</td><td>4 min</td>
                  <td data-label="Stav">🔴</td>
                </tr>
              </tbody>
            </table>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.MARTINKY,
            statusPayload = html
        ).getOrThrow()

        assertEquals("Winter Park Martinky", snap.resortName)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(0.85f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.85f, snap.maxSnowDepthMeters!!, 0.001f)

        val p1 = snap.facilities.first { it.name == "Rekreačná" }
        assertEquals("easy", p1.difficultyTag)
        assertEquals(OperationalStatus.OPEN, p1.status)
        val p2 = snap.facilities.first { it.name == "Flochová" }
        assertEquals("intermediate", p2.difficultyTag)
        val p3 = snap.facilities.first { it.name == "Javorina" }
        assertEquals("advanced", p3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, p3.status)

        val lift1 = snap.facilities.first { it.name == "6-sedačka" }
        assertEquals(OsmFeatureKind.AERIALWAY, lift1.kind)
        assertEquals(OperationalStatus.OPEN, lift1.status)
        val lift2 = snap.facilities.first { it.name == "Vlek Javorina" }
        assertEquals(OsmFeatureKind.AERIALWAY, lift2.kind)
        assertEquals(OperationalStatus.CLOSED, lift2.status)

        // 0 CM snow must not produce 0.0m depth
        val zeroSnowSnap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.MARTINKY,
            statusPayload = html.replace("85 CM", "0 CM")
        ).getOrThrow()
        assertNull(zeroSnowSnap.minSnowDepthMeters)
    }

    @Test
    fun `parses Orava Snow Elementor loop items while skipping attractions and cross-country`() {
        val html = """
            <div class="e-loop-item type-lanovka">
              <h3 class="elementor-image-box-title">Sedačka Lehotská</h3>
              <div class="elementor-element elementor-widget prevadzka"><div class="elementor-widget-container">V PREVÁDZKE</div></div>
            </div>
            <div class="e-loop-item type-lanovka">
              <h3 class="elementor-image-box-title">Vlek Kohútik</h3>
              <div class="elementor-element elementor-widget prevadzka"><div class="elementor-widget-container">Mimo prevádzky</div></div>
            </div>
            <div class="e-loop-item type-zjazdovka">
              <div class="elementor-element elementor-widget elementor-widget-text-editor"><div class="elementor-widget-container">Lehotská I</div></div>
              <div class="elementor-element elementor-widget elementor-widget-text-editor narocnost"><div class="elementor-widget-container">Ľahká náročnosť</div></div>
              <div class="elementor-element elementor-widget elementor-widget-text-editor podmienky"><div class="elementor-widget-container">Veľmi dobré podmienky</div></div>
              <span class="elementor-icon-list-text">70 cm</span>
              <span class="elementor-icon-list-text">1250 m</span>
            </div>
            <div class="e-loop-item type-zjazdovka">
              <div class="elementor-element elementor-widget elementor-widget-text-editor"><div class="elementor-widget-container">Kohútik II</div></div>
              <div class="elementor-element elementor-widget elementor-widget-text-editor narocnost"><div class="elementor-widget-container">Stredná náročnosť</div></div>
              <div class="elementor-element elementor-widget elementor-widget-text-editor podmienky"><div class="elementor-widget-container">Dobré podmienky</div></div>
              <span class="elementor-icon-list-text">55 cm</span>
              <span class="elementor-icon-list-text">950 m</span>
            </div>
            <div class="e-loop-item type-zjazdovka">
              <div class="elementor-element elementor-widget elementor-widget-text-editor"><div class="elementor-widget-container">Čierna strmá</div></div>
              <div class="elementor-element elementor-widget elementor-widget-text-editor narocnost"><div class="elementor-widget-container">Ťažká náročnosť</div></div>
              <div class="elementor-element elementor-widget elementor-widget-text-editor podmienky"><div class="elementor-widget-container">Svah mimo prevádzky</div></div>
              <span class="elementor-icon-list-text">20 cm</span>
              <span class="elementor-icon-list-text">600 m</span>
            </div>
            <div class="e-loop-item type-atrakcia">
              <h3 class="elementor-image-box-title">Snowtubing</h3>
            </div>
            <div class="e-loop-item type-bezky">
              <div class="elementor-element elementor-widget elementor-widget-text-editor"><div class="elementor-widget-container">Bežkárske trate</div></div>
            </div>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.ORAVA_SNOW,
            statusPayload = html
        ).getOrThrow()

        assertEquals("Orava Snow", snap.resortName)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(3, snap.totalPistesCount) // type-atrakcia & type-bezky skipped!
        assertEquals(2, snap.openPistesCount)
        assertEquals(0.55f, snap.minSnowDepthMeters!!, 0.001f) // Computed from OPEN pistes
        assertEquals(0.70f, snap.maxSnowDepthMeters!!, 0.001f)

        val p1 = snap.facilities.first { it.name == "Lehotská I" }
        assertEquals("easy", p1.difficultyTag) // "Ľahká náročnosť" must NOT be hijacked by "narocn"
        assertEquals(0.70f, p1.snowDepthMeters!!, 0.001f)
        assertEquals(1250, p1.lengthMeters)
        assertEquals(SnowConditionGrade.VERY_GOOD, p1.snowConditionGrade)
        assertEquals(OperationalStatus.OPEN, p1.status)

        val p2 = snap.facilities.first { it.name == "Kohútik II" }
        assertEquals("intermediate", p2.difficultyTag) // "Stredná náročnosť"
        assertEquals(SnowConditionGrade.GOOD, p2.snowConditionGrade)

        val p3 = snap.facilities.first { it.name == "Čierna strmá" }
        assertEquals("advanced", p3.difficultyTag) // "Ťažká náročnosť"
        assertEquals(OperationalStatus.CLOSED, p3.status)
        assertEquals(0.20f, p3.snowDepthMeters!!, 0.001f)

        assertEquals("easy", SlovakHtmlResortStatusParser.parseSlovakDifficulty("Ľahká náročnosť"))
        assertEquals("intermediate", SlovakHtmlResortStatusParser.parseSlovakDifficulty("Stredná náročnosť"))
        assertEquals("advanced", SlovakHtmlResortStatusParser.parseSlovakDifficulty("Ťažká náročnosť"))
    }

    @Test
    fun `parses Valcianska snow depth lifts and slopes including open-wrapper-2 with Otvorene while skipping cross-country`() {
        val html = """
            <div class="snow-box">
              <p class="title-wrapper">Výška snehu</p>
              <p class="value-wrapper">55 cm</p>
            </div>
            <div class="table-row-wrapper">
              <p class="title-wrapper">1 - Rodinná</p>
              <p class="difficulty-wrapper difficulty-1">Ľahká</p>
              <p class="dlzka-wrapper">1250 m</p>
              <p class="open-wrapper open-wrapper-2">Otvorené</p>
            </div>
            <div class="table-row-wrapper">
              <p class="title-wrapper">2 - Športová</p>
              <p class="difficulty-wrapper difficulty-2">Stredná</p>
              <p class="dlzka-wrapper">950 m</p>
              <p class="open-wrapper open-wrapper-1">Otvorené</p>
            </div>
            <div class="table-row-wrapper">
              <p class="title-wrapper">3 - Čierna</p>
              <p class="difficulty-wrapper difficulty-3">Ťažká</p>
              <p class="dlzka-wrapper">700 m</p>
              <p class="open-wrapper open-wrapper-2">Zatvorené</p>
            </div>
            <div class="table-row-wrapper">
              <p class="title-wrapper">A - 4-sedačka Yetiland</p>
              <p class="capacity-wrapper">2400 os/h</p>
              <p class="dlzka-wrapper">1180 m</p>
              <p class="open-wrapper open-wrapper-1">Otvorené</p>
            </div>
            <div class="table-row-wrapper">
              <p class="title-wrapper">B - Vlek Lomník</p>
              <p class="capacity-wrapper">900 os/h</p>
              <p class="dlzka-wrapper">500 m</p>
              <p class="open-wrapper open-wrapper-2">Zatvorené</p>
            </div>
            <div class="table-row-wrapper">
              <p class="title-wrapper">Bežecký okruh Okolie strediska</p>
              <p class="status-wrapper">Upravené</p>
              <p class="open-wrapper open-wrapper-1">Otvorené</p>
            </div>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.VALCIANSKA,
            statusPayload = html
        ).getOrThrow()

        assertEquals("Snowland Valčianska dolina", snap.resortName)
        assertEquals(3, snap.totalPistesCount) // Cross-country row skipped!
        assertEquals(2, snap.openPistesCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(0.55f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.55f, snap.maxSnowDepthMeters!!, 0.001f)

        val p1 = snap.facilities.first { it.ref == "1" }
        assertEquals("Rodinná", p1.name)
        assertEquals("easy", p1.difficultyTag)
        assertEquals(OperationalStatus.OPEN, p1.status) // Otvorené text wins over open-wrapper-2!
        assertEquals(1250, p1.lengthMeters)

        val p2 = snap.facilities.first { it.ref == "2" }
        assertEquals("intermediate", p2.difficultyTag)

        val p3 = snap.facilities.first { it.ref == "3" }
        assertEquals("advanced", p3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, p3.status)

        val liftA = snap.facilities.first { it.ref == "A" }
        assertEquals(OsmFeatureKind.AERIALWAY, liftA.kind)
        assertEquals(OperationalStatus.OPEN, liftA.status)
    }

    @Test
    fun `parses Telgart Webflow CMS panels respecting w-condition-invisible and SI snow depth`() {
        val html = """
            <div class="slopes-status_card">
              <span class="slopes-status_value">60 cm</span> výška snehu
            </div>
            <div data-panel="zjazdovky" class="slopes_panel">
              <div data-difficulty="ľahká" role="listitem" class="slopes_row w-dyn-item">
                <div class="slopes_row-name">Stodolisko</div>
                <div class="slopes_row-meta">
                  <div class="slopes_length">1500 m</div>
                  <div class="slopes_status">
                    <div class="slopes_badge">Otvorená</div>
                    <div class="slopes_badge is-closed w-condition-invisible">Zatvorená</div>
                  </div>
                </div>
              </div>
              <div data-difficulty="stredne ťažká" role="listitem" class="slopes_row w-dyn-item">
                <div class="slopes_row-name">Tresník I</div>
                <div class="slopes_row-meta">
                  <div class="slopes_length">1250 m</div>
                  <div class="slopes_status">
                    <div class="slopes_badge">Otvorená</div>
                    <div class="slopes_badge is-closed w-condition-invisible">Zatvorená</div>
                  </div>
                </div>
              </div>
              <div data-difficulty="ťažká" role="listitem" class="slopes_row w-dyn-item">
                <div class="slopes_row-name">Tresník II</div>
                <div class="slopes_row-meta">
                  <div class="slopes_length">900 m</div>
                  <div class="slopes_status">
                    <div class="slopes_badge w-condition-invisible">Otvorená</div>
                    <div class="slopes_badge is-closed">Zatvorená</div>
                  </div>
                </div>
              </div>
            </div>
            <div data-panel="vleky" class="slopes_panel">
              <div role="listitem" class="slopes_row w-dyn-item">
                <div class="slopes_row-name">Vlek Tresník I</div>
                <div class="slopes_row-meta">
                  <div class="slopes_length">1200 m</div>
                  <div class="slopes_status">
                    <div class="slopes_badge">V prevádzke</div>
                    <div class="slopes_badge is-closed w-condition-invisible">Mimo prevádzky</div>
                  </div>
                </div>
              </div>
              <div role="listitem" class="slopes_row w-dyn-item">
                <div class="slopes_row-name">Vlek Stodolisko</div>
                <div class="slopes_row-meta">
                  <div class="slopes_length">700 m</div>
                  <div class="slopes_status">
                    <div class="slopes_badge w-condition-invisible">V prevádzke</div>
                    <div class="slopes_badge is-closed">Mimo prevádzky</div>
                  </div>
                </div>
              </div>
            </div>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseResort(
            key = SlovakHtmlResortKey.TELGART,
            statusPayload = html
        ).getOrThrow()

        assertEquals("Ski Telgárt", snap.resortName)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(2, snap.openPistesCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(0.60f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.60f, snap.maxSnowDepthMeters!!, 0.001f)

        val p1 = snap.facilities.first { it.name == "Stodolisko" }
        assertEquals("easy", p1.difficultyTag)
        assertEquals(OperationalStatus.OPEN, p1.status)
        assertEquals(1500, p1.lengthMeters)

        val p2 = snap.facilities.first { it.name == "Tresník I" }
        assertEquals("intermediate", p2.difficultyTag)
        assertEquals(OperationalStatus.OPEN, p2.status)

        val p3 = snap.facilities.first { it.name == "Tresník II" }
        assertEquals("advanced", p3.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, p3.status)

        val lift1 = snap.facilities.first { it.name == "Vlek Tresník I" }
        assertEquals(OsmFeatureKind.AERIALWAY, lift1.kind)
        assertEquals(OperationalStatus.OPEN, lift1.status)

        val lift2 = snap.facilities.first { it.name == "Vlek Stodolisko" }
        assertEquals(OsmFeatureKind.AERIALWAY, lift2.kind)
        assertEquals(OperationalStatus.CLOSED, lift2.status)
        assertTrue(snap.facilities.none { it.status == OperationalStatus.UNKNOWN })
    }

    @Test
    fun `parses Vratna 3-sector HolidayInfo HTML with deduplication difficulty mapping and SI snow depth`() {
        val pasekyHtml = """
            <div class="snow-summary"><span>Sneh:</span> <strong>50 cm</strong></div>
            <div id="detail-Downhill-8-paseky-i" class="im-item" style="display:none;" data-obj-type="Downhill" data-obj-id="8-paseky-i">
              <span class="diff easy-medium" title="Stredná"></span>
              <span class="title">8 - Paseky I</span>
              <table>
                <tr><th>Dĺžka:</th><td>1550 m</td></tr>
                <tr><th>Prevýšenie:</th><td>395 m</td></tr>
                <tr><th>Prevádzka:</th><td>Otvorené</td></tr>
              </table>
            </div>
            <div id="detail-Lift-h-paseky-i-4-sedacka" class="im-item" style="display:none;" data-obj-type="Lift" data-obj-id="h-paseky-i-4-sedacka">
              <img src="/img/lift.png" alt="4-sedačka" />
              <span class="title">H - Paseky I., 4-sedačka</span>
              <table>
                <tr><th>Dĺžka:</th><td>1304 m</td></tr>
                <tr><th>Kapacita:</th><td>2034 os/hod</td></tr>
                <tr><th>Prevádzka:</th><td>Otvorené</td></tr>
              </table>
            </div>
        """.trimIndent()

        val chlebHtml = """
            <table><tr><th>Sneh:</th><td>85 cm</td></tr></table>
            <div id="detail-Downhill-11-turisticka" class="im-item" style="display:none;" data-obj-type="Downhill" data-obj-id="11-turisticka">
              <span class="diff difficult"></span>
              <span>11 - Turistická Chleb</span>
              <table>
                <tr><th>Dĺžka:</th><td>2000 m</td></tr>
                <tr><th>Prevádzka:</th><td>Otvorené</td></tr>
              </table>
            </div>
            <div id="detail-Lift-k-chleb-kabinka" class="im-item" style="display:none;" data-obj-type="Lift" data-obj-id="k-chleb-kabinka">
              <img src="/img/gondola.png" alt="Kabínka" />
              <span>K - Chleb, 8-kabínka</span>
              <table>
                <tr><th>Dĺžka:</th><td>1860 m</td></tr>
                <tr><th>Prevádzka:</th><td>Otvorené</td></tr>
              </table>
            </div>
            <div id="detail-Downhill-8-paseky-i-dup" class="im-item" style="display:none;" data-obj-type="Downhill" data-obj-id="8-paseky-i">
              <span class="diff easy-medium"></span>
              <span>8 - Paseky I</span>
              <table>
                <tr><th>Dĺžka:</th><td>1550 m</td></tr>
                <tr><th>Prevádzka:</th><td>Otvorené</td></tr>
              </table>
            </div>
        """.trimIndent()

        val poludnovyGrunHtml = """
            <div class="weather-box">Výška snehu: 60 cm</div>
            <div id="detail-Downhill-1-poludnovy" class="im-item" style="display:none;" data-obj-type="Downhill" data-obj-id="1-poludnovy">
              <span class="diff easy"></span>
              <span>1 - Poludňový grúň</span>
              <table>
                <tr><th>Dĺžka:</th><td>900 m</td></tr>
                <tr><th>Prevádzka:</th><td>Zatvorené</td></tr>
              </table>
            </div>
            <div id="detail-Lift-b-grun-vlek" class="im-item" style="display:none;" data-obj-type="Lift" data-obj-id="b-grun-vlek">
              <img src="/img/tbar.png" alt="Vlek" />
              <span>B - Poludňový grúň, vlek</span>
              <table>
                <tr><th>Dĺžka:</th><td>620 m</td></tr>
                <tr><th>Prevádzka:</th><td>Mimo prevádzky</td></tr>
              </table>
            </div>
        """.trimIndent()

        val snap = SlovakHtmlResortStatusParser.parseVratnaHolidayInfo(
            pasekyHtml = pasekyHtml,
            chlebHtml = chlebHtml,
            poludnovyGrunHtml = poludnovyGrunHtml,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Vrátna Malá Fatra", snap.resortName)
        assertEquals("Vrátna Malá Fatra (holidayinfo.sk)", snap.providerName)
        assertTrue(snap.isLiveOperatorFeed)
        assertEquals(3, snap.totalPistesCount) // Duplicate "8 - Paseky I" deduplicated!
        assertEquals(2, snap.openPistesCount)
        assertEquals(3, snap.totalLiftsCount)
        assertEquals(2, snap.openLiftsCount)
        assertEquals(0.50f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.85f, snap.maxSnowDepthMeters!!, 0.001f)

        val pasekySlope = snap.facilities.first { it.kind == OsmFeatureKind.PISTE && it.ref == "8" }
        assertEquals("Paseky I", pasekySlope.name)
        assertEquals("intermediate", pasekySlope.difficultyTag)
        assertEquals(1550, pasekySlope.lengthMeters)
        assertEquals(OperationalStatus.OPEN, pasekySlope.status)
        assertEquals(0.50f, pasekySlope.snowDepthMeters!!, 0.001f)

        val chlebSlope = snap.facilities.first { it.kind == OsmFeatureKind.PISTE && it.ref == "11" }
        assertEquals("Turistická Chleb", chlebSlope.name)
        assertEquals("advanced", chlebSlope.difficultyTag)
        assertEquals(2000, chlebSlope.lengthMeters)
        assertEquals(OperationalStatus.OPEN, chlebSlope.status)
        assertEquals(0.85f, chlebSlope.snowDepthMeters!!, 0.001f)

        val grunSlope = snap.facilities.first { it.kind == OsmFeatureKind.PISTE && it.ref == "1" }
        assertEquals("Poludňový grúň", grunSlope.name)
        assertEquals("easy", grunSlope.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, grunSlope.status)

        val pasekyLift = snap.facilities.first { it.kind == OsmFeatureKind.AERIALWAY && it.ref == "H" }
        assertEquals("Paseky I., 4-sedačka", pasekyLift.name)
        assertEquals(1304, pasekyLift.lengthMeters)
        assertEquals(OperationalStatus.OPEN, pasekyLift.status)

        val grunLift = snap.facilities.first { it.kind == OsmFeatureKind.AERIALWAY && it.ref == "B" }
        assertEquals(OperationalStatus.CLOSED, grunLift.status)

        // Partial resilience: single sector only (e.g. Poludňový grúň only) still succeeds
        val grunOnly = SlovakHtmlResortStatusParser.parseVratnaHolidayInfo(
            pasekyHtml = null,
            chlebHtml = null,
            poludnovyGrunHtml = poludnovyGrunHtml
        ).getOrThrow()
        assertEquals(1, grunOnly.totalPistesCount)
        assertEquals(1, grunOnly.totalLiftsCount)
        assertEquals(0.60f, grunOnly.minSnowDepthMeters!!, 0.001f)

        // Zero facilities -> Result.failure
        assertTrue(SlovakHtmlResortStatusParser.parseVratnaHolidayInfo(null, "", "<html>no items</html>").isFailure)
    }

    @Test
    fun `never crashes on malformed empty or zero-facility payloads and returns failure`() {
        assertEquals(11, SlovakHtmlResortKey.entries.size)
        for (key in SlovakHtmlResortKey.entries) {
            assertTrue(SlovakHtmlResortStatusParser.parseResort(key, "").isFailure, "Empty payload for $key")
            assertTrue(
                SlovakHtmlResortStatusParser.parseResort(key, "   \n\t  ", "   ").isFailure,
                "Blank payloads for $key"
            )
            assertTrue(
                SlovakHtmlResortStatusParser.parseResort(key, "<html><body><div class=\"broken\">no data").isFailure,
                "Malformed HTML for $key"
            )
            assertTrue(
                SlovakHtmlResortStatusParser.parseResort(
                    key,
                    "<table><tr><th>Unrelated</th></tr><tr><td>Nothing</td></tr></table>"
                ).isFailure,
                "Zero-facility HTML for $key"
            )
        }
    }
}
