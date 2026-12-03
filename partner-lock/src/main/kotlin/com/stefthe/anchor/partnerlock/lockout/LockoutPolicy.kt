package com.stefthe.anchor.partnerlock.lockout

import com.stefthe.anchor.core.Clock

/**
 * Persisted lockout state. Both deadlines are kept so the policy can survive a reboot
 * (elapsed counter resets) and a wall-clock change. [savedElapsedMillis] is the elapsed
 * reading when the state was last written; a lower reading later means a reboot.
 */
data class LockoutState(
    val failedAttempts: Int = 0,
    val blockedUntilWallMillis: Long = 0,
    val blockedUntilElapsedMillis: Long = 0,
    val savedElapsedMillis: Long = 0,
)

/** Persistence for [LockoutState]. Implemented on Android later; tests use an in-memory fake. */
interface LockoutStore {
    fun load(): LockoutState

    fun save(state: LockoutState)
}

/**
 * Decides whether a PIN attempt is allowed and what a failure costs. See "Lockout policy"
 * in docs/partner-lock.md for the clock-tamper rules.
 */
class LockoutPolicy(
    private val store: LockoutStore,
    private val clock: Clock,
    private val freeAttempts: Int = DEFAULT_FREE_ATTEMPTS,
    private val backoffMillis: List<Long> = DEFAULT_BACKOFF_MILLIS,
) {
    /** Milliseconds until the next attempt is allowed; 0 means allowed now. */
    fun remainingBlockMillis(): Long {
        val state = store.load()
        val elapsed = clock.elapsedMillis()
        return when {
            state.blockedUntilWallMillis == 0L -> 0
            elapsed >= state.savedElapsedMillis ->
                (state.blockedUntilElapsedMillis - elapsed).coerceAtLeast(0)
            else -> {
                // Reboot: elapsed counter restarted, so only the wall deadline survives.
                val remaining = (state.blockedUntilWallMillis - clock.nowMillis()).coerceAtLeast(0)
                store.save(state.withBlock(remaining))
                remaining
            }
        }
    }

    /**
     * Records a wrong attempt and returns the resulting block in milliseconds (0 if still
     * within the free attempts). While blocked the attempt is rejected and not counted.
     */
    fun recordFailure(): Long {
        val blocked = remainingBlockMillis()
        if (blocked > 0) return blocked
        val state = store.load()
        val failures = state.failedAttempts + 1
        val step = failures - freeAttempts - 1
        val duration = if (step < 0) 0L else backoffMillis[step.coerceAtMost(backoffMillis.lastIndex)]
        val next = state.copy(failedAttempts = failures).withBlock(duration)
        store.save(if (duration == 0L) next.copy(blockedUntilWallMillis = 0) else next)
        return duration
    }

    fun recordSuccess() = store.save(LockoutState())

    private fun LockoutState.withBlock(duration: Long): LockoutState {
        val elapsed = clock.elapsedMillis()
        return copy(
            blockedUntilWallMillis = clock.nowMillis() + duration,
            blockedUntilElapsedMillis = elapsed + duration,
            savedElapsedMillis = elapsed,
        )
    }

    companion object {
        const val DEFAULT_FREE_ATTEMPTS = 3
        val DEFAULT_BACKOFF_MILLIS = listOf(30_000L, 300_000L, 3_600_000L)
    }
}
