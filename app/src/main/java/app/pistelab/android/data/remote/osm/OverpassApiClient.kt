package app.pistelab.android.data.remote.osm

import app.pistelab.android.di.IoDispatcher
import app.pistelab.android.domain.engine.GeoBoundingBox
import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.OsmAreaDataset
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.status.LiftieAndResortStatusParser
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.OperationalStatus
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

enum class OverpassFailureKind {
    NO_INTERNET,
    BAD_REQUEST,
    RATE_LIMITED,
    SERVER_OVERLOADED,
    PARSE_ERROR,
    SERVER_ERROR
}

open class OverpassApiException(
    val kind: OverpassFailureKind,
    val httpCode: Int? = null,
    val endpointHost: String? = null,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause) {

    fun toDebugSummary(): String {
        val parts = buildList {
            if (httpCode != null) {
                add("HTTP $httpCode")
            } else {
                add(kind.name)
            }
            if (!endpointHost.isNullOrBlank()) {
                add(endpointHost)
            }
        }
        return parts.joinToString(" • ")
    }
}

/**
 * Signaled when an Overpass endpoint either exceeds HTTP socket timeout, returns HTTP 502/503/504,
 * or returns an HTTP 200 payload containing a server-side `"remark"` timeout / runtime error.
 */
class OverpassTimeoutException(
    message: String,
    httpCode: Int? = null,
    endpointHost: String? = null,
    cause: Throwable? = null
) : OverpassApiException(
    kind = OverpassFailureKind.SERVER_OVERLOADED,
    httpCode = httpCode,
    endpointHost = endpointHost,
    message = message,
    cause = cause
)

/**
 * Downloads alpine ski pistes (`way["piste:type"="downhill"]`) and lifts
 * (`way["aerialway"~"..."]`) via Overpass API with automatic mirror fallback, strict `Locale.US`
 * coordinate formatting, typed HTTP/network/parse error separation, and GeoJSON serialization.
 */
@Singleton
class OverpassApiClient(
    baseOkHttpClient: OkHttpClient,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val endpointUrls: List<String>
) {

    @Inject
    constructor(
        okHttpClient: OkHttpClient,
        json: Json,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        baseOkHttpClient = okHttpClient,
        json = json,
        ioDispatcher = ioDispatcher,
        endpointUrls = DEFAULT_OVERPASS_MIRRORS
    )

    // Preserves User-Agent: PisteLab-Android/1.0 interceptor while allowing Overpass [timeout:25]
    private val overpassHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(32, TimeUnit.SECONDS)
        .build()

    private data class RichOsmTagExtras(
        val ref: String?,
        val rawName: String?,
        val pisteType: String?,
        val occupancy: Int?,
        val capacityPerHour: Int?,
        val pisteStatus: String? = null,
        val aerialwayStatus: String? = null,
        val disusedAerialway: String? = null,
        val disusedPisteType: String? = null
    )

    private data class ParentRelationMeta(
        val ref: String?,
        val name: String?
    )

    private data class ParsedWayDraft(
        val osmFeatureId: String,
        val kind: OsmFeatureKind,
        val ref: String?,
        val descriptiveName: String?,
        val difficulty: String?,
        val aerialwayType: String?,
        val pisteType: String?,
        val occupancy: Int?,
        val capacityPerHour: Int?,
        val pisteStatus: String?,
        val aerialwayStatus: String?,
        val disusedAerialway: String?,
        val disusedPisteType: String?,
        val polyline: List<GeoCoordinate>
    )

    private data class GeoJsonDigestKey(
        val length: Int,
        val hash: Int,
        val head: String,
        val tail: String
    )

    private val richTagExtrasLock = Any()
    private val richTagExtrasCache = object : LinkedHashMap<String, RichOsmTagExtras>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RichOsmTagExtras>?): Boolean =
            size > 4_096
    }

    private val decodedGeoJsonLock = Any()
    private val decodedDatasetCache =
        object : LinkedHashMap<GeoJsonDigestKey, OsmAreaDataset>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<GeoJsonDigestKey, OsmAreaDataset>?
            ): Boolean = size > MAX_DECODED_DATASET_CACHE_ENTRIES
        }
    private val extractedStatusesCache =
        object : LinkedHashMap<Pair<GeoJsonDigestKey, String>, List<LiveFacilityStatus>>(16, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<Pair<GeoJsonDigestKey, String>, List<LiveFacilityStatus>>?
            ): Boolean = size > MAX_DECODED_DATASET_CACHE_ENTRIES
        }

    private fun buildDigestKey(payload: String): GeoJsonDigestKey = GeoJsonDigestKey(
        length = payload.length,
        hash = payload.hashCode(),
        head = payload.take(64),
        tail = payload.takeLast(64)
    )

    suspend fun fetchAreaDataset(bbox: GeoBoundingBox): Result<OsmAreaDataset> =
        withContext(ioDispatcher) {
            val query = buildOverpassQlQuery(bbox)
            val mirrorFailures = ArrayList<OverpassApiException>(endpointUrls.size)

            for (endpoint in endpointUrls) {
                val host = endpoint.toHttpUrlOrNull()?.host ?: endpoint
                try {
                    val formBody = FormBody.Builder(Charsets.UTF_8)
                        .add("data", query)
                        .build()
                    val request = Request.Builder()
                        .url(endpoint)
                        .header("Accept", "application/json")
                        .post(formBody)
                        .build()

                    overpassHttpClient.newCall(request).execute().use { response ->
                        val code = response.code
                        if (!response.isSuccessful) {
                            mirrorFailures.add(classifyHttpFailure(code = code, host = host))
                            return@use
                        }
                        val rawBody = response.body?.string()
                        if (rawBody.isNullOrBlank()) {
                            mirrorFailures.add(
                                OverpassApiException(
                                    kind = OverpassFailureKind.PARSE_ERROR,
                                    httpCode = code,
                                    endpointHost = host,
                                    message = "Empty Overpass response from $host"
                                )
                            )
                            return@use
                        }
                        val dataset = parseOverpassResponse(rawBody, endpointHost = host)
                        return@withContext Result.success(dataset)
                    }
                } catch (e: OverpassApiException) {
                    mirrorFailures.add(e)
                } catch (e: SocketTimeoutException) {
                    mirrorFailures.add(
                        OverpassTimeoutException(
                            message = "Overpass socket timeout on $host",
                            endpointHost = host,
                            cause = e
                        )
                    )
                } catch (e: UnknownHostException) {
                    mirrorFailures.add(
                        OverpassApiException(
                            kind = OverpassFailureKind.NO_INTERNET,
                            endpointHost = host,
                            message = "Unable to resolve host $host",
                            cause = e
                        )
                    )
                } catch (e: ConnectException) {
                    mirrorFailures.add(
                        OverpassApiException(
                            kind = OverpassFailureKind.NO_INTERNET,
                            endpointHost = host,
                            message = "Connection failed to $host",
                            cause = e
                        )
                    )
                } catch (e: NoRouteToHostException) {
                    mirrorFailures.add(
                        OverpassApiException(
                            kind = OverpassFailureKind.NO_INTERNET,
                            endpointHost = host,
                            message = "No route to host $host",
                            cause = e
                        )
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    mirrorFailures.add(
                        OverpassApiException(
                            kind = OverpassFailureKind.SERVER_ERROR,
                            endpointHost = host,
                            message = e.message ?: "Unexpected Overpass error on $host",
                            cause = e
                        )
                    )
                }
            }

            Result.failure(selectMostInformativeFailure(mirrorFailures))
        }

    private fun classifyHttpFailure(code: Int, host: String): OverpassApiException {
        return when (code) {
            400 -> OverpassApiException(
                kind = OverpassFailureKind.BAD_REQUEST,
                httpCode = code,
                endpointHost = host,
                message = "Overpass HTTP 400 Bad Request from $host"
            )
            429 -> OverpassApiException(
                kind = OverpassFailureKind.RATE_LIMITED,
                httpCode = code,
                endpointHost = host,
                message = "Overpass HTTP 429 Rate Limited from $host"
            )
            502, 503, 504 -> OverpassTimeoutException(
                message = "Overpass HTTP $code overloaded/timeout from $host",
                httpCode = code,
                endpointHost = host
            )
            else -> OverpassApiException(
                kind = OverpassFailureKind.SERVER_ERROR,
                httpCode = code,
                endpointHost = host,
                message = "Overpass HTTP $code from $host"
            )
        }
    }

    /**
     * Never misreports an online server failure (`429`, `504`, `400`, `PARSE_ERROR`) as
     * `NO_INTERNET` just because a later fallback mirror failed DNS/connect.
     */
    private fun selectMostInformativeFailure(
        failures: List<OverpassApiException>
    ): OverpassApiException {
        if (failures.isEmpty()) {
            return OverpassApiException(
                kind = OverpassFailureKind.SERVER_ERROR,
                message = "All Overpass mirrors failed"
            )
        }
        val nonOffline = failures.filter { it.kind != OverpassFailureKind.NO_INTERNET }
        if (nonOffline.isEmpty()) {
            return failures.last()
        }
        return nonOffline.firstOrNull { it.kind == OverpassFailureKind.RATE_LIMITED }
            ?: nonOffline.firstOrNull { it.kind == OverpassFailureKind.BAD_REQUEST }
            ?: nonOffline.firstOrNull { it.kind == OverpassFailureKind.SERVER_OVERLOADED }
            ?: nonOffline.firstOrNull { it.kind == OverpassFailureKind.PARSE_ERROR }
            ?: nonOffline.last()
    }

    fun encodeDatasetToGeoJson(dataset: OsmAreaDataset): String {
        val root = buildJsonObject {
            put("type", JsonPrimitive("FeatureCollection"))
            put(PROP_PISTE_NAMES_ENRICHED, JsonPrimitive(true))
            if (!dataset.resortName.isNullOrBlank()) {
                put("resortName", JsonPrimitive(dataset.resortName))
            }
            put(
                "features",
                buildJsonArray {
                    for (feature in dataset.features) {
                        val extras = synchronized(richTagExtrasLock) {
                            richTagExtrasCache[feature.osmFeatureId]
                        }
                        val polylineLengthMeters = computePolylineLengthMeters(feature.polyline)
                        add(
                            buildJsonObject {
                                put("type", JsonPrimitive("Feature"))
                                put("id", JsonPrimitive(feature.osmFeatureId))
                                put(
                                    "properties",
                                    buildJsonObject {
                                        put("osmFeatureId", JsonPrimitive(feature.osmFeatureId))
                                        put("featureKind", JsonPrimitive(feature.kind.name))
                                        if (!feature.displayName.isNullOrBlank()) {
                                            put("name", JsonPrimitive(feature.displayName))
                                        }
                                        if (!extras?.rawName.isNullOrBlank()) {
                                            put("piste:name", JsonPrimitive(extras!!.rawName))
                                        }
                                        if (!extras?.ref.isNullOrBlank()) {
                                            put("ref", JsonPrimitive(extras!!.ref))
                                        }
                                        if (!extras?.pisteType.isNullOrBlank()) {
                                            put("piste:type", JsonPrimitive(extras!!.pisteType))
                                        }
                                        if (!feature.rawPisteDifficulty.isNullOrBlank()) {
                                            put(
                                                "piste:difficulty",
                                                JsonPrimitive(feature.rawPisteDifficulty)
                                            )
                                        }
                                        if (!feature.aerialwayType.isNullOrBlank()) {
                                            put("aerialway", JsonPrimitive(feature.aerialwayType))
                                        }
                                        if (extras?.occupancy != null && extras.occupancy > 0) {
                                            put("aerialway:occupancy", JsonPrimitive(extras.occupancy))
                                        }
                                        if (extras?.capacityPerHour != null && extras.capacityPerHour > 0) {
                                            put("aerialway:capacity", JsonPrimitive(extras.capacityPerHour))
                                        }
                                        if (!extras?.pisteStatus.isNullOrBlank()) {
                                            put("piste:status", JsonPrimitive(extras!!.pisteStatus))
                                        }
                                        if (!extras?.aerialwayStatus.isNullOrBlank()) {
                                            put("aerialway:status", JsonPrimitive(extras!!.aerialwayStatus))
                                        }
                                        if (!extras?.disusedAerialway.isNullOrBlank()) {
                                            put("disused:aerialway", JsonPrimitive(extras!!.disusedAerialway))
                                        }
                                        if (!extras?.disusedPisteType.isNullOrBlank()) {
                                            put("disused:piste:type", JsonPrimitive(extras!!.disusedPisteType))
                                        }
                                        if (polylineLengthMeters > 0.0) {
                                            put("lengthMeters", JsonPrimitive(polylineLengthMeters))
                                        }
                                    }
                                )
                                put(
                                    "geometry",
                                    buildJsonObject {
                                        put("type", JsonPrimitive("LineString"))
                                        put(
                                            "coordinates",
                                            buildJsonArray {
                                                for (coord in feature.polyline) {
                                                    add(
                                                        buildJsonArray {
                                                            add(JsonPrimitive(coord.longitude))
                                                            add(JsonPrimitive(coord.latitude))
                                                        }
                                                    )
                                                }
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    }
                }
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    fun isGeoJsonPisteNamesEnriched(geoJsonPayload: String): Boolean {
        if (geoJsonPayload.isBlank() || !geoJsonPayload.contains(PROP_PISTE_NAMES_ENRICHED)) {
            return false
        }
        val headerSample = geoJsonPayload.take(256)
        if (ENRICHED_TRUE_HEADER_REGEX.containsMatchIn(headerSample)) {
            return true
        }
        return runCatching {
            val root = json.parseToJsonElement(geoJsonPayload).jsonObject
            root[PROP_PISTE_NAMES_ENRICHED]?.jsonPrimitive?.content?.equals("true", ignoreCase = true) == true
        }.getOrDefault(false)
    }

    fun decodeDatasetFromGeoJson(geoJsonPayload: String): OsmAreaDataset {
        if (geoJsonPayload.isBlank()) {
            return OsmAreaDataset(resortName = null, features = emptyList())
        }
        val digestKey = buildDigestKey(geoJsonPayload)
        synchronized(decodedGeoJsonLock) {
            decodedDatasetCache[digestKey]?.let { return it }
        }

        val root = json.parseToJsonElement(geoJsonPayload).jsonObject
        val resortName = root["resortName"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val featuresArray = root["features"]?.jsonArray ?: JsonArray(emptyList())

        val features = ArrayList<OsmFeature>(featuresArray.size)
        for (elem in featuresArray) {
            val obj = elem.jsonObject
            val props = obj["properties"]?.jsonObject ?: continue
            val coordsJson = obj["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: continue

            val polyline = ArrayList<GeoCoordinate>(coordsJson.size)
            for (ptElem in coordsJson) {
                val pair = ptElem.jsonArray
                if (pair.size >= 2) {
                    val lon = pair[0].jsonPrimitive.doubleOrNull ?: continue
                    val lat = pair[1].jsonPrimitive.doubleOrNull ?: continue
                    polyline.add(GeoCoordinate(latitude = lat, longitude = lon))
                }
            }
            if (polyline.size < 2) continue

            val kindRaw = props["featureKind"]?.jsonPrimitive?.content
            val aerialwayTag = props["aerialway"]?.jsonPrimitive?.content
            val kind = when {
                kindRaw == OsmFeatureKind.AERIALWAY.name -> OsmFeatureKind.AERIALWAY
                kindRaw == OsmFeatureKind.PISTE.name -> OsmFeatureKind.PISTE
                !aerialwayTag.isNullOrBlank() -> OsmFeatureKind.AERIALWAY
                else -> OsmFeatureKind.PISTE
            }

            val osmId = props["osmFeatureId"]?.jsonPrimitive?.content
                ?: obj["id"]?.jsonPrimitive?.content
                ?: continue
            val rawRef = props["ref"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                ?: props["piste:ref"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val rawPisteName = props["piste:name"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val rawName = props["name"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val bestName = selectDescriptiveName(
                ref = rawRef,
                candidates = listOf(rawPisteName, rawName)
            )
            val displayName = combineRefAndName(ref = rawRef, name = bestName)

            val difficulty = props["piste:difficulty"]?.jsonPrimitive?.content
            val pisteStatus = props["piste:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val aerialwayStatus = props["aerialway:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val disusedAerialway = props["disused:aerialway"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val disusedPisteType = props["disused:piste:type"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val pisteTypeProp = props["piste:type"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val occupancyProp = props["aerialway:occupancy"]?.jsonPrimitive?.content?.trim()?.toIntOrNull()
            val capacityProp = props["aerialway:capacity"]?.jsonPrimitive?.content?.trim()?.toIntOrNull()

            if (pisteStatus != null || aerialwayStatus != null || disusedAerialway != null || disusedPisteType != null) {
                synchronized(richTagExtrasLock) {
                    val existing = richTagExtrasCache[osmId]
                    richTagExtrasCache[osmId] = RichOsmTagExtras(
                        ref = rawRef ?: existing?.ref,
                        rawName = bestName ?: existing?.rawName,
                        pisteType = pisteTypeProp ?: existing?.pisteType,
                        occupancy = occupancyProp ?: existing?.occupancy,
                        capacityPerHour = capacityProp ?: existing?.capacityPerHour,
                        pisteStatus = pisteStatus ?: existing?.pisteStatus,
                        aerialwayStatus = aerialwayStatus ?: existing?.aerialwayStatus,
                        disusedAerialway = disusedAerialway ?: existing?.disusedAerialway,
                        disusedPisteType = disusedPisteType ?: existing?.disusedPisteType
                    )
                }
            }

            features.add(
                OsmFeature(
                    osmFeatureId = osmId,
                    kind = kind,
                    displayName = displayName?.takeIf { it.isNotBlank() },
                    rawPisteDifficulty = difficulty?.takeIf { it.isNotBlank() },
                    aerialwayType = aerialwayTag?.takeIf { it.isNotBlank() },
                    polyline = polyline,
                    ref = rawRef
                )
            )
        }

        return OsmAreaDataset(
            resortName = resortName,
            features = features
        ).also { decoded ->
            synchronized(decodedGeoJsonLock) {
                decodedDatasetCache[digestKey] = decoded
            }
        }
    }

    /**
     * Extracts explicit OSM operational status tags (`piste:status`, `aerialway:status`,
     * `disused:aerialway`, `disused:piste:type`) stored inside cached GeoJSON payloads without
     * fabricating statuses for untagged features.
     */
    fun extractOperationalStatusesFromGeoJson(
        geoJsonPayload: String,
        sourceName: String = "OpenStreetMap"
    ): List<LiveFacilityStatus> {
        if (geoJsonPayload.isBlank()) return emptyList()
        val cacheKey = buildDigestKey(geoJsonPayload) to sourceName
        synchronized(decodedGeoJsonLock) {
            extractedStatusesCache[cacheKey]?.let { return it }
        }
        if (!geoJsonPayload.contains("piste:status") &&
            !geoJsonPayload.contains("aerialway:status") &&
            !geoJsonPayload.contains("disused:")
        ) {
            synchronized(decodedGeoJsonLock) {
                extractedStatusesCache[cacheKey] = emptyList()
            }
            return emptyList()
        }
        val root = runCatching { json.parseToJsonElement(geoJsonPayload).jsonObject }.getOrNull()
            ?: return emptyList()
        val featuresArray = root["features"]?.jsonArray ?: return emptyList()

        val statuses = ArrayList<LiveFacilityStatus>()
        val seenKeys = HashSet<String>()

        for (elem in featuresArray) {
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: continue
            val props = obj["properties"]?.jsonObject ?: continue

            val pisteStatus = props["piste:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val aerialwayStatus = props["aerialway:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val disusedAerialway = props["disused:aerialway"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val disusedPisteType = props["disused:piste:type"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }

            val parsedStatus = LiftieAndResortStatusParser.parseOsmOperationalTags(
                pisteStatus = pisteStatus,
                aerialwayStatus = aerialwayStatus,
                disusedAerialway = disusedAerialway,
                disusedPisteType = disusedPisteType
            )
            if (parsedStatus == OperationalStatus.UNKNOWN) continue

            val kindRaw = props["featureKind"]?.jsonPrimitive?.content
            val aerialwayTag = props["aerialway"]?.jsonPrimitive?.content
            val kind = when {
                kindRaw == OsmFeatureKind.AERIALWAY.name -> OsmFeatureKind.AERIALWAY
                kindRaw == OsmFeatureKind.PISTE.name -> OsmFeatureKind.PISTE
                !aerialwayTag.isNullOrBlank() || !disusedAerialway.isNullOrBlank() -> OsmFeatureKind.AERIALWAY
                else -> OsmFeatureKind.PISTE
            }

            val rawRef = props["ref"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                ?: props["piste:ref"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val rawName = props["name"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                ?: props["piste:name"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val displayName = combineRefAndName(ref = rawRef, name = rawName) ?: continue

            val dedupKey = "${kind.name}|${displayName.lowercase(Locale.ROOT)}"
            if (!seenKeys.add(dedupKey)) continue

            val reason = when {
                disusedAerialway != null || disusedPisteType != null -> "OSM disused tag"
                else -> null
            }
            statuses.add(
                LiveFacilityStatus(
                    name = displayName,
                    ref = rawRef,
                    kind = kind,
                    status = parsedStatus,
                    reasonMessage = reason,
                    updatedAtEpochMs = null,
                    sourceName = sourceName
                )
            )
        }
        return statuses.also { built ->
            synchronized(decodedGeoJsonLock) {
                extractedStatusesCache[cacheKey] = built
            }
        }
    }

    internal fun parseOverpassResponse(
        rawJson: String,
        endpointHost: String? = null
    ): OsmAreaDataset {
        val trimmed = rawJson.trimStart()
        if (!trimmed.startsWith("{")) {
            val lower = trimmed.lowercase(Locale.ROOT)
            if (lower.contains("too many requests") || lower.contains("rate_limited")) {
                throw OverpassApiException(
                    kind = OverpassFailureKind.RATE_LIMITED,
                    httpCode = 429,
                    endpointHost = endpointHost,
                    message = "Overpass HTML rate-limit response from $endpointHost"
                )
            }
            if (lower.contains("runtime error") ||
                lower.contains("timed out") ||
                lower.contains("timeout") ||
                lower.contains("osm3s")
            ) {
                throw OverpassTimeoutException(
                    message = "Overpass HTML runtime error from $endpointHost",
                    endpointHost = endpointHost
                )
            }
            throw OverpassApiException(
                kind = OverpassFailureKind.PARSE_ERROR,
                endpointHost = endpointHost,
                message = "Expected JSON object from Overpass ($endpointHost)"
            )
        }

        val root = try {
            json.parseToJsonElement(trimmed).jsonObject
        } catch (e: SerializationException) {
            throw OverpassApiException(
                kind = OverpassFailureKind.PARSE_ERROR,
                endpointHost = endpointHost,
                message = "Malformed Overpass JSON from $endpointHost",
                cause = e
            )
        } catch (e: Exception) {
            throw OverpassApiException(
                kind = OverpassFailureKind.PARSE_ERROR,
                endpointHost = endpointHost,
                message = "Failed to parse Overpass payload from $endpointHost",
                cause = e
            )
        }

        val remark = root["remark"]?.jsonPrimitive?.content?.trim().orEmpty()
        val elements = root["elements"]?.jsonArray ?: JsonArray(emptyList())

        if (remark.isNotEmpty() && elements.isEmpty()) {
            if (remark.contains("timed out", ignoreCase = true) ||
                remark.contains("timeout", ignoreCase = true) ||
                remark.contains("busy", ignoreCase = true) ||
                remark.contains("runtime error", ignoreCase = true)
            ) {
                throw OverpassTimeoutException(
                    message = "Overpass query timed out on $endpointHost: $remark",
                    endpointHost = endpointHost
                )
            }
            throw OverpassApiException(
                kind = OverpassFailureKind.SERVER_ERROR,
                endpointHost = endpointHost,
                message = "Overpass remark error on $endpointHost: $remark"
            )
        }

        var resortName: String? = null
        val relationMetaByWayId = HashMap<Long, ParentRelationMeta>()

        // Pass 1: collect resort names and parent piste/ski route relation names mapped by member way ID
        for (element in elements) {
            val obj = element.jsonObject
            val elemType = obj["type"]?.jsonPrimitive?.content.orEmpty()
            val tags = obj["tags"]?.jsonObject ?: continue

            val landuse = tags["landuse"]?.jsonPrimitive?.content
            val site = tags["site"]?.jsonPrimitive?.content
            if (landuse == "winter_sports" || site == "piste") {
                val candidateResort = tags["name"]?.jsonPrimitive?.content?.trim()
                if (!candidateResort.isNullOrBlank() && resortName == null) {
                    resortName = candidateResort
                }
            }

            if (elemType != "relation") continue
            val route = tags["route"]?.jsonPrimitive?.content
            val pisteType = tags["piste:type"]?.jsonPrimitive?.content
            if (route != "piste" && route != "ski" && pisteType != "downhill") continue

            val relRef = extractRefTag(tags)
            val relName = extractDescriptiveNameTag(tags, ref = relRef)
            if (relRef == null && relName == null) continue

            val members = obj["members"]?.jsonArray ?: continue
            for (memberElem in members) {
                val memberObj = memberElem.jsonObject
                if (memberObj["type"]?.jsonPrimitive?.content != "way") continue
                val wayId = memberObj["ref"]?.jsonPrimitive?.longOrNull ?: continue
                val existing = relationMetaByWayId[wayId]
                val mergedRef = existing?.ref ?: relRef
                val mergedName = existing?.name ?: relName
                relationMetaByWayId[wayId] = ParentRelationMeta(ref = mergedRef, name = mergedName)
            }
        }

        val drafts = ArrayList<ParsedWayDraft>()

        // Pass 2: parse downhill pistes and aerialways, enriching from parent route relations
        for (element in elements) {
            val obj = element.jsonObject
            val elemType = obj["type"]?.jsonPrimitive?.content.orEmpty()
            if (elemType != "way") continue
            val elemId = obj["id"]?.jsonPrimitive?.longOrNull ?: continue
            val tags = obj["tags"]?.jsonObject ?: continue

            val pisteType = tags["piste:type"]?.jsonPrimitive?.content
            val aerialway = tags["aerialway"]?.jsonPrimitive?.content

            val kind = when {
                pisteType == "downhill" -> OsmFeatureKind.PISTE
                aerialway != null && aerialway in SUPPORTED_AERIALWAY_TYPES -> {
                    OsmFeatureKind.AERIALWAY
                }
                else -> continue
            }

            val geomArray = obj["geometry"]?.jsonArray ?: continue
            val rawCoords = ArrayList<GeoCoordinate>(geomArray.size)
            for (g in geomArray) {
                val gObj = g.jsonObject
                val lat = gObj["lat"]?.jsonPrimitive?.doubleOrNull ?: continue
                val lon = gObj["lon"]?.jsonPrimitive?.doubleOrNull ?: continue
                rawCoords.add(GeoCoordinate(latitude = lat, longitude = lon))
            }
            val simplified = simplifyPolyline(rawCoords, minVertexStepMeters = 3.0)
            if (simplified.size < 2) continue

            val parentRel = if (kind == OsmFeatureKind.PISTE) relationMetaByWayId[elemId] else null
            val refTag = extractRefTag(tags) ?: parentRel?.ref
            val descriptiveName = extractDescriptiveNameTag(tags, ref = refTag) ?: parentRel?.name
            val difficulty = tags["piste:difficulty"]?.jsonPrimitive?.content
            val osmFeatureId = "way/$elemId"
            val occupancyTag = tags["aerialway:occupancy"]?.jsonPrimitive?.content?.trim()?.toIntOrNull()
            val capacityTag = tags["aerialway:capacity"]?.jsonPrimitive?.content?.trim()?.toIntOrNull()
            val pisteStatusTag = tags["piste:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val aerialwayStatusTag = tags["aerialway:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val disusedAerialwayTag = tags["disused:aerialway"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            val disusedPisteTypeTag = tags["disused:piste:type"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }

            drafts.add(
                ParsedWayDraft(
                    osmFeatureId = osmFeatureId,
                    kind = kind,
                    ref = refTag,
                    descriptiveName = descriptiveName,
                    difficulty = difficulty,
                    aerialwayType = aerialway,
                    pisteType = pisteType,
                    occupancy = occupancyTag,
                    capacityPerHour = capacityTag,
                    pisteStatus = pisteStatusTag,
                    aerialwayStatus = aerialwayStatusTag,
                    disusedAerialway = disusedAerialwayTag,
                    disusedPisteType = disusedPisteTypeTag,
                    polyline = simplified
                )
            )
        }

        // Pass 3: inherit unambiguous resort-local piste name onto unnamed sibling ways with the same ref
        val uniqueNameByRefAndDiff = HashMap<Pair<String, String?>, MutableSet<String>>()
        val uniqueNameByRefOnly = HashMap<String, MutableSet<String>>()
        for (draft in drafts) {
            if (draft.kind != OsmFeatureKind.PISTE) continue
            val refNorm = draft.ref?.lowercase(Locale.ROOT) ?: continue
            val name = draft.descriptiveName ?: continue
            val diffNorm = draft.difficulty?.trim()?.lowercase(Locale.ROOT)
            uniqueNameByRefAndDiff.getOrPut(refNorm to diffNorm) { LinkedHashSet() }.add(name)
            uniqueNameByRefOnly.getOrPut(refNorm) { LinkedHashSet() }.add(name)
        }

        val parsedFeatures = ArrayList<OsmFeature>(drafts.size)
        for (draft in drafts) {
            val resolvedName = draft.descriptiveName ?: if (draft.kind == OsmFeatureKind.PISTE && draft.ref != null) {
                val refNorm = draft.ref.lowercase(Locale.ROOT)
                val diffNorm = draft.difficulty?.trim()?.lowercase(Locale.ROOT)
                uniqueNameByRefAndDiff[refNorm to diffNorm]?.singleOrNull()
                    ?: uniqueNameByRefOnly[refNorm]?.singleOrNull()
            } else {
                null
            }
            val displayName = combineRefAndName(ref = draft.ref, name = resolvedName)

            synchronized(richTagExtrasLock) {
                richTagExtrasCache[draft.osmFeatureId] = RichOsmTagExtras(
                    ref = draft.ref,
                    rawName = resolvedName,
                    pisteType = draft.pisteType,
                    occupancy = draft.occupancy,
                    capacityPerHour = draft.capacityPerHour,
                    pisteStatus = draft.pisteStatus,
                    aerialwayStatus = draft.aerialwayStatus,
                    disusedAerialway = draft.disusedAerialway,
                    disusedPisteType = draft.disusedPisteType
                )
            }

            parsedFeatures.add(
                OsmFeature(
                    osmFeatureId = draft.osmFeatureId,
                    kind = draft.kind,
                    displayName = displayName,
                    rawPisteDifficulty = draft.difficulty,
                    aerialwayType = draft.aerialwayType,
                    polyline = draft.polyline,
                    ref = draft.ref
                )
            )
        }

        return OsmAreaDataset(
            resortName = resortName,
            features = parsedFeatures
        )
    }

    private fun extractRefTag(tags: JsonObject): String? {
        return tags["piste:ref"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
            ?: tags["ref"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extractDescriptiveNameTag(tags: JsonObject, ref: String?): String? {
        val candidates = listOf(
            tags["piste:name"]?.jsonPrimitive?.content,
            tags["name"]?.jsonPrimitive?.content,
            tags["official_name"]?.jsonPrimitive?.content,
            tags["loc_name"]?.jsonPrimitive?.content,
            tags["alt_name"]?.jsonPrimitive?.content,
            tags["short_name"]?.jsonPrimitive?.content
        )
        return selectDescriptiveName(ref = ref, candidates = candidates)
    }

    private fun selectDescriptiveName(ref: String?, candidates: List<String?>): String? {
        val trimmed = candidates.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        if (trimmed.isEmpty()) return null
        if (ref == null) return trimmed.first()
        // Prefer any candidate that adds descriptive text beyond the bare ref number
        return trimmed.firstOrNull { !it.equals(ref, ignoreCase = true) }
            ?: trimmed.first()
    }

    private fun simplifyPolyline(
        coords: List<GeoCoordinate>,
        minVertexStepMeters: Double
    ): List<GeoCoordinate> {
        if (coords.size <= 2) return coords
        val kept = ArrayList<GeoCoordinate>(coords.size)
        kept.add(coords.first())
        var lastKept = coords.first()

        for (i in 1 until coords.lastIndex) {
            val curr = coords[i]
            val dist = GeoMath.haversineDistanceMeters(
                lastKept.latitude,
                lastKept.longitude,
                curr.latitude,
                curr.longitude
            )
            if (dist >= minVertexStepMeters) {
                kept.add(curr)
                lastKept = curr
            }
        }
        kept.add(coords.last())
        return kept
    }

    private fun computePolylineLengthMeters(coords: List<GeoCoordinate>): Double {
        if (coords.size < 2) return 0.0
        var sum = 0.0
        for (i in 1 until coords.size) {
            val a = coords[i - 1]
            val b = coords[i]
            sum += GeoMath.haversineDistanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
        }
        return sum
    }

    companion object {
        private const val PROP_PISTE_NAMES_ENRICHED = "pisteNamesEnriched"
        private const val MAX_DECODED_DATASET_CACHE_ENTRIES = 12
        private val ENRICHED_TRUE_HEADER_REGEX = Regex(""""pisteNamesEnriched"\s*:\s*true""")

        internal fun combineRefAndName(ref: String?, name: String?): String? {
            val cleanRef = ref?.trim()?.takeIf { it.isNotEmpty() }
            val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
            return when {
                cleanRef != null && cleanName != null -> {
                    if (cleanName.equals(cleanRef, ignoreCase = true)) {
                        cleanRef
                    } else if (startsWithRefToken(cleanName, cleanRef)) {
                        cleanName
                    } else {
                        "$cleanRef $cleanName"
                    }
                }
                cleanName != null -> cleanName
                cleanRef != null -> cleanRef
                else -> null
            }
        }

        private fun startsWithRefToken(name: String, ref: String): Boolean {
            if (!name.startsWith(ref, ignoreCase = true)) return false
            if (name.length == ref.length) return true
            val next = name[ref.length]
            return next.isWhitespace() || next == '-' || next == '–' || next == '—' || next == ':' || next == '/'
        }

        val DEFAULT_OVERPASS_MIRRORS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://lz4.overpass-api.de/api/interpreter"
        )

        private val SUPPORTED_AERIALWAY_TYPES = setOf(
            "cable_car",
            "gondola",
            "chair_lift",
            "mixed_lift",
            "drag_lift",
            "t-bar",
            "j-bar",
            "platter",
            "rope_tow",
            "magic_carpet",
            "funicular"
        )

        /**
         * Builds a fast, strict bounding-box Overpass QL query using `Locale.US` decimal dots
         * exclusively (never commas under `sk`/`cs`/`de` locales) without slow relation expansion.
         */
        fun buildOverpassQlQuery(bbox: GeoBoundingBox): String {
            val minLat = bbox.minLat.coerceIn(-90.0, 90.0)
            val maxLat = bbox.maxLat.coerceIn(-90.0, 90.0)
            val minLon = bbox.minLon.coerceIn(-180.0, 180.0)
            val maxLon = bbox.maxLon.coerceIn(-180.0, 180.0)
            val boxStr = String.format(
                Locale.US,
                "%.5f,%.5f,%.5f,%.5f",
                minLat,
                minLon,
                maxLat,
                maxLon
            )
            return """
                [out:json][timeout:25];
                (
                  way["piste:type"="downhill"]($boxStr);
                  way["aerialway"~"^(cable_car|gondola|chair_lift|mixed_lift|drag_lift|t-bar|j-bar|platter|rope_tow|magic_carpet|funicular)$"]($boxStr);
                )->.features;
                .features out body geom;
                rel(bw.features)["route"~"^(piste|ski)$"];
                out body;
            """.trimIndent()
        }
    }
}
