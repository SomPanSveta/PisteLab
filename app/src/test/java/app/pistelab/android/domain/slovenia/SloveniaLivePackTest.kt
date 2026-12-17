package app.pistelab.android.domain.slovenia

import app.pistelab.android.domain.status.SnowConditionGrade
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SloveniaLivePackTest {

    // -------------------------------------------------------------------------
    // 1. ArsoWeatherXmlParser tests
    // -------------------------------------------------------------------------

    @Test
    fun `ArsoWeatherXmlParser parses Krvavec Vogel and Ratece with SI conversions and missing fields`() {
        val amsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <data id="MeteoSI_WebMet_observationAms_xml">
                <metData>
                    <domain_meteosiId>KRVAVEC_</domain_meteosiId>
                    <domain_shortTitle>KRVAVEC</domain_shortTitle>
                    <domain_lat>46.2973</domain_lat>
                    <domain_lon>14.5333</domain_lon>
                    <domain_altitude>1740</domain_altitude>
                    <valid_UTC>17.12.2026 7:10 UTC</valid_UTC>
                    <t>-2.4</t>
                    <td>-4.1</td>
                    <rh>88</rh>
                    <dd_val>215</dd_val>
                    <ff_val>6.5</ff_val>
                    <ffmax_val>12.3</ffmax_val>
                    <msl>1019.4</msl>
                    <snow>18</snow>
                    <rr_val>0.2</rr_val>
                </metData>
                <metData>
                    <domain_meteoSiId>VOGEL_</domain_meteoSiId>
                    <domain_shortTitle>VOGEL</domain_shortTitle>
                    <domain_lat>46.2594</domain_lat>
                    <domain_lon>13.8396</domain_lon>
                    <domain_altitude>1515</domain_altitude>
                    <valid_UTC>17.12.2026 07:10 UTC</valid_UTC>
                    <t>-1.0</t>
                    <td/>
                    <rh>92</rh>
                    <dd_val/>
                    <ff_val>19.5</ff_val>
                    <ffmax_val/>
                    <p>845.0</p>
                    <snow>32</snow>
                    <rr_val/>
                </metData>
            </data>
        """.trimIndent()

        val synopXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <data id="MeteoSI_WebMet_observation_xml">
                <metData>
                    <domain_meteosiId>KRVAVEC_</domain_meteosiId>
                    <valid_UTC>17.12.2026 7:00 UTC</valid_UTC>
                    <t>-3.0</t>
                    <snow>20</snow>
                </metData>
                <metData>
                    <domain_meteosiId>RATECE_</domain_meteosiId>
                    <domain_shortTitle>RATECE</domain_shortTitle>
                    <domain_lat>46.4975</domain_lat>
                    <domain_lon>13.7175</domain_lon>
                    <domain_altitude>864</domain_altitude>
                    <valid_UTC>17.12.2026 7:00 UTC</valid_UTC>
                    <t>-4.8</t>
                    <rh>95</rh>
                    <snow/>
                </metData>
            </data>
        """.trimIndent()

        val amsReadings = ArsoWeatherXmlParser.parseXml(amsXml, knownStationsOnly = true).getOrThrow()
        assertEquals(2, amsReadings.size)

        val krvavec = amsReadings.first { it.station.id == "KRVAVEC_" }
        assertEquals("Krvavec", krvavec.station.name)
        assertEquals(1740, krvavec.station.elevationMeters)
        assertEquals(Instant.parse("2026-12-17T07:10:00Z").toEpochMilli(), krvavec.observedAtEpochMs)
        assertEquals(-2.4f, krvavec.temperatureCelsius!!, 0.01f)
        assertEquals(-4.1f, krvavec.dewPointCelsius!!, 0.01f)
        assertEquals(88, krvavec.relativeHumidityPercent)
        assertEquals(215f, krvavec.windDirectionDegrees!!, 0.01f)
        assertEquals(6.5f, krvavec.windSpeedMs!!, 0.01f)
        assertEquals(12.3f, krvavec.windGustMs!!, 0.01f)
        assertEquals(1019.4f, krvavec.pressureHpa!!, 0.05f)
        assertEquals(0.18f, krvavec.snowDepthMeters!!, 0.001f)
        assertEquals(18, krvavec.snowDepthCm)
        assertEquals(0.2f, krvavec.precipitationMm!!, 0.01f)
        assertFalse(krvavec.isWindHoldRisk)

        val vogel = amsReadings.first { it.station.id == "VOGEL_" }
        assertNull(vogel.dewPointCelsius)
        assertNull(vogel.windGustMs)
        assertNull(vogel.windDirectionDegrees)
        assertEquals(0.32f, vogel.snowDepthMeters!!, 0.001f)
        assertEquals(32, vogel.snowDepthCm)
        assertEquals(845.0f, vogel.pressureHpa!!, 0.05f)
        assertTrue(vogel.isWindHoldRisk)

        val synopReadings = ArsoWeatherXmlParser.parseXml(synopXml, knownStationsOnly = true).getOrThrow()
        val merged = ArsoWeatherXmlParser.mergeFeeds(amsReadings, synopReadings)
        assertEquals(3, merged.size)

        // AMS freshness preferred over Synoptic for Krvavec
        val mergedKrvavec = merged.first { it.station.id == "KRVAVEC_" }
        assertEquals(-2.4f, mergedKrvavec.temperatureCelsius!!, 0.01f)
        assertEquals(18, mergedKrvavec.snowDepthCm)

        // Synoptic-only station Rateče included with missing snow handled cleanly
        val mergedRatece = merged.first { it.station.id == "RATECE_" }
        assertEquals(-4.8f, mergedRatece.temperatureCelsius!!, 0.01f)
        assertEquals(95, mergedRatece.relativeHumidityPercent)
        assertNull(mergedRatece.snowDepthMeters)
    }

    @Test
    fun `ArsoWeatherXmlParser fails gracefully on empty or invalid XML`() {
        assertTrue(ArsoWeatherXmlParser.parseXml("").isFailure)
        assertTrue(ArsoWeatherXmlParser.parseXml("<html/>").isFailure)
    }

    // -------------------------------------------------------------------------
    // 2. SlovenianLiveFeedParser tests
    // -------------------------------------------------------------------------

    @Test
    fun `SlovenianLiveFeedParser parses open temporary closed and na resorts accurately`() {
        val sampleJson = """
            {
              "resorts": {
                "272": {
                  "status": "open",
                  "liftsOpen": "7",
                  "liftsTot": "15",
                  "slopeOpen": "15.0",
                  "slopeTot": "20.0",
                  "snowBase": "30",
                  "snowTop": "35",
                  "snowreportSnowquality": "Kunstschnee",
                  "snowreportLastsnowLabel": "26. Nov. 2026"
                },
                "271": {
                  "status": "temporary",
                  "liftsOpen": "0",
                  "liftsTot": "9",
                  "slopeOpen": "0.0",
                  "slopeTot": "22.0",
                  "snowBase": null,
                  "snowTop": null,
                  "snowreportSnowquality": null,
                  "snowreportLastsnowLabel": null
                },
                "406": {
                  "status": "closed",
                  "liftsOpen": 0,
                  "liftsTot": 7,
                  "slopeOpen": 0,
                  "slopeTot": 18,
                  "snowBase": "50",
                  "snowTop": "50",
                  "snowreportSnowquality": "Pulver"
                },
                "4434": {
                  "status": "na",
                  "liftsOpen": "0",
                  "liftsTot": "5",
                  "slopeOpen": "0",
                  "slopeTot": "7.0"
                }
              }
            }
        """.trimIndent()

        val fetchedAt = 1_797_494_400_000L
        val parsed = SlovenianLiveFeedParser.parseBatchJson(sampleJson, fetchedAt).getOrThrow()
        assertEquals(4, parsed.size)

        val kg = parsed.getValue(272)
        assertEquals("Kranjska Gora", kg.resortName)
        assertEquals(SlovenianOperatingStatus.OPEN, kg.operatingStatus)
        assertEquals(7, kg.liftsOpen)
        assertEquals(15, kg.liftsTotal)
        assertEquals(15.0f, kg.slopesOpenKm, 0.01f)
        assertEquals(20.0f, kg.slopesTotalKm, 0.01f)
        assertEquals(30, kg.snowBaseCm)
        assertEquals(35, kg.snowSummitCm)
        assertEquals("Kunstschnee", kg.snowQuality)
        assertEquals("26. Nov. 2026", kg.lastSnowfall)
        assertEquals("ARSO / SkiResort.info (SI)", kg.providerName)

        val kgStatus = kg.toResortLiveStatusSnapshot(
            centerLatitude = SlovenianResortCatalog.KRANJSKA_GORA.latitude,
            centerLongitude = SlovenianResortCatalog.KRANJSKA_GORA.longitude
        )
        assertTrue(kgStatus.isLiveOperatorFeed)
        assertEquals(7, kgStatus.openLiftsCount)
        assertEquals(15, kgStatus.totalLiftsCount)
        assertEquals(0.30f, kgStatus.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.35f, kgStatus.maxSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.GOOD, kgStatus.bestSnowConditionGrade)

        val vogel = parsed.getValue(271)
        assertEquals(SlovenianOperatingStatus.TEMPORARY, vogel.operatingStatus)
        assertEquals(0, vogel.liftsOpen)
        assertEquals(9, vogel.liftsTotal)
        assertNull(vogel.snowBaseCm)
        assertTrue(vogel.toResortLiveStatusSnapshot().isLiveOperatorFeed)

        val cerkno = parsed.getValue(406)
        assertEquals(SlovenianOperatingStatus.CLOSED, cerkno.operatingStatus)
        assertEquals(SnowConditionGrade.VERY_GOOD, cerkno.toResortLiveStatusSnapshot().bestSnowConditionGrade)

        val soriska = parsed.getValue(4434)
        assertEquals(SlovenianOperatingStatus.NA, soriska.operatingStatus)
        assertFalse(soriska.toResortLiveStatusSnapshot().isLiveOperatorFeed)

        // Missing resort falls back safely without throwing
        val fallback = SlovenianLiveFeedParser.parseResortStatus(
            rawJson = "{invalid json",
            key = SlovenianResortKey.KRVAVEC,
            fetchedAtEpochMs = fetchedAt
        )
        assertFalse(fallback.isLiveOperatorFeed)
        assertEquals("Krvavec", fallback.resortName)
    }

    // -------------------------------------------------------------------------
    // 3. SlovenianResortCatalog & SlovenianStationsAndWebcams tests
    // -------------------------------------------------------------------------

    @Test
    fun `SlovenianResortCatalog contains 16 valid unique presets with verified stations and HTTPS webcams`() {
        val presets = SlovenianResortCatalog.ALL_PRESETS
        assertEquals(16, presets.size)
        assertEquals(16, presets.map { it.id }.toSet().size)
        assertEquals(16, presets.map { it.skiresortUid }.toSet().size)
        assertEquals(16, presets.map { it.resortKey }.toSet().size)

        for (preset in presets) {
            assertTrue("Base elevation > 0 for ${preset.id}", preset.baseElevationMeters > 0)
            assertTrue(
                "Summit > base for ${preset.id}",
                preset.summitElevationMeters > preset.baseElevationMeters
            )
            assertTrue("Valid SI latitude for ${preset.id}", preset.latitude in 45.4..46.9)
            assertTrue("Valid SI longitude for ${preset.id}", preset.longitude in 13.3..16.7)
            assertTrue("ARSO station IDs non-empty for ${preset.id}", preset.arsoStationIds.isNotEmpty())
            for (stationId in preset.arsoStationIds) {
                assertNotNull(
                    "ARSO station $stationId referenced by ${preset.id} must exist",
                    SlovenianStationsAndWebcams.STATIONS_BY_ID[stationId]
                )
            }
            assertEquals("SI", preset.toFavoriteResort().countryCode)
        }

        // Batch URL contains all 16 UIDs
        for (preset in presets) {
            assertTrue(SlovenianResortCatalog.BATCH_LIVEDATA_URL.contains(preset.skiresortUid.toString()))
        }

        // Multilingual alias matching (Slovenian, English, German, Italian)
        assertEquals(SlovenianResortCatalog.KRANJSKA_GORA, SlovenianResortCatalog.matchPreset("Kronau"))
        assertEquals(SlovenianResortCatalog.VOGEL, SlovenianResortCatalog.matchPreset("Wochein"))
        assertEquals(SlovenianResortCatalog.KANIN, SlovenianResortCatalog.matchPreset("Monte Canin"))
        assertEquals(SlovenianResortCatalog.CERKNO, SlovenianResortCatalog.matchPreset("Circhina"))
        assertEquals(SlovenianResortCatalog.STRAZA_BLED, SlovenianResortCatalog.matchPreset("Veldes"))
        assertEquals(SlovenianResortCatalog.SORISKA_PLANINA, SlovenianResortCatalog.matchPreset("Soriška Planina"))
        assertEquals(SlovenianResortCatalog.MARIBORSKO_POHORJE, SlovenianResortCatalog.matchPreset("Mariborsko Pohorje – Areh"))

        // GPS proximity matching
        assertEquals(
            SlovenianResortCatalog.KRVAVEC,
            SlovenianResortCatalog.findNearest(46.2980, 14.5340)
        )
        assertNull(SlovenianResortCatalog.findNearest(47.2692, 11.4041)) // Innsbruck

        // All 24 ARSO stations and all 46 verified HTTPS JPEG webcams
        assertEquals(24, SlovenianStationsAndWebcams.ALL_STATIONS.size)
        assertEquals(24, SlovenianStationsAndWebcams.STATIONS_BY_ID.size)
        assertEquals(46, SlovenianStationsAndWebcams.ALL_WEBCAMS.size)
        assertEquals(46, SlovenianStationsAndWebcams.ALL_WEBCAMS.map { it.id }.toSet().size)
        for (cam in SlovenianStationsAndWebcams.ALL_WEBCAMS) {
            assertTrue("Webcam ${cam.id} preview must be HTTPS", cam.previewImageUrl.startsWith("https://"))
            assertTrue("Webcam ${cam.id} preview must end with .jpg", cam.previewImageUrl.endsWith(".jpg"))
            assertTrue("Webcam ${cam.id} webPage must be HTTPS", cam.webPageUrl.startsWith("https://"))
        }

        assertTrue(SlovenianStationsAndWebcams.isInSlovenianMountains(46.2973, 14.5333))
        assertFalse(SlovenianStationsAndWebcams.isInSlovenianMountains(48.2082, 16.3738)) // Vienna
        val distAtKrvavec = SlovenianStationsAndWebcams.nearestOfficialStationDistanceMeters(46.2973, 14.5333)
        assertNotNull(distAtKrvavec)
        assertTrue(distAtKrvavec!! < 10.0)
    }

    // -------------------------------------------------------------------------
    // 4. SlovenianAvalancheCatalog tests
    // -------------------------------------------------------------------------

    @Test
    fun `SlovenianAvalancheCatalog resolves all 8 EAWS SI micro-regions and localized URLs`() {
        assertEquals(8, SlovenianAvalancheRegion.entries.size)
        val expectedCodes = setOf("SI-1", "SI-2", "SI-3", "SI-4", "SI-6", "SI-7", "SI-8", "SI-10")
        assertEquals(expectedCodes, SlovenianAvalancheRegion.entries.map { it.code }.toSet())

        for (code in expectedCodes) {
            assertNotNull("fromCode($code)", SlovenianAvalancheCatalog.fromCode(code))
        }

        assertEquals(
            SlovenianAvalancheRegion.WESTERN_KARAWANKS,
            SlovenianAvalancheCatalog.resolveRegion(46.4846, 13.7857) // Kranjska Gora
        )
        assertEquals(
            SlovenianAvalancheRegion.CENTRAL_KARAWANKS,
            SlovenianAvalancheCatalog.resolveRegion(46.4289, 14.2330) // Zelenica
        )
        assertEquals(
            SlovenianAvalancheRegion.KAMNIK_ALPS,
            SlovenianAvalancheCatalog.resolveRegion(46.2973, 14.5333) // Krvavec
        )
        assertEquals(
            SlovenianAvalancheRegion.SAVINJA_ALPS_CARINTHIA,
            SlovenianAvalancheCatalog.resolveRegion(46.3640, 14.9090) // Golte
        )
        assertEquals(
            SlovenianAvalancheRegion.WESTERN_JULIAN_ALPS,
            SlovenianAvalancheCatalog.resolveRegion(46.3581, 13.4744) // Kanin
        )
        assertEquals(
            SlovenianAvalancheRegion.CENTRAL_JULIAN_ALPS,
            SlovenianAvalancheCatalog.resolveRegion(46.3787, 13.8489) // Kredarica
        )
        assertEquals(
            SlovenianAvalancheRegion.EASTERN_JULIAN_ALPS,
            SlovenianAvalancheCatalog.resolveRegion(46.3610, 14.1040) // Straža Bled
        )
        assertEquals(
            SlovenianAvalancheRegion.SOUTHERN_JULIAN_ALPS,
            SlovenianAvalancheCatalog.resolveRegion(46.2594, 13.8396) // Vogel
        )

        // Non-alpine Pohorje and Gače resolve to null
        assertNull(SlovenianAvalancheCatalog.resolveRegion(46.5170, 15.5960)) // Mariborsko Pohorje
        assertNull(SlovenianAvalancheCatalog.resolveRegion(45.6670, 15.0950)) // Gače

        // Language URL selection
        assertEquals(SlovenianAvalancheCatalog.CAAML_SL_URL, SlovenianAvalancheCatalog.latestUrl("sl"))
        assertEquals(SlovenianAvalancheCatalog.CAAML_SL_URL, SlovenianAvalancheCatalog.latestUrl("sl-SI"))
        assertEquals(SlovenianAvalancheCatalog.CAAML_EN_URL, SlovenianAvalancheCatalog.latestUrl("en-US"))
        assertEquals(SlovenianAvalancheCatalog.CAAML_EN_URL, SlovenianAvalancheCatalog.latestUrl("de-AT"))
    }
}
