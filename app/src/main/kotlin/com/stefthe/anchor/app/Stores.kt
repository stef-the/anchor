package com.stefthe.anchor.app

import com.stefthe.anchor.partnerlock.SecretStore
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
        val fields = lines.drop(1).associate { it.substringBefore('=') to it.substringAfter('=').toLongOrNull() }

        fun field(name: String) = checkNotNull(fields[name]) { "lockout state corrupt" }
        return LockoutState(field("failed").toInt(), field("wall"), field("elapsed"), field("saved"))
    }

    override fun save(state: LockoutState) {
        val lines =
            listOf(
                LOCKOUT_VERSION,
                "failed=${state.failedAttempts}",
                "wall=${state.blockedUntilWallMillis}",
                "elapsed=${state.blockedUntilElapsedMillis}",
                "saved=${state.savedElapsedMillis}",
            )
        secret.write(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
    }
}
