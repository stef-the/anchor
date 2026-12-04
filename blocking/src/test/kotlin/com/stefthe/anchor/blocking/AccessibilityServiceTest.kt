package com.stefthe.anchor.blocking

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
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

    private fun addHome(pkg: String) {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info =
            ResolveInfo().apply {
                activityInfo =
                    ActivityInfo().apply {
                        packageName = pkg
                        name = "Home"
                    }
            }
        shadowOf(RuntimeEnvironment.getApplication().packageManager).addResolveInfoForIntent(home, info)
    }

    @Test
    fun `a new default home is ignored after the throttled refresh`() {
        val service = Robolectric.setupService(AnchorAccessibilityService::class.java)
        service.onServiceConnected()
        AccessibilityForegroundSource.start { seen += it }
        val change = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        addHome("com.example.newhome")
        service.onAccessibilityEvent(event(change, "com.example.newhome"))
        assertEquals(listOf("com.example.newhome"), seen)
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 10_000)
        service.onAccessibilityEvent(event(change, "com.example.newhome"))
        service.onAccessibilityEvent(event(change, "com.example.newhome"))
        assertEquals(1, seen.size)
    }

    @Test
    fun `package broadcast refreshes immediately`() {
        val service = Robolectric.setupService(AnchorAccessibilityService::class.java)
        service.onServiceConnected()
        AccessibilityForegroundSource.start { seen += it }
        addHome("com.example.newhome")
        RuntimeEnvironment.getApplication().sendBroadcast(
            Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:com.example.newhome")),
        )
        shadowOf(Looper.getMainLooper()).idle()
        service.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, "com.example.newhome"))
        assertTrue(seen.isEmpty())
    }

    @Test
    fun `destroy unregisters the receiver and observer`() {
        val service = Robolectric.setupService(AnchorAccessibilityService::class.java)
        service.onServiceConnected()
        val before = shadowOf(RuntimeEnvironment.getApplication()).registeredReceivers.size
        service.onDestroy()
        assertEquals(before - 1, shadowOf(RuntimeEnvironment.getApplication()).registeredReceivers.size)
        service.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, "com.example.a"))
    }

    @Test
    fun `reconnecting does not leak the first receiver`() {
        val service = Robolectric.setupService(AnchorAccessibilityService::class.java)
        service.onServiceConnected()
        val one = shadowOf(RuntimeEnvironment.getApplication()).registeredReceivers.size
        service.onServiceConnected()
        assertEquals(one, shadowOf(RuntimeEnvironment.getApplication()).registeredReceivers.size)
    }
}
