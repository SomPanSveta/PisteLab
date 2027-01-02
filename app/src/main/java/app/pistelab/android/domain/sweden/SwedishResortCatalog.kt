package app.pistelab.android.domain.sweden

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Built-in live feed target keys for 18 flagship Swedish ski resorts backed by the
 * single-request `skiresort.info/livedatalist.json?uids=...` batch endpoint.
 *
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class SwedishResortKey(
    val slug: String,
    val skiresortUid: Int,
    val canonicalName: String,
    val providerName: String = "SkiResort.info (SE)"
) {
    ARE("are", 438, "Åre"),
    SALEN_LINDVALLEN("salen_lindvallen", 5892, "Sälen – Lindvallen / Högfjället"),
    SALEN_TANDADALEN("salen_tandadalen", 441, "Sälen – Tandådalen / Hundfjället"),
    IDRE_FJALL("idre_fjall", 439, "Idre Fjäll"),
    VEMDALSSKALET("vemdalsskalet", 5315, "Vemdalen – Vemdalsskalet"),
    KLOVSJO_STORHOGNA("klovsjo_storhogna", 442, "Vemdalen – Klövsjö / Storhogna"),
    BJORNRIKE("bjornrike", 5314, "Vemdalen – Björnrike"),
    TANNDALEN("tanndalen", 4620, "Tänndalen (Funäsfjällen)"),
    RAMUNDBERGET("ramundberget", 4062, "Ramundberget"),
    STOTEN("stoten", 4508, "Stöten i Sälen"),
    KLAPPEN("klappen", 3021, "Kläppen Ski Resort"),
    BRANAS("branas", 1993, "Branäs"),
    HEMAVAN("hemavan", 562, "Hemavan"),
    TARNABY("tarnaby", 1395, "Tärnaby"),
    RIKSGRANSEN("riksgransen", 430, "Riksgränsen"),
    ROMME_ALPIN("romme_alpin", 4126, "Romme Alpin"),
    LOFSDALEN("lofsdalen", 3244, "Lofsdalen"),
    KABDALIS("kabdalis", 1609, "Kåbdalis");

    companion object {
        fun fromSlug(slug: String?): SwedishResortKey? {
            if (slug.isNullOrBlank()) return null
            val norm = slug.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.slug == norm }
        }

        fun fromUid(uid: Int): SwedishResortKey? =
            entries.firstOrNull { it.skiresortUid == uid }
    }
}

/**
 * Built-in preset for 18 verified Swedish ski resorts with coordinates, base/summit elevations
 * (SI meters), lift/piste totals, SkiResort.info UID, and binary-verified HTTPS live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class SwedishResortPreset(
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
    val resortKey: SwedishResortKey,
    val skiresortUid: Int = resortKey.skiresortUid,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "SE",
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
 * Static, zero-API-key catalog of 18 flagship Swedish ski resorts from Dalarna & Värmland
 * through Jämtland / Härjedalen to Arctic Lapland.
 * Pure Kotlin (zero `android.*` imports) with SI units (`meters`, `km`).
 */
object SwedishResortCatalog {

    const val SKIRESORT_LIVEDATA_BASE_URL = "https://www.skiresort.info/livedatalist.json"

    val ARE = SwedishResortPreset(
        id = "se_are",
        name = "Åre",
        shortName = "Åre",
        aliases = listOf("are", "åre", "skistar are", "areskutan", "duved", "tegefjall", "are bjornen"),
        mountainRange = "Jämtland (Åreskutan)",
        latitude = 63.3990,
        longitude = 13.0815,
        summitElevationMeters = 1274,
        baseElevationMeters = 384,
        totalLifts = 37,
        totalPistesKm = 91.0,
        matchRadiusMeters = 12_000.0,
        resortKey = SwedishResortKey.ARE,
        webcams = emptyList()
    )

    val SALEN_LINDVALLEN = SwedishResortPreset(
        id = "se_salen_lindvallen",
        name = "Sälen – Lindvallen / Högfjället",
        shortName = "Sälen Lindvallen",
        aliases = listOf("salen", "sälen", "lindvallen", "hogfjallet", "högfjället", "skistar salen"),
        mountainRange = "Dalarna (Sälenfjällen)",
        latitude = 61.1583,
        longitude = 13.1886,
        summitElevationMeters = 860,
        baseElevationMeters = 557,
        totalLifts = 58,
        totalPistesKm = 42.0,
        matchRadiusMeters = 9_000.0,
        resortKey = SwedishResortKey.SALEN_LINDVALLEN,
        webcams = emptyList()
    )

    val SALEN_TANDADALEN = SwedishResortPreset(
        id = "se_salen_tandadalen",
        name = "Sälen – Tandådalen / Hundfjället",
        shortName = "Tandådalen",
        aliases = listOf("tandadalen", "tandådalen", "hundfjallet", "hundfjället", "salen tandadalen"),
        mountainRange = "Dalarna (Sälenfjällen)",
        latitude = 61.1742,
        longitude = 12.9994,
        summitElevationMeters = 860,
        baseElevationMeters = 620,
        totalLifts = 48,
        totalPistesKm = 45.0,
        matchRadiusMeters = 8_500.0,
        resortKey = SwedishResortKey.SALEN_TANDADALEN,
        webcams = emptyList()
    )

    val IDRE_FJALL = SwedishResortPreset(
        id = "se_idre_fjall",
        name = "Idre Fjäll",
        shortName = "Idre Fjäll",
        aliases = listOf("idre", "idre fjall", "idre fjäll", "chocken"),
        mountainRange = "Dalarna",
        latitude = 61.8894,
        longitude = 12.8336,
        summitElevationMeters = 890,
        baseElevationMeters = 583,
        totalLifts = 23,
        totalPistesKm = 41.0,
        matchRadiusMeters = 8_500.0,
        resortKey = SwedishResortKey.IDRE_FJALL,
        webcams = listOf(
            ResortWebcam(
                id = "se_idre_cam1",
                name = "Idre Fjäll – Summit",
                elevationMeters = 890,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_62812.jpg",
                webPageUrl = "https://www.idrefjall.se/en/webcams/"
            ),
            ResortWebcam(
                id = "se_idre_cam2",
                name = "Idre Fjäll – West Slope",
                elevationMeters = 750,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_62813.jpg",
                webPageUrl = "https://www.idrefjall.se/en/webcams/"
            )
        )
    )

    val VEMDALSSKALET = SwedishResortPreset(
        id = "se_vemdalsskalet",
        name = "Vemdalen – Vemdalsskalet",
        shortName = "Vemdalsskalet",
        aliases = listOf("vemdalen", "vemdalsskalet", "skistar vemdalen", "hovde", "skalsfjallet"),
        mountainRange = "Härjedalen",
        latitude = 62.4822,
        longitude = 13.9711,
        summitElevationMeters = 946,
        baseElevationMeters = 586,
        totalLifts = 13,
        totalPistesKm = 18.0,
        matchRadiusMeters = 8_000.0,
        resortKey = SwedishResortKey.VEMDALSSKALET,
        webcams = emptyList()
    )

    val KLOVSJO_STORHOGNA = SwedishResortPreset(
        id = "se_klovsjo_storhogna",
        name = "Vemdalen – Klövsjö / Storhogna",
        shortName = "Klövsjö",
        aliases = listOf("klovsjo", "klövsjö", "storhogna", "vemdalen klovsjo"),
        mountainRange = "Jämtland / Härjedalen",
        latitude = 62.5011,
        longitude = 14.1292,
        summitElevationMeters = 860,
        baseElevationMeters = 440,
        totalLifts = 16,
        totalPistesKm = 19.0,
        matchRadiusMeters = 8_000.0,
        resortKey = SwedishResortKey.KLOVSJO_STORHOGNA,
        webcams = emptyList()
    )

    val BJORNRIKE = SwedishResortPreset(
        id = "se_bjornrike",
        name = "Vemdalen – Björnrike",
        shortName = "Björnrike",
        aliases = listOf("bjornrike", "björnrike", "blasterfjallet"),
        mountainRange = "Härjedalen",
        latitude = 62.4167,
        longitude = 13.9500,
        summitElevationMeters = 946,
        baseElevationMeters = 476,
        totalLifts = 15,
        totalPistesKm = 14.0,
        matchRadiusMeters = 7_500.0,
        resortKey = SwedishResortKey.BJORNRIKE,
        webcams = emptyList()
    )

    val TANNDALEN = SwedishResortPreset(
        id = "se_tanndalen",
        name = "Tänndalen (Funäsfjällen)",
        shortName = "Tänndalen",
        aliases = listOf("tanndalen", "tänndalen", "funasfjallen", "funäsfjällen", "hamra"),
        mountainRange = "Härjedalen (Funäsfjällen)",
        latitude = 62.5514,
        longitude = 12.3333,
        summitElevationMeters = 1040,
        baseElevationMeters = 720,
        totalLifts = 18,
        totalPistesKm = 38.0,
        matchRadiusMeters = 9_000.0,
        resortKey = SwedishResortKey.TANNDALEN,
        webcams = listOf(
            ResortWebcam(
                id = "se_tanndalen_cam1",
                name = "Tänndalen – Hamra",
                elevationMeters = 900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_CEVzMapEG80.jpg",
                webPageUrl = "https://www.tanndalen.com/en/webcams/"
            ),
            ResortWebcam(
                id = "se_tanndalen_cam2",
                name = "Tänndalen – Ski Area",
                elevationMeters = 800,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_FryhBAPTSgs.jpg",
                webPageUrl = "https://www.tanndalen.com/en/webcams/"
            )
        )
    )

    val RAMUNDBERGET = SwedishResortPreset(
        id = "se_ramundberget",
        name = "Ramundberget",
        shortName = "Ramundberget",
        aliases = listOf("ramundberget", "osthang", "skarsfjallet"),
        mountainRange = "Härjedalen (Funäsfjällen)",
        latitude = 62.7031,
        longitude = 12.3883,
        summitElevationMeters = 1000,
        baseElevationMeters = 700,
        totalLifts = 10,
        totalPistesKm = 25.0,
        matchRadiusMeters = 8_000.0,
        resortKey = SwedishResortKey.RAMUNDBERGET,
        webcams = listOf(
            ResortWebcam(
                id = "se_ramundberget_cam1",
                name = "Ramundberget – Slopes",
                elevationMeters = 900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_2nEGWZ27b_I.jpg",
                webPageUrl = "https://www.ramundberget.se/webbkameror/"
            )
        )
    )

    val STOTEN = SwedishResortPreset(
        id = "se_stoten",
        name = "Stöten i Sälen",
        shortName = "Stöten",
        aliases = listOf("stoten", "stöten", "stoten i salen", "granfjallsstoten"),
        mountainRange = "Dalarna (Sälenfjällen)",
        latitude = 61.2669,
        longitude = 12.8856,
        summitElevationMeters = 840,
        baseElevationMeters = 442,
        totalLifts = 26,
        totalPistesKm = 42.5,
        matchRadiusMeters = 8_000.0,
        resortKey = SwedishResortKey.STOTEN,
        webcams = listOf(
            ResortWebcam(
                id = "se_stoten_cam1",
                name = "Stöten – Summit",
                elevationMeters = 840,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_soWOVfF5eDg.jpg",
                webPageUrl = "https://www.stoten.se/en/webcams/"
            ),
            ResortWebcam(
                id = "se_stoten_cam2",
                name = "Stöten – Skidtorget",
                elevationMeters = 480,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_68017.jpg",
                webPageUrl = "https://www.stoten.se/en/webcams/"
            )
        )
    )

    val KLAPPEN = SwedishResortPreset(
        id = "se_klappen",
        name = "Kläppen Ski Resort",
        shortName = "Kläppen",
        aliases = listOf("klappen", "kläppen", "klappen salen"),
        mountainRange = "Dalarna (Sälen)",
        latitude = 61.0319,
        longitude = 13.3414,
        summitElevationMeters = 655,
        baseElevationMeters = 340,
        totalLifts = 22,
        totalPistesKm = 26.0,
        matchRadiusMeters = 7_500.0,
        resortKey = SwedishResortKey.KLAPPEN,
        webcams = listOf(
            ResortWebcam(
                id = "se_klappen_cam1",
                name = "Kläppen – Summit",
                elevationMeters = 655,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_27954.jpg",
                webPageUrl = "https://www.klappen.se/en/webcams/"
            ),
            ResortWebcam(
                id = "se_klappen_cam2",
                name = "Kläppen – Base",
                elevationMeters = 340,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_27955.jpg",
                webPageUrl = "https://www.klappen.se/en/webcams/"
            )
        )
    )

    val BRANAS = SwedishResortPreset(
        id = "se_branas",
        name = "Branäs",
        shortName = "Branäs",
        aliases = listOf("branas", "branäs", "branasberget", "varmland"),
        mountainRange = "Värmland",
        latitude = 60.6544,
        longitude = 12.9908,
        summitElevationMeters = 567,
        baseElevationMeters = 152,
        totalLifts = 30,
        totalPistesKm = 23.0,
        matchRadiusMeters = 7_500.0,
        resortKey = SwedishResortKey.BRANAS,
        webcams = listOf(
            ResortWebcam(
                id = "se_branas_cam1",
                name = "Branäs – Berget",
                elevationMeters = 567,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_70262.jpg",
                webPageUrl = "https://www.branas.se/webbkameror/"
            ),
            ResortWebcam(
                id = "se_branas_cam2",
                name = "Branäs – Dalen",
                elevationMeters = 152,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_65158.jpg",
                webPageUrl = "https://www.branas.se/webbkameror/"
            )
        )
    )

    val HEMAVAN = SwedishResortPreset(
        id = "se_hemavan",
        name = "Hemavan",
        shortName = "Hemavan",
        aliases = listOf("hemavan", "kungsliften", "hemavan tarnaby"),
        mountainRange = "Västerbotten (Lapland)",
        latitude = 65.8186,
        longitude = 15.0956,
        summitElevationMeters = 1135,
        baseElevationMeters = 470,
        totalLifts = 10,
        totalPistesKm = 30.0,
        matchRadiusMeters = 8_500.0,
        resortKey = SwedishResortKey.HEMAVAN,
        webcams = listOf(
            ResortWebcam(
                id = "se_hemavan_cam1",
                name = "Hemavan – Summit",
                elevationMeters = 1135,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_60012.jpg",
                webPageUrl = "https://www.hemavan.nu/en/webcams/"
            ),
            ResortWebcam(
                id = "se_hemavan_cam2",
                name = "Hemavan – Base",
                elevationMeters = 470,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_60013.jpg",
                webPageUrl = "https://www.hemavan.nu/en/webcams/"
            )
        )
    )

    val TARNABY = SwedishResortPreset(
        id = "se_tarnaby",
        name = "Tärnaby",
        shortName = "Tärnaby",
        aliases = listOf("tarnaby", "tärnaby", "ingemarbacken", "anja backen"),
        mountainRange = "Västerbotten (Lapland)",
        latitude = 65.7103,
        longitude = 15.2611,
        summitElevationMeters = 830,
        baseElevationMeters = 440,
        totalLifts = 5,
        totalPistesKm = 20.0,
        matchRadiusMeters = 7_500.0,
        resortKey = SwedishResortKey.TARNABY,
        webcams = listOf(
            ResortWebcam(
                id = "se_tarnaby_cam1",
                name = "Tärnaby – Ingemarbacken",
                elevationMeters = 700,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_66497.jpg",
                webPageUrl = "https://www.hemavantarnaby.com/en/webcams/"
            ),
            ResortWebcam(
                id = "se_tarnaby_cam2",
                name = "Tärnaby – Valley",
                elevationMeters = 440,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_60032.jpg",
                webPageUrl = "https://www.hemavantarnaby.com/en/webcams/"
            )
        )
    )

    val RIKSGRANSEN = SwedishResortPreset(
        id = "se_riksgransen",
        name = "Riksgränsen",
        shortName = "Riksgränsen",
        aliases = listOf("riksgransen", "riksgränsen", "nordalsfjallet", "kiruna", "lapland"),
        mountainRange = "Norrbotten (Arctic Lapland)",
        latitude = 68.4267,
        longitude = 18.1264,
        summitElevationMeters = 909,
        baseElevationMeters = 522,
        totalLifts = 6,
        totalPistesKm = 21.0,
        matchRadiusMeters = 8_500.0,
        resortKey = SwedishResortKey.RIKSGRANSEN,
        webcams = emptyList()
    )

    val ROMME_ALPIN = SwedishResortPreset(
        id = "se_romme_alpin",
        name = "Romme Alpin",
        shortName = "Romme Alpin",
        aliases = listOf("romme", "romme alpin", "borlange", "borlänge"),
        mountainRange = "Dalarna (Borlänge)",
        latitude = 60.3917,
        longitude = 15.3775,
        summitElevationMeters = 407,
        baseElevationMeters = 132,
        totalLifts = 16,
        totalPistesKm = 30.0,
        matchRadiusMeters = 7_000.0,
        resortKey = SwedishResortKey.ROMME_ALPIN,
        webcams = listOf(
            ResortWebcam(
                id = "se_romme_cam1",
                name = "Romme Alpin – Toppstugan",
                elevationMeters = 407,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_50908.jpg",
                webPageUrl = "https://www.rommealpin.se/webbkameror/"
            ),
            ResortWebcam(
                id = "se_romme_cam2",
                name = "Romme Alpin – Base",
                elevationMeters = 132,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_59457.jpg",
                webPageUrl = "https://www.rommealpin.se/webbkameror/"
            )
        )
    )

    val LOFSDALEN = SwedishResortPreset(
        id = "se_lofsdalen",
        name = "Lofsdalen",
        shortName = "Lofsdalen",
        aliases = listOf("lofsdalen", "hovarken", "lofsdalens fjallanlaggningar"),
        mountainRange = "Härjedalen",
        latitude = 62.1150,
        longitude = 13.2856,
        summitElevationMeters = 1125,
        baseElevationMeters = 633,
        totalLifts = 9,
        totalPistesKm = 26.5,
        matchRadiusMeters = 7_500.0,
        resortKey = SwedishResortKey.LOFSDALEN,
        webcams = listOf(
            ResortWebcam(
                id = "se_lofsdalen_cam1",
                name = "Lofsdalen – Hovärken",
                elevationMeters = 1125,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_65087.jpg",
                webPageUrl = "https://www.lofsdalen.com/en/webcams/"
            )
        )
    )

    val KABDALIS = SwedishResortPreset(
        id = "se_kabdalis",
        name = "Kåbdalis",
        shortName = "Kåbdalis",
        aliases = listOf("kabdalis", "kåbdalis", "jokkmokk"),
        mountainRange = "Norrbotten (Lapland)",
        latitude = 66.1558,
        longitude = 19.9922,
        summitElevationMeters = 570,
        baseElevationMeters = 360,
        totalLifts = 4,
        totalPistesKm = 9.0,
        matchRadiusMeters = 7_000.0,
        resortKey = SwedishResortKey.KABDALIS,
        webcams = listOf(
            ResortWebcam(
                id = "se_kabdalis_cam1",
                name = "Kåbdalis – Summit",
                elevationMeters = 570,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_51938.jpg",
                webPageUrl = "https://www.kabdalis.com/webbkameror/"
            ),
            ResortWebcam(
                id = "se_kabdalis_cam2",
                name = "Kåbdalis – Slopes",
                elevationMeters = 450,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_57617.jpg",
                webPageUrl = "https://www.kabdalis.com/webbkameror/"
            )
        )
    )

    val ALL_PRESETS: List<SwedishResortPreset> = listOf(
        ARE,
        SALEN_LINDVALLEN,
        SALEN_TANDADALEN,
        IDRE_FJALL,
        VEMDALSSKALET,
        KLOVSJO_STORHOGNA,
        BJORNRIKE,
        TANNDALEN,
        RAMUNDBERGET,
        STOTEN,
        KLAPPEN,
        BRANAS,
        HEMAVAN,
        TARNABY,
        RIKSGRANSEN,
        ROMME_ALPIN,
        LOFSDALEN,
        KABDALIS
    )

    val BATCH_LIVEDATA_URL: String =
        "$SKIRESORT_LIVEDATA_BASE_URL?uids=${ALL_PRESETS.joinToString(",") { it.skiresortUid.toString() }}"

    fun findById(id: String?): SwedishResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByUid(uid: Int): SwedishResortPreset? =
        ALL_PRESETS.firstOrNull { it.skiresortUid == uid }

    fun findByKey(key: SwedishResortKey): SwedishResortPreset? =
        ALL_PRESETS.firstOrNull { it.resortKey == key }

    fun findByLocation(
        latitude: Double,
        longitude: Double,
        maxRadiusMeters: Double? = null
    ): SwedishResortPreset? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        var best: SwedishResortPreset? = null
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

    fun findByNameOrAlias(query: String?): SwedishResortPreset? {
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

    fun isInSwedishMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        val inCentralSweden = latitude in 60.0..64.2 && longitude in 12.1..16.5
        val inNorthernSweden = latitude in 64.2..69.0 && longitude in 14.2..21.5
        if (!inCentralSweden && !inNorthernSweden) return false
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
