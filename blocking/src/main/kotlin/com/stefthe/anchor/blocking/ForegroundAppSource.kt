package com.stefthe.anchor.blocking

/**
 * Emits the package name of the app that just came to the foreground.
 *
 * Lives in `blocking` for now; it may move to `core` once that module's API settles.
 * Implementations deliver only real changes: ignored packages and repeats are filtered.
 */
interface ForegroundAppSource {
    /** Begin delivering foreground package changes to [onForegroundChanged]. Replaces any prior listener. */
    fun start(onForegroundChanged: (String) -> Unit)

    /** Stop delivering changes. Safe to call when not started. */
    fun stop()
}
