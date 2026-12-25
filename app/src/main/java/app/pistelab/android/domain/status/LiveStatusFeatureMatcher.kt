package app.pistelab.android.domain.status

import app.pistelab.android.domain.common.TextNormalizer
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin fuzzy / normalized name + ref + token-overlap matcher linking [LiveFacilityStatus]
 * entries onto [OsmFeature]s in an [OsmAreaDataset] (and supporting Tap-to-Inspect lookup).
 *
 * Zero `android.*` dependencies.
 */
object LiveStatusFeatureMatcher {

    const val MIN_MATCH_SCORE: Float = 0.56f
    private const val MAX_NORMALIZED_ENTRY_CACHE_SIZE: Int = 4_096

    private val PAREN_SUFFIX_REGEX = Regex("""\([^)]{2,40}\)""")
    private val LEADING_REF_REGEX = Regex("""^([a-z]{0,2}\d{1,3}[a-z]?)(?:\s+|$)""")
    private val SINGLE_LETTER_REF_REGEX = Regex("""^([A-Z])(?:\s+|[-–—]\s*)(?=[\p{Lu}\d])""")

    // Generic ski facility words stripped when computing semantic token overlap
    private val GENERIC_STOPWORDS = setOf(
        "lift",
        "chair",
        "chairlift",
        "gondola",
        "cable",
        "car",
        "cableway",
        "express",
        "quad",
        "sixpack",
        "drag",
        "platter",
        "carpet",
        "bahn",
        "seilbahn",
        "sesselbahn",
        "gondelbahn",
        "kabinenbahn",
        "sessellift",
        "schlepplift",
        "ubungslift",
        "uebungslift",
        "lanovka",
        "vlek",
        "kabinka",
        "piste",
        "slope",
        "trail",
        "run",
        "abfahrt",
        "talabfahrt",
        "zjazdovka",
        "sjezdovka",
        "trasa",
        "ski",
        "the",
        "der",
        "die",
        "das",
        "de",
        "la",
        "le",
        "les",
        "il",
        "del"
    )

    private data class EntryCacheKey(
        val rawName: String,
        val rawRef: String
    )

    private data class NormalizedCandidate(
        val fullNormalized: String,
        val explicitOrLeadingRef: String?,
        val descriptiveNormalized: String,
        val meaningfulTokens: Set<String>
    )

    private class PreparedFacilitiesIndex(
        val sourceFacilities: List<LiveFacilityStatus>,
        val sourceSize: Int,
        val firstFacility: LiveFacilityStatus?,
        val lastFacility: LiveFacilityStatus?,
        val hasActiveFacilities: Boolean,
        val wayIdFacilitiesByKind: Map<OsmFeatureKind, Map<Long, LiveFacilityStatus>>,
        val wayIdFacilitiesAnyKind: Map<Long, LiveFacilityStatus>,
        val candidatesByKind: Map<OsmFeatureKind, List<Pair<LiveFacilityStatus, NormalizedCandidate>>>,
        val exactFullNormByKind: Map<OsmFeatureKind, Map<String, LiveFacilityStatus>>,
        val refCountsByKind: Map<OsmFeatureKind, Map<String, Int>>
    )

    private val normalizedEntryCache = ConcurrentHashMap<EntryCacheKey, NormalizedCandidate>(512)

    @Volatile
    private var lastPreparedIndex: PreparedFacilitiesIndex? = null

    private fun prepareFacilitiesIndex(facilities: List<LiveFacilityStatus>): PreparedFacilitiesIndex {
        val cached = lastPreparedIndex
        if (cached != null &&
            cached.sourceFacilities === facilities &&
            cached.sourceSize == facilities.size &&
            cached.firstFacility === facilities.firstOrNull() &&
            cached.lastFacility === facilities.lastOrNull()
        ) {
            return cached
        }

        val activeFacilities = ArrayList<LiveFacilityStatus>(facilities.size)
        for (f in facilities) {
            if (f.status != OperationalStatus.UNKNOWN) {
                activeFacilities.add(f)
            }
        }
        if (activeFacilities.isEmpty()) {
            val emptyIdx = PreparedFacilitiesIndex(
                sourceFacilities = facilities,
                sourceSize = facilities.size,
                firstFacility = facilities.firstOrNull(),
                lastFacility = facilities.lastOrNull(),
                hasActiveFacilities = false,
                wayIdFacilitiesByKind = emptyMap(),
                wayIdFacilitiesAnyKind = emptyMap(),
                candidatesByKind = emptyMap(),
                exactFullNormByKind = emptyMap(),
                refCountsByKind = emptyMap()
            )
            lastPreparedIndex = emptyIdx
            return emptyIdx
        }

        val wayIdFacilitiesByKind = HashMap<OsmFeatureKind, HashMap<Long, LiveFacilityStatus>>(2)
        val wayIdFacilitiesAnyKind = HashMap<Long, LiveFacilityStatus>()
        val candidatesByKind =
            HashMap<OsmFeatureKind, MutableList<Pair<LiveFacilityStatus, NormalizedCandidate>>>(2)
        val exactFullNormByKind = HashMap<OsmFeatureKind, HashMap<String, LiveFacilityStatus>>(2)
        val refCountsByKind = HashMap<OsmFeatureKind, HashMap<String, Int>>(2)

        for (facility in activeFacilities) {
            if (facility.osmWayIds.isNotEmpty()) {
                val kindWayMap = wayIdFacilitiesByKind.getOrPut(facility.kind) { HashMap() }
                for (wayId in facility.osmWayIds) {
                    kindWayMap.putIfAbsent(wayId, facility)
                    wayIdFacilitiesAnyKind.putIfAbsent(wayId, facility)
                }
            }

            val norm = normalizeEntryCached(rawName = facility.name, rawRef = facility.ref)
            candidatesByKind.getOrPut(facility.kind) { ArrayList() }.add(facility to norm)

            if (norm.fullNormalized.isNotEmpty()) {
                exactFullNormByKind
                    .getOrPut(facility.kind) { HashMap() }
                    .putIfAbsent(norm.fullNormalized, facility)
            }

            val ref = norm.explicitOrLeadingRef
            if (ref != null) {
                val counts = refCountsByKind.getOrPut(facility.kind) { HashMap() }
                counts[ref] = (counts[ref] ?: 0) + 1
            }
        }

        val built = PreparedFacilitiesIndex(
            sourceFacilities = facilities,
            sourceSize = facilities.size,
            firstFacility = facilities.firstOrNull(),
            lastFacility = facilities.lastOrNull(),
            hasActiveFacilities = true,
            wayIdFacilitiesByKind = wayIdFacilitiesByKind,
            wayIdFacilitiesAnyKind = wayIdFacilitiesAnyKind,
            candidatesByKind = candidatesByKind,
            exactFullNormByKind = exactFullNormByKind,
            refCountsByKind = refCountsByKind
        )
        lastPreparedIndex = built
        return built
    }

    fun matchDataset(
        dataset: OsmAreaDataset,
        facilities: List<LiveFacilityStatus>,
        minScore: Float = MIN_MATCH_SCORE
    ): List<MatchedOsmStatusFeature> {
        if (dataset.features.isEmpty() || facilities.isEmpty()) return emptyList()

        val index = prepareFacilitiesIndex(facilities)
        if (!index.hasActiveFacilities) return emptyList()

        val matches = ArrayList<MatchedOsmStatusFeature>()
        val seenFeatureIds = HashSet<String>(dataset.features.size)

        for (feature in dataset.features) {
            if (!seenFeatureIds.add(feature.osmFeatureId)) continue

            // Priority 0: deterministic OSM Way ID match (overrides fuzzy name/ref matching)
            val featureWayId = extractOsmWayId(feature.osmFeatureId)
            if (featureWayId != null && index.wayIdFacilitiesAnyKind.isNotEmpty()) {
                val wayMatched = index.wayIdFacilitiesByKind[feature.kind]?.get(featureWayId)
                    ?: index.wayIdFacilitiesAnyKind[featureWayId]
                if (wayMatched != null) {
                    matches.add(
                        MatchedOsmStatusFeature(
                            osmFeature = feature,
                            facilityStatus = wayMatched,
                            matchScore = 1.0f
                        )
                    )
                    continue
                }
            }

            val candidates = index.candidatesByKind[feature.kind]
            if (candidates.isNullOrEmpty()) continue

            val osmNorm = normalizeEntryCached(rawName = feature.displayName, rawRef = feature.ref)
            if (osmNorm.fullNormalized.isEmpty() && osmNorm.explicitOrLeadingRef == null) continue

            // O(1) exact fullNormalized match fast-path (1.0f is the theoretical maximum score)
            if (osmNorm.fullNormalized.isNotEmpty() && 1.0f >= minScore) {
                val exactMatch = index.exactFullNormByKind[feature.kind]?.get(osmNorm.fullNormalized)
                if (exactMatch != null) {
                    matches.add(
                        MatchedOsmStatusFeature(
                            osmFeature = feature,
                            facilityStatus = exactMatch,
                            matchScore = 1.0f
                        )
                    )
                    continue
                }
            }

            val refCounts = index.refCountsByKind[feature.kind].orEmpty()
            var bestFacility: LiveFacilityStatus? = null
            var bestScore = 0f

            for ((facility, facilityNorm) in candidates) {
                val isUniqueFeedRef = facilityNorm.explicitOrLeadingRef != null &&
                    (refCounts[facilityNorm.explicitOrLeadingRef] ?: 0) == 1
                val score = scoreMatch(
                    osm = osmNorm,
                    facility = facilityNorm,
                    isUniqueFeedRef = isUniqueFeedRef
                )
                if (score >= minScore && score > bestScore + 1e-4f) {
                    bestScore = score
                    bestFacility = facility
                }
            }

            if (bestFacility != null) {
                matches.add(
                    MatchedOsmStatusFeature(
                        osmFeature = feature,
                        facilityStatus = bestFacility,
                        matchScore = bestScore
                    )
                )
            }
        }

        return matches
    }

    /**
     * Direct feature-level status lookup for Tap-to-Inspect on PMTiles or local OSM map features.
     */
    fun findBestStatusMatch(
        kind: OsmFeatureKind,
        rawName: String?,
        rawRef: String?,
        facilities: List<LiveFacilityStatus>,
        minScore: Float = MIN_MATCH_SCORE,
        osmFeatureId: String? = null
    ): LiveFacilityStatus? {
        if (facilities.isEmpty()) return null

        val index = prepareFacilitiesIndex(facilities)
        if (!index.hasActiveFacilities) return null

        // Priority 0: deterministic OSM Way ID match when osmFeatureId is available
        val wayId = extractOsmWayId(osmFeatureId)
        if (wayId != null && index.wayIdFacilitiesAnyKind.isNotEmpty()) {
            val exactKindMatch = index.wayIdFacilitiesByKind[kind]?.get(wayId)
                ?: index.wayIdFacilitiesAnyKind[wayId]
            if (exactKindMatch != null) return exactKindMatch
        }

        val candidates = index.candidatesByKind[kind]
        if (candidates.isNullOrEmpty()) return null

        val targetNorm = normalizeEntryCached(rawName = rawName, rawRef = rawRef)
        if (targetNorm.fullNormalized.isEmpty() && targetNorm.explicitOrLeadingRef == null) return null

        if (targetNorm.fullNormalized.isNotEmpty() && 1.0f >= minScore) {
            index.exactFullNormByKind[kind]?.get(targetNorm.fullNormalized)?.let { return it }
        }

        val refCounts = index.refCountsByKind[kind].orEmpty()
        var best: LiveFacilityStatus? = null
        var bestScore = 0f

        for ((facility, facilityNorm) in candidates) {
            val isUniqueFeedRef = facilityNorm.explicitOrLeadingRef != null &&
                (refCounts[facilityNorm.explicitOrLeadingRef] ?: 0) == 1
            val score = scoreMatch(
                osm = targetNorm,
                facility = facilityNorm,
                isUniqueFeedRef = isUniqueFeedRef
            )
            if (score >= minScore && score > bestScore + 1e-4f) {
                bestScore = score
                best = facility
            }
        }
        return best
    }

    internal fun extractOsmWayId(rawOsmFeatureId: String?): Long? {
        val trimmed = rawOsmFeatureId?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val numericPart = when {
            trimmed.startsWith("way/", ignoreCase = true) -> trimmed.substring(4)
            trimmed.all { it.isDigit() } -> trimmed
            else -> return null
        }
        return numericPart.toLongOrNull()?.takeIf { it > 0L }
    }

    internal fun normalizeText(raw: String?): String =
        if (raw.isNullOrBlank()) "" else TextNormalizer.normalizeAlphanumeric(raw)

    private fun normalizeEntryCached(rawName: String?, rawRef: String?): NormalizedCandidate {
        val nameKey = rawName?.trim().orEmpty()
        val refKey = rawRef?.trim().orEmpty()
        val cacheKey = EntryCacheKey(nameKey, refKey)
        normalizedEntryCache[cacheKey]?.let { return it }

        val computed = normalizeEntry(nameKey, refKey)
        if (normalizedEntryCache.size >= MAX_NORMALIZED_ENTRY_CACHE_SIZE) {
            normalizedEntryCache.clear()
        }
        normalizedEntryCache[cacheKey] = computed
        return computed
    }

    private fun normalizeEntry(trimmedRawName: String, trimmedRawRef: String): NormalizedCandidate {
        val strippedParenName = if ('(' in trimmedRawName) {
            PAREN_SUFFIX_REGEX.replace(trimmedRawName, " ").trim().ifEmpty { trimmedRawName }
        } else {
            trimmedRawName
        }
        val normName = normalizeText(strippedParenName)
        val normExplicitRef = if (trimmedRawRef.isNotEmpty()) {
            normalizeText(trimmedRawRef).replace(" ", "").takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val singleLetterPrefixRef = if (normExplicitRef == null &&
            strippedParenName.length >= 3 &&
            strippedParenName[0] in 'A'..'Z'
        ) {
            SINGLE_LETTER_REF_REGEX.find(strippedParenName)?.groupValues?.getOrNull(1)
                ?.lowercase(Locale.ROOT)
        } else {
            null
        }

        val fullNormalized = when {
            normExplicitRef != null && normName.isNotEmpty() -> {
                if (normName == normExplicitRef || normName.startsWith("$normExplicitRef ")) {
                    normName
                } else {
                    "$normExplicitRef $normName"
                }
            }
            normName.isNotEmpty() -> normName
            normExplicitRef != null -> normExplicitRef
            else -> ""
        }

        val detectedRef = normExplicitRef
            ?: if (fullNormalized.any { it.isDigit() }) {
                LEADING_REF_REGEX.find(fullNormalized)?.groupValues?.getOrNull(1)
                    ?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            ?: singleLetterPrefixRef

        val descriptive = when {
            detectedRef == null -> fullNormalized
            fullNormalized == detectedRef -> ""
            fullNormalized.startsWith("$detectedRef ") -> fullNormalized.removePrefix("$detectedRef ").trim()
            else -> fullNormalized
        }

        val tokens = if (descriptive.isEmpty()) {
            emptySet()
        } else {
            val set = LinkedHashSet<String>(4)
            var start = 0
            val len = descriptive.length
            while (start < len) {
                val spaceIdx = descriptive.indexOf(' ', start)
                val end = if (spaceIdx < 0) len else spaceIdx
                if (end - start >= 2) {
                    val token = descriptive.substring(start, end)
                    if (token !in GENERIC_STOPWORDS) {
                        set.add(token)
                    }
                }
                if (spaceIdx < 0) break
                start = spaceIdx + 1
            }
            set
        }

        return NormalizedCandidate(
            fullNormalized = fullNormalized,
            explicitOrLeadingRef = detectedRef,
            descriptiveNormalized = descriptive,
            meaningfulTokens = tokens
        )
    }

    private fun scoreMatch(
        osm: NormalizedCandidate,
        facility: NormalizedCandidate,
        isUniqueFeedRef: Boolean = false
    ): Float {
        // 1. Exact full normalized name match (including ref if present)
        if (osm.fullNormalized.isNotEmpty() && osm.fullNormalized == facility.fullNormalized) {
            return 1.0f
        }

        // 2. Exact descriptive name match (e.g. "1a Pretekarska" vs "Pretekarska")
        if (osm.descriptiveNormalized.length >= 3 &&
            osm.descriptiveNormalized == facility.descriptiveNormalized
        ) {
            // If both specify DIFFERENT explicit refs (e.g. "1a Chopok" vs "2b Chopok"), penalize!
            val bothRefsPresent = osm.explicitOrLeadingRef != null && facility.explicitOrLeadingRef != null
            return if (bothRefsPresent && osm.explicitOrLeadingRef != facility.explicitOrLeadingRef) {
                0.50f
            } else {
                0.95f
            }
        }

        val refMatched = osm.explicitOrLeadingRef != null &&
            facility.explicitOrLeadingRef != null &&
            osm.explicitOrLeadingRef == facility.explicitOrLeadingRef

        val refConflict = osm.explicitOrLeadingRef != null &&
            facility.explicitOrLeadingRef != null &&
            osm.explicitOrLeadingRef != facility.explicitOrLeadingRef

        // 3. Token overlap & soft fuzzy token similarity
        val tokenScore = computeTokenOverlapScore(osm.meaningfulTokens, facility.meaningfulTokens)

        // 4. Exact ref match handling
        if (refMatched) {
            return when {
                tokenScore >= 0.5f -> 0.94f
                osm.meaningfulTokens.isEmpty() || facility.meaningfulTokens.isEmpty() -> 0.86f
                tokenScore > 0f -> 0.82f
                else -> {
                    // Both have non-empty descriptive names that share zero tokens (e.g. "1 Panorama" vs "1 Turisticka").
                    // Still allow ref-only match ONLY if ref has an alpha prefix/suffix like "A1" or "1a",
                    // avoiding accidental cross-sector numeric collisions when names clearly disagree.
                    val hasAlpha = osm.explicitOrLeadingRef!!.any { it.isLetter() }
                    when {
                        hasAlpha -> 0.72f
                        isUniqueFeedRef -> 0.64f
                        else -> 0.45f
                    }
                }
            }
        }

        if (refConflict) {
            // Explicit conflicting refs like "A1 Priehyba" vs "A2 Priehyba" must NOT match
            return tokenScore * 0.45f
        }

        // 5. Substring containment on meaningful descriptive names
        if (osm.descriptiveNormalized.length >= 4 && facility.descriptiveNormalized.length >= 4) {
            val shorter = min(osm.descriptiveNormalized.length, facility.descriptiveNormalized.length)
            val longer = max(osm.descriptiveNormalized.length, facility.descriptiveNormalized.length)
            if (osm.descriptiveNormalized.contains(facility.descriptiveNormalized) ||
                facility.descriptiveNormalized.contains(osm.descriptiveNormalized)
            ) {
                val lengthRatio = shorter.toFloat() / longer.toFloat()
                return (0.72f + 0.16f * lengthRatio).coerceAtMost(0.88f)
            }
        }

        return tokenScore
    }

    private fun computeTokenOverlapScore(tokensA: Set<String>, tokensB: Set<String>): Float {
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f

        var matchedWeight = 0f
        val usedB = HashSet<String>()

        for (a in tokensA) {
            if (a in tokensB && usedB.add(a)) {
                matchedWeight += 1.0f
                continue
            }
            // Fuzzy prefix or edit-distance <= 1 match for tokens length >= 5 (e.g. inflection / typo)
            if (a.length >= 5) {
                val fuzzyPartner = tokensB.firstOrNull { b ->
                    b !in usedB && b.length >= 5 && isSoftTokenMatch(a, b)
                }
                if (fuzzyPartner != null && usedB.add(fuzzyPartner)) {
                    matchedWeight += 0.85f
                }
            }
        }

        if (matchedWeight <= 0f) return 0f

        val minSize = min(tokensA.size, tokensB.size).toFloat()
        val unionSize = (tokensA.size + tokensB.size - matchedWeight).coerceAtLeast(1f)
        val overlapCoeff = matchedWeight / minSize
        val jaccard = matchedWeight / unionSize

        // Weighted blend: rewards strong overlap when one side has extra station suffix tokens
        return (0.60f * overlapCoeff + 0.40f * jaccard).coerceIn(0f, 0.90f)
    }

    private fun isSoftTokenMatch(a: String, b: String): Boolean {
        if (a.startsWith(b) || b.startsWith(a)) {
            return abs(a.length - b.length) <= 3
        }
        if (abs(a.length - b.length) > 1) return false
        return levenshteinAtMostOne(a, b)
    }

    private fun levenshteinAtMostOne(a: String, b: String): Boolean {
        val lenA = a.length
        val lenB = b.length
        if (abs(lenA - lenB) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < lenA && j < lenB) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                when {
                    lenA > lenB -> i++
                    lenB > lenA -> j++
                    else -> {
                        i++
                        j++
                    }
                }
            }
        }
        if (i < lenA || j < lenB) edits++
        return edits <= 1
    }
}
