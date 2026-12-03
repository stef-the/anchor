package com.stefthe.anchor.blocking

import android.view.accessibility.AccessibilityEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AccessibilityServiceTest {
    private val seen = mutableListOf<String>()

    @After
    fun tearDown() = AccessibilityForegroundSource.stop()

    private fun event(
        type: Int,
        pkg: String,
    ) = AccessibilityEvent().apply {
        eventType = type
        packageName = pkg
    }

    @Test
    fun `service reports window changes, filters own package and repeats`() {
        val service = Robolectric.setupService(AnchorAccessibilityService::class.java)
        service.onServiceConnected()
        AccessibilityForegroundSource.start { seen += it }
        val change = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        service.onAccessibilityEvent(event(change, "com.example.a"))
        service.onAccessibilityEvent(event(change, "com.example.a"))
        service.onAccessibilityEvent(event(change, service.packageName))
        service.onAccessibilityEvent(event(AccessibilityEvent.TYPE_VIEW_CLICKED, "com.example.b"))
        service.onAccessibilityEvent(event(change, "com.android.systemui"))
        service.onAccessibilityEvent(event(change, "com.example.b"))
        service.onInterrupt()
        assertEquals(listOf("com.example.a", "com.example.b"), seen)
    }

    @Test
    fun `stop silences the listener`() {
        AccessibilityForegroundSource.configure(emptySet())
        AccessibilityForegroundSource.start { seen += it }
        AccessibilityForegroundSource.stop()
        AccessibilityForegroundSource.onWindowEvent(true, "x")
        assertTrue(seen.isEmpty())
    }

    @Test
    fun `ignored packages include own package and system ui`() {
        val ignored = ignoredPackages(RuntimeEnvironment.getApplication())
        assertTrue("com.android.systemui" in ignored)
        assertTrue(RuntimeEnvironment.getApplication().packageName in ignored)
    }
}
