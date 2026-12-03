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
 * Thread safety: state is guarded by the instance lock (the blocking service reads it while the UI
 * mutates it). [endEarly] does NOT hold the lock while the [EarlyEndPolicy] runs, so a slow policy
 * never stalls readers; it re-validates afterwards and only ends the very session it asked about.
 */
class Session private constructor(
    private val clock: Clock,
    private var current: SessionState,
    private var startedElapsed: Long,
    private var startedWall: Long,
    private var duration: Long,
) {
    /** Bumped on every start/end so [endEarly] can tell the session it asked about from a later one. */
    private var generation = 0L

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
        generation++
        current = SessionState.Active
        startedElapsed = clock.elapsedMillis()
        startedWall = clock.nowMillis()
        duration = durationMillis
        return true
    }

    /**
     * Ends an active session if [policy] allows; the policy is only asked when active and runs
     * outside the lock. If the session completed, ended or was restarted while the policy ran, the
     * answer no longer applies and this returns false (never ends a different session, never
     * double-ends).
     * Note: concurrent calls each run the policy, and false after an approving policy means the
     * session changed meanwhile, not that the policy denied.
     */
    fun endEarly(policy: EarlyEndPolicy): Boolean {
        val asked = synchronized(this) { if (state == SessionState.Active) generation else null }
        return asked != null && policy.allowEarlyEnd() && endIfStill(asked)
    }

    @Synchronized
    private fun endIfStill(asked: Long): Boolean {
        val same = state == SessionState.Active && generation == asked
        if (same) {
            generation++
            current = SessionState.EndedEarly
        }
        return same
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
         *
         * Fail closed on a corrupt Active snapshot (negative or oversized [SessionSnapshot.consumedMillis],
         * negative saved readings): restore as Active with the full duration, never as Completed.
         * An Active snapshot with `durationMillis <= 0` has no recoverable duration and is rejected
         * with [IllegalArgumentException]; the persistence layer must catch it and decide (it must
         * not treat it as "no session").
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
            require(snapshot.durationMillis > 0) { "corrupt snapshot: non-positive duration" }
            val elapsed = clock.elapsedMillis()
            val corrupt =
                snapshot.consumedMillis !in 0..snapshot.durationMillis ||
                    snapshot.savedElapsedMillis < 0 ||
                    snapshot.savedWallMillis < 0
            val since =
                when {
                    corrupt -> 0
                    elapsed >= snapshot.savedElapsedMillis -> elapsed - snapshot.savedElapsedMillis
                    else -> (clock.nowMillis() - snapshot.savedWallMillis).coerceAtLeast(0)
                }
            val limit = snapshot.durationMillis
            val used = (if (corrupt) 0 else snapshot.consumedMillis) + since.coerceIn(0, limit)
            val started = elapsed - used
            return Session(clock, SessionState.Active, started, snapshot.startedAtMillis, snapshot.durationMillis)
        }
    }
}
