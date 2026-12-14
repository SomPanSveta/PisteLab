package app.pistelab.android.domain.czechia

import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.CzechHtmlResortKey
import app.pistelab.android.domain.weather.ResortSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CzechResortCatalogTest {

    @Test
    fun `all 12 Czech ski resort presets have valid coordinates elevations stations webcams and targets`() {
        assertEquals(12, CzechResortCatalog.ALL_PRESETS.size)
        assertEquals(11, CzechResortCatalog.LIVE_FEED_PRESETS.size)

        val ids = HashSet<String>()
        for (preset in CzechResortCatalog.ALL_PRESETS) {
            assertTrue(preset.id.startsWith("cz_"), "Expected cz_ prefix for ${preset.id}")
            assertTrue(ids.add(preset.id), "Duplicate preset id: ${preset.id}")
            assertTrue(preset.latitude in 48.55..51.06, "Unexpected latitude for ${preset.name}")
            assertTrue(preset.longitude in 12.09..18.86, "Unexpected longitude for ${preset.name}")
            assertTrue(
                preset.summitElevationMeters > preset.baseElevationMeters,
                "Summit must exceed base for ${preset.name}"
            )
            assertTrue(preset.baseElevationMeters >= 500, "Base elevation invalid for ${preset.name}")
            assertTrue(preset.chmuStationWsis.isNotEmpty(), "Missing ČHMÚ stations for ${preset.name}")
            for (wsi in preset.chmuStationWsis) {
                assertNotNull(
                    CzechStationsAndWebcams.CHMU_STATIONS_BY_WSI[wsi],
                    "Unknown ČHMÚ WSI $wsi for ${preset.name}"
                )
            }
            assertTrue(preset.webcams.isNotEmpty(), "Missing wired webcams for ${preset.id}")
            assertEquals(
                CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID[preset.id],
                preset.webcams,
                "Webcams mismatch for ${preset.id}"
            )
            for (cam in preset.webcams) {
                assertTrue(cam.previewImageUrl.startsWith("https://"))
                assertTrue(cam.webPageUrl.startsWith("https://"))
            }

            val fav = preset.toFavoriteResort()
            assertEquals("CZ", fav.countryCode)
            assertEquals(ResortSource.PRESET, fav.source)
            assertEquals(preset.summitElevationMeters, fav.summitElevationMeters)
            assertEquals(preset.baseElevationMeters, fav.baseElevationMeters)
        }

        // Verify live feed target types
        assertEquals(BuiltInLiveFeedTarget.TmrSite.SPINDLERUV_MLYN, CzechResortCatalog.SPINDLERUV_MLYN.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.TmrSite.JESTED, CzechResortCatalog.JESTED.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.SkiResortDataHub.CERNA_HORA, CzechResortCatalog.CERNA_HORA.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.SkiResortDataHub.PEC_POD_SNEZKOU, CzechResortCatalog.PEC_POD_SNEZKOU.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.SkiResortDataHub.VELKA_UPA, CzechResortCatalog.VELKA_UPA.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.SkiResortDataHub.CERNY_DUL, CzechResortCatalog.CERNY_DUL.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.KLINOVEC), CzechResortCatalog.KLINOVEC.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.DOLNI_MORAVA), CzechResortCatalog.DOLNI_MORAVA.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.LIPNO), CzechResortCatalog.LIPNO.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.TANVALDSKY_SPICAK), CzechResortCatalog.TANVALDSKY_SPICAK.liveFeedTarget)
        assertEquals(BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.BILA), CzechResortCatalog.BILA.liveFeedTarget)
        assertNull(CzechResortCatalog.KOUTY.liveFeedTarget)
    }

    @Test
    fun `matches Czech resorts by diacritics-free names aliases and GPS proximity without cross-resort overlap`() {
        assertEquals(CzechResortCatalog.SPINDLERUV_MLYN.id, CzechResortCatalog.matchPreset(resortName = "Spindleruv Mlyn")?.id)
        assertEquals(CzechResortCatalog.SPINDLERUV_MLYN.id, CzechResortCatalog.matchPreset(resortName = "Špindl")?.id)
        assertEquals(CzechResortCatalog.CERNA_HORA.id, CzechResortCatalog.matchPreset(resortName = "Janské Lázně")?.id)
        assertEquals(CzechResortCatalog.PEC_POD_SNEZKOU.id, CzechResortCatalog.matchPreset(resortName = "Pec pod Snezkou")?.id)
        assertEquals(CzechResortCatalog.VELKA_UPA.id, CzechResortCatalog.matchPreset(resortName = "Portášky")?.id)
        assertEquals(CzechResortCatalog.CERNY_DUL.id, CzechResortCatalog.matchPreset(resortName = "Cerny Dul")?.id)
        assertEquals(CzechResortCatalog.JESTED.id, CzechResortCatalog.matchPreset(resortName = "Ještěd")?.id)
        assertEquals(CzechResortCatalog.KLINOVEC.id, CzechResortCatalog.matchPreset(resortName = "Klinovec")?.id)
        assertEquals(CzechResortCatalog.DOLNI_MORAVA.id, CzechResortCatalog.matchPreset(resortName = "Dolni Morava")?.id)
        assertEquals(CzechResortCatalog.LIPNO.id, CzechResortCatalog.matchPreset(resortName = "Lipno")?.id)
        assertEquals(CzechResortCatalog.TANVALDSKY_SPICAK.id, CzechResortCatalog.matchPreset(resortName = "Tanvaldsky Spicak")?.id)
        assertEquals(CzechResortCatalog.KOUTY.id, CzechResortCatalog.matchPreset(resortName = "Kouty nad Desnou")?.id)
        assertEquals(CzechResortCatalog.BILA.id, CzechResortCatalog.matchPreset(resortName = "Ski Bila")?.id)

        // Nearby Krkonoše resorts each resolve cleanly to themselves by GPS coordinates
        for (preset in CzechResortCatalog.ALL_PRESETS) {
            assertEquals(
                preset.id,
                CzechResortCatalog.matchPreset(latitude = preset.latitude, longitude = preset.longitude)?.id,
                "GPS center mismatch for ${preset.name}"
            )
        }

        // Foreign resorts must NOT match Czech presets
        assertNull(CzechResortCatalog.matchPreset(resortName = "Zermatt", latitude = 46.0207, longitude = 7.7491))
        assertNull(CzechResortCatalog.matchPreset(resortName = "Jasná", latitude = 48.9438, longitude = 19.5924))
    }

    @Test
    fun `avalanche regions are populated only for EAWS monitored Czech ranges and null for non-avalanche ranges`() {
        assertEquals(CzechAvalancheRegion.CZ_04, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.SPINDLERUV_MLYN))
        assertEquals(CzechAvalancheRegion.CZ_04, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.CERNA_HORA))
        assertEquals(CzechAvalancheRegion.CZ_04, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.PEC_POD_SNEZKOU))
        assertEquals(CzechAvalancheRegion.CZ_04, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.VELKA_UPA))
        assertEquals(CzechAvalancheRegion.CZ_04, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.CERNY_DUL))
        assertEquals(CzechAvalancheRegion.CZ_06, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.DOLNI_MORAVA))
        assertEquals(CzechAvalancheRegion.CZ_06, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.KOUTY))
        assertEquals(CzechAvalancheRegion.CZ_07, CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.BILA))

        assertNull(CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.JESTED))
        assertNull(CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.KLINOVEC))
        assertNull(CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.LIPNO))
        assertNull(CzechResortCatalog.resolveAvalancheRegion(CzechResortCatalog.TANVALDSKY_SPICAK))
    }

    @Test
    fun `local preset search finds Czech resorts by name alias and mountain range`() {
        val krkonose = CzechResortCatalog.searchPresets("krkonose")
        assertEquals(5, krkonose.size)
        assertTrue(krkonose.any { it.id == "cz_spindleruv_mlyn" })
        assertTrue(krkonose.any { it.id == "cz_pec_pod_snezkou" })

        assertEquals(listOf("cz_klinovec"), CzechResortCatalog.searchPresets("klinovec").map { it.id })
        assertTrue(CzechResortCatalog.searchPresets("a").isEmpty())
        assertTrue(CzechResortCatalog.searchPresets("chamonix").isEmpty())
    }
}
