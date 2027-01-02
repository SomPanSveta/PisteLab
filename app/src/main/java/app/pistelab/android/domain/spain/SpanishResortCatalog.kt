package app.pistelab.android.domain.spain

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Built-in live feed target keys for 15 flagship Spanish ski resorts backed by the
 * single-request `skiresort.info/livedatalist.json?uids=...` batch endpoint.
 *
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class SpanishResortKey(
    val slug: String,
    val skiresortUid: Int,
    val canonicalName: String,
    val providerName: String = "SkiResort.info (ES)"
) {
    BAQUEIRA_BERET("baqueira_beret", 516, "Baqueira Beret"),
    FORMIGAL("formigal", 568, "Aramón Formigal"),
    PANTICOSA("panticosa", 3857, "Aramón Panticosa"),
    LA_MOLINA_MASELLA("la_molina_masella", 546, "La Molina – Masella (Alp 2500)"),
    SIERRA_NEVADA("sierra_nevada", 412, "Sierra Nevada – Pradollano"),
    CERLER("cerler", 2105, "Aramón Cerler"),
    CANDANCHU("candanchu", 6005, "Candanchú"),
    ASTUN("astun", 1771, "Astún"),
    PORT_AINE("port_aine", 3981, "Port Ainé"),
    PORT_DEL_COMTE("port_del_comte", 3982, "Port del Comte"),
    VALDEZCARAY("valdezcaray", 4825, "Valdezcaray"),
    ALTO_CAMPOO("alto_campoo", 1702, "Alto Campoo"),
    VALLTER_2000("vallter_2000", 4846, "Vallter 2000"),
    VALL_DE_NURIA("vall_de_nuria", 4834, "Vall de Núria"),
    FUENTES_DE_INVIERNO("fuentes_de_invierno", 1772, "Fuentes de Invierno");

    companion object {
        fun fromSlug(slug: String?): SpanishResortKey? {
            if (slug.isNullOrBlank()) return null
            val norm = slug.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.slug == norm }
        }

        fun fromUid(uid: Int): SpanishResortKey? =
            entries.firstOrNull { it.skiresortUid == uid }
    }
}

/**
 * Built-in preset for 15 verified Spanish ski resorts with coordinates, base/summit elevations
 * (SI meters), lift/piste totals, SkiResort.info UID, and binary-verified HTTPS live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class SpanishResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val latitude: Double,
    val longitude: Double,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val totalLifts: Int,
    val totalPistesKm: Double,
    val matchRadiusMeters: Double,
    val resortKey: SpanishResortKey,
    val skiresortUid: Int = resortKey.skiresortUid,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "ES",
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
 * Static, zero-API-key catalog of 15 flagship Spanish ski resorts across the Spanish Pyrenees,
 * Sierra Nevada, Cantabrian Mountains, and Iberian System.
 * Pure Kotlin (zero `android.*` imports) with SI units (`meters`, `km`).
 */
object SpanishResortCatalog {

    const val SKIRESORT_LIVEDATA_BASE_URL = "https://www.skiresort.info/livedatalist.json"

    val BAQUEIRA_BERET = SpanishResortPreset(
        id = "es_baqueira_beret",
        name = "Baqueira Beret",
        shortName = "Baqueira Beret",
        aliases = listOf("baqueira", "beret", "bonaigua", "val d'aran", "vall d'aran"),
        mountainRange = "Catalan Pyrenees (Val d'Aran)",
        latitude = 42.6992,
        longitude = 0.9339,
        summitElevationMeters = 2610,
        baseElevationMeters = 1500,
        totalLifts = 36,
        totalPistesKm = 166.0,
        matchRadiusMeters = 12_000.0,
        resortKey = SpanishResortKey.BAQUEIRA_BERET,
        webcams = listOf(
            ResortWebcam(
                id = "es_baqueira_cam1",
                name = "Baqueira Beret – Panorama",
                elevationMeters = 2200,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_0f395c647a170e7e11461120641b0719.jpg",
                webPageUrl = "https://www.baqueira.es/en/webcams"
            )
        )
    )

    val FORMIGAL = SpanishResortPreset(
        id = "es_formigal",
        name = "Aramón Formigal",
        shortName = "Formigal",
        aliases = listOf("formigal", "aramon formigal", "valle de tena", "anayet", "portalet"),
        mountainRange = "Aragonese Pyrenees (Huesca)",
        latitude = 42.7742,
        longitude = -0.3653,
        summitElevationMeters = 2251,
        baseElevationMeters = 1501,
        totalLifts = 21,
        totalPistesKm = 143.0,
        matchRadiusMeters = 11_000.0,
        resortKey = SpanishResortKey.FORMIGAL,
        webcams = listOf(
            ResortWebcam(
                id = "es_formigal_cam1",
                name = "Formigal – Sextas / Anayet",
                elevationMeters = 1800,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_312.jpg",
                webPageUrl = "https://www.formigal-panticosa.com/webcams"
            ),
            ResortWebcam(
                id = "es_formigal_cam2",
                name = "Formigal – Portalet",
                elevationMeters = 1750,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_883.jpg",
                webPageUrl = "https://www.formigal-panticosa.com/webcams"
            )
        )
    )

    val PANTICOSA = SpanishResortPreset(
        id = "es_panticosa",
        name = "Aramón Panticosa",
        shortName = "Panticosa",
        aliases = listOf("panticosa", "aramon panticosa", "petrosos"),
        mountainRange = "Aragonese Pyrenees (Huesca)",
        latitude = 42.7244,
        longitude = -0.2856,
        summitElevationMeters = 2200,
        baseElevationMeters = 1145,
        totalLifts = 15,
        totalPistesKm = 35.0,
        matchRadiusMeters = 8_000.0,
        resortKey = SpanishResortKey.PANTICOSA,
        webcams = listOf(
            ResortWebcam(
                id = "es_panticosa_cam1",
                name = "Panticosa – Petrosos",
                elevationMeters = 1900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_525.jpg",
                webPageUrl = "https://www.formigal-panticosa.com/webcams"
            ),
            ResortWebcam(
                id = "es_panticosa_cam2",
                name = "Panticosa – Sabocos",
                elevationMeters = 2100,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_730.jpg",
                webPageUrl = "https://www.formigal-panticosa.com/webcams"
            )
        )
    )

    val LA_MOLINA_MASELLA = SpanishResortPreset(
        id = "es_la_molina_masella",
        name = "La Molina – Masella (Alp 2500)",
        shortName = "La Molina / Masella",
        aliases = listOf("la molina", "masella", "alp 2500", "tosa d'alp", "cerdanya"),
        mountainRange = "Catalan Pyrenees (Cerdanya)",
        latitude = 42.3414,
        longitude = 1.9469,
        summitElevationMeters = 2537,
        baseElevationMeters = 1600,
        totalLifts = 33,
        totalPistesKm = 145.0,
        matchRadiusMeters = 11_000.0,
        resortKey = SpanishResortKey.LA_MOLINA_MASELLA,
        webcams = listOf(
            ResortWebcam(
                id = "es_molina_cam1",
                name = "La Molina – Tosa d'Alp",
                elevationMeters = 2537,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_54e8157b35bf33b39791639580461ee7.jpg",
                webPageUrl = "https://www.lamolina.cat/en/winter/resort/webcams/"
            ),
            ResortWebcam(
                id = "es_molina_cam2",
                name = "Masella – Panorama",
                elevationMeters = 2000,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_0f1260bd6526aee4f804de1eef7acfdd.jpg",
                webPageUrl = "https://www.masella.com/en/webcams"
            )
        )
    )

    val SIERRA_NEVADA = SpanishResortPreset(
        id = "es_sierra_nevada",
        name = "Sierra Nevada – Pradollano",
        shortName = "Sierra Nevada",
        aliases = listOf("sierra nevada", "pradollano", "borreguiles", "veleta", "granada"),
        mountainRange = "Penibaetic System (Andalusia)",
        latitude = 37.0956,
        longitude = -3.3975,
        summitElevationMeters = 3300,
        baseElevationMeters = 2100,
        totalLifts = 23,
        totalPistesKm = 112.5,
        matchRadiusMeters = 11_000.0,
        resortKey = SpanishResortKey.SIERRA_NEVADA,
        webcams = listOf(
            ResortWebcam(
                id = "es_sierra_nevada_cam1",
                name = "Sierra Nevada – Borreguiles",
                elevationMeters = 2700,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_934.jpg",
                webPageUrl = "https://sierranevada.es/en/winter/the-resort/webcams/"
            ),
            ResortWebcam(
                id = "es_sierra_nevada_cam2",
                name = "Sierra Nevada – Pradollano",
                elevationMeters = 2100,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_935.jpg",
                webPageUrl = "https://sierranevada.es/en/winter/the-resort/webcams/"
            )
        )
    )

    val CERLER = SpanishResortPreset(
        id = "es_cerler",
        name = "Aramón Cerler",
        shortName = "Cerler",
        aliases = listOf("cerler", "aramon cerler", "benasque", "gallinero", "ampriu"),
        mountainRange = "Aragonese Pyrenees (Benasque)",
        latitude = 42.5892,
        longitude = 0.5403,
        summitElevationMeters = 2630,
        baseElevationMeters = 1500,
        totalLifts = 21,
        totalPistesKm = 80.0,
        matchRadiusMeters = 9_500.0,
        resortKey = SpanishResortKey.CERLER,
        webcams = listOf(
            ResortWebcam(
                id = "es_cerler_cam1",
                name = "Cerler – Ampriu",
                elevationMeters = 1912,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_702.jpg",
                webPageUrl = "https://www.cerler.com/webcams"
            ),
            ResortWebcam(
                id = "es_cerler_cam2",
                name = "Cerler – Cota 2000",
                elevationMeters = 2000,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/livestream_37_524.jpg",
                webPageUrl = "https://www.cerler.com/webcams"
            )
        )
    )

    val CANDANCHU = SpanishResortPreset(
        id = "es_candanchu",
        name = "Candanchú",
        shortName = "Candanchú",
        aliases = listOf("candanchu", "candanchú", "tuca blanca", "somport", "jaca"),
        mountainRange = "Aragonese Pyrenees (Huesca)",
        latitude = 42.7878,
        longitude = -0.5281,
        summitElevationMeters = 2400,
        baseElevationMeters = 1530,
        totalLifts = 23,
        totalPistesKm = 51.0,
        matchRadiusMeters = 7_500.0,
        resortKey = SpanishResortKey.CANDANCHU,
        webcams = listOf(
            ResortWebcam(
                id = "es_candanchu_cam1",
                name = "Candanchú – Tuca Blanca",
                elevationMeters = 2250,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75376.jpg",
                webPageUrl = "https://www.candanchu.com/webcams"
            ),
            ResortWebcam(
                id = "es_candanchu_cam2",
                name = "Candanchú – Pista Grande",
                elevationMeters = 1560,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75378.jpg",
                webPageUrl = "https://www.candanchu.com/webcams"
            )
        )
    )

    val ASTUN = SpanishResortPreset(
        id = "es_astun",
        name = "Astún",
        shortName = "Astún",
        aliases = listOf("astun", "astún", "la raca", "truchas"),
        mountainRange = "Aragonese Pyrenees (Huesca)",
        latitude = 42.8097,
        longitude = -0.5061,
        summitElevationMeters = 2300,
        baseElevationMeters = 1658,
        totalLifts = 16,
        totalPistesKm = 50.0,
        matchRadiusMeters = 7_500.0,
        resortKey = SpanishResortKey.ASTUN,
        webcams = emptyList()
    )

    val PORT_AINE = SpanishResortPreset(
        id = "es_port_aine",
        name = "Port Ainé",
        shortName = "Port Ainé",
        aliases = listOf("port aine", "port ainé", "pic de l'orri", "pallars sobira"),
        mountainRange = "Catalan Pyrenees (Lleida)",
        latitude = 42.4281,
        longitude = 1.2119,
        summitElevationMeters = 2440,
        baseElevationMeters = 1650,
        totalLifts = 6,
        totalPistesKm = 26.7,
        matchRadiusMeters = 7_500.0,
        resortKey = SpanishResortKey.PORT_AINE,
        webcams = listOf(
            ResortWebcam(
                id = "es_port_aine_cam1",
                name = "Port Ainé – Pic de l'Orri",
                elevationMeters = 2440,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_74342.jpg",
                webPageUrl = "https://www.portaine.cat/en/winter/resort/webcams/"
            ),
            ResortWebcam(
                id = "es_port_aine_cam2",
                name = "Port Ainé – Cota 2000",
                elevationMeters = 2000,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_74821.jpg",
                webPageUrl = "https://www.portaine.cat/en/winter/resort/webcams/"
            )
        )
    )

    val PORT_DEL_COMTE = SpanishResortPreset(
        id = "es_port_del_comte",
        name = "Port del Comte",
        shortName = "Port del Comte",
        aliases = listOf("port del comte", "solsones", "estivella"),
        mountainRange = "Catalan Pre-Pyrenees (Lleida)",
        latitude = 42.1731,
        longitude = 1.5619,
        summitElevationMeters = 2310,
        baseElevationMeters = 1700,
        totalLifts = 17,
        totalPistesKm = 40.0,
        matchRadiusMeters = 8_000.0,
        resortKey = SpanishResortKey.PORT_DEL_COMTE,
        webcams = listOf(
            ResortWebcam(
                id = "es_port_comte_cam1",
                name = "Port del Comte – Sucre",
                elevationMeters = 2050,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_67283.jpg",
                webPageUrl = "https://www.portdelcomte.net/webcams/"
            ),
            ResortWebcam(
                id = "es_port_comte_cam2",
                name = "Port del Comte – Base",
                elevationMeters = 1700,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_74826.jpg",
                webPageUrl = "https://www.portdelcomte.net/webcams/"
            )
        )
    )

    val VALDEZCARAY = SpanishResortPreset(
        id = "es_valdezcaray",
        name = "Valdezcaray",
        shortName = "Valdezcaray",
        aliases = listOf("valdezcaray", "ezcaray", "san lorenzo", "la rioja"),
        mountainRange = "Iberian System (La Rioja)",
        latitude = 42.2536,
        longitude = -2.9711,
        summitElevationMeters = 2125,
        baseElevationMeters = 1530,
        totalLifts = 10,
        totalPistesKm = 22.0,
        matchRadiusMeters = 7_500.0,
        resortKey = SpanishResortKey.VALDEZCARAY,
        webcams = listOf(
            ResortWebcam(
                id = "es_valdezcaray_cam1",
                name = "Valdezcaray – Campos Blancos",
                elevationMeters = 2125,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_69742.jpg",
                webPageUrl = "https://www.valdezcaray.es/webcams/"
            ),
            ResortWebcam(
                id = "es_valdezcaray_cam2",
                name = "Valdezcaray – Cota 1620",
                elevationMeters = 1620,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_69743.jpg",
                webPageUrl = "https://www.valdezcaray.es/webcams/"
            )
        )
    )

    val ALTO_CAMPOO = SpanishResortPreset(
        id = "es_alto_campoo",
        name = "Alto Campoo",
        shortName = "Alto Campoo",
        aliases = listOf("alto campoo", "campoo", "brañavieja", "cantabria"),
        mountainRange = "Cantabrian Mountains (Cantabria)",
        latitude = 43.0358,
        longitude = -4.3658,
        summitElevationMeters = 2125,
        baseElevationMeters = 1650,
        totalLifts = 11,
        totalPistesKm = 27.7,
        matchRadiusMeters = 7_500.0,
        resortKey = SpanishResortKey.ALTO_CAMPOO,
        webcams = listOf(
            ResortWebcam(
                id = "es_alto_campoo_cam1",
                name = "Alto Campoo – Tres Mares",
                elevationMeters = 2125,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_fe8iL7GeMn0.jpg",
                webPageUrl = "https://www.altocampoo.com/webcams.php"
            ),
            ResortWebcam(
                id = "es_alto_campoo_cam2",
                name = "Alto Campoo – Calgosa",
                elevationMeters = 1650,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_xFosOPRSYDM.jpg",
                webPageUrl = "https://www.altocampoo.com/webcams.php"
            )
        )
    )

    val VALLTER_2000 = SpanishResortPreset(
        id = "es_vallter_2000",
        name = "Vallter 2000",
        shortName = "Vallter 2000",
        aliases = listOf("vallter", "vallter 2000", "setcases", "ripollès"),
        mountainRange = "Catalan Pyrenees (Girona)",
        latitude = 42.4267,
        longitude = 2.2650,
        summitElevationMeters = 2535,
        baseElevationMeters = 1959,
        totalLifts = 8,
        totalPistesKm = 16.4,
        matchRadiusMeters = 7_000.0,
        resortKey = SpanishResortKey.VALLTER_2000,
        webcams = listOf(
            ResortWebcam(
                id = "es_vallter_cam1",
                name = "Vallter 2000 – Panorama",
                elevationMeters = 2535,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_06f35e31d96e9781246baf9b013529a7.jpg",
                webPageUrl = "https://www.vallter.cat/en/winter/resort/webcams/"
            ),
            ResortWebcam(
                id = "es_vallter_cam2",
                name = "Vallter 2000 – Base 2000",
                elevationMeters = 2000,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_8959bca198fc3526fdc196d5eae74e12.jpg",
                webPageUrl = "https://www.vallter.cat/en/winter/resort/webcams/"
            )
        )
    )

    val VALL_DE_NURIA = SpanishResortPreset(
        id = "es_vall_de_nuria",
        name = "Vall de Núria",
        shortName = "Vall de Núria",
        aliases = listOf("vall de nuria", "vall de núria", "nuria", "queralbs"),
        mountainRange = "Catalan Pyrenees (Girona)",
        latitude = 42.3975,
        longitude = 2.1539,
        summitElevationMeters = 2252,
        baseElevationMeters = 1964,
        totalLifts = 5,
        totalPistesKm = 7.6,
        matchRadiusMeters = 6_500.0,
        resortKey = SpanishResortKey.VALL_DE_NURIA,
        webcams = listOf(
            ResortWebcam(
                id = "es_nuria_cam1",
                name = "Vall de Núria – Sanctuary & Slopes",
                elevationMeters = 1964,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_c03c006da9c89d5229ae59aa000304b7.jpg",
                webPageUrl = "https://www.valldenuria.cat/en/winter/resort/webcams/"
            )
        )
    )

    val FUENTES_DE_INVIERNO = SpanishResortPreset(
        id = "es_fuentes_de_invierno",
        name = "Fuentes de Invierno",
        shortName = "Fuentes de Invierno",
        aliases = listOf("fuentes de invierno", "aller", "asturias", "san isidro"),
        mountainRange = "Cantabrian Mountains (Asturias)",
        latitude = 43.0631,
        longitude = -5.3947,
        summitElevationMeters = 1950,
        baseElevationMeters = 1500,
        totalLifts = 5,
        totalPistesKm = 8.8,
        matchRadiusMeters = 7_000.0,
        resortKey = SpanishResortKey.FUENTES_DE_INVIERNO,
        webcams = emptyList()
    )

    val ALL_PRESETS: List<SpanishResortPreset> = listOf(
        BAQUEIRA_BERET,
        FORMIGAL,
        PANTICOSA,
        LA_MOLINA_MASELLA,
        SIERRA_NEVADA,
        CERLER,
        CANDANCHU,
        ASTUN,
        PORT_AINE,
        PORT_DEL_COMTE,
        VALDEZCARAY,
        ALTO_CAMPOO,
        VALLTER_2000,
        VALL_DE_NURIA,
        FUENTES_DE_INVIERNO
    )

    val BATCH_LIVEDATA_URL: String =
        "$SKIRESORT_LIVEDATA_BASE_URL?uids=${ALL_PRESETS.joinToString(",") { it.skiresortUid.toString() }}"

    fun findById(id: String?): SpanishResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByUid(uid: Int): SpanishResortPreset? =
        ALL_PRESETS.firstOrNull { it.skiresortUid == uid }

    fun findByKey(key: SpanishResortKey): SpanishResortPreset? =
        ALL_PRESETS.firstOrNull { it.resortKey == key }

    fun findByLocation(
        latitude: Double,
        longitude: Double,
        maxRadiusMeters: Double? = null
    ): SpanishResortPreset? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        var best: SpanishResortPreset? = null
        var bestDist = Double.MAX_VALUE
        for (preset in ALL_PRESETS) {
            val dist = GeoMath.haversineDistanceMeters(
                latitude,
                longitude,
                preset.latitude,
                preset.longitude
            )
            val limit = maxRadiusMeters ?: preset.matchRadiusMeters
            if (dist <= limit && dist < bestDist) {
                best = preset
                bestDist = dist
            }
        }
        return best
    }

    fun findByNameOrAlias(query: String?): SpanishResortPreset? {
        val norm = normalize(query)
        if (norm.length < 3) return null
        ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == norm ||
                normalize(preset.shortName) == norm ||
                preset.aliases.any { normalize(it) == norm }
        }?.let { return it }

        return ALL_PRESETS.firstOrNull { preset ->
            val pName = normalize(preset.name)
            pName.contains(norm) ||
                norm.contains(normalize(preset.shortName)) ||
                preset.aliases.any { alias ->
                    val na = normalize(alias)
                    na.length >= 4 && (norm.contains(na) || na.contains(norm))
                }
        }
    }

    fun nearestOfficialWebcams(
        latitude: Double,
        longitude: Double,
        maxCount: Int = 4,
        maxRadiusMeters: Double = 80_000.0
    ): List<ResortWebcam> {
        if (!latitude.isFinite() || !longitude.isFinite()) return emptyList()
        return ALL_PRESETS
            .asSequence()
            .filter { it.webcams.isNotEmpty() }
            .map { preset ->
                preset to GeoMath.haversineDistanceMeters(
                    latitude,
                    longitude,
                    preset.latitude,
                    preset.longitude
                )
            }
            .filter { (_, dist) -> dist <= maxRadiusMeters }
            .sortedBy { it.second }
            .flatMap { (preset, _) -> preset.webcams.asSequence() }
            .take(maxCount)
            .toList()
    }

    fun isInSpanishMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        val inSpanishPyrenees = latitude in 42.0..42.88 && longitude in -0.8..2.5
        val inCantabrianIberian = latitude in 42.1..43.25 && longitude in -5.8..-2.6
        val inSierraNevada = latitude in 36.9..37.25 && longitude in -3.6..-3.1
        if (!inSpanishPyrenees && !inCantabrianIberian && !inSierraNevada) return false
        return nearestResortDistanceMeters(latitude, longitude) <= 85_000.0
    }

    fun nearestResortDistanceMeters(latitude: Double, longitude: Double): Double {
        if (!latitude.isFinite() || !longitude.isFinite()) return Double.POSITIVE_INFINITY
        return ALL_PRESETS.minOf { preset ->
            GeoMath.haversineDistanceMeters(latitude, longitude, preset.latitude, preset.longitude)
        }
    }

    private fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val stripped = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                stripped.append(ch.lowercaseChar())
            }
        }
        return stripped.toString()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
