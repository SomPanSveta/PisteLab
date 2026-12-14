package app.pistelab.android.domain.slovakia

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HzsAvalancheParserTest {

    private val sampleCaamlXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <ObsCollection xmlns="http://caaml.org/Schemas/V5.0/Profiles/BulletinEAWS"
            xmlns:gml="http://www.opengis.net/gml"
            xmlns:xlink="http://www.w3.org/1999/xlink"
            xml:lang="en">
          <metaDataProperty>
            <MetaData>
              <dateTimeReport>2026-12-13T16:00:00Z</dateTimeReport>
            </MetaData>
          </metaDataProperty>
          <observations>
            <Bulletin gml:id="b-1" xml:lang="en">
              <validTime>
                <TimePeriod>
                  <beginPosition>2026-12-13T23:00:00Z</beginPosition>
                  <endPosition>2026-12-14T23:00:00Z</endPosition>
                </TimePeriod>
              </validTime>
              <locRef xlink:href="SK-05"/>
              <locRef xlink:href="SK-02"/>
              <bulletinResultsOf>
                <BulletinMeasurements>
                  <dangerRatings>
                    <DangerRating>
                      <validElevation xlink:href="ElevationRange_TreelineHi"/>
                      <mainValue>3</mainValue>
                    </DangerRating>
                    <DangerRating>
                      <validElevation xlink:href="ElevationRange_TreelineLw"/>
                      <mainValue>2</mainValue>
                    </DangerRating>
                  </dangerRatings>
                  <avProblems>
                    <AvProblem>
                      <type>drifting snow</type>
                      <validAspect xlink:href="AspectRange_e"/>
                      <validAspect xlink:href="AspectRange_se"/>
                      <validAspect xlink:href="AspectRange_s"/>
                      <validElevation xlink:href="ElevationRange_TreelineHi"/>
                    </AvProblem>
                    <AvProblem>
                      <type>old snow</type>
                      <validAspect xlink:href="AspectRange_n"/>
                      <validAspect xlink:href="AspectRange_nw"/>
                    </AvProblem>
                  </avProblems>
                  <tendency>
                    <type>steady</type>
                  </tendency>
                  <avActivityHighlights>Cold weather and strong wind created wind slabs.</avActivityHighlights>
                  <avActivityComment>Beware leeward eastern and southern gullies.</avActivityComment>
                  <snowpackStructureComment>Snow depth ranges from 10 to 60 cm.</snowpackStructureComment>
                  <tendencyComment>Steady on Monday.</tendencyComment>
                </BulletinMeasurements>
              </bulletinResultsOf>
            </Bulletin>
            <Bulletin gml:id="b-2" xml:lang="en">
              <locRef xlink:href="SK-01"/>
              <bulletinResultsOf>
                <BulletinMeasurements>
                  <dangerRatings>
                    <DangerRating>
                      <validElevation xlink:href="ElevationRange_1800Hi"/>
                      <mainValue>2</mainValue>
                    </DangerRating>
                    <DangerRating>
                      <validElevation xlink:href="ElevationRange_1800Lw"/>
                      <mainValue>1</mainValue>
                    </DangerRating>
                  </dangerRatings>
                  <avProblems>
                    <AvProblem>
                      <type>new snow</type>
                      <validAspect xlink:href="AspectRange_ne"/>
                    </AvProblem>
                  </avProblems>
                  <tendency>
                    <type>decreasing</type>
                  </tendency>
                  <avActivityHighlights>Moderate danger in eastern High Tatras.</avActivityHighlights>
                </BulletinMeasurements>
              </bulletinResultsOf>
            </Bulletin>
          </observations>
        </ObsCollection>
    """.trimIndent()

    @Test
    fun `parses official EAWS CAAML v5 bulletins across Slovak regions with elevation bands problems and aspects`() {
        val result = HzsAvalancheParser.parseCaamlXml(sampleCaamlXml, fallbackLanguage = "en")
        assertTrue(result.isSuccess)
        val snap = result.getOrThrow()

        assertEquals("en", snap.language)
        assertEquals(3, snap.bulletinsByRegion.size)

        val lowTatrasWest = snap.bulletinsByRegion["SK-05"]
        assertNotNull(lowTatrasWest)
        assertEquals(EawsAvalancheRegion.SK_05, lowTatrasWest!!.region)
        assertEquals(3, lowTatrasWest.maxDangerLevel)
        assertEquals(2, lowTatrasWest.ratings.size)
        assertEquals(ElevationBandKind.ABOVE_TREELINE, lowTatrasWest.ratings[0].bandKind)
        assertEquals(3, lowTatrasWest.ratings[0].dangerLevel)
        assertEquals(ElevationBandKind.BELOW_TREELINE, lowTatrasWest.ratings[1].bandKind)
        assertEquals(2, lowTatrasWest.ratings[1].dangerLevel)

        assertEquals(
            listOf(AvalancheProblemType.WIND_SLAB, AvalancheProblemType.PERSISTENT_WEAK_LAYERS),
            lowTatrasWest.problems.map { it.type }
        )
        assertEquals(
            setOf(CompassAspect.E, CompassAspect.SE, CompassAspect.S, CompassAspect.N, CompassAspect.NW),
            lowTatrasWest.allDangerousAspects
        )
        assertEquals(AvalancheTendency.STEADY, lowTatrasWest.tendency)
        assertEquals("Cold weather and strong wind created wind slabs.", lowTatrasWest.highlights)
        assertEquals("Beware leeward eastern and southern gullies.", lowTatrasWest.activityComment)
        assertEquals("Snow depth ranges from 10 to 60 cm.", lowTatrasWest.snowpackComment)
        assertNotNull(lowTatrasWest.validUntilEpochMs)

        // Numeric elevation range support (1800 m)
        val highTatrasEast = snap.bulletinsByRegion["SK-01"]
        assertNotNull(highTatrasEast)
        assertEquals(2, highTatrasEast!!.maxDangerLevel)
        assertEquals(ElevationBandKind.ABOVE_METERS, highTatrasEast.ratings[0].bandKind)
        assertEquals(1800, highTatrasEast.ratings[0].thresholdMeters)
        assertEquals(ElevationBandKind.BELOW_METERS, highTatrasEast.ratings[1].bandKind)
        assertEquals(1800, highTatrasEast.ratings[1].thresholdMeters)
        assertEquals(AvalancheTendency.DECREASING, highTatrasEast.tendency)
    }

    @Test
    fun `rejects empty malformed XML and XXE doctype declarations cleanly`() {
        assertTrue(HzsAvalancheParser.parseCaamlXml("").isFailure)
        assertTrue(HzsAvalancheParser.parseCaamlXml("<not-closed").isFailure)
        assertTrue(HzsAvalancheParser.parseCaamlXml("<ObsCollection/>").isFailure)

        val xxeXml = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <ObsCollection><observations/></ObsCollection>
        """.trimIndent()
        assertTrue(HzsAvalancheParser.parseCaamlXml(xxeXml).isFailure)
    }

    @Test
    fun `deduplicates repeated elevation bands keeping max danger and parses numeric begin-end ElevationRange`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ObsCollection xmlns="http://caaml.org/Schemas/V5.0/Profiles/BulletinEAWS"
                xmlns:xlink="http://www.w3.org/1999/xlink" xml:lang="sk">
              <observations>
                <Bulletin xml:lang="sk">
                  <locRef xlink:href="SK-05"/>
                  <bulletinResultsOf>
                    <BulletinMeasurements>
                      <dangerRatings>
                        <DangerRating>
                          <validElevation xlink:href="ElevationRange_TreelineHi"/>
                          <mainValue>2</mainValue>
                        </DangerRating>
                        <DangerRating>
                          <validElevation xlink:href="ElevationRange_TreelineHi"/>
                          <mainValue>3</mainValue>
                        </DangerRating>
                        <DangerRating>
                          <validElevation>
                            <ElevationRange>
                              <beginPosition>0</beginPosition>
                              <endPosition>1700</endPosition>
                            </ElevationRange>
                          </validElevation>
                          <mainValue>1</mainValue>
                        </DangerRating>
                      </dangerRatings>
                    </BulletinMeasurements>
                  </bulletinResultsOf>
                </Bulletin>
              </observations>
            </ObsCollection>
        """.trimIndent()
        val bulletin = HzsAvalancheParser.parseCaamlXml(xml).getOrThrow().bulletinsByRegion["SK-05"]!!
        assertEquals(3, bulletin.maxDangerLevel)
        assertEquals(2, bulletin.ratings.size)
        assertEquals(ElevationBandKind.ABOVE_TREELINE, bulletin.ratings[0].bandKind)
        assertEquals(3, bulletin.ratings[0].dangerLevel)
        assertEquals(ElevationBandKind.BELOW_METERS, bulletin.ratings[1].bandKind)
        assertEquals(1700, bulletin.ratings[1].thresholdMeters)
    }
}
