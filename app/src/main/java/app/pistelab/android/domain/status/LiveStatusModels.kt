package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind

/**
 * Canonical operational state of a ski lift or downhill piste.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class OperationalStatus {
    OPEN,
    CLOSED,
    WIND_HOLD,
    SCHEDULED,
    UNKNOWN
}

/**
 * Canonical snow surface condition grade reported by resort operators (e.g. TMR `snow_1..4`).
 * Pure Kotlin domain enum; localized exclusively in UI layer.
 */
enum class SnowConditionGrade(val rank: Int) {
    VERY_GOOD(1),
    GOOD(2),
    LIMITED(3),
    UNSUITABLE(4)
}

/**
 * Operational status of a single ski resort facility (piste or aerialway/lift)
 * reported by a live operator feed or OSM operational metadata tag.
 *
 * All physical quantities use strict SI units (`m` for snow depth, length, elevation).
 */
data class LiveFacilityStatus(
    val name: String,
    val ref: String? = null,
    val kind: OsmFeatureKind,
    val status: OperationalStatus,
    val reasonMessage: String? = null,
    val updatedAtEpochMs: Long? = null,
    val sourceName: String? = null,
    val snowDepthMeters: Float? = null,
    val snowConditionGrade: SnowConditionGrade? = null,
    val waitTimeMinMinutes: Int? = null,
    val waitTimeMaxMinutes: Int? = null,
    val waitTimeIsPlus: Boolean = false,
    val difficultyTag: String? = null,
    val lengthMeters: Int? = null,
    val topElevationMeters: Int? = null,
    val baseElevationMeters: Int? = null,
    val osmWayIds: Set<Long> = emptySet()
) {
    val hasWaitTime: Boolean
        get() = waitTimeMinMinutes != null || waitTimeMaxMinutes != null

    val effectiveWaitMinutesForMax: Int?
        get() = waitTimeMaxMinutes ?: waitTimeMinMinutes
}

/**
 * Aggregated resort live operational status snapshot in SI units (`m/s` for summit wind advisory,
 * `m` for reported snow depths).
 *
 * When [isLiveOperatorFeed] is `false`, the app must communicate honestly that no live operator
 * feed is available for this resort rather than fabricating fake open/closed states.
 */
data class ResortLiveStatusSnapshot(
    val resortName: String,
    val fetchedAtEpochMs: Long,
    val providerName: String?,
    val isLiveOperatorFeed: Boolean,
    val openLiftsCount: Int,
    val totalLiftsCount: Int,
    val openPistesCount: Int,
    val totalPistesCount: Int,
    val summitWindAdvisoryMps: Float? = null,
    val facilities: List<LiveFacilityStatus> = emptyList(),
    val isStaleFromCache: Boolean = false,
    val maxSnowDepthMeters: Float? = null,
    val minSnowDepthMeters: Float? = null,
    val bestSnowConditionGrade: SnowConditionGrade? = null,
    val maxWaitTimeMinutes: Int? = null,
    val centerLatitude: Double? = null,
    val centerLongitude: Double? = null,
    val attributionText: String? = null
) {
    val windHoldCount: Int
        get() = facilities.count { it.status == OperationalStatus.WIND_HOLD }

    val closedCount: Int
        get() = facilities.count { it.status == OperationalStatus.CLOSED }

    val scheduledCount: Int
        get() = facilities.count { it.status == OperationalStatus.SCHEDULED }

    val openTotalCount: Int
        get() = openLiftsCount + openPistesCount

    val hasHighWindAdvisory: Boolean
        get() = summitWindAdvisoryMps != null &&
            summitWindAdvisoryMps.isFinite() &&
            summitWindAdvisoryMps >= SUMMIT_WIND_ADVISORY_THRESHOLD_MPS

    companion object {
        /** Summit wind speed / gusts threshold (`>= 18 m/s` ≈ `65 km/h`) signaling likely lift wind holds. */
        const val SUMMIT_WIND_ADVISORY_THRESHOLD_MPS: Float = 18.0f
    }
}

/**
 * Link between a geographic [OsmFeature] in an [app.pistelab.android.domain.engine.OsmAreaDataset]
 * and its matched [LiveFacilityStatus] for MapLibre overlay rendering and Tap-to-Inspect.
 */
data class MatchedOsmStatusFeature(
    val osmFeature: OsmFeature,
    val facilityStatus: LiveFacilityStatus,
    val matchScore: Float
)
