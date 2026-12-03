package com.stefthe.anchor.blocking

/**
 * Bridge between the system-created [AnchorAccessibilityService] and consumers.
 * A process-wide object so a listener registered before the service connects is not lost.
 */
object AccessibilityForegroundSource : ForegroundAppSource {
    @Volatile private var listener: ((String) -> Unit)? = null

    @Volatile private var tracker = ForegroundPackageTracker(emptySet())

    override fun start(onForegroundChanged: (String) -> Unit) {
        tracker.reset()
        listener = onForegroundChanged
    }

    override fun stop() {
        listener = null
        tracker.reset()
    }

    internal fun configure(
        ignored: Set<String>,
        passive: Set<String> = setOf(SYSTEM_UI_PACKAGE),
    ) {
        tracker = ForegroundPackageTracker(ignored, passive)
    }

    internal fun onWindowEvent(
        isWindowStateChange: Boolean,
        packageName: CharSequence?,
        className: CharSequence? = null,
    ) {
        tracker.accept(windowEventPackage(isWindowStateChange, packageName, className))?.let { listener?.invoke(it) }
    }
}
