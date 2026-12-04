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
    val bootId: Long? = null,
    val rebootCreditUsedMillis: Long = 0,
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
    private val bootIds: BootIdProvider = BootIdProvider.Unavailable,
    private val rebootWallCreditMillis: Long = DEFAULT_REBOOT_WALL_CREDIT_MILLIS,
) {
    init {
        require(freeAttempts >= 0) { "freeAttempts must be >= 0" }
        require(backoffMillis.isNotEmpty()) { "backoffMillis must not be empty" }
        require(backoffMillis.all { it > 0 }) { "backoffMillis entries must be > 0" }
        require(rebootWallCreditMillis >= 0) { "rebootWallCreditMillis must be >= 0" }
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

    private fun currentBootId(): Long? = runCatching { bootIds.current() }.getOrNull()

    private fun remainingLocked(): Long {
        val state = store.load()
        if (state.blockedUntilWallMillis == 0L) return 0
        val elapsed = clock.elapsedMillis()
        val boot = currentBootId()
        val saved = state.bootId
        // With both ids known the boot id decides; otherwise a lower elapsed reading means a reboot.
        val rebooted = if (saved != null && boot != null) saved != boot else elapsed < state.savedElapsedMillis
        // The block length as granted. A negative value means corrupt state: cap at the longest block, never throw.
        val original =
            (state.blockedUntilElapsedMillis - state.savedElapsedMillis)
                .takeIf { it >= 0 } ?: backoffMillis.max()
        if (!rebooted && saved == null && boot != null) store.save(state.copy(bootId = boot))
        val sameBoot = (state.blockedUntilElapsedMillis - elapsed).coerceAtLeast(0)
        return when {
            rebooted -> afterReboot(state, elapsed, boot, original)
            // Anchored: the id says same boot, so elapsed going backwards is corrupt; never exceed the grant.
            saved != null -> sameBoot.coerceAtMost(original)
            else -> sameBoot
        }
    }

    private fun afterReboot(
        state: LockoutState,
        elapsed: Long,
        boot: Long?,
        original: Long,
    ): Long {
        // Elapsed counter restarted, so only the wall deadline survives. Capped at the original
        // block so a wrong wall clock cannot lock out for years.
        val wallRemaining = (state.blockedUntilWallMillis - clock.nowMillis()).coerceIn(0, original)
        // Anchored: the wall clock is untrusted after a reboot, so credit at most the uptime since boot
        // plus a bounded allowance for the time powered off. A forward jump cannot buy more.
        // If elapsed did not restart (stale or flapping id, no real reboot) only the time since the save counts.
        val uptime = if (elapsed >= state.savedElapsedMillis) elapsed - state.savedElapsedMillis else elapsed
        val allowance = (rebootWallCreditMillis - state.rebootCreditUsedMillis).coerceAtLeast(0)
        val floor = original - uptime.coerceAtLeast(0) - allowance
        val remaining = (if (state.bootId == null) wallRemaining else maxOf(wallRemaining, floor)).coerceIn(0, original)
        // Allowance is per block, not per reboot: what this reboot used is spent for good, so cycling
        // reboots with a forward clock cannot drain the block.
        val used = (original - remaining - uptime.coerceAtLeast(0)).coerceIn(0, allowance)
        val spent = if (state.bootId == null) state.rebootCreditUsedMillis else state.rebootCreditUsedMillis + used
        store.save(state.copy(rebootCreditUsedMillis = spent).withBlock(remaining, boot))
        return remaining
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
            val next = state.copy(failedAttempts = failures, rebootCreditUsedMillis = 0)
            store.save(next.withBlock(duration, currentBootId()))
            0
        }

    /** Correct PIN: clears the count and any block. */
    fun recordSuccess() = synchronized(LOCK) { store.save(LockoutState()) }

    private fun LockoutState.withBlock(
        duration: Long,
        boot: Long?,
    ): LockoutState {
        val elapsed = clock.elapsedMillis()
        return copy(
            blockedUntilWallMillis = clock.nowMillis() + duration,
            blockedUntilElapsedMillis = elapsed + duration,
            savedElapsedMillis = elapsed,
            // An unreadable id keeps the last known anchor, so a flaky provider cannot erase it.
            bootId = boot ?: bootId,
        )
    }

    companion object {
        // ponytail: one process-wide lock covers every instance (activity + service share a process);
        // cross-process safety needs an atomic update on the store itself.
        private val LOCK = Any()

        const val DEFAULT_FREE_ATTEMPTS = 3
        const val DEFAULT_REBOOT_WALL_CREDIT_MILLIS = 300_000L
        val DEFAULT_BACKOFF_MILLIS = listOf(30_000L, 300_000L, 3_600_000L)
    }
}
