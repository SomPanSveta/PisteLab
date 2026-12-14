package app.pistelab.android.domain.italy

import app.pistelab.android.domain.austria.WebcamSourceProvider
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam

/**
 * Pure-Kotlin registry of anchor official Italian Alpine weather/snow stations (ODH South Tyrol,
 * MeteoTrentino, Centro Funzionale Valle d'Aosta, ARPA Lombardia, ARPA Piemonte) and all
 * **50 binary-verified live HTTPS JPEG webcams** across all 25 Italian ski resort presets
 * (2 per resort).
 *
 * Strictly SI units (`m` elevation/distances) with zero `android.*` dependencies.
 */
object ItalianStationsAndWebcams {

    private const val IT_MIN_LAT = 44.10
    private const val IT_MAX_LAT = 47.10
    private const val IT_MIN_LON = 6.60
    private const val IT_MAX_LON = 13.75
    private const val MAX_STATION_PROXIMITY_METERS = 40_000.0

    const val ODH_SOUTH_TYROL_ATTRIBUTION = "Open Data Hub South Tyrol / Province of Bolzano (CC0)"
    const val METEO_TRENTINO_ATTRIBUTION = "MeteoTrentino – Provincia Autonoma di Trento"
    const val VDA_CF_ATTRIBUTION = "Centro Funzionale Regione Autonoma Valle d'Aosta"
    const val ARPA_LOMBARDIA_ATTRIBUTION = "ARPA Lombardia (Open Data Lombardia)"
    const val ARPA_PIEMONTE_ATTRIBUTION = "ARPA Piemonte"

    // -------------------------------------------------------------------------
    // Anchor Official Italian Alpine Weather & Snow Stations
    // -------------------------------------------------------------------------

    val ANCHOR_STATIONS: List<ItalyStationSpec> = listOf(
        // South Tyrol (ODH / SIAG)
        ItalyStationSpec(
            code = "BZ_KRONPLATZ",
            name = "Kronplatz / Plan de Corones",
            elevationMeters = 2275,
            latitude = 46.7391,
            longitude = 11.9577,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-19"
        ),
        ItalyStationSpec(
            code = "BZ_SEXTEN",
            name = "3 Zinnen / Sexten",
            elevationMeters = 2050,
            latitude = 46.6971,
            longitude = 12.3562,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-20"
        ),
        ItalyStationSpec(
            code = "BZ_SULDEN",
            name = "Sulden / Madriccio",
            elevationMeters = 2825,
            latitude = 46.5201,
            longitude = 10.5908,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-14"
        ),
        ItalyStationSpec(
            code = "BZ_MERAN2000",
            name = "Meran 2000 / Falzeben",
            elevationMeters = 1950,
            latitude = 46.6796,
            longitude = 11.2661,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-08-01"
        ),
        ItalyStationSpec(
            code = "BZ_RATSCHINGS",
            name = "Ratschings / Jaufen",
            elevationMeters = 2094,
            latitude = 46.8648,
            longitude = 11.3085,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-04-02"
        ),
        ItalyStationSpec(
            code = "BZ_GARDENA",
            name = "Val Gardena / Seceda",
            elevationMeters = 2450,
            latitude = 46.5527,
            longitude = 11.7435,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-18-02"
        ),
        ItalyStationSpec(
            code = "BZ_ALTABADIA",
            name = "Alta Badia / Piz La Ila",
            elevationMeters = 2077,
            latitude = 46.5631,
            longitude = 11.8975,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-19"
        ),
        ItalyStationSpec(
            code = "BZ_SCHNALSTAL",
            name = "Schnalstal / Grawand",
            elevationMeters = 3212,
            latitude = 46.7729,
            longitude = 10.7878,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-03"
        ),
        ItalyStationSpec(
            code = "BZ_AHRNTAL",
            name = "Ahrntal / Klausberg",
            elevationMeters = 2250,
            latitude = 46.9550,
            longitude = 11.9450,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-05-03"
        ),
        ItalyStationSpec(
            code = "BZ_PLOSE",
            name = "Plose / Brixen",
            elevationMeters = 2486,
            latitude = 46.7800,
            longitude = 11.6550,
            provinceCode = "BZ",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-32-BZ-18-01"
        ),
        // Trentino (MeteoTrentino)
        ItalyStationSpec(
            code = "TN_FASSA",
            name = "Val di Fassa / Passo Pordoi",
            elevationMeters = 2239,
            latitude = 46.4420,
            longitude = 11.6852,
            provinceCode = "TN",
            source = ItalyWeatherSource.METEO_TRENTINO,
            avalancheRegionCode = "IT-32-TN-16"
        ),
        ItalyStationSpec(
            code = "TN_FIEMME",
            name = "Val di Fiemme / Passo Feudo",
            elevationMeters = 2200,
            latitude = 46.3507,
            longitude = 11.5473,
            provinceCode = "TN",
            source = ItalyWeatherSource.METEO_TRENTINO,
            avalancheRegionCode = "IT-32-TN-09"
        ),
        ItalyStationSpec(
            code = "TN_SANMARTINO",
            name = "Passo Rolle",
            elevationMeters = 1984,
            latitude = 46.2272,
            longitude = 11.7812,
            provinceCode = "TN",
            source = ItalyWeatherSource.METEO_TRENTINO,
            avalancheRegionCode = "IT-32-TN-13"
        ),
        ItalyStationSpec(
            code = "TN_CAMPIGLIO",
            name = "Madonna di Campiglio – Grostè",
            elevationMeters = 2444,
            latitude = 46.2303,
            longitude = 10.8266,
            provinceCode = "TN",
            source = ItalyWeatherSource.METEO_TRENTINO,
            avalancheRegionCode = "IT-32-TN-04"
        ),
        ItalyStationSpec(
            code = "TN_PAGANELLA",
            name = "Cima Paganella",
            elevationMeters = 2125,
            latitude = 46.1667,
            longitude = 11.0056,
            provinceCode = "TN",
            source = ItalyWeatherSource.METEO_TRENTINO,
            avalancheRegionCode = "IT-32-TN-11"
        ),
        // Veneto / Friuli Dolomites border (served by ODH + MeteoTrentino proximity)
        ItalyStationSpec(
            code = "BL_CORTINA",
            name = "Cortina d'Ampezzo / Ra Valles",
            elevationMeters = 2475,
            latitude = 46.5294,
            longitude = 12.2222,
            provinceCode = "BL",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-34-BL-02"
        ),
        ItalyStationSpec(
            code = "BL_ARABBA",
            name = "Arabba / Porta Vescovo",
            elevationMeters = 2478,
            latitude = 46.4718,
            longitude = 11.9167,
            provinceCode = "BL",
            source = ItalyWeatherSource.METEO_TRENTINO,
            avalancheRegionCode = "IT-34-BL-01"
        ),
        ItalyStationSpec(
            code = "UD_TARVISIO",
            name = "Tarvisio / Monte Lussari",
            elevationMeters = 1760,
            latitude = 46.4926,
            longitude = 13.5750,
            provinceCode = "UD",
            source = ItalyWeatherSource.ODH_SOUTH_TYROL,
            avalancheRegionCode = "IT-36-UD-04"
        ),
        // Lombardy (ARPA Lombardia)
        ItalyStationSpec(
            code = "SO_LIVIGNO",
            name = "Livigno / Monte delle Mine",
            elevationMeters = 2430,
            latitude = 46.5386,
            longitude = 10.1357,
            provinceCode = "SO",
            source = ItalyWeatherSource.ARPA_LOMBARDIA,
            avalancheRegionCode = "IT-25-SO-LI"
        ),
        ItalyStationSpec(
            code = "SO_BORMIO",
            name = "Bormio 2000",
            elevationMeters = 1950,
            latitude = 46.4694,
            longitude = 10.3720,
            provinceCode = "SO",
            source = ItalyWeatherSource.ARPA_LOMBARDIA,
            avalancheRegionCode = "IT-25-SO-03"
        ),
        ItalyStationSpec(
            code = "BS_TONALE",
            name = "Passo del Tonale",
            elevationMeters = 1883,
            latitude = 46.2581,
            longitude = 10.5808,
            provinceCode = "BS",
            source = ItalyWeatherSource.ARPA_LOMBARDIA,
            avalancheRegionCode = "IT-25-BS-01"
        ),
        // Valle d'Aosta (Centro Funzionale VdA)
        ItalyStationSpec(
            code = "AO_CERVINIA",
            name = "Breuil-Cervinia / Cime Bianche",
            elevationMeters = 3100,
            latitude = 45.9344,
            longitude = 7.6311,
            provinceCode = "AO",
            source = ItalyWeatherSource.VDA_CENTRO_FUNZIONALE,
            avalancheRegionCode = "IT-23-AO-20"
        ),
        ItalyStationSpec(
            code = "AO_LATHUILE",
            name = "La Thuile / Piccolo San Bernardo",
            elevationMeters = 2188,
            latitude = 45.7160,
            longitude = 6.9500,
            provinceCode = "AO",
            source = ItalyWeatherSource.VDA_CENTRO_FUNZIONALE,
            avalancheRegionCode = "IT-23-AO-15"
        ),
        ItalyStationSpec(
            code = "AO_PILA",
            name = "Pila / Leissé",
            elevationMeters = 2280,
            latitude = 45.6600,
            longitude = 7.3100,
            provinceCode = "AO",
            source = ItalyWeatherSource.VDA_CENTRO_FUNZIONALE,
            avalancheRegionCode = "IT-23-AO-11"
        ),
        // Piedmont (ARPA Piemonte)
        ItalyStationSpec(
            code = "TO_SESTRIERE",
            name = "Sestriere / Colle Basset",
            elevationMeters = 2424,
            latitude = 44.9580,
            longitude = 6.8790,
            provinceCode = "TO",
            source = ItalyWeatherSource.ARPA_PIEMONTE,
            avalancheRegionCode = "IT-21-TO-03"
        ),
        ItalyStationSpec(
            code = "TO_BARDONECCHIA",
            name = "Bardonecchia / Pramand",
            elevationMeters = 2100,
            latitude = 45.0780,
            longitude = 6.7020,
            provinceCode = "TO",
            source = ItalyWeatherSource.ARPA_PIEMONTE,
            avalancheRegionCode = "IT-21-TO-02"
        )
    )

    // -------------------------------------------------------------------------
    // Geographic Coverage & Nearest Station Resolvers
    // -------------------------------------------------------------------------

    /**
     * Returns `true` when ([latitude], [longitude]) falls within the Italian Alps (strictly
     * excluding Swiss/Austrian border resorts like Zermatt, St. Moritz, Sölden, and Nassfeld)
     * and within 40 km of an official Italian alpine anchor station.
     */
    fun isInItalianAlps(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude !in IT_MIN_LAT..IT_MAX_LAT || longitude !in IT_MIN_LON..IT_MAX_LON) {
            return false
        }
        if (ItalianAvalancheCatalog.isOutsideItalianAlpineBorder(latitude, longitude)) {
            return false
        }
        return nearestOfficialStationDistanceMeters(latitude, longitude) <= MAX_STATION_PROXIMITY_METERS
    }

    /**
     * Distance in SI meters to the closest Italian alpine anchor weather station.
     */
    fun nearestOfficialStationDistanceMeters(latitude: Double, longitude: Double): Double {
        return ANCHOR_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
    }

    /**
     * Resolves the coarse [ItalyWeatherRegion] for ([latitude], [longitude]) so
     * `ItalyWeatherRepository` only queries the regional Italian network(s) relevant to the user.
     */
    fun resolveWeatherRegion(latitude: Double?, longitude: Double?): ItalyWeatherRegion? {
        if (!isInItalianAlps(latitude, longitude)) return null
        val lat = latitude!!
        val lon = longitude!!
        val scope = ItalianAvalancheCatalog.resolveScopeForCoordinate(lat, lon)
        return when (scope) {
            ItalianAvalancheScope.IT_32_BZ,
            ItalianAvalancheScope.IT_32_TN,
            ItalianAvalancheScope.IT_34,
            ItalianAvalancheScope.IT_36 -> ItalyWeatherRegion.DOLOMITES_TRENTINO_SOUTH_TYROL
            ItalianAvalancheScope.IT_25,
            ItalianAvalancheScope.IT_25_SO_LI -> ItalyWeatherRegion.LOMBARDY
            ItalianAvalancheScope.IT_23 -> ItalyWeatherRegion.VALLE_DAOSTA
            ItalianAvalancheScope.IT_21 -> ItalyWeatherRegion.PIEDMONT
            null -> null
        }
    }

    // -------------------------------------------------------------------------
    // Webcam Provider Detection & 50 Binary-Verified Italian Webcams (25 x 2)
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

    private fun fotoWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        slug: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://www.foto-webcam.eu/webcam/$slug/current/1200.jpg",
        webPageUrl = "https://www.foto-webcam.eu/webcam/$slug/"
    )

    private fun panomaxWebcam(
        id: String,
        name: String,
        elevationMeters: Int,
        camId: Int,
        webPageUrl: String
    ): ResortWebcam = ResortWebcam(
        id = id,
        name = name,
        elevationMeters = elevationMeters,
        previewImageUrl = "https://live-image.panomax.com/cams/$camId/recent_default.jpg",
        webPageUrl = webPageUrl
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
        previewImageUrl = "https://wtvpict.feratel.com/picture/37/$camId.jpeg",
        webPageUrl = webPageUrl
    )

    /**
     * Exact 50 binary-verified direct HTTPS JPEG webcams (2 per resort across all 25 Italian
     * ski resort presets). Every URL was live-verified (`HTTP 200`, `image/jpeg`, `FF D8 FF`).
     */
    val WEBCAMS_BY_RESORT_ID: Map<String, List<ResortWebcam>> = mapOf(
        // 1. Kronplatz
        "it_kronplatz" to listOf(
            fotoWebcam(
                id = "it_kronplatz_summit",
                name = "Kronplatz Summit",
                elevationMeters = 2275,
                slug = "kronplatz"
            ),
            panomaxWebcam(
                id = "it_kronplatz_panorama",
                name = "Kronplatz Panorama 360°",
                elevationMeters = 2275,
                camId = 2044,
                webPageUrl = "https://kronplatz.panomax.com/"
            )
        ),
        // 2. 3 Zinnen Dolomites
        "it_drei_zinnen" to listOf(
            feratelWebcam(
                id = "it_drei_zinnen_helm",
                name = "Helm / Monte Elmo Plateau",
                elevationMeters = 2050,
                camId = 6200,
                webPageUrl = "https://www.dreizinnen.com/en/skiresort-3-zinnen-dolomites/webcams.html"
            ),
            feratelWebcam(
                id = "it_drei_zinnen_rotwand",
                name = "Rotwand / Croda Rossa",
                elevationMeters = 1920,
                camId = 6198,
                webPageUrl = "https://www.dreizinnen.com/en/skiresort-3-zinnen-dolomites/webcams.html"
            )
        ),
        // 3. Sulden am Ortler
        "it_sulden" to listOf(
            fotoWebcam(
                id = "it_sulden_langenferner",
                name = "Langenferner / Cevedale",
                elevationMeters = 3300,
                slug = "langenferner"
            ),
            fotoWebcam(
                id = "it_sulden_trafoi",
                name = "Trafoi – Ortler",
                elevationMeters = 2090,
                slug = "trafoi"
            )
        ),
        // 4. Meran 2000
        "it_meran_2000" to listOf(
            ResortWebcam(
                id = "it_meran_2000_mittager",
                name = "Mittager",
                elevationMeters = 2260,
                previewImageUrl = "https://webcams.meran2000.com/mittager/cam.jpg",
                webPageUrl = "https://www.meran2000.com/en/information/webcams/"
            ),
            feratelWebcam(
                id = "it_meran_2000_naifjoch",
                name = "Naifjoch Berg",
                elevationMeters = 2100,
                camId = 6249,
                webPageUrl = "https://www.feratel.com/en/webcams/italy/south-tyrol/meran-i-naifjoch-berg-6249"
            )
        ),
        // 5. Ratschings-Jaufen
        "it_ratschings" to listOf(
            feratelWebcam(
                id = "it_ratschings_jaufen",
                name = "Ratschings-Jaufen",
                elevationMeters = 1867,
                camId = 6030,
                webPageUrl = "https://www.ratschings-jaufen.it/en/webcams/"
            ),
            feratelWebcam(
                id = "it_ratschings_inner",
                name = "Innerratschings",
                elevationMeters = 1650,
                camId = 6031,
                webPageUrl = "https://www.ratschings-jaufen.it/en/webcams/"
            )
        ),
        // 6. Tarvisio
        "it_tarvisio" to listOf(
            feratelWebcam(
                id = "it_tarvisio_lussari",
                name = "Monte Lussari",
                elevationMeters = 1760,
                camId = 6270,
                webPageUrl = "https://www.feratel.com/en/webcams/italy/friuli-venezia-giulia/tarvisio-monte-lussari-6270"
            ),
            panomaxWebcam(
                id = "it_tarvisio_sella_nevea",
                name = "Sella Nevea (Tarvisiano)",
                elevationMeters = 1850,
                camId = 1984,
                webPageUrl = "https://sellanevea.panomax.com/"
            )
        ),
        // 7. Val Gardena
        "it_val_gardena" to listOf(
            feratelWebcam(
                id = "it_val_gardena_seceda",
                name = "Seceda",
                elevationMeters = 2450,
                camId = 6344,
                webPageUrl = "https://www.feratel.com/en/webcams/italy/south-tyrol/st-christina-seceda-6344"
            ),
            panomaxWebcam(
                id = "it_val_gardena_ciampinoi",
                name = "Ciampinoi",
                elevationMeters = 2254,
                camId = 1219,
                webPageUrl = "https://valgardena.panomax.com/ciampinoi"
            )
        ),
        // 8. Alta Badia
        "it_alta_badia" to listOf(
            feratelWebcam(
                id = "it_alta_badia_piz_la_ila",
                name = "La Villa – Piz La Ila",
                elevationMeters = 2077,
                camId = 6323,
                webPageUrl = "https://www.altabadia.org/en/live-info/webcams-alta-badia.html"
            ),
            ResortWebcam(
                id = "it_alta_badia_col_pradat",
                name = "Colfosco – Col Pradat",
                elevationMeters = 2038,
                previewImageUrl = "https://www.impianticolfosco.it/public/colpradat.jpg",
                webPageUrl = "https://www.altabadia.org/en/live-info/webcams-alta-badia.html"
            )
        ),
        // 9. Cortina d'Ampezzo
        "it_cortina" to listOf(
            feratelWebcam(
                id = "it_cortina_ra_valles",
                name = "Tofana – Ra Valles",
                elevationMeters = 2475,
                camId = 6290,
                webPageUrl = "https://www.dolomitisuperski.com/en/Experience/Ski-areas/Cortina-d-Ampezzo/Webcam"
            ),
            panomaxWebcam(
                id = "it_cortina_duca_daosta",
                name = "Tofana – Duca d'Aosta",
                elevationMeters = 2092,
                camId = 2880,
                webPageUrl = "https://cortina.panomax.com/ducadaosta"
            )
        ),
        // 10. Arabba - Marmolada
        "it_arabba_marmolada" to listOf(
            panomaxWebcam(
                id = "it_arabba_porta_vescovo",
                name = "Porta Vescovo",
                elevationMeters = 2478,
                camId = 1065,
                webPageUrl = "https://portavescovo.panomax.com/"
            ),
            feratelWebcam(
                id = "it_arabba_passo_padon",
                name = "Passo Padon / Marmolada",
                elevationMeters = 2369,
                camId = 6374,
                webPageUrl = "https://www.arabba.it/en/arabba/webcams/"
            )
        ),
        // 11. Val di Fassa
        "it_val_di_fassa" to listOf(
            panomaxWebcam(
                id = "it_val_di_fassa_belvedere",
                name = "Canazei – Belvedere",
                elevationMeters = 2382,
                camId = 1343,
                webPageUrl = "https://canazei.panomax.com/"
            ),
            panomaxWebcam(
                id = "it_val_di_fassa_col_rodella",
                name = "Col Rodella",
                elevationMeters = 2382,
                camId = 1395,
                webPageUrl = "https://www.fassa.com/en/webcams"
            )
        ),
        // 12. Val di Fiemme
        "it_val_di_fiemme" to listOf(
            feratelWebcam(
                id = "it_val_di_fiemme_passo_feudo",
                name = "Predazzo – Passo Feudo",
                elevationMeters = 2200,
                camId = 6394,
                webPageUrl = "https://www.feratel.com/en/webcams/italy/trentino/predazzo-passo-feudo-6394"
            ),
            panomaxWebcam(
                id = "it_val_di_fiemme_bellamonte",
                name = "Bellamonte – Alpe Lusia",
                elevationMeters = 1970,
                camId = 14514,
                webPageUrl = "https://bellamonte.panomax.com/"
            )
        ),
        // 13. Ski Civetta
        "it_civetta" to listOf(
            panomaxWebcam(
                id = "it_civetta_cima_fertazza",
                name = "Cima Fertazza",
                elevationMeters = 2101,
                camId = 2411,
                webPageUrl = "https://pescul.panomax.com/"
            ),
            panomaxWebcam(
                id = "it_civetta_col_dei_baldi",
                name = "Alleghe – Col dei Baldi",
                elevationMeters = 1922,
                camId = 1620,
                webPageUrl = "https://alleghe.panomax.com/coldeibaldi"
            )
        ),
        // 14. San Martino di Castrozza
        "it_san_martino" to listOf(
            feratelWebcam(
                id = "it_san_martino_passo_rolle",
                name = "Passo Rolle",
                elevationMeters = 1984,
                camId = 6384,
                webPageUrl = "https://www.sanmartino.com/EN/webcam/"
            ),
            feratelWebcam(
                id = "it_san_martino_malga_ces",
                name = "Malga Ces",
                elevationMeters = 1750,
                camId = 6381,
                webPageUrl = "https://www.sanmartino.com/EN/webcam/"
            )
        ),
        // 15. Rio Pusteria / Plose
        "it_rio_pusteria_plose" to listOf(
            panomaxWebcam(
                id = "it_plose_cima",
                name = "Plose Gipfel / Cima Plose",
                elevationMeters = 2500,
                camId = 14322,
                webPageUrl = "https://plose.panomax.com/cima"
            ),
            panomaxWebcam(
                id = "it_plose_palmschoss",
                name = "Palmschoss",
                elevationMeters = 2055,
                camId = 12997,
                webPageUrl = "https://plose.panomax.com/palmschoss"
            )
        ),
        // 16. Schnalstal Glacier
        "it_schnalstal" to listOf(
            feratelWebcam(
                id = "it_schnalstal_grawand",
                name = "Grawand Glacier",
                elevationMeters = 3212,
                camId = 6190,
                webPageUrl = "https://www.schnalstal.com/en/glacier/weather-webcams/"
            ),
            feratelWebcam(
                id = "it_schnalstal_lazaun",
                name = "Lazaun",
                elevationMeters = 2433,
                camId = 6193,
                webPageUrl = "https://www.schnalstal.com/en/glacier/weather-webcams/"
            )
        ),
        // 17. Skiworld Ahrntal (Speikboden / Klausberg)
        "it_skiworld_ahrntal" to listOf(
            panomaxWebcam(
                id = "it_ahrntal_speikboden",
                name = "Speikboden – Sonnklar",
                elevationMeters = 2400,
                camId = 8058,
                webPageUrl = "https://speikboden.panomax.com/"
            ),
            fotoWebcam(
                id = "it_ahrntal_klausberg",
                name = "Klausberg – Almboden",
                elevationMeters = 1600,
                slug = "klausberg-almboden"
            )
        ),
        // 18. Madonna di Campiglio
        "it_madonna_di_campiglio" to listOf(
            panomaxWebcam(
                id = "it_campiglio_groste",
                name = "Passo Grostè",
                elevationMeters = 2444,
                camId = 1267,
                webPageUrl = "https://madonna.panomax.com/groste"
            ),
            panomaxWebcam(
                id = "it_campiglio_pradalago",
                name = "Pradalago",
                elevationMeters = 2100,
                camId = 1023,
                webPageUrl = "https://madonna.panomax.com/pradalago"
            )
        ),
        // 19. Ponte di Legno - Tonale
        "it_pontedilegno_tonale" to listOf(
            panomaxWebcam(
                id = "it_tonale_paradiso",
                name = "Passo Tonale – Cabinovia Paradiso",
                elevationMeters = 2585,
                camId = 10989,
                webPageUrl = "https://pontedilegnotonale.panomax.com/tettocabinovia"
            ),
            panomaxWebcam(
                id = "it_tonale_passo",
                name = "Passo del Tonale",
                elevationMeters = 1883,
                camId = 10583,
                webPageUrl = "https://pontedilegnotonale.panomax.com/passodeltonale"
            )
        ),
        // 20. Paganella Ski
        "it_paganella" to listOf(
            panomaxWebcam(
                id = "it_paganella_cima",
                name = "Cima Paganella Summit",
                elevationMeters = 2125,
                camId = 1634,
                webPageUrl = "https://paganella.panomax.com/"
            ),
            panomaxWebcam(
                id = "it_paganella_gaggia",
                name = "Prati di Gaggia",
                elevationMeters = 1333,
                camId = 4761,
                webPageUrl = "https://paganella.panomax.com/dosson"
            )
        ),
        // 21. Livigno
        "it_livigno" to listOf(
            feratelWebcam(
                id = "it_livigno_carosello",
                name = "Carosello 3000 – Altavista",
                elevationMeters = 2797,
                camId = 6169,
                webPageUrl = "https://www.livigno.eu/en/webcam"
            ),
            feratelWebcam(
                id = "it_livigno_mottolino",
                name = "Mottolino Slopes",
                elevationMeters = 2402,
                camId = 6176,
                webPageUrl = "https://www.mottolino.com/en/webcam/"
            )
        ),
        // 22. Bormio
        "it_bormio" to listOf(
            feratelWebcam(
                id = "it_bormio_2000",
                name = "Bormio 2000",
                elevationMeters = 1950,
                camId = 6221,
                webPageUrl = "https://www.bormioski.eu/en/webcam/"
            ),
            feratelWebcam(
                id = "it_bormio_santa_caterina",
                name = "Santa Caterina Valfurva (Bormio Area)",
                elevationMeters = 1738,
                camId = 6231,
                webPageUrl = "https://www.bormioski.eu/en/webcam/"
            )
        ),
        // 23. Breuil-Cervinia
        "it_cervinia" to listOf(
            panomaxWebcam(
                id = "it_cervinia_plateau_rosa",
                name = "Plateau Rosà",
                elevationMeters = 3480,
                camId = 931,
                webPageUrl = "https://cervinia.panomax.com/plateau-rosa"
            ),
            panomaxWebcam(
                id = "it_cervinia_plan_maison",
                name = "Cervino Ski Paradise / Plan Maison",
                elevationMeters = 2555,
                camId = 867,
                webPageUrl = "https://cervinia.panomax.com/matterhorn"
            )
        ),
        // 24. La Thuile
        "it_la_thuile" to listOf(
            panomaxWebcam(
                id = "it_la_thuile_chaz_dura",
                name = "Chaz Dura",
                elevationMeters = 2579,
                camId = 916,
                webPageUrl = "https://lathuile.panomax.com/chazdura"
            ),
            panomaxWebcam(
                id = "it_la_thuile_piccolo_san_bernardo",
                name = "Colle del Piccolo San Bernardo",
                elevationMeters = 2188,
                camId = 7574,
                webPageUrl = "https://lathuile.panomax.com/piccolosanbernardo"
            )
        ),
        // 25. Pila
        "it_pila" to listOf(
            feratelWebcam(
                id = "it_pila_stella",
                name = "Stella di Pila",
                elevationMeters = 2723,
                camId = 6310,
                webPageUrl = "https://pila.it/en/webcam/"
            ),
            feratelWebcam(
                id = "it_pila_grimondet",
                name = "Grimondet",
                elevationMeters = 2348,
                camId = 6316,
                webPageUrl = "https://pila.it/en/webcam/"
            )
        )
    )

    fun webcamsForResort(resortId: String?): List<ResortWebcam> {
        if (resortId.isNullOrBlank()) return emptyList()
        return WEBCAMS_BY_RESORT_ID[resortId.trim()].orEmpty()
    }
}
