package app.pistelab.android.domain.poland

import app.pistelab.android.domain.engine.GeoMath
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Official EAWS (European Avalanche Warning Services) Polish avalanche bulletin regions published
 * by TOPR (`PL-12` Tatry) and GOPR (`PL-01` Karkonosze, `PL-02` Babia Góra, `PL-03` Bieszczady).
 *
 * Non-monitored Polish mountain ranges (e.g. Beskid Śląski, Beskid Sądecki, Góry Orlickie,
 * Góry Izerskie) resolve to `null`.
 *
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class PolishAvalancheRegion(
    val code: String,
    val displayName: String,
    val isTopr: Boolean,
    val portalUrl: String,
    val centerLat: Double,
    val centerLon: Double,
    val maxRadiusKm: Double
) {
    TATRY(
        code = "PL-12",
        displayName = "Tatry (TOPR)",
        isTopr = true,
        portalUrl = "https://lawiny.topr.pl/",
        centerLat = 49.2323,
        centerLon = 19.9817,
        maxRadiusKm = 45.0
    ),
    KARKONOSZE(
        code = "PL-01",
        displayName = "Karkonosze (GOPR)",
        isTopr = false,
        portalUrl = "https://lawiny.gopr.pl/",
        centerLat = 50.76,
        centerLon = 15.65,
        maxRadiusKm = 45.0
    ),
    BABIA_GORA(
        code = "PL-02",
        displayName = "Babia Góra (GOPR)",
        isTopr = false,
        portalUrl = "https://lawiny.gopr.pl/",
        centerLat = 49.573,
        centerLon = 19.529,
        maxRadiusKm = 35.0
    ),
    BIESZCZADY(
        code = "PL-03",
        displayName = "Bieszczady (GOPR)",
        isTopr = false,
        portalUrl = "https://lawiny.gopr.pl/",
        centerLat = 49.15,
        centerLon = 22.55,
        maxRadiusKm = 50.0
    );

    /**
     * EAWS CAAMLv6 JSON file suffix for this region (`PL-12` for TOPR, `PL` for GOPR).
     */
    val eawsFileSuffix: String
        get() = if (isTopr) "PL-12" else "PL"

    fun eawsBulletinUrl(dateIso: String, baseUrl: String = PolishAvalancheCatalog.EAWS_BULLETINS_BASE_URL): String {
        val normalizedBase = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val d = dateIso.trim()
        return "$normalizedBase$d/$d-$eawsFileSuffix.json"
    }

    fun eawsRawUrl(dateIso: String, baseUrl: String = PolishAvalancheCatalog.EAWS_BULLETINS_BASE_URL): String? {
        if (isTopr) return null
        val normalizedBase = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val d = dateIso.trim()
        return "$normalizedBase$d/$d-PL.raw.json"
    }

    companion object {
        fun fromCode(rawCode: String?): PolishAvalancheRegion? =
            PolishAvalancheCatalog.fromCode(rawCode)

        fun resolveRegion(latitude: Double, longitude: Double): PolishAvalancheRegion? =
            PolishAvalancheCatalog.resolveRegion(latitude, longitude)
    }
}

/**
 * Pure-Kotlin catalog and coordinate resolver for official Polish TOPR & GOPR EAWS avalanche
 * bulletin regions (`PL-12`, `PL-01`, `PL-02`, `PL-03`).
 *
 * Strictly SI units (`m` distances) with zero `android.*` dependencies.
 */
object PolishAvalancheCatalog {

    const val EAWS_BULLETINS_BASE_URL = "https://static.avalanche.report/eaws_bulletins/"

    private val WARSAW_ZONE: ZoneId = ZoneId.of("Europe/Warsaw")
    private val ISO_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun fromCode(rawCode: String?): PolishAvalancheRegion? {
        val cleaned = rawCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        if (cleaned.isEmpty()) return null
        return PolishAvalancheRegion.entries.firstOrNull { it.code == cleaned }
    }

    /**
     * Resolves the nearest official Polish EAWS avalanche region within its configured radius
     * using [GeoMath.haversineDistanceMeters], or returns `null` when outside all monitored ranges.
     */
    fun resolveRegion(latitude: Double, longitude: Double): PolishAvalancheRegion? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        return PolishAvalancheRegion.entries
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

    fun resolveRegionOrNull(latitude: Double?, longitude: Double?): PolishAvalancheRegion? {
        if (latitude == null || longitude == null) return null
        return resolveRegion(latitude, longitude)
    }

    /**
     * Returns `[todayWarsawIso, yesterdayWarsawIso]` in `Europe/Warsaw` (`YYYY-MM-DD`) for
     * automatic rollover fallback before morning bulletin publication.
     */
    fun cetDateStringsForFallback(nowEpochMs: Long): List<String> {
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(WARSAW_ZONE).toLocalDate()
        val yesterday = today.minusDays(1)
        return listOf(
            today.format(ISO_DATE_FORMATTER),
            yesterday.format(ISO_DATE_FORMATTER)
        )
    }
}
