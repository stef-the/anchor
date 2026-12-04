package com.stefthe.anchor.app

import com.stefthe.anchor.partnerlock.SecretStore
import com.stefthe.anchor.partnerlock.lockout.BootIdProvider
import com.stefthe.anchor.partnerlock.lockout.LockoutState
import com.stefthe.anchor.partnerlock.lockout.LockoutStore
import com.stefthe.anchor.partnerlock.pin.StoredPin
import java.io.IOException

/** What the secret store holds for the partner PIN. [Corrupt] is locked-and-needs-recovery, never "no PIN". */
sealed interface PinState {
    data object Absent : PinState

    data object Corrupt : PinState

    class Present(
        val pin: StoredPin,
    ) : PinState
}

/** Reads the partner PIN hash from a [SecretStore], telling absent apart from unreadable. */
class PinStore(
    private val secret: SecretStore,
) {
    fun state(): PinState =
        try {
            val raw = secret.read()
            if (raw == null) {
                PinState.Absent
            } else {
                StoredPin.parse(String(raw, Charsets.UTF_8))?.let { PinState.Present(it) } ?: PinState.Corrupt
            }
        } catch (_: IOException) {
            PinState.Corrupt
        }
}

/**
 * Boot identity from `Settings.Global.BOOT_COUNT` (via [read], which throws if unset). Any failure or
 * non-positive value is "unknown", so the policy falls back conservatively and never shortens a block.
 */
class BootCountProvider(
    private val read: () -> Int,
) : BootIdProvider {
    override fun current(): Long? = runCatching { read().toLong() }.getOrNull()?.takeIf { it > 0 }
}

private const val LOCKOUT_VERSION = "lockout1"

/**
 * [LockoutStore] over a [SecretStore] (authenticated, so tampering is detected). Absent means never
 * saved; anything unreadable or malformed throws, so the policy fails closed instead of resetting.
 */
class SecretLockoutStore(
    private val secret: SecretStore,
) : LockoutStore {
    override fun load(): LockoutState {
        val raw = secret.read() ?: return LockoutState()
        val lines = String(raw, Charsets.UTF_8).split('\n')
        check(lines[0] == LOCKOUT_VERSION) { "lockout state corrupt" }
        val fields = lines.drop(1).associate { it.substringBefore('=') to it.substringAfter('=') }

        fun field(name: String) = checkNotNull(fields[name]?.toLongOrNull()) { "lockout state corrupt" }

        // Absent = an older record (or no boot id known); present but malformed or non-positive = corrupt:
        // fail closed.
        fun optional(name: String) = fields[name]?.let { checkNotNull(it.toLongOrNull()) { "lockout state corrupt" } }
        return LockoutState(
            field("failed").toInt(),
            field("wall"),
            field("elapsed"),
            field("saved"),
            optional("boot")?.also { check(it > 0) { "lockout state corrupt" } },
            optional("credit") ?: 0,
        )
    }

    override fun save(state: LockoutState) {
        val lines =
            listOf(
                LOCKOUT_VERSION,
                "failed=${state.failedAttempts}",
                "wall=${state.blockedUntilWallMillis}",
                "elapsed=${state.blockedUntilElapsedMillis}",
                "saved=${state.savedElapsedMillis}",
                "credit=${state.rebootCreditUsedMillis}",
            ) + listOfNotNull(state.bootId?.let { "boot=$it" })
        secret.write(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
    }
}
