package app.pistelab.android.domain.croatia

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Canonical identifier enum for all 6 verified active Croatian ski resorts backed by the
 * single-request SkiResort.info batch live feed (`livedatalist.json?uids=...`).
 *
 * Designed so `BuiltInLiveFeedTarget` can wrap [CroatianResortKey] directly.
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class CroatianResortKey(
    val slug: String,
    val skiresortUid: Int,
    val canonicalName: String,
    val providerName: String = CroatianLiveFeedParser.PROVIDER_NAME
) {
    PLATAK("platak", 3946, "Platak"),
    SLJEME_MEDVEDNICA("sljeme_medvednica", 5060, "Sljeme – Medvednica"),
    CELIMBASA_MRKOPALJ("celimbasa_mrkopalj", 11367, "Čelimbaša – Mrkopalj"),
    MUKINJE_PLITVICE("mukinje_plitvice", 3952, "Mukinje – Plitvice"),
    VUCICI_OGULIN("vucici_ogulin", 11365, "Vučići – Ogulin"),
    PETEHOVAC_DELNICE("petehovac_delnice", 2257, "Petehovac – Delnice");

    companion object {
        fun fromSlug(slug: String?): CroatianResortKey? {
            val cleaned = slug?.trim()?.lowercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.slug == cleaned }
        }

        fun fromUid(uid: Int): CroatianResortKey? =
            entries.firstOrNull { it.skiresortUid == uid }
    }
}

/**
 * Built-in preset for all 6 verified active Croatian ski resorts with coordinates, base/summit
 * elevations (SI meters), lift/piste totals, SkiResort.info UID, nearest DHMZ mountain weather
 * station names, and binary-verified HTTPS JPEG webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class CroatianResortPreset(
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
    val resortKey: CroatianResortKey,
    val skiresortUid: Int = resortKey.skiresortUid,
    val dhmzStationNames: List<String> = emptyList(),
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "HR",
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
 * Canonical pure-Kotlin registry of all 6 verified active Croatian ski resorts across Gorski Kotar,
 * Medvednica (Zagreb), Plitvice / Lika, and Ogulin.
 */
object CroatianResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    const val SKIRESORT_LIVEDATA_BASE_URL = "https://www.skiresort.info/livedatalist.json"

    val PLATAK = CroatianResortPreset(
        id = "hr_platak",
        name = "Platak",
        shortName = "Platak",
        aliases = listOf(
            "platak",
            "rsr platak",
            "skijaliste platak",
            "radesevo",
            "platak rijeka",
            "platak ski",
            "smucisce platak"
        ),
        mountainRange = "Gorski Kotar / Kvarner",
        latitude = 45.4250,
        longitude = 14.5647,
        summitElevationMeters = 1363,
        baseElevationMeters = 1100,
        totalLifts = 7,
        totalPistesKm = 6.5,
        matchRadiusMeters = 5_000.0,
        resortKey = CroatianResortKey.PLATAK,
        dhmzStationNames = listOf(
            CroatianStationsAndWebcams.STATION_CRNI_LUG_RISNJAK.dhmzName,
            CroatianStationsAndWebcams.STATION_PARG_CABAR.dhmzName,
            CroatianStationsAndWebcams.STATION_RIJEKA.dhmzName
        ),
        webcams = CroatianStationsAndWebcams.webcamsForResort("hr_platak")
    )

    val SLJEME_MEDVEDNICA = CroatianResortPreset(
        id = "hr_sljeme_medvednica",
        name = "Sljeme – Medvednica",
        shortName = "Sljeme",
        aliases = listOf(
            "sljeme",
            "medvednica",
            "sljeme medvednica",
            "zagreb sljeme",
            "zagreb ski",
            "agramer gebirge",
            "crveni spust",
            "skijaliste sljeme",
            "smucisce sljeme"
        ),
        mountainRange = "Medvednica / Zagreb",
        latitude = 45.8993,
        longitude = 15.9474,
        summitElevationMeters = 1030,
        baseElevationMeters = 730,
        totalLifts = 4,
        totalPistesKm = 4.0,
        matchRadiusMeters = 5_000.0,
        resortKey = CroatianResortKey.SLJEME_MEDVEDNICA,
        dhmzStationNames = listOf(
            CroatianStationsAndWebcams.STATION_RC_PUNTIJARKA.dhmzName,
            CroatianStationsAndWebcams.STATION_ZAGREB_MAKSIMIR.dhmzName
        ),
        webcams = CroatianStationsAndWebcams.webcamsForResort("hr_sljeme_medvednica")
    )

    val CELIMBASA_MRKOPALJ = CroatianResortPreset(
        id = "hr_celimbasa_mrkopalj",
        name = "Čelimbaša – Mrkopalj",
        shortName = "Čelimbaša",
        aliases = listOf(
            "celimbasa",
            "mrkopalj",
            "celimbasa mrkopalj",
            "skijaliste celimbasa",
            "gorski kotar mrkopalj",
            "smucisce celimbasa"
        ),
        mountainRange = "Gorski Kotar",
        latitude = 45.3032,
        longitude = 14.8602,
        summitElevationMeters = 1075,
        baseElevationMeters = 840,
        totalLifts = 1,
        totalPistesKm = 2.8,
        matchRadiusMeters = 4_500.0,
        resortKey = CroatianResortKey.CELIMBASA_MRKOPALJ,
        dhmzStationNames = listOf(
            CroatianStationsAndWebcams.STATION_CRNI_LUG_RISNJAK.dhmzName,
            CroatianStationsAndWebcams.STATION_OGULIN.dhmzName,
            CroatianStationsAndWebcams.STATION_PARG_CABAR.dhmzName
        ),
        webcams = CroatianStationsAndWebcams.webcamsForResort("hr_celimbasa_mrkopalj")
    )

    val MUKINJE_PLITVICE = CroatianResortPreset(
        id = "hr_mukinje_plitvice",
        name = "Mukinje – Plitvice",
        shortName = "Mukinje",
        aliases = listOf(
            "mukinje",
            "plitvice",
            "mukinje plitvice",
            "plitvicka jezera",
            "plitvice lakes ski",
            "plitwitzer seen",
            "skijaliste mukinje"
        ),
        mountainRange = "Plitvice Lakes / Lika",
        latitude = 44.8739,
        longitude = 15.6249,
        summitElevationMeters = 693,
        baseElevationMeters = 640,
        totalLifts = 1,
        totalPistesKm = 1.5,
        matchRadiusMeters = 4_000.0,
        resortKey = CroatianResortKey.MUKINJE_PLITVICE,
        dhmzStationNames = listOf(
            CroatianStationsAndWebcams.STATION_NP_PLITVICKA_JEZERA.dhmzName,
            CroatianStationsAndWebcams.STATION_PLASKI.dhmzName,
            CroatianStationsAndWebcams.STATION_OTOCAC.dhmzName
        ),
        webcams = CroatianStationsAndWebcams.webcamsForResort("hr_mukinje_plitvice")
    )

    val VUCICI_OGULIN = CroatianResortPreset(
        id = "hr_vucici_ogulin",
        name = "Vučići – Ogulin",
        shortName = "Vučići",
        aliases = listOf(
            "vucici",
            "ogulin",
            "vucici ogulin",
            "ski klub ogulin",
            "skijaliste vucici",
            "klek ogulin"
        ),
        mountainRange = "Ogulin / Velika Kapela",
        latitude = 45.2535,
        longitude = 15.2188,
        summitElevationMeters = 400,
        baseElevationMeters = 326,
        totalLifts = 3,
        totalPistesKm = 0.6,
        matchRadiusMeters = 3_500.0,
        resortKey = CroatianResortKey.VUCICI_OGULIN,
        dhmzStationNames = listOf(
            CroatianStationsAndWebcams.STATION_OGULIN.dhmzName,
            CroatianStationsAndWebcams.STATION_BOSILJEVO.dhmzName,
            CroatianStationsAndWebcams.STATION_PLASKI.dhmzName
        ),
        webcams = CroatianStationsAndWebcams.webcamsForResort("hr_vucici_ogulin")
    )

    val PETEHOVAC_DELNICE = CroatianResortPreset(
        id = "hr_petehovac_delnice",
        name = "Petehovac – Delnice",
        shortName = "Petehovac",
        aliases = listOf(
            "petehovac",
            "delnice",
            "petehovac delnice",
            "planinski centar petehovac",
            "skijaliste petehovac"
        ),
        mountainRange = "Gorski Kotar",
        latitude = 45.3743,
        longitude = 14.8232,
        summitElevationMeters = 1015,
        baseElevationMeters = 968,
        totalLifts = 1,
        totalPistesKm = 0.4,
        matchRadiusMeters = 3_500.0,
        resortKey = CroatianResortKey.PETEHOVAC_DELNICE,
        dhmzStationNames = listOf(
            CroatianStationsAndWebcams.STATION_CRNI_LUG_RISNJAK.dhmzName,
            CroatianStationsAndWebcams.STATION_PARG_CABAR.dhmzName,
            CroatianStationsAndWebcams.STATION_OGULIN.dhmzName
        ),
        webcams = CroatianStationsAndWebcams.webcamsForResort("hr_petehovac_delnice")
    )

    val ALL_PRESETS: List<CroatianResortPreset> = listOf(
        PLATAK,
        SLJEME_MEDVEDNICA,
        CELIMBASA_MRKOPALJ,
        MUKINJE_PLITVICE,
        VUCICI_OGULIN,
        PETEHOVAC_DELNICE
    )

    val ALL_SKIRESORT_UIDS: List<Int> = ALL_PRESETS.map { it.skiresortUid }

    val BATCH_LIVEDATA_URL: String =
        "$SKIRESORT_LIVEDATA_BASE_URL?uids=${ALL_SKIRESORT_UIDS.joinToString(",")}"

    fun findById(id: String?): CroatianResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByUid(uid: Int): CroatianResortPreset? =
        ALL_PRESETS.firstOrNull { it.skiresortUid == uid }

    fun findByKey(key: CroatianResortKey): CroatianResortPreset? =
        ALL_PRESETS.firstOrNull { it.resortKey == key }

    fun findByLocation(
        latitude: Double,
        longitude: Double,
        maxDistanceMeters: Double? = null
    ): CroatianResortPreset? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        return ALL_PRESETS
            .map { preset ->
                preset to GeoMath.haversineDistanceMeters(
                    lat1 = latitude,
                    lon1 = longitude,
                    lat2 = preset.latitude,
                    lon2 = preset.longitude
                )
            }
            .filter { (preset, dist) ->
                val limit = maxDistanceMeters ?: preset.matchRadiusMeters
                dist <= limit
            }
            .minByOrNull { it.second }
            ?.first
    }

    fun findNearest(
        latitude: Double,
        longitude: Double,
        maxDistanceMeters: Double? = null
    ): CroatianResortPreset? = findByLocation(latitude, longitude, maxDistanceMeters)

    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): CroatianResortPreset? {
        matchByName(resortName)?.let { return it }
        if (latitude != null && longitude != null) {
            return findByLocation(latitude = latitude, longitude = longitude)
        }
        return null
    }

    internal fun matchByNameExact(resortName: String?): CroatianResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { it == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): CroatianResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            val pNorm = normalize(preset.shortName)
            containsWholePhrase(normName, pNorm) ||
                preset.aliases.any { alias ->
                    alias.length >= 4 && containsWholePhrase(normName, alias)
                }
        }
    }

    private fun matchByName(resortName: String?): CroatianResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    fun search(query: String): List<CroatianResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        return ALL_PRESETS.filter { preset ->
            normalize(preset.name).contains(norm) ||
                normalize(preset.mountainRange).contains(norm) ||
                preset.aliases.any { it.contains(norm) }
        }
    }

    fun searchPresets(query: String): List<CroatianResortPreset> = search(query)

    fun resolveDhmzStations(
        preset: CroatianResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        limit: Int = 4
    ): List<CroatianWeatherStation> = CroatianStationsAndWebcams.resolveStations(
        preferredDhmzNames = preset?.dhmzStationNames.orEmpty(),
        latitude = latitude ?: preset?.latitude,
        longitude = longitude ?: preset?.longitude,
        limit = limit
    )

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isEmpty() || haystack.length < needle.length) return false
        return " $haystack ".contains(" $needle ")
    }

    internal fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
            .replace('đ', 'd')
            .replace('Đ', 'd')
        return NON_ALNUM_REGEX.replace(ascii.lowercase(Locale.ROOT), " ").trim()
    }
}
