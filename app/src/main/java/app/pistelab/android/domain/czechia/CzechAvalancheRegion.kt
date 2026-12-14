package app.pistelab.android.domain.czechia

import app.pistelab.android.domain.engine.GeoMath
import java.util.Locale

/**
 * Official EAWS (European Avalanche Warning Services) Czechia avalanche bulletin regions published
 * by Horská služba ČR (`CZ-04` Krkonoše, `CZ-06` Jeseníky / Králický Sněžník, `CZ-07` Beskydy).
 *
 * Non-avalanche Czech mountain ranges (Krušné hory, Šumava, Jizerské hory, Orlické hory) do NOT
 * have EAWS avalanche bulletins and resolve to `null`.
 *
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class CzechAvalancheRegion(
    val code: String,
    val centerLat: Double,
    val centerLon: Double,
    val maxRadiusMeters: Double
) {
    CZ_04("CZ-04", 50.736, 15.698, 35_000.0), // Krkonoše
    CZ_06("CZ-06", 50.083, 17.230, 45_000.0), // Jeseníky / Králický Sněžník
    CZ_07("CZ-07", 49.546, 18.448, 35_000.0); // Beskydy

    companion object {
        fun fromCode(rawCode: String?): CzechAvalancheRegion? {
            val cleaned = rawCode?.trim()?.uppercase(Locale.ROOT) ?: return null
            if (cleaned.isEmpty()) return null
            return entries.firstOrNull { it.code == cleaned }
        }

        internal fun fromHsCzRawIdentifiers(
            regionId: String?,
            regionAbbr: String?
        ): CzechAvalancheRegion? {
            val idNorm = regionId?.trim()?.uppercase(Locale.ROOT)
            if (!idNorm.isNullOrEmpty()) {
                fromCode(idNorm)?.let { return it }
                fromCode("CZ-$idNorm")?.let { return it }
            }
            return when (regionAbbr?.trim()?.uppercase(Locale.ROOT)) {
                "MR-CZ-GI" -> CZ_04
                "MR-CZ-JE" -> CZ_06
                "MR-CZ-BE" -> CZ_07
                else -> null
            }
        }

        /**
         * Resolves the official Czech EAWS avalanche region for [lat]/[lon] if inside one of the
         * three monitored Czech avalanche ranges, or returns `null` for non-avalanche ranges
         * (Krušné hory, Šumava, Jizerské hory, Orlické hory) and outside Czechia.
         */
        fun resolveForCoordinate(lat: Double?, lon: Double?): CzechAvalancheRegion? {
            if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) {
                return null
            }
            return entries
                .map { region ->
                    region to GeoMath.haversineDistanceMeters(
                        lat1 = lat,
                        lon1 = lon,
                        lat2 = region.centerLat,
                        lon2 = region.centerLon
                    )
                }
                .filter { (region, dist) -> dist <= region.maxRadiusMeters }
                .minByOrNull { it.second }
                ?.first
        }
    }
}
