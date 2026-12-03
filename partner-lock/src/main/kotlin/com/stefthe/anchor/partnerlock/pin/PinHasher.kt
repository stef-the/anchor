package com.stefthe.anchor.partnerlock.pin

import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Hashes a partner PIN with PBKDF2WithHmacSHA256 and a fresh 16-byte salt. [iterations] is a
 * parameter so tests stay fast; production uses [DEFAULT_ITERATIONS]. The PIN array passed in is
 * wiped (zeroed) before returning, whether or not hashing succeeds.
 */
class PinHasher(
    private val iterations: Int = DEFAULT_ITERATIONS,
    private val random: SecureRandom = SecureRandom(),
) {
    init {
        require(iterations in 1..MAX_ITERATIONS) { "iterations out of range" }
    }

    /** @throws InvalidPinException if [pin] is shorter than [MIN_LENGTH] or has a non-digit. */
    fun hash(pin: CharArray): StoredPin =
        try {
            if (!isValid(pin)) throw InvalidPinException()
            val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
            StoredPin(ALGORITHM, iterations, salt, derive(pin, salt, iterations))
        } finally {
            pin.fill('\u0000')
        }

    /** True if [stored] was made with weaker parameters than this hasher's and should be re-hashed. */
    fun needsRehash(stored: StoredPin): Boolean = stored.algorithm != ALGORITHM || stored.iterations < iterations

    override fun toString(): String = "PinHasher(iterations=$iterations)"

    internal companion object {
        const val ALGORITHM = "PBKDF2WithHmacSHA256"
        const val DEFAULT_ITERATIONS = 600_000
        const val MAX_ITERATIONS = 2_000_000
        const val MIN_LENGTH = 6
        const val MAX_LENGTH = 64
        const val SALT_BYTES = 16
        const val HASH_BYTES = 32

        fun isValid(pin: CharArray): Boolean = pin.size in MIN_LENGTH..MAX_LENGTH && pin.all { it in '0'..'9' }

        fun derive(
            pin: CharArray,
            salt: ByteArray,
            iterations: Int,
        ): ByteArray {
            val spec = PBEKeySpec(pin, salt, iterations, HASH_BYTES * Byte.SIZE_BITS)
            try {
                return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }
    }
}
