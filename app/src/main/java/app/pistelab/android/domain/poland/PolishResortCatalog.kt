package app.pistelab.android.domain.poland

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.PolishNativeResortKey
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Built-in preset for top 20 Polish ski resorts (1 TMR Live + 19 Polish native live feeds)
 * with verified coordinates, summit/base elevations (SI meters), IMGW-PIB weather station IDs,
 * official TOPR/GOPR EAWS avalanche region (when inside a monitored range), and binary-verified
 * HTTPS JPEG webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class PolishSkiResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val latitude: Double,
    val longitude: Double,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val matchRadiusMeters: Double,
    val liveFeedTarget: BuiltInLiveFeedTarget,
    val imgwStationIds: List<String> = emptyList(),
    val avalancheRegion: PolishAvalancheRegion? = null,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "PL",
        latitude = latitude,
        longitude = longitude,
        summitElevationMeters = summitElevationMeters,
        baseElevationMeters = baseElevationMeters,
        isPinned = false,
        source = ResortSource.PRESET,
        adminRegion = mountainRange
    )
}

/**
 * Canonical pure-Kotlin registry of 20 verified Polish ski resorts across Tatry/Podhale, Pieniny,
 * Beskidy, and Sudety/Karkonosze.
 */
object PolishResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    val SZCZYRK = PolishSkiResortPreset(
        id = "pl_szczyrk",
        name = "Szczyrk Mountain Resort",
        shortName = "Szczyrk",
        aliases = listOf(
            "szczyrk",
            "szczyrk mountain resort",
            "szczyrkowski",
            "smr szczyrk",
            "hala skrzyczenska",
            "solisko"
        ),
        mountainRange = "Beskid Śląski",
        latitude = 49.6870,
        longitude = 18.9990,
        summitElevationMeters = 1257,
        baseElevationMeters = 590,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.SZCZYRK,
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_SZCZYRK.id,
            PolishStationsAndWebcams.STATION_BIELSKO_BIALA.id,
            PolishStationsAndWebcams.STATION_WISLA.id
        ),
        avalancheRegion = null,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_szczyrk")
    )

    val KOTELNICA_BIALCZANSKA = PolishSkiResortPreset(
        id = "pl_kotelnica_bialczanska",
        name = "Białka Tatrzańska – Kotelnica",
        shortName = "Kotelnica Białczańska",
        aliases = listOf(
            "kotelnica",
            "kotelnica bialczanska",
            "bialka tatrzanska",
            "bialka tatrzanska kotelnica",
            "bania",
            "kaniolowka"
        ),
        mountainRange = "Podhale / Tatry",
        latitude = 49.3894,
        longitude = 20.1008,
        summitElevationMeters = 918,
        baseElevationMeters = 680,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.KOTELNICA_BIALCZANSKA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_BUKOWINA_TATRZANSKA.id,
            PolishStationsAndWebcams.STATION_PORONIN.id,
            PolishStationsAndWebcams.STATION_ZAKOPANE.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_kotelnica_bialczanska")
    )

    val KASPROWY_WIERCH = PolishSkiResortPreset(
        id = "pl_kasprowy_wierch",
        name = "Kasprowy Wierch (Zakopane)",
        shortName = "Kasprowy Wierch",
        aliases = listOf(
            "kasprowy wierch",
            "kasprowy",
            "pkl kasprowy wierch",
            "kuznice",
            "gasienicowa",
            "goryczkowa"
        ),
        mountainRange = "Tatry Wysokie",
        latitude = 49.2323,
        longitude = 19.9817,
        summitElevationMeters = 1987,
        baseElevationMeters = 1014,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.KASPROWY_WIERCH),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_KASPROWY_WIERCH.id,
            PolishStationsAndWebcams.STATION_HALA_GASIENICOWA.id,
            PolishStationsAndWebcams.STATION_ZAKOPANE.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_kasprowy_wierch")
    )

    val JAWORZYNA_KRYNICKA = PolishSkiResortPreset(
        id = "pl_jaworzyna_krynicka",
        name = "Jaworzyna Krynicka (Krynica-Zdrój)",
        shortName = "Jaworzyna Krynicka",
        aliases = listOf(
            "jaworzyna krynicka",
            "jaworzyna",
            "krynica zdroj",
            "pkl jaworzyna krynicka"
        ),
        mountainRange = "Beskid Sądecki",
        latitude = 49.4190,
        longitude = 20.9033,
        summitElevationMeters = 1114,
        baseElevationMeters = 645,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.JAWORZYNA_KRYNICKA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_JAWORZYNA_KRYNICKA.id,
            PolishStationsAndWebcams.STATION_KRYNICA.id,
            PolishStationsAndWebcams.STATION_TYLICZ.id
        ),
        avalancheRegion = null,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_jaworzyna_krynicka")
    )

    val ZIELENIEC = PolishSkiResortPreset(
        id = "pl_zieleniec",
        name = "Zieleniec Sport Arena",
        shortName = "Zieleniec",
        aliases = listOf(
            "zieleniec",
            "zieleniec sport arena",
            "zieleniec ski arena",
            "duszniki zdroj zieleniec"
        ),
        mountainRange = "Sudety / Góry Orlickie",
        latitude = 50.3358,
        longitude = 16.3897,
        summitElevationMeters = 960,
        baseElevationMeters = 800,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.ZIELENIEC),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_KLODZKO.id,
            PolishStationsAndWebcams.STATION_SNIEZNIK.id,
            PolishStationsAndWebcams.STATION_SNIEZKA.id
        ),
        avalancheRegion = null,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_zieleniec")
    )

    val CZARNA_GORA = PolishSkiResortPreset(
        id = "pl_czarna_gora",
        name = "Czarna Góra Resort",
        shortName = "Czarna Góra",
        aliases = listOf(
            "czarna gora",
            "czarna gora resort",
            "sienna czarna gora",
            "luxtorpeda czarna gora"
        ),
        mountainRange = "Sudety / Masyw Śnieżnika",
        latitude = 50.2597,
        longitude = 16.8194,
        summitElevationMeters = 1205,
        baseElevationMeters = 785,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.CZARNA_GORA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_SNIEZNIK.id,
            PolishStationsAndWebcams.STATION_KLODZKO.id
        ),
        avalancheRegion = null,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_czarna_gora")
    )

    val SZRENICA = PolishSkiResortPreset(
        id = "pl_szrenica",
        name = "Szklarska Poręba – Ski Arena Szrenica",
        shortName = "Szrenica",
        aliases = listOf(
            "szrenica",
            "ski arena szrenica",
            "szklarska poreba",
            "szklarska poreba szrenica",
            "sudety lift"
        ),
        mountainRange = "Sudety / Karkonosze",
        latitude = 50.8058,
        longitude = 15.5133,
        summitElevationMeters = 1362,
        baseElevationMeters = 710,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.SZRENICA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_SZKLARSKA_POREBA.id,
            PolishStationsAndWebcams.STATION_JAKUSZYCE.id,
            PolishStationsAndWebcams.STATION_SNIEZKA.id
        ),
        avalancheRegion = PolishAvalancheRegion.KARKONOSZE,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_szrenica")
    )

    val KARPACZ_KOPA = PolishSkiResortPreset(
        id = "pl_karpacz_kopa",
        name = "Karpacz Ski Arena (Kopa)",
        shortName = "Karpacz – Kopa",
        aliases = listOf(
            "karpacz",
            "karpacz kopa",
            "karpacz ski arena",
            "kopa karpacz",
            "zlotowka karpacz"
        ),
        mountainRange = "Sudety / Karkonosze",
        latitude = 50.7495,
        longitude = 15.7302,
        summitElevationMeters = 1377,
        baseElevationMeters = 820,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.KARPACZ_KOPA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_SNIEZKA.id,
            PolishStationsAndWebcams.STATION_KARPACZ.id,
            PolishStationsAndWebcams.STATION_JELENIA_GORA.id
        ),
        avalancheRegion = PolishAvalancheRegion.KARKONOSZE,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_karpacz_kopa")
    )

    val SWIERADOW_SKISUN = PolishSkiResortPreset(
        id = "pl_swieradow_skisun",
        name = "Świeradów-Zdrój – Ski & Sun",
        shortName = "Świeradów – Ski & Sun",
        aliases = listOf(
            "swieradow zdroj",
            "swieradow",
            "ski and sun",
            "ski sun",
            "skisun",
            "stog izerski"
        ),
        mountainRange = "Sudety / Góry Izerskie",
        latitude = 50.8920,
        longitude = 15.3247,
        summitElevationMeters = 1060,
        baseElevationMeters = 617,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.SWIERADOW_SKISUN),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_SWIERADOW_ZDROJ.id,
            PolishStationsAndWebcams.STATION_JAKUSZYCE.id,
            PolishStationsAndWebcams.STATION_SZKLARSKA_POREBA.id
        ),
        avalancheRegion = PolishAvalancheRegion.KARKONOSZE,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_swieradow_skisun")
    )

    val RUSIN_SKI = PolishSkiResortPreset(
        id = "pl_rusin_ski",
        name = "Bukowina Tatrzańska – Rusiń-Ski",
        shortName = "Rusiń-Ski",
        aliases = listOf(
            "rusin ski",
            "rusinski",
            "bukowina tatrzanska",
            "bukowina tatrzanska rusin ski"
        ),
        mountainRange = "Podhale / Tatry",
        latitude = 49.3555,
        longitude = 20.0972,
        summitElevationMeters = 932,
        baseElevationMeters = 809,
        matchRadiusMeters = 3_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.RUSIN_SKI),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_BUKOWINA_TATRZANSKA.id,
            PolishStationsAndWebcams.STATION_PORONIN.id,
            PolishStationsAndWebcams.STATION_ZAKOPANE.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_rusin_ski")
    )

    val JURGOW_SKI = PolishSkiResortPreset(
        id = "pl_jurgow_ski",
        name = "Jurgów Ski",
        shortName = "Jurgów Ski",
        aliases = listOf(
            "jurgow",
            "jurgow ski",
            "hawran jurgow"
        ),
        mountainRange = "Podhale / Spisz",
        latitude = 49.3133,
        longitude = 20.1456,
        summitElevationMeters = 1038,
        baseElevationMeters = 838,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.JURGOW_SKI),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_BUKOWINA_TATRZANSKA.id,
            PolishStationsAndWebcams.STATION_PORONIN.id,
            PolishStationsAndWebcams.STATION_KASPROWY_WIERCH.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_jurgow_ski")
    )

    val SZYMOSZKOWA = PolishSkiResortPreset(
        id = "pl_szymoszkowa",
        name = "Polana Szymoszkowa (Zakopane)",
        shortName = "Polana Szymoszkowa",
        aliases = listOf(
            "szymoszkowa",
            "polana szymoszkowa",
            "zakopane szymoszkowa"
        ),
        mountainRange = "Tatry / Zakopane",
        latitude = 49.2917,
        longitude = 19.9355,
        summitElevationMeters = 1126,
        baseElevationMeters = 860,
        matchRadiusMeters = 2_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.SZYMOSZKOWA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_GUBALOWKA.id,
            PolishStationsAndWebcams.STATION_ZAKOPANE.id,
            PolishStationsAndWebcams.STATION_KASPROWY_WIERCH.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_szymoszkowa")
    )

    val HARENDA = PolishSkiResortPreset(
        id = "pl_harenda",
        name = "Harenda (Zakopane)",
        shortName = "Harenda",
        aliases = listOf(
            "harenda",
            "harenda zakopane",
            "zakopane harenda"
        ),
        mountainRange = "Tatry / Zakopane",
        latitude = 49.3156,
        longitude = 19.9922,
        summitElevationMeters = 980,
        baseElevationMeters = 770,
        matchRadiusMeters = 2_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.HARENDA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_ZAKOPANE.id,
            PolishStationsAndWebcams.STATION_PORONIN.id,
            PolishStationsAndWebcams.STATION_GUBALOWKA.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_harenda")
    )

    val CZORSZTYN_SKI = PolishSkiResortPreset(
        id = "pl_czorsztyn_ski",
        name = "Czorsztyn-Ski (Kluszkowce)",
        shortName = "Czorsztyn-Ski",
        aliases = listOf(
            "czorsztyn ski",
            "czorsztyn",
            "kluszkowce",
            "wdzar kluszkowce"
        ),
        mountainRange = "Pieniny / Gorce",
        latitude = 49.4547,
        longitude = 20.3125,
        summitElevationMeters = 767,
        baseElevationMeters = 596,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.CZORSZTYN_SKI),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_TURBACZ.id,
            PolishStationsAndWebcams.STATION_BUKOWINA_TATRZANSKA.id,
            PolishStationsAndWebcams.STATION_NOWY_SACZ.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_czorsztyn_ski")
    )

    val GRAPA_SKI = PolishSkiResortPreset(
        id = "pl_grapa_ski",
        name = "GrapaSki (Czarna Góra)",
        shortName = "GrapaSki",
        aliases = listOf(
            "grapaski",
            "grapa ski",
            "grapa litwinka",
            "litwinka czarna gora"
        ),
        mountainRange = "Podhale / Spisz",
        latitude = 49.3667,
        longitude = 20.1303,
        summitElevationMeters = 902,
        baseElevationMeters = 751,
        matchRadiusMeters = 3_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.GRAPA_SKI),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_BUKOWINA_TATRZANSKA.id,
            PolishStationsAndWebcams.STATION_PORONIN.id,
            PolishStationsAndWebcams.STATION_ZAKOPANE.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_grapa_ski")
    )

    val SKI_SUCHE = PolishSkiResortPreset(
        id = "pl_ski_suche",
        name = "Ski Suche (Poronin)",
        shortName = "Ski Suche",
        aliases = listOf(
            "ski suche",
            "suche",
            "suche poronin",
            "poronin ski suche"
        ),
        mountainRange = "Podhale / Tatry",
        latitude = 49.3278,
        longitude = 19.9972,
        summitElevationMeters = 910,
        baseElevationMeters = 770,
        matchRadiusMeters = 2_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.SKI_SUCHE),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_PORONIN.id,
            PolishStationsAndWebcams.STATION_ZAKOPANE.id,
            PolishStationsAndWebcams.STATION_GUBALOWKA.id
        ),
        avalancheRegion = PolishAvalancheRegion.TATRY,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_ski_suche")
    )

    val MOSORNY_GRON = PolishSkiResortPreset(
        id = "pl_mosorny_gron",
        name = "Mosorny Groń (Zawoja)",
        shortName = "Mosorny Groń",
        aliases = listOf(
            "mosorny gron",
            "zawoja",
            "pkl mosorny gron",
            "babia gora zawoja"
        ),
        mountainRange = "Beskid Żywiecki",
        latitude = 49.6228,
        longitude = 19.5514,
        summitElevationMeters = 1045,
        baseElevationMeters = 710,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.MOSORNY_GRON),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_ZAWOJA.id,
            PolishStationsAndWebcams.STATION_MARKOWE_SZCZAWINY.id,
            PolishStationsAndWebcams.STATION_KORBIELOW.id
        ),
        avalancheRegion = PolishAvalancheRegion.BABIA_GORA,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_mosorny_gron")
    )

    val WISLA_SOSZOW = PolishSkiResortPreset(
        id = "pl_wisla_soszow",
        name = "Wisła – Soszów",
        shortName = "Wisła – Soszów",
        aliases = listOf(
            "soszow",
            "wisla soszow",
            "soszow wisla"
        ),
        mountainRange = "Beskid Śląski",
        latitude = 49.6347,
        longitude = 18.8428,
        summitElevationMeters = 886,
        baseElevationMeters = 600,
        matchRadiusMeters = 3_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.WISLA_SOSZOW),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_WISLA.id,
            PolishStationsAndWebcams.STATION_ISTEBNA_KUBALONKA.id,
            PolishStationsAndWebcams.STATION_SZCZYRK.id
        ),
        avalancheRegion = null,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_wisla_soszow")
    )

    val WISLA_NOWA_OSADA = PolishSkiResortPreset(
        id = "pl_wisla_nowa_osada",
        name = "Wisła – Nowa Osada",
        shortName = "Wisła – Nowa Osada",
        aliases = listOf(
            "nowa osada",
            "wisla nowa osada",
            "nowa osada wisla",
            "wislanski skipass"
        ),
        mountainRange = "Beskid Śląski",
        latitude = 49.6442,
        longitude = 18.8842,
        summitElevationMeters = 670,
        baseElevationMeters = 470,
        matchRadiusMeters = 3_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.WISLA_NOWA_OSADA),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_WISLA.id,
            PolishStationsAndWebcams.STATION_ISTEBNA_KUBALONKA.id,
            PolishStationsAndWebcams.STATION_SZCZYRK.id
        ),
        avalancheRegion = null,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_wisla_nowa_osada")
    )

    val PILSKO = PolishSkiResortPreset(
        id = "pl_pilsko",
        name = "Korbielów – Pilsko",
        shortName = "Korbielów – Pilsko",
        aliases = listOf(
            "pilsko",
            "korbielow",
            "korbielow pilsko",
            "pilsko jontek",
            "hala miziowa"
        ),
        mountainRange = "Beskid Żywiecki",
        latitude = 49.5553,
        longitude = 19.3422,
        summitElevationMeters = 1478,
        baseElevationMeters = 690,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.PolishNativeResort(PolishNativeResortKey.PILSKO),
        imgwStationIds = listOf(
            PolishStationsAndWebcams.STATION_KORBIELOW.id,
            PolishStationsAndWebcams.STATION_MARKOWE_SZCZAWINY.id,
            PolishStationsAndWebcams.STATION_ZAWOJA.id
        ),
        avalancheRegion = PolishAvalancheRegion.BABIA_GORA,
        webcams = PolishStationsAndWebcams.webcamsForResort("pl_pilsko")
    )

    val ALL_PRESETS: List<PolishSkiResortPreset> = listOf(
        SZCZYRK,
        KOTELNICA_BIALCZANSKA,
        KASPROWY_WIERCH,
        JAWORZYNA_KRYNICKA,
        ZIELENIEC,
        CZARNA_GORA,
        SZRENICA,
        KARPACZ_KOPA,
        SWIERADOW_SKISUN,
        RUSIN_SKI,
        JURGOW_SKI,
        SZYMOSZKOWA,
        HARENDA,
        CZORSZTYN_SKI,
        GRAPA_SKI,
        SKI_SUCHE,
        MOSORNY_GRON,
        WISLA_SOSZOW,
        WISLA_NOWA_OSADA,
        PILSKO
    )

    val LIVE_FEED_PRESETS: List<PolishSkiResortPreset> = ALL_PRESETS

    fun findById(id: String?): PolishSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    /**
     * Finds the nearest Polish ski resort preset to ([latitude], [longitude]) within
     * [maxDistanceMeters] (defaults to each preset's [PolishSkiResortPreset.matchRadiusMeters]
     * when `null`).
     */
    fun findNearest(
        latitude: Double,
        longitude: Double,
        maxDistanceMeters: Double? = null
    ): PolishSkiResortPreset? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        return ALL_PRESETS
            .map { preset ->
                preset to GeoMath.haversineDistanceMeters(
                    lat1 = latitude,
                    lon1 = longitude,
                    lat2 = preset.latitude,
                    lon2 = preset.longitude
                )
            }
            .filter { (preset, dist) ->
                val limit = maxDistanceMeters ?: preset.matchRadiusMeters
                dist <= limit
            }
            .minByOrNull { it.second }
            ?.first
    }

    /**
     * Resolves a Polish ski resort preset by explicit resort name/alias first, then by GPS proximity
     * within each resort's [PolishSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): PolishSkiResortPreset? {
        matchByName(resortName)?.let { return it }
        if (latitude != null && longitude != null) {
            return findNearest(latitude = latitude, longitude = longitude)
        }
        return null
    }

    internal fun matchByNameExact(resortName: String?): PolishSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { it == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): PolishSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            val pNorm = normalize(preset.shortName)
            containsWholePhrase(normName, pNorm) ||
                preset.aliases.any { alias ->
                    alias.length >= 5 && containsWholePhrase(normName, alias)
                }
        }
    }

    private fun matchByName(resortName: String?): PolishSkiResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    fun searchPresets(query: String): List<PolishSkiResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        return ALL_PRESETS.filter { preset ->
            normalize(preset.name).contains(norm) ||
                normalize(preset.mountainRange).contains(norm) ||
                preset.aliases.any { it.contains(norm) }
        }
    }

    fun resolveImgwStations(
        preset: PolishSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        limit: Int = 3
    ): List<ImgwStationSpec> = PolishStationsAndWebcams.resolveStations(
        preferredIds = preset?.imgwStationIds.orEmpty(),
        latitude = latitude ?: preset?.latitude,
        longitude = longitude ?: preset?.longitude,
        limit = limit
    )

    fun resolveAvalancheRegion(
        preset: PolishSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): PolishAvalancheRegion? {
        if (preset != null) return preset.avalancheRegion
        return PolishAvalancheCatalog.resolveRegionOrNull(latitude, longitude)
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isEmpty() || haystack.length < needle.length) return false
        return " $haystack ".contains(" $needle ")
    }

    internal fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
            .replace('ł', 'l')
            .replace('Ł', 'l')
        return NON_ALNUM_REGEX.replace(ascii.lowercase(Locale.ROOT), " ").trim()
    }
}
