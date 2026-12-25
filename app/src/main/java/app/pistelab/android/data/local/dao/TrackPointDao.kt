package app.pistelab.android.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import app.pistelab.android.data.local.entity.TrackPointEntity
import kotlinx.coroutines.flow.Flow

data class SessionSilhouettePointTuple(
    val sessionId: String,
    val latitude: Double,
    val longitude: Double,
    val speedMps: Float
)

data class SessionPointCountTuple(
    val sessionId: String,
    val pointCount: Int
)

data class SessionCentroidTuple(
    val sessionId: String,
    val latitude: Double,
    val longitude: Double
)

data class SegmentEndpointsTuple(
    val segmentId: String,
    val startLatitude: Double?,
    val startLongitude: Double?,
    val endLatitude: Double?,
    val endLongitude: Double?,
    val sampleCount: Int
)

@Dao
interface TrackPointDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackPoint(point: TrackPointEntity): Long

    @Transaction
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackPoints(points: List<TrackPointEntity>)

    @Update
    suspend fun updateTrackPoints(points: List<TrackPointEntity>)

    @Query("SELECT * FROM track_points WHERE sessionId = :sessionId ORDER BY timestampEpochMs ASC")
    fun observeTrackPointsForSession(sessionId: String): Flow<List<TrackPointEntity>>

    @Query(
        """
        SELECT COUNT(*)
        FROM track_points
        WHERE sessionId = :sessionId
          AND timestampEpochMs BETWEEN :startEpochMs AND :endEpochMs
        """
    )
    suspend fun getSilhouettePointCount(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long
    ): Int

    @Query(
        """
        SELECT sessionId, COUNT(*) AS pointCount
        FROM track_points
        WHERE sessionId IN (:sessionIds)
        GROUP BY sessionId
        """
    )
    suspend fun getPointCountsForSessions(sessionIds: List<String>): List<SessionPointCountTuple>

    @Query(
        """
        SELECT sessionId, AVG(latitude) AS latitude, AVG(longitude) AS longitude
        FROM track_points
        GROUP BY sessionId
        """
    )
    suspend fun getAllSessionCentroids(): List<SessionCentroidTuple>

    @Query(
        """
        SELECT sessionId, AVG(latitude) AS latitude, AVG(longitude) AS longitude
        FROM track_points
        WHERE sessionId = :sessionId
        GROUP BY sessionId
        """
    )
    suspend fun getSessionCentroid(sessionId: String): SessionCentroidTuple?

    @Query(
        """
        SELECT s.id AS segmentId,
               (SELECT tp1.latitude FROM track_points tp1
                WHERE tp1.sessionId = s.sessionId
                  AND tp1.timestampEpochMs BETWEEN s.startTimeEpochMs AND s.endTimeEpochMs
                ORDER BY tp1.timestampEpochMs ASC LIMIT 1) AS startLatitude,
               (SELECT tp1.longitude FROM track_points tp1
                WHERE tp1.sessionId = s.sessionId
                  AND tp1.timestampEpochMs BETWEEN s.startTimeEpochMs AND s.endTimeEpochMs
                ORDER BY tp1.timestampEpochMs ASC LIMIT 1) AS startLongitude,
               (SELECT tp2.latitude FROM track_points tp2
                WHERE tp2.sessionId = s.sessionId
                  AND tp2.timestampEpochMs BETWEEN s.startTimeEpochMs AND s.endTimeEpochMs
                ORDER BY tp2.timestampEpochMs DESC LIMIT 1) AS endLatitude,
               (SELECT tp2.longitude FROM track_points tp2
                WHERE tp2.sessionId = s.sessionId
                  AND tp2.timestampEpochMs BETWEEN s.startTimeEpochMs AND s.endTimeEpochMs
                ORDER BY tp2.timestampEpochMs DESC LIMIT 1) AS endLongitude,
               (SELECT COUNT(*) FROM (
                    SELECT 1 FROM track_points tp3
                    WHERE tp3.sessionId = s.sessionId
                      AND tp3.timestampEpochMs BETWEEN s.startTimeEpochMs AND s.endTimeEpochMs
                    LIMIT 2
               )) AS sampleCount
        FROM session_segments s
        WHERE s.type = 'SKIING'
          AND s.runNumber IS NOT NULL
        """
    )
    suspend fun getValidSkiRunEndpoints(): List<SegmentEndpointsTuple>

    @Query(
        """
        SELECT sessionId, latitude, longitude, speedMps
        FROM track_points
        WHERE sessionId = :sessionId
          AND (id % :stride) = 0
        ORDER BY timestampEpochMs ASC
        """
    )
    suspend fun getUntrimmedStridedSilhouettePointsForSession(
        sessionId: String,
        stride: Int
    ): List<SessionSilhouettePointTuple>

    @Query(
        """
        SELECT sessionId, latitude, longitude, speedMps
        FROM track_points
        WHERE sessionId = :sessionId
        ORDER BY timestampEpochMs ASC
        """
    )
    suspend fun getUntrimmedSilhouettePointsForSession(
        sessionId: String
    ): List<SessionSilhouettePointTuple>

    @Query(
        """
        SELECT sessionId, latitude, longitude, speedMps
        FROM track_points
        WHERE sessionId = :sessionId
          AND timestampEpochMs BETWEEN :startEpochMs AND :endEpochMs
          AND (id % :stride) = 0
        ORDER BY timestampEpochMs ASC
        """
    )
    suspend fun getStridedSilhouettePointsForSession(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long,
        stride: Int
    ): List<SessionSilhouettePointTuple>

    @Query(
        """
        SELECT sessionId, latitude, longitude, speedMps
        FROM track_points
        WHERE sessionId = :sessionId
          AND timestampEpochMs BETWEEN :startEpochMs AND :endEpochMs
        ORDER BY timestampEpochMs ASC
        """
    )
    suspend fun getSilhouettePointsForSession(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long
    ): List<SessionSilhouettePointTuple>

    @Query("SELECT * FROM track_points WHERE sessionId = :sessionId ORDER BY timestampEpochMs ASC")
    suspend fun getTrackPointsForSession(sessionId: String): List<TrackPointEntity>

    @Query(
        """
        SELECT * FROM track_points
        WHERE sessionId = :sessionId
          AND timestampEpochMs BETWEEN :startEpochMs AND :endEpochMs
        ORDER BY timestampEpochMs ASC
        """
    )
    suspend fun getTrackPointsInRange(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long
    ): List<TrackPointEntity>

    @Query("SELECT * FROM track_points WHERE sessionId = :sessionId ORDER BY timestampEpochMs DESC LIMIT 1")
    suspend fun getLatestTrackPoint(sessionId: String): TrackPointEntity?

    @Query("UPDATE track_points SET segmentId = NULL WHERE sessionId = :sessionId")
    suspend fun clearSegmentAssignmentsForSession(sessionId: String)

    @Query(
        """
        UPDATE track_points
        SET segmentId = :segmentId
        WHERE sessionId = :sessionId
          AND timestampEpochMs BETWEEN :startEpochMs AND :endEpochMs
        """
    )
    suspend fun assignSegmentToRange(
        sessionId: String,
        startEpochMs: Long,
        endEpochMs: Long,
        segmentId: String
    )

    @Query("DELETE FROM track_points WHERE sessionId = :sessionId")
    suspend fun deleteTrackPointsForSession(sessionId: String)

    @Query("DELETE FROM track_points WHERE sessionId = :sessionId AND timestampEpochMs >= :fromEpochMs")
    suspend fun deleteTrackPointsFrom(sessionId: String, fromEpochMs: Long)
}
