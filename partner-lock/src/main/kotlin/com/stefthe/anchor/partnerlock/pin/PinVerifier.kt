package com.stefthe.anchor.partnerlock.pin

import java.security.MessageDigest

/** Verifies a PIN against a [StoredPin] using the parameters it carries. Fails closed. */
class PinVerifier {
    /** Constant-time compare of the derived hash. Wipes [pin]; clone it first if needed again. */
    fun verify(
        pin: CharArray,
        stored: StoredPin,
    ): Boolean =
        try {
            PinHasher.isValid(pin) &&
                stored.algorithm == PinHasher.ALGORITHM &&
                stored.salt.size == PinHasher.SALT_BYTES &&
                stored.hash.size == PinHasher.HASH_BYTES &&
                stored.iterations in 1..PinHasher.MAX_ITERATIONS &&
                MessageDigest.isEqual(PinHasher.derive(pin, stored.salt, stored.iterations), stored.hash)
        } finally {
            pin.fill('\u0000')
        }
}
