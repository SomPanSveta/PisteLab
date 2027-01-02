package app.pistelab.android.domain.regional

import app.pistelab.android.domain.austria.AustrianResortCatalog
import app.pistelab.android.domain.croatia.CroatianResortKey
import app.pistelab.android.domain.czechia.CzechResortCatalog
import app.pistelab.android.domain.france.FrenchResortKey
import app.pistelab.android.domain.germany.GermanResortCatalog
import app.pistelab.android.domain.italy.ItalianResortCatalog
import app.pistelab.android.domain.japan.JapaneseResortKey
import app.pistelab.android.domain.norway.NorwegianResortKey
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.slovenia.SlovenianResortKey
import app.pistelab.android.domain.spain.SpanishResortKey
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.GermanHtmlResortKey
import app.pistelab.android.domain.status.ItalianNativeResortKey
import app.pistelab.android.domain.status.PolishNativeResortKey
import app.pistelab.android.domain.status.SlovakHtmlResortKey
import app.pistelab.android.domain.status.SwissNativeResortKey
import app.pistelab.android.domain.sweden.SwedishResortKey
import app.pistelab.android.domain.switzerland.SwissResortCatalog
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RegionalResortCatalogTest {

    @Test
    fun `combines all 15 SK 12 CZ 24 AT 18 DE 20 CH 25 IT 20 PL 16 SI 6 HR 20 FR 20 NO 18 SE 15 ES and 18 JP presets with unified live feed targets and country filters`() {
        assertEquals(247, RegionalResortCatalog.ALL_PRESETS.size)
        assertEquals(15, RegionalResortCatalog.presetsForCountry(ResortCountry.SK).size)
        assertEquals(12, RegionalResortCatalog.presetsForCountry(ResortCountry.CZ).size)
        assertEquals(24, RegionalResortCatalog.presetsForCountry(ResortCountry.AT).size)
        assertEquals(18, RegionalResortCatalog.presetsForCountry(ResortCountry.DE).size)
        assertEquals(20, RegionalResortCatalog.presetsForCountry(ResortCountry.CH).size)
        assertEquals(25, RegionalResortCatalog.presetsForCountry(ResortCountry.IT).size)
        assertEquals(20, RegionalResortCatalog.presetsForCountry(ResortCountry.PL).size)
        assertEquals(16, RegionalResortCatalog.presetsForCountry(ResortCountry.SI).size)
        assertEquals(6, RegionalResortCatalog.presetsForCountry(ResortCountry.HR).size)
        assertEquals(20, RegionalResortCatalog.presetsForCountry(ResortCountry.FR).size)
        assertEquals(20, RegionalResortCatalog.presetsForCountry(ResortCountry.NO).size)
        assertEquals(18, RegionalResortCatalog.presetsForCountry(ResortCountry.SE).size)
        assertEquals(15, RegionalResortCatalog.presetsForCountry(ResortCountry.ES).size)
        assertEquals(18, RegionalResortCatalog.presetsForCountry(ResortCountry.JP).size)
        assertEquals(247, RegionalResortCatalog.presetsForCountry(null).size)
        assertEquals(246, RegionalResortCatalog.LIVE_FEED_PRESETS.size)

        val uniqueIds = RegionalResortCatalog.ALL_PRESETS.map { it.id }.toSet()
        assertEquals(247, uniqueIds.size)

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
        assertEquals(
            BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.VRATNA),
            RegionalResortCatalog.findById("sk_vratna")?.liveFeedTarget
        )

        // All 18 DE presets have built-in live feeds (13 Intermaps + 5 GermanHtmlResort)
        assertEquals(
            18,
            RegionalResortCatalog.presetsForCountry(ResortCountry.DE).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WINKLMOOSALM),
            RegionalResortCatalog.findById("de_winklmoosalm")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.OBERJOCH),
            RegionalResortCatalog.findById("de_oberjoch")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WILLINGEN),
            RegionalResortCatalog.findById("de_willingen")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WURMBERG),
            RegionalResortCatalog.findById("de_wurmberg")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WENDELSTEIN),
            RegionalResortCatalog.findById("de_wendelstein")?.liveFeedTarget
        )
        assertEquals(
            "de_intermaps_zugspitzplatt",
            RegionalResortCatalog.findById("de_zugspitze")?.liveFeedTarget?.cacheKeySlug
        )
        assertEquals(
            "at_intermaps_stuhleck",
            RegionalResortCatalog.findById("at_stuhleck")?.liveFeedTarget?.cacheKeySlug
        )

        // All 20 CH presets have built-in live feeds (16 Intermaps + 4 SwissNativeResort)
        assertEquals(
            20,
            RegionalResortCatalog.presetsForCountry(ResortCountry.CH).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.ZERMATT),
            RegionalResortCatalog.findById("ch_zermatt")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.LAAX),
            RegionalResortCatalog.findById("ch_flims_laax")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.ADELBODEN_LENK),
            RegionalResortCatalog.findById("ch_adelboden_lenk")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.FLUMSERBERG),
            RegionalResortCatalog.findById("ch_flumserberg")?.liveFeedTarget
        )
        assertEquals(
            "ch_native_zermatt",
            RegionalResortCatalog.findById("ch_zermatt")?.liveFeedTarget?.cacheKeySlug
        )
        assertEquals(
            "ch_intermaps_davos",
            RegionalResortCatalog.findById("ch_davos_klosters")?.liveFeedTarget?.cacheKeySlug
        )
        assertEquals(
            "ch_intermaps_les_4_vallees",
            RegionalResortCatalog.findById("ch_verbier_4_vallees")?.liveFeedTarget?.cacheKeySlug
        )

        // All 25 IT presets have built-in live feeds (6 Intermaps + 19 ItalianNativeResort)
        assertEquals(
            25,
            RegionalResortCatalog.presetsForCountry(ResortCountry.IT).count { it.liveFeedTarget != null }
        )
        assertEquals(
            "it_intermaps_kronplatz",
            RegionalResortCatalog.findById("it_kronplatz")?.liveFeedTarget?.cacheKeySlug
        )
        assertEquals(
            BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.VAL_GARDENA),
            RegionalResortCatalog.findById("it_val_gardena")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.CERVINIA),
            RegionalResortCatalog.findById("it_cervinia")?.liveFeedTarget
        )
        assertEquals(
            "it_native_livigno",
            RegionalResortCatalog.findById("it_livigno")?.liveFeedTarget?.cacheKeySlug
        )

        // All 20 PL presets have built-in live feeds (1 TMR Live + 19 PolishNativeResort)
        assertEquals(
            20,
            RegionalResortCatalog.presetsForCountry(ResortCountry.PL).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.TmrSite.SZCZYRK,
            RegionalResortCatalog.findById("pl_szczyrk")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.KOTELNICA_BIALCZANSKA),
            RegionalResortCatalog.findById("pl_kotelnica_bialczanska")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.KASPROWY_WIERCH),
            RegionalResortCatalog.findById("pl_kasprowy_wierch")?.liveFeedTarget
        )

        // All 16 SI presets have built-in live feeds
        assertEquals(
            16,
            RegionalResortCatalog.presetsForCountry(ResortCountry.SI).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.SlovenianResort(SlovenianResortKey.KRANJSKA_GORA),
            RegionalResortCatalog.findById("si_kranjska_gora")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SlovenianResort(SlovenianResortKey.KRVAVEC),
            RegionalResortCatalog.findById("si_krvavec")?.liveFeedTarget
        )

        // All 6 HR presets have built-in live feeds
        assertEquals(
            6,
            RegionalResortCatalog.presetsForCountry(ResortCountry.HR).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.CroatianResort(CroatianResortKey.PLATAK),
            RegionalResortCatalog.findById("hr_platak")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.CroatianResort(CroatianResortKey.SLJEME_MEDVEDNICA),
            RegionalResortCatalog.findById("hr_sljeme_medvednica")?.liveFeedTarget
        )

        // All 20 FR presets have built-in live feeds
        assertEquals(
            20,
            RegionalResortCatalog.presetsForCountry(ResortCountry.FR).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.FrenchResort(FrenchResortKey.LES_3_VALLEES),
            RegionalResortCatalog.findById("fr_les_3_vallees")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.FrenchResort(FrenchResortKey.CHAMONIX),
            RegionalResortCatalog.findById("fr_chamonix")?.liveFeedTarget
        )

        // All 20 NO presets have built-in live feeds
        assertEquals(
            20,
            RegionalResortCatalog.presetsForCountry(ResortCountry.NO).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.NorwegianResort(NorwegianResortKey.TRYSIL),
            RegionalResortCatalog.findById("no_trysil")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.NorwegianResort(NorwegianResortKey.HEMSEDAL),
            RegionalResortCatalog.findById("no_hemsedal")?.liveFeedTarget
        )

        // All 18 SE presets have built-in live feeds
        assertEquals(
            18,
            RegionalResortCatalog.presetsForCountry(ResortCountry.SE).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.SwedishResort(SwedishResortKey.ARE),
            RegionalResortCatalog.findById("se_are")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SwedishResort(SwedishResortKey.IDRE_FJALL),
            RegionalResortCatalog.findById("se_idre_fjall")?.liveFeedTarget
        )

        // All 15 ES presets have built-in live feeds
        assertEquals(
            15,
            RegionalResortCatalog.presetsForCountry(ResortCountry.ES).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.SpanishResort(SpanishResortKey.BAQUEIRA_BERET),
            RegionalResortCatalog.findById("es_baqueira_beret")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.SpanishResort(SpanishResortKey.SIERRA_NEVADA),
            RegionalResortCatalog.findById("es_sierra_nevada")?.liveFeedTarget
        )

        // All 18 JP presets have built-in live feeds
        assertEquals(
            18,
            RegionalResortCatalog.presetsForCountry(ResortCountry.JP).count { it.liveFeedTarget != null }
        )
        assertEquals(
            BuiltInLiveFeedTarget.JapaneseResort(JapaneseResortKey.NISEKO_UNITED),
            RegionalResortCatalog.findById("jp_niseko_united")?.liveFeedTarget
        )
        assertEquals(
            BuiltInLiveFeedTarget.JapaneseResort(JapaneseResortKey.HAKUBA_HAPPO_ONE),
            RegionalResortCatalog.findById("jp_hakuba_happo_one")?.liveFeedTarget
        )
    }

    @Test
    fun `countryOrderForLocale and orderedPresetsForLocale prioritize JP ES SE NO HR SI PL FR IT CH AT DE CZ and SK`() {
        assertEquals(
            listOf(ResortCountry.JP, ResortCountry.FR, ResortCountry.CH, ResortCountry.AT, ResortCountry.IT, ResortCountry.NO, ResortCountry.SE, ResortCountry.DE, ResortCountry.ES, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.SI, ResortCountry.HR),
            RegionalResortCatalog.countryOrderForLocale("ja-JP")
        )
        assertEquals(
            listOf(ResortCountry.ES, ResortCountry.FR, ResortCountry.IT, ResortCountry.CH, ResortCountry.AT, ResortCountry.DE, ResortCountry.NO, ResortCountry.SE, ResortCountry.JP, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.SI, ResortCountry.HR),
            RegionalResortCatalog.countryOrderForLocale("es-ES")
        )
        assertEquals(
            listOf(ResortCountry.SE, ResortCountry.NO, ResortCountry.AT, ResortCountry.FR, ResortCountry.CH, ResortCountry.IT, ResortCountry.ES, ResortCountry.DE, ResortCountry.JP, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.SI, ResortCountry.HR),
            RegionalResortCatalog.countryOrderForLocale("sv-SE")
        )
        assertEquals(
            listOf(ResortCountry.NO, ResortCountry.SE, ResortCountry.AT, ResortCountry.FR, ResortCountry.CH, ResortCountry.IT, ResortCountry.ES, ResortCountry.DE, ResortCountry.JP, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.SI, ResortCountry.HR),
            RegionalResortCatalog.countryOrderForLocale("nb-NO")
        )
        assertEquals(
            listOf(ResortCountry.HR, ResortCountry.SI, ResortCountry.AT, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SK, ResortCountry.CZ, ResortCountry.DE, ResortCountry.CH, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("hr-HR")
        )
        assertEquals(
            listOf(ResortCountry.SI, ResortCountry.HR, ResortCountry.AT, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SK, ResortCountry.CZ, ResortCountry.DE, ResortCountry.CH, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("sl-SI")
        )
        assertEquals(
            listOf(ResortCountry.PL, ResortCountry.SK, ResortCountry.CZ, ResortCountry.AT, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.DE, ResortCountry.CH, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("pl-PL")
        )
        assertEquals(
            listOf(ResortCountry.CH, ResortCountry.FR, ResortCountry.IT, ResortCountry.AT, ResortCountry.DE, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("de-CH")
        )
        assertEquals(
            listOf(ResortCountry.CH, ResortCountry.FR, ResortCountry.IT, ResortCountry.AT, ResortCountry.DE, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("fr-CH")
        )
        assertEquals(
            listOf(ResortCountry.CH, ResortCountry.FR, ResortCountry.IT, ResortCountry.AT, ResortCountry.DE, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("it-CH")
        )
        assertEquals(
            listOf(ResortCountry.FR, ResortCountry.ES, ResortCountry.CH, ResortCountry.IT, ResortCountry.AT, ResortCountry.DE, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("fr")
        )
        assertEquals(
            listOf(ResortCountry.FR, ResortCountry.ES, ResortCountry.CH, ResortCountry.IT, ResortCountry.AT, ResortCountry.DE, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("fr-FR")
        )
        assertEquals(
            listOf(ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.SI, ResortCountry.HR, ResortCountry.CH, ResortCountry.AT, ResortCountry.DE, ResortCountry.NO, ResortCountry.SE, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("it")
        )
        assertEquals(
            listOf(ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.SI, ResortCountry.HR, ResortCountry.CH, ResortCountry.AT, ResortCountry.DE, ResortCountry.NO, ResortCountry.SE, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("it-IT")
        )
        assertEquals(
            listOf(ResortCountry.AT, ResortCountry.SI, ResortCountry.HR, ResortCountry.IT, ResortCountry.CH, ResortCountry.FR, ResortCountry.ES, ResortCountry.DE, ResortCountry.NO, ResortCountry.SE, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("de-AT")
        )
        assertEquals(
            listOf(ResortCountry.DE, ResortCountry.AT, ResortCountry.CH, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("de-DE")
        )
        assertEquals(
            listOf(ResortCountry.DE, ResortCountry.AT, ResortCountry.CH, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("de")
        )
        assertEquals(
            listOf(ResortCountry.CZ, ResortCountry.SK, ResortCountry.PL, ResortCountry.AT, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.DE, ResortCountry.CH, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("cs-CZ")
        )
        assertEquals(
            listOf(ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.AT, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.DE, ResortCountry.CH, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("sk-SK")
        )
        assertEquals(
            listOf(ResortCountry.SK, ResortCountry.CZ, ResortCountry.PL, ResortCountry.AT, ResortCountry.IT, ResortCountry.FR, ResortCountry.ES, ResortCountry.NO, ResortCountry.SE, ResortCountry.SI, ResortCountry.HR, ResortCountry.DE, ResortCountry.CH, ResortCountry.JP),
            RegionalResortCatalog.countryOrderForLocale("en-US")
        )

        val jaOrder = RegionalResortCatalog.orderedPresetsForLocale("ja-JP")
        assertEquals(ResortCountry.JP, jaOrder.first().country)
        assertEquals("jp_niseko_united", jaOrder.first().id)
        assertEquals(ResortCountry.HR, jaOrder.last().country)

        val esOrder = RegionalResortCatalog.orderedPresetsForLocale("es-ES")
        assertEquals(ResortCountry.ES, esOrder.first().country)
        assertEquals("es_baqueira_beret", esOrder.first().id)
        assertEquals(ResortCountry.HR, esOrder.last().country)

        val seOrder = RegionalResortCatalog.orderedPresetsForLocale("sv-SE")
        assertEquals(ResortCountry.SE, seOrder.first().country)
        assertEquals("se_are", seOrder.first().id)
        assertEquals(ResortCountry.HR, seOrder.last().country)

        val noOrder = RegionalResortCatalog.orderedPresetsForLocale("nb-NO")
        assertEquals(ResortCountry.NO, noOrder.first().country)
        assertEquals("no_trysil", noOrder.first().id)
        assertEquals(ResortCountry.HR, noOrder.last().country)

        val frOrder = RegionalResortCatalog.orderedPresetsForLocale("fr-FR")
        assertEquals(ResortCountry.FR, frOrder.first().country)
        assertEquals("fr_les_3_vallees", frOrder.first().id)
        assertEquals(ResortCountry.JP, frOrder.last().country)

        val hrOrder = RegionalResortCatalog.orderedPresetsForLocale("hr-HR")
        assertEquals(ResortCountry.HR, hrOrder.first().country)
        assertEquals("hr_platak", hrOrder.first().id)
        assertEquals(ResortCountry.JP, hrOrder.last().country)

        val slOrder = RegionalResortCatalog.orderedPresetsForLocale("sl-SI")
        assertEquals(ResortCountry.SI, slOrder.first().country)
        assertEquals("si_kranjska_gora", slOrder.first().id)
        assertEquals(ResortCountry.JP, slOrder.last().country)

        val plOrder = RegionalResortCatalog.orderedPresetsForLocale("pl-PL")
        assertEquals(ResortCountry.PL, plOrder.first().country)
        assertEquals("pl_szczyrk", plOrder.first().id)
        assertEquals(ResortCountry.JP, plOrder.last().country)

        val itItOrder = RegionalResortCatalog.orderedPresetsForLocale("it-IT")
        assertEquals(ResortCountry.IT, itItOrder.first().country)
        assertEquals("it_kronplatz", itItOrder.first().id)
        assertEquals(ResortCountry.JP, itItOrder.last().country)

        val itChOrder = RegionalResortCatalog.orderedPresetsForLocale("it-CH")
        assertEquals(ResortCountry.CH, itChOrder.first().country)
        assertEquals(ResortCountry.JP, itChOrder.last().country)

        val deChOrder = RegionalResortCatalog.orderedPresetsForLocale("de-CH")
        assertEquals(ResortCountry.CH, deChOrder.first().country)
        assertEquals(ResortCountry.JP, deChOrder.last().country)

        val deAtOrder = RegionalResortCatalog.orderedPresetsForLocale("de-AT")
        assertEquals(ResortCountry.AT, deAtOrder.first().country)
        assertEquals("at_stuhleck", deAtOrder.first().id)
        assertEquals(ResortCountry.JP, deAtOrder.last().country)

        val deDeOrder = RegionalResortCatalog.orderedPresetsForLocale("de-DE")
        assertEquals(ResortCountry.DE, deDeOrder.first().country)
        assertEquals("de_zugspitze", deDeOrder.first().id)
        assertEquals(ResortCountry.JP, deDeOrder.last().country)

        val csOrder = RegionalResortCatalog.orderedPresetsForLocale("cs-CZ")
        assertEquals(ResortCountry.CZ, csOrder.first().country)
        assertEquals("cz_spindleruv_mlyn", csOrder.first().id)
        assertEquals(ResortCountry.JP, csOrder.last().country)

        val skOrder = RegionalResortCatalog.orderedPresetsForLocale("sk-SK")
        assertEquals(ResortCountry.SK, skOrder.first().country)
        assertEquals("sk_jasna", skOrder.first().id)
        assertEquals(ResortCountry.JP, skOrder.last().country)

        // Explicit country filter overrides locale ordering
        val csFilteredSk = RegionalResortCatalog.orderedPresetsForLocale("cs", ResortCountry.SK)
        assertTrue(csFilteredSk.all { it.country == ResortCountry.SK })
        assertEquals(15, csFilteredSk.size)
        assertEquals(246, RegionalResortCatalog.orderedLiveFeedPresetsForLocale("sk-SK").size)

        val skFilteredCz = RegionalResortCatalog.orderedPresetsForLocale("sk", ResortCountry.CZ)
        assertTrue(skFilteredCz.all { it.country == ResortCountry.CZ })
        assertEquals(12, skFilteredCz.size)

        val enFilteredAt = RegionalResortCatalog.orderedPresetsForLocale("en", ResortCountry.AT)
        assertTrue(enFilteredAt.all { it.country == ResortCountry.AT })
        assertEquals(24, enFilteredAt.size)

        val enFilteredDe = RegionalResortCatalog.orderedPresetsForLocale("en", ResortCountry.DE)
        assertTrue(enFilteredDe.all { it.country == ResortCountry.DE })
        assertEquals(18, enFilteredDe.size)

        val enFilteredCh = RegionalResortCatalog.orderedPresetsForLocale("en", ResortCountry.CH)
        assertTrue(enFilteredCh.all { it.country == ResortCountry.CH })
        assertEquals(20, enFilteredCh.size)

        val enFilteredIt = RegionalResortCatalog.orderedPresetsForLocale("en", ResortCountry.IT)
        assertTrue(enFilteredIt.all { it.country == ResortCountry.IT })
        assertEquals(25, enFilteredIt.size)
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
        assertEquals(
            "fr_chamonix",
            RegionalResortCatalog.matchPreset(
                resortName = "Chamonix",
                latitude = 45.9237,
                longitude = 6.8694
            )?.id
        )
        assertNull(
            RegionalResortCatalog.matchPreset(
                resortName = "Aspen",
                latitude = 39.1911,
                longitude = -106.8175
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

        assertEquals(
            "de_zugspitze",
            RegionalResortCatalog.matchPreset(resortName = "Zugspitze")?.id
        )
        assertEquals(
            "de_grosser_arber",
            RegionalResortCatalog.matchPreset(resortName = "Großer Arber")?.id
        )
        assertEquals(
            "de_fichtelberg",
            RegionalResortCatalog.matchPreset(
                latitude = GermanResortCatalog.FICHTELBERG.latitude,
                longitude = GermanResortCatalog.FICHTELBERG.longitude
            )?.id
        )
        val deOnly = RegionalResortCatalog.searchPresets("arber", countryFilter = ResortCountry.DE)
        assertTrue(deOnly.any { it.id == "de_grosser_arber" })
        assertTrue(deOnly.all { it.country == ResortCountry.DE })
    }

    @Test
    fun `resolveMountainCountry cleanly disambiguates SK CZ AT DE borders and foreign Alps`() {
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
        // Erzgebirge CZ/DE border: Klínovec is CZ, Fichtelberg is DE
        assertEquals(
            ResortCountry.DE,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = GermanResortCatalog.FICHTELBERG.latitude,
                longitude = GermanResortCatalog.FICHTELBERG.longitude
            )
        )
        // Šumava / Bavarian Forest CZ/DE border: Tanvaldský Špičák & Zadov/Churáňov are CZ,
        // Špičák (Železná Ruda) with CZ hint is CZ, Großer Arber is DE
        assertEquals(
            ResortCountry.CZ,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = CzechResortCatalog.TANVALDSKY_SPICAK.latitude,
                longitude = CzechResortCatalog.TANVALDSKY_SPICAK.longitude
            )
        )
        assertEquals(
            ResortCountry.CZ,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = 49.0683,
                longitude = 13.6153
            )
        )
        assertEquals(
            ResortCountry.CZ,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = 49.1720,
                longitude = 13.2080,
                countryCodeHint = "CZ"
            )
        )
        assertEquals(
            ResortCountry.DE,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = GermanResortCatalog.GROSSER_ARBER.latitude,
                longitude = GermanResortCatalog.GROSSER_ARBER.longitude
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
        // AT/DE Alps border: Zugspitze & Garmisch -> DE, Kitzbühel & Sölden -> AT
        assertEquals(
            ResortCountry.DE,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = GermanResortCatalog.ZUGSPITZE.latitude,
                longitude = GermanResortCatalog.ZUGSPITZE.longitude
            )
        )
        assertEquals(
            ResortCountry.DE,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = GermanResortCatalog.GARMISCH_CLASSIC.latitude,
                longitude = GermanResortCatalog.GARMISCH_CLASSIC.longitude
            )
        )
        assertEquals(
            ResortCountry.AT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = AustrianResortCatalog.KITZSKI.latitude,
                longitude = AustrianResortCatalog.KITZSKI.longitude
            )
        )
        // German Mittelgebirge (Black Forest, Sauerland, Harz) -> DE
        assertEquals(
            ResortCountry.DE,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = GermanResortCatalog.FELDBERG.latitude,
                longitude = GermanResortCatalog.FELDBERG.longitude
            )
        )
        assertEquals(
            ResortCountry.DE,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = GermanResortCatalog.WINTERBERG.latitude,
                longitude = GermanResortCatalog.WINTERBERG.longitude
            )
        )
        assertEquals(
            ResortCountry.DE,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = GermanResortCatalog.WURMBERG.latitude,
                longitude = GermanResortCatalog.WURMBERG.longitude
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
        // CH & CH/AT/DE border disambiguation:
        // Zermatt, Davos, Samnaun -> CH; Ischgl & St. Anton (Ski Arlberg) -> AT; Zugspitze -> DE
        assertEquals(
            ResortCountry.CH,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = SwissResortCatalog.ZERMATT.latitude,
                longitude = SwissResortCatalog.ZERMATT.longitude
            )
        )
        assertEquals(
            ResortCountry.CH,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = SwissResortCatalog.DAVOS_KLOSTERS.latitude,
                longitude = SwissResortCatalog.DAVOS_KLOSTERS.longitude
            )
        )
        assertEquals(
            ResortCountry.CH,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = SwissResortCatalog.SAMNAUN.latitude,
                longitude = SwissResortCatalog.SAMNAUN.longitude
            )
        )
        assertEquals(
            ResortCountry.AT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = AustrianResortCatalog.ISCHGL.latitude,
                longitude = AustrianResortCatalog.ISCHGL.longitude
            )
        )
        assertEquals(
            ResortCountry.AT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = AustrianResortCatalog.SKI_ARLBERG.latitude,
                longitude = AustrianResortCatalog.SKI_ARLBERG.longitude
            )
        )
        // IT & IT/CH/AT border disambiguation:
        // Cervinia -> IT (Zermatt -> CH above), Livigno -> IT (St. Moritz -> CH),
        // Tarvisio -> IT (Nassfeld -> AT), Schnalstal -> IT (Sölden -> AT above), Kronplatz -> IT
        assertEquals(
            ResortCountry.IT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = ItalianResortCatalog.CERVINIA.latitude,
                longitude = ItalianResortCatalog.CERVINIA.longitude
            )
        )
        assertEquals(
            ResortCountry.CH,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = SwissResortCatalog.ENGADIN_STMORITZ.latitude,
                longitude = SwissResortCatalog.ENGADIN_STMORITZ.longitude
            )
        )
        assertEquals(
            ResortCountry.IT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = ItalianResortCatalog.LIVIGNO.latitude,
                longitude = ItalianResortCatalog.LIVIGNO.longitude
            )
        )
        assertEquals(
            ResortCountry.AT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = AustrianResortCatalog.NASSFELD.latitude,
                longitude = AustrianResortCatalog.NASSFELD.longitude
            )
        )
        assertEquals(
            ResortCountry.IT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = ItalianResortCatalog.TARVISIO.latitude,
                longitude = ItalianResortCatalog.TARVISIO.longitude
            )
        )
        assertEquals(
            ResortCountry.IT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = ItalianResortCatalog.SCHNALSTAL.latitude,
                longitude = ItalianResortCatalog.SCHNALSTAL.longitude
            )
        )
        assertEquals(
            ResortCountry.IT,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = ItalianResortCatalog.KRONPLATZ.latitude,
                longitude = ItalianResortCatalog.KRONPLATZ.longitude
            )
        )
        // French Alps (Val Thorens) resolves to FR
        assertEquals(
            ResortCountry.FR,
            RegionalResortCatalog.resolveMountainCountry(
                latitude = 45.2980,
                longitude = 6.5800
            )
        )
        // Outside all 10 supported European countries (Aspen, Colorado) returns null
        assertNull(
            RegionalResortCatalog.resolveMountainCountry(
                latitude = 39.1911,
                longitude = -106.8175
            )
        )
    }
}
