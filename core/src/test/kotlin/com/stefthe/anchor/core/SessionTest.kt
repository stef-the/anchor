package com.stefthe.anchor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {
    private val clock = FakeClock(elapsedMillis = 1_000, nowMillis = 5_000_000)
    private val session = Session(clock)

    @Test
    fun startsIdle() {
        assertEquals(SessionState.Idle, session.state)
        assertEquals(0L, session.remainingMillis())
        assertNull(session.snapshot())
    }

    @Test
    fun startMakesActiveWithFullRemaining() {
        assertTrue(session.start(60_000))
        assertEquals(SessionState.Active, session.state)
        assertEquals(60_000L, session.remainingMillis())
    }

    @Test
    fun startRejectsNonPositiveDuration() {
        assertFalse(session.start(0))
        assertEquals(SessionState.Idle, session.state)
    }

    @Test
    fun doubleStartRejectedAndKeepsOriginal() {
        session.start(60_000)
        clock.advance(10_000)
        assertFalse(session.start(5_000))
        assertEquals(50_000L, session.remainingMillis())
    }

    @Test
    fun tickToCompletion() {
        session.start(60_000)
        clock.advance(59_999)
        assertEquals(SessionState.Active, session.state)
        assertEquals(1L, session.remainingMillis())
        clock.advance(1)
        assertEquals(SessionState.Completed, session.state)
        assertEquals(0L, session.remainingMillis())
    }

    @Test
    fun endEarlyAllowed() {
        session.start(60_000)
        assertTrue(session.endEarly { true })
        assertEquals(SessionState.EndedEarly, session.state)
        assertEquals(0L, session.remainingMillis())
    }

    @Test
    fun endEarlyDeniedStaysActive() {
        session.start(60_000)
        assertFalse(session.endEarly { false })
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun endEarlyWhenNotActiveRejectedWithoutAskingPolicy() {
        var asked = false
        assertFalse(
            session.endEarly {
                asked = true
                true
            },
        )
        assertFalse(asked)
    }

    @Test
    fun endEarlyAfterExpiryRejectedAsCompleted() {
        session.start(1_000)
        clock.advance(1_000)
        assertFalse(session.endEarly { true })
        assertEquals(SessionState.Completed, session.state)
    }

    @Test
    fun canStartAgainAfterEnd() {
        session.start(1_000)
        clock.advance(1_000)
        assertTrue(session.start(2_000))
        assertEquals(2_000L, session.remainingMillis())
    }

    @Test
    fun snapshotOfActiveSession() {
        session.start(60_000)
        assertEquals(SessionSnapshot(SessionState.Active, 5_000_000, 60_000), session.snapshot())
    }

    @Test
    fun restoreActive() {
        val snap = SessionSnapshot(SessionState.Active, startedAtMillis = 5_000_000, durationMillis = 60_000)
        val newClock = FakeClock(elapsedMillis = 77, nowMillis = 5_020_000)
        val restored = Session.restore(newClock, snap)
        assertEquals(SessionState.Active, restored.state)
        assertEquals(40_000L, restored.remainingMillis())
        newClock.advance(40_000)
        assertEquals(SessionState.Completed, restored.state)
    }

    @Test
    fun restoreExpiredBecomesCompleted() {
        val snap = SessionSnapshot(SessionState.Active, 5_000_000, 60_000)
        val restored = Session.restore(FakeClock(0, 6_000_000), snap)
        assertEquals(SessionState.Completed, restored.state)
    }

    @Test
    fun restoreWallClockWentBackwardsKeepsFullDuration() {
        val snap = SessionSnapshot(SessionState.Active, 5_000_000, 60_000)
        val restored = Session.restore(FakeClock(0, 4_000_000), snap)
        assertEquals(60_000L, restored.remainingMillis())
    }

    @Test
    fun restoreThenSnapshotThenRestoreAfterClockWentBackwards() {
        val snap = SessionSnapshot(SessionState.Active, 5_000_000, 60_000)
        val first = Session.restore(FakeClock(0, 4_000_000), snap)
        val second = Session.restore(FakeClock(0, 4_010_000), first.snapshot())
        assertEquals(50_000L, second.remainingMillis())
    }

    @Test
    fun restoreTerminalAndIdleStates() {
        for (s in listOf(SessionState.EndedEarly, SessionState.Completed, SessionState.Idle)) {
            val restored = Session.restore(clock, SessionSnapshot(s, 0, 1_000))
            assertEquals(s, restored.state)
            assertEquals(0L, restored.remainingMillis())
        }
        assertEquals(SessionState.Idle, Session.restore(clock, null).state)
    }

    @Test
    fun snapshotOfEndedSessionKeepsState() {
        session.start(60_000)
        session.endEarly { true }
        assertEquals(SessionState.EndedEarly, session.snapshot()?.state)
    }

    @Test
    fun fakeClockAdvancesBoth() {
        clock.advance(500)
        assertEquals(1_500L, clock.elapsedMillis())
        assertEquals(5_000_500L, clock.nowMillis())
    }
}
