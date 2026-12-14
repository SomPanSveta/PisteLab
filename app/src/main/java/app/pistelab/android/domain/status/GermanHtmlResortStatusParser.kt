package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.text.Normalizer
import java.util.Locale

/**
 * German ski resorts served via pure-Kotlin SSR HTML status page parsers.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class GermanHtmlResortKey(
    val slug: String,
    val canonicalName: String,
    val providerName: String,
    val statusUrl: String,
    val snowUrl: String? = null
) {
    WINKLMOOSALM(
        slug = "winklmoosalm",
        canonicalName = "Winklmoosalm – Steinplatte",
        providerName = "Winklmoosalm-Steinplatte (winklmoosalm.de)",
        statusUrl = "https://www.winklmoosalm.de/anlagen"
    ),
    OBERJOCH(
        slug = "oberjoch",
        canonicalName = "Oberjoch – Bad Hindelang",
        providerName = "Bergbahnen Hindelang-Oberjoch (bergbahnen-hindelang-oberjoch.de)",
        statusUrl = "https://www.bergbahnen-hindelang-oberjoch.de/status/"
    ),
    WILLINGEN(
        slug = "willingen",
        canonicalName = "Willingen (Sauerland)",
        providerName = "Skigebiet Willingen (skigebiet-willingen.de)",
        statusUrl = "https://www.skigebiet-willingen.de/news-vom-skigebiet/lift-und-pistenstatus/"
    ),
    WURMBERG(
        slug = "wurmberg",
        canonicalName = "Wurmberg – Braunlage",
        providerName = "Wurmbergseilbahn (wurmberg-seilbahn.de)",
        statusUrl = "https://www.wurmberg-seilbahn.de/uebersicht-lifte-pisten.html"
    ),
    WENDELSTEIN(
        slug = "wendelstein",
        canonicalName = "Wendelstein",
        providerName = "Wendelsteinbahn (wendelsteinbahn.de)",
        statusUrl = "https://www.wendelsteinbahn.de/wetter"
    );
}

/**
 * Pure-Kotlin resilient SSR HTML parsers for German ski resorts without an Intermaps JSON feed:
 * - Winklmoosalm – Steinplatte (`winklmoosalm.de/anlagen`) — 4 Tailwind tables (13 lifts, 20 slopes)
 * - Oberjoch / Bad Hindelang (`bergbahnen-hindelang-oberjoch.de/status/`) — `.status-box.lifts` & `.status-box.skiruns`
 * - Willingen / Sauerland (`skigebiet-willingen.de/news-vom-skigebiet/lift-und-pistenstatus/`) — lifts/carpets + per-lift snow depth & floodlight
 * - Wurmberg / Braunlage (`wurmberg-seilbahn.de/uebersicht-lifte-pisten.html`) — lifts + slopes with difficulty
 * - Wendelstein (`wendelsteinbahn.de/wetter`) — Zahnradbahn & Seilbahn + snow depth (Messstation Soin)
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for snow depth & length).
 * Never throws on malformed or changed HTML; returns `Result.failure(...)` instead.
 */
object GermanHtmlResortStatusParser {

    private val TABLE_REGEX = Regex("""<table\b([^>]*)>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val TBODY_REGEX = Regex("""<tbody\b[^>]*>([\s\S]*?)</tbody>""", RegexOption.IGNORE_CASE)
    private val TR_REGEX = Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TR_START_REGEX = Regex("""<tr\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val CELL_START_REGEX = Regex("""<t[dh]\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val TH_REGEX = Regex("""<th\b[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)
    private val LI_REGEX = Regex("""<li\b([^>]*)>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
    private val H3_REGEX = Regex("""<h3\b[^>]*>([\s\S]*?)</h3>""", RegexOption.IGNORE_CASE)
    private val P_REGEX = Regex("""<p\b[^>]*>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)
    private val TAG_REGEX = Regex("""<[^>]+>""")

    private val ATTR_CLASS_REGEX = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TITLE_REGEX = Regex("""\btitle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ALT_REGEX = Regex("""\balt\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_SRC_REGEX = Regex("""\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TOOLTIP_REGEX = Regex("""\bdata-tooltip\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val PAREN_HASH_REF_REGEX = Regex("""\(#([A-Za-z0-9]{1,5})\)""")
    private val LEADING_CODE_NAME_REGEX = Regex("""^([A-Za-z]{1,2}\d?|\d{1,3}[A-Za-z]?)\s+(.+)$""")
    private val SNOW_RANGE_CM_REGEX = Regex("""(\d{1,3}(?:[.,]\d+)?)\s*[-–—/]\s*(\d{1,3}(?:[.,]\d+)?)\s*cm""", RegexOption.IGNORE_CASE)
    private val SNOW_SINGLE_CM_REGEX = Regex("""(\d{1,3}(?:[.,]\d+)?)\s*cm""", RegexOption.IGNORE_CASE)

    // Oberjoch patterns
    private val OBERJOCH_STATUS_BOX_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])status-box(?=[\s"'])[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val OBERJOCH_UL_REGEX = Regex("""<ul\b([^>]*)>([\s\S]*?)</ul>""", RegexOption.IGNORE_CASE)
    private val OBERJOCH_STATUS_ICON_REGEX = Regex(
        """<span\b([^>]*class\s*=\s*["'][^"']*(?<=[\s"'])status-icon(?=[\s"'])[^"']*["'][^>]*)>[\s\S]*?</span>""",
        RegexOption.IGNORE_CASE
    )

    // Willingen patterns
    private val WILLINGEN_INFOBOX_CONTENT_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])infobox-content(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )

    // Wendelstein patterns
    private val WENDELSTEIN_BETRIEBSINFO_REGEX = Regex(
        """<h2\b[^>]*>\s*Betriebsinfo\s*</h2>[\s\S]*?<ul\b[^>]*>([\s\S]*?)</ul>""",
        RegexOption.IGNORE_CASE
    )
    private val WENDELSTEIN_LIST_ICON_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])listIcon(?=[\s"'])[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val WENDELSTEIN_SNOW_REGEX = Regex(
        """(?:Gesamtschneeh[öo]he|Schneeh[öo]he)\s*:\s*(?:<[^>]+>\s*)*(\d{1,3}(?:[.,]\d+)?(?:\s*[-–—/]\s*\d{1,3}(?:[.,]\d+)?)?\s*cm)""",
        RegexOption.IGNORE_CASE
    )

    private data class ParsedGermanResult(
        val facilities: List<LiveFacilityStatus>,
        val minSnowDepthMeters: Float? = null,
        val maxSnowDepthMeters: Float? = null
    )

    fun parseResort(
        key: GermanHtmlResortKey,
        statusHtml: String,
        snowHtml: String? = null,
        sourceName: String = key.providerName,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        if (statusHtml.isBlank()) {
            return Result.failure(
                IllegalArgumentException("Empty HTML payload for ${key.canonicalName}")
            )
        }

        val parsed = runCatching {
            when (key) {
                GermanHtmlResortKey.WINKLMOOSALM -> parseWinklmoosalm(statusHtml, sourceName, fetchedAtEpochMs)
                GermanHtmlResortKey.OBERJOCH -> parseOberjoch(statusHtml, sourceName, fetchedAtEpochMs)
                GermanHtmlResortKey.WILLINGEN -> parseWillingen(statusHtml, sourceName, fetchedAtEpochMs)
                GermanHtmlResortKey.WURMBERG -> parseWurmberg(statusHtml, sourceName, fetchedAtEpochMs)
                GermanHtmlResortKey.WENDELSTEIN -> parseWendelstein(statusHtml, snowHtml, sourceName, fetchedAtEpochMs)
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
            providerName = sourceName,
            isLiveOperatorFeed = true,
            facilities = parsed.facilities
        )

        val snapshot = base.copy(
            minSnowDepthMeters = parsed.minSnowDepthMeters ?: base.minSnowDepthMeters,
            maxSnowDepthMeters = parsed.maxSnowDepthMeters ?: base.maxSnowDepthMeters
        )

        return Result.success(snapshot)
    }

    // 1. WINKLMOOSALM – STEINPLATTE (winklmoosalm.de/anlagen)
    private fun parseWinklmoosalm(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedGermanResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (tableMatch in TABLE_REGEX.findAll(html)) {
            val tableBody = tableMatch.groupValues[2]
            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            val dataRows = TR_REGEX.findAll(rowScope).mapNotNull { row ->
                val inner = row.groupValues[2]
                if (TH_REGEX.containsMatchIn(inner)) return@mapNotNull null
                val cells = TD_REGEX.findAll(inner).toList()
                cells.takeIf { it.size >= 3 }
            }.toList()

            if (dataRows.isEmpty()) continue

            val kind = classifyWinklmoosalmTable(dataRows) ?: continue

            for (cells in dataRows) {
                val name = plainText(cells[0].groupValues[2])
                if (name.isEmpty()) continue

                val typeCellHtml = cells[1].groupValues[2]
                val typeText = plainText(typeCellHtml)
                val statusCellHtml = cells[2].groupValues[2]
                val statusClass = extractAllClasses(statusCellHtml)
                val statusTitle = extractAttr(statusCellHtml, ATTR_TITLE_REGEX)
                val statusText = statusTitle ?: plainText(statusCellHtml).takeIf { it.isNotEmpty() }
                val (status, reason) = parseGermanStatus(statusText, statusClass)

                if (kind == OsmFeatureKind.PISTE) {
                    val ref = PAREN_HASH_REF_REGEX.find(name)?.groupValues?.getOrNull(1)
                    val difficulty = parseGermanDifficulty(
                        rawText = typeText,
                        classHint = extractAllClasses(typeCellHtml)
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
                            difficultyTag = difficulty
                        )
                    )
                } else {
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName
                        )
                    )
                }
            }
        }

        return ParsedGermanResult(facilities = facilities)
    }

    private fun classifyWinklmoosalmTable(rows: List<List<MatchResult>>): OsmFeatureKind? {
        var liftVotes = 0
        var slopeVotes = 0
        for (cells in rows) {
            val typeHtml = cells[1].groupValues[2]
            val normType = normalizeGerman(plainText(typeHtml))
            when {
                normType.contains("gondel") ||
                    normType.contains("sessel") ||
                    normType.contains("schlepp") ||
                    normType.contains("seilbahn") ||
                    normType.contains("forderband") ||
                    normType.contains("personen") -> liftVotes++
                normType == "leicht" ||
                    normType == "mittel" ||
                    normType == "schwer" ||
                    normType.contains("skiroute") ||
                    typeHtml.contains("bg-blue-", ignoreCase = true) -> slopeVotes++
            }
        }
        return when {
            slopeVotes > liftVotes && slopeVotes > 0 -> OsmFeatureKind.PISTE
            liftVotes > 0 -> OsmFeatureKind.AERIALWAY
            else -> null
        }
    }

    // 2. OBERJOCH – BAD HINDELANG (bergbahnen-hindelang-oberjoch.de/status/)
    private fun parseOberjoch(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedGermanResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (boxSlice in sliceByStartPattern(html, OBERJOCH_STATUS_BOX_START_REGEX)) {
            val openingTagEnd = boxSlice.indexOf('>')
            if (openingTagEnd < 0) continue
            val boxClasses = extractAttr(boxSlice.substring(0, openingTagEnd + 1), ATTR_CLASS_REGEX)
                ?.lowercase(Locale.ROOT)
                ?.split(WHITESPACE_REGEX)
                ?.toSet()
                .orEmpty()

            val kind = when {
                "lifts" in boxClasses -> OsmFeatureKind.AERIALWAY
                "skiruns" in boxClasses -> OsmFeatureKind.PISTE
                else -> continue // Explicitly skips `huts` (Gastronomie) and other non-ski boxes
            }

            val ulMatch = OBERJOCH_UL_REGEX.find(boxSlice) ?: continue
            val ulInner = ulMatch.groupValues[2]

            for (liMatch in LI_REGEX.findAll(ulInner)) {
                val liBody = liMatch.groupValues[2]
                val iconMatch = OBERJOCH_STATUS_ICON_REGEX.find(liBody)
                val iconAttrs = iconMatch?.groupValues?.getOrNull(1).orEmpty()
                val iconClass = extractAttr(iconAttrs, ATTR_CLASS_REGEX)
                val iconTitle = extractAttr(iconAttrs, ATTR_TITLE_REGEX)
                val (status, reason) = parseGermanStatus(iconTitle, iconClass)

                val bodyWithoutIcon = if (iconMatch != null) {
                    liBody.removeRange(iconMatch.range)
                } else {
                    liBody
                }
                val name = plainText(bodyWithoutIcon)
                if (name.isEmpty()) continue

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        kind = kind,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName
                    )
                )
            }
        }

        return ParsedGermanResult(facilities = facilities)
    }

    // 3. WILLINGEN (SAUERLAND) (skigebiet-willingen.de/news-vom-skigebiet/lift-und-pistenstatus/)
    private fun parseWillingen(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedGermanResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val seenRefs = HashSet<String>()

        for (tableMatch in TABLE_REGEX.findAll(html)) {
            val tableBody = tableMatch.groupValues[2]
            val headers = extractNormalizedHeaders(tableBody)
            // Target the winter ski-lift table ("Liftanlagen", "Liftstatus", "Schneehöhe");
            // skip the summer-only "Sommerbahnen im Winterbetrieb" table to avoid duplicating
            // Ettelsberg Seilbahn pedestrian status or pulling in summer coasters.
            val isWinterLiftTable = headers.any { it.contains("liftanlagen") || it.contains("liftstatus") } ||
                (headers.any { it.contains("schnee") } && headers.any { it.contains("flutlicht") })
            if (!isWinterLiftTable) continue

            // Willingen HTML omits closing </tr> and trailing </td> tags, so slice rows by <tr...>
            val rowSlices = sliceByStartPattern(tableBody, TR_START_REGEX)
            for (rowSlice in rowSlices) {
                if (TH_REGEX.containsMatchIn(rowSlice)) continue
                val cells = splitWillingenCells(rowSlice)
                if (cells.size < 4) continue

                val ref = plainText(cells[0]).takeIf { it.isNotEmpty() && it != "-" }
                if (ref != null && ref.equals("Nr.", ignoreCase = true)) continue

                val liftTypeTooltip = extractAttr(cells[1], ATTR_TOOLTIP_REGEX).orEmpty()
                val pisteTypeCell = cells.getOrNull(8).orEmpty()
                val pisteTypeTooltip = extractAttr(pisteTypeCell, ATTR_TOOLTIP_REGEX)
                    ?: extractAttr(pisteTypeCell, ATTR_ALT_REGEX)
                    ?: plainText(pisteTypeCell)

                // Skip pure toboggan/sledding conveyors ("Rodelbahn")
                val normPisteType = normalizeGerman(pisteTypeTooltip)
                if (normPisteType.contains("rodelbahn") || normalizeGerman(liftTypeTooltip).contains("rodelbahn")) {
                    continue
                }

                val name = plainText(cells[2])
                if (name.isEmpty()) continue
                val dedupKey = (ref ?: normalizeGerman(name)).lowercase(Locale.ROOT)
                if (!seenRefs.add(dedupKey)) continue

                val statusCell = cells[3]
                val statusText = extractAttr(statusCell, ATTR_TOOLTIP_REGEX)
                    ?: extractAttr(statusCell, ATTR_ALT_REGEX)
                    ?: plainText(statusCell).takeIf { it.isNotEmpty() }
                val statusHint = extractAttr(statusCell, ATTR_SRC_REGEX)
                val (status, baseReason) = parseGermanStatus(statusText, statusHint)

                val floodlightCell = cells.getOrNull(4).orEmpty()
                val floodlightTooltip = extractAttr(floodlightCell, ATTR_TOOLTIP_REGEX)
                    ?: extractAttr(floodlightCell, ATTR_ALT_REGEX)
                val floodlightSrc = extractAttr(floodlightCell, ATTR_SRC_REGEX).orEmpty()
                val hasActiveFloodlight = isWillingenFloodlightActive(floodlightTooltip, floodlightSrc)

                val snowCell = cells.getOrNull(5).orEmpty()
                val (snowMinM, _) = parseSnowDepthRangeMeters(plainText(snowCell))

                val infoCell = cells.getOrNull(7).orEmpty()
                val infoText = WILLINGEN_INFOBOX_CONTENT_REGEX.find(infoCell)
                    ?.groupValues?.getOrNull(1)
                    ?.let(::plainText)
                    ?.takeIf { it.isNotEmpty() }

                val difficulty = parseGermanDifficulty(
                    rawText = pisteTypeTooltip,
                    classHint = extractAttr(pisteTypeCell, ATTR_SRC_REGEX)
                )

                val reasonParts = ArrayList<String>(2)
                if (hasActiveFloodlight) {
                    reasonParts.add(floodlightTooltip?.trim().takeUnless { it.isNullOrEmpty() } ?: "Flutlicht")
                }
                if (baseReason != null) {
                    reasonParts.add(baseReason)
                } else if (infoText != null && status == OperationalStatus.OPEN) {
                    reasonParts.add(infoText)
                }
                val combinedReason = reasonParts.joinToString(" · ").takeIf { it.isNotEmpty() }

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        ref = ref,
                        kind = OsmFeatureKind.AERIALWAY,
                        status = status,
                        reasonMessage = combinedReason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        snowDepthMeters = snowMinM,
                        difficultyTag = difficulty
                    )
                )
            }
        }

        // LiftieAndResortStatusParser.buildSnapshot only aggregates snow depths from pistes,
        // so aggregate Willingen's per-lift snow depths explicitly (preferring open lifts).
        val openSnows = facilities
            .filter { it.status == OperationalStatus.OPEN }
            .mapNotNull { it.snowDepthMeters?.takeIf { d -> d.isFinite() && d > 0f } }
        val effectiveSnows = openSnows.ifEmpty {
            facilities.mapNotNull { it.snowDepthMeters?.takeIf { d -> d.isFinite() && d > 0f } }
        }

        return ParsedGermanResult(
            facilities = facilities,
            minSnowDepthMeters = effectiveSnows.minOrNull(),
            maxSnowDepthMeters = effectiveSnows.maxOrNull()
        )
    }

    private fun splitWillingenCells(rowSlice: String): List<String> {
        val starts = CELL_START_REGEX.findAll(rowSlice).toList()
        if (starts.isEmpty()) return emptyList()
        val result = ArrayList<String>(starts.size)
        for (i in starts.indices) {
            val contentStart = starts[i].range.last + 1
            val contentEnd = if (i + 1 < starts.size) starts[i + 1].range.first else rowSlice.length
            val rawCell = rowSlice.substring(contentStart, contentEnd)
            val cleaned = rawCell
                .substringBefore("</td>")
                .substringBefore("</TD>")
                .substringBefore("</th>")
                .substringBefore("</TH>")
                .substringBefore("</tr>")
                .substringBefore("</TR>")
            result.add(cleaned)
        }
        return result
    }

    private fun isWillingenFloodlightActive(tooltip: String?, src: String): Boolean {
        val norm = normalizeGerman(tooltip.orEmpty())
        if (norm.contains("kein flutlicht") || norm.contains("nicht")) return false
        if (src.contains("button-f-gruen", ignoreCase = true) || src.contains("gruen", ignoreCase = true)) {
            return true
        }
        return norm.contains("flutlicht") &&
            (norm.contains("heute") || norm.contains("aktiv") || norm.contains("betrieb") || norm.contains("geoffnet"))
    }

    // 4. WURMBERG – BRAUNLAGE (wurmberg-seilbahn.de/uebersicht-lifte-pisten.html)
    private fun parseWurmberg(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedGermanResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (tableMatch in TABLE_REGEX.findAll(html)) {
            val tableBody = tableMatch.groupValues[2]
            val headers = extractNormalizedHeaders(tableBody)
            // Skip summary table ("Anzahl", "davon geöffnet")
            if (headers.any { it.contains("anzahl") || it.contains("davon") }) continue
            if (headers.none { it.contains("name") } || headers.none { it.contains("status") }) continue

            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            for (rowMatch in TR_REGEX.findAll(rowScope)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner)) continue
                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 3) continue

                val rawName = plainText(cells[0].groupValues[2])
                if (rawName.isEmpty()) continue
                val typeText = plainText(cells[1].groupValues[2])
                val normType = normalizeGerman(typeText)

                val kind = when {
                    normType.contains("piste") ||
                        normType.contains("skiroute") ||
                        normType.contains("abfahrt") ||
                        normType.contains("leicht") ||
                        normType.contains("mittel") ||
                        normType.contains("schwer") -> OsmFeatureKind.PISTE
                    normType.contains("bahn") ||
                        normType.contains("lift") ||
                        normType.contains("forderband") ||
                        normType.contains("eub") ||
                        normType.contains("sessel") ||
                        normType.contains("gondel") -> OsmFeatureKind.AERIALWAY
                    else -> continue
                }

                val statusCellHtml = cells[2].groupValues[2]
                val statusClass = extractAllClasses(statusCellHtml)
                val statusText = plainText(statusCellHtml)
                val (status, reason) = parseGermanStatus(statusText, statusClass)

                if (kind == OsmFeatureKind.AERIALWAY) {
                    val codeMatch = LEADING_CODE_NAME_REGEX.find(rawName)
                    val ref = codeMatch?.groupValues?.getOrNull(1)?.trim()
                    val cleanName = codeMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: rawName
                    facilities.add(
                        LiveFacilityStatus(
                            name = cleanName,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName
                        )
                    )
                } else {
                    val difficulty = parseGermanDifficulty(typeText)
                    facilities.add(
                        LiveFacilityStatus(
                            name = rawName,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty
                        )
                    )
                }
            }
        }

        return ParsedGermanResult(facilities = facilities)
    }

    // 5. WENDELSTEIN (wendelsteinbahn.de/wetter)
    private fun parseWendelstein(
        statusHtml: String,
        snowHtml: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedGermanResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val seenNames = HashSet<String>()

        val betriebsinfoListHtml = WENDELSTEIN_BETRIEBSINFO_REGEX.find(statusHtml)
            ?.groupValues?.getOrNull(1)
            ?: statusHtml

        for (liMatch in LI_REGEX.findAll(betriebsinfoListHtml)) {
            val liBody = liMatch.groupValues[2]
            val title = H3_REGEX.find(liBody)?.groupValues?.getOrNull(1)?.let(::plainText).orEmpty()
            if (title.isEmpty()) continue

            val normTitle = normalizeGerman(title)
            val kind = when {
                normTitle.contains("seilbahn") ||
                    normTitle.contains("zahnradbahn") ||
                    normTitle.contains("skilift") ||
                    normTitle.contains("schlepplift") ||
                    normTitle.contains("sesselbahn") ||
                    normTitle.contains("lift") -> OsmFeatureKind.AERIALWAY
                normTitle.contains("abfahrt") ||
                    normTitle.contains("piste") -> OsmFeatureKind.PISTE
                else -> continue // Skip Wendelsteinhaus, Wendelsteinstüberl, Wendelsteinhöhle, Gipfelweg, Panoramaweg
            }

            if (!seenNames.add(normTitle)) continue

            val iconClass = WENDELSTEIN_LIST_ICON_REGEX.find(liBody)?.groupValues?.getOrNull(1)
            val detailsText = P_REGEX.find(liBody)?.groupValues?.getOrNull(1)?.let(::plainText).orEmpty()
            val (status, parsedReason) = parseGermanStatus(
                rawText = detailsText.takeIf { it.isNotEmpty() },
                fallbackClassHint = iconClass
            )
            val reason = parsedReason ?: detailsText.takeIf {
                it.isNotEmpty() && status != OperationalStatus.OPEN
            }

            facilities.add(
                LiveFacilityStatus(
                    name = title,
                    kind = kind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName
                )
            )
        }

        val snowSource = snowHtml?.takeIf { it.isNotBlank() } ?: statusHtml
        val (minSnow, maxSnow) = extractWendelsteinSnow(snowSource)
            .let { if (it.first != null || it.second != null) it else extractWendelsteinSnow(statusHtml) }

        return ParsedGermanResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun extractWendelsteinSnow(html: String): Pair<Float?, Float?> {
        val match = WENDELSTEIN_SNOW_REGEX.find(html) ?: return null to null
        return parseSnowDepthRangeMeters(plainText(match.groupValues[1]))
    }

    internal fun parseGermanStatus(
        rawText: String?,
        fallbackClassHint: String? = null
    ): Pair<OperationalStatus, String?> {
        val trimmed = rawText?.trim().orEmpty()
        val norm = normalizeGerman(trimmed)

        if (norm.isNotEmpty()) {
            // 1. Wind / storm hold
            if (norm.contains("sturm") ||
                norm.contains("orkan") ||
                norm.contains("windbedingt") ||
                norm.contains("windpause") ||
                norm.contains("wegen wind") ||
                norm.contains("starker wind")
            ) {
                return OperationalStatus.WIND_HOLD to trimmed
            }

            // 2. Scheduled / standby / preparation
            if (norm.contains("in vorbereitung") ||
                norm.contains("vorbereitung") ||
                norm.contains("geplant") ||
                norm.contains("standby") ||
                norm.contains("bereitschaft") ||
                norm.contains("wochenende") ||
                norm.contains("sa-so") ||
                norm.contains("sa/so") ||
                norm.contains("saisonbeginn") ||
                norm.contains("scheduled")
            ) {
                return OperationalStatus.SCHEDULED to trimmed
            }

            // 3. Explicit closed / out-of-service (MUST precede "in betrieb" / "geoffnet" checks!)
            if (norm.contains("nicht in betrieb") ||
                norm.contains("ausser betrieb") ||
                norm.contains("kein betrieb") ||
                norm.contains("kein skibetrieb") ||
                norm.contains("geschlossen") ||
                norm.contains("gesperrt") ||
                norm.contains("revision") ||
                norm.contains("wartung") ||
                norm.contains("saisonende") ||
                norm.contains("sommerpause") ||
                norm == "zu" ||
                norm == "closed"
            ) {
                val hasReasonContext = norm.contains("revision") ||
                    norm.contains("wartung") ||
                    norm.contains("witterung") ||
                    norm.contains("saisonende") ||
                    norm.contains("sommerpause") ||
                    norm.contains("lawin") ||
                    norm.contains("schneemangel")
                return OperationalStatus.CLOSED to trimmed.takeIf { hasReasonContext }
            }

            // 4. Partially open / restricted operation
            if (norm.contains("teilweise geoffnet") ||
                norm.contains("teilweise in betrieb") ||
                norm.contains("eingeschrankt") ||
                norm.contains("teilbetrieb")
            ) {
                return OperationalStatus.OPEN to trimmed
            }

            // 5. Open / operating
            if (norm.contains("geoffnet") ||
                norm.contains("in betrieb") ||
                norm.contains("fahrbetrieb") ||
                norm.contains("skibetrieb") ||
                norm == "offen" ||
                norm == "open"
            ) {
                return OperationalStatus.OPEN to null
            }

            val fallback = LiftieAndResortStatusParser.parseOperationalStatus(trimmed)
            if (fallback != OperationalStatus.UNKNOWN) {
                return fallback to null
            }
        }

        val hint = fallbackClassHint?.lowercase(Locale.ROOT).orEmpty()
        if (hint.isNotEmpty()) {
            val tokens = hint.split(WHITESPACE_REGEX).toSet()
            val fromHint = when {
                hint.contains("status-hold") || hint.contains("wind-hold") || hint.contains("wind_hold") ->
                    OperationalStatus.WIND_HOLD
                hint.contains("bg-amber-") ||
                    hint.contains("bg-yellow-") ||
                    hint.contains("bg-orange-") ||
                    hint.contains("status-scheduled") ||
                    hint.contains("status-standby") ||
                    hint.contains("button-r-gelb") ||
                    "standby" in tokens ||
                    "scheduled" in tokens -> OperationalStatus.SCHEDULED
                hint.contains("bg-red-") ||
                    hint.contains("status-closed") ||
                    hint.contains("status-red") ||
                    hint.contains("icon-close") ||
                    hint.contains("button-r-rot") ||
                    "closed" in tokens -> OperationalStatus.CLOSED
                hint.contains("bg-emerald-") ||
                    hint.contains("bg-green-") ||
                    hint.contains("status-open") ||
                    hint.contains("status-green") ||
                    hint.contains("icon-checkmark") ||
                    hint.contains("icon-open") ||
                    hint.contains("button-r-gruen") ||
                    "open" in tokens -> OperationalStatus.OPEN
                else -> OperationalStatus.UNKNOWN
            }
            if (fromHint != OperationalStatus.UNKNOWN) {
                return fromHint to null
            }
        }

        return OperationalStatus.UNKNOWN to null
    }

    internal fun parseGermanDifficulty(rawText: String?, classHint: String? = null): String? {
        val norm = normalizeGerman(rawText.orEmpty())
        if (norm.isNotEmpty()) {
            when {
                norm.contains("freeride") || norm.contains("skiroute") -> return "freeride"
                norm.contains("kinderland") || norm.contains("anfanger") || norm.contains("ubung") || norm.contains("novice") -> return "novice"
                norm.contains("schwer") || norm.contains("schwarz") || norm.contains("black") || norm.contains("advanced") || norm.contains("difficult") -> return "advanced"
                norm.contains("mittel") || norm.contains("rote piste") || norm == "rot" || norm.contains("red") || norm.contains("intermediate") || norm.contains("medium") -> return "intermediate"
                norm.contains("leicht") || norm.contains("blau") || norm.contains("blue") || norm.contains("easy") -> return "easy"
            }
        }

        val hint = classHint?.lowercase(Locale.ROOT).orEmpty()
        return when {
            hint.contains("bg-blue-") || hint.contains("pic-ski-b") || hint.contains("diff-easy") -> "easy"
            hint.contains("bg-red-") || hint.contains("pic-ski-r") || hint.contains("diff-medium") -> "intermediate"
            hint.contains("bg-gray-800") || hint.contains("bg-gray-900") || hint.contains("bg-black") || hint.contains("pic-ski-s") || hint.contains("diff-hard") -> "advanced"
            else -> null
        }
    }

    internal fun parseSnowDepthRangeMeters(rawText: String?): Pair<Float?, Float?> {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty()) return null to null

        SNOW_RANGE_CM_REGEX.find(text)?.let { m ->
            val a = m.groupValues[1].replace(',', '.').toFloatOrNull()
            val b = m.groupValues[2].replace(',', '.').toFloatOrNull()
            if (a != null && b != null && a > 0f && b > 0f && a <= 800f && b <= 800f) {
                val minM = minOf(a, b) / 100f
                val maxM = maxOf(a, b) / 100f
                return minM to maxM
            }
        }

        SNOW_SINGLE_CM_REGEX.find(text)?.let { m ->
            val cm = m.groupValues[1].replace(',', '.').toFloatOrNull()
            if (cm != null && cm > 0f && cm <= 800f) {
                val meters = cm / 100f
                return meters to meters
            }
        }

        return null to null
    }

    private fun extractNormalizedHeaders(tableBody: String): List<String> =
        TH_REGEX.findAll(tableBody)
            .map { normalizeGerman(plainText(it.groupValues[1])) }
            .filter { it.isNotEmpty() }
            .toList()

    private fun extractAllClasses(fragment: String): String =
        ATTR_CLASS_REGEX.findAll(fragment)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    private fun extractAttr(fragment: String, regex: Regex): String? =
        regex.find(fragment)?.groupValues?.getOrNull(1)
            ?.let(::decodeGermanHtmlEntities)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun sliceByStartPattern(html: String, startRegex: Regex): List<String> {
        val starts = startRegex.findAll(html).map { it.range.first }.toList()
        if (starts.isEmpty()) return emptyList()
        val slices = ArrayList<String>(starts.size)
        for (i in starts.indices) {
            val end = if (i + 1 < starts.size) starts[i + 1] else html.length
            slices.add(html.substring(starts[i], end))
        }
        return slices
    }

    internal fun plainText(html: String): String {
        val stripped = TAG_REGEX.replace(html, " ")
        val decoded = decodeGermanHtmlEntities(stripped)
        return WHITESPACE_REGEX.replace(decoded, " ").trim()
    }

    internal fun decodeGermanHtmlEntities(raw: String): String {
        val withoutSoftHyphen = raw
            .replace("&shy;", "")
            .replace("\u00AD", "")
        if (!withoutSoftHyphen.contains('&')) return withoutSoftHyphen
        val germanDecoded = withoutSoftHyphen
            .replace("&auml;", "ä")
            .replace("&ouml;", "ö")
            .replace("&uuml;", "ü")
            .replace("&Auml;", "Ä")
            .replace("&Ouml;", "Ö")
            .replace("&Uuml;", "Ü")
            .replace("&szlig;", "ß")
            .replace("&deg;", "°")
        return TmrResortStatusParser.decodeHtmlEntities(germanDecoded)
            .replace("\u00AD", "")
    }

    private fun normalizeGerman(raw: String): String {
        val lowered = raw.trim()
            .replace("ß", "ss")
            .replace("ẞ", "ss")
            .lowercase(Locale.ROOT)
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return WHITESPACE_REGEX.replace(ascii, " ").trim()
    }
}
