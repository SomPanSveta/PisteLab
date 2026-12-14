package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Tier-1 Swiss ski resorts served via pure-Kotlin native JSON/HTML status parsers.
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class SwissNativeResortKey(
    val slug: String,
    val canonicalName: String,
    val providerName: String,
    val feedUrls: List<String>
) {
    ZERMATT(
        slug = "zermatt",
        canonicalName = "Zermatt – Matterhorn Ski Paradise",
        providerName = "Zermatt Bergbahnen (matterhornparadise.ch)",
        feedUrls = listOf(
            "https://www.matterhornparadise.ch/en/facility-tab?tab=3000416&date=",
            "https://www.matterhornparadise.ch/en/facility-tab?tab=3000415&date=",
            "https://www.matterhornparadise.ch/en/facility-tab?tab=3000412&date=",
            "https://www.matterhornparadise.ch/en/facility-tab?tab=3000414&date=",
            "https://www.matterhornparadise.ch/en/facility-tab?tab=3000413&date="
        )
    ),
    LAAX(
        slug = "laax",
        canonicalName = "Flims Laax Falera",
        providerName = "LAAX (laax.com)",
        feedUrls = listOf(
            "https://www.laax.com/api/public/maps/b09f74b0-e9e6-4683-91fe-1d97efcb104b/operations"
        )
    ),
    ADELBODEN_LENK(
        slug = "adelboden_lenk",
        canonicalName = "Adelboden–Lenk",
        providerName = "Adelboden-Lenk (adelboden-lenk.ch)",
        feedUrls = listOf(
            "https://www.adelboden-lenk.ch/en/Service/Lifts-and-pistes"
        )
    ),
    FLUMSERBERG(
        slug = "flumserberg",
        canonicalName = "Flumserberg",
        providerName = "Flumserberg (flumserberg.ch)",
        feedUrls = listOf(
            "https://www.flumserberg.ch/en/information/Open-facilities/Winter"
        )
    );
}

/**
 * Pure-Kotlin resilient parsers for Tier-1 Swiss ski resorts without an Intermaps feed:
 * - Zermatt – Matterhorn Ski Paradise (`matterhornparadise.ch/en/facility-tab?tab={id}&date=`, 5 sector tabs)
 * - Flims Laax Falera (`laax.com/api/public/maps/{id}/operations` + optional companion publication JSON)
 * - Adelboden–Lenk (`adelboden-lenk.ch/en/Service/Lifts-and-pistes` SSR HTML)
 * - Flumserberg (`flumserberg.ch/en/information/Open-facilities/Winter` SSR HTML)
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for length and elevation).
 * Never throws on malformed or changed payloads; returns `Result.failure(...)` instead.
 */
object SwissNativeResortStatusParser {

    /** Optional companion publication snapshot endpoint for Flims Laax Falera facility names/codes. */
    const val LAAX_PUBLICATION_URL: String =
        "https://www.laax.com/api/public/maps/b09f74b0-e9e6-4683-91fe-1d97efcb104b"

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // Generic HTML helpers
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val ATTR_CLASS_REGEX = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ID_REGEX = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TITLE_REGEX = Regex("""\btitle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ARIA_LABEL_REGEX = Regex("""\baria-label\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TABLE_REGEX = Regex("""<table\b([^>]*)>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val TBODY_REGEX = Regex("""<tbody\b[^>]*>([\s\S]*?)</tbody>""", RegexOption.IGNORE_CASE)
    private val TR_REGEX = Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val TH_REGEX = Regex("""<th\b[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)

    // 1. Zermatt patterns
    private val ZERMATT_LIFTS_START_REGEX = Regex(
        """<(?:section|div)\b[^>]*\bid\s*=\s*["']lifts["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_SLOPES_START_REGEX = Regex(
        """<(?:section|div)\b[^>]*\bid\s*=\s*["']slopes["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_NON_SKI_SECTION_REGEX = Regex(
        """<(?:section|div)\b[^>]*\bid\s*=\s*["'](?:misc|salesPoints|trails|hiking|restaurants)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_LIFT_ITEM_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bfacilities-collapse-item\b[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_LIFT_NAME_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["'][^"']*\bfacilities-collapse-item__name\b[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_BUTTON_REGEX = Regex(
        """<button\b([^>]*)>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_STATUS_TEXT_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["'][^"']*\bfacilities-collapse-item__text\b[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_STATUS_DOT_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["']([^"']*\bfacilities-collapse-item__dot\b[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_SLOPE_ITEM_START_REGEX = Regex(
        """<li\b[^>]*class\s*=\s*["'][^"']*\bfacilities-pist-item\b[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_SLOPE_ICON_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["']([^"']*\bicon-slope\b[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_SLOPE_DIFF_TEXT_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["'][^"']*\bicon-slope\b[^"']*["'][^>]*>\s*</span>\s*<span\b[^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_SLOPE_REF_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["'][^"']*\btext-nowrap\b[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val ZERMATT_SLOPE_NAME_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["'][^"']*\bfont-default-bold\b[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )

    // 3. Adelboden-Lenk patterns
    private val ADELBODEN_ACCORDION_SECTION_REGEX = Regex(
        """<div\b[^>]*\bid\s*=\s*["']tab-accordion-\d+Collapse([a-zA-Z]+)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ADELBODEN_ITEM_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bfacilities-item\b(?!__)[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ADELBODEN_TITLE_REGEX = Regex(
        """<(?:span|div)\b[^>]*class\s*=\s*["'][^"']*\bfacilities-item__title\b[^"']*["'][^>]*>([\s\S]*?)</(?:span|div)>""",
        RegexOption.IGNORE_CASE
    )
    private val ADELBODEN_STATE_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["']([^"']*\bfacilities-item__state-icon\b[^"']*)["'][^>]*>[\s\S]*?</span>\s*<div\b[^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val ADELBODEN_STATE_ICON_ONLY_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["']([^"']*\bfacilities-item__state-icon\b[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ADELBODEN_TYPE_ICON_REGEX = Regex(
        """\bicon-facility-(\d+)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ADELBODEN_COLLAPSE_KIND_REGEX = Regex(
        """collapseFacilityItem\d+-(lifts|slopes|snowparks|sledgingTrails|hikingTours|restaurants|infrastructures|crossCountry)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ADELBODEN_SLOPE_NO_REGEX = Regex(
        """,?\s*\bNo\.?\s*([0-9]+[a-zA-Z]?)\s*$""",
        RegexOption.IGNORE_CASE
    )

    // 4. Flumserberg patterns
    private val FLUMSERBERG_COLLAPSE_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bfacility-item__collapse\b[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val FLUMSERBERG_HEADING_START_REGEX = Regex(
        """<h[234]\b[^>]*>([\s\S]{1,80}?)</h[234]>""",
        RegexOption.IGNORE_CASE
    )
    private val FLUMSERBERG_STATUS_CLASS_REGEX = Regex(
        """\bstatus--(success|error|danger|warning|info)\b""",
        RegexOption.IGNORE_CASE
    )
    private val FLUMSERBERG_DIFF_CLASS_REGEX = Regex(
        """\bstatus--(blue|red|black|yellow)\b""",
        RegexOption.IGNORE_CASE
    )

    private data class LaaxPublicationObject(
        val publicId: String,
        val kind: OsmFeatureKind,
        val name: String,
        val ref: String?
    )

    private data class ParsedSwissResult(
        val facilities: List<LiveFacilityStatus>,
        val overrideOpenLifts: Int? = null,
        val overrideTotalLifts: Int? = null,
        val overrideOpenPistes: Int? = null,
        val overrideTotalPistes: Int? = null
    )

    /**
     * Parses one or more fetched payloads for a Tier-1 native Swiss resort into a
     * normalized [ResortLiveStatusSnapshot].
     *
     * - [SwissNativeResortKey.ZERMATT]: pass 1..5 sector tab JSON (or unwrapped HTML) payloads.
     * - [SwissNativeResortKey.LAAX]: pass `[operationsJson]` or `[operationsJson, publicationJson]`.
     * - [SwissNativeResortKey.ADELBODEN_LENK]: pass `[statusHtml]`.
     * - [SwissNativeResortKey.FLUMSERBERG]: pass `[statusHtml]`.
     */
    fun parseResort(
        key: SwissNativeResortKey,
        payloads: List<String>,
        sourceName: String = key.providerName,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        val nonBlankPayloads = payloads.filter { it.isNotBlank() }
        if (nonBlankPayloads.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Empty payload list for ${key.canonicalName}")
            )
        }

        val parsed = runCatching {
            when (key) {
                SwissNativeResortKey.ZERMATT -> parseZermatt(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                SwissNativeResortKey.LAAX -> parseLaaxInternal(
                    operationsJson = nonBlankPayloads[0],
                    publicationJson = nonBlankPayloads.getOrNull(1),
                    providerName = sourceName,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
                SwissNativeResortKey.ADELBODEN_LENK -> parseAdelbodenLenk(
                    html = nonBlankPayloads[0],
                    providerName = sourceName,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
                SwissNativeResortKey.FLUMSERBERG -> parseFlumserberg(
                    html = nonBlankPayloads[0],
                    providerName = sourceName,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
        }.getOrElse { return Result.failure(it) }

        val hasAuthoritativeCounts = (parsed.overrideTotalLifts ?: 0) > 0 || (parsed.overrideTotalPistes ?: 0) > 0
        if (parsed.facilities.isEmpty() && !hasAuthoritativeCounts) {
            return Result.failure(
                IllegalArgumentException("No recognizable lifts or pistes found for ${key.canonicalName}")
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
            openLiftsCount = parsed.overrideOpenLifts ?: base.openLiftsCount,
            totalLiftsCount = parsed.overrideTotalLifts ?: base.totalLiftsCount,
            openPistesCount = parsed.overrideOpenPistes ?: base.openPistesCount,
            totalPistesCount = parsed.overrideTotalPistes ?: base.totalPistesCount
        )

        return Result.success(snapshot)
    }

    /**
     * Convenience entry point for Flims Laax Falera accepting the operations JSON and
     * an optional companion publication snapshot JSON (for human-readable facility names).
     */
    fun parseLaax(
        operationsJson: String,
        publicationJson: String? = null,
        sourceName: String = SwissNativeResortKey.LAAX.providerName,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        val payloads = buildList {
            add(operationsJson)
            if (!publicationJson.isNullOrBlank()) {
                add(publicationJson)
            }
        }
        return parseResort(
            key = SwissNativeResortKey.LAAX,
            payloads = payloads,
            sourceName = sourceName,
            fetchedAtEpochMs = fetchedAtEpochMs
        )
    }

    // =========================================================================
    // 1. ZERMATT – MATTERHORN SKI PARADISE (5 sector JSON/HTML tabs)
    // =========================================================================

    private fun parseZermatt(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSwissResult {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (rawPayload in payloads) {
            val html = unwrapZermattHtml(rawPayload) ?: continue
            if (html.isBlank()) continue

            val liftsHtml = extractZermattSection(html, ZERMATT_LIFTS_START_REGEX, ZERMATT_SLOPES_START_REGEX)
            if (liftsHtml != null) {
                for (itemSlice in sliceByStartPattern(liftsHtml, ZERMATT_LIFT_ITEM_START_REGEX)) {
                    val name = ZERMATT_LIFT_NAME_REGEX.find(itemSlice)
                        ?.groupValues?.getOrNull(1)
                        ?.let(::plainText)
                        .orEmpty()
                    if (name.isEmpty()) continue

                    val buttonAttrs = ZERMATT_BUTTON_REGEX.find(itemSlice)?.groupValues?.getOrNull(1).orEmpty()
                    val statusText = ZERMATT_STATUS_TEXT_REGEX.find(itemSlice)
                        ?.groupValues?.getOrNull(1)
                        ?.let(::plainText)
                        ?.takeIf { it.isNotEmpty() }
                        ?: extractAttr(buttonAttrs, ATTR_ARIA_LABEL_REGEX)
                        ?: extractAttr(buttonAttrs, ATTR_TITLE_REGEX)
                    val dotClass = ZERMATT_STATUS_DOT_REGEX.find(itemSlice)?.groupValues?.getOrNull(1)
                    val (status, reason) = parseSwissStatus(statusText, dotClass)

                    val facility = LiveFacilityStatus(
                        name = name,
                        kind = OsmFeatureKind.AERIALWAY,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName
                    )
                    mergeDeduplicatedFacility(deduplicated, facility)
                }
            }

            val slopesHtml = extractZermattSection(html, ZERMATT_SLOPES_START_REGEX, ZERMATT_NON_SKI_SECTION_REGEX)
            if (slopesHtml != null) {
                for (itemSlice in sliceByStartPattern(slopesHtml, ZERMATT_SLOPE_ITEM_START_REGEX)) {
                    val name = ZERMATT_SLOPE_NAME_REGEX.find(itemSlice)
                        ?.groupValues?.getOrNull(1)
                        ?.let(::plainText)
                        .orEmpty()
                    if (name.isEmpty()) continue

                    val ref = ZERMATT_SLOPE_REF_REGEX.find(itemSlice)
                        ?.groupValues?.getOrNull(1)
                        ?.let(::plainText)
                        ?.takeIf { it.isNotEmpty() }
                    val iconClass = ZERMATT_SLOPE_ICON_REGEX.find(itemSlice)?.groupValues?.getOrNull(1)
                    val diffText = ZERMATT_SLOPE_DIFF_TEXT_REGEX.find(itemSlice)
                        ?.groupValues?.getOrNull(1)
                        ?.let(::plainText)
                    val difficulty = parseSwissDifficulty(diffText, iconClass)

                    val statusText = ZERMATT_STATUS_TEXT_REGEX.find(itemSlice)
                        ?.groupValues?.getOrNull(1)
                        ?.let(::plainText)
                        ?.takeIf { it.isNotEmpty() }
                    val dotClass = ZERMATT_STATUS_DOT_REGEX.find(itemSlice)?.groupValues?.getOrNull(1)
                    val (status, reason) = parseSwissStatus(statusText, dotClass)

                    val facility = LiveFacilityStatus(
                        name = name,
                        ref = ref,
                        kind = OsmFeatureKind.PISTE,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        difficultyTag = difficulty
                    )
                    mergeDeduplicatedFacility(deduplicated, facility)
                }
            }
        }

        return ParsedSwissResult(facilities = deduplicated.values.toList())
    }

    private fun unwrapZermattHtml(rawPayload: String): String? {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("{")) return trimmed

        val root = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrNull()
            ?: return null
        return root.stringField("html")
    }

    private fun extractZermattSection(
        html: String,
        startRegex: Regex,
        nextBoundaryRegex: Regex
    ): String? {
        val startMatch = startRegex.find(html) ?: return null
        val startIdx = startMatch.range.first
        val searchFrom = startMatch.range.last + 1

        val nextMatch = nextBoundaryRegex.find(html, searchFrom)
        val nonSkiMatch = ZERMATT_NON_SKI_SECTION_REGEX.find(html, searchFrom)
        val endIdx = listOfNotNull(nextMatch?.range?.first, nonSkiMatch?.range?.first)
            .minOrNull()
            ?: html.length

        return html.substring(startIdx, endIdx)
    }

    // =========================================================================
    // 2. FLIMS LAAX FALERA (xplores.ch JSON operations + optional publication)
    // =========================================================================

    private fun parseLaaxInternal(
        operationsJson: String,
        publicationJson: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSwissResult {
        val trimmed = operationsJson.trim()
        val root = lenientJson.parseToJsonElement(trimmed).jsonObject

        // 1. Parse authoritative networkMetrics (lifts + ski-slopes)
        var metricsOpenLifts: Int? = null
        var metricsTotalLifts: Int? = null
        var metricsOpenSlopes: Int? = null
        var metricsTotalSlopes: Int? = null

        val metricsArray = (root["networkMetrics"] as? JsonObject)?.get("metrics") as? JsonArray
        if (metricsArray != null) {
            for (element in metricsArray) {
                val obj = element as? JsonObject ?: continue
                val category = obj.stringField("category")?.lowercase(Locale.ROOT) ?: continue
                val total = obj.intField("totalCount") ?: continue
                val open = obj.intField("openCount") ?: 0
                when (category) {
                    "lifts" -> {
                        metricsOpenLifts = open
                        metricsTotalLifts = total
                    }
                    "ski-slopes", "slopes" -> {
                        metricsOpenSlopes = open
                        metricsTotalSlopes = total
                    }
                }
            }
        }

        // 2. Parse optional companion publication JSON for facility names, kinds, and publicCodes
        val publicationMap = publicationJson
            ?.takeIf { it.isNotBlank() }
            ?.let(::parseLaaxPublicationObjects)
            .orEmpty()

        // 3. Parse operatingStates[]
        val facilities = ArrayList<LiveFacilityStatus>()
        val operatingStates = root["operatingStates"] as? JsonArray
        if (operatingStates != null) {
            for (element in operatingStates) {
                val stateObj = element as? JsonObject ?: continue
                val publicId = stateObj.stringField("resortObjectPublicId")
                    ?.takeIf { it.isNotEmpty() }
                    ?: continue
                val effective = stateObj["effective"] as? JsonObject ?: continue
                val physical = stateObj["physical"] as? JsonObject
                val liftDetails = physical?.get("liftDetails") as? JsonObject

                val pubObj = publicationMap[publicId]
                val kind: OsmFeatureKind
                val name: String
                val ref: String?

                if (publicationMap.isNotEmpty()) {
                    if (pubObj == null) continue // Skip non-ski objects (restaurants, hiking, parking, etc.)
                    kind = pubObj.kind
                    name = pubObj.name
                    ref = pubObj.ref
                } else {
                    // Operations-only mode: lifts are reliably identified by physical.liftDetails
                    if (liftDetails != null) {
                        kind = OsmFeatureKind.AERIALWAY
                        name = "Lift ${publicId.take(8)}"
                        ref = null
                    } else if (physical?.intField("distanceMeters") != null) {
                        kind = OsmFeatureKind.PISTE
                        name = "Slope ${publicId.take(8)}"
                        ref = null
                    } else {
                        continue
                    }
                }

                val rawStatus = effective.stringField("status")
                val closureReason = extractLocalizedJsonText(effective["closureReason"])
                val message = extractLocalizedJsonText(effective["message"])
                val reasonHint = closureReason ?: message
                val (status, parsedReason) = parseLaaxStatus(rawStatus, reasonHint)

                val distanceMeters = physical?.intField("distanceMeters")?.takeIf { it > 0 }
                val valleyElevationMeters = liftDetails?.intField("valleyElevationMeters")?.takeIf { it > 0 }
                val mountainElevationMeters = liftDetails?.intField("mountainElevationMeters")?.takeIf { it > 0 }

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        ref = ref,
                        kind = kind,
                        status = status,
                        reasonMessage = parsedReason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        lengthMeters = distanceMeters,
                        topElevationMeters = mountainElevationMeters,
                        baseElevationMeters = valleyElevationMeters
                    )
                )
            }
        }

        return ParsedSwissResult(
            facilities = facilities,
            overrideOpenLifts = metricsOpenLifts,
            overrideTotalLifts = metricsTotalLifts,
            overrideOpenPistes = metricsOpenSlopes,
            overrideTotalPistes = metricsTotalSlopes
        )
    }

    private fun parseLaaxPublicationObjects(publicationJson: String): Map<String, LaaxPublicationObject> {
        val root = runCatching { lenientJson.parseToJsonElement(publicationJson.trim()).jsonObject }
            .getOrNull()
            ?: return emptyMap()
        val snapshot = root["snapshot"] as? JsonObject ?: root
        val objectsArray = snapshot["objects"] as? JsonArray ?: return emptyMap()

        val result = HashMap<String, LaaxPublicationObject>(objectsArray.size)
        for (element in objectsArray) {
            val obj = element as? JsonObject ?: continue
            val publicId = obj.stringField("publicId")?.takeIf { it.isNotEmpty() } ?: continue
            val type = obj.stringField("type")?.lowercase(Locale.ROOT)
            val kindStr = obj.stringField("kind")?.lowercase(Locale.ROOT)
            val kind = when {
                type == "lift" || kindStr == "lift" -> OsmFeatureKind.AERIALWAY
                type == "slope" || kindStr == "slope" || type == "ski-slope" -> OsmFeatureKind.PISTE
                else -> continue
            }

            val name = extractLocalizedJsonText(obj["name"])
                ?: ((obj["routeGroup"] as? JsonObject)?.get("name")?.let(::extractLocalizedJsonText))
                ?: continue
            val ref = obj.stringField("publicCode")?.takeIf { it.isNotEmpty() }
                ?: (obj["routeGroup"] as? JsonObject)?.stringField("code")?.takeIf { it.isNotEmpty() }

            result[publicId] = LaaxPublicationObject(
                publicId = publicId,
                kind = kind,
                name = name,
                ref = ref
            )
        }
        return result
    }

    private fun parseLaaxStatus(
        rawStatus: String?,
        reasonHint: String?
    ): Pair<OperationalStatus, String?> {
        val statusLower = rawStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val normReason = normalizeText(reasonHint.orEmpty())

        if (normReason.contains("wind") || normReason.contains("sturm") || normReason.contains("storm")) {
            if (statusLower != "open") {
                return OperationalStatus.WIND_HOLD to reasonHint?.trim()
            }
        }

        return when (statusLower) {
            "open", "operating", "partial", "partially_open" -> OperationalStatus.OPEN to null
            "soon", "scheduled", "preparation", "in_preparation", "standby" ->
                OperationalStatus.SCHEDULED to reasonHint?.trim()?.takeIf { it.isNotEmpty() }
            "wind", "wind_hold", "hold" ->
                OperationalStatus.WIND_HOLD to reasonHint?.trim()?.takeIf { it.isNotEmpty() }
            "closed", "off", "out_of_service" ->
                OperationalStatus.CLOSED to reasonHint?.trim()?.takeIf { it.isNotEmpty() }
            else -> parseSwissStatus(rawStatus, null)
        }
    }

    // =========================================================================
    // 3. ADELBODEN–LENK (adelboden-lenk.ch/en/Service/Lifts-and-pistes SSR HTML)
    // =========================================================================

    private fun parseAdelbodenLenk(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSwissResult {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        val sectionSlices = sliceByStartPattern(html, ADELBODEN_ACCORDION_SECTION_REGEX)
        if (sectionSlices.isNotEmpty()) {
            for (sectionSlice in sectionSlices) {
                val headerMatch = ADELBODEN_ACCORDION_SECTION_REGEX.find(sectionSlice) ?: continue
                val category = headerMatch.groupValues[1].lowercase(Locale.ROOT)
                val kind = when (category) {
                    "lifts" -> OsmFeatureKind.AERIALWAY
                    "slopes" -> OsmFeatureKind.PISTE
                    else -> continue // Skip snowparks, sledgingTrails, hikingTours, restaurants, infrastructures, crossCountry
                }
                parseAdelbodenItems(sectionSlice, kind, providerName, fetchedAtEpochMs, deduplicated)
            }
        } else {
            // Fallback for simplified fragments without tab-accordion wrappers
            parseAdelbodenItems(html, null, providerName, fetchedAtEpochMs, deduplicated)
        }

        return ParsedSwissResult(facilities = deduplicated.values.toList())
    }

    private fun parseAdelbodenItems(
        sectionHtml: String,
        explicitKind: OsmFeatureKind?,
        providerName: String,
        fetchedAtEpochMs: Long,
        out: LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>
    ) {
        for (itemSlice in sliceByStartPattern(sectionHtml, ADELBODEN_ITEM_START_REGEX)) {
            val rawTitle = ADELBODEN_TITLE_REGEX.find(itemSlice)
                ?.groupValues?.getOrNull(1)
                ?.let(::plainText)
                .orEmpty()
            if (rawTitle.isEmpty()) continue

            val kind = explicitKind ?: inferAdelbodenItemKind(itemSlice) ?: continue

            val stateMatch = ADELBODEN_STATE_REGEX.find(itemSlice)
            val stateIconClass = stateMatch?.groupValues?.getOrNull(1)
                ?: ADELBODEN_STATE_ICON_ONLY_REGEX.find(itemSlice)?.groupValues?.getOrNull(1)
            val stateText = stateMatch?.groupValues?.getOrNull(2)?.let(::plainText)
            val (status, reason) = parseSwissStatus(stateText, stateIconClass)

            val iconNumber = ADELBODEN_TYPE_ICON_REGEX.find(itemSlice)
                ?.groupValues?.getOrNull(1)
                ?.toIntOrNull()

            val facility = if (kind == OsmFeatureKind.PISTE) {
                val noMatch = ADELBODEN_SLOPE_NO_REGEX.find(rawTitle)
                val ref = noMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                val cleanName = if (noMatch != null) {
                    rawTitle.substring(0, noMatch.range.first).trim().takeIf { it.isNotEmpty() } ?: rawTitle
                } else {
                    rawTitle
                }
                val difficulty = when (iconNumber) {
                    13 -> "easy"
                    14 -> "intermediate"
                    15 -> "advanced"
                    16 -> "freeride"
                    else -> null
                }
                LiveFacilityStatus(
                    name = cleanName,
                    ref = ref,
                    kind = OsmFeatureKind.PISTE,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    difficultyTag = difficulty
                )
            } else {
                LiveFacilityStatus(
                    name = rawTitle,
                    kind = OsmFeatureKind.AERIALWAY,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName
                )
            }

            mergeDeduplicatedFacility(out, facility)
        }
    }

    private fun inferAdelbodenItemKind(itemSlice: String): OsmFeatureKind? {
        val collapseKind = ADELBODEN_COLLAPSE_KIND_REGEX.find(itemSlice)
            ?.groupValues?.getOrNull(1)
            ?.lowercase(Locale.ROOT)
        return when (collapseKind) {
            "lifts" -> OsmFeatureKind.AERIALWAY
            "slopes" -> OsmFeatureKind.PISTE
            null -> {
                val iconNumber = ADELBODEN_TYPE_ICON_REGEX.find(itemSlice)?.groupValues?.getOrNull(1)?.toIntOrNull()
                when (iconNumber) {
                    in 13..16 -> OsmFeatureKind.PISTE
                    else -> OsmFeatureKind.AERIALWAY
                }
            }
            else -> null
        }
    }

    // =========================================================================
    // 4. FLUMSERBERG (flumserberg.ch/en/information/Open-facilities/Winter HTML)
    // =========================================================================

    private fun parseFlumserberg(
        html: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSwissResult {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        val collapseSlices = sliceByStartPattern(html, FLUMSERBERG_COLLAPSE_START_REGEX)
        if (collapseSlices.isNotEmpty()) {
            for (slice in collapseSlices) {
                val openingEnd = slice.indexOf('>')
                if (openingEnd < 0) continue
                val id = extractAttr(slice.substring(0, openingEnd + 1), ATTR_ID_REGEX)
                    ?.lowercase(Locale.ROOT)
                    .orEmpty()
                val kind = when (id) {
                    "facilities-lifts" -> OsmFeatureKind.AERIALWAY
                    "facilities-slopes" -> OsmFeatureKind.PISTE
                    else -> continue // Skip sled, winter-hiking, snowShoe-hiking, cross-country, snow-park, restaurant, bar, etc.
                }
                parseFlumserbergTables(slice, kind, providerName, fetchedAtEpochMs, deduplicated)
            }
        } else {
            // Fallback for simplified HTML fragments using Facilities / Slopes headings
            val headingSlices = sliceByStartPattern(html, FLUMSERBERG_HEADING_START_REGEX)
            for (slice in headingSlices) {
                val headingText = FLUMSERBERG_HEADING_START_REGEX.find(slice)
                    ?.groupValues?.getOrNull(1)
                    ?.let(::plainText)
                    ?.let(::normalizeText)
                    .orEmpty()
                val kind = when (headingText) {
                    "facilities", "lifts", "anlagen" -> OsmFeatureKind.AERIALWAY
                    "slopes", "pistes", "pisten" -> OsmFeatureKind.PISTE
                    else -> continue
                }
                parseFlumserbergTables(slice, kind, providerName, fetchedAtEpochMs, deduplicated)
            }
        }

        return ParsedSwissResult(facilities = deduplicated.values.toList())
    }

    private fun parseFlumserbergTables(
        sectionHtml: String,
        kind: OsmFeatureKind,
        providerName: String,
        fetchedAtEpochMs: Long,
        out: LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>
    ) {
        for (tableMatch in TABLE_REGEX.findAll(sectionHtml)) {
            val tableBody = tableMatch.groupValues[2]
            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody

            for (rowMatch in TR_REGEX.findAll(rowScope)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner)) continue
                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 3) continue
                // Skip legend rows that use colspan
                if (cells.any { it.groupValues[1].contains("colspan", ignoreCase = true) }) continue

                val ref: String?
                val typeCellHtml: String
                val name: String
                val statusCellHtml: String

                if (cells.size >= 4) {
                    ref = plainText(cells[0].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                    typeCellHtml = cells[1].groupValues[2]
                    name = plainText(cells[2].groupValues[2])
                    statusCellHtml = cells[3].groupValues[2]
                } else {
                    ref = null
                    typeCellHtml = cells[0].groupValues[2]
                    name = plainText(cells[1].groupValues[2])
                    statusCellHtml = cells[2].groupValues[2]
                }

                if (name.isEmpty()) continue

                val statusToken = FLUMSERBERG_STATUS_CLASS_REGEX.find(statusCellHtml)
                    ?.groupValues?.getOrNull(1)
                    ?.lowercase(Locale.ROOT)
                val statusText = plainText(statusCellHtml).takeIf { it.isNotEmpty() }
                val (status, reason) = when (statusToken) {
                    "success" -> OperationalStatus.OPEN to null
                    "error", "danger" -> OperationalStatus.CLOSED to null
                    "warning", "info" -> OperationalStatus.SCHEDULED to null
                    else -> parseSwissStatus(statusText, extractAllClasses(statusCellHtml))
                }

                val difficulty = if (kind == OsmFeatureKind.PISTE) {
                    val diffClass = FLUMSERBERG_DIFF_CLASS_REGEX.find(typeCellHtml)
                        ?.groupValues?.getOrNull(1)
                    val diffTitle = extractAttr(typeCellHtml, ATTR_TITLE_REGEX)
                        ?: extractAttr(typeCellHtml, ATTR_ARIA_LABEL_REGEX)
                    parseSwissDifficulty(diffTitle, diffClass)
                } else {
                    null
                }

                val facility = LiveFacilityStatus(
                    name = name,
                    ref = ref,
                    kind = kind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    difficultyTag = difficulty
                )
                mergeDeduplicatedFacility(out, facility)
            }
        }
    }

    // =========================================================================
    // SHARED STATUS, DIFFICULTY, DEDUP & HTML/JSON HELPERS
    // =========================================================================

    internal fun parseSwissStatus(
        rawText: String?,
        fallbackClassHint: String? = null
    ): Pair<OperationalStatus, String?> {
        val trimmed = rawText?.trim().orEmpty()
        val norm = normalizeText(trimmed)

        if (norm.isNotEmpty()) {
            // 1. Wind / storm hold
            if (norm.contains("wind") ||
                norm.contains("sturm") ||
                norm.contains("storm") ||
                norm.contains("orkan")
            ) {
                if (!norm.contains("open") && !norm.contains("geoffnet")) {
                    return OperationalStatus.WIND_HOLD to trimmed
                }
            }

            // 2. Scheduled / in preparation / standby
            if (norm.contains("in preparation") ||
                norm.contains("preparation") ||
                norm.contains("vorbereitung") ||
                norm.contains("scheduled") ||
                norm.contains("standby") ||
                norm.contains("geplant") ||
                norm.contains("soon")
            ) {
                return OperationalStatus.SCHEDULED to trimmed
            }

            // 3. Explicit closed / out-of-service (MUST precede "open" checks)
            if (norm.contains("closed") ||
                norm.contains("out of service") ||
                norm.contains("geschlossen") ||
                norm.contains("gesperrt") ||
                norm.contains("ausser betrieb") ||
                norm.contains("nicht in betrieb") ||
                norm.contains("rest day") ||
                norm.contains("company vacations") ||
                norm.contains("revision") ||
                norm.contains("avalanche") ||
                norm.contains("lawin")
            ) {
                val hasReason = norm.contains("avalanche") ||
                    norm.contains("lawin") ||
                    norm.contains("out of service") ||
                    norm.contains("rest day") ||
                    norm.contains("company vacations") ||
                    norm.contains("revision")
                return OperationalStatus.CLOSED to trimmed.takeIf { hasReason }
            }

            // 4. Open / operating
            if (norm == "open" ||
                norm.startsWith("open ") ||
                norm.contains("geoffnet") ||
                norm.contains("in betrieb") ||
                norm == "offen"
            ) {
                return OperationalStatus.OPEN to null
            }
        }

        val hint = fallbackClassHint?.lowercase(Locale.ROOT).orEmpty()
        if (hint.isNotEmpty()) {
            val fromHint = when {
                hint.contains("is-closed") ||
                    hint.contains("bg-danger") ||
                    hint.contains("status--error") ||
                    hint.contains("status--danger") ||
                    hint.contains("icon-close") -> OperationalStatus.CLOSED
                hint.contains("bg-warning") ||
                    hint.contains("status--warning") ||
                    hint.contains("status--info") ||
                    hint.contains("is-warning") ||
                    hint.contains("is-preparation") -> OperationalStatus.SCHEDULED
                hint.contains("bg-success") ||
                    hint.contains("status--success") ||
                    hint.contains("icon-check") ||
                    hint.contains("facilities-collapse-item__dot") -> OperationalStatus.OPEN
                else -> OperationalStatus.UNKNOWN
            }
            if (fromHint != OperationalStatus.UNKNOWN) {
                return fromHint to null
            }
        }

        return OperationalStatus.UNKNOWN to null
    }

    internal fun parseSwissDifficulty(rawText: String?, classHint: String? = null): String? {
        val norm = normalizeText(rawText.orEmpty())
        if (norm.isNotEmpty()) {
            when {
                norm.contains("freeride") ||
                    norm.contains("ski route") ||
                    norm.contains("skiroute") ||
                    norm.contains("yellow") ||
                    norm.contains("gelb") -> return "freeride"
                norm.contains("difficult") && !norm.contains("medium") -> return "advanced"
                norm.contains("black") ||
                    norm.contains("schwarz") ||
                    norm.contains("schwer") ||
                    norm.contains("advanced") ||
                    norm.contains("hard") -> return "advanced"
                norm.contains("medium") ||
                    norm.contains("intermediate") ||
                    norm.contains("red") ||
                    norm.contains("mittel") ||
                    norm == "rot" -> return "intermediate"
                norm.contains("easy") ||
                    norm.contains("blue") ||
                    norm.contains("leicht") ||
                    norm.contains("blau") -> return "easy"
            }
        }

        val hint = classHint?.lowercase(Locale.ROOT).orEmpty()
        return when {
            hint.contains("yellow") || hint.contains("text-warning") -> "freeride"
            hint.contains("black") || hint.contains("text-dark") || hint.contains("text-black") -> "advanced"
            hint.contains("red") || hint.contains("text-danger") -> "intermediate"
            hint.contains("blue") || hint.contains("text-primary") || hint.contains("text-info") -> "easy"
            else -> null
        }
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

        // Upgrade if existing status is UNKNOWN or candidate has richer metadata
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
            reasonMessage = existing.reasonMessage ?: candidate.reasonMessage
        )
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

    private fun extractAllClasses(fragment: String): String =
        ATTR_CLASS_REGEX.findAll(fragment)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    private fun extractAttr(fragment: String, regex: Regex): String? =
        regex.find(fragment)?.groupValues?.getOrNull(1)
            ?.let(GermanHtmlResortStatusParser::decodeGermanHtmlEntities)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun plainText(html: String): String {
        val stripped = TAG_REGEX.replace(html, " ")
        val decoded = GermanHtmlResortStatusParser.decodeGermanHtmlEntities(stripped)
        return WHITESPACE_REGEX.replace(decoded, " ").trim()
    }

    private fun normalizeText(raw: String): String {
        val lowered = raw.trim()
            .replace("ß", "ss")
            .replace("ẞ", "ss")
            .lowercase(Locale.ROOT)
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return WHITESPACE_REGEX.replace(ascii, " ").trim()
    }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()

    private fun JsonObject.intField(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun extractLocalizedJsonText(element: kotlinx.serialization.json.JsonElement?): String? {
        if (element == null) return null
        if (element is JsonPrimitive) {
            return element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }
        if (element is JsonObject) {
            val preferred = listOf("en", "de", "fr", "it")
            for (lang in preferred) {
                val value = element.stringField(lang)
                if (!value.isNullOrEmpty()) return value
            }
            for (v in element.values) {
                val text = (v as? JsonPrimitive)?.contentOrNull?.trim()
                if (!text.isNullOrEmpty()) return text
            }
        }
        return null
    }
}
