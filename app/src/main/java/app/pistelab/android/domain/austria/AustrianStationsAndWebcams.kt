package app.pistelab.android.domain.austria

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam

/**
 * Known webcam hosting/provider categories across Slovakia, Czechia, and Austria used for
 * mandatory provider attribution and display rules (such as 16:9 non-cropped rendering for
 * `foto-webcam.eu`).
 */
enum class WebcamSourceProvider {
    TMR,
    CHMU,
    HOLIDAYINFO,
    FOTO_WEBCAM_EU,
    FERATEL,
    PANOMAX,
    ROUNDSHOT,
    RESORT_OFFICIAL
}

/**
 * Pure-Kotlin registry of all 31 verified GeoSphere Austria TAWES alpine weather stations
 * (`dataset.api.hub.geosphere.at`, CC BY 4.0) and verified Variant A Austrian ski resort webcams
 * (`foto-webcam.eu`, Feratel, Panomax, TMR Muttereralm, and direct resort HTTPS JPEG snapshots).
 *
 * Strictly SI units (`m` elevation/distances) with zero `android.*` dependencies.
 */
object AustrianStationsAndWebcams {

    // Austrian Alps geographic bounds (excludes CZ Šumava/Lipno north of 48.20°N and IT South Tyrol)
    private const val AT_MIN_LAT = 46.37
    private const val AT_MAX_LAT = 48.20
    private const val AT_MIN_LON = 9.53
    private const val AT_MAX_LON = 16.25
    private const val MAX_STATION_PROXIMITY_METERS = 65_000.0

    const val GEOSPHERE_ATTRIBUTION = "GeoSphere Austria (CC BY 4.0)"
    const val LWD_TIROL_ATTRIBUTION = "LWD Tirol (CC BY 4.0)"
    const val FOTO_WEBCAM_EU_ATTRIBUTION = "www.foto-webcam.eu"
    const val FERATEL_ATTRIBUTION = "Feratel"
    const val PANOMAX_ATTRIBUTION = "Panomax"
    const val ROUNDSHOT_ATTRIBUTION = "Roundshot"

    // -------------------------------------------------------------------------
    // Official GeoSphere Austria TAWES Alpine Stations (31 verified stations across AT-02..AT-08)
    // -------------------------------------------------------------------------

    // Tirol (AT-07) — 8 stations
    val STATION_BRUNNENKOGEL = GeoSphereStationSpec(
        stationId = "11318",
        name = "Brunnenkogel / Ötztaler Alpen",
        elevationMeters = 3437,
        latitude = 46.91278,
        longitude = 10.86167,
        stateCode = "AT-07"
    )
    val STATION_PITZTALER_GLETSCHER = GeoSphereStationSpec(
        stationId = "11316",
        name = "Pitztaler Gletscher",
        elevationMeters = 2864,
        latitude = 46.92694,
        longitude = 10.87917,
        stateCode = "AT-07"
    )
    val STATION_ISCHGL_IDALPE = GeoSphereStationSpec(
        stationId = "11310",
        name = "Ischgl / Idalpe",
        elevationMeters = 2327,
        latitude = 46.98250,
        longitude = 10.31722,
        stateCode = "AT-07"
    )
    val STATION_PATSCHERKOFEL = GeoSphereStationSpec(
        stationId = "11126",
        name = "Patscherkofel",
        elevationMeters = 2251,
        latitude = 47.20889,
        longitude = 11.46222,
        stateCode = "AT-07"
    )
    val STATION_GALZIG = GeoSphereStationSpec(
        stationId = "11110",
        name = "Galzig",
        elevationMeters = 2079,
        latitude = 47.12972,
        longitude = 10.23028,
        stateCode = "AT-07"
    )
    val STATION_OBERGURGL = GeoSphereStationSpec(
        stationId = "11127",
        name = "Obergurgl",
        elevationMeters = 1941,
        latitude = 46.86694,
        longitude = 11.02444,
        stateCode = "AT-07"
    )
    val STATION_HAHNENKAMM = GeoSphereStationSpec(
        stationId = "11135",
        name = "Hahnenkamm / Ehrenbachhöhe",
        elevationMeters = 1794,
        latitude = 47.41833,
        longitude = 12.35917,
        stateCode = "AT-07"
    )
    val STATION_HINTERTUX = GeoSphereStationSpec(
        stationId = "11250",
        name = "Hintertux / Zillertal",
        elevationMeters = 1505,
        latitude = 47.10639,
        longitude = 11.67500,
        stateCode = "AT-07"
    )

    // Salzburg (AT-05) — 6 stations
    val STATION_SONNBLICK = GeoSphereStationSpec(
        stationId = "11343",
        name = "Sonnblick",
        elevationMeters = 3109,
        latitude = 47.05417,
        longitude = 12.95750,
        stateCode = "AT-05"
    )
    val STATION_RUDOLFSHUETTE = GeoSphereStationSpec(
        stationId = "11138",
        name = "Rudolfshütte-Alpinzentrum",
        elevationMeters = 2317,
        latitude = 47.13500,
        longitude = 12.62583,
        stateCode = "AT-05"
    )
    val STATION_SCHMITTENHOEHE = GeoSphereStationSpec(
        stationId = "11340",
        name = "Schmittenhöhe",
        elevationMeters = 1956,
        latitude = 47.32861,
        longitude = 12.73806,
        stateCode = "AT-05"
    )
    val STATION_OBERTAUERN = GeoSphereStationSpec(
        stationId = "11149",
        name = "Obertauern",
        elevationMeters = 1772,
        latitude = 47.24889,
        longitude = 13.55972,
        stateCode = "AT-05"
    )
    val STATION_LOFERER_ALM = GeoSphereStationSpec(
        stationId = "11337",
        name = "Loferer Alm",
        elevationMeters = 1619,
        latitude = 47.59778,
        longitude = 12.64611,
        stateCode = "AT-05"
    )
    val STATION_SAALBACH = GeoSphereStationSpec(
        stationId = "11366",
        name = "Saalbach",
        elevationMeters = 975,
        latitude = 47.38778,
        longitude = 12.64833,
        stateCode = "AT-05"
    )

    // Vorarlberg (AT-08) — 4 stations
    val STATION_VALLUGA = GeoSphereStationSpec(
        stationId = "11124",
        name = "Valluga",
        elevationMeters = 2805,
        latitude = 47.15750,
        longitude = 10.21278,
        stateCode = "AT-08"
    )
    val STATION_LATERNS_GAPFOHL = GeoSphereStationSpec(
        stationId = "11251",
        name = "Laterns / Gapfohl",
        elevationMeters = 1559,
        latitude = 47.27500,
        longitude = 9.76000,
        stateCode = "AT-08"
    )
    val STATION_WARTH = GeoSphereStationSpec(
        stationId = "11308",
        name = "Warth",
        elevationMeters = 1478,
        latitude = 47.25583,
        longitude = 10.18611,
        stateCode = "AT-08"
    )
    val STATION_GASCHURN = GeoSphereStationSpec(
        stationId = "11108",
        name = "Gaschurn",
        elevationMeters = 985,
        latitude = 46.98028,
        longitude = 10.03167,
        stateCode = "AT-08"
    )

    // Oberösterreich (AT-04) — 3 stations
    val STATION_DACHSTEIN_HUNERKOGEL = GeoSphereStationSpec(
        stationId = "11267",
        name = "Dachstein-Hunerkogel",
        elevationMeters = 2700,
        latitude = 47.46778,
        longitude = 13.62639,
        stateCode = "AT-04"
    )
    val STATION_DACHSTEIN_SCHLADMINGER = GeoSphereStationSpec(
        stationId = "11268",
        name = "Dachstein-Schladminger Gletscher",
        elevationMeters = 2520,
        latitude = 47.47444,
        longitude = 13.63250,
        stateCode = "AT-04"
    )
    val STATION_FEUERKOGEL = GeoSphereStationSpec(
        stationId = "11155",
        name = "Feuerkogel",
        elevationMeters = 1618,
        latitude = 47.81667,
        longitude = 13.71778,
        stateCode = "AT-04"
    )

    // Steiermark (AT-06) — 4 stations
    val STATION_SCHOECKL = GeoSphereStationSpec(
        stationId = "11241",
        name = "Schöckl",
        elevationMeters = 1443,
        latitude = 47.19861,
        longitude = 15.46639,
        stateCode = "AT-06"
    )
    val STATION_STOLZALPE = GeoSphereStationSpec(
        stationId = "11363",
        name = "Stolzalpe",
        elevationMeters = 1291,
        latitude = 47.12306,
        longitude = 14.18833,
        stateCode = "AT-06"
    )
    val STATION_PRAEBICHL = GeoSphereStationSpec(
        stationId = "11161",
        name = "Präbichl",
        elevationMeters = 1215,
        latitude = 47.52167,
        longitude = 14.95417,
        stateCode = "AT-06"
    )
    val STATION_RAMSAU_DACHSTEIN = GeoSphereStationSpec(
        stationId = "11351",
        name = "Ramsau / Dachstein",
        elevationMeters = 1207,
        latitude = 47.42528,
        longitude = 13.63417,
        stateCode = "AT-06"
    )

    // Kärnten (AT-02) — 4 stations
    val STATION_VILLACHER_ALPE = GeoSphereStationSpec(
        stationId = "11265",
        name = "Villacher Alpe",
        elevationMeters = 2117,
        latitude = 46.60361,
        longitude = 13.67278,
        stateCode = "AT-02"
    )
    val STATION_KATSCHBERG = GeoSphereStationSpec(
        stationId = "11349",
        name = "Katschberg",
        elevationMeters = 1635,
        latitude = 47.06056,
        longitude = 13.61472,
        stateCode = "AT-02"
    )
    val STATION_KANZELHOEHE = GeoSphereStationSpec(
        stationId = "11216",
        name = "Kanzelhöhe",
        elevationMeters = 1520,
        latitude = 46.67722,
        longitude = 13.90194,
        stateCode = "AT-02"
    )
    val STATION_FLATTNITZ = GeoSphereStationSpec(
        stationId = "11222",
        name = "Flattnitz",
        elevationMeters = 1437,
        latitude = 46.94083,
        longitude = 14.03611,
        stateCode = "AT-02"
    )

    // Niederösterreich (AT-03) — 2 stations
    val STATION_RAX_SEILBAHN = GeoSphereStationSpec(
        stationId = "11180",
        name = "Rax / Seilbahn-Bergstation",
        elevationMeters = 1547,
        latitude = 47.71750,
        longitude = 15.77861,
        stateCode = "AT-03"
    )
    val STATION_SEMMERING_PASS = GeoSphereStationSpec(
        stationId = "11383",
        name = "Semmering / Pass",
        elevationMeters = 988,
        latitude = 47.63333,
        longitude = 15.82833,
        stateCode = "AT-03"
    )

    val ALL_GEOSPHERE_STATIONS: List<GeoSphereStationSpec> = listOf(
        // Tirol (8)
        STATION_BRUNNENKOGEL,
        STATION_PITZTALER_GLETSCHER,
        STATION_ISCHGL_IDALPE,
        STATION_PATSCHERKOFEL,
        STATION_GALZIG,
        STATION_OBERGURGL,
        STATION_HAHNENKAMM,
        STATION_HINTERTUX,
        // Salzburg (6)
        STATION_SONNBLICK,
        STATION_RUDOLFSHUETTE,
        STATION_SCHMITTENHOEHE,
        STATION_OBERTAUERN,
        STATION_LOFERER_ALM,
        STATION_SAALBACH,
        // Vorarlberg (4)
        STATION_VALLUGA,
        STATION_LATERNS_GAPFOHL,
        STATION_WARTH,
        STATION_GASCHURN,
        // Oberösterreich (3)
        STATION_DACHSTEIN_HUNERKOGEL,
        STATION_DACHSTEIN_SCHLADMINGER,
        STATION_FEUERKOGEL,
        // Steiermark (4)
        STATION_SCHOECKL,
        STATION_STOLZALPE,
        STATION_PRAEBICHL,
        STATION_RAMSAU_DACHSTEIN,
        // Kärnten (4)
        STATION_VILLACHER_ALPE,
        STATION_KATSCHBERG,
        STATION_KANZELHOEHE,
        STATION_FLATTNITZ,
        // Niederösterreich (2)
        STATION_RAX_SEILBAHN,
        STATION_SEMMERING_PASS
    )

    val GEOSPHERE_STATIONS_BY_ID: Map<String, GeoSphereStationSpec> =
        ALL_GEOSPHERE_STATIONS.associateBy { it.stationId }

    /**
     * Returns `true` when ([latitude], [longitude]) falls within the Austrian Alps envelope and
     * within 65 km of a verified GeoSphere Austria alpine station.
     */
    fun isInAustrianAlps(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude !in AT_MIN_LAT..AT_MAX_LAT || longitude !in AT_MIN_LON..AT_MAX_LON) {
            return false
        }
        if (longitude < 12.15 && latitude < 46.78) {
            return false
        }
        return ALL_GEOSPHERE_STATIONS.any { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude) <= MAX_STATION_PROXIMITY_METERS
        }
    }

    /**
     * Resolves up to [maxCount] relevant GeoSphere Austria TAWES alpine stations using
     * [preferredIds] first, falling back to GPS proximity within the Austrian Alps.
     */
    fun resolveGeoSphereStations(
        preferredIds: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3
    ): List<GeoSphereStationSpec> {
        if (maxCount <= 0) return emptyList()
        if (preferredIds.isNotEmpty()) {
            val matched = preferredIds
                .mapNotNull { GEOSPHERE_STATIONS_BY_ID[it.trim()] }
                .distinctBy { it.stationId }
                .take(maxCount)
            if (matched.isNotEmpty()) return matched
        }
        if (!isInAustrianAlps(latitude, longitude)) return emptyList()
        val lat = latitude!!
        val lon = longitude!!
        return ALL_GEOSPHERE_STATIONS
            .map { st ->
                st to GeoMath.haversineDistanceMeters(lat, lon, st.latitude, st.longitude)
            }
            .filter { (_, dist) -> dist <= MAX_STATION_PROXIMITY_METERS }
            .sortedBy { it.second }
            .take(maxCount)
            .map { it.first }
    }

    // -------------------------------------------------------------------------
    // Webcam Provider Detection & Helpers
    // -------------------------------------------------------------------------

    fun isFotoWebcamEu(webcam: ResortWebcam): Boolean =
        webcam.previewImageUrl.contains("foto-webcam.eu", ignoreCase = true) ||
            webcam.webPageUrl.contains("foto-webcam.eu", ignoreCase = true)

    fun detectWebcamProvider(webcam: ResortWebcam): WebcamSourceProvider {
        val url = webcam.previewImageUrl
        val page = webcam.webPageUrl
        return when {
            isFotoWebcamEu(webcam) -> WebcamSourceProvider.FOTO_WEBCAM_EU
            url.contains("feratel.com", ignoreCase = true) -> WebcamSourceProvider.FERATEL
            url.contains("panomax.com", ignoreCase = true) -> WebcamSourceProvider.PANOMAX
            url.contains("roundshot.com", ignoreCase = true) ||
                page.contains("roundshot.com", ignoreCase = true) -> WebcamSourceProvider.ROUNDSHOT
            url.contains("holidayinfo.cz", ignoreCase = true) -> WebcamSourceProvider.HOLIDAYINFO
            url.contains("chmi.cz", ignoreCase = true) -> WebcamSourceProvider.CHMU
            url.contains("meteo.tmr.sk", ignoreCase = true) ||
                url.contains("laravel.muttereralm.at", ignoreCase = true) ||
                url.contains("laravel.jasna.sk", ignoreCase = true) ||
                url.contains("laravel.vt.sk", ignoreCase = true) ||
                url.contains("laravel.moelltaler-gletscher.at", ignoreCase = true) ||
                page.contains("gopass", ignoreCase = true) -> WebcamSourceProvider.TMR
            else -> WebcamSourceProvider.RESORT_OFFICIAL
        }
    }

    fun detectWebcamProviders(webcams: List<ResortWebcam>): Set<WebcamSourceProvider> {
        if (webcams.isEmpty()) return emptySet()
        val providers = LinkedHashSet<WebcamSourceProvider>(webcams.size)
        for (cam in webcams) {
            providers.add(detectWebcamProvider(cam))
        }
        return providers
    }

    // -------------------------------------------------------------------------
    // Verified Variant A Austrian Webcams (Binary-Verified HTTPS JPEGs)
    // -------------------------------------------------------------------------

    private fun fotoWebcam(
        slug: String,
        name: String,
        elevationMeters: Int
    ): ResortWebcam = ResortWebcam(
        id = "at_fw_$slug",
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://www.foto-webcam.eu/webcam/$slug/current/720.jpg",
        webPageUrl = "https://www.foto-webcam.eu/webcam/$slug/"
    )

    private fun feratelWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        camId: Int,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://wtvpict.feratel.com/picture/38/$camId.jpeg?design=v5&dcsdesign=feratel4",
        webPageUrl = webPageUrl
    )

    val WEBCAMS_BY_RESORT_ID: Map<String, List<ResortWebcam>> = mapOf(
        "at_stuhleck" to emptyList(),
        "at_semmering" to emptyList(),
        "at_hochkar" to listOf(
            fotoWebcam("hochkar", "Hochkar", 1770)
        ),
        "at_oetscher" to listOf(
            feratelWebcam(
                id = "at_oetscher_5008",
                name = "Lackenhof am Ötscher",
                elevationMeters = 1420,
                camId = 5008,
                webPageUrl = "https://www.oetscher.at/webcams"
            )
        ),
        "at_schladming_dachstein" to listOf(
            feratelWebcam(
                id = "at_schladming_5420",
                name = "Planai Bergstation",
                elevationMeters = 1894,
                camId = 5420,
                webPageUrl = "https://www.planai.at/de/aktuelles/webcams"
            ),
            fotoWebcam("gjaidstein", "Dachstein – Gjaidstein", 2700),
            fotoWebcam("hotel-lindenhof", "Ramsau am Dachstein", 1150)
        ),
        "at_kreischberg" to listOf(
            feratelWebcam(
                id = "at_kreischberg_5408",
                name = "Kreischberg",
                elevationMeters = 1800,
                camId = 5408,
                webPageUrl = "https://www.kreischberg.at/aktuell/webcams/"
            )
        ),
        "at_obertauern" to listOf(
            fotoWebcam("obertauern2", "Obertauern – Seekarspitz", 2313),
            fotoWebcam("obertauern3", "Obertauern – Seekarhaus", 1797)
        ),
        "at_dachstein_west" to listOf(
            feratelWebcam(
                id = "at_dachstein_west_5131",
                name = "Dachstein West",
                elevationMeters = 1450,
                camId = 5131,
                webPageUrl = "https://www.dachstein.at/de/aktuelles/webcams"
            )
        ),
        "at_hinterstoder" to emptyList(),
        "at_snow_space_salzburg" to listOf(
            feratelWebcam(
                id = "at_snow_space_5216",
                name = "Snow Space Salzburg – Flachau",
                elevationMeters = 1700,
                camId = 5216,
                webPageUrl = "https://www.snow-space.com/en/winter/live-info/webcams"
            ),
            fotoWebcam("hochkoenig", "Ski amadé – Hochkönig", 1900)
        ),
        "at_saalbach" to listOf(
            ResortWebcam(
                id = "at_saalbach_1290",
                name = "Saalbach Hinterglemm",
                elevationMeters = 1900,
                previewImageUrl = "https://www.saalbach.com/var/tmp/webcams/1290/1440-1080.jpg",
                webPageUrl = "https://www.saalbach.com/en/live-info/webcams"
            ),
            fotoWebcam("asitz", "Leogang – Asitz", 1762)
        ),
        "at_kitzsteinhorn" to listOf(
            feratelWebcam(
                id = "at_kitzsteinhorn_5237",
                name = "Kitzsteinhorn – Alpincenter",
                elevationMeters = 2450,
                camId = 5237,
                webPageUrl = "https://www.kitzsteinhorn.at/en/live-info/webcams"
            )
        ),
        "at_zell_am_see" to listOf(
            fotoWebcam("zellamsee", "Zell am See – Schmittenhöhe", 1965),
            feratelWebcam(
                id = "at_zell_kitzsteinhorn_5237",
                name = "Kitzsteinhorn – Alpincenter",
                elevationMeters = 2450,
                camId = 5237,
                webPageUrl = "https://www.zellamsee-kaprun.com/en/region/webcams"
            )
        ),
        "at_kitzski" to listOf(
            fotoWebcam("starthaus-hahnenkamm", "Hahnenkamm – Starthaus", 1665),
            fotoWebcam("passthurn", "Pass Thurn – KitzSki", 1274),
            feratelWebcam(
                id = "at_kitzski_5604",
                name = "Kitzbühel – KitzSki",
                elevationMeters = 1712,
                camId = 5604,
                webPageUrl = "https://www.kitzski.at/en/ski-area-tirol/info/webcams.html"
            )
        ),
        "at_soelden" to listOf(
            fotoWebcam("hackelhuette", "Sölden – Hackelhuette", 2100),
            fotoWebcam("hintereisferner1", "Ötztal – Hintereisferner", 3026)
        ),
        "at_ischgl" to listOf(
            ResortWebcam(
                id = "at_ischgl_100178351",
                name = "Ischgl – Idalp",
                elevationMeters = 2320,
                previewImageUrl = "https://www.ischgl.com/var/webcams/100178351.jpg",
                webPageUrl = "https://www.ischgl.com/en/More/Webcams"
            ),
            ResortWebcam(
                id = "at_ischgl_100007712",
                name = "Ischgl – Silvretta Arena",
                elevationMeters = 2620,
                previewImageUrl = "https://www.ischgl.com/var/webcams/100007712-thumbnail-1920x570.jpg",
                webPageUrl = "https://www.ischgl.com/en/More/Webcams"
            )
        ),
        "at_ski_arlberg" to listOf(
            fotoWebcam("st-anton", "St. Anton – Galzig", 2085),
            fotoWebcam("ruefikopf", "Lech – Rüfikopf", 2350),
            feratelWebcam(
                id = "at_arlberg_5691",
                name = "Ski Arlberg – Galzig",
                elevationMeters = 2085,
                camId = 5691,
                webPageUrl = "https://www.skiarlberg.at/en/live-info/webcams"
            )
        ),
        "at_zillertal_arena" to listOf(
            ResortWebcam(
                id = "at_zillertal_panomax_161",
                name = "Zillertal Arena – Panorama",
                elevationMeters = 2200,
                previewImageUrl = "https://live-image.panomax.com/cams/161/recent_default.jpg",
                webPageUrl = "https://www.zillertalarena.com/en/winter/webcams/"
            ),
            feratelWebcam(
                id = "at_zillertal_5214",
                name = "Zillertal Arena",
                elevationMeters = 2000,
                camId = 5214,
                webPageUrl = "https://www.zillertalarena.com/en/winter/webcams/"
            )
        ),
        "at_hintertux" to listOf(
            fotoWebcam("tuxertal", "Tuxertal – Hintertux", 1500),
            fotoWebcam("mayrhofen", "Zillertal – Mayrhofen", 1700)
        ),
        "at_nassfeld" to listOf(
            feratelWebcam(
                id = "at_nassfeld_5030",
                name = "Nassfeld",
                elevationMeters = 1900,
                camId = 5030,
                webPageUrl = "https://www.nassfeld.at/en/Service/Webcams"
            )
        ),
        "at_skiwelt" to listOf(
            ResortWebcam(
                id = "at_skiwelt_holzalm",
                name = "SkiWelt – Brixen Holzalm",
                elevationMeters = 1450,
                previewImageUrl = "https://webcams.skiwelt.at/brixen/image/holzalm.jpg",
                webPageUrl = "https://www.skiwelt.at/en/webcams.html"
            ),
            ResortWebcam(
                id = "at_skiwelt_panomax_1571",
                name = "SkiWelt – Panorama",
                elevationMeters = 1829,
                previewImageUrl = "https://live-image.panomax.com/cams/1571/recent_default.jpg",
                webPageUrl = "https://www.skiwelt.at/en/webcams.html"
            ),
            fotoWebcam("wilder-kaiser", "Wilder Kaiser", 1550)
        ),
        "at_moelltaler" to listOf(
            fotoWebcam("gletscher-schareck", "Mölltaler Gletscher – Schareck", 3123),
            fotoWebcam("gletscher-sued", "Mölltaler Gletscher – Eissee", 2800),
            fotoWebcam("gletscher-nord", "Mölltaler Gletscher – Panorama", 3123)
        ),
        "at_ankogel" to listOf(
            fotoWebcam("ankogel-nord", "Ankogel – Bergstation Nord", 2636),
            fotoWebcam("ankogel-sued", "Ankogel – Süd", 2636)
        ),
        "at_muttereralm" to listOf(
            ResortWebcam(
                id = "at_muttereralm_2335",
                name = "Muttereralm – Bergstation",
                elevationMeters = 1608,
                previewImageUrl = "https://laravel.muttereralm.at/camera-snapshot/muttereralm/2335.jpg",
                webPageUrl = "https://www.muttereralm.at/en/webcams/"
            ),
            ResortWebcam(
                id = "at_muttereralm_2337",
                name = "Muttereralm – Piste",
                elevationMeters = 1400,
                previewImageUrl = "https://laravel.muttereralm.at/camera-snapshot/muttereralm/2337.jpg",
                webPageUrl = "https://www.muttereralm.at/en/webcams/"
            )
        )
    )

    fun webcamsForResort(resortId: String?): List<ResortWebcam> {
        if (resortId.isNullOrBlank()) return emptyList()
        return WEBCAMS_BY_RESORT_ID[resortId.trim()].orEmpty()
    }
}
