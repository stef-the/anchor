package com.stefthe.anchor.app

import com.stefthe.anchor.blocking.BlockingConfig
import com.stefthe.anchor.blocking.EarlyEndResult
import com.stefthe.anchor.core.FakeClock
import com.stefthe.anchor.core.SessionSnapshot
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.SecretStore
import com.stefthe.anchor.partnerlock.lockout.BootIdProvider
import com.stefthe.anchor.partnerlock.lockout.LockoutPolicy
import com.stefthe.anchor.partnerlock.lockout.LockoutState
import com.stefthe.anchor.partnerlock.pin.PinHasher
import com.stefthe.anchor.partnerlock.pin.PinVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private const val OLD = "lockout1\nfailed=3\nwall=10\nelapsed=20\nsaved=30"

private class FakeSecret : SecretStore {
    var value: ByteArray? = null
    var corrupt = false
    var failWrites = false

    override fun read(): ByteArray? = if (corrupt) throw SecretUnreadableException() else value

    override fun write(value: ByteArray) {
        if (failWrites) throw IOException("disk")
        this.value = value
    }

    override fun clear() {
        value = null
    }
}

private val hasher = PinHasher(iterations = 1)

class StoresTest {
    @Test
    fun pinStoreTellsAbsentFromCorruptFromPresent() {
        val secret = FakeSecret()
        val pins = PinStore(secret)
        assertEquals(PinState.Absent, pins.state())
        secret.value = "garbage".toByteArray()
        assertEquals(PinState.Corrupt, pins.state())
        secret.value = null
        secret.corrupt = true
        assertEquals(PinState.Corrupt, pins.state())
        secret.corrupt = false
        secret.write(hasher.hash("123456".toCharArray()).serialize().toByteArray())
        assertTrue(pins.state() is PinState.Present)
    }

    @Test
    fun lockoutStoreRoundTripsAndFailsClosed() {
        val secret = FakeSecret()
        val store = SecretLockoutStore(secret)
        assertEquals(LockoutState(), store.load())
        val state = LockoutState(3, 10, 20, 30)
        store.save(state)
        assertEquals(state, store.load())
        secret.value = "lockout1\n1\nx\n3\n4".toByteArray()
        assertThrows(IllegalStateException::class.java) { store.load() }
        secret.value = "nope".toByteArray()
        assertThrows(IllegalStateException::class.java) { store.load() }
        secret.corrupt = true
        assertThrows(SecretUnreadableException::class.java) { store.load() }
    }

    @Test
    fun lockoutStorePersistsBootIdAndCredit() {
        val secret = FakeSecret()
        val store = SecretLockoutStore(secret)
        val state = LockoutState(3, 10, 20, 30, bootId = 7, rebootCreditUsedMillis = 5)
        store.save(state)
        assertEquals(state, store.load())
        store.save(state.copy(bootId = null))
        assertEquals(null, store.load().bootId)
    }

    @Test
    fun oldLockoutRecordLoadsWithoutBootId() {
        val secret = FakeSecret()
        secret.value = OLD.toByteArray()
        assertEquals(LockoutState(3, 10, 20, 30), SecretLockoutStore(secret).load())
    }

    @Test
    fun malformedBootFieldsFailClosed() {
        val secret = FakeSecret()
        for (extra in listOf("boot=x", "boot=", "boot=0", "boot=-5", "credit=x", "credit=")) {
            secret.value = (OLD + "\n" + extra).toByteArray()
            assertThrows(IllegalStateException::class.java) { SecretLockoutStore(secret).load() }
        }
    }

    @Test
    fun bootCountProviderReturnsValueOrNullOnFailure() {
        assertEquals(42L, BootCountProvider { 42 }.current())
        assertEquals(null, BootCountProvider { error("missing") }.current())
        assertEquals(null, BootCountProvider { -1 }.current())
    }

    @Test
    fun sessionStoreRoundTripsAndFlagsCorruption() {
        val secret = FakeSecret()
        val store = SessionStore(secret)
        assertTrue(store.load() === SessionLoad.None)
        val record = SessionRecord(SessionSnapshot(SessionState.Active, 1, 2, 3, 4, 5), setOf("a.b", "c.d"), true)
        store.save(record)
        assertEquals(record, (store.load() as SessionLoad.Found).record)
        secret.value = "session1\nBogus\n1\n2\n3\n4\n5\ntrue\na".toByteArray()
        assertTrue(store.load() === SessionLoad.Corrupt)
        secret.value = "session1\nActive\n1\n2\n3\n4\n5\nmaybe\na".toByteArray()
        assertTrue(store.load() === SessionLoad.Corrupt)
        secret.corrupt = true
        assertTrue(store.load() === SessionLoad.Corrupt)
        secret.corrupt = false
        store.clear()
        assertTrue(store.load() === SessionLoad.None)
    }
}

class SessionRuntimeTest {
    private val clock = FakeClock(elapsedMillis = 1_000_000, nowMillis = 1_700_000_000_000)
    private val pinSecret = FakeSecret()
    private val lockSecret = FakeSecret()
    private val sessionSecret = FakeSecret()
    private var installed: BlockingConfig? = null

    private fun runtime() =
        SessionRuntime(
            clock,
            PinStore(pinSecret),
            SecretLockoutStore(lockSecret),
            SessionStore(sessionSecret),
            BootIdProvider.Unavailable,
        ) {
            installed = it
        }

    private fun setPin(pin: String = "123456") {
        pinSecret.write(hasher.hash(pin.toCharArray()).serialize().toByteArray())
    }

    private val apps = setOf("com.game")

    @Test
    fun startInstallsConfigWithBlockListAndPersists() {
        val rt = runtime()
        assertEquals(StartResult.Started, rt.start(apps, 25, false))
        assertEquals(apps, installed!!.blockList)
        assertEquals(SessionState.Active, installed!!.session.state)
        assertTrue(rt.isActive())
        assertEquals(25 * 60_000L, rt.status()?.remainingMillis)
        assertNotNull(sessionSecret.value)
    }

    @Test
    fun refusesBadStarts() {
        val rt = runtime()
        assertEquals(StartResult.NothingToBlock, rt.start(emptySet(), 25, false))
        assertEquals(StartResult.NoPin, rt.start(apps, 25, true))
        pinSecret.value = "garbage".toByteArray()
        assertEquals(StartResult.PinUnreadable, rt.start(apps, 25, true))
        pinSecret.value = null
        setPin()
        lockSecret.corrupt = true
        assertEquals(StartResult.StoreError, rt.start(apps, 25, true))
        lockSecret.corrupt = false
        sessionSecret.failWrites = true
        assertEquals(StartResult.StoreError, rt.start(apps, 25, true))
        assertNull(installed)
        assertFalse(rt.isActive())
        sessionSecret.failWrites = false
        assertEquals(StartResult.Started, rt.start(apps, 25, true))
        assertEquals(StartResult.AlreadyActive, rt.start(apps, 25, false))
    }

    @Test
    fun lockedSessionEndsOnlyWithTheRightPin() {
        setPin()
        val rt = runtime()
        rt.start(apps, 25, true)
        assertTrue((rt.status()?.locked == true))
        assertFalse(rt.endUnlocked())
        val c = installed!!.controller
        assertTrue(c.attempt("000000".toCharArray()) is EarlyEndResult.Wrong)
        assertTrue(rt.isActive())
        assertEquals(EarlyEndResult.Ended, c.attempt("123456".toCharArray()))
        assertNull(installed)
        assertNull(sessionSecret.value)
        assertFalse(rt.isActive())
    }

    @Test
    fun lockedSessionNeverEndsIfPinBecomesUnreadableOrRemoved() {
        setPin()
        val rt = runtime()
        rt.start(apps, 25, true)
        val c = installed!!.controller
        pinSecret.corrupt = true
        assertEquals(EarlyEndResult.NoPinSet, c.attempt("123456".toCharArray()))
        pinSecret.corrupt = false
        pinSecret.value = null
        assertEquals(EarlyEndResult.NoPinSet, c.attempt("123456".toCharArray()))
        assertTrue(rt.isActive())
    }

    @Test
    fun lockedSessionStaysBlockedWhenLockoutStateIsUnreadable() {
        setPin()
        val rt = runtime()
        rt.start(apps, 25, true)
        lockSecret.corrupt = true
        assertTrue(installed!!.controller.attempt("123456".toCharArray()) is EarlyEndResult.Blocked)
        assertTrue(rt.isActive())
    }

    @Test
    fun unlockedSessionEndsWithoutPinFromAppOrOverlay() {
        val rt = runtime()
        rt.start(apps, 25, false)
        assertFalse((rt.status()?.locked == true))
        assertTrue(rt.endUnlocked())
        assertNull(installed)
        assertNull(sessionSecret.value)
        rt.start(apps, 25, false)
        assertEquals(EarlyEndResult.NoPinSet, installed!!.controller.attempt("000000".toCharArray()))
        assertTrue(rt.isActive())
        assertEquals(EarlyEndResult.Ended, installed!!.controller.endWithoutPin())
        assertFalse(rt.isActive())
    }

    @Test
    fun unlockedSessionUsesThePlainEndPath() {
        val rt = runtime()
        rt.start(apps, 25, false)
        assertFalse(installed!!.controller.partnerLock)
        assertEquals(EarlyEndResult.Ended, installed!!.controller.endWithoutPin())
        assertFalse(rt.isActive())
        assertNull(sessionSecret.value)
    }

    @Test
    fun lockedSessionRefusesThePlainEndPath() {
        setPin()
        val rt = runtime()
        rt.start(apps, 25, true)
        assertTrue(installed!!.controller.partnerLock)
        assertEquals(EarlyEndResult.LockRequired, installed!!.controller.endWithoutPin())
        assertTrue(rt.isActive())
    }

    @Test
    fun restoredSessionKeepsItsLockMode() {
        setPin()
        runtime().start(apps, 25, true)
        runtime().restore()
        assertEquals(EarlyEndResult.LockRequired, installed!!.controller.endWithoutPin())
        assertTrue(installed!!.controller.partnerLock)
        sessionSecret.value = null
        runtime().start(apps, 25, false)
        installed = null
        val rt = runtime()
        assertEquals(RestoreResult.Resumed, rt.restore())
        assertFalse(installed!!.controller.partnerLock)
        assertEquals(EarlyEndResult.Ended, installed!!.controller.endWithoutPin())
    }

    @Test
    fun missingOrCorruptLockModeRestoresLocked() {
        setPin()
        for (mangle in listOf("lock=maybe", "lock=", "")) {
            sessionSecret.value = null
            runtime().start(apps, 25, false)
            val text = String(sessionSecret.value!!, Charsets.UTF_8).replace("lock=false", mangle)
            sessionSecret.value = text.toByteArray(Charsets.UTF_8)
            installed = null
            val rt = runtime()
            assertEquals(RestoreResult.Resumed, rt.restore())
            assertTrue(installed!!.controller.partnerLock)
            assertEquals(EarlyEndResult.LockRequired, installed!!.controller.endWithoutPin())
            assertTrue(rt.status()!!.locked)
            assertFalse(rt.endUnlocked())
        }
    }

    @Test
    fun restoreResumesLockedSessionWithFrozenListAfterProcessDeath() {
        setPin()
        runtime().start(apps, 25, true)
        installed = null
        clock.advance(60_000)
        val second = runtime()
        assertEquals(RestoreResult.Resumed, second.restore())
        assertEquals(apps, installed!!.blockList)
        assertEquals(24 * 60_000L, second.status()?.remainingMillis)
        assertTrue((second.status()?.locked == true))
        assertEquals(EarlyEndResult.Ended, installed!!.controller.attempt("123456".toCharArray()))
        assertEquals(RestoreResult.Idle, runtime().restore())
    }

    @Test
    fun restoreClearsFinishedSessionAndFlagsCorruptRecord() {
        runtime().start(apps, 5, false)
        clock.advance(6 * 60_000)
        assertEquals(RestoreResult.Idle, runtime().restore())
        assertNull(sessionSecret.value)
        assertNull(installed)
        sessionSecret.value = "junk".toByteArray()
        assertEquals(RestoreResult.Corrupt, runtime().restore())
    }

    @Test
    fun unrestorableSnapshotKeepsBlockingAndTheRecord() {
        setPin()
        val record = SessionRecord(SessionSnapshot(SessionState.Active, 1, 0, 0, 0, 0), apps, true)
        SessionStore(sessionSecret).save(record)
        val rt = runtime()
        assertEquals(RestoreResult.Corrupt, rt.restore())
        assertEquals(apps, installed!!.blockList)
        assertTrue(rt.isActive())
        assertTrue(rt.status()!!.locked)
        assertFalse(rt.endUnlocked())
        assertTrue(installed!!.controller.attempt("000000".toCharArray()) is EarlyEndResult.Wrong)
        assertEquals(EarlyEndResult.Ended, installed!!.controller.attempt("123456".toCharArray()))
        assertNotNull(sessionSecret.value)
    }

    @Test
    fun completedSessionIsCleanedUp() {
        val rt = runtime()
        rt.start(apps, 5, false)
        clock.advance(5 * 60_000)
        assertFalse(rt.isActive())
        assertNull(installed)
        assertNull(rt.status())
        assertFalse(rt.endUnlocked())
    }
}

class PinChangeTest {
    private val clock = FakeClock(elapsedMillis = 1_000_000, nowMillis = 1_700_000_000_000)
    private val secret = FakeSecret()
    private val lockSecret = FakeSecret()
    private var active = false
    private val change =
        PinChange(
            hasher,
            PinStore(secret),
            secret,
            LockoutPolicy(SecretLockoutStore(lockSecret), clock),
            { active },
        )

    private fun set(pin: String) = secret.write(hasher.hash(pin.toCharArray()).serialize().toByteArray())

    private fun stored() = (PinStore(secret).state() as PinState.Present).pin

    private fun c(s: String) = s.toCharArray()

    @Test
    fun changeNeedsCurrentPinAndWipesAll() {
        set("123456")
        val cur = c("123456")
        val a = c("654321")
        val b = c("654321")
        assertEquals(PinChangeResult.Changed, change.change(cur, a, b))
        assertTrue(PinVerifier().verify(c("654321"), stored()))
        assertTrue((cur + a + b).all { it == '\u0000' })
    }

    @Test
    fun wrongCurrentPinIsCountedAndLocksOutLikeTheOverlay() {
        set("123456")
        repeat(3) { assertEquals(PinChangeResult.WrongPin, change.change(c("000000"), c("654321"), c("654321"))) }
        assertEquals(PinChangeResult.WrongPin, change.remove(c("000000")))
        assertTrue(change.remove(c("123456")) is PinChangeResult.Blocked)
        assertTrue(PinVerifier().verify(c("123456"), stored()))
        clock.advance(30_000)
        assertEquals(PinChangeResult.Removed, change.remove(c("123456")))
        assertEquals(PinState.Absent, PinStore(secret).state())
    }

    @Test
    fun refusedDuringSessionAndWhenNothingIsSetOrUnreadable() {
        assertEquals(PinChangeResult.NoPin, change.remove(c("123456")))
        set("123456")
        active = true
        assertEquals(PinChangeResult.SessionActive, change.remove(c("123456")))
        assertEquals(PinChangeResult.SessionActive, change.change(c("123456"), c("654321"), c("654321")))
        active = false
        secret.corrupt = true
        assertEquals(PinChangeResult.NeedsRecovery, change.remove(c("123456")))
        assertEquals(PinChangeResult.NeedsRecovery, change.change(c("123456"), c("654321"), c("654321")))
        secret.corrupt = false
        secret.value = "garbage".toByteArray()
        assertEquals(PinChangeResult.NeedsRecovery, change.remove(c("123456")))
    }

    @Test
    fun invalidNewPinDoesNotBurnAnAttempt() {
        set("123456")
        assertEquals(PinChangeResult.Invalid(PinResult.TooShort), change.change(c("123456"), c("1"), c("1")))
        assertEquals(PinChangeResult.Invalid(PinResult.Mismatch), change.change(c("123456"), c("654321"), c("654322")))
        assertNull(lockSecret.value)
    }

    @Test
    fun unreadableLockoutBlocksWithoutChecking() {
        set("123456")
        lockSecret.corrupt = true
        assertEquals(PinChangeResult.Blocked(0), change.remove(c("123456")))
        assertTrue(PinVerifier().verify(c("123456"), stored()))
    }

    @Test
    fun failedWritesAreReported() {
        set("123456")
        secret.failWrites = true
        assertEquals(PinChangeResult.WriteFailed, change.change(c("123456"), c("654321"), c("654321")))
        val failing =
            object : SecretStore by secret {
                override fun clear() = throw IOException("disk")
            }
        val policy = LockoutPolicy(SecretLockoutStore(FakeSecret()), clock)
        val rm = PinChange(hasher, PinStore(secret), failing, policy, { false })
        assertEquals(PinChangeResult.WriteFailed, rm.remove(c("123456")))
    }

    @Test
    fun everyResultHasADistinctMessage() {
        val results =
            listOf(
                PinChangeResult.Changed,
                PinChangeResult.Removed,
                PinChangeResult.WrongPin,
                PinChangeResult.Blocked(5_000),
                PinChangeResult.Blocked(0),
                PinChangeResult.SessionActive,
                PinChangeResult.NoPin,
                PinChangeResult.NeedsRecovery,
                PinChangeResult.WriteFailed,
                PinChangeResult.Invalid(PinResult.Mismatch),
            )
        assertEquals(results.size, results.map(::pinChangeMessage).toSet().size)
    }
}
