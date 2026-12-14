package app.pistelab.android.domain.italy

import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ItalianCatalogsTest {

    @Test
    fun `catalog contains exactly 25 resorts with 6 Intermaps and 19 native presets and 50 verified webcams`() {
        assertEquals(25, ItalianResortCatalog.ALL_PRESETS.size)
        assertEquals(25, ItalianResortCatalog.ALL_PRESETS.map { it.id }.toSet().size)

        val intermapsPresets = ItalianResortCatalog.ALL_PRESETS.filter {
            it.liveFeedTarget is BuiltInLiveFeedTarget.IntermapsResort
        }
        val nativePresets = ItalianResortCatalog.ALL_PRESETS.filter {
            it.liveFeedTarget is BuiltInLiveFeedTarget.ItalianNativeResort
        }

        assertEquals(6, intermapsPresets.size)
        assertEquals(19, nativePresets.size)
        assertEquals(25, ItalianResortCatalog.ALL_PRESETS.count { it.liveFeedTarget != null })

        for (p in intermapsPresets) {
            val target = p.liveFeedTarget as BuiltInLiveFeedTarget.IntermapsResort
            assertEquals("it", target.countryPrefix, "Expected countryPrefix='it' for ${p.id}")
            assertTrue(target.cacheKeySlug.startsWith("it_intermaps_"))
        }

        for (p in nativePresets) {
            val target = p.liveFeedTarget as BuiltInLiveFeedTarget.ItalianNativeResort
            assertEquals(p.nativeResortSlug, target.key.slug, "Slug mismatch for ${p.id}")
            assertTrue(target.cacheKeySlug.startsWith("it_native_"))
        }

        var totalWebcams = 0
        val uniqueUrls = HashSet<String>()
        for (preset in ItalianResortCatalog.ALL_PRESETS) {
            assertEquals(2, preset.webcams.size, "Expected 2 verified webcams for ${preset.id}")
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl.startsWith("https://"), "Webcam must be HTTPS: ${cam.id}")
                assertTrue(uniqueUrls.add(cam.previewImageUrl), "Duplicate webcam URL: ${cam.previewImageUrl}")
                totalWebcams++
            }
            val fav = preset.toFavoriteResort()
            assertEquals("IT", fav.countryCode)
            assertEquals(preset.id, fav.id)
        }
        assertEquals(50, totalWebcams)
    }

    @Test
    fun `all 25 Italian resorts resolve inside Italian Alps and to their expected avalanche scopes`() {
        for (preset in ItalianResortCatalog.ALL_PRESETS) {
            assertTrue(
                ItalianStationsAndWebcams.isInItalianAlps(preset.latitude, preset.longitude),
                "Expected ${preset.id} to be inside Italian Alps"
            )
            assertTrue(
                ItalianAvalancheCatalog.isInItalianAvalancheArea(preset.latitude, preset.longitude),
                "Expected ${preset.id} to be inside Italian avalanche area"
            )
            val resolvedScope = ItalianAvalancheCatalog.resolveScopeForCoordinate(
                preset.latitude,
                preset.longitude
            )
            assertNotNull(resolvedScope, "Expected non-null avalanche scope for ${preset.id}")
            assertEquals(
                preset.avalancheScope,
                ItalianAvalancheCatalog.fromRegionCode(preset.avalancheRegionCode),
                "Region code prefix mismatch for ${preset.id}"
            )
        }
    }

    @Test
    fun `border resorts in Switzerland and Austria are NOT stolen by Italy`() {
        // Zermatt (CH)
        assertFalse(ItalianStationsAndWebcams.isInItalianAlps(46.0207, 7.7491))
        assertNull(ItalianAvalancheCatalog.resolveScopeForCoordinate(46.0207, 7.7491))
        // St. Moritz & Corvatsch (CH)
        assertFalse(ItalianStationsAndWebcams.isInItalianAlps(46.4983, 9.8390))
        assertFalse(ItalianStationsAndWebcams.isInItalianAlps(46.4530, 9.8210))
        assertNull(ItalianAvalancheCatalog.resolveScopeForCoordinate(46.4983, 9.8390))
        // Sölden & Obergurgl (AT)
        assertFalse(ItalianStationsAndWebcams.isInItalianAlps(46.9130, 10.8620))
        assertFalse(ItalianStationsAndWebcams.isInItalianAlps(46.8670, 11.0240))
        assertNull(ItalianAvalancheCatalog.resolveScopeForCoordinate(46.9130, 10.8620))
        // Nassfeld (AT)
        assertFalse(ItalianStationsAndWebcams.isInItalianAlps(46.5600, 13.2750))
        assertNull(ItalianAvalancheCatalog.resolveScopeForCoordinate(46.5600, 13.2750))
        // Bratislava (SK)
        assertFalse(ItalianStationsAndWebcams.isInItalianAlps(48.1486, 17.1077))
    }

    @Test
    fun `multilingual aliases and Livigno scope lookup work`() {
        assertEquals("it_val_gardena", ItalianResortCatalog.matchPreset("Gröden")?.id)
        assertEquals("it_kronplatz", ItalianResortCatalog.matchPreset("Plan de Corones")?.id)
        assertEquals("it_drei_zinnen", ItalianResortCatalog.matchPreset("Tre Cime")?.id)
        assertEquals("it_schnalstal", ItalianResortCatalog.matchPreset("Val Senales")?.id)
        assertEquals("it_cervinia", ItalianResortCatalog.matchPreset("Breuil-Cervinia")?.id)

        assertEquals(
            ItalianAvalancheScope.IT_25_SO_LI,
            ItalianAvalancheCatalog.fromRegionCode("IT-25-SO-LI")
        )
        assertEquals(
            ItalianAvalancheScope.IT_25,
            ItalianAvalancheCatalog.fromRegionCode("IT-25-SO-03")
        )
        assertEquals(
            ItalianAvalancheScope.IT_25,
            ItalianAvalancheScope.IT_25_SO_LI.fallbackScope
        )
        assertNotNull(ItalianAvalancheCatalog.fallbackRegionName("IT-21-TO-05"))
        assertNotNull(ItalianAvalancheCatalog.fallbackRegionName("IT-25-SO-04"))
    }
}
