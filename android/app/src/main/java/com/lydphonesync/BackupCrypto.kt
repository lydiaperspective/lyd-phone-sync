package com.lydphonesync

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side AES-256-GCM backup encryption and offline recovery-key wrapping.
 *
 * The recovery code is never sent to the server. Keep the exported recovery bundle
 * and recovery code separately; either one alone is insufficient to recover a backup.
 */
object BackupCrypto {
    private const val FORMAT_VERSION = 1
    private const val KDF_ITERATIONS = 600_000
    private const val GCM_TAG_BITS = 128
    private const val NONCE_BYTES = 12
    private const val SALT_BYTES = 16
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    private val payloadMagic = byteArrayOf('L'.code.toByte(), 'Y'.code.toByte(), 'D'.code.toByte(), '1'.code.toByte())

    fun generateDataKey(): SecretKey {
        val bytes = ByteArray(32).also(random::nextBytes)
        return SecretKeySpec(bytes, "AES")
    }

    /** Generate a high-entropy recovery code. Display it once and ask the user to save it offline. */
    fun generateRecoveryCode(): String = encoder.encodeToString(ByteArray(32).also(random::nextBytes))

    fun encrypt(plaintext: ByteArray, key: SecretKey, category: String, version: Int = FORMAT_VERSION): ByteArray {
        require(category.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid backup category" }
        require(version > 0) { "Version must be positive" }
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(payloadAad(category, version))
        return payloadMagic + nonce + cipher.doFinal(plaintext)
    }

    fun decrypt(payload: ByteArray, key: SecretKey, category: String, version: Int = FORMAT_VERSION): ByteArray {
        require(category.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid backup category" }
        require(version > 0) { "Version must be positive" }
        require(payload.size >= payloadMagic.size + NONCE_BYTES + 16) { "Encrypted backup is truncated" }
        require(payload.copyOfRange(0, payloadMagic.size).contentEquals(payloadMagic)) { "Unknown backup format" }
        val nonceStart = payloadMagic.size
        val nonce = payload.copyOfRange(nonceStart, nonceStart + NONCE_BYTES)
        val ciphertext = payload.copyOfRange(nonceStart + NONCE_BYTES, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(payloadAad(category, version))
        return cipher.doFinal(ciphertext)
    }

    /**
     * Portable recovery bundle format:
     * lyd-recovery-v1.<iterations>.<salt>.<nonce>.<wrapped-key>
     * Base64url fields contain no dots, so this is safe to parse without Android JSON APIs.
     */
    fun createRecoveryBundle(dataKey: SecretKey, recoveryCode: String): String {
        validateRecoveryCode(recoveryCode)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val wrappingKey = deriveWrappingKey(recoveryCode, salt, KDF_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(recoveryAad())
        val wrappedKey = cipher.doFinal(dataKey.encoded)
        return listOf(
            "lyd-recovery-v1",
            KDF_ITERATIONS.toString(),
            encoder.encodeToString(salt),
            encoder.encodeToString(nonce),
            encoder.encodeToString(wrappedKey)
        ).joinToString(".")
    }

    fun restoreDataKey(bundleText: String, recoveryCode: String): SecretKey {
        validateRecoveryCode(recoveryCode)
        val fields = bundleText.split(".")
        require(fields.size == 5 && fields[0] == "lyd-recovery-v1") { "Unsupported recovery bundle format" }
        val iterations = fields[1].toIntOrNull() ?: throw IllegalArgumentException("Invalid recovery KDF work factor")
        require(iterations in 100_000..2_000_000) { "Invalid recovery KDF work factor" }
        val salt = decoder.decode(fields[2])
        val nonce = decoder.decode(fields[3])
        val wrappedKey = decoder.decode(fields[4])
        require(salt.size == SALT_BYTES && nonce.size == NONCE_BYTES && wrappedKey.size == 48) {
            "Invalid recovery bundle parameters"
        }
        val wrappingKey = deriveWrappingKey(recoveryCode, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(recoveryAad())
        val rawKey = cipher.doFinal(wrappedKey)
        require(rawKey.size == 32) { "Invalid recovered key length" }
        return SecretKeySpec(rawKey, "AES")
    }

    private fun deriveWrappingKey(code: String, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(code.toCharArray(), salt, iterations, 256)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun validateRecoveryCode(code: String) {
        val decoded = try { decoder.decode(code) } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid recovery code")
        }
        require(decoded.size == 32) { "Invalid recovery code" }
    }

    private fun payloadAad(category: String, version: Int): ByteArray =
        "lyd-phone-sync|payload|v1|$category|$version".toByteArray(StandardCharsets.UTF_8)

    private fun recoveryAad(): ByteArray =
        "lyd-phone-sync|recovery-bundle|v1".toByteArray(StandardCharsets.UTF_8)
}
