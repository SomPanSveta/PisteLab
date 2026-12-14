package app.pistelab.android.domain.status

import app.pistelab.android.domain.slovakia.TmrResortKey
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
}
