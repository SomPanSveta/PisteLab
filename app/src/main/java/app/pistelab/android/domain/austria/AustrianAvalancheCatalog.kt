package app.pistelab.android.domain.austria

import app.pistelab.android.domain.engine.GeoMath
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Official Austrian Alpine federal states (`AT-02`..`AT-08`) publishing EAWS / ALBINA CAAMLv6
 * daily avalanche bulletins (141 micro-regions across all 7 Alpine states).
 *
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class AustrianFederalState(
    val code: String,
    val albinaLatestBaseUrl: String,
    val supportedLanguages: Set<String>,
    val portalUrl: String,
    val centerLat: Double,
    val centerLon: Double
) {
    AT_02(
        code = "AT-02",
        albinaLatestBaseUrl = "https://static.avalanche.report/bulletins/latest",
        supportedLanguages = setOf("de", "en", "it", "fr", "es", "sl"),
        portalUrl = "https://lawinenwarndienst.ktn.gv.at/",
        centerLat = 46.75,
        centerLon = 13.75
    ),
    AT_03(
        code = "AT-03",
        albinaLatestBaseUrl = "https://static.at-03.lawinen-warnung.eu/bulletins/latest",
        supportedLanguages = setOf("de", "en"),
        portalUrl = "https://www.lawinenwarndienst-niederoesterreich.at/",
        centerLat = 47.78,
        centerLon = 15.40
    ),
    AT_04(
        code = "AT-04",
        albinaLatestBaseUrl = "https://static.at-04.lawinen-warnung.eu/bulletins/latest",
        supportedLanguages = setOf("de", "en"),
        portalUrl = "https://www.land-oberoesterreich.gv.at/lawinenwarndienst",
        centerLat = 47.72,
        centerLon = 13.95
    ),
    AT_05(
        code = "AT-05",
        albinaLatestBaseUrl = "https://static.at-05.lawinen-warnung.eu/bulletins/latest",
        supportedLanguages = setOf("de", "en"),
        portalUrl = "https://lawine.salzburg.at/",
        centerLat = 47.27,
        centerLon = 13.15
    ),
    AT_06(
        code = "AT-06",
        albinaLatestBaseUrl = "https://static.at-06.lawinen-warnung.eu/bulletins/latest",
        supportedLanguages = setOf("de", "en", "it"),
        portalUrl = "https://www.lawine-steiermark.at/",
        centerLat = 47.38,
        centerLon = 14.55
    ),
    AT_07(
        code = "AT-07",
        albinaLatestBaseUrl = "https://static.avalanche.report/bulletins/latest",
        supportedLanguages = setOf("de", "en", "it", "fr", "es", "sl"),
        portalUrl = "https://lawinen.report/",
        centerLat = 47.16,
        centerLon = 11.40
    ),
    AT_08(
        code = "AT-08",
        albinaLatestBaseUrl = "https://static.at-08.lawinen-warnung.eu/bulletins/latest",
        supportedLanguages = setOf("de", "en"),
        portalUrl = "https://warnung.vorarlberg.at/vtgdb/dist/index.html",
        centerLat = 47.22,
        centerLon = 9.95
    );

    /**
     * Resolves the best supported ALBINA bulletin language for [appLanguageTag] (e.g. `"de-AT"` ->
     * `"de"`, `"it"` -> `"it"` when supported, falling back to `"en"`).
     */
    fun resolveLanguage(appLanguageTag: String): String {
        val primary = appLanguageTag
            .trim()
            .replace('_', '-')
            .substringBefore('-')
            .lowercase(Locale.ROOT)
        return if (primary in supportedLanguages) primary else "en"
    }

    /**
     * Official ALBINA `/bulletins/latest/{STATE}_{lang}_CAAMLv6.json` endpoint for [appLanguageTag].
     */
    fun latestUrl(appLanguageTag: String = "en"): String {
        val lang = resolveLanguage(appLanguageTag)
        val base = albinaLatestBaseUrl.trimEnd('/')
        return "$base/${code}_${lang}_CAAMLv6.json"
    }

    /**
     * Unified single-host EAWS daily archive fallback URL (`en`) for [dateIso] (`YYYY-MM-DD`).
     */
    fun eawsFallbackUrl(dateIso: String): String =
        "${AustrianAvalancheCatalog.EAWS_FALLBACK_BASE_URL}/${dateIso.trim()}/${dateIso.trim()}-$code.json"

    companion object {
        fun fromRegionCode(regionCode: String?): AustrianFederalState? =
            AustrianAvalancheCatalog.fromRegionCode(regionCode)

        fun resolveStateForCoordinate(lat: Double?, lon: Double?): AustrianFederalState? =
            AustrianAvalancheCatalog.resolveStateForCoordinate(lat, lon)
    }
}

/**
 * Pure-Kotlin catalog and coordinate resolver for Austrian EAWS / ALBINA avalanche states
 * (`AT-02` Kärnten through `AT-08` Vorarlberg).
 *
 * Strictly SI units (`m` distances) with zero `android.*` dependencies.
 */
object AustrianAvalancheCatalog {

    const val EAWS_FALLBACK_BASE_URL = "https://static.avalanche.report/eaws_bulletins"

    private val VIENNA_ZONE: ZoneId = ZoneId.of("Europe/Vienna")
    private val ISO_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    // Outer Austrian Alps bounding envelope
    private const val AT_MIN_LAT = 46.37
    private const val AT_MAX_LAT = 48.20
    private const val AT_MIN_LON = 9.53
    private const val AT_MAX_LON = 16.25
    private const val MAX_ANCHOR_DISTANCE_METERS = 65_000.0

    private data class StateAnchor(
        val state: AustrianFederalState,
        val latitude: Double,
        val longitude: Double
    )

    // Sub-region alpine anchor points carefully placed to disambiguate tight interstate borders
    // (e.g. Stuhleck STMK vs Semmering NÖ, Kitzbühel TIROL vs Saalbach SBG, St. Anton TIROL vs
    // Lech/Warth VBG, Schladming STMK vs Dachstein OÖ vs Obertauern SBG, Mölltaler KTN vs Osttirol).
    private val STATE_ANCHORS: List<StateAnchor> = listOf(
        // AT-02 Kärnten
        StateAnchor(AustrianFederalState.AT_02, 46.560, 13.275), // Nassfeld / Gailtal
        StateAnchor(AustrianFederalState.AT_02, 46.604, 13.673), // Villacher Alpe
        StateAnchor(AustrianFederalState.AT_02, 46.677, 13.902), // Gerlitzen / Kanzelhöhe
        StateAnchor(AustrianFederalState.AT_02, 46.815, 13.790), // Bad Kleinkirchheim
        StateAnchor(AustrianFederalState.AT_02, 46.941, 14.036), // Flattnitz / Gurktal
        StateAnchor(AustrianFederalState.AT_02, 47.030, 13.005), // Mölltaler Gletscher
        StateAnchor(AustrianFederalState.AT_02, 47.005, 13.210), // Ankogel / Mallnitz
        StateAnchor(AustrianFederalState.AT_02, 47.061, 13.615), // Katschberg
        StateAnchor(AustrianFederalState.AT_02, 46.780, 14.650), // Saualpe / Koralpe
        // AT-03 Niederösterreich
        StateAnchor(AustrianFederalState.AT_03, 47.633, 15.828), // Semmering / Hirschenkogel
        StateAnchor(AustrianFederalState.AT_03, 47.718, 15.779), // Rax / Schneeberg
        StateAnchor(AustrianFederalState.AT_03, 47.712, 14.918), // Hochkar
        StateAnchor(AustrianFederalState.AT_03, 47.868, 15.162), // Lackenhof am Ötscher
        StateAnchor(AustrianFederalState.AT_03, 47.880, 15.650), // Unterberg / Gutenstein
        // AT-04 Oberösterreich
        StateAnchor(AustrianFederalState.AT_04, 47.817, 13.718), // Feuerkogel / Traunsee
        StateAnchor(AustrianFederalState.AT_04, 47.700, 14.150), // Hinterstoder / Wurzeralm
        StateAnchor(AustrianFederalState.AT_04, 47.580, 13.530), // Dachstein West (Gosau)
        StateAnchor(AustrianFederalState.AT_04, 47.474, 13.633), // Dachstein Krippenstein / Gletscher N
        StateAnchor(AustrianFederalState.AT_04, 47.860, 14.420), // Reichraminger Hintergebirge
        // AT-05 Salzburg
        StateAnchor(AustrianFederalState.AT_05, 47.598, 12.646), // Loferer Alm
        StateAnchor(AustrianFederalState.AT_05, 47.388, 12.648), // Saalbach Hinterglemm
        StateAnchor(AustrianFederalState.AT_05, 47.329, 12.738), // Zell am See / Schmittenhöhe
        StateAnchor(AustrianFederalState.AT_05, 47.190, 12.688), // Kitzsteinhorn / Kaprun
        StateAnchor(AustrianFederalState.AT_05, 47.135, 12.626), // Rudolfshütte / Weißsee
        StateAnchor(AustrianFederalState.AT_05, 47.340, 13.390), // Snow Space Salzburg / Flachau
        StateAnchor(AustrianFederalState.AT_05, 47.249, 13.560), // Obertauern
        StateAnchor(AustrianFederalState.AT_05, 47.115, 13.135), // Bad Gastein
        StateAnchor(AustrianFederalState.AT_05, 47.410, 13.090), // Hochkönig / Mühlbach
        StateAnchor(AustrianFederalState.AT_05, 47.054, 12.958), // Sonnblick
        // AT-06 Steiermark
        StateAnchor(AustrianFederalState.AT_06, 47.390, 13.690), // Schladming / Planai
        StateAnchor(AustrianFederalState.AT_06, 47.425, 13.634), // Ramsau am Dachstein
        StateAnchor(AustrianFederalState.AT_06, 47.112, 14.042), // Kreischberg / Murau
        StateAnchor(AustrianFederalState.AT_06, 47.123, 14.188), // Stolzalpe
        StateAnchor(AustrianFederalState.AT_06, 47.522, 14.954), // Präbichl / Eisenerz
        StateAnchor(AustrianFederalState.AT_06, 47.570, 15.790), // Stuhleck / Spital am Semmering
        StateAnchor(AustrianFederalState.AT_06, 47.199, 15.466), // Schöckl / Graz
        StateAnchor(AustrianFederalState.AT_06, 47.580, 14.320), // Tauplitz / Liezen
        StateAnchor(AustrianFederalState.AT_06, 47.350, 14.680), // Seckauer Tauern
        // AT-07 Tirol (Nordtirol + Osttirol)
        StateAnchor(AustrianFederalState.AT_07, 47.418, 12.359), // Kitzbühel / Hahnenkamm
        StateAnchor(AustrianFederalState.AT_07, 47.480, 12.220), // SkiWelt / Wilder Kaiser
        StateAnchor(AustrianFederalState.AT_07, 47.230, 11.980), // Zillertal Arena
        StateAnchor(AustrianFederalState.AT_07, 47.106, 11.675), // Hintertux / Zillertal
        StateAnchor(AustrianFederalState.AT_07, 47.209, 11.462), // Patscherkofel / Innsbruck
        StateAnchor(AustrianFederalState.AT_07, 47.217, 11.375), // Muttereralm / Axamer Lizum
        StateAnchor(AustrianFederalState.AT_07, 47.000, 11.115), // Stubai / Ötztal
        StateAnchor(AustrianFederalState.AT_07, 46.913, 10.862), // Sölden / Brunnenkogel
        StateAnchor(AustrianFederalState.AT_07, 46.867, 11.024), // Obergurgl
        StateAnchor(AustrianFederalState.AT_07, 46.927, 10.879), // Pitztaler Gletscher
        StateAnchor(AustrianFederalState.AT_07, 46.983, 10.317), // Ischgl / Idalpe
        StateAnchor(AustrianFederalState.AT_07, 47.130, 10.255), // St. Anton / Galzig
        StateAnchor(AustrianFederalState.AT_07, 47.480, 10.720), // Reutte / Zugspitz Arena
        StateAnchor(AustrianFederalState.AT_07, 46.830, 12.760), // Osttirol (Lienz)
        StateAnchor(AustrianFederalState.AT_07, 47.000, 12.540), // Osttirol (Matrei / Kals)
        // AT-08 Vorarlberg
        StateAnchor(AustrianFederalState.AT_08, 47.158, 10.213), // Valluga / Zürs
        StateAnchor(AustrianFederalState.AT_08, 47.210, 10.140), // Lech / Ski Arlberg West
        StateAnchor(AustrianFederalState.AT_08, 47.256, 10.186), // Warth-Schröcken
        StateAnchor(AustrianFederalState.AT_08, 47.275, 9.760),  // Laterns / Damüls / Bregenzerwald
        StateAnchor(AustrianFederalState.AT_08, 46.980, 10.032), // Montafon / Gaschurn / Silvretta
        StateAnchor(AustrianFederalState.AT_08, 47.340, 10.160)  // Kleinwalsertal
    )

    /**
     * Maps either a federal state code (`"AT-07"`) or an EAWS micro-region code (`"AT-07-17-02"`,
     * `"AT-02-15-02"`) to its [AustrianFederalState], or returns `null` for non-Austrian codes.
     */
    fun fromRegionCode(regionCode: String?): AustrianFederalState? {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        if (cleaned.length < 5 || !cleaned.startsWith("AT-")) return null
        val prefix = cleaned.take(5)
        if (cleaned.length > 5 && cleaned[5] != '-') return null
        return AustrianFederalState.entries.firstOrNull { it.code == prefix }
    }

    /**
     * Resolves the official Austrian federal avalanche state for ([lat], [lon]) within the
     * Austrian Alps, or returns `null` when coordinates fall outside the Austrian Alps
     * (e.g. Slovakia, Czechia including Lipno/Šumava, Italy South Tyrol, Germany, Switzerland).
     */
    fun resolveStateForCoordinate(lat: Double?, lon: Double?): AustrianFederalState? {
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) {
            return null
        }
        if (lat !in AT_MIN_LAT..AT_MAX_LAT || lon !in AT_MIN_LON..AT_MAX_LON) {
            return null
        }
        // Exclude South Tyrol / Dolomites / Engadin south of the Western Austrian Alpine crest
        if (lon < 12.15 && lat < 46.78) {
            return null
        }

        val nearest = STATE_ANCHORS
            .map { anchor ->
                anchor.state to GeoMath.haversineDistanceMeters(
                    lat1 = lat,
                    lon1 = lon,
                    lat2 = anchor.latitude,
                    lon2 = anchor.longitude
                )
            }
            .minByOrNull { it.second }
            ?: return null

        return if (nearest.second <= MAX_ANCHOR_DISTANCE_METERS) nearest.first else null
    }

    /**
     * Returns `[todayViennaIso, yesterdayViennaIso]` in `Europe/Vienna` (`YYYY-MM-DD`) for EAWS
     * daily archive fallback across morning publication windows.
     */
    fun cetDateStringsForFallback(nowEpochMs: Long): List<String> {
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(VIENNA_ZONE).toLocalDate()
        val yesterday = today.minusDays(1)
        return listOf(
            today.format(ISO_DATE_FORMATTER),
            yesterday.format(ISO_DATE_FORMATTER)
        )
    }
}
