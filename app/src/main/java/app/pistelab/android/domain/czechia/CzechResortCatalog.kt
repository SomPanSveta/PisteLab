package app.pistelab.android.domain.czechia

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.status.CzechHtmlResortKey
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Built-in preset for top Czech ski resorts with verified coordinates, summit/base elevations
 * (SI meters), optional built-in live feed target (TMR / SkiResort Data Hub v2 / Czech HTML),
 * official ČHMÚ Open Data station WSIs, HS ČR EAWS avalanche region (when in an avalanche range),
 * and verified live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class CzechSkiResortPreset(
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
    val liveFeedTarget: BuiltInLiveFeedTarget? = null,
    val chmuStationWsis: List<String> = emptyList(),
    val avalancheRegion: CzechAvalancheRegion? = null,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "CZ",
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
 * Canonical pure-Kotlin registry of 12 major Czech ski resorts wired to official ČHMÚ Open Data
 * mountain weather stations, HS ČR EAWS avalanche regions (`CZ-04`, `CZ-06`, `CZ-07`),
 * built-in live lift/slope feeds, and Variant B live webcams.
 */
object CzechResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    val SPINDLERUV_MLYN = CzechSkiResortPreset(
        id = "cz_spindleruv_mlyn",
        name = "Špindlerův Mlýn",
        shortName = "Špindlerův Mlýn",
        aliases = listOf(
            "spindleruv mlyn",
            "spindl",
            "skiareal spindleruv mlyn",
            "svaty petr",
            "medvedin",
            "hromovka",
            "horni misecky",
            "labska"
        ),
        mountainRange = "Krkonoše",
        latitude = 50.7259,
        longitude = 15.6094,
        summitElevationMeters = 1235,
        baseElevationMeters = 702,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.SPINDLERUV_MLYN,
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_LABSKA_BOUDA.stationWsi,
            CzechStationsAndWebcams.STATION_LUCNI_BOUDA.stationWsi,
            CzechStationsAndWebcams.STATION_SNEZKA.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_04,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_spindleruv_mlyn"].orEmpty()
    )

    val CERNA_HORA = CzechSkiResortPreset(
        id = "cz_cerna_hora",
        name = "Černá hora – Janské Lázně",
        shortName = "Černá hora",
        aliases = listOf(
            "cerna hora",
            "janske lazne",
            "cerna hora janske lazne",
            "skiresort cerna hora",
            "skiresort cerna hora pec",
            "cernohorsky express",
            "hofmanky"
        ),
        mountainRange = "Krkonoše",
        latitude = 50.6365,
        longitude = 15.7740,
        summitElevationMeters = 1260,
        baseElevationMeters = 625,
        matchRadiusMeters = 3_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SkiResortDataHub.CERNA_HORA,
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_CERNA_HORA.stationWsi,
            CzechStationsAndWebcams.STATION_PEC_POD_SNEZKOU.stationWsi,
            CzechStationsAndWebcams.STATION_SNEZKA.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_04,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_cerna_hora"].orEmpty()
    )

    val PEC_POD_SNEZKOU = CzechSkiResortPreset(
        id = "cz_pec_pod_snezkou",
        name = "Pec pod Sněžkou",
        shortName = "Pec pod Sněžkou",
        aliases = listOf(
            "pec pod snezkou",
            "pec",
            "skiresort pec",
            "javor",
            "hnedy vrch",
            "zahradky pec",
            "bramberg"
        ),
        mountainRange = "Krkonoše",
        latitude = 50.6925,
        longitude = 15.7310,
        summitElevationMeters = 1215,
        baseElevationMeters = 830,
        matchRadiusMeters = 2_800.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SkiResortDataHub.PEC_POD_SNEZKOU,
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_PEC_POD_SNEZKOU.stationWsi,
            CzechStationsAndWebcams.STATION_LUCNI_BOUDA.stationWsi,
            CzechStationsAndWebcams.STATION_SNEZKA.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_04,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_pec_pod_snezkou"].orEmpty()
    )

    val VELKA_UPA = CzechSkiResortPreset(
        id = "cz_velka_upa",
        name = "Velká Úpa",
        shortName = "Velká Úpa",
        aliases = listOf(
            "velka upa",
            "portasky",
            "velka upa portasky",
            "skiresort velka upa"
        ),
        mountainRange = "Krkonoše",
        latitude = 50.6880,
        longitude = 15.7745,
        summitElevationMeters = 1060,
        baseElevationMeters = 710,
        matchRadiusMeters = 2_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SkiResortDataHub.VELKA_UPA,
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_PEC_POD_SNEZKOU.stationWsi,
            CzechStationsAndWebcams.STATION_CERNA_HORA.stationWsi,
            CzechStationsAndWebcams.STATION_SNEZKA.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_04,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_velka_upa"].orEmpty()
    )

    val CERNY_DUL = CzechSkiResortPreset(
        id = "cz_cerny_dul",
        name = "Černý Důl",
        shortName = "Černý Důl",
        aliases = listOf(
            "cerny dul",
            "skiresort cerny dul",
            "saxner",
            "veronika cerny dul"
        ),
        mountainRange = "Krkonoše",
        latitude = 50.6400,
        longitude = 15.7065,
        summitElevationMeters = 865,
        baseElevationMeters = 620,
        matchRadiusMeters = 3_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.SkiResortDataHub.CERNY_DUL,
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_CERNA_HORA.stationWsi,
            CzechStationsAndWebcams.STATION_PEC_POD_SNEZKOU.stationWsi,
            CzechStationsAndWebcams.STATION_LUCNI_BOUDA.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_04,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_cerny_dul"].orEmpty()
    )

    val JESTED = CzechSkiResortPreset(
        id = "cz_jested",
        name = "Ski Ještěd",
        shortName = "Ještěd",
        aliases = listOf(
            "jested",
            "ski jested",
            "skiareal jested",
            "skalka jested",
            "liberec jested"
        ),
        mountainRange = "Ještědský hřbet",
        latitude = 50.7327,
        longitude = 14.9960,
        summitElevationMeters = 1000,
        baseElevationMeters = 540,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.TmrSite.JESTED,
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_LIBEREC.stationWsi,
            CzechStationsAndWebcams.STATION_BEDRICHOV.stationWsi,
            CzechStationsAndWebcams.STATION_DESNA_SOUS.stationWsi
        ),
        avalancheRegion = null,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_jested"].orEmpty()
    )

    val KLINOVEC = CzechSkiResortPreset(
        id = "cz_klinovec",
        name = "Klínovec",
        shortName = "Klínovec",
        aliases = listOf(
            "klinovec",
            "skiareal klinovec",
            "interskiregion fichtelberg klinovec",
            "nekled",
            "jachyma",
            "loucna pod klinovcem",
            "bozi dar klinovec"
        ),
        mountainRange = "Krušné hory",
        latitude = 50.3964,
        longitude = 12.9678,
        summitElevationMeters = 1244,
        baseElevationMeters = 750,
        matchRadiusMeters = 6_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.KLINOVEC),
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_KLINOVEC.stationWsi,
            CzechStationsAndWebcams.STATION_MEDENEC.stationWsi
        ),
        avalancheRegion = null,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_klinovec"].orEmpty()
    )

    val DOLNI_MORAVA = CzechSkiResortPreset(
        id = "cz_dolni_morava",
        name = "Dolní Morava",
        shortName = "Dolní Morava",
        aliases = listOf(
            "dolni morava",
            "resort dolni morava",
            "skiareal dolni morava",
            "slamenka",
            "sneznik dolni morava",
            "u slona"
        ),
        mountainRange = "Králický Sněžník",
        latitude = 50.1489,
        longitude = 16.8172,
        summitElevationMeters = 1232,
        baseElevationMeters = 740,
        matchRadiusMeters = 5_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.DOLNI_MORAVA),
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_DOLNI_MORAVA_SLAMENKA.stationWsi,
            CzechStationsAndWebcams.STATION_PRADED.stationWsi,
            CzechStationsAndWebcams.STATION_SERAK.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_06,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_dolni_morava"].orEmpty()
    )

    val LIPNO = CzechSkiResortPreset(
        id = "cz_lipno",
        name = "Skiareál Lipno",
        shortName = "Lipno",
        aliases = listOf(
            "lipno",
            "skiareal lipno",
            "lipno nad vltavou",
            "kramolin"
        ),
        mountainRange = "Šumava",
        latitude = 48.6431,
        longitude = 14.2194,
        summitElevationMeters = 900,
        baseElevationMeters = 710,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.LIPNO),
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_VOLARY.stationWsi,
            CzechStationsAndWebcams.STATION_CHURANOV.stationWsi,
            CzechStationsAndWebcams.STATION_HORSKA_KVILDA.stationWsi
        ),
        avalancheRegion = null,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_lipno"].orEmpty()
    )

    val TANVALDSKY_SPICAK = CzechSkiResortPreset(
        id = "cz_tanvaldsky_spicak",
        name = "Tanvaldský Špičák",
        shortName = "Tanvaldský Špičák",
        aliases = listOf(
            "tanvaldsky spicak",
            "spicak",
            "skiarena jizerky",
            "albrechtice v jizerskych horach",
            "jiretina pod bukovou"
        ),
        mountainRange = "Jizerské hory",
        latitude = 50.7519,
        longitude = 15.2800,
        summitElevationMeters = 812,
        baseElevationMeters = 542,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.TANVALDSKY_SPICAK),
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_DESNA_SOUS.stationWsi,
            CzechStationsAndWebcams.STATION_BEDRICHOV.stationWsi,
            CzechStationsAndWebcams.STATION_KORENOV_JIZERKA.stationWsi
        ),
        avalancheRegion = null,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_tanvaldsky_spicak"].orEmpty()
    )

    val KOUTY = CzechSkiResortPreset(
        id = "cz_kouty",
        name = "Kouty nad Desnou",
        shortName = "Kouty",
        aliases = listOf(
            "kouty",
            "kouty nad desnou",
            "areal kouty",
            "skiareal kouty",
            "medvedi hora",
            "loucna nad desnou"
        ),
        mountainRange = "Jeseníky",
        latitude = 50.0972,
        longitude = 17.1208,
        summitElevationMeters = 1100,
        baseElevationMeters = 580,
        matchRadiusMeters = 5_000.0,
        liveFeedTarget = null,
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_CERVENOHORSKE_SEDLO.stationWsi,
            CzechStationsAndWebcams.STATION_SERAK.stationWsi,
            CzechStationsAndWebcams.STATION_PRADED.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_06,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_kouty"].orEmpty()
    )

    val BILA = CzechSkiResortPreset(
        id = "cz_bila",
        name = "Ski Bílá",
        shortName = "Bílá",
        aliases = listOf(
            "bila",
            "ski bila",
            "skiareal bila",
            "bila v beskydech",
            "zbojnicka bila"
        ),
        mountainRange = "Beskydy",
        latitude = 49.4422,
        longitude = 18.4525,
        summitElevationMeters = 774,
        baseElevationMeters = 518,
        matchRadiusMeters = 4_500.0,
        liveFeedTarget = BuiltInLiveFeedTarget.CzechHtmlResort(CzechHtmlResortKey.BILA),
        chmuStationWsis = listOf(
            CzechStationsAndWebcams.STATION_BILA_SALAJKA.stationWsi,
            CzechStationsAndWebcams.STATION_BILY_KRIZ.stationWsi,
            CzechStationsAndWebcams.STATION_LYSA_HORA.stationWsi
        ),
        avalancheRegion = CzechAvalancheRegion.CZ_07,
        webcams = CzechStationsAndWebcams.WEBCAMS_BY_RESORT_ID["cz_bila"].orEmpty()
    )

    val ALL_PRESETS: List<CzechSkiResortPreset> = listOf(
        SPINDLERUV_MLYN,
        CERNA_HORA,
        PEC_POD_SNEZKOU,
        VELKA_UPA,
        CERNY_DUL,
        JESTED,
        KLINOVEC,
        DOLNI_MORAVA,
        LIPNO,
        TANVALDSKY_SPICAK,
        KOUTY,
        BILA
    )

    val LIVE_FEED_PRESETS: List<CzechSkiResortPreset> = ALL_PRESETS.filter { it.liveFeedTarget != null }

    fun findById(id: String?): CzechSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    /**
     * Resolves a Czech ski resort preset by explicit resort name/alias first, then by GPS proximity
     * within each resort's [CzechSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): CzechSkiResortPreset? {
        matchByName(resortName)?.let { return it }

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

    internal fun matchByNameExact(resortName: String?): CzechSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { it == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): CzechSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            val pNorm = normalize(preset.shortName)
            containsWholePhrase(normName, pNorm) ||
                preset.aliases.any { alias ->
                    alias.length >= 5 && containsWholePhrase(normName, alias)
                }
        }
    }

    private fun matchByName(resortName: String?): CzechSkiResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    /**
     * Matches built-in Czech presets for instant local search results in Snow Forecast.
     */
    fun searchPresets(query: String): List<CzechSkiResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        return ALL_PRESETS.filter { preset ->
            normalize(preset.name).contains(norm) ||
                normalize(preset.mountainRange).contains(norm) ||
                preset.aliases.any { it.contains(norm) }
        }
    }

    fun resolveChmuStations(
        preset: CzechSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        maxCount: Int = 3
    ): List<ChmuStationSpec> = CzechStationsAndWebcams.resolveChmuStations(
        preferredWsis = preset?.chmuStationWsis.orEmpty(),
        latitude = latitude ?: preset?.latitude,
        longitude = longitude ?: preset?.longitude,
        maxCount = maxCount
    )

    fun resolveAvalancheRegion(
        preset: CzechSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): CzechAvalancheRegion? {
        if (preset != null) return preset.avalancheRegion
        return CzechAvalancheRegion.resolveForCoordinate(latitude, longitude)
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
