package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.FakeClock
import com.stefthe.anchor.core.Session
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.lockout.LockoutState
import com.stefthe.anchor.partnerlock.lockout.LockoutStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlockingCoordinatorTest {
    private class Host : OverlayHost {
        val events = mutableListOf<String>()

        override fun show(prompt: EndEarlyPrompt) {
            events += "show"
        }

        override fun hide() {
            events += "hide"
        }
    }

    private val clock = FakeClock()
    private val session = Session(clock).also { it.start(1_000) }
    private val store =
        object : LockoutStore {
            override fun load() = LockoutState()

            override fun save(state: LockoutState) = Unit
        }
    private var config: BlockingConfig? =
        BlockingConfig(session, setOf("a"), EarlyEndController(session, LockoutPolicy(store, clock), { null }))
    private var ignored = setOf("launcher")
    private val host = Host()
    private val coordinator = BlockingCoordinator({ config }, { ignored }, host)

    @Test
    fun `shows once for a blocked app and hides on leaving`() {
        coordinator.onForeground("a")
        coordinator.onForeground("a")
        coordinator.onForeground("b")
        coordinator.onForeground("b")
        assertEquals(listOf("show", "hide"), host.events)
    }

    @Test
    fun `launcher lifts the overlay and go home leaves`() {
        coordinator.onForeground("a")
        coordinator.onForeground("launcher")
        coordinator.onForeground("a")
        coordinator.leave()
        assertEquals(listOf("show", "hide", "show", "hide"), host.events)
    }

    @Test
    fun `completed session lifts the overlay on recheck`() {
        coordinator.onForeground("a")
        clock.advance(1_000)
        coordinator.recheck()
        assertEquals(listOf("show", "hide"), host.events)
    }

    @Test
    fun `no config blocks nothing`() {
        config = null
        coordinator.onForeground("a")
        assertEquals(emptyList<String>(), host.events)
        assertNull(BlockingRuntime.config)
    }

    @Test
    fun `ignored set is re-read on every evaluation`() {
        coordinator.onForeground("a")
        ignored = setOf("launcher", "a")
        coordinator.recheck()
        assertEquals(listOf("show", "hide"), host.events)
    }
}
