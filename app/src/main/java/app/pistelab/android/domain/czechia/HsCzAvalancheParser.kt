package app.pistelab.android.domain.czechia

import app.pistelab.android.domain.regional.EawsCaamlv6AvalancheParser
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray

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
 * Delegates core CAAMLv6 parsing to [EawsCaamlv6AvalancheParser]. Strictly SI units (`m` elevation
 * thresholds) with zero `android.*` dependencies.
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
        val parsedDoc = EawsCaamlv6AvalancheParser.parseCaamlv6Document(
            caamlJson = caamlJson,
            statePrefixFilter = null,
            defaultLanguage = "cs"
        ).getOrElse { return Result.failure(it) }

        val rawEnrichments = parseRawEnrichments(rawJson)
        val rawByBulletinId = rawEnrichments
            .filter { !it.bulletinId.isNullOrBlank() }
            .associateBy { it.bulletinId!! }
        val rawByRegionCode = rawEnrichments
            .filter { !it.regionCode.isNullOrBlank() }
            .associateBy { it.regionCode!! }

        val byRegion = LinkedHashMap<String, RegionalAvalancheBulletin>(parsedDoc.bulletinsByRegion.size)
        for ((regionCode, baseBulletin) in parsedDoc.bulletinsByRegion) {
            val bulletinId = parsedDoc.bulletinIdsByRegion[regionCode]
            val raw = bulletinId?.let { rawByBulletinId[it] } ?: rawByRegionCode[regionCode]
            val effectiveTendency = if (baseBulletin.tendency != AvalancheTendency.UNKNOWN) {
                baseBulletin.tendency
            } else {
                deriveTendencyFromRaw(raw)
            }
            val effectiveTendencyComment = buildTendencyComment(
                caamlComment = baseBulletin.tendencyComment,
                raw = raw
            )
            byRegion[regionCode] = baseBulletin.copy(
                tendency = effectiveTendency,
                tendencyComment = effectiveTendencyComment
            )
        }

        val resolvedDate = parsedDoc.detectedMainDate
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
            val dangerPatterns = EawsCaamlv6AvalancheParser.parseDangerPatternCodes(
                obj["danger_patterns"] as? JsonArray
            )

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

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }

    private fun JsonObject.intField(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull
}
