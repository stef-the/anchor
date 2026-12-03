package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.Session
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.pin.PinVerifier
import com.stefthe.anchor.partnerlock.pin.StoredPin

sealed interface EarlyEndResult {
    data object Ended : EarlyEndResult

    /** Attempt rejected without checking the PIN; not counted. */
    data class Blocked(
        val remainingMillis: Long,
    ) : EarlyEndResult

    /** Wrong PIN. [blockedForMillis] is the block this failure started; 0 while free attempts remain. */
    data class Wrong(
        val blockedForMillis: Long,
    ) : EarlyEndResult

    /** Partner Lock has no PIN configured; fails closed, nothing is counted. */
    data object NoPinSet : EarlyEndResult

    /** No active session to end. */
    data object NotActive : EarlyEndResult
}

/**
 * Orchestrates one end-early attempt. Order matters: a blocked attempt never reaches verify, and
 * the attempt is counted (persisted) before the PIN is compared. The PIN is never kept or logged
 * and the array is wiped before returning on every path.
 */
class EarlyEndController(
    private val session: Session,
    private val lockout: LockoutPolicy,
    private val storedPin: () -> StoredPin?,
    private val verify: (CharArray, StoredPin) -> Boolean = PinVerifier()::verify,
) {
    /** Milliseconds until another attempt is allowed; 0 means allowed now. */
    fun blockedForMillis(): Long = lockout.remainingBlockMillis()

    /** Free attempts left before the next wrong PIN starts a timed block. */
    fun remainingFreeAttempts(): Int = lockout.remainingFreeAttempts()

    /** Takes ownership of [pin]: it is zeroed before this returns. */
    fun attempt(pin: CharArray): EarlyEndResult =
        try {
            attemptWith(pin)
        } finally {
            pin.fill('\u0000')
        }

    private fun attemptWith(pin: CharArray): EarlyEndResult {
        val stored = storedPin()
        val blocked = lockout.remainingBlockMillis()
        return when {
            session.state != SessionState.Active -> EarlyEndResult.NotActive
            stored == null -> EarlyEndResult.NoPinSet
            blocked > 0 -> EarlyEndResult.Blocked(blocked)
            else -> {
                val rejected = lockout.beginAttempt()
                when {
                    rejected > 0 -> EarlyEndResult.Blocked(rejected)
                    verify(pin, stored) -> succeed()
                    else -> EarlyEndResult.Wrong(lockout.remainingBlockMillis())
                }
            }
        }
    }

    private fun succeed(): EarlyEndResult {
        lockout.recordSuccess()
        return if (session.endEarly { true }) EarlyEndResult.Ended else EarlyEndResult.NotActive
    }
}
