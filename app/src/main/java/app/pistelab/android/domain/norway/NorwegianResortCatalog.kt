package app.pistelab.android.domain.norway

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Built-in live feed target keys for 20 flagship Norwegian ski resorts backed by the
 * single-request `skiresort.info/livedatalist.json?uids=...` batch endpoint.
 *
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class NorwegianResortKey(
    val slug: String,
    val skiresortUid: Int,
    val canonicalName: String,
    val providerName: String = "SkiResort.info (NO)"
) {
    TRYSIL("trysil", 266, "Trysil"),
    HEMSEDAL("hemsedal", 434, "Hemsedal"),
    HAFJELL("hafjell", 264, "Hafjell"),
    KVITFJELL("kvitfjell", 263, "Kvitfjell"),
    VOSS("voss", 5942, "Voss Resort"),
    GEILO("geilo", 1324, "Geilo"),
    MYRKDALEN("myrkdalen", 4894, "Myrkdalen"),
    HOVDEN("hovden", 1325, "Hovden"),
    SKEIKAMPEN("skeikampen", 437, "Skeikampen"),
    GAUSTA("gausta", 1326, "Gausta – Rjukan"),
    OSLO_VINTERPARK("oslo_vinterpark", 436, "Skimore Oslo – Tryvann"),
    OPPDAL("oppdal", 3794, "Oppdal"),
    BEITOSTOLEN("beitostolen", 1854, "Beitostølen"),
    STRANDAFJELLET("strandafjellet", 4512, "Strandafjellet"),
    BJORLI("bjorli", 552, "Bjorli"),
    VRADAL("vradal", 267, "Vrådal Panorama"),
    NARVIKFJELLET("narvikfjellet", 435, "Narvikfjellet"),
    NOREFJELL("norefjell", 3706, "Norefjell"),
    RAULAND("rauland", 4071, "Rauland Skisenter"),
    ROLDAL("roldal", 4117, "Røldal");

    companion object {
        fun fromSlug(slug: String?): NorwegianResortKey? {
            if (slug.isNullOrBlank()) return null
            val norm = slug.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.slug == norm }
        }

        fun fromUid(uid: Int): NorwegianResortKey? =
            entries.firstOrNull { it.skiresortUid == uid }
    }
}

/**
 * Built-in preset for 20 verified Norwegian ski resorts with coordinates, base/summit elevations
 * (SI meters), lift/piste totals, SkiResort.info UID, and binary-verified HTTPS live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class NorwegianResortPreset(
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
    val resortKey: NorwegianResortKey,
    val skiresortUid: Int = resortKey.skiresortUid,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "NO",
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
 * Static, zero-API-key catalog of 20 flagship Norwegian ski resorts from Telemark & Hallingdal
 * to the Western Fjords and Arctic Narvik.
 * Pure Kotlin (zero `android.*` imports) with SI units (`meters`, `km`).
 */
object NorwegianResortCatalog {

    const val SKIRESORT_LIVEDATA_BASE_URL = "https://www.skiresort.info/livedatalist.json"

    val TRYSIL = NorwegianResortPreset(
        id = "no_trysil",
        name = "Trysil",
        shortName = "Trysil",
        aliases = listOf("trysil", "skistar trysil", "trysilfjellet", "fagerasen", "turistsenteret"),
        mountainRange = "Innlandet (Østerdalen)",
        latitude = 61.3144,
        longitude = 12.2261,
        summitElevationMeters = 1100,
        baseElevationMeters = 415,
        totalLifts = 41,
        totalPistesKm = 78.0,
        matchRadiusMeters = 10_000.0,
        resortKey = NorwegianResortKey.TRYSIL,
        webcams = emptyList()
    )

    val HEMSEDAL = NorwegianResortPreset(
        id = "no_hemsedal",
        name = "Hemsedal",
        shortName = "Hemsedal",
        aliases = listOf("hemsedal", "skistar hemsedal", "totten", "roggjin", "hallingdal"),
        mountainRange = "Hallingdal (Buskerud)",
        latitude = 60.8633,
        longitude = 8.5161,
        summitElevationMeters = 1450,
        baseElevationMeters = 620,
        totalLifts = 22,
        totalPistesKm = 44.1,
        matchRadiusMeters = 9_500.0,
        resortKey = NorwegianResortKey.HEMSEDAL,
        webcams = emptyList()
    )

    val HAFJELL = NorwegianResortPreset(
        id = "no_hafjell",
        name = "Hafjell",
        shortName = "Hafjell",
        aliases = listOf("hafjell", "hafjell alpinsenter", "oyer", "lillehammer", "mosetertoppen"),
        mountainRange = "Gudbrandsdalen (Innlandet)",
        latitude = 61.2356,
        longitude = 10.4492,
        summitElevationMeters = 1059,
        baseElevationMeters = 195,
        totalLifts = 18,
        totalPistesKm = 50.0,
        matchRadiusMeters = 8_500.0,
        resortKey = NorwegianResortKey.HAFJELL,
        webcams = listOf(
            ResortWebcam(
                id = "no_hafjell_cam1",
                name = "Hafjell – Mosetertoppen",
                elevationMeters = 835,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_41476.jpg",
                webPageUrl = "https://www.hafjell.no/en/webcams"
            ),
            ResortWebcam(
                id = "no_hafjell_cam2",
                name = "Hafjell – Base Station",
                elevationMeters = 195,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_41477.jpg",
                webPageUrl = "https://www.hafjell.no/en/webcams"
            )
        )
    )

    val KVITFJELL = NorwegianResortPreset(
        id = "no_kvitfjell",
        name = "Kvitfjell",
        shortName = "Kvitfjell",
        aliases = listOf("kvitfjell", "ringebu", "gudbrandsgard", "varden"),
        mountainRange = "Gudbrandsdalen (Innlandet)",
        latitude = 61.4547,
        longitude = 10.1258,
        summitElevationMeters = 1039,
        baseElevationMeters = 185,
        totalLifts = 14,
        totalPistesKm = 39.0,
        matchRadiusMeters = 8_500.0,
        resortKey = NorwegianResortKey.KVITFJELL,
        webcams = listOf(
            ResortWebcam(
                id = "no_kvitfjell_cam1",
                name = "Kvitfjell – Summit",
                elevationMeters = 1039,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_58512.jpg",
                webPageUrl = "https://www.kvitfjell.no/en/webcams"
            ),
            ResortWebcam(
                id = "no_kvitfjell_cam2",
                name = "Kvitfjell – Mid Station",
                elevationMeters = 750,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_58513.jpg",
                webPageUrl = "https://www.kvitfjell.no/en/webcams"
            )
        )
    )

    val VOSS = NorwegianResortPreset(
        id = "no_voss",
        name = "Voss Resort",
        shortName = "Voss",
        aliases = listOf("voss", "voss resort", "hangurstoppen", "bavallen"),
        mountainRange = "Voss (Vestland)",
        latitude = 60.6461,
        longitude = 6.4539,
        summitElevationMeters = 964,
        baseElevationMeters = 284,
        totalLifts = 10,
        totalPistesKm = 45.0,
        matchRadiusMeters = 8_000.0,
        resortKey = NorwegianResortKey.VOSS,
        webcams = listOf(
            ResortWebcam(
                id = "no_voss_cam1",
                name = "Voss – Hangurstoppen",
                elevationMeters = 820,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75196.jpg",
                webPageUrl = "https://www.vossresort.no/en/webcams"
            ),
            ResortWebcam(
                id = "no_voss_cam2",
                name = "Voss – Bavallen",
                elevationMeters = 300,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75197.jpg",
                webPageUrl = "https://www.vossresort.no/en/webcams"
            )
        )
    )

    val GEILO = NorwegianResortPreset(
        id = "no_geilo",
        name = "Geilo",
        shortName = "Geilo",
        aliases = listOf("geilo", "skigeilo", "havsdalen", "vestlia", "kikut"),
        mountainRange = "Hallingdal (Buskerud)",
        latitude = 60.5336,
        longitude = 8.2064,
        summitElevationMeters = 1178,
        baseElevationMeters = 800,
        totalLifts = 20,
        totalPistesKm = 34.2,
        matchRadiusMeters = 8_500.0,
        resortKey = NorwegianResortKey.GEILO,
        webcams = listOf(
            ResortWebcam(
                id = "no_geilo_cam1",
                name = "Geilo – Havsdalen",
                elevationMeters = 1100,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_73296.jpg",
                webPageUrl = "https://www.skigeilo.no/en/webcams"
            ),
            ResortWebcam(
                id = "no_geilo_cam2",
                name = "Geilo – Vestlia",
                elevationMeters = 820,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_73298.jpg",
                webPageUrl = "https://www.skigeilo.no/en/webcams"
            )
        )
    )

    val MYRKDALEN = NorwegianResortPreset(
        id = "no_myrkdalen",
        name = "Myrkdalen",
        shortName = "Myrkdalen",
        aliases = listOf("myrkdalen", "myrkdalen fjellandsby", "finnbunuten", "kari traa"),
        mountainRange = "Voss (Vestland)",
        latitude = 60.8414,
        longitude = 6.4622,
        summitElevationMeters = 1060,
        baseElevationMeters = 450,
        totalLifts = 11,
        totalPistesKm = 34.5,
        matchRadiusMeters = 8_000.0,
        resortKey = NorwegianResortKey.MYRKDALEN,
        webcams = listOf(
            ResortWebcam(
                id = "no_myrkdalen_cam1",
                name = "Myrkdalen – Summit",
                elevationMeters = 1060,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_65853.jpg",
                webPageUrl = "https://www.myrkdalen.no/en/webcams"
            ),
            ResortWebcam(
                id = "no_myrkdalen_cam2",
                name = "Myrkdalen – Base",
                elevationMeters = 450,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_65854.jpg",
                webPageUrl = "https://www.myrkdalen.no/en/webcams"
            )
        )
    )

    val HOVDEN = NorwegianResortPreset(
        id = "no_hovden",
        name = "Hovden",
        shortName = "Hovden",
        aliases = listOf("hovden", "hovden alpinsenter", "nos", "setesdal"),
        mountainRange = "Setesdal (Agder)",
        latitude = 59.5608,
        longitude = 7.3631,
        summitElevationMeters = 1183,
        baseElevationMeters = 760,
        totalLifts = 9,
        totalPistesKm = 42.5,
        matchRadiusMeters = 8_000.0,
        resortKey = NorwegianResortKey.HOVDEN,
        webcams = emptyList()
    )

    val SKEIKAMPEN = NorwegianResortPreset(
        id = "no_skeikampen",
        name = "Skeikampen",
        shortName = "Skeikampen",
        aliases = listOf("skeikampen", "gausdal", "skeikampen alpinsenter"),
        mountainRange = "Gausdal (Innlandet)",
        latitude = 61.3414,
        longitude = 10.0881,
        summitElevationMeters = 1123,
        baseElevationMeters = 780,
        totalLifts = 11,
        totalPistesKm = 21.0,
        matchRadiusMeters = 7_500.0,
        resortKey = NorwegianResortKey.SKEIKAMPEN,
        webcams = emptyList()
    )

    val GAUSTA = NorwegianResortPreset(
        id = "no_gausta",
        name = "Gausta – Rjukan",
        shortName = "Gausta",
        aliases = listOf("gausta", "gaustablikk", "rjukan", "gaustatoppen"),
        mountainRange = "Telemark",
        latitude = 59.8781,
        longitude = 8.7169,
        summitElevationMeters = 1250,
        baseElevationMeters = 700,
        totalLifts = 14,
        totalPistesKm = 35.0,
        matchRadiusMeters = 8_500.0,
        resortKey = NorwegianResortKey.GAUSTA,
        webcams = emptyList()
    )

    val OSLO_VINTERPARK = NorwegianResortPreset(
        id = "no_oslo_vinterpark",
        name = "Skimore Oslo – Tryvann",
        shortName = "Oslo Tryvann",
        aliases = listOf("oslo vinterpark", "tryvann", "skimore oslo", "wyler", "holmenkollen"),
        mountainRange = "Nordmarka (Oslo)",
        latitude = 59.9886,
        longitude = 10.6681,
        summitElevationMeters = 531,
        baseElevationMeters = 150,
        totalLifts = 8,
        totalPistesKm = 9.3,
        matchRadiusMeters = 6_500.0,
        resortKey = NorwegianResortKey.OSLO_VINTERPARK,
        webcams = emptyList()
    )

    val OPPDAL = NorwegianResortPreset(
        id = "no_oppdal",
        name = "Oppdal",
        shortName = "Oppdal",
        aliases = listOf("oppdal", "oppdal skisenter", "vangslia", "hovden oppdal", "stolen"),
        mountainRange = "Trøndelag (Trollheimen)",
        latitude = 62.5939,
        longitude = 9.6556,
        summitElevationMeters = 1300,
        baseElevationMeters = 585,
        totalLifts = 15,
        totalPistesKm = 56.0,
        matchRadiusMeters = 9_500.0,
        resortKey = NorwegianResortKey.OPPDAL,
        webcams = emptyList()
    )

    val BEITOSTOLEN = NorwegianResortPreset(
        id = "no_beitostolen",
        name = "Beitostølen",
        shortName = "Beitostølen",
        aliases = listOf("beitostolen", "beitostølen", "raudalen", "valdres"),
        mountainRange = "Valdres (Innlandet)",
        latitude = 61.2489,
        longitude = 8.9103,
        summitElevationMeters = 1100,
        baseElevationMeters = 760,
        totalLifts = 6,
        totalPistesKm = 12.0,
        matchRadiusMeters = 7_500.0,
        resortKey = NorwegianResortKey.BEITOSTOLEN,
        webcams = listOf(
            ResortWebcam(
                id = "no_beitostolen_cam1",
                name = "Beitostølen – Ski Center",
                elevationMeters = 900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_64617.jpg",
                webPageUrl = "https://www.beitostolen.com/webcams/"
            ),
            ResortWebcam(
                id = "no_beitostolen_cam2",
                name = "Beitostølen – Panorama",
                elevationMeters = 1000,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_64618.jpg",
                webPageUrl = "https://www.beitostolen.com/webcams/"
            )
        )
    )

    val STRANDAFJELLET = NorwegianResortPreset(
        id = "no_strandafjellet",
        name = "Strandafjellet",
        shortName = "Strandafjellet",
        aliases = listOf("strandafjellet", "stranda", "roaldshornet", "sunnmore"),
        mountainRange = "Sunnmørsalpene (Møre og Romsdal)",
        latitude = 62.2975,
        longitude = 6.8475,
        summitElevationMeters = 1230,
        baseElevationMeters = 430,
        totalLifts = 6,
        totalPistesKm = 25.0,
        matchRadiusMeters = 8_000.0,
        resortKey = NorwegianResortKey.STRANDAFJELLET,
        webcams = listOf(
            ResortWebcam(
                id = "no_stranda_cam1",
                name = "Strandafjellet – Roaldshornet",
                elevationMeters = 1042,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_9EE7UOpvN9U.jpg",
                webPageUrl = "https://www.strandafjellet.no/en/webcams"
            ),
            ResortWebcam(
                id = "no_stranda_cam2",
                name = "Strandafjellet – Fjord View",
                elevationMeters = 900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_te7eMDSWKP0.jpg",
                webPageUrl = "https://www.strandafjellet.no/en/webcams"
            )
        )
    )

    val BJORLI = NorwegianResortPreset(
        id = "no_bjorli",
        name = "Bjorli",
        shortName = "Bjorli",
        aliases = listOf("bjorli", "bjorli skisenter", "lesja"),
        mountainRange = "Romsdalen / Lesja (Innlandet)",
        latitude = 62.2564,
        longitude = 8.1983,
        summitElevationMeters = 1250,
        baseElevationMeters = 600,
        totalLifts = 6,
        totalPistesKm = 19.9,
        matchRadiusMeters = 7_500.0,
        resortKey = NorwegianResortKey.BJORLI,
        webcams = emptyList()
    )

    val VRADAL = NorwegianResortPreset(
        id = "no_vradal",
        name = "Vrådal Panorama",
        shortName = "Vrådal",
        aliases = listOf("vradal", "vrådal", "vradal panorama", "kviteseid"),
        mountainRange = "Telemark",
        latitude = 59.3186,
        longitude = 8.4817,
        summitElevationMeters = 735,
        baseElevationMeters = 262,
        totalLifts = 8,
        totalPistesKm = 16.0,
        matchRadiusMeters = 7_500.0,
        resortKey = NorwegianResortKey.VRADAL,
        webcams = emptyList()
    )

    val NARVIKFJELLET = NorwegianResortPreset(
        id = "no_narvikfjellet",
        name = "Narvikfjellet",
        shortName = "Narvikfjellet",
        aliases = listOf("narvikfjellet", "narvik", "fagernesfjellet", "ofoten"),
        mountainRange = "Ofoten (Nordland / Arctic)",
        latitude = 68.4386,
        longitude = 17.4608,
        summitElevationMeters = 1006,
        baseElevationMeters = 127,
        totalLifts = 6,
        totalPistesKm = 13.1,
        matchRadiusMeters = 8_000.0,
        resortKey = NorwegianResortKey.NARVIKFJELLET,
        webcams = emptyList()
    )

    val NOREFJELL = NorwegianResortPreset(
        id = "no_norefjell",
        name = "Norefjell",
        shortName = "Norefjell",
        aliases = listOf("norefjell", "norefjell skisenter", "krodsherad", "ravnas"),
        mountainRange = "Buskerud",
        latitude = 60.2239,
        longitude = 9.5278,
        summitElevationMeters = 1188,
        baseElevationMeters = 178,
        totalLifts = 15,
        totalPistesKm = 25.0,
        matchRadiusMeters = 8_500.0,
        resortKey = NorwegianResortKey.NOREFJELL,
        webcams = listOf(
            ResortWebcam(
                id = "no_norefjell_cam1",
                name = "Norefjell – Summit",
                elevationMeters = 1188,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75100.jpg",
                webPageUrl = "https://www.norefjell.com/en/webcams"
            ),
            ResortWebcam(
                id = "no_norefjell_cam2",
                name = "Norefjell – Skistua",
                elevationMeters = 750,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75102.jpg",
                webPageUrl = "https://www.norefjell.com/en/webcams"
            )
        )
    )

    val RAULAND = NorwegianResortPreset(
        id = "no_rauland",
        name = "Rauland Skisenter",
        shortName = "Rauland",
        aliases = listOf("rauland", "rauland skisenter", "vierli", "tiur", "holtardalen"),
        mountainRange = "Telemark",
        latitude = 59.7364,
        longitude = 8.0758,
        summitElevationMeters = 1096,
        baseElevationMeters = 700,
        totalLifts = 11,
        totalPistesKm = 20.4,
        matchRadiusMeters = 8_500.0,
        resortKey = NorwegianResortKey.RAULAND,
        webcams = emptyList()
    )

    val ROLDAL = NorwegianResortPreset(
        id = "no_roldal",
        name = "Røldal",
        shortName = "Røldal",
        aliases = listOf("roldal", "røldal", "roldal skisenter", "hordaland", "hardanger"),
        mountainRange = "Hardanger (Vestland)",
        latitude = 59.8453,
        longitude = 6.7647,
        summitElevationMeters = 1284,
        baseElevationMeters = 750,
        totalLifts = 6,
        totalPistesKm = 15.0,
        matchRadiusMeters = 8_000.0,
        resortKey = NorwegianResortKey.ROLDAL,
        webcams = listOf(
            ResortWebcam(
                id = "no_roldal_cam1",
                name = "Røldal – Mountain",
                elevationMeters = 1150,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_56879.jpg",
                webPageUrl = "https://www.roldal.com/webcams"
            ),
            ResortWebcam(
                id = "no_roldal_cam2",
                name = "Røldal – Valley",
                elevationMeters = 750,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_56880.jpg",
                webPageUrl = "https://www.roldal.com/webcams"
            )
        )
    )

    val ALL_PRESETS: List<NorwegianResortPreset> = listOf(
        TRYSIL,
        HEMSEDAL,
        HAFJELL,
        KVITFJELL,
        VOSS,
        GEILO,
        MYRKDALEN,
        HOVDEN,
        SKEIKAMPEN,
        GAUSTA,
        OSLO_VINTERPARK,
        OPPDAL,
        BEITOSTOLEN,
        STRANDAFJELLET,
        BJORLI,
        VRADAL,
        NARVIKFJELLET,
        NOREFJELL,
        RAULAND,
        ROLDAL
    )

    val BATCH_LIVEDATA_URL: String =
        "$SKIRESORT_LIVEDATA_BASE_URL?uids=${ALL_PRESETS.joinToString(",") { it.skiresortUid.toString() }}"

    fun findById(id: String?): NorwegianResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByUid(uid: Int): NorwegianResortPreset? =
        ALL_PRESETS.firstOrNull { it.skiresortUid == uid }

    fun findByKey(key: NorwegianResortKey): NorwegianResortPreset? =
        ALL_PRESETS.firstOrNull { it.resortKey == key }

    fun findByLocation(
        latitude: Double,
        longitude: Double,
        maxRadiusMeters: Double? = null
    ): NorwegianResortPreset? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        var best: NorwegianResortPreset? = null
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

    fun findByNameOrAlias(query: String?): NorwegianResortPreset? {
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

    fun isInNorwegianMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        val inSouthernNorway = latitude in 58.5..64.0 && longitude in 4.8..12.8
        val inNorthernNorway = latitude in 64.0..71.2 && longitude in 10.0..30.0
        if (!inSouthernNorway && !inNorthernNorway) return false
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
            val lower = ch.lowercaseChar()
            when {
                lower == 'ø' -> stripped.append('o')
                lower == 'æ' -> stripped.append("ae")
                Character.getType(ch) != Character.NON_SPACING_MARK.toInt() -> stripped.append(lower)
            }
        }
        return stripped.toString()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
