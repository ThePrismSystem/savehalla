package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DiscHeadersTest {
    private val dir: File = Files.createTempDirectory("discs").toFile()
    private var read: GameIdentity? = null
    private val identifier =
        DiscHeaders(
            object : GameIdentifier {
                override val version = "2.0.0"

                override fun identify(
                    path: String,
                    platform: String?,
                ): GameIdentity? = read
            },
        )

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun header(
        code: String,
        magicAt: Int? = null,
        magic: Long = 0,
    ) = ByteArray(BLOCK).also { bytes ->
        code.toByteArray().copyInto(bytes)
        if (magicAt != null) bytes.putInt(magicAt, magic)
    }

    private fun ByteArray.putInt(
        at: Int,
        value: Long,
    ) = repeat(4) { this[at + it] = (value shr (24 - 8 * it)).toByte() }

    /** A .ciso with the disc's [blocks], by their place on it. */
    private fun ciso(
        blocks: Map<Int, ByteArray>,
        blockSize: Int = BLOCK,
    ): File {
        val head = ByteArray(0x8000)
        "CISO".toByteArray().copyInto(head)
        repeat(4) { head[4 + it] = (blockSize shr (8 * it)).toByte() }
        blocks.keys.forEach { head[8 + it] = 1 }
        return File(dir, "game.ciso").apply {
            writeBytes(head + blocks.toSortedMap().values.fold(ByteArray(0)) { all, block -> all + block })
        }
    }

    private fun gameCube(code: String) = header(code, 0x1C, GAMECUBE)

    private fun wii(code: String) = header(code, 0x18, WII)

    @Test
    fun aCisoGivesTheIdOfItsDisc() {
        read = GameIdentity("gamecube", "4349534F", "CISO", "CISO", 0)
        val file = ciso(mapOf(0 to gameCube("GRSEAF")))
        assertEquals(
            GameIdentity("gamecube", "47525345", "GRSE", "GRSE", 0, maker = "AF"),
            identifier.identify(file.path, "gamecube"),
        )
        assertNull(identifier.identify(file.path, "wii"))
        // A PSP .cso file starts the same, and is sigil's to read.
        read = GameIdentity("psp", "ULUS10041", "ULUS10041", "ULUS-10041", 0)
        assertEquals(read, identifier.identify(file.path, "psp"))
    }

    @Test
    fun aModOfAGameHasAnotherMaker() {
        val disc = { maker: String -> gameCube("GMSE$maker").copyOf(0x20) }
        read = GameIdentity("gamecube", "474D5345", "GMSE", "GMSE", 0)
        val makerOf = { bytes: ByteArray ->
            identifier.identify(File(dir, "game").apply { writeBytes(bytes) }.path, "gamecube")?.maker
        }
        assertEquals("01", makerOf(disc("01")))
        assertEquals("04", makerOf(disc("04")))
        assertEquals("04", makerOf("RVZ\u0001".toByteArray().copyOf(0x58) + disc("04")))
        assertEquals("04", makerOf("WBFS".toByteArray().copyOf(0x200).also { it[8] = 9 } + disc("04")))
        assertNull(makerOf("other".toByteArray().copyOf(0x40)))
        assertNull(makerOf(byteArrayOf(1)))
    }

    @Test
    fun aWiiCisoNamesItsSaveFolderAfterTheTicket() {
        // The partition table at 0x40000 is in block 2, and the game's partition in block 4.
        val table = ByteArray(BLOCK)
        table.putInt(0, 1)
        table.putInt(4, (0x40020 shr 2).toLong())
        table.putInt(0x20, (0x80000 shr 2).toLong())
        val partition = ByteArray(BLOCK)
        partition.putInt(0x1DC, 0x00010004)
        partition.putInt(0x1E0, 0x525A5445)
        val file = ciso(mapOf(0 to wii("RZTE01"), 2 to table, 4 to partition))
        assertEquals(
            GameIdentity("wii", "525A5445", "00010004/525a5445", "RZTE", 0, maker = "01"),
            identifier.identify(file.path, "wii"),
        )
        assertNull(identifier.identify(file.path, "gamecube"))
    }

    @Test
    fun aWiiCisoWithoutAReadableTicketHasNoSaveFolder() {
        assertEquals("", identifier.identify(ciso(mapOf(0 to wii("RZTE01"))).path, "wii")?.saveId)
        // A table that names no game's partition.
        val table = ByteArray(BLOCK)
        table.putInt(0, 1)
        table.putInt(4, (0x40020 shr 2).toLong())
        table.putInt(0x24, 1)
        assertEquals("", identifier.identify(ciso(mapOf(0 to wii("RZTE01"), 2 to table)).path, "wii")?.saveId)
    }

    @Test
    fun aCisoThatIsNoDiscHasNoId() {
        assertNull(identifier.identify(ciso(mapOf(0 to header("GRSEAF"))).path, "gamecube"))
        assertNull(identifier.identify(ciso(mapOf(1 to gameCube("GRSEAF"))).path, "gamecube"))
        assertNull(identifier.identify(ciso(mapOf(0 to gameCube("gr\u0001E"))).path, "gamecube"))
        assertNull(identifier.identify(ciso(mapOf(0 to gameCube("GRSEAF")), blockSize = 0).path, "gamecube"))
        val short = File(dir, "short.ciso").apply { writeText("CISO") }
        assertNull(identifier.identify(short.path, "gamecube"))
    }

    @Test
    fun aDiscOfAnotherSystemIsNoGameCubeGame() {
        read = GameIdentity("gamecube", "53454741", "SEGA", "SEGA", 0)
        val saturn = File(dir, "saturn.iso").apply { writeBytes(header("SEGA SEGASATURN")) }
        assertNull(identifier.identify(saturn.path, "gamecube"))
        read = GameIdentity("saturn", "MK-81088", "MK-81088", "MK-81088", 0)
        assertEquals(read, identifier.identify(saturn.path, "saturn"))
    }

    @Test
    fun aGameCubeDiscKeepsWhatSigilRead() {
        read = GameIdentity("gamecube", "47534845", "GSHE", "GSHE", 0)
        val disc = File(dir, "disc.iso").apply { writeBytes(gameCube("GSHE01")) }
        assertEquals(read?.copy(maker = "01"), identifier.identify(disc.path, "gamecube"))
        // A compressed disc starts with its format's own name, so there's no disc header to check.
        val rvz = File(dir, "disc.rvz").apply { writeBytes(header("RVZ\u0001")) }
        assertEquals(read, identifier.identify(rvz.path, "gamecube"))
        read = null
        assertNull(identifier.identify(disc.path, "gamecube"))
    }

    @Test
    fun gamesAreReadAgainWithThisReader() {
        assertEquals("2.0.0+discs2", identifier.version)
    }

    private companion object {
        const val BLOCK = 0x20000
        const val GAMECUBE = 0xC2339F3D
        const val WII = 0x5D1C9EA3L
    }
}
