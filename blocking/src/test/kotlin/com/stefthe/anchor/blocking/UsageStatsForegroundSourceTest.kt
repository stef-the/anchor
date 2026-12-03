package com.stefthe.anchor.blocking

import android.app.AppOpsManager
import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Looper
import android.os.Process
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UsageStatsForegroundSourceTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val seen = mutableListOf<String>()
    private val source =
        UsageStatsForegroundSource(
            context,
            ForegroundPackageTracker(setOf("ignored")),
            now = { NOW },
            pollIntervalMs = 10,
        )

    private fun awaitSeen(count: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (seen.size < count && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    private fun grant(mode: Int) {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        shadowOf(ops).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName, mode)
    }

    private fun resumed(
        pkg: String,
        at: Long,
    ) {
        val usage = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        shadowOf(usage).addEvent(pkg, at, UsageEvents.Event.ACTIVITY_RESUMED)
    }

    @Test
    fun `without permission poll is null and does not crash`() {
        grant(AppOpsManager.MODE_IGNORED)
        resumed("a", NOW - 100)
        assertFalse(source.hasUsageAccess())
        assertNull(source.poll())
    }

    @Test
    fun `with permission poll reports newest foreground once`() {
        grant(AppOpsManager.MODE_ALLOWED)
        resumed("a", NOW - 200)
        resumed("b", NOW - 100)
        source.start { seen += it }
        assertTrue(source.hasUsageAccess())
        awaitSeen(1)
        Thread.sleep(100)
        shadowOf(Looper.getMainLooper()).idle()
        source.stop()
        assertEquals(listOf("b"), seen)
    }

    @Test
    fun `ignored package is not reported and loop keeps polling until stop`() {
        grant(AppOpsManager.MODE_ALLOWED)
        resumed("ignored", NOW - 100)
        source.start { seen += it }
        Thread.sleep(100)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(seen.isEmpty())
        resumed("c", NOW - 50)
        awaitSeen(1)
        assertEquals(listOf("c"), seen)
        source.stop()
        resumed("d", NOW - 10)
        Thread.sleep(100)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("c"), seen)
    }

    @Test
    fun `polling runs off the main thread and delivers on the main thread`() {
        grant(AppOpsManager.MODE_ALLOWED)
        resumed("a", NOW - 100)
        val pollThreads = java.util.Collections.synchronizedSet(mutableSetOf<Thread>())
        val polled = java.util.concurrent.CountDownLatch(2)
        val src =
            UsageStatsForegroundSource(context, ForegroundPackageTracker(emptySet()), now = {
                pollThreads += Thread.currentThread()
                polled.countDown()
                NOW
            }, pollIntervalMs = 10)
        var deliveredOn: Thread? = null
        src.start { deliveredOn = Thread.currentThread() }
        assertTrue(polled.await(5, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        src.stop()
        assertFalse(Thread.currentThread() in pollThreads)
        assertTrue(pollThreads.isNotEmpty())
        assertEquals(Thread.currentThread(), deliveredOn)
    }

    @Test
    fun `stop ends the poll thread and nothing polls afterwards`() {
        grant(AppOpsManager.MODE_ALLOWED)
        val count =
            java.util.concurrent.atomic
                .AtomicInteger()
        val first = java.util.concurrent.CountDownLatch(1)
        val src =
            UsageStatsForegroundSource(context, ForegroundPackageTracker(emptySet()), now = {
                count.incrementAndGet()
                first.countDown()
                NOW
            }, pollIntervalMs = 5)
        src.start { }
        assertTrue(first.await(5, TimeUnit.SECONDS))
        src.stop()
        assertFalse(src.isRunning())
        val after = count.get()
        Thread.sleep(100)
        assertEquals(after, count.get())
        src.stop()
    }

    @Test
    fun `restart replaces the poll thread without leaking the old one`() {
        grant(AppOpsManager.MODE_ALLOWED)
        val src = UsageStatsForegroundSource(context, ForegroundPackageTracker(emptySet()), now = { NOW })
        src.start { }
        assertTrue(src.isRunning())
        src.start { }
        src.stop()
        assertFalse(src.isRunning())
        val deadline = System.currentTimeMillis() + 5_000
        while (pollThreads() > 0 && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(0, pollThreads())
    }

    @Test
    fun `a stale resume is not reported and a pause means nothing is in front`() {
        grant(AppOpsManager.MODE_ALLOWED)
        resumed("old", NOW - 11 * 60 * 1_000)
        assertNull(source.poll())
        resumed("a", NOW - 200)
        val usage = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        shadowOf(usage).addEvent("a", NOW - 100, UsageEvents.Event.ACTIVITY_PAUSED)
        assertNull(source.poll())
    }

    private fun pollThreads() = Thread.getAllStackTraces().keys.count { it.name == "anchor-usage-poll" && it.isAlive }

    private companion object {
        const val NOW = 1_000_000L
    }
}
