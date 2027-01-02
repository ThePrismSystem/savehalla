package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.romm.RommException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.util.Base64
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

    /** The save went missing, and RomM refuses to list its saves when the game has one again. */
    private fun withoutRommsList(made: () -> Unit) {
        second.delete()
        roms.removeAt(1)
        add(1, "hour 40 .....")
        run()
        saves.clear()
        save.delete()
        listFailure = RommException.Unreachable(IOException("away"))
        run()
        made()
        listFailure = RommException.Blocked()
        run()
        assertEquals(emptyList(), saves)
        listFailure = null
        run()
        assertEquals(1, asked().size)
        assertEquals("hour 40 .....", inRomm(1))
    }

    @Test
    fun aNewGameWaitsWhileRommListsNothing() = withoutRommsList { play("new game") }

    /** Sigil calls it unchanged, as its state still has it. */
    @Test
    fun anOldSaveThatSigilKnowsWaitsWhileRommListsNothing() =
        withoutRommsList {
            val old = "hour 2 ."
            play(old)
            val state = Base64.getEncoder().encodeToString(old.toByteArray())
            records.update { all -> all.copy(sigilState = all.sigilState.mapValues { state }) }
        }

    /** The player has answered already which save to go on with. */
    @Test
    fun anOlderSaveThatThePlayerPutsBackGoesUpWithoutAQuestion() {
        second.delete()
        roms.removeAt(1)
        val old = add(1, "hour 1")
        add(1, "hour 2 .")
        run()
        saves.clear()
        save.delete()
        listFailure = RommException.Unreachable(IOException("away"))
        run()
        listFailure = null
        val environment =
            PullEnvironment(safetyIn(File(dir, "safety")) { now }, { now }, File(dir, "tmp"), collector = collector)
        val puller = PullRunner(romm, sigil, records, settings::read, environment)
        val versions = Versions(puller, access, { glanceSync().glance(it, access) }, { emptyList() }, { false })
        assertEquals(RestoreOutcome.Restored, runBlocking { versions.restore(first.path, old, pkg) })
        run()
        assertEquals("hour 1", save.readText())
        assertEquals(listOf("hour 1"), saves.map { it.contentHash })
        assertEquals(0, asked().size)
    }
}
