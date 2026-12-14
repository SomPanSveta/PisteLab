package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for Austrian Intermaps live resort status feeds
 * (`https://winter.intermaps.com/{slug}/data?lang=en` and `zillertal.intermaps.com`).
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for length and elevation).
 */
object IntermapsResortStatusParser {

    const val ATTRIBUTION_TEXT: String = "Intermaps Ski Resort Data"

    private val VIENNA_ZONE: ZoneId = ZoneId.of("Europe/Vienna")

    private val LOCAL_DATE_TIME_FORMATTERS: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE_TIME,
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT),
        DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", Locale.ROOT),
        DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)
    )

    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val THOUSANDS_DOT_REGEX = Regex("""^\d{1,3}(?:\.\d{3})+$""")
    private val NUMBER_TOKEN_REGEX = Regex("""(\d+(?:[.,]\d+)?)""")

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val SPECIFIC_STATUS_CODES = setOf(
        "open_groomed",
        "open_ungroomed",
        "open_waitingtimes",
        "partially_open",
        "closed_atmos",
        "in_preparation",
        "closed_outoforder",
        "closed_avalanche"
    )

    fun parse(
        target: BuiltInLiveFeedTarget.IntermapsResort,
        rawJson: String,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> = parse(
        rawJson = rawJson,
        canonicalName = target.canonicalName,
        providerName = target.providerName,
        fetchedAtEpochMs = fetchedAtEpochMs
    )

    fun parse(
        rawJson: String,
        canonicalName: String,
        providerName: String = "Intermaps Live",
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty Intermaps JSON payload"))
        }

        val rootObj = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { return Result.failure(it) }

        val updatedAtMs = parseLastUpdateEpochMs(rootObj.stringField("lastUpdate")) ?: fetchedAtEpochMs

        val facilities = ArrayList<LiveFacilityStatus>()
        parseFacilityList(
            array = rootObj["lifts"] as? JsonArray,
            kind = OsmFeatureKind.AERIALWAY,
            updatedAtEpochMs = updatedAtMs,
            sourceName = providerName,
            out = facilities
        )
        parseFacilityList(
            array = rootObj["slopes"] as? JsonArray,
            kind = OsmFeatureKind.PISTE,
            updatedAtEpochMs = updatedAtMs,
            sourceName = providerName,
            out = facilities
        )

        if (facilities.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No recognizable Intermaps lifts or slopes found for $canonicalName")
            )
        }

        val snapshot = LiftieAndResortStatusParser.buildSnapshot(
            resortName = canonicalName,
            fetchedAtEpochMs = updatedAtMs,
            providerName = providerName,
            isLiveOperatorFeed = true,
            facilities = facilities
        ).copy(attributionText = ATTRIBUTION_TEXT)

        return Result.success(snapshot)
    }

    private fun parseFacilityList(
        array: JsonArray?,
        kind: OsmFeatureKind,
        updatedAtEpochMs: Long,
        sourceName: String,
        out: MutableList<LiveFacilityStatus>
    ) {
        if (array == null || array.isEmpty()) return
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val popup = obj["popup"] as? JsonObject

            val name = popup?.stringField("title")?.cleanText()
                ?: obj.stringField("title")?.cleanText()
                ?: obj.stringField("name")?.cleanText()
                ?: obj.stringField("subtitle")?.cleanText()
                ?: continue

            val ref = (popup?.stringField("number") ?: obj.stringField("number"))
                ?.trim()
                ?.takeIf { it.isNotEmpty() && it != "-" && it != "--" }

            val topStatusRaw = obj.stringField("status")
            val popupStatusRaw = popup?.stringField("status")
            val (status, resolvedCode) = resolveIntermapsStatus(topStatusRaw, popupStatusRaw)

            val warningMessages = extractWarningMessages(popup?.get("warning-messages") as? JsonArray)
            val statusReason = mapStatusReason(resolvedCode)
            val openingHours = extractOpeningHours(popup?.get("info") as? JsonObject)
            val reasonMessage = warningMessages ?: statusReason ?: openingHours

            val difficultyTag = if (kind == OsmFeatureKind.PISTE) {
                parseSlopeDifficulty(
                    rawDifficulty = popup?.stringField("difficulty") ?: obj.stringField("difficulty"),
                    rawClientsSubId = popup?.stringField("clients-sub-id") ?: obj.stringField("clients-sub-id")
                )
            } else {
                null
            }

            val additionalInfo = popup?.get("additional-info") as? JsonObject
            val lengthMeters = parseMeters(additionalInfo?.stringField("length"))
            val baseElevationMeters = parseMeters(additionalInfo?.stringField("altitude-valley"))
            val topElevationMeters = parseMeters(additionalInfo?.stringField("altitude-mountain"))

            out.add(
                LiveFacilityStatus(
                    name = name,
                    ref = ref,
                    kind = kind,
                    status = status,
                    reasonMessage = reasonMessage,
                    updatedAtEpochMs = updatedAtEpochMs,
                    sourceName = sourceName,
                    difficultyTag = difficultyTag,
                    lengthMeters = lengthMeters,
                    topElevationMeters = topElevationMeters,
                    baseElevationMeters = baseElevationMeters
                )
            )
        }
    }

    private fun resolveIntermapsStatus(
        topLevelRaw: String?,
        popupRaw: String?
    ): Pair<OperationalStatus, String?> {
        val topCode = topLevelRaw?.let(::normalizeStatusCode)
        val popupCode = popupRaw?.let(::normalizeStatusCode)

        val topMapped = topCode?.let(::mapIntermapsStatusCode)
        val popupMapped = popupCode?.let(::mapIntermapsStatusCode)

        // Prefer a more specific Intermaps code (e.g. closed_avalanche / partially_open) over generic open/closed
        if (popupCode != null && popupCode in SPECIFIC_STATUS_CODES &&
            (topCode == null || topCode !in SPECIFIC_STATUS_CODES) &&
            popupMapped != null
        ) {
            return popupMapped to popupCode
        }
        if (topMapped != null && topMapped != OperationalStatus.UNKNOWN) {
            return topMapped to topCode
        }
        if (popupMapped != null && popupMapped != OperationalStatus.UNKNOWN) {
            return popupMapped to popupCode
        }

        // Fallback to multilingual status text parser if popup/status holds human text
        val topFallback = topLevelRaw?.let { LiftieAndResortStatusParser.parseOperationalStatus(it) }
            ?.takeIf { it != OperationalStatus.UNKNOWN }
        if (topFallback != null) {
            return topFallback to topCode
        }
        val popupFallback = popupRaw?.let { LiftieAndResortStatusParser.parseOperationalStatus(it) }
            ?.takeIf { it != OperationalStatus.UNKNOWN }
        if (popupFallback != null) {
            return popupFallback to popupCode
        }

        return OperationalStatus.UNKNOWN to (topCode ?: popupCode)
    }

    private fun mapIntermapsStatusCode(code: String): OperationalStatus? = when (code) {
        "open",
        "open_groomed",
        "open_ungroomed",
        "open_waitingtimes",
        "partially_open" -> OperationalStatus.OPEN

        "closed_atmos" -> OperationalStatus.WIND_HOLD
        "in_preparation" -> OperationalStatus.SCHEDULED

        "closed",
        "closed_outoforder",
        "closed_avalanche" -> OperationalStatus.CLOSED

        "unknown" -> OperationalStatus.UNKNOWN
        else -> null
    }

    private fun mapStatusReason(resolvedCode: String?): String? = when (resolvedCode) {
        "closed_avalanche" -> "Avalanche closure"
        "closed_outoforder" -> "Technical maintenance"
        "closed_atmos" -> "Weather / wind hold"
        "partially_open" -> "Partially open"
        else -> null
    }

    private fun extractWarningMessages(arr: JsonArray?): String? {
        if (arr == null || arr.isEmpty()) return null
        val messages = arr.mapNotNull { elem ->
            when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.cleanText()
                is JsonObject -> (
                    elem.stringField("message")
                        ?: elem.stringField("text")
                        ?: elem.stringField("title")
                    )?.cleanText()
                else -> null
            }
        }.distinct()
        return messages.joinToString(" · ").takeIf { it.isNotEmpty() }
    }

    private fun extractOpeningHours(infoObj: JsonObject?): String? {
        if (infoObj == null) return null
        val from = infoObj.stringField("opening-hours-from")?.cleanText()
        val to = infoObj.stringField("opening-hours-to")?.cleanText()
        return when {
            from != null && to != null -> "$from–$to"
            from != null -> from
            else -> null
        }
    }

    private fun parseSlopeDifficulty(
        rawDifficulty: String?,
        rawClientsSubId: String?
    ): String? {
        val normDiff = rawDifficulty?.trim()?.lowercase(Locale.ROOT)
            ?.replace('_', '-')
            ?.replace(' ', '-')
        when (normDiff) {
            "very-easy" -> return "novice"
            "easy" -> return "easy"
            "medium" -> return "intermediate"
            "difficult" -> return "advanced"
            "freeride", "skiroute", "ski-route" -> return "freeride"
        }

        return when (rawClientsSubId?.trim()) {
            "2614" -> "easy"
            "2615" -> "intermediate"
            "2616" -> "advanced"
            "2617", "2630", "2631" -> "freeride"
            else -> null
        }
    }

    internal fun parseLastUpdateEpochMs(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()?.let { return it }
        runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
        for (formatter in LOCAL_DATE_TIME_FORMATTERS) {
            val parsed = runCatching {
                LocalDateTime.parse(text, formatter).atZone(VIENNA_ZONE).toInstant().toEpochMilli()
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    internal fun parseMeters(raw: String?): Int? {
        val text = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        val isKm = text.contains("km")
        val cleaned = text
            .replace("km", "")
            .replace("m", "")
            .replace(" ", "")
            .trim()
        if (cleaned.isEmpty()) return null

        if (isKm) {
            val kmVal = NUMBER_TOKEN_REGEX.find(cleaned)?.groupValues?.getOrNull(1)
                ?.replace(',', '.')
                ?.toDoubleOrNull()
                ?: return null
            return (kmVal * 1000.0).roundToInt().takeIf { it > 0 }
        }

        if (THOUSANDS_DOT_REGEX.matches(cleaned)) {
            return cleaned.replace(".", "").toIntOrNull()?.takeIf { it > 0 }
        }

        val numStr = NUMBER_TOKEN_REGEX.find(cleaned)?.groupValues?.getOrNull(1) ?: return null
        return if (THOUSANDS_DOT_REGEX.matches(numStr)) {
            numStr.replace(".", "").toIntOrNull()?.takeIf { it > 0 }
        } else {
            numStr.replace(',', '.').toDoubleOrNull()?.roundToInt()?.takeIf { it > 0 }
        }
    }

    private fun normalizeStatusCode(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace('-', '_').replace(' ', '_')

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf {
            it.isNotBlank() && !it.equals("null", ignoreCase = true)
        }

    private fun String.cleanText(): String? =
        HTML_TAG_REGEX.replace(this, " ")
            .trim()
            .replace(WHITESPACE_REGEX, " ")
            .takeIf { it.isNotEmpty() }
}
