package app.pistelab.android.domain.germany

import app.pistelab.android.domain.engine.GeoMath
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Official Lawinenwarndienst Bayern EAWS micro-region metadata (`DE-BY-11`..`DE-BY-60`) with
 * centroid coordinates, bounding box, and localized German/English names.
 *
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
data class GermanAvalancheRegion(
    val code: String,
    val nameDe: String,
    val nameEn: String,
    val latitude: Double,
    val longitude: Double,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double
) {
    fun containsCoordinate(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon
}

/**
 * Pure-Kotlin catalog and coordinate resolver for Lawinenwarndienst Bayern EAWS CAAMLv6
 * avalanche bulletins across all 10 Bavarian Alpine micro-regions (`DE-BY-11`..`DE-BY-60`).
 *
 * Mittelgebirge regions (Black Forest, Bavarian Forest, Sauerland, Erzgebirge, Harz) do not
 * publish EAWS avalanche bulletins and resolve to `null`.
 *
 * Strictly SI units (`m` distances) with zero `android.*` dependencies.
 */
object GermanAvalancheCatalog {

    const val STATE_CODE = "DE-BY"
    const val ATTRIBUTION = "Lawinenwarndienst Bayern"
    const val PORTAL_URL = "https://lawinenwarndienst.bayern.de/"
    const val LATEST_BASE_URL = "https://static.de-by.lawinen-warnung.eu/bulletins/latest"
    const val EAWS_FALLBACK_BASE_URL = "https://static.avalanche.report/eaws_bulletins"

    val SUPPORTED_LANGUAGES: Set<String> = setOf("de", "en")

    private val BERLIN_ZONE: ZoneId = ZoneId.of("Europe/Berlin")
    private val ISO_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    // Outer Bavarian Alps bounding envelope (strictly south of 47.88°N, excludes Mittelgebirge)
    private const val BY_MIN_LAT = 47.25
    private const val BY_MAX_LAT = 47.88
    private const val BY_MIN_LON = 9.95
    private const val BY_MAX_LON = 13.15
    private const val MAX_ANCHOR_DISTANCE_METERS = 35_000.0

    val DE_BY_11 = GermanAvalancheRegion(
        code = "DE-BY-11",
        nameDe = "Allgäuer Voralpen",
        nameEn = "Allgäu Prealps",
        latitude = 47.493,
        longitude = 10.120,
        minLat = 47.42,
        maxLat = 47.62,
        minLon = 9.95,
        maxLon = 10.45
    )

    val DE_BY_12 = GermanAvalancheRegion(
        code = "DE-BY-12",
        nameDe = "Allgäuer Alpen Mitte",
        nameEn = "Allgäu Alps Central",
        latitude = 47.390,
        longitude = 10.320,
        minLat = 47.27,
        maxLat = 47.55,
        minLon = 10.12,
        maxLon = 10.55
    )

    val DE_BY_20 = GermanAvalancheRegion(
        code = "DE-BY-20",
        nameDe = "Ammergauer Alpen Nord",
        nameEn = "Ammergau Alps North",
        latitude = 47.575,
        longitude = 10.890,
        minLat = 47.48,
        maxLat = 47.68,
        minLon = 10.55,
        maxLon = 11.15
    )

    val DE_BY_30 = GermanAvalancheRegion(
        code = "DE-BY-30",
        nameDe = "Werdenfelser Alpen",
        nameEn = "Werdenfels Alps",
        latitude = 47.435,
        longitude = 11.110,
        minLat = 47.37,
        maxLat = 47.55,
        minLon = 10.88,
        maxLon = 11.40
    )

    val DE_BY_41 = GermanAvalancheRegion(
        code = "DE-BY-41",
        nameDe = "Bayrische Voralpen West",
        nameEn = "Bavarian Prealps West",
        latitude = 47.640,
        longitude = 11.420,
        minLat = 47.54,
        maxLat = 47.76,
        minLon = 11.15,
        maxLon = 11.62
    )

    val DE_BY_42 = GermanAvalancheRegion(
        code = "DE-BY-42",
        nameDe = "Bayrische Voralpen Mitte",
        nameEn = "Bavarian Prealps Central",
        latitude = 47.665,
        longitude = 11.810,
        minLat = 47.56,
        maxLat = 47.78,
        minLon = 11.60,
        maxLon = 11.96
    )

    val DE_BY_43 = GermanAvalancheRegion(
        code = "DE-BY-43",
        nameDe = "Bayrische Voralpen Ost",
        nameEn = "Bavarian Prealps East",
        latitude = 47.690,
        longitude = 12.040,
        minLat = 47.60,
        maxLat = 47.80,
        minLon = 11.94,
        maxLon = 12.22
    )

    val DE_BY_51 = GermanAvalancheRegion(
        code = "DE-BY-51",
        nameDe = "Chiemgauer Alpen West",
        nameEn = "Chiemgau Alps West",
        latitude = 47.730,
        longitude = 12.380,
        minLat = 47.64,
        maxLat = 47.84,
        minLon = 12.20,
        maxLon = 12.56
    )

    val DE_BY_52 = GermanAvalancheRegion(
        code = "DE-BY-52",
        nameDe = "Chiemgauer Alpen Ost",
        nameEn = "Chiemgau Alps East",
        latitude = 47.690,
        longitude = 12.640,
        minLat = 47.60,
        maxLat = 47.82,
        minLon = 12.50,
        maxLon = 12.82
    )

    val DE_BY_60 = GermanAvalancheRegion(
        code = "DE-BY-60",
        nameDe = "Berchtesgadener Alpen",
        nameEn = "Berchtesgaden Alps",
        latitude = 47.575,
        longitude = 12.970,
        minLat = 47.44,
        maxLat = 47.72,
        minLon = 12.76,
        maxLon = 13.12
    )

    val ALL_REGIONS: List<GermanAvalancheRegion> = listOf(
        DE_BY_11,
        DE_BY_12,
        DE_BY_20,
        DE_BY_30,
        DE_BY_41,
        DE_BY_42,
        DE_BY_43,
        DE_BY_51,
        DE_BY_52,
        DE_BY_60
    )

    val REGIONS_BY_CODE: Map<String, GermanAvalancheRegion> =
        ALL_REGIONS.associateBy { it.code }

    private data class RegionAnchor(
        val region: GermanAvalancheRegion,
        val latitude: Double,
        val longitude: Double
    )

    private val REGION_ANCHORS: List<RegionAnchor> = listOf(
        // DE-BY-11 Allgäuer Voralpen
        RegionAnchor(DE_BY_11, 47.493, 10.073), // Hochgrat / Hörmoos
        RegionAnchor(DE_BY_11, 47.460, 10.105), // Balderschwang
        RegionAnchor(DE_BY_11, 47.444, 10.168), // Grasgehren / Riedberger Horn
        // DE-BY-12 Allgäuer Alpen Mitte
        RegionAnchor(DE_BY_12, 47.420, 10.350), // Nebelhorn
        RegionAnchor(DE_BY_12, 47.340, 10.220), // Fellhorn
        RegionAnchor(DE_BY_12, 47.515, 10.405), // Oberjoch / Bad Hindelang
        RegionAnchor(DE_BY_12, 47.429, 10.412), // Schwarzenberg
        // DE-BY-20 Ammergauer Alpen Nord
        RegionAnchor(DE_BY_20, 47.560, 10.780), // Tegelberg
        RegionAnchor(DE_BY_20, 47.596, 10.994), // Pürschling
        // DE-BY-30 Werdenfelser Alpen
        RegionAnchor(DE_BY_30, 47.421, 10.985), // Zugspitze / Zugspitzplatt
        RegionAnchor(DE_BY_30, 47.456, 11.064), // Garmisch-Classic / Osterfelder
        RegionAnchor(DE_BY_30, 47.431, 11.289), // Karwendel / Mittenwald
        // DE-BY-41 Bayrische Voralpen West
        RegionAnchor(DE_BY_41, 47.660, 11.520), // Brauneck / Lenggries
        RegionAnchor(DE_BY_41, 47.607, 11.312), // Herzogstand
        // DE-BY-42 Bayrische Voralpen Mitte
        RegionAnchor(DE_BY_42, 47.667, 11.886), // Spitzingsee / Brecherspitz
        RegionAnchor(DE_BY_42, 47.652, 11.632), // Lenggrieser Hütte
        // DE-BY-43 Bayrische Voralpen Ost
        RegionAnchor(DE_BY_43, 47.700, 12.020), // Wendelstein
        RegionAnchor(DE_BY_43, 47.667, 12.037), // Sudelfeld / Bayrischzell
        // DE-BY-51 Chiemgauer Alpen West
        RegionAnchor(DE_BY_51, 47.750, 12.350), // Kampenwand
        // DE-BY-52 Chiemgauer Alpen Ost
        RegionAnchor(DE_BY_52, 47.655, 12.567), // Winklmoosalm
        RegionAnchor(DE_BY_52, 47.669, 12.602), // Dürrnbachhorn
        RegionAnchor(DE_BY_52, 47.730, 12.680), // Rauschberg
        // DE-BY-60 Berchtesgadener Alpen
        RegionAnchor(DE_BY_60, 47.577, 13.020), // Jenner / Schneibsteinhaus
        RegionAnchor(DE_BY_60, 47.650, 12.810), // Reiteralpe
        RegionAnchor(DE_BY_60, 47.485, 12.975)  // Funtenseetauern / Kühroint
    )

    /**
     * Resolves the best supported LWD Bayern bulletin language for [appLanguageTag]
     * (`"de"` for German locales, `"en"` otherwise).
     */
    fun resolveLanguage(appLanguageTag: String): String {
        val primary = appLanguageTag
            .trim()
            .replace('_', '-')
            .substringBefore('-')
            .lowercase(Locale.ROOT)
        return if (primary in SUPPORTED_LANGUAGES) primary else "en"
    }

    /**
     * Official LWD Bayern `/bulletins/latest/DE-BY_{lang}_CAAMLv6.json` endpoint.
     */
    fun latestUrl(appLanguageTag: String = "en"): String {
        val lang = resolveLanguage(appLanguageTag)
        return "$LATEST_BASE_URL/${STATE_CODE}_${lang}_CAAMLv6.json"
    }

    /**
     * Unified EAWS daily archive fallback URL (`en`) for [dateIso] (`YYYY-MM-DD`).
     */
    fun eawsFallbackUrl(dateIso: String): String =
        "$EAWS_FALLBACK_BASE_URL/${dateIso.trim()}/${dateIso.trim()}-$STATE_CODE.json"

    /**
     * Looks up a Bavarian avalanche micro-region by exact code (e.g. `"DE-BY-30"`).
     */
    fun findByCode(regionCode: String?): GermanAvalancheRegion? {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        return REGIONS_BY_CODE[cleaned]
    }

    /**
     * Returns `true` when [regionCode] belongs to `DE-BY`.
     */
    fun isBavarianRegionCode(regionCode: String?): Boolean {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return false
        return cleaned == STATE_CODE || cleaned.startsWith("$STATE_CODE-")
    }

    /**
     * Resolves ([lat], [lon]) to the nearest Bavarian Alpine avalanche micro-region (`DE-BY-*`),
     * or returns `null` for Mittelgebirge and locations outside the Bavarian Alps.
     */
    fun resolveRegionForCoordinate(lat: Double?, lon: Double?): GermanAvalancheRegion? {
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) return null
        if (lat !in BY_MIN_LAT..BY_MAX_LAT || lon !in BY_MIN_LON..BY_MAX_LON) return null

        val nearest = REGION_ANCHORS
            .map { anchor ->
                anchor.region to GeoMath.haversineDistanceMeters(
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

    fun isInBavarianAvalancheArea(lat: Double?, lon: Double?): Boolean =
        resolveRegionForCoordinate(lat, lon) != null

    /**
     * Returns `[todayBerlinIso, yesterdayBerlinIso]` in `Europe/Berlin` (`YYYY-MM-DD`) for EAWS
     * daily archive fallback across evening/morning publication windows.
     */
    fun berlinDateStringsForFallback(nowEpochMs: Long): List<String> {
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(BERLIN_ZONE).toLocalDate()
        val yesterday = today.minusDays(1)
        return listOf(
            today.format(ISO_DATE_FORMATTER),
            yesterday.format(ISO_DATE_FORMATTER)
        )
    }

    /**
     * Returns `true` when a bulletin's `validUntilEpochMs` has passed, used to flag off-season
     * frozen `latest/` bulletins as stale/expired.
     */
    fun isBulletinExpired(validUntilEpochMs: Long?, nowEpochMs: Long): Boolean {
        if (validUntilEpochMs == null || validUntilEpochMs <= 0L) return false
        return nowEpochMs > validUntilEpochMs
    }
}
