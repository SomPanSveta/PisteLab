package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Pure-Kotlin resilient HTML/JSON parsers for major Slovak ski resorts without a TMR feed:
 * - Donovaly (`parksnow.sk/files/getSlopes.php` + `getCables.php` JSON)
 * - Roháče – Spálená (`rohacespalena.sk`)
 * - Bachledka (`bachledka.sk/zjazdovky-a-trate`)
 * - Kubínska hoľa (`kubinska.sk/stredisko/trate-a-zjazdovky/` + `/stredisko/lanovky/`)
 * - Snowparadise Veľká Rača (`snowparadise.sk/zima/lyzovanie/lanovky-a-zjazdovky/`)
 * - Malinô Brdo – Ružomberok (`skipark.sk/stredisko/skipark/zjazdovky/` + `skipark.sk/`)
 * - Winter Park Martinky (`martinky.com/`)
 * - Orava Snow (`oravasnow.sk/lanovky-a-zjazdovky/`)
 * - Snowland Valčianska dolina (`snowland.sk/zoznam-vlekov-a-zjazdoviek/`)
 * - Ski Telgárt (`telgartresort.sk/zjazdovky-a-vleky`)
 * - Vrátna Malá Fatra (`holidayinfo.sk/sk/vratna-{paseky,chleb,poludnovy-grun}`)
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for snow depth & length).
 * Never throws on malformed or changed payloads; returns `Result.failure(...)` instead.
 */
object SlovakHtmlResortStatusParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val TABLE_REGEX = Regex("""<table\b([^>]*)>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val THEAD_REGEX = Regex("""<thead\b[^>]*>([\s\S]*?)</thead>""", RegexOption.IGNORE_CASE)
    private val TBODY_REGEX = Regex("""<tbody\b[^>]*>([\s\S]*?)</tbody>""", RegexOption.IGNORE_CASE)
    private val TR_REGEX = Regex("""<tr\b([^>]*)>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TD_REGEX = Regex("""<td\b([^>]*)>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val TH_REGEX = Regex("""<th\b[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)
    private val SMALL_TAG_REGEX = Regex("""<small\b[^>]*>([\s\S]*?)</small>""", RegexOption.IGNORE_CASE)
    private val ANCHOR_REGEX = Regex("""<a\b[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)

    private val ATTR_CLASS_REGEX = Regex("""\bclass\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_TITLE_REGEX = Regex("""\btitle\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ALT_REGEX = Regex("""\balt\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_DATA_LABEL_REGEX = Regex("""\bdata-label\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_DATA_DIFFICULTY_REGEX = Regex("""\bdata-difficulty\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val INTEGER_REGEX = Regex("""(\d+)""")
    private val SHORT_REF_REGEX = Regex("""^[A-Za-z0-9]{1,5}$""")
    private val LEADING_SPACE_REF_REGEX = Regex("""^([A-Za-z]{1,2}\d{1,2})\s+.+$""")
    private val LEADING_DOT_REF_REGEX = Regex("""^([A-Za-z0-9]{1,4})\.\s+(.+)$""")
    private val REF_DASH_NAME_REGEX = Regex("""^([A-Za-z0-9]{1,5})\s*[-–—]\s*(.+)$""")
    private val SNOW_RANGE_CM_REGEX = Regex("""(\d{1,3}(?:[.,]\d+)?)\s*[-–—/]\s*(\d{1,3}(?:[.,]\d+)?)\s*cm""", RegexOption.IGNORE_CASE)
    private val SNOW_SINGLE_CM_REGEX = Regex("""(\d{1,3}(?:[.,]\d+)?)\s*cm""", RegexOption.IGNORE_CASE)
    private val LENGTH_METERS_REGEX = Regex("""(\d+(?:\s*\d+)*)\s*m\b""", RegexOption.IGNORE_CASE)

    // Resort-specific patterns
    private val ROHACE_SNOW_ROW_REGEX = Regex(
        """V[ýy][šs]ka\s+snehu[\s\S]{0,200}?<td[^>]*>([\s\S]*?)</td>""",
        RegexOption.IGNORE_CASE
    )
    private val BACHLEDKA_CODE_REGEX = Regex(
        """<span[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])track-code(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val BACHLEDKA_DIFF_REGEX = Regex(
        """(?<=[\s"'])track-diff--(blue|red|black|green)(?=[\s"'])""",
        RegexOption.IGNORE_CASE
    )
    private val KUBINSKA_ROW_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])kubinska--table__row(?=[\s"'])[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val KUBINSKA_CELL_DIV_REGEX = Regex("""<div\b[^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
    private val VELKA_RACA_BLOCK_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])sp-blok(?=[\s"'])[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val VELKA_RACA_H3_REGEX = Regex("""<h3\b[^>]*>([\s\S]*?)</h3>""", RegexOption.IGNORE_CASE)
    private val VELKA_RACA_LI_REGEX = Regex(
        """<li\b([^>]*)class\s*=\s*["']([^"']*(?<=[\s"'])sp-r(?=[\s"'])[^"']*)["']([^>]*)>([\s\S]*?)</li>""",
        RegexOption.IGNORE_CASE
    )
    private val VELKA_RACA_CODE_REGEX = Regex(
        """<span[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])sp-zn(?=[\s"'])[^"']*)["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val VELKA_RACA_NAME_REGEX = Regex(
        """<span[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])sp-r-nazov(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val VELKA_RACA_STATUS_REGEX = Regex(
        """<span[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])sp-r-stav(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val VELKA_RACA_SNOW_CARD_REGEX = Regex(
        """<section[^>]*\bsp-stav\b[\s\S]*?<span[^>]*\bsp-k-nadpis\b[^>]*>\s*Sneh\s*</span>\s*<strong[^>]*>([\s\S]*?)</strong>""",
        RegexOption.IGNORE_CASE
    )
    private val MALINO_SNOW_INF_REGEX = Regex(
        """class\s*=\s*["'][^"']*\binf-item\s+skipark\b[^"']*["'][\s\S]{0,300}?(\d{1,3})\s*cm""",
        RegexOption.IGNORE_CASE
    )
    private val MALINO_SNOW_VLOCKA_REGEX = Regex(
        """vlocka\.svg["'][^>]*>[\s\S]{0,120}?(\d{1,3})\s*cm""",
        RegexOption.IGNORE_CASE
    )
    private val MALINO_SNOW_CARD_REGEX = Regex(
        """Malin[oô]\s*Brdo[\s\S]{0,400}?(\d{1,3})\s*cm""",
        RegexOption.IGNORE_CASE
    )
    private val MARTINKY_SNOW_REGEX = Regex(
        """id\s*=\s*["']snow-conditions["'][\s\S]{0,400}?<p[^>]*>\s*(\d{1,3})\s*CM\s*</p>""",
        RegexOption.IGNORE_CASE
    )
    private val ORAVA_ITEM_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])e-loop-item(?=[\s"'])[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ORAVA_LIFT_TITLE_REGEX = Regex(
        """<h3[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])elementor-image-box-title(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</h3>""",
        RegexOption.IGNORE_CASE
    )
    private val ORAVA_WIDGET_START_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])elementor-widget(?=[\s"'])[^"']*)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val ORAVA_TEXT_CONTAINER_REGEX = Regex(
        """<div[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])elementor-widget-container(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val ORAVA_ICON_LIST_TEXT_REGEX = Regex(
        """<span[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])elementor-icon-list-text(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val VALCIANSKA_SNOW_REGEX = Regex(
        """<p[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])title-wrapper(?=[\s"'])[^"']*["'][^>]*>\s*V[ýy][šs]ka\s+snehu\s*</p>\s*<p[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])value-wrapper(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val VALCIANSKA_ROW_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])table-row-wrapper(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val VALCIANSKA_TITLE_REGEX = Regex(
        """<p[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])title-wrapper(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val VALCIANSKA_DIFF_REGEX = Regex(
        """<p[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])difficulty-wrapper(?=[\s"'])[^"']*)["'][^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val VALCIANSKA_LENGTH_REGEX = Regex(
        """<p[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])dlzka-wrapper(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val VALCIANSKA_OPEN_REGEX = Regex(
        """<p[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])open-wrapper(?=[\s"'])[^"']*)["'][^>]*>([\s\S]*?)</p>""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_SNOW_REGEX = Regex(
        """<span[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])slopes-status_value(?=[\s"'])[^"']*["'][^>]*>\s*(\d{1,3}(?:[.,]\d+)?)\s*cm\s*</span>\s*v[ýy][šs]ka\s+snehu""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_PANEL_REGEX = Regex(
        """<div\b[^>]*data-panel\s*=\s*["'](zjazdovky|vleky)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_ROW_START_REGEX = Regex(
        """<div\b([^>]*)class\s*=\s*["'][^"']*(?<=[\s"'])slopes_row(?=[\s"'])[^"']*["']([^>]*)>""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_NAME_REGEX = Regex(
        """<div[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])slopes_row-name(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_DIFF_TEXT_REGEX = Regex(
        """<div[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])slopes_difficulty(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_LENGTH_REGEX = Regex(
        """<div[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])slopes_length(?=[\s"'])[^"']*["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_STATUS_START_REGEX = Regex(
        """<div[^>]*class\s*=\s*["'][^"']*(?<=[\s"'])slopes_status(?=[\s"'])[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val TELGART_BADGE_REGEX = Regex(
        """<div[^>]*class\s*=\s*["']([^"']*(?<=[\s"'])slopes_badge(?=[\s"'])[^"']*)["'][^>]*>([\s\S]*?)</div>""",
        RegexOption.IGNORE_CASE
    )
    private val VRATNA_ITEM_START_REGEX = Regex(
        """<div\b([^>]*\bdata-obj-type\s*=\s*["'](Downhill|Lift)["'][^>]*)>""",
        RegexOption.IGNORE_CASE
    )
    private val VRATNA_SPAN_REGEX = Regex(
        """<span\b([^>]*)>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val VRATNA_SNOW_REGEX = Regex(
        """(?:V[ýy][šs]ka\s+snehu|Sneh)\s*:?[\s\S]{0,120}?(\d{1,3}(?:[.,]\d+)?(?:\s*[-–—/]\s*\d{1,3}(?:[.,]\d+)?)?\s*cm)""",
        RegexOption.IGNORE_CASE
    )

    private data class ParsedSlovakResult(
        val facilities: List<LiveFacilityStatus>,
        val minSnowDepthMeters: Float? = null,
        val maxSnowDepthMeters: Float? = null
    )

    fun parseResort(
        key: SlovakHtmlResortKey,
        statusPayload: String,
        snowPayload: String? = null,
        liftsPayload: String? = null,
        sourceName: String = key.providerName,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        if (statusPayload.isBlank() && liftsPayload.isNullOrBlank() && snowPayload.isNullOrBlank()) {
            return Result.failure(
                IllegalArgumentException("Empty live status payload for ${key.canonicalName}")
            )
        }

        val parsed = runCatching {
            when (key) {
                SlovakHtmlResortKey.DONOVALY -> parseDonovaly(statusPayload, liftsPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.ROHACE_SPALENA -> parseRohaceSpalena(statusPayload, snowPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.BACHLEDKA -> parseBachledka(statusPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.KUBINSKA_HOLA -> parseKubinskaHola(statusPayload, liftsPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.VELKA_RACA -> parseVelkaRaca(statusPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.MALINO_BRDO -> parseMalinoBrdo(statusPayload, snowPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.MARTINKY -> parseMartinky(statusPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.ORAVA_SNOW -> parseOravaSnow(statusPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.VALCIANSKA -> parseValcianska(statusPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.TELGART -> parseTelgart(statusPayload, sourceName, fetchedAtEpochMs)
                SlovakHtmlResortKey.VRATNA -> parseVratnaSectors(
                    pasekyHtml = statusPayload,
                    chlebHtml = liftsPayload,
                    poludnovyGrunHtml = snowPayload,
                    providerName = sourceName,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
        }.getOrElse { return Result.failure(it) }

        if (parsed.facilities.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No recognizable lifts or pistes found in payload for ${key.canonicalName}")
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

    // 1. DONOVALY (parksnow.sk JSON: getSlopes.php + getCables.php)
    private fun parseDonovaly(
        slopesJson: String,
        liftsJson: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        if (slopesJson.isNotBlank()) {
            val root = runCatching { lenientJson.parseToJsonElement(slopesJson.trim()) as? JsonObject }.getOrNull()
            val slopesObj = root?.get("slopes") as? JsonObject
            if (slopesObj != null) {
                for ((_, elem) in slopesObj) {
                    val obj = elem as? JsonObject ?: continue
                    val name = obj.firstNonBlankString("name") ?: continue
                    val ref = name.takeIf { SHORT_REF_REGEX.matches(it) }
                    val diffRaw = obj.firstNonBlankString("difficulty")
                    val difficulty = parseSlovakDifficulty(diffRaw)
                    val lengthM = (obj["length"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
                    val statusPrim = obj["status"] as? JsonPrimitive
                    val status = when (statusPrim?.intOrNull) {
                        1 -> OperationalStatus.OPEN
                        0 -> OperationalStatus.CLOSED
                        else -> OperationalStatus.UNKNOWN
                    }
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        if (!liftsJson.isNullOrBlank()) {
            val root = runCatching { lenientJson.parseToJsonElement(liftsJson.trim()) as? JsonObject }.getOrNull()
            val devicesObj = root?.get("devices") as? JsonObject
            if (devicesObj != null) {
                for ((_, elem) in devicesObj) {
                    val obj = elem as? JsonObject ?: continue
                    val name = obj.firstNonBlankString("name") ?: continue
                    val ref = name.takeIf { SHORT_REF_REGEX.matches(it) }
                        ?: LEADING_SPACE_REF_REGEX.find(name)?.groupValues?.getOrNull(1)
                    val statusPrim = obj["status"] as? JsonPrimitive
                    val status = when (statusPrim?.intOrNull) {
                        1 -> OperationalStatus.OPEN
                        0 -> OperationalStatus.CLOSED
                        else -> OperationalStatus.UNKNOWN
                    }
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName
                        )
                    )
                }
            }
        }

        return ParsedSlovakResult(facilities = facilities)
    }

    // 2. ROHÁČE – SPÁLENÁ (rohacespalena.sk wd-el-table)
    private fun parseRohaceSpalena(
        statusHtml: String,
        snowHtml: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val allTables = TABLE_REGEX.findAll(statusHtml).toList()
        val targetTables = allTables.filter {
            it.groupValues[1].contains("wd-el-table", ignoreCase = true)
        }.ifEmpty { allTables }

        for (tableMatch in targetTables) {
            val tableBody = tableMatch.groupValues[2]
            val headers = extractNormalizedHeaders(tableBody)
            val isSlopesTable = headers.any { it.contains("obtiaznost") || it.contains("prevysenie") || it.contains("zjazdovk") }
            val isLiftsTable = !isSlopesTable && headers.any { it == "typ" || it.contains("kapacit") }
            if (!isSlopesTable && !isLiftsTable) continue

            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            for (rowMatch in TR_REGEX.findAll(rowScope)) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (cells.size < 3) continue

                val statusHtmlCell = cells[0].groupValues[2]
                val status = parseRohaceStatus(statusHtmlCell)

                if (isSlopesTable) {
                    val diffText = plainText(cells[1].groupValues[2])
                    val name = plainText(cells[2].groupValues[2])
                    if (name.isEmpty()) continue
                    val difficulty = parseSlovakDifficulty(diffText)
                    val lengthM = cells.getOrNull(4)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                } else {
                    val name = plainText(cells[2].groupValues[2])
                    if (name.isEmpty()) continue
                    val lengthM = cells.getOrNull(3)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        val (minSnow, maxSnow) = snowHtml?.takeIf { it.isNotBlank() }?.let { html ->
            ROHACE_SNOW_ROW_REGEX.find(html)?.groupValues?.getOrNull(1)
                ?.let { parseSnowDepthRangeMeters(plainText(it)) }
                ?: parseSnowDepthRangeMeters(null)
        } ?: (null to null)

        return ParsedSlovakResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun parseRohaceStatus(cellHtml: String): OperationalStatus {
        val text = plainText(cellHtml)
        val fromText = parseSlovakStatus(text)
        if (fromText != OperationalStatus.UNKNOWN) return fromText
        return when {
            cellHtml.contains("status-green", ignoreCase = true) -> OperationalStatus.OPEN
            cellHtml.contains("status-red", ignoreCase = true) -> OperationalStatus.CLOSED
            else -> OperationalStatus.UNKNOWN
        }
    }

    // 3. BACHLEDKA (bachledka.sk/zjazdovky-a-trate)
    private fun parseBachledka(
        statusHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val allTables = TABLE_REGEX.findAll(statusHtml).toList()
        val targetTables = allTables.filter {
            it.groupValues[1].contains("slopes-table", ignoreCase = true)
        }.ifEmpty { allTables }

        for (tableMatch in targetTables) {
            val tableBody = tableMatch.groupValues[2]
            val normBody = normalizeAscii(tableBody)
            if (tableBody.contains("/bezkovanie/", ignoreCase = true) ||
                tableBody.contains("/sankovanie/", ignoreCase = true) ||
                tableBody.contains("/skialping/", ignoreCase = true) ||
                tableBody.contains("/skialp/", ignoreCase = true) ||
                normBody.contains("bezkarsk") ||
                normBody.contains("sankarsk") ||
                normBody.contains("skialp")
            ) {
                continue
            }

            val headers = extractNormalizedHeaders(tableBody)
            val isSlopesTable = tableBody.contains("track-diff--", ignoreCase = true) ||
                (headers.any { it.contains("dlzka") } &&
                    headers.any { it.contains("prevysenie") } &&
                    headers.any { it.contains("vyska snehu") })
            val isLiftsTable = !isSlopesTable && headers.any { it.contains("kapacit") }
            if (!isSlopesTable && !isLiftsTable) continue

            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            for (rowMatch in TR_REGEX.findAll(rowScope)) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (cells.size < 3) continue

                val badgesHtml = cells[0].groupValues[2]
                val ref = BACHLEDKA_CODE_REGEX.find(badgesHtml)?.groupValues?.getOrNull(1)
                    ?.let(::plainText)
                    ?.takeIf { it.isNotEmpty() && it != "-" }

                val nameCellHtml = cells[1].groupValues[2]
                val name = if (isSlopesTable) {
                    ANCHOR_REGEX.find(nameCellHtml)?.groupValues?.getOrNull(1)?.let(::plainText)
                        ?: plainText(SMALL_TAG_REGEX.replace(nameCellHtml, " "))
                } else {
                    plainText(SMALL_TAG_REGEX.replace(nameCellHtml, " "))
                }
                if (name.isEmpty()) continue

                val statusCellHtml = cells.last().groupValues[2]
                val status = parseBachledkaStatus(statusCellHtml)
                val lengthCell = cells.firstOrNull {
                    extractAttr(it.groupValues[1], ATTR_DATA_LABEL_REGEX)
                        ?.let(::normalizeAscii)
                        ?.contains("dlzka") == true
                } ?: cells.getOrNull(2)
                val lengthM = lengthCell?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)

                if (isSlopesTable) {
                    val diffClassMatch = BACHLEDKA_DIFF_REGEX.find(badgesHtml)?.groupValues?.getOrNull(1)
                        ?.lowercase(Locale.ROOT)
                    val difficulty = when (diffClassMatch) {
                        "blue" -> "easy"
                        "red" -> "intermediate"
                        "black" -> "advanced"
                        "green" -> "novice"
                        else -> extractAttr(badgesHtml, ATTR_TITLE_REGEX)?.let { parseSlovakDifficulty(it) }
                    }
                    val snowCell = cells.firstOrNull {
                        extractAttr(it.groupValues[1], ATTR_DATA_LABEL_REGEX)
                            ?.let(::normalizeAscii)
                            ?.contains("vyska snehu") == true
                    } ?: cells.getOrNull(4)
                    val (snowMin, _) = snowCell?.groupValues?.getOrNull(2)
                        ?.let { parseSnowDepthRangeMeters(plainText(it)) }
                        ?: (null to null)

                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            snowDepthMeters = snowMin,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                } else {
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        return ParsedSlovakResult(facilities = facilities)
    }

    private fun parseBachledkaStatus(cellHtml: String): OperationalStatus = when {
        cellHtml.contains("status-badge--open", ignoreCase = true) -> OperationalStatus.OPEN
        cellHtml.contains("status-badge--closed", ignoreCase = true) -> OperationalStatus.CLOSED
        else -> parseSlovakStatus(plainText(cellHtml))
    }

    // 4. KUBÍNSKA HOĽA (kubinska.sk div tables)
    private fun parseKubinskaHola(
        slopesHtml: String,
        liftsHtml: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        if (slopesHtml.isNotBlank()) {
            for (rowSlice in sliceByStartPattern(slopesHtml, KUBINSKA_ROW_START_REGEX)) {
                val cells = KUBINSKA_CELL_DIV_REGEX.findAll(rowSlice).toList()
                if (cells.size < 6) continue

                val name = plainText(cells[0].groupValues[1])
                if (name.isEmpty()) continue
                val ref = LEADING_DOT_REF_REGEX.find(name)?.groupValues?.getOrNull(1)
                val status = parseKubinskaStatus(cells[1].groupValues[1])
                val difficulty = parseKubinskaDifficulty(cells[2].groupValues[1])
                val lengthM = parsePositiveInt(cells[3].groupValues[1])
                val snowDepthCm = parsePositiveInt(cells[4].groupValues[1])
                val snowDepthMeters = snowDepthCm?.takeIf { it in 1..800 }?.let { it / 100f }
                val snowCondition = parseSnowConditionGrade(plainText(cells[5].groupValues[1]))

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        ref = ref,
                        kind = OsmFeatureKind.PISTE,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        snowDepthMeters = snowDepthMeters,
                        snowConditionGrade = snowCondition,
                        difficultyTag = difficulty,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        if (!liftsHtml.isNullOrBlank()) {
            for (rowSlice in sliceByStartPattern(liftsHtml, KUBINSKA_ROW_START_REGEX)) {
                val cells = KUBINSKA_CELL_DIV_REGEX.findAll(rowSlice).toList()
                if (cells.size < 2) continue

                val name = plainText(cells[0].groupValues[1])
                if (name.isEmpty()) continue
                val ref = LEADING_DOT_REF_REGEX.find(name)?.groupValues?.getOrNull(1)
                val status = parseKubinskaStatus(cells[1].groupValues[1])
                val lengthM = cells.getOrNull(4)?.groupValues?.getOrNull(1)?.let(::parsePositiveInt)

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        ref = ref,
                        kind = OsmFeatureKind.AERIALWAY,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        return ParsedSlovakResult(facilities = facilities)
    }

    private fun parseKubinskaStatus(cellHtml: String): OperationalStatus {
        val alt = extractAttr(cellHtml, ATTR_ALT_REGEX)?.lowercase(Locale.ROOT).orEmpty()
        return when {
            cellHtml.contains("icon-green-tick", ignoreCase = true) || alt == "tick" -> OperationalStatus.OPEN
            cellHtml.contains("icon-cross-red", ignoreCase = true) || alt == "cross" -> OperationalStatus.CLOSED
            else -> parseSlovakStatus(plainText(cellHtml))
        }
    }

    private fun parseKubinskaDifficulty(cellHtml: String): String? {
        val lower = cellHtml.lowercase(Locale.ROOT)
        return when {
            lower.contains("narocnost-tazka") -> "advanced"
            lower.contains("narocnost-stredna") -> "intermediate"
            lower.contains("narocnost-lahka") -> "easy"
            else -> parseSlovakDifficulty(plainText(cellHtml))
        }
    }

    // 5. SNOWPARADISE VEĽKÁ RAČA (snowparadise.sk)
    private fun parseVelkaRaca(
        statusHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val perSlopeSnowMap = HashMap<String, Pair<Float?, SnowConditionGrade?>>()
        var minTableSnow: Float? = null
        var maxTableSnow: Float? = null

        for (tableMatch in TABLE_REGEX.findAll(statusHtml)) {
            val tableBody = tableMatch.groupValues[2]
            val headers = extractNormalizedHeaders(tableBody)
            if (headers.none { it.contains("sneh") } || headers.none { it.contains("zjazdovk") }) continue

            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            for (rowMatch in TR_REGEX.findAll(rowScope)) {
                val cells = TD_REGEX.findAll(rowMatch.groupValues[2]).toList()
                if (cells.size < 4) continue
                val refKey = normalizeAscii(plainText(cells[0].groupValues[2]))
                val nameKey = normalizeAscii(plainText(cells[1].groupValues[2]))
                val grade = parseSnowConditionGrade(plainText(cells[2].groupValues[2]))
                val snowCm = parsePositiveInt(cells[3].groupValues[2])
                val snowM = snowCm?.takeIf { it in 1..800 }?.let { it / 100f }
                if (snowM != null) {
                    minTableSnow = minTableSnow?.let { minOf(it, snowM) } ?: snowM
                    maxTableSnow = maxTableSnow?.let { maxOf(it, snowM) } ?: snowM
                }
                if (refKey.isNotEmpty()) perSlopeSnowMap["R|$refKey"] = snowM to grade
                if (nameKey.isNotEmpty()) perSlopeSnowMap["N|$nameKey"] = snowM to grade
            }
        }

        for (block in sliceByStartPattern(statusHtml, VELKA_RACA_BLOCK_START_REGEX)) {
            val heading = VELKA_RACA_H3_REGEX.find(block)?.groupValues?.getOrNull(1)
                ?.let(::plainText)
                ?.let(::normalizeAscii)
                .orEmpty()
            val kind = when {
                heading.contains("lanovk") || heading.contains("vlek") -> OsmFeatureKind.AERIALWAY
                heading.contains("zjazdovk") -> OsmFeatureKind.PISTE
                else -> continue
            }

            for (liMatch in VELKA_RACA_LI_REGEX.findAll(block)) {
                val liClasses = liMatch.groupValues[2].lowercase(Locale.ROOT)
                val liBody = liMatch.groupValues[4]

                val codeMatch = VELKA_RACA_CODE_REGEX.find(liBody)
                val codeClasses = codeMatch?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
                val ref = codeMatch?.groupValues?.getOrNull(2)?.let(::plainText)?.takeIf { it.isNotEmpty() && it != "-" }

                val rawNameHtml = VELKA_RACA_NAME_REGEX.find(liBody)?.groupValues?.getOrNull(1) ?: continue
                val smallHtml = SMALL_TAG_REGEX.find(rawNameHtml)?.groupValues?.getOrNull(1)
                val lengthM = smallHtml?.let(::extractLengthMeters)
                val name = plainText(SMALL_TAG_REGEX.replace(rawNameHtml, " "))
                if (name.isEmpty()) continue

                val statusText = VELKA_RACA_STATUS_REGEX.find(liBody)?.groupValues?.getOrNull(1)?.let(::plainText).orEmpty()
                val statusNorm = normalizeAscii(statusText)
                val isOffClass = liClasses.split(' ').any { it == "off" }
                val status = when {
                    (statusNorm.contains("v prevadzke") || statusNorm.contains("otvoren")) &&
                        !isOffClass &&
                        !statusNorm.contains("mimo prevadzky") -> OperationalStatus.OPEN
                    isOffClass ||
                        statusNorm.contains("mimo prevadzky") ||
                        statusNorm.contains("zatvoren") -> OperationalStatus.CLOSED
                    else -> parseSlovakStatus(statusText)
                }

                val difficulty = if (kind == OsmFeatureKind.PISTE) {
                    when {
                        codeClasses.contains("nar-modra") -> "easy"
                        codeClasses.contains("nar-cervena") -> "intermediate"
                        codeClasses.contains("nar-cierna") -> "advanced"
                        else -> null
                    }
                } else {
                    null
                }

                val snowMatch = if (kind == OsmFeatureKind.PISTE) {
                    ref?.let { perSlopeSnowMap["R|${normalizeAscii(it)}"] }
                        ?: perSlopeSnowMap["N|${normalizeAscii(name)}"]
                } else {
                    null
                }

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        ref = ref,
                        kind = kind,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        snowDepthMeters = snowMatch?.first,
                        snowConditionGrade = snowMatch?.second,
                        difficultyTag = difficulty,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        val cardSnow = VELKA_RACA_SNOW_CARD_REGEX.find(statusHtml)?.groupValues?.getOrNull(1)
            ?.let { parseSnowDepthRangeMeters(plainText(it)) }
            ?: (null to null)

        val minSnow = minTableSnow ?: cardSnow.first
        val maxSnow = maxTableSnow ?: cardSnow.second

        return ParsedSlovakResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    // 6. MALINÔ BRDO – RUŽOMBEROK (skipark.sk)
    private fun parseMalinoBrdo(
        statusHtml: String,
        snowHtml: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (tableMatch in TABLE_REGEX.findAll(statusHtml)) {
            val tableBody = tableMatch.groupValues[2]
            val theadText = THEAD_REGEX.find(tableBody)?.groupValues?.getOrNull(1)
                ?.let(::plainText)
                ?.let(::normalizeAscii)
                .orEmpty()

            val kind = when {
                theadText.contains("lanove drahy") || theadText.contains("vleky") -> OsmFeatureKind.AERIALWAY
                theadText.contains("zjazdovky") -> OsmFeatureKind.PISTE
                else -> continue
            }

            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            for (rowMatch in TR_REGEX.findAll(rowScope)) {
                val rowInner = rowMatch.groupValues[2]
                if (TH_REGEX.containsMatchIn(rowInner)) continue
                val cells = TD_REGEX.findAll(rowInner).toList()
                if (cells.size < 4) continue

                val ref = plainText(cells[1].groupValues[2]).takeIf { it.isNotEmpty() && it != "-" }
                val name = plainText(cells[2].groupValues[2])
                if (name.isEmpty()) continue

                val statusCell = cells.firstOrNull {
                    val h = it.groupValues[2]
                    h.contains("fa-check-circle", ignoreCase = true) ||
                        h.contains("fa-times-circle", ignoreCase = true)
                }
                val statusHtmlCell = statusCell?.groupValues?.getOrNull(2).orEmpty()
                val status = when {
                    statusHtmlCell.contains("fa-check-circle", ignoreCase = true) -> OperationalStatus.OPEN
                    statusHtmlCell.contains("fa-times-circle", ignoreCase = true) -> OperationalStatus.CLOSED
                    else -> OperationalStatus.UNKNOWN
                }

                if (kind == OsmFeatureKind.AERIALWAY) {
                    val lengthM = cells.getOrNull(4)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                        ?: cells.getOrNull(3)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            lengthMeters = lengthM
                        )
                    )
                } else {
                    val diffCellHtml = cells.firstOrNull {
                        it.groupValues[2].contains("fa-circle-o", ignoreCase = true)
                    }?.groupValues?.getOrNull(2).orEmpty()
                    val difficulty = when {
                        diffCellHtml.isEmpty() -> null
                        diffCellHtml.contains("lahk", ignoreCase = true) -> "easy"
                        diffCellHtml.contains("stred", ignoreCase = true) -> "intermediate"
                        else -> "advanced"
                    }
                    val lengthM = cells.getOrNull(5)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                        ?: cells.getOrNull(4)?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)
                    facilities.add(
                        LiveFacilityStatus(
                            name = name,
                            ref = ref,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        val snowSource = snowHtml?.takeIf { it.isNotBlank() } ?: statusHtml
        val (minSnow, maxSnow) = extractMalinoSnowMeters(snowSource)
            .let { if (it.first != null) it else extractMalinoSnowMeters(statusHtml) }

        return ParsedSlovakResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun extractMalinoSnowMeters(html: String): Pair<Float?, Float?> {
        val cmStr = MALINO_SNOW_INF_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: MALINO_SNOW_VLOCKA_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: MALINO_SNOW_CARD_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: return null to null
        return parseSnowDepthRangeMeters("$cmStr cm")
    }

    // 7. WINTER PARK MARTINKY (martinky.com)
    private fun parseMartinky(
        statusHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val allTables = TABLE_REGEX.findAll(statusHtml).toList()
        val targetTables = allTables.filter {
            it.groupValues[1].contains("dcf-table", ignoreCase = true)
        }.ifEmpty { allTables }

        for (tableMatch in targetTables) {
            val tableBody = tableMatch.groupValues[2]
            val theadHtml = THEAD_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            val headers = extractNormalizedHeaders(theadHtml)

            val isSlopesTable = headers.any { it.contains("obtiaznost") || it.contains("far. oznacenie") }
            val isLiftsTable = !isSlopesTable &&
                headers.any { it.contains("kapacit") } &&
                headers.any { it.contains("typ") || it.contains("stav") }
            if (!isSlopesTable && !isLiftsTable) continue

            val rowScope = TBODY_REGEX.find(tableBody)?.groupValues?.getOrNull(1) ?: tableBody
            for (rowMatch in TR_REGEX.findAll(rowScope)) {
                val rowInner = rowMatch.groupValues[2]
                val thName = TH_REGEX.find(rowInner)?.groupValues?.getOrNull(1)?.let(::plainText)
                val cells = TD_REGEX.findAll(rowInner).toList()

                val rawName: String
                val dataCells: List<MatchResult>
                if (!thName.isNullOrEmpty()) {
                    rawName = thName
                    dataCells = cells
                } else {
                    if (cells.size < 2) continue
                    rawName = plainText(cells[0].groupValues[2])
                    dataCells = cells.drop(1)
                }
                if (rawName.isEmpty() || dataCells.isEmpty()) continue

                val statusCellHtml = dataCells.firstOrNull {
                    extractAttr(it.groupValues[1], ATTR_DATA_LABEL_REGEX)
                        ?.let(::normalizeAscii) == "stav"
                }?.groupValues?.getOrNull(2) ?: dataCells.last().groupValues[2]
                val status = parseMartinkyStatus(statusCellHtml)
                val lengthM = dataCells.firstOrNull()?.groupValues?.getOrNull(2)?.let(::parsePositiveInt)

                if (isSlopesTable) {
                    val diffText = dataCells.firstOrNull {
                        extractAttr(it.groupValues[1], ATTR_DATA_LABEL_REGEX)
                            ?.let(::normalizeAscii) == "obtiaznost"
                    }?.groupValues?.getOrNull(2)?.let(::plainText)
                        ?: dataCells.getOrNull(1)?.groupValues?.getOrNull(2)?.let(::plainText)
                    val colorText = dataCells.firstOrNull {
                        extractAttr(it.groupValues[1], ATTR_DATA_LABEL_REGEX)
                            ?.let(::normalizeAscii)
                            ?.contains("far") == true
                    }?.groupValues?.getOrNull(2)?.let(::plainText)
                        ?: dataCells.getOrNull(5)?.groupValues?.getOrNull(2)?.let(::plainText)

                    val difficulty = parseSlovakDifficulty(diffText) ?: parseSlovakDifficulty(colorText)

                    facilities.add(
                        LiveFacilityStatus(
                            name = rawName,
                            kind = OsmFeatureKind.PISTE,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            difficultyTag = difficulty,
                            lengthMeters = lengthM
                        )
                    )
                } else {
                    facilities.add(
                        LiveFacilityStatus(
                            name = rawName,
                            kind = OsmFeatureKind.AERIALWAY,
                            status = status,
                            updatedAtEpochMs = fetchedAtEpochMs,
                            sourceName = providerName,
                            lengthMeters = lengthM
                        )
                    )
                }
            }
        }

        val (minSnow, maxSnow) = MARTINKY_SNOW_REGEX.find(statusHtml)?.groupValues?.getOrNull(1)
            ?.let { parseSnowDepthRangeMeters("$it cm") }
            ?: (null to null)

        return ParsedSlovakResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun parseMartinkyStatus(cellHtml: String): OperationalStatus {
        val trimmed = plainText(cellHtml)
        return when {
            cellHtml.contains("🟢") || trimmed.contains("🟢") -> OperationalStatus.OPEN
            cellHtml.contains("🔴") || trimmed.contains("🔴") -> OperationalStatus.CLOSED
            else -> parseSlovakStatus(trimmed)
        }
    }

    // 8. ORAVA SNOW (oravasnow.sk Elementor loop items)
    private fun parseOravaSnow(
        statusHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        for (itemMatch in ORAVA_ITEM_START_REGEX.findAll(statusHtml)) {
            val itemClasses = itemMatch.groupValues[1].lowercase(Locale.ROOT)
            if (itemClasses.contains("type-atrakcia") || itemClasses.contains("type-bezky")) continue

            val nextStart = ORAVA_ITEM_START_REGEX.find(statusHtml, itemMatch.range.last + 1)?.range?.first
                ?: statusHtml.length
            val itemSlice = statusHtml.substring(itemMatch.range.first, nextStart)
            val normSlice = normalizeAscii(plainText(itemSlice))
            if (normSlice.contains("snowtubing") || normSlice.contains("bezkarsk")) continue

            val isLift = itemClasses.contains("type-lanovka")
            val isSlope = itemClasses.contains("type-zjazdovka") || (!isLift && itemSlice.contains("narocnost", ignoreCase = true))

            if (isLift) {
                val name = ORAVA_LIFT_TITLE_REGEX.find(itemSlice)?.groupValues?.getOrNull(1)?.let(::plainText).orEmpty()
                if (name.isEmpty()) continue
                val status = parseOravaLiftStatus(itemSlice)
                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        kind = OsmFeatureKind.AERIALWAY,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName
                    )
                )
            } else if (isSlope) {
                var slopeName: String? = null
                var difficultyText: String? = null
                var conditionText: String? = null

                val widgetMatches = ORAVA_WIDGET_START_REGEX.findAll(itemSlice).toList()
                for (wIdx in widgetMatches.indices) {
                    val wMatch = widgetMatches[wIdx]
                    val wClasses = wMatch.groupValues[1].lowercase(Locale.ROOT)
                    if (!wClasses.contains("elementor-widget-text-editor")) continue
                    val wEnd = widgetMatches.getOrNull(wIdx + 1)?.range?.first ?: itemSlice.length
                    val wBody = itemSlice.substring(wMatch.range.last + 1, wEnd)
                    val inner = ORAVA_TEXT_CONTAINER_REGEX.find(wBody)?.groupValues?.getOrNull(1)
                        ?: wBody.substringBefore("</div>")
                    val text = plainText(inner)
                    if (text.isEmpty()) continue

                    when {
                        wClasses.contains("narocnost") -> difficultyText = text
                        wClasses.contains("podmienky") -> conditionText = text
                        slopeName == null -> slopeName = text
                    }
                }

                val name = slopeName?.takeIf { it.isNotEmpty() } ?: continue
                val difficulty = parseSlovakDifficulty(difficultyText)
                val condNorm = normalizeAscii(conditionText.orEmpty())
                val snowGrade = parseSnowConditionGrade(conditionText)

                var snowDepthM: Float? = null
                var lengthM: Int? = null
                for (iconTextMatch in ORAVA_ICON_LIST_TEXT_REGEX.findAll(itemSlice)) {
                    val text = plainText(iconTextMatch.groupValues[1])
                    if (snowDepthM == null) {
                        val (sMin, _) = parseSnowDepthRangeMeters(text)
                        if (sMin != null) snowDepthM = sMin
                    }
                    if (lengthM == null && !text.contains("cm", ignoreCase = true)) {
                        lengthM = extractLengthMeters(text)
                    }
                }

                val status = when {
                    condNorm.contains("mimo prevadzky") || condNorm.contains("zatvoren") -> OperationalStatus.CLOSED
                    condNorm.contains("velmi dobr") ||
                        condNorm.contains("dobr") ||
                        condNorm.contains("obmedzen") ||
                        condNorm.contains("v prevadzke") ||
                        condNorm.contains("otvoren") -> OperationalStatus.OPEN
                    else -> parseSlovakStatus(conditionText)
                }

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        kind = OsmFeatureKind.PISTE,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        snowDepthMeters = snowDepthM,
                        snowConditionGrade = snowGrade,
                        difficultyTag = difficulty,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        return ParsedSlovakResult(facilities = facilities)
    }

    private fun parseOravaLiftStatus(itemSlice: String): OperationalStatus {
        val widgetMatches = ORAVA_WIDGET_START_REGEX.findAll(itemSlice).toList()
        for (wIdx in widgetMatches.indices) {
            val wMatch = widgetMatches[wIdx]
            val wClasses = wMatch.groupValues[1].lowercase(Locale.ROOT)
            if (wClasses.contains("prevadzka")) {
                val wEnd = widgetMatches.getOrNull(wIdx + 1)?.range?.first ?: itemSlice.length
                val wBody = itemSlice.substring(wMatch.range.last + 1, wEnd)
                val inner = ORAVA_TEXT_CONTAINER_REGEX.find(wBody)?.groupValues?.getOrNull(1)
                    ?: wBody.substringBefore("</div>")
                val parsed = parseSlovakStatus(plainText(inner))
                if (parsed != OperationalStatus.UNKNOWN) return parsed
            }
        }
        val norm = normalizeAscii(plainText(itemSlice))
        return when {
            norm.contains("mimo prevadzky") -> OperationalStatus.CLOSED
            norm.contains("v prevadzke") -> OperationalStatus.OPEN
            else -> OperationalStatus.UNKNOWN
        }
    }

    // 9. SNOWLAND VALČIANSKA DOLINA (snowland.sk)
    private fun parseValcianska(
        statusHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        val (minSnow, maxSnow) = VALCIANSKA_SNOW_REGEX.find(statusHtml)?.groupValues?.getOrNull(1)
            ?.let { parseSnowDepthRangeMeters(plainText(it)) }
            ?: (null to null)

        for (rowMatch in VALCIANSKA_ROW_REGEX.findAll(statusHtml)) {
            val rowHtml = rowMatch.groupValues[1]
            if (rowHtml.contains("status-wrapper", ignoreCase = true) ||
                normalizeAscii(rowHtml).contains("okolie strediska")
            ) {
                continue
            }

            val rawTitle = VALCIANSKA_TITLE_REGEX.find(rowHtml)?.groupValues?.getOrNull(1)
                ?.let(::plainText)
                ?.takeIf { it.isNotEmpty() }
                ?: continue

            val openMatch = VALCIANSKA_OPEN_REGEX.find(rowHtml) ?: continue
            val openClasses = openMatch.groupValues[1].lowercase(Locale.ROOT)
            val openText = plainText(openMatch.groupValues[2])
            val status = parseValcianskaStatus(openText, openClasses)

            val refMatch = REF_DASH_NAME_REGEX.find(rawTitle)
            val ref = refMatch?.groupValues?.getOrNull(1)?.trim()
            val cleanName = refMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: rawTitle
            val lengthM = VALCIANSKA_LENGTH_REGEX.find(rowHtml)?.groupValues?.getOrNull(1)?.let(::parsePositiveInt)

            val diffMatch = VALCIANSKA_DIFF_REGEX.find(rowHtml)
            if (diffMatch != null) {
                val diffClasses = diffMatch.groupValues[1].lowercase(Locale.ROOT)
                val diffText = plainText(diffMatch.groupValues[2])
                val difficulty = when {
                    diffClasses.contains("difficulty-1") -> "easy"
                    diffClasses.contains("difficulty-2") -> "intermediate"
                    diffClasses.contains("difficulty-3") -> "advanced"
                    else -> parseSlovakDifficulty(diffText)
                }
                facilities.add(
                    LiveFacilityStatus(
                        name = cleanName,
                        ref = ref,
                        kind = OsmFeatureKind.PISTE,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        difficultyTag = difficulty,
                        lengthMeters = lengthM
                    )
                )
            } else if (rowHtml.contains("capacity-wrapper", ignoreCase = true)) {
                facilities.add(
                    LiveFacilityStatus(
                        name = cleanName,
                        ref = ref,
                        kind = OsmFeatureKind.AERIALWAY,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        return ParsedSlovakResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun parseValcianskaStatus(text: String, classes: String): OperationalStatus {
        val fromText = parseSlovakStatus(text)
        if (fromText != OperationalStatus.UNKNOWN) return fromText
        return when {
            classes.contains("open-wrapper-1") -> OperationalStatus.OPEN
            classes.contains("open-wrapper-2") -> OperationalStatus.CLOSED
            else -> OperationalStatus.UNKNOWN
        }
    }

    // 10. SKI TELGÁRT (telgartresort.sk Webflow CMS)
    private fun parseTelgart(
        statusHtml: String,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()

        val (minSnow, maxSnow) = TELGART_SNOW_REGEX.find(statusHtml)?.groupValues?.getOrNull(1)
            ?.let { parseSnowDepthRangeMeters("$it cm") }
            ?: (null to null)

        val panelMatches = TELGART_PANEL_REGEX.findAll(statusHtml).toList()
        for (idx in panelMatches.indices) {
            val panelMatch = panelMatches[idx]
            val panelName = panelMatch.groupValues[1].lowercase(Locale.ROOT)
            val panelKind = when (panelName) {
                "zjazdovky" -> OsmFeatureKind.PISTE
                "vleky" -> OsmFeatureKind.AERIALWAY
                else -> continue
            }
            val panelEnd = panelMatches.getOrNull(idx + 1)?.range?.first ?: statusHtml.length
            val panelSlice = statusHtml.substring(panelMatch.range.first, panelEnd)

            val rowMatches = TELGART_ROW_START_REGEX.findAll(panelSlice).toList()
            for (rIdx in rowMatches.indices) {
                val rowStart = rowMatches[rIdx]
                val rowEnd = rowMatches.getOrNull(rIdx + 1)?.range?.first ?: panelSlice.length
                val rowSlice = panelSlice.substring(rowStart.range.first, rowEnd)

                val name = TELGART_NAME_REGEX.find(rowSlice)?.groupValues?.getOrNull(1)
                    ?.let(::plainText)
                    ?.takeIf { it.isNotEmpty() }
                    ?: continue

                val lengthM = TELGART_LENGTH_REGEX.find(rowSlice)?.groupValues?.getOrNull(1)
                    ?.let(::parsePositiveInt)

                val statusStart = TELGART_STATUS_START_REGEX.find(rowSlice)
                val statusBlock = if (statusStart != null) {
                    rowSlice.substring(statusStart.range.last + 1)
                } else {
                    rowSlice
                }
                val status = parseTelgartStatus(statusBlock)

                val difficulty = if (panelKind == OsmFeatureKind.PISTE) {
                    val attrDiff = extractAttr(rowStart.groupValues[1] + " " + rowStart.groupValues[2], ATTR_DATA_DIFFICULTY_REGEX)
                    val textDiff = TELGART_DIFF_TEXT_REGEX.find(rowSlice)?.groupValues?.getOrNull(1)?.let(::plainText)
                    parseSlovakDifficulty(attrDiff ?: textDiff)
                } else {
                    null
                }

                facilities.add(
                    LiveFacilityStatus(
                        name = name,
                        kind = panelKind,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        difficultyTag = difficulty,
                        lengthMeters = lengthM
                    )
                )
            }
        }

        return ParsedSlovakResult(
            facilities = facilities,
            minSnowDepthMeters = minSnow,
            maxSnowDepthMeters = maxSnow
        )
    }

    private fun parseTelgartStatus(statusBlock: String): OperationalStatus {
        val badges = TELGART_BADGE_REGEX.findAll(statusBlock).toList()
        if (badges.isNotEmpty()) {
            val hasVisibleOpen = badges.any { match ->
                val cls = match.groupValues[1].lowercase(Locale.ROOT)
                !cls.contains("is-closed") && !cls.contains("w-condition-invisible")
            }
            if (hasVisibleOpen) return OperationalStatus.OPEN

            val hasVisibleClosed = badges.any { match ->
                val cls = match.groupValues[1].lowercase(Locale.ROOT)
                cls.contains("is-closed") && !cls.contains("w-condition-invisible")
            }
            if (hasVisibleClosed) return OperationalStatus.CLOSED

            val visibleText = badges.firstOrNull { !it.groupValues[1].contains("w-condition-invisible", ignoreCase = true) }
                ?.groupValues?.getOrNull(2)?.let(::plainText)
            if (!visibleText.isNullOrEmpty()) {
                val parsed = parseSlovakStatus(visibleText)
                if (parsed != OperationalStatus.UNKNOWN) return parsed
            }
        }
        return parseSlovakStatus(plainText(statusBlock))
    }

    // 11. VRÁTNA MALÁ FATRA (holidayinfo.sk 3-sector pages: Paseky, Chleb, Poludňový grúň)
    fun parseVratnaHolidayInfo(
        pasekyHtml: String?,
        chlebHtml: String?,
        poludnovyGrunHtml: String?,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> = parseResort(
        key = SlovakHtmlResortKey.VRATNA,
        statusPayload = pasekyHtml.orEmpty(),
        snowPayload = poludnovyGrunHtml,
        liftsPayload = chlebHtml,
        sourceName = SlovakHtmlResortKey.VRATNA.providerName,
        fetchedAtEpochMs = fetchedAtEpochMs
    )

    private fun parseVratnaSectors(
        pasekyHtml: String?,
        chlebHtml: String?,
        poludnovyGrunHtml: String?,
        providerName: String,
        fetchedAtEpochMs: Long
    ): ParsedSlovakResult {
        val facilities = ArrayList<LiveFacilityStatus>()
        val seenKeys = HashSet<Triple<OsmFeatureKind, String?, String>>()
        var overallMinSnow: Float? = null
        var overallMaxSnow: Float? = null

        val sectorPayloads = listOfNotNull(pasekyHtml, chlebHtml, poludnovyGrunHtml)
            .filter { it.isNotBlank() }

        for (sectorHtml in sectorPayloads) {
            val (sectorMinSnow, sectorMaxSnow) = VRATNA_SNOW_REGEX.find(sectorHtml)
                ?.groupValues
                ?.getOrNull(1)
                ?.let { parseSnowDepthRangeMeters(it) }
                ?: (null to null)

            if (sectorMinSnow != null) {
                overallMinSnow = overallMinSnow?.let { minOf(it, sectorMinSnow) } ?: sectorMinSnow
            }
            if (sectorMaxSnow != null) {
                overallMaxSnow = overallMaxSnow?.let { maxOf(it, sectorMaxSnow) } ?: sectorMaxSnow
            }

            val itemMatches = VRATNA_ITEM_START_REGEX.findAll(sectorHtml).toList()
            for (idx in itemMatches.indices) {
                val itemMatch = itemMatches[idx]
                val objType = itemMatch.groupValues[2].lowercase(Locale.ROOT)
                val kind = when (objType) {
                    "downhill" -> OsmFeatureKind.PISTE
                    "lift" -> OsmFeatureKind.AERIALWAY
                    else -> continue
                }

                val nextStart = itemMatches.getOrNull(idx + 1)?.range?.first ?: sectorHtml.length
                val rawSlice = sectorHtml.substring(itemMatch.range.last + 1, nextStart)
                val beforeCloseDiv = rawSlice.substringBefore("</div>")
                val tableEndIdx = rawSlice.indexOf("</table>", ignoreCase = true)
                val itemBody = if (tableEndIdx >= 0 && !beforeCloseDiv.contains("</table>", ignoreCase = true)) {
                    rawSlice.substring(0, tableEndIdx + 8)
                } else {
                    beforeCloseDiv
                }

                val tableStartIdx = itemBody.indexOf("<table", ignoreCase = true)
                val headerSlice = if (tableStartIdx >= 0) itemBody.substring(0, tableStartIdx) else itemBody

                var rawTitle: String? = null
                var difficulty: String? = null

                for (spanMatch in VRATNA_SPAN_REGEX.findAll(headerSlice)) {
                    val spanAttrs = spanMatch.groupValues[1]
                    val spanInner = spanMatch.groupValues[2]
                    if (kind == OsmFeatureKind.PISTE && difficulty == null) {
                        val classAttr = extractAttr(spanAttrs, ATTR_CLASS_REGEX)
                        if (classAttr != null) {
                            difficulty = parseVratnaDifficultyClass(classAttr)
                        }
                    }
                    if (rawTitle == null) {
                        val text = plainText(spanInner)
                        if (text.isNotEmpty()) {
                            rawTitle = text
                        }
                    }
                }

                val title = rawTitle?.takeIf { it.isNotEmpty() } ?: continue
                val refMatch = REF_DASH_NAME_REGEX.find(title)
                val ref = refMatch?.groupValues?.getOrNull(1)?.trim()
                val cleanName = refMatch?.groupValues?.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: title

                val dedupKey = Triple(kind, ref?.let(::normalizeAscii), normalizeAscii(cleanName))
                if (!seenKeys.add(dedupKey)) continue

                var lengthMeters: Int? = null
                var status = OperationalStatus.UNKNOWN

                for (rowMatch in TR_REGEX.findAll(itemBody)) {
                    val rowInner = rowMatch.groupValues[2]
                    val thKey = TH_REGEX.find(rowInner)?.groupValues?.getOrNull(1)
                        ?.let(::plainText)
                        ?.let(::normalizeAscii)
                        .orEmpty()
                    val tdVal = TD_REGEX.find(rowInner)?.groupValues?.getOrNull(2)
                        ?.let(::plainText)
                        .orEmpty()
                    if (thKey.isEmpty() || tdVal.isEmpty()) continue

                    when {
                        thKey.contains("dlzk") -> {
                            lengthMeters = extractLengthMeters(tdVal) ?: parsePositiveInt(tdVal)
                        }
                        thKey.contains("prevadzk") || thKey.contains("stav") -> {
                            status = parseSlovakStatus(tdVal)
                        }
                    }
                }

                val slopeSnowDepth = if (kind == OsmFeatureKind.PISTE && status == OperationalStatus.OPEN) {
                    sectorMaxSnow ?: sectorMinSnow
                } else {
                    null
                }

                facilities.add(
                    LiveFacilityStatus(
                        name = cleanName,
                        ref = ref,
                        kind = kind,
                        status = status,
                        updatedAtEpochMs = fetchedAtEpochMs,
                        sourceName = providerName,
                        snowDepthMeters = slopeSnowDepth,
                        difficultyTag = difficulty,
                        lengthMeters = lengthMeters
                    )
                )
            }
        }

        return ParsedSlovakResult(
            facilities = facilities,
            minSnowDepthMeters = overallMinSnow,
            maxSnowDepthMeters = overallMaxSnow
        )
    }

    private fun parseVratnaDifficultyClass(classAttr: String): String? {
        val tokens = classAttr.lowercase(Locale.ROOT)
            .split(WHITESPACE_REGEX)
            .filter { it.isNotEmpty() }
            .toSet()
        return when {
            "easy-medium" in tokens || "medium" in tokens -> "intermediate"
            "easy" in tokens -> "easy"
            "difficult" in tokens || "hard" in tokens -> "advanced"
            else -> null
        }
    }

    // Shared pure-Kotlin helpers
    internal fun parseSlovakStatus(rawText: String?): OperationalStatus {
        val trimmed = rawText?.trim().orEmpty()
        if (trimmed.isEmpty()) return OperationalStatus.UNKNOWN
        val norm = normalizeAscii(trimmed)
        return when {
            norm.contains("vietor") || norm.contains("vitr") || norm.contains("wind") -> OperationalStatus.WIND_HOLD
            norm.contains("planov") || norm.contains("priprav") || norm.contains("schedul") -> OperationalStatus.SCHEDULED
            norm.contains("mimo prevadzky") ||
                norm.contains("mimo provoz") ||
                norm.contains("zatvoren") ||
                norm.contains("uzavren") ||
                norm.contains("closed") -> OperationalStatus.CLOSED
            norm.contains("v prevadzke") ||
                norm.contains("v provozu") ||
                norm.contains("otvoren") ||
                norm.contains("otevren") ||
                norm.contains("open") -> OperationalStatus.OPEN
            else -> LiftieAndResortStatusParser.parseOperationalStatus(trimmed)
        }
    }

    internal fun parseSlovakDifficulty(rawText: String?): String? {
        val norm = normalizeAscii(rawText.orEmpty())
        if (norm.isEmpty()) return null
        return when {
            norm.contains("freeride") -> "freeride"
            norm.contains("velmi lahk") || norm.contains("novice") -> "novice"
            norm.contains("stredne lahk") -> "easy"
            norm.contains("stredne tazk") || norm.contains("stredne tezk") -> "intermediate"
            norm.contains("tazk") || norm.contains("tezk") ||
                norm.contains("ciern") || norm.contains("cern") || norm.contains("black") ||
                norm.contains("hard") || norm.contains("expert") || norm.contains("advanced") -> "advanced"
            norm.contains("stredn") || norm.contains("cerven") || norm.contains("medium") ||
                norm.contains("intermediate") -> "intermediate"
            norm.contains("lahk") || norm.contains("lehk") || norm.contains("modr") ||
                norm.contains("easy") -> "easy"
            norm.contains("narocna") || norm.contains("narocny") || norm.contains("narocne") ||
                (norm.contains("difficult") && !norm.contains("difficulty")) -> "advanced"
            else -> null
        }
    }

    internal fun parseSnowConditionGrade(rawText: String?): SnowConditionGrade? {
        val norm = normalizeAscii(rawText.orEmpty())
        if (norm.isEmpty()) return null
        return when {
            norm.contains("velmi dobr") || norm.contains("very good") -> SnowConditionGrade.VERY_GOOD
            norm.contains("dobr") || norm.contains("good") -> SnowConditionGrade.GOOD
            norm.contains("obmedz") || norm.contains("omezen") || norm.contains("limited") -> SnowConditionGrade.LIMITED
            norm.contains("nevhod") || norm.contains("unsuitable") -> SnowConditionGrade.UNSUITABLE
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
                return (minOf(a, b) / 100f) to (maxOf(a, b) / 100f)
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

    private fun sliceByStartPattern(text: String, startRegex: Regex): List<String> {
        val starts = startRegex.findAll(text).toList()
        if (starts.isEmpty()) return emptyList()
        val slices = ArrayList<String>(starts.size)
        for (i in starts.indices) {
            val from = starts[i].range.first
            val to = starts.getOrNull(i + 1)?.range?.first ?: text.length
            slices.add(text.substring(from, to))
        }
        return slices
    }

    private fun extractNormalizedHeaders(tableHtml: String): List<String> =
        TH_REGEX.findAll(tableHtml)
            .map { normalizeAscii(plainText(it.groupValues[1])) }
            .filter { it.isNotEmpty() }
            .toList()

    private fun extractAttr(fragment: String, regex: Regex): String? =
        regex.find(fragment)?.groupValues?.getOrNull(1)
            ?.let(TmrResortStatusParser::decodeHtmlEntities)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun extractLengthMeters(rawText: String): Int? {
        val match = LENGTH_METERS_REGEX.find(rawText) ?: return null
        val digits = match.groupValues[1].replace(" ", "")
        return digits.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun plainText(html: String): String =
        TmrResortStatusParser.extractPlainText(html)

    private fun parsePositiveInt(html: String): Int? {
        val clean = plainText(html).replace(" ", "")
        return INTEGER_REGEX.find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun normalizeAscii(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return WHITESPACE_REGEX.replace(ascii.lowercase(Locale.ROOT), " ").trim()
    }

    private fun JsonObject.firstNonBlankString(vararg keys: String): String? {
        for (key in keys) {
            val value = (this[key] as? JsonPrimitive)?.content?.trim()
            if (!value.isNullOrEmpty() && !value.equals("null", ignoreCase = true)) {
                return value
            }
        }
        return null
    }
}
