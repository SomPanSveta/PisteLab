package app.pistelab.android.domain.spain

import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import app.pistelab.android.domain.status.SkiResortLiveDataBatchParser
import app.pistelab.android.domain.status.SnowConditionGrade
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Normalized resort operating status from SkiResort.info `livedatalist.json`.
 */
@Serializable
enum class SpanishOperatingStatus {
    OPEN,
    TEMPORARY,
    CLOSED,
    NA;

    companion object {
        fun fromRaw(raw: String?): SpanishOperatingStatus =
            fromShared(SkiResortLiveDataBatchParser.RawOperatingState.fromRaw(raw))

        internal fun fromShared(shared: SkiResortLiveDataBatchParser.RawOperatingState): SpanishOperatingStatus =
            when (shared) {
                SkiResortLiveDataBatchParser.RawOperatingState.OPEN -> OPEN
                SkiResortLiveDataBatchParser.RawOperatingState.TEMPORARY -> TEMPORARY
                SkiResortLiveDataBatchParser.RawOperatingState.CLOSED -> CLOSED
                SkiResortLiveDataBatchParser.RawOperatingState.NA -> NA
            }
    }
}

/**
 * Parsed live operational snapshot for a single Spanish ski resort from
 * `https://www.skiresort.info/livedatalist.json?uids=...`.
 *
 * Pure Kotlin domain model with zero `android.*` dependencies.
 */
@Serializable
data class SpanishResortLiveSnapshot(
    val skiresortUid: Int,
    val resortName: String,
    val operatingStatus: SpanishOperatingStatus,
    val liftsOpen: Int,
    val liftsTotal: Int,
    val slopesOpenKm: Float,
    val slopesTotalKm: Float,
    val snowBaseCm: Int? = null,
    val snowSummitCm: Int? = null,
    val snowQuality: String? = null,
    val lastSnowfall: String? = null,
    val providerName: String = SpanishLiveFeedParser.PROVIDER_NAME,
    val fetchedAtEpochMs: Long
) {
    val hasLiveStatusData: Boolean
        get() = operatingStatus != SpanishOperatingStatus.NA ||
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

        val isLiveFeed = operatingStatus == SpanishOperatingStatus.OPEN ||
            operatingStatus == SpanishOperatingStatus.TEMPORARY ||
            operatingStatus == SpanishOperatingStatus.CLOSED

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
            bestSnowConditionGrade = SpanishLiveFeedParser.mapSnowQualityToGrade(snowQuality),
            centerLatitude = centerLatitude,
            centerLongitude = centerLongitude,
            attributionText = providerName
        )
    }
}

/**
 * Pure-Kotlin parser facade for Spanish `skiresort.info/livedatalist.json?uids=...` batch feeds,
 * backed by [SkiResortLiveDataBatchParser].
 */
object SpanishLiveFeedParser {

    const val PROVIDER_NAME = "SkiResort.info (ES)"

    fun parseBatchJson(
        rawJson: String,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): Result<Map<Int, SpanishResortLiveSnapshot>> =
        SkiResortLiveDataBatchParser.parseBatchEntries(
            rawJson = rawJson,
            regionLabel = "Spanish",
            resolveResortName = { uid -> SpanishResortCatalog.findByUid(uid)?.name ?: "Spanish Resort #$uid" }
        ).map { entries ->
            entries.mapValues { (_, entry) ->
                SpanishResortLiveSnapshot(
                    skiresortUid = entry.skiresortUid,
                    resortName = entry.resortName,
                    operatingStatus = SpanishOperatingStatus.fromShared(entry.operatingState),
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
        key: SpanishResortKey,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): ResortLiveStatusSnapshot {
        val preset = SpanishResortCatalog.findByKey(key)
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
