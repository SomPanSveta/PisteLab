package app.pistelab.android.domain.germany

import app.pistelab.android.domain.austria.WebcamSourceProvider
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GermanResortCatalogTest {

    @Test
    fun `contains all 18 German ski resorts with valid bounds elevations feeds stations and avalanche codes`() {
        assertEquals(18, GermanResortCatalog.ALL_PRESETS.size)
        assertEquals(12, GermanResortCatalog.BAVARIAN_ALPS_PRESETS.size)
        assertEquals(6, GermanResortCatalog.MITTELGEBIRGE_PRESETS.size)
        assertEquals(13, GermanResortCatalog.INTERMAPS_PRESETS.size)
        assertEquals(5, GermanResortCatalog.HTML_FEED_PRESETS.size)

        val uniqueIds = GermanResortCatalog.ALL_PRESETS.map { it.id }.toSet()
        assertEquals(18, uniqueIds.size)
        assertEquals(GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID.keys, uniqueIds)

        for (preset in GermanResortCatalog.ALL_PRESETS) {
            assertTrue(preset.id.startsWith("de_"), "Expected de_ prefix for ${preset.id}")
            assertTrue(preset.summitElevationMeters > preset.baseElevationMeters, "Invalid elevations for ${preset.id}")
            assertTrue(preset.bounds.contains(preset.latitude, preset.longitude), "Bounds must contain center for ${preset.id}")
            assertTrue(preset.matchRadiusMeters > 0.0)

            val fav = preset.toFavoriteResort()
            assertEquals("DE", fav.countryCode)
            assertEquals(preset.id, fav.id)
            assertEquals(preset.name, fav.name)

            assertTrue(
                preset.lwdBayernStationIds.isNotEmpty() || preset.dwdStationIds.isNotEmpty(),
                "Resort ${preset.id} must have at least one official weather station"
            )
            for (lwdId in preset.lwdBayernStationIds) {
                assertNotNull(
                    GermanStationsAndWebcams.LWD_BAYERN_STATIONS_BY_ID[lwdId],
                    "Unknown LWD Bayern station $lwdId on ${preset.id}"
                )
            }
            for (dwdId in preset.dwdStationIds) {
                assertNotNull(
                    GermanStationsAndWebcams.DWD_STATIONS_BY_ID[dwdId],
                    "Unknown DWD station $dwdId on ${preset.id}"
                )
            }

            if (preset.isBavarianAlps) {
                val regionCode = preset.avalancheRegionCode
                assertNotNull(regionCode, "Bavarian Alps resort ${preset.id} must have DE-BY avalanche region")
                assertNotNull(
                    GermanAvalancheCatalog.findByCode(regionCode),
                    "Unknown DE-BY avalanche region $regionCode on ${preset.id}"
                )
            } else {
                assertNull(
                    preset.avalancheRegionCode,
                    "Mittelgebirge resort ${preset.id} must not have Bavarian avalanche region"
                )
            }

            val target = preset.liveFeedTarget
            assertNotNull(target, "Resort ${preset.id} must have a wired BuiltInLiveFeedTarget")
            when (target) {
                is BuiltInLiveFeedTarget.IntermapsResort -> {
                    assertEquals("de", target.countryPrefix, "Expected de countryPrefix on ${preset.id}")
                    assertTrue(target.cacheKeySlug.startsWith("de_intermaps_"))
                }
                is BuiltInLiveFeedTarget.GermanHtmlResort -> {
                    assertTrue(target.cacheKeySlug.startsWith("de_html_"))
                }
                else -> error("Unexpected live feed target $target on ${preset.id}")
            }
        }
    }

    @Test
    fun `station registry has 20 LWD Bayern stations and 13 DWD stations excluding decommissioned 10980`() {
        assertEquals(20, GermanStationsAndWebcams.ALL_LWD_BAYERN_STATIONS.size)
        assertEquals(20, GermanStationsAndWebcams.LWD_BAYERN_STATIONS_BY_ID.size)
        assertEquals(13, GermanStationsAndWebcams.ALL_DWD_STATIONS.size)
        assertEquals(13, GermanStationsAndWebcams.DWD_STATIONS_BY_ID.size)

        // Wendelstein WMO 10980 was decommissioned in 2012 and must NEVER be present
        assertNull(GermanStationsAndWebcams.DWD_STATIONS_BY_ID["10980"])
        assertFalse(GermanStationsAndWebcams.ALL_DWD_STATIONS.any { it.wmoId == "10980" })
        // Instead Wendelstein is served by LWD Bayern id=16
        assertEquals("Wendelstein", GermanStationsAndWebcams.LWD_BAYERN_STATIONS_BY_ID[16]?.name)
    }

    @Test
    fun `contains all 40 binary-verified HTTPS JPEG webcams with accurate provider detection`() {
        val allWebcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID.values.flatten()
        assertEquals(40, allWebcams.size)
        assertEquals(40, allWebcams.map { it.id }.toSet().size)
        assertEquals(40, allWebcams.map { it.previewImageUrl }.toSet().size)

        for (cam in allWebcams) {
            assertTrue(cam.previewImageUrl.startsWith("https://"), "Non-HTTPS preview URL: ${cam.previewImageUrl}")
            assertTrue(cam.webPageUrl.startsWith("https://"), "Non-HTTPS page URL: ${cam.webPageUrl}")
            assertTrue(cam.elevationMeters > 500, "Invalid elevation on ${cam.id}")
        }

        val zugspitzeCam = GermanStationsAndWebcams.webcamsForResort("de_zugspitze").first()
        assertEquals(WebcamSourceProvider.FOTO_WEBCAM_EU, GermanStationsAndWebcams.detectWebcamProvider(zugspitzeCam))

        val brauneckFeratel = GermanStationsAndWebcams.webcamsForResort("de_brauneck").first()
        assertEquals(WebcamSourceProvider.FERATEL, GermanStationsAndWebcams.detectWebcamProvider(brauneckFeratel))

        val brauneckGarland = GermanStationsAndWebcams.webcamsForResort("de_brauneck")[1]
        assertEquals(WebcamSourceProvider.FOTO_WEBCAM_EU, GermanStationsAndWebcams.detectWebcamProvider(brauneckGarland))

        val sudelfeldWaldkopf = GermanStationsAndWebcams.webcamsForResort("de_sudelfeld").first()
        assertEquals(WebcamSourceProvider.RESORT_OFFICIAL, GermanStationsAndWebcams.detectWebcamProvider(sudelfeldWaldkopf))
    }

    @Test
    fun `matches German resorts by umlauts eszett aliases and GPS coordinates`() {
        assertEquals(GermanResortCatalog.GROSSER_ARBER, GermanResortCatalog.matchPreset(resortName = "Großer Arber"))
        assertEquals(GermanResortCatalog.GROSSER_ARBER, GermanResortCatalog.matchPreset(resortName = "Grosser Arber"))
        assertEquals(GermanResortCatalog.OBERSTDORF_KLEINWALSERTAL, GermanResortCatalog.matchPreset(resortName = "Söllereck"))
        assertEquals(GermanResortCatalog.ZUGSPITZE, GermanResortCatalog.matchPreset(resortName = "Zugspitzplatt"))
        assertEquals(GermanResortCatalog.WINTERBERG, GermanResortCatalog.matchPreset(resortName = "Skiliftkarussell Winterberg"))
        assertEquals(GermanResortCatalog.WINKLMOOSALM, GermanResortCatalog.matchPreset(resortName = "Reit im Winkl"))

        // GPS matching
        assertEquals(
            GermanResortCatalog.FELDBERG,
            GermanResortCatalog.matchPreset(latitude = 47.862, longitude = 8.034)
        )
        assertEquals(
            GermanResortCatalog.WURMBERG,
            GermanResortCatalog.matchPreset(latitude = 51.756, longitude = 10.619)
        )

        // Coverage check
        assertTrue(GermanStationsAndWebcams.isInGermanMountains(47.4105, 10.9850)) // Zugspitze
        assertTrue(GermanStationsAndWebcams.isInGermanMountains(51.1910, 8.5160))  // Winterberg
        assertFalse(GermanStationsAndWebcams.isInGermanMountains(48.940, 19.590))  // Jasná (SK)
        assertFalse(GermanStationsAndWebcams.isInGermanMountains(46.965, 11.007))  // Sölden (AT)
    }

    @Test
    fun `resolves nearest LWD Bayern and DWD stations accurately`() {
        val zugspitzeLwd = GermanStationsAndWebcams.resolveLwdBayernStations(
            latitude = 47.4105,
            longitude = 10.9850,
            maxCount = 2
        )
        assertEquals(2, zugspitzeLwd.size)
        assertEquals(3, zugspitzeLwd.first().stationId)

        // Mittelgebirge returns no LWD Bayern stations, only DWD
        val feldbergLwd = GermanStationsAndWebcams.resolveLwdBayernStations(
            latitude = 47.8610,
            longitude = 8.0330,
            maxCount = 2
        )
        assertTrue(feldbergLwd.isEmpty())

        val feldbergDwd = GermanStationsAndWebcams.resolveDwdStations(
            latitude = 47.8610,
            longitude = 8.0330,
            maxCount = 2
        )
        assertEquals("10908", feldbergDwd.first().wmoId)
    }
}
