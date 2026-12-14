package app.pistelab.android.domain.health

import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.TrackPoint
import kotlin.math.ceil
import kotlin.math.max

/**
 * Pure-domain exercise classification for Health Connect workout exports.
 */
enum class HealthExerciseKind {
    ALPINE_SKIING,
    SNOWBOARDING,
    TELEMARK_SKIING,
    SKI_TOURING,
    CROSS_COUNTRY_SKIING,
    SNOWSHOEING
}

/**
 * Pure-domain heart-rate sample within a workout interval.
 */
data class HealthHeartRateSample(
    val timestampEpochMs: Long,
    val bpm: Int
)

/**
 * Immutable pure-domain intermediate workout payload mapped from a recorded [SkiSession]
 * and its [TrackPoint] telemetry. All physical distances and elevations are in SI meters.
 *
 * Uses deterministic idempotent `clientRecordId` keys (`pistelab-session-${sessionId}`) so
 * re-syncing the same ski day updates in place and never duplicates workouts in Health Connect.
 */
data class HealthWorkoutPayload(
    val sessionId: String,
    val clientRecordId: String,
    val distanceClientRecordId: String,
    val caloriesClientRecordId: String,
    val elevationClientRecordId: String,
    val heartRateClientRecordId: String,
    val exerciseKind: HealthExerciseKind,
    val title: String,
    val notes: String?,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val cleanSkiDistanceMeters: Double,
    val elevationGainedMeters: Double,
    val estimatedTotalCaloriesKcal: Double,
    val heartRateSamples: List<HealthHeartRateSample>
)

/**
 * Pure-Kotlin mapper converting [SkiSession] + [TrackPoint]s into an immutable
 * [HealthWorkoutPayload] with MET-based calorie estimation, physiological HR filtering,
 * and guaranteed valid time intervals (`endTimeEpochMs > startTimeEpochMs`).
 */
object HealthConnectRecordMapper {

    const val CLIENT_RECORD_ID_PREFIX: String = "pistelab-session-"
    const val DEFAULT_BODY_WEIGHT_KG: Double = 75.0
    const val MIN_VALID_HR_BPM: Int = 30
    const val MAX_VALID_HR_BPM: Int = 240
    const val MAX_HR_SAMPLES: Int = 1_800

    private const val ALPINE_ACTIVE_MET: Double = 6.8
    private const val SNOWBOARD_ACTIVE_MET: Double = 6.0
    private const val TELEMARK_ACTIVE_MET: Double = 7.2
    private const val SKITOUR_ACTIVE_MET: Double = 8.5
    private const val CROSS_COUNTRY_ACTIVE_MET: Double = 9.0
    private const val SNOWSHOE_ACTIVE_MET: Double = 7.5

    private const val ALPINE_FALLBACK_MET: Double = 5.0
    private const val SNOWBOARD_FALLBACK_MET: Double = 4.5
    private const val TELEMARK_FALLBACK_MET: Double = 5.4
    private const val SKITOUR_FALLBACK_MET: Double = 6.5
    private const val CROSS_COUNTRY_FALLBACK_MET: Double = 7.0
    private const val SNOWSHOE_FALLBACK_MET: Double = 5.8
    private const val PASSIVE_LIFT_REST_MET: Double = 1.8
    private const val MS_PER_HOUR: Double = 3_600_000.0
    private const val MIN_WORKOUT_DURATION_MS: Long = 1_000L
    private const val DEFAULT_FALLBACK_DURATION_MS: Long = 60_000L
    private const val MAX_PASSIVE_REST_MS: Long = 6L * 3_600_000L
    private const val MAX_FALLBACK_DURATION_MS: Long = 12L * 3_600_000L

    fun clientRecordIdFor(sessionId: String): String = "$CLIENT_RECORD_ID_PREFIX$sessionId"

    fun map(
        session: SkiSession,
        trackPoints: List<TrackPoint>,
        bodyWeightKg: Double = DEFAULT_BODY_WEIGHT_KG
    ): HealthWorkoutPayload {
        val safeWeightKg = bodyWeightKg.takeIf { it.isFinite() && it > 20.0 } ?: DEFAULT_BODY_WEIGHT_KG
        val startMs = resolveStartTimeMs(session, trackPoints)
        val endMs = resolveEndTimeMs(session, trackPoints, startMs)

        val exerciseKind = when (session.mode) {
            SkiMode.ALPINE -> HealthExerciseKind.ALPINE_SKIING
            SkiMode.SNOWBOARD -> HealthExerciseKind.SNOWBOARDING
            SkiMode.TELEMARK -> HealthExerciseKind.TELEMARK_SKIING
            SkiMode.SKITOUR -> HealthExerciseKind.SKI_TOURING
            SkiMode.CROSS_COUNTRY -> HealthExerciseKind.CROSS_COUNTRY_SKIING
            SkiMode.SNOWSHOE -> HealthExerciseKind.SNOWSHOEING
        }

        val cleanDistanceMeters = session.skiDistanceMeters
            .takeIf { it.isFinite() && it > 0.0 }
            ?: 0.0

        val elevationMeters = resolveElevationMeters(session)
        val estimatedCalories = estimateCaloriesKcal(
            mode = session.mode,
            activeSkiDurationMs = session.skiDurationMs,
            totalSessionDurationMs = endMs - startMs,
            bodyWeightKg = safeWeightKg
        )

        val hrSamples = filterAndDecimateHeartRateSamples(
            trackPoints = trackPoints,
            startTimeEpochMs = startMs,
            endTimeEpochMs = endMs
        )

        val baseClientId = clientRecordIdFor(session.id)
        val displayTitle = session.title.trim().ifBlank {
            session.resortName?.trim().orEmpty().ifBlank {
                when (exerciseKind) {
                    HealthExerciseKind.ALPINE_SKIING -> "Alpine Skiing"
                    HealthExerciseKind.SNOWBOARDING -> "Snowboarding"
                    HealthExerciseKind.TELEMARK_SKIING -> "Telemark Skiing"
                    HealthExerciseKind.SKI_TOURING -> "Ski Touring"
                    HealthExerciseKind.CROSS_COUNTRY_SKIING -> "Cross-Country Skiing"
                    HealthExerciseKind.SNOWSHOEING -> "Snowshoeing"
                }
            }
        }
        val notes = buildNotes(session, exerciseKind)

        return HealthWorkoutPayload(
            sessionId = session.id,
            clientRecordId = baseClientId,
            distanceClientRecordId = "$baseClientId:distance",
            caloriesClientRecordId = "$baseClientId:calories",
            elevationClientRecordId = "$baseClientId:elevation",
            heartRateClientRecordId = "$baseClientId:hr",
            exerciseKind = exerciseKind,
            title = displayTitle,
            notes = notes,
            startTimeEpochMs = startMs,
            endTimeEpochMs = endMs,
            cleanSkiDistanceMeters = cleanDistanceMeters,
            elevationGainedMeters = elevationMeters,
            estimatedTotalCaloriesKcal = estimatedCalories,
            heartRateSamples = hrSamples
        )
    }

    /**
     * MET-based energy expenditure estimate (`kcal = MET * weightKg * hours`).
     * Splits segmented active skiing/skinning duration from light lift/rest time when available.
     */
    fun estimateCaloriesKcal(
        mode: SkiMode,
        activeSkiDurationMs: Long,
        totalSessionDurationMs: Long,
        bodyWeightKg: Double = DEFAULT_BODY_WEIGHT_KG
    ): Double {
        val safeWeight = bodyWeightKg.takeIf { it.isFinite() && it > 20.0 } ?: DEFAULT_BODY_WEIGHT_KG
        val safeTotalMs = totalSessionDurationMs.coerceAtLeast(MIN_WORKOUT_DURATION_MS)
        val safeActiveMs = activeSkiDurationMs.coerceIn(0L, safeTotalMs)

        val kcal = if (safeActiveMs > 0L) {
            val activeMet = when (mode) {
                SkiMode.ALPINE -> ALPINE_ACTIVE_MET
                SkiMode.SNOWBOARD -> SNOWBOARD_ACTIVE_MET
                SkiMode.TELEMARK -> TELEMARK_ACTIVE_MET
                SkiMode.SKITOUR -> SKITOUR_ACTIVE_MET
                SkiMode.CROSS_COUNTRY -> CROSS_COUNTRY_ACTIVE_MET
                SkiMode.SNOWSHOE -> SNOWSHOE_ACTIVE_MET
            }
            val restMs = (safeTotalMs - safeActiveMs).coerceIn(0L, MAX_PASSIVE_REST_MS)
            val activeHours = safeActiveMs / MS_PER_HOUR
            val restHours = restMs / MS_PER_HOUR
            (activeMet * safeWeight * activeHours) + (PASSIVE_LIFT_REST_MET * safeWeight * restHours)
        } else {
            val fallbackMet = when (mode) {
                SkiMode.ALPINE -> ALPINE_FALLBACK_MET
                SkiMode.SNOWBOARD -> SNOWBOARD_FALLBACK_MET
                SkiMode.TELEMARK -> TELEMARK_FALLBACK_MET
                SkiMode.SKITOUR -> SKITOUR_FALLBACK_MET
                SkiMode.CROSS_COUNTRY -> CROSS_COUNTRY_FALLBACK_MET
                SkiMode.SNOWSHOE -> SNOWSHOE_FALLBACK_MET
            }
            val boundedHours = safeTotalMs.coerceAtMost(MAX_FALLBACK_DURATION_MS) / MS_PER_HOUR
            fallbackMet * safeWeight * boundedHours
        }

        return kcal.takeIf { it.isFinite() && it >= 1.0 } ?: 1.0
    }

    internal fun filterAndDecimateHeartRateSamples(
        trackPoints: List<TrackPoint>,
        startTimeEpochMs: Long,
        endTimeEpochMs: Long,
        maxSamples: Int = MAX_HR_SAMPLES
    ): List<HealthHeartRateSample> {
        if (trackPoints.isEmpty() || maxSamples <= 0) return emptyList()

        val sortedValid = trackPoints
            .asSequence()
            .filter { pt ->
                val hr = pt.heartRateBpm
                hr != null &&
                    hr in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM &&
                    pt.timestampEpochMs in startTimeEpochMs..endTimeEpochMs
            }
            .sortedBy { it.timestampEpochMs }
            .toList()

        if (sortedValid.isEmpty()) return emptyList()

        // Deduplicate identical timestamps (keep latest sample at that millisecond)
        val deduped = ArrayList<HealthHeartRateSample>(sortedValid.size)
        for (pt in sortedValid) {
            val sample = HealthHeartRateSample(
                timestampEpochMs = pt.timestampEpochMs,
                bpm = pt.heartRateBpm!!
            )
            if (deduped.isNotEmpty() && deduped.last().timestampEpochMs == sample.timestampEpochMs) {
                deduped[deduped.lastIndex] = sample
            } else {
                deduped.add(sample)
            }
        }

        if (deduped.size <= maxSamples) return deduped

        // Uniform stride decimation preserving first & last samples
        val step = ceil(deduped.size.toDouble() / maxSamples.toDouble()).toInt().coerceAtLeast(1)
        val decimated = ArrayList<HealthHeartRateSample>(maxSamples)
        var idx = 0
        while (idx < deduped.size && decimated.size < maxSamples - 1) {
            decimated.add(deduped[idx])
            idx += step
        }
        val last = deduped.last()
        if (decimated.isEmpty() || decimated.last().timestampEpochMs != last.timestampEpochMs) {
            decimated.add(last)
        }
        return decimated
    }

    private fun resolveStartTimeMs(session: SkiSession, trackPoints: List<TrackPoint>): Long {
        val trimmed = session.trimStartTimeMs
        if (trimmed != null && trimmed > 0L) return trimmed
        if (session.startTimeEpochMs > 0L) return session.startTimeEpochMs
        return trackPoints.minOfOrNull { it.timestampEpochMs }?.coerceAtLeast(1L) ?: 1L
    }

    private fun resolveEndTimeMs(
        session: SkiSession,
        trackPoints: List<TrackPoint>,
        startMs: Long
    ): Long {
        val candidateEnd = session.trimEndTimeMs
            ?: session.endTimeEpochMs
            ?: trackPoints.maxOfOrNull { it.timestampEpochMs }
            ?: (startMs + max(session.skiDurationMs, DEFAULT_FALLBACK_DURATION_MS))
        return if (candidateEnd > startMs) candidateEnd else startMs + MIN_WORKOUT_DURATION_MS
    }

    private fun resolveElevationMeters(session: SkiSession): Double {
        val ascent = session.totalAscentMeters.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val descent = session.totalDescentMeters.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        return if (session.mode.hasHumanPoweredAscent) {
            if (ascent > 0.0) ascent else descent
        } else {
            if (descent > 0.0) descent else ascent
        }
    }

    private fun buildNotes(session: SkiSession, exerciseKind: HealthExerciseKind): String {
        val parts = mutableListOf<String>()
        val modeTag = when (exerciseKind) {
            HealthExerciseKind.ALPINE_SKIING -> "Alpine Skiing"
            HealthExerciseKind.SNOWBOARDING -> "Snowboarding"
            HealthExerciseKind.TELEMARK_SKIING -> "Telemark Skiing"
            HealthExerciseKind.SKI_TOURING -> "Ski Touring"
            HealthExerciseKind.CROSS_COUNTRY_SKIING -> "Cross-Country Skiing"
            HealthExerciseKind.SNOWSHOEING -> "Snowshoeing"
        }
        parts.add("PisteLab ($modeTag)")
        session.resortName?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        if (session.runCount > 0) {
            parts.add("${session.runCount} runs")
        }
        return parts.joinToString(" • ")
    }
}
