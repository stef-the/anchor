package com.stefthe.anchor.app

import com.stefthe.anchor.core.FakeClock
import com.stefthe.anchor.core.SessionState
import com.stefthe.anchor.partnerlock.SecretStore
import com.stefthe.anchor.partnerlock.pin.PinHasher
import com.stefthe.anchor.partnerlock.pin.PinVerifier
import com.stefthe.anchor.partnerlock.pin.StoredPin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class MemoryStore : SecretStore {
    var value: ByteArray? = null

    override fun read() = value

    override fun write(value: ByteArray) {
        this.value = value
    }

    override fun clear() {
        value = null
    }
}

class OnboardingStateTest {
    private val grantedSet = mutableSetOf<AnchorPermission>()
    private val state = OnboardingState(PermissionChecker { it in grantedSet })

    @Test
    fun walksThroughEveryPermissionInOrder() {
        val seen = mutableListOf<AnchorPermission>()
        while (!state.finished) {
            seen += state.current!!
            state.next()
        }
        assertEquals(AnchorPermission.entries, seen)
        assertNull(state.current)
        state.next()
        assertTrue(state.finished)
    }

    @Test
    fun refreshPicksUpGrants() {
        assertFalse(state.isGranted(AnchorPermission.Accessibility))
        assertFalse(state.allGranted)
        grantedSet += AnchorPermission.entries
        state.refresh()
        assertTrue(state.isGranted(AnchorPermission.Accessibility))
        assertTrue(state.allGranted)
    }

    @Test
    fun backStopsAtFirstStep() {
        state.back()
        assertEquals(0, state.index)
        state.next()
        state.back()
        assertEquals(0, state.index)
    }

    @Test
    fun everyPermissionExplainsWhy() {
        assertTrue(AnchorPermission.entries.all { it.reason.length > 20 && it.title.isNotBlank() })
    }
}

class BlockListSelectionTest {
    private val apps = listOf(AppEntry("com.b", "Browser"), AppEntry("com.a", "arcade"), AppEntry("org.x", "Chat"))

    @Test
    fun sortsAndFiltersCaseInsensitivelyByLabelOrPackage() {
        val sel = BlockListSelection(apps)
        assertEquals(listOf("arcade", "Browser", "Chat"), sel.filter("  ").map { it.label })
        assertEquals(listOf("Chat"), sel.filter("CHA").map { it.label })
        assertEquals(listOf("Chat"), sel.filter("org.").map { it.label })
        assertTrue(sel.filter("zzz").isEmpty())
    }

    @Test
    fun toggleSelectsAndDeselects() {
        val sel = BlockListSelection(apps, setOf("com.a"))
        assertTrue(sel.isSelected("com.a"))
        sel.toggle("com.a")
        sel.toggle("com.b")
        assertEquals(setOf("com.b"), sel.selected)
    }
}

class PinSetupTest {
    private val store = MemoryStore()
    private val setup = PinSetup(PinHasher(iterations = 1), store)

    private fun submit(
        a: String,
        b: String,
    ): Pair<PinResult, Pair<CharArray, CharArray>> {
        val x = a.toCharArray()
        val y = b.toCharArray()
        return setup.submit(x, y) to (x to y)
    }

    @Test
    fun matchingPinIsHashedStoredAndInputsWiped() {
        val (result, arrays) = submit("123456", "123456")
        assertEquals(PinResult.Saved, result)
        assertTrue(setup.isSet())
        val saved = String(store.value!!, Charsets.UTF_8)
        assertFalse(saved.contains("123456"))
        val stored = StoredPin.parse(saved)!!
        assertTrue(PinVerifier().verify("123456".toCharArray(), stored))
        assertTrue(arrays.first.all { it == '\u0000' } && arrays.second.all { it == '\u0000' })
    }

    @Test
    fun existingPinCannotBeOverwritten() {
        assertEquals(PinResult.Saved, submit("123456", "123456").first)
        val before = store.value!!.copyOf()
        assertEquals(PinResult.AlreadySet, submit("654321", "654321").first)
        assertArrayEquals(before, store.value)
    }

    @Test
    fun rejectionsStoreNothingAndStillWipe() {
        val cases =
            mapOf(
                ("12345" to "12345") to PinResult.TooShort,
                ("12345a" to "12345a") to PinResult.NotDigits,
                ("123456" to "123457") to PinResult.Mismatch,
                ("1".repeat(65) to "1".repeat(65)) to PinResult.TooLong,
            )
        cases.forEach { (input, expected) ->
            val (result, arrays) = submit(input.first, input.second)
            assertEquals(expected, result)
            assertTrue(arrays.first.all { it == '\u0000' } && arrays.second.all { it == '\u0000' })
        }
        assertFalse(setup.isSet())
    }

    @Test
    fun everyResultHasADistinctMessage() {
        assertEquals(
            PinResult.entries.size,
            PinResult.entries
                .map(::pinMessage)
                .toSet()
                .size,
        )
    }
}

class StartSessionStateTest {
    private val clock = FakeClock()

    @Test
    fun clampsMinutes() {
        val s = StartSessionState(clock, partnerPinSet = true)
        s.setMinutes(1)
        assertEquals(StartSessionState.MIN_MINUTES, s.minutes)
        s.setMinutes(10_000)
        assertEquals(StartSessionState.MAX_MINUTES, s.minutes)
    }

    @Test
    fun partnerLockNeedsAPin() {
        val without = StartSessionState(clock, partnerPinSet = false).apply { setPartnerLock(true) }
        assertFalse(without.partnerLock)
        val with = StartSessionState(clock, partnerPinSet = true).apply { setPartnerLock(true) }
        assertTrue(with.partnerLock)
    }

    @Test
    fun startCreatesActiveSessionOnlyWithBlockedApps() {
        val s = StartSessionState(clock, partnerPinSet = true).apply { setMinutes(30) }
        assertNull(s.start(emptySet()))
        val started = s.start(setOf("com.a"))
        assertNotNull(started)
        assertEquals(SessionState.Active, started!!.session.state)
        assertEquals(30 * 60_000L, started.session.remainingMillis())
        assertEquals(setOf("com.a"), started.blockedPackages)
    }
}

class AesGcmSecretStoreTest {
    private val key =
        javax.crypto.KeyGenerator
            .getInstance("AES")
            .apply { init(256) }
            .generateKey()
    private val file =
        java.io.File
            .createTempFile("pin", ".bin")
            .apply { delete() }

    @Test
    fun roundTripsAndClears() {
        val store = AesGcmSecretStore(file, keyProvider = { key })
        assertNull(store.read())
        store.write("secret".toByteArray())
        assertArrayEquals("secret".toByteArray(), store.read())
        assertFalse(String(file.readBytes()).contains("secret"))
        store.clear()
        assertNull(store.read())
    }

    @Test
    fun tamperedOrWrongKeyReadsAsNull() {
        val store = AesGcmSecretStore(file, keyProvider = { key })
        store.write("secret".toByteArray())
        val other =
            javax.crypto.KeyGenerator
                .getInstance("AES")
                .apply { init(256) }
                .generateKey()
        assertNull(AesGcmSecretStore(file, keyProvider = { other }).read())
        file.writeBytes(file.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertNull(store.read())
        file.writeBytes(ByteArray(3))
        assertNull(store.read())
        assertTrue(store.hasData())
        file.delete()
    }
}
