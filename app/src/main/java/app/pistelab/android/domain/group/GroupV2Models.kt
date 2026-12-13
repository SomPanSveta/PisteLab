package app.pistelab.android.domain.group

/**
 * 1-tap glove-friendly quick status pings broadcast inside an E2EE ski group room.
 */
enum class GroupQuickStatus {
    NONE,
    WAITING_AT_BOTTOM,
    ON_LIFT,
    COFFEE_BREAK,
    WAIT_FOR_ME,
    HEADING_TO_MEETUP;

    companion object {
        fun fromWire(raw: String?): GroupQuickStatus {
            if (raw.isNullOrBlank()) return NONE
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: NONE
        }
    }
}

/**
 * Shared meet-up point pinned by any member in the 24-hour E2EE ski group room.
 */
data class GroupMeetupPin(
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val setByMemberId: String,
    val setByName: String,
    val updatedAtEpochMs: Long
)

/**
 * Opt-in daily ski telemetry shared inside the 24-hour E2EE room for the group leaderboard.
 * All quantities are strictly stored and transmitted in SI units (`m`, `m/s`).
 */
data class GroupDailyStats(
    val runsCount: Int,
    val verticalDropMeters: Double,
    val maxSpeedMps: Float,
    val skiDistanceMeters: Double
) {
    fun sanitized(): GroupDailyStats = GroupDailyStats(
        runsCount = runsCount.coerceAtLeast(0),
        verticalDropMeters = if (verticalDropMeters.isFinite()) verticalDropMeters.coerceAtLeast(0.0) else 0.0,
        maxSpeedMps = if (maxSpeedMps.isFinite()) maxSpeedMps.coerceAtLeast(0f) else 0f,
        skiDistanceMeters = if (skiDistanceMeters.isFinite()) skiDistanceMeters.coerceAtLeast(0.0) else 0.0
    )
}

/**
 * 8-point compass cardinal direction toward a meet-up pin.
 */
enum class CompassCardinal {
    N,
    NE,
    E,
    SE,
    S,
    SW,
    W,
    NW
}

/**
 * Pure-domain navigation vector from the current user's GPS position to the active meet-up pin.
 */
data class MeetupNavigationVector(
    val distanceMeters: Double,
    val bearingDegrees: Float,
    val cardinal: CompassCardinal
)

/**
 * Primary ranking metric for the opt-in daily group leaderboard.
 */
enum class GroupLeaderboardMetric {
    VERTICAL_DROP,
    RUNS,
    MAX_SPEED
}

/**
 * Ranked member entry on the opt-in daily group leaderboard (SI units).
 */
data class GroupLeaderboardEntry(
    val rank: Int,
    val memberId: String,
    val displayName: String,
    val isSelf: Boolean,
    val runsCount: Int,
    val verticalDropMeters: Double,
    val maxSpeedMps: Float,
    val skiDistanceMeters: Double,
    val updatedAtEpochMs: Long
)
