package app.pistelab.android.domain.austria

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Built-in preset for top Austrian Alpine ski resorts with verified coordinates, summit/base
 * elevations (SI meters), built-in live lift/slope feed target (Intermaps Live JSON or TMR Live),
 * official GeoSphere Austria TAWES station IDs, LWD Tirol snow-station augmentation flag,
 * EAWS / ALBINA micro-region code, and verified live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class AustrianSkiResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val federalState: AustrianFederalState,
    val latitude: Double,
    val longitude: Double,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val matchRadiusMeters: Double,
    val liveFeedTarget: BuiltInLiveFeedTarget,
    val geoSphereStationIds: List<String>,
    val includeLwdTirol: Boolean,
    val avalancheRegionCode: String,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "AT",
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
 * Canonical pure-Kotlin registry of 24 major Austrian ski resorts wired to Intermaps Live JSON
 * (21 resorts) and TMR Live (3 resorts: Mölltaler Gletscher, Ankogel, Muttereralm), official
 * GeoSphere Austria TAWES + LWD Tirol mountain weather stations, EAWS / ALBINA CAAMLv6 avalanche
 * regions, and verified live webcams.
 */
object AustrianResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    // -------------------------------------------------------------------------
    // East Austria (Steiermark, Niederösterreich, Oberösterreich) — 8 resorts
    // -------------------------------------------------------------------------

    val STUHLECK = AustrianSkiResortPreset(
        id = "at_stuhleck",
        name = "Stuhleck",
        shortName = "Stuhleck",
        aliases = listOf(
            "stuhleck",
            "spital am semmering",
            "semmering stuhleck",
            "stuhleck spital"
        ),
        mountainRange = "Fischbacher Alpen",
        federalState = AustrianFederalState.AT_06,
        latitude = 47.5739,
        longitude = 15.7889,
        summitElevationMeters = 1782,
        baseElevationMeters = 777,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.STUHLECK,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_SEMMERING_PASS.stationId,
            AustrianStationsAndWebcams.STATION_RAX_SEILBAHN.stationId,
            AustrianStationsAndWebcams.STATION_SCHOECKL.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-06-11",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_stuhleck"].orEmpty()
    )

    val SEMMERING = AustrianSkiResortPreset(
        id = "at_semmering",
        name = "Semmering – Hirschenkogel",
        shortName = "Semmering",
        aliases = listOf(
            "semmering",
            "hirschenkogel",
            "zauberberg",
            "zauberberg semmering",
            "semmering hirschenkogel"
        ),
        mountainRange = "Rax-Schneeberg-Gruppe",
        federalState = AustrianFederalState.AT_03,
        latitude = 47.6331,
        longitude = 15.8294,
        summitElevationMeters = 1350,
        baseElevationMeters = 985,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.SEMMERING,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_SEMMERING_PASS.stationId,
            AustrianStationsAndWebcams.STATION_RAX_SEILBAHN.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-03-04",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_semmering"].orEmpty()
    )

    val HOCHKAR = AustrianSkiResortPreset(
        id = "at_hochkar",
        name = "Hochkar",
        shortName = "Hochkar",
        aliases = listOf(
            "hochkar",
            "goestling",
            "gostling",
            "goestling hochkar",
            "gostling hochkar",
            "hochkar bergbahnen"
        ),
        mountainRange = "Ybbstaler Alpen",
        federalState = AustrianFederalState.AT_03,
        latitude = 47.7117,
        longitude = 14.9181,
        summitElevationMeters = 1808,
        baseElevationMeters = 1380,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.HOCHKAR,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_PRAEBICHL.stationId,
            AustrianStationsAndWebcams.STATION_RAX_SEILBAHN.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-03-01",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_hochkar"].orEmpty()
    )

    val OETSCHER = AustrianSkiResortPreset(
        id = "at_oetscher",
        name = "Lackenhof am Ötscher",
        shortName = "Ötscher",
        aliases = listOf(
            "oetscher",
            "otscher",
            "lackenhof",
            "lackenhof am oetscher",
            "lackenhof am otscher",
            "grosser oetscher",
            "großer ötscher"
        ),
        mountainRange = "Ybbstaler Alpen",
        federalState = AustrianFederalState.AT_03,
        latitude = 47.8683,
        longitude = 15.1619,
        summitElevationMeters = 1893,
        baseElevationMeters = 810,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.OETSCHER,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_PRAEBICHL.stationId,
            AustrianStationsAndWebcams.STATION_RAX_SEILBAHN.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-03-01",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_oetscher"].orEmpty()
    )

    val SCHLADMING_DACHSTEIN = AustrianSkiResortPreset(
        id = "at_schladming_dachstein",
        name = "Schladming – Dachstein",
        shortName = "Schladming",
        aliases = listOf(
            "schladming",
            "schladming dachstein",
            "planai",
            "hochwurzen",
            "hauser kaibling",
            "reiteralm",
            "4 berge skischaukel",
            "ramsau am dachstein"
        ),
        mountainRange = "Schladminger Tauern / Dachstein",
        federalState = AustrianFederalState.AT_06,
        latitude = 47.3925,
        longitude = 13.6889,
        summitElevationMeters = 2015,
        baseElevationMeters = 745,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.SCHLADMING_DACHSTEIN,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_DACHSTEIN_HUNERKOGEL.stationId,
            AustrianStationsAndWebcams.STATION_DACHSTEIN_SCHLADMINGER.stationId,
            AustrianStationsAndWebcams.STATION_RAMSAU_DACHSTEIN.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-06-04-01",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_schladming_dachstein"].orEmpty()
    )

    val KREISCHBERG = AustrianSkiResortPreset(
        id = "at_kreischberg",
        name = "Kreischberg",
        shortName = "Kreischberg",
        aliases = listOf(
            "kreischberg",
            "murau",
            "murau kreischberg",
            "st georgen am kreischberg",
            "rosenkranzhoehe",
            "rosenkranzhohe"
        ),
        mountainRange = "Gurktaler Alpen",
        federalState = AustrianFederalState.AT_06,
        latitude = 47.1122,
        longitude = 14.0419,
        summitElevationMeters = 2118,
        baseElevationMeters = 868,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.KREISCHBERG,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_STOLZALPE.stationId,
            AustrianStationsAndWebcams.STATION_FLATTNITZ.stationId,
            AustrianStationsAndWebcams.STATION_KATSCHBERG.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-06-07",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_kreischberg"].orEmpty()
    )

    val DACHSTEIN_WEST = AustrianSkiResortPreset(
        id = "at_dachstein_west",
        name = "Dachstein West",
        shortName = "Dachstein West",
        aliases = listOf(
            "dachstein west",
            "gosau",
            "russbach",
            "annaberg",
            "zwieselalm",
            "gosau russbach annaberg"
        ),
        mountainRange = "Dachsteingebirge",
        federalState = AustrianFederalState.AT_04,
        latitude = 47.5797,
        longitude = 13.5289,
        summitElevationMeters = 1617,
        baseElevationMeters = 780,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.DACHSTEIN_WEST,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_DACHSTEIN_HUNERKOGEL.stationId,
            AustrianStationsAndWebcams.STATION_DACHSTEIN_SCHLADMINGER.stationId,
            AustrianStationsAndWebcams.STATION_FEUERKOGEL.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-04-01",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_dachstein_west"].orEmpty()
    )

    val HINTERSTODER = AustrianSkiResortPreset(
        id = "at_hinterstoder",
        name = "Hinterstoder",
        shortName = "Hinterstoder",
        aliases = listOf(
            "hinterstoder",
            "hinterstoder hoess",
            "hinterstoder hoss",
            "hutterer hoess",
            "hutterer hoss",
            "hoess"
        ),
        mountainRange = "Totes Gebirge",
        federalState = AustrianFederalState.AT_04,
        latitude = 47.6975,
        longitude = 14.1494,
        summitElevationMeters = 2000,
        baseElevationMeters = 600,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.HINTERSTODER,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_FEUERKOGEL.stationId,
            AustrianStationsAndWebcams.STATION_DACHSTEIN_HUNERKOGEL.stationId,
            AustrianStationsAndWebcams.STATION_PRAEBICHL.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-04-03",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_hinterstoder"].orEmpty()
    )

    // -------------------------------------------------------------------------
    // Salzburg & Kärnten — 8 resorts
    // -------------------------------------------------------------------------

    val OBERTAUERN = AustrianSkiResortPreset(
        id = "at_obertauern",
        name = "Obertauern",
        shortName = "Obertauern",
        aliases = listOf(
            "obertauern",
            "radstaedter tauern",
            "radstadter tauern",
            "seekarspitz",
            "gamsleiten",
            "zehnerkar"
        ),
        mountainRange = "Radstädter Tauern",
        federalState = AustrianFederalState.AT_05,
        latitude = 47.2489,
        longitude = 13.5597,
        summitElevationMeters = 2313,
        baseElevationMeters = 1630,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.OBERTAUERN,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_OBERTAUERN.stationId,
            AustrianStationsAndWebcams.STATION_KATSCHBERG.stationId,
            AustrianStationsAndWebcams.STATION_RAMSAU_DACHSTEIN.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-05-08",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_obertauern"].orEmpty()
    )

    val SNOW_SPACE_SALZBURG = AustrianSkiResortPreset(
        id = "at_snow_space_salzburg",
        name = "Snow Space Salzburg",
        shortName = "Snow Space",
        aliases = listOf(
            "snow space salzburg",
            "snow space",
            "flachau",
            "wagrain",
            "st johann alpendorf",
            "alpendorf",
            "salzburger sportwelt",
            "ski amade",
            "flachauwinkl",
            "zauchensee"
        ),
        mountainRange = "Salzburger Sportwelt",
        federalState = AustrianFederalState.AT_05,
        latitude = 47.3414,
        longitude = 13.3892,
        summitElevationMeters = 1980,
        baseElevationMeters = 850,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.SNOW_SPACE_SALZBURG,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_OBERTAUERN.stationId,
            AustrianStationsAndWebcams.STATION_RAMSAU_DACHSTEIN.stationId,
            AustrianStationsAndWebcams.STATION_DACHSTEIN_HUNERKOGEL.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-05-14",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_snow_space_salzburg"].orEmpty()
    )

    val SAALBACH = AustrianSkiResortPreset(
        id = "at_saalbach",
        name = "Saalbach Hinterglemm Leogang Fieberbrunn",
        shortName = "Saalbach",
        aliases = listOf(
            "saalbach",
            "saalbach hinterglemm",
            "hinterglemm",
            "leogang",
            "fieberbrunn",
            "skicircus",
            "skicircus saalbach",
            "schattberg",
            "zwolferkogel",
            "zwoelferkogel"
        ),
        mountainRange = "Kitzbüheler Alpen",
        federalState = AustrianFederalState.AT_05,
        latitude = 47.3911,
        longitude = 12.6367,
        summitElevationMeters = 2096,
        baseElevationMeters = 830,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.SAALBACH,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_SAALBACH.stationId,
            AustrianStationsAndWebcams.STATION_SCHMITTENHOEHE.stationId,
            AustrianStationsAndWebcams.STATION_LOFERER_ALM.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-05-16",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_saalbach"].orEmpty()
    )

    val KITZSTEINHORN = AustrianSkiResortPreset(
        id = "at_kitzsteinhorn",
        name = "Kitzsteinhorn – Kaprun",
        shortName = "Kitzsteinhorn",
        aliases = listOf(
            "kitzsteinhorn",
            "kaprun",
            "kitzsteinhorn kaprun",
            "alpincenter",
            "maiskogel",
            "gletscher kaprun"
        ),
        mountainRange = "Hohe Tauern / Glocknergruppe",
        federalState = AustrianFederalState.AT_05,
        latitude = 47.1883,
        longitude = 12.6875,
        summitElevationMeters = 3029,
        baseElevationMeters = 911,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.KITZSTEINHORN,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_RUDOLFSHUETTE.stationId,
            AustrianStationsAndWebcams.STATION_SCHMITTENHOEHE.stationId,
            AustrianStationsAndWebcams.STATION_SONNBLICK.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-05-04",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_kitzsteinhorn"].orEmpty()
    )

    val ZELL_AM_SEE = AustrianSkiResortPreset(
        id = "at_zell_am_see",
        name = "Zell am See – Kaprun",
        shortName = "Zell am See",
        aliases = listOf(
            "zell am see",
            "schmittenhoehe",
            "schmittenhohe",
            "schmitten",
            "zell am see kaprun",
            "areitexpress"
        ),
        mountainRange = "Kitzbüheler Alpen / Pinzgau",
        federalState = AustrianFederalState.AT_05,
        latitude = 47.3286,
        longitude = 12.7381,
        summitElevationMeters = 2000,
        baseElevationMeters = 757,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.ZELL_AM_SEE,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_SCHMITTENHOEHE.stationId,
            AustrianStationsAndWebcams.STATION_SAALBACH.stationId,
            AustrianStationsAndWebcams.STATION_RUDOLFSHUETTE.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-05-15",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_zell_am_see"].orEmpty()
    )

    val NASSFELD = AustrianSkiResortPreset(
        id = "at_nassfeld",
        name = "Nassfeld",
        shortName = "Nassfeld",
        aliases = listOf(
            "nassfeld",
            "nassfeld hermagor",
            "hermagor",
            "sonnenalpe nassfeld",
            "troepolach",
            "tropolach",
            "millennium express",
            "gartnerkofel"
        ),
        mountainRange = "Karnische Alpen",
        federalState = AustrianFederalState.AT_02,
        latitude = 46.5600,
        longitude = 13.2753,
        summitElevationMeters = 2002,
        baseElevationMeters = 610,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.NASSFELD,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_VILLACHER_ALPE.stationId,
            AustrianStationsAndWebcams.STATION_KANZELHOEHE.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-02-15-02",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_nassfeld"].orEmpty()
    )

    val MOELLTALER = AustrianSkiResortPreset(
        id = "at_moelltaler",
        name = "Mölltaler Gletscher",
        shortName = "Mölltaler",
        aliases = listOf(
            "moelltaler",
            "molltaler",
            "moelltaler gletscher",
            "molltaler gletscher",
            "flattach",
            "schareck",
            "eissee"
        ),
        mountainRange = "Hohe Tauern / Goldberggruppe",
        federalState = AustrianFederalState.AT_02,
        latitude = 47.0289,
        longitude = 13.0056,
        summitElevationMeters = 3122,
        baseElevationMeters = 1200,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.MOELLTALER_GLETSCHER,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_SONNBLICK.stationId,
            AustrianStationsAndWebcams.STATION_KATSCHBERG.stationId,
            AustrianStationsAndWebcams.STATION_RUDOLFSHUETTE.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-02-01-01",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_moelltaler"].orEmpty()
    )

    val ANKOGEL = AustrianSkiResortPreset(
        id = "at_ankogel",
        name = "Ankogel – Mallnitz",
        shortName = "Ankogel",
        aliases = listOf(
            "ankogel",
            "mallnitz",
            "ankogel mallnitz",
            "ankogel hochgebirgsbahnen",
            "hannoverhaus"
        ),
        mountainRange = "Hohe Tauern / Ankogelgruppe",
        federalState = AustrianFederalState.AT_02,
        latitude = 47.0053,
        longitude = 13.2106,
        summitElevationMeters = 2636,
        baseElevationMeters = 1287,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.ANKOGEL,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_SONNBLICK.stationId,
            AustrianStationsAndWebcams.STATION_KATSCHBERG.stationId
        ),
        includeLwdTirol = false,
        avalancheRegionCode = "AT-02-02",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_ankogel"].orEmpty()
    )

    // -------------------------------------------------------------------------
    // Tirol & Vorarlberg — 8 resorts
    // -------------------------------------------------------------------------

    val KITZSKI = AustrianSkiResortPreset(
        id = "at_kitzski",
        name = "Kitzbühel (KitzSki)",
        shortName = "Kitzbühel",
        aliases = listOf(
            "kitzbuehel",
            "kitzbuhel",
            "kitzski",
            "hahnenkamm",
            "streif",
            "kirchberg in tirol",
            "pass thurn",
            "pengelstein",
            "jochberg"
        ),
        mountainRange = "Kitzbüheler Alpen",
        federalState = AustrianFederalState.AT_07,
        latitude = 47.4183,
        longitude = 12.3592,
        summitElevationMeters = 2000,
        baseElevationMeters = 800,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.KITZSKI,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_HAHNENKAMM.stationId,
            AustrianStationsAndWebcams.STATION_SAALBACH.stationId,
            AustrianStationsAndWebcams.STATION_LOFERER_ALM.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-17-02",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_kitzski"].orEmpty()
    )

    val SOELDEN = AustrianSkiResortPreset(
        id = "at_soelden",
        name = "Sölden",
        shortName = "Sölden",
        aliases = listOf(
            "soelden",
            "solden",
            "oetztal",
            "otztal",
            "rettenbachgletscher",
            "tiefenbachgletscher",
            "giggijoch",
            "gaislachkogl"
        ),
        mountainRange = "Ötztaler Alpen",
        federalState = AustrianFederalState.AT_07,
        latitude = 46.9653,
        longitude = 11.0072,
        summitElevationMeters = 3340,
        baseElevationMeters = 1350,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.SOELDEN,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_BRUNNENKOGEL.stationId,
            AustrianStationsAndWebcams.STATION_PITZTALER_GLETSCHER.stationId,
            AustrianStationsAndWebcams.STATION_OBERGURGL.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-20",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_soelden"].orEmpty()
    )

    val ISCHGL = AustrianSkiResortPreset(
        id = "at_ischgl",
        name = "Ischgl – Silvretta Arena",
        shortName = "Ischgl",
        aliases = listOf(
            "ischgl",
            "silvretta arena",
            "ischgl samnaun",
            "idalp",
            "idalpe",
            "paznaun",
            "paznauntal",
            "pardatschgrat",
            "palinkopf"
        ),
        mountainRange = "Silvretta / Samnaungruppe",
        federalState = AustrianFederalState.AT_07,
        latitude = 47.0108,
        longitude = 10.2903,
        summitElevationMeters = 2872,
        baseElevationMeters = 1377,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.ISCHGL,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_ISCHGL_IDALPE.stationId,
            AustrianStationsAndWebcams.STATION_GALZIG.stationId,
            AustrianStationsAndWebcams.STATION_GASCHURN.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-12",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_ischgl"].orEmpty()
    )

    val SKI_ARLBERG = AustrianSkiResortPreset(
        id = "at_ski_arlberg",
        name = "Ski Arlberg",
        shortName = "Ski Arlberg",
        aliases = listOf(
            "ski arlberg",
            "arlberg",
            "st anton",
            "st anton am arlberg",
            "sankt anton",
            "lech",
            "zuers",
            "zurs",
            "lech zuers",
            "lech zurs",
            "stuben",
            "warth schroecken",
            "warth schrocken",
            "galzig",
            "valluga"
        ),
        mountainRange = "Arlberg / Verwallgruppe",
        federalState = AustrianFederalState.AT_07,
        latitude = 47.1297,
        longitude = 10.2636,
        summitElevationMeters = 2811,
        baseElevationMeters = 1304,
        matchRadiusMeters = 6_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.SKI_ARLBERG,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_GALZIG.stationId,
            AustrianStationsAndWebcams.STATION_VALLUGA.stationId,
            AustrianStationsAndWebcams.STATION_WARTH.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-10",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_ski_arlberg"].orEmpty()
    )

    val ZILLERTAL_ARENA = AustrianSkiResortPreset(
        id = "at_zillertal_arena",
        name = "Zillertal Arena",
        shortName = "Zillertal Arena",
        aliases = listOf(
            "zillertal arena",
            "zell am ziller",
            "gerlos",
            "koenigsleiten",
            "konigsleiten",
            "wald koenigsleiten",
            "krimml",
            "hochkrimml",
            "rosenalm"
        ),
        mountainRange = "Zillertaler / Kitzbüheler Alpen",
        federalState = AustrianFederalState.AT_07,
        latitude = 47.2297,
        longitude = 11.9814,
        summitElevationMeters = 2500,
        baseElevationMeters = 580,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.ZILLERTAL_ARENA,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_HINTERTUX.stationId,
            AustrianStationsAndWebcams.STATION_HAHNENKAMM.stationId,
            AustrianStationsAndWebcams.STATION_PATSCHERKOFEL.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-17-01",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_zillertal_arena"].orEmpty()
    )

    val HINTERTUX = AustrianSkiResortPreset(
        id = "at_hintertux",
        name = "Hintertuxer Gletscher",
        shortName = "Hintertux",
        aliases = listOf(
            "hintertux",
            "hintertuxer gletscher",
            "tux",
            "tuxertal",
            "gefrorene wand",
            "olperer",
            "tuxer fernerhaus"
        ),
        mountainRange = "Zillertaler Alpen",
        federalState = AustrianFederalState.AT_07,
        latitude = 47.0750,
        longitude = 11.6683,
        summitElevationMeters = 3250,
        baseElevationMeters = 1500,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.HINTERTUX,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_HINTERTUX.stationId,
            AustrianStationsAndWebcams.STATION_PATSCHERKOFEL.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-23-02",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_hintertux"].orEmpty()
    )

    val SKIWELT = AustrianSkiResortPreset(
        id = "at_skiwelt",
        name = "SkiWelt Wilder Kaiser – Brixental",
        shortName = "SkiWelt",
        aliases = listOf(
            "skiwelt",
            "wilder kaiser",
            "brixental",
            "skiwelt wilder kaiser",
            "ellmau",
            "scheffau",
            "soell",
            "soll",
            "westendorf",
            "brixen im thale",
            "hopfgarten",
            "hohe salve"
        ),
        mountainRange = "Kitzbüheler Alpen / Wilder Kaiser",
        federalState = AustrianFederalState.AT_07,
        latitude = 47.4822,
        longitude = 12.2211,
        summitElevationMeters = 1957,
        baseElevationMeters = 620,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort.SKIWELT,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_HAHNENKAMM.stationId,
            AustrianStationsAndWebcams.STATION_LOFERER_ALM.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-06",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_skiwelt"].orEmpty()
    )

    val MUTTERERALM = AustrianSkiResortPreset(
        id = "at_muttereralm",
        name = "Muttereralm",
        shortName = "Muttereralm",
        aliases = listOf(
            "muttereralm",
            "mutterer alm",
            "mutters",
            "goetzens",
            "gotzens",
            "muttereralm innsbruck",
            "pfriemeskoepfl",
            "pfriemeskopfl"
        ),
        mountainRange = "Stubaier Alpen / Innsbruck",
        federalState = AustrianFederalState.AT_07,
        latitude = 47.2172,
        longitude = 11.3747,
        summitElevationMeters = 1800,
        baseElevationMeters = 950,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.MUTTERERALM,
        geoSphereStationIds = listOf(
            AustrianStationsAndWebcams.STATION_PATSCHERKOFEL.stationId,
            AustrianStationsAndWebcams.STATION_HINTERTUX.stationId
        ),
        includeLwdTirol = true,
        avalancheRegionCode = "AT-07-15",
        webcams = AustrianStationsAndWebcams.WEBCAMS_BY_RESORT_ID["at_muttereralm"].orEmpty()
    )

    val ALL_PRESETS: List<AustrianSkiResortPreset> = listOf(
        // East AT (8)
        STUHLECK,
        SEMMERING,
        HOCHKAR,
        OETSCHER,
        SCHLADMING_DACHSTEIN,
        KREISCHBERG,
        DACHSTEIN_WEST,
        HINTERSTODER,
        // Salzburg & Kärnten (8)
        OBERTAUERN,
        SNOW_SPACE_SALZBURG,
        SAALBACH,
        KITZSTEINHORN,
        ZELL_AM_SEE,
        NASSFELD,
        MOELLTALER,
        ANKOGEL,
        // Tirol & Vorarlberg (8)
        KITZSKI,
        SOELDEN,
        ISCHGL,
        SKI_ARLBERG,
        ZILLERTAL_ARENA,
        HINTERTUX,
        SKIWELT,
        MUTTERERALM
    )

    val LIVE_FEED_PRESETS: List<AustrianSkiResortPreset> = ALL_PRESETS

    private val PRESETS_BY_ID: Map<String, AustrianSkiResortPreset> =
        ALL_PRESETS.associateBy { it.id }

    fun findById(id: String?): AustrianSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS_BY_ID[id.trim()]
    }

    /**
     * Resolves an Austrian ski resort preset by explicit resort name/alias first (with German
     * `ß -> ss` pre-NFD normalization), then by closest GPS proximity within each resort's
     * [AustrianSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): AustrianSkiResortPreset? {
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

    internal fun matchByNameExact(resortName: String?): AustrianSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { normalize(it) == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): AustrianSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            val pNorm = normalize(preset.shortName)
            containsWholePhrase(normName, pNorm) ||
                preset.aliases.any { alias ->
                    val aNorm = normalize(alias)
                    aNorm.length >= 5 && containsWholePhrase(normName, aNorm)
                }
        }
    }

    private fun matchByName(resortName: String?): AustrianSkiResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    /**
     * Matches built-in Austrian presets for instant local search results in Snow Forecast.
     */
    fun searchPresets(query: String): List<AustrianSkiResortPreset> {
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
