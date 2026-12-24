package io.github.theprismsystem.savehalla.core.definitions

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
            DolphinCards.redirects("[Core]\nMemcardAPath = mine\n"),
        )
    }

    @Test
    fun gciFolderWithoutARegionGetsOneFolderPerRegion() {
        // A blank override leaves the folder setting in charge; Windows separators read as folders.
        assertEquals(
            mapOf(
                "GC/USA/Card A" to "/sd/gci/USA",
                "GC/EUR/Card A" to "/sd/gci/EUR",
                "GC/JAP/Card A" to "/sd/gci/JPN",
            ),
            DolphinCards.redirects("[Core]\nGCIFolderAPathOverride = \nGCIFolderAPath = \\sd\\gci\\\n"),
        )
    }
}
