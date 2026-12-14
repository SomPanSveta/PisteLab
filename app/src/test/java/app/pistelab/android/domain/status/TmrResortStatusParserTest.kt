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

    @Test
    fun `parses Spindleruv Mlyn 9-column lifts without wait times and Open restricted slopes`() {
        val spindlLiftsHtml = """
            <table class="contenttable table_api" id="lanovky_table">
            <tbody>
            <tr id="item_2453">
                <td class="stav"><img src="/typo3conf/ext/tmr/Resources/Public/Images/Sites/global/data-cube/lanovky/prev1.png" alt="Open" title="Open"></td>
                <td class="typ"><img src="/typo3conf/ext/tmr/Resources/Public/Images/Sites/global/data-cube/lanovky/vl2.png" alt="Sedačková lanovka"></td>
                <td class="cislo"><span>A</span></td>
                <td class="name">
                    Audi Line Přehradní
                </td>
                <td class="number">1415</td>
                <td class="number">339</td>
                <td class="number">698</td>
                <td class="number">1037</td>
                <td class="number">2000</td>
            </tr>
            <tr id="item_2461">
                <td class="stav"><img src="/typo3conf/ext/tmr/Resources/Public/Images/Sites/global/data-cube/lanovky/prev3.png" alt="Closed" title="Closed"></td>
                <td class="typ"><img src="/typo3conf/ext/tmr/Resources/Public/Images/Sites/global/data-cube/lanovky/vl2.png" alt="Sedačková lanovka"></td>
                <td class="cislo"><span>E</span></td>
                <td class="name">Svatý Petr - Černá</td>
                <td class="number">940</td>
                <td class="number">306</td>
                <td class="number">748</td>
                <td class="number">1054</td>
                <td class="number">1340</td>
            </tr>
            </tbody>
            </table>
        """.trimIndent()

        val spindlSlopesHtml = """
            <table class="contenttable table_api" id="zjazdovky_table">
            <tbody>
            <tr id="item_1349">
                <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Open" title="Open"></td>
                <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz2.png" alt="Medium" title="Medium"></td>
                <td class="cislo"><span>14</span></td>
                <td>Červená</td>
                <td class="snow"></td>
                <td><img src="/data-cube/zjazdovky/snow_1.png" title="Very good" /></td>
                <td class="number">65</td>
                <td class="number">2300</td>
                <td class="number">488</td>
                <td class="number">1233</td>
                <td class="number">745</td>
            </tr>
            <tr id="item_1351">
                <td class="stav status-3"><img src="/data-cube/zjazdovky/prev3.png" alt="Open restricted" title="Open restricted"></td>
                <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz2.png" alt="Medium" title="Medium"></td>
                <td class="cislo"><span>15</span></td>
                <td>Lesní</td>
                <td class="snow"></td>
                <td><img src="/data-cube/zjazdovky/snow_2.png" title="Good" /></td>
                <td class="number">50</td>
                <td class="number">1800</td>
                <td class="number">235</td>
                <td class="number">930</td>
                <td class="number">695</td>
            </tr>
            <tr id="item_1352">
                <td class="stav status-3"><img src="/data-cube/zjazdovky/prev3.png" alt="Otevřeno s omezením" title="Otevřeno s omezením"></td>
                <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz1.png" alt="Easy"></td>
                <td class="cislo"><span>15a</span></td>
                <td>Spojovací</td>
                <td class="snow"></td>
                <td><img src="/data-cube/zjazdovky/snow_3.png" title="Limited" /></td>
                <td class="number">35</td>
                <td class="number">900</td>
                <td class="number">120</td>
                <td class="number">865</td>
                <td class="number">745</td>
            </tr>
            <tr id="item_1353">
                <td class="stav status-3"><img src="/data-cube/zjazdovky/prev3.png"></td>
                <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz1.png" alt="Easy"></td>
                <td class="cislo"><span>15b</span></td>
                <td>Cvičná</td>
                <td class="snow"></td>
                <td><img src="/data-cube/zjazdovky/snow_2.png" title="Good" /></td>
                <td class="number">40</td>
                <td class="number">300</td>
                <td class="number">40</td>
                <td class="number">1040</td>
                <td class="number">1000</td>
            </tr>
            <tr id="item_1347">
                <td class="stav status-2"><img src="/data-cube/zjazdovky/prev2.png" alt="Closed" title="Closed"></td>
                <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz1.png" alt="Easy"></td>
                <td class="cislo"><span>13</span></td>
                <td>Tréninková</td>
                <td class="snow"></td>
                <td><img src="/data-cube/zjazdovky/snow_4.png" title="Unsuitable" /></td>
                <td class="number">10</td>
                <td class="number">1100</td>
                <td class="number">203</td>
                <td class="number">1233</td>
                <td class="number">1030</td>
            </tr>
            </tbody>
            </table>
        """.trimIndent()

        val snap = TmrResortStatusParser.parseTmrFeed(
            canonicalName = BuiltInLiveFeedTarget.TmrSite.SPINDLERUV_MLYN.canonicalName,
            providerName = BuiltInLiveFeedTarget.TmrSite.SPINDLERUV_MLYN.providerName,
            sectionTitleFilter = BuiltInLiveFeedTarget.TmrSite.SPINDLERUV_MLYN.sectionTitleFilter,
            liftsHtml = spindlLiftsHtml,
            slopesHtml = spindlSlopesHtml,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Špindlerův Mlýn", snap.resortName)
        assertEquals("TMR Live (skiareal.cz)", snap.providerName)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(4, snap.openPistesCount)
        assertEquals(5, snap.totalPistesCount)
        assertNull(snap.maxWaitTimeMinutes)

        val liftA = snap.facilities.first { it.ref == "A" }
        assertEquals("Audi Line Přehradní", liftA.name)
        assertEquals(OperationalStatus.OPEN, liftA.status)
        assertNull(liftA.waitTimeMinMinutes)
        assertNull(liftA.waitTimeMaxMinutes)
        assertEquals(1415, liftA.lengthMeters)
        assertEquals(698, liftA.baseElevationMeters)
        assertEquals(1037, liftA.topElevationMeters)

        val lesni = snap.facilities.first { it.ref == "15" }
        assertEquals("Lesní", lesni.name)
        assertEquals(OperationalStatus.OPEN, lesni.status)
        assertEquals("Open restricted", lesni.reasonMessage)
        assertEquals(0.50f, lesni.snowDepthMeters!!, 0.001f)

        val spojovaci = snap.facilities.first { it.ref == "15a" }
        assertEquals(OperationalStatus.OPEN, spojovaci.status)
        assertEquals("Otevřeno s omezením", spojovaci.reasonMessage)

        val cvicna = snap.facilities.first { it.ref == "15b" }
        assertEquals(OperationalStatus.OPEN, cvicna.status)
        assertNull(cvicna.reasonMessage)

        val treninkova = snap.facilities.first { it.ref == "13" }
        assertEquals(OperationalStatus.CLOSED, treninkova.status)
    }

    @Test
    fun `parses Jested 9-column lifts and slopes via parseTmrSite`() {
        val jestedLiftsHtml = """
            <table class="contenttable table_api" id="lanovky_table">
            <tbody>
            <tr id="item_988">
                <td class="stav"><img src="/data-cube/lanovky/prev1.png" alt="Open" title="Open"></td>
                <td class="typ"><img src="/data-cube/lanovky/vl2.png" alt="Sedačková lanovka"></td>
                <td class="cislo"><span>A</span></td>
                <td class="name">Skalka</td>
                <td class="number">1472</td>
                <td class="number">351</td>
                <td class="number">541</td>
                <td class="number">892</td>
                <td class="number">2401</td>
            </tr>
            <tr id="item_987">
                <td class="stav"><img src="/data-cube/lanovky/prev3.png" alt="Closed" title="Closed"></td>
                <td class="typ"><img src="/data-cube/lanovky/vl2.png" alt="Sedačková lanovka"></td>
                <td class="cislo"><span>B</span></td>
                <td class="name">Černý vrch</td>
                <td class="number">808</td>
                <td class="number">287</td>
                <td class="number">642</td>
                <td class="number">929</td>
                <td class="number">2007</td>
            </tr>
            </tbody>
            </table>
        """.trimIndent()

        val jestedSlopesHtml = """
            <table class="contenttable table_api" id="zjazdovky_table">
            <tbody>
            <tr id="item_1177">
                <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Open" title="Open"></td>
                <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz2.png" alt="Medium" title="Medium"></td>
                <td class="cislo"><span>1</span></td>
                <td>Nová Skalka</td>
                <td class="snow"><img src="/data-cube/zjazdovky/noc1.png" title="Night skiing" /></td>
                <td><img src="/data-cube/zjazdovky/snow_1.png" title="Very good" /></td>
                <td class="number">50</td>
                <td class="number">1580</td>
                <td class="number">348</td>
                <td class="number">886</td>
                <td class="number">538</td>
            </tr>
            <tr id="item_1321">
                <td class="stav status-2"><img src="/data-cube/zjazdovky/prev2.png" alt="Closed" title="Closed"></td>
                <td class="typ"><img src="/data-cube/zjazdovky/xobtiaz3.png" alt="Most difficult" title="Most difficult"></td>
                <td class="cislo"><span>3</span></td>
                <td>Slalomák</td>
                <td class="snow"></td>
                <td><img src="/data-cube/zjazdovky/snow_4.png" title="Unsuitable" /></td>
                <td class="number">0</td>
                <td class="number">580</td>
                <td class="number">219</td>
                <td class="number">856</td>
                <td class="number">637</td>
            </tr>
            </tbody>
            </table>
        """.trimIndent()

        val snap = TmrResortStatusParser.parseTmrSite(
            site = BuiltInLiveFeedTarget.TmrSite.JESTED,
            liftsHtml = jestedLiftsHtml,
            slopesHtml = jestedSlopesHtml,
            fetchedAtEpochMs = 1_765_800_000_000L
        ).getOrThrow()

        assertEquals("Ještěd", snap.resortName)
        assertEquals("TMR Live (skijested.cz)", snap.providerName)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.openPistesCount)
        assertEquals(2, snap.totalPistesCount)
        assertEquals(0.50f, snap.maxSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, snap.bestSnowConditionGrade)

        val slalomak = snap.facilities.first { it.ref == "3" }
        assertEquals("Slalomák", slalomak.name)
        assertEquals("advanced", slalomak.difficultyTag)
        assertEquals(OperationalStatus.CLOSED, slalomak.status)
    }

    @Test
    fun `parses Austrian TMR Moelltaler Gletscher and Muttereralm German labels for difficulty and snow grades`() {
        val moelltalerLiftsHtml = """
            <table class="contenttable table_api" id="lanovky_table">
            <tbody>
            <tr id="item_301">
                <td class="stav"><img src="/data-cube/lanovky/prev1.png" alt="Geöffnet" title="Geöffnet"></td>
                <td class="typ"><img src="/data-cube/lanovky/vl3.png" alt="Gondelbahn"></td>
                <td class="cislo"><span>A</span></td>
                <td class="name">Gletscher Express</td>
                <td class="number">4718</td>
                <td class="number">1014</td>
                <td class="number">1220</td>
                <td class="number">2234</td>
                <td class="number">1600</td>
            </tr>
            <tr id="item_302">
                <td class="stav"><img src="/data-cube/lanovky/prev4.png" alt="Sturm" title="Sturm"></td>
                <td class="typ"><img src="/data-cube/lanovky/vl2.png" alt="Sessellift"></td>
                <td class="cislo"><span>D</span></td>
                <td class="name">Gletscher Jet</td>
                <td class="number">1300</td>
                <td class="number">322</td>
                <td class="number">2800</td>
                <td class="number">3122</td>
                <td class="number">2400</td>
            </tr>
            </tbody>
            </table>
        """.trimIndent()

        val moelltalerSlopesHtml = """
            <table class="contenttable table_api" id="zjazdovky_table">
            <tbody>
            <tr id="item_401">
                <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Geöffnet"></td>
                <td class="typ"><img src="/icons/diff_blue.png" alt="Leicht" title="Leicht"></td>
                <td class="cislo"><span>1</span></td>
                <td>Schareck Eissee</td>
                <td class="snow"></td>
                <td><img src="/icons/cond_a.png" title="Sehr gut" /></td>
                <td class="number">140</td>
                <td class="number">2600</td>
                <td class="number">322</td>
                <td class="number">3122</td>
                <td class="number">2800</td>
            </tr>
            <tr id="item_402">
                <td class="stav status-1"><img src="/data-cube/zjazdovky/prev1.png" alt="Geöffnet"></td>
                <td class="typ"><img src="/icons/diff_red.png" alt="Mittel" title="Mittel"></td>
                <td class="cislo"><span>2</span></td>
                <td>Alteck</td>
                <td class="snow"></td>
                <td><img src="/icons/cond_b.png" title="Gut" /></td>
                <td class="number">110</td>
                <td class="number">1950</td>
                <td class="number">410</td>
                <td class="number">2800</td>
                <td class="number">2390</td>
            </tr>
            <tr id="item_403">
                <td class="stav status-3"><img src="/data-cube/zjazdovky/prev3.png" alt="Eingeschränkt geöffnet"></td>
                <td class="typ"><img src="/icons/diff_black.png" alt="Sehr schwer" title="Sehr schwer"></td>
                <td class="cislo"><span>3</span></td>
                <td>FIS Abfahrt</td>
                <td class="snow"></td>
                <td><img src="/icons/cond_c.png" title="Eingeschränkt" /></td>
                <td class="number">70</td>
                <td class="number">1500</td>
                <td class="number">400</td>
                <td class="number">2800</td>
                <td class="number">2400</td>
            </tr>
            <tr id="item_404">
                <td class="stav status-2"><img src="/data-cube/zjazdovky/prev2.png" alt="Geschlossen"></td>
                <td class="typ"><img src="/icons/diff_black2.png" alt="Schwer" title="Schwer"></td>
                <td class="cislo"><span>9</span></td>
                <td>Talabfahrt</td>
                <td class="snow"></td>
                <td><img src="/icons/cond_d.png" title="Ungeeignet" /></td>
                <td class="number">0</td>
                <td class="number">3000</td>
                <td class="number">600</td>
                <td class="number">2200</td>
                <td class="number">1600</td>
            </tr>
            </tbody>
            </table>
        """.trimIndent()

        val snap = TmrResortStatusParser.parseTmrSite(
            site = BuiltInLiveFeedTarget.TmrSite.MOELLTALER_GLETSCHER,
            liftsHtml = moelltalerLiftsHtml,
            slopesHtml = moelltalerSlopesHtml,
            fetchedAtEpochMs = 1_765_950_000_000L
        ).getOrThrow()

        assertEquals("Mölltaler Gletscher", snap.resortName)
        assertEquals("TMR Live (moelltaler-gletscher.at)", snap.providerName)
        assertEquals(1, snap.openLiftsCount)
        assertEquals(2, snap.totalLiftsCount)
        assertEquals(1, snap.windHoldCount)
        assertEquals(3, snap.openPistesCount)
        assertEquals(4, snap.totalPistesCount)
        assertEquals(1.40f, snap.maxSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.VERY_GOOD, snap.bestSnowConditionGrade)

        val slope1 = snap.facilities.first { it.ref == "1" }
        assertEquals("easy", slope1.difficultyTag)
        assertEquals(SnowConditionGrade.VERY_GOOD, slope1.snowConditionGrade)

        val slope2 = snap.facilities.first { it.ref == "2" }
        assertEquals("intermediate", slope2.difficultyTag)
        assertEquals(SnowConditionGrade.GOOD, slope2.snowConditionGrade)

        val slope3 = snap.facilities.first { it.ref == "3" }
        assertEquals(OperationalStatus.OPEN, slope3.status)
        assertEquals("Eingeschränkt geöffnet", slope3.reasonMessage)
        assertEquals("advanced", slope3.difficultyTag)
        assertEquals(SnowConditionGrade.LIMITED, slope3.snowConditionGrade)

        val slope9 = snap.facilities.first { it.ref == "9" }
        assertEquals(OperationalStatus.CLOSED, slope9.status)
        assertEquals("advanced", slope9.difficultyTag)
        assertEquals(SnowConditionGrade.UNSUITABLE, slope9.snowConditionGrade)

        // Muttereralm with "Most difficult" English label and no xobtiaz icon
        val muttereralmSlopesHtml = """
            <table><tbody>
            <tr>
                <td class="stav status-1"><img src="/icons/ok.png" alt="Open"></td>
                <td class="typ"><img src="/icons/black.png" alt="Most difficult"></td>
                <td class="cislo"><span>4</span></td>
                <td>Pfriemesköpfl</td>
                <td class="snow"></td>
                <td><img src="/icons/s.png" title="Good" /></td>
                <td class="number">55</td>
                <td class="number">1100</td>
                <td class="number">280</td>
                <td class="number">1800</td>
                <td class="number">1520</td>
            </tr>
            </tbody></table>
        """.trimIndent()

        val muttereralmSnap = TmrResortStatusParser.parseTmrSite(
            site = BuiltInLiveFeedTarget.TmrSite.MUTTERERALM,
            liftsHtml = null,
            slopesHtml = muttereralmSlopesHtml
        ).getOrThrow()
        assertEquals("Muttereralm", muttereralmSnap.resortName)
        assertEquals("TMR Live (muttereralm.at)", muttereralmSnap.providerName)
        assertEquals("advanced", muttereralmSnap.facilities.single().difficultyTag)
        assertEquals(SnowConditionGrade.GOOD, muttereralmSnap.facilities.single().snowConditionGrade)
    }
}
