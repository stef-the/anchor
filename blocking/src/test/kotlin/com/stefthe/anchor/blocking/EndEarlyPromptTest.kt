package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.FakeClock
import com.stefthe.anchor.core.Session
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.lockout.LockoutState
import com.stefthe.anchor.partnerlock.lockout.LockoutStore
import com.stefthe.anchor.partnerlock.pin.PinHasher
import com.stefthe.anchor.partnerlock.pin.StoredPin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EndEarlyPromptTest {
    private val clock = FakeClock(elapsedMillis = 1_000_000, nowMillis = 1_700_000_000_000)
    private val session = Session(clock).also { it.start(3_600_000) }
    private val store =
        object : LockoutStore {
            var s = LockoutState()

            override fun load() = s

            override fun save(state: LockoutState) {
                s = state
            }
        }
    private var stored: StoredPin? = PinHasher(iterations = 1).hash("123456".toCharArray())
    private val prompt = EndEarlyPrompt(EarlyEndController(session, LockoutPolicy(store, clock), { stored }))

    private fun type(s: String) = s.forEach { prompt.digit(it) }

    @Test
    fun `view exposes only a dot count`() {
        type("12a")
        assertEquals(2, prompt.refresh().dots)
        assertEquals(1, prompt.backspace().dots)
        assertEquals(0, prompt.reset().dots)
        assertEquals(0, prompt.backspace().dots)
    }

    @Test
    fun `entry is capped`() {
        repeat(100) { prompt.digit('1') }
        assertEquals(EndEarlyPrompt.MAX_DIGITS, prompt.refresh().dots)
    }

    @Test
    fun `short pin is not submitted`() {
        type("123")
        val v = prompt.submit()
        assertEquals(PromptMessage.TooShort, v.message)
        assertEquals(3, v.dots)
        assertEquals(0, store.s.failedAttempts)
    }

    @Test
    fun `wrong pin clears entry and shows message`() {
        type("000000")
        val v = prompt.submit()
        assertEquals(PromptMessage.Wrong, v.message)
        assertEquals(0, v.dots)
        assertFalse(v.ended)
    }

    @Test
    fun `lockout shows countdown and blocked message`() {
        repeat(4) {
            type("000000")
            prompt.submit()
        }
        assertEquals(30_000L, prompt.refresh().lockedForMillis)
        type("123456")
        val v = prompt.submit()
        assertEquals(PromptMessage.Blocked, v.message)
        assertEquals(30_000L, v.lockedForMillis)
    }

    @Test
    fun `no pin set shows message`() {
        stored = null
        type("123456")
        assertEquals(PromptMessage.NoPinSet, prompt.submit().message)
    }

    @Test
    fun `correct pin ends`() {
        type("123456")
        val v = prompt.submit()
        assertTrue(v.ended)
        assertNull(v.message)
    }

    @Test
    fun `session already over counts as ended`() {
        clock.advance(3_600_000)
        type("123456")
        assertTrue(prompt.submit().ended)
    }

    @Test
    fun `view shows tries left and never the pin`() {
        assertEquals(3, prompt.refresh().triesLeft)
        type("000000")
        assertEquals(2, prompt.submit().triesLeft)
        type("000000")
        prompt.submit()
        type("000000")
        assertEquals(0, prompt.submit().triesLeft)
    }

    private fun unlockedPrompt(): EndEarlyPrompt {
        val controller = EarlyEndController(session, LockoutPolicy(store, clock), { null }, partnerLock = false)
        return EndEarlyPrompt(controller)
    }

    @Test
    fun `locked prompt cannot take the plain end path`() {
        assertFalse(prompt.plainEnd)
        val view = prompt.endSession()
        assertFalse(view.ended)
        assertEquals(PromptMessage.LockRequired, view.message)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `unlocked prompt ends with no pin`() {
        val p = unlockedPrompt()
        assertTrue(p.plainEnd)
        assertTrue(p.endSession().ended)
        assertEquals(SessionState.EndedEarly, session.state)
    }
}
