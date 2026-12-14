package app.pistelab.android.domain.czechia

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam

/**
 * Pure-Kotlin registry of verified official ČHMÚ Open Data automatic mountain weather stations
 * (`opendata.chmi.cz`, CC BY 4.0) and Variant B Czech mountain & ski resort webcams
 * (CC BY 4.0 ČHMÚ cameras, native Kouty cameras, and resort-embedded Holidayinfo slope cameras).
 *
 * Strictly SI units (`m` elevation/distances) with zero `android.*` dependencies.
 */
object CzechStationsAndWebcams {

    // Czech mountain bounding box (avoids overlap with Slovak Fatras/Tatras east of 18.86°E)
    private const val CZ_MIN_LAT = 48.55
    private const val CZ_MAX_LAT = 51.06
    private const val CZ_MIN_LON = 12.09
    private const val CZ_MAX_LON = 18.86
    private const val MAX_STATION_PROXIMITY_METERS = 60_000.0

    const val CHMU_WEBCAM_BASE_URL = "https://produkty.chmi.cz/webkamery/input_data/kam/"
    const val CHMU_WEBCAM_PORTAL_URL = "https://produkty.chmi.cz/webkamery/"
    const val HOLIDAYINFO_ATTRIBUTION = "Zdroj dat: www.holidayinfo.cz, (c) Sitour CZ"
    const val CHMU_ATTRIBUTION = "ČHMÚ Open Data (CC BY 4.0)"

    // -------------------------------------------------------------------------
    // Official ČHMÚ Open Data Mountain Stations (verified from meta1 & 10m feeds)
    // -------------------------------------------------------------------------

    // Krkonoše
    val STATION_SNEZKA = ChmuStationSpec(
        stationWsi = "0-20000-0-11653",
        name = "Sněžka",
        elevationMeters = 1602,
        latitude = 50.735833,
        longitude = 15.740278,
        mountainRange = "Krkonoše"
    )
    val STATION_LUCNI_BOUDA = ChmuStationSpec(
        stationWsi = "0-203-0-11633",
        name = "Luční bouda",
        elevationMeters = 1413,
        latitude = 50.735318,
        longitude = 15.697859,
        mountainRange = "Krkonoše"
    )
    val STATION_LABSKA_BOUDA = ChmuStationSpec(
        stationWsi = "0-203-0-11640",
        name = "Labská bouda",
        elevationMeters = 1320,
        latitude = 50.769883,
        longitude = 15.544927,
        mountainRange = "Krkonoše"
    )
    val STATION_CERNA_HORA = ChmuStationSpec(
        stationWsi = "0-203-0-10102004001",
        name = "Černá hora",
        elevationMeters = 1297,
        latitude = 50.653113,
        longitude = 15.741325,
        mountainRange = "Krkonoše"
    )
    val STATION_PEC_POD_SNEZKOU = ChmuStationSpec(
        stationWsi = "0-20000-0-11643",
        name = "Pec pod Sněžkou",
        elevationMeters = 816,
        latitude = 50.691944,
        longitude = 15.728889,
        mountainRange = "Krkonoše"
    )
    val STATION_HARRACHOV = ChmuStationSpec(
        stationWsi = "0-203-0-11606",
        name = "Harrachov",
        elevationMeters = 675,
        latitude = 50.781746,
        longitude = 15.420036,
        mountainRange = "Krkonoše"
    )

    // Jeseníky / Králický Sněžník
    val STATION_PRADED = ChmuStationSpec(
        stationWsi = "0-203-0-11735",
        name = "Praděd",
        elevationMeters = 1490,
        latitude = 50.082941,
        longitude = 17.229826,
        mountainRange = "Jeseníky"
    )
    val STATION_MALY_DED = ChmuStationSpec(
        stationWsi = "0-203-0-20201004002",
        name = "Malý Děd",
        elevationMeters = 1367,
        latitude = 50.102585,
        longitude = 17.220751,
        mountainRange = "Jeseníky"
    )
    val STATION_SERAK = ChmuStationSpec(
        stationWsi = "0-20000-0-11730",
        name = "Šerák",
        elevationMeters = 1328,
        latitude = 50.187500,
        longitude = 17.108333,
        mountainRange = "Jeseníky"
    )
    val STATION_DOLNI_MORAVA_SLAMENKA = ChmuStationSpec(
        stationWsi = "0-203-0-41001001001",
        name = "Dolní Morava – Slaměnka",
        elevationMeters = 1105,
        latitude = 50.150637,
        longitude = 16.832543,
        mountainRange = "Králický Sněžník"
    )
    val STATION_CERVENOHORSKE_SEDLO = ChmuStationSpec(
        stationWsi = "0-203-0-20404066002",
        name = "Červenohorské sedlo",
        elevationMeters = 1010,
        latitude = 50.125009,
        longitude = 17.154264,
        mountainRange = "Jeseníky"
    )

    // Krušné hory
    val STATION_KLINOVEC = ChmuStationSpec(
        stationWsi = "0-203-0-11420",
        name = "Klínovec",
        elevationMeters = 1236,
        latitude = 50.394800,
        longitude = 12.967957,
        mountainRange = "Krušné hory"
    )
    val STATION_MEDENEC = ChmuStationSpec(
        stationWsi = "0-203-0-11430",
        name = "Měděnec",
        elevationMeters = 828,
        latitude = 50.429360,
        longitude = 13.132560,
        mountainRange = "Krušné hory"
    )

    // Šumava
    val STATION_CHURANOV = ChmuStationSpec(
        stationWsi = "0-20000-0-11457",
        name = "Churáňov",
        elevationMeters = 1118,
        latitude = 49.068333,
        longitude = 13.615278,
        mountainRange = "Šumava"
    )
    val STATION_HORSKA_KVILDA = ChmuStationSpec(
        stationWsi = "0-203-0-11494",
        name = "Horská Kvilda",
        elevationMeters = 1052,
        latitude = 49.053320,
        longitude = 13.565253,
        mountainRange = "Šumava"
    )
    val STATION_VOLARY = ChmuStationSpec(
        stationWsi = "0-203-0-10601040001",
        name = "Volary",
        elevationMeters = 749,
        latitude = 48.901667,
        longitude = 13.896111,
        mountainRange = "Šumava"
    )

    // Beskydy
    val STATION_LYSA_HORA = ChmuStationSpec(
        stationWsi = "0-20000-0-11787",
        name = "Lysá hora",
        elevationMeters = 1322,
        latitude = 49.546111,
        longitude = 18.447500,
        mountainRange = "Beskydy"
    )
    val STATION_BILY_KRIZ = ChmuStationSpec(
        stationWsi = "0-203-0-20301006001",
        name = "Bílý Kříž",
        elevationMeters = 892,
        latitude = 49.502608,
        longitude = 18.538576,
        mountainRange = "Beskydy"
    )
    val STATION_BILA_SALAJKA = ChmuStationSpec(
        stationWsi = "0-203-0-11793",
        name = "Bílá – Salajka",
        elevationMeters = 725,
        latitude = 49.413290,
        longitude = 18.420659,
        mountainRange = "Beskydy"
    )

    // Jizerské hory / Orlické hory
    val STATION_KORENOV_JIZERKA = ChmuStationSpec(
        stationWsi = "0-203-0-11559",
        name = "Kořenov – Jizerka",
        elevationMeters = 858,
        latitude = 50.819878,
        longitude = 15.344272,
        mountainRange = "Jizerské hory"
    )
    val STATION_BEDRICHOV = ChmuStationSpec(
        stationWsi = "0-203-0-11602",
        name = "Bedřichov",
        elevationMeters = 777,
        latitude = 50.815110,
        longitude = 15.137080,
        mountainRange = "Jizerské hory"
    )
    val STATION_DESNA_SOUS = ChmuStationSpec(
        stationWsi = "0-203-0-11605",
        name = "Desná – Souš",
        elevationMeters = 772,
        latitude = 50.789354,
        longitude = 15.319286,
        mountainRange = "Jizerské hory"
    )
    val STATION_LIBEREC = ChmuStationSpec(
        stationWsi = "0-20000-0-11603",
        name = "Liberec",
        elevationMeters = 398,
        latitude = 50.769720,
        longitude = 15.023890,
        mountainRange = "Jizerské hory"
    )
    val STATION_VELKA_DESTNA = ChmuStationSpec(
        stationWsi = "0-203-0-10201053001",
        name = "Velká Deštná",
        elevationMeters = 1105,
        latitude = 50.303122,
        longitude = 16.396459,
        mountainRange = "Orlické hory"
    )

    val ALL_CHMU_STATIONS: List<ChmuStationSpec> = listOf(
        STATION_SNEZKA,
        STATION_LUCNI_BOUDA,
        STATION_LABSKA_BOUDA,
        STATION_CERNA_HORA,
        STATION_PEC_POD_SNEZKOU,
        STATION_HARRACHOV,
        STATION_PRADED,
        STATION_MALY_DED,
        STATION_SERAK,
        STATION_DOLNI_MORAVA_SLAMENKA,
        STATION_CERVENOHORSKE_SEDLO,
        STATION_KLINOVEC,
        STATION_MEDENEC,
        STATION_CHURANOV,
        STATION_HORSKA_KVILDA,
        STATION_VOLARY,
        STATION_LYSA_HORA,
        STATION_BILY_KRIZ,
        STATION_BILA_SALAJKA,
        STATION_KORENOV_JIZERKA,
        STATION_BEDRICHOV,
        STATION_DESNA_SOUS,
        STATION_LIBEREC,
        STATION_VELKA_DESTNA
    )

    val CHMU_STATIONS_BY_WSI: Map<String, ChmuStationSpec> =
        ALL_CHMU_STATIONS.associateBy { it.stationWsi }

    /**
     * Returns `true` when ([latitude], [longitude]) falls within the Czech mountain border bounds
     * and within 60 km of a verified ČHMÚ mountain station.
     */
    fun isInCzechMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude !in CZ_MIN_LAT..CZ_MAX_LAT || longitude !in CZ_MIN_LON..CZ_MAX_LON) {
            return false
        }
        return ALL_CHMU_STATIONS.any { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude) <= MAX_STATION_PROXIMITY_METERS
        }
    }

    /**
     * Resolves up to [maxCount] relevant ČHMÚ mountain stations using [preferredWsis] first,
     * falling back to GPS proximity within Czech mountain ranges.
     */
    fun resolveChmuStations(
        preferredWsis: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3
    ): List<ChmuStationSpec> {
        if (maxCount <= 0) return emptyList()
        if (preferredWsis.isNotEmpty()) {
            val matched = preferredWsis
                .mapNotNull { CHMU_STATIONS_BY_WSI[it.trim()] }
                .distinctBy { it.stationWsi }
                .take(maxCount)
            if (matched.isNotEmpty()) return matched
        }
        if (!isInCzechMountains(latitude, longitude)) return emptyList()
        val lat = latitude!!
        val lon = longitude!!
        return ALL_CHMU_STATIONS
            .map { st ->
                st to GeoMath.haversineDistanceMeters(lat, lon, st.latitude, st.longitude)
            }
            .filter { (_, dist) -> dist <= MAX_STATION_PROXIMITY_METERS }
            .sortedBy { it.second }
            .take(maxCount)
            .map { it.first }
    }

    // -------------------------------------------------------------------------
    // Verified Variant B Czech Webcams (ČHMÚ CC-BY 4.0 + Native Kouty + Holidayinfo)
    // -------------------------------------------------------------------------

    private fun chmuWebcam(
        fileSlug: String,
        name: String,
        elevationMeters: Int
    ): ResortWebcam = ResortWebcam(
        id = "cz_chmu_$fileSlug",
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "$CHMU_WEBCAM_BASE_URL$fileSlug.jpg",
        webPageUrl = CHMU_WEBCAM_PORTAL_URL
    )

    private fun holidayinfoWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        dcToken: String,
        camId: Int,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://exports.holidayinfo.cz/loc_cams_lastimage.php?dc=$dcToken&camid=$camId",
        webPageUrl = webPageUrl
    )

    // Official ČHMÚ mountain observatory cameras (CC BY 4.0)
    val CAM_CHMU_SNEZKA = chmuWebcam("snezka", "Sněžka (ČHMÚ)", 1603)
    val CAM_CHMU_LUCNI_BOUDA = chmuWebcam("lucnibouda", "Luční bouda (ČHMÚ)", 1413)
    val CAM_CHMU_LABSKA_BOUDA = chmuWebcam("labskabouda", "Labská bouda (ČHMÚ)", 1320)
    val CAM_CHMU_PEC_POD_SNEZKOU = chmuWebcam("pecpodsnezkou", "Pec pod Sněžkou (ČHMÚ)", 1046)
    val CAM_CHMU_PRADED = chmuWebcam("praded", "Praděd (ČHMÚ)", 1491)
    val CAM_CHMU_SERAK = chmuWebcam("serak", "Šerák (ČHMÚ)", 1328)
    val CAM_CHMU_SLAMENKA = chmuWebcam("slamenka", "Slaměnka (ČHMÚ)", 1100)
    val CAM_CHMU_PAPRSEK = chmuWebcam("paprsek", "Paprsek (ČHMÚ)", 1020)
    val CAM_CHMU_KLINOVEC = chmuWebcam("klinovec", "Klínovec (ČHMÚ)", 1235)
    val CAM_CHMU_MEDENEC = chmuWebcam("medenec", "Měděnec (ČHMÚ)", 828)
    val CAM_CHMU_CHURANOV = chmuWebcam("churanov", "Churáňov (ČHMÚ)", 1118)
    val CAM_CHMU_HORSKA_KVILDA = chmuWebcam("horska_kvilda", "Horská Kvilda (ČHMÚ)", 1072)
    val CAM_CHMU_VOLARY = chmuWebcam("volary", "Volary (ČHMÚ)", 745)
    val CAM_CHMU_LYSA_HORA = chmuWebcam("lysa_hora1", "Lysá hora (ČHMÚ)", 1324)
    val CAM_CHMU_JIZERKA = chmuWebcam("jizerka", "Jizerka (ČHMÚ)", 858)
    val CAM_CHMU_POLOM = chmuWebcam("polom", "Polom (ČHMÚ)", 748)

    private const val URL_SPINDL_CAMS = "https://www.skiareal.cz/resort/zive-ze-spindlu/webkamery"
    private const val URL_SKIRESORT_CAMS = "https://www.skiresort.cz/webkamery/"
    private const val URL_JESTED_CAMS = "https://www.skijested.cz/skiareal/areal/webkamery"
    private const val URL_KLINOVEC_CAMS = "https://klinovec.cz/webkamery/"
    private const val URL_LIPNO_CAMS = "https://www.lipno.info/webkamery.html"
    private const val URL_SKIJIZERKY_CAMS = "https://www.skijizerky.cz/webkamery"
    private const val URL_KOUTY_CAMS = "https://www.kouty.cz/webkamery"
    private const val URL_ROKYTNICE_CAMS = "https://www.skiareal-rokytnice.cz/webkamery"
    private const val URL_PLESIVEC_CAMS = "https://skiarealplesivec.com/cz/webkamery"

    val WEBCAMS_SPINDLERUV_MLYN: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_spindl_2113", "Svatý Petr – Pláň", 1185, "3evsqh5kpc2pxry0", 2113, URL_SPINDL_CAMS),
        holidayinfoWebcam("cz_spindl_2157", "Medvědín", 1235, "3evsqh5kpc2pxry0", 2157, URL_SPINDL_CAMS),
        holidayinfoWebcam("cz_spindl_2111", "Svatý Petr – Dojezd", 750, "3evsqh5kpc2pxry0", 2111, URL_SPINDL_CAMS),
        holidayinfoWebcam("cz_spindl_2308", "Hromovka", 1030, "3evsqh5kpc2pxry0", 2308, URL_SPINDL_CAMS),
        holidayinfoWebcam("cz_spindl_2104", "Horní Mísečky", 1035, "3evsqh5kpc2pxry0", 2104, URL_SPINDL_CAMS),
        CAM_CHMU_LABSKA_BOUDA,
        CAM_CHMU_LUCNI_BOUDA
    )

    val WEBCAMS_CERNA_HORA: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_ch_2116", "Černá hora", 1260, "ev32mpr3piusm3mc", 2116, URL_SKIRESORT_CAMS),
        holidayinfoWebcam("cz_ch_3152", "Hofmanky", 787, "ev32mpr3piusm3mc", 3152, URL_SKIRESORT_CAMS),
        CAM_CHMU_SNEZKA
    )

    val WEBCAMS_PEC_POD_SNEZKOU: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_pec_2150", "Pec pod Sněžkou I.", 1200, "ev32mpr3piusm3mc", 2150, URL_SKIRESORT_CAMS),
        holidayinfoWebcam("cz_pec_2105", "Zahrádky", 1100, "ev32mpr3piusm3mc", 2105, URL_SKIRESORT_CAMS),
        CAM_CHMU_PEC_POD_SNEZKOU,
        CAM_CHMU_SNEZKA
    )

    val WEBCAMS_VELKA_UPA: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_vupa_2064", "Velká Úpa – Portášky", 1060, "ev32mpr3piusm3mc", 2064, URL_SKIRESORT_CAMS),
        CAM_CHMU_PEC_POD_SNEZKOU
    )

    val WEBCAMS_CERNY_DUL: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_cdul_2140", "Černý Důl", 860, "ev32mpr3piusm3mc", 2140, URL_SKIRESORT_CAMS),
        CAM_CHMU_PEC_POD_SNEZKOU
    )

    val WEBCAMS_JESTED: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_jested_3109", "LD Pláně – horní stanice", 820, "3evsqh5kpc2pxry0", 3109, URL_JESTED_CAMS),
        holidayinfoWebcam("cz_jested_3110", "Skalka – dolní stanice", 620, "3evsqh5kpc2pxry0", 3110, URL_JESTED_CAMS),
        holidayinfoWebcam("cz_jested_3111", "Ještěd F10 – dolní stanice", 540, "3evsqh5kpc2pxry0", 3111, URL_JESTED_CAMS)
    )

    val WEBCAMS_KLINOVEC: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_klinovec_2107", "Klínovec – Sever", 1244, "fffde9890fdc1a09", 2107, URL_KLINOVEC_CAMS),
        holidayinfoWebcam("cz_klinovec_2302", "Klínovec – Jih", 1050, "fffde9890fdc1a09", 2302, URL_KLINOVEC_CAMS),
        CAM_CHMU_KLINOVEC,
        CAM_CHMU_MEDENEC
    )

    val WEBCAMS_LIPNO: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_lipno_2100", "Kramolín – vrchol", 900, "c5f9fb8c52d57ce4", 2100, URL_LIPNO_CAMS),
        holidayinfoWebcam("cz_lipno_2311", "Sjezdovka Jezerní", 850, "c5f9fb8c52d57ce4", 2311, URL_LIPNO_CAMS),
        holidayinfoWebcam("cz_lipno_2176", "Promenádní", 800, "c5f9fb8c52d57ce4", 2176, URL_LIPNO_CAMS),
        holidayinfoWebcam("cz_lipno_2115", "Lipno – nástupní stanice", 740, "c5f9fb8c52d57ce4", 2115, URL_LIPNO_CAMS),
        CAM_CHMU_VOLARY
    )

    val WEBCAMS_TANVALDSKY_SPICAK: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_spicak_2184", "Tanvaldský Špičák", 831, "0f76d537e6386cda", 2184, URL_SKIJIZERKY_CAMS),
        holidayinfoWebcam("cz_severak_3161", "Severák", 790, "0f76d537e6386cda", 3161, URL_SKIJIZERKY_CAMS),
        CAM_CHMU_JIZERKA
    )

    val WEBCAMS_KOUTY: List<ResortWebcam> = listOf(
        ResortWebcam(
            id = "cz_kouty_cam3",
            name = "Kouty – Medvědí hora",
            elevationMeters = 1095,
            previewImageUrl = "https://kouty.cz/kamery/kamera3/000.jpg",
            webPageUrl = URL_KOUTY_CAMS
        ),
        ResortWebcam(
            id = "cz_kouty_cam4",
            name = "Kouty – U Medvěda",
            elevationMeters = 900,
            previewImageUrl = "https://kouty.cz/kamery/kamera4/000.jpg",
            webPageUrl = URL_KOUTY_CAMS
        ),
        ResortWebcam(
            id = "cz_kouty_cam5",
            name = "Kouty – Areál",
            elevationMeters = 580,
            previewImageUrl = "https://kouty.cz/kamery/kamera5/000.jpg",
            webPageUrl = URL_KOUTY_CAMS
        ),
        holidayinfoWebcam("cz_kouty_2142", "Kouty – Sjezdovka", 1050, "9a1ba52b20f25219", 2142, URL_KOUTY_CAMS),
        holidayinfoWebcam("cz_kouty_3171", "Kouty – Náměstí", 580, "9a1ba52b20f25219", 3171, URL_KOUTY_CAMS),
        CAM_CHMU_PRADED
    )

    val WEBCAMS_DOLNI_MORAVA: List<ResortWebcam> = listOf(
        CAM_CHMU_SLAMENKA,
        CAM_CHMU_PAPRSEK
    )

    val WEBCAMS_BILA: List<ResortWebcam> = listOf(
        CAM_CHMU_LYSA_HORA
    )

    val WEBCAMS_ROKYTNICE: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_rokytnice_2103", "Lysá hora – Rokytnice", 1312, "rqrvktlouwev9l8h", 2103, URL_ROKYTNICE_CAMS),
        holidayinfoWebcam("cz_rokytnice_2303", "Horní Domky", 950, "rqrvktlouwev9l8h", 2303, URL_ROKYTNICE_CAMS),
        CAM_CHMU_LABSKA_BOUDA
    )

    val WEBCAMS_PLESIVEC: List<ResortWebcam> = listOf(
        holidayinfoWebcam("cz_plesivec_2129", "Plešivec – vrchol", 1028, "mac2x3zox14f5d3c", 2129, URL_PLESIVEC_CAMS),
        holidayinfoWebcam("cz_plesivec_3142", "Plešivec – Pstruží", 720, "mac2x3zox14f5d3c", 3142, URL_PLESIVEC_CAMS),
        CAM_CHMU_KLINOVEC
    )

    val WEBCAMS_ZADOV_CHURANOV: List<ResortWebcam> = listOf(
        CAM_CHMU_CHURANOV,
        CAM_CHMU_HORSKA_KVILDA
    )

    val WEBCAMS_DESTNE: List<ResortWebcam> = listOf(
        CAM_CHMU_POLOM
    )

    val WEBCAMS_CERVENOHORSKE_SEDLO: List<ResortWebcam> = listOf(
        CAM_CHMU_PRADED,
        CAM_CHMU_SERAK
    )

    /**
     * Verified webcam lists keyed by canonical Czech resort preset ID (`cz_*`) for direct wiring
     * by `CzechResortCatalog`.
     */
    val WEBCAMS_BY_RESORT_ID: Map<String, List<ResortWebcam>> = mapOf(
        "cz_spindleruv_mlyn" to WEBCAMS_SPINDLERUV_MLYN,
        "cz_cerna_hora" to WEBCAMS_CERNA_HORA,
        "cz_pec_pod_snezkou" to WEBCAMS_PEC_POD_SNEZKOU,
        "cz_velka_upa" to WEBCAMS_VELKA_UPA,
        "cz_cerny_dul" to WEBCAMS_CERNY_DUL,
        "cz_jested" to WEBCAMS_JESTED,
        "cz_klinovec" to WEBCAMS_KLINOVEC,
        "cz_lipno" to WEBCAMS_LIPNO,
        "cz_tanvaldsky_spicak" to WEBCAMS_TANVALDSKY_SPICAK,
        "cz_kouty" to WEBCAMS_KOUTY,
        "cz_dolni_morava" to WEBCAMS_DOLNI_MORAVA,
        "cz_bila" to WEBCAMS_BILA,
        "cz_rokytnice" to WEBCAMS_ROKYTNICE,
        "cz_plesivec" to WEBCAMS_PLESIVEC,
        "cz_zadov_churanov" to WEBCAMS_ZADOV_CHURANOV,
        "cz_destne" to WEBCAMS_DESTNE,
        "cz_cervenohorske_sedlo" to WEBCAMS_CERVENOHORSKE_SEDLO
    )

    fun webcamsForResort(resortId: String?): List<ResortWebcam> {
        if (resortId.isNullOrBlank()) return emptyList()
        return WEBCAMS_BY_RESORT_ID[resortId.trim()].orEmpty()
    }

    /**
     * Returns `true` when any webcam in [webcams] is served via `exports.holidayinfo.cz`, allowing
     * the UI to render the required Sitour attribution (`Zdroj dat: www.holidayinfo.cz, (c) Sitour CZ`).
     */
    fun hasHolidayinfoWebcams(webcams: List<ResortWebcam>): Boolean =
        webcams.any { it.previewImageUrl.contains("holidayinfo.cz", ignoreCase = true) }

    /**
     * Returns `true` when any webcam in [webcams] is served via ČHMÚ Open Data (`produkty.chmi.cz`).
     */
    fun hasChmuWebcams(webcams: List<ResortWebcam>): Boolean =
        webcams.any { it.previewImageUrl.contains("chmi.cz", ignoreCase = true) }
}
