package com.stefthe.anchor.blocking

/** Packages that are never reported: own app, launchers, system UI. */
fun defaultIgnoredPackages(
    ownPackage: String,
    launcherPackages: Set<String>,
): Set<String> = launcherPackages + ownPackage + SYSTEM_UI_PACKAGE

private const val SYSTEM_UI_PACKAGE = "com.android.systemui"

/** Maps an accessibility event to a package name, or null when it carries no usable one. */
fun windowEventPackage(
    isWindowStateChange: Boolean,
    packageName: CharSequence?,
): String? = packageName?.toString()?.takeIf { isWindowStateChange && it.isNotBlank() }

/**
 * Filters ignored packages and drops repeats. Ignored packages do not reset the last
 * reported package, so app A -> notification shade -> app A reports A only once.
 */
class ForegroundPackageTracker(
    private val ignored: Set<String>,
) {
    private var last: String? = null

    /** Returns [packageName] if it is a new, non-ignored foreground app; otherwise null. */
    fun accept(packageName: String?): String? {
        val accepted = packageName?.takeIf { it.isNotBlank() && it !in ignored && it != last }
        if (accepted != null) last = accepted
        return accepted
    }

    fun reset() {
        last = null
    }
}

/** One decoded UsageEvents entry, reduced to what selection needs. */
data class UsageEventRecord(
    val timestamp: Long,
    val packageName: String,
    val isForeground: Boolean,
)

/** The package of the most recent foreground event, or null if none. */
fun latestForegroundPackage(events: List<UsageEventRecord>): String? =
    events.filter { it.isForeground }.maxByOrNull { it.timestamp }?.packageName
