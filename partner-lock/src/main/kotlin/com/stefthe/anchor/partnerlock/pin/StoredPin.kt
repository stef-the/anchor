package com.stefthe.anchor.partnerlock.pin

import java.security.MessageDigest
import java.util.Base64

/**
 * Self-describing stored form of a partner PIN: algorithm id, iteration count, salt and hash.
 * Holds no plaintext; [toString] is redacted. Serialized form: `algorithm$iterations$salt$hash`
 * (salt and hash Base64), suitable for [com.stefthe.anchor.partnerlock.SecretStore].
 */
class StoredPin(
    val algorithm: String,
    val iterations: Int,
    val salt: ByteArray,
    val hash: ByteArray,
) {
    fun serialize(): String {
        val b64 = Base64.getEncoder()
        return listOf(algorithm, iterations.toString(), b64.encodeToString(salt), b64.encodeToString(hash))
            .joinToString(SEPARATOR)
    }

    override fun equals(other: Any?): Boolean =
        other is StoredPin &&
            algorithm == other.algorithm &&
            iterations == other.iterations &&
            MessageDigest.isEqual(salt, other.salt) &&
            MessageDigest.isEqual(hash, other.hash)

    override fun hashCode(): Int = algorithm.hashCode() xor iterations

    override fun toString(): String = "StoredPin(algorithm=$algorithm, iterations=$iterations, <redacted>)"

    companion object {
        private const val SEPARATOR = "$"
        private const val PARTS = 4
        private const val HASH_INDEX = 3

        /** Parses [value]; returns null (fail closed) for anything malformed or out of bounds. */
        fun parse(value: String): StoredPin? {
            val p = value.split(SEPARATOR)
            val iterations = p.getOrNull(1)?.toIntOrNull()
            val salt = p.getOrNull(2)?.let(::decode)
            val hash = p.getOrNull(HASH_INDEX)?.let(::decode)
            val valid =
                p.size == PARTS &&
                    p[0] == PinHasher.ALGORITHM &&
                    iterations != null &&
                    iterations in 1..PinHasher.MAX_ITERATIONS &&
                    salt?.size == PinHasher.SALT_BYTES &&
                    hash?.size == PinHasher.HASH_BYTES
            return if (valid) StoredPin(p[0], iterations!!, salt!!, hash!!) else null
        }

        private fun decode(s: String): ByteArray? = runCatching { Base64.getDecoder().decode(s) }.getOrNull()
    }
}
