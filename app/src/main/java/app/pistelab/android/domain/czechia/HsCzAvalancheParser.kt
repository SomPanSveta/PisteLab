package app.pistelab.android.domain.czechia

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
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Complete Horská služba ČR / EAWS daily avalanche bulletin snapshot covering Czech avalanche
 * regions (`CZ-04` Krkonoše, `CZ-06` Jeseníky, `CZ-07` Beskydy).
 */
@Serializable
data class HsCzAvalancheSnapshot(
    val fetchedAtEpochMs: Long,
    val bulletinDate: String,
    val bulletinsByRegion: Map<String, RegionalAvalancheBulletin> = emptyMap(),
    val isStale: Boolean = false
)

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for official Horská služba ČR daily avalanche
 * bulletins published via EAWS CAAMLv6 JSON
 * (`https://static.avalanche.report/eaws_bulletins/{YYYY-MM-DD}/{YYYY-MM-DD}-CZ.json`) and
 * optionally enriched with the HS ČR raw JSON feed (`{YYYY-MM-DD}-CZ.raw.json`) for 3-day danger
 * forecast trends (`warning_level_d1/d2/d3`, `warning_level_forecast`) and EAWS danger patterns
 * (`DP1`..`DP10`).
 *
 * Strictly SI units (`m` elevation thresholds) with zero `android.*` dependencies.
 */
object HsCzAvalancheParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val PRAGUE_ZONE: ZoneId = ZoneId.of("Europe/Prague")
    private val ISO_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private data class RawRegionEnrichment(
        val bulletinId: String?,
        val regionCode: String?,
        val warningLevel: Int?,
        val warningLevelForecast: Int?,
        val warningLevelD1: Int?,
        val warningLevelD2: Int?,
        val warningLevelD3: Int?,
        val dangerPatterns: List<String>
    )

    /**
     * Returns `[todayCetIso, yesterdayCetIso]` in `Europe/Prague` (`YYYY-MM-DD`) for automatic
     * fallback before HS ČR publishes the morning bulletin (~08:00–09:00 CET).
     */
    fun cetDateStringsForFallback(nowEpochMs: Long): List<String> {
        val todayCet = Instant.ofEpochMilli(nowEpochMs).atZone(PRAGUE_ZONE).toLocalDate()
        val yesterdayCet = todayCet.minusDays(1)
        return listOf(
            todayCet.format(ISO_DATE_FORMATTER),
            yesterdayCet.format(ISO_DATE_FORMATTER)
        )
    }

    /**
     * Parses EAWS CAAMLv6 JSON (`{YYYY-MM-DD}-CZ.json`) and optionally enriches each regional
     * bulletin with 3-day forecast trends and danger patterns from HS ČR raw JSON
     * (`{YYYY-MM-DD}-CZ.raw.json`).
     */
    fun parseBulletins(
        caamlJson: String,
        rawJson: String? = null,
        bulletinDate: String? = null,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<HsCzAvalancheSnapshot> {
        val trimmed = caamlJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty HS ČR EAWS CAAMLv6 JSON payload"))
        }

        val rootObj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { return Result.failure(it) }
        val bulletinsArr = rootObj["bulletins"]?.let { runCatching { it.jsonArray }.getOrNull() }
            ?: return Result.failure(IllegalArgumentException("Missing 'bulletins' array in EAWS CAAMLv6 JSON"))

        val rawEnrichments = parseRawEnrichments(rawJson)
        val rawByBulletinId = rawEnrichments
            .filter { !it.bulletinId.isNullOrBlank() }
            .associateBy { it.bulletinId!! }
        val rawByRegionCode = rawEnrichments
            .filter { !it.regionCode.isNullOrBlank() }
            .associateBy { it.regionCode!! }

        val byRegion = LinkedHashMap<String, RegionalAvalancheBulletin>()
        var detectedMainDate: String? = null

        for (elem in bulletinsArr) {
            val bObj = elem as? JsonObject ?: continue

            val regionCodes = extractRegionCodes(bObj)
            if (regionCodes.isEmpty()) continue

            val bulletinId = bObj.stringField("bulletinID")
            val mainDate = bObj["customData"]
                ?.let { runCatching { it.jsonObject["ALBINA"]?.jsonObject }.getOrNull() }
                ?.stringField("mainDate")
            if (detectedMainDate == null && !mainDate.isNullOrBlank()) {
                detectedMainDate = mainDate
            }

            val language = bObj.stringField("lang")?.lowercase(Locale.ROOT) ?: "cs"
            val publicationMs = parseIsoTimestamp(bObj.stringField("publicationTime"))

            val validTimeObj = bObj["validTime"] as? JsonObject
            val validFromMs = parseIsoTimestamp(validTimeObj?.stringField("startTime"))
            val validUntilMs = parseIsoTimestamp(validTimeObj?.stringField("endTime"))

            val ratings = parseDangerRatings(bObj["dangerRatings"] as? JsonArray)
            val maxDanger = ratings.maxOfOrNull { it.dangerLevel }?.coerceIn(0, 5) ?: 0
            val problems = parseProblems(bObj["avalancheProblems"] as? JsonArray)

            val activityObj = bObj["avalancheActivity"] as? JsonObject
            val snowpackObj = bObj["snowpackStructure"] as? JsonObject

            val highlights = bObj.stringField("highlights")?.cleanText()
                ?: activityObj?.stringField("highlights")?.cleanText()
                ?: snowpackObj?.stringField("highlights")?.cleanText()
            val activityComment = activityObj?.stringField("comment")?.cleanText()
            val snowpackComment = snowpackObj?.stringField("comment")?.cleanText()

            val (caamlTendency, caamlTendencyComment) = parseCaamlTendency(bObj["tendency"] as? JsonArray)

            for (regionCode in regionCodes) {
                val raw = bulletinId?.let { rawByBulletinId[it] } ?: rawByRegionCode[regionCode]
                val effectiveTendency = if (caamlTendency != AvalancheTendency.UNKNOWN) {
                    caamlTendency
                } else {
                    deriveTendencyFromRaw(raw)
                }
                val effectiveTendencyComment = buildTendencyComment(
                    caamlComment = caamlTendencyComment,
                    raw = raw
                )

                byRegion[regionCode] = RegionalAvalancheBulletin(
                    regionCode = regionCode,
                    maxDangerLevel = maxDanger,
                    ratings = ratings,
                    problems = problems,
                    tendency = effectiveTendency,
                    tendencyComment = effectiveTendencyComment,
                    highlights = highlights,
                    activityComment = activityComment,
                    snowpackComment = snowpackComment,
                    validFromEpochMs = validFromMs,
                    validUntilEpochMs = validUntilMs,
                    reportedAtEpochMs = publicationMs,
                    language = language
                )
            }
        }

        if (byRegion.isEmpty()) {
            return Result.failure(IllegalArgumentException("No regional bulletins found in HS ČR EAWS JSON"))
        }

        val resolvedDate = detectedMainDate
            ?: bulletinDate?.trim()?.takeIf { it.isNotEmpty() }
            ?: cetDateStringsForFallback(fetchedAtEpochMs).first()

        return Result.success(
            HsCzAvalancheSnapshot(
                fetchedAtEpochMs = fetchedAtEpochMs,
                bulletinDate = resolvedDate,
                bulletinsByRegion = byRegion,
                isStale = false
            )
        )
    }

    private fun extractRegionCodes(bulletinObj: JsonObject): List<String> {
        val regionsArr = bulletinObj["regions"] as? JsonArray ?: return emptyList()
        return regionsArr.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            obj.stringField("regionID")?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        }.distinct()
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

        if (lowerRaw == "treeline" && upperRaw == null) {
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
            lowerM != null && lowerM > 0 && upperM != null && upperM >= 2500 -> ElevationBandKind.ABOVE_METERS to lowerM
            else -> ElevationBandKind.ALL to null
        }
    }

    private fun parseCaamlTendency(tendencyArr: JsonArray?): Pair<AvalancheTendency, String?> {
        if (tendencyArr == null || tendencyArr.isEmpty()) {
            return AvalancheTendency.UNKNOWN to null
        }
        for (elem in tendencyArr) {
            val obj = elem as? JsonObject ?: continue
            val type = parseTendencyType(obj.stringField("tendencyType"))
            val comment = obj.stringField("highlights")?.cleanText()
                ?: obj.stringField("comment")?.cleanText()
            if (type != AvalancheTendency.UNKNOWN || comment != null) {
                return type to comment
            }
        }
        return AvalancheTendency.UNKNOWN to null
    }

    private fun parseRawEnrichments(rawJson: String?): List<RawRegionEnrichment> {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isEmpty()) return emptyList()
        val arr = runCatching { lenientJson.parseToJsonElement(trimmed).jsonArray }.getOrNull()
            ?: return emptyList()

        val out = ArrayList<RawRegionEnrichment>(arr.size)
        for (elem in arr) {
            val obj = elem as? JsonObject ?: continue
            val id = obj.stringField("id")
            val region = CzechAvalancheRegion.fromHsCzRawIdentifiers(
                regionId = obj.stringField("region_id"),
                regionAbbr = obj.stringField("region_abbr")
            )
            val warningLevel = obj.intField("warning_level")?.coerceIn(0, 5)
            val warningLevelForecast = obj.intField("warning_level_forecast")?.coerceIn(0, 5)
            val d1 = obj.intField("warning_level_d1")?.coerceIn(0, 5)
            val d2 = obj.intField("warning_level_d2")?.coerceIn(0, 5)
            val d3 = obj.intField("warning_level_d3")?.coerceIn(0, 5)
            val dangerPatterns = parseDangerPatterns(obj["danger_patterns"] as? JsonArray)

            out.add(
                RawRegionEnrichment(
                    bulletinId = id,
                    regionCode = region?.code,
                    warningLevel = warningLevel,
                    warningLevelForecast = warningLevelForecast,
                    warningLevelD1 = d1,
                    warningLevelD2 = d2,
                    warningLevelD3 = d3,
                    dangerPatterns = dangerPatterns
                )
            )
        }
        return out
    }

    private fun parseDangerPatterns(arr: JsonArray?): List<String> {
        if (arr == null || arr.isEmpty()) return emptyList()
        return arr.mapNotNull { elem ->
            when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.trim()?.uppercase(Locale.ROOT)
                is JsonObject -> elem.stringField("type")?.trim()?.uppercase(Locale.ROOT)
                else -> null
            }?.takeIf { it.isNotEmpty() }
        }.distinct()
    }

    private fun deriveTendencyFromRaw(raw: RawRegionEnrichment?): AvalancheTendency {
        if (raw == null) return AvalancheTendency.UNKNOWN
        val d1 = raw.warningLevelD1
        val d2 = raw.warningLevelD2
        val d3 = raw.warningLevelD3
        val current = raw.warningLevel
        val forecast = raw.warningLevelForecast

        if (d1 != null && d2 != null) {
            return when {
                d2 > d1 -> AvalancheTendency.INCREASING
                d2 < d1 -> AvalancheTendency.DECREASING
                current != null && forecast != null && forecast > current -> AvalancheTendency.INCREASING
                current != null && forecast != null && forecast < current -> AvalancheTendency.DECREASING
                d3 != null && d3 > d1 -> AvalancheTendency.INCREASING
                d3 != null && d3 < d1 -> AvalancheTendency.DECREASING
                else -> AvalancheTendency.STEADY
            }
        }
        if (current != null && forecast != null) {
            return when {
                forecast > current -> AvalancheTendency.INCREASING
                forecast < current -> AvalancheTendency.DECREASING
                current > 0 -> AvalancheTendency.STEADY
                else -> AvalancheTendency.UNKNOWN
            }
        }
        return AvalancheTendency.UNKNOWN
    }

    private fun buildTendencyComment(
        caamlComment: String?,
        raw: RawRegionEnrichment?
    ): String? {
        val parts = ArrayList<String>(3)
        if (!caamlComment.isNullOrBlank()) {
            parts.add(caamlComment)
        }
        if (raw != null) {
            val dayLevels = listOfNotNull(raw.warningLevelD1, raw.warningLevelD2, raw.warningLevelD3)
            if (dayLevels.size >= 2) {
                parts.add(dayLevels.joinToString(" → "))
            }
            if (raw.dangerPatterns.isNotEmpty()) {
                parts.add(raw.dangerPatterns.joinToString(", "))
            }
        }
        return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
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

    private fun JsonObject.intField(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun String.cleanText(): String? =
        trim().replace(Regex("""\s+"""), " ").takeIf { it.isNotEmpty() }
}
