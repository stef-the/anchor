package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.FakeClock
import com.stefthe.anchor.core.Session
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockDeciderTest {
    private val clock = FakeClock()
    private val session = Session(clock)
    private val decider = BlockDecider(session, setOf("a.blocked", "com.launcher", "own"), setOf("com.launcher", "own"))

    @Test
    fun `idle session blocks nothing`() = assertFalse(decider.shouldBlock("a.blocked"))

    @Test
    fun `active session blocks listed package only`() {
        session.start(1_000)
        assertTrue(decider.shouldBlock("a.blocked"))
        assertFalse(decider.shouldBlock("b.other"))
    }

    @Test
    fun `ignored packages win over the block list`() {
        session.start(1_000)
        assertFalse(decider.shouldBlock("com.launcher"))
        assertFalse(decider.shouldBlock("own"))
    }

    @Test
    fun `completed session stops blocking`() {
        session.start(1_000)
        clock.advance(1_000)
        assertFalse(decider.shouldBlock("a.blocked"))
    }
}
