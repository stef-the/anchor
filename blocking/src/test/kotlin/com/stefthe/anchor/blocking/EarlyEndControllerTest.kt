package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.FakeClock
import com.stefthe.anchor.core.Session
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.lockout.LockoutState
import com.stefthe.anchor.partnerlock.lockout.LockoutStore
import com.stefthe.anchor.partnerlock.pin.PinHasher
import com.stefthe.anchor.partnerlock.pin.PinVerifier
import com.stefthe.anchor.partnerlock.pin.StoredPin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlyEndControllerTest {
    private class MemoryStore : LockoutStore {
        var state = LockoutState()

        override fun load() = state

        override fun save(state: LockoutState) {
            this.state = state
        }
    }

    private val clock = FakeClock(elapsedMillis = 1_000_000, nowMillis = 1_700_000_000_000)
    private val store = MemoryStore()
    private val lockout = LockoutPolicy(store, clock)
    private val session = Session(clock).also { it.start(3_600_000) }
    private val stored: StoredPin = PinHasher(iterations = 1).hash("123456".toCharArray())
    private var verifyCalls = 0
    private var pinSource: () -> StoredPin? = { stored }
    private val verifier = PinVerifier()

    private val countingVerify: (CharArray, StoredPin) -> Boolean = { p, s ->
        verifyCalls++
        verifier.verify(p, s)
    }

    private fun controller(verify: (CharArray, StoredPin) -> Boolean = countingVerify) =
        EarlyEndController(session, lockout, { pinSource() }, verify)

    private fun pin(s: String) = s.toCharArray()

    @Test
    fun `correct pin ends the session and resets lockout`() {
        val c = controller()
        c.attempt(pin("000000"))
        assertEquals(EarlyEndResult.Ended, c.attempt(pin("123456")))
        assertEquals(SessionState.EndedEarly, session.state)
        assertEquals(LockoutState(), store.state)
    }

    @Test
    fun `wrong pin keeps session and counts the attempt`() {
        assertEquals(EarlyEndResult.Wrong(0), controller().attempt(pin("000000")))
        assertEquals(SessionState.Active, session.state)
        assertEquals(1, store.state.failedAttempts)
    }

    @Test
    fun `fourth wrong pin reports the block it started`() {
        val c = controller()
        repeat(3) { c.attempt(pin("000000")) }
        assertEquals(EarlyEndResult.Wrong(30_000), c.attempt(pin("000000")))
    }

    @Test
    fun `blocked attempt is rejected without verifying or counting`() {
        val c = controller()
        repeat(4) { c.attempt(pin("000000")) }
        val calls = verifyCalls
        val failures = store.state.failedAttempts
        val result = c.attempt(pin("123456"))
        assertTrue(result is EarlyEndResult.Blocked)
        assertEquals(30_000L, (result as EarlyEndResult.Blocked).remainingMillis)
        assertEquals(calls, verifyCalls)
        assertEquals(failures, store.state.failedAttempts)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `correct pin works again after the block passes`() {
        val c = controller()
        repeat(4) { c.attempt(pin("000000")) }
        clock.advance(30_000)
        assertEquals(EarlyEndResult.Ended, c.attempt(pin("123456")))
    }

    @Test
    fun `attempt is persisted before verify so dying mid-check still counts`() {
        val died = IllegalStateException("process killed")
        val c = controller { _, _ -> throw died }
        try {
            c.attempt(pin("123456"))
        } catch (e: IllegalStateException) {
            assertEquals(died, e)
        }
        assertEquals(1, store.state.failedAttempts)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `pin array is wiped on every path`() {
        val ok = pin("123456")
        controller { _, _ -> true }.attempt(ok)
        assertArrayEquals(CharArray(6), ok)

        val sloppy = pin("123456")
        controller { _, _ -> false }.attempt(sloppy)
        assertArrayEquals(CharArray(6), sloppy)

        val thrown = pin("123456")
        runCatching { controller { _, _ -> error("boom") }.attempt(thrown) }
        assertArrayEquals(CharArray(6), thrown)

        repeat(4) { controller { _, _ -> false }.attempt(pin("000000")) }
        val blocked = pin("123456")
        controller().attempt(blocked)
        assertArrayEquals(CharArray(6), blocked)
    }

    @Test
    fun `no stored pin fails closed without counting`() {
        pinSource = { null }
        val p = pin("123456")
        assertEquals(EarlyEndResult.NoPinSet, controller().attempt(p))
        assertEquals(0, store.state.failedAttempts)
        assertArrayEquals(CharArray(6), p)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `no active session means nothing to end and nothing counted`() {
        clock.advance(3_600_000)
        assertEquals(EarlyEndResult.NotActive, controller().attempt(pin("123456")))
        assertEquals(0, store.state.failedAttempts)
    }

    @Test
    fun `blockedForMillis mirrors the lockout`() {
        val c = controller()
        assertEquals(0L, c.blockedForMillis())
        repeat(4) { c.attempt(pin("000000")) }
        assertEquals(30_000L, c.blockedForMillis())
    }

    @Test
    fun `default verifier is the real one`() {
        val c = EarlyEndController(session, lockout, { stored })
        assertEquals(EarlyEndResult.Ended, c.attempt(pin("123456")))
    }

    @Test
    fun `session that ends mid attempt is reported not active after success`() {
        val c = controller { _, _ -> clock.advance(3_600_000).let { true } }
        assertEquals(EarlyEndResult.NotActive, c.attempt(pin("123456")))
    }

    @Test
    fun `unreadable lockout state fails closed and never verifies`() {
        val broken =
            object : LockoutStore {
                override fun load(): LockoutState = error("corrupt")

                override fun save(state: LockoutState) = error("corrupt")
            }
        val c = EarlyEndController(session, LockoutPolicy(broken, clock), { stored }, countingVerify)
        assertTrue(c.blockedForMillis() > 0)
        assertEquals(0, c.remainingFreeAttempts())
        assertTrue(c.attempt(pin("123456")) is EarlyEndResult.Blocked)
        assertEquals(0, verifyCalls)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `onEnded fires only when the session really ends`() {
        var ended = 0
        val c = EarlyEndController(session, lockout, { stored }, countingVerify, onEnded = { ended++ })
        c.attempt(pin("000000"))
        assertEquals(0, ended)
        c.attempt(pin("123456"))
        assertEquals(1, ended)
    }

    @Test
    fun `correct pin still ends the session if the counter reset fails`() {
        val flaky =
            object : LockoutStore {
                var saves = 0

                override fun load() = LockoutState()

                override fun save(state: LockoutState) {
                    if (++saves > 1) error("disk full")
                }
            }
        val c = EarlyEndController(session, LockoutPolicy(flaky, clock), { stored }, countingVerify)
        assertEquals(EarlyEndResult.Ended, c.attempt(pin("123456")))
    }

    @Test
    fun `remainingFreeAttempts counts down with wrong pins and resets on success`() {
        val c = controller()
        assertEquals(3, c.remainingFreeAttempts())
        c.attempt(pin("000000"))
        assertEquals(2, c.remainingFreeAttempts())
        c.attempt(pin("123456"))
        assertEquals(3, c.remainingFreeAttempts())
    }

    @Test
    fun `locked controller refuses the plain end path`() {
        val c = controller()
        assertEquals(EarlyEndResult.LockRequired, c.endWithoutPin())
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `plain end on an unlocked controller ends once and notifies`() {
        var ended = 0
        val c = EarlyEndController(session, lockout, { null }, partnerLock = false, onEnded = { ended++ })
        assertEquals(EarlyEndResult.Ended, c.endWithoutPin())
        assertEquals(SessionState.EndedEarly, session.state)
        assertEquals(EarlyEndResult.NotActive, c.endWithoutPin())
        assertEquals(1, ended)
    }

    @Test
    fun `controller defaults to locked`() {
        assertTrue(controller().partnerLock)
    }
}
