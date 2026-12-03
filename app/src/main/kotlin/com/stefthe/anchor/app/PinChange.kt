package com.stefthe.anchor.app

import com.stefthe.anchor.partnerlock.SecretStore
import com.stefthe.anchor.partnerlock.lockout.AttemptResult
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.pin.PinHasher
import com.stefthe.anchor.partnerlock.pin.PinVerifier
import java.io.IOException

sealed interface PinChangeResult {
    data object Changed : PinChangeResult

    data object Removed : PinChangeResult

    data object WrongPin : PinChangeResult

    /** Too many wrong PINs, or the lockout state is unreadable ([remainingMillis] 0): nothing was checked. */
    data class Blocked(
        val remainingMillis: Long,
    ) : PinChangeResult

    data object SessionActive : PinChangeResult

    data object NoPin : PinChangeResult

    /** The stored PIN exists but is unreadable. It is never treated as "no PIN"; see the Partner PIN screen. */
    data object NeedsRecovery : PinChangeResult

    data object WriteFailed : PinChangeResult

    data class Invalid(
        val reason: PinResult,
    ) : PinChangeResult
}

/**
 * Change or remove the partner PIN. Both need the current PIN, checked through the same
 * [LockoutPolicy] as the end-early prompt (so guesses here and there share one counter), and both
 * are refused while a session is active. All PIN arrays are wiped before returning; none is logged or kept.
 */
class PinChange(
    private val hasher: PinHasher,
    private val pins: PinStore,
    private val secret: SecretStore,
    private val lockout: LockoutPolicy,
    private val sessionActive: () -> Boolean,
    private val verifier: PinVerifier = PinVerifier(),
) {
    fun change(
        current: CharArray,
        new: CharArray,
        repeat: CharArray,
    ): PinChangeResult =
        try {
            val invalid = validateNewPin(new, repeat)
            when {
                sessionActive() -> PinChangeResult.SessionActive
                invalid != null -> PinChangeResult.Invalid(invalid)
                else -> checkCurrent(current) ?: write(new.copyOf())
            }
        } finally {
            wipe(current, new, repeat)
        }

    fun remove(current: CharArray): PinChangeResult =
        try {
            when {
                sessionActive() -> PinChangeResult.SessionActive
                else -> checkCurrent(current) ?: clear()
            }
        } finally {
            wipe(current)
        }

    /** Null means the current PIN was verified. */
    private fun checkCurrent(current: CharArray): PinChangeResult? {
        val stored = pins.state()
        return when {
            stored == PinState.Absent -> PinChangeResult.NoPin
            stored !is PinState.Present -> PinChangeResult.NeedsRecovery
            else ->
                when (val attempt = lockout.tryBeginAttempt()) {
                    is AttemptResult.Blocked ->
                        PinChangeResult.Blocked(if (attempt.error == null) attempt.remainingMillis else 0)
                    AttemptResult.Allowed ->
                        when {
                            !verifier.verify(current.copyOf(), stored.pin) -> PinChangeResult.WrongPin
                            runCatching { lockout.recordSuccess() }.isFailure -> PinChangeResult.Blocked(0)
                            else -> null
                        }
                }
        }
    }

    private fun write(pin: CharArray): PinChangeResult =
        try {
            secret.write(hasher.hash(pin).serialize().toByteArray(Charsets.UTF_8))
            PinChangeResult.Changed
        } catch (_: IOException) {
            PinChangeResult.WriteFailed
        }

    private fun clear(): PinChangeResult =
        try {
            secret.clear()
            PinChangeResult.Removed
        } catch (_: IOException) {
            PinChangeResult.WriteFailed
        }

    private fun wipe(vararg arrays: CharArray) = arrays.forEach { it.fill('\u0000') }
}

internal fun pinChangeMessage(result: PinChangeResult): String =
    when (result) {
        PinChangeResult.Changed -> "PIN changed."
        PinChangeResult.Removed -> "PIN removed."
        PinChangeResult.WrongPin -> "That is not the current PIN."
        is PinChangeResult.Blocked ->
            if (result.remainingMillis > 0) {
                "Too many attempts. Try again in ${secondsCeil(result.remainingMillis)} s."
            } else {
                "The PIN cannot be checked right now. Try again later."
            }
        PinChangeResult.SessionActive -> "The PIN cannot be changed during a focus session."
        PinChangeResult.NoPin -> "No partner PIN is set."
        PinChangeResult.NeedsRecovery ->
            "The stored PIN is unreadable and cannot be checked. Partner Lock stays unavailable until " +
                "Anchor's data is cleared in Android settings."
        PinChangeResult.WriteFailed -> "Could not save the change. Try again."
        is PinChangeResult.Invalid -> pinMessage(result.reason)
    }

private const val MILLIS_PER_SECOND = 1000L

private fun secondsCeil(millis: Long) = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
