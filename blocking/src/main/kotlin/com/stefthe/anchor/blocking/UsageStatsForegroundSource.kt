package com.stefthe.anchor.blocking

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fallback detector: polls UsageStats events on a dedicated background thread (never the main
 * thread) and delivers changes on the main thread. Does nothing (no crash) until the user grants
 * usage access; permission is re-checked on every poll so a later grant works. [stop] quits the
 * thread; nothing polls or delivers afterwards.
 */
class UsageStatsForegroundSource(
    private val context: Context,
    private val tracker: ForegroundPackageTracker,
    private val now: () -> Long = System::currentTimeMillis,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
) : ForegroundAppSource {
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var listener: ((String) -> Unit)? = null
    private var executor: ScheduledExecutorService? = null
    private val generation = AtomicInteger()

    @Synchronized
    override fun start(onForegroundChanged: (String) -> Unit) {
        stopExecutor()
        listener = onForegroundChanged
        synchronized(tracker) { tracker.reset() }
        val mine = generation.get()
        executor =
            Executors.newSingleThreadScheduledExecutor { Thread(it, THREAD_NAME).apply { isDaemon = true } }.also {
                it.scheduleWithFixedDelay({ tick(mine) }, 0, pollIntervalMs, TimeUnit.MILLISECONDS)
            }
    }

    @Synchronized
    override fun stop() {
        stopExecutor()
        listener = null
        synchronized(tracker) { tracker.reset() }
    }

    /** True between [start] and [stop]. */
    @Synchronized
    fun isRunning(): Boolean = executor != null

    private fun stopExecutor() {
        generation.incrementAndGet()
        executor?.shutdownNow()
        executor = null
    }

    // A thrown exception would silently cancel the schedule, so a failed poll is just skipped.
    private fun tick(owner: Int) {
        if (generation.get() != owner) return
        val pkg = runCatching { pollOnce { generation.get() == owner } }.getOrNull() ?: return
        // A stop/start since this poll began must not deliver to, or leave state for, the new run.
        main.post { if (generation.get() == owner) listener?.invoke(pkg) }
    }

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Queries once and returns a newly foreground package, or null. Unlike the scheduled poll,
     * the listener runs on the calling thread.
     */
    fun poll(): String? = pollOnce()?.also { listener?.invoke(it) }

    private fun pollOnce(current: () -> Boolean = { true }): String? {
        if (!hasUsageAccess()) return null
        val end = now()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = readEvents(manager.queryEvents(end - LOOKBACK_MS, end))
        return synchronized(tracker) {
            if (current()) tracker.accept(latestForegroundPackage(events, end, LOOKBACK_MS)) else null
        }
    }

    private fun readEvents(events: UsageEvents): List<UsageEventRecord> {
        val out = mutableListOf<UsageEventRecord>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> out += UsageEventRecord(event.timeStamp, event.packageName, true)
                UsageEvents.Event.ACTIVITY_PAUSED -> out += UsageEventRecord(event.timeStamp, event.packageName, false)
            }
        }
        return out
    }

    private companion object {
        const val POLL_INTERVAL_MS = 1_000L
        const val LOOKBACK_MS = 10 * 60 * 1_000L
        const val THREAD_NAME = "anchor-usage-poll"
    }
}
