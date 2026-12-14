package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

private fun odhDssRegionUrl(regionId: String): String =
    "https://tourism.api.opendatahub.com/v1/ODHActivityPoi" +
        "?pagenumber=1&pagesize=300&source=dss&active=true" +
        "&rawfilter=eq(Mapping.dss.regionId,%22$regionId%22)" +
        "&fields=Id,Detail.en.Title,IsOpen,Difficulty,DistanceLength," +
        "AltitudeLowestPoint,AltitudeHighestPoint,TagIds,Mapping.dss.regionId"

private fun odhLtsMunicipalityUrls(municipality: String): List<String> = listOf(
    "https://tourism.api.opendatahub.com/v1/ODHActivityPoi" +
        "?pagenumber=1&pagesize=200&source=lts&tagfilter=lifts&active=true" +
        "&rawfilter=eq(LocationInfo.MunicipalityInfo.Name.de,%22$municipality%22)",
    "https://tourism.api.opendatahub.com/v1/ODHActivityPoi" +
        "?pagenumber=1&pagesize=200&source=lts&tagfilter=slopes&active=true" +
        "&rawfilter=eq(LocationInfo.MunicipalityInfo.Name.de,%22$municipality%22)"
)

/**
 * Non-Intermaps Italian ski resorts served via pure-Kotlin native JSON/HTML status parsers:
 * - 9 Open Data Hub Dolomiti Superski CC0 JSON regions (`source=dss`)
 * - 2 Open Data Hub South Tyrol LTS CC0 JSON municipalities (`source=lts`)
 * - 8 Tier-1 Native HTML / JSON-wrapping-HTML resort feeds
 *
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class ItalianNativeResortKey(
    val slug: String,
    val canonicalName: String,
    val providerName: String,
    val feedFormat: FeedFormat,
    val fetchUrls: List<String>
) {
    // --- 9 Open Data Hub Dolomiti Superski CC0 JSON regions ---
    VAL_GARDENA(
        slug = "val_gardena",
        canonicalName = "Val Gardena – Alpe di Siusi",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("4"))
    ),
    ALTA_BADIA(
        slug = "alta_badia",
        canonicalName = "Alta Badia",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("3"))
    ),
    CORTINA(
        slug = "cortina",
        canonicalName = "Cortina d'Ampezzo",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("1"))
    ),
    ARABBA_MARMOLADA(
        slug = "arabba_marmolada",
        canonicalName = "Arabba – Marmolada",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("6"))
    ),
    VAL_DI_FASSA(
        slug = "val_di_fassa",
        canonicalName = "Val di Fassa – Carezza",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("5"))
    ),
    VAL_DI_FIEMME(
        slug = "val_di_fiemme",
        canonicalName = "Val di Fiemme – Obereggen",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("8"))
    ),
    CIVETTA(
        slug = "civetta",
        canonicalName = "Ski Civetta",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("12"))
    ),
    SAN_MARTINO(
        slug = "san_martino",
        canonicalName = "San Martino di Castrozza – Rolle",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("9"))
    ),
    RIO_PUSTERIA_PLOSE(
        slug = "rio_pusteria_plose",
        canonicalName = "Rio Pusteria – Gitschberg Jochtal / Plose",
        providerName = "Open Data Hub / Dolomiti Superski",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = listOf(odhDssRegionUrl("10"))
    ),

    // --- 2 Open Data Hub South Tyrol LTS CC0 JSON municipalities ---
    SCHNALSTAL(
        slug = "schnalstal",
        canonicalName = "Schnalstal Glacier – Val Senales",
        providerName = "Open Data Hub South Tyrol",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = odhLtsMunicipalityUrls("Schnals")
    ),
    SKIWORLD_AHRNTAL(
        slug = "skiworld_ahrntal",
        canonicalName = "Skiworld Ahrntal (Speikboden / Klausberg)",
        providerName = "Open Data Hub South Tyrol",
        feedFormat = FeedFormat.ODH_JSON,
        fetchUrls = odhLtsMunicipalityUrls("Ahrntal")
    ),

    // --- 8 Tier-1 Native Italian feeds ---
    MADONNA_DI_CAMPIGLIO(
        slug = "madonna_di_campiglio",
        canonicalName = "Madonna di Campiglio – Pinzolo – Folgarida",
        providerName = "Skiarea Campiglio Dolomiti di Brenta (ski.it)",
        feedFormat = FeedFormat.SKI_IT_HTML,
        fetchUrls = listOf(
            "https://www.ski.it/en/info-live/lift-status",
            "https://www.ski.it/en/info-live/slopes"
        )
    ),
    PONTEDILEGNO_TONALE(
        slug = "pontedilegno_tonale",
        canonicalName = "Ponte di Legno – Tonale – Presena",
        providerName = "Pontedilegno-Tonale (pontedilegnotonale.com)",
        feedFormat = FeedFormat.TONALE_HTML,
        fetchUrls = listOf(
            "https://www.pontedilegnotonale.com/en/ski-area/lifts/",
            "https://www.pontedilegnotonale.com/en/ski-area/runs/"
        )
    ),
    PAGANELLA(
        slug = "paganella",
        canonicalName = "Paganella Ski",
        providerName = "Paganella Ski (paganella.net)",
        feedFormat = FeedFormat.PAGANELLA_HTML,
        fetchUrls = listOf(
            "https://www.paganella.net/en/live/lifts-opening-times",
            "https://www.paganella.net/en/live/ski-slopes"
        )
    ),
    LIVIGNO(
        slug = "livigno",
        canonicalName = "Livigno",
        providerName = "Skipass Livigno (skipasslivigno.com)",
        feedFormat = FeedFormat.LIVIGNO_HTML,
        fetchUrls = listOf(
            "https://www.skipasslivigno.com/en/lifts-and-slopes/"
        )
    ),
    BORMIO(
        slug = "bormio",
        canonicalName = "Bormio Ski",
        providerName = "Bormio Ski (bormioski.eu)",
        feedFormat = FeedFormat.BORMIO_HTML,
        fetchUrls = listOf(
            "https://www.bormioski.eu/en/info-lifts-and-slopes/"
        )
    ),
    CERVINIA(
        slug = "cervinia",
        canonicalName = "Breuil-Cervinia – Valtournenche",
        providerName = "Matterhorn Ski Paradise (matterhornparadise.ch)",
        feedFormat = FeedFormat.CERVINIA_MATTERHORN_TAB,
        fetchUrls = listOf(
            "https://www.matterhornparadise.ch/en/facility-tab?tab=3000414&date="
        )
    ),
    LA_THUILE(
        slug = "la_thuile",
        canonicalName = "La Thuile – Espace San Bernardo",
        providerName = "La Thuile (lathuile.it)",
        feedFormat = FeedFormat.LA_THUILE_SECTOR_JSONS,
        fetchUrls = listOf(
            "https://www.lathuile.it/get-impianti?locale=en&sector=1&page=1&seasons=WINTER",
            "https://www.lathuile.it/get-impianti?locale=en&sector=2&page=1&seasons=WINTER",
            "https://www.lathuile.it/get-impianti?locale=en&sector=3&page=1&seasons=WINTER",
            "https://www.lathuile.it/get-impianti?locale=en&sector=4&page=1&seasons=WINTER"
        )
    ),
    PILA(
        slug = "pila",
        canonicalName = "Pila",
        providerName = "Pila (pila.it)",
        feedFormat = FeedFormat.PILA_HTML,
        fetchUrls = listOf(
            "https://pila.it/en/real-time/slopes-and-lifts-opening/"
        )
    );

    enum class FeedFormat {
        ODH_JSON,
        SKI_IT_HTML,
        TONALE_HTML,
        PAGANELLA_HTML,
        LIVIGNO_HTML,
        BORMIO_HTML,
        CERVINIA_MATTERHORN_TAB,
        LA_THUILE_SECTOR_JSONS,
        PILA_HTML
    }
}

/**
 * Pure-Kotlin resilient parsers for non-Intermaps Italian ski resorts:
 * - Open Data Hub Dolomiti Superski (`source=dss`) & South Tyrol LTS (`source=lts`) CC0 JSON
 * - Madonna di Campiglio – Pinzolo – Folgarida (`ski.it` SSR HTML)
 * - Ponte di Legno – Tonale – Presena (`pontedilegnotonale.com` SSR HTML)
 * - Paganella Ski (`paganella.net` SSR HTML)
 * - Livigno (`skipasslivigno.com` SSR HTML)
 * - Bormio Ski (`bormioski.eu` SSR HTML)
 * - Breuil-Cervinia – Valtournenche (`matterhornparadise.ch` sector tab JSON/HTML via [SwissNativeResortStatusParser])
 * - La Thuile – Espace San Bernardo (`lathuile.it/get-impianti` sector JSON wrapping HTML)
 * - Pila (`pila.it` SSR HTML)
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for length and elevation).
 * Never throws on malformed payloads and never fabricates open/closed states; returns
 * `Result.failure(...)` when zero facilities are parsed.
 */
object ItalianNativeResortStatusParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // Generic HTML & text helpers
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val TABLE_REGEX = Regex("""<table\b([^>]*)>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val THEAD_REGEX = Regex("""<thead\b[^>]*>([\s\S]*?)</thead>""", RegexOption.IGNORE_CASE)
    private val TBODY_REGEX = Regex("""<tbody\b[^>]*>([\s\S]*?)</tbody>""", RegexOption.IGNORE_CASE)
    private val TR_REGEX = Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val TH_REGEX = Regex("""<th\b[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)
    private val ATTR_CLASS_REGEX = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TITLE_REGEX = Regex("""\btitle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ALT_REGEX = Regex("""\balt\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_SRC_REGEX = Regex("""\bsrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_DATA_STATE_REGEX = Regex("""\bdata-state\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_DATA_LABEL_REGEX = Regex("""\bdata-label\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_FILL_REGEX = Regex("""\bfill\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_STYLE_COLOR_REGEX = Regex("""\bcolor\s*:\s*([^;"']+)""", RegexOption.IGNORE_CASE)

    private val DISTANCE_KM_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*km\b""", RegexOption.IGNORE_CASE)
    private val DISTANCE_M_REGEX = Regex("""(\d+(?:[.,]\d+)?)\s*(?:mt?\.?|meters?)\b""", RegexOption.IGNORE_CASE)
    private val ALTITUDE_PAIR_REGEX = Regex("""(\d{3,4})\s*[-–—/]\s*(\d{3,4})""")
    private val SINGLE_INT_REGEX = Regex("""(\d{3,4})""")
    private val LEADING_REF_DASH_REGEX = Regex("""^([A-Za-z]?\d{1,3}[A-Za-z]?)\s*[-–—]\s*(.+)$""")
    private val LEADING_REF_SPACE_REGEX = Regex("""^([A-Za-z]?\d{1,3}[A-Za-z]?)\s+(.+)$""")

    // Livigno patterns
    private val LIVIGNO_ITEM_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bone-col-title-text-resorts-table__resort\b(?!-)[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val LIVIGNO_NUMBER_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bone-col-title-text-resorts-table__resort-number\b[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val LIVIGNO_NAME_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bone-col-title-text-resorts-table__resort-name\b[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val LIVIGNO_STATE_CLASS_REGEX = Regex(
        """\bone-col-title-text-resorts-table__resort-state--(opened|open|closed|close)\b""",
        RegexOption.IGNORE_CASE
    )
    private val LIVIGNO_NUMBER_CLEAN_REGEX = Regex("""^N\.?\s*""", RegexOption.IGNORE_CASE)

    // La Thuile patterns
    private val LATHUILE_STATUS_CLASS_REGEX = Regex(
        """\bslope-status\s+(OPEN|CLOSE|CLOSED|HOLD|SCHEDULED)\b""",
        RegexOption.IGNORE_CASE
    )

    // Pila patterns
    private val PILA_DIFF_CLASS_REGEX = Regex(
        """\bcdh-slope-difficult-(blue|red|black|yellow|green)\b""",
        RegexOption.IGNORE_CASE
    )
    private val PILA_STATUS_CLASS_REGEX = Regex(
        """\bsvg--(checkmark|close)--circle\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses one or more fetched payloads for a non-Intermaps Italian ski resort into a
     * normalized [ResortLiveStatusSnapshot].
     *
     * Returns `Result.failure(...)` if payloads are empty, malformed, or yield 0 facilities.
     */
    fun parseResort(
        key: ItalianNativeResortKey,
        payloads: List<String>,
        fetchedAtEpochMs: Long = System.currentTimeMillis(),
        sourceName: String = key.providerName
    ): Result<ResortLiveStatusSnapshot> {
        val nonBlankPayloads = payloads.filter { it.isNotBlank() }
        if (nonBlankPayloads.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("Empty payload list for ${key.canonicalName}")
            )
        }

        if (key.feedFormat == ItalianNativeResortKey.FeedFormat.CERVINIA_MATTERHORN_TAB) {
            return SwissNativeResortStatusParser.parseResort(
                key = SwissNativeResortKey.ZERMATT,
                payloads = nonBlankPayloads,
                sourceName = sourceName,
                fetchedAtEpochMs = fetchedAtEpochMs
            ).map { snapshot ->
                snapshot.copy(
                    resortName = key.canonicalName,
                    providerName = sourceName,
                    isLiveOperatorFeed = true
                )
            }
        }

        val facilities = runCatching {
            when (key.feedFormat) {
                ItalianNativeResortKey.FeedFormat.ODH_JSON ->
                    parseOdhJson(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.SKI_IT_HTML ->
                    parseSkiItHtml(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.TONALE_HTML ->
                    parseTonaleHtml(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.PAGANELLA_HTML ->
                    parsePaganellaHtml(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.LIVIGNO_HTML ->
                    parseLivignoHtml(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.BORMIO_HTML ->
                    parseBormioHtml(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.LA_THUILE_SECTOR_JSONS ->
                    parseLaThuileSectorJsons(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.PILA_HTML ->
                    parsePilaHtml(nonBlankPayloads, sourceName, fetchedAtEpochMs)
                ItalianNativeResortKey.FeedFormat.CERVINIA_MATTERHORN_TAB -> emptyList()
            }
        }.getOrElse { return Result.failure(it) }

        if (facilities.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No recognizable lifts or pistes found for ${key.canonicalName}")
            )
        }

        val snapshot = LiftieAndResortStatusParser.buildSnapshot(
            resortName = key.canonicalName,
            fetchedAtEpochMs = fetchedAtEpochMs,
            providerName = sourceName,
            isLiveOperatorFeed = true,
            facilities = facilities
        )
        return Result.success(snapshot)
    }

    // =========================================================================
    // 1. OPEN DATA HUB (Dolomiti Superski `source=dss` & South Tyrol `source=lts`)
    // =========================================================================

    private fun parseOdhJson(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (rawPayload in payloads) {
            val root = runCatching { lenientJson.parseToJsonElement(rawPayload.trim()).jsonObject }
                .getOrNull()
                ?: continue
            val items = root["Items"] as? JsonArray ?: continue

            for (element in items) {
                val item = element as? JsonObject ?: continue
                val name = extractOdhTitle(item) ?: continue

                val tags = extractOdhTags(item)
                val idLower = item.stringField("Id")?.lowercase(Locale.ROOT).orEmpty()
                val kind = classifyOdhKind(tags, idLower) ?: continue

                val isOpen = extractOdhIsOpen(item)
                val status = when (isOpen) {
                    true -> OperationalStatus.OPEN
                    false -> OperationalStatus.CLOSED
                    null -> OperationalStatus.UNKNOWN
                }

                val difficulty = if (kind == OsmFeatureKind.PISTE) {
                    parseOdhDifficulty(item.stringField("Difficulty"), tags)
                } else {
                    null
                }

                val lengthMeters = item.doubleField("DistanceLength")
                    ?.takeIf { it > 0.0 }
                    ?.roundToInt()
                val baseElevationMeters = item.doubleField("AltitudeLowestPoint")
                    ?.takeIf { it > 0.0 }
                    ?.roundToInt()
                val topElevationMeters = item.doubleField("AltitudeHighestPoint")
                    ?.takeIf { it > 0.0 }
                    ?.roundToInt()

                val facility = LiveFacilityStatus(
                    name = name,
                    kind = kind,
                    status = status,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    difficultyTag = difficulty,
                    lengthMeters = lengthMeters,
                    topElevationMeters = topElevationMeters,
                    baseElevationMeters = baseElevationMeters
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        return deduplicated.values.toList()
    }

    private fun extractOdhTitle(item: JsonObject): String? {
        // 1. Flat field-projection keys (ODH DSS with `fields=...,Detail.en.Title,...`)
        for (flatKey in listOf("Detail.en.Title", "Detail.it.Title", "Detail.de.Title")) {
            val flat = item.stringField(flatKey)?.takeIf { it.isNotEmpty() }
            if (flat != null) return flat
        }

        // 2. Nested `Detail.{en|it|de}.Title` (ODH LTS full objects)
        val detail = item["Detail"] as? JsonObject
        if (detail != null) {
            for (lang in listOf("en", "it", "de")) {
                val title = (detail[lang] as? JsonObject)?.stringField("Title")
                    ?.takeIf { it.isNotEmpty() }
                if (title != null) return title
            }
            for (value in detail.values) {
                val title = (value as? JsonObject)?.stringField("Title")
                    ?.takeIf { it.isNotEmpty() }
                if (title != null) return title
            }
        }

        return item.stringField("Shortname")?.takeIf { it.isNotEmpty() }
    }

    private fun extractOdhTags(item: JsonObject): Set<String> {
        val result = LinkedHashSet<String>()
        for (arrayKey in listOf("TagIds", "SmgTags")) {
            val arr = item[arrayKey] as? JsonArray ?: continue
            for (elem in arr) {
                val token = (elem as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase(Locale.ROOT)
                if (!token.isNullOrEmpty()) {
                    result.add(token)
                }
            }
        }
        return result
    }

    private fun classifyOdhKind(tags: Set<String>, idLower: String): OsmFeatureKind? {
        val isSlope = tags.any {
            it == "slopes" ||
                it == "slope" ||
                it == "pisten" ||
                it == "other slopes" ||
                it == "ski slopes"
        } || idLower.contains(":slope:")

        val isLift = tags.any {
            it == "lifts" ||
                it == "lift" ||
                it == "aufstiegsanlagen" ||
                it == "other lifts" ||
                it.contains("chairlift") ||
                it.contains("gondola") ||
                it.contains("cablecar") ||
                it.contains("cable car") ||
                it.contains("draglift") ||
                it.contains("skilift") ||
                it.contains("t-bar") ||
                it.contains("magic carpet")
        } || idLower.contains(":lift:")

        return when {
            isSlope && !isLift -> OsmFeatureKind.PISTE
            isLift && !isSlope -> OsmFeatureKind.AERIALWAY
            idLower.contains(":slope:") -> OsmFeatureKind.PISTE
            idLower.contains(":lift:") -> OsmFeatureKind.AERIALWAY
            else -> null
        }
    }

    private fun extractOdhIsOpen(item: JsonObject): Boolean? {
        item.booleanField("IsOpen")?.let { return it }
        val additionalProps = item["AdditionalProperties"] as? JsonObject
        val ltsProps = additionalProps?.get("ActivityLtsDataProperties") as? JsonObject
        return ltsProps?.booleanField("IsOpen")
    }

    private fun parseOdhDifficulty(rawDifficulty: String?, tags: Set<String>): String? {
        when (rawDifficulty?.trim()?.lowercase(Locale.ROOT)) {
            "1", "2", "easy", "blue", "blau", "blu", "azzurra" -> return "easy"
            "3", "4", "medium", "intermediate", "red", "rot", "rossa" -> return "intermediate"
            "5", "6", "difficult", "advanced", "black", "schwarz", "nera" -> return "advanced"
            "freeride", "yellow", "gelb", "gialla" -> return "freeride"
        }

        return when {
            tags.any { it == "blau" || it == "blue" || it == "easy" || it == "leicht" } -> "easy"
            tags.any { it == "rot" || it == "red" || it == "medium" || it == "mittel" } -> "intermediate"
            tags.any { it == "schwarz" || it == "black" || it == "difficult" || it == "schwer" } -> "advanced"
            tags.any { it == "freeride" || it == "skiroute" || it == "ski route" } -> "freeride"
            else -> null
        }
    }

    // =========================================================================
    // 2. MADONNA DI CAMPIGLIO – PINZOLO – FOLGARIDA (`ski.it` SSR HTML)
    // =========================================================================

    private fun parseSkiItHtml(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (html in payloads) {
            for (rowMatch in TR_REGEX.findAll(html)) {
                val rowInner = rowMatch.groupValues[2]
                if (!rowInner.contains("td-state", ignoreCase = true) &&
                    !rowInner.contains("data-state", ignoreCase = true)
                ) {
                    continue
                }

                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 4) continue

                val stateCellIdx = cells.indexOfFirst { cell ->
                    cell.groupValues[1].contains("td-state", ignoreCase = true) ||
                        cell.groupValues[1].contains("data-state", ignoreCase = true)
                }
                if (stateCellIdx < 2) continue

                val stateAttrs = cells[stateCellIdx].groupValues[1]
                val stateInner = cells[stateCellIdx].groupValues[2]
                val dataState = extractAttr(stateAttrs, ATTR_DATA_STATE_REGEX)
                val (status, reason) = when (dataState) {
                    "1" -> OperationalStatus.OPEN to null
                    "0" -> OperationalStatus.CLOSED to null
                    else -> parseItalianStatus(plainText(stateInner), stateInner)
                }

                val ref = plainText(cells[0].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                val typeCellHtml = cells[1].groupValues[2]
                val typeText = plainText(typeCellHtml)
                val typeImgAlt = extractAttr(typeCellHtml, ATTR_ALT_REGEX)
                val typeImgSrc = extractAttr(typeCellHtml, ATTR_SRC_REGEX)
                val name = plainText(cells[2].groupValues[2])
                if (name.isEmpty()) continue

                val combinedTypeHint = listOfNotNull(typeText, typeImgAlt, typeImgSrc).joinToString(" ")
                val difficulty = parseItalianDifficulty(typeText, combinedTypeHint)
                val isSlope = difficulty != null ||
                    combinedTypeHint.contains("pista", ignoreCase = true) ||
                    combinedTypeHint.contains("ski run", ignoreCase = true) ||
                    combinedTypeHint.contains("slope", ignoreCase = true)

                val kind = if (isSlope) OsmFeatureKind.PISTE else OsmFeatureKind.AERIALWAY

                var lengthMeters: Int? = null
                if (kind == OsmFeatureKind.PISTE && stateCellIdx + 1 < cells.size) {
                    lengthMeters = parseDistanceMeters(plainText(cells[stateCellIdx + 1].groupValues[2]))
                }

                val facility = LiveFacilityStatus(
                    name = name,
                    ref = ref,
                    kind = kind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    difficultyTag = if (kind == OsmFeatureKind.PISTE) difficulty else null,
                    lengthMeters = lengthMeters
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        return deduplicated.values.toList()
    }

    // =========================================================================
    // 3. PONTE DI LEGNO – TONALE – PRESENA (`pontedilegnotonale.com` SSR HTML)
    // =========================================================================

    private fun parseTonaleHtml(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (html in payloads) {
            for (rowMatch in TR_REGEX.findAll(html)) {
                val rowAttrs = rowMatch.groupValues[1]
                val rowInner = rowMatch.groupValues[2]
                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.isEmpty()) continue

                val byLabel = LinkedHashMap<String, String>()
                for (cell in cells) {
                    val label = extractAttr(cell.groupValues[1], ATTR_DATA_LABEL_REGEX)
                        ?.let(::normalizeText)
                        ?: continue
                    byLabel[label] = cell.groupValues[2]
                }

                val statusHtml = byLabel["status"] ?: byLabel["stato"] ?: continue
                val name = byLabel["name"]?.let(::plainText)?.takeIf { it.isNotEmpty() }
                    ?: byLabel["nome"]?.let(::plainText)?.takeIf { it.isNotEmpty() }
                    ?: continue

                val typeHtml = byLabel["type"] ?: byLabel["tipo"] ?: ""
                val isSlope = typeHtml.contains("--difficulty", ignoreCase = true) ||
                    byLabel.containsKey("vertical drop") ||
                    byLabel.containsKey("dislivello") ||
                    (!byLabel.containsKey("bottom station") &&
                        !byLabel.containsKey("top station") &&
                        !byLabel.containsKey("duration") &&
                        parseTonaleDifficulty(typeHtml) != null)
                val kind = if (isSlope) OsmFeatureKind.PISTE else OsmFeatureKind.AERIALWAY

                val rowClass = extractAttr(rowAttrs, ATTR_CLASS_REGEX)?.lowercase(Locale.ROOT).orEmpty()
                val (status, reason) = when {
                    rowClass.contains("is-open") ||
                        statusHtml.contains("#48BB78", ignoreCase = true) ->
                        OperationalStatus.OPEN to null
                    rowClass.contains("is-closed") ->
                        OperationalStatus.CLOSED to null
                    else -> {
                        val statusText = plainText(statusHtml)
                        if (statusText.isNotEmpty()) {
                            parseItalianStatus(statusText, statusHtml)
                        } else if (statusHtml.contains("<svg", ignoreCase = true)) {
                            // Non-green SVG cross icon on pontedilegnotonale.com represents Closed
                            OperationalStatus.CLOSED to null
                        } else {
                            OperationalStatus.UNKNOWN to null
                        }
                    }
                }

                val difficulty = if (kind == OsmFeatureKind.PISTE) {
                    parseTonaleDifficulty(typeHtml)
                } else {
                    null
                }
                val lengthMeters = byLabel["length"]?.let(::plainText)?.let(::parseDistanceMeters)
                val baseElevationMeters = byLabel["bottom station"]?.let(::plainText)?.let(::parseSingleAltitudeMeters)
                val topElevationMeters = byLabel["top station"]?.let(::plainText)?.let(::parseSingleAltitudeMeters)

                val facility = LiveFacilityStatus(
                    name = name,
                    kind = kind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    difficultyTag = difficulty,
                    lengthMeters = lengthMeters,
                    topElevationMeters = topElevationMeters,
                    baseElevationMeters = baseElevationMeters
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        return deduplicated.values.toList()
    }

    private fun parseTonaleDifficulty(typeHtml: String): String? {
        val text = plainText(typeHtml)
        parseItalianDifficulty(text, typeHtml)?.let { return it }

        val fillColor = extractAttr(typeHtml, ATTR_FILL_REGEX)?.lowercase(Locale.ROOT)
        return when (fillColor) {
            "#007bff", "#0066cc", "#0055a4", "#2b6cb0", "#3182ce", "#009ee0", "#1d70b8" -> "easy"
            "#e53e3e", "#e22a25", "#d9272e", "#dc3545", "#c53030", "#ff0000" -> "intermediate"
            "#0b2341", "#000000", "#111111", "#1a202c", "#222222" -> "advanced"
            else -> null
        }
    }

    // =========================================================================
    // 4. PAGANELLA SKI (`paganella.net` SSR HTML)
    // =========================================================================

    private fun parsePaganellaHtml(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (html in payloads) {
            // Strip nested inner tables (e.g. connected slopes list inside lift rows) before scanning outer rows
            val cleanedHtml = stripNestedTablesInsideCells(html)

            for (rowMatch in TR_REGEX.findAll(cleanedHtml)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner)) continue
                if (!rowInner.contains("icon-open.svg", ignoreCase = true) &&
                    !rowInner.contains("icon-closed.svg", ignoreCase = true)
                ) {
                    continue
                }

                val cells = TD_REGEX.findAll(rowInner).toList()
                val statusIdx = cells.indexOfFirst { cell ->
                    val inner = cell.groupValues[2]
                    inner.contains("icon-open.svg", ignoreCase = true) ||
                        inner.contains("icon-closed.svg", ignoreCase = true)
                }
                if (statusIdx < 1) continue

                val name = plainText(cells[statusIdx - 1].groupValues[2])
                if (name.isEmpty()) continue
                val ref = if (statusIdx >= 2) {
                    plainText(cells[statusIdx - 2].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                } else {
                    null
                }

                val statusHtml = cells[statusIdx].groupValues[2]
                val status = when {
                    statusHtml.contains("icon-open.svg", ignoreCase = true) -> OperationalStatus.OPEN
                    statusHtml.contains("icon-closed.svg", ignoreCase = true) -> OperationalStatus.CLOSED
                    else -> parseItalianStatus(plainText(statusHtml), statusHtml).first
                }

                val nextCellHtml = cells.getOrNull(statusIdx + 1)?.groupValues?.getOrNull(2).orEmpty()
                val nextCellImgSrc = extractAttr(nextCellHtml, ATTR_SRC_REGEX).orEmpty()
                val nextCellImgTitle = extractAttr(nextCellHtml, ATTR_TITLE_REGEX)
                    ?: extractAttr(nextCellHtml, ATTR_ALT_REGEX)
                val slopeDifficulty = parseItalianDifficulty(
                    rawText = nextCellImgTitle ?: plainText(nextCellHtml),
                    classHint = nextCellImgSrc
                )

                val isSlope = slopeDifficulty != null ||
                    nextCellImgSrc.contains("icon-azzurra", ignoreCase = true) ||
                    nextCellImgSrc.contains("icon-rossa", ignoreCase = true) ||
                    nextCellImgSrc.contains("icon-nera", ignoreCase = true)
                val kind = if (isSlope) OsmFeatureKind.PISTE else OsmFeatureKind.AERIALWAY

                var lengthMeters: Int? = null
                var baseElevationMeters: Int? = null
                var topElevationMeters: Int? = null

                for (i in (statusIdx + 1) until cells.size) {
                    val cellText = plainText(cells[i].groupValues[2])
                    if (cellText.isEmpty()) continue
                    if (baseElevationMeters == null && topElevationMeters == null) {
                        val pair = parseAltitudePairMeters(cellText)
                        if (pair != null) {
                            baseElevationMeters = pair.first
                            topElevationMeters = pair.second
                            continue
                        }
                    }
                    if (lengthMeters == null &&
                        (cellText.contains("km", ignoreCase = true) ||
                            (kind == OsmFeatureKind.PISTE && i == statusIdx + 2))
                    ) {
                        lengthMeters = parseDistanceMeters(cellText)
                    }
                }

                val facility = LiveFacilityStatus(
                    name = name,
                    ref = ref,
                    kind = kind,
                    status = status,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    difficultyTag = if (kind == OsmFeatureKind.PISTE) slopeDifficulty else null,
                    lengthMeters = lengthMeters,
                    topElevationMeters = topElevationMeters,
                    baseElevationMeters = baseElevationMeters
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        return deduplicated.values.toList()
    }

    /**
     * Removes nested `<table>...</table>` blocks inside `<td>...</td>` cells (used by paganella.net
     * for connected slope sub-tables) while preserving outer table rows cleanly.
     */
    private fun stripNestedTablesInsideCells(html: String): String {
        val sb = StringBuilder(html.length)
        var i = 0
        var depth = 0
        val lower = html.lowercase(Locale.ROOT)
        while (i < html.length) {
            if (lower.startsWith("<table", i) && (i + 6 == html.length || !html[i + 6].isLetterOrDigit())) {
                depth++
                if (depth == 1) {
                    sb.append(html, i, i + 6)
                }
                i += 6
            } else if (lower.startsWith("</table>", i)) {
                if (depth == 1) {
                    sb.append("</table>")
                }
                if (depth > 0) depth--
                i += 8
            } else {
                if (depth <= 1) {
                    sb.append(html[i])
                }
                i++
            }
        }
        return sb.toString()
    }

    // =========================================================================
    // 5. LIVIGNO (`skipasslivigno.com` SSR HTML)
    // =========================================================================

    private fun parseLivignoHtml(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (html in payloads) {
            for (slice in sliceByStartPattern(html, LIVIGNO_ITEM_START_REGEX)) {
                val name = LIVIGNO_NAME_REGEX.find(slice)
                    ?.groupValues?.getOrNull(1)
                    ?.let(::plainText)
                    .orEmpty()
                if (name.isEmpty()) continue

                val ref = LIVIGNO_NUMBER_REGEX.find(slice)
                    ?.groupValues?.getOrNull(1)
                    ?.let(::plainText)
                    ?.replace(LIVIGNO_NUMBER_CLEAN_REGEX, "")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }

                val stateToken = LIVIGNO_STATE_CLASS_REGEX.find(slice)
                    ?.groupValues?.getOrNull(1)
                    ?.lowercase(Locale.ROOT)
                val status = when (stateToken) {
                    "opened", "open" -> OperationalStatus.OPEN
                    "closed", "close" -> OperationalStatus.CLOSED
                    else -> continue // Skip static directory entries with no live status
                }

                val facility = LiveFacilityStatus(
                    name = name,
                    ref = ref,
                    kind = OsmFeatureKind.AERIALWAY,
                    status = status,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        return deduplicated.values.toList()
    }

    // =========================================================================
    // 6. BORMIO SKI (`bormioski.eu` SSR HTML)
    // =========================================================================

    private fun parseBormioHtml(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (html in payloads) {
            for (rowMatch in TR_REGEX.findAll(html)) {
                val rowInner = rowMatch.groupValues[2]
                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.isEmpty()) continue

                val byLabel = LinkedHashMap<String, String>()
                for (cell in cells) {
                    val label = extractAttr(cell.groupValues[1], ATTR_DATA_LABEL_REGEX)
                        ?.let(::normalizeText)
                        ?: continue
                    byLabel[label] = cell.groupValues[2]
                }

                val statusHtml = byLabel["stato"] ?: byLabel["status"] ?: continue
                val liftNameRaw = byLabel["nome impianto"]?.let(::plainText)?.takeIf { it.isNotEmpty() }
                val slopeNameRaw = byLabel["nome pista"]?.let(::plainText)?.takeIf { it.isNotEmpty() }
                val kind = when {
                    slopeNameRaw != null -> OsmFeatureKind.PISTE
                    liftNameRaw != null -> OsmFeatureKind.AERIALWAY
                    else -> continue
                }

                val rawName = slopeNameRaw ?: liftNameRaw ?: continue
                val (ref, cleanName) = splitLeadingRef(rawName)
                val (status, reason) = parseItalianStatus(plainText(statusHtml), statusHtml)

                val difficulty = if (kind == OsmFeatureKind.PISTE) {
                    val diffHtml = byLabel["difficolta"] ?: byLabel["difficulty"]
                    parseItalianDifficulty(diffHtml?.let(::plainText), diffHtml)
                } else {
                    null
                }

                val lengthMeters = (byLabel["lunghezza"] ?: byLabel["length"])
                    ?.let(::plainText)
                    ?.let(::parseDistanceMeters)

                val altPair = (byLabel["quota monte / quota valle"] ?: byLabel["altitudine"])
                    ?.let(::plainText)
                    ?.let(::parseAltitudePairMeters)

                val facility = LiveFacilityStatus(
                    name = cleanName,
                    ref = ref,
                    kind = kind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = fetchedAtEpochMs,
                    sourceName = providerName,
                    difficultyTag = difficulty,
                    lengthMeters = lengthMeters,
                    topElevationMeters = altPair?.second,
                    baseElevationMeters = altPair?.first
                )
                mergeDeduplicatedFacility(deduplicated, facility)
            }
        }

        return deduplicated.values.toList()
    }

    // =========================================================================
    // 7. LA THUILE – ESPACE SAN BERNARDO (`lathuile.it/get-impianti` JSON+HTML)
    // =========================================================================

    private fun parseLaThuileSectorJsons(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (rawPayload in payloads) {
            val html = unwrapLaThuileHtml(rawPayload) ?: continue
            if (html.isBlank()) continue

            for (tableMatch in TABLE_REGEX.findAll(html)) {
                val tableAttrs = tableMatch.groupValues[1]
                val tableBody = tableMatch.groupValues[2]

                val headerText = THEAD_REGEX.findAll(tableBody)
                    .map { normalizeText(plainText(it.groupValues[1])) }
                    .joinToString(" ")
                val kind = when {
                    headerText.contains("ski lifts") ||
                        headerText.contains("impianti") ||
                        tableAttrs.contains("poi-table", ignoreCase = true) && !headerText.contains("slopes") && !headerText.contains("piste") ->
                        OsmFeatureKind.AERIALWAY
                    headerText.contains("slopes") || headerText.contains("piste") ->
                        OsmFeatureKind.PISTE
                    else -> continue
                }

                val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
                for (rowMatch in TR_REGEX.findAll(rowScope)) {
                    val rowInner = rowMatch.groupValues[2]
                    if (TH_REGEX.containsMatchIn(rowInner)) continue
                    val cells = TD_REGEX.findAll(rowInner).toList()
                    if (cells.size < 3) continue

                    val categoryAttrs = cells[0].groupValues[1]
                    val nameRaw = plainText(cells[1].groupValues[2])
                    if (nameRaw.isEmpty()) continue
                    val statusCellHtml = cells[2].groupValues[2]

                    val statusBadge = LATHUILE_STATUS_CLASS_REGEX.find(statusCellHtml)
                        ?.groupValues?.getOrNull(1)
                        ?.uppercase(Locale.ROOT)
                    val (status, reason) = when (statusBadge) {
                        "OPEN" -> OperationalStatus.OPEN to null
                        "CLOSE", "CLOSED" -> OperationalStatus.CLOSED to null
                        "HOLD" -> OperationalStatus.WIND_HOLD to null
                        "SCHEDULED" -> OperationalStatus.SCHEDULED to null
                        else -> parseItalianStatus(plainText(statusCellHtml), statusCellHtml)
                    }

                    val (ref, cleanName) = splitLeadingRef(nameRaw)
                    val difficulty = if (kind == OsmFeatureKind.PISTE) {
                        val catTitle = extractAttr(categoryAttrs, ATTR_TITLE_REGEX)
                        val catColor = extractAttr(categoryAttrs, ATTR_STYLE_COLOR_REGEX)
                        parseItalianDifficulty(catTitle, catColor)
                    } else {
                        null
                    }

                    val lengthMeters = when (kind) {
                        OsmFeatureKind.PISTE -> cells.getOrNull(3)?.groupValues?.getOrNull(2)
                            ?.let(::plainText)?.let(::parseDistanceMeters)
                        OsmFeatureKind.AERIALWAY -> cells.getOrNull(4)?.groupValues?.getOrNull(2)
                            ?.let(::plainText)?.let(::parseDistanceMeters)
                        else -> null
                    }
                    val altPair = if (kind == OsmFeatureKind.AERIALWAY) {
                        cells.getOrNull(3)?.groupValues?.getOrNull(2)
                            ?.let(::plainText)?.let(::parseAltitudePairMeters)
                    } else {
                        null
                    }

                    val facility = LiveFacilityStatus(
                        name = cleanName,
                        ref = ref,
                        kind = kind,
                        status = status,
                        reasonMessage = reason,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        difficultyTag = difficulty,
                        lengthMeters = lengthMeters,
                        topElevationMeters = altPair?.second,
                        baseElevationMeters = altPair?.first
                    )
                    mergeDeduplicatedFacility(deduplicated, facility)
                }
            }
        }

        return deduplicated.values.toList()
    }

    private fun unwrapLaThuileHtml(rawPayload: String): String? {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("{")) return trimmed
        val root = runCatching { lenientJson.parseToJsonElement(trimmed).jsonObject }
            .getOrNull()
            ?: return null
        return root.stringField("content")
    }

    // =========================================================================
    // 8. PILA (`pila.it` SSR HTML)
    // =========================================================================

    private fun parsePilaHtml(
        payloads: List<String>,
        providerName: String,
        fetchedAtEpochMs: Long
    ): List<LiveFacilityStatus> {
        val deduplicated = LinkedHashMap<Pair<OsmFeatureKind, String>, LiveFacilityStatus>()

        for (html in payloads) {
            for (tableMatch in TABLE_REGEX.findAll(html)) {
                val tableAttrs = tableMatch.groupValues[1]
                val tableBody = tableMatch.groupValues[2]
                // Skip duplicate mobile-stacked tables when desktop tables are present
                if (tableAttrs.contains("cdh-table-mobile", ignoreCase = true)) continue

                val headerText = THEAD_REGEX.find(tableBody)
                    ?.groupValues?.getOrNull(1)
                    ?.let(::plainText)
                    ?.let(::normalizeText)
                    .orEmpty()

                val isLiftTable = tableAttrs.contains("cdh-lift-table", ignoreCase = true) ||
                    headerText.contains("lift") ||
                    headerText.contains("impiant")
                val isSlopeTable = tableBody.contains("cdh-slope-difficult-", ignoreCase = true) ||
                    headerText.contains("slope") ||
                    headerText.contains("pista") ||
                    headerText.contains("piste")

                val kind = when {
                    isSlopeTable && !isLiftTable -> OsmFeatureKind.PISTE
                    isLiftTable -> OsmFeatureKind.AERIALWAY
                    else -> continue
                }

                val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
                for (rowMatch in TR_REGEX.findAll(rowScope)) {
                    val rowInner = rowMatch.groupValues[2]
                    if (TH_REGEX.containsMatchIn(rowInner)) continue
                    val cells = TD_REGEX.findAll(rowInner).toList()
                    if (cells.size < 2) continue

                    val statusIdx = cells.indexOfFirst { cell ->
                        PILA_STATUS_CLASS_REGEX.containsMatchIn(cell.groupValues[2]) ||
                            plainText(cell.groupValues[2]).equals("open", ignoreCase = true) ||
                            plainText(cell.groupValues[2]).equals("closed", ignoreCase = true) ||
                            plainText(cell.groupValues[2]).equals("aperto", ignoreCase = true) ||
                            plainText(cell.groupValues[2]).equals("chiuso", ignoreCase = true)
                    }
                    if (statusIdx < 1) continue

                    val statusCellHtml = cells[statusIdx].groupValues[2]
                    val svgMatch = PILA_STATUS_CLASS_REGEX.find(statusCellHtml)
                        ?.groupValues?.getOrNull(1)
                        ?.lowercase(Locale.ROOT)
                    val (status, reason) = when (svgMatch) {
                        "checkmark" -> OperationalStatus.OPEN to null
                        "close" -> OperationalStatus.CLOSED to null
                        else -> parseItalianStatus(plainText(statusCellHtml), statusCellHtml)
                    }

                    val rawName = plainText(cells[0].groupValues[2])
                    if (rawName.isEmpty()) continue

                    if (kind == OsmFeatureKind.PISTE) {
                        val diffCellHtml = cells.getOrNull(1)?.groupValues?.getOrNull(2).orEmpty()
                        val diffClass = PILA_DIFF_CLASS_REGEX.find(diffCellHtml)
                            ?.groupValues?.getOrNull(1)
                        val difficulty = parseItalianDifficulty(diffClass, diffCellHtml)
                        val ref = plainText(diffCellHtml).takeIf { it.isNotEmpty() && it != "-" }
                        val facility = LiveFacilityStatus(
                            name = rawName,
                            ref = ref,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty
                        )
                        mergeDeduplicatedFacility(deduplicated, facility)
                    } else {
                        val (ref, cleanName) = splitLeadingRef(rawName)
                        val facility = LiveFacilityStatus(
                            name = cleanName,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            reasonMessage = reason,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName
                        )
                        mergeDeduplicatedFacility(deduplicated, facility)
                    }
                }
            }
        }

        return deduplicated.values.toList()
    }

    // =========================================================================
    // SHARED STATUS, DIFFICULTY, SI UNIT, DEDUP & HTML/JSON HELPERS
    // =========================================================================

    internal fun parseItalianStatus(
        rawText: String?,
        fallbackHint: String? = null
    ): Pair<OperationalStatus, String?> {
        val trimmed = rawText?.trim().orEmpty()
        val norm = normalizeText(trimmed)

        if (norm.isNotEmpty()) {
            // 1. Wind / storm hold
            if (norm.contains("wind") ||
                norm.contains("vento") ||
                norm.contains("storm") ||
                norm.contains("sturm")
            ) {
                if (!norm.contains("open") && !norm.contains("aperto") && !norm.contains("aperta")) {
                    return OperationalStatus.WIND_HOLD to trimmed
                }
            }

            // 2. Scheduled / in preparation / standby
            if (norm.contains("preparation") ||
                norm.contains("preparazione") ||
                norm.contains("scheduled") ||
                norm.contains("standby") ||
                norm.contains("in attesa") ||
                norm.contains("previst")
            ) {
                return OperationalStatus.SCHEDULED to trimmed
            }

            // 3. Closed (must precede open checks)
            if (norm.contains("closed") ||
                norm == "close" ||
                norm.contains("chiuso") ||
                norm.contains("chiusa") ||
                norm.contains("geschlossen") ||
                norm.contains("out of service") ||
                norm.contains("fuori servizio") ||
                norm.contains("valanga") ||
                norm.contains("avalanche")
            ) {
                val hasReason = norm.contains("valanga") ||
                    norm.contains("avalanche") ||
                    norm.contains("fuori servizio") ||
                    norm.contains("out of service")
                return OperationalStatus.CLOSED to trimmed.takeIf { hasReason }
            }

            // 4. Open
            if (norm == "open" ||
                norm.startsWith("open ") ||
                norm == "aperto" ||
                norm == "aperta" ||
                norm.startsWith("aperto ") ||
                norm.startsWith("aperta ") ||
                norm.contains("geoffnet")
            ) {
                return OperationalStatus.OPEN to null
            }
        }

        val hint = fallbackHint?.lowercase(Locale.ROOT).orEmpty()
        if (hint.isNotEmpty()) {
            val fromHint = when {
                hint.contains("icon-chiuso") ||
                    hint.contains("icon-closed") ||
                    hint.contains("gp-closed") ||
                    hint.contains("badge--closed") ||
                    hint.contains("svg--close") ||
                    hint.contains("is-closed") -> OperationalStatus.CLOSED
                hint.contains("icon-aperto") ||
                    hint.contains("icon-open") ||
                    hint.contains("gp-open") ||
                    hint.contains("badge--open") ||
                    hint.contains("svg--checkmark") ||
                    hint.contains("is-open") -> OperationalStatus.OPEN
                else -> OperationalStatus.UNKNOWN
            }
            if (fromHint != OperationalStatus.UNKNOWN) {
                return fromHint to null
            }
        }

        return OperationalStatus.UNKNOWN to null
    }

    internal fun parseItalianDifficulty(rawText: String?, classHint: String? = null): String? {
        val norm = normalizeText(rawText.orEmpty())
        if (norm.isNotEmpty()) {
            when {
                norm.contains("freeride") ||
                    norm.contains("fuoripista") ||
                    norm.contains("yellow") ||
                    norm.contains("gialla") ||
                    norm.contains("giallo") -> return "freeride"
                norm.contains("difficult") && !norm.contains("medium") -> return "advanced"
                norm.contains("black") ||
                    norm.contains("nera") ||
                    norm.contains("nero") ||
                    norm.contains("difficile") ||
                    norm.contains("advanced") ||
                    norm.contains("expert") -> return "advanced"
                norm.contains("medium") ||
                    norm.contains("intermediate") ||
                    norm.contains("red") ||
                    norm.contains("rossa") ||
                    norm.contains("rosso") ||
                    norm.contains("media") -> return "intermediate"
                norm.contains("easy") ||
                    norm.contains("blue") ||
                    norm.contains("blu") ||
                    norm.contains("azzurra") ||
                    norm.contains("azzurro") ||
                    norm.contains("facile") ||
                    norm.contains("green") ||
                    norm.contains("verde") -> return "easy"
            }
        }

        val hint = classHint?.lowercase(Locale.ROOT).orEmpty()
        return when {
            hint.contains("yellow") || hint.contains("gialla") || hint.contains("freeride") -> "freeride"
            hint.contains("black") || hint.contains("nera") || hint.contains("#000000") -> "advanced"
            hint.contains("red") || hint.contains("rossa") || hint.contains("#ff0000") || hint.contains("#e22a25") -> "intermediate"
            hint.contains("blue") || hint.contains("azzurra") || hint.contains("blu") || hint.contains("#0000ff") || hint.contains("green") -> "easy"
            else -> null
        }
    }

    private fun parseDistanceMeters(raw: String): Int? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || cleaned == "-" || cleaned == "—") return null
        DISTANCE_KM_REGEX.find(cleaned)?.let { m ->
            val km = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return (km * 1000.0).roundToInt().takeIf { it > 0 }
        }
        DISTANCE_M_REGEX.find(cleaned)?.let { m ->
            val meters = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            return meters.roundToInt().takeIf { it > 0 }
        }
        return null
    }

    private fun parseAltitudePairMeters(raw: String): Pair<Int, Int>? {
        val m = ALTITUDE_PAIR_REGEX.find(raw) ?: return null
        val a = m.groupValues[1].toIntOrNull() ?: return null
        val b = m.groupValues[2].toIntOrNull() ?: return null
        if (a <= 0 || b <= 0) return null
        val low = minOf(a, b)
        val high = maxOf(a, b)
        return low to high
    }

    private fun parseSingleAltitudeMeters(raw: String): Int? {
        val m = SINGLE_INT_REGEX.find(raw) ?: return null
        return m.groupValues[1].toIntOrNull()?.takeIf { it in 200..4500 }
    }

    private fun splitLeadingRef(rawName: String): Pair<String?, String> {
        val trimmed = rawName.trim()
        LEADING_REF_DASH_REGEX.matchEntire(trimmed)?.let { m ->
            val ref = m.groupValues[1].trim()
            val rest = m.groupValues[2].trim()
            if (rest.isNotEmpty()) return ref to rest
        }
        LEADING_REF_SPACE_REGEX.matchEntire(trimmed)?.let { m ->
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
            lengthMeters = existing.lengthMeters ?: candidate.lengthMeters,
            topElevationMeters = existing.topElevationMeters ?: candidate.topElevationMeters,
            baseElevationMeters = existing.baseElevationMeters ?: candidate.baseElevationMeters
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

    private fun decodeHtmlEntities(raw: String): String {
        val germanDecoded = GermanHtmlResortStatusParser.decodeGermanHtmlEntities(raw)
        return germanDecoded
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'", ignoreCase = true)
            .replace("&#xF9;", "ù", ignoreCase = true)
            .replace("&#xE0;", "à", ignoreCase = true)
            .replace("&#xE8;", "è", ignoreCase = true)
            .replace("&#xE9;", "é", ignoreCase = true)
            .replace("&#xEC;", "ì", ignoreCase = true)
            .replace("&#xF2;", "ò", ignoreCase = true)
            .replace("&agrave;", "à", ignoreCase = true)
            .replace("&egrave;", "è", ignoreCase = true)
            .replace("&eacute;", "é", ignoreCase = true)
            .replace("&igrave;", "ì", ignoreCase = true)
            .replace("&ograve;", "ò", ignoreCase = true)
            .replace("&ugrave;", "ù", ignoreCase = true)
            .replace("&deg;", "°", ignoreCase = true)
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
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    private fun JsonObject.booleanField(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.doubleField(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull
}
