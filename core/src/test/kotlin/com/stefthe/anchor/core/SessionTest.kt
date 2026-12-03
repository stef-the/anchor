package com.stefthe.anchor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
        clock.advance(10_000)
        assertEquals(
            SessionSnapshot(SessionState.Active, 5_000_000, 60_000, 10_000, 11_000, 5_010_000),
            session.snapshot(),
        )
    }

    @Test
    fun wallClockForwardDuringSessionDoesNotShrinkRemaining() {
        session.start(60_000)
        clock.setWall(clock.nowMillis() + 86_400_000)
        assertEquals(SessionState.Active, session.state)
        assertEquals(60_000L, session.remainingMillis())
    }

    @Test
    fun wallClockBackDuringSessionDoesNotChangeRemaining() {
        session.start(60_000)
        clock.advance(10_000)
        clock.setWall(clock.nowMillis() - 86_400_000)
        assertEquals(50_000L, session.remainingMillis())
        clock.advanceElapsedOnly(50_000)
        assertEquals(SessionState.Completed, session.state)
    }

    @Test
    fun restoreSameBootIgnoresWallClockForward() {
        session.start(60_000)
        clock.advance(10_000)
        val snap = session.snapshot()
        clock.setWall(clock.nowMillis() + 86_400_000)
        val restored = Session.restore(clock, snap)
        assertEquals(SessionState.Active, restored.state)
        assertEquals(50_000L, restored.remainingMillis())
    }

    @Test
    fun restoreSameBootIgnoresWallClockBack() {
        session.start(60_000)
        val snap = session.snapshot()
        clock.advance(20_000)
        clock.setWall(0)
        assertEquals(40_000L, Session.restore(clock, snap).remainingMillis())
    }

    @Test
    fun restoreAfterRebootCreditsPlausibleWallDowntime() {
        session.start(60_000)
        clock.advance(10_000)
        val snap = session.snapshot()
        val rebooted = FakeClock(elapsedMillis = 500, nowMillis = 5_010_000 + 20_000)
        val restored = Session.restore(rebooted, snap)
        assertEquals(30_000L, restored.remainingMillis())
        rebooted.advance(30_000)
        assertEquals(SessionState.Completed, restored.state)
    }

    @Test
    fun restoreAfterRebootWithWallBackKeepsRemainingUnchanged() {
        session.start(60_000)
        clock.advance(10_000)
        val snap = session.snapshot()
        val restored = Session.restore(FakeClock(elapsedMillis = 500, nowMillis = 1_000), snap)
        assertEquals(SessionState.Active, restored.state)
        assertEquals(50_000L, restored.remainingMillis())
    }

    @Test
    fun restoreAfterRebootWallBackThenAnotherRebootStillNotShortened() {
        session.start(60_000)
        val first = Session.restore(FakeClock(500, 1_000), session.snapshot())
        val second = Session.restore(FakeClock(100, 900), first.snapshot())
        assertEquals(60_000L, second.remainingMillis())
    }

    @Test
    fun restoreAfterRebootCanCompleteOnlyViaForwardWall() {
        session.start(60_000)
        val snap = session.snapshot()
        val restored = Session.restore(FakeClock(elapsedMillis = 5, nowMillis = 5_000_000 + 61_000), snap)
        assertEquals(SessionState.Completed, restored.state)
    }

    @Test
    fun restoreChainKeepsAccumulatedProgress() {
        session.start(60_000)
        clock.advance(10_000)
        val first = Session.restore(FakeClock(7, 5_010_000), session.snapshot())
        assertEquals(50_000L, first.remainingMillis())
        val rebooted = FakeClock(7, 5_010_000)
        val second = Session.restore(rebooted, first.snapshot())
        rebooted.advance(5_000)
        assertEquals(45_000L, Session.restore(rebooted, second.snapshot()).remainingMillis())
    }

    @Test
    fun restoreWithCorruptNegativeConsumedDoesNotExtendSession() {
        val snap = SessionSnapshot(SessionState.Active, 0, 60_000, -5_000, 0, 0)
        assertEquals(60_000L, Session.restore(FakeClock(0, 0), snap).remainingMillis())
    }

    @Test
    fun remainingNeverExceedsDurationIfElapsedGoesBackwards() {
        session.start(60_000)
        clock.setElapsed(0)
        assertEquals(60_000L, session.remainingMillis())
    }

    @Test
    fun restoreTerminalAndIdleStates() {
        for (s in listOf(SessionState.EndedEarly, SessionState.Completed, SessionState.Idle)) {
            val restored = Session.restore(clock, SessionSnapshot(s, 0, 1_000, 0, 0, 0))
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

    @Test
    fun accessFromManyThreadsIsSerialised() {
        // Every clock read happens inside Session's lock, so reads must never overlap. The clock
        // dwells in each read and records overlap; without @Synchronized threads overlap.
        val inClock =
            java.util.concurrent.atomic
                .AtomicInteger()
        val maxInClock =
            java.util.concurrent.atomic
                .AtomicInteger()
        val racy =
            object : Clock {
                override fun elapsedMillis(): Long {
                    maxInClock.accumulateAndGet(inClock.incrementAndGet(), ::maxOf)
                    Thread.sleep(2)
                    inClock.decrementAndGet()
                    return 1_000
                }

                override fun nowMillis(): Long = 5_000_000
            }
        val shared = Session(racy)
        val threads = 16
        val started =
            java.util.concurrent.atomic
                .AtomicInteger()
        val failures = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val barrier = java.util.concurrent.CyclicBarrier(threads)
        val pool =
            java.util.concurrent.Executors
                .newFixedThreadPool(threads)
        repeat(threads) {
            pool.execute {
                try {
                    barrier.await()
                    if (shared.start(60_000)) started.incrementAndGet()
                    shared.state
                    shared.remainingMillis()
                    shared.snapshot()
                } catch (e: Throwable) {
                    failures.add(e)
                }
            }
        }
        pool.shutdown()
        assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue("worker failures: $failures", failures.isEmpty())
        assertEquals("clock reads overlapped: Session is not serialised", 1, maxInClock.get())
        assertEquals(1, started.get())
        assertEquals(SessionState.Active, shared.state)
    }

    @Test
    fun restoreOversizedConsumedFailsClosedWithFullRemaining() {
        val snap = SessionSnapshot(SessionState.Active, 0, 60_000, Long.MAX_VALUE, 0, 0)
        val restored = Session.restore(FakeClock(0, 0), snap)
        assertEquals(SessionState.Active, restored.state)
        assertEquals(60_000L, restored.remainingMillis())
        val justOver = SessionSnapshot(SessionState.Active, 0, 60_000, 60_001, 0, 0)
        assertEquals(60_000L, Session.restore(FakeClock(0, 0), justOver).remainingMillis())
    }

    @Test
    fun restoreNegativeSavedReadingsFailsClosedWithFullRemaining() {
        val negElapsed = SessionSnapshot(SessionState.Active, 0, 60_000, 0, -1, 0)
        val negWall = SessionSnapshot(SessionState.Active, 0, 60_000, 0, 0, -1)
        for (snap in listOf(negElapsed, negWall)) {
            val restored = Session.restore(FakeClock(1_000_000, 9_000_000), snap)
            assertEquals(SessionState.Active, restored.state)
            assertEquals(60_000L, restored.remainingMillis())
        }
    }

    @Test
    fun restoreActiveWithNonPositiveDurationIsRejected() {
        for (d in listOf(0L, -1L, Long.MIN_VALUE)) {
            val snap = SessionSnapshot(SessionState.Active, 0, d, 0, 0, 0)
            assertThrows(IllegalArgumentException::class.java) { Session.restore(FakeClock(0, 0), snap) }
        }
    }

    @Test
    fun restoreWithExtremeSnapshotValuesHasExplicitOutcomes() {
        // Corrupt (consumed and saved readings out of range): fail closed, full remaining.
        val corrupt = SessionSnapshot(SessionState.Active, 0, 60_000, Long.MAX_VALUE, Long.MAX_VALUE, Long.MIN_VALUE)
        assertEquals(60_000L, Session.restore(FakeClock(0, 0), corrupt).remainingMillis())
        // Valid but extreme: reboot detected, now - savedWall overflows (MIN - MAX wraps to +1),
        // so exactly 1 ms is credited.
        val wrap = SessionSnapshot(SessionState.Active, 0, 60_000, 0, Long.MAX_VALUE, Long.MAX_VALUE)
        assertEquals(59_999L, Session.restore(FakeClock(0, Long.MIN_VALUE), wrap).remainingMillis())
        // Same boot, elapsed - saved is huge: credit clamps to the duration, so it legitimately completes.
        val longBoot = SessionSnapshot(SessionState.Active, 0, 60_000, 0, 0, 0)
        val done = Session.restore(FakeClock(Long.MAX_VALUE, 0), longBoot)
        assertEquals(SessionState.Completed, done.state)
        assertEquals(0L, done.remainingMillis())
    }

    @Test
    fun endEarlyPolicyDoesNotHoldTheLock() {
        session.start(60_000)
        var readerFinished = false
        assertTrue(
            session.endEarly {
                val reader = Thread { session.state }
                reader.start()
                reader.join(2_000)
                readerFinished = !reader.isAlive
                true
            },
        )
        assertTrue("state reader was blocked by the policy", readerFinished)
    }

    @Test
    fun endEarlyRejectedIfSessionCompletesDuringPolicy() {
        session.start(1_000)
        assertFalse(
            session.endEarly {
                clock.advance(1_000)
                true
            },
        )
        assertEquals(SessionState.Completed, session.state)
    }

    @Test
    fun endEarlyDoesNotEndANewSessionStartedDuringPolicy() {
        session.start(1_000)
        assertFalse(
            session.endEarly {
                clock.advance(1_000)
                assertTrue(session.start(5_000))
                true
            },
        )
        assertEquals(SessionState.Active, session.state)
        assertEquals(5_000L, session.remainingMillis())
    }

    @Test
    fun concurrentEndEarlyEndsExactlyOnce() {
        session.start(60_000)
        val inPolicy = java.util.concurrent.CyclicBarrier(2)
        val wins =
            java.util.concurrent.atomic
                .AtomicInteger()
        val failures = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val pool =
            java.util.concurrent.Executors
                .newFixedThreadPool(2)
        repeat(2) {
            pool.execute {
                try {
                    val ended =
                        session.endEarly {
                            inPolicy.await(5, java.util.concurrent.TimeUnit.SECONDS)
                            true
                        }
                    if (ended) wins.incrementAndGet()
                } catch (e: Throwable) {
                    failures.add(e)
                }
            }
        }
        pool.shutdown()
        assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue("worker failures: $failures", failures.isEmpty())
        assertEquals(1, wins.get())
        assertEquals(SessionState.EndedEarly, session.state)
    }

    @Test
    fun undetectedRebootCreditsOnlyElapsed() {
        session.start(60_000)
        val snap = session.snapshot()
        val restored = Session.restore(FakeClock(elapsedMillis = 5_000, nowMillis = 9_000_000), snap)
        assertEquals(56_000L, restored.remainingMillis())
    }

    @Test
    fun forwardWallJumpAfterRebootEndsSessionDocumentedLimit() {
        session.start(60_000)
        val snap = session.snapshot()
        val restored = Session.restore(FakeClock(0, 9_000_000), snap)
        assertEquals(SessionState.Completed, restored.state)
    }
}
