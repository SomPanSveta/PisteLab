package app.pistelab.android.domain.austria

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AustrianAvalancheCatalogTest {

    @Test
    fun `builds verified ALBINA latest URLs and EAWS fallback URLs for all 7 Austrian states`() {
        assertEquals(7, AustrianFederalState.entries.size)

        assertEquals(
            "https://static.avalanche.report/bulletins/latest/AT-02_de_CAAMLv6.json",
            AustrianFederalState.AT_02.latestUrl("de-AT")
        )
        assertEquals(
            "https://static.avalanche.report/bulletins/latest/AT-02_it_CAAMLv6.json",
            AustrianFederalState.AT_02.latestUrl("it")
        )
        assertEquals(
            "https://static.avalanche.report/bulletins/latest/AT-02_en_CAAMLv6.json",
            AustrianFederalState.AT_02.latestUrl("sk")
        )

        assertEquals(
            "https://static.at-03.lawinen-warnung.eu/bulletins/latest/AT-03_de_CAAMLv6.json",
            AustrianFederalState.AT_03.latestUrl("de")
        )
        assertEquals(
            "https://static.at-03.lawinen-warnung.eu/bulletins/latest/AT-03_en_CAAMLv6.json",
            AustrianFederalState.AT_03.latestUrl("it") // AT-03 supports only de/en -> falls back to en
        )

        assertEquals(
            "https://static.at-04.lawinen-warnung.eu/bulletins/latest/AT-04_en_CAAMLv6.json",
            AustrianFederalState.AT_04.latestUrl("cs")
        )
        assertEquals(
            "https://static.at-05.lawinen-warnung.eu/bulletins/latest/AT-05_de_CAAMLv6.json",
            AustrianFederalState.AT_05.latestUrl("de_DE")
        )
        assertEquals(
            "https://static.at-06.lawinen-warnung.eu/bulletins/latest/AT-06_it_CAAMLv6.json",
            AustrianFederalState.AT_06.latestUrl("it-IT")
        )
        assertEquals(
            "https://static.avalanche.report/bulletins/latest/AT-07_fr_CAAMLv6.json",
            AustrianFederalState.AT_07.latestUrl("fr")
        )
        assertEquals(
            "https://static.avalanche.report/bulletins/latest/AT-07_en_CAAMLv6.json",
            AustrianFederalState.AT_07.latestUrl("pl")
        )
        assertEquals(
            "https://static.at-08.lawinen-warnung.eu/bulletins/latest/AT-08_en_CAAMLv6.json",
            AustrianFederalState.AT_08.latestUrl("es")
        )

        assertEquals(
            "https://static.avalanche.report/eaws_bulletins/2026-12-14/2026-12-14-AT-07.json",
            AustrianFederalState.AT_07.eawsFallbackUrl("2026-12-14")
        )
        assertEquals(
            "https://static.avalanche.report/eaws_bulletins/2026-12-14/2026-12-14-AT-05.json",
            AustrianFederalState.AT_05.eawsFallbackUrl("2026-12-14")
        )
    }

    @Test
    fun `fromRegionCode parses state codes and EAWS micro-region codes and rejects non-AT`() {
        assertEquals(AustrianFederalState.AT_02, AustrianAvalancheCatalog.fromRegionCode("AT-02"))
        assertEquals(AustrianFederalState.AT_02, AustrianAvalancheCatalog.fromRegionCode("AT-02-15-02"))
        assertEquals(AustrianFederalState.AT_05, AustrianAvalancheCatalog.fromRegionCode("at-05-14"))
        assertEquals(AustrianFederalState.AT_07, AustrianAvalancheCatalog.fromRegionCode("AT-07-17-02"))
        assertEquals(AustrianFederalState.AT_08, AustrianAvalancheCatalog.fromRegionCode("AT-08-03-01"))

        assertNull(AustrianAvalancheCatalog.fromRegionCode("CZ-04"))
        assertNull(AustrianAvalancheCatalog.fromRegionCode("SK-01"))
        assertNull(AustrianAvalancheCatalog.fromRegionCode("IT-32-BZ-01"))
        assertNull(AustrianAvalancheCatalog.fromRegionCode("AT-99"))
        assertNull(AustrianAvalancheCatalog.fromRegionCode("AT-070"))
        assertNull(AustrianAvalancheCatalog.fromRegionCode(""))
        assertNull(AustrianAvalancheCatalog.fromRegionCode(null))
    }

    @Test
    fun `resolveStateForCoordinate disambiguates all 7 Austrian states including tight borders`() {
        // Kärnten (AT-02)
        assertEquals(AustrianFederalState.AT_02, AustrianAvalancheCatalog.resolveStateForCoordinate(46.560, 13.275)) // Nassfeld
        assertEquals(AustrianFederalState.AT_02, AustrianAvalancheCatalog.resolveStateForCoordinate(47.030, 13.005)) // Mölltaler
        assertEquals(AustrianFederalState.AT_02, AustrianAvalancheCatalog.resolveStateForCoordinate(47.005, 13.210)) // Ankogel

        // Niederösterreich (AT-03) vs Steiermark (AT-06) tight border
        assertEquals(AustrianFederalState.AT_03, AustrianAvalancheCatalog.resolveStateForCoordinate(47.633, 15.828)) // Semmering
        assertEquals(AustrianFederalState.AT_03, AustrianAvalancheCatalog.resolveStateForCoordinate(47.712, 14.918)) // Hochkar
        assertEquals(AustrianFederalState.AT_03, AustrianAvalancheCatalog.resolveStateForCoordinate(47.868, 15.162)) // Ötscher
        assertEquals(AustrianFederalState.AT_06, AustrianAvalancheCatalog.resolveStateForCoordinate(47.570, 15.790)) // Stuhleck

        // Oberösterreich (AT-04) vs Steiermark (AT-06) vs Salzburg (AT-05)
        assertEquals(AustrianFederalState.AT_04, AustrianAvalancheCatalog.resolveStateForCoordinate(47.700, 14.150)) // Hinterstoder
        assertEquals(AustrianFederalState.AT_04, AustrianAvalancheCatalog.resolveStateForCoordinate(47.580, 13.530)) // Dachstein West
        assertEquals(AustrianFederalState.AT_06, AustrianAvalancheCatalog.resolveStateForCoordinate(47.390, 13.690)) // Schladming
        assertEquals(AustrianFederalState.AT_06, AustrianAvalancheCatalog.resolveStateForCoordinate(47.112, 14.042)) // Kreischberg
        assertEquals(AustrianFederalState.AT_05, AustrianAvalancheCatalog.resolveStateForCoordinate(47.249, 13.560)) // Obertauern
        assertEquals(AustrianFederalState.AT_05, AustrianAvalancheCatalog.resolveStateForCoordinate(47.388, 12.648)) // Saalbach
        assertEquals(AustrianFederalState.AT_05, AustrianAvalancheCatalog.resolveStateForCoordinate(47.190, 12.688)) // Kitzsteinhorn

        // Tirol (AT-07) vs Vorarlberg (AT-08) tight Arlberg border
        assertEquals(AustrianFederalState.AT_07, AustrianAvalancheCatalog.resolveStateForCoordinate(47.418, 12.359)) // Kitzbühel
        assertEquals(AustrianFederalState.AT_07, AustrianAvalancheCatalog.resolveStateForCoordinate(46.965, 11.007)) // Sölden
        assertEquals(AustrianFederalState.AT_07, AustrianAvalancheCatalog.resolveStateForCoordinate(47.010, 10.290)) // Ischgl
        assertEquals(AustrianFederalState.AT_07, AustrianAvalancheCatalog.resolveStateForCoordinate(47.130, 10.260)) // St. Anton
        assertEquals(AustrianFederalState.AT_08, AustrianAvalancheCatalog.resolveStateForCoordinate(47.210, 10.140)) // Lech
        assertEquals(AustrianFederalState.AT_08, AustrianAvalancheCatalog.resolveStateForCoordinate(47.256, 10.186)) // Warth
        assertEquals(AustrianFederalState.AT_08, AustrianAvalancheCatalog.resolveStateForCoordinate(46.980, 10.032)) // Gaschurn

        // Non-Austrian coordinates MUST return null
        assertNull(AustrianAvalancheCatalog.resolveStateForCoordinate(48.640, 14.220)) // Lipno (CZ)
        assertNull(AustrianAvalancheCatalog.resolveStateForCoordinate(50.725, 15.609)) // Špindlerův Mlýn (CZ)
        assertNull(AustrianAvalancheCatalog.resolveStateForCoordinate(48.970, 19.580)) // Jasná (SK)
        assertNull(AustrianAvalancheCatalog.resolveStateForCoordinate(48.140, 11.580)) // Munich (DE)
        assertNull(AustrianAvalancheCatalog.resolveStateForCoordinate(46.500, 11.350)) // Bolzano (IT)
        assertNull(AustrianAvalancheCatalog.resolveStateForCoordinate(47.370, 8.540))  // Zurich (CH)
    }

    @Test
    fun `cetDateStringsForFallback uses Europe Vienna date rollover`() {
        // 2026-12-13T23:30:00Z is already 2026-12-14 00:30 CET in Vienna!
        val viennaEarlyMorningMs = Instant.parse("2026-12-13T23:30:00Z").toEpochMilli()
        assertEquals(
            listOf("2026-12-14", "2026-12-13"),
            AustrianAvalancheCatalog.cetDateStringsForFallback(viennaEarlyMorningMs)
        )
    }

    @Test
    fun `verified 31 GeoSphere stations and Austrian webcam catalog satisfy invariants`() {
        assertEquals(31, AustrianStationsAndWebcams.ALL_GEOSPHERE_STATIONS.size)
        assertEquals(31, AustrianStationsAndWebcams.GEOSPHERE_STATIONS_BY_ID.size)

        val statesCovered = AustrianStationsAndWebcams.ALL_GEOSPHERE_STATIONS.map { it.stateCode }.toSet()
        assertEquals(
            setOf("AT-02", "AT-03", "AT-04", "AT-05", "AT-06", "AT-07", "AT-08"),
            statesCovered
        )

        assertTrue(AustrianStationsAndWebcams.isInAustrianAlps(46.965, 11.007)) // Sölden
        assertFalse(AustrianStationsAndWebcams.isInAustrianAlps(48.640, 14.220)) // Lipno CZ
        assertFalse(AustrianStationsAndWebcams.isInAustrianAlps(46.500, 11.350)) // Bolzano IT

        val resolvedNearSoelden = AustrianStationsAndWebcams.resolveGeoSphereStations(
            latitude = 46.965,
            longitude = 11.007,
            maxCount = 2
        )
        assertEquals(2, resolvedNearSoelden.size)
        assertTrue(resolvedNearSoelden.any { it.stationId == "11318" || it.stationId == "11316" || it.stationId == "11127" })

        // Verify webcam catalog coverage and mandatory foto-webcam.eu link integrity
        assertTrue(AustrianStationsAndWebcams.webcamsForResort("at_stuhleck").isEmpty())
        assertTrue(AustrianStationsAndWebcams.webcamsForResort("at_semmering").isEmpty())
        assertTrue(AustrianStationsAndWebcams.webcamsForResort("at_hinterstoder").isEmpty())
        assertEquals(24, AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID.size)

        val allCams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID.values.flatten()
        assertTrue(allCams.size >= 30)
        for (cam in allCams) {
            assertTrue(cam.previewImageUrl.startsWith("https://"), "Expected HTTPS preview for ${cam.id}")
            assertTrue(cam.webPageUrl.startsWith("https://"), "Expected HTTPS webPageUrl for ${cam.id}")
            if (AustrianStationsAndWebcams.isFotoWebcamEu(cam)) {
                assertTrue(cam.previewImageUrl.endsWith("/current/720.jpg"))
                assertTrue(cam.webPageUrl.startsWith("https://www.foto-webcam.eu/webcam/"))
            }
        }

        val skiweltProviders = AustrianStationsAndWebcams.detectWebcamProviders(
            AustrianStationsAndWebcams.webcamsForResort("at_skiwelt")
        )
        assertEquals(
            setOf(
                WebcamSourceProvider.RESORT_OFFICIAL,
                WebcamSourceProvider.PANOMAX,
                WebcamSourceProvider.FOTO_WEBCAM_EU
            ),
            skiweltProviders
        )

        val muttereralmProviders = AustrianStationsAndWebcams.detectWebcamProviders(
            AustrianStationsAndWebcams.webcamsForResort("at_muttereralm")
        )
        assertEquals(setOf(WebcamSourceProvider.TMR), muttereralmProviders)

        val nassfeldProviders = AustrianStationsAndWebcams.detectWebcamProviders(
            AustrianStationsAndWebcams.webcamsForResort("at_nassfeld")
        )
        assertEquals(setOf(WebcamSourceProvider.FERATEL), nassfeldProviders)
    }
}
