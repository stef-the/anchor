package com.stefthe.anchor.app

import com.stefthe.anchor.partnerlock.SecretStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [SecretStore] that keeps AES-GCM ciphertext (12-byte IV prefix) in a private [file]. The key comes
 * from [keyProvider]; production uses [KeystoreKeys.aesKey] so the key never leaves the Keystore.
 * A file that fails authentication reads as null (fail closed: no PIN set).
 */
class AesGcmSecretStore(
    private val file: File,
    private val keyProvider: () -> SecretKey,
    private val random: SecureRandom = SecureRandom(),
) : SecretStore {
    override fun read(): ByteArray? {
        val blob = file.takeIf { it.exists() }?.readBytes()
        return blob?.takeIf { it.size > IV_BYTES }?.let(::decrypt)
    }

    override fun write(value: ByteArray) {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, iv))
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(iv + cipher.doFinal(value))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    /** True if a file exists, even if it cannot be decrypted. */
    fun hasData(): Boolean = file.exists()

    override fun clear() {
        file.delete()
    }

    private fun decrypt(blob: ByteArray): ByteArray? =
        try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, blob.copyOfRange(0, IV_BYTES)))
            cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
        } catch (_: GeneralSecurityException) {
            null
        }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
