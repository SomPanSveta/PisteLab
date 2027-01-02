package app.pistelab.android.domain.japan

import app.pistelab.android.domain.common.TextNormalizer
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.util.Locale

/**
 * Built-in live feed target keys for 18 flagship Japanese ski resorts across Hokkaido, Nagano,
 * Niigata, and Tohoku backed by the single-request `skiresort.info/livedatalist.json?uids=...`
 * batch endpoint.
 *
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class JapaneseResortKey(
    val slug: String,
    val skiresortUid: Int,
    val canonicalName: String,
    val providerName: String = "SkiResort.info (JP)"
) {
    NISEKO_UNITED("niseko_united", 3686, "Niseko United"),
    HAKUBA_HAPPO_ONE("hakuba_happo_one", 2612, "Hakuba Happo-One"),
    SHIGA_KOGEN("shiga_kogen", 5013, "Shiga Kogen Mountain Resort"),
    RUSUTSU("rusutsu", 4157, "Rusutsu Resort"),
    FURANO("furano", 2458, "Furano Ski Resort"),
    NOZAWA_ONSEN("nozawa_onsen", 338, "Nozawa Onsen"),
    ZAO_ONSEN("zao_onsen", 5063, "Zao Onsen"),
    KIRORO("kiroro", 3000, "Kiroro Snow World"),
    TOMAMU("tomamu", 1689, "Hoshino Resorts Tomamu"),
    NAEBA("naeba", 3621, "Naeba (Mt. Naeba)"),
    HAKUBA_TSUGAIKE("hakuba_tsugaike", 4757, "Tsugaike Mountain Resort (Hakuba)"),
    HAKUBA_CORTINA("hakuba_cortina", 2204, "Hakuba Cortina"),
    MYOKO_SUGINOHARA("myoko_suginohara", 3615, "Myoko Suginohara"),
    APPI_KOGEN("appi_kogen", 1731, "Appi Kogen"),
    GETO_KOGEN("geto_kogen", 2494, "Geto Kogen"),
    SAHORO("sahoro", 4172, "Sahoro Resort"),
    KAMUI_SKI_LINKS("kamui_ski_links", 2912, "Kamui Ski Links"),
    DAISETSUZAN_KURODAKE("daisetsuzan_kurodake", 2239, "Daisetsuzan Kurodake");

    companion object {
        fun fromSlug(slug: String?): JapaneseResortKey? {
            if (slug.isNullOrBlank()) return null
            val norm = slug.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.slug == norm }
        }

        fun fromUid(uid: Int): JapaneseResortKey? =
            entries.firstOrNull { it.skiresortUid == uid }
    }
}

/**
 * Built-in preset for 18 verified Japanese ski resorts with coordinates, base/summit elevations
 * (SI meters), lift/piste totals, SkiResort.info UID, and binary-verified HTTPS live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class JapaneseResortPreset(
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
    val resortKey: JapaneseResortKey,
    val skiresortUid: Int = resortKey.skiresortUid,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "JP",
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
 * Static, zero-API-key catalog of 18 flagship Japanese ski resorts across Hokkaido, the Japanese
 * Alps (Nagano), Niigata, and Tohoku.
 * Pure Kotlin (zero `android.*` imports) with SI units (`meters`, `km`).
 */
object JapaneseResortCatalog {

    const val SKIRESORT_LIVEDATA_BASE_URL = "https://www.skiresort.info/livedatalist.json"

    val NISEKO_UNITED = JapaneseResortPreset(
        id = "jp_niseko_united",
        name = "Niseko United",
        shortName = "Niseko",
        aliases = listOf("niseko", "grand hirafu", "hirafu", "hanazono", "annupuri", "niseko village", "ニセコ"),
        mountainRange = "Hokkaido (Mt. Niseko-Annupuri)",
        latitude = 42.8622,
        longitude = 140.6992,
        summitElevationMeters = 1200,
        baseElevationMeters = 260,
        totalLifts = 32,
        totalPistesKm = 50.8,
        matchRadiusMeters = 11_000.0,
        resortKey = JapaneseResortKey.NISEKO_UNITED,
        webcams = listOf(
            ResortWebcam(
                id = "jp_niseko_cam1",
                name = "Niseko – Grand Hirafu",
                elevationMeters = 800,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_WMAL8MGGnRg.jpg",
                webPageUrl = "https://www.niseko.ne.jp/en/live-cameras/"
            ),
            ResortWebcam(
                id = "jp_niseko_cam2",
                name = "Niseko – Mt. Yotei View",
                elevationMeters = 1000,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_taDZzy8yMTw.jpg",
                webPageUrl = "https://www.niseko.ne.jp/en/live-cameras/"
            )
        )
    )

    val HAKUBA_HAPPO_ONE = JapaneseResortPreset(
        id = "jp_hakuba_happo_one",
        name = "Hakuba Happo-One",
        shortName = "Hakuba Happo-One",
        aliases = listOf("hakuba", "happo one", "happo-one", "hakuba valley", "白馬八方尾根"),
        mountainRange = "Northern Japanese Alps (Nagano)",
        latitude = 36.7017,
        longitude = 137.8375,
        summitElevationMeters = 1831,
        baseElevationMeters = 760,
        totalLifts = 21,
        totalPistesKm = 52.0,
        matchRadiusMeters = 9_500.0,
        resortKey = JapaneseResortKey.HAKUBA_HAPPO_ONE,
        webcams = listOf(
            ResortWebcam(
                id = "jp_happo_cam1",
                name = "Hakuba Happo-One – Usagidaira",
                elevationMeters = 1400,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_21HCv58C99o.jpg",
                webPageUrl = "https://www.happo-one.jp/en/gelande/livecamera/"
            ),
            ResortWebcam(
                id = "jp_happo_cam2",
                name = "Hakuba Happo-One – Kurobishi",
                elevationMeters = 1680,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_hMY3VnL4Pyk.jpg",
                webPageUrl = "https://www.happo-one.jp/en/gelande/livecamera/"
            )
        )
    )

    val SHIGA_KOGEN = JapaneseResortPreset(
        id = "jp_shiga_kogen",
        name = "Shiga Kogen Mountain Resort",
        shortName = "Shiga Kogen",
        aliases = listOf("shiga kogen", "shigakogen", "yokoteyama", "yakebitaiyama", "okushiga", "志賀高原"),
        mountainRange = "Joshinetsu Highlands (Nagano)",
        latitude = 36.7308,
        longitude = 138.5117,
        summitElevationMeters = 2307,
        baseElevationMeters = 1340,
        totalLifts = 47,
        totalPistesKm = 83.0,
        matchRadiusMeters = 12_000.0,
        resortKey = JapaneseResortKey.SHIGA_KOGEN,
        webcams = listOf(
            ResortWebcam(
                id = "jp_shiga_cam1",
                name = "Shiga Kogen – Ichinose",
                elevationMeters = 1650,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_96TRTCrb5GU.jpg",
                webPageUrl = "https://www.shigakogen-ski.or.jp/english/"
            ),
            ResortWebcam(
                id = "jp_shiga_cam2",
                name = "Shiga Kogen – Panorama",
                elevationMeters = 2000,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_69967.jpg",
                webPageUrl = "https://www.shigakogen-ski.or.jp/english/"
            )
        )
    )

    val RUSUTSU = JapaneseResortPreset(
        id = "jp_rusutsu",
        name = "Rusutsu Resort",
        shortName = "Rusutsu",
        aliases = listOf("rusutsu", "mt isola", "west mountain", "east mountain", "ルスツ"),
        mountainRange = "Hokkaido (Shiribeshi)",
        latitude = 42.7525,
        longitude = 140.9036,
        summitElevationMeters = 994,
        baseElevationMeters = 400,
        totalLifts = 18,
        totalPistesKm = 42.0,
        matchRadiusMeters = 9_500.0,
        resortKey = JapaneseResortKey.RUSUTSU,
        webcams = listOf(
            ResortWebcam(
                id = "jp_rusutsu_cam1",
                name = "Rusutsu – Mountain View",
                elevationMeters = 800,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_74063.jpg",
                webPageUrl = "https://rusutsu.com/en/snow-and-weather-report/"
            )
        )
    )

    val FURANO = JapaneseResortPreset(
        id = "jp_furano",
        name = "Furano Ski Resort",
        shortName = "Furano",
        aliases = listOf("furano", "kitanomine", "furano zone", "富良野"),
        mountainRange = "Central Hokkaido",
        latitude = 43.3325,
        longitude = 142.3578,
        summitElevationMeters = 1074,
        baseElevationMeters = 235,
        totalLifts = 11,
        totalPistesKm = 32.0,
        matchRadiusMeters = 9_000.0,
        resortKey = JapaneseResortKey.FURANO,
        webcams = listOf(
            ResortWebcam(
                id = "jp_furano_cam1",
                name = "Furano – Panomax Panorama",
                elevationMeters = 900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/panomax_reduced4055073.jpg",
                webPageUrl = "https://www.princehotels.com/en/ski/furano/"
            )
        )
    )

    val NOZAWA_ONSEN = JapaneseResortPreset(
        id = "jp_nozawa_onsen",
        name = "Nozawa Onsen",
        shortName = "Nozawa Onsen",
        aliases = listOf("nozawa", "nozawa onsen", "kenashi", "yamabiko", "野沢温泉"),
        mountainRange = "Nagano (Mt. Kenashi)",
        latitude = 36.9219,
        longitude = 138.4481,
        summitElevationMeters = 1650,
        baseElevationMeters = 565,
        totalLifts = 16,
        totalPistesKm = 43.6,
        matchRadiusMeters = 8_500.0,
        resortKey = JapaneseResortKey.NOZAWA_ONSEN,
        webcams = listOf(
            ResortWebcam(
                id = "jp_nozawa_cam1",
                name = "Nozawa Onsen – Yamabiko",
                elevationMeters = 1650,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_50218.jpg",
                webPageUrl = "https://en.nozawaski.com/the-mountain/live-cam/"
            ),
            ResortWebcam(
                id = "jp_nozawa_cam2",
                name = "Nozawa Onsen – Uenotaira",
                elevationMeters = 1400,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_50219.jpg",
                webPageUrl = "https://en.nozawaski.com/the-mountain/live-cam/"
            )
        )
    )

    val ZAO_ONSEN = JapaneseResortPreset(
        id = "jp_zao_onsen",
        name = "Zao Onsen",
        shortName = "Zao Onsen",
        aliases = listOf("zao", "zao onsen", "juhyo", "snow monsters", "蔵王温泉"),
        mountainRange = "Yamagata (Tohoku)",
        latitude = 38.1672,
        longitude = 140.3992,
        summitElevationMeters = 1661,
        baseElevationMeters = 780,
        totalLifts = 35,
        totalPistesKm = 50.0,
        matchRadiusMeters = 9_500.0,
        resortKey = JapaneseResortKey.ZAO_ONSEN,
        webcams = listOf(
            ResortWebcam(
                id = "jp_zao_cam1",
                name = "Zao Onsen – Jizo Summit",
                elevationMeters = 1661,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_416KwGEjTK4.jpg",
                webPageUrl = "https://zaomountainresort.com/en/"
            ),
            ResortWebcam(
                id = "jp_zao_cam2",
                name = "Zao Onsen – Slopes",
                elevationMeters = 1200,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_RHfXwQ-rF24.jpg",
                webPageUrl = "https://zaomountainresort.com/en/"
            )
        )
    )

    val KIRORO = JapaneseResortPreset(
        id = "jp_kiroro",
        name = "Kiroro Snow World",
        shortName = "Kiroro",
        aliases = listOf("kiroro", "kiroro resort", "asari", "nagamine", "キロロ"),
        mountainRange = "Hokkaido (Akaigawa)",
        latitude = 43.0631,
        longitude = 140.9886,
        summitElevationMeters = 1180,
        baseElevationMeters = 570,
        totalLifts = 10,
        totalPistesKm = 30.0,
        matchRadiusMeters = 8_500.0,
        resortKey = JapaneseResortKey.KIRORO,
        webcams = listOf(
            ResortWebcam(
                id = "jp_kiroro_cam1",
                name = "Kiroro – Mountain Center",
                elevationMeters = 800,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_q96NwhD6Lrw.jpg",
                webPageUrl = "https://www.kiroro.co.jp/en/snowworld/"
            )
        )
    )

    val TOMAMU = JapaneseResortPreset(
        id = "jp_tomamu",
        name = "Hoshino Resorts Tomamu",
        shortName = "Tomamu",
        aliases = listOf("tomamu", "hoshino tomamu", "unkai", "トマム"),
        mountainRange = "Central Hokkaido (Shimukappu)",
        latitude = 43.0639,
        longitude = 142.6317,
        summitElevationMeters = 1239,
        baseElevationMeters = 540,
        totalLifts = 6,
        totalPistesKm = 21.5,
        matchRadiusMeters = 8_500.0,
        resortKey = JapaneseResortKey.TOMAMU,
        webcams = emptyList()
    )

    val NAEBA = JapaneseResortPreset(
        id = "jp_naeba",
        name = "Naeba (Mt. Naeba)",
        shortName = "Naeba",
        aliases = listOf("naeba", "mt naeba", "dragondola", "yuzawa", "苗場"),
        mountainRange = "Niigata (Yuzawa)",
        latitude = 36.7908,
        longitude = 138.7867,
        summitElevationMeters = 1789,
        baseElevationMeters = 900,
        totalLifts = 14,
        totalPistesKm = 18.6,
        matchRadiusMeters = 9_000.0,
        resortKey = JapaneseResortKey.NAEBA,
        webcams = emptyList()
    )

    val HAKUBA_TSUGAIKE = JapaneseResortPreset(
        id = "jp_hakuba_tsugaike",
        name = "Tsugaike Mountain Resort (Hakuba)",
        shortName = "Tsugaike",
        aliases = listOf("tsugaike", "tsugaike kogen", "otari", "栂池高原"),
        mountainRange = "Northern Japanese Alps (Nagano)",
        latitude = 36.7536,
        longitude = 137.8689,
        summitElevationMeters = 1704,
        baseElevationMeters = 800,
        totalLifts = 16,
        totalPistesKm = 25.0,
        matchRadiusMeters = 8_000.0,
        resortKey = JapaneseResortKey.HAKUBA_TSUGAIKE,
        webcams = listOf(
            ResortWebcam(
                id = "jp_tsugaike_cam1",
                name = "Tsugaike – Tsuganomori",
                elevationMeters = 1704,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_2yuXHxRIBBY.jpg",
                webPageUrl = "https://www.tsugaike.gr.jp/en/"
            ),
            ResortWebcam(
                id = "jp_tsugaike_cam2",
                name = "Tsugaike – Kane-no-Naru-Oka",
                elevationMeters = 900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75598.jpg",
                webPageUrl = "https://www.tsugaike.gr.jp/en/"
            )
        )
    )

    val HAKUBA_CORTINA = JapaneseResortPreset(
        id = "jp_hakuba_cortina",
        name = "Hakuba Cortina",
        shortName = "Hakuba Cortina",
        aliases = listOf("cortina", "hakuba cortina", "norikura", "白馬コルチナ"),
        mountainRange = "Northern Japanese Alps (Nagano)",
        latitude = 36.7928,
        longitude = 137.8936,
        summitElevationMeters = 1402,
        baseElevationMeters = 872,
        totalLifts = 6,
        totalPistesKm = 20.0,
        matchRadiusMeters = 7_500.0,
        resortKey = JapaneseResortKey.HAKUBA_CORTINA,
        webcams = listOf(
            ResortWebcam(
                id = "jp_cortina_cam1",
                name = "Hakuba Cortina – Base & Slopes",
                elevationMeters = 900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_60612.jpg",
                webPageUrl = "https://www.hgp.co.jp/cortina/ski/en/"
            )
        )
    )

    val MYOKO_SUGINOHARA = JapaneseResortPreset(
        id = "jp_myoko_suginohara",
        name = "Myoko Suginohara",
        shortName = "Myoko Suginohara",
        aliases = listOf("myoko", "myoko kogen", "suginohara", "akakura", "妙高杉ノ原"),
        mountainRange = "Niigata (Mt. Myoko)",
        latitude = 36.8542,
        longitude = 138.1517,
        summitElevationMeters = 1855,
        baseElevationMeters = 731,
        totalLifts = 5,
        totalPistesKm = 50.0,
        matchRadiusMeters = 9_000.0,
        resortKey = JapaneseResortKey.MYOKO_SUGINOHARA,
        webcams = emptyList()
    )

    val APPI_KOGEN = JapaneseResortPreset(
        id = "jp_appi_kogen",
        name = "Appi Kogen",
        shortName = "Appi Kogen",
        aliases = listOf("appi", "appi kogen", "hachimantai", "iwate", "安比高原"),
        mountainRange = "Iwate (Tohoku)",
        latitude = 40.0028,
        longitude = 140.9694,
        summitElevationMeters = 1304,
        baseElevationMeters = 500,
        totalLifts = 8,
        totalPistesKm = 43.1,
        matchRadiusMeters = 9_000.0,
        resortKey = JapaneseResortKey.APPI_KOGEN,
        webcams = listOf(
            ResortWebcam(
                id = "jp_appi_cam1",
                name = "Appi Kogen – Summit",
                elevationMeters = 1304,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_IwIjYGOFiew.jpg",
                webPageUrl = "https://www.appi-japan.com/"
            ),
            ResortWebcam(
                id = "jp_appi_cam2",
                name = "Appi Kogen – Central Slope",
                elevationMeters = 700,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_G5w7mPr5ATg.jpg",
                webPageUrl = "https://www.appi-japan.com/"
            )
        )
    )

    val GETO_KOGEN = JapaneseResortPreset(
        id = "jp_geto_kogen",
        name = "Geto Kogen",
        shortName = "Geto Kogen",
        aliases = listOf("geto", "geto kogen", "kitakami", "夏油高原"),
        mountainRange = "Iwate (Tohoku)",
        latitude = 39.2189,
        longitude = 140.8886,
        summitElevationMeters = 1070,
        baseElevationMeters = 640,
        totalLifts = 5,
        totalPistesKm = 14.1,
        matchRadiusMeters = 8_000.0,
        resortKey = JapaneseResortKey.GETO_KOGEN,
        webcams = listOf(
            ResortWebcam(
                id = "jp_geto_cam1",
                name = "Geto Kogen – Gondola View",
                elevationMeters = 1070,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_rxjCkkyyUjs.jpg",
                webPageUrl = "https://www.getokogen.com/winter/en/"
            )
        )
    )

    val SAHORO = JapaneseResortPreset(
        id = "jp_sahoro",
        name = "Sahoro Resort",
        shortName = "Sahoro",
        aliases = listOf("sahoro", "tokachi sahoro", "shintoku", "サホロ"),
        mountainRange = "Central Hokkaido (Tokachi)",
        latitude = 43.1731,
        longitude = 142.7856,
        summitElevationMeters = 1030,
        baseElevationMeters = 410,
        totalLifts = 8,
        totalPistesKm = 25.0,
        matchRadiusMeters = 8_000.0,
        resortKey = JapaneseResortKey.SAHORO,
        webcams = listOf(
            ResortWebcam(
                id = "jp_sahoro_cam1",
                name = "Sahoro – Mountain Slope",
                elevationMeters = 800,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75503.jpg",
                webPageUrl = "https://sahoro.co.jp/en/ski"
            )
        )
    )

    val KAMUI_SKI_LINKS = JapaneseResortPreset(
        id = "jp_kamui_ski_links",
        name = "Kamui Ski Links",
        shortName = "Kamui Ski Links",
        aliases = listOf("kamui", "kamui ski links", "asahikawa", "カムイスキーリンクス"),
        mountainRange = "Hokkaido (Asahikawa)",
        latitude = 43.7336,
        longitude = 142.1642,
        summitElevationMeters = 751,
        baseElevationMeters = 150,
        totalLifts = 6,
        totalPistesKm = 24.3,
        matchRadiusMeters = 8_000.0,
        resortKey = JapaneseResortKey.KAMUI_SKI_LINKS,
        webcams = emptyList()
    )

    val DAISETSUZAN_KURODAKE = JapaneseResortPreset(
        id = "jp_daisetsuzan_kurodake",
        name = "Daisetsuzan Kurodake",
        shortName = "Kurodake",
        aliases = listOf("kurodake", "daisetsuzan", "sounkyo", "asahidake", "黒岳"),
        mountainRange = "Hokkaido (Daisetsuzan)",
        latitude = 43.7042,
        longitude = 142.9278,
        summitElevationMeters = 1520,
        baseElevationMeters = 1300,
        totalLifts = 2,
        totalPistesKm = 2.7,
        matchRadiusMeters = 8_500.0,
        resortKey = JapaneseResortKey.DAISETSUZAN_KURODAKE,
        webcams = emptyList()
    )

    val ALL_PRESETS: List<JapaneseResortPreset> = listOf(
        NISEKO_UNITED,
        HAKUBA_HAPPO_ONE,
        SHIGA_KOGEN,
        RUSUTSU,
        FURANO,
        NOZAWA_ONSEN,
        ZAO_ONSEN,
        KIRORO,
        TOMAMU,
        NAEBA,
        HAKUBA_TSUGAIKE,
        HAKUBA_CORTINA,
        MYOKO_SUGINOHARA,
        APPI_KOGEN,
        GETO_KOGEN,
        SAHORO,
        KAMUI_SKI_LINKS,
        DAISETSUZAN_KURODAKE
    )

    val BATCH_LIVEDATA_URL: String =
        "$SKIRESORT_LIVEDATA_BASE_URL?uids=${ALL_PRESETS.joinToString(",") { it.skiresortUid.toString() }}"

    fun findById(id: String?): JapaneseResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByUid(uid: Int): JapaneseResortPreset? =
        ALL_PRESETS.firstOrNull { it.skiresortUid == uid }

    fun findByKey(key: JapaneseResortKey): JapaneseResortPreset? =
        ALL_PRESETS.firstOrNull { it.resortKey == key }

    fun findByLocation(
        latitude: Double,
        longitude: Double,
        maxRadiusMeters: Double? = null
    ): JapaneseResortPreset? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        var best: JapaneseResortPreset? = null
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

    fun findByNameOrAlias(query: String?): JapaneseResortPreset? {
        val trimmed = query?.trim().orEmpty()
        if (trimmed.length < 2) return null
        val norm = normalize(trimmed)
        ALL_PRESETS.firstOrNull { preset ->
            (norm.isNotEmpty() && (normalize(preset.name) == norm || normalize(preset.shortName) == norm)) ||
                preset.aliases.any { alias ->
                    alias.equals(trimmed, ignoreCase = true) ||
                        (norm.isNotEmpty() && normalize(alias) == norm)
                }
        }?.let { return it }

        if (norm.length < 2) return null
        return ALL_PRESETS.firstOrNull { preset ->
            val pName = normalize(preset.name)
            pName.contains(norm) ||
                norm.contains(normalize(preset.shortName)) ||
                preset.aliases.any { alias ->
                    val na = normalize(alias)
                    na.length >= 2 && (na.any { it.code > 127 } || na.length >= 4) &&
                        (norm.contains(na) || na.contains(norm))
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

    fun isInJapaneseMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        val inHokkaido = latitude in 42.2..44.3 && longitude in 140.0..144.0
        val inHonshuSnowBelt = latitude in 36.2..41.2 && longitude in 137.0..141.5
        if (!inHokkaido && !inHonshuSnowBelt) return false
        return nearestResortDistanceMeters(latitude, longitude) <= 85_000.0
    }

    fun nearestResortDistanceMeters(latitude: Double, longitude: Double): Double {
        if (!latitude.isFinite() || !longitude.isFinite()) return Double.POSITIVE_INFINITY
        return ALL_PRESETS.minOf { preset ->
            GeoMath.haversineDistanceMeters(latitude, longitude, preset.latitude, preset.longitude)
        }
    }

    private fun normalize(raw: String?): String =
        if (raw.isNullOrBlank()) "" else TextNormalizer.normalizeAlphanumeric(raw)
}
