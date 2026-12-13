package app.pistelab.android.domain.engine

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Immutable live context describing the OSM piste or aerialway/lift the skier is currently on.
 * Pure Kotlin domain model: SI meters and raw OSM tags exclusively (ZERO `android.*` imports).
 */
data class LivePisteContext(
    val osmFeatureId: String,
    val name: String,
    val ref: String? = null,
    val rawDifficultyTag: String? = null,
    val isLift: Boolean = false,
    val aerialwayType: String? = null,
    val distanceMeters: Double,
    val matchConfidence: Float
) {
    /** Combined clean label without duplicating [ref] when [name] already starts with it. */
    val displayLabel: String
        get() {
            val cleanRef = ref?.trim()?.takeIf { it.isNotEmpty() }
            val cleanName = name.trim()
            return when {
                cleanRef == null -> cleanName
                cleanName.isEmpty() -> cleanRef
                cleanName.equals(cleanRef, ignoreCase = true) -> cleanRef
                startsWithRefToken(cleanName, cleanRef) -> cleanName
                else -> "$cleanRef $cleanName"
            }
        }

    companion object {
        internal fun startsWithRefToken(text: String, ref: String): Boolean {
            if (!text.startsWith(ref, ignoreCase = true)) return false
            if (text.length == ref.length) return true
            val next = text[ref.length]
            return next.isWhitespace() ||
                next == '-' ||
                next == '–' ||
                next == '—' ||
                next == ':' ||
                next == '/'
        }
    }
}

/**
 * Pure-Kotlin real-time spatial matcher mapping live 1 Hz GPS fixes + [SegmentType] to nearby
 * OSM downhill pistes and aerialways/lifts.
 *
 * Uses pre-computed per-feature bounding boxes for fast rejection, exact perpendicular
 * point-to-polyline distance (<= 45 m pistes, <= 55 m lifts), and anti-flicker hysteresis
 * (2 consecutive fixes or a significantly closer margin before switching away from the current
 * locked piste/lift) so crossing pistes never cause HUD flicker.
 */
class LivePisteMatcher(
    private val config: Config = Config()
) {

    data class Config(
        val pisteMaxDistanceMeters: Double = 45.0,
        val liftMaxDistanceMeters: Double = 55.0,
        val switchConfirmationFixes: Int = 2,
        val significantCloserMarginMeters: Double = 25.0
    )

    private data class IndexedFeature(
        val feature: OsmFeature,
        val minLat: Double,
        val maxLat: Double,
        val minLon: Double,
        val maxLon: Double
    )

    private var indexedPistes: List<IndexedFeature> = emptyList()
    private var indexedLifts: List<IndexedFeature> = emptyList()

    private var lockedFeature: IndexedFeature? = null
    private var pendingCandidateId: String? = null
    private var pendingConsecutiveCount: Int = 0

    val featureCount: Int
        get() = indexedPistes.size + indexedLifts.size

    fun setFeatures(features: List<OsmFeature>) {
        val pistes = ArrayList<IndexedFeature>()
        val lifts = ArrayList<IndexedFeature>()
        for (feature in features) {
            if (feature.polyline.isEmpty()) continue
            val indexed = indexFeature(feature)
            when (feature.kind) {
                OsmFeatureKind.PISTE -> pistes.add(indexed)
                OsmFeatureKind.AERIALWAY -> lifts.add(indexed)
            }
        }
        indexedPistes = pistes
        indexedLifts = lifts

        // Preserve lock only if the previously locked feature still exists in the refreshed dataset
        val prevLockId = lockedFeature?.feature?.osmFeatureId
        if (prevLockId != null) {
            lockedFeature = pistes.firstOrNull { it.feature.osmFeatureId == prevLockId }
                ?: lifts.firstOrNull { it.feature.osmFeatureId == prevLockId }
            if (lockedFeature == null) {
                pendingCandidateId = null
                pendingConsecutiveCount = 0
            }
        }
    }

    /** Clears active lock & hysteresis state while retaining loaded OSM features. */
    fun resetMatchState() {
        lockedFeature = null
        pendingCandidateId = null
        pendingConsecutiveCount = 0
    }

    /** Clears both loaded OSM features and active lock state (call on session reset). */
    fun clear() {
        indexedPistes = emptyList()
        indexedLifts = emptyList()
        resetMatchState()
    }

    fun update(
        latitude: Double,
        longitude: Double,
        activityState: ActivityState
    ): LivePisteContext? = update(
        latitude = latitude,
        longitude = longitude,
        segmentType = mapActivityState(activityState)
    )

    fun update(
        latitude: Double,
        longitude: Double,
        segmentType: SegmentType
    ): LivePisteContext? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        if (indexedPistes.isEmpty() && indexedLifts.isEmpty()) {
            resetMatchState()
            return null
        }

        val (candidates, maxDistMeters) = when (segmentType) {
            SegmentType.SKIING, SegmentType.SKINNING -> {
                indexedPistes to config.pisteMaxDistanceMeters
            }
            SegmentType.LIFT, SegmentType.QUEUE -> {
                indexedLifts to config.liftMaxDistanceMeters
            }
            SegmentType.IDLE -> {
                val bestPiste = findClosestFeature(
                    latitude = latitude,
                    longitude = longitude,
                    candidates = indexedPistes,
                    maxDistanceMeters = config.pisteMaxDistanceMeters
                )
                val bestLift = findClosestFeature(
                    latitude = latitude,
                    longitude = longitude,
                    candidates = indexedLifts,
                    maxDistanceMeters = config.liftMaxDistanceMeters
                )
                return resolveIdleMatch(
                    latitude = latitude,
                    longitude = longitude,
                    bestPiste = bestPiste,
                    bestLift = bestLift
                )
            }
        }

        val targetKind = when (segmentType) {
            SegmentType.LIFT, SegmentType.QUEUE -> OsmFeatureKind.AERIALWAY
            else -> OsmFeatureKind.PISTE
        }

        // If switching between PISTE and AERIALWAY domains (e.g., SKIING -> LIFT), drop old lock immediately
        if (lockedFeature != null && lockedFeature?.feature?.kind != targetKind) {
            resetMatchState()
        }

        val bestMatch = findClosestFeature(
            latitude = latitude,
            longitude = longitude,
            candidates = candidates,
            maxDistanceMeters = maxDistMeters
        )

        return applyHysteresis(
            latitude = latitude,
            longitude = longitude,
            bestMatch = bestMatch,
            maxDistanceMeters = maxDistMeters
        )
    }

    private fun resolveIdleMatch(
        latitude: Double,
        longitude: Double,
        bestPiste: Pair<IndexedFeature, Double>?,
        bestLift: Pair<IndexedFeature, Double>?
    ): LivePisteContext? {
        val chosen = when {
            bestPiste != null && bestLift != null -> {
                if (bestPiste.second <= bestLift.second) bestPiste else bestLift
            }
            bestPiste != null -> bestPiste
            bestLift != null -> bestLift
            else -> null
        }
        val maxDist = if (chosen?.first?.feature?.kind == OsmFeatureKind.AERIALWAY) {
            config.liftMaxDistanceMeters
        } else {
            config.pisteMaxDistanceMeters
        }
        return applyHysteresis(
            latitude = latitude,
            longitude = longitude,
            bestMatch = chosen,
            maxDistanceMeters = maxDist
        )
    }

    private fun applyHysteresis(
        latitude: Double,
        longitude: Double,
        bestMatch: Pair<IndexedFeature, Double>?,
        maxDistanceMeters: Double
    ): LivePisteContext? {
        if (bestMatch == null) {
            resetMatchState()
            return null
        }

        val (bestIndexed, bestDist) = bestMatch
        val currentLock = lockedFeature

        // First match: lock immediately with zero startup lag
        if (currentLock == null) {
            lockedFeature = bestIndexed
            pendingCandidateId = null
            pendingConsecutiveCount = 0
            return toContext(bestIndexed.feature, bestDist, maxDistanceMeters)
        }

        // Still closest to the currently locked feature
        if (currentLock.feature.osmFeatureId == bestIndexed.feature.osmFeatureId) {
            pendingCandidateId = null
            pendingConsecutiveCount = 0
            return toContext(currentLock.feature, bestDist, maxDistanceMeters)
        }

        // Evaluate whether the currently locked feature is still within range
        val currentLockMaxDist = if (currentLock.feature.kind == OsmFeatureKind.AERIALWAY) {
            config.liftMaxDistanceMeters
        } else {
            config.pisteMaxDistanceMeters
        }
        val currentLockDist = distanceIfWithinBbox(
            latitude = latitude,
            longitude = longitude,
            indexed = currentLock,
            maxDistanceMeters = currentLockMaxDist
        )

        // If we completely left the old feature's range, switch immediately to the new match
        if (currentLockDist == null || currentLockDist > currentLockMaxDist) {
            lockedFeature = bestIndexed
            pendingCandidateId = null
            pendingConsecutiveCount = 0
            return toContext(bestIndexed.feature, bestDist, maxDistanceMeters)
        }

        // Both features are within threshold (e.g., piste intersection or parallel run).
        // Switch only if the new feature is significantly closer OR wins for N consecutive fixes.
        val isSignificantlyCloser = (currentLockDist - bestDist) >= config.significantCloserMarginMeters
        val nextCount = if (pendingCandidateId == bestIndexed.feature.osmFeatureId) {
            pendingConsecutiveCount + 1
        } else {
            1
        }

        if (isSignificantlyCloser || nextCount >= config.switchConfirmationFixes.coerceAtLeast(1)) {
            lockedFeature = bestIndexed
            pendingCandidateId = null
            pendingConsecutiveCount = 0
            return toContext(bestIndexed.feature, bestDist, maxDistanceMeters)
        }

        pendingCandidateId = bestIndexed.feature.osmFeatureId
        pendingConsecutiveCount = nextCount
        return toContext(currentLock.feature, currentLockDist, currentLockMaxDist)
    }

    private fun findClosestFeature(
        latitude: Double,
        longitude: Double,
        candidates: List<IndexedFeature>,
        maxDistanceMeters: Double
    ): Pair<IndexedFeature, Double>? {
        if (candidates.isEmpty()) return null

        val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(0.1)
        val marginLat = maxDistanceMeters / METERS_PER_DEGREE_LAT
        val marginLon = maxDistanceMeters / (METERS_PER_DEGREE_LAT * cosLat)

        var bestIndexed: IndexedFeature? = null
        var bestDist = Double.POSITIVE_INFINITY

        for (indexed in candidates) {
            if (latitude < indexed.minLat - marginLat ||
                latitude > indexed.maxLat + marginLat ||
                longitude < indexed.minLon - marginLon ||
                longitude > indexed.maxLon + marginLon
            ) {
                continue
            }

            val dist = OsmPisteMatcher.distancePointToPolylineMeters(
                pointLat = latitude,
                pointLon = longitude,
                polyline = indexed.feature.polyline
            )
            if (dist <= maxDistanceMeters && dist < bestDist) {
                bestDist = dist
                bestIndexed = indexed
            }
        }

        return bestIndexed?.let { it to bestDist }
    }

    private fun distanceIfWithinBbox(
        latitude: Double,
        longitude: Double,
        indexed: IndexedFeature,
        maxDistanceMeters: Double
    ): Double? {
        val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(0.1)
        val marginLat = maxDistanceMeters / METERS_PER_DEGREE_LAT
        val marginLon = maxDistanceMeters / (METERS_PER_DEGREE_LAT * cosLat)
        if (latitude < indexed.minLat - marginLat ||
            latitude > indexed.maxLat + marginLat ||
            longitude < indexed.minLon - marginLon ||
            longitude > indexed.maxLon + marginLon
        ) {
            return null
        }
        return OsmPisteMatcher.distancePointToPolylineMeters(
            pointLat = latitude,
            pointLon = longitude,
            polyline = indexed.feature.polyline
        )
    }

    private fun indexFeature(feature: OsmFeature): IndexedFeature {
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (coord in feature.polyline) {
            minLat = min(minLat, coord.latitude)
            maxLat = max(maxLat, coord.latitude)
            minLon = min(minLon, coord.longitude)
            maxLon = max(maxLon, coord.longitude)
        }
        return IndexedFeature(
            feature = feature,
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon
        )
    }

    private fun toContext(
        feature: OsmFeature,
        distanceMeters: Double,
        maxDistanceMeters: Double
    ): LivePisteContext {
        val isLift = feature.kind == OsmFeatureKind.AERIALWAY
        val cleanRef = feature.ref?.trim()?.takeIf { it.isNotEmpty() }
        val rawDisplay = feature.displayName?.trim().orEmpty()
        val descriptiveName = extractDescriptiveName(rawDisplay = rawDisplay, ref = cleanRef)
        val normalizedDifficulty = if (isLift) {
            null
        } else {
            feature.rawPisteDifficulty?.let { OsmPisteMatcher.normalizeRawOsmDifficulty(it) }
        }
        val confidence = if (maxDistanceMeters > 0.0) {
            (1.0 - (distanceMeters / maxDistanceMeters)).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        return LivePisteContext(
            osmFeatureId = feature.osmFeatureId,
            name = descriptiveName,
            ref = cleanRef,
            rawDifficultyTag = normalizedDifficulty,
            isLift = isLift,
            aerialwayType = feature.aerialwayType,
            distanceMeters = distanceMeters,
            matchConfidence = confidence
        )
    }

    private fun extractDescriptiveName(rawDisplay: String, ref: String?): String {
        if (rawDisplay.isEmpty()) return ""
        if (ref == null) return rawDisplay
        if (rawDisplay.equals(ref, ignoreCase = true)) return ""
        if (!LivePisteContext.startsWithRefToken(rawDisplay, ref)) return rawDisplay
        val stripped = rawDisplay.substring(ref.length).trimStart { ch ->
            ch.isWhitespace() || ch == '-' || ch == '–' || ch == '—' || ch == ':' || ch == '/'
        }
        return stripped
    }

    companion object {
        private const val METERS_PER_DEGREE_LAT = 111_194.9266

        fun mapActivityState(state: ActivityState): SegmentType = when (state) {
            ActivityState.SKIING -> SegmentType.SKIING
            ActivityState.LIFT -> SegmentType.LIFT
            ActivityState.QUEUE -> SegmentType.QUEUE
            ActivityState.SKINNING -> SegmentType.SKINNING
            ActivityState.IDLE, ActivityState.UNKNOWN -> SegmentType.IDLE
        }
    }
}
