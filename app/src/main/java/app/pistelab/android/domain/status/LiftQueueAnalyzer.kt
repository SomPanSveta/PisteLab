package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.OsmFeatureKind

/**
 * Queue wait-time severity bucket for map badges and lift queue advisories.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class QueueWaitSeverity {
    /** <= 5 minutes */
    SHORT,

    /** 6..15 minutes */
    MODERATE,

    /** > 15 minutes */
    HEAVY
}

/**
 * Geographic wait-time badge anchored at a lift's bottom station (`polyline.first()`).
 */
data class LiftQueueBadge(
    val featureId: String,
    val liftName: String,
    val liftRef: String?,
    val latitude: Double,
    val longitude: Double,
    val minMinutes: Int?,
    val maxMinutes: Int?,
    val isPlus: Boolean,
    val compactLabel: String,
    val severity: QueueWaitSeverity
)

/**
 * Recommendation for the open lift with the shortest currently reported queue wait time,
 * contrasted against the longest open lift wait time in the resort snapshot.
 *
 * [distanceMeters] is strictly in SI meters.
 */
data class LeastCrowdedLiftTip(
    val liftName: String,
    val liftRef: String?,
    val minMinutes: Int?,
    val maxMinutes: Int?,
    val isPlus: Boolean,
    val distanceMeters: Double?,
    val comparedMaxWaitMinutes: Int
)

/**
 * Pure-Kotlin analyzer deriving lift queue map badges and least-crowded lift recommendations
 * from live resort operational snapshots and matched OSM aerialway features.
 *
 * Zero `android.*` imports; strict SI units (`m` for distances).
 */
object LiftQueueAnalyzer {

    const val SHORT_MAX_MINUTES: Int = 5
    const val MODERATE_MAX_MINUTES: Int = 15

    fun classifySeverity(waitMinutes: Int): QueueWaitSeverity = when {
        waitMinutes <= SHORT_MAX_MINUTES -> QueueWaitSeverity.SHORT
        waitMinutes <= MODERATE_MAX_MINUTES -> QueueWaitSeverity.MODERATE
        else -> QueueWaitSeverity.HEAVY
    }

    fun formatCompactWaitLabel(
        minMinutes: Int?,
        maxMinutes: Int?,
        isPlus: Boolean
    ): String {
        val plusSuffix = if (isPlus) "+" else ""
        return when {
            minMinutes != null && maxMinutes != null && minMinutes != maxMinutes -> {
                val low = minOf(minMinutes, maxMinutes)
                val high = maxOf(minMinutes, maxMinutes)
                "$low-${high}m$plusSuffix"
            }
            minMinutes != null -> "${minMinutes}m$plusSuffix"
            maxMinutes != null -> "${maxMinutes}m$plusSuffix"
            else -> ""
        }
    }

    /**
     * Extracts map wait-time badges for all open matched OSM aerialways carrying wait-time telemetry.
     * Each badge is anchored at the lift's bottom station (`osmFeature.polyline.first()`).
     */
    fun extractMapBadges(matchedFeatures: List<MatchedOsmStatusFeature>): List<LiftQueueBadge> {
        if (matchedFeatures.isEmpty()) return emptyList()

        val badges = ArrayList<LiftQueueBadge>()
        val seenFeatureIds = HashSet<String>()

        for (matched in matchedFeatures) {
            val feature = matched.osmFeature
            val status = matched.facilityStatus
            if (feature.kind != OsmFeatureKind.AERIALWAY) continue
            if (status.status != OperationalStatus.OPEN) continue
            if (!status.hasWaitTime) continue

            val effectiveMax = status.effectiveWaitMinutesForMax ?: continue
            val bottomStation = feature.polyline.firstOrNull() ?: continue
            if (!bottomStation.latitude.isFinite() || !bottomStation.longitude.isFinite()) continue
            if (!seenFeatureIds.add(feature.osmFeatureId)) continue

            val label = formatCompactWaitLabel(
                minMinutes = status.waitTimeMinMinutes,
                maxMinutes = status.waitTimeMaxMinutes,
                isPlus = status.waitTimeIsPlus
            )
            if (label.isEmpty()) continue

            badges.add(
                LiftQueueBadge(
                    featureId = feature.osmFeatureId,
                    liftName = status.name.ifBlank { feature.displayName.orEmpty() },
                    liftRef = status.ref ?: feature.ref,
                    latitude = bottomStation.latitude,
                    longitude = bottomStation.longitude,
                    minMinutes = status.waitTimeMinMinutes,
                    maxMinutes = status.waitTimeMaxMinutes,
                    isPlus = status.waitTimeIsPlus,
                    compactLabel = label,
                    severity = classifySeverity(effectiveMax)
                )
            )
        }

        return badges
    }

    /**
     * Identifies the open lift with the shortest reported wait time across [snapshot].
     *
     * Returns `null` when fewer than 2 open lifts report wait times or when all open lifts
     * report the same wait time (`maxWait <= minWait`).
     *
     * When multiple lifts tie for the shortest wait time and `(userLat, userLon)` plus
     * [matchedFeatures] are provided, ties are broken by shortest Haversine distance (SI meters)
     * from the user to the lift's bottom station (`osmFeature.polyline.first()`).
     */
    fun findLeastCrowdedLift(
        snapshot: ResortLiveStatusSnapshot?,
        matchedFeatures: List<MatchedOsmStatusFeature> = emptyList(),
        userLat: Double? = null,
        userLon: Double? = null
    ): LeastCrowdedLiftTip? {
        if (snapshot == null) return null

        val openTimedLifts = snapshot.facilities.filter { facility ->
            facility.kind == OsmFeatureKind.AERIALWAY &&
                facility.status == OperationalStatus.OPEN &&
                facility.hasWaitTime &&
                facility.effectiveWaitMinutesForMax != null
        }
        if (openTimedLifts.size < 2) return null

        val minWait = openTimedLifts.minOf { it.effectiveWaitMinutesForMax!! }
        val maxWait = openTimedLifts.maxOf { it.effectiveWaitMinutesForMax!! }
        if (maxWait <= minWait) return null

        val hasValidUserLocation = userLat != null &&
            userLon != null &&
            userLat.isFinite() &&
            userLon.isFinite()

        val shortestCandidates = openTimedLifts.filter { it.effectiveWaitMinutesForMax == minWait }

        val ranked = shortestCandidates.map { facility ->
            val distance = if (hasValidUserLocation) {
                closestBottomStationDistanceMeters(
                    facility = facility,
                    matchedFeatures = matchedFeatures,
                    userLat = userLat!!,
                    userLon = userLon!!
                )
            } else {
                null
            }
            facility to distance
        }

        val (bestFacility, bestDistanceMeters) = ranked.minWith(
            compareBy<Pair<LiveFacilityStatus, Double?>>(
                { it.first.waitTimeIsPlus },
                { it.first.waitTimeMinMinutes ?: minWait },
                { it.second ?: Double.POSITIVE_INFINITY }
            )
        )

        return LeastCrowdedLiftTip(
            liftName = bestFacility.name,
            liftRef = bestFacility.ref,
            minMinutes = bestFacility.waitTimeMinMinutes,
            maxMinutes = bestFacility.waitTimeMaxMinutes,
            isPlus = bestFacility.waitTimeIsPlus,
            distanceMeters = bestDistanceMeters,
            comparedMaxWaitMinutes = maxWait
        )
    }

    private fun closestBottomStationDistanceMeters(
        facility: LiveFacilityStatus,
        matchedFeatures: List<MatchedOsmStatusFeature>,
        userLat: Double,
        userLon: Double
    ): Double? {
        if (matchedFeatures.isEmpty()) return null

        var bestMeters: Double? = null
        for (matched in matchedFeatures) {
            if (matched.osmFeature.kind != OsmFeatureKind.AERIALWAY) continue
            val isSameFacility = matched.facilityStatus == facility ||
                (
                    matched.facilityStatus.kind == facility.kind &&
                        matched.facilityStatus.name.equals(facility.name, ignoreCase = true) &&
                        (facility.ref == null || matched.facilityStatus.ref.equals(facility.ref, ignoreCase = true))
                    )
            if (!isSameFacility) continue

            val bottom = matched.osmFeature.polyline.firstOrNull() ?: continue
            if (!bottom.latitude.isFinite() || !bottom.longitude.isFinite()) continue
            val dist = GeoMath.haversineDistanceMeters(
                lat1 = userLat,
                lon1 = userLon,
                lat2 = bottom.latitude,
                lon2 = bottom.longitude
            )
            if (bestMeters == null || dist < bestMeters) {
                bestMeters = dist
            }
        }
        return bestMeters
    }
}
