package app.pistelab.android.data.local.mapper

import app.pistelab.android.data.local.entity.OsmAreaCacheEntity
import app.pistelab.android.data.local.entity.SessionSegmentEntity
import app.pistelab.android.data.local.entity.SkiSessionEntity
import app.pistelab.android.data.local.entity.TrackPointEntity
import app.pistelab.android.domain.model.ActivityState
import app.pistelab.android.domain.model.OsmAreaCache
import app.pistelab.android.domain.model.SegmentType
import app.pistelab.android.domain.model.SessionSegment
import app.pistelab.android.domain.model.SkiMode
import app.pistelab.android.domain.model.SkiSession
import app.pistelab.android.domain.model.SnowCondition
import app.pistelab.android.domain.model.TrackPoint

fun SkiSessionEntity.toDomain(): SkiSession = SkiSession(
    id = id,
    title = title,
    resortName = resortName,
    mode = SkiMode.fromDbValue(mode),
    startTimeEpochMs = startTimeEpochMs,
    endTimeEpochMs = endTimeEpochMs,
    isRecording = isRecording,
    skiDistanceMeters = skiDistanceMeters,
    liftDistanceMeters = liftDistanceMeters,
    totalDescentMeters = totalDescentMeters,
    totalAscentMeters = totalAscentMeters,
    skiDurationMs = skiDurationMs,
    liftDurationMs = liftDurationMs,
    queueDurationMs = queueDurationMs,
    idleDurationMs = idleDurationMs,
    maxSpeedMps = maxSpeedMps,
    avgSkiSpeedMps = avgSkiSpeedMps,
    maxAltitudeMeters = maxAltitudeMeters,
    minAltitudeMeters = minAltitudeMeters,
    maxSlopeDeg = maxSlopeDeg,
    avgSlopeDeg = avgSlopeDeg,
    maxLateralG = maxLateralG,
    totalTurns = totalTurns,
    runCount = runCount,
    peakTempC = peakTempC,
    valleyTempC = valleyTempC,
    windSpeedMps = windSpeedMps,
    weatherCode = weatherCode,
    snowCondition = SnowCondition.fromDbValue(snowConditionTag),
    easyDistanceMeters = easyDistanceMeters,
    intermediateDistanceMeters = intermediateDistanceMeters,
    advancedDistanceMeters = advancedDistanceMeters,
    freerideDistanceMeters = freerideDistanceMeters,
    stravaActivityId = stravaActivityId,
    gearId = gearId,
    trimStartTimeMs = trimStartTimeMs,
    trimEndTimeMs = trimEndTimeMs,
    suggestedTrimEndTimeMs = suggestedTrimEndTimeMs
)

fun SkiSession.toEntity(): SkiSessionEntity = SkiSessionEntity(
    id = id,
    title = title,
    resortName = resortName,
    mode = mode.dbValue,
    startTimeEpochMs = startTimeEpochMs,
    endTimeEpochMs = endTimeEpochMs,
    isRecording = isRecording,
    skiDistanceMeters = skiDistanceMeters,
    liftDistanceMeters = liftDistanceMeters,
    totalDescentMeters = totalDescentMeters,
    totalAscentMeters = totalAscentMeters,
    skiDurationMs = skiDurationMs,
    liftDurationMs = liftDurationMs,
    queueDurationMs = queueDurationMs,
    idleDurationMs = idleDurationMs,
    maxSpeedMps = maxSpeedMps,
    avgSkiSpeedMps = avgSkiSpeedMps,
    maxAltitudeMeters = maxAltitudeMeters,
    minAltitudeMeters = minAltitudeMeters,
    maxSlopeDeg = maxSlopeDeg,
    avgSlopeDeg = avgSlopeDeg,
    maxLateralG = maxLateralG,
    totalTurns = totalTurns,
    runCount = runCount,
    peakTempC = peakTempC,
    valleyTempC = valleyTempC,
    windSpeedMps = windSpeedMps,
    weatherCode = weatherCode,
    snowConditionTag = snowCondition?.dbValue,
    easyDistanceMeters = easyDistanceMeters,
    intermediateDistanceMeters = intermediateDistanceMeters,
    advancedDistanceMeters = advancedDistanceMeters,
    freerideDistanceMeters = freerideDistanceMeters,
    stravaActivityId = stravaActivityId,
    gearId = gearId,
    trimStartTimeMs = trimStartTimeMs,
    trimEndTimeMs = trimEndTimeMs,
    suggestedTrimEndTimeMs = suggestedTrimEndTimeMs
)

fun TrackPointEntity.toDomain(): TrackPoint = TrackPoint(
    id = id,
    sessionId = sessionId,
    timestampEpochMs = timestampEpochMs,
    latitude = latitude,
    longitude = longitude,
    gpsAltitudeMeters = gpsAltitudeMeters,
    fusedAltitudeMeters = fusedAltitudeMeters,
    horizontalAccuracyMeters = horizontalAccuracyMeters,
    speedMps = speedMps,
    bearingDeg = bearingDeg,
    pressureHpa = pressureHpa,
    verticalSpeedMps = verticalSpeedMps,
    slopeDeg = slopeDeg,
    lateralG = lateralG,
    rawState = ActivityState.fromDbValue(rawState),
    segmentId = segmentId,
    heartRateBpm = heartRateBpm
)

fun TrackPoint.toEntity(): TrackPointEntity = TrackPointEntity(
    id = id,
    sessionId = sessionId,
    timestampEpochMs = timestampEpochMs,
    latitude = latitude,
    longitude = longitude,
    gpsAltitudeMeters = gpsAltitudeMeters,
    fusedAltitudeMeters = fusedAltitudeMeters,
    horizontalAccuracyMeters = horizontalAccuracyMeters,
    speedMps = speedMps,
    bearingDeg = bearingDeg,
    pressureHpa = pressureHpa,
    verticalSpeedMps = verticalSpeedMps,
    slopeDeg = slopeDeg,
    lateralG = lateralG,
    rawState = rawState.dbValue,
    segmentId = segmentId,
    heartRateBpm = heartRateBpm
)

fun SessionSegmentEntity.toDomain(): SessionSegment = SessionSegment(
    id = id,
    sessionId = sessionId,
    orderIndex = orderIndex,
    runNumber = runNumber,
    type = SegmentType.fromDbValue(type),
    startTimeEpochMs = startTimeEpochMs,
    endTimeEpochMs = endTimeEpochMs,
    pausedDurationMs = pausedDurationMs,
    distanceMeters = distanceMeters,
    startAltitudeMeters = startAltitudeMeters,
    endAltitudeMeters = endAltitudeMeters,
    elevationGainMeters = elevationGainMeters,
    elevationLossMeters = elevationLossMeters,
    maxSpeedMps = maxSpeedMps,
    avgSpeedMps = avgSpeedMps,
    maxSlopeDeg = maxSlopeDeg,
    avgSlopeDeg = avgSlopeDeg,
    osmFeatureId = osmFeatureId,
    featureName = featureName,
    pisteDifficulty = pisteDifficulty,
    turnCount = turnCount,
    leftTurnCount = leftTurnCount,
    rightTurnCount = rightTurnCount,
    maxLateralG = maxLateralG,
    avgTurnDurationSec = avgTurnDurationSec,
    turnSymmetryPct = turnSymmetryPct
)

fun SessionSegment.toEntity(): SessionSegmentEntity = SessionSegmentEntity(
    id = id,
    sessionId = sessionId,
    orderIndex = orderIndex,
    runNumber = runNumber,
    type = type.dbValue,
    startTimeEpochMs = startTimeEpochMs,
    endTimeEpochMs = endTimeEpochMs,
    pausedDurationMs = pausedDurationMs,
    distanceMeters = distanceMeters,
    startAltitudeMeters = startAltitudeMeters,
    endAltitudeMeters = endAltitudeMeters,
    elevationGainMeters = elevationGainMeters,
    elevationLossMeters = elevationLossMeters,
    maxSpeedMps = maxSpeedMps,
    avgSpeedMps = avgSpeedMps,
    maxSlopeDeg = maxSlopeDeg,
    avgSlopeDeg = avgSlopeDeg,
    osmFeatureId = osmFeatureId,
    featureName = featureName,
    pisteDifficulty = pisteDifficulty,
    turnCount = turnCount,
    leftTurnCount = leftTurnCount,
    rightTurnCount = rightTurnCount,
    maxLateralG = maxLateralG,
    avgTurnDurationSec = avgTurnDurationSec,
    turnSymmetryPct = turnSymmetryPct
)

fun OsmAreaCacheEntity.toDomain(): OsmAreaCache = OsmAreaCache(
    areaKey = areaKey,
    fetchedAtEpochMs = fetchedAtEpochMs,
    minLat = minLat,
    maxLat = maxLat,
    minLon = minLon,
    maxLon = maxLon,
    geoJsonPayload = geoJsonPayload
)

fun OsmAreaCache.toEntity(): OsmAreaCacheEntity = OsmAreaCacheEntity(
    areaKey = areaKey,
    fetchedAtEpochMs = fetchedAtEpochMs,
    minLat = minLat,
    maxLat = maxLat,
    minLon = minLon,
    maxLon = maxLon,
    geoJsonPayload = geoJsonPayload
)
