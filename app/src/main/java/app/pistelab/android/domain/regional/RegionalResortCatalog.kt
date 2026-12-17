package app.pistelab.android.domain.regional

import app.pistelab.android.domain.austria.AustrianAvalancheCatalog
import app.pistelab.android.domain.austria.AustrianResortCatalog
import app.pistelab.android.domain.austria.AustrianSkiResortPreset
import app.pistelab.android.domain.austria.AustrianStationsAndWebcams
import app.pistelab.android.domain.croatia.CroatianResortCatalog
import app.pistelab.android.domain.croatia.CroatianResortPreset
import app.pistelab.android.domain.croatia.CroatianStationsAndWebcams
import app.pistelab.android.domain.czechia.CzechResortCatalog
import app.pistelab.android.domain.czechia.CzechSkiResortPreset
import app.pistelab.android.domain.czechia.CzechStationsAndWebcams
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.germany.GermanAvalancheCatalog
import app.pistelab.android.domain.germany.GermanResortCatalog
import app.pistelab.android.domain.germany.GermanSkiResortPreset
import app.pistelab.android.domain.germany.GermanStationsAndWebcams
import app.pistelab.android.domain.italy.ItalianAvalancheCatalog
import app.pistelab.android.domain.italy.ItalianResortCatalog
import app.pistelab.android.domain.italy.ItalianSkiResortPreset
import app.pistelab.android.domain.italy.ItalianStationsAndWebcams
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
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.switzerland.SwissAvalancheCatalog
import app.pistelab.android.domain.switzerland.SwissResortCatalog
import app.pistelab.android.domain.switzerland.SwissSkiResortPreset
import app.pistelab.android.domain.switzerland.SwissStationsAndWebcams
import app.pistelab.android.domain.weather.FavoriteResort
import java.text.Normalizer
import java.util.Locale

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
    HR("HR");

    companion object {
        fun fromIsoCode(code: String?): ResortCountry? {
            val norm = code?.trim()?.uppercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.isoCode == norm }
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
    val croatianPreset: CroatianResortPreset? = null
) {
    fun toFavoriteResort(): FavoriteResort = when {
        slovakPreset != null -> slovakPreset.toFavoriteResort()
        czechPreset != null -> czechPreset.toFavoriteResort()
        austrianPreset != null -> austrianPreset.toFavoriteResort()
        germanPreset != null -> germanPreset.toFavoriteResort()
        swissPreset != null -> swissPreset.toFavoriteResort()
        italianPreset != null -> italianPreset.toFavoriteResort()
        polishPreset != null -> polishPreset.toFavoriteResort()
        slovenianPreset != null -> slovenianPreset.toFavoriteResort()
        croatianPreset != null -> croatianPreset.toFavoriteResort()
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

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    val SK_PRESETS: List<RegionalSkiResortPreset> =
        SlovakResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSlovak)

    val CZ_PRESETS: List<RegionalSkiResortPreset> =
        CzechResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromCzech)

    val AT_PRESETS: List<RegionalSkiResortPreset> =
        AustrianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromAustria)

    val DE_PRESETS: List<RegionalSkiResortPreset> =
        GermanResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromGermany)

    val CH_PRESETS: List<RegionalSkiResortPreset> =
        SwissResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSwitzerland)

    val IT_PRESETS: List<RegionalSkiResortPreset> =
        ItalianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromItaly)

    val PL_PRESETS: List<RegionalSkiResortPreset> =
        PolishResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromPoland)

    val SI_PRESETS: List<RegionalSkiResortPreset> =
        SlovenianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSlovenia)

    val HR_PRESETS: List<RegionalSkiResortPreset> =
        CroatianResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromCroatia)

    val ALL_PRESETS: List<RegionalSkiResortPreset> =
        SK_PRESETS + CZ_PRESETS + AT_PRESETS + DE_PRESETS + CH_PRESETS + IT_PRESETS + PL_PRESETS + SI_PRESETS + HR_PRESETS

    val LIVE_FEED_PRESETS: List<RegionalSkiResortPreset> =
        ALL_PRESETS.filter { it.liveFeedTarget != null }

    private val PRESETS_BY_ID: Map<String, RegionalSkiResortPreset> =
        ALL_PRESETS.associateBy { it.id }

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
        null -> ALL_PRESETS
    }

    /**
     * Returns the locale-prioritized country order:
     * - Swiss (`de-CH`, `fr-CH`, `it-CH`) and French (`fr*`): `[CH, IT, AT, DE, SK, CZ]`
     * - Italian (`it`, `it-IT`, other `it-*` excluding `it-CH`): `[IT, CH, AT, DE, SK, CZ]`
     * - Austrian German (`de-AT`): `[AT, IT, CH, DE, SK, CZ]`
     * - German (`de`, `de-DE`, etc.): `[DE, AT, CH, IT, SK, CZ]`
     * - Czech (`cs*`): `[CZ, SK, AT, IT, DE, CH]`
     * - Slovak (`sk*`) and all other locales: `[SK, CZ, AT, IT, DE, CH]`
     */
    fun countryOrderForLocale(languageTag: String): List<ResortCountry> {
        val norm = languageTag.trim().replace('_', '-').lowercase(Locale.ROOT)
        return when {
            norm == "hr" || norm.startsWith("hr-") -> listOf(
                ResortCountry.HR,
                ResortCountry.SI,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.DE,
                ResortCountry.CH,
                ResortCountry.PL
            )
            norm == "sl" || norm.startsWith("sl-") -> listOf(
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.DE,
                ResortCountry.CH,
                ResortCountry.PL
            )
            norm == "pl" || norm.startsWith("pl-") -> listOf(
                ResortCountry.PL,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.DE,
                ResortCountry.CH
            )
            norm == "de-ch" || norm.startsWith("de-ch-") ||
                norm == "fr-ch" || norm.startsWith("fr-ch-") ||
                norm == "it-ch" || norm.startsWith("it-ch-") ||
                norm == "fr" || norm.startsWith("fr-") -> listOf(
                ResortCountry.CH,
                ResortCountry.IT,
                ResortCountry.AT,
                ResortCountry.DE,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL
            )
            norm == "it" || norm.startsWith("it-") -> listOf(
                ResortCountry.IT,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.CH,
                ResortCountry.AT,
                ResortCountry.DE,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL
            )
            norm == "de-at" || norm.startsWith("de-at-") -> listOf(
                ResortCountry.AT,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.IT,
                ResortCountry.CH,
                ResortCountry.DE,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL
            )
            norm == "de" || norm.startsWith("de-") -> listOf(
                ResortCountry.DE,
                ResortCountry.AT,
                ResortCountry.CH,
                ResortCountry.IT,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL
            )
            norm == "cs" || norm.startsWith("cs-") -> listOf(
                ResortCountry.CZ,
                ResortCountry.SK,
                ResortCountry.PL,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.DE,
                ResortCountry.CH
            )
            else -> listOf(
                ResortCountry.SK,
                ResortCountry.CZ,
                ResortCountry.PL,
                ResortCountry.AT,
                ResortCountry.IT,
                ResortCountry.SI,
                ResortCountry.HR,
                ResortCountry.DE,
                ResortCountry.CH
            )
        }
    }

    /**
     * Returns presets filtered by [countryFilter] (or all SK+CZ+AT when `null`), prioritized by
     * [countryOrderForLocale].
     */
    fun orderedPresetsForLocale(
        languageTag: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> {
        if (countryFilter != null) return presetsForCountry(countryFilter)
        return countryOrderForLocale(languageTag).flatMap(::presetsForCountry)
    }

    /**
     * Returns built-in live-feed presets prioritized by [countryOrderForLocale].
     */
    fun orderedLiveFeedPresetsForLocale(
        languageTag: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> = orderedPresetsForLocale(
        languageTag = languageTag,
        countryFilter = countryFilter
    ).filter { it.liveFeedTarget != null }

    fun findById(id: String?): RegionalSkiResortPreset? {
        if (id.isNullOrBlank()) return null
        return PRESETS_BY_ID[id.trim()]
    }

    fun findByLiveFeedTarget(target: BuiltInLiveFeedTarget): RegionalSkiResortPreset? =
        LIVE_FEED_PRESETS.firstOrNull { it.liveFeedTarget == target }

    /**
     * Uniform 3-pass matching across ALL SK + CZ + AT presets with `ß -> ss` pre-NFD normalization:
     * 1. Exact name / shortName / alias match (GPS tie-breaker if multiple match),
     * 2. Whole-phrase containment match against shortName or alias (>= 5 chars) (GPS tie-breaker),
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
            // Pass 1: Exact name, shortName, or alias match across all countries
            val exactMatches = ALL_PRESETS.filter { preset ->
                normalize(preset.name) == normName ||
                    normalize(preset.shortName) == normName ||
                    preset.aliases.any { normalize(it) == normName }
            }
            if (exactMatches.isNotEmpty()) {
                return pickClosestOrFirst(exactMatches, latitude, longitude, hasCoords)
            }

            // Pass 2: Whole-phrase containment match across all countries
            val containmentMatches = ALL_PRESETS.filter { preset ->
                val shortNorm = normalize(preset.shortName)
                containsWholePhrase(normName, shortNorm) ||
                    preset.aliases.any { alias ->
                        val aliasNorm = normalize(alias)
                        aliasNorm.length >= 5 && containsWholePhrase(normName, aliasNorm)
                    }
            }
            if (containmentMatches.isNotEmpty()) {
                return pickClosestOrFirst(containmentMatches, latitude, longitude, hasCoords)
            }
        }

        // Pass 3: GPS proximity within matchRadiusMeters
        if (hasCoords) {
            return ALL_PRESETS
                .map { preset ->
                    preset to GeoMath.haversineDistanceMeters(
                        lat1 = latitude!!,
                        lon1 = longitude!!,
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
     * Searches SK, CZ, and AT presets locally (optionally narrowed by [countryFilter]).
     */
    fun searchPresets(
        query: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> {
        val norm = normalize(query)
        if (norm.length < 2) return emptyList()
        return presetsForCountry(countryFilter).filter { preset ->
            normalize(preset.name).contains(norm) ||
                normalize(preset.shortName).contains(norm) ||
                normalize(preset.mountainRange).contains(norm) ||
                preset.aliases.any { normalize(it).contains(norm) }
        }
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

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isEmpty() || haystack.length < needle.length) return false
        return " $haystack ".contains(" $needle ")
    }

    internal fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val expanded = raw.trim()
            .replace("ß", "ss")
            .replace("ẞ", "ss")
            .replace("ł", "l")
            .replace("Ł", "l")
        val decomposed = Normalizer.normalize(expanded, Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(ascii.lowercase(Locale.ROOT), " ").trim()
    }
}
