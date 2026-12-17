package app.pistelab.android.domain.slovenia

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SnowConditionGrade
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Normalized resort operating status from SkiResort.info `livedatalist.json`.
 */
@Serializable
enum class SlovenianOperatingStatus {
    OPEN,
    TEMPORARY,
    CLOSED,
    NA;

    companion object {
        fun fromRaw(raw: String?): SlovenianOperatingStatus {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "open", "opened" -> OPEN
                "temporary", "partly", "partial", "limited" -> TEMPORARY
                "closed", "close" -> CLOSED
                else -> NA
            }
        }
    }
}

/**
 * Parsed live operational snapshot for a single Slovenian ski resort from
 * `https://www.skiresort.info/livedatalist.json?uids=...`.
 *
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class SlovenianResortLiveSnapshot(
    val skiresortUid: Int,
    val resortName: String,
    val operatingStatus: SlovenianOperatingStatus,
    val liftsOpen: Int,
    val liftsTotal: Int,
    val slopesOpenKm: Float,
    val slopesTotalKm: Float,
    val snowBaseCm: Int? = null,
    val snowSummitCm: Int? = null,
    val snowQuality: String? = null,
    val lastSnowfall: String? = null,
    val providerName: String = SlovenianLiveFeedParser.PROVIDER_NAME,
    val fetchedAtEpochMs: Long
) {
    val hasLiveStatusData: Boolean
        get() = operatingStatus != SlovenianOperatingStatus.NA ||
            liftsTotal > 0 ||
            slopesTotalKm > 0f ||
            snowBaseCm != null ||
            snowSummitCm != null

    /**
     * Converts this Slovenian live feed snapshot into PisteLab's canonical SI
     * [ResortLiveStatusSnapshot] (snow depths converted from cm to SI meters).
     */
    fun toResortLiveStatusSnapshot(
        centerLatitude: Double? = null,
        centerLongitude: Double? = null,
        isStaleFromCache: Boolean = false
    ): ResortLiveStatusSnapshot {
        val minSnowM = snowBaseCm?.takeIf { it >= 0 }?.let { it / 100f }
        val maxSnowM = snowSummitCm?.takeIf { it >= 0 }?.let { it / 100f }
        val normalizedMinSnow = when {
            minSnowM != null && maxSnowM != null -> minOf(minSnowM, maxSnowM)
            else -> minSnowM ?: maxSnowM
        }
        val normalizedMaxSnow = when {
            minSnowM != null && maxSnowM != null -> maxOf(minSnowM, maxSnowM)
            else -> maxSnowM ?: minSnowM
        }

        // livedatalist.json reports aggregate slope kilometers rather than per-piste counts.
        // Round km to integer counts only as a non-negative summary fallback when total > 0.
        val openPistesSummary = if (slopesOpenKm > 0f) maxOf(1, slopesOpenKm.roundToInt()) else 0
        val totalPistesSummary = if (slopesTotalKm > 0f) maxOf(openPistesSummary, slopesTotalKm.roundToInt()) else 0

        val isLiveFeed = operatingStatus == SlovenianOperatingStatus.OPEN ||
            operatingStatus == SlovenianOperatingStatus.TEMPORARY ||
            operatingStatus == SlovenianOperatingStatus.CLOSED

        return ResortLiveStatusSnapshot(
            resortName = resortName,
            fetchedAtEpochMs = fetchedAtEpochMs,
            providerName = providerName,
            isLiveOperatorFeed = isLiveFeed,
            openLiftsCount = liftsOpen.coerceAtLeast(0),
            totalLiftsCount = maxOf(liftsOpen.coerceAtLeast(0), liftsTotal.coerceAtLeast(0)),
            openPistesCount = openPistesSummary,
            totalPistesCount = totalPistesSummary,
            isStaleFromCache = isStaleFromCache,
            maxSnowDepthMeters = normalizedMaxSnow,
            minSnowDepthMeters = normalizedMinSnow,
            bestSnowConditionGrade = SlovenianLiveFeedParser.mapSnowQualityToGrade(snowQuality),
            centerLatitude = centerLatitude,
            centerLongitude = centerLongitude,
            attributionText = providerName
        )
    }
}

/**
 * Pure-Kotlin `kotlinx.serialization.json` parser for `skiresort.info/livedatalist.json?uids=...`
 * covering all 16 Slovenian ski resorts in a single batch HTTP request.
 *
 * Strictly pure Kotlin (zero `android.*` imports). Never throws on malformed or partial JSON.
 */
object SlovenianLiveFeedParser {

    const val PROVIDER_NAME = "ARSO / SkiResort.info (SI)"

    private val lenientJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Parses a batch `livedatalist.json` payload into a UID-indexed map of
     * [SlovenianResortLiveSnapshot] objects.
     */
    fun parseBatchJson(
        rawJson: String,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<Map<Int, SlovenianResortLiveSnapshot>> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty Slovenian livedatalist JSON payload"))
        }

        val root = runCatching { lenientJson.parseToJsonElement(trimmed) as? JsonObject }
            .getOrElse { return Result.failure(it) }
            ?: return Result.failure(IllegalArgumentException("Expected JSON object at root of livedatalist.json"))

        val resortsObj = (root["resorts"] as? JsonObject) ?: root
        val results = LinkedHashMap<Int, SlovenianResortLiveSnapshot>(resortsObj.size)

        for ((rawUid, elem) in resortsObj) {
            val uid = rawUid.trim().toIntOrNull() ?: continue
            val obj = elem as? JsonObject ?: continue
            val preset = SlovenianResortCatalog.findByUid(uid)
            val resortName = preset?.name ?: "Slovenian Resort #$uid"

            val status = SlovenianOperatingStatus.fromRaw(obj.stringField("status"))
            val liftsOpen = obj.intField("liftsOpen")?.coerceAtLeast(0) ?: 0
            val liftsTotal = obj.intField("liftsTot")?.coerceAtLeast(0) ?: 0
            val slopesOpenKm = obj.floatField("slopeOpen")?.coerceAtLeast(0f) ?: 0f
            val slopesTotalKm = obj.floatField("slopeTot")?.coerceAtLeast(0f) ?: 0f
            val snowBaseCm = obj.intField("snowBase")?.takeIf { it >= 0 }
            val snowSummitCm = (obj.intField("snowTop") ?: obj.intField("snowTopOrBottom"))?.takeIf { it >= 0 }
            val snowQuality = obj.stringField("snowreportSnowquality")
            val lastSnowfall = obj.stringField("snowreportLastsnowLabel")

            results[uid] = SlovenianResortLiveSnapshot(
                skiresortUid = uid,
                resortName = resortName,
                operatingStatus = status,
                liftsOpen = liftsOpen,
                liftsTotal = maxOf(liftsOpen, liftsTotal),
                slopesOpenKm = slopesOpenKm,
                slopesTotalKm = maxOf(slopesOpenKm, slopesTotalKm),
                snowBaseCm = snowBaseCm,
                snowSummitCm = snowSummitCm,
                snowQuality = snowQuality,
                lastSnowfall = lastSnowfall,
                providerName = PROVIDER_NAME,
                fetchedAtEpochMs = fetchedAtEpochMs
            )
        }

        if (results.isEmpty()) {
            return Result.failure(IllegalStateException("No Slovenian resort entries found in livedatalist.json"))
        }

        return Result.success(results)
    }

    /**
     * Parses a batch `livedatalist.json` payload and returns the normalized [ResortLiveStatusSnapshot]
     * for [key]. Never throws; falls back to an honest non-live snapshot if [key] is missing or
     * payload is malformed.
     */
    fun parseResortStatus(
        rawJson: String,
        key: SlovenianResortKey,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): ResortLiveStatusSnapshot {
        val preset = SlovenianResortCatalog.findByKey(key)
        val batch = parseBatchJson(rawJson, fetchedAtEpochMs).getOrNull()
        val entry = batch?.get(key.skiresortUid)
        if (entry != null) {
            return entry.toResortLiveStatusSnapshot(
                centerLatitude = preset?.latitude,
                centerLongitude = preset?.longitude
            )
        }
        return ResortLiveStatusSnapshot(
            resortName = preset?.name ?: key.canonicalName,
            fetchedAtEpochMs = fetchedAtEpochMs,
            providerName = key.providerName,
            isLiveOperatorFeed = false,
            openLiftsCount = 0,
            totalLiftsCount = 0,
            openPistesCount = 0,
            totalPistesCount = 0,
            centerLatitude = preset?.latitude,
            centerLongitude = preset?.longitude,
            attributionText = key.providerName
        )
    }

    internal fun mapSnowQualityToGrade(rawQuality: String?): SnowConditionGrade? {
        val norm = rawQuality?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            norm.contains("pulver") || norm.contains("powder") || norm.contains("prsic") || norm.contains("pršič") ->
                SnowConditionGrade.VERY_GOOD
            norm.contains("griffig") || norm.contains("packed") || norm.contains("hard") ||
                norm.contains("kunstschnee") || norm.contains("machine") || norm.contains("teptan") ||
                norm.contains("kompakt") || norm.contains("good") || norm.contains("gut") ->
                SnowConditionGrade.GOOD
            norm.contains("nass") || norm.contains("wet") || norm.contains("slush") ||
                norm.contains("sulz") || norm.contains("spring") || norm.contains("firn") ||
                norm.contains("eis") || norm.contains("ice") || norm.contains("limited") ->
                SnowConditionGrade.LIMITED
            norm.contains("keine") || norm.contains("none") || norm.contains("unsuitable") ->
                SnowConditionGrade.UNSUITABLE
            else -> null
        }
    }

    private fun JsonObject.stringField(key: String): String? =
        (this[key] as? JsonPrimitive)
            ?.contentOrNull
            ?.trim()
            ?.takeIf {
                it.isNotEmpty() &&
                    !it.equals("null", ignoreCase = true) &&
                    it != "-" &&
                    it != "--"
            }

    private fun JsonObject.intField(key: String): Int? =
        stringField(key)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() }?.roundToInt()

    private fun JsonObject.floatField(key: String): Float? =
        stringField(key)?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() }
}
