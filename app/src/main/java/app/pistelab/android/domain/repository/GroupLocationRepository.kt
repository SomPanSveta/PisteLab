package app.pistelab.android.domain.repository

import app.pistelab.android.domain.group.GroupDailyStats
import app.pistelab.android.domain.group.GroupMeetupPin
import app.pistelab.android.domain.group.GroupQuickStatus
import app.pistelab.android.domain.model.ActivityState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Temporary 24-hour E2EE group location sharing ("Where are you?") per
 * `docs/PRD.md` and `docs/ARCHITECTURE.md` (v1 + v2 meet-up pin, quick statuses, daily leaderboard).
 */
interface GroupLocationRepository {

    data class GroupMemberPin(
        val memberId: String,
        val displayName: String,
        val latitude: Double,
        val longitude: Double,
        val altitudeMeters: Double,
        val state: ActivityState,
        val updatedAtEpochMs: Long,
        val quickStatus: GroupQuickStatus = GroupQuickStatus.NONE,
        val statusUpdatedAtEpochMs: Long? = null,
        val dailyStats: GroupDailyStats? = null
    )

    suspend fun createTemporaryRoom(displayName: String): String

    suspend fun joinRoom(roomCode: String, displayName: String)

    suspend fun publishLocation(
        roomCode: String,
        latitude: Double,
        longitude: Double,
        altitudeMeters: Double,
        state: ActivityState,
        timestampEpochMs: Long
    )

    fun observeRoomMembers(roomCode: String): Flow<List<GroupMemberPin>>

    fun observeMeetupPin(roomCode: String): Flow<GroupMeetupPin?> = flowOf(null)

    suspend fun setMeetupPin(
        roomCode: String,
        latitude: Double,
        longitude: Double,
        label: String,
        timestampEpochMs: Long
    ) = Unit

    suspend fun clearMeetupPin(
        roomCode: String,
        timestampEpochMs: Long
    ) = Unit

    suspend fun publishQuickStatus(
        roomCode: String,
        status: GroupQuickStatus,
        latitude: Double?,
        longitude: Double?,
        altitudeMeters: Double?,
        activityState: ActivityState,
        timestampEpochMs: Long
    ) = Unit

    suspend fun extendRoomBy24Hours(roomCode: String): Long? = null

    suspend fun leaveRoom(roomCode: String)
}
