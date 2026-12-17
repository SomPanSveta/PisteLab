package app.pistelab.android.domain.slovenia

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Canonical identifier enum for all 16 verified Slovenian ski resorts backed by the single-request
 * SkiResort.info batch live feed (`livedatalist.json?uids=...`).
 *
 * Designed so `BuiltInLiveFeedTarget` can wrap [SlovenianResortKey] directly.
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class SlovenianResortKey(
    val slug: String,
    val skiresortUid: Int,
    val canonicalName: String,
    val providerName: String = SlovenianLiveFeedParser.PROVIDER_NAME
) {
    KRANJSKA_GORA("kranjska_gora", 272, "Kranjska Gora"),
    KRVAVEC("krvavec", 409, "Krvavec"),
    VOGEL("vogel", 271, "Vogel – Bohinj"),
    ROGLA("rogla", 410, "Rogla"),
    MARIBORSKO_POHORJE("mariborsko_pohorje", 273, "Mariborsko Pohorje – Areh"),
    GOLTE("golte", 407, "Golte"),
    CERKNO("cerkno", 406, "Cerkno"),
    KOPE("kope", 3056, "Kope"),
    KANIN("kanin", 408, "Kanin – Sella Nevea"),
    STARI_VRH("stari_vrh", 4486, "Stari Vrh"),
    SORISKA_PLANINA("soriska_planina", 4434, "Soriška Planina"),
    VELIKA_PLANINA("velika_planina", 4856, "Velika Planina"),
    TRIJE_KRALJI("trije_kralji", 4735, "Trije Kralji"),
    RIBNISKO_POHORJE("ribnisko_pohorje", 4099, "Ribniško Pohorje"),
    STRAZA_BLED("straza_bled", 1935, "Straža Bled"),
    GACE("gace", 4388, "Gače");

    companion object {
        fun fromSlug(slug: String?): SlovenianResortKey? {
            val cleaned = slug?.trim()?.lowercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.slug == cleaned }
        }

        fun fromUid(uid: Int): SlovenianResortKey? =
            entries.firstOrNull { it.skiresortUid == uid }
    }
}

/**
 * Built-in preset for all 16 verified Slovenian ski resorts with coordinates, base/summit
 * elevations (SI meters), SkiResort.info UID, nearest ARSO mountain weather station IDs,
 * official ARSO/EAWS Slovenia avalanche micro-region (when inside a monitored Alpine range),
 * and binary-verified HTTPS JPEG webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class SlovenianSkiResortPreset(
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
    val resortKey: SlovenianResortKey,
    val skiresortUid: Int = resortKey.skiresortUid,
    val arsoStationIds: List<String> = emptyList(),
    val avalancheRegion: SlovenianAvalancheRegion? = null,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "SI",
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
 * Canonical pure-Kotlin registry of all 16 verified Slovenian ski resorts across the Julian Alps,
 * Karawanks, Kamnik-Savinja Alps, Pohorje, Škofja Loka/Cerkno Hills, and Bela Krajina.
 */
object SlovenianResortCatalog {

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    const val SKIRESORT_LIVEDATA_BASE_URL = "https://www.skiresort.info/livedatalist.json"

    val KRANJSKA_GORA = SlovenianSkiResortPreset(
        id = "si_kranjska_gora",
        name = "Kranjska Gora",
        shortName = "Kranjska Gora",
        aliases = listOf(
            "kranjska gora",
            "podkoren",
            "vitranc",
            "kronau",
            "monte cristo",
            "rtc kranjska gora"
        ),
        mountainRange = "Julian Alps / Karawanks",
        latitude = 46.4846,
        longitude = 13.7857,
        summitElevationMeters = 1215,
        baseElevationMeters = 800,
        matchRadiusMeters = 5_500.0,
        resortKey = SlovenianResortKey.KRANJSKA_GORA,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_RATECE.id,
            SlovenianStationsAndWebcams.STATION_KORENSKO_SEDLO.id,
            SlovenianStationsAndWebcams.STATION_VRSIC.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.WESTERN_KARAWANKS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_kranjska_gora")
    )

    val KRVAVEC = SlovenianSkiResortPreset(
        id = "si_krvavec",
        name = "Krvavec",
        shortName = "Krvavec",
        aliases = listOf(
            "krvavec",
            "rtc krvavec",
            "cerklje na gorenjskem",
            "veliki zvoh",
            "krvavec ski"
        ),
        mountainRange = "Kamnik-Savinja Alps",
        latitude = 46.2973,
        longitude = 14.5333,
        summitElevationMeters = 1971,
        baseElevationMeters = 1450,
        matchRadiusMeters = 5_000.0,
        resortKey = SlovenianResortKey.KRVAVEC,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_KRVAVEC.id,
            SlovenianStationsAndWebcams.STATION_JEZERSKO.id,
            SlovenianStationsAndWebcams.STATION_PAVLICEVO_SEDLO.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.KAMNIK_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_krvavec")
    )

    val VOGEL = SlovenianSkiResortPreset(
        id = "si_vogel",
        name = "Vogel – Bohinj",
        shortName = "Vogel",
        aliases = listOf(
            "vogel",
            "vogel bohinj",
            "bohinj",
            "bohinj vogel",
            "wochein",
            "ski center vogel",
            "orlove glave"
        ),
        mountainRange = "Julian Alps / Triglav National Park",
        latitude = 46.2594,
        longitude = 13.8396,
        summitElevationMeters = 1800,
        baseElevationMeters = 569,
        matchRadiusMeters = 5_500.0,
        resortKey = SlovenianResortKey.VOGEL,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_VOGEL.id,
            SlovenianStationsAndWebcams.STATION_BOHINJSKA_CESNJICA.id,
            SlovenianStationsAndWebcams.STATION_RUDNO_POLJE.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.SOUTHERN_JULIAN_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_vogel")
    )

    val ROGLA = SlovenianSkiResortPreset(
        id = "si_rogla",
        name = "Rogla",
        shortName = "Rogla",
        aliases = listOf(
            "rogla",
            "zrece rogla",
            "rogla pohorje",
            "smucisce rogla"
        ),
        mountainRange = "Pohorje",
        latitude = 46.4530,
        longitude = 15.3315,
        summitElevationMeters = 1517,
        baseElevationMeters = 1050,
        matchRadiusMeters = 5_000.0,
        resortKey = SlovenianResortKey.ROGLA,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_ROGLA.id,
            SlovenianStationsAndWebcams.STATION_TRIJE_KRALJI.id
        ),
        avalancheRegion = null,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_rogla")
    )

    val MARIBORSKO_POHORJE = SlovenianSkiResortPreset(
        id = "si_mariborsko_pohorje",
        name = "Mariborsko Pohorje – Areh",
        shortName = "Mariborsko Pohorje",
        aliases = listOf(
            "mariborsko pohorje",
            "mariborsko pohorje areh",
            "pohorje",
            "areh",
            "maribor pohorje",
            "marburg pohorje",
            "bacherngebirge",
            "snezni stadion"
        ),
        mountainRange = "Pohorje",
        latitude = 46.5170,
        longitude = 15.5960,
        summitElevationMeters = 1327,
        baseElevationMeters = 325,
        matchRadiusMeters = 6_000.0,
        resortKey = SlovenianResortKey.MARIBORSKO_POHORJE,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_HOCKO_POHORJE.id,
            SlovenianStationsAndWebcams.STATION_TRIJE_KRALJI.id,
            SlovenianStationsAndWebcams.STATION_ROGLA.id
        ),
        avalancheRegion = null,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_mariborsko_pohorje")
    )

    val GOLTE = SlovenianSkiResortPreset(
        id = "si_golte",
        name = "Golte",
        shortName = "Golte",
        aliases = listOf(
            "golte",
            "mozirje golte",
            "golte ski",
            "medvedjak"
        ),
        mountainRange = "Kamnik-Savinja Alps",
        latitude = 46.3640,
        longitude = 14.9090,
        summitElevationMeters = 1576,
        baseElevationMeters = 1280,
        matchRadiusMeters = 4_500.0,
        resortKey = SlovenianResortKey.GOLTE,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_URSLJA_GORA.id,
            SlovenianStationsAndWebcams.STATION_PAVLICEVO_SEDLO.id,
            SlovenianStationsAndWebcams.STATION_LOGARSKA_DOLINA.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.SAVINJA_ALPS_CARINTHIA,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_golte")
    )

    val CERKNO = SlovenianSkiResortPreset(
        id = "si_cerkno",
        name = "Cerkno",
        shortName = "Cerkno",
        aliases = listOf(
            "cerkno",
            "ski cerkno",
            "smucarski center cerkno",
            "crni vrh cerkno",
            "kirchheim",
            "circhina"
        ),
        mountainRange = "Cerkno Hills / Julian Prealps",
        latitude = 46.1536,
        longitude = 14.0170,
        summitElevationMeters = 1291,
        baseElevationMeters = 935,
        matchRadiusMeters = 4_500.0,
        resortKey = SlovenianResortKey.CERKNO,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_DAVCA.id,
            SlovenianStationsAndWebcams.STATION_BLEGOS.id,
            SlovenianStationsAndWebcams.STATION_ZGORNJA_SORICA.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.SOUTHERN_JULIAN_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_cerkno")
    )

    val KOPE = SlovenianSkiResortPreset(
        id = "si_kope",
        name = "Kope",
        shortName = "Kope",
        aliases = listOf(
            "kope",
            "gtc kope",
            "slovenj gradec kope",
            "pungart",
            "kastivnik"
        ),
        mountainRange = "Pohorje / Carinthia",
        latitude = 46.5015,
        longitude = 15.2070,
        summitElevationMeters = 1542,
        baseElevationMeters = 1010,
        matchRadiusMeters = 4_500.0,
        resortKey = SlovenianResortKey.KOPE,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_URSLJA_GORA.id,
            SlovenianStationsAndWebcams.STATION_ROGLA.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.SAVINJA_ALPS_CARINTHIA,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_kope")
    )

    val KANIN = SlovenianSkiResortPreset(
        id = "si_kanin",
        name = "Kanin – Sella Nevea",
        shortName = "Kanin",
        aliases = listOf(
            "kanin",
            "kanin sella nevea",
            "sella nevea",
            "bovec kanin",
            "bovec",
            "monte canin",
            "canin",
            "flitsch"
        ),
        mountainRange = "Western Julian Alps",
        latitude = 46.3581,
        longitude = 13.4744,
        summitElevationMeters = 2292,
        baseElevationMeters = 1140,
        matchRadiusMeters = 6_000.0,
        resortKey = SlovenianResortKey.KANIN,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_KANIN.id,
            SlovenianStationsAndWebcams.STATION_PREDEL.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.WESTERN_JULIAN_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_kanin")
    )

    val STARI_VRH = SlovenianSkiResortPreset(
        id = "si_stari_vrh",
        name = "Stari Vrh",
        shortName = "Stari Vrh",
        aliases = listOf(
            "stari vrh",
            "stc stari vrh",
            "skofja loka stari vrh",
            "zapreval"
        ),
        mountainRange = "Škofja Loka Hills",
        latitude = 46.1780,
        longitude = 14.1870,
        summitElevationMeters = 1217,
        baseElevationMeters = 580,
        matchRadiusMeters = 4_000.0,
        resortKey = SlovenianResortKey.STARI_VRH,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_BLEGOS.id,
            SlovenianStationsAndWebcams.STATION_DAVCA.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.SOUTHERN_JULIAN_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_stari_vrh")
    )

    val SORISKA_PLANINA = SlovenianSkiResortPreset(
        id = "si_soriska_planina",
        name = "Soriška Planina",
        shortName = "Soriška Planina",
        aliases = listOf(
            "soriska planina",
            "sorica",
            "tc soriska planina",
            "bohinjska bistrica soriska planina",
            "zarz"
        ),
        mountainRange = "Southern Julian Alps",
        latitude = 46.2385,
        longitude = 14.0095,
        summitElevationMeters = 1550,
        baseElevationMeters = 1287,
        matchRadiusMeters = 4_000.0,
        resortKey = SlovenianResortKey.SORISKA_PLANINA,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_ZGORNJA_SORICA.id,
            SlovenianStationsAndWebcams.STATION_RATITOVEC.id,
            SlovenianStationsAndWebcams.STATION_VOGEL.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.SOUTHERN_JULIAN_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_soriska_planina")
    )

    val VELIKA_PLANINA = SlovenianSkiResortPreset(
        id = "si_velika_planina",
        name = "Velika Planina",
        shortName = "Velika Planina",
        aliases = listOf(
            "velika planina",
            "kamnik velika planina",
            "simnovec",
            "gradisce velika planina"
        ),
        mountainRange = "Kamnik-Savinja Alps",
        latitude = 46.2980,
        longitude = 14.6510,
        summitElevationMeters = 1666,
        baseElevationMeters = 1412,
        matchRadiusMeters = 4_000.0,
        resortKey = SlovenianResortKey.VELIKA_PLANINA,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_KRVAVEC.id,
            SlovenianStationsAndWebcams.STATION_PAVLICEVO_SEDLO.id,
            SlovenianStationsAndWebcams.STATION_JEZERSKO.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.KAMNIK_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_velika_planina")
    )

    val TRIJE_KRALJI = SlovenianSkiResortPreset(
        id = "si_trije_kralji",
        name = "Trije Kralji",
        shortName = "Trije Kralji",
        aliases = listOf(
            "trije kralji",
            "trije kralji jakec",
            "jakec",
            "rtc jakec",
            "sveti trije kralji",
            "osankarica"
        ),
        mountainRange = "Pohorje",
        latitude = 46.4400,
        longitude = 15.4567,
        summitElevationMeters = 1344,
        baseElevationMeters = 1181,
        matchRadiusMeters = 3_500.0,
        resortKey = SlovenianResortKey.TRIJE_KRALJI,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_TRIJE_KRALJI.id,
            SlovenianStationsAndWebcams.STATION_ROGLA.id
        ),
        avalancheRegion = null,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_trije_kralji")
    )

    val RIBNISKO_POHORJE = SlovenianSkiResortPreset(
        id = "si_ribnisko_pohorje",
        name = "Ribniško Pohorje",
        shortName = "Ribniško Pohorje",
        aliases = listOf(
            "ribnisko pohorje",
            "ribnica na pohorju",
            "ribniska koca"
        ),
        mountainRange = "Pohorje",
        latitude = 46.5190,
        longitude = 15.2580,
        summitElevationMeters = 921,
        baseElevationMeters = 715,
        matchRadiusMeters = 3_500.0,
        resortKey = SlovenianResortKey.RIBNISKO_POHORJE,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_ROGLA.id,
            SlovenianStationsAndWebcams.STATION_URSLJA_GORA.id
        ),
        avalancheRegion = null,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_ribnisko_pohorje")
    )

    val STRAZA_BLED = SlovenianSkiResortPreset(
        id = "si_straza_bled",
        name = "Straža Bled",
        shortName = "Straža Bled",
        aliases = listOf(
            "straza bled",
            "bled",
            "bled straza",
            "veldes"
        ),
        mountainRange = "Julian Alps / Bled",
        latitude = 46.3610,
        longitude = 14.1040,
        summitElevationMeters = 634,
        baseElevationMeters = 503,
        matchRadiusMeters = 3_000.0,
        resortKey = SlovenianResortKey.STRAZA_BLED,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_RUDNO_POLJE.id,
            SlovenianStationsAndWebcams.STATION_BOHINJSKA_CESNJICA.id
        ),
        avalancheRegion = SlovenianAvalancheRegion.EASTERN_JULIAN_ALPS,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_straza_bled")
    )

    val GACE = SlovenianSkiResortPreset(
        id = "si_gace",
        name = "Gače",
        shortName = "Gače",
        aliases = listOf(
            "gace",
            "sc gace",
            "gace bela krajina",
            "bela krajina",
            "rog gace",
            "semic gace"
        ),
        mountainRange = "Kočevski Rog / Bela Krajina",
        latitude = 45.6670,
        longitude = 15.0950,
        summitElevationMeters = 965,
        baseElevationMeters = 700,
        matchRadiusMeters = 4_500.0,
        resortKey = SlovenianResortKey.GACE,
        arsoStationIds = listOf(
            SlovenianStationsAndWebcams.STATION_LISCA.id
        ),
        avalancheRegion = null,
        webcams = SlovenianStationsAndWebcams.webcamsForResort("si_gace")
    )

    val ALL_PRESETS: List<SlovenianSkiResortPreset> = listOf(
        KRANJSKA_GORA,
        KRVAVEC,
        VOGEL,
        ROGLA,
        MARIBORSKO_POHORJE,
        GOLTE,
        CERKNO,
        KOPE,
        KANIN,
        STARI_VRH,
        SORISKA_PLANINA,
        VELIKA_PLANINA,
        TRIJE_KRALJI,
        RIBNISKO_POHORJE,
        STRAZA_BLED,
        GACE
    )

    val ALL_SKIRESORT_UIDS: List<Int> = ALL_PRESETS.map { it.skiresortUid }

    val BATCH_LIVEDATA_URL: String =
        "$SKIRESORT_LIVEDATA_BASE_URL?uids=${ALL_SKIRESORT_UIDS.joinToString(",")}"

    fun findById(id: String?): SlovenianSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByUid(uid: Int): SlovenianSkiResortPreset? =
        ALL_PRESETS.firstOrNull { it.skiresortUid == uid }

    fun findByKey(key: SlovenianResortKey): SlovenianSkiResortPreset? =
        ALL_PRESETS.firstOrNull { it.resortKey == key }

    fun findNearest(
        latitude: Double,
        longitude: Double,
        maxDistanceMeters: Double? = null
    ): SlovenianSkiResortPreset? {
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

    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): SlovenianSkiResortPreset? {
        matchByName(resortName)?.let { return it }
        if (latitude != null && longitude != null) {
            return findNearest(latitude = latitude, longitude = longitude)
        }
        return null
    }

    internal fun matchByNameExact(resortName: String?): SlovenianSkiResortPreset? {
        val normName = normalize(resortName)
        if (normName.isEmpty()) return null
        return ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == normName ||
                normalize(preset.shortName) == normName ||
                preset.aliases.any { it == normName }
        }
    }

    internal fun matchByNameContainment(resortName: String?): SlovenianSkiResortPreset? {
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

    private fun matchByName(resortName: String?): SlovenianSkiResortPreset? =
        matchByNameExact(resortName) ?: matchByNameContainment(resortName)

    fun searchPresets(query: String): List<SlovenianSkiResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        return ALL_PRESETS.filter { preset ->
            normalize(preset.name).contains(norm) ||
                normalize(preset.mountainRange).contains(norm) ||
                preset.aliases.any { it.contains(norm) }
        }
    }

    fun resolveArsoStations(
        preset: SlovenianSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        limit: Int = 3
    ): List<SlovenianWeatherStation> = SlovenianStationsAndWebcams.resolveStations(
        preferredIds = preset?.arsoStationIds.orEmpty(),
        latitude = latitude ?: preset?.latitude,
        longitude = longitude ?: preset?.longitude,
        limit = limit
    )

    fun resolveAvalancheRegion(
        preset: SlovenianSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): SlovenianAvalancheRegion? {
        if (preset != null) return preset.avalancheRegion
        return SlovenianAvalancheCatalog.resolveRegionOrNull(latitude, longitude)
    }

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
