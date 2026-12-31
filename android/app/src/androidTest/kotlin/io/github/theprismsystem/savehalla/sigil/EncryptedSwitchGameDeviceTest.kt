package io.github.theprismsystem.savehalla.sigil

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.library.GameKeys
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** An NSP made here, whose one NCA has its header encrypted with a key made up for this test. */
@RunWith(AndroidJUnit4::class)
class EncryptedSwitchGameDeviceTest {
    private val file = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "mystery.nsp")
    private val key = ByteArray(32) { (it * 7 + 3).toByte() }

    @After
    fun cleanUp() {
        file.delete()
    }

    @Test
    fun theHeaderKeyGivesTheGamesId() {
        file.writeBytes(nsp(encrypted(ncaHeader())))
        val keys = GameKeys()
        assertNull(SigilGameIdentifier(keys).identify(file.path, "switch"))
        keys.offer("header_key = " + key.joinToString("") { "%02x".format(it) })
        assertEquals("0100ABCD12340000", SigilGameIdentifier(keys).identify(file.path, "switch")?.titleId?.uppercase())
    }

    private fun ncaHeader(): ByteArray =
        ByteBuffer
            .allocate(HEADER)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                position(MAGIC_AT)
                put("NCA3".toByteArray())
                // A program for a download, then the size of the file.
                put(0)
                put(0)
                put(0)
                put(0)
                putLong(HEADER.toLong())
                putLong(0x0100ABCD12340000)
            }.array()

    /** AES-128-XTS over sectors of 512 bytes, with the number of the sector as a big-endian tweak. */
    private fun encrypted(plain: ByteArray): ByteArray {
        val data = aes(key.copyOfRange(0, 16))
        val tweaks = aes(key.copyOfRange(16, 32))
        val out = ByteArray(plain.size)
        for (sector in 0 until plain.size / SECTOR) {
            var tweak =
                tweaks.doFinal(
                    ByteBuffer
                        .allocate(16)
                        .putLong(0)
                        .putLong(sector.toLong())
                        .array(),
                )
            for (at in sector * SECTOR until (sector + 1) * SECTOR step 16) {
                val block = ByteArray(16) { plain[at + it] xor tweak[it] }
                data.doFinal(block).forEachIndexed { i, byte -> out[at + i] = byte xor tweak[i] }
                tweak = doubled(tweak)
            }
        }
        return out
    }

    private fun aes(key: ByteArray): Cipher =
        Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }

    private fun doubled(tweak: ByteArray): ByteArray {
        var carry = 0
        val out =
            ByteArray(16) {
                val value = (tweak[it].toInt() and 0xFF shl 1) or carry
                carry = value shr 8
                value.toByte()
            }
        if (carry != 0) out[0] = out[0] xor 0x87.toByte()
        return out
    }

    private fun nsp(nca: ByteArray): ByteArray {
        val name = "0123456789abcdef0123456789abcdef.nca\u0000".toByteArray()
        val names = name.copyOf((name.size + 15) / 16 * 16)
        return ByteBuffer
            .allocate(16 + 24 + names.size + nca.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put("PFS0".toByteArray())
            .putInt(1)
            .putInt(names.size)
            .putInt(0)
            .putLong(0)
            .putLong(nca.size.toLong())
            .putInt(0)
            .putInt(0)
            .put(names)
            .put(nca)
            .array()
    }

    private companion object {
        const val HEADER = 0xC00
        const val SECTOR = 0x200
        const val MAGIC_AT = 0x200
    }
}
