package app.pistelab.android.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import app.pistelab.android.data.local.entity.SessionSegmentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionSegmentDao {

    @Upsert
    suspend fun upsertSegment(segment: SessionSegmentEntity)

    @Upsert
    suspend fun upsertSegments(segments: List<SessionSegmentEntity>)

    @Query("DELETE FROM session_segments WHERE sessionId = :sessionId")
    suspend fun deleteSegmentsForSession(sessionId: String)

    @Transaction
    suspend fun replaceSegmentsForSession(
        sessionId: String,
        segments: List<SessionSegmentEntity>
    ) {
        deleteSegmentsForSession(sessionId)
        if (segments.isNotEmpty()) {
            upsertSegments(segments)
        }
    }

    @Query("SELECT * FROM session_segments WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    fun observeSegmentsForSession(sessionId: String): Flow<List<SessionSegmentEntity>>

    @Query("SELECT * FROM session_segments WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    suspend fun getSegmentsForSession(sessionId: String): List<SessionSegmentEntity>

    @Query("SELECT * FROM session_segments WHERE id = :segmentId LIMIT 1")
    suspend fun getSegmentById(segmentId: String): SessionSegmentEntity?

    @Query(
        """
        SELECT * FROM session_segments
        WHERE osmFeatureId = :osmFeatureId
          AND type = 'SKIING'
        ORDER BY startTimeEpochMs DESC
        """
    )
    suspend fun getMatchingRunsByOsmFeature(osmFeatureId: String): List<SessionSegmentEntity>

    @Query(
        """
        SELECT * FROM session_segments
        WHERE osmFeatureId IN (:osmFeatureIds)
          AND type = 'SKIING'
        ORDER BY startTimeEpochMs DESC
        """
    )
    suspend fun getMatchingRunsByOsmFeatures(osmFeatureIds: List<String>): List<SessionSegmentEntity>

    @Query(
        """
        SELECT MAX(maxSpeedMps) FROM session_segments
        WHERE type = 'SKIING'
          AND runNumber IS NOT NULL
        """
    )
    suspend fun getMaxValidSkiRunSpeedMps(): Float?

    @Query(
        """
        SELECT * FROM session_segments
        WHERE type = 'SKIING'
          AND runNumber IS NOT NULL
        ORDER BY startTimeEpochMs DESC
        """
    )
    suspend fun getAllValidSkiRuns(): List<SessionSegmentEntity>

    @Query(
        """
        UPDATE session_segments
        SET osmFeatureId = :osmFeatureId,
            featureName = :featureName,
            pisteDifficulty = :pisteDifficulty
        WHERE id = :segmentId
        """
    )
    suspend fun updateSegmentOsmMatch(
        segmentId: String,
        osmFeatureId: String?,
        featureName: String?,
        pisteDifficulty: String?
    )
}
