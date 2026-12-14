package app.pistelab.android.domain.germany

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.GermanHtmlResortKey
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Geographic ski region classification within Germany.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class GermanSkiRegion {
    BAVARIAN_ALPS,
    BLACK_FOREST,
    BAVARIAN_FOREST,
    SAUERLAND,
    ERZGEBIRGE,
    HARZ
}

/**
 * Axis-aligned WGS84 bounding box for a German ski resort area.
 */
data class GermanGeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon
}

/**
 * Built-in preset for top German ski resorts (12 Bavarian Alps + 6 Mittelgebirge) with verified
 * coordinates, bounding boxes, summit/base elevations (SI meters), built-in live lift/slope feed
 * targets (13 Intermaps Live JSON + 5 SSR HTML status pages), official LWD Bayern & DWD Open Data
 * mountain station IDs, LWD Bayern EAWS avalanche micro-region code (`DE-BY-*` or `null` for
 * Mittelgebirge), and binary-verified live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class GermanSkiResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val region: GermanSkiRegion,
    val latitude: Double,
    val longitude: Double,
    val bounds: GermanGeoBounds,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val matchRadiusMeters: Double,
    val liveFeedTarget: BuiltInLiveFeedTarget?,
    val htmlFeedSlug: String? = null,
    val htmlStatusUrl: String? = null,
    val lwdBayernStationIds: List<Int> = emptyList(),
    val dwdStationIds: List<String> = emptyList(),
    val avalancheRegionCode: String? = null,
    val webcams: List<ResortWebcam> = emptyList()
) {
    val isBavarianAlps: Boolean
        get() = region == GermanSkiRegion.BAVARIAN_ALPS

    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "DE",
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
 * Canonical pure-Kotlin registry of 18 major German ski resorts (12 Bavarian Alps + 6
 * Mittelgebirge) wired to Intermaps Live JSON (13 resorts) and SSR HTML status feeds (5 resorts),
 * official Lawinenwarndienst Bayern (`api-la-dok.bayern.de`) + DWD Open Data POI CSV stations,
 * LWD Bayern EAWS CAAMLv6 `DE-BY` avalanche regions, and 40 binary-verified HTTPS JPEG webcams.
 */
object GermanResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    // -------------------------------------------------------------------------
    // Bavarian Alps — 12 resorts (8 Intermaps + 4 HTML/SSR)
    // -------------------------------------------------------------------------

    val ZUGSPITZE = GermanSkiResortPreset(
        id = "de_zugspitze",
        name = "Zugspitze – Zugspitzplatt",
        shortName = "Zugspitze",
        aliases = listOf(
            "zugspitze",
            "zugspitzplatt",
            "sonnalpin",
            "bayerische zugspitzbahn",
            "gletscher zugspitze",
            "eibsee zugspitze"
        ),
        mountainRange = "Wettersteingebirge",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.4105,
        longitude = 10.9850,
        bounds = GermanGeoBounds(minLat = 47.392, maxLat = 47.432, minLon = 10.960, maxLon = 11.020),
        summitElevationMeters = 2720,
        baseElevationMeters = 2000,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "zugspitzplatt",
            dataUrl = "https://winter.intermaps.com/zugspitzplatt/data?lang=en",
            canonicalName = "Zugspitze – Zugspitzplatt",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_ZUGSPITZE.stationId,
            GermanStationsAndWebcams.LWD_OSTERFELDER.stationId
        ),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_ZUGSPITZE.wmoId,
            GermanStationsAndWebcams.DWD_GARMISCH.wmoId
        ),
        avalancheRegionCode = "DE-BY-30",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_zugspitze"].orEmpty()
    )

    val GARMISCH_CLASSIC = GermanSkiResortPreset(
        id = "de_garmisch_classic",
        name = "Garmisch-Classic",
        shortName = "Garmisch-Classic",
        aliases = listOf(
            "garmisch classic",
            "garmisch",
            "garmisch partenkirchen",
            "hausberg",
            "kreuzeck",
            "alpspitze",
            "osterfelderkopf",
            "kandahar"
        ),
        mountainRange = "Wettersteingebirge",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.4560,
        longitude = 11.0640,
        bounds = GermanGeoBounds(minLat = 47.425, maxLat = 47.485, minLon = 11.025, maxLon = 11.105),
        summitElevationMeters = 2050,
        baseElevationMeters = 730,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "zugspitzbahn_garmisch",
            dataUrl = "https://winter.intermaps.com/zugspitzbahn_garmisch/data?lang=en",
            canonicalName = "Garmisch-Classic",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_OSTERFELDER.stationId,
            GermanStationsAndWebcams.LWD_ZUGSPITZE.stationId
        ),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_GARMISCH.wmoId,
            GermanStationsAndWebcams.DWD_ZUGSPITZE.wmoId
        ),
        avalancheRegionCode = "DE-BY-30",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_garmisch_classic"].orEmpty()
    )

    val OBERSTDORF_KLEINWALSERTAL = GermanSkiResortPreset(
        id = "de_oberstdorf_kleinwalsertal",
        name = "Oberstdorf – Kleinwalsertal",
        shortName = "Oberstdorf",
        aliases = listOf(
            "oberstdorf",
            "oberstdorf kleinwalsertal",
            "nebelhorn",
            "fellhorn",
            "kanzelwand",
            "fellhorn kanzelwand",
            "soellereck",
            "sollereck",
            "walmendingerhorn",
            "ifen"
        ),
        mountainRange = "Allgäuer Alpen",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.3720,
        longitude = 10.2750,
        bounds = GermanGeoBounds(minLat = 47.310, maxLat = 47.435, minLon = 10.140, maxLon = 10.380),
        summitElevationMeters = 2224,
        baseElevationMeters = 828,
        matchRadiusMeters = 7_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "oberstdorf_kleinwalsertal",
            dataUrl = "https://winter.intermaps.com/oberstdorf_kleinwalsertal/data?lang=en",
            canonicalName = "Oberstdorf – Kleinwalsertal",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_NEBELHORN.stationId,
            GermanStationsAndWebcams.LWD_FELLHORN.stationId
        ),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_OBERSTDORF.wmoId
        ),
        avalancheRegionCode = "DE-BY-12",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_oberstdorf_kleinwalsertal"].orEmpty()
    )

    val BRAUNECK = GermanSkiResortPreset(
        id = "de_brauneck",
        name = "Brauneck – Wegscheid",
        shortName = "Brauneck",
        aliases = listOf(
            "brauneck",
            "lenggries",
            "brauneck lenggries",
            "brauneck wegscheid",
            "wegscheid",
            "garland",
            "kotalm"
        ),
        mountainRange = "Bayerische Voralpen",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.6640,
        longitude = 11.5310,
        bounds = GermanGeoBounds(minLat = 47.640, maxLat = 47.685, minLon = 11.495, maxLon = 11.575),
        summitElevationMeters = 1712,
        baseElevationMeters = 700,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "brauneck",
            dataUrl = "https://winter.intermaps.com/brauneck/data?lang=en",
            canonicalName = "Brauneck – Wegscheid",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_BRAUNECK.stationId,
            GermanStationsAndWebcams.LWD_LENGGRIESER_HUETTE.stationId
        ),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_HOHENPEISSENBERG.wmoId
        ),
        avalancheRegionCode = "DE-BY-41",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_brauneck"].orEmpty()
    )

    val SPITZINGSEE = GermanSkiResortPreset(
        id = "de_spitzingsee",
        name = "Spitzingsee – Tegernsee",
        shortName = "Spitzingsee",
        aliases = listOf(
            "spitzingsee",
            "spitzingsee tegernsee",
            "stuempfling",
            "stumpfling",
            "sutten",
            "rosskopf",
            "taubenstein",
            "schliersee spitzingsee"
        ),
        mountainRange = "Mangfallgebirge",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.6650,
        longitude = 11.8680,
        bounds = GermanGeoBounds(minLat = 47.640, maxLat = 47.690, minLon = 11.825, maxLon = 11.915),
        summitElevationMeters = 1580,
        baseElevationMeters = 980,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "spitzingsee",
            dataUrl = "https://winter.intermaps.com/spitzingsee/data?lang=en",
            canonicalName = "Spitzingsee – Tegernsee",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_SPITZINGSEE.stationId,
            GermanStationsAndWebcams.LWD_WENDELSTEIN.stationId
        ),
        dwdStationIds = emptyList(),
        avalancheRegionCode = "DE-BY-42",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_spitzingsee"].orEmpty()
    )

    val SUDELFELD = GermanSkiResortPreset(
        id = "de_sudelfeld",
        name = "Sudelfeld – Bayrischzell",
        shortName = "Sudelfeld",
        aliases = listOf(
            "sudelfeld",
            "bayrischzell",
            "sudelfeld bayrischzell",
            "skiparadies sudelfeld",
            "waldkopf",
            "walleralm",
            "rankenlift"
        ),
        mountainRange = "Mangfallgebirge",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.6675,
        longitude = 12.0370,
        bounds = GermanGeoBounds(minLat = 47.648, maxLat = 47.690, minLon = 12.000, maxLon = 12.075),
        summitElevationMeters = 1563,
        baseElevationMeters = 800,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "sudelfeld",
            dataUrl = "https://winter.intermaps.com/sudelfeld/data?lang=en",
            canonicalName = "Sudelfeld – Bayrischzell",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_WENDELSTEIN.stationId,
            GermanStationsAndWebcams.LWD_SPITZINGSEE.stationId
        ),
        dwdStationIds = emptyList(),
        avalancheRegionCode = "DE-BY-43",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_sudelfeld"].orEmpty()
    )

    val BALDERSCHWANG = GermanSkiResortPreset(
        id = "de_balderschwang",
        name = "Balderschwang",
        shortName = "Balderschwang",
        aliases = listOf(
            "balderschwang",
            "hoernerdoerfer",
            "hornerdorfer",
            "schelpenbahn",
            "hochschelpen",
            "riedberger horn"
        ),
        mountainRange = "Allgäuer Voralpen",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.4600,
        longitude = 10.1050,
        bounds = GermanGeoBounds(minLat = 47.438, maxLat = 47.485, minLon = 10.075, maxLon = 10.145),
        summitElevationMeters = 1500,
        baseElevationMeters = 1044,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "hoernerdoerfer",
            dataUrl = "https://winter.intermaps.com/hoernerdoerfer/data?lang=en",
            canonicalName = "Balderschwang (Hörnerdörfer)",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_HOCHGRAT.stationId,
            GermanStationsAndWebcams.LWD_FELLHORN.stationId
        ),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_OBERSTDORF.wmoId
        ),
        avalancheRegionCode = "DE-BY-11",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_balderschwang"].orEmpty()
    )

    val GRASGEHREN = GermanSkiResortPreset(
        id = "de_grasgehren",
        name = "Grasgehren – Riedbergpass",
        shortName = "Grasgehren",
        aliases = listOf(
            "grasgehren",
            "riedbergpass",
            "bolgengrat",
            "grasgehren riedbergpass",
            "obermaiselstein grasgehren"
        ),
        mountainRange = "Allgäuer Voralpen",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.4440,
        longitude = 10.1680,
        bounds = GermanGeoBounds(minLat = 47.425, maxLat = 47.462, minLon = 10.140, maxLon = 10.195),
        summitElevationMeters = 1664,
        baseElevationMeters = 1400,
        matchRadiusMeters = 3_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "hoernerdoerfer",
            dataUrl = "https://winter.intermaps.com/hoernerdoerfer/data?lang=en",
            canonicalName = "Grasgehren (Hörnerdörfer)",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_HOCHGRAT.stationId,
            GermanStationsAndWebcams.LWD_NEBELHORN.stationId
        ),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_OBERSTDORF.wmoId
        ),
        avalancheRegionCode = "DE-BY-11",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_grasgehren"].orEmpty()
    )

    val JENNER = GermanSkiResortPreset(
        id = "de_jenner",
        name = "Jenner – Berchtesgaden",
        shortName = "Jenner",
        aliases = listOf(
            "jenner",
            "jennerbahn",
            "berchtesgaden",
            "schoenau am koenigssee",
            "schonau am konigssee",
            "koenigssee",
            "konigssee"
        ),
        mountainRange = "Berchtesgadener Alpen",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.5775,
        longitude = 13.0200,
        bounds = GermanGeoBounds(minLat = 47.555, maxLat = 47.600, minLon = 12.985, maxLon = 13.055),
        summitElevationMeters = 1800,
        baseElevationMeters = 630,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "jennerbahn",
            dataUrl = "https://winter.intermaps.com/jennerbahn/data?lang=en",
            canonicalName = "Jenner – Berchtesgaden",
            countryPrefix = "de"
        ),
        htmlFeedSlug = "jennerbahn",
        htmlStatusUrl = "https://www.jennerbahn.de/liftbetrieb/",
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_SCHNEIBSTEINHAUS.stationId,
            GermanStationsAndWebcams.LWD_FUNTENSEETAUERN.stationId,
            GermanStationsAndWebcams.LWD_REITERALPE.stationId
        ),
        dwdStationIds = emptyList(),
        avalancheRegionCode = "DE-BY-60",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_jenner"].orEmpty()
    )

    val WINKLMOOSALM = GermanSkiResortPreset(
        id = "de_winklmoosalm",
        name = "Winklmoosalm – Steinplatte",
        shortName = "Winklmoosalm",
        aliases = listOf(
            "winklmoosalm",
            "winklmoosalm steinplatte",
            "steinplatte",
            "reit im winkl",
            "seegatterl",
            "rossalm"
        ),
        mountainRange = "Chiemgauer Alpen",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.6550,
        longitude = 12.5670,
        bounds = GermanGeoBounds(minLat = 47.615, maxLat = 47.685, minLon = 12.525, maxLon = 12.615),
        summitElevationMeters = 1860,
        baseElevationMeters = 750,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WINKLMOOSALM),
        htmlFeedSlug = "winklmoosalm",
        htmlStatusUrl = "https://www.winklmoosalm.de/anlagen",
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_DUERRNBACHHORN.stationId,
            GermanStationsAndWebcams.LWD_RAUSCHBERG.stationId,
            GermanStationsAndWebcams.LWD_KAMPENWAND.stationId
        ),
        dwdStationIds = emptyList(),
        avalancheRegionCode = "DE-BY-52",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_winklmoosalm"].orEmpty()
    )

    val OBERJOCH = GermanSkiResortPreset(
        id = "de_oberjoch",
        name = "Oberjoch – Bad Hindelang",
        shortName = "Oberjoch",
        aliases = listOf(
            "oberjoch",
            "bad hindelang",
            "oberjoch bad hindelang",
            "iseler",
            "wiedhag",
            "grenzwiesbahn"
        ),
        mountainRange = "Allgäuer Alpen",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.5150,
        longitude = 10.4050,
        bounds = GermanGeoBounds(minLat = 47.495, maxLat = 47.535, minLon = 10.375, maxLon = 10.440),
        summitElevationMeters = 1559,
        baseElevationMeters = 1130,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.OBERJOCH),
        htmlFeedSlug = "oberjoch",
        htmlStatusUrl = "https://www.bergbahnen-hindelang-oberjoch.de/status/",
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_SCHWARZENBERG.stationId,
            GermanStationsAndWebcams.LWD_NEBELHORN.stationId
        ),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_OBERSTDORF.wmoId
        ),
        avalancheRegionCode = "DE-BY-12",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_oberjoch"].orEmpty()
    )

    val WENDELSTEIN = GermanSkiResortPreset(
        id = "de_wendelstein",
        name = "Wendelstein",
        shortName = "Wendelstein",
        aliases = listOf(
            "wendelstein",
            "wendelsteinbahn",
            "brannenburg",
            "osterhofen",
            "bayrischzell wendelstein"
        ),
        mountainRange = "Mangfallgebirge",
        region = GermanSkiRegion.BAVARIAN_ALPS,
        latitude = 47.7035,
        longitude = 12.0125,
        bounds = GermanGeoBounds(minLat = 47.680, maxLat = 47.730, minLon = 11.980, maxLon = 12.060),
        summitElevationMeters = 1724,
        baseElevationMeters = 792,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WENDELSTEIN),
        htmlFeedSlug = "wendelstein",
        htmlStatusUrl = "https://www.wendelsteinbahn.de/wetter",
        lwdBayernStationIds = listOf(
            GermanStationsAndWebcams.LWD_WENDELSTEIN.stationId,
            GermanStationsAndWebcams.LWD_SPITZINGSEE.stationId
        ),
        dwdStationIds = emptyList(),
        avalancheRegionCode = "DE-BY-43",
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_wendelstein"].orEmpty()
    )

    // -------------------------------------------------------------------------
    // Mittelgebirge — 6 resorts (4 Intermaps + 2 HTML/SSR; avalancheRegionCode = null)
    // -------------------------------------------------------------------------

    val FELDBERG = GermanSkiResortPreset(
        id = "de_feldberg",
        name = "Feldberg (Schwarzwald)",
        shortName = "Feldberg",
        aliases = listOf(
            "feldberg",
            "feldberg schwarzwald",
            "liftverbund feldberg",
            "seebuck",
            "grafenmatt",
            "fahl",
            "zeigerbahn",
            "black forest"
        ),
        mountainRange = "Schwarzwald",
        region = GermanSkiRegion.BLACK_FOREST,
        latitude = 47.8610,
        longitude = 8.0330,
        bounds = GermanGeoBounds(minLat = 47.835, maxLat = 47.888, minLon = 7.990, maxLon = 8.075),
        summitElevationMeters = 1450,
        baseElevationMeters = 950,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "feldberg",
            dataUrl = "https://winter.intermaps.com/feldberg/data?lang=en",
            canonicalName = "Feldberg (Schwarzwald)",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = emptyList(),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_FELDBERG.wmoId
        ),
        avalancheRegionCode = null,
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_feldberg"].orEmpty()
    )

    val GROSSER_ARBER = GermanSkiResortPreset(
        id = "de_grosser_arber",
        name = "Großer Arber",
        shortName = "Großer Arber",
        aliases = listOf(
            "grosser arber",
            "großer arber",
            "arber",
            "bayerisch eisenstein",
            "bayerischer wald",
            "thurnhof",
            "sonnenhang"
        ),
        mountainRange = "Bayerischer Wald",
        region = GermanSkiRegion.BAVARIAN_FOREST,
        latitude = 49.1125,
        longitude = 13.1360,
        bounds = GermanGeoBounds(minLat = 49.095, maxLat = 49.135, minLon = 13.110, maxLon = 13.175),
        summitElevationMeters = 1456,
        baseElevationMeters = 1050,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "arber",
            dataUrl = "https://winter.intermaps.com/arber/data?lang=en",
            canonicalName = "Großer Arber",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = emptyList(),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_GROSSER_ARBER.wmoId
        ),
        avalancheRegionCode = null,
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_grosser_arber"].orEmpty()
    )

    val WINTERBERG = GermanSkiResortPreset(
        id = "de_winterberg",
        name = "Winterberg – Skiliftkarussell",
        shortName = "Winterberg",
        aliases = listOf(
            "winterberg",
            "skiliftkarussell",
            "skiliftkarussell winterberg",
            "kahler asten",
            "poppenberg",
            "bremberg",
            "kappe",
            "sauerland winterberg"
        ),
        mountainRange = "Rothaargebirge / Sauerland",
        region = GermanSkiRegion.SAUERLAND,
        latitude = 51.1910,
        longitude = 8.5160,
        bounds = GermanGeoBounds(minLat = 51.168, maxLat = 51.215, minLon = 8.475, maxLon = 8.555),
        summitElevationMeters = 820,
        baseElevationMeters = 630,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "winterberg",
            dataUrl = "https://winter.intermaps.com/winterberg/data?lang=en",
            canonicalName = "Winterberg – Skiliftkarussell",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = emptyList(),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_KAHLER_ASTEN.wmoId
        ),
        avalancheRegionCode = null,
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_winterberg"].orEmpty()
    )

    val WILLINGEN = GermanSkiResortPreset(
        id = "de_willingen",
        name = "Willingen (Upland)",
        shortName = "Willingen",
        aliases = listOf(
            "willingen",
            "willingen upland",
            "skigebiet willingen",
            "ettelsberg",
            "koehlerhagen",
            "kohlerhagen",
            "sonnenhang willingen",
            "ritzhaegen",
            "ritzhagen"
        ),
        mountainRange = "Rothaargebirge / Sauerland",
        region = GermanSkiRegion.SAUERLAND,
        latitude = 51.2850,
        longitude = 8.6040,
        bounds = GermanGeoBounds(minLat = 51.265, maxLat = 51.305, minLon = 8.575, maxLon = 8.635),
        summitElevationMeters = 838,
        baseElevationMeters = 580,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WILLINGEN),
        htmlFeedSlug = "willingen",
        htmlStatusUrl = "https://www.skigebiet-willingen.de/news-vom-skigebiet/lift-und-pistenstatus/",
        lwdBayernStationIds = emptyList(),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_KAHLER_ASTEN.wmoId
        ),
        avalancheRegionCode = null,
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_willingen"].orEmpty()
    )

    val FICHTELBERG = GermanSkiResortPreset(
        id = "de_fichtelberg",
        name = "Fichtelberg – Oberwiesenthal",
        shortName = "Fichtelberg",
        aliases = listOf(
            "fichtelberg",
            "oberwiesenthal",
            "fichtelberg oberwiesenthal",
            "kurort oberwiesenthal",
            "himmelsleiter",
            "erzgebirge fichtelberg"
        ),
        mountainRange = "Erzgebirge",
        region = GermanSkiRegion.ERZGEBIRGE,
        latitude = 50.4285,
        longitude = 12.9540,
        bounds = GermanGeoBounds(minLat = 50.410, maxLat = 50.448, minLon = 12.925, maxLon = 12.985),
        summitElevationMeters = 1215,
        baseElevationMeters = 914,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.IntermapsResort(
            slug = "fichtelberg",
            dataUrl = "https://winter.intermaps.com/fichtelberg/data?lang=en",
            canonicalName = "Fichtelberg – Oberwiesenthal",
            countryPrefix = "de"
        ),
        lwdBayernStationIds = emptyList(),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_FICHTELBERG.wmoId
        ),
        avalancheRegionCode = null,
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_fichtelberg"].orEmpty()
    )

    val WURMBERG = GermanSkiResortPreset(
        id = "de_wurmberg",
        name = "Wurmberg – Braunlage",
        shortName = "Wurmberg",
        aliases = listOf(
            "wurmberg",
            "braunlage",
            "wurmberg braunlage",
            "wurmberg seilbahn",
            "harz wurmberg",
            "hexenritt"
        ),
        mountainRange = "Harz",
        region = GermanSkiRegion.HARZ,
        latitude = 51.7565,
        longitude = 10.6180,
        bounds = GermanGeoBounds(minLat = 51.725, maxLat = 51.775, minLon = 10.590, maxLon = 10.645),
        summitElevationMeters = 971,
        baseElevationMeters = 560,
        matchRadiusMeters = 4_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.GermanHtmlResort(GermanHtmlResortKey.WURMBERG),
        htmlFeedSlug = "wurmberg",
        htmlStatusUrl = "https://www.wurmberg-seilbahn.de/uebersicht-lifte-pisten.html",
        lwdBayernStationIds = emptyList(),
        dwdStationIds = listOf(
            GermanStationsAndWebcams.DWD_BROCKEN.wmoId
        ),
        avalancheRegionCode = null,
        webcams = GermanStationsAndWebcams.WEBCAMS_BY_RESORT_ID["de_wurmberg"].orEmpty()
    )

    val BAVARIAN_ALPS_PRESETS: List<GermanSkiResortPreset> = listOf(
        ZUGSPITZE,
        GARMISCH_CLASSIC,
        OBERSTDORF_KLEINWALSERTAL,
        BRAUNECK,
        SPITZINGSEE,
        SUDELFELD,
        BALDERSCHWANG,
        GRASGEHREN,
        JENNER,
        WINKLMOOSALM,
        OBERJOCH,
        WENDELSTEIN
    )

    val MITTELGEBIRGE_PRESETS: List<GermanSkiResortPreset> = listOf(
        FELDBERG,
        GROSSER_ARBER,
        WINTERBERG,
        WILLINGEN,
        FICHTELBERG,
        WURMBERG
    )

    val ALL_PRESETS: List<GermanSkiResortPreset> = BAVARIAN_ALPS_PRESETS + MITTELGEBIRGE_PRESETS

    val INTERMAPS_PRESETS: List<GermanSkiResortPreset> =
        ALL_PRESETS.filter { it.liveFeedTarget is BuiltInLiveFeedTarget.IntermapsResort }

    val HTML_FEED_PRESETS: List<GermanSkiResortPreset> =
        ALL_PRESETS.filter { it.liveFeedTarget is BuiltInLiveFeedTarget.GermanHtmlResort }

    private val PRESETS_BY_ID: Map<String, GermanSkiResortPreset> =
        ALL_PRESETS.associateBy { it.id }

    fun findById(id: String?): GermanSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS_BY_ID[id.trim()]
    }

    /**
     * Resolves a German ski resort preset by explicit resort name/alias first (with German
     * `ß -> ss` pre-NFD normalization), then by closest GPS proximity within each resort's
     * [GermanSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): GermanSkiResortPreset? {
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

    internal fun matchByNameExact(resortName: String?): GermanSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { normalize(it) == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): GermanSkiResortPreset? {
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

    private fun matchByName(resortName: String?): GermanSkiResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    /**
     * Matches built-in German presets for instant local search results in Snow Forecast.
     */
    fun searchPresets(query: String): List<GermanSkiResortPreset> {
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
