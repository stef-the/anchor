package com.stefthe.anchor.app

import com.stefthe.anchor.partnerlock.SecretStore
import com.stefthe.anchor.partnerlock.pin.InvalidPinException
import com.stefthe.anchor.partnerlock.pin.PinHasher

enum class PinResult { Saved, TooShort, NotDigits, Mismatch, TooLong }

private const val MIN_PIN = 6
private const val MAX_PIN = 64

/**
 * Partner PIN entry. The PIN lives only in [CharArray]s: both entries are wiped after every
 * [submit], and the hash is the only thing written to [store]. Never log or format these arrays.
 */
class PinSetup(
    private val hasher: PinHasher,
    private val store: SecretStore,
) {
    fun submit(
        first: CharArray,
        second: CharArray,
    ): PinResult =
        try {
            validate(first, second) ?: save(first.copyOf())
        } finally {
            first.fill('\u0000')
            second.fill('\u0000')
        }

    private fun validate(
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

    private fun save(pin: CharArray): PinResult =
        try {
            store.write(hasher.hash(pin).serialize().toByteArray(Charsets.UTF_8))
            PinResult.Saved
        } catch (_: InvalidPinException) {
            PinResult.TooShort
        }

    fun isSet(): Boolean = store.read() != null
}
