package com.stefthe.anchor.partnerlock

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SecretStoreTest {
    private class Fake : SecretStore {
        var stored: ByteArray? = null

        override fun read() = stored

        override fun write(value: ByteArray) {
            stored = value
        }

        override fun clear() {
            stored = null
        }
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
