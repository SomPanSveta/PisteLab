package app.pistelab.android.domain.slovakia

import kotlinx.serialization.Serializable

/**
 * Standard EAWS avalanche problem classifications published in HZS CAAML XML bulletins.
 */
@Serializable
enum class AvalancheProblemType {
    NEW_SNOW,
    WIND_SLAB,
    PERSISTENT_WEAK_LAYERS,
    WET_SNOW,
    GLIDING_SNOW,
    CORNICE,
    FAVOURABLE_SITUATION
}

/**
 * 24-hour avalanche danger tendency published by HZS (`laviny.sk`).
 */
@Serializable
enum class AvalancheTendency {
    DECREASING,
    STEADY,
    INCREASING,
    UNKNOWN
}

/**
 * 8-sector compass slope aspect for dangerous avalanche expositions.
 */
@Serializable
enum class CompassAspect(val azimuthDeg: Int) {
    N(0),
    NE(45),
    E(90),
    SE(135),
    S(180),
    SW(225),
    W(270),
    NW(315)
}

/**
 * Elevation band scope for an EAWS danger rating or avalanche problem (SI meters when numeric).
 */
@Serializable
enum class ElevationBandKind {
    ALL,
    ABOVE_TREELINE,
    BELOW_TREELINE,
    ABOVE_METERS,
    BELOW_METERS
}

@Serializable
data class AvalancheElevationRating(
    val dangerLevel: Int,
    val bandKind: ElevationBandKind = ElevationBandKind.ALL,
    val thresholdMeters: Int? = null
)

@Serializable
data class AvalancheProblem(
    val type: AvalancheProblemType,
    val aspects: Set<CompassAspect> = emptySet(),
    val bandKind: ElevationBandKind = ElevationBandKind.ALL,
    val thresholdMeters: Int? = null
)

/**
 * Official daily HZS avalanche bulletin for a single Slovak EAWS region (`SK-01`..`SK-08`).
 */
@Serializable
data class RegionalAvalancheBulletin(
    val regionCode: String,
    val maxDangerLevel: Int,
    val ratings: List<AvalancheElevationRating> = emptyList(),
    val problems: List<AvalancheProblem> = emptyList(),
    val tendency: AvalancheTendency = AvalancheTendency.UNKNOWN,
    val tendencyComment: String? = null,
    val highlights: String? = null,
    val activityComment: String? = null,
    val snowpackComment: String? = null,
    val validFromEpochMs: Long? = null,
    val validUntilEpochMs: Long? = null,
    val reportedAtEpochMs: Long? = null,
    val language: String = "en",
    val regionName: String? = null
) {
    val region: EawsAvalancheRegion?
        get() = EawsAvalancheRegion.fromCode(regionCode)

    val allDangerousAspects: Set<CompassAspect>
        get() = problems.flatMapTo(LinkedHashSet()) { it.aspects }
}

/**
 * Complete HZS avalanche bulletin snapshot covering all Slovak EAWS mountain regions.
 */
@Serializable
data class HzsAvalancheSnapshot(
    val fetchedAtEpochMs: Long,
    val language: String,
    val bulletinsByRegion: Map<String, RegionalAvalancheBulletin> = emptyMap(),
    val isStale: Boolean = false
)
