package app.pistelab.android.domain.regional

import app.pistelab.android.domain.czechia.CzechResortCatalog
import app.pistelab.android.domain.czechia.CzechSkiResortPreset
import app.pistelab.android.domain.czechia.CzechStationsAndWebcams
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.slovakia.SlovakSkiResortPreset
import app.pistelab.android.domain.status.BuiltInLiveFeedTarget
import app.pistelab.android.domain.weather.FavoriteResort
import java.util.Locale

/**
 * Supported Central European regional live-pack countries.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class ResortCountry(val isoCode: String) {
    SK("SK"),
    CZ("CZ");

    companion object {
        fun fromIsoCode(code: String?): ResortCountry? {
            val norm = code?.trim()?.uppercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.isoCode == norm }
        }
    }
}

/**
 * Unified regional ski resort preset wrapping either a [SlovakSkiResortPreset] or a
 * [CzechSkiResortPreset] with common coordinates, SI elevations, built-in live feed target,
 * and verified live webcams.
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
    val slovakPreset: SlovakSkiResortPreset? = null,
    val czechPreset: CzechSkiResortPreset? = null
) {
    fun toFavoriteResort(): FavoriteResort = when {
        slovakPreset != null -> slovakPreset.toFavoriteResort()
        czechPreset != null -> czechPreset.toFavoriteResort()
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
                liveFeedTarget = preset.tmrResortKey?.let(BuiltInLiveFeedTarget.TmrSite::fromSlovakKey),
                webcams = preset.webcams,
                slovakPreset = preset,
                czechPreset = null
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
                slovakPreset = null,
                czechPreset = preset
            )
    }
}

/**
 * Unified SK + CZ regional ski resort catalog providing locale-aware ordering, country filtering,
 * cross-country resort matching, and live feed target resolution.
 *
 * Pure Kotlin domain object (zero `android.*` imports).
 */
object RegionalResortCatalog {

    val SK_PRESETS: List<RegionalSkiResortPreset> =
        SlovakResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromSlovak)

    val CZ_PRESETS: List<RegionalSkiResortPreset> =
        CzechResortCatalog.ALL_PRESETS.map(RegionalSkiResortPreset::fromCzech)

    val ALL_PRESETS: List<RegionalSkiResortPreset> = SK_PRESETS + CZ_PRESETS

    val LIVE_FEED_PRESETS: List<RegionalSkiResortPreset> =
        ALL_PRESETS.filter { it.liveFeedTarget != null }

    private val PRESETS_BY_ID: Map<String, RegionalSkiResortPreset> =
        ALL_PRESETS.associateBy { it.id }

    fun presetsForCountry(country: ResortCountry?): List<RegionalSkiResortPreset> = when (country) {
        ResortCountry.SK -> SK_PRESETS
        ResortCountry.CZ -> CZ_PRESETS
        null -> ALL_PRESETS
    }

    /**
     * Returns presets filtered by [countryFilter] (or all SK+CZ when `null`), prioritized by
     * [languageTag]: Czech (`cs`) places Czech resorts first, while all other locales place
     * Slovak resorts first.
     */
    fun orderedPresetsForLocale(
        languageTag: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> {
        if (countryFilter != null) return presetsForCountry(countryFilter)
        return if (isCzechLocale(languageTag)) {
            CZ_PRESETS + SK_PRESETS
        } else {
            SK_PRESETS + CZ_PRESETS
        }
    }

    /**
     * Returns built-in live-feed presets prioritized by [languageTag] (`cs` -> CZ first;
     * otherwise SK first).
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
     * Resolves a regional SK or CZ preset by explicit resort name/alias first (preferring exact
     * match over containment across both countries), then by closest GPS proximity within each
     * preset's [RegionalSkiResortPreset.matchRadiusMeters].
     */
    fun matchPreset(
        resortName: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ): RegionalSkiResortPreset? {
        val trimmedName = resortName?.trim().orEmpty()
        if (trimmedName.isNotEmpty()) {
            // 1. Check exact matches in both catalogs first so exact alias in CZ isn't shadowed by SK containment
            CzechResortCatalog.matchByNameExact(trimmedName)?.let { return findById(it.id) }
            SlovakResortCatalog.matchPreset(resortName = trimmedName)?.let { sk ->
                // Verify whether SK matched via exact or containment; if exact, return immediately
                val normTarget = SlovakResortCatalog.normalize(trimmedName)
                val isExactSk = SlovakResortCatalog.normalize(sk.name) == normTarget ||
                    SlovakResortCatalog.normalize(sk.shortName) == normTarget ||
                    sk.aliases.any { it == normTarget }
                if (isExactSk) return findById(sk.id)
                // Otherwise check if CZ has a containment match; if coords disambiguate, prefer closer
                val czContain = CzechResortCatalog.matchByNameContainment(trimmedName)
                if (czContain == null) return findById(sk.id)
                if (latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite()) {
                    val distSk = GeoMath.haversineDistanceMeters(latitude, longitude, sk.latitude, sk.longitude)
                    val distCz = GeoMath.haversineDistanceMeters(latitude, longitude, czContain.latitude, czContain.longitude)
                    return findById(if (distCz < distSk) czContain.id else sk.id)
                }
                return findById(sk.id)
            }
            CzechResortCatalog.matchByNameContainment(trimmedName)?.let { return findById(it.id) }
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
     * Searches SK and CZ presets locally (optionally narrowed by [countryFilter]).
     */
    fun searchPresets(
        query: String,
        countryFilter: ResortCountry? = null
    ): List<RegionalSkiResortPreset> = when (countryFilter) {
        ResortCountry.SK -> SlovakResortCatalog.searchPresets(query).mapNotNull { findById(it.id) }
        ResortCountry.CZ -> CzechResortCatalog.searchPresets(query).mapNotNull { findById(it.id) }
        null -> {
            val sk = SlovakResortCatalog.searchPresets(query).mapNotNull { findById(it.id) }
            val cz = CzechResortCatalog.searchPresets(query).mapNotNull { findById(it.id) }
            sk + cz
        }
    }

    /**
     * Resolves whether a coordinate (with optional matched [preset] or [countryCodeHint]) belongs
     * to the Slovak or Czech mountain coverage zone. Uses nearest official station distance to
     * disambiguate the Beskydy/Malá Fatra border overlap cleanly.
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
        val inSk = SlovakResortCatalog.isInSlovakMountains(latitude, longitude)
        val inCz = CzechStationsAndWebcams.isInCzechMountains(latitude, longitude)
        return when {
            inSk && !inCz -> ResortCountry.SK
            inCz && !inSk -> ResortCountry.CZ
            inSk && inCz -> {
                if (hintCountry != null) return hintCountry
                val nearestSk = SlovakResortCatalog.ALL_SHMU_STATIONS.minOf { st ->
                    GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
                }
                val nearestCz = CzechStationsAndWebcams.ALL_CHMU_STATIONS.minOf { st ->
                    GeoMath.haversineDistanceMeters(latitude, longitude, st.latitude, st.longitude)
                }
                if (nearestCz < nearestSk) ResortCountry.CZ else ResortCountry.SK
            }
            else -> null
        }
    }

    private fun isCzechLocale(languageTag: String): Boolean {
        val norm = languageTag.trim().lowercase(Locale.ROOT)
        return norm == "cs" || norm.startsWith("cs-") || norm.startsWith("cs_")
    }
}
