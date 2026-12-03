package com.stefthe.anchor.app

import com.stefthe.anchor.core.Clock
import com.stefthe.anchor.core.Session

/**
 * Start-session form state. [start] creates a [Session]; actual blocking is wired later: the
 * caller (future foreground service) should take the returned [Session] and begin enforcing the
 * block list while it is Active.
 */
class StartSessionState(
    private val clock: Clock,
    val partnerPinSet: Boolean,
) {
    var minutes: Int = DEFAULT_MINUTES
        private set
    var partnerLock: Boolean = false
        private set

    fun setMinutes(value: Int) {
        minutes = value.coerceIn(MIN_MINUTES, MAX_MINUTES)
    }

    /** Ignored (stays off) unless a partner PIN has been set up. */
    fun setPartnerLock(on: Boolean) {
        partnerLock = on && partnerPinSet
    }

    /** Null if nothing is selected to block. */
    fun start(blockedPackages: Set<String>): StartedSession? {
        if (blockedPackages.isEmpty()) return null
        val session = Session(clock)
        check(session.start(minutes * MILLIS_PER_MINUTE)) { "fresh session must start" }
        return StartedSession(session, blockedPackages, partnerLock)
    }

    companion object {
        const val MIN_MINUTES = 5
        const val MAX_MINUTES = 240
        const val DEFAULT_MINUTES = 25
        private const val MILLIS_PER_MINUTE = 60_000L
    }
}

data class StartedSession(
    val session: Session,
    val blockedPackages: Set<String>,
    val partnerLock: Boolean,
)
