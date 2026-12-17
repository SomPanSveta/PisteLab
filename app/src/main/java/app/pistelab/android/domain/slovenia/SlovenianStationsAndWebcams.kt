package app.pistelab.android.domain.slovenia

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam

/**
 * Pure-Kotlin registry of 24 verified ARSO mountain & ski-region weather stations
 * (`meteo.arso.gov.si`, zero-auth public Open Data) and 46 binary-verified live HTTPS JPEG
 * webcams across Slovenian ski resorts and Alpine peaks.
 *
 * Strictly SI units (`m` elevations/distances) with zero `android.*` dependencies.
 */
object SlovenianStationsAndWebcams {

    private const val SI_MIN_LAT = 45.42
    private const val SI_MAX_LAT = 46.88
    private const val SI_MIN_LON = 13.37
    private const val SI_MAX_LON = 16.61
    private const val MAX_STATION_PROXIMITY_METERS = 75_000.0

    const val ARSO_ATTRIBUTION = "ARSO (meteo.arso.gov.si)"
    private const val WHATSUPCAMS_BASE = "https://cdn.whatsupcams.com/snapshot/"
    private const val ARSO_WEBCAM_BASE = "https://meteo.arso.gov.si/uploads/probase/www/observ/webcam/"
    private const val ARSO_WEBCAM_PAGE = "https://meteo.arso.gov.si/met/sl/weather/observ/webcam/"

    // -------------------------------------------------------------------------
    // Official ARSO Mountain & Ski-Region Stations (24 verified)
    // -------------------------------------------------------------------------

    val STATION_KREDARICA = SlovenianWeatherStation(
        id = "KREDA-ICA_",
        name = "Kredarica",
        latitude = 46.3787,
        longitude = 13.8489,
        elevationMeters = 2514,
        mountainRange = "Julian Alps"
    )
    val STATION_KANIN = SlovenianWeatherStation(
        id = "KANIN_",
        name = "Kanin",
        latitude = 46.3581,
        longitude = 13.4744,
        elevationMeters = 2260,
        mountainRange = "Western Julian Alps"
    )
    val STATION_KRVAVEC = SlovenianWeatherStation(
        id = "KRVAVEC_",
        name = "Krvavec",
        latitude = 46.2973,
        longitude = 14.5333,
        elevationMeters = 1740,
        mountainRange = "Kamnik-Savinja Alps"
    )
    val STATION_URSLJA_GORA = SlovenianWeatherStation(
        id = "URSLJ-GOR_",
        name = "Uršlja gora",
        latitude = 46.4849,
        longitude = 14.9634,
        elevationMeters = 1696,
        mountainRange = "Karawanks / Carinthia"
    )
    val STATION_VRSIC = SlovenianWeatherStation(
        id = "VRSIC_",
        name = "Vršič",
        latitude = 46.4328,
        longitude = 13.7478,
        elevationMeters = 1684,
        mountainRange = "Julian Alps"
    )
    val STATION_RATITOVEC = SlovenianWeatherStation(
        id = "RATIT-VEC_",
        name = "Ratitovec",
        latitude = 46.2362,
        longitude = 14.0902,
        elevationMeters = 1639,
        mountainRange = "Southern Julian Alps"
    )
    val STATION_ZELENICA = SlovenianWeatherStation(
        id = "ZELENICA_",
        name = "Zelenica",
        latitude = 46.4289,
        longitude = 14.2330,
        elevationMeters = 1534,
        mountainRange = "Karawanks"
    )
    val STATION_VOGEL = SlovenianWeatherStation(
        id = "VOGEL_",
        name = "Vogel",
        latitude = 46.2594,
        longitude = 13.8396,
        elevationMeters = 1515,
        mountainRange = "Southern Julian Alps"
    )
    val STATION_ROGLA = SlovenianWeatherStation(
        id = "ROGLA_",
        name = "Rogla",
        latitude = 46.4530,
        longitude = 15.3315,
        elevationMeters = 1495,
        mountainRange = "Pohorje"
    )
    val STATION_RUDNO_POLJE = SlovenianWeatherStation(
        id = "RUDNO-POL_",
        name = "Rudno polje",
        latitude = 46.3463,
        longitude = 13.9235,
        elevationMeters = 1344,
        mountainRange = "Julian Alps / Pokljuka"
    )
    val STATION_PAVLICEVO_SEDLO = SlovenianWeatherStation(
        id = "PAVLI-SED_",
        name = "Pavličevo sedlo",
        latitude = 46.4251,
        longitude = 14.5853,
        elevationMeters = 1337,
        mountainRange = "Kamnik-Savinja Alps"
    )
    val STATION_TRIJE_KRALJI = SlovenianWeatherStation(
        id = "TRIJE-KRA_NA-POH_",
        name = "Sveti Trije Kralji na Pohorju",
        latitude = 46.4399,
        longitude = 15.4567,
        elevationMeters = 1230,
        mountainRange = "Pohorje"
    )
    val STATION_BLEGOS = SlovenianWeatherStation(
        id = "BLEGOS_",
        name = "Blegoš",
        latitude = 46.1675,
        longitude = 14.0816,
        elevationMeters = 1188,
        mountainRange = "Škofja Loka Hills"
    )
    val STATION_PREDEL = SlovenianWeatherStation(
        id = "PREDEL_",
        name = "Predel",
        latitude = 46.4183,
        longitude = 13.5784,
        elevationMeters = 1155,
        mountainRange = "Western Julian Alps"
    )
    val STATION_KORENSKO_SEDLO = SlovenianWeatherStation(
        id = "KOREN-SED_",
        name = "Korensko sedlo",
        latitude = 46.5167,
        longitude = 13.7517,
        elevationMeters = 1072,
        mountainRange = "Western Karawanks"
    )
    val STATION_VOJSKO = SlovenianWeatherStation(
        id = "VOJSKO_",
        name = "Vojsko",
        latitude = 46.0253,
        longitude = 13.9078,
        elevationMeters = 1067,
        mountainRange = "Idrija Hills"
    )
    val STATION_DAVCA = SlovenianWeatherStation(
        id = "DAVCA_",
        name = "Davča (Cerkno)",
        latitude = 46.1976,
        longitude = 14.0684,
        elevationMeters = 1001,
        mountainRange = "Cerkno Hills"
    )
    val STATION_LISCA = SlovenianWeatherStation(
        id = "LISCA_",
        name = "Lisca",
        latitude = 46.0678,
        longitude = 15.2849,
        elevationMeters = 947,
        mountainRange = "Posavje Hills"
    )
    val STATION_JEZERSKO = SlovenianWeatherStation(
        id = "JEZERSKO_",
        name = "Jezersko",
        latitude = 46.4050,
        longitude = 14.5146,
        elevationMeters = 894,
        mountainRange = "Kamnik-Savinja Alps"
    )
    val STATION_RATECE = SlovenianWeatherStation(
        id = "RATECE_",
        name = "Rateče (Kranjska Gora)",
        latitude = 46.4975,
        longitude = 13.7175,
        elevationMeters = 864,
        mountainRange = "Upper Sava Valley"
    )
    val STATION_ZGORNJA_SORICA = SlovenianWeatherStation(
        id = "ZGORN-SOR_",
        name = "Zgornja Sorica",
        latitude = 46.2221,
        longitude = 14.0286,
        elevationMeters = 846,
        mountainRange = "Southern Julian Alps"
    )
    val STATION_LOGARSKA_DOLINA = SlovenianWeatherStation(
        id = "LOGAR-DOL_",
        name = "Logarska dolina",
        latitude = 46.3936,
        longitude = 14.6311,
        elevationMeters = 776,
        mountainRange = "Kamnik-Savinja Alps"
    )
    val STATION_BOHINJSKA_CESNJICA = SlovenianWeatherStation(
        id = "BOHIN-CES_",
        name = "Bohinjska Češnjica",
        latitude = 46.2942,
        longitude = 13.9422,
        elevationMeters = 596,
        mountainRange = "Bohinj / Julian Alps"
    )
    val STATION_HOCKO_POHORJE = SlovenianWeatherStation(
        id = "HOCKO-POH_",
        name = "Hočko Pohorje",
        latitude = 46.4919,
        longitude = 15.5875,
        elevationMeters = 585,
        mountainRange = "Pohorje"
    )

    val ALL_STATIONS: List<SlovenianWeatherStation> = listOf(
        STATION_KREDARICA,
        STATION_KANIN,
        STATION_KRVAVEC,
        STATION_URSLJA_GORA,
        STATION_VRSIC,
        STATION_RATITOVEC,
        STATION_ZELENICA,
        STATION_VOGEL,
        STATION_ROGLA,
        STATION_RUDNO_POLJE,
        STATION_PAVLICEVO_SEDLO,
        STATION_TRIJE_KRALJI,
        STATION_BLEGOS,
        STATION_PREDEL,
        STATION_KORENSKO_SEDLO,
        STATION_VOJSKO,
        STATION_DAVCA,
        STATION_LISCA,
        STATION_JEZERSKO,
        STATION_RATECE,
        STATION_ZGORNJA_SORICA,
        STATION_LOGARSKA_DOLINA,
        STATION_BOHINJSKA_CESNJICA,
        STATION_HOCKO_POHORJE
    )

    val STATIONS_BY_ID: Map<String, SlovenianWeatherStation> =
        ALL_STATIONS.associateBy { it.id }

    /**
     * Returns `true` when ([latitude], [longitude]) falls within the Slovenian mountain / ski
     * bounding box and is within [MAX_STATION_PROXIMITY_METERS] of a verified ARSO station.
     */
    fun isInSlovenianMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude !in SI_MIN_LAT..SI_MAX_LAT || longitude !in SI_MIN_LON..SI_MAX_LON) {
            return false
        }
        val nearest = nearestOfficialStationDistanceMeters(latitude, longitude) ?: return false
        return nearest <= MAX_STATION_PROXIMITY_METERS
    }

    /**
     * Returns geodesic distance in SI meters to the closest verified ARSO mountain weather station,
     * or `null` for non-finite coordinates.
     */
    fun nearestOfficialStationDistanceMeters(latitude: Double, longitude: Double): Double? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        return ALL_STATIONS.minOfOrNull { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
    }

    /**
     * Returns up to [limit] nearest verified ARSO stations to ([lat], [lon]), ordered by ascending
     * geodesic distance within [MAX_STATION_PROXIMITY_METERS].
     */
    fun findNearestStations(
        lat: Double,
        lon: Double,
        limit: Int = 3
    ): List<SlovenianWeatherStation> {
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
        preferredIds: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        limit: Int = 3
    ): List<SlovenianWeatherStation> {
        if (limit <= 0) return emptyList()
        if (preferredIds.isNotEmpty()) {
            val matched = preferredIds
                .mapNotNull { id -> STATIONS_BY_ID[id.trim()] }
                .distinctBy { it.id }
                .take(limit)
            if (matched.isNotEmpty()) return matched
        }
        if (latitude == null || longitude == null) return emptyList()
        return findNearestStations(lat = latitude, lon = longitude, limit = limit)
    }

    // -------------------------------------------------------------------------
    // Binary-Verified Live HTTPS JPEG Slovenian Webcams (46 total)
    // -------------------------------------------------------------------------

    private fun whatsupCam(
        id: String,
        name: String,
        elevationMeters: Int,
        slug: String,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "$WHATSUPCAMS_BASE$slug.jpg",
        webPageUrl = webPageUrl
    )

    private fun arsoCam(
        id: String,
        name: String,
        elevationMeters: Int,
        stationDir: String,
        filename: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "$ARSO_WEBCAM_BASE${stationDir}_dir/$filename",
        webPageUrl = ARSO_WEBCAM_PAGE
    )

    val WEBCAMS_BY_RESORT_ID: Map<String, List<ResortWebcam>> = mapOf(
        "si_kranjska_gora" to listOf(
            whatsupCam(
                id = "si_kg_1",
                name = "Kranjska Gora – Dolenčev rut",
                elevationMeters = 810,
                slug = "si_kranjskagora1",
                webPageUrl = "https://www.kr-gora.si/en/webcams"
            ),
            whatsupCam(
                id = "si_kg_2",
                name = "Kranjska Gora – Ski Arena",
                elevationMeters = 850,
                slug = "si_kranjskagora2",
                webPageUrl = "https://www.kr-gora.si/en/webcams"
            ),
            whatsupCam(
                id = "si_kg_3",
                name = "Kranjska Gora – Podkoren",
                elevationMeters = 840,
                slug = "si_kranjskagora3",
                webPageUrl = "https://www.kr-gora.si/en/webcams"
            ),
            arsoCam(
                id = "si_kg_vrsic_ne",
                name = "ARSO Vršič Pass (NE)",
                elevationMeters = 1684,
                stationDir = "VRSIC",
                filename = "siwc_VRSIC_ne_latest.jpg"
            )
        ),
        "si_krvavec" to listOf(
            whatsupCam(
                id = "si_krvavec_2",
                name = "Krvavec – Zgornja postaja",
                elevationMeters = 1450,
                slug = "si_krvavec2",
                webPageUrl = "https://www.rtc-krvavec.si/en/webcams"
            ),
            whatsupCam(
                id = "si_krvavec_3",
                name = "Krvavec – Vrh Krvavca",
                elevationMeters = 1853,
                slug = "si_krvavec3",
                webPageUrl = "https://www.rtc-krvavec.si/en/webcams"
            ),
            whatsupCam(
                id = "si_krvavec_6",
                name = "Krvavec – Veliki Zvoh",
                elevationMeters = 1971,
                slug = "si_krvavec6",
                webPageUrl = "https://www.rtc-krvavec.si/en/webcams"
            ),
            whatsupCam(
                id = "si_krvavec_9",
                name = "Krvavec – Tiha dolina",
                elevationMeters = 1600,
                slug = "si_krvavec9",
                webPageUrl = "https://www.rtc-krvavec.si/en/webcams"
            ),
            arsoCam(
                id = "si_krvavec_arso_s",
                name = "ARSO Krvavec (South)",
                elevationMeters = 1740,
                stationDir = "KRVAVEC",
                filename = "siwc_KRVAVEC_s_latest.jpg"
            ),
            arsoCam(
                id = "si_krvavec_arso_w",
                name = "ARSO Krvavec (West)",
                elevationMeters = 1740,
                stationDir = "KRVAVEC",
                filename = "siwc_KRVAVEC_w_latest.jpg"
            )
        ),
        "si_vogel" to listOf(
            whatsupCam(
                id = "si_vogel_1",
                name = "Vogel – Ski Center",
                elevationMeters = 1535,
                slug = "si_vogel1",
                webPageUrl = "https://www.vogel.si/winter/webcams"
            ),
            whatsupCam(
                id = "si_vogel_2",
                name = "Vogel – Orlove glave",
                elevationMeters = 1682,
                slug = "si_vogel2",
                webPageUrl = "https://www.vogel.si/winter/webcams"
            ),
            whatsupCam(
                id = "si_vogel_3",
                name = "Vogel – Panorama",
                elevationMeters = 1535,
                slug = "si_vogel3",
                webPageUrl = "https://www.vogel.si/winter/webcams"
            ),
            arsoCam(
                id = "si_vogel_arso_n",
                name = "ARSO Vogel (North)",
                elevationMeters = 1515,
                stationDir = "VOGEL",
                filename = "siwc_VOGEL_n_latest.jpg"
            ),
            arsoCam(
                id = "si_vogel_arso_e",
                name = "ARSO Vogel (East)",
                elevationMeters = 1515,
                stationDir = "VOGEL",
                filename = "siwc_VOGEL_e_latest.jpg"
            )
        ),
        "si_rogla" to listOf(
            whatsupCam(
                id = "si_rogla_1",
                name = "Rogla – Uniorček",
                elevationMeters = 1474,
                slug = "si_rogla1",
                webPageUrl = "https://www.rogla.eu/en/webcams"
            ),
            whatsupCam(
                id = "si_rogla_2",
                name = "Rogla – Mašinžaga",
                elevationMeters = 1517,
                slug = "si_rogla2",
                webPageUrl = "https://www.rogla.eu/en/webcams"
            ),
            arsoCam(
                id = "si_rogla_arso_sw",
                name = "ARSO Rogla (SW)",
                elevationMeters = 1495,
                stationDir = "ROGLA",
                filename = "siwc_ROGLA_sw_latest.jpg"
            ),
            arsoCam(
                id = "si_rogla_arso_nw",
                name = "ARSO Rogla (NW)",
                elevationMeters = 1495,
                stationDir = "ROGLA",
                filename = "siwc_ROGLA_nw_latest.jpg"
            )
        ),
        "si_mariborsko_pohorje" to listOf(
            whatsupCam(
                id = "si_mbpohorje_05",
                name = "Mariborsko Pohorje – Bellevue",
                elevationMeters = 1050,
                slug = "si_mbpohorje05",
                webPageUrl = "https://www.visitpohorje.si/en/webcams"
            ),
            whatsupCam(
                id = "si_mbpohorje_06",
                name = "Mariborsko Pohorje – Snežni stadion",
                elevationMeters = 330,
                slug = "si_mbpohorje06",
                webPageUrl = "https://www.visitpohorje.si/en/webcams"
            ),
            whatsupCam(
                id = "si_mbpohorje_10",
                name = "Mariborsko Pohorje – Areh",
                elevationMeters = 1250,
                slug = "si_mbpohorje10",
                webPageUrl = "https://www.visitpohorje.si/en/webcams"
            ),
            whatsupCam(
                id = "si_mbpohorje_14",
                name = "Mariborsko Pohorje – Ruška",
                elevationMeters = 1245,
                slug = "si_mbpohorje14",
                webPageUrl = "https://www.visitpohorje.si/en/webcams"
            ),
            whatsupCam(
                id = "si_mbpohorje_18",
                name = "Mariborsko Pohorje – Cojzerica",
                elevationMeters = 1327,
                slug = "si_mbpohorje18",
                webPageUrl = "https://www.visitpohorje.si/en/webcams"
            )
        ),
        "si_golte" to listOf(
            whatsupCam(
                id = "si_golte_1",
                name = "Golte – Hotel & Slopes",
                elevationMeters = 1410,
                slug = "si_golte1",
                webPageUrl = "https://www.golte.si/en/webcams"
            ),
            whatsupCam(
                id = "si_golte_3",
                name = "Golte – Medvedjak",
                elevationMeters = 1576,
                slug = "si_golte3",
                webPageUrl = "https://www.golte.si/en/webcams"
            )
        ),
        "si_cerkno" to listOf(
            whatsupCam(
                id = "si_cerkno_01",
                name = "Cerkno – Počivalo",
                elevationMeters = 1291,
                slug = "si_cerkno01",
                webPageUrl = "https://www.ski-cerkno.com/en/webcams"
            ),
            whatsupCam(
                id = "si_cerkno_02",
                name = "Cerkno – Grič",
                elevationMeters = 1150,
                slug = "si_cerkno02",
                webPageUrl = "https://www.ski-cerkno.com/en/webcams"
            )
        ),
        "si_kope" to listOf(
            whatsupCam(
                id = "si_kope_01",
                name = "Kope – Pungart",
                elevationMeters = 1380,
                slug = "si_kope01",
                webPageUrl = "https://www.kope.si/en/webcams"
            ),
            whatsupCam(
                id = "si_kope_02",
                name = "Kope – Kaštivnik",
                elevationMeters = 1542,
                slug = "si_kope02",
                webPageUrl = "https://www.kope.si/en/webcams"
            ),
            whatsupCam(
                id = "si_kope_03",
                name = "Kope – Base Arena",
                elevationMeters = 1010,
                slug = "si_kope03",
                webPageUrl = "https://www.kope.si/en/webcams"
            )
        ),
        "si_kanin" to listOf(
            arsoCam(
                id = "si_kanin_arso_e",
                name = "ARSO Kanin (East)",
                elevationMeters = 2260,
                stationDir = "KANIN",
                filename = "siwc_KANIN_e_latest.jpg"
            ),
            arsoCam(
                id = "si_kanin_arso_sw",
                name = "ARSO Kanin (SW)",
                elevationMeters = 2260,
                stationDir = "KANIN",
                filename = "siwc_KANIN_sw_latest.jpg"
            )
        ),
        "si_stari_vrh" to listOf(
            whatsupCam(
                id = "si_starivrh_04",
                name = "Stari Vrh – Summit",
                elevationMeters = 1217,
                slug = "si_starivrh04",
                webPageUrl = "https://www.starivrh.si/webcams"
            ),
            whatsupCam(
                id = "si_starivrh_05",
                name = "Stari Vrh – Slopes",
                elevationMeters = 900,
                slug = "si_starivrh05",
                webPageUrl = "https://www.starivrh.si/webcams"
            )
        ),
        "si_velika_planina" to listOf(
            whatsupCam(
                id = "si_velikaplanina_01",
                name = "Velika Planina – Šimnovec",
                elevationMeters = 1412,
                slug = "si_velikaplanina01",
                webPageUrl = "https://www.velikaplanina.si/en/webcams"
            ),
            whatsupCam(
                id = "si_velikaplanina_02",
                name = "Velika Planina – Gradišče",
                elevationMeters = 1666,
                slug = "si_velikaplanina02",
                webPageUrl = "https://www.velikaplanina.si/en/webcams"
            )
        ),
        "si_trije_kralji" to listOf(
            arsoCam(
                id = "si_trijekralji_arso_ne",
                name = "ARSO Trije Kralji (NE)",
                elevationMeters = 1230,
                stationDir = "TRIJE-KRA_NA-POH",
                filename = "siwc_TRIJE-KRA_NA-POH_ne_latest.jpg"
            ),
            arsoCam(
                id = "si_trijekralji_arso_nw",
                name = "ARSO Trije Kralji (NW)",
                elevationMeters = 1230,
                stationDir = "TRIJE-KRA_NA-POH",
                filename = "siwc_TRIJE-KRA_NA-POH_nw_latest.jpg"
            )
        ),
        "si_straza_bled" to listOf(
            whatsupCam(
                id = "si_bled_1",
                name = "Straža Bled – Lake & Slope",
                elevationMeters = 634,
                slug = "si_bled1",
                webPageUrl = "https://www.straza-bled.si/en/webcams"
            )
        )
    )

    /** Bonus binary-verified ARSO high-alpine peak webcams (6 cameras). */
    val ALPINE_PEAK_WEBCAMS: List<ResortWebcam> = listOf(
        arsoCam(
            id = "si_arso_kredarica_e",
            name = "ARSO Kredarica – Triglav (East)",
            elevationMeters = 2514,
            stationDir = "KREDA-ICA",
            filename = "siwc_KREDA-ICA_e_latest.jpg"
        ),
        arsoCam(
            id = "si_arso_kredarica_se",
            name = "ARSO Kredarica – Triglav (SE)",
            elevationMeters = 2514,
            stationDir = "KREDA-ICA",
            filename = "siwc_KREDA-ICA_se_latest.jpg"
        ),
        arsoCam(
            id = "si_arso_rudno_polje_ne",
            name = "ARSO Pokljuka – Rudno polje (NE)",
            elevationMeters = 1344,
            stationDir = "RUDNO-POL",
            filename = "siwc_RUDNO-POL_ne_latest.jpg"
        ),
        arsoCam(
            id = "si_arso_zelenica_se",
            name = "ARSO Zelenica (SE)",
            elevationMeters = 1534,
            stationDir = "ZELENICA",
            filename = "siwc_ZELENICA_se_latest.jpg"
        ),
        arsoCam(
            id = "si_arso_urslja_gora_se",
            name = "ARSO Uršlja gora (SE)",
            elevationMeters = 1696,
            stationDir = "URSLJ-GOR",
            filename = "siwc_URSLJ-GOR_se_latest.jpg"
        ),
        arsoCam(
            id = "si_arso_pavlicevo_sedlo_ne",
            name = "ARSO Pavličevo sedlo (NE)",
            elevationMeters = 1337,
            stationDir = "PAVLI-SED",
            filename = "siwc_PAVLI-SED_ne_latest.jpg"
        )
    )

    val ALL_WEBCAMS: List<ResortWebcam> =
        WEBCAMS_BY_RESORT_ID.values.flatten() + ALPINE_PEAK_WEBCAMS

    fun webcamsForResort(resortId: String): List<ResortWebcam> =
        WEBCAMS_BY_RESORT_ID[resortId].orEmpty()
}
