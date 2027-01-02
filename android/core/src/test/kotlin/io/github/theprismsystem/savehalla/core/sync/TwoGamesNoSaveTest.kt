package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Two games in RomM that have one save on the device, when that save is missing, blank or can't be read. */
class TwoGamesNoSaveTest : TwoDiscsFixture() {
    private val newest = "hour 40 ....."

    /** What can become of the save. */
    private val losses = listOf<() -> Unit>({ save.delete() }, { play("") }, { play(BLANK) })

    /** Runs [check] for each way to lose the save, after which the second game is behind in RomM. */
    private fun afterEachLoss(check: () -> Unit) =
        losses.forEach { lose ->
            remoteSaves = emptyList()
            failing = null
            running = false
            records.write(SyncRecords())
            secondIsBehind()
            recordsOf(here = 1)
            lose()
            check()
        }

    private fun missing() =
        records
            .read()
            .games.values
            .map { it.saveMissing }

    @Test
    fun theNewestOfTheTwoComesBackAndGoesUpForBoth() =
        afterEachLoss {
            run()
            assertEquals(newest to emptyList(), save.readText() to asked())
            repeat(2) { run() }
            assertEquals(listOf(newest, newest), listOf(inRomm(1), inRomm(2)))
            assertEquals(newest to emptyList(), save.readText() to asked())
            assertEquals(1, saves.size)
        }

    @Test
    fun theOlderOneDoesNotComeDownInItsPlace() =
        afterEachLoss {
            val before = save.takeIf(File::exists)?.readText()
            failing = 1
            run()
            assertEquals(before to emptyList(), save.takeIf(File::exists)?.readText() to asked())
            failing = null
            run()
            assertEquals(newest, save.readText())
        }

    @Test
    fun aNewGameIsOneQuestionForBoth() =
        afterEachLoss {
            running = true
            run()
            assertEquals(listOf(true, true), missing())
            play("new game")
            running = false
            repeat(2) { run() }
            assertEquals("new game" to emptyList(), save.readText() to saves.toList())
            assertEquals(listOf(first), asked())
            answer(first, Choice.KEEP_DEVICE)
            repeat(3) { run() }
            assertEquals(listOf("new game", "new game"), listOf(inRomm(1), inRomm(2)))
            assertEquals(emptyList(), asked())
            assertEquals(listOf(false, false), missing())
        }

    @Test
    fun aBlankSaveOfAGameThatRommHasNoSaveOfSendsNothing() {
        add(1, "hour 1")
        run()
        saves.clear()
        play(BLANK)
        run()
        assertEquals("hour 1" to emptyList(), save.readText() to saves.toList())
        run()
        assertEquals(listOf(2 to "hour 1"), saves.map { it.romId to it.contentHash })
    }

    @Test
    fun aSaveThatCannotBeReadIsNotReplaced() {
        secondIsBehind()
        recordsOf(here = 1)
        play("$ODD, hour 41")
        repeat(3) { run() }
        assertEquals("$ODD, hour 41" to emptyList(), save.readText() to saves.toList())
    }
}
