package app.pistelab.android.domain.italy

import app.pistelab.android.domain.engine.GeoMath
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Official Italian Alpine EAWS CAAMLv6 avalanche bulletin scopes covering 119 Alpine
 * micro-regions across Euregio (South Tyrol & Trentino), AINEVA (Piedmont, Valle d'Aosta,
 * Lombardy, Veneto, Friuli-Venezia Giulia), and Livigno (`IT-25-SO-LI`).
 *
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class ItalianAvalancheScope(
    val code: String,
    val providerName: String,
    val albinaLatestBaseUrl: String?,
    val supportedLanguages: Set<String>,
    val portalUrl: String,
    val centerLat: Double,
    val centerLon: Double,
    val fallbackScopeCode: String? = null
) {
    IT_32_BZ(
        code = "IT-32-BZ",
        providerName = "Euregio Avalanche Report (South Tyrol)",
        albinaLatestBaseUrl = "https://static.avalanche.report/bulletins/latest",
        supportedLanguages = setOf("en", "de", "it", "fr"),
        portalUrl = "https://avalanche.report/bulletin/latest",
        centerLat = 46.65,
        centerLon = 11.55
    ),
    IT_32_TN(
        code = "IT-32-TN",
        providerName = "Euregio Avalanche Report (Trentino)",
        albinaLatestBaseUrl = "https://static.avalanche.report/bulletins/latest",
        supportedLanguages = setOf("en", "de", "it", "fr"),
        portalUrl = "https://avalanche.report/bulletin/latest",
        centerLat = 46.22,
        centerLon = 11.15
    ),
    IT_21(
        code = "IT-21",
        providerName = "AINEVA – ARPA Piemonte",
        albinaLatestBaseUrl = "https://bollettini.aineva.it/albina_files/latest",
        supportedLanguages = setOf("en", "it", "de", "fr"),
        portalUrl = "https://bollettini.aineva.it/bulletin/latest",
        centerLat = 45.05,
        centerLon = 7.05
    ),
    IT_23(
        code = "IT-23",
        providerName = "AINEVA – Valle d'Aosta",
        albinaLatestBaseUrl = "https://bollettini.aineva.it/albina_files/latest",
        supportedLanguages = setOf("en", "it", "de", "fr"),
        portalUrl = "https://bollettini.aineva.it/bulletin/latest",
        centerLat = 45.78,
        centerLon = 7.35
    ),
    IT_25(
        code = "IT-25",
        providerName = "AINEVA – ARPA Lombardia",
        albinaLatestBaseUrl = "https://bollettini.aineva.it/albina_files/latest",
        supportedLanguages = setOf("en", "it", "de", "fr"),
        portalUrl = "https://bollettini.aineva.it/bulletin/latest",
        centerLat = 46.30,
        centerLon = 10.25
    ),
    IT_25_SO_LI(
        code = "IT-25-SO-LI",
        providerName = "Livigno Avalanche Bulletin (Alpsolut / EAWS)",
        albinaLatestBaseUrl = null,
        supportedLanguages = setOf("en", "it", "de"),
        portalUrl = "https://www.livigno.eu/en/avalanche-bulletin",
        centerLat = 46.5386,
        centerLon = 10.1357,
        fallbackScopeCode = "IT-25"
    ),
    IT_34(
        code = "IT-34",
        providerName = "AINEVA – ARPA Veneto",
        albinaLatestBaseUrl = "https://bollettini.aineva.it/albina_files/latest",
        supportedLanguages = setOf("en", "it", "de", "fr"),
        portalUrl = "https://bollettini.aineva.it/bulletin/latest",
        centerLat = 46.46,
        centerLon = 12.10
    ),
    IT_36(
        code = "IT-36",
        providerName = "AINEVA – Friuli-Venezia Giulia",
        albinaLatestBaseUrl = "https://bollettini.aineva.it/albina_files/latest",
        supportedLanguages = setOf("en", "it", "de", "fr"),
        portalUrl = "https://bollettini.aineva.it/bulletin/latest",
        centerLat = 46.46,
        centerLon = 13.25
    );

    /**
     * Resolves the best supported bulletin language for [appLanguageTag] (`"en"` fallback).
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
     * Primary ALBINA `/latest/{SCOPE}_{lang}_CAAMLv6.json` URL, or `null` for date-addressed
     * EAWS-only scopes like [IT_25_SO_LI].
     */
    fun latestUrl(appLanguageTag: String = "en"): String? {
        val base = albinaLatestBaseUrl?.trimEnd('/') ?: return null
        val lang = resolveLanguage(appLanguageTag)
        return "$base/${code}_${lang}_CAAMLv6.json"
    }

    /**
     * Unified EAWS daily archive URL (`https://static.avalanche.report/eaws_bulletins/{date}/{date}-{CODE}.json`).
     */
    fun eawsDateUrl(dateIso: String): String =
        "${ItalianAvalancheCatalog.EAWS_BULLETINS_BASE_URL}/${dateIso.trim()}/${dateIso.trim()}-$code.json"

    val fallbackScope: ItalianAvalancheScope?
        get() = fallbackScopeCode?.let { ItalianAvalancheCatalog.fromRegionCode(it) }

    companion object {
        fun fromRegionCode(regionCode: String?): ItalianAvalancheScope? =
            ItalianAvalancheCatalog.fromRegionCode(regionCode)

        fun resolveScopeForCoordinate(lat: Double?, lon: Double?): ItalianAvalancheScope? =
            ItalianAvalancheCatalog.resolveScopeForCoordinate(lat, lon)
    }
}

/**
 * Pure-Kotlin catalog and coordinate resolver for Italian Alpine EAWS CAAMLv6 avalanche
 * bulletins (Euregio `IT-32-BZ`/`IT-32-TN`, AINEVA `IT-21`/`IT-23`/`IT-25`/`IT-34`/`IT-36`,
 * and Livigno `IT-25-SO-LI`).
 *
 * Strictly SI units (`m` distances) with zero `android.*` dependencies.
 */
object ItalianAvalancheCatalog {

    const val EAWS_BULLETINS_BASE_URL = "https://static.avalanche.report/eaws_bulletins"

    private val ROME_ZONE: ZoneId = ZoneId.of("Europe/Rome")
    private val ISO_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    // Outer Italian Alps bounding envelope
    private const val IT_MIN_LAT = 44.10
    private const val IT_MAX_LAT = 47.10
    private const val IT_MIN_LON = 6.60
    private const val IT_MAX_LON = 13.75
    private const val MAX_ANCHOR_DISTANCE_METERS = 55_000.0
    private const val LIVIGNO_EXCLUSIVE_RADIUS_METERS = 12_000.0

    /**
     * Human-readable fallback display names for AINEVA micro-region IDs whose CAAMLv6 feed
     * returns the raw `regionID` string in place of a localized name.
     */
    val FALLBACK_REGION_NAMES: Map<String, String> = mapOf(
        "IT-21-TO-05" to "Val di Susa – Alta Valle di Lanzo",
        "IT-25-CO-01" to "Prealpi Lariane (Como)",
        "IT-25-PV-01" to "Appennino Pavese",
        "IT-25-SO-04" to "Valtellina – Retiche Orientali",
        "IT-25-SO-LI" to "Livigno"
    )

    private data class ScopeAnchor(
        val scope: ItalianAvalancheScope,
        val latitude: Double,
        val longitude: Double
    )

    private val SCOPE_ANCHORS: List<ScopeAnchor> = listOf(
        // IT-32-BZ South Tyrol (Südtirol)
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.7391, 11.9577), // Kronplatz
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.6971, 12.3562), // 3 Zinnen Dolomites
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.5201, 10.5908), // Sulden am Ortler
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.6796, 11.2661), // Meran 2000
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.8648, 11.3085), // Ratschings-Jaufen
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.5527, 11.7435), // Val Gardena
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.5631, 11.8975), // Alta Badia
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.7729, 10.7878), // Schnalstal Glacier
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.9550, 11.9450), // Skiworld Ahrntal
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.7800, 11.6550), // Rio Pusteria / Plose
        ScopeAnchor(ItalianAvalancheScope.IT_32_BZ, 46.7942, 10.4930), // Schöneben-Haideralm
        // IT-32-TN Trentino
        ScopeAnchor(ItalianAvalancheScope.IT_32_TN, 46.4420, 11.6852), // Val di Fassa
        ScopeAnchor(ItalianAvalancheScope.IT_32_TN, 46.3507, 11.5473), // Val di Fiemme
        ScopeAnchor(ItalianAvalancheScope.IT_32_TN, 46.2272, 11.7812), // San Martino di Castrozza
        ScopeAnchor(ItalianAvalancheScope.IT_32_TN, 46.2303, 10.8266), // Madonna di Campiglio
        ScopeAnchor(ItalianAvalancheScope.IT_32_TN, 46.1667, 11.0056), // Paganella
        ScopeAnchor(ItalianAvalancheScope.IT_32_TN, 46.3000, 10.7500), // Val di Sole / Folgarida
        // IT-34 Veneto Dolomites
        ScopeAnchor(ItalianAvalancheScope.IT_34, 46.5294, 12.2222), // Cortina d'Ampezzo
        ScopeAnchor(ItalianAvalancheScope.IT_34, 46.4718, 11.9167), // Arabba - Marmolada
        ScopeAnchor(ItalianAvalancheScope.IT_34, 46.3946, 12.0891), // Ski Civetta
        // IT-36 Friuli-Venezia Giulia
        ScopeAnchor(ItalianAvalancheScope.IT_36, 46.4926, 13.5750), // Tarvisio - Monte Lussari
        ScopeAnchor(ItalianAvalancheScope.IT_36, 46.5015, 12.9278), // Monte Zoncolan
        ScopeAnchor(ItalianAvalancheScope.IT_36, 46.3900, 13.4750), // Sella Nevea
        ScopeAnchor(ItalianAvalancheScope.IT_36, 46.1072, 12.5183), // Piancavallo
        // IT-25-SO-LI Livigno & IT-25 Lombardy
        ScopeAnchor(ItalianAvalancheScope.IT_25_SO_LI, 46.5386, 10.1357), // Livigno
        ScopeAnchor(ItalianAvalancheScope.IT_25, 46.4694, 10.3720), // Bormio
        ScopeAnchor(ItalianAvalancheScope.IT_25, 46.2581, 10.5808), // Ponte di Legno - Tonale
        ScopeAnchor(ItalianAvalancheScope.IT_25, 46.4440, 9.3580),  // Madesimo
        ScopeAnchor(ItalianAvalancheScope.IT_25, 46.1500, 10.0000), // Aprica / Orobie
        // IT-23 Valle d'Aosta
        ScopeAnchor(ItalianAvalancheScope.IT_23, 45.9344, 7.6311), // Breuil-Cervinia
        ScopeAnchor(ItalianAvalancheScope.IT_23, 45.7160, 6.9500), // La Thuile
        ScopeAnchor(ItalianAvalancheScope.IT_23, 45.6600, 7.3100), // Pila
        ScopeAnchor(ItalianAvalancheScope.IT_23, 45.7960, 6.9680), // Courmayeur
        ScopeAnchor(ItalianAvalancheScope.IT_23, 45.8300, 7.8200), // Monterosa / Gressoney
        // IT-21 Piedmont
        ScopeAnchor(ItalianAvalancheScope.IT_21, 44.9580, 6.8790), // Sestriere / Via Lattea
        ScopeAnchor(ItalianAvalancheScope.IT_21, 45.0780, 6.7020), // Bardonecchia
        ScopeAnchor(ItalianAvalancheScope.IT_21, 45.8540, 7.9370), // Alagna Valsesia
        ScopeAnchor(ItalianAvalancheScope.IT_21, 44.2050, 7.5780)  // Limone Piemonte
    )

    /**
     * Resolves an exact or prefixed Italian EAWS region code (e.g. `"IT-32-BZ-18-02"`,
     * `"IT-25-SO-LI"`, `"IT-23-AO-20"`, `"IT-34-BL-02"`) to its [ItalianAvalancheScope].
     */
    fun fromRegionCode(regionCode: String?): ItalianAvalancheScope? {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        if (!cleaned.startsWith("IT-")) return null
        // Match longest prefix first so IT-25-SO-LI wins over IT-25 and IT-32-BZ/TN match cleanly.
        return ItalianAvalancheScope.entries
            .sortedByDescending { it.code.length }
            .firstOrNull { scope ->
                cleaned == scope.code || cleaned.startsWith("${scope.code}-")
            }
    }

    /**
     * Returns `true` when [regionCode] belongs to an Italian EAWS avalanche region (`IT-*`).
     */
    fun isItalianRegionCode(regionCode: String?): Boolean {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return false
        return cleaned.startsWith("IT-") && cleaned.length > 3
    }

    /**
     * Returns a human-readable display name for [regionCode] when the CAAMLv6 feed omits the
     * localized region name or echoes the raw region code.
     */
    fun fallbackRegionName(regionCode: String?): String? {
        val cleaned = regionCode?.trim()?.uppercase(Locale.ROOT) ?: return null
        return FALLBACK_REGION_NAMES[cleaned]
    }

    /**
     * Resolves ([lat], [lon]) to the appropriate [ItalianAvalancheScope], or returns `null`
     * for locations outside the Italian Alps (carefully excluding Swiss and Austrian border
     * resorts such as Zermatt, St. Moritz, Sölden, Obergurgl, Ischgl, Nassfeld, and Lienz).
     */
    fun resolveScopeForCoordinate(lat: Double?, lon: Double?): ItalianAvalancheScope? {
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) return null
        if (lat !in IT_MIN_LAT..IT_MAX_LAT || lon !in IT_MIN_LON..IT_MAX_LON) return null
        if (isOutsideItalianAlpineBorder(lat, lon)) return null

        // Livigno is a compact municipality-specific EAWS scope inside Lombardy (IT-25)
        val livignoDist = GeoMath.haversineDistanceMeters(
            lat1 = lat,
            lon1 = lon,
            lat2 = ItalianAvalancheScope.IT_25_SO_LI.centerLat,
            lon2 = ItalianAvalancheScope.IT_25_SO_LI.centerLon
        )
        if (livignoDist <= LIVIGNO_EXCLUSIVE_RADIUS_METERS) {
            return ItalianAvalancheScope.IT_25_SO_LI
        }

        val nearest = SCOPE_ANCHORS
            .asSequence()
            .filter { it.scope != ItalianAvalancheScope.IT_25_SO_LI }
            .map { anchor ->
                anchor.scope to GeoMath.haversineDistanceMeters(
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

    fun isInItalianAvalancheArea(lat: Double?, lon: Double?): Boolean =
        resolveScopeForCoordinate(lat, lon) != null

    /**
     * Returns `true` when a bulletin's `validUntilEpochMs` has passed, used to flag off-season
     * or stale Italian avalanche bulletins.
     */
    fun isBulletinExpired(validUntilEpochMs: Long?, nowEpochMs: Long): Boolean {
        if (validUntilEpochMs == null || validUntilEpochMs <= 0L) return false
        return nowEpochMs > validUntilEpochMs
    }

    /**
     * Returns `[todayRomeIso, yesterdayRomeIso]` in `Europe/Rome` (`YYYY-MM-DD`) for date-addressed
     * EAWS endpoints (Livigno `IT-25-SO-LI` and archive fallbacks across morning publication windows).
     */
    fun cetDateStringsForFallback(nowEpochMs: Long): List<String> {
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(ROME_ZONE).toLocalDate()
        val yesterday = today.minusDays(1)
        return listOf(
            today.format(ISO_DATE_FORMATTER),
            yesterday.format(ISO_DATE_FORMATTER)
        )
    }

    /**
     * Coarse international Alpine crest guard so Swiss (Zermatt, Saas-Fee, Verbier, St. Moritz,
     * Corvatsch, Samnaun) and Austrian (Ischgl, Sölden, Obergurgl, Stubai, Hintertux, Lienz,
     * Nassfeld) border resorts are never misclassified as Italian.
     */
    internal fun isOutsideItalianAlpineBorder(lat: Double, lon: Double): Boolean {
        // Western Switzerland (Valais: Verbier, Zermatt, Saas-Fee) north of Pennine ridge
        if (lon in 6.90..8.35 && lat > 45.975) return true
        // Ticino / Engadin / Graubünden (St. Moritz, Corvatsch, Bernina, Davos, Samnaun)
        if (lon in 8.35..9.55 && lat > 46.46) return true
        if (lon in 9.55..9.98 && lat > 46.38) return true
        if (lon in 9.98..10.42 && lat > 46.66) return true
        // North Tyrol (Ischgl, Sölden, Obergurgl, Stubai) north of Ötztal/Stubai main ridge
        if (lon in 10.42..11.20 && lat > 46.83) return true
        if (lon in 11.20..11.55 && lat > 46.96) return true
        // Zillertal / Hohe Tauern / East Tyrol (Lienz)
        if (lon in 12.25..12.95 && lat > 46.74) return true
        // Carinthia (Nassfeld / Gailtal / Villach) north of Carnic Alps ridge
        if (lon in 12.95..13.75 && lat > 46.535) return true
        return false
    }
}
