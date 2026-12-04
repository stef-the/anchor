package com.stefthe.anchor.partnerlock.lockout

/**
 * Identity of the current boot, used to detect a reboot reliably instead of inferring it from the
 * elapsed counter. The Android implementation reads `Settings.Global.BOOT_COUNT`. It may return
 * null (unavailable) or throw; the policy treats both as "unknown" and never credits time for it.
 */
fun interface BootIdProvider {
    fun current(): Long?

    companion object {
        /** No boot identity: the policy infers reboots from the elapsed counter only. */
        val Unavailable = BootIdProvider { null }
    }
}
