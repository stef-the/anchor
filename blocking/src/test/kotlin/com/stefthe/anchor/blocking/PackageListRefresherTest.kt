package com.stefthe.anchor.blocking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageListRefresherTest {
    private var now = 0L
    private var lists = PackageLists(setOf("home1"), setOf("ime1"))
    private var resolves = 0
    private val refresher =
        PackageListRefresher({ resolves++.let { lists } }, { now }, minIntervalMillis = 1_000)

    @Test
    fun `resolves once up front`() {
        assertEquals(1, resolves)
        assertEquals(lists, refresher.current)
    }

    @Test
    fun `throttled refresh within the interval does not re-resolve`() {
        lists = PackageLists(setOf("home2"), setOf("ime1"))
        now = 999
        assertFalse(refresher.refresh())
        assertEquals(1, resolves)
        assertEquals(setOf("home1"), refresher.current.launchers)
    }

    @Test
    fun `refresh after the interval picks up a new default home`() {
        lists = PackageLists(setOf("home2"), setOf("ime1"))
        now = 1_000
        assertTrue(refresher.refresh())
        assertEquals(setOf("home2"), refresher.current.launchers)
    }

    @Test
    fun `forced refresh ignores the throttle and picks up a new keyboard`() {
        lists = PackageLists(setOf("home1"), setOf("ime2"))
        assertTrue(refresher.refresh(force = true))
        assertEquals(setOf("ime2"), refresher.current.inputMethods)
    }

    @Test
    fun `unchanged lists report no change`() {
        now = 5_000
        assertFalse(refresher.refresh())
        assertEquals(2, resolves)
    }

    @Test
    fun `a failing resolve keeps the previous lists`() {
        val r = PackageListRefresher({ if (now == 0L) lists else error("boom") }, { now }, 1_000)
        now = 2_000
        assertFalse(r.refresh())
        assertEquals(lists, r.current)
    }

    @Test
    fun `ignored and transient sets derive from the lists`() {
        val l = PackageLists(setOf("home1"), setOf("ime1"))
        assertTrue("home1" in l.ignored("own"))
        assertTrue("own" in l.ignored("own"))
        assertTrue("ime1" in l.transient())
        assertTrue("ime1" in l.ignored("own"))
    }
}
