package app.pistelab.android.domain.engine

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin End-to-End Encryption (AES-256-GCM) and unguessable relay topic derivation for
 * temporary 24-hour PisteLab ski group rooms ("Where are you?").
 *
 * - Relay topic ID is derived via SHA-256(roomCode + domain salt) so the public relay never sees
 *   the human-readable 6-character room code.
 * - Every member beacon payload is encrypted with AES-256-GCM using a 256-bit key derived from
 *   the room code and a fresh 96-bit random IV per beacon, so relay servers never see GPS
 *   coordinates, altitudes, or member names.
 */
object GroupRoomCrypto {

    const val ROOM_CODE_LENGTH = 6
    const val ROOM_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val INVITE_WEB_BASE_URL = "https://sompansveta.github.io/PisteLab/group/"

    private const val ENVELOPE_PREFIX = "pl1"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val TOPIC_SALT = "pistelab-group-topic-v1:"
    private const val KEY_SALT = "pistelab-group-e2ee-v1:"
    private const val TOPIC_PREFIX = "pistelab-grp-"
    private const val MIN_EXTRACTED_CODE_LENGTH = 4

    private val secureRandom = SecureRandom()

    fun generateRoomCode(): String = buildString(ROOM_CODE_LENGTH) {
        repeat(ROOM_CODE_LENGTH) {
            append(ROOM_CODE_ALPHABET[secureRandom.nextInt(ROOM_CODE_ALPHABET.length)])
        }
    }

    fun normalizeRoomCode(raw: String): String =
        raw.uppercase()
            .filter { it in ROOM_CODE_ALPHABET }
            .take(ROOM_CODE_LENGTH)

    fun isValidRoomCode(raw: String): Boolean =
        normalizeRoomCode(raw).length == ROOM_CODE_LENGTH

    /**
     * Builds a clickable HTTPS invite URL that auto-links in chat apps (WhatsApp, Messenger, SMS)
     * and opens PisteLab directly via Android intent filter or the GitHub Pages redirect fallback.
     */
    fun buildInviteUrl(roomCode: String): String {
        val normalized = normalizeRoomCode(roomCode)
        if (normalized.isEmpty()) return ""
        return "${INVITE_WEB_BASE_URL}?code=$normalized"
    }

    /**
     * Returns true when [rawUri] points to a PisteLab ski group invite (custom `pistelab://group`
     * scheme or clickable HTTPS link on `sompansveta.github.io/PisteLab/group` or `pistelab.app/group`).
     */
    fun isGroupInviteUri(rawUri: String?): Boolean {
        val uri = parseUri(rawUri) ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty().lowercase()

        if (scheme == "pistelab") {
            return host == "group"
        }
        if (scheme == "https" || scheme == "http") {
            if (host == "sompansveta.github.io") {
                return path == "/pistelab/group" || path.startsWith("/pistelab/group/")
            }
            if (host == "pistelab.app" || host == "www.pistelab.app") {
                return path == "/group" || path.startsWith("/group/")
            }
        }
        return false
    }

    /**
     * Extracts and normalizes a group room code from any supported PisteLab group invite URI:
     * - `https://sompansveta.github.io/PisteLab/group/?code=DVBPTM`
     * - `https://sompansveta.github.io/PisteLab/group/DVBPTM`
     * - `https://pistelab.app/group/DVBPTM` or `?code=DVBPTM`
     * - `pistelab://group/DVBPTM` or `pistelab://group?code=DVBPTM`
     */
    fun extractRoomCodeFromInviteUri(rawUri: String?): String? {
        if (!isGroupInviteUri(rawUri)) return null
        val uri = parseUri(rawUri) ?: return null

        // 1. Check query parameters (?code=... or ?c=...)
        val query = uri.rawQuery.orEmpty()
        if (query.isNotEmpty()) {
            for (pair in query.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = pair.substring(0, eq).lowercase()
                if (key == "code" || key == "c") {
                    val candidate = normalizeRoomCode(pair.substring(eq + 1))
                    if (candidate.length >= MIN_EXTRACTED_CODE_LENGTH) return candidate
                }
            }
        }

        // 2. Check path segment after /group/ (or the first path segment for pistelab://group/<CODE>)
        val segments = uri.path.orEmpty()
            .split('/')
            .filter { it.isNotBlank() }
        val scheme = uri.scheme?.lowercase()
        val pathCandidateRaw = if (scheme == "pistelab") {
            segments.firstOrNull()
        } else {
            val groupIndex = segments.indexOfFirst { it.equals("group", ignoreCase = true) }
            if (groupIndex >= 0 && groupIndex + 1 < segments.size) {
                segments[groupIndex + 1]
            } else {
                null
            }
        }
        if (!pathCandidateRaw.isNullOrBlank()) {
            val candidate = normalizeRoomCode(pathCandidateRaw)
            if (candidate.length >= MIN_EXTRACTED_CODE_LENGTH) return candidate
        }

        // 3. Fallback to URL fragment (#DVBPTM)
        val fragment = uri.fragment.orEmpty()
        if (fragment.isNotBlank()) {
            val candidate = normalizeRoomCode(fragment)
            if (candidate.length >= MIN_EXTRACTED_CODE_LENGTH) return candidate
        }

        return null
    }

    private fun parseUri(rawUri: String?): URI? {
        if (rawUri.isNullOrBlank()) return null
        return runCatching { URI(rawUri.trim()) }.getOrNull()
    }

    fun deriveRelayTopic(roomCode: String): String {
        val normalized = normalizeRoomCode(roomCode)
        val digest = sha256("$TOPIC_SALT$normalized")
        val hex = digest.joinToString(separator = "") { b ->
            String.format("%02x", b.toInt() and 0xFF)
        }
        return "$TOPIC_PREFIX${hex.take(24)}"
    }

    fun encrypt(roomCode: String, plaintextUtf8: String): String {
        val normalized = normalizeRoomCode(roomCode)
        require(normalized.isNotEmpty()) { "Room code must not be empty" }

        val keyBytes = sha256("$KEY_SALT$normalized")
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv)
        )
        val cipherBytes = cipher.doFinal(plaintextUtf8.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return "$ENVELOPE_PREFIX.${encoder.encodeToString(iv)}.${encoder.encodeToString(cipherBytes)}"
    }

    fun decrypt(roomCode: String, envelope: String): String? {
        val normalized = normalizeRoomCode(roomCode)
        if (normalized.isEmpty()) return null

        val parts = envelope.trim().split('.')
        if (parts.size != 3 || parts[0] != ENVELOPE_PREFIX) return null

        return runCatching {
            val decoder = Base64.getUrlDecoder()
            val iv = decoder.decode(parts[1])
            val cipherBytes = decoder.decode(parts[2])
            if (iv.size != GCM_IV_BYTES || cipherBytes.size < 16) return null

            val keyBytes = sha256("$KEY_SALT$normalized")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, Charsets.UTF_8)
        }.getOrNull()
    }

    private fun sha256(input: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
}
