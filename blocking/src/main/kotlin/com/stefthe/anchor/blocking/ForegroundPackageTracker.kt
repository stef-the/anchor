package com.stefthe.anchor.blocking

/** Packages that are never reported: own app, launchers, system UI. */
fun defaultIgnoredPackages(
    ownPackage: String,
    launcherPackages: Set<String>,
    transient: Set<String> = emptySet(),
): Set<String> = launcherPackages + ownPackage + SYSTEM_UI_PACKAGE + transient

const val SYSTEM_UI_PACKAGE = "com.android.systemui"

/**
 * Windows that overlay the app in front without replacing it: system UI, permission and
 * install dialogs, and the enabled keyboards ([inputMethods]). Passive: never reported, never
 * resets the tracker.
 */
fun transientPackages(inputMethods: Set<String>): Set<String> = inputMethods + TRANSIENT_SYSTEM_PACKAGES

private val TRANSIENT_SYSTEM_PACKAGES =
    setOf(
        SYSTEM_UI_PACKAGE,
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )

private const val INPUT_METHOD_WINDOW_PREFIX = "android.inputmethodservice."

/** True for a keyboard window by class name, which covers keyboards not in the enabled list. */
fun isInputMethodWindow(className: CharSequence?): Boolean = className?.startsWith(INPUT_METHOD_WINDOW_PREFIX) == true

/** Maps an accessibility event to a package name, or null when it carries no usable one. */
fun windowEventPackage(
    isWindowStateChange: Boolean,
    packageName: CharSequence?,
    className: CharSequence? = null,
): String? =
    packageName
        ?.toString()
        ?.takeIf { isWindowStateChange && it.isNotBlank() }
        ?.let { if (isInputMethodWindow(className)) SYSTEM_UI_PACKAGE else it }

/**
 * Filters ignored packages and drops repeats. Ignored packages reset the last reported
 * package (A -> home -> A reports A again), except [passive] ones such as system UI,
 * which overlay the app without leaving it (A -> shade -> A reports A once).
 */
class ForegroundPackageTracker(
    private val ignored: Set<String>,
    private val passive: Set<String> = setOf(SYSTEM_UI_PACKAGE),
) {
    private var last: String? = null

    /** Returns [packageName] if it is a new, non-ignored foreground app; otherwise null. */
    fun accept(packageName: String?): String? {
        if (packageName in ignored && packageName !in passive) last = null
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

/**
 * The package whose resume is the newest event, or null if none, if the newest event is a
 * pause (nothing in front, e.g. screen off), or if it is older than [maxAgeMs] before [now].
 */
fun latestForegroundPackage(
    events: List<UsageEventRecord>,
    now: Long = 0,
    maxAgeMs: Long = Long.MAX_VALUE,
): String? =
    events
        .sortedBy { it.timestamp }
        .lastOrNull()
        ?.takeIf { it.isForeground && now - it.timestamp <= maxAgeMs }
        ?.packageName
