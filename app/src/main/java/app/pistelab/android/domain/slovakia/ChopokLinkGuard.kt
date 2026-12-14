package app.pistelab.android.domain.slovakia

import app.pistelab.android.domain.engine.OsmFeatureKind
import app.pistelab.android.domain.status.LiveFacilityStatus
import app.pistelab.android.domain.status.OperationalStatus
import app.pistelab.android.domain.status.ResortLiveStatusSnapshot
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

enum class ChopokSide {
    NORTH,
    SOUTH,
    RIDGE_SUMMIT,
    OUTSIDE_JASNA
}

enum class ChopokLinkState {
    OPEN,
    WIND_HOLD,
    CLOSED,
    UNKNOWN
}

enum class ChopokGuardSeverity {
    WARNING,
    CRITICAL
}

enum class ChopokGuardReason {
    LINK_CLOSED_OPPOSITE_SIDE,
    LINK_WIND_HOLD_OPPOSITE_SIDE,
    HIGH_WIND_OPPOSITE_SIDE,
    LAST_LIFT_APPROACHING_OPPOSITE_SIDE
}

data class ChopokLinkAlert(
    val severity: ChopokGuardSeverity,
    val reason: ChopokGuardReason,
    val homeSide: ChopokSide,
    val currentSide: ChopokSide,
    val linkState: ChopokLinkState,
    val chopokWindMps: Float?,
    val minutesToLastLift: Int?,
    val alertKey: String
)

/**
 * Pure-Kotlin safety guard for Jasná Nízke Tatry (Chopok North <-> South ridge crossing).
 *
 * Detects when a skier is on the opposite side of the Chopok ridge from their parked/home side
 * and evaluates return-link operational status (A2/A5 from South, A1 Funitel from North),
 * Chopok summit wind speed (SI `m/s`), and countdown to last lift closing.
 */
object ChopokLinkGuard {

    private const val JASNA_MIN_LAT = 48.910
    private const val JASNA_MAX_LAT = 48.985
    private const val JASNA_MIN_LON = 19.540
    private const val JASNA_MAX_LON = 19.645

    // Piecewise linear Chopok main ridge: (19.55, 48.938) -> (19.592, 48.9436) -> (19.63, 48.948)
    private const val RIDGE_WEST_LON = 19.55
    private const val RIDGE_WEST_LAT = 48.938
    private const val RIDGE_MID_LON = 19.592
    private const val RIDGE_MID_LAT = 48.9436
    private const val RIDGE_EAST_LON = 19.63
    private const val RIDGE_EAST_LAT = 48.948

    /** ±0.0016° latitude (~180 m) buffer around the ridge crest treated as RIDGE_SUMMIT. */
    private const val RIDGE_SUMMIT_BUFFER_DEG = 0.0016

    const val DEFAULT_CLOSING_MINUTES_OF_DAY: Int = 15 * 60 + 30
    const val LAST_LIFT_WARNING_WINDOW_MINUTES: Int = 45
    const val WARNING_WIND_MPS: Float = 18.0f
    const val CRITICAL_WIND_MPS: Float = 22.0f

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun classifySide(lat: Double, lon: Double): ChopokSide {
        if (!lat.isFinite() || !lon.isFinite()) return ChopokSide.OUTSIDE_JASNA
        if (lat !in JASNA_MIN_LAT..JASNA_MAX_LAT || lon !in JASNA_MIN_LON..JASNA_MAX_LON) {
            return ChopokSide.OUTSIDE_JASNA
        }

        val ridgeLat = ridgeLatitudeAt(lon)
        if (abs(lat - ridgeLat) <= RIDGE_SUMMIT_BUFFER_DEG) {
            return ChopokSide.RIDGE_SUMMIT
        }
        return if (lat > ridgeLat) ChopokSide.NORTH else ChopokSide.SOUTH
    }

    fun resolveReturnLinkState(
        currentSide: ChopokSide,
        snapshot: ResortLiveStatusSnapshot?
    ): ChopokLinkState {
        if (snapshot == null || snapshot.facilities.isEmpty()) return ChopokLinkState.UNKNOWN

        val lifts = snapshot.facilities.filter { it.kind == OsmFeatureKind.AERIALWAY }
        if (lifts.isEmpty()) return ChopokLinkState.UNKNOWN

        return when (currentSide) {
            ChopokSide.SOUTH -> {
                val a2 = lifts.firstOrNull { isA2KosodrevinaChopok(it) }
                val a5 = lifts.firstOrNull { isA5KrupovaKosodrevina(it) }
                val a2State = a2?.status?.toLinkState()
                if (a2State != null && a2State != ChopokLinkState.UNKNOWN) {
                    a2State
                } else {
                    a5?.status?.toLinkState() ?: ChopokLinkState.UNKNOWN
                }
            }
            ChopokSide.NORTH -> {
                val a1 = lifts.firstOrNull { isA1Funitel(it) }
                a1?.status?.toLinkState() ?: ChopokLinkState.UNKNOWN
            }
            ChopokSide.RIDGE_SUMMIT, ChopokSide.OUTSIDE_JASNA -> ChopokLinkState.UNKNOWN
        }
    }

    fun evaluate(
        homeSide: ChopokSide,
        currentLat: Double,
        currentLon: Double,
        snapshot: ResortLiveStatusSnapshot?,
        chopokWindMps: Float?,
        localMinutesOfDay: Int?,
        closingMinutesOfDay: Int = DEFAULT_CLOSING_MINUTES_OF_DAY
    ): ChopokLinkAlert? {
        if (homeSide != ChopokSide.NORTH && homeSide != ChopokSide.SOUTH) return null

        val currentSide = classifySide(currentLat, currentLon)
        if (currentSide != ChopokSide.NORTH && currentSide != ChopokSide.SOUTH) return null
        if (currentSide == homeSide) return null

        val linkState = resolveReturnLinkState(currentSide, snapshot)
        val validWindMps = chopokWindMps?.takeIf { it.isFinite() && it >= 0f }
        val minutesRemaining = localMinutesOfDay?.let { closingMinutesOfDay - it }
        val minutesToLastLift = minutesRemaining?.takeIf { it >= 0 }
        val isLastLiftApproaching =
            minutesRemaining != null && minutesRemaining in 0..LAST_LIFT_WARNING_WINDOW_MINUTES

        val (severity, reason) = when {
            linkState == ChopokLinkState.WIND_HOLD ->
                ChopokGuardSeverity.CRITICAL to ChopokGuardReason.LINK_WIND_HOLD_OPPOSITE_SIDE
            linkState == ChopokLinkState.CLOSED ->
                ChopokGuardSeverity.CRITICAL to ChopokGuardReason.LINK_CLOSED_OPPOSITE_SIDE
            validWindMps != null && validWindMps >= CRITICAL_WIND_MPS ->
                ChopokGuardSeverity.CRITICAL to ChopokGuardReason.HIGH_WIND_OPPOSITE_SIDE
            isLastLiftApproaching ->
                ChopokGuardSeverity.WARNING to ChopokGuardReason.LAST_LIFT_APPROACHING_OPPOSITE_SIDE
            validWindMps != null && validWindMps >= WARNING_WIND_MPS ->
                ChopokGuardSeverity.WARNING to ChopokGuardReason.HIGH_WIND_OPPOSITE_SIDE
            else -> return null
        }

        val alertKey = "${reason.name}_${homeSide.name}_${currentSide.name}_${severity.name}"
        return ChopokLinkAlert(
            severity = severity,
            reason = reason,
            homeSide = homeSide,
            currentSide = currentSide,
            linkState = linkState,
            chopokWindMps = validWindMps,
            minutesToLastLift = minutesToLastLift,
            alertKey = alertKey
        )
    }

    private fun ridgeLatitudeAt(lon: Double): Double {
        return if (lon <= RIDGE_MID_LON) {
            val fraction = (lon - RIDGE_WEST_LON) / (RIDGE_MID_LON - RIDGE_WEST_LON)
            RIDGE_WEST_LAT + fraction * (RIDGE_MID_LAT - RIDGE_WEST_LAT)
        } else {
            val fraction = (lon - RIDGE_MID_LON) / (RIDGE_EAST_LON - RIDGE_MID_LON)
            RIDGE_MID_LAT + fraction * (RIDGE_EAST_LAT - RIDGE_MID_LAT)
        }
    }

    private fun isA2KosodrevinaChopok(facility: LiveFacilityStatus): Boolean {
        val ref = normalizeRef(facility.ref)
        if (ref == "A2") return true
        if (ref == "A5") return false
        val name = normalizeText(facility.name)
        return "kosodrevina" in name && "krupova" !in name
    }

    private fun isA5KrupovaKosodrevina(facility: LiveFacilityStatus): Boolean {
        val ref = normalizeRef(facility.ref)
        if (ref == "A5") return true
        val name = normalizeText(facility.name)
        return "krupova" in name
    }

    private fun isA1Funitel(facility: LiveFacilityStatus): Boolean {
        val ref = normalizeRef(facility.ref)
        if (ref == "A1") return true
        val name = normalizeText(facility.name)
        return "funitel" in name || "priehyba" in name
    }

    private fun normalizeRef(raw: String?): String =
        raw?.trim()?.uppercase(Locale.ROOT).orEmpty()

    private fun normalizeText(raw: String): String {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
    }

    private fun OperationalStatus.toLinkState(): ChopokLinkState = when (this) {
        OperationalStatus.OPEN -> ChopokLinkState.OPEN
        OperationalStatus.WIND_HOLD -> ChopokLinkState.WIND_HOLD
        OperationalStatus.CLOSED -> ChopokLinkState.CLOSED
        OperationalStatus.SCHEDULED, OperationalStatus.UNKNOWN -> ChopokLinkState.UNKNOWN
    }
}
