package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.SlovakHtmlResortKey
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * TMR (Tatry mountain resorts) live operational feed targets in Slovakia.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class TmrResortKey(
    val liftsUrl: String,
    val slopesUrl: String,
    val sectionTitleFilter: String?,
    val providerName: String,
    val canonicalName: String
) {
    JASNA(
        liftsUrl = "https://laravel.jasna.sk/api/jasna/lanovky",
        slopesUrl = "https://laravel.jasna.sk/api/jasna/snehove-zjazdovky",
        sectionTitleFilter = null,
        providerName = "TMR Live (jasna.sk)",
        canonicalName = "Jasná – Nízke Tatry"
    ),
    TATRANSKA_LOMNICA(
        liftsUrl = "https://laravel.vt.sk/api/vt/lanovky",
        slopesUrl = "https://laravel.vt.sk/api/vt/snehove-zjazdovky",
        sectionTitleFilter = "Tatranská Lomnica",
        providerName = "TMR Live (vt.sk)",
        canonicalName = "Tatranská Lomnica"
    ),
    STRBSKE_PLESO(
        liftsUrl = "https://laravel.vt.sk/api/vt/lanovky",
        slopesUrl = "https://laravel.vt.sk/api/vt/snehove-zjazdovky",
        sectionTitleFilter = "Štrbské Pleso",
        providerName = "TMR Live (vt.sk)",
        canonicalName = "Štrbské Pleso"
    ),
    STARY_SMOKOVEC(
        liftsUrl = "https://laravel.vt.sk/api/vt/lanovky",
        slopesUrl = "https://laravel.vt.sk/api/vt/snehove-zjazdovky",
        sectionTitleFilter = "Starý Smokovec",
        providerName = "TMR Live (vt.sk)",
        canonicalName = "Starý Smokovec"
    )
}

/**
 * Official EAWS (European Avalanche Warning Services) Slovakia regions published by HZS (`laviny.sk`).
 */
enum class EawsAvalancheRegion(
    val code: String,
    val centerLat: Double,
    val centerLon: Double
) {
    SK_01("SK-01", 49.185, 20.235), // High Tatras – East (Tatranská Lomnica, Starý Smokovec, Bachledka)
    SK_02("SK-02", 49.155, 20.045), // High Tatras – West (Štrbské Pleso)
    SK_03("SK-03", 49.205, 19.740), // Western Tatras (Roháče – Spálená)
    SK_04("SK-04", 48.910, 20.020), // Low Tatras – East
    SK_05("SK-05", 48.944, 19.592), // Low Tatras – West (Jasná – Chopok)
    SK_06("SK-06", 48.895, 19.160), // Veľká Fatra (Donovaly)
    SK_07("SK-07", 49.205, 19.045), // Krivánska Malá Fatra (Vrátna, Kubínska hoľa)
    SK_08("SK-08", 49.095, 18.820); // Lúčanská Malá Fatra

    companion object {
        fun fromCode(rawCode: String?): EawsAvalancheRegion? {
            val cleaned = rawCode?.trim()?.uppercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.code == cleaned }
        }
    }
}

/**
 * Official SHMÚ automatic mountain / alpine valley weather station definition (SI meters).
 */
data class ShmuStationSpec(
    val stationId: Int,
    val name: String,
    val elevationMeters: Int,
    val latitude: Double,
    val longitude: Double
)

/**
 * Live resort webcam metadata with fast JPEG thumbnail preview and official web camera page.
 */
data class ResortWebcam(
    val id: String,
    val name: String,
    val elevationMeters: Int,
    val previewImageUrl: String,
    val webPageUrl: String
)

/**
 * Built-in preset for top Slovak ski resorts with verified coordinates, summit/base elevations
 * (SI meters), optional live TMR or Slovak HTML/JSON feed target, SHMÚ weather station IDs,
 * HZS EAWS avalanche region, and live webcam feeds.
 */
data class SlovakSkiResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val latitude: Double,
    val longitude: Double,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val matchRadiusMeters: Double,
    val tmrResortKey: TmrResortKey? = null,
    val liveFeedTarget: BuiltInLiveFeedTarget? = null,
    val shmuStationIds: List<Int> = emptyList(),
    val avalancheRegion: EawsAvalancheRegion,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun resolvedLiveFeedTarget(): BuiltInLiveFeedTarget? =
        liveFeedTarget ?: tmrResortKey?.let(BuiltInLiveFeedTarget.TmrSite::fromSlovakKey)

    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "SK",
        latitude = latitude,
        longitude = longitude,
        summitElevationMeters = summitElevationMeters,
        baseElevationMeters = baseElevationMeters,
        isPinned = false,
        source = ResortSource.PRESET,
        adminRegion = mountainRange
    )
}

/**
 * Canonical pure-Kotlin registry of Slovak ski resorts, SHMÚ high-mountain weather stations,
 * EAWS HZS avalanche regions, and verified HTTPS JPEG webcams.
 */
object SlovakResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    // Bounding box covering Slovak alpine ski mountain ranges (Fatras, Tatras & Volovské vrchy)
    private const val SK_MOUNTAINS_MIN_LAT = 48.60
    private const val SK_MOUNTAINS_MAX_LAT = 49.55
    private const val SK_MOUNTAINS_MIN_LON = 18.60
    private const val SK_MOUNTAINS_MAX_LON = 21.10

    // Official SHMÚ Open Data stations (ind_kli)
    val STATION_CHOPOK = ShmuStationSpec(
        stationId = 11916,
        name = "Chopok",
        elevationMeters = 2005,
        latitude = 48.9436,
        longitude = 19.5892
    )
    val STATION_LOMNICKY_STIT = ShmuStationSpec(
        stationId = 11930,
        name = "Lomnický štít",
        elevationMeters = 2635,
        latitude = 49.1953,
        longitude = 20.2131
    )
    val STATION_SKALNATE_PLESO = ShmuStationSpec(
        stationId = 11931,
        name = "Skalnaté pleso",
        elevationMeters = 1778,
        latitude = 49.1894,
        longitude = 20.2342
    )
    val STATION_STRBSKE_PLESO = ShmuStationSpec(
        stationId = 11933,
        name = "Štrbské Pleso",
        elevationMeters = 1322,
        latitude = 49.1194,
        longitude = 20.0631
    )
    val STATION_POPRAD_TATRY = ShmuStationSpec(
        stationId = 11934,
        name = "Poprad – Tatry",
        elevationMeters = 694,
        latitude = 49.0736,
        longitude = 20.2411
    )
    val STATION_LIESEK = ShmuStationSpec(
        stationId = 11918,
        name = "Liesek",
        elevationMeters = 692,
        latitude = 49.3694,
        longitude = 19.6761
    )
    val STATION_ORAVSKA_LESNA = ShmuStationSpec(
        stationId = 11868,
        name = "Oravská Lesná",
        elevationMeters = 780,
        latitude = 49.3667,
        longitude = 19.1833
    )
    val STATION_TELGART = ShmuStationSpec(
        stationId = 11938,
        name = "Telgárt",
        elevationMeters = 901,
        latitude = 48.8486,
        longitude = 20.1892
    )
    val STATION_KOJSOVSKA_HOLA = ShmuStationSpec(
        stationId = 11958,
        name = "Kojšovská hoľa",
        elevationMeters = 1245,
        latitude = 48.7829,
        longitude = 20.9870
    )
    val STATION_TATRANSKA_JAVORINA = ShmuStationSpec(
        stationId = 11936,
        name = "Tatranská Javorina",
        elevationMeters = 1017,
        latitude = 49.2639,
        longitude = 20.1394
    )
    val STATION_PODBANSKE = ShmuStationSpec(
        stationId = 11876,
        name = "Podbanské",
        elevationMeters = 972,
        latitude = 49.1401,
        longitude = 19.9090
    )
    val STATION_DONOVALY = ShmuStationSpec(
        stationId = 11894,
        name = "Donovaly",
        elevationMeters = 965,
        latitude = 48.8751,
        longitude = 19.2235
    )
    val STATION_TATRANSKA_LOMNICA = ShmuStationSpec(
        stationId = 11935,
        name = "Tatranská Lomnica",
        elevationMeters = 835,
        latitude = 49.1664,
        longitude = 20.2853
    )
    val STATION_ORAVICE = ShmuStationSpec(
        stationId = 11919,
        name = "Oravice",
        elevationMeters = 802,
        latitude = 49.3014,
        longitude = 19.7494
    )
    val STATION_LIPTOVSKA_OSADA = ShmuStationSpec(
        stationId = 11908,
        name = "Liptovská Osada",
        elevationMeters = 618,
        latitude = 48.9506,
        longitude = 19.2722
    )
    val STATION_ORAVSKY_PODZAMOK = ShmuStationSpec(
        stationId = 11892,
        name = "Oravský Podzámok",
        elevationMeters = 530,
        latitude = 49.2622,
        longitude = 19.3691
    )
    val STATION_RUZOMBEROK = ShmuStationSpec(
        stationId = 11872,
        name = "Ružomberok – Štiavnička",
        elevationMeters = 507,
        latitude = 49.0717,
        longitude = 19.3409
    )
    val STATION_ZABOKREKY = ShmuStationSpec(
        stationId = 11893,
        name = "Žabokreky pri Martine",
        elevationMeters = 427,
        latitude = 49.0267,
        longitude = 18.9228
    )
    val STATION_CADCA = ShmuStationSpec(
        stationId = 11866,
        name = "Čadca",
        elevationMeters = 420,
        latitude = 49.4308,
        longitude = 18.8091
    )
    val STATION_ZILINA = ShmuStationSpec(
        stationId = 11865,
        name = "Žilina",
        elevationMeters = 358,
        latitude = 49.2114,
        longitude = 18.7711
    )

    val ALL_SHMU_STATIONS: List<ShmuStationSpec> = listOf(
        STATION_LOMNICKY_STIT,
        STATION_CHOPOK,
        STATION_SKALNATE_PLESO,
        STATION_STRBSKE_PLESO,
        STATION_KOJSOVSKA_HOLA,
        STATION_TATRANSKA_JAVORINA,
        STATION_PODBANSKE,
        STATION_DONOVALY,
        STATION_TELGART,
        STATION_TATRANSKA_LOMNICA,
        STATION_ORAVICE,
        STATION_ORAVSKA_LESNA,
        STATION_POPRAD_TATRY,
        STATION_LIESEK,
        STATION_LIPTOVSKA_OSADA,
        STATION_ORAVSKY_PODZAMOK,
        STATION_RUZOMBEROK,
        STATION_ZABOKREKY,
        STATION_CADCA,
        STATION_ZILINA
    )

    val SHMU_STATIONS_BY_ID: Map<Int, ShmuStationSpec> = ALL_SHMU_STATIONS.associateBy { it.stationId }

    val JASNA = SlovakSkiResortPreset(
        id = "sk_jasna",
        name = "Jasná – Nízke Tatry",
        shortName = "Jasná",
        aliases = listOf(
            "jasna",
            "jasna nizke tatry",
            "jasna chopok",
            "chopok",
            "demanovska dolina",
            "biela put",
            "priehyba",
            "kosodrevina",
            "zahradky",
            "srdiecko",
            "krupova",
            "jasna lucky"
        ),
        mountainRange = "Nízke Tatry",
        latitude = 48.9438,
        longitude = 19.5924,
        summitElevationMeters = 2004,
        baseElevationMeters = 943,
        matchRadiusMeters = 8_500.0,
        tmrResortKey = TmrResortKey.JASNA,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.fromSlovakKey(TmrResortKey.JASNA),
        shmuStationIds = listOf(STATION_CHOPOK.stationId, STATION_TELGART.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_05,
        webcams = listOf(
            ResortWebcam(
                id = "jasna_chopok",
                name = "Chopok",
                elevationMeters = 2024,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-54-320.jpg",
                webPageUrl = "https://www.jasna.sk/stredisko/info-o-stredisku/webkamery/chopok-2024-m-nm-1"
            ),
            ResortWebcam(
                id = "jasna_priehyba",
                name = "Priehyba",
                elevationMeters = 1342,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-24-320.jpg",
                webPageUrl = "https://www.jasna.sk/stredisko/info-o-stredisku/webkamery/priehyba-1342-m-n-m"
            ),
            ResortWebcam(
                id = "jasna_biela_put",
                name = "Biela Púť",
                elevationMeters = 1117,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-18-320.jpg",
                webPageUrl = "https://www.jasna.sk/stredisko/info-o-stredisku/webkamery/biela-put-1117-m-nm"
            ),
            ResortWebcam(
                id = "jasna_kosodrevina",
                name = "Kosodrevina",
                elevationMeters = 1488,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-33-320.jpg",
                webPageUrl = "https://www.jasna.sk/stredisko/info-o-stredisku/webkamery/kosodrevina-1488-m-nm"
            ),
            ResortWebcam(
                id = "jasna_lukova",
                name = "Luková",
                elevationMeters = 1670,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-70-320.jpg",
                webPageUrl = "https://www.jasna.sk/stredisko/info-o-stredisku/webkamery/lukova-1670-m-nm"
            )
        )
    )

    val TATRANSKA_LOMNICA = SlovakSkiResortPreset(
        id = "sk_tatranska_lomnica",
        name = "Tatranská Lomnica",
        shortName = "Tatranská Lomnica",
        aliases = listOf(
            "tatranska lomnica",
            "lomnicke sedlo",
            "skalnate pleso",
            "lomnicky stit",
            "vysoke tatry tatranska lomnica"
        ),
        mountainRange = "Vysoké Tatry",
        latitude = 49.1806,
        longitude = 20.2333,
        summitElevationMeters = 2190,
        baseElevationMeters = 888,
        matchRadiusMeters = 5_000.0,
        tmrResortKey = TmrResortKey.TATRANSKA_LOMNICA,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.fromSlovakKey(TmrResortKey.TATRANSKA_LOMNICA),
        shmuStationIds = listOf(
            STATION_SKALNATE_PLESO.stationId,
            STATION_LOMNICKY_STIT.stationId,
            STATION_POPRAD_TATRY.stationId
        ),
        avalancheRegion = EawsAvalancheRegion.SK_01,
        webcams = listOf(
            ResortWebcam(
                id = "vt_lomnicke_sedlo",
                name = "Lomnické sedlo",
                elevationMeters = 2190,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-76-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/lomnicke-sedlo-2190-m-nm"
            ),
            ResortWebcam(
                id = "vt_skalnate_pleso",
                name = "Skalnaté pleso",
                elevationMeters = 1751,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-65-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/skalnate-pleso-ii-1751-m-nm"
            ),
            ResortWebcam(
                id = "vt_lomnicky_stit",
                name = "Lomnický štít",
                elevationMeters = 2634,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-9-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/lomnicky-stit-2634-m-nm-1"
            ),
            ResortWebcam(
                id = "vt_start",
                name = "Štart",
                elevationMeters = 1173,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-35-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/start-1173-m-nm"
            ),
            ResortWebcam(
                id = "vt_tatranska_lomnica",
                name = "Tatranská Lomnica",
                elevationMeters = 904,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-36-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/tatranska-lomnica-904-m-nm"
            )
        )
    )

    val STRBSKE_PLESO = SlovakSkiResortPreset(
        id = "sk_strbske_pleso",
        name = "Štrbské Pleso",
        shortName = "Štrbské Pleso",
        aliases = listOf(
            "strbske pleso",
            "solisko",
            "chata pod soliskom",
            "furkota",
            "medvedia kopa",
            "vysoke tatry strbske pleso"
        ),
        mountainRange = "Vysoké Tatry",
        latitude = 49.1362,
        longitude = 20.0569,
        summitElevationMeters = 1825,
        baseElevationMeters = 1378,
        matchRadiusMeters = 5_500.0,
        tmrResortKey = TmrResortKey.STRBSKE_PLESO,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.fromSlovakKey(TmrResortKey.STRBSKE_PLESO),
        shmuStationIds = listOf(
            STATION_STRBSKE_PLESO.stationId,
            STATION_SKALNATE_PLESO.stationId,
            STATION_LOMNICKY_STIT.stationId
        ),
        avalancheRegion = EawsAvalancheRegion.SK_02,
        webcams = listOf(
            ResortWebcam(
                id = "vt_solisko",
                name = "Solisko",
                elevationMeters = 1814,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-55-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/solisko-1814-m-nm"
            ),
            ResortWebcam(
                id = "vt_strbske_pleso",
                name = "Štrbské Pleso",
                elevationMeters = 1386,
                previewImageUrl = "https://cdn-dwh.tmr.sk/api/v2/file-fetch/uploads/cams/cam-38-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/strbske-pleso-i-1386-mnm"
            )
        )
    )

    val STARY_SMOKOVEC = SlovakSkiResortPreset(
        id = "sk_stary_smokovec",
        name = "Starý Smokovec – Hrebienok",
        shortName = "Starý Smokovec",
        aliases = listOf(
            "stary smokovec",
            "hrebienok",
            "jakubkova luka",
            "stary smokovec hrebienok"
        ),
        mountainRange = "Vysoké Tatry",
        latitude = 49.1583,
        longitude = 20.2236,
        summitElevationMeters = 1285,
        baseElevationMeters = 1010,
        matchRadiusMeters = 3_500.0,
        tmrResortKey = TmrResortKey.STARY_SMOKOVEC,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.fromSlovakKey(TmrResortKey.STARY_SMOKOVEC),
        shmuStationIds = listOf(
            STATION_SKALNATE_PLESO.stationId,
            STATION_STRBSKE_PLESO.stationId,
            STATION_POPRAD_TATRY.stationId
        ),
        avalancheRegion = EawsAvalancheRegion.SK_01,
        webcams = listOf(
            ResortWebcam(
                id = "vt_hrebienok",
                name = "Hrebienok",
                elevationMeters = 1285,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-43-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/hrebienok-i-1285-m-nm"
            ),
            ResortWebcam(
                id = "vt_stary_smokovec",
                name = "Starý Smokovec",
                elevationMeters = 1010,
                previewImageUrl = "https://meteo.tmr.sk/api/v2/files/uploads/cams/cam-71-320.jpg",
                webPageUrl = "https://www.vt.sk/stredisko/info-o-stredisku/webkamery/stary-smokovec-i-1010-m-nm"
            )
        )
    )

    val DONOVALY = SlovakSkiResortPreset(
        id = "sk_donovaly",
        name = "Donovaly",
        shortName = "Donovaly",
        aliases = listOf("donovaly", "park snow donovaly", "nova hola", "zahradiste"),
        mountainRange = "Veľká Fatra / Nízke Tatry",
        latitude = 48.8768,
        longitude = 19.2244,
        summitElevationMeters = 1361,
        baseElevationMeters = 914,
        matchRadiusMeters = 5_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.DONOVALY),
        shmuStationIds = listOf(STATION_DONOVALY.stationId, STATION_LIPTOVSKA_OSADA.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_06,
        webcams = listOf(
            ResortWebcam(
                id = "sk_donovaly_buly",
                name = "Záhradište – Buly Expres",
                elevationMeters = 960,
                previewImageUrl = "https://ipcamlive.com/player/snapshot.php?alias=6b09f795570a6",
                webPageUrl = "https://www.parksnow.sk/sk/webkamery/"
            ),
            ResortWebcam(
                id = "sk_donovaly_vrcholovka",
                name = "Záhradište – Vrcholovka",
                elevationMeters = 1060,
                previewImageUrl = "https://ipcamlive.com/player/snapshot.php?alias=6b09f7f3a0232",
                webPageUrl = "https://www.parksnow.sk/sk/webkamery/"
            ),
            ResortWebcam(
                id = "sk_donovaly_nova_hola",
                name = "Nová Hoľa – Panoráma",
                elevationMeters = 1361,
                previewImageUrl = "https://wtvpict.feratel.com/picture/38/1001.jpeg?design=v5&dcsdesign=feratel4",
                webPageUrl = "https://www.parksnow.sk/sk/webkamery/"
            ),
            ResortWebcam(
                id = "sk_donovaly_zahradiste",
                name = "Záhradište – Panoráma",
                elevationMeters = 914,
                previewImageUrl = "https://wtvpict.feratel.com/picture/38/1016.jpeg?design=v5&dcsdesign=feratel4",
                webPageUrl = "https://www.parksnow.sk/sk/webkamery/"
            )
        )
    )

    val ROHACE_SPALENA = SlovakSkiResortPreset(
        id = "sk_rohace_spalena",
        name = "Roháče – Spálená",
        shortName = "Roháče – Spálená",
        aliases = listOf("rohace", "spalena", "rohace spalena", "zuberec", "salatin"),
        mountainRange = "Západné Tatry",
        latitude = 49.2367,
        longitude = 19.7131,
        summitElevationMeters = 1490,
        baseElevationMeters = 1030,
        matchRadiusMeters = 5_500.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.ROHACE_SPALENA),
        shmuStationIds = listOf(STATION_ORAVICE.stationId, STATION_LIESEK.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_03
    )

    val BACHLEDKA = SlovakSkiResortPreset(
        id = "sk_bachledka",
        name = "Bachledka",
        shortName = "Bachledka",
        aliases = listOf("bachledka", "bachledova dolina", "bachledka ski and sun", "zdiar", "jezersko"),
        mountainRange = "Spišská Magura / Belianske Tatry",
        latitude = 49.2775,
        longitude = 20.3086,
        summitElevationMeters = 1160,
        baseElevationMeters = 820,
        matchRadiusMeters = 5_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.BACHLEDKA),
        shmuStationIds = listOf(STATION_TATRANSKA_JAVORINA.stationId, STATION_TATRANSKA_LOMNICA.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_01,
        webcams = listOf(
            ResortWebcam(
                id = "sk_bachledka_dolina",
                name = "Bachledova dolina",
                elevationMeters = 820,
                previewImageUrl = "https://imageserver.webcamera.pl/miniaturki/poludnie_cam_ff70f5.jpg",
                webPageUrl = "https://bachledka.sk/webkamery"
            ),
            ResortWebcam(
                id = "sk_bachledka_frankova",
                name = "Malá Franková – Furmanec",
                elevationMeters = 850,
                previewImageUrl = "https://imageserver.webcamera.pl/miniaturki/poludnie_cam_70505d.jpg",
                webPageUrl = "https://bachledka.sk/webkamery"
            ),
            ResortWebcam(
                id = "sk_bachledka_jezersko",
                name = "Jezersko",
                elevationMeters = 800,
                previewImageUrl = "https://imageserver.webcamera.pl/miniaturki/poludnie_cam_21621e.jpg",
                webPageUrl = "https://bachledka.sk/webkamery"
            ),
            ResortWebcam(
                id = "sk_bachledka_magura",
                name = "Spišská Magura – Chodník",
                elevationMeters = 1160,
                previewImageUrl = "https://imageserver.webcamera.pl/miniaturki/poludnie_cam_3e4700.jpg",
                webPageUrl = "https://bachledka.sk/webkamery"
            )
        )
    )

    val KUBINSKA_HOLA = SlovakSkiResortPreset(
        id = "sk_kubinska_hola",
        name = "Kubínska hoľa",
        shortName = "Kubínska hoľa",
        aliases = listOf("kubinska hola", "kubinska", "skipark kubinska hola", "dolny kubin"),
        mountainRange = "Oravská Magura",
        latitude = 49.2564,
        longitude = 19.2725,
        summitElevationMeters = 1396,
        baseElevationMeters = 720,
        matchRadiusMeters = 5_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.KUBINSKA_HOLA),
        shmuStationIds = listOf(STATION_ORAVSKY_PODZAMOK.stationId, STATION_ORAVSKA_LESNA.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_07
    )

    val VRATNA = SlovakSkiResortPreset(
        id = "sk_vratna",
        name = "Vrátna",
        shortName = "Vrátna",
        aliases = listOf("vratna", "vratna dolina", "chleb", "paseky", "terchova", "snilovske sedlo"),
        mountainRange = "Malá Fatra",
        latitude = 49.2089,
        longitude = 19.0414,
        summitElevationMeters = 1520,
        baseElevationMeters = 600,
        matchRadiusMeters = 6_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.VRATNA),
        shmuStationIds = listOf(STATION_ZILINA.stationId, STATION_ORAVSKA_LESNA.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_07
    )

    val VELKA_RACA = SlovakSkiResortPreset(
        id = "sk_velka_raca",
        name = "Snowparadise Veľká Rača",
        shortName = "Veľká Rača",
        aliases = listOf("velka raca", "snowparadise velka raca", "oscadnica", "dedovka", "laliky", "marguska"),
        mountainRange = "Kysucké Beskydy",
        latitude = 49.4179,
        longitude = 18.9334,
        summitElevationMeters = 1048,
        baseElevationMeters = 630,
        matchRadiusMeters = 5_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.VELKA_RACA),
        shmuStationIds = listOf(STATION_CADCA.stationId, STATION_ORAVSKA_LESNA.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_07
    )

    val MALINO_BRDO = SlovakSkiResortPreset(
        id = "sk_malino_brdo",
        name = "Malinô Brdo – Ružomberok",
        shortName = "Malinô Brdo",
        aliases = listOf("malino brdo", "skipark ruzomberok", "malino brdo ruzomberok", "hrabovo"),
        mountainRange = "Veľká Fatra",
        latitude = 49.0549,
        longitude = 19.2595,
        summitElevationMeters = 1209,
        baseElevationMeters = 535,
        matchRadiusMeters = 5_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.MALINO_BRDO),
        shmuStationIds = listOf(STATION_RUZOMBEROK.stationId, STATION_LIPTOVSKA_OSADA.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_06,
        webcams = listOf(
            ResortWebcam(
                id = "sk_malino_sedacka",
                name = "Sedačka",
                elevationMeters = 1209,
                previewImageUrl = "https://www.skipark.sk/img/webcam/1l.jpg",
                webPageUrl = "https://skipark.sk/stredisko/skipark/webkamery/"
            ),
            ResortWebcam(
                id = "sk_malino_panorama",
                name = "Vlek panoráma",
                elevationMeters = 1128,
                previewImageUrl = "https://www.zivekamery.sk/webcams/MALINO7-l.jpg",
                webPageUrl = "https://skipark.sk/stredisko/skipark/webkamery/"
            ),
            ResortWebcam(
                id = "sk_malino_vleky",
                name = "Vleky",
                elevationMeters = 926,
                previewImageUrl = "https://www.skipark.sk/img/webcam/5l.jpg",
                webPageUrl = "https://skipark.sk/stredisko/skipark/webkamery/"
            ),
            ResortWebcam(
                id = "sk_malino_stlp1",
                name = "Malinô Brdo",
                elevationMeters = 926,
                previewImageUrl = "https://www.zivekamery.sk/webcams/MST1-l.jpg",
                webPageUrl = "https://skipark.sk/stredisko/skipark/webkamery/"
            ),
            ResortWebcam(
                id = "sk_malino_hotel",
                name = "Hotel Malina",
                elevationMeters = 926,
                previewImageUrl = "https://www.zivekamery.sk/webcams/MST2-l.jpg",
                webPageUrl = "https://skipark.sk/stredisko/skipark/webkamery/"
            ),
            ResortWebcam(
                id = "sk_malino_hrabovo",
                name = "Hrabovo kabínka dojazd",
                elevationMeters = 560,
                previewImageUrl = "https://www.skipark.sk/img/webcam/4l.jpg",
                webPageUrl = "https://skipark.sk/stredisko/skipark/webkamery/"
            )
        )
    )

    val MARTINKY = SlovakSkiResortPreset(
        id = "sk_martinky",
        name = "Winter Park Martinky",
        shortName = "Martinky",
        aliases = listOf("martinky", "winter park martinky", "martinske hole", "krizava"),
        mountainRange = "Lúčanská Malá Fatra",
        latitude = 49.0942,
        longitude = 18.8205,
        summitElevationMeters = 1456,
        baseElevationMeters = 1150,
        matchRadiusMeters = 4_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.MARTINKY),
        shmuStationIds = listOf(STATION_ZABOKREKY.stationId, STATION_ZILINA.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_08,
        webcams = listOf(
            ResortWebcam(
                id = "sk_martinky_1",
                name = "Sedačková lanovka – hore",
                elevationMeters = 1440,
                previewImageUrl = "https://www.martinky.com/wp-content/uploads/webcam-images/image1.jpg",
                webPageUrl = "https://www.martinky.com/"
            ),
            ResortWebcam(
                id = "sk_martinky_2",
                name = "Svah, zjazdovka 2 a 3",
                elevationMeters = 1340,
                previewImageUrl = "https://www.martinky.com/wp-content/uploads/webcam-images/image2.jpg",
                webPageUrl = "https://www.martinky.com/"
            ),
            ResortWebcam(
                id = "sk_martinky_3",
                name = "Sedačková lanovka – dole",
                elevationMeters = 1150,
                previewImageUrl = "https://www.martinky.com/wp-content/uploads/webcam-images/image3.jpg",
                webPageUrl = "https://www.martinky.com/"
            ),
            ResortWebcam(
                id = "sk_martinky_4",
                name = "Après-ski bar, zjazdovka 3",
                elevationMeters = 1245,
                previewImageUrl = "https://www.martinky.com/wp-content/uploads/webcam-images/image4.jpg",
                webPageUrl = "https://www.martinky.com/"
            ),
            ResortWebcam(
                id = "sk_martinky_5",
                name = "Chata Dvojka, zjazdovka 2",
                elevationMeters = 1310,
                previewImageUrl = "https://www.martinky.com/wp-content/uploads/webcam-images/image5.jpg",
                webPageUrl = "https://www.martinky.com/"
            )
        )
    )

    val ORAVA_SNOW = SlovakSkiResortPreset(
        id = "sk_orava_snow",
        name = "Orava Snow",
        shortName = "Orava Snow",
        aliases = listOf("orava snow", "oravska lesna", "lehotska", "kohutik"),
        mountainRange = "Oravská Magura",
        latitude = 49.3820,
        longitude = 19.1780,
        summitElevationMeters = 955,
        baseElevationMeters = 780,
        matchRadiusMeters = 4_500.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.ORAVA_SNOW),
        shmuStationIds = listOf(STATION_ORAVSKA_LESNA.stationId, STATION_ORAVSKY_PODZAMOK.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_07
    )

    val VALCIANSKA = SlovakSkiResortPreset(
        id = "sk_valcianska",
        name = "Snowland Valčianska dolina",
        shortName = "Valčianska dolina",
        aliases = listOf("valcianska dolina", "snowland", "snowland valcianska dolina", "valca"),
        mountainRange = "Lúčanská Malá Fatra",
        latitude = 49.0146,
        longitude = 18.8073,
        summitElevationMeters = 830,
        baseElevationMeters = 510,
        matchRadiusMeters = 4_000.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.VALCIANSKA),
        shmuStationIds = listOf(STATION_ZABOKREKY.stationId, STATION_RUZOMBEROK.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_08
    )

    val TELGART = SlovakSkiResortPreset(
        id = "sk_telgart",
        name = "Ski Telgárt",
        shortName = "Ski Telgárt",
        aliases = listOf("telgart", "ski telgart", "telgart resort", "tresnik", "stodolisko"),
        mountainRange = "Nízke Tatry / Muránska planina",
        latitude = 48.8462,
        longitude = 20.2119,
        summitElevationMeters = 1300,
        baseElevationMeters = 940,
        matchRadiusMeters = 4_500.0,
        tmrResortKey = null,
        liveFeedTarget = BuiltInLiveFeedTarget.SlovakHtmlResort(SlovakHtmlResortKey.TELGART),
        shmuStationIds = listOf(STATION_TELGART.stationId, STATION_CHOPOK.stationId),
        avalancheRegion = EawsAvalancheRegion.SK_04,
        webcams = listOf(
            ResortWebcam(
                id = "sk_telgart_tresnik",
                name = "Tresník I. / Kráľová hoľa",
                elevationMeters = 1280,
                previewImageUrl = "https://skitelgart.sk/cams/3/TresnikNadol002.jpg",
                webPageUrl = "https://www.telgartresort.sk/live-kamery"
            ),
            ResortWebcam(
                id = "sk_telgart_tresnik_up",
                name = "Tresník I. – pohľad nahor",
                elevationMeters = 1010,
                previewImageUrl = "https://skitelgart.sk/cams/4/foto2_000.jpg",
                webPageUrl = "https://www.telgartresort.sk/live-kamery"
            ),
            ResortWebcam(
                id = "sk_telgart_stodolisko",
                name = "Stodolisko",
                elevationMeters = 940,
                previewImageUrl = "https://skitelgart.sk/cams/stodolisko-dole.php",
                webPageUrl = "https://www.telgartresort.sk/live-kamery"
            )
        )
    )

    val ALL_PRESETS: List<SlovakSkiResortPreset> = listOf(
        JASNA,
        TATRANSKA_LOMNICA,
        STRBSKE_PLESO,
        STARY_SMOKOVEC,
        DONOVALY,
        ROHACE_SPALENA,
        BACHLEDKA,
        KUBINSKA_HOLA,
        VRATNA,
        VELKA_RACA,
        MALINO_BRDO,
        MARTINKY,
        ORAVA_SNOW,
        VALCIANSKA,
        TELGART
    )

    val TMR_PRESETS: List<SlovakSkiResortPreset> = ALL_PRESETS.filter { it.tmrResortKey != null }

    val LIVE_FEED_PRESETS: List<SlovakSkiResortPreset> =
        ALL_PRESETS.filter { it.resolvedLiveFeedTarget() != null }

    val ALL_WEBCAMS: List<ResortWebcam> = ALL_PRESETS.flatMap { it.webcams }

    fun findById(id: String?): SlovakSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByTmrKey(key: TmrResortKey): SlovakSkiResortPreset =
        ALL_PRESETS.first { it.tmrResortKey == key }

    /**
     * Resolves a Slovak ski resort preset by explicit resort name/alias first, then by GPS proximity
     * within each resort's [SlovakSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): SlovakSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isNotEmpty()) {
            // 1. Exact name or alias match
            ALL_PRESETS.firstOrNull { preset ->
                normalize(preset.name) == normName ||
                    normalize(preset.shortName) == normName ||
                    preset.aliases.any { it == normName }
            }?.let { return it }

            // 2. Containment match (e.g. "Jasná Chopok Sever" or "Ski Štrbské Pleso")
            ALL_PRESETS.firstOrNull { preset ->
                val pNorm = normalize(preset.shortName)
                containsWholePhrase(normName, pNorm) ||
                    preset.aliases.any { alias ->
                        alias.length >= 5 && containsWholePhrase(normName, alias)
                    }
            }?.let { return it }
        }

        if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
            return ALL_PRESETS
                .map { preset ->
                    preset to GeoMath.haversineDistanceMeters(
                        lat1 = latitude,
                        lon1 = longitude,
                        lat2 = preset.latitude,
                        lon2 = preset.longitude
                    )
                }
                .filter { (preset, dist) -> dist <= preset.matchRadiusMeters }
                .minByOrNull { it.second }
                ?.first
        }

        return null
    }

    /**
     * Matches built-in Slovak presets for instant local search results in Snow Forecast.
     */
    fun searchPresets(query: String): List<SlovakSkiResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        return ALL_PRESETS.filter { preset ->
            normalize(preset.name).contains(norm) ||
                normalize(preset.mountainRange).contains(norm) ||
                preset.aliases.any { it.contains(norm) }
        }
    }

    fun isInSlovakMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        return latitude in SK_MOUNTAINS_MIN_LAT..SK_MOUNTAINS_MAX_LAT &&
            longitude in SK_MOUNTAINS_MIN_LON..SK_MOUNTAINS_MAX_LON
    }

    /**
     * Resolves the ordered list of SHMÚ stations most relevant for the given resort or Slovak GPS
     * location (up to [maxCount] stations).
     */
    fun resolveShmuStations(
        preset: SlovakSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3
    ): List<ShmuStationSpec> {
        if (preset != null && preset.shmuStationIds.isNotEmpty()) {
            return preset.shmuStationIds
                .mapNotNull { SHMU_STATIONS_BY_ID[it] }
                .take(maxCount)
        }
        if (!isInSlovakMountains(latitude, longitude)) return emptyList()
        val lat = latitude!!
        val lon = longitude!!
        return ALL_SHMU_STATIONS
            .map { st ->
                st to GeoMath.haversineDistanceMeters(lat, lon, st.latitude, st.longitude)
            }
            .filter { (_, dist) -> dist <= 65_000.0 }
            .sortedBy { it.second }
            .take(maxCount)
            .map { it.first }
    }

    /**
     * Resolves the official EAWS Slovakia avalanche region (`SK-01`..`SK-08`) for a preset or
     * coordinates inside the Slovak mountain ranges.
     */
    fun resolveAvalancheRegion(
        preset: SlovakSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): EawsAvalancheRegion? {
        if (preset != null) return preset.avalancheRegion
        if (!isInSlovakMountains(latitude, longitude)) return null
        val lat = latitude!!
        val lon = longitude!!
        return EawsAvalancheRegion.entries.minByOrNull { region ->
            GeoMath.haversineDistanceMeters(lat, lon, region.centerLat, region.centerLon)
        }
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isEmpty() || haystack.length < needle.length) return false
        return " $haystack ".contains(" $needle ")
    }

    internal fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(ascii.lowercase(Locale.ROOT), " ").trim()
    }
}
