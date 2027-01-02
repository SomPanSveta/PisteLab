package app.pistelab.android.domain.status

import app.pistelab.android.domain.common.JsonFieldSupport
import app.pistelab.android.domain.common.JsonFieldSupport.floatField
import app.pistelab.android.domain.common.JsonFieldSupport.intField
import app.pistelab.android.domain.common.JsonFieldSupport.stringField
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject

/**
 * Shared pure-Kotlin parser for `skiresort.info/livedatalist.json?uids=...` batch feeds used by
 * regional resort packs (Croatia, Slovenia).
 */
object SkiResortLiveDataBatchParser {

    enum class RawOperatingState {
        OPEN,
        TEMPORARY,
        CLOSED,
        NA;

        companion object {
            fun fromRaw(raw: String?): RawOperatingState =
                when (raw?.trim()?.lowercase(Locale.ROOT)) {
                    "open", "opened" -> OPEN
                    "temporary", "partly", "partial", "limited" -> TEMPORARY
                    "closed", "close" -> CLOSED
                    else -> NA
                }
        }
    }

    data class ParsedResortEntry(
        val skiresortUid: Int,
        val resortName: String,
        val operatingState: RawOperatingState,
        val liftsOpen: Int,
        val liftsTotal: Int,
        val slopesOpenKm: Float,
        val slopesTotalKm: Float,
        val snowBaseCm: Int?,
        val snowSummitCm: Int?,
        val snowQuality: String?,
        val lastSnowfall: String?
    ) {
        fun toResortLiveStatusSnapshot(
            providerName: String,
            fetchedAtEpochMs: Long,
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

            val openPistesSummary = if (slopesOpenKm > 0f) maxOf(1, slopesOpenKm.roundToInt()) else 0
            val totalPistesSummary = if (slopesTotalKm > 0f) maxOf(openPistesSummary, slopesTotalKm.roundToInt()) else 0

            val isLiveFeed = operatingState == RawOperatingState.OPEN ||
                operatingState == RawOperatingState.TEMPORARY ||
                operatingState == RawOperatingState.CLOSED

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
                bestSnowConditionGrade = mapSnowQualityToGrade(snowQuality),
                centerLatitude = centerLatitude,
                centerLongitude = centerLongitude,
                attributionText = providerName
            )
        }
    }

    fun parseBatchEntries(
        rawJson: String,
        regionLabel: String,
        resolveResortName: (Int) -> String
    ): Result<Map<Int, ParsedResortEntry>> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty $regionLabel livedatalist JSON payload"))
        }

        val root = runCatching { JsonFieldSupport.LenientJson.parseToJsonElement(trimmed) as? JsonObject }
            .getOrElse { return Result.failure(it) }
            ?: return Result.failure(IllegalArgumentException("Expected JSON object at root of livedatalist.json"))

        val resortsObj = (root["resorts"] as? JsonObject) ?: root
        val results = LinkedHashMap<Int, ParsedResortEntry>(resortsObj.size)

        for ((rawUid, elem) in resortsObj) {
            val uid = rawUid.trim().toIntOrNull() ?: continue
            val obj = elem as? JsonObject ?: continue
            val liftsOpen = obj.intField("liftsOpen")?.coerceAtLeast(0) ?: 0
            val liftsTotal = obj.intField("liftsTot")?.coerceAtLeast(0) ?: 0
            val slopesOpenKm = obj.floatField("slopeOpen")?.coerceAtLeast(0f) ?: 0f
            val slopesTotalKm = obj.floatField("slopeTot")?.coerceAtLeast(0f) ?: 0f

            results[uid] = ParsedResortEntry(
                skiresortUid = uid,
                resortName = resolveResortName(uid),
                operatingState = RawOperatingState.fromRaw(obj.stringField("status")),
                liftsOpen = liftsOpen,
                liftsTotal = maxOf(liftsOpen, liftsTotal),
                slopesOpenKm = slopesOpenKm,
                slopesTotalKm = maxOf(slopesOpenKm, slopesTotalKm),
                snowBaseCm = obj.intField("snowBase")?.takeIf { it >= 0 },
                snowSummitCm = (obj.intField("snowTop") ?: obj.intField("snowTopOrBottom"))?.takeIf { it >= 0 },
                snowQuality = obj.stringField("snowreportSnowquality"),
                lastSnowfall = obj.stringField("snowreportLastsnowLabel")
            )
        }

        if (results.isEmpty()) {
            return Result.failure(IllegalStateException("No $regionLabel resort entries found in livedatalist.json"))
        }

        return Result.success(results)
    }

    fun mapSnowQualityToGrade(rawQuality: String?): SnowConditionGrade? {
        val norm = rawQuality?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            norm.contains("pulver") || norm.contains("powder") || norm.contains("prsic") ||
                norm.contains("pršič") || norm.contains("puder") || norm.contains("suh") ||
                norm.contains("neuschnee") || norm.contains("new snow") || norm.contains("fresh") ->
                SnowConditionGrade.VERY_GOOD
            norm.contains("griffig") || norm.contains("packed") || norm.contains("hard") ||
                norm.contains("kunstschnee") || norm.contains("machine") || norm.contains("utaban") ||
                norm.contains("teptan") || norm.contains("kompakt") || norm.contains("tvrd") ||
                norm.contains("good") || norm.contains("gut") ->
                SnowConditionGrade.GOOD
            norm.contains("nass") || norm.contains("wet") || norm.contains("slush") ||
                norm.contains("sulz") || norm.contains("spring") || norm.contains("firn") ||
                norm.contains("eis") || norm.contains("ice") || norm.contains("mokar") ||
                norm.contains("led") || norm.contains("limited") ->
                SnowConditionGrade.LIMITED
            norm.contains("keine") || norm.contains("none") || norm.contains("unsuitable") ->
                SnowConditionGrade.UNSUITABLE
            else -> null
        }
    }
}
