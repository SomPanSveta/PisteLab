package app.pistelab.android.domain.status

import app.pistelab.android.domain.croatia.CroatianResortKey
import app.pistelab.android.domain.france.FrenchResortKey
import app.pistelab.android.domain.japan.JapaneseResortKey
import app.pistelab.android.domain.norway.NorwegianResortKey
import app.pistelab.android.domain.slovakia.TmrResortKey
import app.pistelab.android.domain.slovenia.SlovenianResortKey
import app.pistelab.android.domain.spain.SpanishResortKey
import app.pistelab.android.domain.sweden.SwedishResortKey
import java.util.Locale

/**
 * Czech ski resorts served via pure-Kotlin HTML status page parsers.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class CzechHtmlResortKey(
    val slug: String,
    val statusUrl: String,
    val snowUrl: String?,
    val canonicalName: String,
    val providerName: String
) {
    KLINOVEC(
        slug = "klinovec",
        statusUrl = "https://klinovec.cz/sjezdovy-a-lanovky-na-klinovci/",
        snowUrl = null,
        canonicalName = "Klínovec",
        providerName = "Skiareál Klínovec (klinovec.cz)"
    ),
    DOLNI_MORAVA(
        slug = "dolni_morava",
        statusUrl = "https://www.dolnimorava.cz/sjezdovky-lanovky-a-vleky",
        snowUrl = "https://www.dolnimorava.cz/pocasi",
        canonicalName = "Dolní Morava",
        providerName = "Resort Dolní Morava (dolnimorava.cz)"
    ),
    LIPNO(
        slug = "lipno",
        statusUrl = "https://www.lipno.info/zazitky/sjezdovky-na-lipne.html",
        snowUrl = null,
        canonicalName = "Skiareál Lipno",
        providerName = "Skiareál Lipno (lipno.info)"
    ),
    TANVALDSKY_SPICAK(
        slug = "tanvaldsky_spicak",
        statusUrl = "https://www.skijizerky.cz/cz/zima/skiarena/skiareal-tanvaldsky-spicak",
        snowUrl = null,
        canonicalName = "Tanvaldský Špičák",
        providerName = "Skiaréna Jizerky (skijizerky.cz)"
    ),
    BILA(
        slug = "bila",
        statusUrl = "https://www.skibila.cz/zima/aktualni-stav/",
        snowUrl = null,
        canonicalName = "Ski Bílá",
        providerName = "Ski Bílá (skibila.cz)"
    )
}

/**
 * Slovak ski resorts served via pure-Kotlin HTML/JSON status page parsers.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class SlovakHtmlResortKey(
    val slug: String,
    val canonicalName: String,
    val providerName: String,
    val statusUrl: String,
    val snowUrl: String? = null,
    val liftsUrl: String? = null
) {
    DONOVALY(
        slug = "donovaly",
        canonicalName = "Donovaly",
        providerName = "PARK SNOW Donovaly (parksnow.sk)",
        statusUrl = "https://www.parksnow.sk/files/getSlopes.php",
        liftsUrl = "https://www.parksnow.sk/files/getCables.php"
    ),
    ROHACE_SPALENA(
        slug = "rohace_spalena",
        canonicalName = "Roháče – Spálená",
        providerName = "Roháče – Spálená (rohacespalena.sk)",
        statusUrl = "https://rohacespalena.sk/zima/ski-areal/lanovky-a-zjazdovky/",
        snowUrl = "https://rohacespalena.sk/zima/ski-areal/snehove-podmienky/"
    ),
    BACHLEDKA(
        slug = "bachledka",
        canonicalName = "Bachledka",
        providerName = "Bachledka (bachledka.sk)",
        statusUrl = "https://bachledka.sk/zjazdovky-a-trate"
    ),
    KUBINSKA_HOLA(
        slug = "kubinska_hola",
        canonicalName = "Kubínska hoľa",
        providerName = "Kubínska hoľa (kubinska.sk)",
        statusUrl = "https://www.kubinska.sk/stredisko/trate-a-zjazdovky/",
        liftsUrl = "https://www.kubinska.sk/stredisko/lanovky/"
    ),
    VELKA_RACA(
        slug = "velka_raca",
        canonicalName = "Snowparadise Veľká Rača",
        providerName = "Snowparadise Veľká Rača (snowparadise.sk)",
        statusUrl = "https://snowparadise.sk/zima/lyzovanie/lanovky-a-zjazdovky/"
    ),
    MALINO_BRDO(
        slug = "malino_brdo",
        canonicalName = "Malinô Brdo – Ružomberok",
        providerName = "Malinô Brdo (skipark.sk)",
        statusUrl = "https://www.skipark.sk/stredisko/skipark/zjazdovky/",
        snowUrl = "https://www.skipark.sk/"
    ),
    MARTINKY(
        slug = "martinky",
        canonicalName = "Winter Park Martinky",
        providerName = "Winter Park Martinky (martinky.com)",
        statusUrl = "https://www.martinky.com/"
    ),
    ORAVA_SNOW(
        slug = "orava_snow",
        canonicalName = "Orava Snow",
        providerName = "Orava Snow (oravasnow.sk)",
        statusUrl = "https://www.oravasnow.sk/lanovky-a-zjazdovky/"
    ),
    VALCIANSKA(
        slug = "valcianska",
        canonicalName = "Snowland Valčianska dolina",
        providerName = "Snowland Valčianska dolina (snowland.sk)",
        statusUrl = "https://www.snowland.sk/zoznam-vlekov-a-zjazdoviek/"
    ),
    TELGART(
        slug = "telgart",
        canonicalName = "Ski Telgárt",
        providerName = "Ski Telgárt (telgartresort.sk)",
        statusUrl = "https://www.telgartresort.sk/zjazdovky-a-vleky"
    ),
    VRATNA(
        slug = "vratna",
        canonicalName = "Vrátna Malá Fatra",
        providerName = "Vrátna Malá Fatra (holidayinfo.sk)",
        statusUrl = "https://www.holidayinfo.sk/sk/vratna-paseky",
        snowUrl = "https://www.holidayinfo.sk/sk/vratna-poludnovy-grun",
        liftsUrl = "https://www.holidayinfo.sk/sk/vratna-chleb"
    );
}

/**
 * Built-in live lift/slope/snow operational feed target supported natively by PisteLab.
 * Pure Kotlin domain contract (zero `android.*` imports).
 */
sealed interface BuiltInLiveFeedTarget {
    val cacheKeySlug: String
    val canonicalName: String
    val providerName: String

    /**
     * TMR (Tatry mountain resorts) HTML API table pair (`lanovky` + `snehove-zjazdovky`).
     */
    data class TmrSite(
        val siteSlug: String,
        val liftsUrl: String,
        val slopesUrl: String,
        val sectionTitleFilter: String?,
        override val canonicalName: String,
        override val providerName: String
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "tmr_$siteSlug"

        companion object {
            val SPINDLERUV_MLYN = TmrSite(
                siteSlug = "spindleruv_mlyn",
                liftsUrl = "https://laravel.skiareal.cz/api/spindleruv-mlyn/lanovky",
                slopesUrl = "https://laravel.skiareal.cz/api/spindleruv-mlyn/snehove-zjazdovky",
                sectionTitleFilter = null,
                canonicalName = "Špindlerův Mlýn",
                providerName = "TMR Live (skiareal.cz)"
            )

            val JESTED = TmrSite(
                siteSlug = "jested",
                liftsUrl = "https://laravel.skijested.cz/api/jested/lanovky",
                slopesUrl = "https://laravel.skijested.cz/api/jested/snehove-zjazdovky",
                sectionTitleFilter = null,
                canonicalName = "Ještěd",
                providerName = "TMR Live (skijested.cz)"
            )

            val MOELLTALER_GLETSCHER = TmrSite(
                siteSlug = "moelltaler",
                liftsUrl = "https://laravel.moelltaler-gletscher.at/api/molltaler/lanovky",
                slopesUrl = "https://laravel.moelltaler-gletscher.at/api/molltaler/snehove-zjazdovky",
                sectionTitleFilter = null,
                canonicalName = "Mölltaler Gletscher",
                providerName = "TMR Live (moelltaler-gletscher.at)"
            )

            val ANKOGEL = TmrSite(
                siteSlug = "ankogel",
                liftsUrl = "https://laravel.moelltaler-gletscher.at/api/ankogel/lanovky",
                slopesUrl = "https://laravel.moelltaler-gletscher.at/api/ankogel/snehove-zjazdovky",
                sectionTitleFilter = null,
                canonicalName = "Ankogel – Mallnitz",
                providerName = "TMR Live (ankogel-ski.at)"
            )

            val MUTTERERALM = TmrSite(
                siteSlug = "muttereralm",
                liftsUrl = "https://laravel.muttereralm.at/api/muttereralm/lanovky",
                slopesUrl = "https://laravel.muttereralm.at/api/muttereralm/snehove-zjazdovky",
                sectionTitleFilter = null,
                canonicalName = "Muttereralm",
                providerName = "TMR Live (muttereralm.at)"
            )

            val SZCZYRK = TmrSite(
                siteSlug = "szczyrk",
                liftsUrl = "https://laravel.szczyrkowski.pl/api/szczyrkowski/lanovky",
                slopesUrl = "https://laravel.szczyrkowski.pl/api/szczyrkowski/snehove-zjazdovky",
                sectionTitleFilter = null,
                canonicalName = "Szczyrk Mountain Resort",
                providerName = "TMR Live (szczyrkowski.pl)"
            )

            fun fromSlovakKey(key: TmrResortKey): TmrSite = TmrSite(
                siteSlug = key.name.lowercase(Locale.ROOT),
                liftsUrl = key.liftsUrl,
                slopesUrl = key.slopesUrl,
                sectionTitleFilter = key.sectionTitleFilter,
                canonicalName = key.canonicalName,
                providerName = key.providerName
            )
        }
    }

    /**
     * SkiResort ČERNÁ HORA – PEC official Data Hub v2 JSON API (`data.skiresort.cz/api/v2/`).
     */
    data class SkiResortDataHub(
        val areaId: String,
        val slug: String,
        override val canonicalName: String,
        override val providerName: String = DEFAULT_PROVIDER_NAME
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "cz_skiresort_$slug"

        companion object {
            const val DEFAULT_PROVIDER_NAME: String = "Data Hub SkiResort ČERNÁ HORA – PEC"
            const val STATUS_URL: String = "https://data.skiresort.cz/api/v2/status"
            const val LIFTS_URL: String = "https://data.skiresort.cz/api/v2/lifts"
            const val SLOPES_URL: String = "https://data.skiresort.cz/api/v2/slopes"
            const val WEATHER_URL: String = "https://data.skiresort.cz/api/v2/weather"

            val CERNA_HORA = SkiResortDataHub(
                areaId = "area:cerna-hora",
                slug = "cerna_hora",
                canonicalName = "Černá hora – Janské Lázně"
            )

            val PEC_POD_SNEZKOU = SkiResortDataHub(
                areaId = "area:pec",
                slug = "pec",
                canonicalName = "Pec pod Sněžkou"
            )

            val VELKA_UPA = SkiResortDataHub(
                areaId = "area:velka-upa",
                slug = "velka_upa",
                canonicalName = "Velká Úpa"
            )

            val CERNY_DUL = SkiResortDataHub(
                areaId = "area:cerny-dul",
                slug = "cerny_dul",
                canonicalName = "Černý Důl"
            )

            val SVOBODA_NAD_UPOU = SkiResortDataHub(
                areaId = "area:svoboda",
                slug = "svoboda",
                canonicalName = "Svoboda nad Úpou"
            )

            val ALL_AREAS: List<SkiResortDataHub> = listOf(
                CERNA_HORA,
                PEC_POD_SNEZKOU,
                VELKA_UPA,
                CERNY_DUL,
                SVOBODA_NAD_UPOU
            )
        }
    }

    /**
     * Czech resort live status page parsed directly from official HTML.
     */
    data class CzechHtmlResort(
        val key: CzechHtmlResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "cz_html_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Slovak resort live status page/endpoint parsed directly from official HTML or JSON.
     */
    data class SlovakHtmlResort(
        val key: SlovakHtmlResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "sk_html_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * German resort live status page parsed directly from official SSR HTML.
     */
    data class GermanHtmlResort(
        val key: GermanHtmlResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "de_html_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Tier-1 Swiss ski resort served via pure-Kotlin native JSON/HTML status parser.
     */
    data class SwissNativeResort(
        val key: SwissNativeResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "ch_native_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Tier-1 Italian ski resort served via pure-Kotlin native JSON/HTML status parser
     * (ODH Dolomiti Superski / South Tyrol LTS + native resort HTML/JSON feeds).
     */
    data class ItalianNativeResort(
        val key: ItalianNativeResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "it_native_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Polish ski resort served via pure-Kotlin native JSON/HTML status parser
     * (Tatry Super Ski JSON API, PKL HTML tables, and Sudety/Beskidy SSR HTML feeds).
     */
    data class PolishNativeResort(
        val key: PolishNativeResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "pl_native_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Slovenian ski resort served via the single-request SkiResort.info batch live feed.
     */
    data class SlovenianResort(
        val key: SlovenianResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "si_live_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Croatian ski resort served via the single-request SkiResort.info batch live feed.
     */
    data class CroatianResort(
        val key: CroatianResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "hr_live_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * French ski resort served via the single-request SkiResort.info batch live feed.
     */
    data class FrenchResort(
        val key: FrenchResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "fr_live_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Norwegian ski resort served via the single-request SkiResort.info batch live feed.
     */
    data class NorwegianResort(
        val key: NorwegianResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "no_live_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Swedish ski resort served via the single-request SkiResort.info batch live feed.
     */
    data class SwedishResort(
        val key: SwedishResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "se_live_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Spanish ski resort served via the single-request SkiResort.info batch live feed.
     */
    data class SpanishResort(
        val key: SpanishResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "es_live_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Japanese ski resort served via the single-request SkiResort.info batch live feed.
     */
    data class JapaneseResort(
        val key: JapaneseResortKey
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "jp_live_${key.slug}"
        override val canonicalName: String = key.canonicalName
        override val providerName: String = key.providerName
    }

    /**
     * Intermaps live resort status JSON API (`/data?lang=en`) for Austria, Germany, Switzerland, and Italy.
     */
    data class IntermapsResort(
        val slug: String,
        val dataUrl: String,
        override val canonicalName: String,
        override val providerName: String = "Intermaps Live",
        val countryPrefix: String = "at"
    ) : BuiltInLiveFeedTarget {
        override val cacheKeySlug: String = "${countryPrefix}_intermaps_$slug"

        companion object {
            val STUHLECK = IntermapsResort(
                slug = "stuhleck",
                dataUrl = "https://winter.intermaps.com/stuhleck/data?lang=en",
                canonicalName = "Stuhleck"
            )

            val SEMMERING = IntermapsResort(
                slug = "semmering",
                dataUrl = "https://winter.intermaps.com/semmering/data?lang=en",
                canonicalName = "Semmering – Hirschenkogel"
            )

            val HOCHKAR = IntermapsResort(
                slug = "hochkar",
                dataUrl = "https://winter.intermaps.com/hochkar/data?lang=en",
                canonicalName = "Hochkar"
            )

            val OETSCHER = IntermapsResort(
                slug = "oetscher",
                dataUrl = "https://winter.intermaps.com/oetscher/data?lang=en",
                canonicalName = "Lackenhof am Ötscher"
            )

            val SCHLADMING_DACHSTEIN = IntermapsResort(
                slug = "schladming_dachstein",
                dataUrl = "https://winter.intermaps.com/schladming_dachstein/data?lang=en",
                canonicalName = "Schladming – Dachstein"
            )

            val KREISCHBERG = IntermapsResort(
                slug = "kreischberg",
                dataUrl = "https://winter.intermaps.com/kreischberg/data?lang=en",
                canonicalName = "Kreischberg"
            )

            val OBERTAUERN = IntermapsResort(
                slug = "obertauern",
                dataUrl = "https://winter.intermaps.com/obertauern/data?lang=en",
                canonicalName = "Obertauern"
            )

            val DACHSTEIN_WEST = IntermapsResort(
                slug = "dachstein_west",
                dataUrl = "https://winter.intermaps.com/dachstein_west/data?lang=en",
                canonicalName = "Dachstein West"
            )

            val HINTERSTODER = IntermapsResort(
                slug = "hinterstoder",
                dataUrl = "https://winter.intermaps.com/hinterstoder/data?lang=en",
                canonicalName = "Hinterstoder"
            )

            val SNOW_SPACE_SALZBURG = IntermapsResort(
                slug = "salzburger_sportwelt",
                dataUrl = "https://winter.intermaps.com/salzburger_sportwelt/data?lang=en",
                canonicalName = "Snow Space Salzburg (Ski amadé)"
            )

            val SAALBACH = IntermapsResort(
                slug = "saalbach_hinterglemm_leogang_fieberbrunn",
                dataUrl = "https://winter.intermaps.com/saalbach_hinterglemm_leogang_fieberbrunn/data?lang=en",
                canonicalName = "Saalbach Hinterglemm Leogang Fieberbrunn"
            )

            val KITZSTEINHORN = IntermapsResort(
                slug = "kitzsteinhorn",
                dataUrl = "https://winter.intermaps.com/kitzsteinhorn/data?lang=en",
                canonicalName = "Kitzsteinhorn – Kaprun"
            )

            val ZELL_AM_SEE = IntermapsResort(
                slug = "zell_am_see",
                dataUrl = "https://winter.intermaps.com/zell_am_see/data?lang=en",
                canonicalName = "Zell am See – Kaprun"
            )

            val KITZSKI = IntermapsResort(
                slug = "kitzski",
                dataUrl = "https://winter.intermaps.com/kitzski/data?lang=en",
                canonicalName = "Kitzbühel (KitzSki)"
            )

            val SOELDEN = IntermapsResort(
                slug = "soelden",
                dataUrl = "https://winter.intermaps.com/soelden/data?lang=en",
                canonicalName = "Sölden"
            )

            val ISCHGL = IntermapsResort(
                slug = "silvretta_arena",
                dataUrl = "https://winter.intermaps.com/silvretta_arena/data?lang=en",
                canonicalName = "Ischgl – Silvretta Arena"
            )

            val SKI_ARLBERG = IntermapsResort(
                slug = "skiarlberg",
                dataUrl = "https://winter.intermaps.com/skiarlberg/data?lang=en",
                canonicalName = "Ski Arlberg"
            )

            val ZILLERTAL_ARENA = IntermapsResort(
                slug = "zillertalarena",
                dataUrl = "https://zillertal.intermaps.com/zillertalarena/data?lang=en",
                canonicalName = "Zillertal Arena"
            )

            val HINTERTUX = IntermapsResort(
                slug = "hintertuxer_gletscher",
                dataUrl = "https://winter.intermaps.com/hintertuxer_gletscher/data?lang=en",
                canonicalName = "Hintertuxer Gletscher"
            )

            val NASSFELD = IntermapsResort(
                slug = "nassfeld",
                dataUrl = "https://winter.intermaps.com/nassfeld/data?lang=en",
                canonicalName = "Nassfeld"
            )

            val SKIWELT = IntermapsResort(
                slug = "skiwelt",
                dataUrl = "https://winter.intermaps.com/skiwelt/data?lang=en",
                canonicalName = "SkiWelt Wilder Kaiser – Brixental"
            )

            val ALL_AUSTRIAN: List<IntermapsResort> = listOf(
                STUHLECK,
                SEMMERING,
                HOCHKAR,
                OETSCHER,
                SCHLADMING_DACHSTEIN,
                KREISCHBERG,
                OBERTAUERN,
                DACHSTEIN_WEST,
                HINTERSTODER,
                SNOW_SPACE_SALZBURG,
                SAALBACH,
                KITZSTEINHORN,
                ZELL_AM_SEE,
                KITZSKI,
                SOELDEN,
                ISCHGL,
                SKI_ARLBERG,
                ZILLERTAL_ARENA,
                HINTERTUX,
                NASSFELD,
                SKIWELT
            )
        }
    }
}
