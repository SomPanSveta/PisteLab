package app.pistelab.android.domain.export

import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.DisplayFontScale
import app.pistelab.android.domain.model.MeasurementSystem
import app.pistelab.android.domain.model.PisteColorScheme
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiGear
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SlopeUnit
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.ThemeMode
import app.pistelab.android.domain.model.TrackPoint
import app.pistelab.android.domain.model.UserPreferences
import kotlinx.serialization.Serializable

/**
 * Pure-Kotlin versioned JSON schema for streaming `.zip` full-season backup and restore.
 *
 * Archive structure:
 * - `manifest.json`: [SeasonBackupManifest] (preferences, gear locker, session ID index)
 * - `sessions/<sessionId>.json`: [SessionBackupPayload] (1 session + segments + track points)
 */
@Serializable
data class SeasonBackupManifest(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersionName: String = "",
    val exportedAtEpochMs: Long,
    val sessionIds: List<String>,
    val gearItems: List<SkiGear> = emptyList(),
    val preferences: UserPreferencesBackupDto? = null
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
        const val MANIFEST_ENTRY_NAME: String = "manifest.json"
        const val SESSIONS_DIR_PREFIX: String = "sessions/"
    }
}

@Serializable
data class UserPreferencesBackupDto(
    val measurementSystem: String = MeasurementSystem.SYSTEM_DEFAULT.name,
    val slopeUnit: String = SlopeUnit.DEGREES.name,
    val pisteColorScheme: String = PisteColorScheme.AUTO_BY_GPS.name,
    val displayFontScale: String = DisplayFontScale.MEDIUM.name,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val ttsEnabled: Boolean = true,
    val ttsFallbackToEnglish: Boolean = false,
    val stravaAlwaysEnglish: Boolean = false,
    val stravaWebSkipGuide: Boolean = false,
    val volumeKeysPauseResume: Boolean = false,
    val enduranceModeEnabled: Boolean = false,
    val liveCarDriveProtectionEnabled: Boolean = true,
    val pairedHrDeviceAddress: String? = null,
    val pairedHrDeviceName: String? = null,
    val healthConnectAutoSync: Boolean = false,
    val defaultSkiMode: String = SkiMode.ALPINE.dbValue
)

@Serializable
data class SessionBackupPayload(
    val session: SkiSessionBackupDto,
    val segments: List<SessionSegmentBackupDto>,
    val trackPoints: List<TrackPointBackupDto>
)

@Serializable
data class SkiSessionBackupDto(
    val id: String,
    val title: String,
    val resortName: String? = null,
    val mode: String = SkiMode.ALPINE.dbValue,
    val startTimeEpochMs: Long,
    val endTimeEpochMs: Long? = null,
    val isRecording: Boolean = false,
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
    val snowConditionTag: String? = null,
    val easyDistanceMeters: Double = 0.0,
    val intermediateDistanceMeters: Double = 0.0,
    val advancedDistanceMeters: Double = 0.0,
    val freerideDistanceMeters: Double = 0.0,
    val stravaActivityId: Long? = null,
    val gearId: String? = null,
    val trimStartTimeMs: Long? = null,
    val trimEndTimeMs: Long? = null,
    val suggestedTrimEndTimeMs: Long? = null
)

@Serializable
data class SessionSegmentBackupDto(
    val id: String,
    val sessionId: String,
    val orderIndex: Int,
    val runNumber: Int? = null,
    val type: String,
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
)

@Serializable
data class TrackPointBackupDto(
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
    val rawState: String = ActivityState.UNKNOWN.dbValue,
    val segmentId: String? = null,
    val heartRateBpm: Int? = null
)

data class SeasonRestoreSummary(
    val importedSessions: Int,
    val skippedSessions: Int,
    val importedGearCount: Int,
    val restoredPreferences: Boolean
)

object SeasonBackupMapper {

    fun toDto(prefs: UserPreferences): UserPreferencesBackupDto = UserPreferencesBackupDto(
        measurementSystem = prefs.measurementSystem.name,
        slopeUnit = prefs.slopeUnit.name,
        pisteColorScheme = prefs.pisteColorScheme.name,
        displayFontScale = prefs.displayFontScale.name,
        themeMode = prefs.themeMode.name,
        ttsEnabled = prefs.ttsEnabled,
        ttsFallbackToEnglish = prefs.ttsFallbackToEnglish,
        stravaAlwaysEnglish = prefs.stravaAlwaysEnglish,
        stravaWebSkipGuide = prefs.stravaWebSkipGuide,
        volumeKeysPauseResume = prefs.volumeKeysPauseResume,
        enduranceModeEnabled = prefs.enduranceModeEnabled,
        liveCarDriveProtectionEnabled = prefs.liveCarDriveProtectionEnabled,
        pairedHrDeviceAddress = prefs.pairedHrDeviceAddress,
        pairedHrDeviceName = prefs.pairedHrDeviceName,
        healthConnectAutoSync = prefs.healthConnectAutoSync,
        defaultSkiMode = prefs.defaultSkiMode.dbValue
    )

    fun toDomain(dto: UserPreferencesBackupDto): UserPreferences = UserPreferences(
        measurementSystem = parseEnum(dto.measurementSystem, MeasurementSystem.SYSTEM_DEFAULT),
        slopeUnit = parseEnum(dto.slopeUnit, SlopeUnit.DEGREES),
        pisteColorScheme = parseEnum(dto.pisteColorScheme, PisteColorScheme.AUTO_BY_GPS),
        displayFontScale = parseEnum(dto.displayFontScale, DisplayFontScale.MEDIUM),
        themeMode = parseEnum(dto.themeMode, ThemeMode.SYSTEM),
        ttsEnabled = dto.ttsEnabled,
        ttsFallbackToEnglish = dto.ttsFallbackToEnglish,
        stravaAlwaysEnglish = dto.stravaAlwaysEnglish,
        stravaWebSkipGuide = dto.stravaWebSkipGuide,
        volumeKeysPauseResume = dto.volumeKeysPauseResume,
        enduranceModeEnabled = dto.enduranceModeEnabled,
        liveCarDriveProtectionEnabled = dto.liveCarDriveProtectionEnabled,
        pairedHrDeviceAddress = dto.pairedHrDeviceAddress,
        pairedHrDeviceName = dto.pairedHrDeviceName,
        healthConnectAutoSync = dto.healthConnectAutoSync,
        defaultSkiMode = SkiMode.fromDbValue(dto.defaultSkiMode)
    )

    fun toDto(session: SkiSession): SkiSessionBackupDto = SkiSessionBackupDto(
        id = session.id,
        title = session.title,
        resortName = session.resortName,
        mode = session.mode.dbValue,
        startTimeEpochMs = session.startTimeEpochMs,
        endTimeEpochMs = session.endTimeEpochMs,
        isRecording = false,
        skiDistanceMeters = session.skiDistanceMeters,
        liftDistanceMeters = session.liftDistanceMeters,
        totalDescentMeters = session.totalDescentMeters,
        totalAscentMeters = session.totalAscentMeters,
        skiDurationMs = session.skiDurationMs,
        liftDurationMs = session.liftDurationMs,
        queueDurationMs = session.queueDurationMs,
        idleDurationMs = session.idleDurationMs,
        maxSpeedMps = session.maxSpeedMps,
        avgSkiSpeedMps = session.avgSkiSpeedMps,
        maxAltitudeMeters = session.maxAltitudeMeters,
        minAltitudeMeters = session.minAltitudeMeters,
        maxSlopeDeg = session.maxSlopeDeg,
        avgSlopeDeg = session.avgSlopeDeg,
        maxLateralG = session.maxLateralG,
        totalTurns = session.totalTurns,
        runCount = session.runCount,
        peakTempC = session.peakTempC,
        valleyTempC = session.valleyTempC,
        windSpeedMps = session.windSpeedMps,
        weatherCode = session.weatherCode,
        snowConditionTag = session.snowCondition?.dbValue,
        easyDistanceMeters = session.easyDistanceMeters,
        intermediateDistanceMeters = session.intermediateDistanceMeters,
        advancedDistanceMeters = session.advancedDistanceMeters,
        freerideDistanceMeters = session.freerideDistanceMeters,
        stravaActivityId = session.stravaActivityId,
        gearId = session.gearId,
        trimStartTimeMs = session.trimStartTimeMs,
        trimEndTimeMs = session.trimEndTimeMs,
        suggestedTrimEndTimeMs = session.suggestedTrimEndTimeMs
    )

    fun toDomain(dto: SkiSessionBackupDto): SkiSession = SkiSession(
        id = dto.id,
        title = dto.title,
        resortName = dto.resortName,
        mode = SkiMode.fromDbValue(dto.mode),
        startTimeEpochMs = dto.startTimeEpochMs,
        endTimeEpochMs = dto.endTimeEpochMs,
        isRecording = false,
        skiDistanceMeters = dto.skiDistanceMeters,
        liftDistanceMeters = dto.liftDistanceMeters,
        totalDescentMeters = dto.totalDescentMeters,
        totalAscentMeters = dto.totalAscentMeters,
        skiDurationMs = dto.skiDurationMs,
        liftDurationMs = dto.liftDurationMs,
        queueDurationMs = dto.queueDurationMs,
        idleDurationMs = dto.idleDurationMs,
        maxSpeedMps = dto.maxSpeedMps,
        avgSkiSpeedMps = dto.avgSkiSpeedMps,
        maxAltitudeMeters = dto.maxAltitudeMeters,
        minAltitudeMeters = dto.minAltitudeMeters,
        maxSlopeDeg = dto.maxSlopeDeg,
        avgSlopeDeg = dto.avgSlopeDeg,
        maxLateralG = dto.maxLateralG,
        totalTurns = dto.totalTurns,
        runCount = dto.runCount,
        peakTempC = dto.peakTempC,
        valleyTempC = dto.valleyTempC,
        windSpeedMps = dto.windSpeedMps,
        weatherCode = dto.weatherCode,
        snowCondition = SnowCondition.fromDbValue(dto.snowConditionTag),
        easyDistanceMeters = dto.easyDistanceMeters,
        intermediateDistanceMeters = dto.intermediateDistanceMeters,
        advancedDistanceMeters = dto.advancedDistanceMeters,
        freerideDistanceMeters = dto.freerideDistanceMeters,
        stravaActivityId = dto.stravaActivityId,
        gearId = dto.gearId,
        trimStartTimeMs = dto.trimStartTimeMs,
        trimEndTimeMs = dto.trimEndTimeMs,
        suggestedTrimEndTimeMs = dto.suggestedTrimEndTimeMs
    )

    fun toDto(segment: SessionSegment): SessionSegmentBackupDto = SessionSegmentBackupDto(
        id = segment.id,
        sessionId = segment.sessionId,
        orderIndex = segment.orderIndex,
        runNumber = segment.runNumber,
        type = segment.type.dbValue,
        startTimeEpochMs = segment.startTimeEpochMs,
        endTimeEpochMs = segment.endTimeEpochMs,
        pausedDurationMs = segment.pausedDurationMs,
        distanceMeters = segment.distanceMeters,
        startAltitudeMeters = segment.startAltitudeMeters,
        endAltitudeMeters = segment.endAltitudeMeters,
        elevationGainMeters = segment.elevationGainMeters,
        elevationLossMeters = segment.elevationLossMeters,
        maxSpeedMps = segment.maxSpeedMps,
        avgSpeedMps = segment.avgSpeedMps,
        maxSlopeDeg = segment.maxSlopeDeg,
        avgSlopeDeg = segment.avgSlopeDeg,
        osmFeatureId = segment.osmFeatureId,
        featureName = segment.featureName,
        pisteDifficulty = segment.pisteDifficulty,
        turnCount = segment.turnCount,
        leftTurnCount = segment.leftTurnCount,
        rightTurnCount = segment.rightTurnCount,
        maxLateralG = segment.maxLateralG,
        avgTurnDurationSec = segment.avgTurnDurationSec,
        turnSymmetryPct = segment.turnSymmetryPct
    )

    fun toDomain(dto: SessionSegmentBackupDto): SessionSegment = SessionSegment(
        id = dto.id,
        sessionId = dto.sessionId,
        orderIndex = dto.orderIndex,
        runNumber = dto.runNumber,
        type = SegmentType.fromDbValue(dto.type),
        startTimeEpochMs = dto.startTimeEpochMs,
        endTimeEpochMs = dto.endTimeEpochMs,
        pausedDurationMs = dto.pausedDurationMs,
        distanceMeters = dto.distanceMeters,
        startAltitudeMeters = dto.startAltitudeMeters,
        endAltitudeMeters = dto.endAltitudeMeters,
        elevationGainMeters = dto.elevationGainMeters,
        elevationLossMeters = dto.elevationLossMeters,
        maxSpeedMps = dto.maxSpeedMps,
        avgSpeedMps = dto.avgSpeedMps,
        maxSlopeDeg = dto.maxSlopeDeg,
        avgSlopeDeg = dto.avgSlopeDeg,
        osmFeatureId = dto.osmFeatureId,
        featureName = dto.featureName,
        pisteDifficulty = dto.pisteDifficulty,
        turnCount = dto.turnCount,
        leftTurnCount = dto.leftTurnCount,
        rightTurnCount = dto.rightTurnCount,
        maxLateralG = dto.maxLateralG,
        avgTurnDurationSec = dto.avgTurnDurationSec,
        turnSymmetryPct = dto.turnSymmetryPct
    )

    fun toDto(point: TrackPoint): TrackPointBackupDto = TrackPointBackupDto(
        timestampEpochMs = point.timestampEpochMs,
        latitude = point.latitude,
        longitude = point.longitude,
        gpsAltitudeMeters = point.gpsAltitudeMeters,
        fusedAltitudeMeters = point.fusedAltitudeMeters,
        horizontalAccuracyMeters = point.horizontalAccuracyMeters,
        speedMps = point.speedMps,
        bearingDeg = point.bearingDeg,
        pressureHpa = point.pressureHpa,
        verticalSpeedMps = point.verticalSpeedMps,
        slopeDeg = point.slopeDeg,
        lateralG = point.lateralG,
        rawState = point.rawState.dbValue,
        segmentId = point.segmentId,
        heartRateBpm = point.heartRateBpm
    )

    fun toDomain(sessionId: String, dto: TrackPointBackupDto): TrackPoint = TrackPoint(
        id = 0L,
        sessionId = sessionId,
        timestampEpochMs = dto.timestampEpochMs,
        latitude = dto.latitude,
        longitude = dto.longitude,
        gpsAltitudeMeters = dto.gpsAltitudeMeters,
        fusedAltitudeMeters = dto.fusedAltitudeMeters,
        horizontalAccuracyMeters = dto.horizontalAccuracyMeters,
        speedMps = dto.speedMps,
        bearingDeg = dto.bearingDeg,
        pressureHpa = dto.pressureHpa,
        verticalSpeedMps = dto.verticalSpeedMps,
        slopeDeg = dto.slopeDeg,
        lateralG = dto.lateralG,
        rawState = ActivityState.fromDbValue(dto.rawState),
        segmentId = dto.segmentId,
        heartRateBpm = dto.heartRateBpm
    )

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }
}
