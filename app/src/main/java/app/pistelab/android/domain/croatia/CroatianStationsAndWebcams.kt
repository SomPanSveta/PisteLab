package app.pistelab.android.domain.croatia

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import java.text.Normalizer
import java.util.Locale

/**
 * Pure-Kotlin registry of 15 verified DHMZ mountain, highland, and ski-area weather stations
 * (`vrijeme.hr`, zero-auth public XML Open Data) and 16 binary-verified live HTTPS JPEG webcams
 * across Croatian ski resorts and mountain regions.
 *
 * Strictly SI units (`m` elevations/distances) with zero `android.*` dependencies.
 */
object CroatianStationsAndWebcams {

    private const val HR_MIN_LAT = 43.80
    private const val HR_MAX_LAT = 46.55
    private const val HR_MIN_LON = 13.50
    private const val HR_MAX_LON = 16.95
    private const val MAX_STATION_PROXIMITY_METERS = 80_000.0

    const val DHMZ_ATTRIBUTION = "DHMZ (vrijeme.hr)"
    private const val WHATSUPCAMS_BASE = "https://cdn.whatsupcams.com/snapshot/"
    private const val PLATAK_CAM_BASE = "https://one1.space/covers/"
    private const val PLATAK_WEBCAM_PAGE = "https://platak.hr/web-kamere/"
    private const val WHATSUPCAMS_HR_PAGE = "https://www.whatsupcams.com/en/webcams/croatia/"

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    // -------------------------------------------------------------------------
    // Official DHMZ Mountain, Highland & Ski-Area Stations (15 verified)
    // -------------------------------------------------------------------------

    val STATION_ZAVIZAN = CroatianWeatherStation(
        id = "hr_dhmz_zavizan",
        dhmzName = "Zavižan",
        name = "Zavižan",
        latitude = 44.815,
        longitude = 14.975,
        elevationMeters = 1594,
        mountainRange = "Northern Velebit"
    )

    val STATION_RC_PUNTIJARKA = CroatianWeatherStation(
        id = "hr_dhmz_rc_puntijarka",
        dhmzName = "RC Puntijarka",
        name = "RC Puntijarka (Medvednica)",
        latitude = 45.908,
        longitude = 15.968,
        elevationMeters = 988,
        mountainRange = "Medvednica"
    )

    val STATION_PARG_CABAR = CroatianWeatherStation(
        id = "hr_dhmz_parg_cabar",
        dhmzName = "Parg-Čabar",
        name = "Parg-Čabar",
        latitude = 45.594,
        longitude = 14.631,
        elevationMeters = 863,
        mountainRange = "Gorski Kotar"
    )

    val STATION_CRNI_LUG_RISNJAK = CroatianWeatherStation(
        id = "hr_dhmz_crni_lug_risnjak",
        dhmzName = "Crni Lug - NP Risnjak",
        name = "Crni Lug – NP Risnjak",
        latitude = 45.421,
        longitude = 14.692,
        elevationMeters = 720,
        mountainRange = "Gorski Kotar / Risnjak"
    )

    val STATION_NP_PLITVICKA_JEZERA = CroatianWeatherStation(
        id = "hr_dhmz_np_plitvicka_jezera",
        dhmzName = "NP Plitvička jezera",
        name = "NP Plitvička jezera",
        latitude = 44.881,
        longitude = 15.620,
        elevationMeters = 579,
        mountainRange = "Plitvice / Lika"
    )

    val STATION_GOSPIC = CroatianWeatherStation(
        id = "hr_dhmz_gospic",
        dhmzName = "Gospić",
        name = "Gospić",
        latitude = 44.551,
        longitude = 15.373,
        elevationMeters = 564,
        mountainRange = "Lika / Velebit"
    )

    val STATION_OTOCAC = CroatianWeatherStation(
        id = "hr_dhmz_otocac",
        dhmzName = "Otočac",
        name = "Otočac",
        latitude = 44.868,
        longitude = 15.227,
        elevationMeters = 459,
        mountainRange = "Lika / Gacka"
    )

    val STATION_OGULIN = CroatianWeatherStation(
        id = "hr_dhmz_ogulin",
        dhmzName = "Ogulin",
        name = "Ogulin",
        latitude = 45.263,
        longitude = 15.222,
        elevationMeters = 328,
        mountainRange = "Ogulin / Velika Kapela"
    )

    val STATION_PLASKI = CroatianWeatherStation(
        id = "hr_dhmz_plaski",
        dhmzName = "Plaški",
        name = "Plaški",
        latitude = 45.079,
        longitude = 15.358,
        elevationMeters = 380,
        mountainRange = "Lika / Mala Kapela"
    )

    val STATION_BOSILJEVO = CroatianWeatherStation(
        id = "hr_dhmz_bosiljevo",
        dhmzName = "Bosiljevo",
        name = "Bosiljevo",
        latitude = 45.419,
        longitude = 15.287,
        elevationMeters = 215,
        mountainRange = "Gorski Kotar Gateway"
    )

    val STATION_LICKO_LESCE = CroatianWeatherStation(
        id = "hr_dhmz_licko_lesce",
        dhmzName = "Ličko Lešće",
        name = "Ličko Lešće",
        latitude = 44.810,
        longitude = 15.311,
        elevationMeters = 460,
        mountainRange = "Lika"
    )

    val STATION_KNIN = CroatianWeatherStation(
        id = "hr_dhmz_knin",
        dhmzName = "Knin",
        name = "Knin",
        latitude = 44.041,
        longitude = 16.207,
        elevationMeters = 234,
        mountainRange = "Dinara / Dalmatian Hinterland"
    )

    val STATION_RIJEKA = CroatianWeatherStation(
        id = "hr_dhmz_rijeka",
        dhmzName = "Rijeka",
        name = "Rijeka",
        latitude = 45.337,
        longitude = 14.443,
        elevationMeters = 120,
        mountainRange = "Kvarner / Platak Gateway"
    )

    val STATION_ZAGREB_MAKSIMIR = CroatianWeatherStation(
        id = "hr_dhmz_zagreb_maksimir",
        dhmzName = "Zagreb-Maksimir",
        name = "Zagreb-Maksimir",
        latitude = 45.822,
        longitude = 16.034,
        elevationMeters = 128,
        mountainRange = "Zagreb / Medvednica Gateway"
    )

    val STATION_KARLOVAC = CroatianWeatherStation(
        id = "hr_dhmz_karlovac",
        dhmzName = "Karlovac",
        name = "Karlovac",
        latitude = 45.494,
        longitude = 15.565,
        elevationMeters = 112,
        mountainRange = "Central Croatia"
    )

    val ALL_STATIONS: List<CroatianWeatherStation> = listOf(
        STATION_ZAVIZAN,
        STATION_RC_PUNTIJARKA,
        STATION_PARG_CABAR,
        STATION_CRNI_LUG_RISNJAK,
        STATION_NP_PLITVICKA_JEZERA,
        STATION_GOSPIC,
        STATION_OTOCAC,
        STATION_OGULIN,
        STATION_PLASKI,
        STATION_BOSILJEVO,
        STATION_LICKO_LESCE,
        STATION_KNIN,
        STATION_RIJEKA,
        STATION_ZAGREB_MAKSIMIR,
        STATION_KARLOVAC
    )

    val STATIONS_BY_ID: Map<String, CroatianWeatherStation> =
        ALL_STATIONS.associateBy { it.id }

    val STATIONS_BY_DHMZ_NAME: Map<String, CroatianWeatherStation> =
        ALL_STATIONS.associateBy { it.dhmzName }

    private val STATIONS_BY_NORMALIZED_NAME: Map<String, CroatianWeatherStation> =
        ALL_STATIONS.associateBy { normalizeStationKey(it.dhmzName) }

    fun findByDhmzName(rawName: String?): CroatianWeatherStation? {
        if (rawName.isNullOrBlank()) return null
        val trimmed = rawName.trim()
        STATIONS_BY_DHMZ_NAME[trimmed]?.let { return it }
        val normalized = normalizeStationKey(trimmed)
        if (normalized.isEmpty()) return null
        return STATIONS_BY_NORMALIZED_NAME[normalized]
    }

    /**
     * Returns `true` when ([lat], [lon]) falls within the Croatian mountain / ski-region
     * bounding box and is within [MAX_STATION_PROXIMITY_METERS] of a verified DHMZ station.
     */
    fun isInCroatianMountains(lat: Double?, lon: Double?): Boolean {
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) {
            return false
        }
        if (lat !in HR_MIN_LAT..HR_MAX_LAT || lon !in HR_MIN_LON..HR_MAX_LON) {
            return false
        }
        return nearestOfficialStationDistanceMeters(lat, lon) <= MAX_STATION_PROXIMITY_METERS
    }

    /**
     * Returns geodesic distance in SI meters to the closest verified DHMZ mountain/highland
     * weather station, or [Double.POSITIVE_INFINITY] for non-finite coordinates.
     */
    fun nearestOfficialStationDistanceMeters(lat: Double, lon: Double): Double {
        if (!lat.isFinite() || !lon.isFinite()) return Double.POSITIVE_INFINITY
        return ALL_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(lat, lon, st.latitude, st.longitude)
        }
    }

    /**
     * Returns up to [limit] nearest verified DHMZ stations to ([lat], [lon]), ordered by ascending
     * geodesic distance within [MAX_STATION_PROXIMITY_METERS].
     */
    fun findNearestStations(
        lat: Double,
        lon: Double,
        limit: Int = 4
    ): List<CroatianWeatherStation> {
        if (limit <= 0 || !lat.isFinite() || !lon.isFinite()) return emptyList()
        return ALL_STATIONS
            .map { st ->
                st to GeoMath.haversineDistanceMeters(lat, lon, st.latitude, st.longitude)
            }
            .filter { (_, dist) -> dist <= MAX_STATION_PROXIMITY_METERS }
            .sortedBy { it.second }
            .take(limit)
            .map { it.first }
    }

    fun resolveStations(
        preferredDhmzNames: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        limit: Int = 4
    ): List<CroatianWeatherStation> {
        if (limit <= 0) return emptyList()
        if (preferredDhmzNames.isNotEmpty()) {
            val matched = preferredDhmzNames
                .mapNotNull { key -> STATIONS_BY_ID[key.trim()] ?: findByDhmzName(key) }
                .distinctBy { it.id }
                .take(limit)
            if (matched.isNotEmpty()) return matched
        }
        if (latitude == null || longitude == null) return emptyList()
        return findNearestStations(lat = latitude, lon = longitude, limit = limit)
    }

    // -------------------------------------------------------------------------
    // Binary-Verified Live HTTPS JPEG Croatian Webcams (16 total)
    // -------------------------------------------------------------------------

    private fun whatsupCam(
        id: String,
        name: String,
        elevationMeters: Int,
        slug: String,
        webPageUrl: String = WHATSUPCAMS_HR_PAGE
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "$WHATSUPCAMS_BASE$slug.jpg",
        webPageUrl = webPageUrl
    )

    private fun platakCam(
        id: String,
        name: String,
        elevationMeters: Int,
        filename: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "$PLATAK_CAM_BASE$filename",
        webPageUrl = PLATAK_WEBCAM_PAGE
    )

    val WEBCAMS_BY_RESORT_ID: Map<String, List<ResortWebcam>> = mapOf(
        "hr_platak" to listOf(
            platakCam(
                id = "hr_platak_radesevo",
                name = "Platak – Radeševo",
                elevationMeters = 1363,
                filename = "platakcover-radesevo.jpg"
            ),
            platakCam(
                id = "hr_platak_parking",
                name = "Platak – Parking & Base",
                elevationMeters = 1111,
                filename = "platakcover-parking.jpg"
            )
        ),
        "hr_sljeme_medvednica" to listOf(
            whatsupCam(
                id = "hr_sljeme_1",
                name = "Sljeme – Ski Center 1",
                elevationMeters = 1030,
                slug = "hr_sljeme1",
                webPageUrl = "https://www.sljeme.hr/"
            ),
            whatsupCam(
                id = "hr_sljeme_2",
                name = "Sljeme – Medvednica 2",
                elevationMeters = 1000,
                slug = "hr_sljeme2",
                webPageUrl = "https://www.sljeme.hr/"
            ),
            whatsupCam(
                id = "hr_sljeme_3",
                name = "Sljeme – Summit Panorama",
                elevationMeters = 1030,
                slug = "hr_sljeme3",
                webPageUrl = "https://www.sljeme.hr/"
            )
        ),
        "hr_petehovac_delnice" to listOf(
            whatsupCam(
                id = "hr_petehovac_01",
                name = "Petehovac – Mountain Resort",
                elevationMeters = 1015,
                slug = "hr_petehovac01"
            )
        ),
        "hr_celimbasa_mrkopalj" to listOf(
            whatsupCam(
                id = "hr_fuzine_04",
                name = "Fužine – Toboggan Run",
                elevationMeters = 735,
                slug = "hr_fuzine04"
            ),
            whatsupCam(
                id = "hr_fuzine_03",
                name = "Fužine – Lake Bajer",
                elevationMeters = 730,
                slug = "hr_fuzine03"
            ),
            whatsupCam(
                id = "hr_skrad_01",
                name = "Skrad – Zeleni Vir",
                elevationMeters = 665,
                slug = "hr_skrad01"
            ),
            whatsupCam(
                id = "hr_kamacnik_01",
                name = "Vrbovsko – Kamačnik Canyon",
                elevationMeters = 510,
                slug = "hr_kamacnik01"
            )
        ),
        "hr_vucici_ogulin" to listOf(
            whatsupCam(
                id = "hr_ogulin_01",
                name = "Ogulin – Center",
                elevationMeters = 323,
                slug = "hr_ogulin01"
            ),
            whatsupCam(
                id = "hr_ogulin_03",
                name = "Ogulin – Live",
                elevationMeters = 330,
                slug = "hr_ogulin03"
            ),
            whatsupCam(
                id = "hr_ogulin_04",
                name = "Ogulin – Panorama",
                elevationMeters = 350,
                slug = "hr_ogulin04"
            )
        ),
        "hr_mukinje_plitvice" to listOf(
            whatsupCam(
                id = "hr_korenica_01",
                name = "Korenica – Plitvice Area",
                elevationMeters = 658,
                slug = "hr_korenica01"
            )
        )
    )

    /** Bonus binary-verified Samoborsko Gorje mountain webcams near Zagreb (2 cameras). */
    val REGIONAL_MOUNTAIN_WEBCAMS: List<ResortWebcam> = listOf(
        whatsupCam(
            id = "hr_japetic_01",
            name = "Japetić – Summit",
            elevationMeters = 879,
            slug = "hr_japetic01"
        ),
        whatsupCam(
            id = "hr_japetic_02",
            name = "Plešivica – Samoborsko Gorje",
            elevationMeters = 779,
            slug = "hr_japetic02"
        )
    )

    val ALL_WEBCAMS: List<ResortWebcam> =
        WEBCAMS_BY_RESORT_ID.values.flatten() + REGIONAL_MOUNTAIN_WEBCAMS

    fun webcamsForResort(resortId: String): List<ResortWebcam> =
        WEBCAMS_BY_RESORT_ID[resortId].orEmpty()

    internal fun normalizeStationKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
            .replace('đ', 'd')
            .replace('Đ', 'd')
        return NON_ALNUM_REGEX.replace(ascii.lowercase(Locale.ROOT), " ").trim()
    }
}
