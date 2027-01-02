package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Saves that wait to go back to an SD card that is out, and may never come back. */
class LostCardTest : ShippedSyncFixture() {
    private val waiting get() = records.read().pendingPutBacks.keys

    /** Leaves a restore of [game]'s save at [path] below [root] on the card that is out cut off. */
    private fun cutOff(
        pkg: String,
        game: String,
        root: String,
        path: String,
    ): File {
        val kept =
            runBlocking {
                safetyIn(File(dir, "safety")) { now }.open(game, root, listOf(path)) { _, into ->
                    into.writeText("before the restore")
                }
            }
        kept.noteWrite("$root/$path", added = false)
        records.update { it.copy(pendingPutBacks = mapOf(GameKey(pkg, game) to kept.folder.path)) }
        return kept.folder
    }

    private fun sync(pkg: String): SyncResult.Ran {
        settings.update { it.copy(watched = setOf(pkg)) }
        return assertIs<SyncResult.Ran>(sync(definitions, forPackage = pkg, twoWay = twoWay()))
    }

    /** Dolphin CS with its saves on a card, by the folder that it uses now. */
    private fun dolphin(mode: Int) {
        game("a.gcm", gshe, "ngc")
        prefs(CS, "<int name=\"userDirectoryMode\" value=\"$mode\" />")
    }

    @Test
    fun theSameGameOnANewCardSyncs() {
        dolphin(mode = 2)
        sdCards = listOf(NEW)
        put("$NEW/dolphin-emu/$gci")
        cutOff(CS, GONE, "$OLD/dolphin-emu", gci)
        records.update { it.copy(games = mapOf(GameKey(CS, GONE) to GameRecord(20, pkg = CS))) }
        assertEquals(BackupOutcome.Done(1, 0), sync(CS).outcome)
        // The old card can still come back.
        assertEquals(setOf(GameKey(CS, GONE)), waiting)
    }

    @Test
    fun theWaitEndsOnceTheEmulatorSavesSomewhereElse() {
        dolphin(mode = 1)
        put("$SHARED/dolphin-emu/$gci")
        val game = File(games, "a.gcm").path
        val kept = cutOff(CS, game, "$OLD/dolphin-emu", gci)
        val ran = sync(CS)
        assertEquals(BackupOutcome.Done(1, 0), ran.outcome)
        assertContains(ran.fallback.orEmpty(), "the SD card with the save is not in")
        assertEquals(emptySet(), waiting)
        assertEquals(listOf(kept), safetyIn(File(dir, "safety")) { now }.of(game).map { it.folder })
        assertNull(sync(CS).fallback)
    }

    @Test
    fun aCardThatTheEmulatorStillUsesIsWaitedFor() {
        dolphin(mode = 2)
        cutOff(CS, File(games, "a.gcm").path, "$OLD/dolphin-emu", gci)
        put("$SHARED/dolphin-emu/$gci")
        assertFailsWith<IOException> { sync(CS) }
        assertEquals(1, waiting.size)
        assertEquals(emptyList(), saves)
    }

    private companion object {
        const val CS = "com.joeyos.dolphinemu"
        const val OLD = "/storage/1234-ABCD"
        const val NEW = "/storage/5678-EF01"
        const val GONE = "/storage/1234-ABCD/games/a.gcm"
    }
}
