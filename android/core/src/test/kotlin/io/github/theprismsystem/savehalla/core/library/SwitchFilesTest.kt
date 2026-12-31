package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Files made here, laid out as an NSP or an XCI, with headers encrypted with a key made up for this test. */
class SwitchFilesTest {
    private val dir: File = Files.createTempDirectory("switch").toFile()
    private val key = ByteArray(32) { (it * 7 + 3).toByte() }
    private val keys = GameKeys()
    private var sigil: GameIdentity? = null
    private val files =
        SwitchFiles(
            object : GameIdentifier {
                override val version = "1"

                override fun identify(
                    path: String,
                    platform: String?,
                ) = sigil
            },
            keys,
        )

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun giveKey() = keys.offer("header_key = " + key.joinToString("") { "%02x".format(it) })

    private fun identify(
        content: ByteArray,
        platform: String? = "switch",
    ): GameIdentity? = files.identify(File(dir, "mystery").also { it.writeBytes(content) }.path, platform)

    private fun ticket(id: String) = "${id.lowercase()}000000000000000a.tik" to ByteArray(8)

    private fun meta(
        id: String,
        type: Int = 1,
        name: String = id.lowercase() + "0".repeat(16),
    ) = "$name.cnmt.nca" to encrypted(ncaHeader(id, type))

    private fun ncaHeader(
        id: String,
        type: Int,
    ): ByteArray =
        ByteBuffer
            .allocate(0xC00)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                position(0x200)
                put("NCA3".toByteArray())
                put(0)
                put(type.toByte())
                position(0x210)
                putLong(id.toULong(16).toLong())
            }.array()

    private fun aes(key: ByteArray) =
        Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }

    private fun encrypted(plain: ByteArray): ByteArray {
        val data = aes(key.copyOfRange(0, 16))
        val tweaks = aes(key.copyOfRange(16, 32))
        val out = ByteArray(plain.size)
        for (sector in 0 until plain.size / 0x200) {
            var tweak = tweaks.doFinal(ByteArray(16).also { it[15] = sector.toByte() })
            for (at in sector * 0x200 until (sector + 1) * 0x200 step 16) {
                data.doFinal(ByteArray(16) { plain[at + it] xor tweak[it] }).forEachIndexed { i, byte ->
                    out[at + i] = byte xor tweak[i]
                }
                var carry = 0
                tweak =
                    ByteArray(16) {
                        val value = (tweak[it].toInt() and 0xFF shl 1) or carry
                        carry = value shr 8
                        value.toByte()
                    }
                if (carry != 0) tweak[0] = tweak[0] xor 0x87.toByte()
            }
        }
        return out
    }

    private fun archive(
        magic: String,
        entry: Int,
        parts: List<Pair<String, ByteArray>>,
    ): ByteArray {
        val names = parts.joinToString("") { it.first + "\u0000" }.toByteArray()
        val out =
            ByteBuffer
                .allocate(16 + parts.size * entry + names.size + parts.sumOf { it.second.size })
                .order(ByteOrder.LITTLE_ENDIAN)
        out.put(magic.toByteArray()).putInt(parts.size).putInt(names.size)
        var data = 0L
        var name = 0
        parts.forEachIndexed { i, (called, content) ->
            out.position(16 + i * entry)
            out.putLong(data).putLong(content.size.toLong()).putInt(name)
            data += content.size
            name += called.length + 1
        }
        out.position(16 + parts.size * entry)
        out.put(names)
        parts.forEach { out.put(it.second) }
        return out.array()
    }

    private fun nsp(vararg parts: Pair<String, ByteArray>) = archive("PFS0", 24, parts.toList())

    private fun xci(
        vararg parts: Pair<String, ByteArray>,
        before: Int = 0,
        partition: String = "secure",
    ): ByteArray {
        val secure = archive("HFS0", 64, parts.toList())
        val root = archive("HFS0", 64, listOf("update" to ByteArray(5), partition to secure))
        return ByteBuffer
            .allocate(before + 0xF000 + root.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                position(before + 0x100)
                put("HEAD".toByteArray())
                position(before + 0x130)
                putLong(0xF000)
                position(before + 0xF000)
                put(root)
            }.array()
    }

    @Test
    fun aTicketGivesTheIdWithoutAKey() {
        val game = identify(nsp("a.nca" to ByteArray(3), ticket(GAME)))
        assertEquals(GameIdentity("switch", GAME, GAME, GAME, 0), game)
        assertEquals(GAME, identify(nsp(ticket(GAME)), platform = null)?.titleId)
    }

    @Test
    fun anUpdateOrDlcIsNoGameWhateverItsName() {
        for (id in listOf(UPDATE, DLC)) {
            val addOn = identify(nsp("a.cnmt.nca" to ByteArray(3), ticket(id)))
            assertEquals(GAME, addOn?.titleId)
            assertEquals(id, addOn?.rawSerial)
            assertTrue(addOn?.isAddOn == true)
        }
    }

    @Test
    fun aCartridgeGivesItsIdWithTheKeyOnly() {
        for (before in listOf(0, 0x1000)) {
            val cartridge = xci("a.nca" to ByteArray(3), meta(GAME), before = before)
            keys.header ?: assertNull(identify(cartridge))
            giveKey()
            assertEquals(GAME, identify(cartridge)?.titleId)
        }
        assertNull(identify(xci(meta(GAME), partition = "normal")))
    }

    @Test
    fun aFileWithAGameAndItsUpdateIsTheGame() {
        val merged = nsp(meta(UPDATE), meta(GAME), ticket(UPDATE))
        // The other content can be the game itself, so the update's ticket doesn't settle it.
        assertNull(identify(merged))
        sigil = GameIdentity("switch", GAME, GAME, GAME, 3, addOn = true)
        giveKey()
        val game = identify(merged)
        assertEquals(GAME, game?.rawSerial)
        assertEquals(3, game?.features)
        assertFalse(game?.isAddOn != false)
    }

    @Test
    fun severalDlcInOneFileAreNoGame() {
        giveKey()
        assertTrue(identify(nsp(meta(DLC), meta(UPDATE)))?.isAddOn == true)
    }

    @Test
    fun aHeaderThatIsNoContentListIsLeftOut() {
        giveKey()
        assertNull(identify(nsp(meta(GAME, type = 0))))
        assertNull(identify(nsp("a.cnmt.nca" to ByteArray(0xC00))))
        assertNull(identify(nsp("a.cnmt.nca" to ByteArray(3))))
    }

    @Test
    fun whatSigilSaysStaysWithoutAnIdInTheFile() {
        val known = GameIdentity("switch", GAME, GAME, GAME, 1)
        sigil = known
        assertEquals(known, identify("no game".toByteArray()))
        assertEquals(known, identify(ByteArray(0)))
        assertEquals(known, identify(nsp("a.nca" to ByteArray(3))))
        assertEquals(known, identify(nsp(ticket(GAME))))
        val other = GameIdentity("wiiu", "0", "0", "0", 0)
        sigil = other
        assertEquals(other, identify(nsp(ticket(GAME)), "wiiu"))
        assertEquals(other, identify(nsp(ticket(GAME)), null))
    }

    @Test
    fun aDamagedListOfFilesGivesNothing() {
        val good = nsp(ticket(GAME))
        for (count in listOf(-1, 0, 5000, 3)) {
            assertNull(
                identify(good.copyOf().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(4, count) }),
            )
        }
        for (names in listOf(-1, 1 shl 30)) {
            assertNull(
                identify(good.copyOf().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(8, names) }),
            )
        }
        // A name that starts after the names end.
        assertNull(identify(good.copyOf().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(32, 999) }))
        assertNull(identify(good.copyOf(20)))
        // What sigil says isn't lost to an impossible place in the file.
        giveKey()
        sigil = GameIdentity("switch", GAME, GAME, GAME, 0)
        val far = nsp(meta(GAME)).also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putLong(16, 1L shl 62) }
        assertEquals(sigil, identify(far))
    }

    @Test
    fun theVersionSaysThatItReadsMore() {
        assertEquals("1+switch1", files.version)
    }

    private companion object {
        const val GAME = "0100ABCD12340000"
        const val UPDATE = "0100ABCD12340800"
        const val DLC = "0100ABCD12341001"
    }
}
