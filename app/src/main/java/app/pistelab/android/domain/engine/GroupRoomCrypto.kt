package app.pistelab.android.domain.engine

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

    private const val ENVELOPE_PREFIX = "pl1"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val TOPIC_SALT = "pistelab-group-topic-v1:"
    private const val KEY_SALT = "pistelab-group-e2ee-v1:"
    private const val TOPIC_PREFIX = "pistelab-grp-"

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
