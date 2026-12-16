package app.pistelab.android.domain.group

/**
 * Pure-Kotlin room expiration and +24h extension calculator for E2EE ski group rooms.
 * Zero `android.*` imports so all TTL and peer-sync rules run fast as local JVM unit tests.
 */
object GroupRoomExpiryCalculator {

    const val DEFAULT_ROOM_TTL_MS: Long = 24L * 60L * 60L * 1_000L
    const val EXTENSION_STEP_MS: Long = 24L * 60L * 60L * 1_000L
    const val MAX_ROOM_TTL_FROM_NOW_MS: Long = 7L * 24L * 60L * 60L * 1_000L

    /**
     * Computes the new expiration timestamp when a member extends the room by +24 hours.
     * Extends from `max(nowEpochMs, currentExpiresAtEpochMs)` by [EXTENSION_STEP_MS],
     * capped at `nowEpochMs + MAX_ROOM_TTL_FROM_NOW_MS` (7 days from now).
     */
    fun extendBy24Hours(
        currentExpiresAtEpochMs: Long?,
        nowEpochMs: Long
    ): Long {
        val base = maxOf(nowEpochMs, currentExpiresAtEpochMs ?: nowEpochMs)
        val extended = base + EXTENSION_STEP_MS
        val cap = nowEpochMs + MAX_ROOM_TTL_FROM_NOW_MS
        return extended.coerceAtMost(cap)
    }

    /**
     * Merges a peer-broadcast `roomExpiresAtEpochMs` into the local room expiry.
     * Monotonic (never shortens an existing expiry) and bounded by [MAX_ROOM_TTL_FROM_NOW_MS]
     * so clock skew or malformed payloads cannot extend a room indefinitely.
     * Returns the new expiry if an update should be applied, or `null` otherwise.
     */
    fun mergePeerExpiry(
        localExpiresAtEpochMs: Long?,
        peerExpiresAtEpochMs: Long?,
        nowEpochMs: Long
    ): Long? {
        if (peerExpiresAtEpochMs == null || peerExpiresAtEpochMs <= nowEpochMs) return null
        val cap = nowEpochMs + MAX_ROOM_TTL_FROM_NOW_MS
        val boundedPeer = peerExpiresAtEpochMs.coerceAtMost(cap)
        val current = localExpiresAtEpochMs ?: 0L
        return if (boundedPeer > current) boundedPeer else null
    }

    /**
     * Returns true when tapping "+24 h" would extend the room by at least 1 minute.
     */
    fun canExtend(
        currentExpiresAtEpochMs: Long?,
        nowEpochMs: Long
    ): Boolean {
        val next = extendBy24Hours(currentExpiresAtEpochMs, nowEpochMs)
        val current = currentExpiresAtEpochMs ?: nowEpochMs
        return (next - current) >= 60_000L
    }

    /**
     * Returns remaining milliseconds (>= 0) until [expiresAtEpochMs].
     */
    fun remainingMs(
        expiresAtEpochMs: Long?,
        nowEpochMs: Long
    ): Long {
        if (expiresAtEpochMs == null) return 0L
        return (expiresAtEpochMs - nowEpochMs).coerceAtLeast(0L)
    }
}
