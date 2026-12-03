package com.stefthe.anchor.core

enum class SessionState { Idle, Active, EndedEarly, Completed }

/** Gate for ending a session early (e.g. a partner lock). Core knows nothing about how it decides. */
fun interface EarlyEndPolicy {
    fun allowEarlyEnd(): Boolean
}

/**
 * Plain persistable form of a session. [startedAtMillis] is wall-clock time, informational only.
 * Progress is carried as [consumedMillis] (elapsed time used up at save), with the clock readings
 * at save ([savedElapsedMillis], [savedWallMillis]) so [Session.restore] can tell a reboot from a
 * plain process restart. See "Session timing" in docs/architecture.md.
 */
data class SessionSnapshot(
    val state: SessionState,
    val startedAtMillis: Long,
    val durationMillis: Long,
    val consumedMillis: Long,
    val savedElapsedMillis: Long,
    val savedWallMillis: Long,
)

/**
 * A focus session. Timing uses the monotonic clock only, so wall-clock changes cannot shorten it.
 *
 * Thread safety: every member is `@Synchronized` on the instance (the blocking service reads it
 * while the UI mutates it). The [EarlyEndPolicy] runs while the lock is held, so it must not call
 * back into this session from another thread.
 */
class Session private constructor(
    private val clock: Clock,
    private var current: SessionState,
    private var startedElapsed: Long,
    private var startedWall: Long,
    private var duration: Long,
) {
    constructor(clock: Clock) : this(clock, SessionState.Idle, 0, 0, 0)

    val state: SessionState
        @Synchronized get() {
            if (current == SessionState.Active && consumed() >= duration) {
                current = SessionState.Completed
            }
            return current
        }

    private fun consumed() = (clock.elapsedMillis() - startedElapsed).coerceAtLeast(0)

    @Synchronized
    fun remainingMillis(): Long {
        if (state != SessionState.Active) return 0
        return duration - consumed()
    }

    /** Returns false if a session is already active or [durationMillis] is not positive. */
    @Synchronized
    fun start(durationMillis: Long): Boolean {
        if (durationMillis <= 0 || state == SessionState.Active) return false
        current = SessionState.Active
        startedElapsed = clock.elapsedMillis()
        startedWall = clock.nowMillis()
        duration = durationMillis
        return true
    }

    /** Ends an active session if [policy] allows; the policy is only asked when active. */
    @Synchronized
    fun endEarly(policy: EarlyEndPolicy): Boolean {
        if (state != SessionState.Active || !policy.allowEarlyEnd()) return false
        current = SessionState.EndedEarly
        return true
    }

    @Synchronized
    fun snapshot(): SessionSnapshot? {
        val s = state
        if (s == SessionState.Idle) return null
        val used = if (s == SessionState.Active) consumed() else 0
        return SessionSnapshot(s, startedWall, duration, used, clock.elapsedMillis(), clock.nowMillis())
    }

    companion object {
        /**
         * Rebuilds a session after process death; null means idle. Same boot (elapsed not below the
         * saved reading): elapsed time is authoritative, wall changes are ignored. Reboot detected
         * (elapsed below saved): credit the wall time since save only when it moved forward;
         * a wall clock set back credits nothing, so the session is never shortened by a clock change
         * except by a forward jump we cannot distinguish from real downtime.
         */
        fun restore(
            clock: Clock,
            snapshot: SessionSnapshot?,
        ): Session =
            when (snapshot?.state) {
                null -> Session(clock)
                SessionState.Active -> restoreActive(clock, snapshot)
                else -> Session(clock, snapshot.state, 0, snapshot.startedAtMillis, snapshot.durationMillis)
            }

        private fun restoreActive(
            clock: Clock,
            snapshot: SessionSnapshot,
        ): Session {
            val elapsed = clock.elapsedMillis()
            val since =
                if (elapsed >= snapshot.savedElapsedMillis) {
                    elapsed - snapshot.savedElapsedMillis
                } else {
                    (clock.nowMillis() - snapshot.savedWallMillis).coerceAtLeast(0)
                }
            val limit = snapshot.durationMillis.coerceAtLeast(0)
            val used = snapshot.consumedMillis.coerceIn(0, limit) + since.coerceIn(0, limit)
            val started = elapsed - used
            return Session(clock, SessionState.Active, started, snapshot.startedAtMillis, snapshot.durationMillis)
        }
    }
}
