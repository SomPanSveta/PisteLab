package app.pistelab.android.domain.switzerland

import app.pistelab.android.domain.engine.GeoMath
import java.util.Locale

/**
 * Official WSL/SLF Swiss EAWS avalanche micro-region metadata (`CH-*`) with centroid coordinates
 * and localized names. Pure Kotlin domain model with zero `android.*` dependencies.
 */
data class SwissAvalancheRegion(
    val code: String,
    val nameEn: String,
    val nameDe: String,
    val latitude: Double,
    val longitude: Double
)

/**
 * Pure-Kotlin catalog and coordinate resolver for WSL/SLF Swiss EAWS CAAMLv6 avalanche bulletins
 * (`https://aws.slf.ch/api/bulletin/caaml/{en,de,fr,it}/json`, covering all 133 `CH-*`
 * micro-regions).
 *
 * Strictly SI units (`m` distances) with zero `android.*` dependencies.
 */
object SwissAvalancheCatalog {

    const val STATE_PREFIX = "CH-"
    const val ATTRIBUTION = "WSL Institute for Snow and Avalanche Research SLF"
    const val PORTAL_URL = "https://www.slf.ch/en/avalanche-bulletin-and-snow-situation.html"
    const val CAAML_BASE_URL = "https://aws.slf.ch/api/bulletin/caaml"

    val SUPPORTED_LANGUAGES: Set<String> = setOf("en", "de", "fr", "it")

    // Outer Swiss Alps bounding envelope
    private const val CH_MIN_LAT = 45.80
    private const val CH_MAX_LAT = 47.82
    private const val CH_MIN_LON = 5.95
    private const val CH_MAX_LON = 10.55
    private const val MAX_ANCHOR_DISTANCE_METERS = 40_000.0

    val CH_4115 = SwissAvalancheRegion("CH-4115", "Martigny - Verbier", "Martigny - Verbier", 46.0961, 7.2286)
    val CH_1242 = SwissAvalancheRegion("CH-1242", "Grindelwald", "Grindelwald", 46.6242, 8.0414)
    val CH_1234 = SwissAvalancheRegion("CH-1234", "Lauterbrunnen", "Lauterbrunnen", 46.5590, 7.8930)
    val CH_5123 = SwissAvalancheRegion("CH-5123", "Davos", "Davos", 46.8027, 9.8360)
    val CH_5221 = SwissAvalancheRegion("CH-5221", "Domleschg - Lenzerheide", "Domleschg - Lenzerheide", 46.7276, 9.5572)
    val CH_7121 = SwissAvalancheRegion("CH-7121", "Samnaun", "Samnaun", 46.9436, 10.3600)
    val CH_1222 = SwissAvalancheRegion("CH-1222", "Gstaad", "Gstaad", 46.4728, 7.2869)
    val CH_4223 = SwissAvalancheRegion("CH-4223", "Saas Fee", "Saas-Fee", 46.1089, 7.9278)
    val CH_4214 = SwissAvalancheRegion("CH-4214", "Riederalp", "Riederalp", 46.3910, 8.0650)
    val CH_2223 = SwissAvalancheRegion("CH-2223", "Northern Urseren", "Nördliches Ursern", 46.6356, 8.5936)
    val CH_3221 = SwissAvalancheRegion("CH-3221", "Toggenburg", "Toggenburg", 47.2022, 9.3490)
    val CH_2122 = SwissAvalancheRegion("CH-2122", "Engelberg", "Engelberg", 46.8211, 8.4013)
    val CH_7114 = SwissAvalancheRegion("CH-7114", "St. Moritz", "St. Moritz", 46.4983, 9.8390)
    val CH_7111 = SwissAvalancheRegion("CH-7111", "Corvatsch", "Corvatsch", 46.4530, 9.8210)
    val CH_7112 = SwissAvalancheRegion("CH-7112", "Bernina", "Bernina", 46.4100, 9.9650)
    val CH_2132 = SwissAvalancheRegion("CH-2132", "Ybrig", "Ybrig", 47.0185, 8.7985)
    val CH_4221 = SwissAvalancheRegion("CH-4221", "Lower Visp valleys", "Untere Vispertäler", 46.1956, 7.8394)
    val CH_4211 = SwissAvalancheRegion("CH-4211", "Leukerbad - Lötschental", "Leukerbad - Lötschental", 46.4090, 7.7720)
    val CH_4222 = SwissAvalancheRegion("CH-4222", "Zermatt", "Zermatt", 46.0207, 7.7491)
    val CH_5124 = SwissAvalancheRegion("CH-5124", "Flims", "Flims", 46.8350, 9.2580)
    val CH_1226 = SwissAvalancheRegion("CH-1226", "Adelboden", "Adelboden", 46.4930, 7.5590)
    val CH_1224 = SwissAvalancheRegion("CH-1224", "Lenk", "Lenk", 46.4570, 7.4440)
    val CH_3223 = SwissAvalancheRegion("CH-3223", "Flumserberg", "Flumserberg", 47.0933, 9.2820)
    val CH_4121 = SwissAvalancheRegion("CH-4121", "Montana", "Montana", 46.3100, 7.4800)
    val CH_3224 = SwissAvalancheRegion("CH-3224", "Sarganserland", "Sarganserland", 46.9750, 9.4200)
    val CH_2123 = SwissAvalancheRegion("CH-2123", "Melchsee-Frutt", "Melchsee-Frutt", 46.7740, 8.2730)
    val CH_6114 = SwissAvalancheRegion("CH-6114", "Western Ticino", "Westliches Tessin", 46.3170, 8.4900)

    val ALL_REGIONS: List<SwissAvalancheRegion> = listOf(
        CH_4115,
        CH_1242,
        CH_1234,
        CH_5123,
        CH_5221,
        CH_7121,
        CH_1222,
        CH_4223,
        CH_4214,
        CH_2223,
        CH_3221,
        CH_2122,
        CH_7114,
        CH_7111,
        CH_7112,
        CH_2132,
        CH_4221,
        CH_4211,
        CH_4222,
        CH_5124,
        CH_1226,
        CH_1224,
        CH_3223,
        CH_4121,
        CH_3224,
        CH_2123,
        CH_6114
    )

    val REGIONS_BY_CODE: Map<String, SwissAvalancheRegion> =
        ALL_REGIONS.associateBy { it.code }

    /**
     * Resolves the best supported SLF bulletin language for [appLanguageTag]
     * (`"de"`, `"fr"`, `"it"`, or `"en"` fallback).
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
     * Official SLF CAAMLv6 JSON bulletin endpoint (`https://aws.slf.ch/api/bulletin/caaml/{lang}/json`).
     */
    fun caamlUrl(appLanguageTag: String = "en"): String {
        val lang = resolveLanguage(appLanguageTag)
        return "$CAAML_BASE_URL/$lang/json"
    }

    /**
     * Looks up a Swiss avalanche micro-region by exact code (e.g. `"CH-4222"`).
     */
    fun findByCode(regionCode: String?): SwissAvalancheRegion? {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        return REGIONS_BY_CODE[cleaned]
    }

    /**
     * Returns `true` when [regionCode] belongs to Switzerland (`CH-*`).
     */
    fun isSwissRegionCode(regionCode: String?): Boolean {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return false
        return cleaned.startsWith(STATE_PREFIX) && cleaned.length > STATE_PREFIX.length
    }

    /**
     * Resolves ([lat], [lon]) to the nearest Swiss Alpine avalanche micro-region (`CH-*`),
     * or returns `null` for locations outside the Swiss Alps.
     */
    fun resolveRegionForCoordinate(lat: Double?, lon: Double?): SwissAvalancheRegion? {
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) return null
        if (lat !in CH_MIN_LAT..CH_MAX_LAT || lon !in CH_MIN_LON..CH_MAX_LON) return null

        val nearest = ALL_REGIONS
            .map { region ->
                region to GeoMath.haversineDistanceMeters(
                    lat1 = lat,
                    lon1 = lon,
                    lat2 = region.latitude,
                    lon2 = region.longitude
                )
            }
            .minByOrNull { it.second }
            ?: return null

        return if (nearest.second <= MAX_ANCHOR_DISTANCE_METERS) nearest.first else null
    }

    fun isInSwissAvalancheArea(lat: Double?, lon: Double?): Boolean =
        resolveRegionForCoordinate(lat, lon) != null

    /**
     * Returns `true` when a bulletin's `validUntilEpochMs` has passed, used to flag off-season
     * or stale SLF bulletins.
     */
    fun isBulletinExpired(validUntilEpochMs: Long?, nowEpochMs: Long): Boolean {
        if (validUntilEpochMs == null || validUntilEpochMs <= 0L) return false
        return nowEpochMs > validUntilEpochMs
    }
}
