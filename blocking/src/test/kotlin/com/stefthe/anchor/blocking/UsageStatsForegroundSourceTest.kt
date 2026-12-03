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
    private val source = UsageStatsForegroundSource(context, ForegroundPackageTracker(setOf("ignored")), now = { NOW })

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
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(source.poll())
        assertEquals(listOf("b"), seen)
    }

    @Test
    fun `ignored package is not reported and loop keeps polling until stop`() {
        grant(AppOpsManager.MODE_ALLOWED)
        resumed("ignored", NOW - 100)
        source.start { seen += it }
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        assertTrue(seen.isEmpty())
        resumed("c", NOW - 50)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        assertEquals(listOf("c"), seen)
        source.stop()
        resumed("d", NOW - 10)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        assertEquals(listOf("c"), seen)
    }

    private companion object {
        const val NOW = 1_000_000L
    }
}
