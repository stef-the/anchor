package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.Session
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.lockout.AttemptResult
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

    /** The plain end path was used on a Partner Lock session; refused, nothing ended. */
    data object LockRequired : EarlyEndResult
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
    private val onEnded: () -> Unit = {},
    /** Whether the session was started with Partner Lock. Defaults to true so an unknown mode fails closed. */
    val partnerLock: Boolean = true,
) {
    /** Milliseconds until another attempt is allowed; 0 means allowed now. Unreadable state reads as blocked. */
    fun blockedForMillis(): Long = runCatching { lockout.remainingBlockMillis() }.getOrDefault(UNREADABLE_BLOCK_MILLIS)

    /** Free attempts left before the next wrong PIN starts a timed block. */
    fun remainingFreeAttempts(): Int = runCatching { lockout.remainingFreeAttempts() }.getOrDefault(0)

    /** Takes ownership of [pin]: it is zeroed before this returns. */
    fun attempt(pin: CharArray): EarlyEndResult =
        try {
            attemptWith(pin)
        } finally {
            pin.fill('\u0000')
        }

    /** Ends a session that has no Partner Lock, with no PIN. Refused (fails closed) for a locked controller. */
    fun endWithoutPin(): EarlyEndResult =
        when {
            partnerLock -> EarlyEndResult.LockRequired
            session.endEarly { true } -> EarlyEndResult.Ended.also { onEnded() }
            else -> EarlyEndResult.NotActive
        }

    private fun attemptWith(pin: CharArray): EarlyEndResult {
        val stored = storedPin()
        val blocked = blockedForMillis()
        return when {
            session.state != SessionState.Active -> EarlyEndResult.NotActive
            stored == null -> EarlyEndResult.NoPinSet
            blocked > 0 -> EarlyEndResult.Blocked(blocked)
            else -> {
                when (val begun = lockout.tryBeginAttempt()) {
                    is AttemptResult.Blocked ->
                        EarlyEndResult.Blocked(
                            if (begun.error == null) begun.remainingMillis else UNREADABLE_BLOCK_MILLIS,
                        )
                    AttemptResult.Allowed ->
                        if (verify(pin, stored)) succeed() else EarlyEndResult.Wrong(blockedForMillis())
                }
            }
        }
    }

    private fun succeed(): EarlyEndResult {
        // The PIN was right: a failed counter reset must not keep the session alive.
        runCatching { lockout.recordSuccess() }
        return if (session.endEarly { true }) EarlyEndResult.Ended.also { onEnded() } else EarlyEndResult.NotActive
    }

    private companion object {
        const val UNREADABLE_BLOCK_MILLIS = 60_000L
    }
}
