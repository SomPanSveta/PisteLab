package app.pistelab.android.domain.regional

import app.pistelab.android.domain.slovakia.AvalancheElevationRating
import app.pistelab.android.domain.slovakia.AvalancheProblem
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for standard EAWS CAAMLv6 JSON avalanche
 * bulletins (used by ALBINA / lawinen.report across Austria, Euregio Tirol–South Tyrol–Trentino,
 * and Horská služba ČR).
 *
 * Strictly SI units (`m` elevation thresholds) with zero `android.*` dependencies.
 */
object EawsCaamlv6AvalancheParser {

    /**
     * Parsed CAAMLv6 document with metadata preserved for downstream country-specific enrichers
     * (such as HS ČR `-CZ.raw.json` merging by `bulletinID`).
     */
    data class ParsedCaamlv6Document(
        val bulletinsByRegion: Map<String, RegionalAvalancheBulletin>,
        val bulletinIdsByRegion: Map<String, String> = emptyMap(),
        val detectedMainDate: String? = null
    )

    private data class RegionEntry(
        val regionCode: String,
        val regionName: String?
    )

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val BR_TAG_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("""\s+""")

    /**
     * Parses EAWS CAAMLv6 JSON into a region-code-indexed map of [RegionalAvalancheBulletin]s.
     *
     * @param caamlJson Raw CAAMLv6 JSON payload containing a top-level `bulletins` array.
     * @param statePrefixFilter Optional region-ID prefix filter (e.g. `"AT-07"`, `"AT-02"`) so
     * multi-state Euregio feeds do not leak neighbor states such as `IT-32`.
     * @param defaultLanguage Fallback ISO language code when a bulletin omits `lang`.
     */
    fun parseCaamlv6Bulletins(
        caamlJson: String,
        statePrefixFilter: String? = null,
        defaultLanguage: String = "en"
    ): Map<String, RegionalAvalancheBulletin> {
        return parseCaamlv6Document(
            caamlJson = caamlJson,
            statePrefixFilter = statePrefixFilter,
            defaultLanguage = defaultLanguage
        ).getOrNull()?.bulletinsByRegion.orEmpty()
    }

    /**
     * Parses EAWS CAAMLv6 JSON returning a [Result] with [ParsedCaamlv6Document] so callers can
     * distinguish malformed/empty payloads from valid documents and read `ALBINA.mainDate` or
     * per-region `bulletinID` mappings.
     */
    fun parseCaamlv6Document(
        caamlJson: String,
        statePrefixFilter: String? = null,
        defaultLanguage: String = "en"
    ): Result<ParsedCaamlv6Document> {
        val trimmed = caamlJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty EAWS CAAMLv6 JSON payload"))
        }

        val rootObj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { return Result.failure(it) }
        val bulletinsArr = rootObj["bulletins"]?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing 'bulletins' array in EAWS CAAMLv6 JSON"))

        val normalizedPrefix = statePrefixFilter?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        val normalizedDefaultLang = defaultLanguage.trim().lowercase(Locale.ROOT).ifEmpty { "en" }

        val byRegion = LinkedHashMap<String, RegionalAvalancheBulletin>()
        val bulletinIdsByRegion = LinkedHashMap<String, String>()
        var detectedMainDate: String? = null

        for (elem in bulletinsArr) {
            val bObj = elem as? JsonObject ?: continue

            val regions = extractRegions(bObj, normalizedPrefix)
            if (regions.isEmpty()) continue

            val bulletinId = bObj.stringField("bulletinID")
            val customDataObj = bObj["customData"] as? JsonObject
            val mainDate = (customDataObj?.get("ALBINA") as? JsonObject)?.stringField("mainDate")
            if (detectedMainDate == null && !mainDate.isNullOrBlank()) {
                detectedMainDate = mainDate
            }

            val language = bObj.stringField("lang")?.trim()?.lowercase(Locale.ROOT) ?: normalizedDefaultLang
            val publicationMs = parseIsoTimestamp(bObj.stringField("publicationTime"))

            val validTimeObj = bObj["validTime"] as? JsonObject
            val validFromMs = parseIsoTimestamp(validTimeObj?.stringField("startTime"))
            val validUntilMs = parseIsoTimestamp(validTimeObj?.stringField("endTime"))

            val ratings = parseDangerRatings(bObj["dangerRatings"] as? JsonArray)
            val maxDanger = ratings.maxOfOrNull { it.dangerLevel }?.coerceIn(0, 5) ?: 0
            val problemsArr = bObj["avalancheProblems"] as? JsonArray
            val problems = parseProblems(problemsArr)

            val activityObj = bObj["avalancheActivity"] as? JsonObject
            val snowpackObj = bObj["snowpackStructure"] as? JsonObject

            val slfFallbackHighlights = extractFirstProblemCoreZoneText(problemsArr)
            val slfFallbackActivityComment = extractFirstProblemComment(problemsArr)

            val highlights = bObj.stringField("highlights")?.cleanText()
                ?: activityObj?.stringField("highlights")?.cleanText()
                ?: snowpackObj?.stringField("highlights")?.cleanText()
                ?: slfFallbackHighlights
            val activityComment = activityObj?.stringField("comment")?.cleanText()
                ?: slfFallbackActivityComment
            val snowpackComment = snowpackObj?.stringField("comment")?.cleanText()

            val (tendency, rawTendencyComment) = parseCaamlTendency(bObj["tendency"])
            val lwdDangerPatterns = extractLwdTyrolDangerPatterns(customDataObj)
            val tendencyComment = appendDangerPatterns(rawTendencyComment, lwdDangerPatterns)

            for (region in regions) {
                val existing = byRegion[region.regionCode]
                if (existing != null &&
                    existing.language == normalizedDefaultLang &&
                    language != normalizedDefaultLang
                ) {
                    continue
                }

                byRegion[region.regionCode] = RegionalAvalancheBulletin(
                    regionCode = region.regionCode,
                    maxDangerLevel = maxDanger,
                    ratings = ratings,
                    problems = problems,
                    tendency = tendency,
                    tendencyComment = tendencyComment,
                    highlights = highlights,
                    activityComment = activityComment,
                    snowpackComment = snowpackComment,
                    validFromEpochMs = validFromMs,
                    validUntilEpochMs = validUntilMs,
                    reportedAtEpochMs = publicationMs,
                    language = language,
                    regionName = region.regionName
                )
                if (bulletinId != null) {
                    bulletinIdsByRegion[region.regionCode] = bulletinId
                }
            }
        }

        if (byRegion.isEmpty()) {
            return Result.failure(IllegalArgumentException("No regional bulletins found in EAWS CAAMLv6 JSON"))
        }

        return Result.success(
            ParsedCaamlv6Document(
                bulletinsByRegion = byRegion,
                bulletinIdsByRegion = bulletinIdsByRegion,
                detectedMainDate = detectedMainDate
            )
        )
    }

    private fun extractRegions(
        bulletinObj: JsonObject,
        statePrefixFilter: String?
    ): List<RegionEntry> {
        val regionsArr = bulletinObj["regions"] as? JsonArray ?: return emptyList()
        val seen = LinkedHashMap<String, RegionEntry>()
        for (elem in regionsArr) {
            val obj = elem as? JsonObject ?: continue
            val code = obj.stringField("regionID")?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
                ?: continue
            if (statePrefixFilter != null && !code.startsWith(statePrefixFilter)) {
                continue
            }
            val name = obj.stringField("name")?.cleanText()
            val existing = seen[code]
            if (existing == null || (existing.regionName == null && name != null)) {
                seen[code] = RegionEntry(regionCode = code, regionName = name)
            }
        }
        return seen.values.toList()
    }

    private fun extractLwdTyrolDangerPatterns(customDataObj: JsonObject?): List<String> {
        val lwdObj = customDataObj?.get("LWD_Tyrol") as? JsonObject ?: return emptyList()
        val arr = lwdObj["dangerPatterns"] as? JsonArray ?: return emptyList()
        return parseDangerPatternCodes(arr)
    }

    internal fun parseDangerPatternCodes(arr: JsonArray?): List<String> {
        if (arr == null || arr.isEmpty()) return emptyList()
        return arr.mapNotNull { elem ->
            when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.trim()?.uppercase(Locale.ROOT)
                is JsonObject -> elem.stringField("type")?.trim()?.uppercase(Locale.ROOT)
                else -> null
            }?.takeIf { it.isNotEmpty() }
        }.distinct()
    }

    private fun appendDangerPatterns(baseComment: String?, dangerPatterns: List<String>): String? {
        if (dangerPatterns.isEmpty()) return baseComment
        val dpText = dangerPatterns.joinToString(", ")
        return if (baseComment.isNullOrBlank()) {
            dpText
        } else {
            "$baseComment · $dpText"
        }
    }

    private fun parseDangerRatings(ratingsArr: JsonArray?): List<AvalancheElevationRating> {
        if (ratingsArr == null || ratingsArr.isEmpty()) return emptyList()
        val parsed = ArrayList<AvalancheElevationRating>(ratingsArr.size)
        for (elem in ratingsArr) {
            val obj = elem as? JsonObject ?: continue
            val rawLevel = obj.stringField("mainValue") ?: continue
            val level = parseDangerLevel(rawLevel) ?: continue
            val (bandKind, thresholdM) = parseElevationBand(obj["elevation"] as? JsonObject)
            parsed.add(
                AvalancheElevationRating(
                    dangerLevel = level,
                    bandKind = bandKind,
                    thresholdMeters = thresholdM
                )
            )
        }
        val deduplicated = LinkedHashMap<Pair<ElevationBandKind, Int?>, AvalancheElevationRating>()
        for (rating in parsed) {
            val key = rating.bandKind to rating.thresholdMeters
            val existing = deduplicated[key]
            if (existing == null || rating.dangerLevel > existing.dangerLevel) {
                deduplicated[key] = rating
            }
        }
        return deduplicated.values.sortedWith(
            compareBy<AvalancheElevationRating> {
                when (it.bandKind) {
                    ElevationBandKind.ABOVE_METERS, ElevationBandKind.ABOVE_TREELINE -> 0
                    ElevationBandKind.ALL -> 1
                    ElevationBandKind.BELOW_METERS, ElevationBandKind.BELOW_TREELINE -> 2
                }
            }.thenByDescending { it.dangerLevel }
        )
    }

    private fun parseProblems(problemsArr: JsonArray?): List<AvalancheProblem> {
        if (problemsArr == null || problemsArr.isEmpty()) return emptyList()
        val out = ArrayList<AvalancheProblem>(problemsArr.size)
        for (elem in problemsArr) {
            val obj = elem as? JsonObject ?: continue
            val rawType = obj.stringField("problemType") ?: continue
            val type = mapProblemType(rawType) ?: continue
            val aspects = (obj["aspects"] as? JsonArray)
                ?.mapNotNull { aspectElem ->
                    mapAspect((aspectElem as? JsonPrimitive)?.contentOrNull)
                }
                ?.toCollection(LinkedHashSet())
                ?: emptySet()
            val (bandKind, thresholdM) = parseElevationBand(obj["elevation"] as? JsonObject)
            out.add(
                AvalancheProblem(
                    type = type,
                    aspects = aspects,
                    bandKind = bandKind,
                    thresholdMeters = thresholdM
                )
            )
        }
        return out
    }

    private fun parseElevationBand(elevationObj: JsonObject?): Pair<ElevationBandKind, Int?> {
        if (elevationObj == null) return ElevationBandKind.ALL to null
        val lowerRaw = elevationObj.stringField("lowerBound")?.trim()?.lowercase(Locale.ROOT)
        val upperRaw = elevationObj.stringField("upperBound")?.trim()?.lowercase(Locale.ROOT)

        if (lowerRaw == "treeline" && (upperRaw == null || upperRaw == "treeline")) {
            return ElevationBandKind.ABOVE_TREELINE to null
        }
        if (upperRaw == "treeline" && lowerRaw == null) {
            return ElevationBandKind.BELOW_TREELINE to null
        }

        val lowerM = lowerRaw?.toIntOrNull()
        val upperM = upperRaw?.toIntOrNull()
        return when {
            lowerM != null && upperM == null -> ElevationBandKind.ABOVE_METERS to lowerM
            upperM != null && lowerM == null -> ElevationBandKind.BELOW_METERS to upperM
            lowerM == 0 && upperM != null && upperM > 0 -> ElevationBandKind.BELOW_METERS to upperM
            lowerM != null && lowerM > 0 && upperM != null && upperM >= lowerM -> ElevationBandKind.ABOVE_METERS to lowerM
            else -> ElevationBandKind.ALL to null
        }
    }

    private fun parseCaamlTendency(tendencyElem: JsonElement?): Pair<AvalancheTendency, String?> {
        return when (tendencyElem) {
            is JsonArray -> {
                for (elem in tendencyElem) {
                    val obj = elem as? JsonObject ?: continue
                    val parsed = parseTendencyObject(obj)
                    if (parsed.first != AvalancheTendency.UNKNOWN || parsed.second != null) {
                        return parsed
                    }
                }
                AvalancheTendency.UNKNOWN to null
            }
            is JsonObject -> parseTendencyObject(tendencyElem)
            else -> AvalancheTendency.UNKNOWN to null
        }
    }

    private fun parseTendencyObject(obj: JsonObject): Pair<AvalancheTendency, String?> {
        val type = parseTendencyType(obj.stringField("tendencyType"))
        val comment = obj.stringField("highlights")?.cleanText()
            ?: obj.stringField("comment")?.cleanText()
        return type to comment
    }

    private fun parseDangerLevel(raw: String): Int? {
        raw.trim().toIntOrNull()?.let { return it.coerceIn(0, 5) }
        return when (raw.trim().lowercase(Locale.ROOT).replace('-', '_').replace(' ', '_')) {
            "no_snow", "no_rating" -> 0
            "low" -> 1
            "moderate" -> 2
            "considerable" -> 3
            "high" -> 4
            "very_high" -> 5
            else -> null
        }
    }

    private fun mapProblemType(raw: String): AvalancheProblemType? {
        val norm = raw.trim().lowercase(Locale.ROOT).replace('_', ' ').replace('-', ' ')
        return when {
            norm.contains("new snow") -> AvalancheProblemType.NEW_SNOW
            norm.contains("wind") || norm.contains("drifting") -> AvalancheProblemType.WIND_SLAB
            norm.contains("persistent") || norm.contains("old snow") -> AvalancheProblemType.PERSISTENT_WEAK_LAYERS
            norm.contains("wet snow") -> AvalancheProblemType.WET_SNOW
            norm.contains("gliding") -> AvalancheProblemType.GLIDING_SNOW
            norm.contains("cornice") -> AvalancheProblemType.CORNICE
            norm.contains("favourable") || norm.contains("favorable") || norm.contains("no distinct") ->
                AvalancheProblemType.FAVOURABLE_SITUATION
            else -> null
        }
    }

    private fun mapAspect(raw: String?): CompassAspect? {
        return when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "N" -> CompassAspect.N
            "NE" -> CompassAspect.NE
            "E" -> CompassAspect.E
            "SE" -> CompassAspect.SE
            "S" -> CompassAspect.S
            "SW" -> CompassAspect.SW
            "W" -> CompassAspect.W
            "NW" -> CompassAspect.NW
            else -> null
        }
    }

    private fun parseTendencyType(raw: String?): AvalancheTendency {
        val norm = raw?.trim()?.lowercase(Locale.ROOT) ?: return AvalancheTendency.UNKNOWN
        return when {
            norm.contains("decreas") -> AvalancheTendency.DECREASING
            norm.contains("increas") -> AvalancheTendency.INCREASING
            norm.contains("steady") || norm.contains("stable") -> AvalancheTendency.STEADY
            else -> AvalancheTendency.UNKNOWN
        }
    }

    private fun parseIsoTimestamp(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

    private fun extractFirstProblemCoreZoneText(problemsArr: JsonArray?): String? {
        if (problemsArr == null || problemsArr.isEmpty()) return null
        for (elem in problemsArr) {
            val obj = elem as? JsonObject ?: continue
            val chCustom = (obj["customData"] as? JsonObject)?.get("CH") as? JsonObject ?: continue
            val text = chCustom.stringField("coreZoneText")?.cleanText()
            if (text != null) return text
        }
        return null
    }

    private fun extractFirstProblemComment(problemsArr: JsonArray?): String? {
        if (problemsArr == null || problemsArr.isEmpty()) return null
        for (elem in problemsArr) {
            val obj = elem as? JsonObject ?: continue
            val text = obj.stringField("comment")?.cleanText()
            if (text != null) return text
        }
        return null
    }

    private fun String.cleanText(): String? =
        BR_TAG_REGEX.replace(this, " ")
            .replace(HTML_TAG_REGEX, " ")
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .trim()
            .replace(WHITESPACE_REGEX, " ")
            .takeIf { it.isNotEmpty() }

    private val HTML_TAG_REGEX = Regex("<[^>]+>")
}
