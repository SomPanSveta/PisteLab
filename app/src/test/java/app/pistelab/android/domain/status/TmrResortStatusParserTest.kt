package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.slovakia.TmrResortKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TmrResortStatusParserTest {

    private val sampleJasnaLiftsHtml = """
        <table class="contenttable table_api" id="lanovky_table">
        <tbody>
        <tr id="item_1001">
            <td class="stav"><img src="/data-cube/lanovky/prev1.png" alt="Open" title="Open"></td>
            <td class="typ"><img src="/data-cube/lanovky/vl3.png" alt="Kabínková lanovka" title="Kabínková lanovka"></td>
            <td class="cislo"><span>A1</span></td>
            <td class="name">Priehyba - Chopok</td>
            <td class="number">2130</td>
            <td class="number">655</td>
            <td class="number">1349</td>
            <td class="number">2004</td>
            <td class="number">2480</td>
            <td class="number">5-10 min</td>
        </tr>
        <tr id="item_1002">
            <td class="stav"><img src="/data-cube/lanovky/prev3.png" alt="Closed" title="Closed"></td>
            <td class="typ"><img src="/data-cube/lanovky/vl2.png" alt="Sedačková lanovka"></td>
            <td class="cislo"><span>B1</span></td>
            <td class="name">Záhradky - Priehyba</td>
            <td class="number">1320</td>
            <td class="number">320</td>
            <td class="number">1028</td>
            <td class="number">1348</td>
            <td class="number">2400</td>
            <td class="number">-&nbsp;</td>
        </tr>
        <tr id="item_1003">
            <td class="stav"><img src="/data-cube/lanovky/prev4.png" alt="Wind hold" title="Vietor"></td>
            <td class="typ"><img src="/data-cube/lanovky/vl3.png" alt="Kabínková lanovka"></td>
            <td class="cislo"><span>A2</span></td>
            <td class="name">Kosodrevina - Chopok</td>
            <td class="number">1433</td>
            <td class="number">516</td>
            <td class="number">1488</td>
            <td class="number">2004</td>
            <td class="number">2800</td>
            <td class="number">15+ min</td>
        </tr>
        </tbody>
        </table>
    """.trimIndent()

    private val sampleJasnaSlopesHtml = """
        <table class="contenttable table_api" id="zjazdovky_table">
        <tbody>
        <tr id="item_1307">
            <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Open" title="Open"></td>
            <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz2.png" alt="Medium" title="Medium"></td>
            <td class="cislo"><span>1a</span></td>
            <td>Vrcholová Chopok - Luková</td>
            <td class="snow"></td>
            <td><img src="/data-cube/zjazdovky/snow_1.png" title="Very good" /></td>
            <td class="number">95</td>
            <td class="number">1300</td>
            <td class="number">354</td>
            <td class="number">2004</td>
            <td class="number">1650</td>
        </tr>
        <tr id="item_1308">
            <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Open" title="Open"></td>
            <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz1.png" alt="Easy" title="Easy"></td>
            <td class="cislo"><span>13</span></td>
            <td>Biela Púť</td>
            <td class="snow"></td>
            <td><img src="/data-cube/zjazdovky/snow_2.png" title="Good" /></td>
            <td class="number">60</td>
            <td class="number">970</td>
            <td class="number">109</td>
            <td class="number">1226</td>
            <td class="number">1117</td>
        </tr>
        <tr id="item_1309">
            <td class="stav status-2"><img src="/data-cube/zjazdovky/prev2.png" alt="Closed" title="Closed"></td>
            <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz3.png" alt="Most difficult" title="Most difficult"></td>
            <td class="cislo"><span>3</span></td>
            <td>Spravedlivá &amp; Slalom</td>
            <td class="snow"></td>
            <td><img src="/data-cube/zjazdovky/snow_4.png" title="Unsuitable" /></td>
            <td class="number">0</td>
            <td class="number">1120</td>
            <td class="number">390</td>
            <td class="number">1650</td>
            <td class="number">1260</td>
        </tr>
        </tbody>
        </table>
    """.trimIndent()

    private val sampleVtLiftsHtml = """
        <table class="contenttable table_api" id="lanovky_table">
        <tbody>
        <tr class="title"><td></td><td></td><td colspan="9">Štrbské Pleso</td></tr>
        <tr id="item_1009">
            <td class="stav"><img src="/data-cube/lanovky/prev1.png" alt="Open" title="Open"></td>
            <td class="typ"><img src="/data-cube/lanovky/vl2.png" alt="Sedačková lanovka"></td>
            <td class="cislo"><span>A</span></td>
            <td class="name">Solisko Expres</td>
            <td class="number">2030</td>
            <td class="number">428</td>
            <td class="number">1386</td>
            <td class="number">1814</td>
            <td class="number">1600</td>
            <td class="number">do 5 min</td>
        </tr>
        <tr class="title"><td></td><td></td><td colspan="9">Tatranská Lomnica</td></tr>
        <tr id="item_2001">
            <td class="stav"><img src="/data-cube/lanovky/prev1.png" alt="Open" title="Open"></td>
            <td class="typ"><img src="/data-cube/lanovky/vl2.png" alt="Sedačková lanovka"></td>
            <td class="cislo"><span>F</span></td>
            <td class="name">Skalnaté pleso - Lomnické sedlo</td>
            <td class="number">1139</td>
            <td class="number">409</td>
            <td class="number">1773</td>
            <td class="number">2182</td>
            <td class="number">900</td>
            <td class="number">5 min</td>
        </tr>
        <tr class="title"><td></td><td></td><td colspan="9">Starý Smokovec</td></tr>
        <tr id="item_3001">
            <td class="stav"><img src="/data-cube/lanovky/prev3.png" alt="Closed" title="Closed"></td>
            <td class="typ"><img src="/data-cube/lanovky/vl7.png" alt="Pozemná lanovka"></td>
            <td class="cislo"><span>A</span></td>
            <td class="name">Starý Smokovec - Hrebienok</td>
            <td class="number">1937</td>
            <td class="number">247</td>
            <td class="number">1025</td>
            <td class="number">1272</td>
            <td class="number">1600</td>
            <td class="number">-</td>
        </tr>
        </tbody>
        </table>
    """.trimIndent()

    private val sampleVtSlopesHtml = """
        <table class="contenttable table_api" id="zjazdovky_table">
        <tbody>
        <tr class="title"><td></td><td></td><td colspan="9">Štrbské Pleso</td></tr>
        <tr id="item_1329">
            <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Open" title="Open"></td>
            <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz2.png" alt="Medium"></td>
            <td class="cislo"><span>1</span></td>
            <td>Solisko</td>
            <td class="snow"></td>
            <td><img src="/data-cube/zjazdovky/snow_1.png" title="Very good" /></td>
            <td class="number">80</td>
            <td class="number">2500</td>
            <td class="number">279</td>
            <td class="number">1811</td>
            <td class="number">1532</td>
        </tr>
        <tr class="title"><td></td><td></td><td colspan="9">Tatranská Lomnica</td></tr>
        <tr id="item_1401">
            <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Open" title="Open"></td>
            <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz3.png" alt="Most difficult"></td>
            <td class="cislo"><span>1</span></td>
            <td>Lomnické sedlo</td>
            <td class="snow"></td>
            <td><img src="/data-cube/zjazdovky/snow_2.png" title="Good" /></td>
            <td class="number">110</td>
            <td class="number">1240</td>
            <td class="number">410</td>
            <td class="number">2190</td>
            <td class="number">1780</td>
        </tr>
        </tbody>
        </table>
    """.trimIndent()

    @Test
    fun `parses Jasna lifts and slopes with SI snow depth conditions wait times and difficulty tags`() {
        val result = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.JASNA,
            liftsHtml = sampleJasnaLiftsHtml,
            slopesHtml = sampleJasnaSlopesHtml,
            fetchedAtEpochMs = 1_765_700_000_000L
        )
        assertTrue(result.isSuccess)
        val snap = result.getOrThrow()

        assertTrue(snap.isLiveOperatorFeed)
        assertEquals("TMR Live (jasna.sk)", snap.providerName)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(3, snap.totalLiftsCount)
        assertEquals(2, snap.openPistesCount)
        assertEquals(3, snap.totalPistesCount)
        assertEquals(1, snap.windHoldCount)
        assertEquals(0.95f, snap.maxSnowDepthMeters!!, 0.001f)
        assertEquals(0.60f, snap.minSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, snap.bestSnowConditionGrade)
        assertEquals(10, snap.maxWaitTimeMinutes)

        val a1 = snap.facilities.first { it.ref == "A1" }
        assertEquals(OperationalStatus.OPEN, a1.status)
        assertEquals(5, a1.waitTimeMinMinutes)
        assertEquals(10, a1.waitTimeMaxMinutes)
        assertFalse(a1.waitTimeIsPlus)
        assertEquals(2130, a1.lengthMeters)
        assertEquals(2004, a1.topElevationMeters)
        assertEquals(1349, a1.baseElevationMeters)

        val a2 = snap.facilities.first { it.ref == "A2" }
        assertEquals(OperationalStatus.WIND_HOLD, a2.status)
        assertEquals(15, a2.waitTimeMinMinutes)
        assertTrue(a2.waitTimeIsPlus)

        val slope1a = snap.facilities.first { it.ref == "1a" }
        assertEquals(OsmFeatureKind.PISTE, slope1a.kind)
        assertEquals(OperationalStatus.OPEN, slope1a.status)
        assertEquals("intermediate", slope1a.difficultyTag)
        assertEquals(0.95f, slope1a.snowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, slope1a.snowConditionGrade)

        val slope3 = snap.facilities.first { it.ref == "3" }
        assertEquals("Spravedlivá & Slalom", slope3.name)
        assertEquals(OperationalStatus.CLOSED, slope3.status)
        assertEquals("advanced", slope3.difficultyTag)
        assertNull(slope3.snowDepthMeters) // 0 cm ignored as no skiable snow depth
        assertEquals(SnowConditionGrade.UNSUITABLE, slope3.snowConditionGrade)
    }

    @Test
    fun `splits Vysoke Tatry multi-resort tables cleanly without cross-resort leakage`() {
        val sp = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.STRBSKE_PLESO,
            liftsHtml = sampleVtLiftsHtml,
            slopesHtml = sampleVtSlopesHtml
        ).getOrThrow()
        assertEquals(1, sp.totalLiftsCount)
        assertEquals(1, sp.totalPistesCount)
        assertEquals("Solisko Expres", sp.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }.name)
        assertEquals(0, sp.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }.waitTimeMinMinutes)
        assertEquals(5, sp.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }.waitTimeMaxMinutes)
        assertEquals("Solisko", sp.facilities.first { it.kind == OsmFeatureKind.PISTE }.name)
        assertEquals(0.80f, sp.maxSnowDepthMeters!!, 0.001f)

        val tl = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.TATRANSKA_LOMNICA,
            liftsHtml = sampleVtLiftsHtml,
            slopesHtml = sampleVtSlopesHtml
        ).getOrThrow()
        assertEquals(1, tl.totalLiftsCount)
        assertEquals(1, tl.totalPistesCount)
        assertEquals("Skalnaté pleso - Lomnické sedlo", tl.facilities.first { it.kind == OsmFeatureKind.AERIALWAY }.name)
        assertEquals(5, tl.maxWaitTimeMinutes)
        assertEquals("Lomnické sedlo", tl.facilities.first { it.kind == OsmFeatureKind.PISTE }.name)
        assertEquals(1.10f, tl.maxSnowDepthMeters!!, 0.001f)

        val ss = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.STARY_SMOKOVEC,
            liftsHtml = sampleVtLiftsHtml,
            slopesHtml = sampleVtSlopesHtml
        ).getOrThrow()
        assertEquals(1, ss.totalLiftsCount)
        assertEquals(0, ss.openLiftsCount)
        assertEquals(0, ss.totalPistesCount)
    }

    @Test
    fun `supports partial table availability and rejects empty or malformed HTML`() {
        val liftsOnly = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.JASNA,
            liftsHtml = sampleJasnaLiftsHtml,
            slopesHtml = null
        )
        assertTrue(liftsOnly.isSuccess)
        assertEquals(3, liftsOnly.getOrThrow().totalLiftsCount)
        assertEquals(0, liftsOnly.getOrThrow().totalPistesCount)

        val empty = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.JASNA,
            liftsHtml = "",
            slopesHtml = "<html><body>no table</body></html>"
        )
        assertTrue(empty.isFailure)
    }

    @Test
    fun `parsed TMR Jasna and Strbske Pleso facilities match realistic OSM features`() {
        val jasnaSnap = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.JASNA,
            liftsHtml = sampleJasnaLiftsHtml,
            slopesHtml = sampleJasnaSlopesHtml
        ).getOrThrow()

        val osmDataset = OsmAreaDataset(
            resortName = "Jasná",
            features = listOf(
                OsmFeature(
                    osmFeatureId = "way/101",
                    kind = OsmFeatureKind.AERIALWAY,
                    displayName = "A1 Funitel Priehyba - Chopok",
                    ref = "A1",
                    polyline = listOf(GeoCoordinate(48.95, 19.59), GeoCoordinate(48.94, 19.59))
                ),
                OsmFeature(
                    osmFeatureId = "way/202",
                    kind = OsmFeatureKind.PISTE,
                    displayName = "13 Biela Púť",
                    ref = "13",
                    rawPisteDifficulty = "easy",
                    polyline = listOf(GeoCoordinate(48.96, 19.58), GeoCoordinate(48.97, 19.58))
                )
            )
        )

        val matched = LiveStatusFeatureMatcher.matchDataset(osmDataset, jasnaSnap.facilities)
        assertEquals(2, matched.size)
        val matchedLift = matched.firstOrNull { it.osmFeature.osmFeatureId == "way/101" }
        assertNotNull(matchedLift)
        assertEquals(OperationalStatus.OPEN, matchedLift!!.facilityStatus.status)
        assertEquals(10, matchedLift.facilityStatus.waitTimeMaxMinutes)

        val matchedSlope = matched.firstOrNull { it.osmFeature.osmFeatureId == "way/202" }
        assertNotNull(matchedSlope)
        assertEquals(0.60f, matchedSlope!!.facilityStatus.snowDepthMeters!!, 0.001f)
    }

    @Test
    fun `section filter strictly drops rows appearing before section header or in unheaded tables`() {
        val unheadedTable = """
            <table><tbody>
            <tr>
                <td class="stav"><img src="/lanovky/prev1.png" alt="Open"></td>
                <td class="typ"></td>
                <td class="cislo"><span>A</span></td>
                <td class="name">Solisko Expres</td>
                <td class="number">2030</td>
                <td class="number">428</td>
                <td class="number">1386</td>
                <td class="number">1814</td>
                <td class="number">1600</td>
                <td class="number">-</td>
            </tr>
            </tbody></table>
        """.trimIndent()
        val leaked = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.TATRANSKA_LOMNICA,
            liftsHtml = unheadedTable,
            slopesHtml = null
        )
        assertTrue(leaked.isFailure, "Rows without matching section header must never leak into sub-resort")

        val prefacedTable = """
            <table><tbody>
            <tr>
                <td class="stav"><img src="/lanovky/prev1.png" alt="Open"></td>
                <td class="typ"></td>
                <td class="cislo"><span>X</span></td>
                <td class="name">Orphan Pre-Header Lift</td>
                <td class="number">1000</td>
                <td class="number">200</td>
                <td class="number">1000</td>
                <td class="number">1200</td>
                <td class="number">1000</td>
                <td class="number">-</td>
            </tr>
            <tr class="title"><td></td><td></td><td colspan="9">Tatranská Lomnica</td></tr>
            <tr>
                <td class="stav"><img src="/lanovky/prev1.png" alt="Open"></td>
                <td class="typ"></td>
                <td class="cislo"><span>B</span></td>
                <td class="name">Štart - Skalnaté pleso</td>
                <td class="number">2000</td>
                <td class="number">580</td>
                <td class="number">1173</td>
                <td class="number">1751</td>
                <td class="number">2400</td>
                <td class="number">-</td>
            </tr>
            </tbody></table>
        """.trimIndent()
        val tl = TmrResortStatusParser.parseTmrResort(
            resortKey = TmrResortKey.TATRANSKA_LOMNICA,
            liftsHtml = prefacedTable,
            slopesHtml = null
        ).getOrThrow()
        assertEquals(1, tl.totalLiftsCount)
        assertEquals("Štart - Skalnaté pleso", tl.facilities.single().name)
    }

    @Test
    fun `matches commercial slope renames sponsor suffixes and single-letter VT lift refs cleanly`() {
        val jasnaFacilities = listOf(
            LiveFacilityStatus(
                name = "Petra Vlhová",
                ref = "1",
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.CLOSED,
                sourceName = "TMR Live (jasna.sk)"
            ),
            LiveFacilityStatus(
                name = "Grand - Brhliská (T5G SUPERJET)",
                ref = "A3",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN,
                sourceName = "TMR Live (jasna.sk)"
            ),
            LiveFacilityStatus(
                name = "Chaletová (Vrchol zábavy)",
                ref = "10",
                kind = OsmFeatureKind.PISTE,
                status = OperationalStatus.OPEN,
                snowDepthMeters = 0.40f,
                sourceName = "TMR Live (jasna.sk)"
            )
        )
        val jasnaOsm = OsmAreaDataset(
            resortName = "Jasná",
            features = listOf(
                OsmFeature(
                    osmFeatureId = "way/1",
                    kind = OsmFeatureKind.PISTE,
                    displayName = "1 Pretekárska",
                    ref = "1",
                    polyline = listOf(GeoCoordinate(48.95, 19.59), GeoCoordinate(48.96, 19.59))
                ),
                OsmFeature(
                    osmFeatureId = "way/2",
                    kind = OsmFeatureKind.AERIALWAY,
                    displayName = "Grand - Brhliská",
                    ref = null,
                    polyline = listOf(GeoCoordinate(48.96, 19.58), GeoCoordinate(48.97, 19.58))
                ),
                OsmFeature(
                    osmFeatureId = "way/3",
                    kind = OsmFeatureKind.PISTE,
                    displayName = "Chaletová",
                    ref = null,
                    polyline = listOf(GeoCoordinate(48.96, 19.58), GeoCoordinate(48.965, 19.58))
                )
            )
        )
        val matchedJasna = LiveStatusFeatureMatcher.matchDataset(jasnaOsm, jasnaFacilities)
            .associateBy { it.osmFeature.osmFeatureId }
        assertEquals(OperationalStatus.CLOSED, matchedJasna["way/1"]?.facilityStatus?.status)
        assertEquals("Petra Vlhová", matchedJasna["way/1"]?.facilityStatus?.name)
        assertEquals(OperationalStatus.OPEN, matchedJasna["way/2"]?.facilityStatus?.status)
        assertEquals("A3", matchedJasna["way/2"]?.facilityStatus?.ref)
        assertEquals(0.40f, matchedJasna["way/3"]?.facilityStatus?.snowDepthMeters!!, 0.001f)

        // Single-letter VT lift refs distinguish parallel lifts with identical names ("A" vs "F")
        val vtFacilities = listOf(
            LiveFacilityStatus(
                name = "Tatranská Lomnica - Štart",
                ref = "A",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.OPEN
            ),
            LiveFacilityStatus(
                name = "Tatranská Lomnica - Štart",
                ref = "F",
                kind = OsmFeatureKind.AERIALWAY,
                status = OperationalStatus.CLOSED
            )
        )
        val matchedF = LiveStatusFeatureMatcher.findBestStatusMatch(
            kind = OsmFeatureKind.AERIALWAY,
            rawName = "F Tatranská Lomnica - Štart",
            rawRef = null,
            facilities = vtFacilities
        )
        assertNotNull(matchedF)
        assertEquals("F", matchedF!!.ref)
        assertEquals(OperationalStatus.CLOSED, matchedF.status)

        // Multi-sector ambiguous numeric ref ("1 Panorama" + "1 Turisticka") must NOT match unrelated "1 Random"
        val ambiguousFeed = listOf(
            LiveFacilityStatus(name = "Panorama", ref = "1", kind = OsmFeatureKind.PISTE, status = OperationalStatus.OPEN),
            LiveFacilityStatus(name = "Turistická", ref = "1", kind = OsmFeatureKind.PISTE, status = OperationalStatus.CLOSED)
        )
        assertNull(
            LiveStatusFeatureMatcher.findBestStatusMatch(
                kind = OsmFeatureKind.PISTE,
                rawName = "Random Trail",
                rawRef = "1",
                facilities = ambiguousFeed
            )
        )
    }
}
