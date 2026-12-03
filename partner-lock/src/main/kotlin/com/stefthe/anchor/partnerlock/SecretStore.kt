package com.stefthe.anchor.partnerlock

/** Persistence for the partner PIN's salted hash. Implemented on Android over the Keystore. */
interface SecretStore {
    fun read(): ByteArray?

    fun write(value: ByteArray)

    fun clear()
}
