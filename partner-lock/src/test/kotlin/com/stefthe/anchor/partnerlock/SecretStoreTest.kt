package com.stefthe.anchor.partnerlock

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SecretStoreTest {
    private class Fake : SecretStore {
        var v: ByteArray? = null
        override fun read() = v
        override fun write(value: ByteArray) { v = value }
        override fun clear() { v = null }
    }

    @Test
    fun roundTripAndClear() {
        val s = Fake()
        s.write(byteArrayOf(1, 2))
        assertArrayEquals(byteArrayOf(1, 2), s.read())
        s.clear()
        assertNull(s.read())
    }
}
