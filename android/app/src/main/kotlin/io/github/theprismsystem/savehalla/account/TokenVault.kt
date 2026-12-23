package io.github.theprismsystem.savehalla.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.theprismsystem.savehalla.DeviceOnly
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the RomM token encrypted with an AES-256-GCM key that never leaves the Android Keystore.
 * `files/token.bin` holds the IV's length, the IV and the ciphertext.
 */
@DeviceOnly
class TokenVault(
    context: Context,
) : TokenStore {
    private val file = File(context.filesDir, "token.bin")

    override fun save(token: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val sealed = cipher.doFinal(token.toByteArray())
        val bytes =
            ByteBuffer
                .allocate(1 + iv.size + sealed.size)
                .put(iv.size.toByte())
                .put(iv)
                .put(sealed)
                .array()
        val temp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(temp).use {
            it.write(bytes)
            it.fd.sync()
        }
        check(temp.renameTo(file)) { "Couldn't store the token" }
    }

    /** The token, or null when none is stored or the key can no longer open it. */
    override fun load(): String? {
        if (!file.exists()) return null
        return try {
            val bytes = ByteBuffer.wrap(file.readBytes())
            val iv = ByteArray(bytes.get().toInt()).also { bytes.get(it) }
            val sealed = ByteArray(bytes.remaining()).also { bytes.get(it) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(sealed).decodeToString()
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: java.nio.BufferUnderflowException) {
            null
        }
    }

    override fun clear() {
        file.delete()
        keyStore().deleteEntry(ALIAS)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun key(): SecretKey =
        (keyStore().getKey(ALIAS, null) as SecretKey?) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec
                        .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(KEY_BITS)
                        .build(),
                )
            }.generateKey()

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "savehalla.token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128
    }
}
