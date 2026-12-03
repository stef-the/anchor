package com.stefthe.anchor.app

/**
 * Start-session form state. Starting goes through [SessionRuntime.start], which refuses a locked
 * session unless it can be fully enforced.
 */
class StartSessionState(
    val partnerPinSet: Boolean,
    val pinUnreadable: Boolean = false,
) {
    var minutes: Int = DEFAULT_MINUTES
        private set
    var partnerLock: Boolean = false
        private set

    fun setMinutes(value: Int) {
        minutes = value.coerceIn(MIN_MINUTES, MAX_MINUTES)
    }

    /** Ignored (stays off) unless a readable partner PIN has been set up. */
    fun setPartnerLock(on: Boolean) {
        partnerLock = on && partnerPinSet
    }

    fun start(
        runtime: SessionRuntime,
        blockedPackages: Set<String>,
    ): StartResult = runtime.start(blockedPackages, minutes, partnerLock)

    companion object {
        const val MIN_MINUTES = 5
        const val MAX_MINUTES = 240
        const val DEFAULT_MINUTES = 25
    }
}

internal fun startMessage(result: StartResult): String =
    when (result) {
        StartResult.Started -> "Session started."
        StartResult.AlreadyActive -> "A session is already running."
        StartResult.NothingToBlock -> "Choose at least one app to block."
        StartResult.NoPin -> "Set a partner PIN before using Partner Lock."
        StartResult.PinUnreadable -> "The stored partner PIN is unreadable, so Partner Lock cannot start."
        StartResult.StoreError -> "Could not save the session safely, so it was not started. Try again."
    }
