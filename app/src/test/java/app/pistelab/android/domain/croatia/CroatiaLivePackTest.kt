package app.pistelab.android.domain.croatia

import app.pistelab.android.domain.status.SnowConditionGrade
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CroatiaLivePackTest {

    // -------------------------------------------------------------------------
    // 1. DhmzWeatherXmlParser tests
    // -------------------------------------------------------------------------

    @Test
    fun `DhmzWeatherXmlParser parses hourly XML with mountain pressure marker autom Vlaga=0 missing fields and compass directions`() {
        val hourlyXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Hrvatska>
                <DatumTermin>
                    <Datum>17.12.2026</Datum>
                    <Termin>08</Termin>
                </DatumTermin>
                <Grad autom="0">
                    <GradIme>Zavižan</GradIme>
                    <Lat>44.815</Lat>
                    <Lon>14.975</Lon>
                    <Podatci>
                        <Temp> -3.4 </Temp>
                        <Vlaga> 92 </Vlaga>
                        <Tlak> 845.4* </Tlak>
                        <TlakTend>+0.5</TlakTend>
                        <VjetarSmjer>NE</VjetarSmjer>
                        <VjetarBrzina> 19.2 </VjetarBrzina>
                        <Vrijeme>oblačno</Vrijeme>
                        <VrijemeZnak>12</VrijemeZnak>
                    </Podatci>
                </Grad>
                <Grad autom="1">
                    <GradIme>Crni Lug - NP Risnjak</GradIme>
                    <Lat>45.421</Lat>
                    <Lon>14.692</Lon>
                    <Podatci>
                        <Temp> 1.2 </Temp>
                        <Vlaga>0</Vlaga>
                        <Tlak>-</Tlak>
                        <VjetarSmjer>C</VjetarSmjer>
                        <VjetarBrzina>-</VjetarBrzina>
                        <Vrijeme>-</Vrijeme>
                    </Podatci>
                </Grad>
                <Grad autom="0">
                    <GradIme>RC Puntijarka</GradIme>
                    <Lat>45.908</Lat>
                    <Lon>15.968</Lon>
                    <Podatci>
                        <Temp> -0.8 </Temp>
                        <Vlaga> 85 </Vlaga>
                        <Tlak>904.8*</Tlak>
                        <VjetarSmjer>WNW</VjetarSmjer>
                        <VjetarBrzina> 4.5 </VjetarBrzina>
                        <Vrijeme>magla</Vrijeme>
                    </Podatci>
                </Grad>
                <Grad autom="1">
                    <GradIme>NP Plitvička jezera</GradIme>
                    <Lat>44.881</Lat>
                    <Lon>15.620</Lon>
                    <Podatci>
                        <Temp> 0.5 </Temp>
                        <Vlaga> 78 </Vlaga>
                        <Tlak> 1022.1 </Tlak>
                        <VjetarSmjer>SSE</VjetarSmjer>
                        <VjetarBrzina> 2.1 </VjetarBrzina>
                        <Vrijeme>vedro</Vrijeme>
                    </Podatci>
                </Grad>
            </Hrvatska>
        """.trimIndent()

        val snowXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <visine_snijega>
                <naslov>Visine snijega u Hrvatskoj 17.12.2026 u 07 h</naslov>
                <grad>
                    <ime>Zavižan</ime>
                    <snijeg> 12 </snijeg>
                    <novi_snijeg>-</novi_snijeg>
                </grad>
                <grad>
                    <ime>RC Puntijarka</ime>
                    <snijeg> 25 </snijeg>
                    <novi_snijeg> 8 </novi_snijeg>
                </grad>
            </visine_snijega>
        """.trimIndent()

        val hourly = DhmzWeatherXmlParser.parseHourlyWeatherXml(hourlyXml, knownStationsOnly = true).getOrThrow()
        assertEquals(4, hourly.size)

        val expectedZagrebEpoch = LocalDateTime.of(2026, 12, 17, 8, 0)
            .atZone(ZoneId.of("Europe/Zagreb"))
            .toInstant()
            .toEpochMilli()

        val zavizan = hourly.first { it.station.dhmzName == "Zavižan" }
        assertEquals(1594, zavizan.station.elevationMeters)
        assertEquals(expectedZagrebEpoch, zavizan.observedAtEpochMs)
        assertEquals(-3.4, zavizan.temperatureC!!, 0.01)
        assertEquals(92, zavizan.humidityPercent)
        assertEquals(845.4, zavizan.pressureHpa!!, 0.05) // '*' stripped cleanly
        assertEquals(45, zavizan.windDirectionDeg) // NE -> 45°
        assertEquals(19.2, zavizan.windSpeedMs!!, 0.01)
        assertEquals("oblačno", zavizan.weatherCondition)
        assertTrue(zavizan.isWindHoldRisk)

        // autom="1" with Vlaga=0 -> null; Tlak="-" -> null; VjetarSmjer="C" -> null; VjetarBrzina="-" -> null
        val crniLug = hourly.first { it.station.dhmzName == "Crni Lug - NP Risnjak" }
        assertEquals(1.2, crniLug.temperatureC!!, 0.01)
        assertNull(crniLug.humidityPercent)
        assertNull(crniLug.pressureHpa)
        assertNull(crniLug.windDirectionDeg)
        assertNull(crniLug.windSpeedMs)
        assertNull(crniLug.weatherCondition)
        assertFalse(crniLug.isWindHoldRisk)

        val puntijarka = hourly.first { it.station.dhmzName == "RC Puntijarka" }
        assertEquals(904.8, puntijarka.pressureHpa!!, 0.05)
        assertEquals(293, puntijarka.windDirectionDeg) // WNW -> 293°
        assertEquals(4.5, puntijarka.windSpeedMs!!, 0.01)

        val plitvice = hourly.first { it.station.dhmzName == "NP Plitvička jezera" }
        assertEquals(78, plitvice.humidityPercent) // autom="1" with valid non-zero Vlaga preserved
        assertEquals(158, plitvice.windDirectionDeg) // SSE -> 158°

        // Snow XML parsing and cm -> m merge
        val snowReadings = DhmzWeatherXmlParser.parseSnowDepthXml(snowXml).getOrThrow()
        assertEquals(2, snowReadings.size)

        val merged = DhmzWeatherXmlParser.mergeWeatherAndSnow(hourly, snowReadings)
        val mergedZavizan = merged.first { it.station.dhmzName == "Zavižan" }
        assertEquals(0.12, mergedZavizan.snowDepthMeters!!, 0.001)
        assertEquals(12, mergedZavizan.snowDepthCm)
        assertNull(mergedZavizan.newSnow24hMeters)
        assertNull(mergedZavizan.newSnow24hCm)

        val mergedPuntijarka = merged.first { it.station.dhmzName == "RC Puntijarka" }
        assertEquals(0.25, mergedPuntijarka.snowDepthMeters!!, 0.001)
        assertEquals(25, mergedPuntijarka.snowDepthCm)
        assertEquals(0.08, mergedPuntijarka.newSnow24hMeters!!, 0.001)
        assertEquals(8, mergedPuntijarka.newSnow24hCm)

        val mergedCrniLug = merged.first { it.station.dhmzName == "Crni Lug - NP Risnjak" }
        assertNull(mergedCrniLug.snowDepthMeters)
    }

    @Test
    fun `DhmzWeatherXmlParser handles all 16 compass directions calm and invalid XML gracefully`() {
        assertEquals(0, DhmzWeatherXmlParser.parseCompassDirectionDegrees("N"))
        assertEquals(23, DhmzWeatherXmlParser.parseCompassDirectionDegrees("NNE"))
        assertEquals(45, DhmzWeatherXmlParser.parseCompassDirectionDegrees("NE"))
        assertEquals(68, DhmzWeatherXmlParser.parseCompassDirectionDegrees("ENE"))
        assertEquals(90, DhmzWeatherXmlParser.parseCompassDirectionDegrees("E"))
        assertEquals(113, DhmzWeatherXmlParser.parseCompassDirectionDegrees("ESE"))
        assertEquals(135, DhmzWeatherXmlParser.parseCompassDirectionDegrees("SE"))
        assertEquals(158, DhmzWeatherXmlParser.parseCompassDirectionDegrees("SSE"))
        assertEquals(180, DhmzWeatherXmlParser.parseCompassDirectionDegrees("S"))
        assertEquals(203, DhmzWeatherXmlParser.parseCompassDirectionDegrees("SSW"))
        assertEquals(225, DhmzWeatherXmlParser.parseCompassDirectionDegrees("SW"))
        assertEquals(248, DhmzWeatherXmlParser.parseCompassDirectionDegrees("WSW"))
        assertEquals(270, DhmzWeatherXmlParser.parseCompassDirectionDegrees("W"))
        assertEquals(293, DhmzWeatherXmlParser.parseCompassDirectionDegrees("WNW"))
        assertEquals(315, DhmzWeatherXmlParser.parseCompassDirectionDegrees("NW"))
        assertEquals(338, DhmzWeatherXmlParser.parseCompassDirectionDegrees("NNW"))
        assertNull(DhmzWeatherXmlParser.parseCompassDirectionDegrees("C"))
        assertNull(DhmzWeatherXmlParser.parseCompassDirectionDegrees("-"))

        assertTrue(DhmzWeatherXmlParser.parseHourlyWeatherXml("").isFailure)
        assertTrue(DhmzWeatherXmlParser.parseHourlyWeatherXml("<html/>").isFailure)
        assertTrue(DhmzWeatherXmlParser.parseSnowDepthXml("").isFailure)
        assertTrue(DhmzWeatherXmlParser.parseSnowDepthXml("<Hrvatska/>").isFailure)
    }

    // -------------------------------------------------------------------------
    // 2. CroatianLiveFeedParser tests
    // -------------------------------------------------------------------------

    @Test
    fun `CroatianLiveFeedParser parses open partial closed and na resorts with SI snow conversion`() {
        val sampleJson = """
            {
              "resorts": {
                "3946": {
                  "status": "open",
                  "liftsOpen": "5",
                  "liftsTot": "7",
                  "slopeOpen": "4.5",
                  "slopeTot": "6.5",
                  "snowBase": "35",
                  "snowTop": "55",
                  "snowreportSnowquality": "griffig",
                  "snowreportLastsnowLabel": "15. Dec. 2026"
                },
                "5060": {
                  "status": "partial",
                  "liftsOpen": "2",
                  "liftsTot": "4",
                  "slopeOpen": "2.0",
                  "slopeTot": "4.0",
                  "snowBase": "20",
                  "snowTop": "40",
                  "snowreportSnowquality": "Pulver"
                },
                "11367": {
                  "status": "closed",
                  "liftsOpen": 0,
                  "liftsTot": 1,
                  "slopeOpen": 0,
                  "slopeTot": 2.8,
                  "snowBase": null,
                  "snowTop": null
                },
                "3952": {
                  "status": "na",
                  "liftsOpen": "0",
                  "liftsTot": "1",
                  "slopeOpen": "0",
                  "slopeTot": "1.5"
                }
              }
            }
        """.trimIndent()

        val fetchedAt = 1_797_494_400_000L
        val parsed = CroatianLiveFeedParser.parseBatchJson(sampleJson, fetchedAt).getOrThrow()
        assertEquals(4, parsed.size)

        val platak = parsed.getValue(3946)
        assertEquals("Platak", platak.resortName)
        assertEquals(CroatianOperatingStatus.OPEN, platak.operatingStatus)
        assertEquals(5, platak.liftsOpen)
        assertEquals(7, platak.liftsTotal)
        assertEquals(4.5f, platak.slopesOpenKm, 0.01f)
        assertEquals(6.5f, platak.slopesTotalKm, 0.01f)
        assertEquals(35, platak.snowBaseCm)
        assertEquals(55, platak.snowSummitCm)
        assertEquals("DHMZ / SkiResort.info (HR)", platak.providerName)

        val platakStatus = platak.toResortLiveStatusSnapshot(
            centerLatitude = CroatianResortCatalog.PLATAK.latitude,
            centerLongitude = CroatianResortCatalog.PLATAK.longitude
        )
        assertTrue(platakStatus.isLiveOperatorFeed)
        assertEquals(5, platakStatus.openLiftsCount)
        assertEquals(7, platakStatus.totalLiftsCount)
        assertEquals(0.35f, platakStatus.minSnowDepthMeters!!, 0.001f)
        assertEquals(0.55f, platakStatus.maxSnowDepthMeters!!, 0.001f)
        assertEquals(SnowConditionGrade.GOOD, platakStatus.bestSnowConditionGrade)

        val sljeme = parsed.getValue(5060)
        assertEquals(CroatianOperatingStatus.TEMPORARY, sljeme.operatingStatus)
        assertEquals(2, sljeme.liftsOpen)
        assertEquals(4, sljeme.liftsTotal)
        assertEquals(SnowConditionGrade.VERY_GOOD, sljeme.toResortLiveStatusSnapshot().bestSnowConditionGrade)

        val celimbasa = parsed.getValue(11367)
        assertEquals(CroatianOperatingStatus.CLOSED, celimbasa.operatingStatus)
        assertTrue(celimbasa.toResortLiveStatusSnapshot().isLiveOperatorFeed)
        assertNull(celimbasa.snowBaseCm)

        val mukinje = parsed.getValue(3952)
        assertEquals(CroatianOperatingStatus.NA, mukinje.operatingStatus)
        assertFalse(mukinje.toResortLiveStatusSnapshot().isLiveOperatorFeed)

        // Malformed JSON falls back safely without throwing
        val fallback = CroatianLiveFeedParser.parseResortStatus(
            rawJson = "{broken",
            key = CroatianResortKey.PLATAK,
            fetchedAtEpochMs = fetchedAt
        )
        assertFalse(fallback.isLiveOperatorFeed)
        assertEquals("Platak", fallback.resortName)
        assertEquals("DHMZ / SkiResort.info (HR)", fallback.providerName)
    }

    // -------------------------------------------------------------------------
    // 3. CroatianResortCatalog & CroatianStationsAndWebcams tests
    // -------------------------------------------------------------------------

    @Test
    fun `CroatianResortCatalog contains 6 valid unique presets with verified DHMZ stations and HTTPS webcams`() {
        val presets = CroatianResortCatalog.ALL_PRESETS
        assertEquals(6, presets.size)
        assertEquals(6, presets.map { it.id }.toSet().size)
        assertEquals(6, presets.map { it.skiresortUid }.toSet().size)
        assertEquals(6, presets.map { it.resortKey }.toSet().size)

        for (preset in presets) {
            assertTrue("Base elevation > 0 for ${preset.id}", preset.baseElevationMeters > 0)
            assertTrue(
                "Summit > base for ${preset.id}",
                preset.summitElevationMeters > preset.baseElevationMeters
            )
            assertTrue("Total lifts > 0 for ${preset.id}", preset.totalLifts > 0)
            assertTrue("Total pistes km > 0 for ${preset.id}", preset.totalPistesKm > 0.0)
            assertTrue("Valid HR latitude for ${preset.id}", preset.latitude in 44.5..46.1)
            assertTrue("Valid HR longitude for ${preset.id}", preset.longitude in 14.3..16.2)
            assertTrue("DHMZ station names non-empty for ${preset.id}", preset.dhmzStationNames.isNotEmpty())
            for (stationName in preset.dhmzStationNames) {
                assertNotNull(
                    "DHMZ station '$stationName' referenced by ${preset.id} must exist",
                    CroatianStationsAndWebcams.STATIONS_BY_DHMZ_NAME[stationName]
                )
            }
            assertEquals("HR", preset.toFavoriteResort().countryCode)
        }

        // Batch URL contains all 6 UIDs
        assertEquals(
            "https://www.skiresort.info/livedatalist.json?uids=3946,5060,11367,3952,11365,2257",
            CroatianResortCatalog.BATCH_LIVEDATA_URL
        )

        // Lookup by key, ID, UID
        assertEquals(CroatianResortCatalog.PLATAK, CroatianResortCatalog.findByKey(CroatianResortKey.PLATAK))
        assertEquals(CroatianResortCatalog.SLJEME_MEDVEDNICA, CroatianResortCatalog.findByUid(5060))
        assertEquals(CroatianResortCatalog.PETEHOVAC_DELNICE, CroatianResortCatalog.findById("hr_petehovac_delnice"))

        // Multilingual HR / EN / DE / SI alias search & matching
        assertEquals(CroatianResortCatalog.PLATAK, CroatianResortCatalog.matchPreset("Radeševo"))
        assertEquals(CroatianResortCatalog.SLJEME_MEDVEDNICA, CroatianResortCatalog.matchPreset("Agramer Gebirge"))
        assertEquals(CroatianResortCatalog.CELIMBASA_MRKOPALJ, CroatianResortCatalog.matchPreset("Čelimbaša"))
        assertEquals(CroatianResortCatalog.MUKINJE_PLITVICE, CroatianResortCatalog.matchPreset("Plitwitzer Seen"))
        assertEquals(CroatianResortCatalog.VUCICI_OGULIN, CroatianResortCatalog.matchPreset("Ski klub Ogulin"))
        assertEquals(CroatianResortCatalog.PETEHOVAC_DELNICE, CroatianResortCatalog.matchPreset("Delnice"))
        assertTrue(CroatianResortCatalog.search("gorski kotar").size >= 3)

        // GPS matching
        assertEquals(
            CroatianResortCatalog.PLATAK,
            CroatianResortCatalog.findByLocation(45.4260, 14.5650)
        )
        assertEquals(
            CroatianResortCatalog.SLJEME_MEDVEDNICA,
            CroatianResortCatalog.findByLocation(45.8990, 15.9480)
        )
        assertNull(CroatianResortCatalog.findByLocation(47.2692, 11.4041)) // Innsbruck

        // All 15 DHMZ stations and all 16 verified HTTPS JPEG webcams
        assertEquals(15, CroatianStationsAndWebcams.ALL_STATIONS.size)
        assertEquals(15, CroatianStationsAndWebcams.STATIONS_BY_DHMZ_NAME.size)
        assertEquals(16, CroatianStationsAndWebcams.ALL_WEBCAMS.size)
        assertEquals(16, CroatianStationsAndWebcams.ALL_WEBCAMS.map { it.id }.toSet().size)
        for (cam in CroatianStationsAndWebcams.ALL_WEBCAMS) {
            assertTrue("Webcam ${cam.id} preview must be HTTPS", cam.previewImageUrl.startsWith("https://"))
            assertTrue("Webcam ${cam.id} preview must end with .jpg", cam.previewImageUrl.endsWith(".jpg"))
            assertTrue("Webcam ${cam.id} webPage must be HTTPS", cam.webPageUrl.startsWith("https://"))
        }

        // Geographic helper tests
        assertTrue(CroatianStationsAndWebcams.isInCroatianMountains(45.4250, 14.5647)) // Platak
        assertTrue(CroatianStationsAndWebcams.isInCroatianMountains(44.8150, 14.9750)) // Zavižan
        assertFalse(CroatianStationsAndWebcams.isInCroatianMountains(48.2082, 16.3738)) // Vienna
        val distAtZavizan = CroatianStationsAndWebcams.nearestOfficialStationDistanceMeters(44.815, 14.975)
        assertTrue(distAtZavizan < 10.0)
        assertEquals(
            Double.POSITIVE_INFINITY,
            CroatianStationsAndWebcams.nearestOfficialStationDistanceMeters(Double.NaN, 15.0),
            0.0
        )
        val nearestToPlatak = CroatianStationsAndWebcams.findNearestStations(45.4250, 14.5647, limit = 4)
        assertEquals(4, nearestToPlatak.size)
        assertEquals(CroatianStationsAndWebcams.STATION_CRNI_LUG_RISNJAK, nearestToPlatak.first())
    }
}
