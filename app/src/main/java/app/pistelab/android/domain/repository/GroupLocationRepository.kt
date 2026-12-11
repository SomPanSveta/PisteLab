package app.pistelab.android.domain.repository

import app.pistelab.android.domain.model.ActivityState
import kotlinx.coroutines.flow.Flow

/**
 * Phase 2 interface: Temporary 24-hour group location sharing ("Where are you?") per
 * `docs/PRD.md` Section 3.2 and `docs/ARCHITECTURE.md`.
 */
interface GroupLocationRepository {

    data class GroupMemberPin(
        val memberId: String,
        val displayName: String,
        val latitude: Double,
        val longitude: Double,
        val altitudeMeters: Double,
        val state: ActivityState,
        val updatedAtEpochMs: Long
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

    suspend fun leaveRoom(roomCode: String)
}
