package com.stefthe.anchor.blocking

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.stefthe.anchor.core.FakeClock
import com.stefthe.anchor.core.Session
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.lockout.LockoutState
import com.stefthe.anchor.partnerlock.lockout.LockoutStore
import com.stefthe.anchor.partnerlock.pin.PinHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OverlayWindowTest {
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
    private val stored = PinHasher(iterations = 1).hash("123456".toCharArray())
    private val prompt = EndEarlyPrompt(EarlyEndController(session, LockoutPolicy(store, clock), { stored }))
    private var wentHome = 0
    private var left = 0
    private val window =
        OverlayWindow(RuntimeEnvironment.getApplication()) { wentHome++ }.also {
            it.onLeave = { left++ }
        }

    private fun buttons(view: View): List<Button> =
        if (view is Button) {
            listOf(view)
        } else if (view is ViewGroup) {
            (0 until view.childCount).flatMap { buttons(view.getChildAt(it)) }
        } else {
            emptyList()
        }

    private fun texts(view: View): List<TextView> =
        if (view is ViewGroup) {
            (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        } else {
            listOfNotNull((view as? TextView)?.takeUnless { it is Button })
        }

    private fun shown(): View {
        window.show(prompt)
        return checkNotNull(window.view)
    }

    private fun click(
        root: View,
        label: String,
    ) = buttons(root).first { it.text == label }.performClick()

    private fun statusText(root: View) = texts(root).joinToString("|") { it.text }

    @Test
    fun `go home leaves and hide removes the view`() {
        val root = shown()
        window.show(prompt)
        assertEquals(root, window.view)
        click(root, "Go home")
        assertEquals(1, wentHome)
        assertEquals(1, left)
        window.hide()
        assertNull(window.view)
        window.hide()
    }

    @Test
    fun `wrong pin shows message and only dots never digits`() {
        val root = shown()
        click(root, "End early")
        "00".forEach { click(root, it.toString()) }
        assertTrue(statusText(root).contains("••"))
        assertFalse(statusText(root).contains("0"))
        "0000".forEach { click(root, it.toString()) }
        click(root, "OK")
        assertTrue(statusText(root).contains("Wrong PIN"))
        click(root, "OK")
        assertTrue(statusText(root).contains("at least 6"))
        click(root, "<")
        click(root, "Back")
    }

    @Test
    fun `lockout shows countdown seconds`() {
        val root = shown()
        click(root, "End early")
        repeat(4) {
            "000000".forEach { click(root, it.toString()) }
            click(root, "OK")
        }
        assertTrue(statusText(root).contains("30 seconds"))
    }

    @Test
    fun `correct pin ends the session and leaves`() {
        val root = shown()
        click(root, "End early")
        "123456".forEach { click(root, it.toString()) }
        click(root, "OK")
        assertEquals(SessionState.EndedEarly, session.state)
        assertEquals(1, left)
    }

    @Test
    fun `no tick loop survives hide from inside a tick`() {
        window.onTick = { window.hide() }
        shown()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        assertNull(window.view)
        assertTrue(shadowOf(android.os.Looper.getMainLooper()).isIdle)
    }

    @Test
    fun `tick refreshes and calls back`() {
        var ticks = 0
        window.onTick = { ticks++ }
        shown()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertTrue(ticks >= 1)
        window.hide()
    }

    @Test
    fun `overlay shows tries left, then a lockout warning, then the countdown`() {
        val root = shown()
        click(root, "End early")
        render(root)
        assertTrue(statusText(root).contains("3 tries left"))
        wrong(root)
        assertTrue(statusText(root).contains("2 tries left"))
        wrong(root)
        assertTrue(statusText(root).contains("1 try left"))
        wrong(root)
        assertTrue(statusText(root).contains("lockout"))
        wrong(root)
        assertTrue(statusText(root).contains("30 seconds"))
        assertFalse(statusText(root).contains("tries left"))
    }

    @Test
    fun `locked overlay has no plain end session button`() {
        val root = shown()
        assertTrue(buttons(root).none { it.text == "End session" })
        assertTrue(buttons(root).any { it.text == "End early" })
    }

    @Test
    fun `unlocked overlay offers a plain end session and no keypad`() {
        val unlocked =
            EndEarlyPrompt(EarlyEndController(session, LockoutPolicy(store, clock), { null }, partnerLock = false))
        window.show(unlocked)
        val root = checkNotNull(window.view)
        assertTrue(buttons(root).none { it.text == "OK" || it.text == "End early" })
        click(root, "End session")
        assertEquals(SessionState.EndedEarly, session.state)
        assertEquals(1, left)
    }

    private fun wrong(root: View) {
        "000000".forEach { click(root, it.toString()) }
        click(root, "OK")
    }

    private fun render(root: View) {
        click(root, "<")
    }
}
