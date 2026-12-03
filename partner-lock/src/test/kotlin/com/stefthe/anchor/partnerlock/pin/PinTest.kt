package com.stefthe.anchor.partnerlock.pin

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PinTest {
    private val hasher = PinHasher(iterations = TEST_ITERATIONS)
    private val verifier = PinVerifier()

    private fun pin(s: String = "123456") = s.toCharArray()

    @Test
    fun correctPinVerifies() {
        assertTrue(verifier.verify(pin(), hasher.hash(pin())))
    }

    @Test
    fun wrongPinFails() {
        assertFalse(verifier.verify(pin("654321"), hasher.hash(pin())))
        assertFalse(verifier.verify(pin("1234567"), hasher.hash(pin())))
        assertFalse(verifier.verify(pin("abc"), hasher.hash(pin())))
        assertFalse(verifier.verify(pin(""), hasher.hash(pin())))
    }

    @Test
    fun samePinTwiceDiffers() {
        val a = hasher.hash(pin())
        val b = hasher.hash(pin())
        assertNotEquals(a.serialize(), b.serialize())
        assertFalse(a.salt.contentEquals(b.salt))
        assertFalse(a.hash.contentEquals(b.hash))
        assertEquals(PinHasher.SALT_BYTES, a.salt.size)
    }

    @Test
    fun rejectsShortAndNonDigitPins() {
        listOf("", "12345", "1".repeat(PinHasher.MAX_LENGTH + 1), "12345a", "12 456", "١٢٣٤٥٦").forEach {
            assertThrows(InvalidPinException::class.java) { hasher.hash(pin(it)) }
        }
    }

    @Test
    fun errorDoesNotLeakPin() {
        val e = assertThrows(InvalidPinException::class.java) { hasher.hash(pin("12345x")) }
        assertFalse(e.message.orEmpty().contains("12345"))
    }

    @Test
    fun pinIsWipedAfterUse() {
        val p = pin()
        val stored = hasher.hash(p)
        assertTrue(p.all { it == '\u0000' })
        val q = pin()
        verifier.verify(q, stored)
        assertTrue(q.all { it == '\u0000' })
        val bad = pin("12x")
        assertThrows(InvalidPinException::class.java) { hasher.hash(bad) }
        assertTrue(bad.all { it == '\u0000' })
    }

    @Test
    fun toStringHasNoSecrets() {
        val stored = hasher.hash(pin("987654"))
        val s = stored.toString()
        assertFalse(s.contains("987654"))
        assertFalse(s.contains(stored.serialize()))
        assertFalse(s.contains(Base64.getEncoder().encodeToString(stored.hash)))
    }

    @Test
    fun serializeRoundTrip() {
        val stored = hasher.hash(pin())
        val parsed = StoredPin.parse(stored.serialize())!!
        assertEquals(stored, parsed)
        assertEquals(stored.hashCode(), parsed.hashCode())
        assertEquals(PinHasher.ALGORITHM, parsed.algorithm)
        assertEquals(TEST_ITERATIONS, parsed.iterations)
        assertArrayEquals(stored.salt, parsed.salt)
        assertTrue(verifier.verify(pin(), parsed))
    }

    @Test
    fun equalsDistinguishesFields() {
        val s = hasher.hash(pin())
        assertNotEquals(s, hasher.hash(pin()))
        assertNotEquals(s as Any, "x")
        assertNotEquals(s, StoredPin(s.algorithm, s.iterations + 1, s.salt, s.hash))
        assertNotEquals(s, StoredPin("other", s.iterations, s.salt, s.hash))
    }

    @Test
    fun needsRehashWhenIterationsLowerOrAlgorithmDiffers() {
        val stored = hasher.hash(pin())
        assertFalse(hasher.needsRehash(stored))
        assertTrue(PinHasher(iterations = TEST_ITERATIONS + 1).needsRehash(stored))
        assertFalse(PinHasher(iterations = TEST_ITERATIONS - 1).needsRehash(stored))
        assertTrue(hasher.needsRehash(StoredPin("old", stored.iterations, stored.salt, stored.hash)))
        assertEquals(600_000, PinHasher.DEFAULT_ITERATIONS)
    }

    @Test
    fun tamperedValuesFailClosed() {
        val s = hasher.hash(pin()).serialize()
        val parts = s.split(SEP)
        val alg = parts[0]
        val iter = parts[1]
        val salt = parts[2]
        val hash = parts[3]
        val flipped = hash.replaceFirstChar { if (it == 'A') 'B' else 'A' }

        fun join(vararg p: String) = p.joinToString(SEP)
        listOf(
            "",
            "garbage",
            join(alg, iter, salt),
            join(alg, iter, salt, hash, "extra"),
            join("other", iter, salt, hash),
            join(alg, "notnum", salt, hash),
            join(alg, "0", salt, hash),
            join(alg, "-5", salt, hash),
            join(alg, (PinHasher.MAX_ITERATIONS + 1).toString(), salt, hash),
            join(alg, iter, "!!!", hash),
            join(alg, iter, salt, "!!!"),
            join(alg, iter, hash, hash),
            join(alg, iter, salt, salt),
        ).forEach { assertNull(it, StoredPin.parse(it)) }
        assertFalse(verifier.verify(pin(), StoredPin.parse(join(alg, iter, salt, flipped))!!))
    }

    @Test
    fun invalidStoredParamsFailClosedInVerifier() {
        val g = hasher.hash(pin())
        assertFalse(verifier.verify(pin(), StoredPin("nope", g.iterations, g.salt, g.hash)))
        assertFalse(verifier.verify(pin(), StoredPin(g.algorithm, 0, g.salt, g.hash)))
        assertFalse(verifier.verify(pin(), StoredPin(g.algorithm, PinHasher.MAX_ITERATIONS + 1, g.salt, g.hash)))
        assertFalse(verifier.verify(pin(), StoredPin(g.algorithm, g.iterations, ByteArray(0), g.hash)))
        assertFalse(verifier.verify(pin(), StoredPin(g.algorithm, g.iterations, g.salt, ByteArray(1))))
    }

    @Test
    fun hasherRejectsBadIterations() {
        assertThrows(IllegalArgumentException::class.java) { PinHasher(iterations = 0) }
        assertThrows(IllegalArgumentException::class.java) { PinHasher(iterations = PinHasher.MAX_ITERATIONS + 1) }
    }

    @Test
    fun productionDefaultRoundTrips() {
        val stored = PinHasher().hash(pin())
        assertEquals(PinHasher.DEFAULT_ITERATIONS, stored.iterations)
        assertTrue(verifier.verify(pin(), stored))
    }

    private companion object {
        const val TEST_ITERATIONS = 1_000
        const val SEP = "$"
    }
}
