package com.stefthe.anchor.app

import com.stefthe.anchor.partnerlock.SecretStore
import com.stefthe.anchor.partnerlock.pin.InvalidPinException
import com.stefthe.anchor.partnerlock.pin.PinHasher

enum class PinResult { Saved, AlreadySet, TooShort, NotDigits, Mismatch, TooLong }

private const val MIN_PIN = 6
private const val MAX_PIN = 64

/** Null if [first] is an acceptable new PIN and matches [second]; otherwise why not. */
internal fun validateNewPin(
    first: CharArray,
    second: CharArray,
): PinResult? =
    when {
        first.any { it !in '0'..'9' } -> PinResult.NotDigits
        first.size < MIN_PIN -> PinResult.TooShort
        first.size > MAX_PIN -> PinResult.TooLong
        !first.contentEquals(second) -> PinResult.Mismatch
        else -> null
    }

/**
 * Partner PIN entry. Refuses to overwrite an existing PIN: changing it goes through [PinChange].
 * The PIN lives only in [CharArray]s: both entries are wiped after every
 * [submit], and the hash is the only thing written to [store]. Never log or format these arrays.
 */
class PinSetup(
    private val hasher: PinHasher,
    private val store: SecretStore,
    private val present: () -> Boolean = { store.read() != null },
) {
    fun submit(
        first: CharArray,
        second: CharArray,
    ): PinResult =
        try {
            if (isSet()) PinResult.AlreadySet else validateNewPin(first, second) ?: save(first.copyOf())
        } finally {
            first.fill('\u0000')
            second.fill('\u0000')
        }

    private fun save(pin: CharArray): PinResult =
        try {
            store.write(hasher.hash(pin).serialize().toByteArray(Charsets.UTF_8))
            PinResult.Saved
        } catch (_: InvalidPinException) {
            PinResult.TooShort
        }

    /** True if any PIN data exists, even unreadable (fail closed: a corrupt store is not "unset"). */
    fun isSet(): Boolean = present()
}
