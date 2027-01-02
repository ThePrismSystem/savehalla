package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnknownSavesTest {
    private fun name(
        path: String,
        owner: String? = null,
    ) = UnknownSaves.nameOf(SaveClaim(path, owner))

    @Test
    fun aSaveWithoutAGameIsCalledByItsId() {
        assertEquals("GZLE", name("GC/MemoryCardA.USA.raw", "475A4C45"))
        assertEquals("SCUS-94163", name("memcards/a_1.mcd", "SCUS-94163"))
        // Eight hex digits that are no letters.
        assertEquals("00010203", name("x", "00010203"))
        assertNull(name("x", " "))
        assertNull(name(XboxDriveImage.FILE, "4D530064"))
        assertEquals("ULUS10064DATA00", name("PSP/SAVEDATA/ULUS10064DATA00/DATA.BIN"))
        assertNull(name("PSP/SAVEDATA/stray.bin"))
        assertEquals("GZLE", name("GC/USA/Card A/01-GZLE-zelda.gci"))
        assertNull(name("Config/Dolphin.ini"))
    }

    @Test
    fun aFileNamedForNoKnownGameIsWithoutOne() {
        val files =
            listOf("Kart.srm" to 1L, "Other.sav" to 1L, "Empty.srm" to 0L, "read.txt" to 1L).map { (name, size) ->
                FileEntry(name, false, size, 0)
            }
        assertEquals(listOf("Other"), UnknownSaves.withoutGame(files, setOf("Kart")))
    }

    @Test
    fun aGciFileIsOfTheGameWithItsMaker() {
        val game = { maker: String? -> GameIdentity("gamecube", "GMSE", "GMSE", "GMSE", 0, maker = maker) }
        val path = "GC/USA/Card A/04-GMSE-super_mario_sunshine.gci"
        assertTrue(game("01").isOfOtherMaker(path))
        assertFalse(game("04").isOfOtherMaker(path))
        assertFalse(game(null).isOfOtherMaker(path))
        assertFalse(game("01").isOfOtherMaker("GC/USA/Card A/04-GALE-melee.gci"))
        assertFalse(game("01").isOfOtherMaker("GC/MemoryCardA.USA.raw"))
    }

    @Test
    fun foldersAndFilesWithAnIdHaveNoGamesName() {
        val files =
            listOf(FileEntry("Dir.srm", true, 1, 0), FileEntry("PSP/SAVEDATA/X/a.srm", false, 1, 0)) +
                FileEntry("vmu_save_A1.bin", false, 1, 0)
        assertEquals(emptyList(), UnknownSaves.withoutGame(files, emptySet()))
    }
}
