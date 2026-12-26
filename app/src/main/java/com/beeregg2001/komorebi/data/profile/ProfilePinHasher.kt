package com.beeregg2001.komorebi.data.profile

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PBKDF2-HMAC-SHA256 PIN hasher with per-profile random 16-byte salt and constant-time comparison.
 */
object ProfilePinHasher {
    const val PIN_LENGTH = PROFILE_PIN_LENGTH
    const val PBKDF2_ITERATIONS = 10_000
    const val SALT_BYTES = 16
    const val KEY_LENGTH_BITS = 256
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"

    private val secureRandom = SecureRandom()

    fun isValidPinFormat(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all(Char::isDigit)

    fun hash(pin: String): ProfilePinConfig {
        require(isValidPinFormat(pin)) { "PIN must be exactly $PIN_LENGTH numeric digits" }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val derived = derive(pin, salt)
        val encoder = Base64.getEncoder()
        return ProfilePinConfig(
            saltBase64 = encoder.encodeToString(salt),
            hashBase64 = encoder.encodeToString(derived),
            length = PIN_LENGTH,
            version = 1,
        )
    }

    fun verify(pin: String, config: ProfilePinConfig?): Boolean {
        if (config == null || config.version != 1 || !isValidPinFormat(pin)) return false
        val decoder = Base64.getDecoder()
        val salt = runCatching { decoder.decode(config.saltBase64) }.getOrNull() ?: return false
        val expected = runCatching { decoder.decode(config.hashBase64) }.getOrNull() ?: return false
        if (salt.isEmpty() || expected.isEmpty()) return false
        val actual = derive(pin, salt)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
