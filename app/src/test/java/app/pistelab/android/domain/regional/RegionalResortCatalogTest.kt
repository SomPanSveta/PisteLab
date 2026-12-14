package app.pistelab.android.domain.regional

import app.pistelab.android.domain.czechia.CzechResortCatalog
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RegionalResortCatalogTest {

    @Test
    fun `combines all 9 SK and 12 CZ presets with unified live feed targets and country filters`() {
        assertEquals(21, RegionalResortCatalog.ALL_PRESETS.size)
        assertEquals(9, RegionalResortCatalog.presetsForCountry(ResortCountry.SK).size)
        assertEquals(12, RegionalResortCatalog.presetsForCountry(ResortCountry.CZ).size)
        assertEquals(21, RegionalResortCatalog.presetsForCountry(null).size)
        assertEquals(15, RegionalResortCatalog.LIVE_FEED_PRESETS.size)

        val uniqueIds = RegionalResortCatalog.ALL_PRESETS.map { it.id }.toSet()
        assertEquals(21, uniqueIds.size)
    }

    @Test
    fun `orderedPresetsForLocale puts CZ first for Czech locale and SK first for all other locales`() {
        val csOrder = RegionalResortCatalog.orderedPresetsForLocale("cs-CZ")
        assertEquals(ResortCountry.CZ, csOrder.first().country)
        assertEquals("cz_spindleruv_mlyn", csOrder.first().id)
        assertEquals(ResortCountry.SK, csOrder.last().country)

        val csShortOrder = RegionalResortCatalog.orderedPresetsForLocale("cs")
        assertEquals(ResortCountry.CZ, csShortOrder.first().country)

        val skOrder = RegionalResortCatalog.orderedPresetsForLocale("sk-SK")
        assertEquals(ResortCountry.SK, skOrder.first().country)
        assertEquals("sk_jasna", skOrder.first().id)
        assertEquals(ResortCountry.CZ, skOrder.last().country)

        val enOrder = RegionalResortCatalog.orderedPresetsForLocale("en-US")
        assertEquals(ResortCountry.SK, enOrder.first().country)
        assertEquals("sk_jasna", enOrder.first().id)

        // Explicit country filter overrides locale ordering
        val csFilteredSk = RegionalResortCatalog.orderedPresetsForLocale("cs", ResortCountry.SK)
        assertTrue(csFilteredSk.all { it.country == ResortCountry.SK })
        assertEquals(9, csFilteredSk.size)

        val skFilteredCz = RegionalResortCatalog.orderedPresetsForLocale("sk", ResortCountry.CZ)
        assertTrue(skFilteredCz.all { it.country == ResortCountry.CZ })
        assertEquals(12, skFilteredCz.size)
    }

    @Test
    fun `matchPreset and searchPresets resolve across SK and CZ without false matches`() {
        assertEquals(
            "sk_jasna",
            RegionalResortCatalog.matchPreset(resortName = "Jasná")?.id
        )
        assertEquals(
            "cz_spindleruv_mlyn",
            RegionalResortCatalog.matchPreset(resortName = "Špindlerův Mlýn")?.id
        )
        assertEquals(
            "cz_cerna_hora",
            RegionalResortCatalog.matchPreset(
                latitude = CzechResortCatalog.CERNA_HORA.latitude,
                longitude = CzechResortCatalog.CERNA_HORA.longitude
            )?.id
        )
        assertEquals(
            "sk_tatranska_lomnica",
            RegionalResortCatalog.matchPreset(
                latitude = SlovakResortCatalog.TATRANSKA_LOMNICA.latitude,
                longitude = SlovakResortCatalog.TATRANSKA_LOMNICA.longitude
            )?.id
        )
        assertNull(
            RegionalResortCatalog.matchPreset(
                resortName = "Chamonix",
                latitude = 45.9237,
                longitude = 6.8694
            )
        )

        val czOnly = RegionalResortCatalog.searchPresets("hora", countryFilter = ResortCountry.CZ)
        assertTrue(czOnly.isNotEmpty())
        assertTrue(czOnly.all { it.country == ResortCountry.CZ })

        val skOnly = RegionalResortCatalog.searchPresets("tatry", countryFilter = ResortCountry.SK)
        assertTrue(skOnly.isNotEmpty())
        assertTrue(skOnly.all { it.country == ResortCountry.SK })
    }

    @Test
    fun `resolveMountainCountry cleanly routes SK CZ and foreign coordinates`() {
        assertEquals(
            ResortCountry.SK,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = SlovakResortCatalog.JASNA.latitude,
                longitude = SlovakResortCatalog.JASNA.longitude
            )
        )
        assertEquals(
            ResortCountry.CZ,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = CzechResortCatalog.KLINOVEC.latitude,
                longitude = CzechResortCatalog.KLINOVEC.longitude
            )
        )
        // Beskydy (Ski Bílá, 18.45E) is unambiguously CZ
        assertEquals(
            ResortCountry.CZ,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = CzechResortCatalog.BILA.latitude,
                longitude = CzechResortCatalog.BILA.longitude
            )
        )
        // Outside SK/CZ (Alps) returns null
        assertNull(
            RegionalResortCatalog.resolveMountainCountry(
                latitude = 46.0207,
                longitude = 7.7491
            )
        )
    }
}
