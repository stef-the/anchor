package com.stefthe.anchor.app

import com.stefthe.anchor.partnerlock.SecretStore
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The secret exists but cannot be decrypted or read (tampered, wrong or lost key). Distinct from absent. */
class SecretUnreadableException : IOException("stored secret is unreadable")

/**
 * [SecretStore] that keeps AES-GCM ciphertext (12-byte IV prefix) in a private [file]. The key comes
 * from [keyProvider]; production uses [KeystoreKeys.aesKey] so the key never leaves the Keystore.
 * No file reads as null (absent); a file that exists but cannot be read or authenticated throws
 * [SecretUnreadableException], so corrupt is never mistaken for absent.
 */
class AesGcmSecretStore(
    private val file: File,
    private val keyProvider: () -> SecretKey,
    private val random: SecureRandom = SecureRandom(),
) : SecretStore {
    override fun read(): ByteArray? {
        if (!file.exists()) return null
        val blob = file.readBytes()
        return if (blob.size > IV_BYTES) decrypt(blob) else throw SecretUnreadableException()
    }

    override fun write(value: ByteArray) {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val sealed =
            try {
                val cipher = Cipher.getInstance(TRANSFORM)
                cipher.init(Cipher.ENCRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, iv))
                iv + cipher.doFinal(value)
            } catch (e: GeneralSecurityException) {
                throw IOException("cannot encrypt secret", e)
            } catch (e: ProviderException) {
                throw IOException("cannot encrypt secret", e)
            }
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(sealed)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    /** True if a file exists, even if it cannot be decrypted. */
    fun hasData(): Boolean = file.exists()

    override fun clear() {
        Files.deleteIfExists(file.toPath())
    }

    private fun decrypt(blob: ByteArray): ByteArray =
        try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, blob.copyOfRange(0, IV_BYTES)))
            cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
        } catch (_: GeneralSecurityException) {
            throw SecretUnreadableException()
        } catch (_: ProviderException) {
            throw SecretUnreadableException()
        }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
