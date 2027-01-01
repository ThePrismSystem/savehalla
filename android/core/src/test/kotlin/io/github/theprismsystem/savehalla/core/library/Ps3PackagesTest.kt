package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Packages made here, with the header of a PS3 package and no content. */
class Ps3PackagesTest {
    private val dir: File = Files.createTempDirectory("pkg").toFile()
    private var sigil: GameIdentity? = GameIdentity("ps3", "BLUS31197", "BLUS31197", "BLUS31197", 0)
    private val files =
        Ps3Packages(
            object : GameIdentifier {
                override val version = "1"

                override fun identify(
                    path: String,
                    platform: String?,
                ) = sigil
            },
        )

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun identify(content: ByteArray) =
        files.identify(File(dir, "a.pkg").also { it.writeBytes(content) }.path, "ps3")

    private fun isAddOn(content: ByteArray) = assertNotNull(identify(content)).isAddOn

    /** A package whose header lists [notes], each a number and its value. */
    private fun pkg(
        vararg notes: Pair<Int, Int>,
        at: Int = 0xC0,
        count: Int = notes.size,
    ): ByteArray =
        ByteBuffer
            .allocate(0xC0 + notes.size * 12)
            .putInt(0x7F504B47)
            .putInt(0x80000001.toInt())
            .putInt(at)
            .putInt(count)
            .apply {
                position(0xC0)
                notes.forEach { (id, value) -> putInt(id).putInt(4).putInt(value) }
            }.array()

    @Test
    fun anUpdateOrDlcIsNoGameOfItsOwn() {
        assertEquals(true, isAddOn(pkg(1 to 3, 2 to 4, 3 to 0x85A)))
        assertEquals(true, isAddOn(pkg(1 to 3, 2 to 4, 3 to 8)))
        assertEquals("BLUS31197", identify(pkg(2 to 4))?.titleId)
    }

    @Test
    fun anUpdateOfAGameWithoutADiscIsOneToo() {
        assertEquals(true, isAddOn(pkg(2 to 5, 3 to 0x10)))
    }

    @Test
    fun aGameInAPackageIsAGame() {
        assertFalse(isAddOn(pkg(1 to 3, 2 to 5, 3 to 0xA)))
        assertFalse(isAddOn(pkg(1 to 3)))
    }

    @Test
    fun aDiscAndADamagedPackageStayAsSigilHasThem() {
        assertFalse(isAddOn(ByteArray(0x100)))
        assertFalse(isAddOn(ByteArray(3)))
        assertFalse(isAddOn(pkg(2 to 4, at = -1)))
        assertFalse(isAddOn(pkg(1 to 3, count = 1_000_000)))
    }

    @Test
    fun aFileOfAnotherSystemOrWithoutAnIdIsNotOpened() {
        sigil = null
        assertNull(files.identify("/gone", "ps3"))
        sigil = GameIdentity("psvita", "PCSE00001", "PCSE00001", "PCSE00001", 0)
        assertEquals(sigil, files.identify("/gone", "psvita"))
        assertEquals("1+pkg1", files.version)
    }
}
