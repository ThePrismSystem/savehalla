package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** RomM can go back to a backup and then give a game the ID that another one had. */
class GamesChangedTest : EmulatorSyncFixture() {
    private val file get() = File(root, gci)

    private fun remote(
        id: Int,
        hash: String,
        at: String,
    ) = RommSave(id, "save.gci", "autosave", at, hash, 7, "dolphin_standalone", "dev-2")

    private val sent = remote(1, "mine", "2026-12-23T10:00:00")

    /** A later save, whose label names the one that RomM no longer has. */
    private val newer = remote(2, "theirs", "2026-12-24T10:00:00").copy(madeFrom = 1)

    private fun synced() {
        answer = CollectResult.Collected("save.gci", "mine", SaveChange.CHANGED, byteArrayOf(1))
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci, "my save")
        sync(twoWay = twoWay())
        saves.clear()
        platformCalls = 0
    }

    private fun anotherGameHasTheId() {
        remoteSaves = listOf(newer)
        roms = mutableListOf(rom(7, "47414C45"), rom(8, "47534845"))
    }

    @Test
    fun anotherGamesSaveDoesNotComeDown() {
        synced()
        anotherGameHasTheId()
        assertEquals(0, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).pulled)
        assertEquals("my save", file.readText())
        // The save goes to the game's new ID.
        assertEquals(listOf(8), saves.map { it.romId })
        assertEquals(1, platformCalls)
    }

    @Test
    fun nothingComesDownWhenTheGamesCannotBeReadAgain() {
        synced()
        anotherGameHasTheId()
        catalogFailure = RommException.Unreachable(IOException("down"))
        assertFailsWith<RommException.Unreachable> { sync(twoWay = twoWay()) }
        assertEquals("my save", file.readText())
    }

    @Test
    fun aSaveThatRommDeletedAsAnOldOneCostsOneQuestionToRomm() {
        synced()
        remoteSaves = listOf(newer)
        assertEquals(1, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).pulled)
        assertEquals(1 to 0, romCalls to platformCalls)
    }

    @Test
    fun aGameThatRommCannotShowAloneIsReadInTheList() {
        synced()
        remoteSaves = listOf(newer)
        romFailure = RommException.Http(500, null)
        assertEquals(1, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).pulled)
        assertEquals(1, platformCalls)
    }

    @Test
    fun aSaveThatRommStillHasCostsNone() {
        synced()
        remoteSaves = listOf(sent, newer)
        assertEquals(1, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).pulled)
        assertEquals(0 to 0, romCalls to platformCalls)
    }
}
