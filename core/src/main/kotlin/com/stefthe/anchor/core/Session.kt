package com.stefthe.anchor.core

enum class SessionState { Idle, Active, EndedEarly, Completed }

/** Gate for ending a session early (e.g. a partner lock). Core knows nothing about how it decides. */
fun interface EarlyEndPolicy {
    fun allowEarlyEnd(): Boolean
}

/** Plain persistable form of a session. [startedAtMillis] is wall-clock time. */
data class SessionSnapshot(
    val state: SessionState,
    val startedAtMillis: Long,
    val durationMillis: Long,
)

class Session private constructor(
    private val clock: Clock,
    private var current: SessionState,
    private var startedElapsed: Long,
    private var startedWall: Long,
    private var duration: Long,
) {
    constructor(clock: Clock) : this(clock, SessionState.Idle, 0, 0, 0)

    val state: SessionState
        get() {
            if (current == SessionState.Active && clock.elapsedMillis() - startedElapsed >= duration) {
                current = SessionState.Completed
            }
            return current
        }

    fun remainingMillis(): Long {
        if (state != SessionState.Active) return 0
        return duration - (clock.elapsedMillis() - startedElapsed)
    }

    /** Returns false if a session is already active or [durationMillis] is not positive. */
    fun start(durationMillis: Long): Boolean {
        if (durationMillis <= 0 || state == SessionState.Active) return false
        current = SessionState.Active
        startedElapsed = clock.elapsedMillis()
        startedWall = clock.nowMillis()
        duration = durationMillis
        return true
    }

    /** Ends an active session if [policy] allows; the policy is only asked when active. */
    fun endEarly(policy: EarlyEndPolicy): Boolean {
        if (state != SessionState.Active || !policy.allowEarlyEnd()) return false
        current = SessionState.EndedEarly
        return true
    }

    fun snapshot(): SessionSnapshot? {
        val s = state
        return if (s == SessionState.Idle) null else SessionSnapshot(s, startedWall, duration)
    }

    companion object {
        /** Rebuilds a session after process death using wall-clock time; null means idle. */
        fun restore(
            clock: Clock,
            snapshot: SessionSnapshot?,
        ): Session {
            val passed = ((snapshot?.let { clock.nowMillis() - it.startedAtMillis }) ?: 0).coerceAtLeast(0)
            return when (snapshot?.state) {
                null -> Session(clock)
                SessionState.Active ->
                    Session(
                        clock,
                        SessionState.Active,
                        clock.elapsedMillis() - passed,
                        clock.nowMillis() - passed,
                        snapshot.durationMillis,
                    )
                else -> Session(clock, snapshot.state, 0, snapshot.startedAtMillis, snapshot.durationMillis)
            }
        }
    }
}
