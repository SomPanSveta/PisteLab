package app.pistelab.android.domain.poland

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam

/**
 * Pure-Kotlin registry of 37 verified active IMGW-PIB mountain & ski-region weather stations
 * (`danepubliczne.imgw.pl`, public Open Data) and binary-verified HTTPS JPEG webcams across
 * Polish ski resorts (Tatry/Podhale, Pieniny, Beskidy, Sudety/Karkonosze).
 *
 * Strictly SI units (`m` elevations/distances) with zero `android.*` dependencies.
 */
object PolishStationsAndWebcams {

    private const val PL_MIN_LAT = 49.00
    private const val PL_MAX_LAT = 51.20
    private const val PL_MIN_LON = 14.80
    private const val PL_MAX_LON = 22.90
    private const val MAX_STATION_PROXIMITY_METERS = 75_000.0

    const val IMGW_ATTRIBUTION = "IMGW-PIB (danepubliczne.imgw.pl)"
    private const val WEBCAMERA_THUMB_BASE = "https://imageserver.webcamera.pl/miniaturki/"

    // -------------------------------------------------------------------------
    // Official IMGW-PIB Mountain & Ski-Region Stations (37 active T+W stations)
    // -------------------------------------------------------------------------

    // Tatry & Podhale (10)
    val STATION_KASPROWY_WIERCH = ImgwStationSpec(
        id = "349190650",
        meteoCode = "349190650",
        synopId = "12650",
        name = "Kasprowy Wierch",
        region = "Tatry & Podhale",
        elevationMeters = 1990,
        latitude = 49.2325,
        longitude = 19.9819
    )
    val STATION_DOLINA_PIECIU_STAWOW = ImgwStationSpec(
        id = "249200550",
        meteoCode = "249200550",
        synopId = null,
        name = "Dolina Pięciu Stawów",
        region = "Tatry & Podhale",
        elevationMeters = 1674,
        latitude = 49.2136,
        longitude = 20.0478
    )
    val STATION_HALA_GASIENICOWA = ImgwStationSpec(
        id = "349200628",
        meteoCode = "349200628",
        synopId = null,
        name = "Hala Gąsienicowa",
        region = "Tatry & Podhale",
        elevationMeters = 1523,
        latitude = 49.2439,
        longitude = 20.0058
    )
    val STATION_MORSKIE_OKO = ImgwStationSpec(
        id = "249200910",
        meteoCode = "249200910",
        synopId = null,
        name = "Morskie Oko",
        region = "Tatry & Podhale",
        elevationMeters = 1400,
        latitude = 49.2011,
        longitude = 20.0714
    )
    val STATION_POLANA_CHOCHOLOWSKA = ImgwStationSpec(
        id = "249190670",
        meteoCode = "249190670",
        synopId = null,
        name = "Polana Chochołowska",
        region = "Tatry & Podhale",
        elevationMeters = 1145,
        latitude = 49.2369,
        longitude = 19.7886
    )
    val STATION_GUBALOWKA = ImgwStationSpec(
        id = "249190780",
        meteoCode = "249190780",
        synopId = null,
        name = "Gubałówka",
        region = "Tatry & Podhale",
        elevationMeters = 1123,
        latitude = 49.3056,
        longitude = 19.9297
    )
    val STATION_HALA_ORNAK = ImgwStationSpec(
        id = "249190680",
        meteoCode = "249190680",
        synopId = null,
        name = "Hala Ornak",
        region = "Tatry & Podhale",
        elevationMeters = 1109,
        latitude = 49.2292,
        longitude = 19.8594
    )
    val STATION_BUKOWINA_TATRZANSKA = ImgwStationSpec(
        id = "249200480",
        meteoCode = "249200480",
        synopId = null,
        name = "Bukowina Tatrzańska",
        region = "Tatry & Podhale",
        elevationMeters = 902,
        latitude = 49.3375,
        longitude = 20.0983
    )
    val STATION_ZAKOPANE = ImgwStationSpec(
        id = "349190625",
        meteoCode = "349190625",
        synopId = "12625",
        name = "Zakopane",
        region = "Tatry & Podhale",
        elevationMeters = 852,
        latitude = 49.2939,
        longitude = 19.9603
    )
    val STATION_PORONIN = ImgwStationSpec(
        id = "249200930",
        meteoCode = "249200930",
        synopId = null,
        name = "Poronin",
        region = "Tatry & Podhale",
        elevationMeters = 776,
        latitude = 49.3303,
        longitude = 20.0353
    )

    // Karkonosze & Sudety (8)
    val STATION_SNIEZKA = ImgwStationSpec(
        id = "350150510",
        meteoCode = "350150510",
        synopId = "12510",
        name = "Śnieżka",
        region = "Karkonosze & Sudety",
        elevationMeters = 1603,
        latitude = 50.7364,
        longitude = 15.7397
    )
    val STATION_SNIEZNIK = ImgwStationSpec(
        id = "250160970",
        meteoCode = "250160970",
        synopId = null,
        name = "Śnieżnik",
        region = "Karkonosze & Sudety",
        elevationMeters = 1218,
        latitude = 50.2083,
        longitude = 16.8325
    )
    val STATION_JAKUSZYCE = ImgwStationSpec(
        id = "250150170",
        meteoCode = "250150170",
        synopId = null,
        name = "Jakuszyce",
        region = "Karkonosze & Sudety",
        elevationMeters = 855,
        latitude = 50.8231,
        longitude = 15.4419
    )
    val STATION_SZKLARSKA_POREBA = ImgwStationSpec(
        id = "250150150",
        meteoCode = "250150150",
        synopId = null,
        name = "Szklarska Poręba",
        region = "Karkonosze & Sudety",
        elevationMeters = 648,
        latitude = 50.8344,
        longitude = 15.5292
    )
    val STATION_SWIERADOW_ZDROJ = ImgwStationSpec(
        id = "250150530",
        meteoCode = "250150530",
        synopId = null,
        name = "Świeradów-Zdrój II",
        region = "Karkonosze & Sudety",
        elevationMeters = 595,
        latitude = 50.9058,
        longitude = 15.3256
    )
    val STATION_KARPACZ = ImgwStationSpec(
        id = "250150220",
        meteoCode = "250150220",
        synopId = null,
        name = "Karpacz",
        region = "Karkonosze & Sudety",
        elevationMeters = 567,
        latitude = 50.7789,
        longitude = 15.7694
    )
    val STATION_KLODZKO = ImgwStationSpec(
        id = "350160520",
        meteoCode = "350160520",
        synopId = "12520",
        name = "Kłodzko",
        region = "Karkonosze & Sudety",
        elevationMeters = 356,
        latitude = 50.4369,
        longitude = 16.6142
    )
    val STATION_JELENIA_GORA = ImgwStationSpec(
        id = "350150500",
        meteoCode = "350150500",
        synopId = "12500",
        name = "Jelenia Góra",
        region = "Karkonosze & Sudety",
        elevationMeters = 342,
        latitude = 50.9003,
        longitude = 15.7889
    )

    // Beskidy, Gorce & Pieniny (14)
    val STATION_TURBACZ = ImgwStationSpec(
        id = "249200270",
        meteoCode = "249200270",
        synopId = null,
        name = "Turbacz",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 1273,
        latitude = 49.5447,
        longitude = 20.1181
    )
    val STATION_MARKOWE_SZCZAWINY = ImgwStationSpec(
        id = "249190390",
        meteoCode = "249190390",
        synopId = null,
        name = "Markowe Szczawiny (Babia Góra)",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 1193,
        latitude = 49.5875,
        longitude = 19.5164
    )
    val STATION_JAWORZYNA_KRYNICKA = ImgwStationSpec(
        id = "249200440",
        meteoCode = "249200440",
        synopId = null,
        name = "Jaworzyna Krynicka",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 1110,
        latitude = 49.4178,
        longitude = 20.8953
    )
    val STATION_LUBON_WIELKI = ImgwStationSpec(
        id = "249190320",
        meteoCode = "249190320",
        synopId = null,
        name = "Luboń Wielki",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 1021,
        latitude = 49.6533,
        longitude = 19.9922
    )
    val STATION_OBIDOWA = ImgwStationSpec(
        id = "249190520",
        meteoCode = "249190520",
        synopId = null,
        name = "Obidowa",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 805,
        latitude = 49.5442,
        longitude = 19.9686
    )
    val STATION_ISTEBNA_KUBALONKA = ImgwStationSpec(
        id = "249180260",
        meteoCode = "249180260",
        synopId = null,
        name = "Istebna-Kubalonka",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 780,
        latitude = 49.6036,
        longitude = 18.9011
    )
    val STATION_ZAWOJA = ImgwStationSpec(
        id = "249190350",
        meteoCode = "249190350",
        synopId = null,
        name = "Zawoja",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 697,
        latitude = 49.6117,
        longitude = 19.5186
    )
    val STATION_KORBIELOW = ImgwStationSpec(
        id = "249190440",
        meteoCode = "249190440",
        synopId = null,
        name = "Korbielów",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 650,
        latitude = 49.5686,
        longitude = 19.3483
    )
    val STATION_KRYNICA = ImgwStationSpec(
        id = "249200470",
        meteoCode = "249200470",
        synopId = null,
        name = "Krynica",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 594,
        latitude = 49.4078,
        longitude = 20.9608
    )
    val STATION_SZCZYRK = ImgwStationSpec(
        id = "249180210",
        meteoCode = "249180210",
        synopId = null,
        name = "Szczyrk",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 593,
        latitude = 49.7056,
        longitude = 19.0214
    )
    val STATION_TYLICZ = ImgwStationSpec(
        id = "249210260",
        meteoCode = "249210260",
        synopId = null,
        name = "Tylicz",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 585,
        latitude = 49.3922,
        longitude = 21.0089
    )
    val STATION_WISLA = ImgwStationSpec(
        id = "249180230",
        meteoCode = "249180230",
        synopId = null,
        name = "Wisła",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 430,
        latitude = 49.6547,
        longitude = 18.8614
    )
    val STATION_BIELSKO_BIALA = ImgwStationSpec(
        id = "349190600",
        meteoCode = "349190600",
        synopId = "12600",
        name = "Bielsko-Biała",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 396,
        latitude = 49.8067,
        longitude = 19.0022
    )
    val STATION_NOWY_SACZ = ImgwStationSpec(
        id = "349200660",
        meteoCode = "349200660",
        synopId = "12660",
        name = "Nowy Sącz",
        region = "Beskidy, Gorce & Pieniny",
        elevationMeters = 292,
        latitude = 49.6272,
        longitude = 20.6886
    )

    // Bieszczady (5)
    val STATION_POLONINA_WETLINSKA = ImgwStationSpec(
        id = "249220320",
        meteoCode = "249220320",
        synopId = null,
        name = "Połonina Wetlińska",
        region = "Bieszczady",
        elevationMeters = 1226,
        latitude = 49.1578,
        longitude = 22.5517
    )
    val STATION_WYZNIANSKI_WIERCH = ImgwStationSpec(
        id = "249220350",
        meteoCode = "249220350",
        synopId = null,
        name = "Wyżniański Wierch",
        region = "Bieszczady",
        elevationMeters = 913,
        latitude = 49.1219,
        longitude = 22.5858
    )
    val STATION_WOLOSATE = ImgwStationSpec(
        id = "249220340",
        meteoCode = "249220340",
        synopId = null,
        name = "Wołosate",
        region = "Bieszczady",
        elevationMeters = 752,
        latitude = 49.0642,
        longitude = 22.6858
    )
    val STATION_WETLINA = ImgwStationSpec(
        id = "249220310",
        meteoCode = "249220310",
        synopId = null,
        name = "Wetlina",
        region = "Bieszczady",
        elevationMeters = 708,
        latitude = 49.1447,
        longitude = 22.4719
    )
    val STATION_LESKO = ImgwStationSpec(
        id = "349220690",
        meteoCode = "349220690",
        synopId = "12690",
        name = "Lesko",
        region = "Bieszczady",
        elevationMeters = 420,
        latitude = 49.4664,
        longitude = 22.3417
    )

    val ALL_STATIONS: List<ImgwStationSpec> = listOf(
        STATION_KASPROWY_WIERCH,
        STATION_DOLINA_PIECIU_STAWOW,
        STATION_HALA_GASIENICOWA,
        STATION_MORSKIE_OKO,
        STATION_POLANA_CHOCHOLOWSKA,
        STATION_GUBALOWKA,
        STATION_HALA_ORNAK,
        STATION_BUKOWINA_TATRZANSKA,
        STATION_ZAKOPANE,
        STATION_PORONIN,
        STATION_SNIEZKA,
        STATION_SNIEZNIK,
        STATION_JAKUSZYCE,
        STATION_SZKLARSKA_POREBA,
        STATION_SWIERADOW_ZDROJ,
        STATION_KARPACZ,
        STATION_KLODZKO,
        STATION_JELENIA_GORA,
        STATION_TURBACZ,
        STATION_MARKOWE_SZCZAWINY,
        STATION_JAWORZYNA_KRYNICKA,
        STATION_LUBON_WIELKI,
        STATION_OBIDOWA,
        STATION_ISTEBNA_KUBALONKA,
        STATION_ZAWOJA,
        STATION_KORBIELOW,
        STATION_KRYNICA,
        STATION_SZCZYRK,
        STATION_TYLICZ,
        STATION_WISLA,
        STATION_BIELSKO_BIALA,
        STATION_NOWY_SACZ,
        STATION_POLONINA_WETLINSKA,
        STATION_WYZNIANSKI_WIERCH,
        STATION_WOLOSATE,
        STATION_WETLINA,
        STATION_LESKO
    )

    val STATIONS_BY_ID: Map<String, ImgwStationSpec> =
        ALL_STATIONS.associateBy { it.id }

    val STATIONS_BY_METEO_CODE: Map<String, ImgwStationSpec> =
        ALL_STATIONS.associateBy { it.meteoCode }

    val STATIONS_BY_SYNOP_ID: Map<String, ImgwStationSpec> =
        ALL_STATIONS.mapNotNull { st -> st.synopId?.let { it to st } }.toMap()

    fun isInPolishMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude !in PL_MIN_LAT..PL_MAX_LAT || longitude !in PL_MIN_LON..PL_MAX_LON) {
            return false
        }
        return ALL_STATIONS.any { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude) <= MAX_STATION_PROXIMITY_METERS
        }
    }

    /**
     * Returns up to [limit] nearest verified IMGW-PIB mountain/ski-region stations to ([lat], [lon]),
     * ordered by ascending geodesic distance.
     */
    fun findNearestStations(
        lat: Double,
        lon: Double,
        limit: Int = 3
    ): List<ImgwStationSpec> {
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
    ): List<ImgwStationSpec> {
        if (limit <= 0) return emptyList()
        if (preferredIds.isNotEmpty()) {
            val matched = preferredIds
                .mapNotNull { id ->
                    val trimmed = id.trim()
                    STATIONS_BY_ID[trimmed] ?: STATIONS_BY_METEO_CODE[trimmed] ?: STATIONS_BY_SYNOP_ID[trimmed]
                }
                .distinctBy { it.id }
                .take(limit)
            if (matched.isNotEmpty()) return matched
        }
        if (latitude == null || longitude == null) return emptyList()
        return findNearestStations(lat = latitude, lon = longitude, limit = limit)
    }

    // -------------------------------------------------------------------------
    // Binary-Verified HTTPS JPEG Polish Ski Resort Webcams
    // -------------------------------------------------------------------------

    private fun webcameraCam(
        id: String,
        name: String,
        elevationMeters: Int,
        imageFilename: String,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "$WEBCAMERA_THUMB_BASE$imageFilename",
        webPageUrl = webPageUrl
    )

    private fun pklWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        imageFilename: String,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://timelapse.pkl.pl/$imageFilename",
        webPageUrl = webPageUrl
    )

    val WEBCAMS_BY_RESORT_ID: Map<String, List<ResortWebcam>> = mapOf(
        "pl_szczyrk" to listOf(
            webcameraCam(
                id = "pl_szczyrk_skrzyczenska",
                name = "Hala Skrzyczeńska",
                elevationMeters = 1000,
                imageFilename = "tmr_cam_c488d9.jpg",
                webPageUrl = "https://www.szczyrkowski.pl/resort/kamery"
            ),
            webcameraCam(
                id = "pl_szczyrk_posrednia",
                name = "Hala Pośrednia",
                elevationMeters = 900,
                imageFilename = "tmr_cam_fa206f.jpg",
                webPageUrl = "https://www.szczyrkowski.pl/resort/kamery"
            )
        ),
        "pl_kotelnica_bialczanska" to listOf(
            webcameraCam(
                id = "pl_kotelnica_1",
                name = "Kotelnica Białczańska – Summit",
                elevationMeters = 918,
                imageFilename = "kotelnica_cam_0b240f.jpg",
                webPageUrl = "https://bialkatatrzanska.pl/kamery"
            ),
            webcameraCam(
                id = "pl_kotelnica_2",
                name = "Kotelnica Białczańska – Slopes",
                elevationMeters = 810,
                imageFilename = "kotelnica_cam_d105f8.jpg",
                webPageUrl = "https://bialkatatrzanska.pl/kamery"
            )
        ),
        "pl_kasprowy_wierch" to listOf(
            pklWebcam(
                id = "pl_kasprowy_1",
                name = "Kasprowy Wierch – Summit",
                elevationMeters = 1987,
                imageFilename = "KW.jpg",
                webPageUrl = "https://www.pkl.pl/kasprowy-wierch/kamery.html"
            ),
            pklWebcam(
                id = "pl_kasprowy_2",
                name = "Kasprowy Wierch – Gąsienicowa",
                elevationMeters = 1959,
                imageFilename = "KW2.jpg",
                webPageUrl = "https://www.pkl.pl/kasprowy-wierch/kamery.html"
            )
        ),
        "pl_jaworzyna_krynicka" to listOf(
            webcameraCam(
                id = "pl_jaworzyna_1",
                name = "Jaworzyna Krynicka – Summit",
                elevationMeters = 1114,
                imageFilename = "skywind_cam_0136d4.jpg",
                webPageUrl = "https://www.pkl.pl/jaworzyna-krynicka/kamery.html"
            ),
            webcameraCam(
                id = "pl_jaworzyna_2",
                name = "Jaworzyna Krynicka – Slopes",
                elevationMeters = 880,
                imageFilename = "skywind_cam_06b06f.jpg",
                webPageUrl = "https://www.pkl.pl/jaworzyna-krynicka/kamery.html"
            )
        ),
        "pl_zieleniec" to listOf(
            webcameraCam(
                id = "pl_zieleniec_antki",
                name = "Zieleniec – Bartuś / Antki",
                elevationMeters = 920,
                imageFilename = "antki_cam_4d82bb.jpg",
                webPageUrl = "https://zieleniec.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_zieleniec_gryglowka",
                name = "Zieleniec – Gryglówka",
                elevationMeters = 900,
                imageFilename = "gryglowka_cam_a7853c.jpg",
                webPageUrl = "https://zieleniec.pl/kamery/"
            )
        ),
        "pl_czarna_gora" to listOf(
            webcameraCam(
                id = "pl_czarna_gora_1",
                name = "Czarna Góra – Luxtorpeda",
                elevationMeters = 1180,
                imageFilename = "czarnagora_cam_53a2ce.jpg",
                webPageUrl = "https://czarnagora.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_czarna_gora_2",
                name = "Czarna Góra – Base Arena",
                elevationMeters = 800,
                imageFilename = "czarnagora_cam_8569b4.jpg",
                webPageUrl = "https://czarnagora.pl/kamery/"
            )
        ),
        "pl_szrenica" to listOf(
            webcameraCam(
                id = "pl_szrenica_1",
                name = "Szrenica – Summit",
                elevationMeters = 1362,
                imageFilename = "sudetylift_cam_2bafaf.jpg",
                webPageUrl = "https://szrenicaskiarena.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_szrenica_2",
                name = "Szrenica – Hala Szrenicka",
                elevationMeters = 1200,
                imageFilename = "sudetylift_cam_c6b48c.jpg",
                webPageUrl = "https://szrenicaskiarena.pl/kamery/"
            )
        ),
        "pl_karpacz_kopa" to listOf(
            webcameraCam(
                id = "pl_karpacz_kopa_1",
                name = "Karpacz Ski Arena – Kopa",
                elevationMeters = 1350,
                imageFilename = "karpacz_cam_ab594f.jpg",
                webPageUrl = "https://karpaczskiarena.pl/kamery/"
            )
        ),
        "pl_swieradow_skisun" to listOf(
            webcameraCam(
                id = "pl_swieradow_1",
                name = "Ski & Sun – Stóg Izerski",
                elevationMeters = 1060,
                imageFilename = "skywind_cam_698693.jpg",
                webPageUrl = "https://skisun.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_swieradow_2",
                name = "Ski & Sun – Base Station",
                elevationMeters = 620,
                imageFilename = "skywind_cam_643b06.jpg",
                webPageUrl = "https://skisun.pl/kamery/"
            )
        ),
        "pl_rusin_ski" to listOf(
            webcameraCam(
                id = "pl_rusin_ski_1",
                name = "Rusiń-Ski – Upper Station",
                elevationMeters = 932,
                imageFilename = "rusinski_cam_3580b7.jpg",
                webPageUrl = "https://rusin-ski.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_rusin_ski_2",
                name = "Rusiń-Ski – Panorama",
                elevationMeters = 860,
                imageFilename = "skywind_cam_23c3d2.jpg",
                webPageUrl = "https://rusin-ski.pl/kamery/"
            )
        ),
        "pl_jurgow_ski" to listOf(
            webcameraCam(
                id = "pl_jurgow_ski_1",
                name = "Jurgów Ski – Górkowski Wierch",
                elevationMeters = 1038,
                imageFilename = "jurgow_cam_0042a7.jpg",
                webPageUrl = "https://jurgowski.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_jurgow_ski_2",
                name = "Jurgów Ski – Base",
                elevationMeters = 840,
                imageFilename = "jurgow_cam_1a453e.jpg",
                webPageUrl = "https://jurgowski.pl/kamery/"
            )
        ),
        "pl_szymoszkowa" to listOf(
            webcameraCam(
                id = "pl_szymoszkowa_1",
                name = "Gubałówka Ridge – Panorama",
                elevationMeters = 1126,
                imageFilename = "pkl_cam_cc787e.jpg",
                webPageUrl = "https://szymoszkowa.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_szymoszkowa_2",
                name = "Polana Szymoszkowa – Zakopane",
                elevationMeters = 900,
                imageFilename = "zakopane_cam_cd5b2d_reklamy.jpg",
                webPageUrl = "https://szymoszkowa.pl/kamery/"
            )
        ),
        "pl_harenda" to listOf(
            webcameraCam(
                id = "pl_harenda_1",
                name = "Harenda – Slope Panorama",
                elevationMeters = 980,
                imageFilename = "skywind_cam_5ed27d.jpg",
                webPageUrl = "https://harendazakopane.pl/kamery/"
            )
        ),
        "pl_czorsztyn_ski" to listOf(
            webcameraCam(
                id = "pl_czorsztyn_1",
                name = "Czorsztyn-Ski – Wdżar Summit",
                elevationMeters = 767,
                imageFilename = "czorsztynski_cam_27b967.jpg",
                webPageUrl = "https://czorsztyn-ski.com.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_czorsztyn_2",
                name = "Czorsztyn-Ski – Slopes",
                elevationMeters = 650,
                imageFilename = "czorsztynski_cam_58fdfe.jpg",
                webPageUrl = "https://czorsztyn-ski.com.pl/kamery/"
            )
        ),
        "pl_grapa_ski" to listOf(
            webcameraCam(
                id = "pl_grapa_1",
                name = "GrapaSki – Litwinka",
                elevationMeters = 902,
                imageFilename = "litwinka_cam_4a98f8.jpg",
                webPageUrl = "https://grapaski.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_grapa_2",
                name = "GrapaSki – Slopes",
                elevationMeters = 800,
                imageFilename = "litwinka_cam_59c3a2.jpg",
                webPageUrl = "https://grapaski.pl/kamery/"
            )
        ),
        "pl_ski_suche" to listOf(
            webcameraCam(
                id = "pl_ski_suche_1",
                name = "Ski Suche – Upper Station",
                elevationMeters = 910,
                imageFilename = "skisuche_cam_4ac32a.jpg",
                webPageUrl = "https://skisuche.com/kamery/"
            ),
            webcameraCam(
                id = "pl_ski_suche_2",
                name = "Ski Suche – Base",
                elevationMeters = 770,
                imageFilename = "skisuche_cam_4e6fbd.jpg",
                webPageUrl = "https://skisuche.com/kamery/"
            )
        ),
        "pl_mosorny_gron" to listOf(
            pklWebcam(
                id = "pl_mosorny_1",
                name = "Mosorny Groń – Summit",
                elevationMeters = 1045,
                imageFilename = "MG.jpg",
                webPageUrl = "https://www.pkl.pl/mosorny-gron/kamery.html"
            ),
            pklWebcam(
                id = "pl_mosorny_2",
                name = "Mosorny Groń – Slope View",
                elevationMeters = 850,
                imageFilename = "MG2.jpg",
                webPageUrl = "https://www.pkl.pl/mosorny-gron/kamery.html"
            )
        ),
        "pl_wisla_soszow" to listOf(
            webcameraCam(
                id = "pl_soszow_1",
                name = "Wisła – Soszów Summit",
                elevationMeters = 886,
                imageFilename = "wisla-soszow_cam_8816ce.jpg",
                webPageUrl = "https://soszow.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_soszow_2",
                name = "Wisła – Soszów Base",
                elevationMeters = 620,
                imageFilename = "wisla-soszow_cam_9d29ac.jpg",
                webPageUrl = "https://soszow.pl/kamery/"
            )
        ),
        "pl_wisla_nowa_osada" to listOf(
            webcameraCam(
                id = "pl_nowa_osada_1",
                name = "Wisła – Nowa Osada Summit",
                elevationMeters = 670,
                imageFilename = "nowaosada_cam_70d22b.jpg",
                webPageUrl = "https://nowaosada.pl/kamery/"
            ),
            webcameraCam(
                id = "pl_nowa_osada_2",
                name = "Wisła – Nowa Osada Base",
                elevationMeters = 490,
                imageFilename = "nowaosada_cam_82f413.jpg",
                webPageUrl = "https://nowaosada.pl/kamery/"
            )
        ),
        // Pilsko webcam (`pilsko_cam_898df3.jpg`) returned 404 during live probe — intentionally omitted.
        "pl_pilsko" to emptyList()
    )

    fun webcamsForResort(resortId: String?): List<ResortWebcam> {
        if (resortId.isNullOrBlank()) return emptyList()
        return WEBCAMS_BY_RESORT_ID[resortId.trim()].orEmpty()
    }
}
