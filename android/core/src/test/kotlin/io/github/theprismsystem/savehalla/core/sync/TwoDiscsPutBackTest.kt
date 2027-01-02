package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Two games in RomM have one save file, and a restore of the first game stopped halfway. */
class TwoDiscsPutBackTest : TwoDiscsFixture() {
    private val firstKey get() = GameKey(pkg, first.path)
    private val secondKey get() = GameKey(pkg, second.path)

    private fun hashOf(key: GameKey) =
        records
            .read()
            .games
            .getValue(key)
            .contentHash

    /** Both games have "hour 1", and the restore of a newer save of the first one stops. */
    private fun restoreStops(notesPlaces: Boolean) {
        add(1, "hour 1")
        add(2, "hour 1")
        run()
        assertEquals("hour 1", save.readText())
        add(1, "hour 2 .")
        val kept =
            runBlocking {
                safetyIn(File(dir, "safety")) { now }
                    .open(first.path, root.path, listOf(gci)) { path, into -> File(path).copyTo(into) }
            }
        if (notesPlaces) CopyPlaces(kept.folder).note(mapOf(save.path to save.path))
        kept.noteWrite(save.path, added = false)
        play("half")
        records.update { it.copy(pendingPutBacks = mapOf(firstKey to kept.folder.path)) }
    }

    private fun putBack() = runBlocking { WaitingPutBacks(stores, listOf(dolphin)).putBack(pkg, access, twoWay()) }

    @Test
    fun theOtherGameWaitsAndThenBothGetTheNewestSave() {
        restoreStops(notesPlaces = true)
        running = true
        val waits = assertIs<SyncResult.Ran>(sync(hashLimit = 1, twoWay = twoWay()))
        assertEquals(emptyList(), saves)
        assertContains(waits.fallback.orEmpty(), "doesn't sync Two Discs (USA) (Disc 2) yet")
        running = false
        putBack()
        assertEquals("hour 1", hashOf(secondKey))
        repeat(2) { run() }
        assertEquals("hour 2 .", save.readText())
        assertEquals("hour 2 .", inRomm(2))
        assertEquals(emptyList(), asked())
    }

    /** An earlier version didn't hold the other game back, and sent "hour 40" for it. */
    @Test
    fun theProgressOfTheOtherGameIsAskedAboutAndNothingOldGoesUp() {
        restoreStops(notesPlaces = false)
        val newest = add(2, "hour 40 .....")
        records.update { all ->
            val ahead =
                all.games
                    .getValue(
                        secondKey,
                    ).copy(contentHash = newest.contentHash, syncedSaveAt = newest.updatedAt)
            all.copy(games = all.games + (secondKey to ahead))
        }
        putBack()
        assertEquals("hour 1", save.readText())
        assertEquals("hour 1", hashOf(firstKey))
        repeat(3) { run() }
        assertEquals(emptyList(), saves)
        assertEquals("hour 40 .....", inRomm(2))
        assertTrue(second in asked())
        answer(second, Choice.KEEP_ROMM)
        repeat(3) { run() }
        assertEquals("hour 40 .....", save.readText())
        assertEquals("hour 40 .....", inRomm(2))
    }

    @Test
    fun whatALostCopyLeavesGoesUpForNeitherGame() {
        restoreStops(notesPlaces = true)
        File(records.read().pendingPutBacks.getValue(firstKey)).deleteRecursively()
        putBack()
        repeat(2) { run() }
        assertEquals(emptyList(), saves)
        assertEquals(listOf("hour 2 .", "hour 1"), listOf(inRomm(1), inRomm(2)))
        assertTrue(asked().isNotEmpty())
    }
}
