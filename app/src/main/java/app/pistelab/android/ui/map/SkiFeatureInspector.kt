package app.pistelab.android.ui.map

import androidx.compose.runtime.Immutable
import app.pistelab.android.R
import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.engine.OsmFeature
import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.ResolvedPisteColorScheme
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.status.LiftieAndResortStatusParser
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.LiveStatusFeatureMatcher
import app.pistelab.android.domain.status.MatchedOsmStatusFeature
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SnowConditionGrade
import app.pistelab.android.ui.i18n.FormattedQuantity
import app.pistelab.android.ui.i18n.OsmPisteDifficulty
import app.pistelab.android.ui.i18n.PisteDifficultyMapper
import app.pistelab.android.ui.i18n.PisteVisualSpec
import app.pistelab.android.ui.i18n.UiText
import app.pistelab.android.ui.i18n.UnitFormatter
import app.pistelab.android.ui.slovakia.SlovakiaLiveUiMappers
import java.util.Locale
import kotlin.math.max
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

@Immutable
data class InspectedOperationalStatus(
    val status: OperationalStatus,
    val reasonMessage: String? = null,
    val sourceName: String? = null,
    val updatedAtEpochMs: Long? = null,
    val snowDepthText: UiText? = null,
    val snowConditionGrade: SnowConditionGrade? = null,
    val snowConditionText: UiText? = null,
    val waitTimeText: UiText? = null
)

@Immutable
sealed interface InspectedSkiFeature {

    @Immutable
    data class Piste(
        val osmFeatureId: String?,
        val title: UiText,
        val refBadge: String?,
        val visualSpec: PisteVisualSpec,
        val pisteTypeLabel: UiText,
        val lengthText: UiText?,
        val hasSessionContext: Boolean,
        val dayRunCount: Int,
        val dayMaxSpeed: FormattedQuantity?,
        val liveStatus: InspectedOperationalStatus? = null
    ) : InspectedSkiFeature

    @Immutable
    data class Lift(
        val osmFeatureId: String?,
        val title: UiText,
        val refBadge: String?,
        val liftTypeLabel: UiText,
        val lengthText: UiText?,
        val capacityText: UiText?,
        val hasSessionContext: Boolean,
        val dayRideCount: Int,
        val liveStatus: InspectedOperationalStatus? = null
    ) : InspectedSkiFeature
}

data class LocalOsmOverlayCollections(
    val runsCollection: FeatureCollection,
    val liftsCollection: FeatureCollection
)

data class LiveStatusOverlayCollections(
    val openCollection: FeatureCollection,
    val windHoldCollection: FeatureCollection,
    val closedCollection: FeatureCollection
)

data class PisteCompletionOverlayCollections(
    val completedCollection: FeatureCollection,
    val unskiedCollection: FeatureCollection
)

/**
 * Pure mapper and GeoJSON builder for interactive Tap-to-Inspect on ski pistes and lifts
 * (supporting both self-hosted OpenSkiData PMTiles v3 vector features and local 30-day
 * `OsmAreaCache` GeoJSON features).
 */
object SkiFeatureInspector {

    const val PROP_COLOR = "pistelabColor"
    const val PROP_CASING_COLOR = "pistelabCasingColor"
    const val PROP_LABEL = "pistelabLabel"

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun buildLocalOsmOverlayCollections(
        cachedGeoJsonPayloads: List<String>,
        resolvedScheme: ResolvedPisteColorScheme,
        isDarkMap: Boolean
    ): LocalOsmOverlayCollections {
        if (cachedGeoJsonPayloads.isEmpty()) {
            val empty = FeatureCollection.fromFeatures(emptyList())
            return LocalOsmOverlayCollections(empty, empty)
        }

        val palette = SkiMapStyleBuilder.resolvePistePaletteHex(
            scheme = resolvedScheme,
            isDarkTheme = isDarkMap
        )
        val seenIds = HashSet<String>()
        val runFeatures = ArrayList<Feature>()
        val liftFeatures = ArrayList<Feature>()

        for (payload in cachedGeoJsonPayloads) {
            if (payload.isBlank()) continue
            val root = runCatching { lenientJson.parseToJsonElement(payload).jsonObject }.getOrNull()
                ?: continue
            val featuresArr = root["features"]?.jsonArray ?: JsonArray(emptyList())

            for (elem in featuresArr) {
                val obj = runCatching { elem.jsonObject }.getOrNull() ?: continue
                val props = obj["properties"]?.jsonObject ?: continue
                val geom = obj["geometry"]?.jsonObject ?: continue
                if (geom["type"]?.jsonPrimitive?.content != "LineString") continue
                val coordsJson = geom["coordinates"]?.jsonArray ?: continue

                val osmId = props["osmFeatureId"]?.jsonPrimitive?.content
                    ?: obj["id"]?.jsonPrimitive?.content
                if (!osmId.isNullOrBlank() && !seenIds.add(osmId)) {
                    continue
                }

                val points = ArrayList<Point>(coordsJson.size)
                for (c in coordsJson) {
                    val pair = runCatching { c.jsonArray }.getOrNull() ?: continue
                    if (pair.size >= 2) {
                        val lon = pair[0].jsonPrimitive.doubleOrNull ?: continue
                        val lat = pair[1].jsonPrimitive.doubleOrNull ?: continue
                        points.add(Point.fromLngLat(lon, lat))
                    }
                }
                if (points.size < 2) continue

                val kindRaw = props["featureKind"]?.jsonPrimitive?.content.orEmpty()
                val aerialway = props["aerialway"]?.jsonPrimitive?.content
                    ?: props["liftType"]?.jsonPrimitive?.content
                val isLift = kindRaw.equals("AERIALWAY", ignoreCase = true) || !aerialway.isNullOrBlank()

                val name = props["name"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                val ref = props["ref"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                val rawDifficulty = props["piste:difficulty"]?.jsonPrimitive?.content
                    ?: props["difficulty"]?.jsonPrimitive?.content
                val pisteType = props["piste:type"]?.jsonPrimitive?.content
                val occupancy = props["aerialway:occupancy"]?.jsonPrimitive?.intOrNull
                val capacity = props["aerialway:capacity"]?.jsonPrimitive?.intOrNull
                val pisteStatus = props["piste:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                val aerialwayStatus = props["aerialway:status"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                val disusedAerialway = props["disused:aerialway"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                val disusedPisteType = props["disused:piste:type"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
                val explicitLength = props["lengthMeters"]?.jsonPrimitive?.doubleOrNull
                val computedLength = explicitLength ?: computePointsLengthMeters(points)

                val mlFeature = Feature.fromGeometry(LineString.fromLngLats(points), null, osmId).apply {
                    if (!osmId.isNullOrBlank()) addStringProperty("osmFeatureId", osmId)
                    addStringProperty("featureKind", if (isLift) "AERIALWAY" else "PISTE")
                    if (name != null) addStringProperty("name", name)
                    if (ref != null) addStringProperty("ref", ref)
                    if (pisteStatus != null) addStringProperty("piste:status", pisteStatus)
                    if (aerialwayStatus != null) addStringProperty("aerialway:status", aerialwayStatus)
                    if (disusedAerialway != null) addStringProperty("disused:aerialway", disusedAerialway)
                    if (disusedPisteType != null) addStringProperty("disused:piste:type", disusedPisteType)
                    if (computedLength > 0.0) addNumberProperty("lengthMeters", computedLength)

                    if (isLift) {
                        if (!aerialway.isNullOrBlank()) addStringProperty("aerialway", aerialway)
                        if (occupancy != null && occupancy > 0) {
                            addNumberProperty("aerialway:occupancy", occupancy)
                        }
                        if (capacity != null && capacity > 0) {
                            addNumberProperty("aerialway:capacity", capacity)
                        }
                        val liftLabel = if (name != null) "▶ $name" else "▶"
                        addStringProperty(PROP_LABEL, liftLabel)
                    } else {
                        if (!rawDifficulty.isNullOrBlank()) {
                            addStringProperty("piste:difficulty", rawDifficulty)
                        }
                        if (!pisteType.isNullOrBlank()) {
                            addStringProperty("piste:type", pisteType)
                        }
                        val normalizedDiff = normalizeDifficultyTag(rawDifficulty)
                        val (lineColor, casingColor) = when (normalizedDiff) {
                            OsmPisteDifficulty.NOVICE -> palette.noviceHex to palette.defaultCasingHex
                            OsmPisteDifficulty.EASY -> palette.easyHex to palette.defaultCasingHex
                            OsmPisteDifficulty.INTERMEDIATE -> palette.intermediateHex to palette.defaultCasingHex
                            OsmPisteDifficulty.ADVANCED,
                            OsmPisteDifficulty.EXPERT -> palette.advancedHex to palette.advancedCasingHex
                            OsmPisteDifficulty.FREERIDE -> palette.freerideHex to palette.defaultCasingHex
                            OsmPisteDifficulty.UNKNOWN -> palette.unknownHex to palette.defaultCasingHex
                        }
                        addStringProperty(PROP_COLOR, lineColor)
                        addStringProperty(PROP_CASING_COLOR, casingColor)
                        val label = when {
                            ref != null && name != null && !name.startsWith(ref, ignoreCase = true) -> "$ref $name"
                            name != null -> name
                            ref != null -> ref
                            else -> ""
                        }
                        addStringProperty(PROP_LABEL, label)
                    }
                }

                if (isLift) {
                    liftFeatures.add(mlFeature)
                } else {
                    runFeatures.add(mlFeature)
                }
            }
        }

        return LocalOsmOverlayCollections(
            runsCollection = FeatureCollection.fromFeatures(runFeatures),
            liftsCollection = FeatureCollection.fromFeatures(liftFeatures)
        )
    }

    /**
     * Partitions matched live operational status features into 3 constant-paint GeoJSON
     * collections (`OPEN`, `WIND_HOLD`, `CLOSED`) so MapLibre C++ can render distinct solid vs
     * dashed line patterns without data-driven `line-dasharray` expressions.
     */
    fun buildLiveStatusOverlayCollections(
        matchedFeatures: List<MatchedOsmStatusFeature>
    ): LiveStatusOverlayCollections {
        if (matchedFeatures.isEmpty()) {
            val empty = FeatureCollection.fromFeatures(emptyList())
            return LiveStatusOverlayCollections(empty, empty, empty)
        }

        val openFeatures = ArrayList<Feature>()
        val windHoldFeatures = ArrayList<Feature>()
        val closedFeatures = ArrayList<Feature>()
        val seenIds = HashSet<String>(matchedFeatures.size)

        for (matched in matchedFeatures) {
            val osm = matched.osmFeature
            if (osm.polyline.size < 2 || !seenIds.add(osm.osmFeatureId)) continue
            val pts = osm.polyline.map { Point.fromLngLat(it.longitude, it.latitude) }
            val mlFeature = Feature.fromGeometry(LineString.fromLngLats(pts), null, osm.osmFeatureId).apply {
                addStringProperty("osmFeatureId", osm.osmFeatureId)
                addStringProperty("featureKind", osm.kind.name)
                addStringProperty("operationalStatus", matched.facilityStatus.status.name)
            }
            when (matched.facilityStatus.status) {
                OperationalStatus.OPEN -> openFeatures.add(mlFeature)
                OperationalStatus.WIND_HOLD -> windHoldFeatures.add(mlFeature)
                OperationalStatus.CLOSED -> closedFeatures.add(mlFeature)
                OperationalStatus.SCHEDULED, OperationalStatus.UNKNOWN -> Unit
            }
        }

        return LiveStatusOverlayCollections(
            openCollection = FeatureCollection.fromFeatures(openFeatures),
            windHoldCollection = FeatureCollection.fromFeatures(windHoldFeatures),
            closedCollection = FeatureCollection.fromFeatures(closedFeatures)
        )
    }

    /**
     * Partitions resort pistes into separate constant-paint `completed` vs `unskied` GeoJSON
     * collections for the Resort Explorer completion map preview.
     */
    fun buildPisteCompletionOverlayCollections(
        completedPisteFeatureIds: Set<String>,
        cachedGeoJsonPayloads: List<String>,
        explicitPisteFeatures: List<OsmFeature> = emptyList()
    ): PisteCompletionOverlayCollections {
        if (completedPisteFeatureIds.isEmpty() && explicitPisteFeatures.isEmpty()) {
            val empty = FeatureCollection.fromFeatures(emptyList())
            return PisteCompletionOverlayCollections(empty, empty)
        }

        val completedFeatures = ArrayList<Feature>()
        val unskiedFeatures = ArrayList<Feature>()
        val seenIds = HashSet<String>()

        if (explicitPisteFeatures.isNotEmpty()) {
            for (feature in explicitPisteFeatures) {
                if (feature.kind != OsmFeatureKind.PISTE || feature.polyline.size < 2) continue
                if (!seenIds.add(feature.osmFeatureId)) continue
                val pts = feature.polyline.map { Point.fromLngLat(it.longitude, it.latitude) }
                val mlFeature = Feature.fromGeometry(LineString.fromLngLats(pts), null, feature.osmFeatureId).apply {
                    addStringProperty("osmFeatureId", feature.osmFeatureId)
                    addStringProperty("featureKind", "PISTE")
                }
                if (feature.osmFeatureId in completedPisteFeatureIds) {
                    completedFeatures.add(mlFeature)
                } else {
                    unskiedFeatures.add(mlFeature)
                }
            }
        } else {
            for (payload in cachedGeoJsonPayloads) {
                if (payload.isBlank()) continue
                val root = runCatching { lenientJson.parseToJsonElement(payload).jsonObject }.getOrNull()
                    ?: continue
                val featuresArr = root["features"]?.jsonArray ?: JsonArray(emptyList())
                for (elem in featuresArr) {
                    val obj = runCatching { elem.jsonObject }.getOrNull() ?: continue
                    val props = obj["properties"]?.jsonObject ?: continue
                    val geom = obj["geometry"]?.jsonObject ?: continue
                    if (geom["type"]?.jsonPrimitive?.content != "LineString") continue
                    val kindRaw = props["featureKind"]?.jsonPrimitive?.content.orEmpty()
                    val aerialway = props["aerialway"]?.jsonPrimitive?.content
                    if (kindRaw.equals("AERIALWAY", ignoreCase = true) || !aerialway.isNullOrBlank()) continue

                    val osmId = props["osmFeatureId"]?.jsonPrimitive?.content
                        ?: obj["id"]?.jsonPrimitive?.content
                        ?: continue
                    if (!seenIds.add(osmId)) continue

                    val coordsJson = geom["coordinates"]?.jsonArray ?: continue
                    val pts = ArrayList<Point>(coordsJson.size)
                    for (c in coordsJson) {
                        val pair = runCatching { c.jsonArray }.getOrNull() ?: continue
                        if (pair.size >= 2) {
                            val lon = pair[0].jsonPrimitive.doubleOrNull ?: continue
                            val lat = pair[1].jsonPrimitive.doubleOrNull ?: continue
                            pts.add(Point.fromLngLat(lon, lat))
                        }
                    }
                    if (pts.size < 2) continue

                    val mlFeature = Feature.fromGeometry(LineString.fromLngLats(pts), null, osmId).apply {
                        addStringProperty("osmFeatureId", osmId)
                        addStringProperty("featureKind", "PISTE")
                    }
                    if (osmId in completedPisteFeatureIds) {
                        completedFeatures.add(mlFeature)
                    } else {
                        unskiedFeatures.add(mlFeature)
                    }
                }
            }
        }

        return PisteCompletionOverlayCollections(
            completedCollection = FeatureCollection.fromFeatures(completedFeatures),
            unskiedCollection = FeatureCollection.fromFeatures(unskiedFeatures)
        )
    }

    fun inspectFeature(
        feature: Feature,
        layerIdHint: String? = null,
        segments: List<SessionSegment> = emptyList(),
        pisteColorScheme: PisteColorScheme = PisteColorScheme.AUTO_BY_GPS,
        measurementSystem: MeasurementSystem = MeasurementSystem.SYSTEM_DEFAULT,
        referenceLatitude: Double? = null,
        referenceLongitude: Double? = null,
        countryCodeHint: String? = null,
        locale: Locale = Locale.getDefault(),
        liveStatusSnapshot: ResortLiveStatusSnapshot? = null,
        matchedStatusFeatures: List<MatchedOsmStatusFeature> = emptyList()
    ): InspectedSkiFeature? {
        val kindProp = feature.optString("featureKind")
        val liftTypeRaw = feature.optString("liftType")
            ?: feature.optString("aerialway")
        val isLift = kindProp.equals("AERIALWAY", ignoreCase = true) ||
            !liftTypeRaw.isNullOrBlank() ||
            (layerIdHint != null && layerIdHint.contains("lift", ignoreCase = true))

        val osmId = feature.optString("osmFeatureId")
            ?: feature.optString("id")
            ?: feature.id()?.trim()?.takeIf { it.isNotEmpty() }

        val rawName = feature.optString("name")
            ?: feature.optString("piste:name")
        val rawRef = feature.optString("ref")
            ?: feature.optString("piste:ref")

        val geometryCoords = extractFirstLineCoordinates(feature)
        val firstCoord = geometryCoords.firstOrNull()
        val effectiveLat = referenceLatitude ?: firstCoord?.second
        val effectiveLon = referenceLongitude ?: firstCoord?.first

        val rawLengthMeters = feature.optDouble("lengthMeters")
            ?: feature.optDouble("length")
            ?: computePointsLengthMeters(geometryCoords.map { Point.fromLngLat(it.first, it.second) })
        val lengthText = if (rawLengthMeters >= 15.0) {
            UnitFormatter.formatDistance(
                meters = rawLengthMeters,
                preference = measurementSystem,
                locale = locale,
                allowSubKilometerMeters = true
            ).toUiText()
        } else {
            null
        }

        val resolvedLiveStatus = resolveInspectedOperationalStatus(
            feature = feature,
            osmId = osmId,
            kind = if (isLift) OsmFeatureKind.AERIALWAY else OsmFeatureKind.PISTE,
            rawName = rawName,
            rawRef = rawRef,
            liveStatusSnapshot = liveStatusSnapshot,
            matchedStatusFeatures = matchedStatusFeatures,
            measurementSystem = measurementSystem,
            locale = locale
        )

        return if (isLift) {
            buildInspectedLift(
                osmId = osmId,
                rawName = rawName,
                rawRef = rawRef,
                liftTypeRaw = liftTypeRaw,
                lengthText = lengthText,
                capacityRaw = feature.optInt("aerialway:capacity") ?: feature.optInt("capacity"),
                segments = segments,
                liveStatus = resolvedLiveStatus
            )
        } else {
            val rawDiff = feature.optString("difficulty")
                ?: feature.optString("piste:difficulty")
            val rawPisteType = feature.optString("piste:type")
                ?: feature.optString("uses")
            buildInspectedPiste(
                osmId = osmId,
                rawName = rawName,
                rawRef = rawRef,
                rawDifficulty = rawDiff,
                rawPisteType = rawPisteType,
                lengthText = lengthText,
                segments = segments,
                pisteColorScheme = pisteColorScheme,
                measurementSystem = measurementSystem,
                latitude = effectiveLat,
                longitude = effectiveLon,
                countryCodeHint = countryCodeHint,
                locale = locale,
                liveStatus = resolvedLiveStatus
            )
        }
    }

    private fun resolveInspectedOperationalStatus(
        feature: Feature,
        osmId: String?,
        kind: OsmFeatureKind,
        rawName: String?,
        rawRef: String?,
        liveStatusSnapshot: ResortLiveStatusSnapshot?,
        matchedStatusFeatures: List<MatchedOsmStatusFeature>,
        measurementSystem: MeasurementSystem,
        locale: Locale
    ): InspectedOperationalStatus? {
        val targetIdNorm = normalizeOsmId(osmId)
        val matchedById = if (osmId != null || targetIdNorm != null) {
            matchedStatusFeatures.firstOrNull { item ->
                item.osmFeature.kind == kind &&
                    (item.osmFeature.osmFeatureId == osmId ||
                        (targetIdNorm != null && normalizeOsmId(item.osmFeature.osmFeatureId) == targetIdNorm))
            }?.facilityStatus
        } else {
            null
        }

        val facility = matchedById ?: liveStatusSnapshot?.let { snapshot ->
            LiveStatusFeatureMatcher.findBestStatusMatch(
                kind = kind,
                rawName = rawName,
                rawRef = rawRef,
                facilities = snapshot.facilities,
                osmFeatureId = osmId
            )
        }

        if (facility != null && facility.status != OperationalStatus.UNKNOWN) {
            val resolvedSystem = UnitFormatter.resolveMeasurementSystem(measurementSystem, locale)
            val snowDepthUi = facility.snowDepthMeters
                ?.takeIf { it.isFinite() && it > 0f }
                ?.let { meters ->
                    UnitFormatter.formatSnowDepthMeters(
                        meters = meters.toDouble(),
                        resolvedSystem = resolvedSystem,
                        locale = locale
                    ).toUiText()
                }
            val snowConditionUi = facility.snowConditionGrade?.let { grade ->
                UiText.StringResource(SlovakiaLiveUiMappers.snowConditionLabelRes(grade))
            }
            val waitTimeUi = SlovakiaLiveUiMappers.formatFacilityWaitTime(facility)

            return InspectedOperationalStatus(
                status = facility.status,
                reasonMessage = facility.reasonMessage,
                sourceName = facility.sourceName ?: liveStatusSnapshot?.providerName,
                updatedAtEpochMs = facility.updatedAtEpochMs ?: liveStatusSnapshot?.fetchedAtEpochMs,
                snowDepthText = snowDepthUi,
                snowConditionGrade = facility.snowConditionGrade,
                snowConditionText = snowConditionUi,
                waitTimeText = waitTimeUi
            )
        }

        val osmTagStatus = LiftieAndResortStatusParser.parseOsmOperationalTags(
            pisteStatus = feature.optString("piste:status"),
            aerialwayStatus = feature.optString("aerialway:status"),
            disusedAerialway = feature.optString("disused:aerialway"),
            disusedPisteType = feature.optString("disused:piste:type")
        )
        if (osmTagStatus != OperationalStatus.UNKNOWN) {
            return InspectedOperationalStatus(
                status = osmTagStatus,
                reasonMessage = null,
                sourceName = "OpenStreetMap",
                updatedAtEpochMs = null
            )
        }

        return null
    }

    private fun buildInspectedPiste(
        osmId: String?,
        rawName: String?,
        rawRef: String?,
        rawDifficulty: String?,
        rawPisteType: String?,
        lengthText: UiText?,
        segments: List<SessionSegment>,
        pisteColorScheme: PisteColorScheme,
        measurementSystem: MeasurementSystem,
        latitude: Double?,
        longitude: Double?,
        countryCodeHint: String?,
        locale: Locale,
        liveStatus: InspectedOperationalStatus?
    ): InspectedSkiFeature.Piste {
        val (cleanTitle, resolvedRef) = splitRefAndTitle(rawName = rawName, rawRef = rawRef)
        val titleUiText = if (cleanTitle != null) {
            UiText.DynamicString(cleanTitle)
        } else if (resolvedRef != null) {
            UiText.DynamicString(resolvedRef)
        } else {
            UiText.StringResource(R.string.map_feature_unnamed_piste)
        }
        val refBadge = if (cleanTitle != null) resolvedRef else null

        val normalizedDiff = normalizeDifficultyTag(rawDifficulty)
        val resolvedScheme = PisteDifficultyMapper.resolveColorScheme(
            preference = pisteColorScheme,
            latitude = latitude,
            longitude = longitude,
            fallbackLocale = locale
        )
        val visualSpec = PisteDifficultyMapper.mapResolved(
            difficulty = normalizedDiff,
            scheme = resolvedScheme,
            countryCodeHint = countryCodeHint ?: locale.country
        )

        val normalizedType = rawPisteType?.lowercase(Locale.ROOT).orEmpty()
        val pisteTypeLabel = when {
            normalizedType.contains("skitour") || normalizedType.contains("tour") -> {
                UiText.StringResource(R.string.map_feature_piste_type_skitour)
            }
            normalizedDiff == OsmPisteDifficulty.FREERIDE ||
                normalizedType.contains("freeride") -> {
                UiText.StringResource(R.string.map_feature_piste_type_freeride)
            }
            else -> UiText.StringResource(R.string.map_feature_piste_type_downhill)
        }

        val matchingRuns = segments.filter { seg ->
            seg.type == SegmentType.SKIING &&
                seg.runNumber != null &&
                matchesSegmentToFeature(
                    segment = seg,
                    targetOsmId = osmId,
                    rawName = rawName,
                    rawRef = resolvedRef,
                    cleanTitle = cleanTitle
                )
        }

        var topSpeedMps = 0f
        for (run in matchingRuns) {
            topSpeedMps = max(topSpeedMps, run.maxSpeedMps)
        }
        val formattedTopSpeed = if (matchingRuns.isNotEmpty() && topSpeedMps > 0f) {
            UnitFormatter.formatDetailSpeed(
                speedMps = topSpeedMps,
                preference = measurementSystem,
                locale = locale
            )
        } else {
            null
        }

        return InspectedSkiFeature.Piste(
            osmFeatureId = osmId,
            title = titleUiText,
            refBadge = refBadge,
            visualSpec = visualSpec,
            pisteTypeLabel = pisteTypeLabel,
            lengthText = lengthText,
            hasSessionContext = segments.isNotEmpty(),
            dayRunCount = matchingRuns.size,
            dayMaxSpeed = formattedTopSpeed,
            liveStatus = liveStatus
        )
    }

    private fun buildInspectedLift(
        osmId: String?,
        rawName: String?,
        rawRef: String?,
        liftTypeRaw: String?,
        lengthText: UiText?,
        capacityRaw: Int?,
        segments: List<SessionSegment>,
        liveStatus: InspectedOperationalStatus?
    ): InspectedSkiFeature.Lift {
        val (cleanTitle, resolvedRef) = splitRefAndTitle(rawName = rawName, rawRef = rawRef)
        val titleUiText = if (cleanTitle != null) {
            UiText.DynamicString(cleanTitle)
        } else if (resolvedRef != null) {
            UiText.DynamicString(resolvedRef)
        } else {
            UiText.StringResource(R.string.map_feature_unnamed_lift)
        }
        val refBadge = if (cleanTitle != null) resolvedRef else null

        val liftTypeRes = when (liftTypeRaw?.trim()?.lowercase(Locale.ROOT)?.replace('-', '_')) {
            "cable_car" -> R.string.map_feature_lift_cable_car
            "gondola" -> R.string.map_feature_lift_gondola
            "chair_lift", "chairlift" -> R.string.map_feature_lift_chair_lift
            "mixed_lift", "mixed", "hybrid" -> R.string.map_feature_lift_mixed_lift
            "t_bar", "j_bar", "anchor" -> R.string.map_feature_lift_t_bar
            "platter", "button" -> R.string.map_feature_lift_platter
            "drag_lift", "rope_tow", "tow" -> R.string.map_feature_lift_drag_lift
            "magic_carpet", "carpet" -> R.string.map_feature_lift_magic_carpet
            "funicular", "railway" -> R.string.map_feature_lift_funicular
            else -> R.string.map_feature_unnamed_lift
        }

        val capacityText = if (capacityRaw != null && capacityRaw > 0) {
            UiText.StringResource(
                resId = R.string.map_feature_capacity_format,
                args = listOf(capacityRaw)
            )
        } else {
            null
        }

        val matchingLifts = segments.count { seg ->
            seg.type == SegmentType.LIFT &&
                matchesSegmentToFeature(
                    segment = seg,
                    targetOsmId = osmId,
                    rawName = rawName,
                    rawRef = resolvedRef,
                    cleanTitle = cleanTitle
                )
        }

        return InspectedSkiFeature.Lift(
            osmFeatureId = osmId,
            title = titleUiText,
            refBadge = refBadge,
            liftTypeLabel = UiText.StringResource(liftTypeRes),
            lengthText = lengthText,
            capacityText = capacityText,
            hasSessionContext = segments.isNotEmpty(),
            dayRideCount = matchingLifts,
            liveStatus = liveStatus
        )
    }

    internal fun normalizeDifficultyTag(rawTag: String?): OsmPisteDifficulty {
        val cleaned = rawTag?.trim()?.lowercase(Locale.ROOT) ?: return OsmPisteDifficulty.UNKNOWN
        return when (cleaned) {
            "novice" -> OsmPisteDifficulty.NOVICE
            "easy" -> OsmPisteDifficulty.EASY
            "intermediate" -> OsmPisteDifficulty.INTERMEDIATE
            "advanced", "difficult" -> OsmPisteDifficulty.ADVANCED
            "expert", "extreme" -> OsmPisteDifficulty.EXPERT
            "freeride" -> OsmPisteDifficulty.FREERIDE
            else -> OsmPisteDifficulty.UNKNOWN
        }
    }

    private fun splitRefAndTitle(rawName: String?, rawRef: String?): Pair<String?, String?> {
        val cleanRef = rawRef?.trim()?.takeIf { it.isNotEmpty() }
        val cleanName = rawName?.trim()?.takeIf { it.isNotEmpty() }

        if (cleanRef != null && cleanName != null) {
            if (cleanName.equals(cleanRef, ignoreCase = true)) {
                return null to cleanRef
            }
            val stripped = if (cleanName.startsWith("$cleanRef ", ignoreCase = true)) {
                cleanName.substring(cleanRef.length).trim().takeIf { it.isNotEmpty() }
            } else {
                cleanName
            }
            return stripped to cleanRef
        }
        return cleanName to cleanRef
    }

    private fun matchesSegmentToFeature(
        segment: SessionSegment,
        targetOsmId: String?,
        rawName: String?,
        rawRef: String?,
        cleanTitle: String?
    ): Boolean {
        val segIdNorm = normalizeOsmId(segment.osmFeatureId)
        val targetIdNorm = normalizeOsmId(targetOsmId)
        if (segIdNorm != null && targetIdNorm != null && segIdNorm == targetIdNorm) {
            return true
        }

        val segNameNorm = normalizeDisplayToken(segment.featureName) ?: return false
        val candidateNames = buildSet {
            normalizeDisplayToken(rawName)?.let(::add)
            normalizeDisplayToken(cleanTitle)?.let(::add)
            if (!rawRef.isNullOrBlank() && !cleanTitle.isNullOrBlank()) {
                normalizeDisplayToken("$rawRef $cleanTitle")?.let(::add)
            }
        }
        return segNameNorm in candidateNames
    }

    private fun normalizeOsmId(rawId: String?): String? {
        val trimmed = rawId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        val digits = NUMERIC_ID_REGEX.find(trimmed)?.value
        return digits ?: trimmed
    }

    private fun normalizeDisplayToken(raw: String?): String? {
        val trimmed = raw?.trim()?.lowercase(Locale.ROOT)?.replace(WHITESPACE_REGEX, " ")
        return trimmed?.takeIf { it.isNotEmpty() }
    }

    private fun extractFirstLineCoordinates(feature: Feature): List<Pair<Double, Double>> {
        return when (val g = feature.geometry()) {
            is LineString -> g.coordinates().map { it.longitude() to it.latitude() }
            is MultiLineString -> g.coordinates().firstOrNull()?.map { it.longitude() to it.latitude() }.orEmpty()
            else -> emptyList()
        }
    }

    private fun computePointsLengthMeters(points: List<Point>): Double {
        if (points.size < 2) return 0.0
        var sum = 0.0
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            sum += GeoMath.haversineDistanceMeters(
                a.latitude(),
                a.longitude(),
                b.latitude(),
                b.longitude()
            )
        }
        return sum
    }

    private fun Feature.optString(key: String): String? {
        val el = properties()?.get(key) ?: return null
        if (!el.isJsonPrimitive) return null
        return runCatching { el.asString.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun Feature.optDouble(key: String): Double? {
        val el = properties()?.get(key) ?: return null
        if (!el.isJsonPrimitive) return null
        return runCatching { el.asDouble }.getOrNull()?.takeIf { it.isFinite() }
    }

    private fun Feature.optInt(key: String): Int? {
        val el = properties()?.get(key) ?: return null
        if (!el.isJsonPrimitive) return null
        return runCatching { el.asInt }.getOrNull()
    }

    private val NUMERIC_ID_REGEX = Regex("""\d{3,}""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
}
