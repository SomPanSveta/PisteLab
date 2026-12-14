package app.pistelab.android.domain.resort

import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.engine.OsmPisteMatcher
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.season.SkiSeasonKey
import java.time.ZoneId
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin Resort Explorer & Piste Completion calculator (zero `android.*` imports, SI units).
 *
 * 1. Deduplicates fragmented OSM `way` segments into logical pistes & logical lifts by normalized
 *    `(ref, name)` / collapsed lowercase display name while preserving unique `osmFeatureId`s for
 *    unnamed trails so distinct unnamed runs are never collapsed together.
 * 2. Evaluates completion for a chosen winter season (`YYYY/YYYY`) or All-Time (`null`) using a
 *    hybrid matcher combining:
 *    (a) matched [SessionSegment]s (`SKIING` -> pistes, `LIFT` -> lifts) by constituent
 *        `osmFeatureId` or normalized `featureName`, AND
 *    (b) spatial point-to-polyline overlap against session [TrackPoint]s (`<= 35 m` piste /
 *        `<= 25 m` lift, `>= 3` hits spanning `>= 60 m`) so uninterrupted multi-piste descents
 *        credit every piste actually skied.
 */
object ResortExplorerCalculator {

    data class Config(
        val pisteMaxDistanceMeters: Double = 35.0,
        val liftMaxDistanceMeters: Double = 25.0,
        val minSpatialHits: Int = 3,
        val minSpatialSpanMeters: Double = 60.0,
        val maxGapWithinPassMs: Long = 45_000L
    )

    private const val METERS_PER_DEGREE_LAT = 111_194.9266
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val NUMERIC_ID_REGEX = Regex("""\d{3,}""")
    private val NATURAL_TOKEN_REGEX = Regex("""(\d+|\D+)""")

    private val DIFFICULTY_ORDER = listOf(
        "novice",
        "easy",
        "intermediate",
        "advanced",
        "expert",
        "freeride",
        OsmPisteMatcher.RAW_DIFFICULTY_UNKNOWN
    )

    private data class FeatureBounds(
        val minLat: Double,
        val maxLat: Double,
        val minLon: Double,
        val maxLon: Double
    ) {
        fun containsWithMargin(lat: Double, lon: Double, marginLat: Double, marginLon: Double): Boolean =
            lat >= minLat - marginLat &&
                lat <= maxLat + marginLat &&
                lon >= minLon - marginLon &&
                lon <= maxLon + marginLon
    }

    private data class IndexedPolyline(
        val polyline: List<GeoCoordinate>,
        val bounds: FeatureBounds
    )

    private data class IndexedLogicalTarget(
        val key: String,
        val osmFeatureIds: Set<String>,
        val normalizedOsmIds: Set<String>,
        val normalizedMatchNames: Set<String>,
        val overallBounds: FeatureBounds?,
        val indexedPolylines: List<IndexedPolyline>
    )

    fun deduplicatePistes(features: List<OsmFeature>): List<LogicalOsmPiste> {
        val uniqueWays = deduplicateWaysByFeatureId(
            features.filter { it.kind == OsmFeatureKind.PISTE && it.polyline.size >= 2 }
        )
        if (uniqueWays.isEmpty()) return emptyList()

        class MutablePisteGroup(
            val key: String,
            var displayName: String?,
            var ref: String?,
            val difficultyLengthWeights: LinkedHashMap<String, Double> = LinkedHashMap(),
            var totalLengthMeters: Double = 0.0,
            val osmFeatureIds: LinkedHashSet<String> = LinkedHashSet(),
            val polylines: MutableList<List<GeoCoordinate>> = ArrayList()
        )

        val groups = LinkedHashMap<String, MutablePisteGroup>()
        for (way in uniqueWays) {
            val cleanRef = way.ref?.trim()?.takeIf { it.isNotEmpty() }
            val cleanDisplay = way.displayName?.trim()?.takeIf { it.isNotEmpty() }
            val combinedLabel = buildCanonicalDisplayLabel(ref = cleanRef, displayName = cleanDisplay)
            val key = if (combinedLabel != null) {
                "piste:${normalizeDisplayKey(combinedLabel)}"
            } else {
                "piste_unnamed:${way.osmFeatureId}"
            }

            val wayLen = computePolylineLengthMeters(way.polyline)
            val normalizedDiff = OsmPisteMatcher.normalizeRawOsmDifficulty(way.rawPisteDifficulty)

            val group = groups.getOrPut(key) {
                MutablePisteGroup(
                    key = key,
                    displayName = combinedLabel,
                    ref = cleanRef
                )
            }
            if (group.ref == null && cleanRef != null) {
                group.ref = cleanRef
            }
            if (combinedLabel != null &&
                (group.displayName == null || combinedLabel.length > group.displayName!!.length)
            ) {
                group.displayName = combinedLabel
            }
            group.totalLengthMeters += wayLen
            group.osmFeatureIds.add(way.osmFeatureId)
            group.polylines.add(way.polyline)
            group.difficultyLengthWeights[normalizedDiff] =
                (group.difficultyLengthWeights[normalizedDiff] ?: 0.0) + max(wayLen, 1.0)
        }

        return groups.values.map { group ->
            val dominantKnownDifficulty = group.difficultyLengthWeights.entries
                .filter { it.key != OsmPisteMatcher.RAW_DIFFICULTY_UNKNOWN }
                .maxByOrNull { it.value }
                ?.key
                ?: OsmPisteMatcher.RAW_DIFFICULTY_UNKNOWN

            LogicalOsmPiste(
                key = group.key,
                displayName = group.displayName,
                ref = group.ref,
                rawDifficulty = dominantKnownDifficulty,
                totalLengthMeters = group.totalLengthMeters,
                osmFeatureIds = group.osmFeatureIds.toSet(),
                polylines = group.polylines.toList()
            )
        }
    }

    fun deduplicateLifts(features: List<OsmFeature>): List<LogicalOsmLift> {
        val uniqueWays = deduplicateWaysByFeatureId(
            features.filter { it.kind == OsmFeatureKind.AERIALWAY && it.polyline.size >= 2 }
        )
        if (uniqueWays.isEmpty()) return emptyList()

        class MutableLiftGroup(
            val key: String,
            var displayName: String?,
            var ref: String?,
            val aerialwayTypeWeights: LinkedHashMap<String, Double> = LinkedHashMap(),
            var totalLengthMeters: Double = 0.0,
            val osmFeatureIds: LinkedHashSet<String> = LinkedHashSet(),
            val polylines: MutableList<List<GeoCoordinate>> = ArrayList()
        )

        val groups = LinkedHashMap<String, MutableLiftGroup>()
        for (way in uniqueWays) {
            val cleanRef = way.ref?.trim()?.takeIf { it.isNotEmpty() }
            val cleanDisplay = way.displayName?.trim()?.takeIf { it.isNotEmpty() }
            val combinedLabel = buildCanonicalDisplayLabel(ref = cleanRef, displayName = cleanDisplay)
            val key = if (combinedLabel != null) {
                "lift:${normalizeDisplayKey(combinedLabel)}"
            } else {
                "lift_unnamed:${way.osmFeatureId}"
            }

            val wayLen = computePolylineLengthMeters(way.polyline)
            val group = groups.getOrPut(key) {
                MutableLiftGroup(
                    key = key,
                    displayName = combinedLabel,
                    ref = cleanRef
                )
            }
            if (group.ref == null && cleanRef != null) {
                group.ref = cleanRef
            }
            if (combinedLabel != null &&
                (group.displayName == null || combinedLabel.length > group.displayName!!.length)
            ) {
                group.displayName = combinedLabel
            }
            group.totalLengthMeters += wayLen
            group.osmFeatureIds.add(way.osmFeatureId)
            group.polylines.add(way.polyline)
            val liftType = way.aerialwayType?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            if (liftType != null) {
                group.aerialwayTypeWeights[liftType] =
                    (group.aerialwayTypeWeights[liftType] ?: 0.0) + max(wayLen, 1.0)
            }
        }

        return groups.values.map { group ->
            val dominantType = group.aerialwayTypeWeights.entries
                .maxByOrNull { it.value }
                ?.key
            LogicalOsmLift(
                key = group.key,
                displayName = group.displayName,
                ref = group.ref,
                aerialwayType = dominantType,
                totalLengthMeters = group.totalLengthMeters,
                osmFeatureIds = group.osmFeatureIds.toSet(),
                polylines = group.polylines.toList()
            )
        }
    }

    fun compute(
        resortName: String,
        dataset: OsmAreaDataset?,
        sessionInputs: List<ResortSessionInput>,
        selectedSeason: SkiSeasonKey? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
        config: Config = Config()
    ): ResortCompletionSummary {
        val completedInputs = sessionInputs.filter { !it.session.isRecording }
        val availableSeasons = completedInputs
            .asSequence()
            .map { SkiSeasonKey.fromEpochMillis(it.session.startTimeEpochMs, zoneId) }
            .distinct()
            .sortedDescending()
            .toList()

        val scopedInputs = if (selectedSeason == null) {
            completedInputs
        } else {
            completedInputs.filter {
                SkiSeasonKey.fromEpochMillis(it.session.startTimeEpochMs, zoneId) == selectedSeason
            }
        }

        val allFeatures = dataset?.features.orEmpty()
        val logicalPistes = deduplicatePistes(allFeatures)
        val logicalLifts = deduplicateLifts(allFeatures)

        val pisteTargets = buildIndexedTargets(
            keys = logicalPistes.map { it.key },
            displayNames = logicalPistes.map { it.displayName },
            refs = logicalPistes.map { it.ref },
            osmIdsList = logicalPistes.map { it.osmFeatureIds },
            polylinesList = logicalPistes.map { it.polylines }
        )
        val liftTargets = buildIndexedTargets(
            keys = logicalLifts.map { it.key },
            displayNames = logicalLifts.map { it.displayName },
            refs = logicalLifts.map { it.ref },
            osmIdsList = logicalLifts.map { it.osmFeatureIds },
            polylinesList = logicalLifts.map { it.polylines }
        )

        class PisteAccum(
            var runCount: Int = 0,
            var bestMaxSpeedMps: Float = 0f,
            var lastSkiedEpochMs: Long? = null
        )

        class LiftAccum(
            var rideCount: Int = 0,
            var lastRiddenEpochMs: Long? = null
        )

        val pisteAccByKey = logicalPistes.associate { it.key to PisteAccum() }
        val liftAccByKey = logicalLifts.associate { it.key to LiftAccum() }

        for (input in scopedInputs) {
            val minBound = input.session.trimStartTimeMs ?: Long.MIN_VALUE
            val maxBound = input.session.trimEndTimeMs ?: Long.MAX_VALUE

            val activeSegments = input.segments.filter { seg ->
                seg.endTimeEpochMs >= minBound && seg.startTimeEpochMs <= maxBound
            }
            val skiSegments = activeSegments.filter { it.type == SegmentType.SKIING }
            val liftSegments = activeSegments.filter { it.type == SegmentType.LIFT }

            // (a) Segment-based matching for pistes
            val segmentMatchedWindowsByPisteKey = HashMap<String, MutableList<LongRange>>()
            for (seg in skiSegments) {
                val matchedTarget = matchSegmentToTarget(seg, pisteTargets) ?: continue
                val acc = pisteAccByKey[matchedTarget.key] ?: continue
                acc.runCount += 1
                if (seg.maxSpeedMps.isFinite() && seg.maxSpeedMps > acc.bestMaxSpeedMps) {
                    acc.bestMaxSpeedMps = seg.maxSpeedMps
                }
                val ts = seg.endTimeEpochMs
                if (acc.lastSkiedEpochMs == null || ts > acc.lastSkiedEpochMs!!) {
                    acc.lastSkiedEpochMs = ts
                }
                segmentMatchedWindowsByPisteKey
                    .getOrPut(matchedTarget.key) { mutableListOf() }
                    .add(seg.startTimeEpochMs..seg.endTimeEpochMs)
            }

            // (a) Segment-based matching for lifts
            val segmentMatchedWindowsByLiftKey = HashMap<String, MutableList<LongRange>>()
            for (seg in liftSegments) {
                val matchedTarget = matchSegmentToTarget(seg, liftTargets) ?: continue
                val acc = liftAccByKey[matchedTarget.key] ?: continue
                acc.rideCount += 1
                val ts = seg.endTimeEpochMs
                if (acc.lastRiddenEpochMs == null || ts > acc.lastRiddenEpochMs!!) {
                    acc.lastRiddenEpochMs = ts
                }
                segmentMatchedWindowsByLiftKey
                    .getOrPut(matchedTarget.key) { mutableListOf() }
                    .add(seg.startTimeEpochMs..seg.endTimeEpochMs)
            }

            // (b) Spatial TrackPoint-to-polyline overlap so uninterrupted multi-piste descents credit every piste skied
            val activePoints = input.trackPoints
                .asSequence()
                .filter { it.timestampEpochMs in minBound..maxBound }
                .sortedBy { it.timestampEpochMs }
                .toList()

            if (activePoints.isNotEmpty()) {
                val skiSegmentIds = skiSegments.mapTo(HashSet()) { it.id }
                val liftSegmentIds = liftSegments.mapTo(HashSet()) { it.id }
                val skiTimeWindows = skiSegments.map { it.startTimeEpochMs..it.endTimeEpochMs }
                val liftTimeWindows = liftSegments.map { it.startTimeEpochMs..it.endTimeEpochMs }

                val skiPoints = selectQualifyingPoints(
                    points = activePoints,
                    targetSegmentIds = skiSegmentIds,
                    targetTimeWindows = skiTimeWindows,
                    excludedSegmentIds = liftSegmentIds,
                    excludedTimeWindows = liftTimeWindows,
                    preferredState = ActivityState.SKIING,
                    hasAnySegments = activeSegments.isNotEmpty()
                )
                val liftPoints = selectQualifyingPoints(
                    points = activePoints,
                    targetSegmentIds = liftSegmentIds,
                    targetTimeWindows = liftTimeWindows,
                    excludedSegmentIds = skiSegmentIds,
                    excludedTimeWindows = skiTimeWindows,
                    preferredState = ActivityState.LIFT,
                    hasAnySegments = activeSegments.isNotEmpty()
                )

                if (skiPoints.isNotEmpty() && pisteTargets.isNotEmpty()) {
                    for (target in pisteTargets) {
                        val passes = detectSpatialPasses(
                            points = skiPoints,
                            target = target,
                            toleranceMeters = config.pisteMaxDistanceMeters,
                            minHits = config.minSpatialHits,
                            minSpanMeters = config.minSpatialSpanMeters,
                            maxGapMs = config.maxGapWithinPassMs
                        )
                        if (passes.isEmpty()) continue
                        val alreadyMatchedWindows = segmentMatchedWindowsByPisteKey[target.key].orEmpty()
                        val acc = pisteAccByKey[target.key] ?: continue
                        for (pass in passes) {
                            val overlapsSegmentMatch = alreadyMatchedWindows.any { win ->
                                rangesOverlap(pass.startEpochMs..pass.endEpochMs, win)
                            }
                            if (!overlapsSegmentMatch) {
                                acc.runCount += 1
                            }
                            if (pass.maxSpeedMps.isFinite() && pass.maxSpeedMps > acc.bestMaxSpeedMps) {
                                acc.bestMaxSpeedMps = pass.maxSpeedMps
                            }
                            if (acc.lastSkiedEpochMs == null || pass.endEpochMs > acc.lastSkiedEpochMs!!) {
                                acc.lastSkiedEpochMs = pass.endEpochMs
                            }
                        }
                    }
                }

                if (liftPoints.isNotEmpty() && liftTargets.isNotEmpty()) {
                    for (target in liftTargets) {
                        val passes = detectSpatialPasses(
                            points = liftPoints,
                            target = target,
                            toleranceMeters = config.liftMaxDistanceMeters,
                            minHits = config.minSpatialHits,
                            minSpanMeters = config.minSpatialSpanMeters,
                            maxGapMs = config.maxGapWithinPassMs
                        )
                        if (passes.isEmpty()) continue
                        val alreadyMatchedWindows = segmentMatchedWindowsByLiftKey[target.key].orEmpty()
                        val acc = liftAccByKey[target.key] ?: continue
                        for (pass in passes) {
                            val overlapsSegmentMatch = alreadyMatchedWindows.any { win ->
                                rangesOverlap(pass.startEpochMs..pass.endEpochMs, win)
                            }
                            if (!overlapsSegmentMatch) {
                                acc.rideCount += 1
                            }
                            if (acc.lastRiddenEpochMs == null || pass.endEpochMs > acc.lastRiddenEpochMs!!) {
                                acc.lastRiddenEpochMs = pass.endEpochMs
                            }
                        }
                    }
                }
            }
        }

        val pisteItems = logicalPistes.map { logical ->
            val acc = pisteAccByKey.getValue(logical.key)
            ResortPisteStatusItem(
                key = logical.key,
                displayName = logical.displayName,
                ref = logical.ref,
                rawDifficulty = logical.rawDifficulty,
                lengthMeters = logical.totalLengthMeters,
                osmFeatureIds = logical.osmFeatureIds,
                polylines = logical.polylines,
                isCompleted = acc.runCount > 0,
                runCount = acc.runCount,
                bestMaxSpeedMps = acc.bestMaxSpeedMps,
                lastSkiedEpochMs = acc.lastSkiedEpochMs
            )
        }.sortedWith(
            compareByDescending<ResortPisteStatusItem> { it.isCompleted }
                .thenByDescending { it.runCount }
                .thenComparator { a, b ->
                    compareNatural(
                        a.displayName ?: a.ref ?: a.key,
                        b.displayName ?: b.ref ?: b.key
                    )
                }
        )

        val liftItems = logicalLifts.map { logical ->
            val acc = liftAccByKey.getValue(logical.key)
            ResortLiftStatusItem(
                key = logical.key,
                displayName = logical.displayName,
                ref = logical.ref,
                aerialwayType = logical.aerialwayType,
                lengthMeters = logical.totalLengthMeters,
                osmFeatureIds = logical.osmFeatureIds,
                polylines = logical.polylines,
                isCompleted = acc.rideCount > 0,
                rideCount = acc.rideCount,
                lastRiddenEpochMs = acc.lastRiddenEpochMs
            )
        }.sortedWith(
            compareByDescending<ResortLiftStatusItem> { it.isCompleted }
                .thenByDescending { it.rideCount }
                .thenComparator { a, b ->
                    compareNatural(
                        a.displayName ?: a.ref ?: a.key,
                        b.displayName ?: b.ref ?: b.key
                    )
                }
        )

        val completedPistes = pisteItems.filter { it.isCompleted }
        val completedLifts = liftItems.filter { it.isCompleted }

        val totalPistesCount = pisteItems.size
        val completedPistesCount = completedPistes.size
        val pisteCompletionPct = if (totalPistesCount > 0) {
            (completedPistesCount * 100f) / totalPistesCount.toFloat()
        } else {
            0f
        }

        val totalLiftsCount = liftItems.size
        val completedLiftsCount = completedLifts.size
        val liftCompletionPct = if (totalLiftsCount > 0) {
            (completedLiftsCount * 100f) / totalLiftsCount.toFloat()
        } else {
            0f
        }

        val totalPisteDistanceMeters = pisteItems.sumOf { it.lengthMeters }
        val completedPisteDistanceMeters = completedPistes.sumOf { it.lengthMeters }

        val groupedByDifficulty = pisteItems.groupBy { it.rawDifficulty }
        val difficultyBreakdown = DIFFICULTY_ORDER.mapNotNull { diff ->
            val items = groupedByDifficulty[diff] ?: return@mapNotNull null
            if (items.isEmpty()) return@mapNotNull null
            val done = items.filter { it.isCompleted }
            DifficultyCompletionBucket(
                rawDifficulty = diff,
                completedCount = done.size,
                totalCount = items.size,
                completedDistanceMeters = done.sumOf { it.lengthMeters },
                totalDistanceMeters = items.sumOf { it.lengthMeters }
            )
        }

        val completedPisteFeatureIds = LinkedHashSet<String>()
        val unskiedPisteFeatureIds = LinkedHashSet<String>()
        for (piste in pisteItems) {
            if (piste.isCompleted) {
                completedPisteFeatureIds.addAll(piste.osmFeatureIds)
            } else {
                unskiedPisteFeatureIds.addAll(piste.osmFeatureIds)
            }
        }

        val resolvedResortName = resortName.trim().ifEmpty {
            dataset?.resortName?.trim().orEmpty()
        }

        return ResortCompletionSummary(
            resortName = resolvedResortName,
            selectedSeason = selectedSeason,
            availableSeasons = availableSeasons,
            completedPistesCount = completedPistesCount,
            totalPistesCount = totalPistesCount,
            pisteCompletionPct = pisteCompletionPct,
            completedLiftsCount = completedLiftsCount,
            totalLiftsCount = totalLiftsCount,
            liftCompletionPct = liftCompletionPct,
            completedPisteDistanceMeters = completedPisteDistanceMeters,
            totalPisteDistanceMeters = totalPisteDistanceMeters,
            difficultyBreakdown = difficultyBreakdown,
            pistes = pisteItems,
            lifts = liftItems,
            completedPisteFeatureIds = completedPisteFeatureIds,
            unskiedPisteFeatureIds = unskiedPisteFeatureIds
        )
    }

    private data class SpatialPass(
        val startEpochMs: Long,
        val endEpochMs: Long,
        val maxSpeedMps: Float
    )

    private fun detectSpatialPasses(
        points: List<TrackPoint>,
        target: IndexedLogicalTarget,
        toleranceMeters: Double,
        minHits: Int,
        minSpanMeters: Double,
        maxGapMs: Long
    ): List<SpatialPass> {
        val overallBounds = target.overallBounds ?: return emptyList()
        if (target.indexedPolylines.isEmpty() || points.isEmpty()) return emptyList()

        val midLat = (overallBounds.minLat + overallBounds.maxLat) * 0.5
        val cosLat = cos(Math.toRadians(midLat)).coerceAtLeast(0.1)
        val marginLat = toleranceMeters / METERS_PER_DEGREE_LAT
        val marginLon = toleranceMeters / (METERS_PER_DEGREE_LAT * cosLat)

        val passes = ArrayList<SpatialPass>()
        var hitCount = 0
        var passStartMs = 0L
        var lastHitMs = 0L
        var minHitLat = Double.POSITIVE_INFINITY
        var maxHitLat = Double.NEGATIVE_INFINITY
        var minHitLon = Double.POSITIVE_INFINITY
        var maxHitLon = Double.NEGATIVE_INFINITY
        var maxSpeed = 0f

        fun flushCurrentPass() {
            if (hitCount >= minHits) {
                val spanMeters = GeoMath.haversineDistanceMeters(
                    minHitLat,
                    minHitLon,
                    maxHitLat,
                    maxHitLon
                )
                if (spanMeters >= minSpanMeters) {
                    passes.add(
                        SpatialPass(
                            startEpochMs = passStartMs,
                            endEpochMs = lastHitMs,
                            maxSpeedMps = maxSpeed
                        )
                    )
                }
            }
            hitCount = 0
            minHitLat = Double.POSITIVE_INFINITY
            maxHitLat = Double.NEGATIVE_INFINITY
            minHitLon = Double.POSITIVE_INFINITY
            maxHitLon = Double.NEGATIVE_INFINITY
            maxSpeed = 0f
        }

        for (pt in points) {
            if (hitCount > 0 && (pt.timestampEpochMs - lastHitMs) > maxGapMs) {
                flushCurrentPass()
            }

            if (!overallBounds.containsWithMargin(pt.latitude, pt.longitude, marginLat, marginLon)) {
                continue
            }

            var isHit = false
            for (poly in target.indexedPolylines) {
                if (!poly.bounds.containsWithMargin(pt.latitude, pt.longitude, marginLat, marginLon)) {
                    continue
                }
                val dist = OsmPisteMatcher.distancePointToPolylineMeters(
                    pointLat = pt.latitude,
                    pointLon = pt.longitude,
                    polyline = poly.polyline
                )
                if (dist <= toleranceMeters) {
                    isHit = true
                    break
                }
            }

            if (isHit) {
                if (hitCount == 0) {
                    passStartMs = pt.timestampEpochMs
                }
                hitCount += 1
                lastHitMs = pt.timestampEpochMs
                if (pt.latitude < minHitLat) minHitLat = pt.latitude
                if (pt.latitude > maxHitLat) maxHitLat = pt.latitude
                if (pt.longitude < minHitLon) minHitLon = pt.longitude
                if (pt.longitude > maxHitLon) maxHitLon = pt.longitude
                if (pt.speedMps.isFinite() && pt.speedMps > maxSpeed) {
                    maxSpeed = pt.speedMps
                }
            }
        }
        flushCurrentPass()

        return passes
    }

    private fun selectQualifyingPoints(
        points: List<TrackPoint>,
        targetSegmentIds: Set<String>,
        targetTimeWindows: List<LongRange>,
        excludedSegmentIds: Set<String>,
        excludedTimeWindows: List<LongRange>,
        preferredState: ActivityState,
        hasAnySegments: Boolean
    ): List<TrackPoint> {
        return points.filter { pt ->
            val explicitSegId = pt.segmentId
            if (explicitSegId != null) {
                if (explicitSegId in targetSegmentIds) return@filter true
                if (explicitSegId in excludedSegmentIds) return@filter false
            }
            if (targetTimeWindows.any { pt.timestampEpochMs in it }) {
                return@filter true
            }
            if (excludedTimeWindows.any { pt.timestampEpochMs in it }) {
                return@filter false
            }
            if (pt.rawState == preferredState) {
                return@filter true
            }
            !hasAnySegments && preferredState == ActivityState.SKIING &&
                pt.rawState == ActivityState.UNKNOWN && pt.speedMps >= 1.5f
        }
    }

    private fun buildIndexedTargets(
        keys: List<String>,
        displayNames: List<String?>,
        refs: List<String?>,
        osmIdsList: List<Set<String>>,
        polylinesList: List<List<List<GeoCoordinate>>>
    ): List<IndexedLogicalTarget> {
        // Count how often each stripped descriptive name occurs so we only match bare descriptive
        // names when unambiguous across the resort.
        val descriptiveCounts = HashMap<String, Int>()
        val strippedNames = displayNames.mapIndexed { idx, name ->
            val stripped = extractDescriptiveName(name, refs[idx])?.let(::normalizeDisplayKey)
            if (stripped != null && stripped.length >= 3) {
                descriptiveCounts[stripped] = (descriptiveCounts[stripped] ?: 0) + 1
            }
            stripped
        }

        return keys.indices.map { idx ->
            val osmIds = osmIdsList[idx]
            val normIds = osmIds.mapNotNull(::normalizeOsmId).toSet()
            val matchNames = LinkedHashSet<String>()
            displayNames[idx]?.let(::normalizeDisplayKey)?.let(matchNames::add)
            val stripped = strippedNames[idx]
            if (stripped != null && descriptiveCounts[stripped] == 1) {
                matchNames.add(stripped)
            }

            val indexedPolys = polylinesList[idx].mapNotNull { line ->
                val b = computeBounds(line) ?: return@mapNotNull null
                IndexedPolyline(polyline = line, bounds = b)
            }
            val overallBounds = mergeBounds(indexedPolys.map { it.bounds })

            IndexedLogicalTarget(
                key = keys[idx],
                osmFeatureIds = osmIds,
                normalizedOsmIds = normIds,
                normalizedMatchNames = matchNames,
                overallBounds = overallBounds,
                indexedPolylines = indexedPolys
            )
        }
    }

    private fun matchSegmentToTarget(
        segment: SessionSegment,
        targets: List<IndexedLogicalTarget>
    ): IndexedLogicalTarget? {
        val segRawId = segment.osmFeatureId?.trim()?.takeIf { it.isNotEmpty() }
        val segNormId = normalizeOsmId(segRawId)
        if (segRawId != null || segNormId != null) {
            val idMatch = targets.firstOrNull { target ->
                (segRawId != null && segRawId in target.osmFeatureIds) ||
                    (segNormId != null && segNormId in target.normalizedOsmIds)
            }
            if (idMatch != null) return idMatch
        }

        val segNameNorm = segment.featureName?.let(::normalizeDisplayKey) ?: return null
        return targets.firstOrNull { target -> segNameNorm in target.normalizedMatchNames }
    }

    private fun deduplicateWaysByFeatureId(features: List<OsmFeature>): List<OsmFeature> {
        val seen = HashSet<String>(features.size)
        val result = ArrayList<OsmFeature>(features.size)
        for (f in features) {
            if (seen.add(f.osmFeatureId)) {
                result.add(f)
            }
        }
        return result
    }

    internal fun buildCanonicalDisplayLabel(ref: String?, displayName: String?): String? {
        val cleanRef = ref?.trim()?.takeIf { it.isNotEmpty() }
        val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            cleanRef != null && cleanName != null -> {
                if (cleanName.equals(cleanRef, ignoreCase = true)) {
                    cleanRef
                } else if (startsWithRefToken(cleanName, cleanRef)) {
                    cleanName
                } else {
                    "$cleanRef $cleanName"
                }
            }
            cleanName != null -> cleanName
            cleanRef != null -> cleanRef
            else -> null
        }
    }

    private fun extractDescriptiveName(displayName: String?, ref: String?): String? {
        val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val cleanRef = ref?.trim()?.takeIf { it.isNotEmpty() } ?: return cleanName
        if (cleanName.equals(cleanRef, ignoreCase = true)) return null
        if (!startsWithRefToken(cleanName, cleanRef)) return cleanName
        return cleanName.substring(cleanRef.length)
            .trimStart { ch ->
                ch.isWhitespace() || ch == '-' || ch == '–' || ch == '—' || ch == ':' || ch == '/'
            }
            .takeIf { it.isNotEmpty() }
    }

    private fun startsWithRefToken(text: String, ref: String): Boolean {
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

    internal fun normalizeDisplayKey(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, " ")

    private fun normalizeOsmId(rawId: String?): String? {
        val trimmed = rawId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return NUMERIC_ID_REGEX.find(trimmed)?.value ?: trimmed
    }

    private fun computePolylineLengthMeters(polyline: List<GeoCoordinate>): Double {
        if (polyline.size < 2) return 0.0
        var sum = 0.0
        for (i in 1 until polyline.size) {
            val a = polyline[i - 1]
            val b = polyline[i]
            sum += GeoMath.haversineDistanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
        }
        return sum
    }

    private fun computeBounds(polyline: List<GeoCoordinate>): FeatureBounds? {
        if (polyline.isEmpty()) return null
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (c in polyline) {
            if (c.latitude < minLat) minLat = c.latitude
            if (c.latitude > maxLat) maxLat = c.latitude
            if (c.longitude < minLon) minLon = c.longitude
            if (c.longitude > maxLon) maxLon = c.longitude
        }
        return FeatureBounds(minLat, maxLat, minLon, maxLon)
    }

    private fun mergeBounds(list: List<FeatureBounds>): FeatureBounds? {
        if (list.isEmpty()) return null
        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (b in list) {
            minLat = min(minLat, b.minLat)
            maxLat = max(maxLat, b.maxLat)
            minLon = min(minLon, b.minLon)
            maxLon = max(maxLon, b.maxLon)
        }
        return FeatureBounds(minLat, maxLat, minLon, maxLon)
    }

    private fun rangesOverlap(a: LongRange, b: LongRange): Boolean =
        a.first <= b.last && b.first <= a.last

    private fun compareNatural(a: String, b: String): Int {
        val tokensA = NATURAL_TOKEN_REGEX.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
        val tokensB = NATURAL_TOKEN_REGEX.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
        val count = min(tokensA.size, tokensB.size)
        for (i in 0 until count) {
            val ta = tokensA[i]
            val tb = tokensB[i]
            val na = ta.toLongOrNull()
            val nb = tb.toLongOrNull()
            val cmp = if (na != null && nb != null) {
                na.compareTo(nb)
            } else {
                ta.compareTo(tb)
            }
            if (cmp != 0) return cmp
        }
        return tokensA.size.compareTo(tokensB.size)
    }
}
