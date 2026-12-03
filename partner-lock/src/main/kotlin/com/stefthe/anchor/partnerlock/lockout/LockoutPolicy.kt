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

/**
 * Persistence for [LockoutState]. Implemented on Android later; tests use an in-memory fake.
 * [load] must return the last saved state, or [LockoutState] only when nothing was ever saved;
 * on corruption it must throw rather than return a fresh state (that would reset the lockout).
 */
interface LockoutStore {
    fun load(): LockoutState

    fun save(state: LockoutState)
}

/** Outcome of [LockoutPolicy.tryBeginAttempt]. Anything but [Allowed] means the PIN must not be checked. */
sealed interface AttemptResult {
    data object Allowed : AttemptResult

    /** Blocked for [remainingMillis], or because the store/policy failed ([error] set, [remainingMillis] 0). */
    data class Blocked(
        val remainingMillis: Long,
        val error: Throwable? = null,
    ) : AttemptResult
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
    init {
        require(freeAttempts >= 0) { "freeAttempts must be >= 0" }
        require(backoffMillis.isNotEmpty()) { "backoffMillis must not be empty" }
        require(backoffMillis.all { it > 0 }) { "backoffMillis entries must be > 0" }
    }

    /**
     * Fail-closed form of [beginAttempt]: any exception from the store or the policy yields
     * [AttemptResult.Blocked] instead of propagating, so a caller cannot fail open by catching.
     */
    fun tryBeginAttempt(): AttemptResult =
        runCatching { beginAttempt() }.fold(
            onSuccess = { if (it > 0) AttemptResult.Blocked(it) else AttemptResult.Allowed },
            onFailure = { AttemptResult.Blocked(0, it) },
        )

    /** Milliseconds until the next attempt is allowed; 0 means allowed now. */
    fun remainingBlockMillis(): Long = synchronized(LOCK) { remainingLocked() }

    /**
     * Persisted count of failed attempts since the last success. Read-only. Fails closed:
     * [Int.MAX_VALUE] if the store cannot be read, so callers never over-report attempts left.
     */
    fun failedAttempts(): Int =
        runCatching { synchronized(LOCK) { store.load().failedAttempts.coerceAtLeast(0) } }
            .getOrDefault(Int.MAX_VALUE)

    /** Free (unblocked) attempts left before the next wrong PIN starts a block; 0 on any load error. */
    fun remainingFreeAttempts(): Int = (freeAttempts - failedAttempts().toLong()).coerceAtLeast(0).toInt()

    private fun remainingLocked(): Long {
        val state = store.load()
        val elapsed = clock.elapsedMillis()
        return when {
            state.blockedUntilWallMillis == 0L -> 0
            elapsed >= state.savedElapsedMillis ->
                (state.blockedUntilElapsedMillis - elapsed).coerceAtLeast(0)
            else -> {
                // Reboot: elapsed counter restarted, so only the wall deadline survives.
                // Capped at the original block so a wrong wall clock cannot lock out for years.
                // A negative original means corrupt state: cap at the longest block, never throw.
                val original =
                    (state.blockedUntilElapsedMillis - state.savedElapsedMillis)
                        .takeIf { it >= 0 } ?: backoffMillis.max()
                val remaining = (state.blockedUntilWallMillis - clock.nowMillis()).coerceIn(0, original)
                store.save(state.withBlock(remaining))
                remaining
            }
        }
    }

    /**
     * Call before comparing the PIN. If blocked, returns the remaining block and the attempt is
     * rejected without being counted. Otherwise the attempt is counted and persisted now (so
     * killing the process cannot skip it), any resulting block starts, and 0 is returned.
     * Call [recordSuccess] if the PIN was right. Throws if the store does; see [tryBeginAttempt].
     */
    fun beginAttempt(): Long =
        synchronized(LOCK) {
            val blocked = remainingLocked()
            if (blocked > 0) return blocked
            val state = store.load()
            val failures = state.failedAttempts.coerceIn(0, Int.MAX_VALUE - 1) + 1
            val step = failures - freeAttempts - 1
            val duration = if (step < 0) 0L else backoffMillis[step.coerceAtMost(backoffMillis.lastIndex)]
            store.save(state.copy(failedAttempts = failures).withBlock(duration))
            0
        }

    /** Correct PIN: clears the count and any block. */
    fun recordSuccess() = synchronized(LOCK) { store.save(LockoutState()) }

    private fun LockoutState.withBlock(duration: Long): LockoutState {
        val elapsed = clock.elapsedMillis()
        return copy(
            blockedUntilWallMillis = clock.nowMillis() + duration,
            blockedUntilElapsedMillis = elapsed + duration,
            savedElapsedMillis = elapsed,
        )
    }

    companion object {
        // ponytail: one process-wide lock covers every instance (activity + service share a process);
        // cross-process safety needs an atomic update on the store itself.
        private val LOCK = Any()

        const val DEFAULT_FREE_ATTEMPTS = 3
        val DEFAULT_BACKOFF_MILLIS = listOf(30_000L, 300_000L, 3_600_000L)
    }
}
