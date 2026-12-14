package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.text.Normalizer
import java.util.Locale

/**
 * Pure-Kotlin resilient HTML parsers for major Czech ski resorts without a structured JSON API:
 * - Klínovec (`klinovec.cz/sjezdovy-a-lanovky-na-klinovci/`)
 * - Dolní Morava (`dolnimorava.cz/sjezdovky-lanovky-a-vleky` + `dolnimorava.cz/pocasi`)
 * - Skiareál Lipno (`lipno.info/zazitky/sjezdovky-na-lipne.html`)
 * - Tanvaldský Špičák (`skijizerky.cz/cz/zima/skiarena/skiareal-tanvaldsky-spicak`)
 * - Ski Bílá (`skibila.cz/zima/aktualni-stav/`)
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for snow depth & length).
 * Never throws on malformed or changed HTML; returns `Result.failure(...)` instead.
 */
object CzechHtmlResortStatusParser {

    private val TABLE_REGEX = Regex("""<table\b([^>]*)>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val TR_REGEX = Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val TH_REGEX = Regex("""<th\b[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)
    private val ATTR_ID_REGEX = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_CLASS_REGEX = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TITLE_REGEX = Regex("""\btitle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ALT_REGEX = Regex("""\balt\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val INTEGER_REGEX = Regex("""(\d+)""")
    private val SNOW_RANGE_CM_REGEX = Regex("""(\d{1,3})\s*[-–—/]\s*(\d{1,3})\s*cm""", RegexOption.IGNORE_CASE)
    private val SNOW_SINGLE_CM_REGEX = Regex("""(\d{1,3})\s*cm""", RegexOption.IGNORE_CASE)
    private val REF_DASH_NAME_REGEX = Regex("""^([A-Za-z0-9]{1,5})\s*[-–—]\s*(.+)$""")

    // Dolní Morava snow-report patterns
    private val DM_SNOW_REGEX = Regex(
        """Sn[ií]h\s*<strong[^>]*>([\s\S]*?)</strong>""",
        RegexOption.IGNORE_CASE
    )
    private val DM_LIFTS_SUMMARY_REGEX = Regex(
        """Lanovky\s+a(?:\s|&nbsp;)+vleky\s*<strong[^>]*>([\s\S]*?)</strong>""",
        RegexOption.IGNORE_CASE
    )
    private val SLASH_PAIR_INT_REGEX = Regex("""(\d{1,2})\D+?/\D*?(\d{1,2})""")

    // Lipno sidebar snow pattern: alt="Sníh"> 105 <small>cm</small>
    private val LIPNO_SNOW_REGEX = Regex(
        """alt\s*=\s*["']Sn[ií]h["'][^>]*>\s*(\d{1,3}(?:\s*[-–—]\s*\d{1,3})?)\s*(?:<[^>]+>)*\s*cm""",
        RegexOption.IGNORE_CASE
    )

    // Tanvaldský Špičák snow pattern: <b>120 cm</b>Výška sněhu
    private val TANVALD_SNOW_REGEX = Regex(
        """<b[^>]*>\s*(\d{1,3}(?:\s*[-–—]\s*\d{1,3})?)\s*cm\s*</b>\s*(?:<[^>]+>)*\s*V[ýy][šs]ka\s+sn[ěe]hu""",
        RegexOption.IGNORE_CASE
    )

    private data class ParsedHtmlResult(
        val facilities: List<LiveFacilityStatus>,
        val minSnowDepthMeters: Float? = null,
        val maxSnowDepthMeters: Float? = null,
        val overrideOpenLiftsCount: Int? = null,
        val overrideTotalLiftsCount: Int? = null
    )

    fun parseResort(
        key: CzechHtmlResortKey,
        statusHtml: String,
        snowHtml: String? = null,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        if (statusHtml.isBlank()) {
            return Result.failure(IllegalArgumentException("Empty HTML payload for ${key.canonicalName}"))
        }

        val parsed = runCatching {
            when (key) {
                CzechHtmlResortKey.KLINOVEC -> parseKlinovec(statusHtml, key.providerName, fetchedAtEpochMs)
                CzechHtmlResortKey.DOLNI_MORAVA -> parseDolniMorava(statusHtml, snowHtml, key.providerName, fetchedAtEpochMs)
                CzechHtmlResortKey.LIPNO -> parseLipno(statusHtml, key.providerName, fetchedAtEpochMs)
                CzechHtmlResortKey.TANVALDSKY_SPICAK -> parseTanvaldskySpicak(statusHtml, key.providerName, fetchedAtEpochMs)
                CzechHtmlResortKey.BILA -> parseBila(statusHtml, key.providerName, fetchedAtEpochMs)
            }
        }.getOrElse { return Result.failure(it) }

        if (parsed.facilities.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No recognizable lifts or pistes found in HTML for ${key.canonicalName}")
            )
        }

        val base = LiftieAndResortStatusParser.buildSnapshot(
            resortName = key.canonicalName,
            fetchedAtEpochMs = fetchedAtEpochMs,
            providerName = key.providerName,
            isLiveOperatorFeed = true,
            facilities = parsed.facilities
        )

        val snapshot = base.copy(
            minSnowDepthMeters = parsed.minSnowDepthMeters ?: base.minSnowDepthMeters,
            maxSnowDepthMeters = parsed.maxSnowDepthMeters ?: base.maxSnowDepthMeters,
            openLiftsCount = if (base.totalLiftsCount == 0 && parsed.overrideOpenLiftsCount != null) {
                parsed.overrideOpenLiftsCount
            } else {
                base.openLiftsCount
            },
            totalLiftsCount = if (base.totalLiftsCount == 0 && parsed.overrideTotalLiftsCount != null) {
                parsed.overrideTotalLiftsCount
            } else {
                base.totalLiftsCount
            }
        )

        return Result.success(snapshot)
    }

    private fun parseKlinovec(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedHtmlResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val seenKeys = HashSet<String>()

        for (tableMatch in TABLE_REGEX.findAll(html)) {
            val tableAttrs = tableMatch.groupValues[1]
            val tableBody = tableMatch.groupValues[2]
            val tableId = extractAttr(tableAttrs, ATTR_ID_REGEX)?.lowercase(Locale.ROOT).orEmpty()
            val tableClass = extractAttr(tableAttrs, ATTR_CLASS_REGEX)?.lowercase(Locale.ROOT).orEmpty()

            // Skip Klínovec duplicate responsive/toggle tables (e.g. id="liftsdata2ano" class="tableApi ano")
            if (tableId.endsWith("ano") || tableClass.split(' ').any { it == "ano" }) {
                continue
            }

            val headers = extractNormalizedHeaders(tableBody)
            val isSlopesTable = tableId.contains("slope") ||
                tableClass.contains("slopes") ||
                headers.any { it.contains("obtiznost") }
            val isLiftsTable = !isSlopesTable && (
                tableId.contains("lift") ||
                    headers.any { it.contains("kapacit") }
                )
            if (!isSlopesTable && !isLiftsTable) continue

            for (rowMatch in TR_REGEX.findAll(tableBody)) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (isLiftsTable) {
                    if (cells.size < 4) continue
                    val ref = plainText(cells[0].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                    val name = plainText(cells[1].groupValues[2])
                    if (name.isEmpty()) continue
                    val dedupKey = "L|${ref.orEmpty().lowercase(Locale.ROOT)}|${normalizeAscii(name)}"
                    if (!seenKeys.add(dedupKey)) continue

                    val statusText = plainText(cells[3].groupValues[2])
                    val (status, reason) = parseCzechStatus(statusText)
                    val lengthM = cells.getOrNull(4)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)

                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            lengthMeters = lengthM
                        )
                    )
                } else {
                    if (cells.size < 4) continue
                    val ref = plainText(cells[0].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                    val name = plainText(cells[1].groupValues[2])
                    if (name.isEmpty()) continue
                    val dedupKey = "P|${ref.orEmpty().lowercase(Locale.ROOT)}|${normalizeAscii(name)}"
                    if (!seenKeys.add(dedupKey)) continue

                    val lengthM = parsePositiveInt(cells[2].groupValues[2])
                    val statusText = plainText(cells[3].groupValues[2])
                    val (status, reason) = parseCzechStatus(statusText)
                    val diffHtml = cells.getOrNull(5)?.groupValues?.getOrNull(2).orEmpty()
                    val difficulty = parseCzechDifficulty(
                        rawText = plainText(diffHtml),
                        classHint = extractAttr(diffHtml, ATTR_CLASS_REGEX)
                    )

                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        return ParsedHtmlResult(facilities = facilities)
    }

    private fun parseDolniMorava(
        statusHtml: String,
        snowHtml: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedHtmlResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (tableMatch in TABLE_REGEX.findAll(statusHtml)) {
            val tableBody = tableMatch.groupValues[2]
            val headers = extractNormalizedHeaders(tableBody)
            if (headers.none { it.contains("provoz") || it.contains("nazev") }) continue

            for (rowMatch in TR_REGEX.findAll(tableBody)) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (cells.size < 2) continue

                val statusHtmlCell = cells[0].groupValues[2]
                val statusLabel = extractAttr(statusHtmlCell, ATTR_TITLE_REGEX)
                    ?: plainText(statusHtmlCell).takeIf { it.isNotEmpty() }
                val statusClass = extractAttr(statusHtmlCell, ATTR_CLASS_REGEX)
                val (status, reason) = parseCzechStatus(
                    rawText = statusLabel,
                    fallbackClassHint = statusClass
                )

                val rawName = plainText(cells[1].groupValues[2])
                if (rawName.isEmpty()) continue

                val refMatch = REF_DASH_NAME_REGEX.find(rawName)
                val ref = refMatch?.groupValues?.getOrNull(1)?.trim()
                val cleanName = refMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: rawName

                val diffCellHtml = cells.getOrNull(2)?.groupValues?.getOrNull(2).orEmpty()
                val diffTitle = extractAttr(diffCellHtml, ATTR_TITLE_REGEX)
                val diffClass = extractAttr(diffCellHtml, ATTR_CLASS_REGEX)
                val difficulty = parseCzechDifficulty(
                    rawText = diffTitle ?: plainText(diffCellHtml),
                    classHint = diffClass
                )
                val lengthM = cells.getOrNull(3)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)

                facilities.add(
                    LiveFacilityStatus(
                        name = cleanName,
                        ref = ref,
                        kind = OsmFeatureKind.PISTE,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        difficultyTag = difficulty,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        // Extract snow depth from dedicated /pocasi page first, falling back to statusHtml snow-report
        val (minSnow, maxSnow) = extractDolniMoravaSnow(snowHtml)
            .let { if (it.first != null || it.second != null) it else extractDolniMoravaSnow(statusHtml) }

        val (openLifts, totalLifts) = extractDolniMoravaLiftCounts(snowHtml)
            .let { if (it.second != null) it else extractDolniMoravaLiftCounts(statusHtml) }

        return ParsedHtmlResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow,
            overrideOpenLiftsCount = openLifts,
            overrideTotalLiftsCount = totalLifts
        )
    }

    private fun extractDolniMoravaSnow(html: String?): Pair<Float?, Float?> {
        if (html.isNullOrBlank()) return null to null
        val match = DM_SNOW_REGEX.find(html) ?: return null to null
        return parseSnowDepthRangeMeters(plainText(match.groupValues[1]))
    }

    private fun extractDolniMoravaLiftCounts(html: String?): Pair<Int?, Int?> {
        if (html.isNullOrBlank()) return null to null
        val match = DM_LIFTS_SUMMARY_REGEX.find(html) ?: return null to null
        val text = plainText(match.groupValues[1])
        val pair = SLASH_PAIR_INT_REGEX.find(text) ?: return null to null
        val open = pair.groupValues[1].toIntOrNull()
        val total = pair.groupValues[2].toIntOrNull()
        return if (open != null && total != null && total > 0 && open in 0..total) {
            open to total
        } else {
            null to null
        }
    }

    private fun parseLipno(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedHtmlResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (tableMatch in TABLE_REGEX.findAll(html)) {
            val tableAttrs = tableMatch.groupValues[1]
            val tableBody = tableMatch.groupValues[2]
            val headers = extractNormalizedHeaders(tableBody)
            val isLipnoTable = tableAttrs.contains("tableProvoz", ignoreCase = true) ||
                headers.any { it.contains("sjezdovka") }
            if (!isLipnoTable) continue

            for (rowMatch in TR_REGEX.findAll(tableBody)) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (cells.size < 4) continue

                val statusHtmlCell = cells[0].groupValues[2]
                val statusLabel = extractAttr(statusHtmlCell, ATTR_TITLE_REGEX)
                    ?: plainText(statusHtmlCell).takeIf { it.isNotEmpty() }
                val statusClass = extractAttr(statusHtmlCell, ATTR_CLASS_REGEX)
                val (status, reason) = parseCzechStatus(statusLabel, statusClass)

                val ref = plainText(cells[1].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                val diffCellHtml = cells[2].groupValues[2]
                val difficulty = parseCzechDifficulty(
                    rawText = extractAttr(diffCellHtml, ATTR_TITLE_REGEX) ?: plainText(diffCellHtml),
                    classHint = extractAttr(diffCellHtml, ATTR_CLASS_REGEX)
                )
                val name = plainText(cells[3].groupValues[2])
                if (name.isEmpty()) continue

                val lengthM = cells.getOrNull(5)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        ref = ref,
                        kind = OsmFeatureKind.PISTE,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        difficultyTag = difficulty,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        val (minSnow, maxSnow) = LIPNO_SNOW_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let { parseSnowDepthRangeMeters("$it cm") }
            ?: (null to null)

        return ParsedHtmlResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun parseTanvaldskySpicak(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedHtmlResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (tableMatch in TABLE_REGEX.findAll(html)) {
            val tableBody = tableMatch.groupValues[2]
            val headers = extractNormalizedHeaders(tableBody)
            if (headers.none { it.contains("stav") }) continue

            val isSlopesTable = headers.any { it.contains("obtiznost") }
            val isLiftsTable = !isSlopesTable && headers.any { it.contains("kapacit") || it == "typ" }
            if (!isSlopesTable && !isLiftsTable) continue

            for (rowMatch in TR_REGEX.findAll(tableBody)) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (cells.size < 4) continue

                val statusText = plainText(cells[0].groupValues[2])
                val (status, reason) = parseCzechStatus(statusText)
                val ref = plainText(cells[1].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                val name = plainText(cells[2].groupValues[2])
                if (name.isEmpty()) continue

                if (isLiftsTable) {
                    val lengthM = parsePositiveInt(cells[3].groupValues[2])
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            lengthMeters = lengthM
                        )
                    )
                } else {
                    val diffHtml = cells[3].groupValues[2]
                    val difficulty = parseCzechDifficulty(
                        rawText = extractAttr(diffHtml, ATTR_ALT_REGEX) ?: plainText(diffHtml)
                    )
                    val lengthM = cells.getOrNull(4)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        val (minSnow, maxSnow) = TANVALD_SNOW_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let { parseSnowDepthRangeMeters("$it cm") }
            ?: (null to null)

        return ParsedHtmlResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun parseBila(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedHtmlResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        var minSnow: Float? = null
        var maxSnow: Float? = null

        for (tableMatch in TABLE_REGEX.findAll(html)) {
            val tableAttrs = tableMatch.groupValues[1]
            val tableBody = tableMatch.groupValues[2]

            // Skip weekly opening hours table
            if (tableAttrs.contains("--opening", ignoreCase = true)) continue

            val headers = extractNormalizedHeaders(tableBody)

            // Check snow summary table (no <th> headers, has "Sníh na sjezdovkách")
            if (headers.isEmpty()) {
                for (rowMatch in TR_REGEX.findAll(tableBody)) {
                    val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                    if (cells.size < 2) continue
                    val label = normalizeAscii(plainText(cells[0].groupValues[2]))
                    if (label.contains("snih na sjezdovk")) {
                        val (parsedMin, parsedMax) = parseSnowDepthRangeMeters(plainText(cells[1].groupValues[2]))
                        if (parsedMin != null) minSnow = parsedMin
                        if (parsedMax != null) maxSnow = parsedMax
                    }
                }
                continue
            }

            // Skip cross-country table ("Trasa" column without "Označení")
            if (headers.any { it.contains("trasa") } && headers.none { it.contains("oznaceni") }) {
                continue
            }

            val isSlopesTable = headers.any { it.contains("obtiznost") }
            val isLiftsTable = !isSlopesTable && headers.any { it.contains("kapacit") }
            if (!isSlopesTable && !isLiftsTable) continue

            for (rowMatch in TR_REGEX.findAll(tableBody)) {
                val trAttrs = rowMatch.groupValues[1]
                if (trAttrs.contains("spacer", ignoreCase = true) || trAttrs.contains("tr-head", ignoreCase = true)) {
                    continue
                }
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (cells.size < 4) continue

                val statusAttrs = cells[0].groupValues[1]
                val statusInner = cells[0].groupValues[2]
                val statusText = plainText(statusInner).takeIf { it.isNotEmpty() }
                val (status, baseReason) = parseBilaCellStatus(statusAttrs, statusInner, statusText)
                val reason = baseReason ?: statusText?.takeIf {
                    status == OperationalStatus.OPEN && !it.equals("x", ignoreCase = true)
                }

                val ref = plainText(cells[1].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                val name = plainText(cells[2].groupValues[2])
                if (name.isEmpty()) continue

                if (isLiftsTable) {
                    val lengthM = parsePositiveInt(cells[3].groupValues[2])
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            lengthMeters = lengthM
                        )
                    )
                } else {
                    val diffAttrs = cells[3].groupValues[1]
                    val diffText = plainText(cells[3].groupValues[2])
                    val difficulty = parseCzechDifficulty(
                        rawText = diffText,
                        classHint = extractAttr(diffAttrs, ATTR_CLASS_REGEX)
                    )
                    val lengthM = cells.getOrNull(4)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        return ParsedHtmlResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun parseBilaCellStatus(
        tdAttrs: String,
        tdInner: String,
        plainStatusText: String?
    ): Pair<OperationalStatus, String?> {
        val cssClass = extractAttr(tdAttrs, ATTR_CLASS_REGEX)?.lowercase(Locale.ROOT).orEmpty()
        return when {
            cssClass.contains("__open") || tdInner.contains("check-", ignoreCase = true) -> {
                OperationalStatus.OPEN to null
            }
            cssClass.contains("__close") || tdInner.contains("cross-", ignoreCase = true) -> {
                OperationalStatus.CLOSED to null
            }
            else -> parseCzechStatus(plainStatusText, cssClass)
        }
    }

    internal fun parseCzechStatus(
        rawText: String?,
        fallbackClassHint: String? = null
    ): Pair<OperationalStatus, String?> {
        val trimmed = rawText?.trim().orEmpty()
        val norm = normalizeAscii(trimmed)

        if (norm.isNotEmpty()) {
            // Weekend / scheduled operations (e.g. Klínovec "provoz so-ne")
            if (norm.contains("so ne") ||
                norm.contains("so-ne") ||
                norm.contains("vikend") ||
                norm.contains("planov") ||
                norm.contains("priprav") ||
                norm.contains("schedul")
            ) {
                return OperationalStatus.SCHEDULED to trimmed
            }

            // Wind hold
            if (norm.contains("vitr") || norm.contains("vietor") || norm.contains("wind") || norm.contains("vichr")) {
                return OperationalStatus.WIND_HOLD to trimmed
            }

            // Restricted / partial open
            if ((norm.contains("otevren") || norm.contains("provoz") || norm.contains("open")) &&
                (norm.contains("omezen") || norm.contains("castecn") || norm.contains("restrict") || norm.contains("partial"))
            ) {
                return OperationalStatus.OPEN to trimmed
            }

            val parsed = LiftieAndResortStatusParser.parseOperationalStatus(trimmed)
            if (parsed != OperationalStatus.UNKNOWN) {
                return parsed to null
            }
        }

        val hint = fallbackClassHint?.lowercase(Locale.ROOT).orEmpty()
        val fromClass = when {
            hint.contains("otevren") || hint.contains("__open") || hint.contains("status--2") -> OperationalStatus.OPEN
            hint.contains("zavren") || hint.contains("__close") || hint.contains("status--3") -> OperationalStatus.CLOSED
            hint.contains("status--1") -> OperationalStatus.OPEN
            else -> OperationalStatus.UNKNOWN
        }
        return fromClass to null
    }

    internal fun parseCzechDifficulty(rawText: String?, classHint: String? = null): String? {
        val norm = normalizeAscii(rawText.orEmpty())
        if (norm.isNotEmpty()) {
            when {
                norm.contains("freeride") -> return "freeride"
                norm.contains("stredni") && norm.contains("tezka") -> return "advanced"
                norm.contains("lehka") && norm.contains("stredni") -> return "intermediate"
                norm.contains("stredne") || norm.contains("stredni") || norm.contains("cerven") || norm.contains("medium") || norm.contains("intermediate") -> return "intermediate"
                norm.contains("tezka") || norm.contains("cern") || norm.contains("difficult") || norm.contains("advanced") || norm.contains("hard") -> return "advanced"
                norm.contains("lehka") || norm.contains("modr") || norm.contains("easy") -> return "easy"
            }
        }

        val hint = classHint?.lowercase(Locale.ROOT).orEmpty()
        return when {
            hint.contains("diff-easy") || hint.contains("diff--1") || hint.contains("diff1") || hint.contains("obtiznost--1") -> "easy"
            hint.contains("diff-medium") || hint.contains("diff--2") || hint.contains("diff2") || hint.contains("obtiznost--2") -> "intermediate"
            hint.contains("diff-hard") || hint.contains("diff-difficult") || hint.contains("diff--3") || hint.contains("diff3") || hint.contains("obtiznost--3") -> "advanced"
            hint.contains("diff--4") || hint.contains("diff4") || hint.contains("obtiznost--4") -> "intermediate"
            hint.contains("diff--5") || hint.contains("diff5") || hint.contains("obtiznost--5") -> "advanced"
            else -> null
        }
    }

    internal fun parseSnowDepthRangeMeters(rawText: String?): Pair<Float?, Float?> {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty()) return null to null

        SNOW_RANGE_CM_REGEX.find(text)?.let { m ->
            val a = m.groupValues[1].toIntOrNull()
            val b = m.groupValues[2].toIntOrNull()
            if (a != null && b != null && a > 0 && b > 0 && a <= 800 && b <= 800) {
                val minM = minOf(a, b) / 100f
                val maxM = maxOf(a, b) / 100f
                return minM to maxM
            }
        }

        SNOW_SINGLE_CM_REGEX.find(text)?.let { m ->
            val cm = m.groupValues[1].toIntOrNull()
            if (cm != null && cm in 1..800) {
                val meters = cm / 100f
                return meters to meters
            }
        }

        return null to null
    }

    private fun extractNormalizedHeaders(tableBody: String): List<String> =
        TH_REGEX.findAll(tableBody)
            .map { normalizeAscii(plainText(it.groupValues[1])) }
            .filter { it.isNotEmpty() }
            .toList()

    private fun extractAttr(fragment: String, regex: Regex): String? =
        regex.find(fragment)?.groupValues?.getOrNull(1)
            ?.let(TmrResortStatusParser::decodeHtmlEntities)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun plainText(html: String): String =
        TmrResortStatusParser.extractPlainText(html)

    private fun parsePositiveInt(html: String): Int? {
        val clean = plainText(html).replace(" ", "")
        return INTEGER_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun normalizeAscii(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return ascii.lowercase(Locale.ROOT)
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
