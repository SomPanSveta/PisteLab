package app.pistelab.android.domain.engine

import java.util.Locale

/**
 * Pure-Kotlin offline-first mountain rescue & emergency number resolver implementing
 * `docs/I18N_SPEC.md` Section 6 and `docs/SEGMENTATION_ENGINE.md` Section 10.
 *
 * Contains zero `android.*` dependencies so it operates reliably offline in alpine terrain and
 * runs deterministically in local JUnit 5 tests.
 */
object EmergencyResolver {

    data class EmergencyContactInfo(
        val countryIsoCode: String,
        val primaryNumber: String,
        val serviceName: String,
        val secondaryNumber: String
    )

    private data class GeoVertex(val lat: Double, val lon: Double)

    private data class CountryPolygon(
        val isoCode: String,
        val minLat: Double,
        val maxLat: Double,
        val minLon: Double,
        val maxLon: Double,
        val vertices: List<GeoVertex>
    ) {
        companion object {
            fun of(isoCode: String, vararg coords: Pair<Double, Double>): CountryPolygon {
                val pts = coords.map { GeoVertex(it.first, it.second) }
                return CountryPolygon(
                    isoCode = isoCode,
                    minLat = pts.minOf { it.lat },
                    maxLat = pts.maxOf { it.lat },
                    minLon = pts.minOf { it.lon },
                    maxLon = pts.maxOf { it.lon },
                    vertices = pts
                )
            }
        }
    }

    private val CONTACTS_BY_ISO: Map<String, EmergencyContactInfo> = mapOf(
        "SK" to EmergencyContactInfo("SK", "18300", "Horská záchranná služba", "112"),
        "CZ" to EmergencyContactInfo("CZ", "1210", "Horská služba ČR", "112"),
        "AT" to EmergencyContactInfo("AT", "140", "Bergrettung", "112"),
        "IT" to EmergencyContactInfo("IT", "118", "Soccorso Alpino", "112"),
        "CH" to EmergencyContactInfo("CH", "1414", "Rega", "112"),
        "PL" to EmergencyContactInfo("PL", "985", "TOPR / GOPR", "112"),
        "FR" to EmergencyContactInfo("FR", "112", "PGHM / Secours en montagne", "15"),
        "DE" to EmergencyContactInfo("DE", "112", "Bergwacht", "112"),
        "SI" to EmergencyContactInfo("SI", "112", "GRZS", "112"),
        "HR" to EmergencyContactInfo("HR", "112", "HGSS", "112"),
        "NO" to EmergencyContactInfo("NO", "112", "Fjellredning / Emergency", "112"),
        "SE" to EmergencyContactInfo("SE", "112", "Fjällräddningen / Emergency", "112"),
        "FI" to EmergencyContactInfo("FI", "112", "Emergency", "112"),
        "US" to EmergencyContactInfo("US", "911", "Emergency / Ski Patrol Dispatch", "911"),
        "CA" to EmergencyContactInfo("CA", "911", "Emergency / Ski Patrol Dispatch", "911"),
        "JP" to EmergencyContactInfo("JP", "110", "Police / Mountain Rescue (警察)", "119"),
        "KR" to EmergencyContactInfo("KR", "119", "119 Rescue (119 구조대)", "112"),
        "CN" to EmergencyContactInfo("CN", "110", "Police / Rescue", "120"),
        "AU" to EmergencyContactInfo("AU", "000", "Triple Zero Emergency", "112"),
        "NZ" to EmergencyContactInfo("NZ", "111", "Emergency / LandSAR", "112"),
        "AR" to EmergencyContactInfo("AR", "911", "Emergencias / Rescate", "112"),
        "CL" to EmergencyContactInfo("CL", "131", "Emergencias / Rescate", "112")
    )

    val DEFAULT_CONTACT = EmergencyContactInfo(
        countryIsoCode = "DEFAULT",
        primaryNumber = "112",
        serviceName = "International Emergency",
        secondaryNumber = "112"
    )

    /**
     * Ordered priority polygons for Central Europe and the Alps so smaller/mountain-locked
     * countries (CH, AT, SK, CZ, SI) are evaluated with accurate ridge boundaries before larger
     * neighbors (IT, PL, FR, DE).
     */
    private val PRIORITY_EUROPEAN_POLYGONS: List<CountryPolygon> = listOf(
        // Switzerland (separates Zermatt CH from Cervinia IT, Chamonix FR, Engadin CH from Livigno IT & Ischgl AT)
        CountryPolygon.of(
            "CH",
            46.20 to 5.95,
            46.15 to 6.88,
            45.88 to 7.12,
            45.96 to 7.80,
            46.15 to 8.15,
            45.82 to 8.95,
            46.15 to 9.15,
            46.30 to 10.05,
            46.62 to 10.08,
            46.62 to 10.48,
            46.94 to 10.45,
            46.96 to 10.34,
            46.86 to 10.08,
            47.05 to 9.85,
            47.27 to 9.53,
            47.53 to 9.60,
            47.78 to 8.58,
            47.58 to 7.58,
            47.45 to 6.95,
            46.50 to 6.05
        ),
        // Austria (follows Alpine Main Ridge vs IT and Allgäu wedge south of Oberstdorf DE)
        CountryPolygon.of(
            "AT",
            47.53 to 9.60,
            47.27 to 9.53,
            47.05 to 9.85,
            46.86 to 10.08,
            46.86 to 10.48,
            46.90 to 11.10,
            47.00 to 11.50,
            47.02 to 12.15,
            46.74 to 12.35,
            46.60 to 13.00,
            46.53 to 13.72,
            46.48 to 14.80,
            46.68 to 16.00,
            47.00 to 16.50,
            48.02 to 17.12,
            48.62 to 16.95,
            48.75 to 15.90,
            48.55 to 14.30,
            48.77 to 13.80,
            48.55 to 13.45,
            47.82 to 12.95,
            47.70 to 12.15,
            47.42 to 11.25,
            47.57 to 10.60,
            47.48 to 10.45,
            47.30 to 10.28,
            47.34 to 10.15,
            47.46 to 10.05,
            47.53 to 9.75
        ),
        // Slovakia (follows High/Western Tatras ridge separating Jasná/Tatry SK from Zakopane PL)
        CountryPolygon.of(
            "SK",
            48.00 to 17.05,
            47.73 to 17.65,
            47.75 to 18.85,
            48.05 to 19.50,
            48.35 to 20.50,
            48.38 to 22.15,
            49.09 to 22.56,
            49.45 to 21.30,
            49.40 to 20.45,
            49.26 to 20.16,
            49.225 to 19.98,
            49.24 to 19.70,
            49.53 to 19.45,
            49.52 to 18.85,
            49.35 to 18.35,
            49.00 to 17.95,
            48.80 to 17.15,
            48.38 to 16.94
        ),
        // Czechia (follows Krkonoše ridge separating Špindlerův Mlýn CZ from Karpacz / Szklarska Poręba PL)
        CountryPolygon.of(
            "CZ",
            50.25 to 12.10,
            49.55 to 12.60,
            48.95 to 13.45,
            48.55 to 14.30,
            48.75 to 15.90,
            48.62 to 16.95,
            49.00 to 17.95,
            49.35 to 18.35,
            49.52 to 18.85,
            49.95 to 18.35,
            50.28 to 17.65,
            50.42 to 17.00,
            50.45 to 16.35,
            50.65 to 16.05,
            50.740 to 15.74,
            50.765 to 15.62,
            50.785 to 15.40,
            50.92 to 15.25,
            51.03 to 14.45,
            50.75 to 13.80
        ),
        // Slovenia
        CountryPolygon.of(
            "SI",
            46.53 to 13.72,
            45.88 to 13.60,
            45.45 to 13.72,
            45.48 to 15.25,
            46.50 to 16.55,
            46.68 to 16.00,
            46.48 to 14.80
        ),
        // Croatia (evaluated after SI; covers Sljeme, Platak, Bjelolasica, Gorski Kotar, Dalmatia)
        CountryPolygon.of(
            "HR",
            45.45 to 13.50,
            44.80 to 13.85,
            43.50 to 15.80,
            42.40 to 18.55,
            42.65 to 18.55,
            43.55 to 17.15,
            44.20 to 16.45,
            45.20 to 15.95,
            45.10 to 19.45,
            45.90 to 18.95,
            46.55 to 16.55,
            45.48 to 15.25
        ),
        // Poland (evaluated after CZ and SK so Tatra & Krkonoše ridges are respected)
        CountryPolygon.of(
            "PL",
            49.00 to 22.85,
            51.50 to 23.95,
            54.45 to 23.50,
            54.85 to 18.20,
            53.90 to 14.15,
            50.85 to 14.80,
            50.65 to 15.35,
            49.15 to 18.80,
            49.15 to 21.50
        ),
        // Italy (evaluated after CH, AT, SI; respects Graian Alps ridge east of Val d'Isère / Tignes FR)
        CountryPolygon.of(
            "IT",
            45.83 to 6.86,
            45.68 to 6.88,
            45.45 to 7.12,
            45.25 to 6.93,
            44.93 to 6.72,
            44.05 to 7.50,
            43.78 to 7.52,
            37.90 to 12.40,
            36.60 to 15.10,
            40.10 to 18.55,
            45.65 to 13.85,
            46.60 to 13.75,
            47.08 to 12.20,
            47.05 to 10.45,
            46.55 to 10.05,
            45.95 to 7.75
        ),
        // France (evaluated after CH and IT; covers French Alps including Val d'Isère, Chamonix, Pyrenees)
        CountryPolygon.of(
            "FR",
            42.35 to -1.80,
            42.42 to 3.18,
            43.78 to 7.52,
            44.05 to 7.50,
            44.93 to 6.72,
            45.25 to 6.93,
            45.45 to 7.12,
            45.68 to 6.88,
            45.83 to 6.86,
            46.05 to 7.05,
            47.60 to 7.60,
            49.00 to 8.25,
            51.10 to 2.55,
            48.40 to -4.80
        ),
        // Germany (evaluated after AT, CH, CZ, PL, FR)
        CountryPolygon.of(
            "DE",
            47.27 to 7.55,
            47.40 to 13.10,
            48.60 to 13.85,
            51.05 to 15.05,
            54.92 to 14.20,
            55.08 to 8.30,
            51.00 to 5.85
        )
    )

    fun resolveByIsoCountryCode(isoCountryCode: String?): EmergencyContactInfo {
        val normalized = isoCountryCode?.trim()?.uppercase(Locale.ROOT)
        if (normalized.isNullOrEmpty()) return DEFAULT_CONTACT
        return CONTACTS_BY_ISO[normalized] ?: DEFAULT_CONTACT
    }

    /**
     * Resolves emergency rescue numbers primarily from offline GPS coordinates, with optional
     * [confirmedIsoCountryCode] when an asynchronous online `Geocoder` check is available.
     */
    fun resolve(
        latitude: Double?,
        longitude: Double?,
        confirmedIsoCountryCode: String? = null
    ): EmergencyContactInfo {
        if (!confirmedIsoCountryCode.isNullOrBlank()) {
            val byConfirmed = CONTACTS_BY_ISO[confirmedIsoCountryCode.trim().uppercase(Locale.ROOT)]
            if (byConfirmed != null) return byConfirmed
        }

        if (latitude == null || longitude == null ||
            !latitude.isFinite() || !longitude.isFinite()
        ) {
            return DEFAULT_CONTACT
        }

        val detectedIso = resolveCountryIsoOffline(latitude, longitude)
        return resolveByIsoCountryCode(detectedIso)
    }

    fun resolveCountryIsoOffline(latitude: Double, longitude: Double): String {
        // 1. Central Europe & Alpine polygons
        for (poly in PRIORITY_EUROPEAN_POLYGONS) {
            if (latitude in poly.minLat..poly.maxLat &&
                longitude in poly.minLon..poly.maxLon &&
                isPointInPolygon(latitude, longitude, poly.vertices)
            ) {
                return poly.isoCode
            }
        }

        // 2. Scandinavia (NO, SE, FI)
        if (latitude in 55.3..71.3 && longitude in 4.5..31.6) {
            return when {
                longitude >= 20.5 && latitude in 59.8..70.1 -> "FI"
                longitude >= 11.1 && latitude < 68.5 -> "SE"
                else -> "NO"
            }
        }

        // 3. North America (US & CA)
        if (latitude in 24.4..49.0 && longitude in -125.0..-66.9) {
            // Southern Ontario peninsula (Toronto / Blue Mountain)
            if (latitude in 42.9..46.0 && longitude in -82.5..-74.4 &&
                !(latitude < 43.3 && longitude > -79.1)
            ) {
                return "CA"
            }
            return "US"
        }
        // Alaska
        if (latitude in 54.5..71.5 && longitude in -168.0..-130.0) {
            if (longitude <= -141.0 || latitude < 59.5) return "US"
        }
        // Canada
        if (latitude in 45.0..83.5 && longitude in -141.0..-52.0) {
            return "CA"
        }

        // 4. East Asia (Japan, South Korea, China)
        val inJapanMain = latitude in 30.0..41.6 && longitude in 130.0..142.5
        val inJapanHokkaido = latitude in 41.3..45.7 && longitude in 139.2..146.2
        if (inJapanMain || inJapanHokkaido) {
            return "JP"
        }
        if (latitude in 33.1..38.6 && longitude in 125.8..129.8) {
            return "KR"
        }
        if (latitude in 18.0..53.6 && longitude in 73.5..135.0) {
            return "CN"
        }

        // 5. Oceania (Australia & New Zealand)
        if (latitude in -44.0..-10.5 && longitude in 112.5..154.0) {
            return "AU"
        }
        if (latitude in -47.5..-34.0 && longitude in 166.0..179.0) {
            return "NZ"
        }

        // 6. South American Andes (Chile & Argentina)
        if (latitude in -56.0..-21.5 && longitude in -76.0..-53.5) {
            val andesDividerLon = if (latitude > -36.0) -70.0 else -71.5
            return if (longitude < andesDividerLon) "CL" else "AR"
        }

        return "DEFAULT"
    }

    private fun isPointInPolygon(
        lat: Double,
        lon: Double,
        vertices: List<GeoVertex>
    ): Boolean {
        var inside = false
        var j = vertices.lastIndex
        for (i in vertices.indices) {
            val vi = vertices[i]
            val vj = vertices[j]
            val intersects = ((vi.lon > lon) != (vj.lon > lon)) &&
                (lat < (vj.lat - vi.lat) * (lon - vi.lon) / (vj.lon - vi.lon) + vi.lat)
            if (intersects) {
                inside = !inside
            }
            j = i
        }
        return inside
    }
}
