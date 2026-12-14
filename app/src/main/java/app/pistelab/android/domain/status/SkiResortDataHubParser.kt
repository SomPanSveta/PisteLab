package app.pistelab.android.domain.status

import app.pistelab.android.domain.engine.OsmFeatureKind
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
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for SkiResort ČERNÁ HORA – PEC Data Hub v2 API:
 * - `/api/v2/status` (grouped area objects with `items[]`, or flat status items)
 * - `/api/v2/lifts` (lift metadata including `externalIds.osm[]`, `designation`, elevations, length)
 * - `/api/v2/slopes` (slope metadata including `externalIds.osm[]`, `designation`, `difficulty`, length)
 * - `/api/v2/weather` (area snow depth `snow-depth-min` / `snow-depth-max` in cm converted to SI `m`)
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units (`m` for snow depth, length, elevation).
 */
object SkiResortDataHubParser {

    const val ATTRIBUTION_TEXT: String =
        "Data Hub SkiResort ČERNÁ HORA – PEC · Zdroj dat: www.holidayinfo.cz, (c) Sitour CZ"

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private data class EntityMetadata(
        val id: String,
        val name: String?,
        val ref: String?,
        val difficultyTag: String? = null,
        val lengthMeters: Int? = null,
        val topElevationMeters: Int? = null,
        val baseElevationMeters: Int? = null,
        val osmWayIds: Set<Long> = emptySet()
    )

    private data class RawStatusItem(
        val entityId: String,
        val entityType: String,
        val name: String?,
        val session: String?,
        val status: String?,
        val reason: String?,
        val note: String?,
        val todayHoursText: String?,
        val observedAtEpochMs: Long?
    )

    fun parse(
        target: BuiltInLiveFeedTarget.SkiResortDataHub,
        statusJson: String,
        liftsJson: String?,
        slopesJson: String?,
        weatherJson: String?,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<ResortLiveStatusSnapshot> = parse(
        statusJson = statusJson,
        liftsJson = liftsJson,
        slopesJson = slopesJson,
        weatherJson = weatherJson,
        areaId = target.areaId,
        canonicalName = target.canonicalName,
        fetchedAtEpochMs = fetchedAtEpochMs,
        providerName = target.providerName
    )

    fun parse(
        statusJson: String,
        liftsJson: String?,
        slopesJson: String?,
        weatherJson: String?,
        areaId: String,
        canonicalName: String,
        fetchedAtEpochMs: Long = System.currentTimeMillis(),
        providerName: String = BuiltInLiveFeedTarget.SkiResortDataHub.DEFAULT_PROVIDER_NAME
    ): Result<ResortLiveStatusSnapshot> {
        val trimmedStatus = statusJson.trim()
        if (trimmedStatus.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty SkiResort Data Hub status JSON"))
        }

        val statusRoot = runCatching { lenientJson.parseToJsonElement(trimmedStatus) as? JsonObject }
            .getOrElse { return Result.failure(it) }
            ?: return Result.failure(IllegalArgumentException("Expected JSON object for SkiResort status payload"))

        val targetAreaNormalized = areaId.trim().lowercase(Locale.ROOT)
        val snapshotUpdatedAtMs = parseMetaTimestampMs(statusRoot) ?: fetchedAtEpochMs
        val rawStatusItems = extractAreaStatusItems(statusRoot, targetAreaNormalized)
        if (rawStatusItems.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No lift or slope status items found for area '$areaId'")
            )
        }

        // Deduplicate multiple sessions per entityId (e.g. "day" + "evening"), preferring "day"
        val selectedByEntityId = LinkedHashMap<String, RawStatusItem>()
        for (item in rawStatusItems) {
            val existing = selectedByEntityId[item.entityId]
            if (existing == null) {
                selectedByEntityId[item.entityId] = item
            } else {
                val existingIsDay = existing.session.isNullOrBlank() ||
                    existing.session.equals("day", ignoreCase = true)
                val incomingIsDay = item.session.isNullOrBlank() ||
                    item.session.equals("day", ignoreCase = true)
                if (!existingIsDay && incomingIsDay) {
                    selectedByEntityId[item.entityId] = item
                }
            }
        }

        val liftMetaById = parseMetadataIndex(liftsJson, isSlope = false)
        val slopeMetaById = parseMetadataIndex(slopesJson, isSlope = true)

        val facilities = ArrayList<LiveFacilityStatus>(selectedByEntityId.size)
        for (item in selectedByEntityId.values) {
            val kind = when (item.entityType) {
                "lift" -> OsmFeatureKind.AERIALWAY
                "slope" -> OsmFeatureKind.PISTE
                else -> continue
            }
            val meta = if (kind == OsmFeatureKind.AERIALWAY) {
                liftMetaById[item.entityId]
            } else {
                slopeMetaById[item.entityId]
            }

            val name = meta?.name?.takeIf { it.isNotBlank() }
                ?: item.name?.takeIf { it.isNotBlank() }
                ?: continue
            val ref = meta?.ref ?: extractTrailingIdCode(item.entityId)
            val mappedStatus = mapOperationalStatus(rawStatus = item.status, rawReason = item.reason)
            val reasonMessage = formatReasonMessage(
                rawStatus = item.status,
                rawReason = item.reason,
                note = item.note,
                todayHoursText = item.todayHoursText
            )

            facilities.add(
                LiveFacilityStatus(
                    name = name,
                    ref = ref,
                    kind = kind,
                    status = mappedStatus,
                    reasonMessage = reasonMessage,
                    updatedAtEpochMs = item.observedAtEpochMs ?: snapshotUpdatedAtMs,
                    sourceName = providerName,
                    difficultyTag = meta?.difficultyTag,
                    lengthMeters = meta?.lengthMeters,
                    topElevationMeters = meta?.topElevationMeters,
                    baseElevationMeters = meta?.baseElevationMeters,
                    osmWayIds = meta?.osmWayIds.orEmpty()
                )
            )
        }

        if (facilities.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No valid facilities decoded for SkiResort area '$areaId'")
            )
        }

        val (minSnowMeters, maxSnowMeters) = parseAreaSnowDepthMeters(weatherJson, targetAreaNormalized)
        val baseSnapshot = LiftieAndResortStatusParser.buildSnapshot(
            resortName = canonicalName,
            fetchedAtEpochMs = snapshotUpdatedAtMs,
            providerName = providerName,
            isLiveOperatorFeed = true,
            facilities = facilities
        )

        return Result.success(
            baseSnapshot.copy(
                minSnowDepthMeters = minSnowMeters ?: baseSnapshot.minSnowDepthMeters,
                maxSnowDepthMeters = maxSnowMeters ?: baseSnapshot.maxSnowDepthMeters,
                attributionText = ATTRIBUTION_TEXT
            )
        )
    }

    private fun extractAreaStatusItems(
        root: JsonObject,
        targetAreaNormalized: String
    ): List<RawStatusItem> {
        val dataArray = root["data"] as? JsonArray ?: return emptyList()
        val out = ArrayList<RawStatusItem>()

        for (element in dataArray) {
            val obj = element as? JsonObject ?: continue
            val objArea = obj.firstString("areaId")?.lowercase(Locale.ROOT)
            val nestedItems = obj["items"] as? JsonArray

            if (nestedItems != null) {
                // v2.3.0 grouped-by-area payload: data[].areaId + data[].items[]
                if (objArea != targetAreaNormalized) continue
                for (itemElem in nestedItems) {
                    val itemObj = itemElem as? JsonObject ?: continue
                    parseRawStatusItem(itemObj)?.let(out::add)
                }
            } else {
                // Flat status item payload: data[].areaId + entityId + entityType
                if (objArea != targetAreaNormalized) continue
                parseRawStatusItem(obj)?.let(out::add)
            }
        }
        return out
    }

    private fun parseRawStatusItem(obj: JsonObject): RawStatusItem? {
        val entityType = obj.firstString("entityType", "type")?.lowercase(Locale.ROOT) ?: return null
        if (entityType != "lift" && entityType != "slope") return null
        val entityId = obj.firstString("entityId", "id") ?: return null

        val todayHoursObj = obj["todayHours"] as? JsonObject
        val opens = todayHoursObj?.firstString("opens")
        val closes = todayHoursObj?.firstString("closes")
        val todayHoursText = if (opens != null && closes != null) "$opens–$closes" else null

        val observedAtMs = parseIsoTimestampMs(obj.firstString("observedAt", "confirmedAt", "processedAt"))

        return RawStatusItem(
            entityId = entityId,
            entityType = entityType,
            name = obj.firstString("name"),
            session = obj.firstString("session"),
            status = obj.firstString("status"),
            reason = obj.firstString("reason"),
            note = obj.firstString("note"),
            todayHoursText = todayHoursText,
            observedAtEpochMs = observedAtMs
        )
    }

    private fun parseMetadataIndex(rawJson: String?, isSlope: Boolean): Map<String, EntityMetadata> {
        val trimmed = rawJson?.trim().orEmpty()
        if (trimmed.isEmpty()) return emptyMap()
        val root = runCatching { lenientJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
            ?: return emptyMap()
        val dataArray = root["data"] as? JsonArray ?: return emptyMap()

        val result = HashMap<String, EntityMetadata>(dataArray.size)
        for (elem in dataArray) {
            val obj = elem as? JsonObject ?: continue
            val id = obj.firstString("id", "entityId") ?: continue
            val name = obj.firstString("name")
            val ref = obj.firstString("designation", "code", "ref")
            val lengthMeters = obj.firstPositiveInt("lengthMeters", "inclinedLengthMeters")
            val topElevMeters = obj.firstPositiveInt("topStationElevationMeters", "topElevationMeters")
            val baseElevMeters = obj.firstPositiveInt("bottomStationElevationMeters", "bottomElevationMeters")
            val difficultyTag = if (isSlope) mapDifficultyTag(obj.firstString("difficulty")) else null
            val osmWayIds = parseExternalOsmWayIds(obj)

            result[id] = EntityMetadata(
                id = id,
                name = name,
                ref = ref,
                difficultyTag = difficultyTag,
                lengthMeters = lengthMeters,
                topElevationMeters = topElevMeters,
                baseElevationMeters = baseElevMeters,
                osmWayIds = osmWayIds
            )
        }
        return result
    }

    internal fun parseExternalOsmWayIds(entityObj: JsonObject): Set<Long> {
        val externalIds = entityObj["externalIds"] as? JsonObject ?: return emptySet()
        val osmArray = externalIds["osm"] as? JsonArray ?: return emptySet()
        val ids = LinkedHashSet<Long>()
        for (elem in osmArray) {
            val raw = (elem as? JsonPrimitive)?.content ?: continue
            LiveStatusFeatureMatcher.extractOsmWayId(raw)?.let(ids::add)
        }
        return ids
    }

    internal fun mapOperationalStatus(rawStatus: String?, rawReason: String?): OperationalStatus {
        val status = rawStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val reason = rawReason?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when (status) {
            "open", "partial" -> OperationalStatus.OPEN
            "hold" -> if (reason == "weather-wind" || reason.contains("wind")) {
                OperationalStatus.WIND_HOLD
            } else {
                OperationalStatus.CLOSED
            }
            "scheduled" -> OperationalStatus.SCHEDULED
            "closed" -> OperationalStatus.CLOSED
            else -> OperationalStatus.UNKNOWN
        }
    }

    internal fun formatReasonMessage(
        rawStatus: String?,
        rawReason: String?,
        note: String?,
        todayHoursText: String?
    ): String? {
        val status = rawStatus?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val reason = rawReason?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val parts = ArrayList<String>(3)

        if (status == "partial") {
            parts.add("Partial operation")
        }

        if (reason.isNotEmpty()) {
            val mappedReason = when (reason) {
                "weather-wind" -> "Wind hold"
                "weather" -> "Weather"
                "snowmaking" -> "Snowmaking"
                "technical", "maintenance" -> "Maintenance"
                "avalanche" -> "Avalanche risk"
                "race", "event" -> "Race / Event"
                "schedule" -> "Schedule"
                else -> reason.replace('-', ' ').replace('_', ' ')
                    .replaceFirstChar { it.titlecase(Locale.ROOT) }
            }
            parts.add(mappedReason)
        }

        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanNote != null) {
            parts.add(cleanNote)
        }

        val cleanHours = todayHoursText?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanHours != null && (status == "open" || status == "partial" || status == "scheduled")) {
            parts.add(cleanHours)
        }

        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    private fun parseAreaSnowDepthMeters(
        weatherJson: String?,
        targetAreaNormalized: String
    ): Pair<Float?, Float?> {
        val trimmed = weatherJson?.trim().orEmpty()
        if (trimmed.isEmpty()) return null to null
        val root = runCatching { lenientJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
            ?: return null to null
        val dataArray = root["data"] as? JsonArray ?: return null to null

        var minDepthMeters: Float? = null
        var maxDepthMeters: Float? = null

        for (elem in dataArray) {
            val obj = elem as? JsonObject ?: continue
            val area = obj.firstString("areaId", "about")?.lowercase(Locale.ROOT) ?: continue
            if (area != targetAreaNormalized) continue

            val prop = obj.firstString("property")?.lowercase(Locale.ROOT) ?: continue
            if (prop != "snow-depth-min" && prop != "snow-depth-max") continue

            val rawValue = (obj["value"] as? JsonPrimitive)?.doubleOrNull ?: continue
            if (!rawValue.isFinite() || rawValue <= 0.0) continue

            val unit = obj.firstString("unit")?.lowercase(Locale.ROOT) ?: "cm"
            val meters = when (unit) {
                "m" -> rawValue.toFloat()
                "cm" -> (rawValue / 100.0).toFloat()
                else -> (rawValue / 100.0).toFloat()
            }
            if (meters <= 0f || meters > 10f) continue

            when (prop) {
                "snow-depth-min" -> minDepthMeters = meters
                "snow-depth-max" -> maxDepthMeters = meters
            }
        }

        return when {
            minDepthMeters != null && maxDepthMeters != null -> {
                minOf(minDepthMeters, maxDepthMeters) to maxOf(minDepthMeters, maxDepthMeters)
            }
            minDepthMeters != null -> minDepthMeters to minDepthMeters
            maxDepthMeters != null -> maxDepthMeters to maxDepthMeters
            else -> null to null
        }
    }

    private fun mapDifficultyTag(rawDifficulty: String?): String? {
        val norm = rawDifficulty?.trim()?.lowercase(Locale.ROOT) ?: return null
        return when (norm) {
            "novice" -> "novice"
            "easy" -> "easy"
            "easy-intermediate", "intermediate" -> "intermediate"
            "intermediate-difficult", "difficult", "advanced" -> "advanced"
            "expert" -> "expert"
            "freeride" -> "freeride"
            else -> null
        }
    }

    private fun extractTrailingIdCode(entityId: String): String? {
        val tail = entityId.substringAfterLast(':', "").trim()
        if (tail.isEmpty() || tail.length > 6) return null
        return tail.uppercase(Locale.ROOT)
    }

    private fun parseMetaTimestampMs(root: JsonObject): Long? {
        val meta = root["meta"] as? JsonObject ?: return null
        val raw = meta.firstString("snapshotAt", "dataAsOf", "generatedAt") ?: return null
        return parseIsoTimestampMs(raw)
    }

    private fun parseIsoTimestampMs(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    private fun JsonObject.firstString(vararg keys: String): String? {
        for (key in keys) {
            val value = (this[key] as? JsonPrimitive)?.content?.trim()
            if (!value.isNullOrEmpty() && !value.equals("null", ignoreCase = true)) {
                return value
            }
        }
        return null
    }

    private fun JsonObject.firstPositiveInt(vararg keys: String): Int? {
        for (key in keys) {
            val prim = this[key] as? JsonPrimitive ?: continue
            val value = prim.intOrNull ?: prim.doubleOrNull?.toInt()
            if (value != null && value > 0) return value
        }
        return null
    }
}
