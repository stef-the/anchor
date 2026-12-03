package com.stefthe.anchor.blocking

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent

/** Reports window-state changes only; never reads window content (see accessibility_service_config). */
class AnchorAccessibilityService : AccessibilityService() {
    private var launchers: Set<String> = emptySet()
    private var coordinator: BlockingCoordinator? = null

    public override fun onServiceConnected() {
        launchers = launcherPackages(this)
        AccessibilityForegroundSource.configure(defaultIgnoredPackages(packageName, launchers))
        val overlay = OverlayWindow(this) { performGlobalAction(GLOBAL_ACTION_HOME) }
        val blocking =
            BlockingCoordinator({ BlockingRuntime.config }, defaultIgnoredPackages(packageName, launchers), overlay)
        overlay.onLeave = blocking::leave
        overlay.onTick = blocking::recheck
        coordinator = blocking
        AccessibilityForegroundSource.start(blocking::onForeground)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val isChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val pkg = windowEventPackage(isChange, event.packageName)
        // The tracker drops launchers, but reaching one must still lift the overlay.
        if (pkg in launchers) coordinator?.onForeground(pkg.orEmpty())
        AccessibilityForegroundSource.onWindowEvent(isChange, event.packageName)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        AccessibilityForegroundSource.stop()
        coordinator?.leave()
        super.onDestroy()
    }
}

/** The current home launcher package(s). */
internal fun launcherPackages(context: Context): Set<String> {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return context.packageManager
        .queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
        .map { it.activityInfo.packageName }
        .toSet()
}

/** Own package, system UI and the current home launcher(s). */
internal fun ignoredPackages(context: Context): Set<String> {
    val launchers = launcherPackages(context)
    return defaultIgnoredPackages(context.packageName, launchers)
}
