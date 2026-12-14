package app.pistelab.android.domain.switzerland

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SwissNativeResortKey
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Geographic ski region classification within Switzerland.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class SwissSkiRegion {
    VALAIS,
    BERNESE_OBERLAND,
    GRAUBUENDEN,
    CENTRAL_SWITZERLAND,
    EASTERN_SWITZERLAND
}

/**
 * Axis-aligned WGS84 bounding box for a Swiss ski resort area.
 */
data class SwissGeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon
}

/**
 * Built-in preset for top 20 Swiss ski resorts (16 Intermaps Live JSON + 4 Tier-1 native live
 * feeds) with verified coordinates, bounding boxes, summit/base elevations (SI meters), SLF
 * `CH-*` avalanche micro-region codes, MeteoSwiss SwissMetNet & SLF IMIS station IDs, and 40
 * binary-verified live HTTPS JPEG webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class SwissSkiResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val region: SwissSkiRegion,
    val latitude: Double,
    val longitude: Double,
    val bounds: SwissGeoBounds,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val matchRadiusMeters: Double,
    val liveFeedTarget: BuiltInLiveFeedTarget?,
    val nativeFeedSlug: String? = null,
    val slfAvalancheRegionCode: String,
    val meteoSwissStationIds: List<String> = emptyList(),
    val slfImisStationCodes: List<String> = emptyList(),
    val webcams: List<ResortWebcam> = emptyList()
) {
    val isNativeLiveFeed: Boolean
        get() = nativeFeedSlug != null

    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "CH",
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
 * Canonical pure-Kotlin registry of 20 major Swiss ski resorts (16 Intermaps Live JSON + 4 Tier-1
 * native feeds: Zermatt, Flims Laax Falera, Adelboden–Lenk, Flumserberg), wired to MeteoSwiss
 * SwissMetNet + SLF IMIS alpine stations, WSL/SLF CAAMLv6 `CH-*` avalanche micro-regions, and 40
 * binary-verified live HTTPS JPEG webcams.
 */
object SwissResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    // -------------------------------------------------------------------------
    // 16 Intermaps Live JSON Swiss Resorts
    // -------------------------------------------------------------------------

    val VERBIER_4_VALLEES = SwissSkiResortPreset(
        id = "ch_verbier_4_vallees",
        name = "Verbier – 4 Vallées",
        shortName = "Verbier",
        aliases = listOf(
            "verbier",
            "4 vallees",
            "les 4 vallees",
            "quatre vallees",
            "verbier 4 vallees",
            "nendaz",
            "veyso",
            "veysonnaz",
            "thyon",
            "mont fort",
            "la tzoumaz"
        ),
        mountainRange = "Valais Alps",
        region = SwissSkiRegion.VALAIS,
        latitude = 46.0961,
        longitude = 7.2286,
        bounds = SwissGeoBounds(minLat = 46.040, maxLat = 46.190, minLon = 7.170, maxLon = 7.420),
        summitElevationMeters = 3330,
        baseElevationMeters = 821,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "les_4_vallees",
            dataUrl = "https://winter.intermaps.com/les_4_vallees/data?lang=en",
            canonicalName = "Verbier – 4 Vallées",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-4115",
        meteoSwissStationIds = listOf("EVO", "GSB"),
        slfImisStationCodes = listOf("ATT2", "FNH2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_verbier_4_vallees"].orEmpty()
    )

    val JUNGFRAU = SwissSkiResortPreset(
        id = "ch_jungfrau",
        name = "Jungfrau Region",
        shortName = "Jungfrau",
        aliases = listOf(
            "jungfrau",
            "jungfrau region",
            "grindelwald",
            "wengen",
            "muerren",
            "murren",
            "schilthorn",
            "kleine scheidegg",
            "maennlichen",
            "mannlichen",
            "grindelwald first"
        ),
        mountainRange = "Bernese Oberland",
        region = SwissSkiRegion.BERNESE_OBERLAND,
        latitude = 46.6242,
        longitude = 8.0414,
        bounds = SwissGeoBounds(minLat = 46.530, maxLat = 46.690, minLon = 7.830, maxLon = 8.120),
        summitElevationMeters = 2970,
        baseElevationMeters = 943,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "jungfrau",
            dataUrl = "https://winter.intermaps.com/jungfrau/data?lang=en",
            canonicalName = "Jungfrau Region",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-1242",
        meteoSwissStationIds = listOf("JUN", "GRH"),
        slfImisStationCodes = listOf("SCH2", "BORT"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_jungfrau"].orEmpty()
    )

    val DAVOS_KLOSTERS = SwissSkiResortPreset(
        id = "ch_davos_klosters",
        name = "Davos Klosters",
        shortName = "Davos Klosters",
        aliases = listOf(
            "davos",
            "klosters",
            "davos klosters",
            "parsenn",
            "jakobshorn",
            "weissfluhjoch",
            "madrisa",
            "rinerhorn",
            "pischa"
        ),
        mountainRange = "Graubünden / Plessur Alps",
        region = SwissSkiRegion.GRAUBUENDEN,
        latitude = 46.8027,
        longitude = 9.8360,
        bounds = SwissGeoBounds(minLat = 46.720, maxLat = 46.900, minLon = 9.740, maxLon = 9.950),
        summitElevationMeters = 2844,
        baseElevationMeters = 1124,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "davos",
            dataUrl = "https://winter.intermaps.com/davos/data?lang=en",
            canonicalName = "Davos Klosters",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-5123",
        meteoSwissStationIds = listOf("WFJ", "DAV"),
        slfImisStationCodes = listOf("WFJ2", "SLF2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_davos_klosters"].orEmpty()
    )

    val AROSA_LENZERHEIDE = SwissSkiResortPreset(
        id = "ch_arosa_lenzerheide",
        name = "Arosa Lenzerheide",
        shortName = "Arosa Lenzerheide",
        aliases = listOf(
            "arosa",
            "lenzerheide",
            "arosa lenzerheide",
            "weisshorn",
            "parpaner rothorn",
            "urdenbahn",
            "hoernli",
            "hornli"
        ),
        mountainRange = "Graubünden / Plessur Alps",
        region = SwissSkiRegion.GRAUBUENDEN,
        latitude = 46.7276,
        longitude = 9.5572,
        bounds = SwissGeoBounds(minLat = 46.690, maxLat = 46.810, minLon = 9.500, maxLon = 9.720),
        summitElevationMeters = 2865,
        baseElevationMeters = 1229,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "arosa_lenzerheide",
            dataUrl = "https://winter.intermaps.com/arosa_lenzerheide/data?lang=en",
            canonicalName = "Arosa Lenzerheide",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-5221",
        meteoSwissStationIds = listOf("ARO", "WFJ"),
        slfImisStationCodes = listOf("PAR2", "ARO2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_arosa_lenzerheide"].orEmpty()
    )

    val SAMNAUN = SwissSkiResortPreset(
        id = "ch_samnaun",
        name = "Samnaun – Silvretta Arena",
        shortName = "Samnaun",
        aliases = listOf(
            "samnaun",
            "samnaun silvretta",
            "silvretta arena samnaun",
            "alp trida",
            "greitspitze",
            "samnaun ischgl"
        ),
        mountainRange = "Samnaun Alps / Engadin",
        region = SwissSkiRegion.GRAUBUENDEN,
        latitude = 46.9436,
        longitude = 10.3600,
        bounds = SwissGeoBounds(minLat = 46.920, maxLat = 47.000, minLon = 10.280, maxLon = 10.420),
        summitElevationMeters = 2872,
        baseElevationMeters = 1846,
        matchRadiusMeters = 7_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "samnaun",
            dataUrl = "https://winter.intermaps.com/samnaun/data?lang=en",
            canonicalName = "Samnaun – Silvretta Arena",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-7121",
        meteoSwissStationIds = listOf("SCU"),
        slfImisStationCodes = listOf("SMN2", "VIN2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_samnaun"].orEmpty()
    )

    val GSTAAD = SwissSkiResortPreset(
        id = "ch_gstaad",
        name = "Gstaad",
        shortName = "Gstaad",
        aliases = listOf(
            "gstaad",
            "gstaad mountain rides",
            "glacier 3000",
            "saanenmoeser",
            "saanenmoser",
            "zweisimmen",
            "schoenried",
            "schonried",
            "rougemont",
            "videmanette",
            "rinderberg"
        ),
        mountainRange = "Bernese Oberland / Saanenland",
        region = SwissSkiRegion.BERNESE_OBERLAND,
        latitude = 46.4728,
        longitude = 7.2869,
        bounds = SwissGeoBounds(minLat = 46.320, maxLat = 46.560, minLon = 7.180, maxLon = 7.400),
        summitElevationMeters = 3000,
        baseElevationMeters = 1050,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "gstaad",
            dataUrl = "https://winter.intermaps.com/gstaad/data?lang=en",
            canonicalName = "Gstaad",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-1222",
        meteoSwissStationIds = listOf("ABO", "MVE"),
        slfImisStationCodes = listOf("LAU2", "DIAB"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_gstaad"].orEmpty()
    )

    val SAAS_FEE = SwissSkiResortPreset(
        id = "ch_saas_fee",
        name = "Saas-Fee / Saastal",
        shortName = "Saas-Fee",
        aliases = listOf(
            "saas fee",
            "saas-fee",
            "saastal",
            "saas grund",
            "saas almagell",
            "mittelallalin",
            "allalin",
            "laengfluh",
            "langfluh"
        ),
        mountainRange = "Valais Alps / Mischabel",
        region = SwissSkiRegion.VALAIS,
        latitude = 46.1089,
        longitude = 7.9278,
        bounds = SwissGeoBounds(minLat = 46.050, maxLat = 46.160, minLon = 7.870, maxLon = 8.010),
        summitElevationMeters = 3573,
        baseElevationMeters = 1800,
        matchRadiusMeters = 7_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "saastal",
            dataUrl = "https://winter.intermaps.com/saastal/data?lang=en",
            canonicalName = "Saas-Fee / Saastal",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-4223",
        meteoSwissStationIds = listOf("GOR", "ZER"),
        slfImisStationCodes = listOf("SAA2", "SAA4"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_saas_fee"].orEmpty()
    )

    val ALETSCH_ARENA = SwissSkiResortPreset(
        id = "ch_aletsch_arena",
        name = "Aletsch Arena",
        shortName = "Aletsch Arena",
        aliases = listOf(
            "aletsch",
            "aletsch arena",
            "riederalp",
            "bettmeralp",
            "fiescheralp",
            "eggishorn",
            "moosfluh"
        ),
        mountainRange = "Valais Alps / Aletsch",
        region = SwissSkiRegion.VALAIS,
        latitude = 46.3910,
        longitude = 8.0650,
        bounds = SwissGeoBounds(minLat = 46.360, maxLat = 46.440, minLon = 8.000, maxLon = 8.150),
        summitElevationMeters = 2869,
        baseElevationMeters = 1845,
        matchRadiusMeters = 7_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "aletsch_arena",
            dataUrl = "https://winter.intermaps.com/aletsch_arena/data?lang=en",
            canonicalName = "Aletsch Arena",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-4214",
        meteoSwissStationIds = listOf("JUN", "GRH"),
        slfImisStationCodes = listOf("FIE2", "BEL2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_aletsch_arena"].orEmpty()
    )

    val ANDERMATT_SEDRUN_DISENTIS = SwissSkiResortPreset(
        id = "ch_andermatt_sedrun_disentis",
        name = "Andermatt–Sedrun–Disentis",
        shortName = "Andermatt",
        aliases = listOf(
            "andermatt",
            "sedrun",
            "disentis",
            "andermatt sedrun",
            "andermatt sedrun disentis",
            "skiarena andermatt sedrun",
            "gemsstock",
            "oberalp",
            "naetschen",
            "natschen"
        ),
        mountainRange = "Gotthard / Urseren",
        region = SwissSkiRegion.CENTRAL_SWITZERLAND,
        latitude = 46.6356,
        longitude = 8.5936,
        bounds = SwissGeoBounds(minLat = 46.590, maxLat = 46.740, minLon = 8.540, maxLon = 8.880),
        summitElevationMeters = 2961,
        baseElevationMeters = 1444,
        matchRadiusMeters = 12_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "andermatt_sedrun_disentis",
            dataUrl = "https://winter.intermaps.com/andermatt_sedrun_disentis/data?lang=en",
            canonicalName = "Andermatt–Sedrun–Disentis",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-2223",
        meteoSwissStationIds = listOf("GUE", "AND", "DIS"),
        slfImisStationCodes = listOf("URS2", "OBR2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_andermatt_sedrun_disentis"].orEmpty()
    )

    val TOGGENBURG = SwissSkiResortPreset(
        id = "ch_toggenburg",
        name = "Toggenburg (Chäserrugg–Wildhaus)",
        shortName = "Toggenburg",
        aliases = listOf(
            "toggenburg",
            "chaeserrugg",
            "chaserrugg",
            "wildhaus",
            "unterwasser",
            "alt st johann",
            "iltios",
            "gamsalp"
        ),
        mountainRange = "Churfirsten / Eastern Switzerland",
        region = SwissSkiRegion.EASTERN_SWITZERLAND,
        latitude = 47.2022,
        longitude = 9.3490,
        bounds = SwissGeoBounds(minLat = 47.145, maxLat = 47.230, minLon = 9.250, maxLon = 9.400),
        summitElevationMeters = 2262,
        baseElevationMeters = 900,
        matchRadiusMeters = 7_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "toggenburg",
            dataUrl = "https://winter.intermaps.com/toggenburg/data?lang=en",
            canonicalName = "Toggenburg (Chäserrugg–Wildhaus)",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-3221",
        meteoSwissStationIds = listOf("SAE"),
        slfImisStationCodes = listOf("CHA2", "WIL2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_toggenburg"].orEmpty()
    )

    val ENGELBERG_TITLIS = SwissSkiResortPreset(
        id = "ch_engelberg_titlis",
        name = "Engelberg–Titlis",
        shortName = "Engelberg",
        aliases = listOf(
            "engelberg",
            "titlis",
            "engelberg titlis",
            "truebsee",
            "trubsee",
            "jochpass",
            "brunni engelberg",
            "stand titlis"
        ),
        mountainRange = "Uri Alps / Central Switzerland",
        region = SwissSkiRegion.CENTRAL_SWITZERLAND,
        latitude = 46.8211,
        longitude = 8.4013,
        bounds = SwissGeoBounds(minLat = 46.750, maxLat = 46.855, minLon = 8.330, maxLon = 8.470),
        summitElevationMeters = 3020,
        baseElevationMeters = 1003,
        matchRadiusMeters = 7_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "engelberg",
            dataUrl = "https://winter.intermaps.com/engelberg/data?lang=en",
            canonicalName = "Engelberg–Titlis",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-2122",
        meteoSwissStationIds = listOf("TIT", "ENG", "PIL"),
        slfImisStationCodes = listOf("TIT2", "TRU2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_engelberg_titlis"].orEmpty()
    )

    val ENGADIN_STMORITZ = SwissSkiResortPreset(
        id = "ch_engadin_stmoritz",
        name = "Engadin St. Moritz (Corviglia)",
        shortName = "St. Moritz",
        aliases = listOf(
            "st moritz",
            "st. moritz",
            "sankt moritz",
            "engadin st moritz",
            "corviglia",
            "piz nair",
            "celerina",
            "suvreta",
            "diavolezza"
        ),
        mountainRange = "Upper Engadin / Albula Alps",
        region = SwissSkiRegion.GRAUBUENDEN,
        latitude = 46.4983,
        longitude = 9.8390,
        bounds = SwissGeoBounds(minLat = 46.465, maxLat = 46.550, minLon = 9.760, maxLon = 9.930),
        summitElevationMeters = 3057,
        baseElevationMeters = 1756,
        matchRadiusMeters = 7_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "engadin_stmoritz",
            dataUrl = "https://winter.intermaps.com/engadin_stmoritz/data?lang=en",
            canonicalName = "Engadin St. Moritz (Corviglia)",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-7114",
        meteoSwissStationIds = listOf("COV", "SAM"),
        slfImisStationCodes = listOf("BEV2", "BER2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_engadin_stmoritz"].orEmpty()
    )

    val CORVATSCH = SwissSkiResortPreset(
        id = "ch_corvatsch",
        name = "Corvatsch / Furtschellas",
        shortName = "Corvatsch",
        aliases = listOf(
            "corvatsch",
            "furtschellas",
            "corvatsch furtschellas",
            "silvaplana",
            "surlej",
            "sils maria",
            "piz corvatsch"
        ),
        mountainRange = "Upper Engadin / Bernina Range",
        region = SwissSkiRegion.GRAUBUENDEN,
        latitude = 46.4530,
        longitude = 9.8210,
        bounds = SwissGeoBounds(minLat = 46.405, maxLat = 46.475, minLon = 9.750, maxLon = 9.870),
        summitElevationMeters = 3303,
        baseElevationMeters = 1870,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "corvatsch",
            dataUrl = "https://winter.intermaps.com/corvatsch/data?lang=en",
            canonicalName = "Corvatsch / Furtschellas",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-7111",
        meteoSwissStationIds = listOf("COV", "SAM"),
        slfImisStationCodes = listOf("BEV2", "MAL2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_corvatsch"].orEmpty()
    )

    val HOCH_YBRIG = SwissSkiResortPreset(
        id = "ch_hoch_ybrig",
        name = "Hoch-Ybrig",
        shortName = "Hoch-Ybrig",
        aliases = listOf(
            "hoch ybrig",
            "hoch-ybrig",
            "ybrig",
            "oberiberg",
            "unteriberg",
            "weglosen",
            "seebli",
            "sternen",
            "laucherenstoeckli"
        ),
        mountainRange = "Schwyz Alps / Central Switzerland",
        region = SwissSkiRegion.CENTRAL_SWITZERLAND,
        latitude = 47.0185,
        longitude = 8.7985,
        bounds = SwissGeoBounds(minLat = 46.985, maxLat = 47.055, minLon = 8.750, maxLon = 8.855),
        summitElevationMeters = 1831,
        baseElevationMeters = 1036,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "hoch_ybrig",
            dataUrl = "https://winter.intermaps.com/hoch_ybrig/data?lang=en",
            canonicalName = "Hoch-Ybrig",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-2132",
        meteoSwissStationIds = listOf("PIL", "SAE"),
        slfImisStationCodes = listOf("YBR2", "ORT2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_hoch_ybrig"].orEmpty()
    )

    val GRAECHEN = SwissSkiResortPreset(
        id = "ch_graechen",
        name = "Grächen",
        shortName = "Grächen",
        aliases = listOf(
            "graechen",
            "grachen",
            "hannigalp",
            "seetalhorn",
            "mattertal graechen"
        ),
        mountainRange = "Valais Alps / Mattertal",
        region = SwissSkiRegion.VALAIS,
        latitude = 46.1956,
        longitude = 7.8394,
        bounds = SwissGeoBounds(minLat = 46.155, maxLat = 46.225, minLon = 7.800, maxLon = 7.905),
        summitElevationMeters = 2868,
        baseElevationMeters = 1619,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "graechen",
            dataUrl = "https://winter.intermaps.com/graechen/data?lang=en",
            canonicalName = "Grächen",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-4221",
        meteoSwissStationIds = listOf("ZER", "GOR"),
        slfImisStationCodes = listOf("SAA2", "ZER2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_graechen"].orEmpty()
    )

    val LAUCHERNALP = SwissSkiResortPreset(
        id = "ch_lauchernalp",
        name = "Lauchernalp – Lötschental",
        shortName = "Lauchernalp",
        aliases = listOf(
            "lauchernalp",
            "loetschental",
            "lotschental",
            "lauchernalp loetschental",
            "wiler loetschental",
            "hockenhorngrat"
        ),
        mountainRange = "Valais / Bernese Alps",
        region = SwissSkiRegion.VALAIS,
        latitude = 46.4090,
        longitude = 7.7720,
        bounds = SwissGeoBounds(minLat = 46.380, maxLat = 46.450, minLon = 7.720, maxLon = 7.830),
        summitElevationMeters = 3111,
        baseElevationMeters = 1417,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "lauchernalp",
            dataUrl = "https://winter.intermaps.com/lauchernalp/data?lang=en",
            canonicalName = "Lauchernalp – Lötschental",
            countryPrefix = "ch"
        ),
        slfAvalancheRegionCode = "CH-4211",
        meteoSwissStationIds = listOf("JUN", "ABO"),
        slfImisStationCodes = listOf("LOE2", "GAN2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_lauchernalp"].orEmpty()
    )

    // -------------------------------------------------------------------------
    // 4 Tier-1 Native Live Feed Swiss Resorts
    // -------------------------------------------------------------------------

    val ZERMATT = SwissSkiResortPreset(
        id = "ch_zermatt",
        name = "Zermatt – Matterhorn Ski Paradise",
        shortName = "Zermatt",
        aliases = listOf(
            "zermatt",
            "matterhorn",
            "matterhorn ski paradise",
            "matterhorn glacier paradise",
            "klein matterhorn",
            "gornergrat",
            "sunnegga",
            "rothorn zermatt",
            "riffelberg"
        ),
        mountainRange = "Valais Alps / Monte Rosa",
        region = SwissSkiRegion.VALAIS,
        latitude = 46.0207,
        longitude = 7.7491,
        bounds = SwissGeoBounds(minLat = 45.930, maxLat = 46.055, minLon = 7.680, maxLon = 7.840),
        summitElevationMeters = 3883,
        baseElevationMeters = 1620,
        matchRadiusMeters = 9_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.ZERMATT),
        nativeFeedSlug = "zermatt",
        slfAvalancheRegionCode = "CH-4222",
        meteoSwissStationIds = listOf("GOR", "ZER"),
        slfImisStationCodes = listOf("ZER2", "ZER4"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_zermatt"].orEmpty()
    )

    val FLIMS_LAAX = SwissSkiResortPreset(
        id = "ch_flims_laax",
        name = "Flims Laax Falera",
        shortName = "Laax",
        aliases = listOf(
            "laax",
            "flims",
            "falera",
            "flims laax",
            "flims laax falera",
            "crap sogn gion",
            "crap masegn",
            "vorab",
            "la siala"
        ),
        mountainRange = "Graubünden / Glarus Alps",
        region = SwissSkiRegion.GRAUBUENDEN,
        latitude = 46.8350,
        longitude = 9.2580,
        bounds = SwissGeoBounds(minLat = 46.790, maxLat = 46.910, minLon = 9.140, maxLon = 9.330),
        summitElevationMeters = 3018,
        baseElevationMeters = 1100,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.LAAX),
        nativeFeedSlug = "laax",
        slfAvalancheRegionCode = "CH-5124",
        meteoSwissStationIds = listOf("CMA", "DIS"),
        slfImisStationCodes = listOf("FLI2", "VAL2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_flims_laax"].orEmpty()
    )

    val ADELBODEN_LENK = SwissSkiResortPreset(
        id = "ch_adelboden_lenk",
        name = "Adelboden–Lenk",
        shortName = "Adelboden–Lenk",
        aliases = listOf(
            "adelboden",
            "lenk",
            "adelboden lenk",
            "silleren",
            "hahnenmoos",
            "metsch",
            "betelberg",
            "tschentenalp",
            "engstligenalp",
            "chuenisbaergli"
        ),
        mountainRange = "Bernese Oberland",
        region = SwissSkiRegion.BERNESE_OBERLAND,
        latitude = 46.4930,
        longitude = 7.5590,
        bounds = SwissGeoBounds(minLat = 46.425, maxLat = 46.535, minLon = 7.420, maxLon = 7.620),
        summitElevationMeters = 2362,
        baseElevationMeters = 1068,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.ADELBODEN_LENK),
        nativeFeedSlug = "adelboden_lenk",
        slfAvalancheRegionCode = "CH-1226",
        meteoSwissStationIds = listOf("ABO"),
        slfImisStationCodes = listOf("ELS2", "LEN2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_adelboden_lenk"].orEmpty()
    )

    val FLUMSERBERG = SwissSkiResortPreset(
        id = "ch_flumserberg",
        name = "Flumserberg",
        shortName = "Flumserberg",
        aliases = listOf(
            "flumserberg",
            "tannenboden",
            "tannenheim",
            "maschgenkamm",
            "prodkamm",
            "leist flumserberg",
            "unterterzen"
        ),
        mountainRange = "Glarus Alps / Heidiland",
        region = SwissSkiRegion.EASTERN_SWITZERLAND,
        latitude = 47.0933,
        longitude = 9.2820,
        bounds = SwissGeoBounds(minLat = 47.040, maxLat = 47.125, minLon = 9.210, maxLon = 9.330),
        summitElevationMeters = 2222,
        baseElevationMeters = 1220,
        matchRadiusMeters = 6_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SwissNativeResort(SwissNativeResortKey.FLUMSERBERG),
        nativeFeedSlug = "flumserberg",
        slfAvalancheRegionCode = "CH-3223",
        meteoSwissStationIds = listOf("SAE"),
        slfImisStationCodes = listOf("FLU2", "TAM2"),
        webcams = SwissStationsAndWebcams.WEBCAMS_BY_RESORT_ID["ch_flumserberg"].orEmpty()
    )

    val INTERMAPS_PRESETS: List<SwissSkiResortPreset> = listOf(
        VERBIER_4_VALLEES,
        JUNGFRAU,
        DAVOS_KLOSTERS,
        AROSA_LENZERHEIDE,
        SAMNAUN,
        GSTAAD,
        SAAS_FEE,
        ALETSCH_ARENA,
        ANDERMATT_SEDRUN_DISENTIS,
        TOGGENBURG,
        ENGELBERG_TITLIS,
        ENGADIN_STMORITZ,
        CORVATSCH,
        HOCH_YBRIG,
        GRAECHEN,
        LAUCHERNALP
    )

    val NATIVE_FEED_PRESETS: List<SwissSkiResortPreset> = listOf(
        ZERMATT,
        FLIMS_LAAX,
        ADELBODEN_LENK,
        FLUMSERBERG
    )

    val ALL_PRESETS: List<SwissSkiResortPreset> = listOf(
        ZERMATT,
        VERBIER_4_VALLEES,
        JUNGFRAU,
        FLIMS_LAAX,
        DAVOS_KLOSTERS,
        AROSA_LENZERHEIDE,
        ENGADIN_STMORITZ,
        CORVATSCH,
        SAAS_FEE,
        ANDERMATT_SEDRUN_DISENTIS,
        ENGELBERG_TITLIS,
        ALETSCH_ARENA,
        GSTAAD,
        ADELBODEN_LENK,
        SAMNAUN,
        FLUMSERBERG,
        TOGGENBURG,
        HOCH_YBRIG,
        GRAECHEN,
        LAUCHERNALP
    )

    private val PRESETS_BY_ID: Map<String, SwissSkiResortPreset> =
        ALL_PRESETS.associateBy { it.id }

    fun findById(id: String?): SwissSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS_BY_ID[id.trim()]
    }

    /**
     * Resolves a Swiss ski resort preset by explicit resort name/alias first (with diacritic and
     * `ß -> ss` normalization), then by closest GPS proximity within each resort's
     * [SwissSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): SwissSkiResortPreset? {
        matchByName(resortName)?.let { return it }

        if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
            return ALL_PRESETS
                .map { preset ->
                    preset to GeoMath.haversineDistanceMeters(
                        lat1 = latitude,
                        lon1 = longitude,
                        lat2 = preset.latitude,
                        lon2 = preset.longitude
                    )
                }
                .filter { (preset, dist) -> dist <= preset.matchRadiusMeters }
                .minByOrNull { it.second }
                ?.first
        }

        return null
    }

    internal fun matchByNameExact(resortName: String?): SwissSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { normalize(it) == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): SwissSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            val pNorm = normalize(preset.shortName)
            containsWholePhrase(normName, pNorm) ||
                preset.aliases.any { alias ->
                    val aNorm = normalize(alias)
                    aNorm.length >= 4 && containsWholePhrase(normName, aNorm)
                }
        }
    }

    private fun matchByName(resortName: String?): SwissSkiResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    /**
     * Matches built-in Swiss presets for instant local search results in Snow Forecast.
     */
    fun searchPresets(query: String): List<SwissSkiResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        return ALL_PRESETS.filter { preset ->
            normalize(preset.name).contains(norm) ||
                normalize(preset.shortName).contains(norm) ||
                normalize(preset.mountainRange).contains(norm) ||
                preset.aliases.any { normalize(it).contains(norm) }
        }
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isEmpty() || haystack.length < needle.length) return false
        return " $haystack ".contains(" $needle ")
    }

    internal fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val expanded = raw.trim().replace("ß", "ss").replace("ẞ", "ss")
        val decomposed = Normalizer.normalize(expanded, Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(ascii.lowercase(Locale.ROOT), " ").trim()
    }
}
