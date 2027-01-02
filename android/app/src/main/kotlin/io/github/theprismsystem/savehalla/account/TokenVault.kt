package io.github.theprismsystem.savehalla.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.theprismsystem.savehalla.DeviceOnly
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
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
    private val keys: () -> SecretKey = ::storedKey,
) : TokenStore {
    private val file = File(context.filesDir, "token.bin")

    /** Throws an [IOException] when the keystore or the storage can't keep it. */
    override fun save(token: String) {
        val cipher =
            try {
                sealing()
            } catch (e: GeneralSecurityException) {
                throw IOException("Couldn't keep the RomM token: ${e.message}", e)
            } catch (e: ProviderException) {
                throw IOException("Couldn't keep the RomM token: ${e.message}", e)
            }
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
        if (!temp.renameTo(file)) throw IOException("Couldn't keep the RomM token")
    }

    /** What encrypts a token. A key the keystore can't give back makes way for a new one, as it opens nothing. */
    private fun sealing(): Cipher =
        try {
            sealingWith(keys())
        } catch (_: UnrecoverableKeyException) {
            sealingWithANewKey()
        } catch (_: InvalidKeyException) {
            sealingWithANewKey()
        }

    private fun sealingWithANewKey(): Cipher {
        keyStore().deleteEntry(ALIAS)
        return sealingWith(keys())
    }

    private fun sealingWith(key: SecretKey): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }

    /**
     * The token. Null when none is stored or the file can't be opened any more. It is then damaged,
     * or sealed with a key the keystore no longer has or can't give back. Any other keystore
     * failure is an [IOException], worth trying again.
     */
    override fun load(): String? {
        val sealed = file.takeIf { it.exists() }?.readBytes()?.let(::split) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keys(), GCMParameterSpec(TAG_BITS, sealed.first))
            cipher.doFinal(sealed.second).decodeToString()
        } catch (_: AEADBadTagException) {
            null
        } catch (_: UnrecoverableKeyException) {
            null
        } catch (e: GeneralSecurityException) {
            throw IOException("Couldn't open the stored RomM token: ${e.message}", e)
        } catch (e: ProviderException) {
            throw IOException("Couldn't open the stored RomM token: ${e.message}", e)
        }
    }

    /** The IV and the ciphertext, or null when the file isn't laid out as [save] writes it. */
    private fun split(bytes: ByteArray): Pair<ByteArray, ByteArray>? =
        bytes.takeIf { it.size >= 1 + IV_BYTES + TAG_BITS / Byte.SIZE_BITS && it[0].toInt() == IV_BYTES }?.let {
            it.copyOfRange(1, 1 + IV_BYTES) to it.copyOfRange(1 + IV_BYTES, it.size)
        }

    override fun clear() {
        file.delete()
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (_: GeneralSecurityException) {
            // The token is gone, so the key opens nothing any more.
        } catch (_: ProviderException) {
            // The same.
        }
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "savehalla.token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128

        /** What Android's keystore gives AES-GCM. */
        const val IV_BYTES = 12

        fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

        fun storedKey(): SecretKey =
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
    }
}
