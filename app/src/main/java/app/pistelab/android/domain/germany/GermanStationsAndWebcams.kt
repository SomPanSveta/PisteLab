package app.pistelab.android.domain.germany

import app.pistelab.android.domain.austria.WebcamSourceProvider
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam

/**
 * Pure-Kotlin registry of all 20 verified Lawinenwarndienst Bayern (`api-la-dok.bayern.de`)
 * high-alpine weather stations, 13 verified Deutscher Wetterdienst (DWD) Open Data POI mountain
 * stations (excluding decommissioned Wendelstein `10980`), and all 40 binary-verified HTTPS JPEG
 * webcams across German ski resorts.
 *
 * Strictly SI units (`m` elevation/distances) with zero `android.*` dependencies.
 */
object GermanStationsAndWebcams {

    private const val DE_MIN_LAT = 47.25
    private const val DE_MAX_LAT = 52.00
    private const val DE_MIN_LON = 7.40
    private const val DE_MAX_LON = 14.00
    private const val MAX_STATION_PROXIMITY_METERS = 55_000.0
    private const val MAX_LWD_PROXIMITY_METERS = 40_000.0

    const val DWD_ATTRIBUTION = "Deutscher Wetterdienst (DWD)"
    const val LWD_BAYERN_ATTRIBUTION = "Lawinenwarndienst Bayern"
    const val LWD_BAYERN_PORTAL_URL = "https://lawinenwarndienst.bayern.de/"

    // -------------------------------------------------------------------------
    // Official Lawinenwarndienst Bayern Alpine Stations (20 verified stations)
    // Coordinates & elevations sourced from api-la-dok.bayern.de/public/weatherstations/all
    // -------------------------------------------------------------------------

    val LWD_KARWENDEL = LwdBayernStationSpec(
        stationId = 1,
        name = "Karwendel",
        elevationMeters = 2340,
        snowElevationMeters = 2300,
        windElevationMeters = 2340,
        latitude = 47.43078,
        longitude = 11.28871,
        avalancheRegionCode = "DE-BY-30"
    )
    val LWD_OSTERFELDER = LwdBayernStationSpec(
        stationId = 2,
        name = "Osterfelder",
        elevationMeters = 1800,
        snowElevationMeters = 1800,
        windElevationMeters = null,
        latitude = 47.42978,
        longitude = 11.05990,
        avalancheRegionCode = "DE-BY-30"
    )
    val LWD_ZUGSPITZE = LwdBayernStationSpec(
        stationId = 3,
        name = "Zugspitze / Zugspitzplatt",
        elevationMeters = 2960,
        snowElevationMeters = 2420,
        windElevationMeters = 2960,
        latitude = 47.40746,
        longitude = 10.98467,
        avalancheRegionCode = "DE-BY-30"
    )
    val LWD_NEBELHORN = LwdBayernStationSpec(
        stationId = 4,
        name = "Nebelhorn / Koblat",
        elevationMeters = 2220,
        snowElevationMeters = 2075,
        windElevationMeters = 2220,
        latitude = 47.41962,
        longitude = 10.35020,
        avalancheRegionCode = "DE-BY-12"
    )
    val LWD_FUNTENSEETAUERN = LwdBayernStationSpec(
        stationId = 5,
        name = "Funtenseetauern / Kühroint",
        elevationMeters = 2520,
        snowElevationMeters = 1420,
        windElevationMeters = 2520,
        latitude = 47.48534,
        longitude = 12.97493,
        avalancheRegionCode = "DE-BY-60"
    )
    val LWD_TEGELBERG = LwdBayernStationSpec(
        stationId = 6,
        name = "Tegelberg",
        elevationMeters = 1720,
        snowElevationMeters = 1710,
        windElevationMeters = 1720,
        latitude = 47.55992,
        longitude = 10.78046,
        avalancheRegionCode = "DE-BY-20"
    )
    val LWD_HOCHGRAT = LwdBayernStationSpec(
        stationId = 7,
        name = "Hochgrat / Hörmoos",
        elevationMeters = 1720,
        snowElevationMeters = 1280,
        windElevationMeters = 1720,
        latitude = 47.49274,
        longitude = 10.07311,
        avalancheRegionCode = "DE-BY-11"
    )
    val LWD_FELLHORN = LwdBayernStationSpec(
        stationId = 8,
        name = "Fellhorn / Kanzelwand",
        elevationMeters = 1960,
        snowElevationMeters = 1610,
        windElevationMeters = 1960,
        latitude = 47.33965,
        longitude = 10.21989,
        avalancheRegionCode = "DE-BY-12"
    )
    val LWD_BRAUNECK = LwdBayernStationSpec(
        stationId = 9,
        name = "Brauneck",
        elevationMeters = 1550,
        snowElevationMeters = 1485,
        windElevationMeters = 1550,
        latitude = 47.66002,
        longitude = 11.51986,
        avalancheRegionCode = "DE-BY-41"
    )
    val LWD_SPITZINGSEE = LwdBayernStationSpec(
        stationId = 10,
        name = "Brecherspitz / Spitzingsee",
        elevationMeters = 1625,
        snowElevationMeters = 1100,
        windElevationMeters = 1625,
        latitude = 47.67179,
        longitude = 11.88610,
        avalancheRegionCode = "DE-BY-42"
    )
    val LWD_KAMPENWAND = LwdBayernStationSpec(
        stationId = 11,
        name = "Kampenwand",
        elevationMeters = 1520,
        snowElevationMeters = 1450,
        windElevationMeters = 1520,
        latitude = 47.74997,
        longitude = 12.35003,
        avalancheRegionCode = "DE-BY-51"
    )
    val LWD_RAUSCHBERG = LwdBayernStationSpec(
        stationId = 12,
        name = "Rauschberg",
        elevationMeters = 1635,
        snowElevationMeters = null,
        windElevationMeters = 1635,
        latitude = 47.72973,
        longitude = 12.67968,
        avalancheRegionCode = "DE-BY-52",
        summerMode = true
    )
    val LWD_REITERALPE = LwdBayernStationSpec(
        stationId = 13,
        name = "Reiteralpe",
        elevationMeters = 1755,
        snowElevationMeters = 1670,
        windElevationMeters = 1755,
        latitude = 47.64986,
        longitude = 12.80977,
        avalancheRegionCode = "DE-BY-60"
    )
    val LWD_SCHNEIBSTEINHAUS = LwdBayernStationSpec(
        stationId = 14,
        name = "Schneibsteinhaus",
        elevationMeters = 1670,
        snowElevationMeters = 1670,
        windElevationMeters = null,
        latitude = 47.57189,
        longitude = 13.04010,
        avalancheRegionCode = "DE-BY-60"
    )
    val LWD_HERZOGSTAND = LwdBayernStationSpec(
        stationId = 15,
        name = "Herzogstand / Fahrenberg",
        elevationMeters = 1625,
        snowElevationMeters = 1575,
        windElevationMeters = 1625,
        latitude = 47.60675,
        longitude = 11.31197,
        avalancheRegionCode = "DE-BY-41"
    )
    val LWD_WENDELSTEIN = LwdBayernStationSpec(
        stationId = 16,
        name = "Wendelstein",
        elevationMeters = 1838,
        snowElevationMeters = 1580,
        windElevationMeters = 1838,
        latitude = 47.69977,
        longitude = 12.02018,
        avalancheRegionCode = "DE-BY-43"
    )
    val LWD_DUERRNBACHHORN = LwdBayernStationSpec(
        stationId = 17,
        name = "Dürrnbachhorn",
        elevationMeters = 1580,
        snowElevationMeters = 1580,
        windElevationMeters = null,
        latitude = 47.66876,
        longitude = 12.60184,
        avalancheRegionCode = "DE-BY-52"
    )
    val LWD_PUERSCHLING = LwdBayernStationSpec(
        stationId = 18,
        name = "Pürschling",
        elevationMeters = 1370,
        snowElevationMeters = 1370,
        windElevationMeters = 1370,
        latitude = 47.59572,
        longitude = 10.99442,
        avalancheRegionCode = "DE-BY-20"
    )
    val LWD_SCHWARZENBERG = LwdBayernStationSpec(
        stationId = 19,
        name = "Schwarzenberg",
        elevationMeters = 1355,
        snowElevationMeters = 1355,
        windElevationMeters = null,
        latitude = 47.42921,
        longitude = 10.41211,
        avalancheRegionCode = "DE-BY-12"
    )
    val LWD_LENGGRIESER_HUETTE = LwdBayernStationSpec(
        stationId = 20,
        name = "Lenggrieser Hütte",
        elevationMeters = 1340,
        snowElevationMeters = 1340,
        windElevationMeters = 1340,
        latitude = 47.65191,
        longitude = 11.63188,
        avalancheRegionCode = "DE-BY-42"
    )

    val ALL_LWD_BAYERN_STATIONS: List<LwdBayernStationSpec> = listOf(
        LWD_KARWENDEL,
        LWD_OSTERFELDER,
        LWD_ZUGSPITZE,
        LWD_NEBELHORN,
        LWD_FUNTENSEETAUERN,
        LWD_TEGELBERG,
        LWD_HOCHGRAT,
        LWD_FELLHORN,
        LWD_BRAUNECK,
        LWD_SPITZINGSEE,
        LWD_KAMPENWAND,
        LWD_RAUSCHBERG,
        LWD_REITERALPE,
        LWD_SCHNEIBSTEINHAUS,
        LWD_HERZOGSTAND,
        LWD_WENDELSTEIN,
        LWD_DUERRNBACHHORN,
        LWD_PUERSCHLING,
        LWD_SCHWARZENBERG,
        LWD_LENGGRIESER_HUETTE
    )

    val LWD_BAYERN_STATIONS_BY_ID: Map<Int, LwdBayernStationSpec> =
        ALL_LWD_BAYERN_STATIONS.associateBy { it.stationId }

    // -------------------------------------------------------------------------
    // Official DWD Open Data POI Mountain Stations (13 verified HTTP 200 stations)
    // Note: Wendelstein 10980 is decommissioned since 2012 and intentionally excluded.
    // -------------------------------------------------------------------------

    val DWD_ZUGSPITZE = DwdStationSpec(
        wmoId = "10961",
        name = "Zugspitze",
        elevationMeters = 2960,
        latitude = 47.4211,
        longitude = 10.9848,
        regionName = "Bavarian Alps"
    )
    val DWD_FELDBERG = DwdStationSpec(
        wmoId = "10908",
        name = "Feldberg / Schwarzwald",
        elevationMeters = 1486,
        latitude = 47.8750,
        longitude = 8.0036,
        regionName = "Black Forest"
    )
    val DWD_GROSSER_ARBER = DwdStationSpec(
        wmoId = "10791",
        name = "Großer Arber",
        elevationMeters = 1446,
        latitude = 49.1128,
        longitude = 13.1338,
        regionName = "Bavarian Forest"
    )
    val DWD_FICHTELBERG = DwdStationSpec(
        wmoId = "10578",
        name = "Fichtelberg",
        elevationMeters = 1213,
        latitude = 50.4283,
        longitude = 12.9536,
        regionName = "Erzgebirge"
    )
    val DWD_BROCKEN = DwdStationSpec(
        wmoId = "10453",
        name = "Brocken",
        elevationMeters = 1142,
        latitude = 51.7986,
        longitude = 10.6183,
        regionName = "Harz"
    )
    val DWD_KAHLER_ASTEN = DwdStationSpec(
        wmoId = "10427",
        name = "Kahler Asten",
        elevationMeters = 839,
        latitude = 51.1803,
        longitude = 8.4892,
        regionName = "Sauerland"
    )
    val DWD_OBERSTDORF = DwdStationSpec(
        wmoId = "10948",
        name = "Oberstdorf",
        elevationMeters = 810,
        latitude = 47.3984,
        longitude = 10.2759,
        regionName = "Allgäu Alps"
    )
    val DWD_GARMISCH = DwdStationSpec(
        wmoId = "10963",
        name = "Garmisch-Partenkirchen",
        elevationMeters = 719,
        latitude = 47.4830,
        longitude = 11.0621,
        regionName = "Werdenfels Alps"
    )
    val DWD_HOHENPEISSENBERG = DwdStationSpec(
        wmoId = "10962",
        name = "Hohenpeißenberg",
        elevationMeters = 977,
        latitude = 47.8009,
        longitude = 11.0108,
        regionName = "Bavarian Prealps"
    )
    val DWD_WASSERKUPPE = DwdStationSpec(
        wmoId = "10544",
        name = "Wasserkuppe",
        elevationMeters = 921,
        latitude = 50.4975,
        longitude = 9.9428,
        regionName = "Rhön"
    )
    val DWD_SCHMUECKE = DwdStationSpec(
        wmoId = "10552",
        name = "Schmücke",
        elevationMeters = 937,
        latitude = 50.6544,
        longitude = 10.7697,
        regionName = "Thuringian Forest"
    )
    val DWD_ZINNWALD = DwdStationSpec(
        wmoId = "10582",
        name = "Zinnwald-Georgenfeld",
        elevationMeters = 877,
        latitude = 50.7314,
        longitude = 13.7517,
        regionName = "Erzgebirge"
    )
    val DWD_KLEINER_FELDBERG = DwdStationSpec(
        wmoId = "10635",
        name = "Kleiner Feldberg / Taunus",
        elevationMeters = 805,
        latitude = 50.2217,
        longitude = 8.4464,
        regionName = "Taunus"
    )

    val ALL_DWD_STATIONS: List<DwdStationSpec> = listOf(
        DWD_ZUGSPITZE,
        DWD_FELDBERG,
        DWD_GROSSER_ARBER,
        DWD_FICHTELBERG,
        DWD_BROCKEN,
        DWD_KAHLER_ASTEN,
        DWD_OBERSTDORF,
        DWD_GARMISCH,
        DWD_HOHENPEISSENBERG,
        DWD_WASSERKUPPE,
        DWD_SCHMUECKE,
        DWD_ZINNWALD,
        DWD_KLEINER_FELDBERG
    )

    val DWD_STATIONS_BY_ID: Map<String, DwdStationSpec> =
        ALL_DWD_STATIONS.associateBy { it.wmoId }

    // -------------------------------------------------------------------------
    // Geographic Coverage & Nearest Station Resolvers
    // -------------------------------------------------------------------------

    /**
     * Returns `true` when ([latitude], [longitude]) falls within Germany's Alpine or Mittelgebirge
     * ski regions and within 55 km of a verified official LWD Bayern or DWD mountain station.
     */
    fun isInGermanMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude !in DE_MIN_LAT..DE_MAX_LAT || longitude !in DE_MIN_LON..DE_MAX_LON) {
            return false
        }
        return nearestOfficialStationDistanceMeters(latitude, longitude) <= MAX_STATION_PROXIMITY_METERS
    }

    /**
     * Distance in SI meters to the closest official German mountain station (LWD Bayern or DWD).
     */
    fun nearestOfficialStationDistanceMeters(latitude: Double, longitude: Double): Double {
        val lwdMin = ALL_LWD_BAYERN_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
        val dwdMin = ALL_DWD_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
        return minOf(lwdMin, dwdMin)
    }

    /**
     * Resolves up to [maxCount] LWD Bayern alpine stations using [preferredIds] first, then GPS
     * proximity within the Bavarian Alps (`<= 40 km`).
     */
    fun resolveLwdBayernStations(
        preferredIds: List<Int> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 2
    ): List<LwdBayernStationSpec> {
        if (maxCount <= 0) return emptyList()
        if (preferredIds.isNotEmpty()) {
            val matched = preferredIds
                .mapNotNull { LWD_BAYERN_STATIONS_BY_ID[it] }
                .distinctBy { it.stationId }
                .take(maxCount)
            if (matched.isNotEmpty()) return matched
        }
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return emptyList()
        }
        if (!GermanAvalancheCatalog.isInBavarianAvalancheArea(latitude, longitude)) {
            return emptyList()
        }
        return ALL_LWD_BAYERN_STATIONS
            .map { st ->
                st to GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
            }
            .filter { (_, dist) -> dist <= MAX_LWD_PROXIMITY_METERS }
            .sortedBy { it.second }
            .take(maxCount)
            .map { it.first }
    }

    /**
     * Resolves up to [maxCount] DWD Open Data mountain stations using [preferredIds] first, then
     * GPS proximity within German mountain regions (`<= 55 km`).
     */
    fun resolveDwdStations(
        preferredIds: List<String> = emptyList(),
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 2
    ): List<DwdStationSpec> {
        if (maxCount <= 0) return emptyList()
        if (preferredIds.isNotEmpty()) {
            val matched = preferredIds
                .mapNotNull { DWD_STATIONS_BY_ID[it.trim()] }
                .distinctBy { it.wmoId }
                .take(maxCount)
            if (matched.isNotEmpty()) return matched
        }
        if (!isInGermanMountains(latitude, longitude)) return emptyList()
        val lat = latitude!!
        val lon = longitude!!
        return ALL_DWD_STATIONS
            .map { st ->
                st to GeoMath.haversineDistanceMeters(lat, lon, st.latitude, st.longitude)
            }
            .filter { (_, dist) -> dist <= MAX_STATION_PROXIMITY_METERS }
            .sortedBy { it.second }
            .take(maxCount)
            .map { it.first }
    }

    // -------------------------------------------------------------------------
    // Webcam Provider Detection & Binary-Verified German Webcams (40 cameras)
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

    private fun fotoWebcamEu(
        slug: String,
        name: String,
        elevationMeters: Int
    ): ResortWebcam = ResortWebcam(
        id = "de_fw_$slug",
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://www.foto-webcam.eu/webcam/$slug/current/1200.jpg",
        webPageUrl = "https://www.foto-webcam.eu/webcam/$slug/"
    )

    private fun fotoWebcamOrg(
        slug: String,
        name: String,
        elevationMeters: Int
    ): ResortWebcam = ResortWebcam(
        id = "de_fwo_$slug",
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://www.foto-webcam.org/webcam/$slug/current/1200.jpg",
        webPageUrl = "https://www.foto-webcam.org/webcam/$slug/"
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
        "de_zugspitze" to listOf(
            fotoWebcamEu("zugspitze", "Zugspitze Gipfel", 2962),
            fotoWebcamEu("zugspitze-sued", "Zugspitze Süd / Platt", 2962),
            fotoWebcamEu("sonnalpin", "Sonnalpin Gletscher", 2600)
        ),
        "de_garmisch_classic" to listOf(
            fotoWebcamEu("kreuzeck", "Kreuzeck Bergstation", 1651),
            fotoWebcamEu("kandahar-express", "Kandahar-Express / Kreuzjoch", 1719),
            fotoWebcamEu("hausberg", "Hausberg", 1340)
        ),
        "de_oberstdorf_kleinwalsertal" to listOf(
            fotoWebcamEu("nebelhorn", "Nebelhorn Gipfelstation", 2224),
            fotoWebcamEu("fellhorn", "Fellhorn Gipfelstation", 1967),
            fotoWebcamEu("skiflugschanze", "Heini-Klopfer-Skiflugschanze", 1050)
        ),
        "de_brauneck" to listOf(
            feratelWebcam(
                id = "de_brauneck_3165",
                name = "Brauneck Bergstation",
                elevationMeters = 1555,
                camId = 3165,
                webPageUrl = "https://www.brauneck-bergbahn.de/webcams"
            ),
            fotoWebcamOrg("brauneck-garland", "Brauneck Garland", 1480),
            fotoWebcamOrg("brauneck-kotalm", "Brauneck Kotalm", 1350)
        ),
        "de_spitzingsee" to listOf(
            ResortWebcam(
                id = "de_spitzingsee_jagahuette",
                name = "Stümpfling Jagahütt'n",
                elevationMeters = 1506,
                previewImageUrl = "https://www1.camynocloud.at/alpenbahnen/stuempfling_jagahuette.jpg",
                webPageUrl = "https://www.alpenbahnen-spitzingsee.de/winter/webcams/"
            ),
            ResortWebcam(
                id = "de_spitzingsee_tal",
                name = "Stümpfling Talstation",
                elevationMeters = 1120,
                previewImageUrl = "https://www1.camynocloud.at/alpenbahnen/stuempfling_tal.jpg",
                webPageUrl = "https://www.alpenbahnen-spitzingsee.de/winter/webcams/"
            )
        ),
        "de_sudelfeld" to listOf(
            ResortWebcam(
                id = "de_sudelfeld_waldkopf",
                name = "Sudelfeld Waldkopf",
                elevationMeters = 1450,
                previewImageUrl = "https://webcams.sudelfeld.de/waldkopf.jpg",
                webPageUrl = "https://www.sudelfeld.de/webcams/"
            ),
            ResortWebcam(
                id = "de_sudelfeld_walleralm",
                name = "Sudelfeld Walleralm",
                elevationMeters = 1412,
                previewImageUrl = "https://webcams.sudelfeld.de/walleralm.jpg",
                webPageUrl = "https://www.sudelfeld.de/webcams/"
            ),
            feratelWebcam(
                id = "de_sudelfeld_3185",
                name = "Sudelfeld Panorama",
                elevationMeters = 1423,
                camId = 3185,
                webPageUrl = "https://www.sudelfeld.de/webcams/"
            )
        ),
        "de_wendelstein" to listOf(
            fotoWebcamEu("wendelstein-ost", "Wendelstein Ost", 1724),
            fotoWebcamEu("wendelstein-west", "Wendelstein West", 1724)
        ),
        "de_winklmoosalm" to listOf(
            ResortWebcam(
                id = "de_winklmoosalm_rossalm",
                name = "Winklmoosalm Rossalm",
                elevationMeters = 1200,
                previewImageUrl = "https://winklmoosalm.de/storage/services/webcam_rossalm.jpg",
                webPageUrl = "https://www.winklmoosalm.de/webcams"
            ),
            ResortWebcam(
                id = "de_winklmoosalm_scheibelberg",
                name = "Winklmoosalm Scheibelberg",
                elevationMeters = 1465,
                previewImageUrl = "https://winklmoosalm.de/storage/services/webcam_scheibelberg.jpg",
                webPageUrl = "https://www.winklmoosalm.de/webcams"
            )
        ),
        "de_jenner" to listOf(
            fotoWebcamEu("jenner-sued", "Jenner Süd", 1800),
            fotoWebcamEu("jenner-ost", "Jenner Ost", 1800)
        ),
        "de_oberjoch" to listOf(
            feratelWebcam(
                id = "de_oberjoch_3051",
                name = "Oberjoch Iseler / Wiedhag",
                elevationMeters = 1559,
                camId = 3051,
                webPageUrl = "https://www.bergbahnen-hindelang-oberjoch.de/webcams/"
            ),
            ResortWebcam(
                id = "de_oberjoch_cam1",
                name = "Oberjoch Bergbahnen Cam 1",
                elevationMeters = 1200,
                previewImageUrl = "https://www.bergbahnen-hindelang-oberjoch.de/wp-content/uploads/webcam01/webcam01.jpg",
                webPageUrl = "https://www.bergbahnen-hindelang-oberjoch.de/webcams/"
            )
        ),
        "de_balderschwang" to listOf(
            fotoWebcamEu("balderschwang-kreuzle", "Balderschwang Kreuzle", 1500)
        ),
        "de_grasgehren" to emptyList(),
        "de_feldberg" to listOf(
            ResortWebcam(
                id = "de_feldberg_seebuck",
                name = "Feldberg Seebuck",
                elevationMeters = 1448,
                previewImageUrl = "https://webcams.ftp-land-in-sicht.de/feldberg/webcam-seebuck640.jpg",
                webPageUrl = "https://www.liftverbund-feldberg.de/webcams"
            ),
            ResortWebcam(
                id = "de_feldberg_grafenmatt",
                name = "Feldberg Grafenmatt",
                elevationMeters = 1377,
                previewImageUrl = "https://webcam.hirsch-woelfl.de/stblasien/webcam/grafenmatt.jpg",
                webPageUrl = "https://www.liftverbund-feldberg.de/webcams"
            ),
            ResortWebcam(
                id = "de_feldberg_zeigerbahn",
                name = "Feldberg Zeigerbahn",
                elevationMeters = 1300,
                previewImageUrl = "https://webcam.hirsch-woelfl.de/stblasien/webcam/zeigerbahn.jpg",
                webPageUrl = "https://www.liftverbund-feldberg.de/webcams"
            )
        ),
        "de_grosser_arber" to listOf(
            fotoWebcamEu("berghaus-sonnenfels", "Berghaus Sonnenfels / Arber", 1100),
            ResortWebcam(
                id = "de_arber_nordhang",
                name = "Großer Arber Nordhang",
                elevationMeters = 1350,
                previewImageUrl = "https://scripts.arber.de/webcam/webcam/nordhang/current.jpg",
                webPageUrl = "https://www.arber.de/webcams/"
            ),
            ResortWebcam(
                id = "de_arber_osthang",
                name = "Großer Arber Osthang",
                elevationMeters = 1350,
                previewImageUrl = "https://scripts.arber.de/webcam/webcam/osthang/current.jpg",
                webPageUrl = "https://www.arber.de/webcams/"
            )
        ),
        "de_winterberg" to listOf(
            feratelWebcam(
                id = "de_winterberg_3081",
                name = "Winterberg Skiliftkarussell",
                elevationMeters = 780,
                camId = 3081,
                webPageUrl = "https://www.skiliftkarussell.de/aktuell/webcams/"
            ),
            ResortWebcam(
                id = "de_winterberg_bobhaus",
                name = "Winterberg Bobhaus",
                elevationMeters = 775,
                previewImageUrl = "https://sauerland.camera/webcam/winterberg-bobhaus/current/1200.jpg",
                webPageUrl = "https://sauerland.camera/webcam/winterberg-bobhaus/"
            ),
            ResortWebcam(
                id = "de_winterberg_kahler_asten",
                name = "Kahler Asten",
                elevationMeters = 841,
                previewImageUrl = "https://sauerland.camera/webcam/kahler-asten-sw/current/1200.jpg",
                webPageUrl = "https://sauerland.camera/webcam/kahler-asten-sw/"
            )
        ),
        "de_willingen" to listOf(
            fotoWebcamEu("ettelsberg", "Ettelsberg Hochheideturm", 838)
        ),
        "de_fichtelberg" to listOf(
            feratelWebcam(
                id = "de_fichtelberg_3115",
                name = "Fichtelberg Gipfel",
                elevationMeters = 1215,
                camId = 3115,
                webPageUrl = "https://www.fichtelberg-ski.de/webcams/"
            ),
            ResortWebcam(
                id = "de_fichtelberg_lift4",
                name = "Fichtelberg Lift 4",
                elevationMeters = 1100,
                previewImageUrl = "https://1215pass.de/webcam/1024/768/lift4.jpg",
                webPageUrl = "https://www.fichtelberg-ski.de/webcams/"
            )
        ),
        "de_wurmberg" to listOf(
            ResortWebcam(
                id = "de_wurmberg_seilbahn",
                name = "Wurmberg Seilbahn",
                elevationMeters = 971,
                previewImageUrl = "https://www.webcam-profi.de/bilder/wurmberg/seilbahn.jpg",
                webPageUrl = "https://www.wurmberg-seilbahn.de/webcam.html"
            ),
            ResortWebcam(
                id = "de_wurmberg_abfahrt",
                name = "Wurmberg Abfahrt",
                elevationMeters = 950,
                previewImageUrl = "https://www.webcam-profi.de/bilder/wurmberg/abfahrt.jpg",
                webPageUrl = "https://www.wurmberg-seilbahn.de/webcam.html"
            )
        )
    )

    fun webcamsForResort(resortId: String?): List<ResortWebcam> {
        if (resortId.isNullOrBlank()) return emptyList()
        return WEBCAMS_BY_RESORT_ID[resortId.trim()].orEmpty()
    }
}
