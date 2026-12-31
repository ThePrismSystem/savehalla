package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class DolphinCardsTest {
    @Test
    fun settingsWithoutCoreMoveNothing() {
        assertEquals(emptyMap(), DolphinCards.redirects("[General]\nNANDRootPath = /sd/Wii\n"))
    }

    @Test
    fun blankPathsMoveNothing() {
        assertEquals(
            emptyMap(),
            DolphinCards.redirects("[Core]\nMemcardAPath = \nGCIFolderAPathOverride = \nGCIFolderAPath = /\n"),
        )
    }

    @Test
    fun cardFileWithoutAFolderOrExtensionKeepsItsName() {
        assertEquals(
            mapOf(
                "GC/MemoryCardA.USA.raw" to "mine.USA",
                "GC/MemoryCardA.EUR.raw" to "mine.EUR",
                "GC/MemoryCardA.JAP.raw" to "mine.JAP",
            ),
            DolphinCards.redirects("[Core]\nMemcardAPath = mine\n").filterKeys { it.count { c -> c == '.' } == 2 },
        )
    }

    @Test
    fun gciFolderWithoutARegionGetsOneFolderPerRegion() {
        // A blank override leaves the folder setting in charge. Windows separators read as folders.
        assertEquals(
            mapOf(
                "GC/USA/Card A" to "/sd/gci/USA",
                "GC/EUR/Card A" to "/sd/gci/EUR",
                "GC/JAP/Card A" to "/sd/gci/JPN",
            ),
            DolphinCards.redirects("[Core]\nGCIFolderAPathOverride = \nGCIFolderAPath = \\sd\\gci\\\n"),
        )
    }

    @Test
    fun aSmallerCustomCardKeepsItsBlockCount() {
        val moved = DolphinCards.redirects("[Core]\nMemcardAPath = /cards/mine.USA.raw\n")
        assertEquals("/cards/mine.EUR.251.raw", moved["GC/MemoryCardA.EUR.251.raw"])
        assertEquals(18, moved.size)
    }

    @Test
    fun aGamesOwnWiiFolderCoversTheGamesItsFileIsFor() {
        val nand = "[Main.General]\nNANDRootPath = /sd/Nand/\n"
        val named = DolphinNands.named(mapOf("SUKE01.ini" to nand, "RSB.ini" to nand, "G.ini" to "[Core]\n"))
        assertEquals(mapOf("RSB" to "/sd/Nand", "SUKE" to "/sd/Nand"), named)
        assertEquals(emptyMap(), DolphinNands.named(mapOf("R.ini" to "[Main.General]\nNANDRootPath = nand\n")))
        val titles = listOf("00010000", "00010000/52534245", "00010000/53554b45", "00010000/zz").map(::folder)
        assertEquals(
            mapOf("Wii/title/00010000/52534245" to "/sd/Nand/title/00010000/52534245"),
            DolphinNands.redirects("RSB", "/sd/Nand", Walked(titles + folder("a/52534245").copy(isDirectory = false))),
        )
        assertEquals(setOf("Wii/title/00010000/53554b45"), DolphinNands.redirects("SUKE", "/sd", null).keys)
    }

    private fun folder(path: String) = FileEntry(path, isDirectory = true, size = 0, mtimeMs = 0)

    @Test
    fun aGamesOwnCardIsTheLastOneItsFilesName() {
        val files = listOf("[Core]\nMemcardAPath = /sd/a.raw\n", "[Main.Core]\nMemcardAPath = /sd/own/b.EUR.raw\n")
        val cards = DolphinCards.ofGame(files.map(IniFile::parse))
        assertEquals("/sd/own/b.USA.raw", cards["GC/MemoryCardA.USA.raw"])
        assertEquals("/sd/own/b.JAP.251.raw", cards["GC/MemoryCardA.JAP.251.raw"])
        // Dolphin looks for a relative path in its own process's folder, which holds no cards.
        assertEquals(emptyMap(), DolphinCards.ofGame(listOf(IniFile.parse("[Core]\nMemcardAPath = b.raw\n"))))
        assertEquals(emptyMap(), DolphinCards.ofGame(emptyList()))
    }
}
