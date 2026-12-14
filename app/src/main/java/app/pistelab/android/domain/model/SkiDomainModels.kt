package app.pistelab.android.domain.model

enum class SkiMode(val dbValue: String) {
    ALPINE("ALPINE"),
    SNOWBOARD("SNOWBOARD"),
    TELEMARK("TELEMARK"),
    SKITOUR("SKITOUR"),
    CROSS_COUNTRY("CROSS_COUNTRY"),
    SNOWSHOE("SNOWSHOE");

    /** Lift-served resort downhill disciplines (alpine descent + aerialway/queue segmentation, Mode A vertical). */
    val isLiftServed: Boolean
        get() = this == ALPINE || this == SNOWBOARD || this == TELEMARK

    /** Disciplines with human-powered uphill travel (skinning, Nordic climbs, or snowshoe ascent). */
    val hasHumanPoweredAscent: Boolean
        get() = this == SKITOUR || this == CROSS_COUNTRY || this == SNOWSHOE

    /** Continuous flat/rolling endurance travel without lifts or mandatory 25 m vertical drops. */
    val isContinuousEndurance: Boolean
        get() = this == CROSS_COUNTRY || this == SNOWSHOE

    /** Uses Mode B Peak-to-Trough directional hysteresis instead of Mode A per-run net drop. */
    val usesDirectionalHysteresis: Boolean
        get() = !isLiftServed

    companion object {
        fun fromDbValue(raw: String): SkiMode =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: ALPINE
    }
}

enum class ActivityState(val dbValue: String) {
    SKIING("SKIING"),
    LIFT("LIFT"),
    SKINNING("SKINNING"),
    QUEUE("QUEUE"),
    IDLE("IDLE"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromDbValue(raw: String): ActivityState =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class SegmentType(val dbValue: String) {
    SKIING("SKIING"),
    LIFT("LIFT"),
    SKINNING("SKINNING"),
    QUEUE("QUEUE"),
    IDLE("IDLE");

    companion object {
        fun fromDbValue(raw: String): SegmentType =
            entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) } ?: IDLE
    }
}

enum class SnowCondition(val dbValue: String) {
    CORDUROY("CORDUROY"),
    ICE("ICE"),
    POWDER("POWDER"),
    CHOPPY("CHOPPY"),
    SLUSH("SLUSH");

    companion object {
        fun fromDbValue(raw: String?): SnowCondition? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.dbValue.equals(raw, ignoreCase = true) }
        }
    }
}

/**
 * Pure domain model for a recorded ski day. All physical quantities are strictly in SI units
 * (`meters`, `m/s`, `°C`, `degrees`, milliseconds).
 */
data class SkiSession(
    val id: String,
    val title: String,
    val resortName: String? = null,
    val mode: SkiMode = SkiMode.ALPINE,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long? = null,
    val isRecording: Boolean,
    val skiDistanceMeters: Double = 0.0,
    val liftDistanceMeters: Double = 0.0,
    val totalDescentMeters: Double = 0.0,
    val totalAscentMeters: Double = 0.0,
    val skiDurationMs: Long = 0L,
    val liftDurationMs: Long = 0L,
    val queueDurationMs: Long = 0L,
    val idleDurationMs: Long = 0L,
    val maxSpeedMps: Float = 0f,
    val avgSkiSpeedMps: Float = 0f,
    val maxAltitudeMeters: Double = 0.0,
    val minAltitudeMeters: Double = 0.0,
    val maxSlopeDeg: Float = 0f,
    val avgSlopeDeg: Float = 0f,
    val maxLateralG: Float? = null,
    val totalTurns: Int? = null,
    val runCount: Int = 0,
    val peakTempC: Float? = null,
    val valleyTempC: Float? = null,
    val windSpeedMps: Float? = null,
    val weatherCode: Int? = null,
    val snowCondition: SnowCondition? = null,
    val easyDistanceMeters: Double = 0.0,
    val intermediateDistanceMeters: Double = 0.0,
    val advancedDistanceMeters: Double = 0.0,
    val freerideDistanceMeters: Double = 0.0,
    val stravaActivityId: Long? = null,
    val gearId: String? = null,
    val trimStartTimeMs: Long? = null,
    val trimEndTimeMs: Long? = null,
    val suggestedTrimEndTimeMs: Long? = null
) {
    val isUploadedToStrava: Boolean
        get() = stravaActivityId != null &&
            (stravaActivityId > 0L || stravaActivityId == STRAVA_MANUAL_UPLOAD_ID)

    val hasDirectStravaActivityLink: Boolean
        get() = stravaActivityId != null && stravaActivityId > 0L

    val isManualStravaUpload: Boolean
        get() = stravaActivityId == STRAVA_MANUAL_UPLOAD_ID

    companion object {
        /** Sentinel stored in `stravaActivityId` when confirmed via free assisted Strava Web Upload. */
        const val STRAVA_MANUAL_UPLOAD_ID: Long = -1L
    }
}

/**
 * Pure domain 1 Hz telemetry sample. All values strictly use SI units (`meters`, `m/s`, `degrees`, `hPa`).
 */
data class TrackPoint(
    val id: Long = 0L,
    val sessionId: String,
    val timestampEpochMs: Long,
    val latitude: Double,
    val longitude: Double,
    val gpsAltitudeMeters: Double,
    val fusedAltitudeMeters: Double,
    val horizontalAccuracyMeters: Float,
    val speedMps: Float,
    val bearingDeg: Float,
    val pressureHpa: Float? = null,
    val verticalSpeedMps: Float,
    val slopeDeg: Float,
    val lateralG: Float? = null,
    val rawState: ActivityState = ActivityState.UNKNOWN,
    val segmentId: String? = null,
    val heartRateBpm: Int? = null,
    val speedAccuracyMps: Float? = null,
    val verticalAccuracyMeters: Float? = null,
    val hasDopplerSpeed: Boolean = false,
    val smoothedEastMeters: Double? = null,
    val smoothedNorthMeters: Double? = null,
    val elapsedRealtimeNanos: Long? = null
) {
    /**
     * Strictly monotonic time delta (`dt` in seconds) from [previous] when both live samples
     * carry hardware `elapsedRealtimeNanos` (immune to NTP / cellular wall-clock jumps), falling
     * back cleanly to `timestampEpochMs` for Room DB post-processing, GPX imports, and simulation.
     */
    fun deltaTimeSecondsFrom(previous: TrackPoint): Double {
        val currNanos = elapsedRealtimeNanos
        val prevNanos = previous.elapsedRealtimeNanos
        if (currNanos != null && prevNanos != null && currNanos > 0L && prevNanos > 0L) {
            return (currNanos - prevNanos) / 1_000_000_000.0
        }
        return (timestampEpochMs - previous.timestampEpochMs) / 1_000.0
    }
}

/**
 * Pure domain segmented interval (`SKIING`, `LIFT`, `QUEUE`, `IDLE`) with SI metrics, raw OSM
 * difficulty tag, and aggregated IMU turn statistics.
 */
data class SessionSegment(
    val id: String,
    val sessionId: String,
    val orderIndex: Int,
    val runNumber: Int? = null,
    val type: SegmentType,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long,
    val pausedDurationMs: Long = 0L,
    val distanceMeters: Double,
    val startAltitudeMeters: Double? = null,
    val endAltitudeMeters: Double? = null,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val maxSpeedMps: Float,
    val avgSpeedMps: Float,
    val maxSlopeDeg: Float,
    val avgSlopeDeg: Float,
    val osmFeatureId: String? = null,
    val featureName: String? = null,
    val pisteDifficulty: String? = null,
    val turnCount: Int? = null,
    val leftTurnCount: Int? = null,
    val rightTurnCount: Int? = null,
    val maxLateralG: Float? = null,
    val avgTurnDurationSec: Float? = null,
    val turnSymmetryPct: Float? = null
) {
    /** Net active duration excluding merged short micro-pauses (< 45 s). */
    val netDurationMs: Long
        get() = (endTimeEpochMs - startTimeEpochMs - pausedDurationMs).coerceAtLeast(0L)
}

data class OsmAreaCache(
    val areaKey: String,
    val fetchedAtEpochMs: Long,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val geoJsonPayload: String
)
