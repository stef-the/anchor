package com.stefthe.anchor.blocking

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

/** Reports window-state changes only; never reads window content (see accessibility_service_config). */
class AnchorAccessibilityService : AccessibilityService() {
    private var refresher: PackageListRefresher? = null
    private var coordinator: BlockingCoordinator? = null

    @Volatile private var ignored: Set<String> = emptySet()

    @Volatile private var launchers: Set<String> = emptySet()
    private var observer: ContentObserver? = null
    private var packageReceiver: BroadcastReceiver? = null

    public override fun onServiceConnected() {
        val lists = PackageListRefresher({ resolveLists(this) }, SystemClock::elapsedRealtime, REFRESH_MILLIS)
        refresher = lists
        apply(lists.current)
        val overlay = OverlayWindow(this) { performGlobalAction(GLOBAL_ACTION_HOME) }
        val blocking = BlockingCoordinator({ BlockingRuntime.config }, { ignored }, overlay)
        overlay.onLeave = blocking::leave
        overlay.onTick = blocking::recheck
        coordinator = blocking
        AccessibilityForegroundSource.start(blocking::onForeground)
        listenForChanges()
    }

    /**
     * Keyboards and packages change through system settings and installs. The default home has
     * no signal, so window events also re-resolve (throttled).
     */
    private fun listenForChanges() {
        stopListening()
        val changed = Handler(Looper.getMainLooper())
        val obs =
            object : ContentObserver(changed) {
                override fun onChange(selfChange: Boolean) = refresh(force = true)
            }
        listOf(Settings.Secure.ENABLED_INPUT_METHODS, Settings.Secure.DEFAULT_INPUT_METHOD).forEach {
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(it), false, obs)
        }
        observer = obs
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) = refresh(force = true)
            }
        val filter =
            IntentFilter().apply {
                listOf(
                    Intent.ACTION_PACKAGE_ADDED,
                    Intent.ACTION_PACKAGE_REMOVED,
                    Intent.ACTION_PACKAGE_CHANGED,
                    Intent.ACTION_PACKAGE_REPLACED,
                ).forEach(::addAction)
                addDataScheme("package")
            }
        registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        packageReceiver = receiver
    }

    private fun stopListening() {
        observer?.let { contentResolver.unregisterContentObserver(it) }
        packageReceiver?.let { runCatching { unregisterReceiver(it) } }
        observer = null
        packageReceiver = null
    }

    private fun refresh(force: Boolean) {
        val r = refresher ?: return
        if (r.refresh(force)) apply(r.current)
    }

    private fun apply(lists: PackageLists) {
        launchers = lists.launchers
        ignored = lists.ignored(packageName)
        AccessibilityForegroundSource.configure(ignored, lists.transient())
        coordinator?.recheck()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val isChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (isChange) refresh(force = false)
        val pkg = windowEventPackage(isChange, event.packageName, event.className)
        // The tracker drops launchers, but reaching one must still lift the overlay.
        if (pkg in launchers) coordinator?.onForeground(pkg.orEmpty())
        AccessibilityForegroundSource.onWindowEvent(isChange, event.packageName, event.className)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        stopListening()
        refresher = null
        AccessibilityForegroundSource.stop()
        coordinator?.leave()
        super.onDestroy()
    }

    private companion object {
        const val REFRESH_MILLIS = 3_000L
    }
}

internal fun resolveLists(context: Context) = PackageLists(launcherPackages(context), inputMethodPackages(context))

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
