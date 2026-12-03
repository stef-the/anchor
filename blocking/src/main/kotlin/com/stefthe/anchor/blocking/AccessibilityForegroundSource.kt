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

    internal fun configure(ignored: Set<String>) {
        tracker = ForegroundPackageTracker(ignored)
    }

    internal fun onWindowEvent(
        isWindowStateChange: Boolean,
        packageName: CharSequence?,
    ) {
        tracker.accept(windowEventPackage(isWindowStateChange, packageName))?.let { listener?.invoke(it) }
    }
}
