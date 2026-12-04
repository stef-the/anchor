package com.stefthe.anchor.blocking

import com.stefthe.anchor.core.Session

/** What the app supplies once it owns the real stores. See [BlockingRuntime]. */
class BlockingConfig(
    val session: Session,
    val blockList: Set<String>,
    val controller: EarlyEndController,
)

/**
 * Seam to `app`: it installs the config (block list, session, controller built from the real
 * SecretStore and lockout store). Until then nothing is blocked. Tracked in a follow-up issue.
 */
object BlockingRuntime {
    @Volatile var config: BlockingConfig? = null
}

/** Shows or hides the full-screen overlay. */
interface OverlayHost {
    fun show(prompt: EndEarlyPrompt)

    fun hide()
}

/** Turns foreground changes into overlay show/hide. Pure JVM; the host is the Android glue. */
class BlockingCoordinator(
    private val config: () -> BlockingConfig?,
    private val ignored: () -> Set<String>,
    private val host: OverlayHost,
) {
    private var last: String? = null
    private var shown = false

    fun onForeground(packageName: String) {
        last = packageName
        recheck()
    }

    /** The user left the blocked app (home pressed or "Go home" chosen). */
    fun leave() {
        last = null
        recheck()
    }

    /** Re-evaluates the last foreground package, e.g. once the session ended or completed. */
    fun recheck() {
        val cfg = config()
        val pkg = last
        val block = cfg != null && pkg != null && BlockDecider(cfg.session, cfg.blockList, ignored()).shouldBlock(pkg)
        when {
            block && !shown -> host.show(EndEarlyPrompt(checkNotNull(cfg).controller)).also { shown = true }
            !block && shown -> host.hide().also { shown = false }
        }
    }
}
