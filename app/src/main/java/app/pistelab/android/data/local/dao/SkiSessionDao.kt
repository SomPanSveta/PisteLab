package app.pistelab.android.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.pistelab.android.data.local.entity.SkiSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SkiSessionDao {

    @Upsert
    suspend fun upsertSession(session: SkiSessionEntity)

    @Update
    suspend fun updateSession(session: SkiSessionEntity)

    @Query("SELECT * FROM ski_sessions ORDER BY startTimeEpochMs DESC")
    fun observeAllSessions(): Flow<List<SkiSessionEntity>>

    @Query("SELECT * FROM ski_sessions WHERE isRecording = 0 ORDER BY startTimeEpochMs ASC")
    suspend fun getAllCompletedSessions(): List<SkiSessionEntity>

    @Query("SELECT id FROM ski_sessions")
    suspend fun getAllSessionIds(): List<String>

    @Query(
        """
        SELECT DISTINCT resortName
        FROM ski_sessions
        WHERE resortName IS NOT NULL
          AND TRIM(resortName) != ''
        ORDER BY resortName ASC
        """
    )
    suspend fun getDistinctResortNames(): List<String>

    @Query("SELECT * FROM ski_sessions WHERE id = :sessionId LIMIT 1")
    fun observeSessionById(sessionId: String): Flow<SkiSessionEntity?>

    @Query("SELECT * FROM ski_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): SkiSessionEntity?

    @Query("SELECT * FROM ski_sessions WHERE isRecording = 1 ORDER BY startTimeEpochMs DESC LIMIT 1")
    fun observeActiveRecordingSession(): Flow<SkiSessionEntity?>

    @Query("SELECT * FROM ski_sessions WHERE isRecording = 1 ORDER BY startTimeEpochMs DESC LIMIT 1")
    suspend fun getActiveRecordingSession(): SkiSessionEntity?

    @Query("UPDATE ski_sessions SET title = :title WHERE id = :sessionId")
    suspend fun updateSessionTitle(sessionId: String, title: String)

    @Query("UPDATE ski_sessions SET snowConditionTag = :snowConditionTag WHERE id = :sessionId")
    suspend fun updateSnowConditionTag(sessionId: String, snowConditionTag: String?)

    @Query(
        """
        UPDATE ski_sessions
        SET peakTempC = :peakTempC,
            valleyTempC = :valleyTempC,
            windSpeedMps = :windSpeedMps,
            weatherCode = :weatherCode
        WHERE id = :sessionId
        """
    )
    suspend fun updateWeatherContext(
        sessionId: String,
        peakTempC: Float?,
        valleyTempC: Float?,
        windSpeedMps: Float?,
        weatherCode: Int?
    )

    @Query(
        """
        UPDATE ski_sessions
        SET trimStartTimeMs = :trimStartTimeMs,
            trimEndTimeMs = :trimEndTimeMs
        WHERE id = :sessionId
        """
    )
    suspend fun updateTrimBounds(
        sessionId: String,
        trimStartTimeMs: Long?,
        trimEndTimeMs: Long?
    )

    @Query("UPDATE ski_sessions SET suggestedTrimEndTimeMs = :suggestedTrimEndTimeMs WHERE id = :sessionId")
    suspend fun updateSuggestedTrimEnd(
        sessionId: String,
        suggestedTrimEndTimeMs: Long?
    )

    @Query("UPDATE ski_sessions SET stravaActivityId = :stravaActivityId WHERE id = :sessionId")
    suspend fun updateStravaActivityId(
        sessionId: String,
        stravaActivityId: Long?
    )

    @Query("UPDATE ski_sessions SET gearId = :gearId WHERE id = :sessionId")
    suspend fun updateSessionGearId(
        sessionId: String,
        gearId: String?
    )

    @Query("UPDATE ski_sessions SET resortName = :resortName WHERE id = :sessionId")
    suspend fun updateSessionResortName(
        sessionId: String,
        resortName: String?
    )

    @Query("UPDATE ski_sessions SET mode = :mode WHERE id = :sessionId")
    suspend fun updateSessionMode(
        sessionId: String,
        mode: String
    )

    @Query(
        """
        UPDATE ski_sessions
        SET resortName = :resortName,
            easyDistanceMeters = :easyDistanceMeters,
            intermediateDistanceMeters = :intermediateDistanceMeters,
            advancedDistanceMeters = :advancedDistanceMeters,
            freerideDistanceMeters = :freerideDistanceMeters
        WHERE id = :sessionId
        """
    )
    suspend fun updateOsmMatchingSummary(
        sessionId: String,
        resortName: String?,
        easyDistanceMeters: Double,
        intermediateDistanceMeters: Double,
        advancedDistanceMeters: Double,
        freerideDistanceMeters: Double
    )

    @Query("DELETE FROM ski_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)
}
