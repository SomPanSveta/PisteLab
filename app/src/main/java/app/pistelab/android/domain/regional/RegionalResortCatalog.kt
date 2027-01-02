package app.pistelab.android.domain.regional

import app.pistelab.android.domain.austria.AustrianAvalancheCatalog
import app.pistelab.android.domain.austria.AustrianResortCatalog
import app.pistelab.android.domain.austria.AustrianSkiResortPreset
import app.pistelab.android.domain.austria.AustrianStationsAndWebcams
import app.pistelab.android.domain.common.TextNormalizer
import app.pistelab.android.domain.croatia.CroatianResortCatalog
import app.pistelab.android.domain.croatia.CroatianResortPreset
import app.pistelab.android.domain.croatia.CroatianStationsAndWebcams
import app.pistelab.android.domain.czechia.CzechResortCatalog
import app.pistelab.android.domain.czechia.CzechSkiResortPreset
import app.pistelab.android.domain.czechia.CzechStationsAndWebcams
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.france.FrenchResortCatalog
import app.pistelab.android.domain.france.FrenchResortPreset
import app.pistelab.android.domain.germany.GermanAvalancheCatalog
import app.pistelab.android.domain.norway.NorwegianResortCatalog
import app.pistelab.android.domain.norway.NorwegianResortPreset
import app.pistelab.android.domain.germany.GermanResortCatalog
import app.pistelab.android.domain.germany.GermanSkiResortPreset
import app.pistelab.android.domain.germany.GermanStationsAndWebcams
import app.pistelab.android.domain.italy.ItalianAvalancheCatalog
import app.pistelab.android.domain.italy.ItalianResortCatalog
import app.pistelab.android.domain.italy.ItalianSkiResortPreset
import app.pistelab.android.domain.italy.ItalianStationsAndWebcams
import app.pistelab.android.domain.japan.JapaneseResortCatalog
import app.pistelab.android.domain.japan.JapaneseResortPreset
import app.pistelab.android.domain.poland.PolishAvalancheCatalog
import app.pistelab.android.domain.poland.PolishResortCatalog
import app.pistelab.android.domain.poland.PolishSkiResortPreset
import app.pistelab.android.domain.poland.PolishStationsAndWebcams
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.slovakia.SlovakSkiResortPreset
import app.pistelab.android.domain.slovenia.SlovenianAvalancheCatalog
import app.pistelab.android.domain.slovenia.SlovenianResortCatalog
import app.pistelab.android.domain.slovenia.SlovenianSkiResortPreset
import app.pistelab.android.domain.slovenia.SlovenianStationsAndWebcams
import app.pistelab.android.domain.spain.SpanishResortCatalog
import app.pistelab.android.domain.spain.SpanishResortPreset
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.sweden.SwedishResortCatalog
import app.pistelab.android.domain.sweden.SwedishResortPreset
import app.pistelab.android.domain.switzerland.SwissAvalancheCatalog
import app.pistelab.android.domain.switzerland.SwissResortCatalog
import app.pistelab.android.domain.switzerland.SwissSkiResortPreset
import app.pistelab.android.domain.switzerland.SwissStationsAndWebcams
import app.pistelab.android.domain.weather.FavoriteResort
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Supported Central European regional live-pack countries.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class ResortCountry(val isoCode: String) {
    SK("SK"),
    CZ("CZ"),
    AT("AT"),
    DE("DE"),
    CH("CH"),
    IT("IT"),
    PL("PL"),
    SI("SI"),
    HR("HR"),
    FR("FR"),
    NO("NO"),
    SE("SE"),
    ES("ES"),
    JP("JP");

    companion object {
        private val BY_ISO_CODE: Map<String, ResortCountry> =
            entries.associateBy { it.isoCode }

        fun fromIsoCode(code: String?): ResortCountry? {
            if (code.isNullOrBlank()) return null
            return BY_ISO_CODE[code.trim().uppercase(Locale.ROOT)]
        }
    }
}

/**
 * Unified regional ski resort preset wrapping a [SlovakSkiResortPreset], [CzechSkiResortPreset],
 * [AustrianSkiResortPreset], or [GermanSkiResortPreset] with common coordinates, SI elevations,
 * aliases, built-in live feed target, and verified live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class RegionalSkiResortPreset(
    val id: String,
    val country: ResortCountry,
    val name: String,
    val shortName: String,
    val mountainRange: String,
    val latitude: Double,
    val longitude: Double,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val matchRadiusMeters: Double,
    val liveFeedTarget: BuiltInLiveFeedTarget?,
    val webcams: List<ResortWebcam>,
    val aliases: List<String> = emptyList(),
    val slovakPreset: SlovakSkiResortPreset? = null,
    val czechPreset: CzechSkiResortPreset? = null,
    val austrianPreset: AustrianSkiResortPreset? = null,
    val germanPreset: GermanSkiResortPreset? = null,
    val swissPreset: SwissSkiResortPreset? = null,
    val italianPreset: ItalianSkiResortPreset? = null,
    val polishPreset: PolishSkiResortPreset? = null,
    val slovenianPreset: SlovenianSkiResortPreset? = null,
    val croatianPreset: CroatianResortPreset? = null,
    val frenchPreset: FrenchResortPreset? = null,
    val norwegianPreset: NorwegianResortPreset? = null,
    val swedishPreset: SwedishResortPreset? = null,
    val spanishPreset: SpanishResortPreset? = null,
    val japanesePreset: JapaneseResortPreset? = null
) {
    private val cachedFavoriteResort: FavoriteResort by lazy(LazyThreadSafetyMode.PUBLICATION) {
        when {
            slovakPreset != null -> slovakPreset.toFavoriteResort()
            czechPreset != null -> czechPreset.toFavoriteResort()
            austrianPreset != null -> austrianPreset.toFavoriteResort()
            germanPreset != null -> germanPreset.toFavoriteResort()
            swissPreset != null -> swissPreset.toFavoriteResort()
            italianPreset != null -> italianPreset.toFavoriteResort()
            polishPreset != null -> polishPreset.toFavoriteResort()
            slovenianPreset != null -> slovenianPreset.toFavoriteResort()
            croatianPreset != null -> croatianPreset.toFavoriteResort()
            frenchPreset != null -> frenchPreset.toFavoriteResort()
            norwegianPreset != null -> norwegianPreset.toFavoriteResort()
            swedishPreset != null -> swedishPreset.toFavoriteResort()
            spanishPreset != null -> spanishPreset.toFavoriteResort()
            japanesePreset != null -> japanesePreset.toFavoriteResort()
            else -> FavoriteResort(
                id = id,
                name = name,
                countryCode = country.isoCode,
                latitude = latitude,
                longitude = longitude,
                summitElevationMeters = summitElevationMeters,
                baseElevationMeters = baseElevationMeters,
                isPinned = false,
                adminRegion = mountainRange
            )
        }
    }

    fun toFavoriteResort(): FavoriteResort = cachedFavoriteResort

    companion object {
        fun fromSlovak(preset: SlovakSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.SK,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = preset.resolvedLiveFeedTarget(),
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovakPreset = preset,
                czechPreset = null,
                austrianPreset = null,
                germanPreset = null
            )

        fun fromCzech(preset: CzechSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.CZ,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = preset.liveFeedTarget,
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovakPreset = null,
                czechPreset = preset,
                austrianPreset = null,
                germanPreset = null
            )

        fun fromAustria(preset: AustrianSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.AT,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = preset.liveFeedTarget,
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovakPreset = null,
                czechPreset = null,
                austrianPreset = preset,
                germanPreset = null
            )

        fun fromGermany(preset: GermanSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.DE,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = preset.liveFeedTarget,
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovakPreset = null,
                czechPreset = null,
                austrianPreset = null,
                germanPreset = preset,
                swissPreset = null
            )

        fun fromSwitzerland(preset: SwissSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.CH,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = preset.liveFeedTarget,
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovakPreset = null,
                czechPreset = null,
                austrianPreset = null,
                germanPreset = null,
                swissPreset = preset
            )

        fun fromItaly(preset: ItalianSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.IT,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = preset.liveFeedTarget,
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovakPreset = null,
                czechPreset = null,
                austrianPreset = null,
                germanPreset = null,
                swissPreset = null,
                italianPreset = preset
            )

        fun fromPoland(preset: PolishSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.PL,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = preset.liveFeedTarget,
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovakPreset = null,
                czechPreset = null,
                austrianPreset = null,
                germanPreset = null,
                swissPreset = null,
                italianPreset = null,
                polishPreset = preset
            )

        fun fromSlovenia(preset: SlovenianSkiResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.SI,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = BuiltInLiveFeedTarget.SlovenianResort(preset.resortKey),
                webcams = preset.webcams,
                aliases = preset.aliases,
                slovenianPreset = preset
            )

        fun fromCroatia(preset: CroatianResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.HR,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = BuiltInLiveFeedTarget.CroatianResort(preset.resortKey),
                webcams = preset.webcams,
                aliases = preset.aliases,
                croatianPreset = preset
            )

        fun fromFrance(preset: FrenchResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.FR,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = BuiltInLiveFeedTarget.FrenchResort(preset.resortKey),
                webcams = preset.webcams,
                aliases = preset.aliases,
                frenchPreset = preset
            )

        fun fromNorway(preset: NorwegianResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.NO,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = BuiltInLiveFeedTarget.NorwegianResort(preset.resortKey),
                webcams = preset.webcams,
                aliases = preset.aliases,
                norwegianPreset = preset
            )

        fun fromSweden(preset: SwedishResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.SE,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = BuiltInLiveFeedTarget.SwedishResort(preset.resortKey),
                webcams = preset.webcams,
                aliases = preset.aliases,
                swedishPreset = preset
            )

        fun fromSpain(preset: SpanishResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.ES,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = BuiltInLiveFeedTarget.SpanishResort(preset.resortKey),
                webcams = preset.webcams,
                aliases = preset.aliases,
                spanishPreset = preset
            )

        fun fromJapan(preset: JapaneseResortPreset): RegionalSkiResortPreset =
            RegionalSkiResortPreset(
                id = preset.id,
                country = ResortCountry.JP,
                name = preset.name,
                shortName = preset.shortName,
                mountainRange = preset.mountainRange,
                latitude = preset.latitude,
                longitude = preset.longitude,
                summitElevationMeters = preset.summitElevationMeters,
                baseElevationMeters = preset.baseElevationMeters,
                matchRadiusMeters = preset.matchRadiusMeters,
                liveFeedTarget = BuiltInLiveFeedTarget.JapaneseResort(preset.resortKey),
                webcams = preset.webcams,
                aliases = preset.aliases,
                japanesePreset = preset
            )
    }
}

/**
 * Unified SK + CZ + AT + DE regional ski resort catalog providing locale-aware country ordering,
 * country filtering, cross-country resort matching (with German `ß -> ss` normalization), and
 * live feed target resolution.
 *
 * Pure Kotlin domain object (zero `android.*` imports).
 */
object RegionalResortCatalog {

    private class IndexedPreset(
        val preset: RegionalSkiResortPreset,
        val normName: String,
        val normShortName: String,
        val normMountainRange: String,
        val normAliases: List<String>,
        val longNormAliases: List<String>,
        val searchableConcat: String
    )

    val SK_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        SlovakResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSlovak)
    }

    val CZ_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        CzechResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromCzech)
    }

    val AT_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        AustrianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromAustria)
    }

    val DE_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        GermanResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromGermany)
    }

    val CH_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        SwissResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSwitzerland)
    }

    val IT_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ItalianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromItaly)
    }

    val PL_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        PolishResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromPoland)
    }

    val SI_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        SlovenianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSlovenia)
    }

    val HR_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        CroatianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromCroatia)
    }

    val FR_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        FrenchResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromFrance)
    }

    val NO_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        NorwegianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromNorway)
    }

    val SE_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        SwedishResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSweden)
    }

    val ES_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        SpanishResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSpain)
    }

    val JP_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        JapaneseResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromJapan)
    }

    val ALL_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        SK_PRESETS + CZ_PRESETS + AT_PRESETS + DE_PRESETS + CH_PRESETS + IT_PRESETS + PL_PRESETS + SI_PRESETS + HR_PRESETS + FR_PRESETS + NO_PRESETS + SE_PRESETS + ES_PRESETS + JP_PRESETS
    }

    val LIVE_FEED_PRESETS: List<RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ALL_PRESETS.filter { it.liveFeedTarget != null }
    }

    private val LIVE_FEED_PRESETS_BY_COUNTRY: Map<ResortCountry, List<RegionalSkiResortPreset>> by lazy(
        LazyThreadSafetyMode.PUBLICATION
    ) {
        ResortCountry.entries.associateWith { country ->
            presetsForCountry(country).filter { it.liveFeedTarget != null }
        }
    }

    private val PRESETS_BY_ID: Map<String, RegionalSkiResortPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ALL_PRESETS.associateBy { it.id }
    }

    private val PRESETS_BY_LIVE_TARGET: Map<BuiltInLiveFeedTarget, RegionalSkiResortPreset> by lazy(
        LazyThreadSafetyMode.PUBLICATION
    ) {
        val map = LinkedHashMap<BuiltInLiveFeedTarget, RegionalSkiResortPreset>(LIVE_FEED_PRESETS.size)
        for (preset in LIVE_FEED_PRESETS) {
            val target = preset.liveFeedTarget ?: continue
            map.putIfAbsent(target, preset)
        }
        map
    }

    private val INDEXED_ALL_PRESETS: List<IndexedPreset> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ALL_PRESETS.map(::buildIndexedPreset)
    }

    private val INDEXED_BY_COUNTRY: Map<ResortCountry, List<IndexedPreset>> by lazy(
        LazyThreadSafetyMode.PUBLICATION
    ) {
        INDEXED_ALL_PRESETS.groupBy { it.preset.country }
    }

    private val EXACT_MATCH_INDEX: Map<String, List<RegionalSkiResortPreset>> by lazy(
        LazyThreadSafetyMode.PUBLICATION
    ) {
        val map = HashMap<String, MutableList<RegionalSkiResortPreset>>(INDEXED_ALL_PRESETS.size * 4)
        for (indexed in INDEXED_ALL_PRESETS) {
            val keys = LinkedHashSet<String>(2 + indexed.normAliases.size)
            if (indexed.normName.isNotEmpty()) keys.add(indexed.normName)
            if (indexed.normShortName.isNotEmpty()) keys.add(indexed.normShortName)
            for (alias in indexed.normAliases) {
                if (alias.isNotEmpty()) keys.add(alias)
            }
            for (key in keys) {
                map.getOrPut(key) { ArrayList(1) }.add(indexed.preset)
            }
        }
        map
    }

    private val orderedPresetsCache =
        ConcurrentHashMap<List<ResortCountry>, List<RegionalSkiResortPreset>>()
    private val orderedLivePresetsCache =
        ConcurrentHashMap<List<ResortCountry>, List<RegionalSkiResortPreset>>()
    private val localePresetOrderIndexCache =
        ConcurrentHashMap<List<ResortCountry>, Map<String, Int>>()

    /**
     * Pre-warms all lazy preset lists, ID/target maps, and normalized search indexes off the main
     * thread so subsequent UI lookups execute in O(1) without string normalization overhead.
     */
    fun prewarm() {
        PRESETS_BY_ID
        PRESETS_BY_LIVE_TARGET
        EXACT_MATCH_INDEX
        INDEXED_BY_COUNTRY
        LIVE_FEED_PRESETS_BY_COUNTRY
    }

    private fun buildIndexedPreset(preset: RegionalSkiResortPreset): IndexedPreset {
        val normName = normalize(preset.name)
        val normShort = normalize(preset.shortName)
        val normRange = normalize(preset.mountainRange)
        val normAliases = preset.aliases.map(::normalize).filter { it.isNotEmpty() }
        val longAliases = normAliases.filter { it.length >= 5 }
        val searchable = buildString(
            normName.length + normShort.length + normRange.length + normAliases.sumOf { it.length + 1 } + 4
        ) {
            append(normName)
            append('\n')
            append(normShort)
            append('\n')
            append(normRange)
            for (alias in normAliases) {
                append('\n')
                append(alias)
            }
        }
        return IndexedPreset(
            preset = preset,
            normName = normName,
            normShortName = normShort,
            normMountainRange = normRange,
            normAliases = normAliases,
            longNormAliases = longAliases,
            searchableConcat = searchable
        )
    }

    fun presetsForCountry(country: ResortCountry?): List<RegionalSkiResortPreset> = when (country) {
        ResortCountry.SK -> SK_PRESETS
        ResortCountry.CZ -> CZ_PRESETS
        ResortCountry.AT -> AT_PRESETS
        ResortCountry.DE -> DE_PRESETS
        ResortCountry.CH -> CH_PRESETS
        ResortCountry.IT -> IT_PRESETS
        ResortCountry.PL -> PL_PRESETS
        ResortCountry.SI -> SI_PRESETS
        ResortCountry.HR -> HR_PRESETS
        ResortCountry.FR -> FR_PRESETS
        ResortCountry.NO -> NO_PRESETS
        ResortCountry.SE -> SE_PRESETS
        ResortCountry.ES -> ES_PRESETS
        ResortCountry.JP -> JP_PRESETS
        null -> ALL_PRESETS
    }

    /**
     * Returns the locale-prioritized country order across all 14 supported countries.
     */
    fun countryOrderForLocale(languageTag: String): List<ResortCountry> {
        val norm = languageTag.trim().replace('_', '-').lowercase(Locale.ROOT)
        return when {
            norm == "ja" || norm.startsWith("ja-") ||
                norm == "zh" || norm.startsWith("zh-") -> listOf(
                ResortCountry.JP,
                ResortCountry.FR,
                ResortCountry.CH,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.DE,
                ResortCountry.ES,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.SI,
                ResortCountry.HR
            )
            norm == "es" || norm.startsWith("es-") -> listOf(
                ResortCountry.ES,
                ResortCountry.FR,
                ResortCountry.IT,
                ResortCountry.CH,
                ResortCountry.AT,
                ResortCountry.DE,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.JP,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.SI,
                ResortCountry.HR
            )
            norm == "sv" || norm.startsWith("sv-") -> listOf(
                ResortCountry.SE,
                ResortCountry.NO,
                ResortCountry.AT,
                ResortCountry.FR,
                ResortCountry.CH,
                ResortCountry.IT,
                ResortCountry.ES,
                ResortCountry.DE,
                ResortCountry.JP,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.SI,
                ResortCountry.HR
            )
            norm == "nb" || norm.startsWith("nb-") ||
                norm == "nn" || norm.startsWith("nn-") ||
                norm == "no" || norm.startsWith("no-") -> listOf(
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.AT,
                ResortCountry.FR,
                ResortCountry.CH,
                ResortCountry.IT,
                ResortCountry.ES,
                ResortCountry.DE,
                ResortCountry.JP,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.SI,
                ResortCountry.HR
            )
            norm == "hr" || norm.startsWith("hr-") -> listOf(
                ResortCountry.HR,
                ResortCountry.SI,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.DE,
                ResortCountry.CH,
                ResortCountry.PL,
                ResortCountry.JP
            )
            norm == "sl" || norm.startsWith("sl-") -> listOf(
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.DE,
                ResortCountry.CH,
                ResortCountry.PL,
                ResortCountry.JP
            )
            norm == "pl" || norm.startsWith("pl-") -> listOf(
                ResortCountry.PL,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.DE,
                ResortCountry.CH,
                ResortCountry.JP
            )
            norm == "de-ch" || norm.startsWith("de-ch-") ||
                norm == "fr-ch" || norm.startsWith("fr-ch-") ||
                norm == "it-ch" || norm.startsWith("it-ch-") -> listOf(
                ResortCountry.CH,
                ResortCountry.FR,
                ResortCountry.IT,
                ResortCountry.AT,
                ResortCountry.DE,
                ResortCountry.ES,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.JP
            )
            norm == "fr" || norm.startsWith("fr-") -> listOf(
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.CH,
                ResortCountry.IT,
                ResortCountry.AT,
                ResortCountry.DE,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.JP
            )
            norm == "it" || norm.startsWith("it-") -> listOf(
                ResortCountry.IT,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.CH,
                ResortCountry.AT,
                ResortCountry.DE,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.JP
            )
            norm == "de-at" || norm.startsWith("de-at-") -> listOf(
                ResortCountry.AT,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.IT,
                ResortCountry.CH,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.DE,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.JP
            )
            norm == "de" || norm.startsWith("de-") -> listOf(
                ResortCountry.DE,
                ResortCountry.AT,
                ResortCountry.CH,
                ResortCountry.IT,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.JP
            )
            norm == "cs" || norm.startsWith("cs-") -> listOf(
                ResortCountry.CZ,
                ResortCountry.SK,
                ResortCountry.PL,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.DE,
                ResortCountry.CH,
                ResortCountry.JP
            )
            else -> listOf(
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.FR,
                ResortCountry.ES,
                ResortCountry.NO,
                ResortCountry.SE,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.DE,
                ResortCountry.CH,
                ResortCountry.JP
            )
        }
    }

    /**
     * Returns presets filtered by [countryFilter] (or all presets when `null`), prioritized by
     * [countryOrderForLocale] and cached per country order so repeated lookups allocate nothing.
     */
    fun orderedPresetsForLocale(
        languageTag: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> {
        if (countryFilter != null) return presetsForCountry(countryFilter)
        val order = countryOrderForLocale(languageTag)
        return orderedPresetsCache.computeIfAbsent(order) { countries ->
            countries.flatMap(::presetsForCountry)
        }
    }

    /**
     * Returns cached 0-based preset ID ordering index for [languageTag].
     */
    fun localePresetOrderIndex(languageTag: String): Map<String, Int> {
        val order = countryOrderForLocale(languageTag)
        return localePresetOrderIndexCache.computeIfAbsent(order) { countries ->
            val ordered = orderedPresetsCache.computeIfAbsent(countries) {
                it.flatMap(::presetsForCountry)
            }
            val indexMap = HashMap<String, Int>(ordered.size * 2)
            for (i in ordered.indices) {
                indexMap[ordered[i].id] = i
            }
            indexMap
        }
    }

    /**
     * Returns built-in live-feed presets prioritized by [countryOrderForLocale] and cached per
     * country order.
     */
    fun orderedLiveFeedPresetsForLocale(
        languageTag: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> {
        if (countryFilter != null) {
            return LIVE_FEED_PRESETS_BY_COUNTRY[countryFilter].orEmpty()
        }
        val order = countryOrderForLocale(languageTag)
        return orderedLivePresetsCache.computeIfAbsent(order) { countries ->
            countries.flatMap { LIVE_FEED_PRESETS_BY_COUNTRY[it].orEmpty() }
        }
    }

    fun findById(id: String?): RegionalSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS_BY_ID[id.trim()]
    }

    fun findByLiveFeedTarget(target: BuiltInLiveFeedTarget): RegionalSkiResortPreset? =
        PRESETS_BY_LIVE_TARGET[target]

    /**
     * Uniform 3-pass matching across ALL regional presets using pre-computed normalized indexes:
     * 1. O(1) exact name / shortName / alias lookup (GPS tie-breaker if multiple match),
     * 2. Whole-phrase containment match against pre-normalized shortName or alias (>= 5 chars),
     * 3. Closest GPS proximity within each preset's [RegionalSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): RegionalSkiResortPreset? {
        val hasCoords = latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()
        val normName = normalize(resortName)

        if (normName.isNotEmpty()) {
            // Pass 1: O(1) exact name, shortName, or alias match across all countries
            val exactMatches = EXACT_MATCH_INDEX[normName]
            if (!exactMatches.isNullOrEmpty()) {
                return pickClosestOrFirst(exactMatches, latitude, longitude, hasCoords)
            }

            // Pass 2: Whole-phrase containment match against pre-normalized tokens
            var containmentMatches: MutableList<RegionalSkiResortPreset>? = null
            for (indexed in INDEXED_ALL_PRESETS) {
                val matched = containsWholePhrase(normName, indexed.normShortName) ||
                    indexed.longNormAliases.any { aliasNorm -> containsWholePhrase(normName, aliasNorm) }
                if (matched) {
                    if (containmentMatches == null) {
                        containmentMatches = ArrayList(2)
                    }
                    containmentMatches.add(indexed.preset)
                }
            }
            if (!containmentMatches.isNullOrEmpty()) {
                return pickClosestOrFirst(containmentMatches, latitude, longitude, hasCoords)
            }
        }

        // Pass 3: GPS proximity within matchRadiusMeters with fast latitude bounding-box pre-filter
        if (hasCoords) {
            val lat = latitude!!
            val lon = longitude!!
            var bestPreset: RegionalSkiResortPreset? = null
            var bestDist = Double.POSITIVE_INFINITY
            for (preset in ALL_PRESETS) {
                if (abs(lat - preset.latitude) * CONSERVATIVE_METERS_PER_LAT_DEG > preset.matchRadiusMeters) {
                    continue
                }
                val dist = GeoMath.haversineDistanceMeters(
                    lat1 = lat,
                    lon1 = lon,
                    lat2 = preset.latitude,
                    lon2 = preset.longitude
                )
                if (dist <= preset.matchRadiusMeters && dist < bestDist) {
                    bestDist = dist
                    bestPreset = preset
                }
            }
            return bestPreset
        }

        return null
    }

    /**
     * Searches presets locally (optionally narrowed by [countryFilter]) against pre-computed
     * normalized search strings without per-preset regex or NFD overhead.
     */
    fun searchPresets(
        query: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        val candidates = if (countryFilter != null) {
            INDEXED_BY_COUNTRY[countryFilter].orEmpty()
        } else {
            INDEXED_ALL_PRESETS
        }
        val matches = ArrayList<RegionalSkiResortPreset>()
        for (indexed in candidates) {
            if (indexed.searchableConcat.contains(norm)) {
                matches.add(indexed.preset)
            }
        }
        return matches
    }

    /**
     * Resolves whether a coordinate (with optional matched [preset] or [countryCodeHint]) belongs
     * to the Slovak, Czech, or Austrian mountain coverage zone. Disambiguates cross-border zones
     * (Beskydy/Malá Fatra SK–CZ, Lipno/Šumava CZ vs Oberösterreich AT, SK vs Niederösterreich AT)
     * using [countryCodeHint] first and then nearest official weather station distance.
     */
    fun resolveMountainCountry(
        preset: RegionalSkiResortPreset? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        countryCodeHint: String? = null
    ): ResortCountry? {
        if (preset != null) return preset.country
        val hintCountry = ResortCountry.fromIsoCode(countryCodeHint)
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return hintCountry
        }

        val candidates = ArrayList<ResortCountry>(8)
        if (SlovakResortCatalog.isInSlovakMountains(latitude, longitude)) {
            candidates.add(ResortCountry.SK)
        }
        if (CzechStationsAndWebcams.isInCzechMountains(latitude, longitude)) {
            candidates.add(ResortCountry.CZ)
        }
        if (AustrianStationsAndWebcams.isInAustrianAlps(latitude, longitude) ||
            AustrianAvalancheCatalog.resolveStateForCoordinate(latitude, longitude) != null
        ) {
            candidates.add(ResortCountry.AT)
        }
        if (GermanStationsAndWebcams.isInGermanMountains(latitude, longitude) ||
            GermanAvalancheCatalog.resolveRegionForCoordinate(latitude, longitude) != null
        ) {
            candidates.add(ResortCountry.DE)
        }
        if (SwissStationsAndWebcams.isInSwissMountains(latitude, longitude) ||
            SwissAvalancheCatalog.isInSwissAvalancheArea(latitude, longitude)
        ) {
            candidates.add(ResortCountry.CH)
        }
        if (ItalianStationsAndWebcams.isInItalianAlps(latitude, longitude) ||
            ItalianAvalancheCatalog.resolveScopeForCoordinate(latitude, longitude) != null
        ) {
            candidates.add(ResortCountry.IT)
        }
        if (PolishStationsAndWebcams.isInPolishMountains(latitude, longitude) ||
            PolishAvalancheCatalog.resolveRegion(latitude, longitude) != null
        ) {
            candidates.add(ResortCountry.PL)
        }
        if (SlovenianStationsAndWebcams.isInSlovenianMountains(latitude, longitude) ||
            SlovenianAvalancheCatalog.resolveRegionOrNull(latitude, longitude) != null
        ) {
            candidates.add(ResortCountry.SI)
        }
        if (CroatianStationsAndWebcams.isInCroatianMountains(latitude, longitude)) {
            candidates.add(ResortCountry.HR)
        }
        if (FrenchResortCatalog.isInFrenchMountains(latitude, longitude)) {
            candidates.add(ResortCountry.FR)
        }
        if (NorwegianResortCatalog.isInNorwegianMountains(latitude, longitude)) {
            candidates.add(ResortCountry.NO)
        }
        if (SwedishResortCatalog.isInSwedishMountains(latitude, longitude)) {
            candidates.add(ResortCountry.SE)
        }
        if (SpanishResortCatalog.isInSpanishMountains(latitude, longitude)) {
            candidates.add(ResortCountry.ES)
        }
        if (JapaneseResortCatalog.isInJapaneseMountains(latitude, longitude)) {
            candidates.add(ResortCountry.JP)
        }

        return when (candidates.size) {
            0 -> null
            1 -> candidates[0]
            else -> {
                if (hintCountry != null && hintCountry in candidates) {
                    return hintCountry
                }
                val matchedPresetCountry = matchPreset(
                    latitude = latitude,
                    longitude = longitude
                )?.country
                if (matchedPresetCountry != null && matchedPresetCountry in candidates) {
                    return matchedPresetCountry
                }
                candidates.minByOrNull { candidate ->
                    nearestOfficialStationDistanceMeters(candidate, latitude, longitude)
                }
            }
        }
    }

    private fun nearestOfficialStationDistanceMeters(
        country: ResortCountry,
        latitude: Double,
        longitude: Double
    ): Double = when (country) {
        ResortCountry.SK -> SlovakResortCatalog.ALL_SHMU_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
        ResortCountry.CZ -> CzechStationsAndWebcams.ALL_CHMU_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
        ResortCountry.AT -> AustrianStationsAndWebcams.ALL_GEOSPHERE_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
        ResortCountry.DE -> GermanStationsAndWebcams.nearestOfficialStationDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
        ResortCountry.CH -> SwissStationsAndWebcams.nearestOfficialStationDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
        ResortCountry.IT -> ItalianStationsAndWebcams.nearestOfficialStationDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
        ResortCountry.PL -> PolishStationsAndWebcams.ALL_STATIONS.minOf { st ->
            GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
        }
        ResortCountry.SI -> SlovenianStationsAndWebcams.nearestOfficialStationDistanceMeters(
            latitude = latitude,
            longitude = longitude
        ) ?: Double.POSITIVE_INFINITY
        ResortCountry.HR -> CroatianStationsAndWebcams.nearestOfficialStationDistanceMeters(
            lat = latitude,
            lon = longitude
        )
        ResortCountry.FR -> FrenchResortCatalog.nearestResortDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
        ResortCountry.NO -> NorwegianResortCatalog.nearestResortDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
        ResortCountry.SE -> SwedishResortCatalog.nearestResortDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
        ResortCountry.ES -> SpanishResortCatalog.nearestResortDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
        ResortCountry.JP -> JapaneseResortCatalog.nearestResortDistanceMeters(
            latitude = latitude,
            longitude = longitude
        )
    }

    private fun pickClosestOrFirst(
        candidates: List<RegionalSkiResortPreset>,
        latitude: Double?,
        longitude: Double?,
        hasCoords: Boolean
    ): RegionalSkiResortPreset {
        if (candidates.size == 1 || !hasCoords) return candidates.first()
        return candidates.minByOrNull { preset ->
            GeoMath.haversineDistanceMeters(latitude!!, longitude!!, preset.latitude, preset.longitude)
        } ?: candidates.first()
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean =
        TextNormalizer.containsWholePhrase(haystack, needle)

    private const val CONSERVATIVE_METERS_PER_LAT_DEG = 110_000.0

    internal fun normalize(raw: String?): String =
        if (raw.isNullOrBlank()) "" else TextNormalizer.normalizeAlphanumeric(raw)
}
