package app.pistelab.android.domain.slovenia

import app.pistelab.android.domain.engine.GeoMath
import java.util.Locale

/**
 * Official EAWS (European Avalanche Warning Services) Slovenian micro-regions published by ARSO
 * (`static.si.lawinen-warnung.eu/bulletins/latest/SI_{lang}_CAAMLv6.json`).
 *
 * Non-monitored Slovenian sub-alpine ranges (e.g. Pohorje, Bela Krajina / Gače) resolve to `null`.
 *
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class SlovenianAvalancheRegion(
    val code: String,
    val displayName: String,
    val slovenianName: String,
    val centerLat: Double,
    val centerLon: Double,
    val maxRadiusKm: Double
) {
    WESTERN_KARAWANKS(
        code = "SI-1",
        displayName = "Western Karawanks",
        slovenianName = "Zahodne Karavanke",
        centerLat = 46.495,
        centerLon = 13.800,
        maxRadiusKm = 25.0
    ),
    CENTRAL_KARAWANKS(
        code = "SI-2",
        displayName = "Central Karawanks",
        slovenianName = "Osrednje Karavanke",
        centerLat = 46.435,
        centerLon = 14.230,
        maxRadiusKm = 25.0
    ),
    KAMNIK_ALPS(
        code = "SI-3",
        displayName = "Kamnik Alps",
        slovenianName = "Kamniške Alpe",
        centerLat = 46.320,
        centerLon = 14.580,
        maxRadiusKm = 25.0
    ),
    SAVINJA_ALPS_CARINTHIA(
        code = "SI-4",
        displayName = "Savinja Alps and Carinthia",
        slovenianName = "Savinjske Alpe in Koroška",
        centerLat = 46.440,
        centerLon = 15.050,
        maxRadiusKm = 28.0
    ),
    WESTERN_JULIAN_ALPS(
        code = "SI-6",
        displayName = "Western Julian Alps",
        slovenianName = "Zahodne Julijske Alpe",
        centerLat = 46.360,
        centerLon = 13.520,
        maxRadiusKm = 25.0
    ),
    CENTRAL_JULIAN_ALPS(
        code = "SI-7",
        displayName = "Central Julian Alps",
        slovenianName = "Osrednje Julijske Alpe",
        centerLat = 46.385,
        centerLon = 13.835,
        maxRadiusKm = 20.0
    ),
    EASTERN_JULIAN_ALPS(
        code = "SI-8",
        displayName = "Eastern Julian Alps",
        slovenianName = "Vzhodne Julijske Alpe",
        centerLat = 46.355,
        centerLon = 14.030,
        maxRadiusKm = 20.0
    ),
    SOUTHERN_JULIAN_ALPS(
        code = "SI-10",
        displayName = "Southern Julian Alps",
        slovenianName = "Južne Julijske Alpe",
        centerLat = 46.220,
        centerLon = 13.980,
        maxRadiusKm = 30.0
    );

    companion object {
        fun fromCode(rawCode: String?): SlovenianAvalancheRegion? =
            SlovenianAvalancheCatalog.fromCode(rawCode)

        fun resolveRegion(latitude: Double, longitude: Double): SlovenianAvalancheRegion? =
            SlovenianAvalancheCatalog.resolveRegion(latitude, longitude)
    }
}

/**
 * Pure-Kotlin catalog and coordinate resolver for official ARSO / EAWS Slovenia avalanche
 * micro-regions (`SI-1`, `SI-2`, `SI-3`, `SI-4`, `SI-6`, `SI-7`, `SI-8`, `SI-10`).
 *
 * Strictly SI units (`m` distances) with zero `android.*` dependencies.
 */
object SlovenianAvalancheCatalog {

    const val CAAML_EN_URL = "https://static.si.lawinen-warnung.eu/bulletins/latest/SI_en_CAAMLv6.json"
    const val CAAML_SL_URL = "https://static.si.lawinen-warnung.eu/bulletins/latest/SI_sl_CAAMLv6.json"
    const val PORTAL_URL = "https://vreme.arso.gov.si/napoved/snezne-razmere"
    const val ATTRIBUTION = "ARSO / EAWS Slovenia (lawinen-warnung.eu)"

    fun resolveLanguage(appLanguageTag: String?): String {
        val cleaned = appLanguageTag?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return if (cleaned == "sl" || cleaned.startsWith("sl-") || cleaned.startsWith("sl_")) {
            "sl"
        } else {
            "en"
        }
    }

    fun latestUrl(appLanguageTag: String? = null): String =
        if (resolveLanguage(appLanguageTag) == "sl") CAAML_SL_URL else CAAML_EN_URL

    fun fromCode(rawCode: String?): SlovenianAvalancheRegion? {
        val cleaned = rawCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        if (cleaned.isEmpty()) return null
        return SlovenianAvalancheRegion.entries.firstOrNull { it.code == cleaned }
    }

    /**
     * Resolves the nearest official ARSO / EAWS Slovenia avalanche micro-region within its
     * configured radius using [GeoMath.haversineDistanceMeters], or returns `null` when outside
     * monitored Alpine ranges (e.g. Pohorje, Bela Krajina).
     */
    fun resolveRegion(latitude: Double, longitude: Double): SlovenianAvalancheRegion? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        return SlovenianAvalancheRegion.entries
            .map { region ->
                region to GeoMath.haversineDistanceMeters(
                    lat1 = latitude,
                    lon1 = longitude,
                    lat2 = region.centerLat,
                    lon2 = region.centerLon
                )
            }
            .filter { (region, distMeters) -> distMeters <= region.maxRadiusKm * 1_000.0 }
            .minByOrNull { it.second }
            ?.first
    }

    fun resolveRegionOrNull(latitude: Double?, longitude: Double?): SlovenianAvalancheRegion? {
        if (latitude == null || longitude == null) return null
        return resolveRegion(latitude, longitude)
    }
}
