package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin resilient JSON/HTML parsers for native Polish ski resort live status feeds:
 * - Tatry Super Ski / Bergregions public widget JSON API (8 resorts)
 * - Polskie Koleje Linowe (PKL) SSR HTML tables (Kasprowy Wierch, Jaworzyna Krynicka, Mosorny Groń)
 * - Zieleniec Sport Arena Webflow SSR HTML (`zieleniec.pl/zima/aktualne-warunki`)
 * - Czarna Góra Resort SSR HTML tables (`czarnagora.pl/komunikat-narciarski`)
 * - Karpacz Ski Arena (Kopa) SSR HTML tables (`karpaczskiarena.pl`)
 * - Szklarska Poręba – Ski Arena Szrenica Elementor SSR HTML (`szrenicaskiarena.pl`)
 * - Świeradów-Zdrój – Ski & Sun SSR HTML (`skisun.pl/warunki-pogodowe/`)
 * - Wisła – Soszów SSR HTML tables (`soszow.pl/`)
 * - Wiślański Skipass SSR summary table (`wislanskiskipass.pl/stoki-narciarskie`)
 * - Korbielów – Pilsko SSR HTML tables (`pilsko.org/stacja-narciarska/`)
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for snow depth, length, elevation).
 * Never throws on malformed or empty payloads.
 */
object PolishNativeResortStatusParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class ParsedFeedResult(
        val facilities: List<LiveFacilityStatus> = emptyList(),
        val minSnowDepthMeters: Float? = null,
        val maxSnowDepthMeters: Float? = null,
        val openLiftsOverride: Int? = null,
        val totalLiftsOverride: Int? = null,
        val openPistesOverride: Int? = null,
        val totalPistesOverride: Int? = null
    ) {
        val hasLiveData: Boolean
            get() = facilities.isNotEmpty() ||
                (totalLiftsOverride != null && totalLiftsOverride > 0) ||
                (totalPistesOverride != null && totalPistesOverride > 0)
    }

    // Generic HTML & regex helpers
    private val SCRIPT_STYLE_REGEX = Regex("""<(script|style)\b[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val NUMERIC_DEC_ENTITY_REGEX = Regex("""&#(\d{1,7});""")
    private val NUMERIC_HEX_ENTITY_REGEX = Regex("""&#x([0-9a-fA-F]{1,6});""", RegexOption.IGNORE_CASE)

    private val TABLE_REGEX = Regex("""<table\b([^>]*)>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val THEAD_REGEX = Regex("""<thead\b[^>]*>([\s\S]*?)</thead>""", RegexOption.IGNORE_CASE)
    private val TR_REGEX = Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val TH_REGEX = Regex("""<th\b[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)
    private val H2_REGEX = Regex("""<h2\b[^>]*>([\s\S]*?)</h2>""", RegexOption.IGNORE_CASE)
    private val HEADING_REGEX = Regex("""<h[1-4]\b[^>]*>([\s\S]*?)</h[1-4]>""", RegexOption.IGNORE_CASE)

    private val ATTR_CLASS_REGEX = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_SRC_REGEX = Regex("""\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ALT_REGEX = Regex("""\balt\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TITLE_REGEX = Regex("""\btitle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val SNOW_RANGE_CM_REGEX = Regex(
        """(\d{1,3}(?:[.,]\d+)?)\s*[-–—/]\s*(\d{1,3}(?:[.,]\d+)?)\s*cm\b""",
        RegexOption.IGNORE_CASE
    )
    private val SNOW_SINGLE_CM_REGEX = Regex(
        """(\d{1,3}(?:[.,]\d+)?)\s*cm\b""",
        RegexOption.IGNORE_CASE
    )
    private val BARE_RANGE_REGEX = Regex("""\b(\d{1,3})\s*[-–—]\s*(\d{1,3})\b""")
    private val BARE_INT_REGEX = Regex("""\b(\d{1,3})\b""")
    private val DISTANCE_KM_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*km\b""", RegexOption.IGNORE_CASE)
    private val DISTANCE_M_REGEX = Regex("""(\d+(?:[\s\u00A0]\d{3})*(?:[.,]\d+)?)\s*m\b""", RegexOption.IGNORE_CASE)
    private val RATIO_REGEX = Regex("""(\d{1,2})\s*/\s*(\d{1,2})""")
    private val TRAILING_HOURS_REGEX = Regex(
        """\s*(?:godz\.?\s*)?\b\d{1,2}[:.]\d{2}\s*[-–—]\s*\d{1,2}[:.]\d{2}\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_REF_REGEX = Regex(
        """^([A-Za-z]?\d{1,2}[A-Za-z]?|[A-Z]|[IVX]{1,4})\s*[-–—.)]\s*(.+)$"""
    )

    // Format-specific regexes
    private val ZIELENIEC_ITEM_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bw-dyn-item\b[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZIELENIEC_SNOW_LABEL_REGEX = Regex(
        """Pokrywa\s+[śs]nie[żz]na[^0-9]{0,80}?(\d{1,3})\s*(?:[-–—]\s*(\d{1,3}))?""",
        RegexOption.IGNORE_CASE
    )
    private val WEBFLOW_INVISIBLE_TAG_REGEX = Regex(
        """<(div|span|p|a)\b[^>]*\bw-condition-invisible\b[^>]*>[\s\S]*?</\1>""",
        RegexOption.IGNORE_CASE
    )
    private val SKISUN_CONTAINER_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bstatus-stacji\b[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val SKISUN_ITEM_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["']([^"']*\b(?:nieczynna|nieczynny|czynna|czynny)\b[^"']*)["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses native Polish resort feed payload(s) into a normalized [ResortLiveStatusSnapshot].
     * Never throws; returns a safe snapshot with `isLiveOperatorFeed = false` on empty or malformed input.
     */
    fun parse(
        key: PolishNativeResortKey,
        primaryBody: String,
        secondaryBody: String? = null,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): ResortLiveStatusSnapshot {
        val cleanedPrimary = primaryBody.trim()
        val cleanedSecondary = secondaryBody?.trim()?.takeIf { it.isNotEmpty() }

        if (cleanedPrimary.isEmpty() && cleanedSecondary == null) {
            return emptySnapshot(key, fetchedAtEpochMs)
        }

        val parsed = runCatching {
            when (key.format) {
                PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON ->
                    parseTatrySuperSkiJson(cleanedPrimary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.PKL_HTML ->
                    parsePklHtml(cleanedPrimary, cleanedSecondary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.ZIELENIEC_HTML ->
                    parseZieleniecHtml(cleanedPrimary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.CZARNA_GORA_HTML ->
                    parseCzarnaGoraHtml(cleanedPrimary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.KARPACZ_KOPA_HTML ->
                    parseKarpaczKopaHtml(cleanedPrimary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.SZRENICA_HTML ->
                    parseSzrenicaHtml(cleanedPrimary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.SWIERADOW_SKISUN_HTML ->
                    parseSwieradowSkisunHtml(cleanedPrimary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.WISLA_SOSZOW_HTML ->
                    parseWislaSoszowHtml(cleanedPrimary, key.providerName, fetchedAtEpochMs)
                PolishNativeFeedFormat.WISLANSKI_SKIPASS_HTML ->
                    parseWislanskiSkipassHtml(key, cleanedPrimary, fetchedAtEpochMs)
                PolishNativeFeedFormat.PILSKO_HTML ->
                    parsePilskoHtml(cleanedPrimary, key.providerName, fetchedAtEpochMs)
            }
        }.getOrElse { ParsedFeedResult() }

        if (!parsed.hasLiveData) {
            return emptySnapshot(key, fetchedAtEpochMs)
        }

        val baseSnapshot = LiftieAndResortStatusParser.buildSnapshot(
            resortName = key.canonicalName,
            fetchedAtEpochMs = fetchedAtEpochMs,
            providerName = key.providerName,
            isLiveOperatorFeed = true,
            facilities = parsed.facilities
        )

        val mergedMinSnow = listOfNotNull(baseSnapshot.minSnowDepthMeters, parsed.minSnowDepthMeters).minOrNull()
        val mergedMaxSnow = listOfNotNull(baseSnapshot.maxSnowDepthMeters, parsed.maxSnowDepthMeters).maxOrNull()

        return baseSnapshot.copy(
            openLiftsCount = parsed.openLiftsOverride ?: baseSnapshot.openLiftsCount,
            totalLiftsCount = parsed.totalLiftsOverride ?: baseSnapshot.totalLiftsCount,
            openPistesCount = parsed.openPistesOverride ?: baseSnapshot.openPistesCount,
            totalPistesCount = parsed.totalPistesOverride ?: baseSnapshot.totalPistesCount,
            minSnowDepthMeters = mergedMinSnow,
            maxSnowDepthMeters = mergedMaxSnow
        )
    }

    /**
     * Repository-friendly [Result] wrapper matching [ItalianNativeResortStatusParser.parseResort].
     * Returns `Result.failure(...)` when payloads are empty, malformed, or yield zero facilities/counts.
     */
    fun parseResort(
        key: PolishNativeResortKey,
        primaryBody: String,
        secondaryBody: String? = null,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        val snapshot = parse(
            key = key,
            primaryBody = primaryBody,
            secondaryBody = secondaryBody,
            fetchedAtEpochMs = fetchedAtEpochMs
        )
        return if (snapshot.isLiveOperatorFeed) {
            Result.success(snapshot)
        } else {
            Result.failure(
                IllegalArgumentException("No recognizable lifts or pistes found for ${key.canonicalName}")
            )
        }
    }

    private fun emptySnapshot(
        key: PolishNativeResortKey,
        fetchedAtEpochMs: Long
    ): ResortLiveStatusSnapshot = ResortLiveStatusSnapshot(
        resortName = key.canonicalName,
        fetchedAtEpochMs = fetchedAtEpochMs,
        providerName = key.providerName,
        isLiveOperatorFeed = false,
        openLiftsCount = 0,
        totalLiftsCount = 0,
        openPistesCount = 0,
        totalPistesCount = 0,
        facilities = emptyList()
    )

    // =========================================================================
    // 1. TATRY SUPER SKI / BERGREGIONS PUBLIC WIDGET JSON
    // =========================================================================

    private fun parseTatrySuperSkiJson(
        rawJson: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val root = runCatching { lenientJson.parseToJsonElement(rawJson).jsonObject }
            .getOrNull()
            ?: return ParsedFeedResult()

        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        val liftsArray = root["lifts"] as? JsonArray
        if (liftsArray != null) {
            for (elem in liftsArray) {
                val obj = elem as? JsonObject ?: continue
                val rawName = obj.stringField("name") ?: continue
                val (ref, cleanName) = splitLeadingRef(rawName)
                val rawStatus = obj.stringField("status") ?: obj.stringField("state")
                val (status, reason) = mapTatrySuperSkiStatus(rawStatus)

                val lengthMeters = obj.doubleField("length")?.takeIf { it > 0.0 }?.roundToInt()
                val elevations = extractTssStationElevations(obj["operatorStations"] as? JsonArray)

                val facility = LiveFacilityStatus(
                    name = cleanName,
                    ref = ref,
                    kind = OsmFeatureKind.AERIALWAY,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    lengthMeters = lengthMeters,
                    topElevationMeters = elevations?.second,
                    baseElevationMeters = elevations?.first
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        val runsArray = root["runs"] as? JsonArray
        if (runsArray != null) {
            for (elem in runsArray) {
                val obj = elem as? JsonObject ?: continue
                val rawName = obj.stringField("name") ?: continue
                val (ref, cleanName) = splitLeadingRef(rawName)
                val rawState = obj.stringField("state") ?: obj.stringField("status")
                val (status, reason) = mapTatrySuperSkiStatus(rawState)

                val difficulty = mapTatrySuperSkiCategory(obj.stringField("category"))
                val snowDepthMeters = parseSnowCmFromJson(obj["snowCoverThickness"] as? JsonPrimitive)
                val lengthMeters = obj.doubleField("length")?.takeIf { it > 0.0 }?.roundToInt()

                val facility = LiveFacilityStatus(
                    name = cleanName,
                    ref = ref,
                    kind = OsmFeatureKind.PISTE,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    snowDepthMeters = snowDepthMeters,
                    difficultyTag = difficulty,
                    lengthMeters = lengthMeters
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        val weather = root["weather"] as? JsonObject
        val minSnow = parseSnowCmFromJson(weather?.get("minSnowCoverThickness") as? JsonPrimitive)
        val maxSnow = parseSnowCmFromJson(weather?.get("maxSnowCoverThickness") as? JsonPrimitive)

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun mapTatrySuperSkiStatus(raw: String?): Pair<OperationalStatus, String?> {
        val norm = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()
        return when {
            norm == "OPEN" -> OperationalStatus.OPEN to null
            norm == "CLOSED" -> OperationalStatus.CLOSED to null
            norm == "TEMPORARILY_CLOSED" -> OperationalStatus.CLOSED to "Temporarily closed"
            norm == "IN_PREPARATION" -> OperationalStatus.SCHEDULED to "In preparation"
            norm.contains("WIND") -> OperationalStatus.WIND_HOLD to raw?.trim()
            else -> parsePolishStatus(raw.orEmpty())
        }
    }

    private fun mapTatrySuperSkiCategory(raw: String?): String? =
        when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "GREEN" -> "novice"
            "BLUE" -> "easy"
            "RED" -> "intermediate"
            "BLACK" -> "advanced"
            else -> parsePolishDifficulty(raw)
        }

    private fun extractTssStationElevations(stations: JsonArray?): Pair<Int, Int>? {
        if (stations == null || stations.isEmpty()) return null
        val heights = stations.mapNotNull { elem ->
            (elem as? JsonObject)?.doubleField("heightValue")?.roundToInt()?.takeIf { it in 200..4500 }
        }
        if (heights.size < 2) return null
        return heights.min() to heights.max()
    }

    private fun parseSnowCmFromJson(primitive: JsonPrimitive?): Float? {
        if (primitive == null) return null
        primitive.doubleOrNull?.let { cm ->
            return (cm / 100.0).toFloat().takeIf { it > 0f && it <= 10f }
        }
        val text = primitive.contentOrNull?.trim().orEmpty()
        if (text.isEmpty()) return null
        parseSnowRangeMeters(text)?.let { return it.second }
        return text.replace(',', '.').toDoubleOrNull()
            ?.let { (it / 100.0).toFloat() }
            ?.takeIf { it > 0f && it <= 10f }
    }

    // =========================================================================
    // 2. PKL NATIVE SSR HTML TABLES (Kasprowy Wierch, Jaworzyna, Mosorny Groń)
    // =========================================================================

    private fun parsePklHtml(
        primaryHtml: String,
        secondaryHtml: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()
        val snowMins = ArrayList<Float>()
        val snowMaxs = ArrayList<Float>()

        if (secondaryHtml != null) {
            // Split mode (e.g. Jaworzyna Krynicka: primary = lifts, secondary = slopes)
            parsePklTables(
                html = primaryHtml,
                forcedKind = OsmFeatureKind.AERIALWAY,
                providerName = providerName,
                fetchedAtEpochMs = fetchedAtEpochMs,
                deduplicated = deduplicated,
                snowMins = snowMins,
                snowMaxs = snowMaxs
            )
            parsePklTables(
                html = secondaryHtml,
                forcedKind = OsmFeatureKind.PISTE,
                providerName = providerName,
                fetchedAtEpochMs = fetchedAtEpochMs,
                deduplicated = deduplicated,
                snowMins = snowMins,
                snowMaxs = snowMaxs
            )
        } else {
            // Combined mode (e.g. Kasprowy Wierch / Mosorny Groń)
            parsePklTables(
                html = primaryHtml,
                forcedKind = null,
                providerName = providerName,
                fetchedAtEpochMs = fetchedAtEpochMs,
                deduplicated = deduplicated,
                snowMins = snowMins,
                snowMaxs = snowMaxs
            )
        }

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = snowMins.minOrNull(),
            maxSnowDepthMeters = snowMaxs.maxOrNull()
        )
    }

    private fun parsePklTables(
        html: String,
        forcedKind: OsmFeatureKind?,
        providerName: String,
        fetchedAtEpochMs: Long,
        deduplicated: LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>,
        snowMins: MutableList<Float>,
        snowMaxs: MutableList<Float>
    ) {
        val cleaned = stripScriptsAndStyles(html)
        for (tableMatch in TABLE_REGEX.findAll(cleaned)) {
            val tableStart = tableMatch.range.first
            val tableHtml = tableMatch.groupValues[2]
            val headingContext = extractPrecedingHeading(cleaned, tableStart)
            val headerTexts = extractTableHeaders(tableHtml)
            val tableKindHint = forcedKind ?: inferKindFromHeadingOrHeaders(headingContext, headerTexts)

            for (rowMatch in TR_REGEX.findAll(tableHtml)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner) && !TD_REGEX.containsMatchIn(rowInner)) continue

                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 2) continue

                val rowHtmlLower = rowInner.lowercase(Locale.ROOT)
                val firstCellText = plainText(cells[0].groupValues[2])
                if (firstCellText.isEmpty() || isHeaderLikeName(firstCellText)) continue

                val (status, reason) = parsePklStatus(rowInner, cells)
                if (status == OperationalStatus.UNKNOWN) continue

                val difficulty = parsePklDifficulty(rowInner, cells)
                val kind = forcedKind
                    ?: when {
                        difficulty != null -> OsmFeatureKind.PISTE
                        rowHtmlLower.contains("poziom-") -> OsmFeatureKind.PISTE
                        isPisteNameHint(firstCellText) -> OsmFeatureKind.PISTE
                        isLiftNameHint(firstCellText) -> OsmFeatureKind.AERIALWAY
                        tableKindHint != null -> tableKindHint
                        else -> OsmFeatureKind.AERIALWAY
                    }

                var snowDepthMeters: Float? = null
                var lengthMeters: Int? = null
                for (i in 1 until cells.size) {
                    val cellText = plainText(cells[i].groupValues[2])
                    if (cellText.isEmpty()) continue
                    if (snowDepthMeters == null) {
                        parseSnowRangeMeters(cellText)?.let { (minM, maxM) ->
                            snowMins.add(minM)
                            snowMaxs.add(maxM)
                            snowDepthMeters = maxM
                        }
                    }
                    if (lengthMeters == null) {
                        lengthMeters = parseDistanceMeters(cellText)
                    }
                }

                val cleanName = stripTrailingHours(firstCellText)
                val (ref, finalName) = splitLeadingRef(cleanName)
                if (finalName.isEmpty()) continue

                val facility = LiveFacilityStatus(
                    name = finalName,
                    ref = ref,
                    kind = kind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    snowDepthMeters = if (kind == OsmFeatureKind.PISTE) snowDepthMeters else null,
                    difficultyTag = if (kind == OsmFeatureKind.PISTE) difficulty else null,
                    lengthMeters = lengthMeters
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }
    }

    private fun parsePklStatus(
        rowInner: String,
        cells: List<MatchResult>
    ): Pair<OperationalStatus, String?> {
        val lower = rowInner.lowercase(Locale.ROOT)
        if (lower.contains("icon-decrease") || lower.contains("icon-close") || lower.contains("icon-cancel")) {
            return OperationalStatus.CLOSED to null
        }
        if (lower.contains("icon-confirm") || lower.contains("icon-check")) {
            return OperationalStatus.OPEN to null
        }
        for (cell in cells) {
            val text = plainText(cell.groupValues[2])
            val parsed = parsePolishStatus(text, cell.groupValues[2])
            if (parsed.first != OperationalStatus.UNKNOWN) {
                return parsed
            }
        }
        return OperationalStatus.UNKNOWN to null
    }

    private fun parsePklDifficulty(rowInner: String, cells: List<MatchResult>): String? {
        val lower = rowInner.lowercase(Locale.ROOT)
        return when {
            lower.contains("poziom-trudny") -> "advanced"
            lower.contains("poziom-sredni") -> "intermediate"
            lower.contains("poziom-latwy") -> "easy"
            lower.contains("poziom-bardzo-latwy") -> "novice"
            else -> {
                for (cell in cells) {
                    val diff = parsePolishDifficulty(plainText(cell.groupValues[2]), cell.groupValues[2])
                    if (diff != null) return diff
                }
                null
            }
        }
    }

    // =========================================================================
    // 3. ZIELENIEC SPORT ARENA (Webflow SSR `w-dyn-item`)
    // =========================================================================

    private fun parseZieleniecHtml(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val cleaned = stripScriptsAndStyles(rawHtml)
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()
        val snowMins = ArrayList<Float>()
        val snowMaxs = ArrayList<Float>()

        // Resort-level snow depth: "Pokrywa śnieżna, cm" followed by "55 - 90"
        ZIELENIEC_SNOW_LABEL_REGEX.find(plainText(cleaned))?.let { m ->
            val firstCm = m.groupValues[1].toFloatOrNull()
            val secondCm = m.groupValues[2].toFloatOrNull()
            if (firstCm != null && firstCm > 0f && firstCm <= 500f) {
                val minM = firstCm / 100f
                val maxM = if (secondCm != null && secondCm >= firstCm && secondCm <= 500f) {
                    secondCm / 100f
                } else {
                    minM
                }
                snowMins.add(minM)
                snowMaxs.add(maxM)
            }
        }

        val itemSlices = sliceByStartPattern(cleaned, ZIELENIEC_ITEM_START_REGEX)
        for (slice in itemSlices) {
            val visibleSlice = stripWebflowInvisible(slice)
            val visibleLower = visibleSlice.lowercase(Locale.ROOT)

            val isLiftBlock = visibleLower.contains("lift-status")
            val isSlopeBlock = !isLiftBlock && (
                visibleLower.contains("tag green") ||
                    visibleLower.contains("tag red") ||
                    visibleLower.contains("otwarta") ||
                    visibleLower.contains("zamkni")
                )
            if (!isLiftBlock && !isSlopeBlock) continue

            val status = when {
                isLiftBlock && visibleLower.contains("is-closed") -> OperationalStatus.CLOSED
                isLiftBlock && visibleLower.contains("is-open") -> OperationalStatus.OPEN
                isSlopeBlock && (visibleLower.contains("tag red") || normalizeText(plainText(visibleSlice)).contains("zamknieta")) ->
                    OperationalStatus.CLOSED
                isSlopeBlock && (visibleLower.contains("tag green") || normalizeText(plainText(visibleSlice)).contains("otwarta")) ->
                    OperationalStatus.OPEN
                else -> parsePolishStatus(plainText(visibleSlice), visibleSlice).first
            }
            if (status == OperationalStatus.UNKNOWN) continue

            val rawName = extractZieleniecItemName(visibleSlice) ?: continue
            val (ref, cleanName) = splitLeadingRef(rawName)
            if (cleanName.isEmpty()) continue

            val kind = if (isLiftBlock) OsmFeatureKind.AERIALWAY else OsmFeatureKind.PISTE
            val difficulty = if (kind == OsmFeatureKind.PISTE) {
                parsePolishDifficulty(plainText(visibleSlice), visibleSlice)
            } else {
                null
            }
            val lengthMeters = parseDistanceMeters(plainText(visibleSlice))

            val facility = LiveFacilityStatus(
                name = cleanName,
                ref = ref,
                kind = kind,
                status = status,
                updatedAtEpochMs = fetchedAtEpochMs,
                sourceName = providerName,
                difficultyTag = difficulty,
                lengthMeters = lengthMeters
            )
            mergeDeduplicatedFacility(deduplicated, facility)
        }

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = snowMins.minOrNull(),
            maxSnowDepthMeters = snowMaxs.maxOrNull()
        )
    }

    private fun stripWebflowInvisible(html: String): String {
        var current = html
        repeat(3) {
            val next = WEBFLOW_INVISIBLE_TAG_REGEX.replace(current, "")
            if (next == current) return current
            current = next
        }
        return current
    }

    private fun extractZieleniecItemName(visibleSlice: String): String? {
        HEADING_REGEX.find(visibleSlice)?.let { m ->
            val h = plainText(m.groupValues[1])
            if (h.isNotEmpty() && !isStatusOnlyToken(h)) return h
        }
        val textBlocks = Regex("""<(?:div|p|span|a)\b[^>]*>([^<]+)</(?:div|p|span|a)>""", RegexOption.IGNORE_CASE)
            .findAll(visibleSlice)
            .map { decodeHtmlEntities(it.groupValues[1]).replace(WHITESPACE_REGEX, " ").trim() }
            .filter { it.length >= 2 && !isStatusOnlyToken(it) && !it.matches(Regex("""^\d+\s*m$""", RegexOption.IGNORE_CASE)) }
            .toList()
        return textBlocks.firstOrNull()
    }

    // =========================================================================
    // 4. CZARNA GÓRA RESORT (4 SSR `<table>`s)
    // =========================================================================

    private fun parseCzarnaGoraHtml(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val cleaned = stripScriptsAndStyles(rawHtml)
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()
        val snowMins = ArrayList<Float>()
        val snowMaxs = ArrayList<Float>()

        val tables = TABLE_REGEX.findAll(cleaned).toList()
        for ((tableIndex, tableMatch) in tables.withIndex()) {
            val tableHtml = tableMatch.groupValues[2]
            val headers = extractTableHeaders(tableHtml).map(::normalizeText)
            val snowColIdx = headers.indexOfFirst { it.contains("pokrywa") || it.contains("snieg") || it.contains("sniezn") }
            val lengthColIdx = headers.indexOfFirst { it.contains("dlugosc") }

            for (rowMatch in TR_REGEX.findAll(tableHtml)) {
                val rowAttrs = rowMatch.groupValues[1]
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner) && !TD_REGEX.containsMatchIn(rowInner)) continue

                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 2) continue

                val rawName = plainText(cells[0].groupValues[2])
                if (rawName.isEmpty() || isHeaderLikeName(rawName)) continue

                val rowClassLower = extractAttr(rowAttrs, ATTR_CLASS_REGEX)?.lowercase(Locale.ROOT).orEmpty()
                val rowHtmlLower = rowInner.lowercase(Locale.ROOT)

                val (markerKind, markerDifficulty) = when {
                    rowHtmlLower.contains("skiingalertmarker_lift") -> OsmFeatureKind.AERIALWAY to null
                    rowHtmlLower.contains("skiingalertmarker_advanced") -> OsmFeatureKind.PISTE to "advanced"
                    rowHtmlLower.contains("skiingalertmarker_intermediate") -> OsmFeatureKind.PISTE to "intermediate"
                    rowHtmlLower.contains("skiingalertmarker_beginner") -> OsmFeatureKind.PISTE to "easy"
                    else -> {
                        val fallbackKind = if (tableIndex == 0 || tableIndex == 3) {
                            OsmFeatureKind.AERIALWAY
                        } else {
                            OsmFeatureKind.PISTE
                        }
                        fallbackKind to null
                    }
                }

                val statusText = plainText(cells[1].groupValues[2])
                val (status, reason) = if (rowClassLower.contains("skiingalertrowclosed")) {
                    OperationalStatus.CLOSED to null
                } else {
                    val parsed = parsePolishStatus(statusText, cells[1].groupValues[2])
                    if (parsed.first != OperationalStatus.UNKNOWN) parsed else OperationalStatus.OPEN to null
                }

                var snowDepthMeters: Float? = null
                val candidateSnowIdx = if (snowColIdx in cells.indices) snowColIdx else if (cells.size >= 4) 3 else -1
                if (candidateSnowIdx in cells.indices) {
                    val snowText = plainText(cells[candidateSnowIdx].groupValues[2])
                    val range = parseSnowRangeMeters(snowText) ?: parseBareSnowCmRange(snowText)
                    if (range != null) {
                        snowMins.add(range.first)
                        snowMaxs.add(range.second)
                        snowDepthMeters = range.second
                    }
                }

                var lengthMeters: Int? = null
                val candidateLenIdx = if (lengthColIdx in cells.indices) lengthColIdx else if (cells.size >= 5) 4 else -1
                if (candidateLenIdx in cells.indices) {
                    val lenText = plainText(cells[candidateLenIdx].groupValues[2])
                    lengthMeters = parseDistanceMeters(lenText)
                        ?: lenText.replace(" ", "").toIntOrNull()?.takeIf { it in 20..20_000 }
                }

                val (ref, cleanName) = splitLeadingRef(rawName)
                if (cleanName.isEmpty()) continue

                val facility = LiveFacilityStatus(
                    name = cleanName,
                    ref = ref,
                    kind = markerKind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    snowDepthMeters = if (markerKind == OsmFeatureKind.PISTE) snowDepthMeters else null,
                    difficultyTag = if (markerKind == OsmFeatureKind.PISTE) markerDifficulty else null,
                    lengthMeters = lengthMeters
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = snowMins.minOrNull(),
            maxSnowDepthMeters = snowMaxs.maxOrNull()
        )
    }

    // =========================================================================
    // 5. KARPACZ SKI ARENA (KOPA) & 8. WISŁA – SOSZÓW (SSR tables with czynny/nieczynny)
    // =========================================================================

    private fun parseKarpaczKopaHtml(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult = parsePolishStatusClassTables(
        rawHtml = rawHtml,
        providerName = providerName,
        fetchedAtEpochMs = fetchedAtEpochMs,
        defaultFirstTableKind = OsmFeatureKind.AERIALWAY
    )

    private fun parseWislaSoszowHtml(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult = parsePolishStatusClassTables(
        rawHtml = rawHtml,
        providerName = providerName,
        fetchedAtEpochMs = fetchedAtEpochMs,
        defaultFirstTableKind = OsmFeatureKind.AERIALWAY
    )

    private fun parsePolishStatusClassTables(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long,
        defaultFirstTableKind: OsmFeatureKind
    ): ParsedFeedResult {
        val cleaned = stripScriptsAndStyles(rawHtml)
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()
        val snowMins = ArrayList<Float>()
        val snowMaxs = ArrayList<Float>()

        var parsedTableCount = 0
        for (tableMatch in TABLE_REGEX.findAll(cleaned)) {
            val tableStart = tableMatch.range.first
            val tableHtml = tableMatch.groupValues[2]
            val headingContext = extractPrecedingHeading(cleaned, tableStart)
            val headers = extractTableHeaders(tableHtml)
            val inferredTableKind = inferKindFromHeadingOrHeaders(headingContext, headers)

            val tableRows = ArrayList<LiveFacilityStatus>()
            for (rowMatch in TR_REGEX.findAll(tableHtml)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner) && !TD_REGEX.containsMatchIn(rowInner)) continue

                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 2) continue

                val (status, reason) = extractStatusFromCells(cells)
                if (status == OperationalStatus.UNKNOWN) continue

                val rawName = extractNameFromCells(cells) ?: continue
                if (isHeaderLikeName(rawName)) continue

                var difficulty: String? = null
                var lengthMeters: Int? = null
                var snowDepthMeters: Float? = null

                for (cell in cells) {
                    val cellHtml = cell.groupValues[2]
                    val cellText = plainText(cellHtml)
                    if (difficulty == null) {
                        difficulty = parsePolishDifficulty(cellText, cellHtml)
                    }
                    if (snowDepthMeters == null) {
                        parseSnowRangeMeters(cellText)?.let { (minM, maxM) ->
                            snowMins.add(minM)
                            snowMaxs.add(maxM)
                            snowDepthMeters = maxM
                        }
                    }
                    if (lengthMeters == null) {
                        lengthMeters = parseDistanceMeters(cellText)
                    }
                }

                val kind = when {
                    inferredTableKind != null -> inferredTableKind
                    difficulty != null -> OsmFeatureKind.PISTE
                    isPisteNameHint(rawName) -> OsmFeatureKind.PISTE
                    isLiftNameHint(rawName) -> OsmFeatureKind.AERIALWAY
                    parsedTableCount == 0 -> defaultFirstTableKind
                    else -> if (defaultFirstTableKind == OsmFeatureKind.AERIALWAY) {
                        OsmFeatureKind.PISTE
                    } else {
                        OsmFeatureKind.AERIALWAY
                    }
                }

                val (ref, cleanName) = splitLeadingRef(stripTrailingHours(rawName))
                if (cleanName.isEmpty()) continue

                tableRows.add(
                    LiveFacilityStatus(
                        name = cleanName,
                        ref = ref,
                        kind = kind,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        snowDepthMeters = if (kind == OsmFeatureKind.PISTE) snowDepthMeters else null,
                        difficultyTag = if (kind == OsmFeatureKind.PISTE) difficulty else null,
                        lengthMeters = lengthMeters
                    )
                )
            }

            if (tableRows.isNotEmpty()) {
                parsedTableCount++
                for (item in tableRows) {
                    mergeDeduplicatedFacility(deduplicated, item)
                }
            }
        }

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = snowMins.minOrNull(),
            maxSnowDepthMeters = snowMaxs.maxOrNull()
        )
    }

    // =========================================================================
    // 6. SZKLARSKA PORĘBA – SKI ARENA SZRENICA (Elementor SSR `<h2>`)
    // =========================================================================

    private fun parseSzrenicaHtml(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val cleaned = stripScriptsAndStyles(rawHtml)
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()
        val snowMins = ArrayList<Float>()
        val snowMaxs = ArrayList<Float>()

        val matches = H2_REGEX.findAll(cleaned).toList()
        for (i in matches.indices) {
            val match = matches[i]
            val rawHeading = plainText(match.groupValues[1])
            if (rawHeading.isEmpty() || isHeaderLikeName(rawHeading)) continue

            val sliceStart = match.range.last + 1
            val nextStart = if (i + 1 < matches.size) matches[i + 1].range.first else cleaned.length
            val sliceEnd = minOf(nextStart, sliceStart + 2000)
            if (sliceStart >= sliceEnd) continue

            val bodyHtml = cleaned.substring(sliceStart, sliceEnd)
            val bodyText = plainText(bodyHtml)
            if (bodyText.isEmpty()) continue

            val (status, reason) = parsePolishStatus(bodyText, bodyHtml)
            if (status == OperationalStatus.UNKNOWN) continue

            val normBody = normalizeText(bodyText)
            val difficulty = when {
                normBody.contains("bardzo trudna") -> "advanced"
                normBody.contains("trasa trudna") || normBody.contains("trudna") -> "intermediate"
                normBody.contains("trasa latwa") || normBody.contains("latwa") -> "easy"
                else -> parsePolishDifficulty(bodyText, bodyHtml)
            }

            val isSlope = difficulty != null ||
                normBody.contains("trasa ") ||
                isPisteNameHint(rawHeading)
            val kind = if (isSlope) OsmFeatureKind.PISTE else OsmFeatureKind.AERIALWAY

            var snowDepthMeters: Float? = null
            parseSnowRangeMeters(bodyText)?.let { (minM, maxM) ->
                snowMins.add(minM)
                snowMaxs.add(maxM)
                snowDepthMeters = maxM
            }
            val lengthMeters = parseDistanceMeters(bodyText)

            val (ref, cleanName) = splitLeadingRef(stripTrailingHours(rawHeading))
            if (cleanName.isEmpty()) continue

            val facility = LiveFacilityStatus(
                name = cleanName,
                ref = ref,
                kind = kind,
                status = status,
                reasonMessage = reason,
                updatedAtEpochMs = fetchedAtEpochMs,
                sourceName = providerName,
                snowDepthMeters = if (kind == OsmFeatureKind.PISTE) snowDepthMeters else null,
                difficultyTag = if (kind == OsmFeatureKind.PISTE) difficulty else null,
                lengthMeters = lengthMeters
            )
            mergeDeduplicatedFacility(deduplicated, facility)
        }

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = snowMins.minOrNull(),
            maxSnowDepthMeters = snowMaxs.maxOrNull()
        )
    }

    // =========================================================================
    // 7. ŚWIERADÓW-ZDRÓJ – SKI & SUN (`<div class="status-stacji">`)
    // =========================================================================

    private fun parseSwieradowSkisunHtml(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val cleaned = stripScriptsAndStyles(rawHtml)
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()
        val snowMins = ArrayList<Float>()
        val snowMaxs = ArrayList<Float>()

        val searchScope = SKISUN_CONTAINER_START_REGEX.find(cleaned)
            ?.let { cleaned.substring(it.range.first) }
            ?: cleaned

        for (itemMatch in SKISUN_ITEM_REGEX.findAll(searchScope)) {
            val classAttr = itemMatch.groupValues[1].lowercase(Locale.ROOT)
            val innerText = plainText(itemMatch.groupValues[2])
            if (innerText.isEmpty()) continue

            val status = when {
                classAttr.contains("nieczynna") || classAttr.contains("nieczynny") -> OperationalStatus.CLOSED
                classAttr.contains("czynna") || classAttr.contains("czynny") -> OperationalStatus.OPEN
                else -> parsePolishStatus(innerText).first
            }
            if (status == OperationalStatus.UNKNOWN) continue

            val cleanName = stripTrailingHours(innerText)
                .replace(Regex("""\b(nieczynna|nieczynny|czynna|czynny|zamkni[ęe]ta|otwarta)\b""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""[:\-–—]\s*$"""), "")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            if (cleanName.isEmpty()) continue

            val kind = if (isPisteNameHint(cleanName)) {
                OsmFeatureKind.PISTE
            } else {
                OsmFeatureKind.AERIALWAY
            }
            val difficulty = if (kind == OsmFeatureKind.PISTE) parsePolishDifficulty(cleanName) else null

            val facility = LiveFacilityStatus(
                name = cleanName,
                kind = kind,
                status = status,
                updatedAtEpochMs = fetchedAtEpochMs,
                sourceName = providerName,
                difficultyTag = difficulty
            )
            mergeDeduplicatedFacility(deduplicated, facility)
        }

        // Optional page-wide snow depth (e.g. "Pokrywa śnieżna: 40-60 cm")
        parseSnowRangeMeters(plainText(cleaned))?.let { (minM, maxM) ->
            snowMins.add(minM)
            snowMaxs.add(maxM)
        }

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = snowMins.minOrNull(),
            maxSnowDepthMeters = snowMaxs.maxOrNull()
        )
    }

    // =========================================================================
    // 9. WIŚLAŃSKI SKIPASS (Summary table row matching `key.stationQuery`)
    // =========================================================================

    private fun parseWislanskiSkipassHtml(
        key: PolishNativeResortKey,
        rawHtml: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val cleaned = stripScriptsAndStyles(rawHtml)
        val query = normalizeText(key.stationQuery ?: key.canonicalName)
        if (query.isEmpty()) return ParsedFeedResult()

        for (tableMatch in TABLE_REGEX.findAll(cleaned)) {
            val tableHtml = tableMatch.groupValues[2]
            val headers = extractTableHeaders(tableHtml).map(::normalizeText)
            val liftsColIdx = headers.indexOfFirst { it.contains("wyciag") || it.contains("kolej") }
            val slopesColIdx = headers.indexOfFirst { it.contains("tras") || it.contains("stok") }
            val snowColIdx = headers.indexOfFirst { it.contains("snieg") || it.contains("pokrywa") }

            for (rowMatch in TR_REGEX.findAll(tableHtml)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner) && !TD_REGEX.containsMatchIn(rowInner)) continue

                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 2) continue

                val rowNorm = normalizeText(plainText(rowInner))
                if (!rowNorm.contains(query)) continue

                var openLifts: Int? = null
                var totalLifts: Int? = null
                var openPistes: Int? = null
                var totalPistes: Int? = null
                var minSnowM: Float? = null
                var maxSnowM: Float? = null

                // 1. Header-guided extraction
                if (liftsColIdx in cells.indices) {
                    parseRatio(plainText(cells[liftsColIdx].groupValues[2]))?.let { (o, t) ->
                        openLifts = o
                        totalLifts = t
                    }
                }
                if (slopesColIdx in cells.indices) {
                    parseRatio(plainText(cells[slopesColIdx].groupValues[2]))?.let { (o, t) ->
                        openPistes = o
                        totalPistes = t
                    }
                }
                if (snowColIdx in cells.indices) {
                    val snowText = plainText(cells[snowColIdx].groupValues[2])
                    val range = parseSnowRangeMeters(snowText) ?: parseBareSnowCmRange(snowText)
                    if (range != null) {
                        minSnowM = range.first
                        maxSnowM = range.second
                    }
                }

                // 2. Fallback positional scan across cells if headers were absent or differently named
                val unmatchedRatios = ArrayList<Pair<Int, Int>>()
                for ((idx, cell) in cells.withIndex()) {
                    val text = plainText(cell.groupValues[2])
                    if (minSnowM == null) {
                        parseSnowRangeMeters(text)?.let { (minM, maxM) ->
                            minSnowM = minM
                            maxSnowM = maxM
                        }
                    }
                    if (idx != liftsColIdx && idx != slopesColIdx) {
                        parseRatio(text)?.let { unmatchedRatios.add(it) }
                    }
                }

                if (totalLifts == null && unmatchedRatios.isNotEmpty()) {
                    val (o, t) = unmatchedRatios.removeAt(0)
                    openLifts = o
                    totalLifts = t
                }
                if (totalPistes == null && unmatchedRatios.isNotEmpty()) {
                    val (o, t) = unmatchedRatios.removeAt(0)
                    openPistes = o
                    totalPistes = t
                }

                if (totalLifts != null || totalPistes != null) {
                    return ParsedFeedResult(
                        facilities = emptyList(),
                        minSnowDepthMeters = minSnowM,
                        maxSnowDepthMeters = maxSnowM,
                        openLiftsOverride = openLifts ?: 0,
                        totalLiftsOverride = totalLifts ?: 0,
                        openPistesOverride = openPistes ?: 0,
                        totalPistesOverride = totalPistes ?: 0
                    )
                }

                // 3. Fallback if row reports textual open/closed status without ratio counts
                val (status, reason) = parsePolishStatus(plainText(rowInner), rowInner)
                if (status != OperationalStatus.UNKNOWN) {
                    val stationFacility = LiveFacilityStatus(
                        name = key.stationQuery ?: key.canonicalName,
                        kind = OsmFeatureKind.AERIALWAY,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = key.providerName,
                        snowDepthMeters = maxSnowM
                    )
                    return ParsedFeedResult(
                        facilities = listOf(stationFacility),
                        minSnowDepthMeters = minSnowM,
                        maxSnowDepthMeters = maxSnowM
                    )
                }
            }
        }

        return ParsedFeedResult()
    }

    // =========================================================================
    // 10. KORBIELÓW – PILSKO (Slopes table T0 + Lifts table T1 with czynny.gif)
    // =========================================================================

    private fun parsePilskoHtml(
        rawHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedFeedResult {
        val cleaned = stripScriptsAndStyles(rawHtml)
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()
        val snowMins = ArrayList<Float>()
        val snowMaxs = ArrayList<Float>()

        var parsedTableCount = 0
        for (tableMatch in TABLE_REGEX.findAll(cleaned)) {
            val tableStart = tableMatch.range.first
            val tableHtml = tableMatch.groupValues[2]
            val headingContext = extractPrecedingHeading(cleaned, tableStart)
            val headers = extractTableHeaders(tableHtml)
            val inferredTableKind = inferKindFromHeadingOrHeaders(headingContext, headers)

            val tableRows = ArrayList<LiveFacilityStatus>()
            for (rowMatch in TR_REGEX.findAll(tableHtml)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner) && !TD_REGEX.containsMatchIn(rowInner)) continue

                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 2) continue

                val (status, reason) = parsePilskoRowStatus(rowInner, cells)
                if (status == OperationalStatus.UNKNOWN) continue

                val rawName = extractNameFromCells(cells) ?: continue
                if (isHeaderLikeName(rawName)) continue

                var difficulty: String? = null
                var lengthMeters: Int? = null
                var snowDepthMeters: Float? = null

                for (cell in cells) {
                    val cellHtml = cell.groupValues[2]
                    val cellText = plainText(cellHtml)
                    if (difficulty == null) {
                        difficulty = parsePolishDifficulty(cellText, cellHtml)
                    }
                    if (snowDepthMeters == null) {
                        parseSnowRangeMeters(cellText)?.let { (minM, maxM) ->
                            snowMins.add(minM)
                            snowMaxs.add(maxM)
                            snowDepthMeters = maxM
                        }
                    }
                    if (lengthMeters == null) {
                        lengthMeters = parseDistanceMeters(cellText)
                    }
                }

                // On pilsko.org, T0 = slopes (8 rows) and T1 = lifts (6 rows)
                val kind = when {
                    inferredTableKind != null -> inferredTableKind
                    difficulty != null -> OsmFeatureKind.PISTE
                    isLiftNameHint(rawName) -> OsmFeatureKind.AERIALWAY
                    isPisteNameHint(rawName) -> OsmFeatureKind.PISTE
                    parsedTableCount == 0 -> OsmFeatureKind.PISTE
                    else -> OsmFeatureKind.AERIALWAY
                }

                val (ref, cleanName) = splitLeadingRef(stripTrailingHours(rawName))
                if (cleanName.isEmpty()) continue

                tableRows.add(
                    LiveFacilityStatus(
                        name = cleanName,
                        ref = ref,
                        kind = kind,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        snowDepthMeters = if (kind == OsmFeatureKind.PISTE) snowDepthMeters else null,
                        difficultyTag = if (kind == OsmFeatureKind.PISTE) difficulty else null,
                        lengthMeters = lengthMeters
                    )
                )
            }

            if (tableRows.isNotEmpty()) {
                parsedTableCount++
                for (item in tableRows) {
                    mergeDeduplicatedFacility(deduplicated, item)
                }
            }
        }

        return ParsedFeedResult(
            facilities = deduplicated.values.toList(),
            minSnowDepthMeters = snowMins.minOrNull(),
            maxSnowDepthMeters = snowMaxs.maxOrNull()
        )
    }

    private fun parsePilskoRowStatus(
        rowInner: String,
        cells: List<MatchResult>
    ): Pair<OperationalStatus, String?> {
        val lower = rowInner.lowercase(Locale.ROOT)
        if (lower.contains("nieczynny.gif") || lower.contains("nieczynna.gif")) {
            return OperationalStatus.CLOSED to null
        }
        if (lower.contains("czynny.gif") || lower.contains("czynna.gif")) {
            return OperationalStatus.OPEN to null
        }
        return extractStatusFromCells(cells)
    }

    // =========================================================================
    // SHARED POLISH STATUS, DIFFICULTY, METRICS & HTML UTILITIES
    // =========================================================================

    internal fun parsePolishStatus(
        rawText: String,
        htmlHint: String? = null
    ): Pair<OperationalStatus, String?> {
        val trimmed = rawText.trim()
        val norm = normalizeText(trimmed)

        if (norm.isNotEmpty()) {
            // 1. Wind / storm hold
            if (norm.contains("wiatr") || norm.contains("wind") || norm.contains("wichur")) {
                if (!norm.contains("czynny") && !norm.contains("czynna") && !norm.contains("otwart")) {
                    return OperationalStatus.WIND_HOLD to trimmed
                }
            }

            // 2. Scheduled / in preparation
            if (norm.contains("w przygotowaniu") ||
                norm.contains("przygotow") ||
                norm.contains("planowan") ||
                norm.contains("in preparation") ||
                norm.contains("scheduled")
            ) {
                return OperationalStatus.SCHEDULED to trimmed
            }

            // 3. Closed (MUST precede open checks because "nieczynny" contains "czynny")
            if (norm.contains("nieczynny") ||
                norm.contains("nieczynna") ||
                norm.contains("nieczynne") ||
                norm.contains("zamkniety") ||
                norm.contains("zamknieta") ||
                norm.contains("zamkniete") ||
                norm.contains("wylaczon") ||
                norm.contains("closed")
            ) {
                return OperationalStatus.CLOSED to null
            }

            // 4. Open
            if (norm.contains("czynny") ||
                norm.contains("czynna") ||
                norm.contains("czynne") ||
                norm.contains("otwarty") ||
                norm.contains("otwarta") ||
                norm.contains("otwarte") ||
                norm == "open" ||
                norm.startsWith("open ")
            ) {
                return OperationalStatus.OPEN to null
            }
        }

        val hintLower = htmlHint?.lowercase(Locale.ROOT).orEmpty()
        if (hintLower.isNotEmpty()) {
            val classTokens = extractAttr(hintLower, ATTR_CLASS_REGEX).orEmpty()
            val imgSrc = extractAttr(hintLower, ATTR_SRC_REGEX).orEmpty()
            val imgAlt = normalizeText(extractAttr(hintLower, ATTR_ALT_REGEX).orEmpty())
            val titleAttr = normalizeText(extractAttr(hintLower, ATTR_TITLE_REGEX).orEmpty())
            val combined = "$classTokens $imgSrc $imgAlt $titleAttr"

            val fromHint = when {
                combined.contains("nieczynny") ||
                    combined.contains("nieczynna") ||
                    combined.contains("is-closed") ||
                    combined.contains("icon-decrease") ||
                    combined.contains("zamkni") -> OperationalStatus.CLOSED
                combined.contains("czynny") ||
                    combined.contains("czynna") ||
                    combined.contains("is-open") ||
                    combined.contains("icon-confirm") ||
                    combined.contains("otwart") -> OperationalStatus.OPEN
                else -> OperationalStatus.UNKNOWN
            }
            if (fromHint != OperationalStatus.UNKNOWN) {
                return fromHint to null
            }
        }

        return OperationalStatus.UNKNOWN to null
    }

    internal fun parsePolishDifficulty(rawText: String?, htmlHint: String? = null): String? {
        val norm = normalizeText(rawText.orEmpty())
        if (norm.isNotEmpty()) {
            when {
                norm.contains("bardzo latwa") || norm.contains("zielona") || norm.contains("green") || norm.contains("novice") ->
                    return "novice"
                norm.contains("bardzo trudna") || norm.contains("czarna") || norm.contains("black") || norm.contains("advanced") ->
                    return "advanced"
                norm.contains("srednia") || norm.contains("czerwona") || norm.contains("red") || norm.contains("intermediate") ->
                    return "intermediate"
                norm.contains("trudna") ->
                    return "advanced"
                norm.contains("latwa") || norm.contains("niebieska") || norm.contains("blue") || norm.contains("easy") || norm.contains("beginner") ->
                    return "easy"
            }
        }

        val hint = htmlHint?.lowercase(Locale.ROOT).orEmpty()
        if (hint.isNotEmpty()) {
            return when {
                hint.contains("poziom-bardzo-latwy") || hint.contains("zielon") || hint.contains("green") -> "novice"
                hint.contains("poziom-trudny") || hint.contains("czarn") || hint.contains("advanced") || hint.contains("black") -> "advanced"
                hint.contains("poziom-sredni") || hint.contains("czerwon") || hint.contains("intermediate") -> "intermediate"
                hint.contains("poziom-latwy") || hint.contains("niebiesk") || hint.contains("beginner") || hint.contains("blue") -> "easy"
                else -> null
            }
        }

        return null
    }

    private fun extractStatusFromCells(cells: List<MatchResult>): Pair<OperationalStatus, String?> {
        for (cell in cells) {
            val cellHtml = cell.groupValues[2]
            val cellText = plainText(cellHtml)
            val parsed = parsePolishStatus(cellText, cellHtml)
            if (parsed.first != OperationalStatus.UNKNOWN) {
                return parsed
            }
        }
        return OperationalStatus.UNKNOWN to null
    }

    private fun extractNameFromCells(cells: List<MatchResult>): String? {
        for (cell in cells) {
            val text = plainText(cell.groupValues[2])
            if (text.isEmpty()) continue
            if (isStatusOnlyToken(text)) continue
            if (text.matches(Regex("""^\d{1,2}$"""))) continue
            return text
        }
        return null
    }

    private fun inferKindFromHeadingOrHeaders(
        heading: String,
        headers: List<String>
    ): OsmFeatureKind? {
        val combined = normalizeText((listOf(heading) + headers).joinToString(" "))
        if (combined.isEmpty()) return null
        val mentionsLift = combined.contains("kolej") || combined.contains("wyciag") || combined.contains("tasm")
        val mentionsSlope = combined.contains("trasy") || combined.contains("trasa") || combined.contains("nartostrad")
        return when {
            mentionsSlope && !mentionsLift -> OsmFeatureKind.PISTE
            mentionsLift && !mentionsSlope -> OsmFeatureKind.AERIALWAY
            else -> null
        }
    }

    private fun isLiftNameHint(rawName: String): Boolean {
        val norm = normalizeText(rawName)
        return norm.contains("kolej") ||
            norm.contains("wyciag") ||
            norm.contains("kanapa") ||
            norm.contains("gondol") ||
            norm.contains("orczyk") ||
            norm.contains("talerzyk") ||
            norm.contains("tasma") ||
            norm.contains("babylift") ||
            norm.contains("baby lift")
    }

    private fun isPisteNameHint(rawName: String): Boolean {
        val norm = normalizeText(rawName)
        return norm.contains("trasa") ||
            norm.contains("nartostrada") ||
            norm.contains("zjazd") ||
            norm.contains("stok ")
    }

    private fun isHeaderLikeName(rawName: String): Boolean {
        val norm = normalizeText(rawName)
        return norm == "nazwa" ||
            norm == "trasa" ||
            norm == "wyciag" ||
            norm == "kolej" ||
            norm == "status" ||
            norm == "stan" ||
            norm == "lp" ||
            norm == "lp."
    }

    private fun isStatusOnlyToken(raw: String): Boolean {
        val norm = normalizeText(raw)
        return norm in setOf(
            "czynny", "czynna", "czynne",
            "nieczynny", "nieczynna", "nieczynne",
            "otwarty", "otwarta", "otwarte",
            "zamkniety", "zamknieta", "zamkniete",
            "open", "closed"
        )
    }

    private fun parseSnowRangeMeters(raw: String): Pair<Float, Float>? {
        SNOW_RANGE_CM_REGEX.find(raw)?.let { m ->
            val a = m.groupValues[1].replace(',', '.').toFloatOrNull() ?: return null
            val b = m.groupValues[2].replace(',', '.').toFloatOrNull() ?: return null
            if (a > 0f && b > 0f && a <= 500f && b <= 500f) {
                return (minOf(a, b) / 100f) to (maxOf(a, b) / 100f)
            }
        }
        SNOW_SINGLE_CM_REGEX.find(raw)?.let { m ->
            val v = m.groupValues[1].replace(',', '.').toFloatOrNull() ?: return null
            if (v > 0f && v <= 500f) {
                val meters = v / 100f
                return meters to meters
            }
        }
        return null
    }

    private fun parseBareSnowCmRange(raw: String): Pair<Float, Float>? {
        BARE_RANGE_REGEX.find(raw)?.let { m ->
            val a = m.groupValues[1].toFloatOrNull() ?: return null
            val b = m.groupValues[2].toFloatOrNull() ?: return null
            if (a > 0f && b > 0f && a <= 500f && b <= 500f) {
                return (minOf(a, b) / 100f) to (maxOf(a, b) / 100f)
            }
        }
        BARE_INT_REGEX.find(raw)?.let { m ->
            val v = m.groupValues[1].toFloatOrNull() ?: return null
            if (v > 0f && v <= 500f) {
                val meters = v / 100f
                return meters to meters
            }
        }
        return null
    }

    private fun parseDistanceMeters(raw: String): Int? {
        DISTANCE_KM_REGEX.find(raw)?.let { m ->
            val km = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return (km * 1000.0).roundToInt().takeIf { it in 20..30_000 }
        }
        DISTANCE_M_REGEX.find(raw)?.let { m ->
            val meters = m.groupValues[1]
                .replace(" ", "")
                .replace("\u00A0", "")
                .replace(',', '.')
                .toDoubleOrNull()
                ?: return null
            return meters.roundToInt().takeIf { it in 20..30_000 }
        }
        return null
    }

    private fun parseRatio(raw: String): Pair<Int, Int>? {
        val m = RATIO_REGEX.find(raw) ?: return null
        val open = m.groupValues[1].toIntOrNull() ?: return null
        val total = m.groupValues[2].toIntOrNull() ?: return null
        if (total <= 0 || open < 0 || open > total) return null
        return open to total
    }

    private fun stripTrailingHours(raw: String): String =
        TRAILING_HOURS_REGEX.replace(raw, "").trim()

    private fun splitLeadingRef(rawName: String): Pair<String?, String> {
        val trimmed = rawName.trim()
        LEADING_REF_REGEX.matchEntire(trimmed)?.let { m ->
            val ref = m.groupValues[1].trim()
            val rest = m.groupValues[2].trim()
            if (rest.isNotEmpty()) return ref to rest
        }
        return null to trimmed
    }

    private fun mergeDeduplicatedFacility(
        map: LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>,
        candidate: LiveFacilityStatus
    ) {
        val key = candidate.kind to normalizeText(candidate.name)
        val existing = map[key]
        if (existing == null) {
            map[key] = candidate
            return
        }
        val bestStatus = when {
            existing.status == OperationalStatus.UNKNOWN -> candidate.status
            existing.status == OperationalStatus.CLOSED && candidate.status == OperationalStatus.OPEN ->
                OperationalStatus.OPEN
            else -> existing.status
        }
        map[key] = existing.copy(
            status = bestStatus,
            ref = existing.ref ?: candidate.ref,
            difficultyTag = existing.difficultyTag ?: candidate.difficultyTag,
            reasonMessage = existing.reasonMessage ?: candidate.reasonMessage,
            snowDepthMeters = existing.snowDepthMeters ?: candidate.snowDepthMeters,
            lengthMeters = existing.lengthMeters ?: candidate.lengthMeters,
            topElevationMeters = existing.topElevationMeters ?: candidate.topElevationMeters,
            baseElevationMeters = existing.baseElevationMeters ?: candidate.baseElevationMeters
        )
    }

    private fun extractPrecedingHeading(html: String, tableStart: Int): String {
        val windowStart = maxOf(0, tableStart - 600)
        val prefix = html.substring(windowStart, tableStart)
        val lastHeading = HEADING_REGEX.findAll(prefix).lastOrNull() ?: return ""
        return plainText(lastHeading.groupValues[1])
    }

    private fun extractTableHeaders(tableHtml: String): List<String> {
        val thead = THEAD_REGEX.find(tableHtml)?.groupValues?.getOrNull(1)
        if (thead != null) {
            val ths = TH_REGEX.findAll(thead).map { plainText(it.groupValues[1]) }.filter { it.isNotEmpty() }.toList()
            if (ths.isNotEmpty()) return ths
        }
        val firstRow = TR_REGEX.find(tableHtml)?.groupValues?.getOrNull(2) ?: return emptyList()
        return TH_REGEX.findAll(firstRow).map { plainText(it.groupValues[1]) }.filter { it.isNotEmpty() }.toList()
    }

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

    private fun stripScriptsAndStyles(html: String): String =
        SCRIPT_STYLE_REGEX.replace(html, " ")

    private fun extractAttr(fragment: String, regex: Regex): String? =
        regex.find(fragment)?.groupValues?.getOrNull(1)
            ?.let(::decodeHtmlEntities)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun plainText(html: String): String {
        val stripped = TAG_REGEX.replace(html, " ")
        val decoded = decodeHtmlEntities(stripped)
        return WHITESPACE_REGEX.replace(decoded, " ").trim()
    }

    internal fun decodeHtmlEntities(raw: String): String {
        if (!raw.contains('&')) return raw
        var result = raw
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&lt;", "<", ignoreCase = true)
            .replace("&gt;", ">", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&ndash;", "–", ignoreCase = true)
            .replace("&mdash;", "—", ignoreCase = true)
            .replace("&deg;", "°", ignoreCase = true)
            // Polish HTML5 named entities
            .replace("&aogon;", "ą")
            .replace("&Aogon;", "Ą")
            .replace("&cacute;", "ć")
            .replace("&Cacute;", "Ć")
            .replace("&eogon;", "ę")
            .replace("&Eogon;", "Ę")
            .replace("&lstrok;", "ł")
            .replace("&Lstrok;", "Ł")
            .replace("&nacute;", "ń")
            .replace("&Nacute;", "Ń")
            .replace("&oacute;", "ó")
            .replace("&Oacute;", "Ó")
            .replace("&sacute;", "ś")
            .replace("&Sacute;", "Ś")
            .replace("&zacute;", "ź")
            .replace("&Zacute;", "Ź")
            .replace("&zdot;", "ż")
            .replace("&Zdot;", "Ż")

        result = NUMERIC_DEC_ENTITY_REGEX.replace(result) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        result = NUMERIC_HEX_ENTITY_REGEX.replace(result) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        return result
    }

    internal fun normalizeText(raw: String): String {
        val lowered = raw.trim()
            .replace('ł', 'l')
            .replace('Ł', 'l')
            .lowercase(Locale.ROOT)
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return WHITESPACE_REGEX.replace(ascii, " ").trim()
    }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    private fun JsonObject.doubleField(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull
}
