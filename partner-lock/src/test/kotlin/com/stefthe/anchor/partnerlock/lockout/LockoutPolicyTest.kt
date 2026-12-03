package com.stefthe.anchor.partnerlock.lockout

import com.stefthe.anchor.core.Clock
import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutPolicyTest {
    private class MemoryStore : LockoutStore {
        var state = LockoutState()

        override fun load() = state

        override fun save(state: LockoutState) {
            this.state = state
        }
    }

    private val store = MemoryStore()

    private class TestClock : Clock {
        var elapsed = 1_000_000L
        var wall = 1_700_000_000_000L

        override fun elapsedMillis() = elapsed

        override fun nowMillis() = wall

        fun advance(millis: Long) {
            elapsed += millis
            wall += millis
        }

        fun moveWall(value: Long) {
            wall = value
        }

        fun rebootElapsed(newElapsed: Long) {
            elapsed = newElapsed
        }
    }

    private val clock = TestClock()
    private var policy = LockoutPolicy(store, clock)

    /** One wrong attempt: returns the block in force afterwards (rejected or newly started). */
    private fun wrong(p: LockoutPolicy): Long = p.beginAttempt().let { if (it > 0) it else p.remainingBlockMillis() }

    private fun fail(times: Int) = repeat(times) { wrong(policy) }

    @Test
    fun freshStateAllowsAttempts() {
        assertEquals(0L, policy.remainingBlockMillis())
    }

    @Test
    fun freeAttemptsDoNotBlock() {
        repeat(3) { assertEquals(0L, wrong(policy)) }
        assertEquals(0L, policy.remainingBlockMillis())
    }

    @Test
    fun ladderThenCap() {
        fail(3)
        assertEquals(30_000L, wrong(policy))
        clock.advance(30_000)
        assertEquals(0L, policy.remainingBlockMillis())
        assertEquals(300_000L, wrong(policy))
        clock.advance(300_000)
        assertEquals(3_600_000L, wrong(policy))
        clock.advance(3_600_000)
        assertEquals(3_600_000L, wrong(policy))
        assertEquals(7, store.state.failedAttempts)
    }

    @Test
    fun blockedAttemptIsNotCounted() {
        fail(4)
        val count = store.state.failedAttempts
        clock.advance(10_000)
        assertEquals(20_000L, wrong(policy))
        assertEquals(count, store.state.failedAttempts)
        assertEquals(20_000L, policy.remainingBlockMillis())
    }

    @Test
    fun successResets() {
        fail(5)
        policy.recordSuccess()
        assertEquals(LockoutState(), store.state)
        assertEquals(0L, policy.remainingBlockMillis())
        repeat(3) { assertEquals(0L, wrong(policy)) }
    }

    @Test
    fun persistsAcrossProcessRestart() {
        fail(4)
        clock.advance(5_000)
        val restarted = LockoutPolicy(store, clock)
        assertEquals(25_000L, restarted.remainingBlockMillis())
        clock.advance(25_000)
        assertEquals(300_000L, wrong(restarted))
    }

    @Test
    fun wallClockSetBackDoesNotChangeBlock() {
        fail(4)
        clock.advance(10_000)
        clock.moveWall(clock.wall - 86_400_000)
        assertEquals(20_000L, policy.remainingBlockMillis())
        clock.advance(20_000)
        assertEquals(0L, policy.remainingBlockMillis())
    }

    @Test
    fun wallClockSetForwardDoesNotShortenBlock() {
        fail(4)
        clock.moveWall(clock.wall + 86_400_000)
        assertEquals(30_000L, policy.remainingBlockMillis())
    }

    @Test
    fun rebootFallsBackToWallDeadline() {
        fail(4)
        clock.advance(10_000)
        clock.rebootElapsed(5_000)
        assertEquals(20_000L, policy.remainingBlockMillis())
        clock.advance(20_000)
        assertEquals(0L, policy.remainingBlockMillis())
    }

    @Test
    fun rebootThenWallSetBackCannotBeShortenedOrExtendedAfterRebase() {
        fail(4)
        clock.rebootElapsed(5_000)
        assertEquals(30_000L, policy.remainingBlockMillis())
        clock.moveWall(clock.wall - 86_400_000)
        clock.advance(10_000)
        assertEquals(20_000L, policy.remainingBlockMillis())
    }

    @Test
    fun rebootAfterExpiryAllowsAttempt() {
        fail(4)
        clock.advance(60_000)
        clock.rebootElapsed(1_000)
        assertEquals(0L, policy.remainingBlockMillis())
    }

    @Test
    fun rebootWithWallSetBackIsCappedAtOriginalBlock() {
        fail(4)
        clock.moveWall(0)
        clock.rebootElapsed(1_000)
        assertEquals(30_000L, policy.remainingBlockMillis())
    }

    @Test
    fun rebaseSurvivesRestartAndLadderContinues() {
        fail(4)
        clock.rebootElapsed(5_000)
        policy.remainingBlockMillis()
        clock.advance(30_000)
        assertEquals(0L, LockoutPolicy(store, clock).remainingBlockMillis())
        assertEquals(300_000L, wrong(policy))
    }

    @Test
    fun killedAfterBeginStillCounts() {
        fail(2)
        policy.beginAttempt()
        assertEquals(3, store.state.failedAttempts)
    }

    @Test
    fun rebootBetweenFreeAttemptsKeepsCount() {
        fail(2)
        clock.rebootElapsed(10)
        assertEquals(0L, policy.remainingBlockMillis())
        assertEquals(30_000L, wrong(policy).let { wrong(policy) })
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyLadderRejected() {
        LockoutPolicy(store, clock, backoffMillis = emptyList())
    }
}
