package app.pistelab.android.domain.regional

import app.pistelab.android.domain.austria.AustrianResortCatalog
import app.pistelab.android.domain.czechia.CzechResortCatalog
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SlovakHtmlResortKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RegionalResortCatalogTest {

    @Test
    fun `combines all 15 SK 12 CZ and 24 AT presets with unified live feed targets and country filters`() {
        assertEquals(51, RegionalResortCatalog.ALL_PRESETS.size)
        assertEquals(15, RegionalResortCatalog.presetsForCountry(ResortCountry.SK).size)
        assertEquals(12, RegionalResortCatalog.presetsForCountry(ResortCountry.CZ).size)
        assertEquals(24, RegionalResortCatalog.presetsForCountry(ResortCountry.AT).size)
        assertEquals(51, RegionalResortCatalog.presetsForCountry(null).size)
        assertEquals(49, RegionalResortCatalog.LIVE_FEED_PRESETS.size)

        val uniqueIds = RegionalResortCatalog.ALL_PRESETS.map { it.id }.toSet()
        assertEquals(51, uniqueIds.size)

        assertEquals(
            BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.DONOVALY),
            RegionalResortCatalog.findById("sk_donovaly")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.VELKA_RACA),
            RegionalResortCatalog.findById("sk_velka_raca")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.TELGART),
            RegionalResortCatalog.findById("sk_telgart")?.liveFeedTarget
        )
        assertNull(RegionalResortCatalog.findById("sk_vratna")?.liveFeedTarget)
    }

    @Test
    fun `countryOrderForLocale and orderedPresetsForLocale prioritize AT for de CZ for cs and SK otherwise`() {
        assertEquals(
            listOf(ResortCountry.AT, ResortCountry.SK, ResortCountry.CZ),
            RegionalResortCatalog.countryOrderForLocale("de-AT")
        )
        assertEquals(
            listOf(ResortCountry.AT, ResortCountry.SK, ResortCountry.CZ),
            RegionalResortCatalog.countryOrderForLocale("de")
        )
        assertEquals(
            listOf(ResortCountry.CZ, ResortCountry.SK, ResortCountry.AT),
            RegionalResortCatalog.countryOrderForLocale("cs-CZ")
        )
        assertEquals(
            listOf(ResortCountry.SK, ResortCountry.CZ, ResortCountry.AT),
            RegionalResortCatalog.countryOrderForLocale("sk-SK")
        )
        assertEquals(
            listOf(ResortCountry.SK, ResortCountry.CZ, ResortCountry.AT),
            RegionalResortCatalog.countryOrderForLocale("en-US")
        )

        val deOrder = RegionalResortCatalog.orderedPresetsForLocale("de-AT")
        assertEquals(ResortCountry.AT, deOrder.first().country)
        assertEquals("at_stuhleck", deOrder.first().id)
        assertEquals(ResortCountry.CZ, deOrder.last().country)

        val csOrder = RegionalResortCatalog.orderedPresetsForLocale("cs-CZ")
        assertEquals(ResortCountry.CZ, csOrder.first().country)
        assertEquals("cz_spindleruv_mlyn", csOrder.first().id)
        assertEquals(ResortCountry.AT, csOrder.last().country)

        val skOrder = RegionalResortCatalog.orderedPresetsForLocale("sk-SK")
        assertEquals(ResortCountry.SK, skOrder.first().country)
        assertEquals("sk_jasna", skOrder.first().id)
        assertEquals(ResortCountry.AT, skOrder.last().country)

        // Explicit country filter overrides locale ordering
        val csFilteredSk = RegionalResortCatalog.orderedPresetsForLocale("cs", ResortCountry.SK)
        assertTrue(csFilteredSk.all { it.country == ResortCountry.SK })
        assertEquals(15, csFilteredSk.size)
        assertEquals(49, RegionalResortCatalog.orderedLiveFeedPresetsForLocale("sk-SK").size)

        val skFilteredCz = RegionalResortCatalog.orderedPresetsForLocale("sk", ResortCountry.CZ)
        assertTrue(skFilteredCz.all { it.country == ResortCountry.CZ })
        assertEquals(12, skFilteredCz.size)

        val enFilteredAt = RegionalResortCatalog.orderedPresetsForLocale("en", ResortCountry.AT)
        assertTrue(enFilteredAt.all { it.country == ResortCountry.AT })
        assertEquals(24, enFilteredAt.size)
    }

    @Test
    fun `matchPreset and searchPresets resolve across SK CZ and AT including eszett normalization`() {
        assertEquals(
            "sk_jasna",
            RegionalResortCatalog.matchPreset(resortName = "Jasná")?.id
        )
        assertEquals(
            "cz_spindleruv_mlyn",
            RegionalResortCatalog.matchPreset(resortName = "Špindlerův Mlýn")?.id
        )
        assertEquals(
            "at_soelden",
            RegionalResortCatalog.matchPreset(resortName = "Sölden")?.id
        )
        assertEquals(
            "at_soelden",
            RegionalResortCatalog.matchPreset(resortName = "Soelden")?.id
        )
        assertEquals(
            "at_nassfeld",
            RegionalResortCatalog.matchPreset(resortName = "Naßfeld")?.id
        )
        assertEquals(
            "at_kitzski",
            RegionalResortCatalog.matchPreset(resortName = "Kitzbuehel")?.id
        )
        assertEquals(
            "at_oetscher",
            RegionalResortCatalog.matchPreset(resortName = "Großer Ötscher")?.id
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
        assertEquals(
            "at_ischgl",
            RegionalResortCatalog.matchPreset(
                latitude = AustrianResortCatalog.ISCHGL.latitude,
                longitude = AustrianResortCatalog.ISCHGL.longitude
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

        val atOnly = RegionalResortCatalog.searchPresets("gletscher", countryFilter = ResortCountry.AT)
        assertTrue(atOnly.size >= 2)
        assertTrue(atOnly.all { it.country == ResortCountry.AT })

        val atEszett = RegionalResortCatalog.searchPresets("naßfeld")
        assertTrue(atEszett.any { it.id == "at_nassfeld" })
    }

    @Test
    fun `resolveMountainCountry cleanly disambiguates SK CZ AT borders and foreign Alps`() {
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
        // CZ/AT border: Lipno / Šumava is unambiguously CZ, while Hinterstoder / Dachstein West are AT
        assertEquals(
            ResortCountry.CZ,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = CzechResortCatalog.LIPNO.latitude,
                longitude = CzechResortCatalog.LIPNO.longitude
            )
        )
        assertEquals(
            ResortCountry.AT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = AustrianResortCatalog.HINTERSTODER.latitude,
                longitude = AustrianResortCatalog.HINTERSTODER.longitude
            )
        )
        // East AT (Semmering / Stuhleck) is unambiguously AT
        assertEquals(
            ResortCountry.AT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = AustrianResortCatalog.SEMMERING.latitude,
                longitude = AustrianResortCatalog.SEMMERING.longitude
            )
        )
        assertEquals(
            ResortCountry.AT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = AustrianResortCatalog.SOELDEN.latitude,
                longitude = AustrianResortCatalog.SOELDEN.longitude
            )
        )
        // Outside SK/CZ/AT (Swiss & Italian Alps) returns null
        assertNull(
            RegionalResortCatalog.resolveMountainCountry(
                latitude = 46.0207,
                longitude = 7.7491
            )
        )
        assertNull(
            RegionalResortCatalog.resolveMountainCountry(
                latitude = 46.5000,
                longitude = 11.3500
            )
        )
    }
}
