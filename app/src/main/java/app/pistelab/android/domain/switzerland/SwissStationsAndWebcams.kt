package app.pistelab.android.domain.switzerland

import app.pistelab.android.domain.austria.WebcamSourceProvider
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam

/**
 * Pure-Kotlin registry of 22 official MeteoSwiss SwissMetNet alpine weather stations
 * (`data.geo.admin.ch/ch.meteoschweiz.messwerte-aktuell/VQHA80.csv`, Open Government Data) and
 * all 40 binary-verified live HTTPS JPEG webcams across all 20 Swiss ski resort presets (2 per
 * resort).
 *
 * Strictly SI units (`m` elevation/distances) with zero `android.*` dependencies.
 */
object SwissStationsAndWebcams {

    private const val CH_MIN_LAT = 45.80
    private const val CH_MAX_LAT = 47.82
    private const val CH_MIN_LON = 5.95
    private const val CH_MAX_LON = 10.55
    private const val MAX_STATION_PROXIMITY_METERS = 35_000.0

    const val METEOSWISS_ATTRIBUTION = "MeteoSwiss"
    const val SLF_IMIS_ATTRIBUTION = "WSL Institute for Snow and Avalanche Research SLF (IMIS)"
    const val METEOSWISS_PORTAL_URL = "https://www.meteoswiss.admin.ch/"

    // -------------------------------------------------------------------------
    // Official MeteoSwiss SwissMetNet Alpine Stations (22 verified stations)
    // -------------------------------------------------------------------------

    val MS_JUN = SwissStationSpec(
        code = "JUN",
        name = "Jungfraujoch",
        elevationMeters = 3571,
        latitude = 46.5475,
        longitude = 7.9854,
        cantonCode = "BE",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-1242"
    )

    val MS_GOR = SwissStationSpec(
        code = "GOR",
        name = "Gornergrat",
        elevationMeters = 3129,
        latitude = 45.9836,
        longitude = 7.7858,
        cantonCode = "VS",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-4222"
    )

    val MS_COV = SwissStationSpec(
        code = "COV",
        name = "Piz Corvatsch",
        elevationMeters = 3302,
        latitude = 46.4180,
        longitude = 9.8213,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-7111"
    )

    val MS_TIT = SwissStationSpec(
        code = "TIT",
        name = "Titlis",
        elevationMeters = 3040,
        latitude = 46.7706,
        longitude = 8.4261,
        cantonCode = "OW",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-2122"
    )

    val MS_WFJ = SwissStationSpec(
        code = "WFJ",
        name = "Weissfluhjoch",
        elevationMeters = 2691,
        latitude = 46.8333,
        longitude = 9.8064,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-5123"
    )

    val MS_SAE = SwissStationSpec(
        code = "SAE",
        name = "Säntis",
        elevationMeters = 2501,
        latitude = 47.2494,
        longitude = 9.3436,
        cantonCode = "AI",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-3221"
    )

    val MS_PIL = SwissStationSpec(
        code = "PIL",
        name = "Pilatus",
        elevationMeters = 2105,
        latitude = 46.9789,
        longitude = 8.2522,
        cantonCode = "OW",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-2122"
    )

    val MS_ZER = SwissStationSpec(
        code = "ZER",
        name = "Zermatt",
        elevationMeters = 1638,
        latitude = 46.0293,
        longitude = 7.7524,
        cantonCode = "VS",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-4222"
    )

    val MS_DAV = SwissStationSpec(
        code = "DAV",
        name = "Davos",
        elevationMeters = 1594,
        latitude = 46.8130,
        longitude = 9.8435,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-5123"
    )

    val MS_SAM = SwissStationSpec(
        code = "SAM",
        name = "Samedan",
        elevationMeters = 1708,
        latitude = 46.5264,
        longitude = 9.8789,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-7114"
    )

    val MS_ABO = SwissStationSpec(
        code = "ABO",
        name = "Adelboden",
        elevationMeters = 1321,
        latitude = 46.4917,
        longitude = 7.5606,
        cantonCode = "BE",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-1226"
    )

    val MS_ENG = SwissStationSpec(
        code = "ENG",
        name = "Engelberg",
        elevationMeters = 1035,
        latitude = 46.8216,
        longitude = 8.4105,
        cantonCode = "OW",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-2122"
    )

    val MS_MVE = SwissStationSpec(
        code = "MVE",
        name = "Montana",
        elevationMeters = 1422,
        latitude = 46.2988,
        longitude = 7.4608,
        cantonCode = "VS",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-4121"
    )

    val MS_AND = SwissStationSpec(
        code = "AND",
        name = "Andermatt",
        elevationMeters = 1438,
        latitude = 46.6317,
        longitude = 8.5942,
        cantonCode = "UR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-2223"
    )

    val MS_DIS = SwissStationSpec(
        code = "DIS",
        name = "Disentis",
        elevationMeters = 1197,
        latitude = 46.7066,
        longitude = 8.8534,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-5124"
    )

    val MS_SCU = SwissStationSpec(
        code = "SCU",
        name = "Scuol",
        elevationMeters = 1303,
        latitude = 46.7933,
        longitude = 10.2833,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-7121"
    )

    val MS_GRH = SwissStationSpec(
        code = "GRH",
        name = "Grimsel Hospiz",
        elevationMeters = 1980,
        latitude = 46.5717,
        longitude = 8.3333,
        cantonCode = "BE",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-4214"
    )

    val MS_EVO = SwissStationSpec(
        code = "EVO",
        name = "Evolène / Villa",
        elevationMeters = 1825,
        latitude = 46.1125,
        longitude = 7.5086,
        cantonCode = "VS",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-4115"
    )

    val MS_GUE = SwissStationSpec(
        code = "GUE",
        name = "Gütsch, Andermatt",
        elevationMeters = 2286,
        latitude = 46.6525,
        longitude = 8.6150,
        cantonCode = "UR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-2223"
    )

    val MS_ARO = SwissStationSpec(
        code = "ARO",
        name = "Arosa",
        elevationMeters = 1878,
        latitude = 46.7927,
        longitude = 9.6790,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-5221"
    )

    val MS_CMA = SwissStationSpec(
        code = "CMA",
        name = "Crap Masegn",
        elevationMeters = 2480,
        latitude = 46.8425,
        longitude = 9.1800,
        cantonCode = "GR",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-5124"
    )

    val MS_GSB = SwissStationSpec(
        code = "GSB",
        name = "Col du Grand St-Bernard",
        elevationMeters = 2472,
        latitude = 45.8691,
        longitude = 7.1706,
        cantonCode = "VS",
        source = SwitzerlandWeatherSource.METEOSWISS,
        avalancheRegionCode = "CH-4115"
    )

    val ALL_METEOSWISS_STATIONS: List<SwissStationSpec> = listOf(
        MS_JUN,
        MS_GOR,
        MS_COV,
        MS_TIT,
        MS_WFJ,
        MS_SAE,
        MS_PIL,
        MS_ZER,
        MS_DAV,
        MS_SAM,
        MS_ABO,
        MS_ENG,
        MS_MVE,
        MS_AND,
        MS_DIS,
        MS_SCU,
        MS_GRH,
        MS_EVO,
        MS_GUE,
        MS_ARO,
        MS_CMA,
        MS_GSB
    )

    val METEOSWISS_STATIONS_BY_CODE: Map<String, SwissStationSpec> =
        ALL_METEOSWISS_STATIONS.associateBy { it.code }

    // -------------------------------------------------------------------------
    // Geographic Coverage & Nearest Station Resolvers
    // -------------------------------------------------------------------------

    /**
     * Returns `true` when ([latitude], [longitude]) falls within Switzerland's Alpine regions
     * and within 35 km of an official MeteoSwiss alpine station.
     */
    fun isInSwissMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude !in CH_MIN_LAT..CH_MAX_LAT || longitude !in CH_MIN_LON..CH_MAX_LON) {
            return false
        }
        return nearestOfficialStationDistanceMeters(latitude, longitude) <= MAX_STATION_PROXIMITY_METERS
    }

    /**
     * Distance in SI meters to the closest official SwissMetNet alpine weather station.
     */
    fun nearestOfficialStationDistanceMeters(latitude: Double, longitude: Double): Double {
        return ALL_METEOSWISS_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
    }

    /**
     * Resolves up to [maxCount] MeteoSwiss alpine stations using [preferredCodes] first, then GPS
     * proximity within the Swiss Alps (`<= 35 km`).
     */
    fun resolveMeteoSwissStations(
        preferredCodes: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 2
    ): List<SwissStationSpec> {
        if (maxCount <= 0) return emptyList()
        if (preferredCodes.isNotEmpty()) {
            val matched = preferredCodes
                .mapNotNull { METEOSWISS_STATIONS_BY_CODE[it.trim().uppercase()] }
                .distinctBy { it.code }
                .take(maxCount)
            if (matched.isNotEmpty()) return matched
        }
        if (!isInSwissMountains(latitude, longitude)) return emptyList()
        val lat = latitude!!
        val lon = longitude!!
        return ALL_METEOSWISS_STATIONS
            .map { st ->
                st to GeoMath.haversineDistanceMeters(lat, lon, st.latitude, st.longitude)
            }
            .filter { (_, dist) -> dist <= MAX_STATION_PROXIMITY_METERS }
            .sortedBy { it.second }
            .take(maxCount)
            .map { it.first }
    }

    // -------------------------------------------------------------------------
    // Webcam Provider Detection & Binary-Verified Swiss Webcams (40 cameras)
    // -------------------------------------------------------------------------

    fun detectWebcamProvider(webcam: ResortWebcam): WebcamSourceProvider {
        val url = webcam.previewImageUrl
        val page = webcam.webPageUrl
        return when {
            url.contains("foto-webcam.eu", ignoreCase = true) ||
                page.contains("foto-webcam.eu", ignoreCase = true) ||
                url.contains("foto-webcam.org", ignoreCase = true) ||
                page.contains("foto-webcam.org", ignoreCase = true) -> WebcamSourceProvider.FOTO_WEBCAM_EU
            url.contains("feratel.com", ignoreCase = true) -> WebcamSourceProvider.FERATEL
            url.contains("panomax.com", ignoreCase = true) -> WebcamSourceProvider.PANOMAX
            else -> WebcamSourceProvider.RESORT_OFFICIAL
        }
    }

    private fun roundshotMediumWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        camKey: String,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://backend.roundshot.com/cams/$camKey/medium",
        webPageUrl = webPageUrl
    )

    private fun roundshotBareWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        camKey: String,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://backend.roundshot.com/cams/$camKey",
        webPageUrl = webPageUrl
    )

    private fun feratelWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        serverBucket: Int,
        camId: Int,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://wtvpict.feratel.com/picture/$serverBucket/$camId.jpeg",
        webPageUrl = webPageUrl
    )

    val WEBCAMS_BY_RESORT_ID: Map<String, List<ResortWebcam>> = mapOf(
        "ch_verbier_4_vallees" to listOf(
            roundshotMediumWebcam(
                id = "ch_verbier_attelas",
                name = "Les Attelas",
                elevationMeters = 2727,
                camKey = "1473",
                webPageUrl = "https://verbier4vallees.ch/en/live/webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_verbier_fontanets",
                name = "Les Fontanets",
                elevationMeters = 2475,
                camKey = "1378",
                webPageUrl = "https://verbier4vallees.ch/en/live/webcams"
            )
        ),
        "ch_jungfrau" to listOf(
            roundshotMediumWebcam(
                id = "ch_jungfrau_maennlichen",
                name = "Männlichen",
                elevationMeters = 2230,
                camKey = "1060",
                webPageUrl = "https://www.jungfrau.ch/en-gb/live/webcams/"
            ),
            roundshotMediumWebcam(
                id = "ch_jungfrau_birg",
                name = "Schilthorn – Birg",
                elevationMeters = 2677,
                camKey = "428",
                webPageUrl = "https://schilthorn.ch/en/Info/Live"
            )
        ),
        "ch_davos_klosters" to listOf(
            feratelWebcam(
                id = "ch_davos_weissfluhjoch",
                name = "Parsenn Weissfluhjoch",
                elevationMeters = 2663,
                serverBucket = 37,
                camId = 4002,
                webPageUrl = "https://www.davos.ch/en/discover/webcams"
            ),
            feratelWebcam(
                id = "ch_davos_jakobshorn",
                name = "Jakobshorn",
                elevationMeters = 2590,
                serverBucket = 37,
                camId = 4003,
                webPageUrl = "https://www.davos.ch/en/discover/webcams"
            )
        ),
        "ch_arosa_lenzerheide" to listOf(
            roundshotMediumWebcam(
                id = "ch_arosa_weisshorn",
                name = "Arosa Weisshorn",
                elevationMeters = 2653,
                camKey = "601",
                webPageUrl = "https://arosalenzerheide.swiss/en/Winter/Webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_arosa_parpaner_rothorn",
                name = "Parpaner Rothorn",
                elevationMeters = 2865,
                camKey = "52",
                webPageUrl = "https://arosalenzerheide.swiss/en/Winter/Webcams"
            )
        ),
        "ch_samnaun" to listOf(
            ResortWebcam(
                id = "ch_samnaun_alp_trida",
                name = "Alp Trida Sattel",
                elevationMeters = 2511,
                previewImageUrl = "https://live-image.panomax.com/cams/1934/recent_default.jpg",
                webPageUrl = "https://www.samnaun.ch/en/webcams"
            ),
            feratelWebcam(
                id = "ch_samnaun_greitspitze",
                name = "Greitspitze",
                elevationMeters = 2872,
                serverBucket = 37,
                camId = 25576,
                webPageUrl = "https://www.samnaun.ch/en/webcams"
            )
        ),
        "ch_gstaad" to listOf(
            roundshotMediumWebcam(
                id = "ch_gstaad_glacier_3000",
                name = "Glacier 3000",
                elevationMeters = 2971,
                camKey = "d54b34267ac75e2913f438e7614c2f6b",
                webPageUrl = "https://www.gstaad.ch/en/webcams.html"
            ),
            feratelWebcam(
                id = "ch_gstaad_videmanette",
                name = "La Videmanette",
                elevationMeters = 2151,
                serverBucket = 37,
                camId = 4027,
                webPageUrl = "https://www.gstaad.ch/en/webcams.html"
            )
        ),
        "ch_saas_fee" to listOf(
            feratelWebcam(
                id = "ch_saas_fee_mittelallalin",
                name = "Mittelallalin",
                elevationMeters = 3500,
                serverBucket = 37,
                camId = 4290,
                webPageUrl = "https://www.saas-fee.ch/en/webcams"
            ),
            feratelWebcam(
                id = "ch_saas_fee_laengfluh",
                name = "Längfluh",
                elevationMeters = 2870,
                serverBucket = 37,
                camId = 4291,
                webPageUrl = "https://www.saas-fee.ch/en/webcams"
            )
        ),
        "ch_aletsch_arena" to listOf(
            feratelWebcam(
                id = "ch_aletsch_eggishorn",
                name = "Eggishorn",
                elevationMeters = 2869,
                serverBucket = 37,
                camId = 4180,
                webPageUrl = "https://www.aletscharena.ch/en/webcams"
            ),
            feratelWebcam(
                id = "ch_aletsch_wurzenbord",
                name = "Bettmeralp Wurzenbord",
                elevationMeters = 2224,
                serverBucket = 38,
                camId = 4120,
                webPageUrl = "https://www.aletscharena.ch/en/webcams"
            )
        ),
        "ch_andermatt_sedrun_disentis" to listOf(
            ResortWebcam(
                id = "ch_andermatt_gurschen",
                name = "Gurschen Nord (Gemsstock)",
                elevationMeters = 2212,
                previewImageUrl = "https://www.sky-cam.ch/skiarena/gurschen_N/gurschen_N.jpg",
                webPageUrl = "https://www.andermatt-sedrun-disentis.ch/en/live/webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_disentis_cuolm_da_vi",
                name = "Cuolm da Vi (Disentis)",
                elevationMeters = 2200,
                camKey = "373caac247a001d780eb51dac99f1128",
                webPageUrl = "https://www.andermatt-sedrun-disentis.ch/en/live/webcams"
            )
        ),
        "ch_toggenburg" to listOf(
            roundshotMediumWebcam(
                id = "ch_toggenburg_chaeserrugg",
                name = "Chäserrugg",
                elevationMeters = 2262,
                camKey = "75",
                webPageUrl = "https://www.chaeserrugg.ch/en/live/webcams"
            ),
            ResortWebcam(
                id = "ch_toggenburg_gamsalp",
                name = "Gamsalp (Wildhaus)",
                elevationMeters = 1770,
                previewImageUrl = "https://www.wildhaus.ch/webcam/Gamsalp.jpg",
                webPageUrl = "https://www.wildhaus.ch/en/webcams"
            )
        ),
        "ch_engelberg_titlis" to listOf(
            roundshotMediumWebcam(
                id = "ch_engelberg_titlis_summit",
                name = "Titlis Summit",
                elevationMeters = 3020,
                camKey = "167",
                webPageUrl = "https://www.titlis.ch/en/live/webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_engelberg_jochpass",
                name = "Jochpass",
                elevationMeters = 2207,
                camKey = "2065",
                webPageUrl = "https://www.titlis.ch/en/live/webcams"
            )
        ),
        "ch_engadin_stmoritz" to listOf(
            feratelWebcam(
                id = "ch_stmoritz_corviglia",
                name = "Corviglia",
                elevationMeters = 2486,
                serverBucket = 38,
                camId = 4001,
                webPageUrl = "https://www.engadin.ch/en/webcams/"
            ),
            feratelWebcam(
                id = "ch_stmoritz_diavolezza",
                name = "Diavolezza Bergstation",
                elevationMeters = 2978,
                serverBucket = 38,
                camId = 4212,
                webPageUrl = "https://www.engadin.ch/en/webcams/"
            )
        ),
        "ch_corvatsch" to listOf(
            feratelWebcam(
                id = "ch_corvatsch_bergstation",
                name = "Corvatsch Bergstation",
                elevationMeters = 3303,
                serverBucket = 38,
                camId = 4210,
                webPageUrl = "https://www.corvatsch-diavolezza.ch/en/webcams"
            ),
            feratelWebcam(
                id = "ch_corvatsch_diavolezza",
                name = "Diavolezza Bergstation",
                elevationMeters = 2978,
                serverBucket = 38,
                camId = 4212,
                webPageUrl = "https://www.corvatsch-diavolezza.ch/en/webcams"
            )
        ),
        "ch_hoch_ybrig" to listOf(
            ResortWebcam(
                id = "ch_hoch_ybrig_sternen",
                name = "Seebli / Sternen",
                elevationMeters = 1825,
                previewImageUrl = "https://www.hoch-ybrig.ch/fileadmin/webcams/hochybrig/Mobotix_Sternen.jpg",
                webPageUrl = "https://www.hoch-ybrig.ch/winter/webcams/"
            ),
            ResortWebcam(
                id = "ch_hoch_ybrig_fuederegg",
                name = "Fuederegg / Laucherenstöckli",
                elevationMeters = 1484,
                previewImageUrl = "https://www.hoch-ybrig.ch/fileadmin/webcams/laucherenstoeckli/fuederegg.jpg",
                webPageUrl = "https://www.hoch-ybrig.ch/winter/webcams/"
            )
        ),
        "ch_graechen" to listOf(
            roundshotMediumWebcam(
                id = "ch_graechen_hannigalp",
                name = "Hannigalp",
                elevationMeters = 2114,
                camKey = "1498",
                webPageUrl = "https://www.graechen.ch/en/webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_graechen_furggen",
                name = "Furggen",
                elevationMeters = 2384,
                camKey = "1482",
                webPageUrl = "https://www.graechen.ch/en/webcams"
            )
        ),
        "ch_lauchernalp" to listOf(
            feratelWebcam(
                id = "ch_lauchernalp_hockenhorngrat",
                name = "Hockenhorngrat",
                elevationMeters = 3111,
                serverBucket = 37,
                camId = 4219,
                webPageUrl = "https://www.loetschental.ch/en/webcams"
            ),
            feratelWebcam(
                id = "ch_lauchernalp_wiler",
                name = "Wiler–Lauchernalp Bergstation",
                elevationMeters = 1969,
                serverBucket = 38,
                camId = 4220,
                webPageUrl = "https://www.loetschental.ch/en/webcams"
            )
        ),
        // Zermatt Roundshot uses bare https://backend.roundshot.com/cams/<id> (returns 403 on /medium)
        "ch_zermatt" to listOf(
            roundshotBareWebcam(
                id = "ch_zermatt_glacier_paradise",
                name = "Matterhorn Glacier Paradise",
                elevationMeters = 3883,
                camKey = "964",
                webPageUrl = "https://www.matterhornparadise.ch/en/information/webcams"
            ),
            roundshotBareWebcam(
                id = "ch_zermatt_riffelberg",
                name = "Riffelberg",
                elevationMeters = 2582,
                camKey = "1048",
                webPageUrl = "https://www.matterhornparadise.ch/en/information/webcams"
            )
        ),
        "ch_flims_laax" to listOf(
            roundshotMediumWebcam(
                id = "ch_laax_crap_masegn",
                name = "Crap Masegn",
                elevationMeters = 2477,
                camKey = "46",
                webPageUrl = "https://www.laax.com/en/info/webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_laax_la_siala",
                name = "La Siala",
                elevationMeters = 2781,
                camKey = "433",
                webPageUrl = "https://www.laax.com/en/info/webcams"
            )
        ),
        "ch_adelboden_lenk" to listOf(
            roundshotMediumWebcam(
                id = "ch_adelboden_betelberg",
                name = "Betelberg / Leiterli (Lenk)",
                elevationMeters = 1943,
                camKey = "1313",
                webPageUrl = "https://www.adelboden-lenk.ch/en/Service/Webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_adelboden_tschentenalp",
                name = "Tschentenalp (Adelboden)",
                elevationMeters = 1940,
                camKey = "1376",
                webPageUrl = "https://www.adelboden-lenk.ch/en/Service/Webcams"
            )
        ),
        "ch_flumserberg" to listOf(
            roundshotMediumWebcam(
                id = "ch_flumserberg_maschgenkamm",
                name = "Maschgenkamm",
                elevationMeters = 2020,
                camKey = "1443",
                webPageUrl = "https://www.flumserberg.ch/en/information/Webcams"
            ),
            roundshotMediumWebcam(
                id = "ch_flumserberg_prodkamm",
                name = "Prodkamm",
                elevationMeters = 1939,
                camKey = "1486",
                webPageUrl = "https://www.flumserberg.ch/en/information/Webcams"
            )
        )
    )

    fun webcamsForResort(resortId: String?): List<ResortWebcam> {
        if (resortId.isNullOrBlank()) return emptyList()
        return WEBCAMS_BY_RESORT_ID[resortId.trim()].orEmpty()
    }
}
