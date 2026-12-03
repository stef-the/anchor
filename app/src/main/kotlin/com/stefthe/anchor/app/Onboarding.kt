package com.stefthe.anchor.app

/** Each permission Anchor needs, with the plain-language reason shown before the user is sent to Settings. */
enum class AnchorPermission(
    val title: String,
    val reason: String,
) {
    Accessibility(
        "Accessibility service",
        "Anchor uses it only to see which app is in front, so it can bring you back to focus when a " +
            "blocked app opens. It never reads what is on screen.",
    ),
    UsageAccess(
        "Usage access",
        "A backup way to tell which app is open if the accessibility service is switched off.",
    ),
    DrawOverApps(
        "Display over other apps",
        "Lets Anchor show its block screen on top of a blocked app.",
    ),
    Notifications(
        "Notifications",
        "Shows that a focus session is running and when it ends.",
    ),
}

/** Reads whether a permission is currently granted. Android implementation lives in [AndroidPermissionGateway]. */
fun interface PermissionChecker {
    fun isGranted(permission: AnchorPermission): Boolean
}

/**
 * Onboarding state machine: one step per permission, in order. Re-[refresh] after the user returns
 * from Settings. A permission can be skipped here, but [allGranted] tells the UI what is still missing.
 */
class OnboardingState(
    private val checker: PermissionChecker,
    private val steps: List<AnchorPermission> = AnchorPermission.entries,
) {
    var index: Int = 0
        private set
    private var granted: Set<AnchorPermission> = emptySet()

    init {
        refresh()
    }

    val current: AnchorPermission? get() = steps.getOrNull(index)
    val finished: Boolean get() = index >= steps.size
    val allGranted: Boolean get() = granted.size == steps.size

    fun isGranted(permission: AnchorPermission): Boolean = permission in granted

    fun refresh() {
        granted = steps.filterTo(mutableSetOf(), checker::isGranted)
    }

    /** Advances to the next step (or to finished). */
    fun next() {
        if (!finished) index++
    }

    fun back() {
        if (index > 0) index--
    }
}
