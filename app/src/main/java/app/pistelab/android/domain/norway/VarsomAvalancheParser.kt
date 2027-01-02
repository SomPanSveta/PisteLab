package app.pistelab.android.domain.norway

import app.pistelab.android.domain.common.JsonFieldSupport
import app.pistelab.android.domain.common.JsonFieldSupport.intField
import app.pistelab.android.domain.common.JsonFieldSupport.stringField
import app.pistelab.android.domain.slovakia.AvalancheElevationRating
import app.pistelab.android.domain.slovakia.AvalancheProblem
import app.pistelab.android.domain.slovakia.AvalancheProblemType
import app.pistelab.android.domain.slovakia.AvalancheTendency
import app.pistelab.android.domain.slovakia.CompassAspect
import app.pistelab.android.domain.slovakia.ElevationBandKind
import app.pistelab.android.domain.slovakia.RegionalAvalancheBulletin
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Pure-Kotlin parser for official Norwegian NVE Varsom EAWS avalanche bulletins
 * (`https://api01.nve.no/hydrology/forecast/avalanche/v6.3.0/api/AvalancheWarningByCoordinates/Detail/{lat}/{lon}/{langKey}/{start}/{end}`).
 *
 * Zero `android.*` imports; all elevations in SI meters.
 */
object VarsomAvalancheParser {

    const val VARSOM_PORTAL_URL = "https://www.varsom.no/en/avalanche-bulletins/"

    private val OSLO_ZONE: ZoneId = ZoneId.of("Europe/Oslo")

    private val ASPECT_ORDER: List<CompassAspect> = listOf(
        CompassAspect.N,
        CompassAspect.NE,
        CompassAspect.E,
        CompassAspect.SE,
        CompassAspect.S,
        CompassAspect.SW,
        CompassAspect.W,
        CompassAspect.NW
    )

    fun resolveVarsomLang(appLanguageTag: String?): Pair<Int, String> {
        val norm = appLanguageTag?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT).orEmpty()
        return if (norm == "nb" || norm.startsWith("nb-") ||
            norm == "nn" || norm.startsWith("nn-") ||
            norm == "no" || norm.startsWith("no-")
        ) {
            1 to "nb"
        } else {
            2 to "en"
        }
    }

    /**
     * Parses a Varsom `Detail` JSON array and returns the first rated daily bulletin (danger 1..5).
     */
    fun parseDetailJson(
        rawJson: String,
        languageCode: String = "en"
    ): Result<RegionalAvalancheBulletin> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty Varsom avalanche JSON payload"))
        }

        val array = runCatching { JsonFieldSupport.LenientJson.parseToJsonElement(trimmed) as? JsonArray }
            .getOrElse { return Result.failure(it) }
            ?: return Result.failure(IllegalArgumentException("Expected JSON array from Varsom API"))

        for (element in array) {
            val obj = element as? JsonObject ?: continue
            val dangerLevel = obj.intField("DangerLevel")
                ?: obj.stringField("DangerLevel")?.toIntOrNull()
                ?: 0
            if (dangerLevel !in 1..5) continue

            val regionId = obj.intField("RegionId") ?: obj.stringField("RegionId")?.toIntOrNull()
            val regionCode = if (regionId != null) "NO-$regionId" else "NO"
            val regionName = obj.stringField("RegionName")?.takeIf { it.isNotBlank() }

            val exposedHeight = obj.intField("ExposedHeight1")?.takeIf { it > 0 }
            val exposedFill = obj.intField("ExposedHeightFill") ?: 0
            val ratingBand = mapElevationBand(exposedFill, exposedHeight)

            val ratings = listOf(
                AvalancheElevationRating(
                    dangerLevel = dangerLevel,
                    bandKind = ratingBand.first,
                    thresholdMeters = ratingBand.second
                )
            )

            val problemsArray = obj["AvalancheProblems"] as? JsonArray
            val problems = problemsArray?.mapNotNull { item ->
                val pObj = item as? JsonObject ?: return@mapNotNull null
                val type = mapProblemType(
                    typeId = pObj.intField("AvalancheProblemTypeId"),
                    typeName = pObj.stringField("AvalancheProblemTypeName")
                ) ?: return@mapNotNull null
                val aspects = parseValidExpositions(pObj.stringField("ValidExpositions"))
                val pHeight = pObj.intField("ExposedHeight1")?.takeIf { it > 0 }
                val pFill = pObj.intField("ExposedHeightFill") ?: 0
                val pBand = mapElevationBand(pFill, pHeight)
                AvalancheProblem(
                    type = type,
                    aspects = aspects,
                    bandKind = pBand.first,
                    thresholdMeters = pBand.second
                )
            }.orEmpty()

            val highlights = obj.stringField("MainText")?.trim()?.takeIf { it.isNotEmpty() }
            val rawDanger = obj.stringField("AvalancheDanger")?.trim()?.takeIf { it.isNotEmpty() }
            val rawSnowSurface = obj.stringField("SnowSurface")?.trim()?.takeIf { it.isNotEmpty() }
            val activityComment = if (languageCode == "nb") {
                rawDanger?.takeIf { it != highlights }
            } else {
                null
            }
            val snowpackComment = if (languageCode == "nb") {
                rawSnowSurface
            } else {
                null
            }

            val validFromMs = parseOsloTimestamp(obj.stringField("ValidFrom"))
            val validToMs = parseOsloTimestamp(obj.stringField("ValidTo"))
            val publishedMs = parseOsloTimestamp(obj.stringField("PublishTime"))

            return Result.success(
                RegionalAvalancheBulletin(
                    regionCode = regionCode,
                    maxDangerLevel = dangerLevel,
                    ratings = ratings,
                    problems = problems,
                    tendency = AvalancheTendency.UNKNOWN,
                    highlights = highlights,
                    activityComment = activityComment,
                    snowpackComment = snowpackComment,
                    validFromEpochMs = validFromMs,
                    validUntilEpochMs = validToMs,
                    reportedAtEpochMs = publishedMs,
                    language = languageCode,
                    regionName = regionName
                )
            )
        }

        return Result.failure(IllegalStateException("No rated (1..5) Varsom avalanche warning found"))
    }

    internal fun parseValidExpositions(bits: String?): Set<CompassAspect> {
        if (bits.isNullOrBlank() || bits.length < 8) return emptySet()
        val result = LinkedHashSet<CompassAspect>(8)
        for (i in 0 until 8) {
            if (bits[i] == '1') {
                result.add(ASPECT_ORDER[i])
            }
        }
        return result
    }

    private fun mapElevationBand(fill: Int, heightMeters: Int?): Pair<ElevationBandKind, Int?> {
        if (heightMeters == null || heightMeters <= 0) return ElevationBandKind.ALL to null
        return when (fill) {
            1 -> ElevationBandKind.ABOVE_METERS to heightMeters
            2 -> ElevationBandKind.BELOW_METERS to heightMeters
            else -> ElevationBandKind.ALL to null
        }
    }

    private fun mapProblemType(typeId: Int?, typeName: String?): AvalancheProblemType? {
        // Official NVE Varsom AvalancheProblemTypeId codes
        when (typeId) {
            3, 7 -> return AvalancheProblemType.NEW_SNOW
            5, 45 -> return AvalancheProblemType.WET_SNOW
            10 -> return AvalancheProblemType.WIND_SLAB
            30 -> return AvalancheProblemType.PERSISTENT_WEAK_LAYERS
            37 -> return AvalancheProblemType.GLIDING_SNOW
            50 -> return AvalancheProblemType.CORNICE
        }
        val norm = typeName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            norm.contains("wind") || norm.contains("fokksn") -> AvalancheProblemType.WIND_SLAB
            norm.contains("wet") || norm.contains("våt") -> AvalancheProblemType.WET_SNOW
            norm.contains("new snow") || norm.contains("nysn") -> AvalancheProblemType.NEW_SNOW
            norm.contains("persistent") || norm.contains("vedvarende") -> AvalancheProblemType.PERSISTENT_WEAK_LAYERS
            norm.contains("glid") -> AvalancheProblemType.GLIDING_SNOW
            norm.contains("cornice") || norm.contains("skavl") -> AvalancheProblemType.CORNICE
            else -> null
        }
    }

    private fun parseOsloTimestamp(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        runCatching { OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
        return runCatching {
            LocalDateTime.parse(trimmed).atZone(OSLO_ZONE).toInstant().toEpochMilli()
        }.getOrNull()
    }
}
