package com.stefthe.anchor.blocking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundPackageTrackerTest {
    private val tracker = ForegroundPackageTracker(setOf("self", "launcher"))

    @Test
    fun `reports a new package`() = assertEquals("a", tracker.accept("a"))

    @Test
    fun `drops repeats`() {
        tracker.accept("a")
        assertNull(tracker.accept("a"))
    }

    @Test
    fun `reports a change then a return`() {
        tracker.accept("a")
        assertEquals("b", tracker.accept("b"))
        assertEquals("a", tracker.accept("a"))
    }

    @Test
    fun `ignores ignored packages`() {
        assertNull(tracker.accept("self"))
        assertNull(tracker.accept("launcher"))
    }

    @Test
    fun `passive system ui does not reset last so A-shade-A reports once`() {
        val t = ForegroundPackageTracker(setOf("launcher", SYSTEM_UI_PACKAGE))
        assertEquals("a", t.accept("a"))
        assertNull(t.accept(SYSTEM_UI_PACKAGE))
        assertNull(t.accept("a"))
    }

    @Test
    fun `launcher resets last so A-home-A reports A again`() {
        assertEquals("a", tracker.accept("a"))
        assertNull(tracker.accept("launcher"))
        assertEquals("a", tracker.accept("a"))
    }

    @Test
    fun `ignores null and blank`() {
        assertNull(tracker.accept(null))
        assertNull(tracker.accept(""))
        assertNull(tracker.accept("  "))
    }

    @Test
    fun `reset allows the same package again`() {
        tracker.accept("a")
        tracker.reset()
        assertEquals("a", tracker.accept("a"))
    }

    @Test
    fun `default ignore list holds own package, launchers and system ui`() {
        val set = defaultIgnoredPackages("me", setOf("l1", "l2"))
        assertEquals(setOf("me", "l1", "l2", "com.android.systemui"), set)
    }

    @Test
    fun `window event maps only window state changes with a package`() {
        assertEquals("a", windowEventPackage(true, "a"))
        assertNull(windowEventPackage(false, "a"))
        assertNull(windowEventPackage(true, null))
        assertNull(windowEventPackage(true, " "))
    }

    @Test
    fun `a pause newer than every resume means nothing is in front`() {
        val events =
            listOf(
                UsageEventRecord(1, "a", true),
                UsageEventRecord(5, "b", true),
                UsageEventRecord(3, "c", true),
                UsageEventRecord(9, "d", false),
            )
        assertNull(latestForegroundPackage(events))
    }

    @Test
    fun `latest foreground is null without foreground events`() {
        assertNull(latestForegroundPackage(emptyList()))
        assertTrue(latestForegroundPackage(listOf(UsageEventRecord(1, "a", false))) == null)
    }

    @Test
    fun `permission dialog and keyboard are passive so A-dialog-A reports once`() {
        val passive = transientPackages(setOf("com.my.keyboard"))
        val t = ForegroundPackageTracker(setOf("launcher") + passive, passive)
        assertEquals("a", t.accept("a"))
        assertNull(t.accept("com.google.android.permissioncontroller"))
        assertNull(t.accept("com.my.keyboard"))
        assertNull(t.accept("a"))
        assertEquals("b", t.accept("b"))
    }

    @Test
    fun `transient packages hold system dialogs plus the given keyboards`() {
        val set = transientPackages(setOf("kb"))
        assertTrue("kb" in set)
        assertTrue(SYSTEM_UI_PACKAGE in set)
        assertTrue("com.android.permissioncontroller" in set)
        assertTrue("com.google.android.permissioncontroller" in set)
        assertTrue("com.android.packageinstaller" in set)
    }

    @Test
    fun `ignored list can include transient packages`() {
        val set = defaultIgnoredPackages("me", setOf("l"), setOf("kb"))
        assertTrue("kb" in set && "me" in set && "l" in set)
    }

    @Test
    fun `input method window class is transient even from an unknown keyboard package`() {
        assertTrue(isInputMethodWindow("android.inputmethodservice.SoftInputWindow"))
        assertFalse(isInputMethodWindow("android.app.Activity"))
        assertFalse(isInputMethodWindow(null))
    }

    @Test
    fun `window event for a keyboard class is mapped to passive system ui`() {
        val ime = "android.inputmethodservice.SoftInputWindow"
        assertEquals(SYSTEM_UI_PACKAGE, windowEventPackage(true, "unknown.kb", ime))
        assertEquals("a", windowEventPackage(true, "a", "android.app.Activity"))
    }

    @Test
    fun `paused app is not foreground and stale events are ignored`() {
        val ev =
            listOf(
                UsageEventRecord(100, "a", true),
                UsageEventRecord(200, "a", false),
            )
        assertNull(latestForegroundPackage(ev))
        assertEquals("a", latestForegroundPackage(listOf(UsageEventRecord(100, "a", true)), now = 150, maxAgeMs = 100))
        assertNull(latestForegroundPackage(listOf(UsageEventRecord(100, "a", true)), now = 1_000, maxAgeMs = 100))
    }

    @Test
    fun `resume after pause of another app wins`() {
        val ev =
            listOf(
                UsageEventRecord(1, "a", true),
                UsageEventRecord(2, "a", false),
                UsageEventRecord(3, "b", true),
            )
        assertEquals("b", latestForegroundPackage(ev))
    }
}
