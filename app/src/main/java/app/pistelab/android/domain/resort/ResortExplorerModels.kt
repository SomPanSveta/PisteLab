package app.pistelab.android.domain.resort

import app.pistelab.android.domain.engine.GeoCoordinate
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.season.SkiSeasonKey

enum class ResortExplorerTab {
    PISTES,
    LIFTS
}

enum class ResortCompletionFilter {
    ALL,
    UNSKIED,
    COMPLETED
}

/**
 * Pure-domain bundle of a recorded ski session with its segments and GPS track points
 * used by [ResortExplorerCalculator] for hybrid segment + spatial piste/lift completion.
 */
data class ResortSessionInput(
    val session: SkiSession,
    val segments: List<SessionSegment>,
    val trackPoints: List<TrackPoint>
)

/**
 * Logical ski piste aggregated from one or more fragmented OSM `way` features sharing the
 * same normalized `(ref, name)` / display identity (unnamed ways keep unique `osmFeatureId`).
 */
data class LogicalOsmPiste(
    val key: String,
    val displayName: String?,
    val ref: String?,
    val rawDifficulty: String,
    val totalLengthMeters: Double,
    val osmFeatureIds: Set<String>,
    val polylines: List<List<GeoCoordinate>>
)

/**
 * Logical aerialway/lift aggregated from one or more fragmented OSM `way` features.
 */
data class LogicalOsmLift(
    val key: String,
    val displayName: String?,
    val ref: String?,
    val aerialwayType: String?,
    val totalLengthMeters: Double,
    val osmFeatureIds: Set<String>,
    val polylines: List<List<GeoCoordinate>>
)

/**
 * Per-difficulty completion breakdown in canonical raw OSM difficulty tags and SI meters.
 */
data class DifficultyCompletionBucket(
    val rawDifficulty: String,
    val completedCount: Int,
    val totalCount: Int,
    val completedDistanceMeters: Double,
    val totalDistanceMeters: Double
) {
    val completionPct: Float
        get() = if (totalCount > 0) (completedCount * 100f) / totalCount.toFloat() else 0f
}

/**
 * Evaluated completion status of a logical ski piste in SI units (`meters`, `m/s`, epoch ms).
 */
data class ResortPisteStatusItem(
    val key: String,
    val displayName: String?,
    val ref: String?,
    val rawDifficulty: String,
    val lengthMeters: Double,
    val osmFeatureIds: Set<String>,
    val polylines: List<List<GeoCoordinate>>,
    val isCompleted: Boolean,
    val runCount: Int,
    val bestMaxSpeedMps: Float,
    val lastSkiedEpochMs: Long?
) {
    val centerCoordinate: GeoCoordinate?
        get() {
            val firstLine = polylines.firstOrNull { it.isNotEmpty() } ?: return null
            return firstLine[firstLine.size / 2]
        }
}

/**
 * Evaluated completion status of a logical ski lift / aerialway in SI units.
 */
data class ResortLiftStatusItem(
    val key: String,
    val displayName: String?,
    val ref: String?,
    val aerialwayType: String?,
    val lengthMeters: Double,
    val osmFeatureIds: Set<String>,
    val polylines: List<List<GeoCoordinate>>,
    val isCompleted: Boolean,
    val rideCount: Int,
    val lastRiddenEpochMs: Long?
) {
    val centerCoordinate: GeoCoordinate?
        get() {
            val firstLine = polylines.firstOrNull { it.isNotEmpty() } ?: return null
            return firstLine[firstLine.size / 2]
        }
}

/**
 * Full pure-domain Resort Explorer completion report in SI units (`meters`, `m/s`).
 */
data class ResortCompletionSummary(
    val resortName: String,
    val selectedSeason: SkiSeasonKey?,
    val availableSeasons: List<SkiSeasonKey>,
    val completedPistesCount: Int,
    val totalPistesCount: Int,
    val pisteCompletionPct: Float,
    val completedLiftsCount: Int,
    val totalLiftsCount: Int,
    val liftCompletionPct: Float,
    val completedPisteDistanceMeters: Double,
    val totalPisteDistanceMeters: Double,
    val difficultyBreakdown: List<DifficultyCompletionBucket>,
    val pistes: List<ResortPisteStatusItem>,
    val lifts: List<ResortLiftStatusItem>,
    val completedPisteFeatureIds: Set<String>,
    val unskiedPisteFeatureIds: Set<String>
) {
    val hasOsmData: Boolean
        get() = totalPistesCount > 0 || totalLiftsCount > 0
}

/**
 * Lightweight cached-only completion summary suitable for resort passport badges
 * (e.g. `"19/32 · 59%"`) without triggering any network traffic.
 */
data class ResortQuickCompletionBadge(
    val resortName: String,
    val completedPistesCount: Int,
    val totalPistesCount: Int,
    val pisteCompletionPct: Float,
    val completedLiftsCount: Int,
    val totalLiftsCount: Int
)
