package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RestoreRetryTest {
    private val dir = Files.createTempDirectory("retry").toFile()
    private val sonic = GameIdentity("dreamcast", "MK-51000", "MK-51000", "MK-51000", 0)
    private val request =
        RestoreRequest(
            CollectRequest(sonic, "libretro", "/g/Sonic.chd", "/root", listOf("a"), emptyMap(), null, byteArrayOf(1)),
            overwriteLocal = false,
        )
    private val uncollected = RestoreResult.Refused(Refusal.Uncollected("vmu_save_A1.bin"))
    private val stale = listOf<RestoreResult>(RestoreResult.Conflict, uncollected)
    private val record = GameRecord(1, contentHash = "synced", slot = "autosave")
    private var now: CollectResult = collected("synced", SaveChange.CHANGED)
    private val tries = mutableListOf<List<Byte>>()

    private val collector =
        object : SaveCollector {
            override fun collect(
                request: CollectRequest,
                into: File,
            ) = now

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = emptyList<String>()

            override fun subdirs(layout: String) = emptyList<String>()
        }

    private fun collected(
        hash: String,
        change: SaveChange,
    ) = CollectResult.Collected("vmu.bin", hash, change, byteArrayOf(2))

    /** What a restore comes to that sigil answers with [first], and with success after that. */
    private fun restore(
        first: RestoreResult,
        asked: RestoreRequest = request,
        known: GameRecord? = record,
    ): RestoreResult =
        runBlocking {
            tries.clear()
            collector.restoring(asked, known, dir) {
                tries +=
                    it.collect.state
                        ?.toList()
                        .orEmpty()
                if (tries.size == 1) first else RestoreResult.Restored(byteArrayOf(3))
            }
        }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun theSaveLastSyncedIsReplacedWithTheStateOfNow() {
        stale.forEach {
            assertIs<RestoreResult.Restored>(restore(it))
            assertEquals(listOf(listOf<Byte>(1), listOf<Byte>(2)), tries)
        }
    }

    @Test
    fun anotherSaveIsForThePlayerToDecide() {
        now = collected("played", SaveChange.CHANGED)
        stale.forEach { assertEquals(RestoreResult.Conflict, restore(it)) }
        assertEquals(RestoreResult.Conflict, restore(uncollected, known = null))
        assertEquals(1, tries.size)
    }

    @Test
    fun aSaveThatSigilFindsUnchangedIsReplaced() {
        now = collected("as sigil has it", SaveChange.UNCHANGED)
        assertIs<RestoreResult.Restored>(restore(uncollected))
        // It came after the one last synced was gone.
        assertEquals(RestoreResult.Conflict, restore(uncollected, known = record.copy(saveMissing = true)))
    }

    @Test
    fun anAnswerOfThePlayersReplacesAnySave() {
        now = collected("played", SaveChange.CHANGED)
        assertIs<RestoreResult.Restored>(restore(uncollected, request.copy(overwriteLocal = true)))
    }

    @Test
    fun aCardWithoutASaveOfTheGameTakesIt() {
        now = CollectResult.NoSaves(state = byteArrayOf(4))
        assertIs<RestoreResult.Restored>(restore(uncollected))
        assertEquals(listOf<Byte>(4), tries.last())
    }

    /** Sigil finds no save in a file that it can't read. */
    @Test
    fun aSaveThatCannotBeReadStays() {
        now = CollectResult.NoSaves(state = byteArrayOf(4))
        assertEquals(RestoreResult.Conflict, restore(RestoreResult.Conflict))
        assertEquals(1, tries.size)
    }

    @Test
    fun otherAnswersStand() {
        val full = RestoreResult.Refused(Refusal.Io("no space"))
        assertEquals(full, restore(full))
        now = CollectResult.Refused(Refusal.Io("gone"))
        assertEquals(uncollected, restore(uncollected))
        assertEquals(1, tries.size)
    }
}
