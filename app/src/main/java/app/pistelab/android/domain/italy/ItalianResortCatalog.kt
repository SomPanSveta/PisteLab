package app.pistelab.android.domain.italy

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.ItalianNativeResortKey
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Geographic ski region classification within the Italian Alps.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class ItalianSkiRegion {
    SOUTH_TYROL,
    TRENTINO,
    VENETO,
    FRIULI_VENEZIA_GIULIA,
    LOMBARDY,
    VALLE_DAOSTA,
    PIEDMONT
}

/**
 * Axis-aligned WGS84 bounding box for an Italian ski resort area.
 */
data class ItalianGeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon
}

/**
 * Built-in preset for top 25 Italian ski resorts (6 Intermaps Live JSON + 19 Tier-1 native live
 * feeds) with verified coordinates, bounding boxes, summit/base elevations (SI meters), Italian
 * EAWS CAAMLv6 avalanche scopes & micro-region codes, regional weather networks, and 50
 * binary-verified live HTTPS JPEG webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class ItalianSkiResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val region: ItalianSkiRegion,
    val latitude: Double,
    val longitude: Double,
    val bounds: ItalianGeoBounds,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val matchRadiusMeters: Double,
    val liveFeedTarget: BuiltInLiveFeedTarget?,
    val nativeResortSlug: String? = null,
    val avalancheScope: ItalianAvalancheScope,
    val avalancheRegionCode: String,
    val weatherRegion: ItalyWeatherRegion,
    val webcams: List<ResortWebcam> = emptyList()
) {
    val isNativeLiveFeed: Boolean
        get() = nativeResortSlug != null

    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "IT",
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
 * Canonical pure-Kotlin registry of 25 major Italian ski resorts (6 Intermaps Live JSON +
 * 19 Tier-1 native feeds), wired to official Italian regional weather/snow networks, Euregio /
 * AINEVA / Livigno EAWS CAAMLv6 avalanche scopes, and 50 binary-verified HTTPS JPEG webcams.
 */
object ItalianResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    // -------------------------------------------------------------------------
    // 6 Intermaps Live JSON Italian Resorts
    // -------------------------------------------------------------------------

    val KRONPLATZ = ItalianSkiResortPreset(
        id = "it_kronplatz",
        name = "Kronplatz – Plan de Corones",
        shortName = "Kronplatz",
        aliases = listOf(
            "kronplatz",
            "plan de corones",
            "bruneck",
            "brunico",
            "reischach",
            "riscone",
            "olang",
            "valdaora",
            "st vigil",
            "san vigilio",
            "san vigilio di marebbe"
        ),
        mountainRange = "South Tyrol / Dolomites",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.7391,
        longitude = 11.9577,
        bounds = ItalianGeoBounds(minLat = 46.670, maxLat = 46.800, minLon = 11.880, maxLon = 12.060),
        summitElevationMeters = 2275,
        baseElevationMeters = 935,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "kronplatz",
            dataUrl = "https://winter.intermaps.com/kronplatz/data?lang=en",
            canonicalName = "Kronplatz – Plan de Corones",
            countryPrefix = "it"
        ),
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-19",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_kronplatz"].orEmpty()
    )

    val DREI_ZINNEN = ItalianSkiResortPreset(
        id = "it_drei_zinnen",
        name = "3 Zinnen Dolomites",
        shortName = "3 Zinnen",
        aliases = listOf(
            "3 zinnen",
            "drei zinnen",
            "tre cime",
            "tre cime dolomiti",
            "sexten",
            "sesto",
            "innichen",
            "san candido",
            "helm",
            "monte elmo",
            "rotwand",
            "croda rossa",
            "stiergarten"
        ),
        mountainRange = "South Tyrol / Sexten Dolomites",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.6971,
        longitude = 12.3562,
        bounds = ItalianGeoBounds(minLat = 46.630, maxLat = 46.750, minLon = 12.240, maxLon = 12.440),
        summitElevationMeters = 2223,
        baseElevationMeters = 1140,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "drei_zinnen",
            dataUrl = "https://winter.intermaps.com/drei_zinnen/data?lang=en",
            canonicalName = "3 Zinnen Dolomites",
            countryPrefix = "it"
        ),
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-20",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_drei_zinnen"].orEmpty()
    )

    val SULDEN = ItalianSkiResortPreset(
        id = "it_sulden",
        name = "Sulden am Ortler – Solda",
        shortName = "Sulden",
        aliases = listOf(
            "sulden",
            "solda",
            "sulden am ortler",
            "solda all ortles",
            "ortler",
            "ortles",
            "madriccio",
            "madritsch",
            "trafoi"
        ),
        mountainRange = "South Tyrol / Ortler Alps",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.5201,
        longitude = 10.5908,
        bounds = ItalianGeoBounds(minLat = 46.470, maxLat = 46.570, minLon = 10.520, maxLon = 10.660),
        summitElevationMeters = 3250,
        baseElevationMeters = 1850,
        matchRadiusMeters = 8_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "sulden",
            dataUrl = "https://winter.intermaps.com/sulden/data?lang=en",
            canonicalName = "Sulden am Ortler – Solda",
            countryPrefix = "it"
        ),
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-14",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_sulden"].orEmpty()
    )

    val MERAN_2000 = ItalianSkiResortPreset(
        id = "it_meran_2000",
        name = "Meran 2000 – Merano 2000",
        shortName = "Meran 2000",
        aliases = listOf(
            "meran 2000",
            "merano 2000",
            "meran",
            "merano",
            "hafling",
            "avelengo",
            "falzeben",
            "mittager"
        ),
        mountainRange = "South Tyrol / Sarntal Alps",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.6796,
        longitude = 11.2661,
        bounds = ItalianGeoBounds(minLat = 46.640, maxLat = 46.720, minLon = 11.210, maxLon = 11.330),
        summitElevationMeters = 2300,
        baseElevationMeters = 1609,
        matchRadiusMeters = 8_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "meran",
            dataUrl = "https://winter.intermaps.com/meran/data?lang=en",
            canonicalName = "Meran 2000 – Merano 2000",
            countryPrefix = "it"
        ),
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-08-01",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_meran_2000"].orEmpty()
    )

    val RATSCHINGS = ItalianSkiResortPreset(
        id = "it_ratschings",
        name = "Ratschings–Jaufen – Racines–Giovo",
        shortName = "Ratschings",
        aliases = listOf(
            "ratschings",
            "racines",
            "ratschings jaufen",
            "racines giovo",
            "jaufenpass",
            "passo giovo",
            "sterzing",
            "vipiteno"
        ),
        mountainRange = "South Tyrol / Stubai Alps",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.8648,
        longitude = 11.3085,
        bounds = ItalianGeoBounds(minLat = 46.820, maxLat = 46.910, minLon = 11.240, maxLon = 11.380),
        summitElevationMeters = 2150,
        baseElevationMeters = 1300,
        matchRadiusMeters = 8_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "ratschings_jaufen",
            dataUrl = "https://winter.intermaps.com/ratschings_jaufen/data?lang=en",
            canonicalName = "Ratschings–Jaufen – Racines–Giovo",
            countryPrefix = "it"
        ),
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-04-02",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_ratschings"].orEmpty()
    )

    val TARVISIO = ItalianSkiResortPreset(
        id = "it_tarvisio",
        name = "Tarvisio – Monte Lussari",
        shortName = "Tarvisio",
        aliases = listOf(
            "tarvisio",
            "tarvis",
            "monte lussari",
            "lussari",
            "di prampero",
            "camporosso",
            "sella nevea",
            "tarvisiano"
        ),
        mountainRange = "Friuli-Venezia Giulia / Julian Alps",
        region = ItalianSkiRegion.FRIULI_VENEZIA_GIULIA,
        latitude = 46.4926,
        longitude = 13.5750,
        bounds = ItalianGeoBounds(minLat = 46.440, maxLat = 46.530, minLon = 13.500, maxLon = 13.660),
        summitElevationMeters = 1779,
        baseElevationMeters = 750,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "tarvisio",
            dataUrl = "https://winter.intermaps.com/tarvisio/data?lang=en",
            canonicalName = "Tarvisio – Monte Lussari",
            countryPrefix = "it"
        ),
        avalancheScope = ItalianAvalancheScope.IT_36,
        avalancheRegionCode = "IT-36-UD-04",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_tarvisio"].orEmpty()
    )

    // -------------------------------------------------------------------------
    // 19 Tier-1 Native Italian Resorts (ODH DSS/LTS + Native HTML/JSON)
    // -------------------------------------------------------------------------

    val VAL_GARDENA = ItalianSkiResortPreset(
        id = "it_val_gardena",
        name = "Val Gardena – Alpe di Siusi",
        shortName = "Val Gardena",
        aliases = listOf(
            "val gardena",
            "groeden",
            "groden",
            "gröden",
            "wolkenstein",
            "selva",
            "selva gardena",
            "st ulrich",
            "ortisei",
            "st christina",
            "santa cristina",
            "seceda",
            "ciampinoi",
            "saslong",
            "alpe di siusi",
            "seiser alm",
            "sellaronda"
        ),
        mountainRange = "South Tyrol / Dolomites",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.5527,
        longitude = 11.7435,
        bounds = ItalianGeoBounds(minLat = 46.500, maxLat = 46.610, minLon = 11.610, maxLon = 11.820),
        summitElevationMeters = 2520,
        baseElevationMeters = 1220,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.VAL_GARDENA),
        nativeResortSlug = "val_gardena",
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-18-02",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_val_gardena"].orEmpty()
    )

    val ALTA_BADIA = ItalianSkiResortPreset(
        id = "it_alta_badia",
        name = "Alta Badia",
        shortName = "Alta Badia",
        aliases = listOf(
            "alta badia",
            "corvara",
            "la villa",
            "san cassiano",
            "st kassian",
            "colfosco",
            "kolfuschg",
            "piz la ila",
            "gran risa",
            "badia",
            "abtei",
            "gadertal"
        ),
        mountainRange = "South Tyrol / Dolomites",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.5631,
        longitude = 11.8975,
        bounds = ItalianGeoBounds(minLat = 46.510, maxLat = 46.620, minLon = 11.820, maxLon = 11.980),
        summitElevationMeters = 2778,
        baseElevationMeters = 1324,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.ALTA_BADIA),
        nativeResortSlug = "alta_badia",
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-19",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_alta_badia"].orEmpty()
    )

    val CORTINA = ItalianSkiResortPreset(
        id = "it_cortina",
        name = "Cortina d'Ampezzo",
        shortName = "Cortina",
        aliases = listOf(
            "cortina",
            "cortina dampezzo",
            "cortina d ampezzo",
            "tofana",
            "ra valles",
            "faloria",
            "cristallo",
            "cinque torri",
            "5 torri",
            "lagazuoi",
            "ampezzo"
        ),
        mountainRange = "Veneto / Ampezzo Dolomites",
        region = ItalianSkiRegion.VENETO,
        latitude = 46.5294,
        longitude = 12.2222,
        bounds = ItalianGeoBounds(minLat = 46.470, maxLat = 46.600, minLon = 12.020, maxLon = 12.280),
        summitElevationMeters = 2932,
        baseElevationMeters = 1224,
        matchRadiusMeters = 11_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.CORTINA),
        nativeResortSlug = "cortina",
        avalancheScope = ItalianAvalancheScope.IT_34,
        avalancheRegionCode = "IT-34-BL-02",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_cortina"].orEmpty()
    )

    val ARABBA_MARMOLADA = ItalianSkiResortPreset(
        id = "it_arabba_marmolada",
        name = "Arabba – Marmolada",
        shortName = "Arabba – Marmolada",
        aliases = listOf(
            "arabba",
            "marmolada",
            "arabba marmolada",
            "porta vescovo",
            "malga ciapela",
            "punta rocca",
            "passo padon",
            "passo pordoi",
            "fodom"
        ),
        mountainRange = "Veneto / Dolomites",
        region = ItalianSkiRegion.VENETO,
        latitude = 46.4718,
        longitude = 11.9167,
        bounds = ItalianGeoBounds(minLat = 46.420, maxLat = 46.520, minLon = 11.830, maxLon = 11.980),
        summitElevationMeters = 3269,
        baseElevationMeters = 1446,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.ARABBA_MARMOLADA),
        nativeResortSlug = "arabba_marmolada",
        avalancheScope = ItalianAvalancheScope.IT_34,
        avalancheRegionCode = "IT-34-BL-01",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_arabba_marmolada"].orEmpty()
    )

    val VAL_DI_FASSA = ItalianSkiResortPreset(
        id = "it_val_di_fassa",
        name = "Val di Fassa – Carezza",
        shortName = "Val di Fassa",
        aliases = listOf(
            "val di fassa",
            "fassatal",
            "canazei",
            "campitello",
            "col rodella",
            "belvedere",
            "pozza di fassa",
            "buffaure",
            "ciampac",
            "vigo di fassa",
            "carezza",
            "karersee"
        ),
        mountainRange = "Trentino / Dolomites",
        region = ItalianSkiRegion.TRENTINO,
        latitude = 46.4420,
        longitude = 11.6852,
        bounds = ItalianGeoBounds(minLat = 46.390, maxLat = 46.510, minLon = 11.580, maxLon = 11.820),
        summitElevationMeters = 2625,
        baseElevationMeters = 1200,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.VAL_DI_FASSA),
        nativeResortSlug = "val_di_fassa",
        avalancheScope = ItalianAvalancheScope.IT_32_TN,
        avalancheRegionCode = "IT-32-TN-16",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_val_di_fassa"].orEmpty()
    )

    val VAL_DI_FIEMME = ItalianSkiResortPreset(
        id = "it_val_di_fiemme",
        name = "Val di Fiemme – Obereggen",
        shortName = "Val di Fiemme",
        aliases = listOf(
            "val di fiemme",
            "fleimstal",
            "obereggen",
            "latemar",
            "ski center latemar",
            "pampeago",
            "predazzo",
            "cavalese",
            "alpe cermis",
            "bellamonte",
            "alpe lusia"
        ),
        mountainRange = "Trentino / Latemar Dolomites",
        region = ItalianSkiRegion.TRENTINO,
        latitude = 46.3507,
        longitude = 11.5473,
        bounds = ItalianGeoBounds(minLat = 46.270, maxLat = 46.410, minLon = 11.450, maxLon = 11.670),
        summitElevationMeters = 2388,
        baseElevationMeters = 1000,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.VAL_DI_FIEMME),
        nativeResortSlug = "val_di_fiemme",
        avalancheScope = ItalianAvalancheScope.IT_32_TN,
        avalancheRegionCode = "IT-32-TN-09",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_val_di_fiemme"].orEmpty()
    )

    val CIVETTA = ItalianSkiResortPreset(
        id = "it_civetta",
        name = "Ski Civetta (Alleghe / Zoldo)",
        shortName = "Ski Civetta",
        aliases = listOf(
            "civetta",
            "ski civetta",
            "alleghe",
            "zoldo",
            "val di zoldo",
            "selva di cadore",
            "pescul",
            "col dei baldi",
            "cima fertazza"
        ),
        mountainRange = "Veneto / Dolomites",
        region = ItalianSkiRegion.VENETO,
        latitude = 46.3946,
        longitude = 12.0891,
        bounds = ItalianGeoBounds(minLat = 46.340, maxLat = 46.450, minLon = 12.010, maxLon = 12.170),
        summitElevationMeters = 2100,
        baseElevationMeters = 979,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.CIVETTA),
        nativeResortSlug = "civetta",
        avalancheScope = ItalianAvalancheScope.IT_34,
        avalancheRegionCode = "IT-34-BL-01",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_civetta"].orEmpty()
    )

    val SAN_MARTINO = ItalianSkiResortPreset(
        id = "it_san_martino",
        name = "San Martino di Castrozza – Rolle",
        shortName = "San Martino",
        aliases = listOf(
            "san martino",
            "san martino di castrozza",
            "passo rolle",
            "pale di san martino",
            "tognola",
            "malga ces",
            "primiero"
        ),
        mountainRange = "Trentino / Pale di San Martino",
        region = ItalianSkiRegion.TRENTINO,
        latitude = 46.2272,
        longitude = 11.7812,
        bounds = ItalianGeoBounds(minLat = 46.180, maxLat = 46.310, minLon = 11.720, maxLon = 11.860),
        summitElevationMeters = 2357,
        baseElevationMeters = 1404,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.SAN_MARTINO),
        nativeResortSlug = "san_martino",
        avalancheScope = ItalianAvalancheScope.IT_32_TN,
        avalancheRegionCode = "IT-32-TN-13",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_san_martino"].orEmpty()
    )

    val RIO_PUSTERIA_PLOSE = ItalianSkiResortPreset(
        id = "it_rio_pusteria_plose",
        name = "Rio Pusteria – Gitschberg Jochtal – Plose",
        shortName = "Gitschberg / Plose",
        aliases = listOf(
            "rio pusteria",
            "gitschberg",
            "jochtal",
            "gitschberg jochtal",
            "plose",
            "brixen",
            "bressanone",
            "meransen",
            "maranza",
            "vals",
            "valles",
            "palmschoss"
        ),
        mountainRange = "South Tyrol / Eisacktal – Dolomites",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.7800,
        longitude = 11.6550,
        bounds = ItalianGeoBounds(minLat = 46.660, maxLat = 46.870, minLon = 11.600, maxLon = 11.780),
        summitElevationMeters = 2510,
        baseElevationMeters = 1067,
        matchRadiusMeters = 12_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.RIO_PUSTERIA_PLOSE),
        nativeResortSlug = "rio_pusteria_plose",
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-18-01",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_rio_pusteria_plose"].orEmpty()
    )

    val SCHNALSTAL = ItalianSkiResortPreset(
        id = "it_schnalstal",
        name = "Schnalstal Glacier – Val Senales",
        shortName = "Schnalstal",
        aliases = listOf(
            "schnalstal",
            "schnals",
            "val senales",
            "senales",
            "schnalstaler gletscher",
            "grawand",
            "kurzras",
            "maso corto",
            "lazaun"
        ),
        mountainRange = "South Tyrol / Ötztal Alps",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.7729,
        longitude = 10.7878,
        bounds = ItalianGeoBounds(minLat = 46.720, maxLat = 46.810, minLon = 10.720, maxLon = 10.850),
        summitElevationMeters = 3212,
        baseElevationMeters = 2011,
        matchRadiusMeters = 8_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.SCHNALSTAL),
        nativeResortSlug = "schnalstal",
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-03",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_schnalstal"].orEmpty()
    )

    val SKIWORLD_AHRNTAL = ItalianSkiResortPreset(
        id = "it_skiworld_ahrntal",
        name = "Skiworld Ahrntal (Klausberg / Speikboden)",
        shortName = "Skiworld Ahrntal",
        aliases = listOf(
            "ahrntal",
            "skiworld ahrntal",
            "valle aurina",
            "klausberg",
            "speikboden",
            "steinhaus",
            "cadipietra",
            "sand in taufers",
            "campo tures",
            "sonnklar"
        ),
        mountainRange = "South Tyrol / Zillertal Alps",
        region = ItalianSkiRegion.SOUTH_TYROL,
        latitude = 46.9550,
        longitude = 11.9450,
        bounds = ItalianGeoBounds(minLat = 46.900, maxLat = 47.020, minLon = 11.860, maxLon = 12.040),
        summitElevationMeters = 2510,
        baseElevationMeters = 950,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.SKIWORLD_AHRNTAL),
        nativeResortSlug = "skiworld_ahrntal",
        avalancheScope = ItalianAvalancheScope.IT_32_BZ,
        avalancheRegionCode = "IT-32-BZ-05-03",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_skiworld_ahrntal"].orEmpty()
    )

    val MADONNA_DI_CAMPIGLIO = ItalianSkiResortPreset(
        id = "it_madonna_di_campiglio",
        name = "Madonna di Campiglio – Pinzolo – Folgarida",
        shortName = "Madonna di Campiglio",
        aliases = listOf(
            "madonna di campiglio",
            "campiglio",
            "pinzolo",
            "folgarida",
            "marilleva",
            "groste",
            "passo groste",
            "pradalago",
            "spinale",
            "3 tre",
            "brenta dolomites"
        ),
        mountainRange = "Trentino / Brenta Dolomites",
        region = ItalianSkiRegion.TRENTINO,
        latitude = 46.2303,
        longitude = 10.8266,
        bounds = ItalianGeoBounds(minLat = 46.150, maxLat = 46.320, minLon = 10.740, maxLon = 10.900),
        summitElevationMeters = 2504,
        baseElevationMeters = 850,
        matchRadiusMeters = 12_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.MADONNA_DI_CAMPIGLIO),
        nativeResortSlug = "madonna_di_campiglio",
        avalancheScope = ItalianAvalancheScope.IT_32_TN,
        avalancheRegionCode = "IT-32-TN-04",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_madonna_di_campiglio"].orEmpty()
    )

    val PONTEDILEGNO_TONALE = ItalianSkiResortPreset(
        id = "it_pontedilegno_tonale",
        name = "Ponte di Legno – Tonale – Presena",
        shortName = "Passo Tonale",
        aliases = listOf(
            "passo tonale",
            "passo del tonale",
            "tonale",
            "ponte di legno",
            "pontedilegno",
            "pontedilegno tonale",
            "presena",
            "ghiacciaio presena",
            "temu",
            "adamello ski"
        ),
        mountainRange = "Lombardy & Trentino / Adamello – Presanella",
        region = ItalianSkiRegion.LOMBARDY,
        latitude = 46.2581,
        longitude = 10.5808,
        bounds = ItalianGeoBounds(minLat = 46.210, maxLat = 46.300, minLon = 10.460, maxLon = 10.650),
        summitElevationMeters = 3000,
        baseElevationMeters = 1121,
        matchRadiusMeters = 10_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.PONTEDILEGNO_TONALE),
        nativeResortSlug = "pontedilegno_tonale",
        avalancheScope = ItalianAvalancheScope.IT_25,
        avalancheRegionCode = "IT-25-BS-01",
        weatherRegion = ItalyWeatherRegion.LOMBARDY,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_pontedilegno_tonale"].orEmpty()
    )

    val PAGANELLA = ItalianSkiResortPreset(
        id = "it_paganella",
        name = "Paganella Ski (Andalo / Fai)",
        shortName = "Paganella",
        aliases = listOf(
            "paganella",
            "paganella ski",
            "andalo",
            "fai della paganella",
            "cima paganella",
            "prati di gaggia",
            "molveno"
        ),
        mountainRange = "Trentino / Paganella – Brenta",
        region = ItalianSkiRegion.TRENTINO,
        latitude = 46.1667,
        longitude = 11.0056,
        bounds = ItalianGeoBounds(minLat = 46.120, maxLat = 46.210, minLon = 10.960, maxLon = 11.080),
        summitElevationMeters = 2125,
        baseElevationMeters = 1030,
        matchRadiusMeters = 8_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.PAGANELLA),
        nativeResortSlug = "paganella",
        avalancheScope = ItalianAvalancheScope.IT_32_TN,
        avalancheRegionCode = "IT-32-TN-11",
        weatherRegion = ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_paganella"].orEmpty()
    )

    val LIVIGNO = ItalianSkiResortPreset(
        id = "it_livigno",
        name = "Livigno (Mottolino / Carosello 3000)",
        shortName = "Livigno",
        aliases = listOf(
            "livigno",
            "mottolino",
            "carosello",
            "carosello 3000",
            "sitas",
            "trepalle",
            "valtellina livigno"
        ),
        mountainRange = "Lombardy / Livigno Alps",
        region = ItalianSkiRegion.LOMBARDY,
        latitude = 46.5386,
        longitude = 10.1357,
        bounds = ItalianGeoBounds(minLat = 46.480, maxLat = 46.590, minLon = 10.070, maxLon = 10.200),
        summitElevationMeters = 2798,
        baseElevationMeters = 1816,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.LIVIGNO),
        nativeResortSlug = "livigno",
        avalancheScope = ItalianAvalancheScope.IT_25_SO_LI,
        avalancheRegionCode = "IT-25-SO-LI",
        weatherRegion = ItalyWeatherRegion.LOMBARDY,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_livigno"].orEmpty()
    )

    val BORMIO = ItalianSkiResortPreset(
        id = "it_bormio",
        name = "Bormio Ski",
        shortName = "Bormio",
        aliases = listOf(
            "bormio",
            "bormio ski",
            "bormio 2000",
            "bormio 3000",
            "cima bianca",
            "stelvio",
            "pista stelvio",
            "santa caterina valfurva"
        ),
        mountainRange = "Lombardy / Alta Valtellina",
        region = ItalianSkiRegion.LOMBARDY,
        latitude = 46.4694,
        longitude = 10.3720,
        bounds = ItalianGeoBounds(minLat = 46.400, maxLat = 46.510, minLon = 10.320, maxLon = 10.500),
        summitElevationMeters = 3012,
        baseElevationMeters = 1225,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.BORMIO),
        nativeResortSlug = "bormio",
        avalancheScope = ItalianAvalancheScope.IT_25,
        avalancheRegionCode = "IT-25-SO-03",
        weatherRegion = ItalyWeatherRegion.LOMBARDY,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_bormio"].orEmpty()
    )

    val CERVINIA = ItalianSkiResortPreset(
        id = "it_cervinia",
        name = "Breuil-Cervinia – Valtournenche",
        shortName = "Cervinia",
        aliases = listOf(
            "cervinia",
            "breuil cervinia",
            "breuil",
            "valtournenche",
            "cervino",
            "cervino ski paradise",
            "plateau rosa",
            "plan maison",
            "cime bianche"
        ),
        mountainRange = "Valle d'Aosta / Matterhorn – Cervino",
        region = ItalianSkiRegion.VALLE_DAOSTA,
        latitude = 45.9344,
        longitude = 7.6311,
        bounds = ItalianGeoBounds(minLat = 45.870, maxLat = 45.975, minLon = 7.570, maxLon = 7.730),
        summitElevationMeters = 3480,
        baseElevationMeters = 1524,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.CERVINIA),
        nativeResortSlug = "cervinia",
        avalancheScope = ItalianAvalancheScope.IT_23,
        avalancheRegionCode = "IT-23-AO-20",
        weatherRegion = ItalyWeatherRegion.VALLE_DAOSTA,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_cervinia"].orEmpty()
    )

    val LA_THUILE = ItalianSkiResortPreset(
        id = "it_la_thuile",
        name = "La Thuile – Espace San Bernardo",
        shortName = "La Thuile",
        aliases = listOf(
            "la thuile",
            "lathuile",
            "espace san bernardo",
            "piccolo san bernardo",
            "chaz dura",
            "les suches",
            "la rosiere"
        ),
        mountainRange = "Valle d'Aosta / Mont Blanc – Graian Alps",
        region = ItalianSkiRegion.VALLE_DAOSTA,
        latitude = 45.7160,
        longitude = 6.9500,
        bounds = ItalianGeoBounds(minLat = 45.660, maxLat = 45.760, minLon = 6.860, maxLon = 7.010),
        summitElevationMeters = 2641,
        baseElevationMeters = 1441,
        matchRadiusMeters = 9_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.LA_THUILE),
        nativeResortSlug = "la_thuile",
        avalancheScope = ItalianAvalancheScope.IT_23,
        avalancheRegionCode = "IT-23-AO-15",
        weatherRegion = ItalyWeatherRegion.VALLE_DAOSTA,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_la_thuile"].orEmpty()
    )

    val PILA = ItalianSkiResortPreset(
        id = "it_pila",
        name = "Pila (Aosta)",
        shortName = "Pila",
        aliases = listOf(
            "pila",
            "pila aosta",
            "aosta pila",
            "stella di pila",
            "couis",
            "grimondet",
            "gressan"
        ),
        mountainRange = "Valle d'Aosta / Graian Alps",
        region = ItalianSkiRegion.VALLE_DAOSTA,
        latitude = 45.6600,
        longitude = 7.3100,
        bounds = ItalianGeoBounds(minLat = 45.620, maxLat = 45.740, minLon = 7.260, maxLon = 7.360),
        summitElevationMeters = 2752,
        baseElevationMeters = 1540,
        matchRadiusMeters = 8_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.ItalianNativeResort(ItalianNativeResortKey.PILA),
        nativeResortSlug = "pila",
        avalancheScope = ItalianAvalancheScope.IT_23,
        avalancheRegionCode = "IT-23-AO-11",
        weatherRegion = ItalyWeatherRegion.VALLE_DAOSTA,
        webcams = ItalianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["it_pila"].orEmpty()
    )

    val ALL_PRESETS: List<ItalianSkiResortPreset> = listOf(
        KRONPLATZ,
        DREI_ZINNEN,
        SULDEN,
        MERAN_2000,
        RATSCHINGS,
        TARVISIO,
        VAL_GARDENA,
        ALTA_BADIA,
        CORTINA,
        ARABBA_MARMOLADA,
        VAL_DI_FASSA,
        VAL_DI_FIEMME,
        CIVETTA,
        SAN_MARTINO,
        RIO_PUSTERIA_PLOSE,
        SCHNALSTAL,
        SKIWORLD_AHRNTAL,
        MADONNA_DI_CAMPIGLIO,
        PONTEDILEGNO_TONALE,
        PAGANELLA,
        LIVIGNO,
        BORMIO,
        CERVINIA,
        LA_THUILE,
        PILA
    )

    private val PRESETS_BY_ID: Map<String, ItalianSkiResortPreset> =
        ALL_PRESETS.associateBy { it.id }

    fun findById(id: String?): ItalianSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS_BY_ID[id.trim()]
    }

    /**
     * Resolves an Italian ski resort preset by explicit resort name/alias first (with diacritic
     * and `ß -> ss` normalization), then by closest GPS proximity within each resort's
     * [ItalianSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): ItalianSkiResortPreset? {
        matchByName(resortName)?.let { return it }

        if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
            if (ItalianAvalancheCatalog.isOutsideItalianAlpineBorder(latitude, longitude)) {
                return null
            }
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

    internal fun matchByNameExact(resortName: String?): ItalianSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { normalize(it) == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): ItalianSkiResortPreset? {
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

    private fun matchByName(resortName: String?): ItalianSkiResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    /**
     * Matches built-in Italian presets for instant local search results in Snow Forecast.
     */
    fun searchPresets(query: String): List<ItalianSkiResortPreset> {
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
