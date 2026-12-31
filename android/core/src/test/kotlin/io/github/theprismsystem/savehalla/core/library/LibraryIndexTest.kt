package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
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

    @Test
    fun aScanKeepsWhatSyncsReadWhileItRan() {
        val hashes = FileHashes("c", "m", "s")
        val read = game("/g/a.gba").copy(identity = GameIdentity("gba", "A", "A", "A", 0), identifiedBy = "1")
        val noted = game("/g/b.gba").copy(savedIn = setOf("org.emu"))
        val scanned = LibraryIndex(listOf(game("/g/a.gba"), game("/g/b.gba", hashes)), listedBy = "1")
        val merged = scanned.keepingChangesIn(LibraryIndex(listOf(read, noted)))
        assertEquals(listOf(read, noted.copy(hashes = hashes)), merged.games)
        assertEquals("1", merged.listedBy)
    }

    @Test
    fun gamesWithSavesAreThoseNotedOrSyncedBefore() {
        val noted = game("/g/a.gba").copy(savedIn = setOf("org.emu"))
        val synced = game("/g/b.gba")
        val records = SyncRecords(games = mapOf(GameKey("org.emu", "/g/b.gba") to GameRecord(1)))
        val index = LibraryIndex(listOf(noted, synced, game("/g/c.gba")))
        assertEquals(listOf(noted, synced), index.withSaves(records))
    }

    @Test
    fun aScanKeepsWhichSavesAreOnlyInRomm() {
        val before = LocalGame("/g/a.iso", 1, 1, null, null, null)
        val noted = before.copy(savedIn = setOf("a"), onlyInRomm = setOf("a"))
        val now = LibraryIndex(listOf(before)).keepingChangesIn(LibraryIndex(listOf(noted)))
        assertEquals(setOf("a"), now.games.single().onlyInRomm)
    }
}
