package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.slovakia.SlovakResortCatalog
import app.pistelab.android.domain.slovakia.TmrResortKey
import java.util.Locale

/**
 * Pure-Kotlin HTML table parser for Slovak TMR (Tatry mountain resorts) public live status tables:
 * - Jasná (`laravel.jasna.sk/api/jasna/lanovky`, `laravel.jasna.sk/api/jasna/snehove-zjazdovky`)
 * - Vysoké Tatry (`laravel.vt.sk/api/vt/lanovky`, `laravel.vt.sk/api/vt/snehove-zjazdovky`) with
 *   sub-resort section splitting (`Štrbské Pleso`, `Tatranská Lomnica`, `Starý Smokovec`).
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for snow depth, length, elevation).
 */
object TmrResortStatusParser {

    private val TBODY_REGEX = Regex("""<tbody\b[^>]*>([\s\S]*?)</tbody>""", RegexOption.IGNORE_CASE)
    private val TR_REGEX = Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val IMG_SRC_REGEX = Regex("""src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val IMG_ALT_REGEX = Regex("""alt\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val IMG_TITLE_REGEX = Regex("""title\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val RANGE_WAIT_REGEX = Regex("""(\d{1,3})\s*[-–—]\s*(\d{1,3})""")
    private val SINGLE_WAIT_REGEX = Regex("""(\d{1,3})""")
    private val INTEGER_REGEX = Regex("""(\d+)""")
    private val NUMERIC_ENTITY_DEC_REGEX = Regex("""&#(\d+);""")
    private val NUMERIC_ENTITY_HEX_REGEX = Regex("""&#x([0-9a-fA-F]+);""")

    private data class ParsedWaitTime(
        val minMinutes: Int?,
        val maxMinutes: Int?,
        val isPlus: Boolean
    )

    fun parseTmrResort(
        resortKey: TmrResortKey,
        liftsHtml: String?,
        slopesHtml: String?,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        val lifts = if (!liftsHtml.isNullOrBlank()) {
            parseLiftsTable(
                html = liftsHtml,
                sectionFilter = resortKey.sectionTitleFilter,
                sourceName = resortKey.providerName,
                fetchedAtEpochMs = fetchedAtEpochMs
            )
        } else {
            emptyList()
        }

        val slopes = if (!slopesHtml.isNullOrBlank()) {
            parseSlopesTable(
                html = slopesHtml,
                sectionFilter = resortKey.sectionTitleFilter,
                sourceName = resortKey.providerName,
                fetchedAtEpochMs = fetchedAtEpochMs
            )
        } else {
            emptyList()
        }

        val facilities = lifts + slopes
        if (facilities.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No recognizable TMR facilities found for ${resortKey.canonicalName}")
            )
        }

        return Result.success(
            LiftieAndResortStatusParser.buildSnapshot(
                resortName = resortKey.canonicalName,
                fetchedAtEpochMs = fetchedAtEpochMs,
                providerName = resortKey.providerName,
                isLiveOperatorFeed = true,
                facilities = facilities
            )
        )
    }

    internal fun parseLiftsTable(
        html: String,
        sectionFilter: String?,
        sourceName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val body = TBODY_REGEX.find(html)?.groupValues?.getOrNull(1) ?: html
        val normalizedTargetSection = sectionFilter?.let(SlovakResortCatalog::normalize)?.takeIf { it.isNotEmpty() }
        var currentSectionNormalized: String? = null
        val out = ArrayList<LiveFacilityStatus>()

        for (rowMatch in TR_REGEX.findAll(body)) {
            val trAttrs = rowMatch.groupValues[1]
            val trInner = rowMatch.groupValues[2]

            if (isSectionTitleRow(trAttrs)) {
                val sectionText = extractPlainText(trInner)
                currentSectionNormalized = SlovakResortCatalog.normalize(sectionText)
                continue
            }

            if (normalizedTargetSection != null &&
                (currentSectionNormalized == null ||
                    (currentSectionNormalized != normalizedTargetSection &&
                        !currentSectionNormalized.contains(normalizedTargetSection)))
            ) {
                continue
            }

            val cells = TD_REGEX.findAll(trInner).toList()
            if (cells.size < 4) continue

            val statusCellAttrs = cells[0].groupValues[1]
            val statusCellHtml = cells[0].groupValues[2]
            val refText = extractPlainText(cells[2].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
            val nameText = extractPlainText(cells[3].groupValues[2])
            if (nameText.isEmpty()) continue

            val status = parseLiftStatus(statusCellAttrs, statusCellHtml)
            val lengthM = cells.getOrNull(4)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
            val baseElevM = cells.getOrNull(6)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
            val topElevM = cells.getOrNull(7)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
            val waitCellText = cells.getOrNull(9)?.groupValues?.getOrNull(2)?.let(::extractPlainText)
            val parsedWait = parseWaitTime(waitCellText)

            out.add(
                LiveFacilityStatus(
                    name = nameText,
                    ref = refText,
                    kind = OsmFeatureKind.AERIALWAY,
                    status = status,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = sourceName,
                    waitTimeMinMinutes = parsedWait.minMinutes,
                    waitTimeMaxMinutes = parsedWait.maxMinutes,
                    waitTimeIsPlus = parsedWait.isPlus,
                    lengthMeters = lengthM,
                    topElevationMeters = topElevM,
                    baseElevationMeters = baseElevM
                )
            )
        }

        return out
    }

    internal fun parseSlopesTable(
        html: String,
        sectionFilter: String?,
        sourceName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val body = TBODY_REGEX.find(html)?.groupValues?.getOrNull(1) ?: html
        val normalizedTargetSection = sectionFilter?.let(SlovakResortCatalog::normalize)?.takeIf { it.isNotEmpty() }
        var currentSectionNormalized: String? = null
        val out = ArrayList<LiveFacilityStatus>()

        for (rowMatch in TR_REGEX.findAll(body)) {
            val trAttrs = rowMatch.groupValues[1]
            val trInner = rowMatch.groupValues[2]

            if (isSectionTitleRow(trAttrs)) {
                val sectionText = extractPlainText(trInner)
                currentSectionNormalized = SlovakResortCatalog.normalize(sectionText)
                continue
            }

            if (normalizedTargetSection != null &&
                (currentSectionNormalized == null ||
                    (currentSectionNormalized != normalizedTargetSection &&
                        !currentSectionNormalized.contains(normalizedTargetSection)))
            ) {
                continue
            }

            val cells = TD_REGEX.findAll(trInner).toList()
            if (cells.size < 7) continue

            val statusCellAttrs = cells[0].groupValues[1]
            val statusCellHtml = cells[0].groupValues[2]
            val diffCellHtml = cells[1].groupValues[2]
            val refText = extractPlainText(cells[2].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
            val nameText = extractPlainText(cells[3].groupValues[2])
            if (nameText.isEmpty()) continue

            val status = parseSlopeStatus(statusCellAttrs, statusCellHtml)
            val difficultyTag = parseSlopeDifficulty(diffCellHtml)
            val snowCondCellHtml = cells[5].groupValues[2]
            val snowConditionGrade = parseSnowConditionGrade(snowCondCellHtml)
            val snowDepthCm = parseNonNegativeInt(cells[6].groupValues[2])
            val snowDepthMeters = snowDepthCm?.takeIf { it > 0 }?.let { it / 100f }
            val lengthM = cells.getOrNull(7)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
            val topElevM = cells.getOrNull(9)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
            val baseElevM = cells.getOrNull(10)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)

            out.add(
                LiveFacilityStatus(
                    name = nameText,
                    ref = refText,
                    kind = OsmFeatureKind.PISTE,
                    status = status,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = sourceName,
                    snowDepthMeters = snowDepthMeters,
                    snowConditionGrade = snowConditionGrade,
                    difficultyTag = difficultyTag,
                    lengthMeters = lengthM,
                    topElevationMeters = topElevM,
                    baseElevationMeters = baseElevM
                )
            )
        }

        return out
    }

    private fun isSectionTitleRow(trAttrs: String): Boolean {
        return trAttrs.contains("class", ignoreCase = true) &&
            Regex("""class\s*=\s*["'][^"']*\btitle\b[^"']*["']""", RegexOption.IGNORE_CASE).containsMatchIn(trAttrs)
    }

    private fun parseLiftStatus(tdAttrs: String, tdInnerHtml: String): OperationalStatus {
        val alt = IMG_ALT_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
        val title = IMG_TITLE_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
        val label = alt?.takeIf { it.isNotBlank() } ?: title?.takeIf { it.isNotBlank() }
        if (label != null) {
            val fromLabel = LiftieAndResortStatusParser.parseOperationalStatus(label)
            if (fromLabel != OperationalStatus.UNKNOWN) return fromLabel
        }

        val src = IMG_SRC_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
        return when {
            src.contains("prev1") -> OperationalStatus.OPEN
            src.contains("prev4") -> OperationalStatus.WIND_HOLD
            src.contains("prev3") -> OperationalStatus.CLOSED
            src.contains("prev2") -> OperationalStatus.SCHEDULED
            tdAttrs.contains("status-1", ignoreCase = true) -> OperationalStatus.OPEN
            tdAttrs.contains("status-2", ignoreCase = true) -> OperationalStatus.CLOSED
            else -> OperationalStatus.UNKNOWN
        }
    }

    private fun parseSlopeStatus(tdAttrs: String, tdInnerHtml: String): OperationalStatus {
        val alt = IMG_ALT_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
        val title = IMG_TITLE_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.let(::decodeHtmlEntities)
        val label = alt?.takeIf { it.isNotBlank() } ?: title?.takeIf { it.isNotBlank() }
        if (label != null) {
            val fromLabel = LiftieAndResortStatusParser.parseOperationalStatus(label)
            if (fromLabel != OperationalStatus.UNKNOWN) return fromLabel
        }

        val src = IMG_SRC_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
        return when {
            tdAttrs.contains("status-1", ignoreCase = true) || src.contains("prev1") -> OperationalStatus.OPEN
            tdAttrs.contains("status-2", ignoreCase = true) || src.contains("prev2") || src.contains("prev3") -> OperationalStatus.CLOSED
            else -> OperationalStatus.UNKNOWN
        }
    }

    private fun parseSlopeDifficulty(tdInnerHtml: String): String? {
        val src = IMG_SRC_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
        if (src.contains("xobtiaz1")) return "easy"
        if (src.contains("xobtiaz2")) return "intermediate"
        if (src.contains("xobtiaz3")) return "advanced"

        val label = (IMG_ALT_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)
            ?: IMG_TITLE_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1))
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        return when {
            label.contains("easy") || label.contains("lahk") || label.contains("ľahk") -> "easy"
            label.contains("medium") || label.contains("stredn") -> "intermediate"
            label.contains("difficult") || label.contains("hard") || label.contains("tazk") || label.contains("ťažk") -> "advanced"
            else -> null
        }
    }

    private fun parseSnowConditionGrade(tdInnerHtml: String): SnowConditionGrade? {
        val src = IMG_SRC_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
        when {
            src.contains("snow_1") -> return SnowConditionGrade.VERY_GOOD
            src.contains("snow_2") -> return SnowConditionGrade.GOOD
            src.contains("snow_3") -> return SnowConditionGrade.LIMITED
            src.contains("snow_4") -> return SnowConditionGrade.UNSUITABLE
        }

        val title = (IMG_TITLE_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1)
            ?: IMG_ALT_REGEX.find(tdInnerHtml)?.groupValues?.getOrNull(1))
            ?.let(SlovakResortCatalog::normalize)
            .orEmpty()
        return when {
            title.contains("very good") || title.contains("velmi dobr") -> SnowConditionGrade.VERY_GOOD
            title.contains("good") || title.contains("dobr") -> SnowConditionGrade.GOOD
            title.contains("limited") || title.contains("obmedz") -> SnowConditionGrade.LIMITED
            title.contains("unsuitable") || title.contains("nevhod") -> SnowConditionGrade.UNSUITABLE
            else -> null
        }
    }

    private fun parseWaitTime(rawText: String?): ParsedWaitTime {
        val clean = rawText?.trim().orEmpty()
        if (clean.isEmpty() || clean == "-" || clean == "–" || clean == "—") {
            return ParsedWaitTime(null, null, false)
        }

        val rangeMatch = RANGE_WAIT_REGEX.find(clean)
        if (rangeMatch != null) {
            val a = rangeMatch.groupValues[1].toIntOrNull()
            val b = rangeMatch.groupValues[2].toIntOrNull()
            if (a != null && b != null && a >= 0 && b >= a && b <= 240) {
                return ParsedWaitTime(minMinutes = a, maxMinutes = b, isPlus = false)
            }
        }

        val singleMatch = SINGLE_WAIT_REGEX.find(clean)
        if (singleMatch != null) {
            val value = singleMatch.groupValues[1].toIntOrNull()
            if (value != null && value in 0..240) {
                val isPlus = clean.contains('+') || clean.contains('>') ||
                    clean.lowercase(Locale.ROOT).contains("nad ")
                val isUpTo = clean.contains('<') || clean.lowercase(Locale.ROOT).contains("do ")
                return if (isUpTo && value > 0) {
                    ParsedWaitTime(minMinutes = 0, maxMinutes = value, isPlus = false)
                } else {
                    ParsedWaitTime(minMinutes = value, maxMinutes = value, isPlus = isPlus)
                }
            }
        }

        return ParsedWaitTime(null, null, false)
    }

    private fun parsePositiveInt(cellHtml: String): Int? =
        parseNonNegativeInt(cellHtml)?.takeIf { it > 0 }

    private fun parseNonNegativeInt(cellHtml: String): Int? {
        val text = extractPlainText(cellHtml).replace(" ", "")
        return INTEGER_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it >= 0 }
    }

    internal fun extractPlainText(htmlFragment: String): String {
        val stripped = TAG_REGEX.replace(htmlFragment, " ")
        val decoded = decodeHtmlEntities(stripped)
        return WHITESPACE_REGEX.replace(decoded, " ").trim()
    }

    internal fun decodeHtmlEntities(raw: String): String {
        if (!raw.contains('&')) return raw
        var result = raw
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")

        result = NUMERIC_ENTITY_DEC_REGEX.replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        result = NUMERIC_ENTITY_HEX_REGEX.replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        return result
    }
}
