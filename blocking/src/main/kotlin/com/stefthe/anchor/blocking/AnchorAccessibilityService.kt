package com.stefthe.anchor.blocking

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent

/** Reports window-state changes only; never reads window content (see accessibility_service_config). */
class AnchorAccessibilityService : AccessibilityService() {
    public override fun onServiceConnected() {
        AccessibilityForegroundSource.configure(ignoredPackages(this))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        AccessibilityForegroundSource.onWindowEvent(
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            event.packageName,
        )
    }

    override fun onInterrupt() = Unit
}

/** Own package, system UI and the current home launcher(s). */
internal fun ignoredPackages(context: Context): Set<String> {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val launchers =
        context.packageManager
            .queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
            .toSet()
    return defaultIgnoredPackages(context.packageName, launchers)
}
