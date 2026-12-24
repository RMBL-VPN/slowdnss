package com.badut.slowdnsvpn

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM encryption/decryption for .dns config files.
 * Uses a fixed SECRET_KEY with PBKDF2-HMAC-SHA256 key derivation.
 */
object EncryptionManager {

    private const val SECRET_KEY =
        "BADUT_SLOWDNS_VPN_2026_AES256_ENCRYPTION_KEY_92817"

    private const val MAGIC = "SLOWDNS1" // 8 bytes
    private const val VERSION: Byte = 1
    private const val SALT_LEN = 16
    private const val NONCE_LEN = 12
    private const val TAG_LEN = 128 // bits
    private const val KEY_LEN = 256 // bits
    private const val ITERATIONS = 100_000

    fun encrypt(jsonPayload: String): ByteArray {
        val salt = ByteArray(SALT_LEN).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(NONCE_LEN).also { SecureRandom().nextBytes(it) }

        val key = deriveKey(SECRET_KEY.toCharArray(), salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(TAG_LEN, nonce)
        cipher.init(Cipher.ENCRYPT_MODE, key, spec)

        val ciphertext = cipher.doFinal(jsonPayload.toByteArray(Charsets.UTF_8))

        // Format: MAGIC (8) + VERSION (1) + SALT (16) + NONCE (12) + CIPHERTEXT+TAG
        val buffer = ByteBuffer.allocate(
            MAGIC.length + 1 + SALT_LEN + NONCE_LEN + ciphertext.size
        )
        buffer.put(MAGIC.toByteArray(Charsets.US_ASCII))
        buffer.put(VERSION)
        buffer.put(salt)
        buffer.put(nonce)
        buffer.put(ciphertext)

        return buffer.array()
    }

    fun decrypt(data: ByteArray): String {
        if (data.size < MAGIC.length + 1 + SALT_LEN + NONCE_LEN + 16) {
            throw IllegalArgumentException("File too small or corrupted")
        }

        val buffer = ByteBuffer.wrap(data)

        val magicBytes = ByteArray(MAGIC.length)
        buffer.get(magicBytes)
        val magic = String(magicBytes, Charsets.US_ASCII)
        if (magic != MAGIC) {
            throw IllegalArgumentException("Invalid magic header")
        }

        val version = buffer.get()
        if (version != VERSION) {
            throw IllegalArgumentException("Unsupported version: $version")
        }

        val salt = ByteArray(SALT_LEN)
        buffer.get(salt)

        val nonce = ByteArray(NONCE_LEN)
        buffer.get(nonce)

        val ciphertext = ByteArray(buffer.remaining())
        buffer.get(ciphertext)

        val key = deriveKey(SECRET_KEY.toCharArray(), salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(TAG_LEN, nonce)
        cipher.init(Cipher.DECRYPT_MODE, key, spec)

        val plaintext = cipher.doFinal(ciphertext)
        return String(plaintext, Charsets.UTF_8)
    }

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_LEN)
        val tmp = factory.generateSecret(spec)
        return SecretKeySpec(tmp.encoded, "AES")
    }
}
