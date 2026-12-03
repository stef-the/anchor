package com.stefthe.anchor.app

import com.stefthe.anchor.blocking.BlockingConfig
import com.stefthe.anchor.blocking.EarlyEndController
import com.stefthe.anchor.core.Clock
import com.stefthe.anchor.core.Session
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.lockout.LockoutState
import com.stefthe.anchor.partnerlock.lockout.LockoutStore
import com.stefthe.anchor.partnerlock.pin.StoredPin
import java.io.IOException

enum class StartResult { Started, AlreadyActive, NothingToBlock, NoPin, PinUnreadable, StoreError }

enum class RestoreResult { Idle, Resumed, Corrupt }

private class MemoryLockout : LockoutStore {
    private var state = LockoutState()

    override fun load() = state

    override fun save(state: LockoutState) {
        this.state = state
    }
}

private const val MILLIS_PER_MINUTE = 60_000L

data class SessionStatus(
    val remainingMillis: Long,
    val locked: Boolean,
) {
    val minutesLeft: Long get() = (remainingMillis + MILLIS_PER_MINUTE - 1) / MILLIS_PER_MINUTE
}

/**
 * Owns the live session and keeps the blocking runtime in step with it. [install] receives the
 * [BlockingConfig] on start/resume and null once the session is over. A locked session is only
 * started when its whole config (PIN present, lockout state readable, record persisted) can be built;
 * the early-end controller then re-reads the PIN on every attempt and treats an unreadable one as
 * "no PIN", so it never ends the session.
 */
class SessionRuntime(
    private val clock: Clock,
    private val pins: PinStore,
    private val lockout: LockoutStore,
    private val sessions: SessionStore,
    private val install: (BlockingConfig?) -> Unit,
) {
    private var session: Session? = null
    private var locked = false

    /** Call once per process start: resumes a persisted session, or clears stale state. */
    @Synchronized
    fun restore(): RestoreResult =
        when (val loaded = sessions.load()) {
            SessionLoad.None -> RestoreResult.Idle.also { install(null) }
            SessionLoad.Corrupt -> RestoreResult.Corrupt.also { install(null) }
            is SessionLoad.Found -> {
                val r = loaded.record
                val restored = Session.restore(clock, r.snapshot)
                if (restored.state == SessionState.Active) {
                    activate(restored, r.blockList, r.partnerLock)
                    RestoreResult.Resumed
                } else {
                    finish()
                    RestoreResult.Idle
                }
            }
        }

    @Synchronized
    fun isActive(): Boolean {
        val active = session?.state == SessionState.Active
        if (!active && session != null) finish()
        return active
    }

    /** Null when no session is active. */
    @Synchronized
    fun status(): SessionStatus? = session?.takeIf { isActive() }?.let { SessionStatus(it.remainingMillis(), locked) }

    @Synchronized
    fun start(
        blockList: Set<String>,
        minutes: Int,
        partnerLock: Boolean,
    ): StartResult {
        val refusal =
            when {
                isActive() -> StartResult.AlreadyActive
                blockList.isEmpty() -> StartResult.NothingToBlock
                partnerLock -> lockRefusal()
                else -> null
            }
        return refusal ?: begin(blockList, minutes, partnerLock)
    }

    private fun lockRefusal(): StartResult? =
        when {
            pins.state() == PinState.Absent -> StartResult.NoPin
            pins.state() !is PinState.Present -> StartResult.PinUnreadable
            runCatching { lockout.load() }.isFailure -> StartResult.StoreError
            else -> null
        }

    private fun begin(
        blockList: Set<String>,
        minutes: Int,
        partnerLock: Boolean,
    ): StartResult {
        val fresh = Session(clock)
        check(fresh.start(minutes * MILLIS_PER_MINUTE)) { "fresh session must start" }
        val record = SessionRecord(checkNotNull(fresh.snapshot()), blockList, partnerLock)
        return try {
            sessions.save(record)
            activate(fresh, blockList, partnerLock)
            StartResult.Started
        } catch (_: IOException) {
            finish()
            StartResult.StoreError
        }
    }

    /** Ends an unlocked session from the app. Refused (false) when the session is locked or not active. */
    @Synchronized
    fun endUnlocked(): Boolean {
        val s = session
        val ended = s != null && !locked && s.endEarly { true }
        if (ended) finish()
        return ended
    }

    private fun activate(
        s: Session,
        blockList: Set<String>,
        partnerLock: Boolean,
    ) {
        session = s
        locked = partnerLock
        install(BlockingConfig(s, blockList, controllerFor(s, partnerLock)))
    }

    private fun controllerFor(
        s: Session,
        partnerLock: Boolean,
    ): EarlyEndController =
        if (partnerLock) {
            EarlyEndController(
                s,
                LockoutPolicy(lockout, clock),
                storedPin = { (pins.state() as? PinState.Present)?.pin },
                onEnded = ::finish,
            )
        } else {
            // Partner Lock off: no PIN to check, so any entry ends the session. Throwaway lockout state.
            EarlyEndController(
                s,
                LockoutPolicy(MemoryLockout(), clock),
                storedPin = { NO_PIN },
                verify = { _, _ -> true },
                onEnded = ::finish,
            )
        }

    @Synchronized
    private fun finish() {
        session = null
        locked = false
        install(null)
        runCatching { sessions.clear() }
    }

    private companion object {
        val NO_PIN = StoredPin("none", 1, ByteArray(0), ByteArray(0))
    }
}
