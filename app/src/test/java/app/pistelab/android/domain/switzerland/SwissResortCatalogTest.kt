package app.pistelab.android.domain.switzerland

import app.pistelab.android.domain.austria.WebcamSourceProvider
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwissResortCatalogTest {

    @Test
    fun `catalog contains exactly 20 unique Swiss resorts with 16 Intermaps and 4 native feeds`() {
        assertEquals(20, SwissResortCatalog.ALL_PRESETS.size)
        assertEquals(20, SwissResortCatalog.ALL_PRESETS.map { it.id }.toSet().size)
        assertEquals(16, SwissResortCatalog.INTERMAPS_PRESETS.size)
        assertEquals(4, SwissResortCatalog.NATIVE_FEED_PRESETS.size)

        for (preset in SwissResortCatalog.INTERMAPS_PRESETS) {
            val target = preset.liveFeedTarget as? BuiltInLiveFeedTarget.IntermapsResort
            assertNotNull("Expected IntermapsResort for ${preset.id}", target)
            assertEquals("ch", target!!.countryPrefix)
            assertNull("Intermaps resort ${preset.id} should not set nativeFeedSlug", preset.nativeFeedSlug)
        }

        val expectedNativeSlugs = setOf("zermatt", "laax", "adelboden_lenk", "flumserberg")
        assertEquals(
            expectedNativeSlugs,
            SwissResortCatalog.NATIVE_FEED_PRESETS.mapNotNull { it.nativeFeedSlug }.toSet()
        )
        for (preset in SwissResortCatalog.NATIVE_FEED_PRESETS) {
            val target = preset.liveFeedTarget as? BuiltInLiveFeedTarget.SwissNativeResort
            assertNotNull("Expected SwissNativeResort for ${preset.id}", target)
            assertEquals("ch_native_${preset.nativeFeedSlug}", target!!.cacheKeySlug)
            assertTrue(preset.isNativeLiveFeed)
        }
    }

    @Test
    fun `all 20 Swiss presets have valid CH metadata, SLF region codes, and 2 live HTTPS webcams each`() {
        var totalWebcams = 0
        for (preset in SwissResortCatalog.ALL_PRESETS) {
            val fav = preset.toFavoriteResort()
            assertEquals("CH", fav.countryCode)
            assertTrue("Summit > base for ${preset.id}", preset.summitElevationMeters > preset.baseElevationMeters)
            assertTrue(
                "Valid SLF CH-* region code for ${preset.id}",
                SwissAvalancheCatalog.isSwissRegionCode(preset.slfAvalancheRegionCode)
            )
            assertNotNull(
                "SLF region ${preset.slfAvalancheRegionCode} registered in SwissAvalancheCatalog",
                SwissAvalancheCatalog.findByCode(preset.slfAvalancheRegionCode)
            )
            assertTrue("At least 1 MeteoSwiss station for ${preset.id}", preset.meteoSwissStationIds.isNotEmpty())
            for (msCode in preset.meteoSwissStationIds) {
                assertNotNull(
                    "MeteoSwiss station $msCode exists in SwissStationsAndWebcams",
                    SwissStationsAndWebcams.METEOSWISS_STATIONS_BY_CODE[msCode]
                )
            }
            assertEquals("Exactly 2 verified webcams for ${preset.id}", 2, preset.webcams.size)
            for (cam in preset.webcams) {
                assertTrue("HTTPS preview URL for ${cam.id}", cam.previewImageUrl.startsWith("https://"))
                assertTrue("HTTPS web page URL for ${cam.id}", cam.webPageUrl.startsWith("https://"))
                assertTrue("Positive elevation for ${cam.id}", (cam.elevationMeters ?: 0) > 1000)
            }
            totalWebcams += preset.webcams.size
        }
        assertEquals(40, totalWebcams)
    }

    @Test
    fun `Zermatt Roundshot webcams use bare URLs without medium suffix`() {
        val zermattCams = SwissStationsAndWebcams.webcamsForResort("ch_zermatt")
        assertEquals(2, zermattCams.size)
        val urls = zermattCams.map { it.previewImageUrl }
        assertTrue(urls.contains("https://backend.roundshot.com/cams/964"))
        assertTrue(urls.contains("https://backend.roundshot.com/cams/1048"))
        assertTrue(urls.none { it.endsWith("/medium") })
    }

    @Test
    fun `all 18 required MeteoSwiss alpine stations are present with valid Swiss coordinates`() {
        val requiredCodes = listOf(
            "JUN", "GOR", "COV", "TIT", "WFJ", "SAE", "PIL", "ZER", "DAV",
            "SAM", "ABO", "ENG", "MVE", "AND", "DIS", "SCU", "GRH", "EVO"
        )
        for (code in requiredCodes) {
            val spec = SwissStationsAndWebcams.METEOSWISS_STATIONS_BY_CODE[code]
            assertNotNull("Missing required MeteoSwiss station $code", spec)
            assertEquals(SwitzerlandWeatherSource.METEOSWISS, spec!!.source)
            assertTrue(spec.elevationMeters >= 1000)
            assertTrue(SwissStationsAndWebcams.isInSwissMountains(spec.latitude, spec.longitude))
        }
    }

    @Test
    fun `matchPreset resolves by diacritic-normalized names, aliases, and GPS proximity`() {
        assertEquals(SwissResortCatalog.ZERMATT, SwissResortCatalog.matchPreset(resortName = "Zermatt"))
        assertEquals(SwissResortCatalog.VERBIER_4_VALLEES, SwissResortCatalog.matchPreset(resortName = "Verbier"))
        assertEquals(SwissResortCatalog.GRAECHEN, SwissResortCatalog.matchPreset(resortName = "Grächen"))
        assertEquals(SwissResortCatalog.LAUCHERNALP, SwissResortCatalog.matchPreset(resortName = "Lötschental"))
        assertEquals(SwissResortCatalog.ENGADIN_STMORITZ, SwissResortCatalog.matchPreset(resortName = "St. Moritz"))
        assertEquals(SwissResortCatalog.FLIMS_LAAX, SwissResortCatalog.matchPreset(resortName = "Laax"))

        // GPS proximity match near Zermatt
        assertEquals(
            SwissResortCatalog.ZERMATT,
            SwissResortCatalog.matchPreset(latitude = 46.021, longitude = 7.750)
        )
        // GPS proximity match near Davos
        assertEquals(
            SwissResortCatalog.DAVOS_KLOSTERS,
            SwissResortCatalog.matchPreset(latitude = 46.803, longitude = 9.836)
        )
        // Far outside Switzerland -> null
        assertNull(SwissResortCatalog.matchPreset(latitude = 52.52, longitude = 13.40))
    }

    @Test
    fun `isInSwissMountains and detectWebcamProvider behave accurately`() {
        assertTrue(SwissStationsAndWebcams.isInSwissMountains(46.0207, 7.7491)) // Zermatt
        assertTrue(SwissStationsAndWebcams.isInSwissMountains(46.8027, 9.8360)) // Davos
        assertFalse(SwissStationsAndWebcams.isInSwissMountains(48.2082, 16.3738)) // Vienna
        assertFalse(SwissStationsAndWebcams.isInSwissMountains(null, null))

        val samnaunCams = SwissStationsAndWebcams.webcamsForResort("ch_samnaun")
        assertEquals(WebcamSourceProvider.PANOMAX, SwissStationsAndWebcams.detectWebcamProvider(samnaunCams[0]))
        assertEquals(WebcamSourceProvider.FERATEL, SwissStationsAndWebcams.detectWebcamProvider(samnaunCams[1]))
    }
}
