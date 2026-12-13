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
