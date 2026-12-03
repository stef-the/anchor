package com.stefthe.anchor.blocking

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process

/**
 * Fallback detector: polls UsageStats events. Does nothing (no crash) until the user
 * grants usage access; permission is re-checked on every poll so a later grant works.
 */
class UsageStatsForegroundSource(
    private val context: Context,
    private val tracker: ForegroundPackageTracker,
    private val now: () -> Long = System::currentTimeMillis,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
) : ForegroundAppSource {
    private val handler = Handler(Looper.getMainLooper())
    private var listener: ((String) -> Unit)? = null
    private val tick =
        object : Runnable {
            override fun run() {
                poll()
                handler.postDelayed(this, pollIntervalMs)
            }
        }

    override fun start(onForegroundChanged: (String) -> Unit) {
        listener = onForegroundChanged
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    override fun stop() {
        handler.removeCallbacks(tick)
        listener = null
        tracker.reset()
    }

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Queries once; reports a new foreground package to the listener. Returns it, or null. */
    fun poll(): String? {
        if (!hasUsageAccess()) return null
        val end = now()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val pkg = tracker.accept(latestForegroundPackage(readEvents(manager.queryEvents(end - LOOKBACK_MS, end))))
        pkg?.let { listener?.invoke(it) }
        return pkg
    }

    private fun readEvents(events: UsageEvents): List<UsageEventRecord> {
        val out = mutableListOf<UsageEventRecord>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val resumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            out += UsageEventRecord(event.timeStamp, event.packageName, resumed)
        }
        return out
    }

    private companion object {
        const val POLL_INTERVAL_MS = 1_000L
        const val LOOKBACK_MS = 10 * 60 * 1_000L
    }
}
