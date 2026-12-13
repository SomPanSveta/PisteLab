package app.pistelab.android.domain.group

import app.pistelab.android.domain.engine.GroupRoomCrypto
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire representation of the shared group meet-up pin (or a clear tombstone when [cleared] is true).
 * Embedded as an optional field inside [GroupBeaconPayload] or inside a standalone
 * [GroupMeetupEventPayload], preserving 100% backward compatibility with v1 clients.
 */
@Serializable
data class GroupMeetupPinPayload(
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val label: String = "",
    val setByMemberId: String = "",
    val setByName: String = "",
    val updatedAtMs: Long,
    val cleared: Boolean = false
) {
    fun toDomainOrNull(): GroupMeetupPin? {
        if (cleared) return null
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return GroupMeetupPin(
            latitude = lat,
            longitude = lon,
            label = label.trim().take(MAX_MEETUP_LABEL_LENGTH),
            setByMemberId = setByMemberId,
            setByName = setByName.trim().take(MAX_NAME_LENGTH),
            updatedAtEpochMs = updatedAtMs
        )
    }

    companion object {
        const val MAX_MEETUP_LABEL_LENGTH = 48
        const val MAX_NAME_LENGTH = 24
    }
}

/**
 * Wire payload for an E2EE group member beacon.
 *
 * All v1 fields (`memberId`, `displayName`, `lat`, `lon`, `alt`, `state`, `ts`, `left`) keep their
 * exact names and types so v1 clients decode v2 beacons cleanly (`ignoreUnknownKeys = true`), and
 * v2 clients decode v1 beacons cleanly (all v2 fields default to `null`).
 */
@Serializable
data class GroupBeaconPayload(
    val memberId: String,
    val displayName: String,
    val lat: Double,
    val lon: Double,
    val alt: Double,
    val state: String,
    val ts: Long,
    val left: Boolean = false,
    // V2 optional extensions (all defaulted/nullable for 100% v1 backward compatibility)
    val quickStatus: String? = null,
    val statusUpdatedAtMs: Long? = null,
    val dailyRunsCount: Int? = null,
    val dailyVerticalDropM: Double? = null,
    val dailyMaxSpeedMs: Float? = null,
    val dailySkiDistanceM: Double? = null,
    val meetupPin: GroupMeetupPinPayload? = null
) {
    fun extractQuickStatus(): GroupQuickStatus = GroupQuickStatus.fromWire(quickStatus)

    fun extractDailyStats(): GroupDailyStats? {
        val runs = dailyRunsCount
        val vert = dailyVerticalDropM
        val maxSpd = dailyMaxSpeedMs
        val dist = dailySkiDistanceM
        if (runs == null && vert == null && maxSpd == null && dist == null) return null
        return GroupDailyStats(
            runsCount = runs ?: 0,
            verticalDropMeters = vert ?: 0.0,
            maxSpeedMps = maxSpd ?: 0f,
            skiDistanceMeters = dist ?: 0.0
        ).sanitized()
    }
}

/**
 * Standalone encrypted meet-up pin event used when a member sets or clears a meet-up pin before
 * acquiring a local GPS fix. Because it omits v1 beacon fields (`lat`/`lon`/`alt`), v1 clients
 * safely skip it while v2 clients apply the meet-up update immediately.
 */
@Serializable
data class GroupMeetupEventPayload(
    val kind: String = KIND_MEETUP,
    val meetupPin: GroupMeetupPinPayload
) {
    companion object {
        const val KIND_MEETUP = "meetup_pin"
    }
}

sealed interface DecodedGroupPayload {
    data class MemberBeacon(val beacon: GroupBeaconPayload) : DecodedGroupPayload
    data class MeetupEvent(val meetupPin: GroupMeetupPinPayload) : DecodedGroupPayload
}

/**
 * Pure-Kotlin JSON & AES-256-GCM codec for PisteLab E2EE ski group payloads (v1 + v2).
 * Zero `android.*` imports so all protocol and crypto tests run fast on local JVM.
 */
object GroupBeaconCodec {

    @OptIn(ExperimentalSerializationApi::class)
    val wireJson: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    fun encodeBeacon(beacon: GroupBeaconPayload): String =
        wireJson.encodeToString(GroupBeaconPayload.serializer(), beacon)

    fun encodeMeetupEvent(meetupPin: GroupMeetupPinPayload): String =
        wireJson.encodeToString(
            GroupMeetupEventPayload.serializer(),
            GroupMeetupEventPayload(meetupPin = meetupPin)
        )

    fun decodePayload(plaintext: String): DecodedGroupPayload? {
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) return null

        // Fast path: member beacon (v1 or v2)
        val beacon = runCatching {
            wireJson.decodeFromString(GroupBeaconPayload.serializer(), trimmed)
        }.getOrNull()
        if (beacon != null) {
            return DecodedGroupPayload.MemberBeacon(beacon)
        }

        // Standalone meet-up pin event (when sender had no GPS fix yet)
        val meetupEvent = runCatching {
            wireJson.decodeFromString(GroupMeetupEventPayload.serializer(), trimmed)
        }.getOrNull()
        if (meetupEvent != null && meetupEvent.kind == GroupMeetupEventPayload.KIND_MEETUP) {
            return DecodedGroupPayload.MeetupEvent(meetupEvent.meetupPin)
        }

        return null
    }

    fun encryptBeacon(roomCode: String, beacon: GroupBeaconPayload): String =
        GroupRoomCrypto.encrypt(roomCode, encodeBeacon(beacon))

    fun encryptMeetupEvent(roomCode: String, meetupPin: GroupMeetupPinPayload): String =
        GroupRoomCrypto.encrypt(roomCode, encodeMeetupEvent(meetupPin))

    fun decryptPayload(roomCode: String, envelope: String): DecodedGroupPayload? {
        val plaintext = GroupRoomCrypto.decrypt(roomCode, envelope) ?: return null
        return decodePayload(plaintext)
    }
}
