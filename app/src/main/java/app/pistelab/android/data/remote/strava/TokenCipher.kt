package app.pistelab.android.data.remote.strava

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for encrypting sensitive OAuth tokens at rest so [StravaTokenStore] can run against
 * hardware-backed Android Keystore in production and deterministic ciphers in local JVM unit tests.
 */
interface TokenCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(ciphertext: String): String?
}

/**
 * Encrypts and decrypts OAuth credentials using a non-exportable 256-bit AES-GCM key inside
 * `AndroidKeyStore` without relying on deprecated `androidx.security:security-crypto`.
 */
@Singleton
class AndroidKeystoreTokenCipher @Inject constructor() : TokenCipher {

    private val lock = Any()

    override fun encrypt(plaintext: String): String {
        synchronized(lock) {
            return try {
                encryptWithKey(plaintext, getOrCreateSecretKey())
            } catch (e: Exception) {
                if (isRecoverableKeystoreException(e)) {
                    deleteSecretKeySafely()
                    encryptWithKey(plaintext, createSecretKey())
                } else {
                    throw e
                }
            }
        }
    }

    private fun encryptWithKey(plaintext: String, secretKey: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encryptedBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val packed = ByteArray(1 + iv.size + encryptedBytes.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(encryptedBytes, 0, packed, 1 + iv.size, encryptedBytes.size)
        return Base64.getEncoder().encodeToString(packed)
    }

    private fun isRecoverableKeystoreException(e: Throwable): Boolean =
        e is KeyPermanentlyInvalidatedException ||
            e is UnrecoverableKeyException ||
            e is InvalidKeyException ||
            e is ProviderException

    private fun deleteSecretKeySafely() {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }
    }

    override fun decrypt(ciphertext: String): String? {
        if (ciphertext.isBlank()) return null
        return synchronized(lock) {
            try {
                val packed = Base64.getDecoder().decode(ciphertext)
                if (packed.size < MIN_PACKED_BYTES) return@synchronized null

                val ivLength = packed[0].toInt() and 0xFF
                if (ivLength !in MIN_IV_BYTES..MAX_IV_BYTES || packed.size <= 1 + ivLength) {
                    return@synchronized null
                }

                val iv = packed.copyOfRange(1, 1 + ivLength)
                val encryptedBytes = packed.copyOfRange(1 + ivLength, packed.size)

                val secretKey = getExistingSecretKey() ?: return@synchronized null
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey,
                    GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
                )
                val plainBytes = cipher.doFinal(encryptedBytes)
                String(plainBytes, Charsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun getExistingSecretKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
        val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        return entry?.secretKey
    }

    private fun getOrCreateSecretKey(): SecretKey {
        getExistingSecretKey()?.let { return it }
        return createSecretKey()
    }

    private fun createSecretKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE_PROVIDER
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_SIZE_BITS)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "pistelab_strava_tokens_aes256_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val AES_KEY_SIZE_BITS = 256
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val MIN_IV_BYTES = 12
        private const val MAX_IV_BYTES = 16
        private const val MIN_PACKED_BYTES = 1 + MIN_IV_BYTES + (GCM_TAG_LENGTH_BITS / 8)
    }
}
