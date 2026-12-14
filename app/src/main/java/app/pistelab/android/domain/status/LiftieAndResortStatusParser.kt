package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Pure-Kotlin multi-format JSON parser for ski resort operational status feeds (zero `android.*` imports).
 *
 * Supports:
 * 1. **Standard Liftie JSON** (`{"name":..., "lifts":{"status":{"Lift A":"open|closed|hold|scheduled"}}, "timestamp":...}`)
 * 2. **Generic PisteLab / Open Resort JSON** (`{"resort":..., "updatedAt":..., "lifts":[...], "pistes":[...]}`)
 * 3. **Czech / EU Public Data Hub JSON** (e.g. SkiResort Černá Hora – Pec style JSON objects or arrays
 *    with `lanovky`/`vleky`/`sjezdovky` or typed items carrying `provoz`/`stav`/`operation`/`isOpen` flags).
 */
object LiftieAndResortStatusParser {

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val DIACRITICS_REGEX = Regex("""\p{InCombiningDiacriticalMarks}+""")
    private val WIND_HINT_REGEX = Regex("""\b(wind|gust|storm|vietor|vitr|vichr|sturm|vent|vento|wiatr)\b""")

    fun parse(
        rawJson: String,
        fallbackResortName: String = "",
        providerNameHint: String? = null,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty live status JSON payload"))
        }

        val rootElement = runCatching { lenientJson.parseToJsonElement(trimmed) }
            .getOrElse { return Result.failure(it) }

        return when (rootElement) {
            is JsonObject -> parseRootObject(
                root = rootElement,
                fallbackResortName = fallbackResortName,
                providerNameHint = providerNameHint,
                fetchedAtEpochMs = fetchedAtEpochMs
            )
            is JsonArray -> parseRootArray(
                array = rootElement,
                fallbackResortName = fallbackResortName,
                providerNameHint = providerNameHint,
                fetchedAtEpochMs = fetchedAtEpochMs
            )
            else -> Result.failure(IllegalArgumentException("Expected JSON object or array"))
        }
    }

    private fun parseRootObject(
        root: JsonObject,
        fallbackResortName: String,
        providerNameHint: String?,
        fetchedAtEpochMs: Long
    ): Result<ResortLiveStatusSnapshot> {
        val resortName = root.firstNonBlankString("resort", "resortName", "name", "area", "stredisko")
            ?: fallbackResortName
        val provider = root.firstNonBlankString("provider", "source", "sourceName")
            ?: providerNameHint
        val updatedAtMs = parseTimestampEpochMs(
            root["updatedAt"] ?: root["timestamp"] ?: root["updated"] ?: root["lastUpdated"]
        ) ?: fetchedAtEpochMs

        val facilities = ArrayList<LiveFacilityStatus>()

        // Format 1: Standard Liftie JSON -> lifts.status map (+ optional trails/pistes status map)
        val liftsElem = root["lifts"]
        if (liftsElem is JsonObject) {
            val statusMap = liftsElem["status"] as? JsonObject
            if (statusMap != null) {
                val liftieProvider = provider ?: "Liftie"
                for ((liftName, statusVal) in statusMap) {
                    val cleanName = liftName.trim()
                    if (cleanName.isEmpty()) continue
                    val rawStatus = (statusVal as? JsonPrimitive)?.content
                    val parsedStatus = parseOperationalStatus(rawStatus)
                    facilities.add(
                        LiveFacilityStatus(
                            name = cleanName,
                            ref = extractLeadingRef(cleanName),
                            kind = OsmFeatureKind.AERIALWAY,
                            status = parsedStatus,
                            updatedAtEpochMs = updatedAtMs,
                            sourceName = liftieProvider
                        )
                    )
                }
            }
        } else if (liftsElem is JsonArray) {
            parseFacilityArray(
                array = liftsElem,
                defaultKind = OsmFeatureKind.AERIALWAY,
                defaultUpdatedAtMs = updatedAtMs,
                sourceName = provider,
                out = facilities
            )
        }

        // Optional Liftie-style or generic piste/trail map or arrays
        val pisteCollectionKeys = listOf("pistes", "trails", "runs", "slopes", "sjezdovky", "zjazdovky")
        for (key in pisteCollectionKeys) {
            val elem = root[key] ?: continue
            when (elem) {
                is JsonArray -> parseFacilityArray(
                    array = elem,
                    defaultKind = OsmFeatureKind.PISTE,
                    defaultUpdatedAtMs = updatedAtMs,
                    sourceName = provider,
                    out = facilities
                )
                is JsonObject -> {
                    val mapObj = (elem["status"] as? JsonObject) ?: elem
                    for ((pisteName, valElem) in mapObj) {
                        val prim = valElem as? JsonPrimitive ?: continue
                        val cleanName = pisteName.trim()
                        if (cleanName.isEmpty()) continue
                        facilities.add(
                            LiveFacilityStatus(
                                name = cleanName,
                                ref = extractLeadingRef(cleanName),
                                kind = OsmFeatureKind.PISTE,
                                status = parseOperationalStatus(prim.content),
                                updatedAtEpochMs = updatedAtMs,
                                sourceName = provider
                            )
                        )
                    }
                }
                else -> Unit
            }
        }

        // Czech / EU Data Hub lift array aliases ("lanovky", "vleky", "cableways", "aerialways")
        val extraLiftKeys = listOf("lanovky", "vleky", "cableways", "aerialways")
        for (key in extraLiftKeys) {
            val arr = root[key] as? JsonArray ?: continue
            parseFacilityArray(
                array = arr,
                defaultKind = OsmFeatureKind.AERIALWAY,
                defaultUpdatedAtMs = updatedAtMs,
                sourceName = provider,
                out = facilities
            )
        }

        // Mixed typed arrays ("facilities", "items", "data")
        val mixedArrayKeys = listOf("facilities", "items", "data")
        for (key in mixedArrayKeys) {
            val arr = root[key] as? JsonArray ?: continue
            parseFacilityArray(
                array = arr,
                defaultKind = null,
                defaultUpdatedAtMs = updatedAtMs,
                sourceName = provider,
                out = facilities
            )
        }

        if (facilities.isEmpty()) {
            return Result.failure(IllegalArgumentException("No recognizable lift or piste status entries found"))
        }

        return Result.success(
            buildSnapshot(
                resortName = resortName,
                fetchedAtEpochMs = updatedAtMs,
                providerName = provider,
                isLiveOperatorFeed = true,
                facilities = facilities
            )
        )
    }

    private fun parseRootArray(
        array: JsonArray,
        fallbackResortName: String,
        providerNameHint: String?,
        fetchedAtEpochMs: Long
    ): Result<ResortLiveStatusSnapshot> {
        val facilities = ArrayList<LiveFacilityStatus>(array.size)
        parseFacilityArray(
            array = array,
            defaultKind = null,
            defaultUpdatedAtMs = fetchedAtEpochMs,
            sourceName = providerNameHint,
            out = facilities
        )
        if (facilities.isEmpty()) {
            return Result.failure(IllegalArgumentException("JSON array contained no recognizable facilities"))
        }
        return Result.success(
            buildSnapshot(
                resortName = fallbackResortName,
                fetchedAtEpochMs = fetchedAtEpochMs,
                providerName = providerNameHint,
                isLiveOperatorFeed = true,
                facilities = facilities
            )
        )
    }

    private fun parseFacilityArray(
        array: JsonArray,
        defaultKind: OsmFeatureKind?,
        defaultUpdatedAtMs: Long,
        sourceName: String?,
        out: MutableList<LiveFacilityStatus>
    ) {
        for (elem in array) {
            val obj = elem as? JsonObject ?: continue
            val name = obj.firstNonBlankString("name", "nazev", "title", "label", "pisteName", "liftName")
                ?: continue
            val ref = obj.firstNonBlankString("ref", "code", "cislo", "number", "shortCode")
                ?: extractLeadingRef(name)

            val inferredKind = inferKind(obj, defaultKind) ?: continue

            val reason = obj.firstNonBlankString("reason", "reasonMessage", "message", "note", "poznamka", "statusText")
            val rawStatusText = obj.firstNonBlankString("status", "stav", "state", "provoz", "operationStatus")
            val openFlag = extractBooleanOperationFlag(obj)
            val status = parseOperationalStatus(
                rawStatus = rawStatusText,
                isOpenFlag = openFlag,
                reasonHint = reason
            )
            val itemUpdatedMs = parseTimestampEpochMs(obj["updatedAt"] ?: obj["timestamp"])
                ?: defaultUpdatedAtMs

            out.add(
                LiveFacilityStatus(
                    name = name,
                    ref = ref,
                    kind = inferredKind,
                    status = status,
                    reasonMessage = reason,
                    updatedAtEpochMs = itemUpdatedMs,
                    sourceName = sourceName
                )
            )
        }
    }

    private fun inferKind(obj: JsonObject, defaultKind: OsmFeatureKind?): OsmFeatureKind? {
        if (defaultKind != null) return defaultKind
        val rawType = obj.firstNonBlankString("kind", "type", "typ", "category", "facilityType")
            ?.let(::normalizeForKeyword)
            ?: return null

        return when {
            rawType.contains("lift") ||
                rawType.contains("aerialway") ||
                rawType.contains("lanovk") ||
                rawType.contains("vlek") ||
                rawType.contains("gondol") ||
                rawType.contains("chair") ||
                rawType.contains("cable") ||
                rawType.contains("tbar") ||
                rawType.contains("carpet") -> OsmFeatureKind.AERIALWAY

            rawType.contains("piste") ||
                rawType.contains("slope") ||
                rawType.contains("trail") ||
                rawType.contains("run") ||
                rawType.contains("sjezdovk") ||
                rawType.contains("zjazdovk") ||
                rawType.contains("downhill") -> OsmFeatureKind.PISTE

            else -> null
        }
    }

    private fun extractBooleanOperationFlag(obj: JsonObject): Boolean? {
        val flagKeys = listOf("isOpen", "open", "inOperation", "operation", "operating", "vProvozu", "active")
        for (key in flagKeys) {
            val prim = obj[key] as? JsonPrimitive ?: continue
            prim.booleanOrNull?.let { return it }
            prim.intOrNull?.let { num ->
                if (num == 1) return true
                if (num == 0) return false
            }
            val content = prim.content.trim().lowercase(Locale.ROOT)
            when (content) {
                "true", "1", "yes", "ano", "on" -> return true
                "false", "0", "no", "ne", "nie", "off" -> return false
            }
        }
        return null
    }

    /**
     * Normalizes multilingual operational status strings and boolean flags into [OperationalStatus].
     */
    fun parseOperationalStatus(
        rawStatus: String?,
        isOpenFlag: Boolean? = null,
        reasonHint: String? = null
    ): OperationalStatus {
        val normReason = reasonHint?.let(::normalizeForKeyword).orEmpty()
        val normStatus = rawStatus?.let(::normalizeForKeyword).orEmpty()

        val hasWindHint = normStatus.isNotEmpty() && WIND_HINT_REGEX.containsMatchIn(normStatus) ||
            (normReason.isNotEmpty() && WIND_HINT_REGEX.containsMatchIn(normReason))

        if (normStatus.isNotEmpty()) {
            val fromText = when {
                normStatus in WIND_HOLD_TOKENS ||
                    normStatus.contains("wind") ||
                    normStatus.contains("hold") ||
                    normStatus.contains("vitr") ||
                    normStatus.contains("vietor") ||
                    normStatus.contains("sturm") -> OperationalStatus.WIND_HOLD

                normStatus in SCHEDULED_TOKENS ||
                    normStatus.contains("schedul") ||
                    normStatus.contains("prepar") ||
                    normStatus.contains("priprav") ||
                    normStatus.contains("planov") ||
                    normStatus.contains("geplant") -> OperationalStatus.SCHEDULED

                normStatus in CLOSED_TOKENS ||
                    normStatus.contains("mimo provoz") ||
                    normStatus.contains("mimo prevadz") ||
                    normStatus.contains("uzavren") ||
                    normStatus.contains("zatvoren") ||
                    normStatus.contains("closed") ||
                    normStatus.contains("geschloss") ||
                    normStatus.contains("disused") ||
                    normStatus.contains("out of service") ||
                    normStatus.contains("ferme") ||
                    normStatus.contains("chiuso") -> {
                    if (hasWindHint) OperationalStatus.WIND_HOLD else OperationalStatus.CLOSED
                }

                normStatus in OPEN_TOKENS ||
                    normStatus.contains("v provozu") ||
                    normStatus.contains("v prevadz") ||
                    normStatus.contains("otevren") ||
                    normStatus.contains("otvoren") ||
                    normStatus.contains("geoffnet") ||
                    normStatus.contains("open") ||
                    normStatus.contains("operat") -> OperationalStatus.OPEN

                else -> OperationalStatus.UNKNOWN
            }
            if (fromText != OperationalStatus.UNKNOWN) {
                return fromText
            }
        }

        if (isOpenFlag != null) {
            return when {
                isOpenFlag -> OperationalStatus.OPEN
                hasWindHint -> OperationalStatus.WIND_HOLD
                else -> OperationalStatus.CLOSED
            }
        }

        return OperationalStatus.UNKNOWN
    }

    /**
     * Evaluates OSM operational tags (`piste:status`, `aerialway:status`, `disused:aerialway`,
     * `disused:piste:type`) into [OperationalStatus] without fabricating defaults.
     */
    fun parseOsmOperationalTags(
        pisteStatus: String?,
        aerialwayStatus: String?,
        disusedAerialway: String?,
        disusedPisteType: String?
    ): OperationalStatus {
        if (!disusedAerialway.isNullOrBlank() || !disusedPisteType.isNullOrBlank()) {
            return OperationalStatus.CLOSED
        }
        val tagValue = pisteStatus?.takeIf { it.isNotBlank() }
            ?: aerialwayStatus?.takeIf { it.isNotBlank() }
            ?: return OperationalStatus.UNKNOWN
        return parseOperationalStatus(tagValue)
    }

    fun buildSnapshot(
        resortName: String,
        fetchedAtEpochMs: Long,
        providerName: String?,
        isLiveOperatorFeed: Boolean,
        facilities: List<LiveFacilityStatus>,
        summitWindAdvisoryMps: Float? = null,
        isStaleFromCache: Boolean = false
    ): ResortLiveStatusSnapshot {
        val lifts = facilities.filter { it.kind == OsmFeatureKind.AERIALWAY }
        val pistes = facilities.filter { it.kind == OsmFeatureKind.PISTE }
        val openOrActiveSnowDepths = pistes
            .filter { it.status == OperationalStatus.OPEN }
            .mapNotNull { it.snowDepthMeters?.takeIf { d -> d.isFinite() && d > 0f } }
            .ifEmpty {
                pistes.mapNotNull { it.snowDepthMeters?.takeIf { d -> d.isFinite() && d > 0f } }
            }
        val bestCondition = pistes
            .filter { it.status == OperationalStatus.OPEN }
            .mapNotNull { it.snowConditionGrade }
            .minByOrNull { it.rank }
            ?: pistes
                .mapNotNull { it.snowConditionGrade }
                .filter { it != SnowConditionGrade.UNSUITABLE }
                .minByOrNull { it.rank }
            ?: pistes.mapNotNull { it.snowConditionGrade }.minByOrNull { it.rank }
        val maxWaitMin = lifts
            .filter { it.status == OperationalStatus.OPEN }
            .mapNotNull { it.effectiveWaitMinutesForMax?.takeIf { m -> m >= 0 } }
            .maxOrNull()

        return ResortLiveStatusSnapshot(
            resortName = resortName,
            fetchedAtEpochMs = fetchedAtEpochMs,
            providerName = providerName,
            isLiveOperatorFeed = isLiveOperatorFeed,
            openLiftsCount = lifts.count { it.status == OperationalStatus.OPEN },
            totalLiftsCount = lifts.size,
            openPistesCount = pistes.count { it.status == OperationalStatus.OPEN },
            totalPistesCount = pistes.size,
            summitWindAdvisoryMps = summitWindAdvisoryMps,
            facilities = facilities,
            isStaleFromCache = isStaleFromCache,
            maxSnowDepthMeters = openOrActiveSnowDepths.maxOrNull(),
            minSnowDepthMeters = openOrActiveSnowDepths.minOrNull(),
            bestSnowConditionGrade = bestCondition,
            maxWaitTimeMinutes = maxWaitMin
        )
    }

    private fun parseTimestampEpochMs(element: JsonElement?): Long? {
        val prim = element as? JsonPrimitive ?: return null
        prim.longOrNull?.let { raw ->
            if (raw <= 0L) return null
            return if (raw < 10_000_000_000L) raw * 1_000L else raw
        }
        val text = prim.content.trim()
        if (text.isEmpty()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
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

    private fun extractLeadingRef(name: String): String? {
        val match = Regex("""^([A-Za-z]{0,2}\d{1,3}[A-Za-z]?)(?:\s+|[-–—:/])""").find(name.trim())
        return match?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
    }

    private fun normalizeForKeyword(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "")
        return ascii.lowercase(Locale.ROOT)
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private val OPEN_TOKENS = setOf(
        "open", "opened", "operating", "running", "active", "yes", "true", "1", "on", "ok",
        "offen", "geoffnet", "ouvert", "aperto", "abierto", "otvorena", "otvorene", "otvoreny",
        "otevreno", "otevrena", "v provozu", "v prevadzke", "czynny", "otwarty"
    )

    private val CLOSED_TOKENS = setOf(
        "closed", "close", "off", "no", "false", "0", "inactive", "disused", "abandoned", "shut",
        "out of service", "geschlossen", "zu", "ferme", "chiuso", "cerrado", "zatvorena",
        "zatvorene", "uzavreno", "uzavrena", "mimo provoz", "mimo prevadzky", "nieczynny", "zamkniety"
    )

    private val WIND_HOLD_TOKENS = setOf(
        "hold", "wind hold", "windhold", "wind", "weather hold", "weather", "on hold",
        "suspended", "paused", "vitr", "vietor", "sturm", "vent", "vento"
    )

    private val SCHEDULED_TOKENS = setOf(
        "scheduled", "planned", "expected", "preparation", "preparing", "opening soon",
        "planovano", "priprava", "geplant", "prevu"
    )
}
