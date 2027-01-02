package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A memory card goes back after a stopped restore, and it has the saves of more games than that of the restore. */
class SharedCardPutBackTest : EmulatorSyncFixture() {
    private val twin = "com.joeyos.dolphinemu"
    private val both = listOf(dolphin.copy(packages = listOf(pkg, twin)))
    private val card = "GC/MemoryCardA.USA.raw"
    private val other = File(games, "Other (USA).iso")
    private val theirs get() = GameKey(pkg, other.path)

    @BeforeTest
    fun putTwoGamesOnTheCard() {
        other.writeText("other")
        identities[other.name] = GameIdentity("gamecube", "47414c45", "GALE", "GALE", 0)
        roms += rom(8, "47414C45")
        cards[card] = listOf("47534845", "47414c45", "47414C45", "GALE", "GSHE")
        write(card, "card before")
        settings.update { it.copy(watched = setOf(pkg, twin), mode = SyncMode.TWO_WAY) }
        remoteSaves =
            listOf(
                RommSave(19, "s.gci", "autosave", "2027-01-01T10:00:00Z", "other new", 8, "dolphin_standalone", null),
            )
        answer = CollectResult.Collected("save.gci", "other old", SaveChange.CHANGED, byteArrayOf(1))
    }

    /**
     * The restore of the first game stopped in [of]. An earlier version then synced newer progress of the other game on
     * the card, in the emulator [pkg].
     */
    private fun restoreStops(
        of: String,
        notesPlaces: Boolean = false,
        files: Set<String> = setOf(card),
    ): File {
        val kept =
            runBlocking {
                safetyIn(File(dir, "safety")) { now }
                    .open(disc.path, root.path, listOf(card)) { path, into -> File(path).copyTo(into) }
            }
        if (notesPlaces) CopyPlaces(kept.folder).note(mapOf("${root.path}/$card" to "${root.path}/$card"))
        kept.noteWrite("${root.path}/$card", added = false)
        write(card, "card with newer progress of the other game")
        val synced =
            GameRecord(
                8,
                snapshot = files.associateWith { FileEntry(it, false, 1, 1) },
                contentHash = "other new",
                slot = "autosave",
                layout = "dolphin_standalone",
                uploadedAtMs = 1,
            )
        records.update {
            it.copy(
                games = mapOf(GameKey(of, disc.path) to synced.copy(romId = 7, contentHash = "a"), theirs to synced),
                saveRoots = mapOf(pkg to root.path, twin to root.path),
                pendingPutBacks = mapOf(GameKey(of, disc.path) to kept.folder.path),
            )
        }
        return kept.folder
    }

    private fun putBack(of: String) = runBlocking { WaitingPutBacks(stores, both).putBack(of, access, twoWay()) }

    private fun sentOfOther() = saves.filter { it.romId == 8 }

    private fun baseOfOther() =
        records
            .read()
            .games
            .getValue(theirs)
            .contentHash

    @Test
    fun theOlderSaveOfAnotherGameOnTheCardDoesNotGoUp() {
        listOf(pkg, twin).forEach { of ->
            restoreStops(of)
            putBack(of)
            assertEquals("card before", File(root, card).readText())
            sync(both, twoWay = twoWay())
            assertEquals(emptyList(), sentOfOther(), of)
            assertEquals(
                listOf(theirs),
                records
                    .read()
                    .conflicts.keys
                    .map { it.game }
                    .filter { it == theirs },
                of,
            )
            records.update { it.copy(conflicts = emptyMap()) }
        }
    }

    @Test
    fun itWaitsWhileRommDoesNotListItsSaves() {
        restoreStops(pkg)
        putBack(pkg)
        listFailure = RommException.Unreachable(IOException("down"))
        sync(both, twoWay = twoWay())
        assertEquals(emptyList(), sentOfOther())
    }

    @Test
    fun theGameOfTheRestoreKeepsWhatItLastSynced() {
        restoreStops(pkg)
        putBack(pkg)
        assertEquals(
            "a",
            records
                .read()
                .games
                .getValue(GameKey(pkg, disc.path))
                .contentHash,
        )
    }

    @Test
    fun afterALostCopyEveryGameOnTheCardIsComparedAnew() {
        listOf(card, "manifest.json").forEach { gone ->
            File(restoreStops(pkg, notesPlaces = true), gone).delete()
            putBack(pkg)
            assertEquals(emptyMap(), records.read().pendingPutBacks)
            assertEquals(
                listOf(null, null),
                records
                    .read()
                    .games.values
                    .map { it.contentHash },
                gone,
            )
        }
    }

    @Test
    fun aGameOnAnotherCardStaysSynced() {
        restoreStops(twin, files = setOf("GC/MemoryCardB.USA.raw"))
        putBack(twin)
        assertEquals("other new", baseOfOther())
    }

    @Test
    fun aCopyWithPlacesKeptTheOtherGamesWaiting() {
        restoreStops(twin, notesPlaces = true)
        putBack(twin)
        assertEquals("other new", baseOfOther())
    }

    /** Its layout has the card under another name, and a setting leads to the same folder. */
    @Test
    fun theCardCountsWhereverTheLayoutHasIt() {
        restoreStops(twin, files = setOf("Cards/MemoryCardA.USA.raw"))
        records.update { all ->
            val moved = all.games.getValue(theirs).copy(saveFolders = setOf("${root.path}/GC"))
            all.copy(games = all.games + (theirs to moved))
        }
        putBack(twin)
        assertNull(baseOfOther())
    }

    @Test
    fun aStateThatWentBackIsComparedAnewToo() {
        restoreStops(twin)
        val kept = StateRecord(1, "b")
        records.update { all ->
            val states = mapOf(card to StateRecord(1, "a"), "StateSaves/other.s01" to kept)
            all.copy(games = all.games + (theirs to all.games.getValue(theirs).copy(states = states)))
        }
        putBack(twin)
        assertEquals(
            mapOf("StateSaves/other.s01" to kept),
            records
                .read()
                .games
                .getValue(theirs)
                .states,
        )
    }
}
