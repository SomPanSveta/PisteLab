package app.pistelab.android.domain.norway

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SkiResortLiveDataBatchParser
import app.pistelab.android.domain.status.SnowConditionGrade
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Normalized resort operating status from SkiResort.info `livedatalist.json`.
 */
@Serializable
enum class NorwegianOperatingStatus {
    OPEN,
    TEMPORARY,
    CLOSED,
    NA;

    companion object {
        fun fromRaw(raw: String?): NorwegianOperatingStatus =
            fromShared(SkiResortLiveDataBatchParser.RawOperatingState.fromRaw(raw))

        internal fun fromShared(shared: SkiResortLiveDataBatchParser.RawOperatingState): NorwegianOperatingStatus =
            when (shared) {
                SkiResortLiveDataBatchParser.RawOperatingState.OPEN -> OPEN
                SkiResortLiveDataBatchParser.RawOperatingState.TEMPORARY -> TEMPORARY
                SkiResortLiveDataBatchParser.RawOperatingState.CLOSED -> CLOSED
                SkiResortLiveDataBatchParser.RawOperatingState.NA -> NA
            }
    }
}

/**
 * Parsed live operational snapshot for a single Norwegian ski resort from
 * `https://www.skiresort.info/livedatalist.json?uids=...`.
 *
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class NorwegianResortLiveSnapshot(
    val skiresortUid: Int,
    val resortName: String,
    val operatingStatus: NorwegianOperatingStatus,
    val liftsOpen: Int,
    val liftsTotal: Int,
    val slopesOpenKm: Float,
    val slopesTotalKm: Float,
    val snowBaseCm: Int? = null,
    val snowSummitCm: Int? = null,
    val snowQuality: String? = null,
    val lastSnowfall: String? = null,
    val providerName: String = NorwegianLiveFeedParser.PROVIDER_NAME,
    val fetchedAtEpochMs: Long
) {
    val hasLiveStatusData: Boolean
        get() = operatingStatus != NorwegianOperatingStatus.NA ||
            liftsTotal > 0 ||
            slopesTotalKm > 0f ||
            snowBaseCm != null ||
            snowSummitCm != null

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

        val openPistesSummary = if (slopesOpenKm > 0f) maxOf(1, slopesOpenKm.roundToInt()) else 0
        val totalPistesSummary = if (slopesTotalKm > 0f) maxOf(openPistesSummary, slopesTotalKm.roundToInt()) else 0

        val isLiveFeed = operatingStatus == NorwegianOperatingStatus.OPEN ||
            operatingStatus == NorwegianOperatingStatus.TEMPORARY ||
            operatingStatus == NorwegianOperatingStatus.CLOSED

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
            bestSnowConditionGrade = NorwegianLiveFeedParser.mapSnowQualityToGrade(snowQuality),
            centerLatitude = centerLatitude,
            centerLongitude = centerLongitude,
            attributionText = providerName
        )
    }
}

/**
 * Pure-Kotlin parser facade for Norwegian `skiresort.info/livedatalist.json?uids=...` batch feeds,
 * backed by [SkiResortLiveDataBatchParser].
 */
object NorwegianLiveFeedParser {

    const val PROVIDER_NAME = "SkiResort.info (NO)"

    fun parseBatchJson(
        rawJson: String,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<Map<Int, NorwegianResortLiveSnapshot>> =
        SkiResortLiveDataBatchParser.parseBatchEntries(
            rawJson = rawJson,
            regionLabel = "Norwegian",
            resolveResortName = { uid -> NorwegianResortCatalog.findByUid(uid)?.name ?: "Norwegian Resort #$uid" }
        ).map { entries ->
            entries.mapValues { (_, entry) ->
                NorwegianResortLiveSnapshot(
                    skiresortUid = entry.skiresortUid,
                    resortName = entry.resortName,
                    operatingStatus = NorwegianOperatingStatus.fromShared(entry.operatingState),
                    liftsOpen = entry.liftsOpen,
                    liftsTotal = entry.liftsTotal,
                    slopesOpenKm = entry.slopesOpenKm,
                    slopesTotalKm = entry.slopesTotalKm,
                    snowBaseCm = entry.snowBaseCm,
                    snowSummitCm = entry.snowSummitCm,
                    snowQuality = entry.snowQuality,
                    lastSnowfall = entry.lastSnowfall,
                    providerName = PROVIDER_NAME,
                    fetchedAtEpochMs = fetchedAtEpochMs
                )
            }
        }

    fun parseResortStatus(
        rawJson: String,
        key: NorwegianResortKey,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): ResortLiveStatusSnapshot {
        val preset = NorwegianResortCatalog.findByKey(key)
        val entry = parseBatchJson(rawJson, fetchedAtEpochMs).getOrNull()?.get(key.skiresortUid)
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

    internal fun mapSnowQualityToGrade(rawQuality: String?): SnowConditionGrade? =
        SkiResortLiveDataBatchParser.mapSnowQualityToGrade(rawQuality)
}
