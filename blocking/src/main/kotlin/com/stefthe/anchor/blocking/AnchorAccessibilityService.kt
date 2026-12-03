package com.stefthe.anchor.blocking

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

/** Reports window-state changes only; never reads window content (see accessibility_service_config). */
class AnchorAccessibilityService : AccessibilityService() {
    private var launchers: Set<String> = emptySet()
    private var coordinator: BlockingCoordinator? = null

    public override fun onServiceConnected() {
        launchers = launcherPackages(this)
        val transient = transientPackages(inputMethodPackages(this))
        val ignored = defaultIgnoredPackages(packageName, launchers, transient)
        AccessibilityForegroundSource.configure(ignored, transient)
        val overlay = OverlayWindow(this) { performGlobalAction(GLOBAL_ACTION_HOME) }
        val blocking =
            BlockingCoordinator({ BlockingRuntime.config }, ignored, overlay)
        overlay.onLeave = blocking::leave
        overlay.onTick = blocking::recheck
        coordinator = blocking
        AccessibilityForegroundSource.start(blocking::onForeground)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val isChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val pkg = windowEventPackage(isChange, event.packageName, event.className)
        // The tracker drops launchers, but reaching one must still lift the overlay.
        if (pkg in launchers) coordinator?.onForeground(pkg.orEmpty())
        AccessibilityForegroundSource.onWindowEvent(isChange, event.packageName, event.className)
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

/** Packages of the enabled keyboards. */
internal fun inputMethodPackages(context: Context): Set<String> =
    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
        .enabledInputMethodList
        .map { it.packageName }
        .toSet()

/** Own package, system UI and the current home launcher(s). */
internal fun ignoredPackages(context: Context): Set<String> {
    val launchers = launcherPackages(context)
    return defaultIgnoredPackages(context.packageName, launchers)
}
