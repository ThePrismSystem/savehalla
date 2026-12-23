package io.github.theprismsystem.savehalla.core.library

import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryIndexTest {
    private fun game(
        path: String,
        hashes: FileHashes? = null,
        installedBy: String? = null,
    ) = LocalGame(path, 10, 1, "gba", null, hashes, installedBy = installedBy)

    @Test
    fun aScanKeepsWhatOtherSyncsWroteWhileItRan() {
        val scanned =
            LibraryIndex(listOf(game("/g/a.gba"), game("/g/b.gba"), game("/vita/OLD", installedBy = "org.vita")))
        val hashed = game("/g/a.gba", FileHashes("c", "m", "s"))
        val installed = game("/vita/NEW", installedBy = "org.vita")
        val now = LibraryIndex(listOf(hashed, game("/g/b.gba"), installed))
        assertEquals(LibraryIndex(listOf(hashed, game("/g/b.gba"), installed)), scanned.keepingChangesIn(now))
    }

    @Test
    fun hashesOfAFileThatChangedSinceAreDropped() {
        val scanned = LibraryIndex(listOf(game("/g/a.gba").copy(size = 20)))
        val now = LibraryIndex(listOf(game("/g/a.gba", FileHashes("c", "m", "s"))))
        assertEquals(scanned, scanned.keepingChangesIn(now))
    }
}
