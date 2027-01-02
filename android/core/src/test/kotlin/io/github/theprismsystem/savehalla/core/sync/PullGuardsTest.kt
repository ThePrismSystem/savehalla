package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.CopyOf
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.share.SharedUnit
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a pull asks again right before it writes, and what it leaves alone. */
class PullGuardsTest : PullRunnerFixture() {
    /** The next sync must not take the save for one the player put back, or it asks about it. */
    @Test
    fun aStateThatGoesBackSaysNothingOfTheSave() {
        val copied = CopyOf(PKG, "one", null, "here")
        val path = gshe.game.path
        records.update { all ->
            all.withGame(path, 1, PKG) {
                it.copy(copyOf = copied, errors = GameErrors("save", "pull", mapOf(STATE to "state")))
            }
        }
        val safety = safetyIn(safetyDir) { NOW }
        runBlocking { safety.keep(path, root.path, listOf(STATE)) { from, into -> File(from).copyTo(into) } }
        File(root, STATE).writeText("newer state")
        val copy = safety.of(path).single()
        val outcome = runBlocking { runner.restoreCopy(pass, gshe, copy, emptyList(), isState = true) }
        assertEquals(PullOutcome.Pulled, outcome)
        assertEquals("old state", File(root, STATE).readText())
        assertFalse(record().putBackHere)
        assertEquals(copied, record().copyOf)
        assertEquals(GameErrors("save", "pull"), record().errors)

        assertEquals(PullOutcome.Pulled, runBlocking { runner.restoreCopy(pass, gshe, copy, emptyList()) })
        assertTrue(record().putBackHere)
        assertNull(record().copyOf)
        assertEquals(GameErrors(), record().errors)
    }

    /** Another emulator saves in the same folder, and the file that its restore removed isn't there to be seen. */
    @Test
    fun aBackupDoesNotGoOverAFileThatStillHasToGoBack() {
        val path = gshe.game.path
        val safety = safetyIn(safetyDir) { NOW }
        val kept =
            runBlocking {
                safety.open(path, root.path, listOf(gci(gshe))) { from, into -> File(from).copyTo(into) }
            }
        kept.noteWrite("${root.path}/${gci(gshe)}", added = false)
        File(root, gci(gshe)).delete()
        records.update { it.copy(pendingPutBacks = mapOf(GameKey("org.twin", path) to kept.folder.path)) }
        val copy = safety.of(path).single()
        assertIs<PullOutcome.Failed>(runBlocking { runner.restoreCopy(pass, gshe, copy, emptyList()) })
        assertIs<PullOutcome.Failed>(runBlocking { runner.restoreCopy(pass, gshe, copy, listOf(gci(gshe))) })
        assertFalse(File(root, gci(gshe)).exists())
    }

    /** Sigil doesn't look at what is there when it is to replace the save anyway. */
    @Test
    fun aSaveFileMadeSinceTheDecisionIsAConflict() {
        val seen = mapOf(gci(gshe) to entryOf(File(root, gci(gshe))))
        var files = seen.keys + "GC/USA/Card A/01-GSHE-Extra.gci"
        var looks = 0
        val here =
            SaveFiles(seen) {
                looks++
                files
            }
        val pull = { overwrite: Boolean ->
            runBlocking { runner.pullSave(pass, gshe, remoteSave, here, overwrite) }
        }
        assertEquals(PullOutcome.Conflict, pull(true))
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals(emptyList(), kept())
        files = seen.keys
        assertEquals(PullOutcome.Pulled, pull(true))
        assertEquals(2, looks)
    }

    @Test
    fun aSaveChangedDuringThatLookIsAConflictToo() {
        val save = File(root, gci(gshe))
        val here =
            SaveFiles(mapOf(gci(gshe) to entryOf(save))) {
                save.writeText("saved meanwhile")
                setOf(gci(gshe))
            }
        assertEquals(PullOutcome.Conflict, runBlocking { runner.pullSave(pass, gshe, remoteSave, here, true) })
        assertEquals("saved meanwhile", save.readText())
    }

    @Test
    fun aPullThatSigilChecksDoesNotLookAgain() {
        val seen = mapOf(gci(gshe) to entryOf(File(root, gci(gshe))))
        val here = SaveFiles(seen) { error("not needed") }
        val outcome = runBlocking { runner.pullSave(pass, gshe, remoteSave, here, false) }
        assertEquals(PullOutcome.Pulled, outcome)
    }

    @Test
    fun aStateStaysWhenTheEmulatorStartsWhileItIsCopied() {
        var copied = false
        val slow =
            object : SaveRootAccess by access {
                override suspend fun copy(
                    path: String,
                    into: File,
                ) = access.copy(path, into).also { copied = true }
            }
        assertEquals(PullOutcome.Running, pullState(over = PullPass(run, slow) { !copied }))
        assertTrue(copied)
        assertEquals("old state", File(root, STATE).readText())
        assertEquals(emptyList(), kept())
    }

    @Test
    fun aFirstStateStaysAwayWhenTheEmulatorStarts() {
        File(root, STATE).delete()
        var asked = 0
        assertEquals(PullOutcome.Running, pullState(over = PullPass(run, access) { asked++ == 0 }))
        assertFalse(File(root, STATE).exists())
    }

    /** EmuCoreX ignores a card that no slot has, so the game would start without the save. */
    @Test
    fun aSaveForAnEmulatorWithoutACardInUseIsNotWritten() {
        val definition = DefinitionLoader.loadAll().single { it.id == "emucorex" }
        var listing = emptyList<String>()
        val pull = { options: Map<String, String> ->
            val over = PullPass(EmulatorRun(PKG, definition, root.path, listing, options), access) { true }
            runBlocking { runner.pullSave(over, gshe, remoteSave, here(), false) }
        }
        val failed = assertIs<PullOutcome.Failed>(pull(mapOf("Slot1_Filename" to "")))
        assertTrue("Start a game in EmuCoreX once" in failed.reason, failed.reason)
        // A new game makes no card when the one of 0.1.0-beta.1 is there, so that advice would not help.
        listing = listOf("memcards/no card in use.ps2")
        val ignored = assertIs<PullOutcome.Failed>(pull(emptyMap()))
        assertTrue("Select that card in EmuCoreX" in ignored.reason, ignored.reason)
        val over = PullPass(EmulatorRun(PKG, definition, root.path, listing, emptyMap()), access) { true }
        val unit = SharedUnit(File(dir, "unit"), "a.ps2", "h", definition.layout)
        assertEquals(ignored, runBlocking { runner.restoreUnit(over, gshe, unit, here()) })
        assertEquals(emptyList(), source.downloads)
        assertEquals(emptyList(), restorer.requests)
        // The name that 0.1.0-beta.1 gave to a card it made is a card like any other.
        assertEquals(PullOutcome.Pulled, pull(mapOf("Slot2_Filename" to "no card in use.ps2")))
        val options =
            restorer.requests
                .single()
                .first.collect.options
        assertEquals(2, options.values.distinct().size)
    }
}
