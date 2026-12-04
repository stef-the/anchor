package com.stefthe.anchor.app

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.stefthe.anchor.blocking.BlockingRuntime
import com.stefthe.anchor.core.Clock
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.pin.PinHasher
import java.io.File

object AndroidClock : Clock {
    override fun elapsedMillis() = SystemClock.elapsedRealtime()

    override fun nowMillis() = System.currentTimeMillis()
}

/**
 * The real stores and the session runtime, built once per process (see `AnchorApplication`).
 * Every file is AES-GCM sealed with the Keystore key, so tampering reads as corrupt, not as absent.
 */
class AppServices(
    private val context: Context,
    val clock: Clock = AndroidClock,
) {
    private fun sealed(name: String) = AesGcmSecretStore(File(context.filesDir, name), KeystoreKeys::aesKey)

    val pinSecret = sealed("partner_pin.bin")
    val pins = PinStore(pinSecret)
    private val lockoutStore = SecretLockoutStore(sealed("lockout.bin"))
    private val bootIds =
        BootCountProvider { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }
    val runtime =
        SessionRuntime(clock, pins, lockoutStore, SessionStore(sealed("session.bin")), bootIds) {
            BlockingRuntime.config = it
        }
    val pinSetup = PinSetup(PinHasher(), pinSecret, pinSecret::hasData)
    val pinChange =
        PinChange(
            PinHasher(),
            pins,
            pinSecret,
            LockoutPolicy(lockoutStore, clock, bootIds = bootIds),
            runtime::isActive,
        )
}
