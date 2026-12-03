package com.stefthe.anchor.blocking

import org.junit.Assert.assertEquals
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
    fun `latest foreground picks the newest foreground event`() {
        val events =
            listOf(
                UsageEventRecord(1, "a", true),
                UsageEventRecord(5, "b", true),
                UsageEventRecord(3, "c", true),
                UsageEventRecord(9, "d", false),
            )
        assertEquals("b", latestForegroundPackage(events))
    }

    @Test
    fun `latest foreground is null without foreground events`() {
        assertNull(latestForegroundPackage(emptyList()))
        assertTrue(latestForegroundPackage(listOf(UsageEventRecord(1, "a", false))) == null)
    }
}
