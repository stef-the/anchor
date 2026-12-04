package com.stefthe.anchor.partnerlock.lockout

import com.stefthe.anchor.core.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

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
        assertEquals(0L, wrong(policy))
        assertEquals(30_000L, wrong(policy))
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyLadderRejected() {
        LockoutPolicy(store, clock, backoffMillis = emptyList())
    }

    private class FailingStore(
        private val failLoad: Boolean = false,
        private val failSave: Boolean = false,
    ) : LockoutStore {
        var saves = 0

        override fun load(): LockoutState = if (failLoad) error("corrupt") else LockoutState()

        override fun save(state: LockoutState) {
            if (failSave) error("disk full")
            saves++
        }
    }

    @Test
    fun throwingLoadPropagatesFromPolicy() {
        val p = LockoutPolicy(FailingStore(failLoad = true), clock)
        try {
            p.beginAttempt()
            fail("load failure must throw, never read as a fresh state")
        } catch (expected: IllegalStateException) {
            assertEquals("corrupt", expected.message)
        }
    }

    @Test
    fun tryBeginAttemptFailsClosedOnLoadError() {
        val result = LockoutPolicy(FailingStore(failLoad = true), clock).tryBeginAttempt()
        assertTrue(result is AttemptResult.Blocked)
        assertEquals("corrupt", (result as AttemptResult.Blocked).error?.message)
    }

    @Test
    fun tryBeginAttemptFailsClosedOnSaveError() {
        val result = LockoutPolicy(FailingStore(failSave = true), clock).tryBeginAttempt()
        assertEquals("disk full", (result as AttemptResult.Blocked).error?.message)
    }

    @Test
    fun tryBeginAttemptAllowsAndBlocksNormally() {
        assertSame(AttemptResult.Allowed, policy.tryBeginAttempt())
        fail(3)
        assertEquals(AttemptResult.Blocked(30_000L), policy.tryBeginAttempt())
    }

    @Test
    fun instancesOnOneStoreCannotRaceExtraGuesses() {
        val slow =
            object : LockoutStore {
                var state = LockoutState()

                override fun load(): LockoutState = state.also { Thread.sleep(2) }

                override fun save(state: LockoutState) {
                    this.state = state
                }
            }
        val n = 8
        val start = CountDownLatch(1)
        val threads =
            List(n) {
                thread {
                    val own = LockoutPolicy(slow, clock, freeAttempts = 100)
                    start.await()
                    own.beginAttempt()
                }
            }
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(n, slow.state.failedAttempts)
    }

    @Test
    fun undetectedRebootCreditsElapsedAndErrsLonger() {
        fail(4)
        clock.rebootElapsed(clock.elapsed + 5_000)
        assertEquals(25_000L, policy.remainingBlockMillis())
    }

    @Test
    fun elapsedEqualToSavedIsSameBoot() {
        fail(4)
        assertEquals(clock.elapsed, store.state.savedElapsedMillis)
        assertEquals(30_000L, policy.remainingBlockMillis())
    }

    @Test
    fun secondRebootAfterRebaseWithWallSetBackIsCappedAtOriginal() {
        fail(4)
        clock.rebootElapsed(5_000)
        assertEquals(30_000L, policy.remainingBlockMillis())
        clock.moveWall(clock.wall - 86_400_000)
        clock.advance(10_000)
        assertEquals(20_000L, policy.remainingBlockMillis())
        clock.rebootElapsed(1_000)
        assertEquals(30_000L, policy.remainingBlockMillis())
    }

    @Test
    fun killOnBlockTriggeringAttemptStillBlocks() {
        fail(3)
        assertEquals(0L, policy.beginAttempt())
        val restarted = LockoutPolicy(store, clock)
        assertEquals(30_000L, restarted.remainingBlockMillis())
        assertEquals(30_000L, restarted.beginAttempt())
        assertEquals(4, store.state.failedAttempts)
    }

    @Test
    fun corruptNegativeBlockStateDoesNotCrashAndStaysBlocked() {
        store.state = LockoutState(4, clock.wall + 1, 10, 500)
        clock.rebootElapsed(100)
        assertEquals(1L, policy.remainingBlockMillis())
    }

    @Test
    fun maxedFailureCountStaysBlocked() {
        store.state = LockoutState(failedAttempts = Int.MAX_VALUE)
        assertEquals(0L, policy.beginAttempt())
        assertEquals(3_600_000L, policy.remainingBlockMillis())
    }

    @Test(expected = IllegalArgumentException::class)
    fun nonPositiveBackoffRejected() {
        LockoutPolicy(store, clock, backoffMillis = listOf(30_000L, 0L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeFreeAttemptsRejected() {
        LockoutPolicy(store, clock, freeAttempts = -1)
    }

    @Test
    fun zeroFreeAttemptsBlocksFirstFailure() {
        val strict = LockoutPolicy(store, clock, freeAttempts = 0)
        assertEquals(0L, strict.beginAttempt())
        assertEquals(30_000L, strict.remainingBlockMillis())
    }

    @Test
    fun allowedOnlyAfterCountIsPersisted() {
        assertSame(AttemptResult.Allowed, policy.tryBeginAttempt())
        assertEquals(1, store.state.failedAttempts)
    }

    @Test
    fun failedAttemptsAndRemainingFreeAttemptsTrackPersistedCount() {
        assertEquals(0, policy.failedAttempts())
        assertEquals(3, policy.remainingFreeAttempts())
        fail(2)
        assertEquals(2, policy.failedAttempts())
        assertEquals(1, policy.remainingFreeAttempts())
        fail(1)
        assertEquals(0, policy.remainingFreeAttempts())
        clock.advance(1_000_000)
        fail(1)
        assertEquals(4, policy.failedAttempts())
        assertEquals(0, policy.remainingFreeAttempts())
    }

    @Test
    fun accessorsReadPersistedStateAcrossInstancesAndSuccessClears() {
        fail(2)
        val other = LockoutPolicy(store, clock)
        assertEquals(1, other.remainingFreeAttempts())
        other.recordSuccess()
        assertEquals(3, policy.remainingFreeAttempts())
    }

    @Test
    fun accessorsFailClosedOnLoadErrorAndClampCorruptCounts() {
        val broken =
            LockoutPolicy(
                object : LockoutStore {
                    override fun load(): LockoutState = error("corrupt")

                    override fun save(state: LockoutState) = Unit
                },
                clock,
            )
        assertEquals(0, broken.remainingFreeAttempts())
        assertEquals(Int.MAX_VALUE, broken.failedAttempts())
        store.state = LockoutState(failedAttempts = -5)
        assertEquals(0, policy.failedAttempts())
        assertEquals(3, policy.remainingFreeAttempts())
    }

    @Test
    fun accessorsDoNotCountOrChangeState() {
        fail(1)
        val before = store.state
        policy.failedAttempts()
        policy.remainingFreeAttempts()
        assertEquals(before, store.state)
    }

    private class FakeBoot(
        var id: Long? = 7,
        var fail: Boolean = false,
    ) : BootIdProvider {
        override fun current(): Long? = if (fail) error("boot count unreadable") else id
    }

    private val boot = FakeBoot()
    private var booted = LockoutPolicy(store, clock, bootIds = boot)

    private fun failBooted(times: Int) = repeat(times) { wrong(booted) }

    /** Drives the ladder to the 1 h block under [booted]. */
    private fun oneHourBlock() {
        failBooted(3)
        wrong(booted)
        clock.advance(30_000)
        wrong(booted)
        clock.advance(300_000)
        assertEquals(3_600_000L, wrong(booted))
    }

    private fun reboot(
        newId: Long?,
        uptime: Long,
    ) {
        boot.id = newId
        clock.rebootElapsed(uptime)
    }

    @Test
    fun saveStampsBootId() {
        failBooted(4)
        assertEquals(7L, store.state.bootId)
    }

    @Test
    fun rebootDetectedByBootIdEvenWhenElapsedLooksContinuous() {
        failBooted(4)
        reboot(8, clock.elapsed + 500_000)
        assertEquals(30_000L, booted.remainingBlockMillis())
        assertEquals(8L, store.state.bootId)
    }

    @Test
    fun wallSetForwardAfterRebootDoesNotShortenBeyondPolicy() {
        oneHourBlock()
        clock.moveWall(clock.wall + 86_400_000)
        reboot(8, 60_000)
        assertEquals(3_240_000L, booted.remainingBlockMillis())
        clock.advance(10_000)
        clock.moveWall(clock.wall + 86_400_000)
        assertEquals(3_230_000L, booted.remainingBlockMillis())
    }

    @Test
    fun forwardJumpWithinGraceIsHonoured() {
        failBooted(4)
        clock.moveWall(clock.wall + 10_000)
        reboot(8, 5_000)
        assertEquals(20_000L, booted.remainingBlockMillis())
    }

    @Test
    fun honestShortPowerOffStillCredited() {
        oneHourBlock()
        clock.moveWall(clock.wall + 120_000)
        reboot(8, 30_000)
        assertEquals(3_480_000L, booted.remainingBlockMillis())
    }

    @Test
    fun rebootWithWallSetBackIsCappedAtOriginal() {
        oneHourBlock()
        clock.moveWall(0)
        reboot(8, 1_000)
        assertEquals(3_600_000L, booted.remainingBlockMillis())
    }

    @Test
    fun unchangedBootIdUsesElapsedAndIgnoresWall() {
        failBooted(4)
        clock.advance(10_000)
        clock.moveWall(clock.wall + 86_400_000)
        assertEquals(20_000L, booted.remainingBlockMillis())
        clock.moveWall(0)
        assertEquals(20_000L, booted.remainingBlockMillis())
    }

    @Test
    fun sameBootWithBackwardsElapsedIsCappedAtOriginal() {
        failBooted(4)
        clock.rebootElapsed(5_000)
        assertEquals(30_000L, booted.remainingBlockMillis())
    }

    @Test
    fun missingProviderAfterAnchoredSaveStillTreatsLowElapsedAsReboot() {
        oneHourBlock()
        clock.moveWall(clock.wall + 86_400_000)
        reboot(null, 60_000)
        assertEquals(3_240_000L, booted.remainingBlockMillis())
        assertEquals(7L, store.state.bootId)
    }

    @Test
    fun missingProviderWithHigherElapsedIsSameBootAndKeepsAnchor() {
        failBooted(4)
        boot.id = null
        clock.advance(10_000)
        assertEquals(20_000L, booted.remainingBlockMillis())
        assertEquals(7L, store.state.bootId)
    }

    @Test
    fun throwingProviderIsUnknownNotAFailure() {
        boot.fail = true
        assertEquals(0L, booted.beginAttempt())
        assertEquals(null, store.state.bootId)
        failBooted(3)
        assertEquals(30_000L, booted.remainingBlockMillis())
        boot.fail = false
        oneHourBlockAfterFailure()
    }

    private fun oneHourBlockAfterFailure() {
        clock.advance(30_000)
        assertEquals(300_000L, wrong(booted))
        assertEquals(7L, store.state.bootId)
    }

    @Test
    fun throwingProviderAfterAnchoredSaveKeepsAnchor() {
        failBooted(4)
        boot.fail = true
        clock.advance(5_000)
        assertEquals(25_000L, booted.remainingBlockMillis())
        assertEquals(7L, store.state.bootId)
    }

    @Test
    fun defaultProviderBehavesAsBefore() {
        fail(4)
        assertEquals(null, store.state.bootId)
        clock.advance(10_000)
        clock.rebootElapsed(5_000)
        assertEquals(20_000L, policy.remainingBlockMillis())
    }

    @Test
    fun defaultProviderIsUnavailable() {
        assertEquals(null, BootIdProvider.Unavailable.current())
    }

    @Test
    fun oldFormatStateLoadsAsLegacyAndGetsStamped() {
        store.state = LockoutState(4, clock.wall + 30_000, clock.elapsed + 30_000, clock.elapsed)
        assertEquals(30_000L, booted.remainingBlockMillis())
        assertEquals(7L, store.state.bootId)
    }

    @Test
    fun oldFormatStateRebootUsesLegacyWallDeadline() {
        store.state = LockoutState(4, clock.wall + 30_000, clock.elapsed + 30_000, clock.elapsed)
        clock.advance(10_000)
        reboot(8, 5_000)
        assertEquals(20_000L, booted.remainingBlockMillis())
        assertEquals(8L, store.state.bootId)
    }

    @Test
    fun oldFormatStateWithoutBlockLoadsAndCountsOn() {
        store.state = LockoutState(failedAttempts = 2)
        assertEquals(0L, booted.beginAttempt())
        assertEquals(3, store.state.failedAttempts)
        assertEquals(7L, store.state.bootId)
    }

    @Test
    fun rebootBetweenFreeAttemptsKeepsCountByBootId() {
        failBooted(2)
        reboot(8, 10)
        assertEquals(0L, booted.remainingBlockMillis())
        assertEquals(0L, wrong(booted))
        assertEquals(30_000L, wrong(booted))
    }

    @Test
    fun successClearsAnchor() {
        failBooted(4)
        booted.recordSuccess()
        assertEquals(LockoutState(), store.state)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeRebootCreditRejected() {
        LockoutPolicy(store, clock, rebootWallCreditMillis = -1)
    }

    @Test
    fun staleAnchorWithoutRealRebootCannotBeUsedToShortenBlock() {
        clock.rebootElapsed(36_000_000)
        oneHourBlock()
        clock.moveWall(clock.wall + 86_400_000)
        boot.id = 8
        assertEquals(3_300_000L, booted.remainingBlockMillis())
    }

    @Test
    fun cyclingRebootsWithForwardClockCannotDrainBlockBeyondOneAllowance() {
        oneHourBlock()
        repeat(5) {
            clock.moveWall(clock.wall + 86_400_000)
            reboot(8L + it, 45_000)
        }
        // One 5 min allowance plus 45 s uptime on the last boot only.
        assertEquals(3_600_000L - 300_000L - 45_000L, booted.remainingBlockMillis())
    }

    @Test
    fun newBlockRestoresAllowance() {
        oneHourBlock()
        clock.moveWall(clock.wall + 86_400_000)
        reboot(8, 0)
        assertEquals(3_300_000L, booted.remainingBlockMillis())
        assertEquals(300_000L, store.state.rebootCreditUsedMillis)
        clock.advance(3_300_000)
        wrong(booted)
        assertEquals(0L, store.state.rebootCreditUsedMillis)
    }
}
