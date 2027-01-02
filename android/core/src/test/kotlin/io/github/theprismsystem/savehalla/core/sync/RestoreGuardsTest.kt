package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.retroarch.inFolder
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** What a pull never writes over: a card under another spelling, and the save of another maker's game. */
class RestoreGuardsTest : PullRunnerFixture() {
    private fun pull(
        pass: PullPass,
        target: GameTarget = gshe,
    ) = runBlocking { runner.pullSave(pass, target, remoteSave, here(gci(gshe)), false) }

    private val folding = passOver(FoldingAccess(access))

    @Test
    fun aFileUnderAnotherSpellingIsNotWrittenOver() {
        for (ending in listOf("ps2", "mcd", "mcr", "gme", "vmp", "raw", "bin", "mc2", "srm")) {
            val live = File(root, "memcards/Card.$ending").apply { parentFile.mkdirs() }.apply { writeText("live") }
            restorer.adds = "memcards/card.$ending"
            val reason = assertIs<PullOutcome.Failed>(pull(folding)).reason
            assertContains(reason, "already has the file Card.$ending")
            assertEquals("live", live.readText())
            assertFalse(File(root, "memcards/card.$ending").exists())
            assertEquals("old save", File(root, gci(gshe)).readText())
            assertEquals(null, pendingPutBack())
        }
    }

    @Test
    fun theSaveOfAnotherGameWithTheIdIsNotWrittenOverInOneRun() {
        val live = File(root, gci(gshe))
        restorer.notes = live.path
        val other = gshe.copy(game = gshe.game.copy(path = "/g/disc2.iso"), romId = 2)
        assertEquals(PullOutcome.Pulled, pull(pass))
        restorer.writes = null
        assertContains(assertIs<PullOutcome.Failed>(pull(pass, other)).reason, "has the same ID")
        assertEquals("restored save", live.readText())
        assertEquals(PullOutcome.Pulled, pull(pass))
    }

    /** A folder card that sigil takes for a missing one gets all of its files anew. */
    @Test
    fun aFolderUnderAnotherSpellingIsNotWrittenInto() {
        File(root, "memcards/Card.ps2/SAVE/icon.sys").apply { parentFile.mkdirs() }.writeText("live")
        restorer.adds = null
        restorer.notes = File(root, "memcards/card.ps2/SAVE/data").path
        assertContains(assertIs<PullOutcome.Failed>(pull(folding)).reason, "already has the file Card.ps2")
    }

    @Test
    fun aCardThatIsNotThereYetIsMade() {
        File(root, "memcards/Other.ps2").apply { parentFile.mkdirs() }.writeText("other")
        restorer.adds = "memcards/card.ps2"
        assertEquals(PullOutcome.Pulled, pull(folding))
        File(root, "memcards/Card2.ps2").writeText("live")
        restorer.adds = "memcards/card2.ps2"
        // Here they are two files, and the emulator looks for the second.
        assertEquals(PullOutcome.Pulled, pull(pass))
        assertEquals("live", File(root, "memcards/Card2.ps2").readText())
    }

    /** With a part of the folder unread, the other spelling can be in the rest. */
    @Test
    fun aFolderThatCantBeReadWholeIsNotWrittenInto() {
        File(root, "memcards/Card.ps2").apply { parentFile.mkdirs() }.writeText("live")
        val cut =
            object : SaveRootAccess by FoldingAccess(access) {
                override suspend fun walk(
                    root: String,
                    maxDepth: Int,
                ) = access.walk(root, maxDepth)?.copy(entries = emptyList(), truncated = true)
            }
        restorer.adds = "memcards/card.ps2"
        val outcome = runBlocking { runner.pullSave(passOver(cut), gshe, remoteSave, here(), false) }
        assertContains(assertIs<PullOutcome.Failed>(outcome).reason, "every file")
        assertEquals("live", File(root, "memcards/Card.ps2").readText())
    }

    private val sunshine =
        gshe.copy(game = gshe.game.copy(identity = gshe.game.identity?.copy(saveId = "GSHE", maker = "01")))
    private val theirs = "GC/USA/Card A/04-GSHE-Save.gci"

    /** A unit of an earlier version can hold the saves of a game and a mod of it. */
    @Test
    fun theSaveOfAnotherMakersGameStaysAsItWas() {
        File(root, theirs).writeText("newer")
        restorer.adds = theirs
        assertEquals(PullOutcome.Pulled, pull(pass, sunshine))
        assertEquals("newer", File(root, theirs).readText())
        assertEquals("restored save", File(root, gci(gshe)).readText())
        File(root, theirs).delete()
        assertEquals(PullOutcome.Pulled, pull(pass, sunshine))
        assertFalse(File(root, theirs).exists())
    }

    @Test
    fun aSaveOfAnotherMakersGameThatCantGoBackUndoesThePull() {
        File(root, theirs).writeText("newer")
        restorer.adds = theirs
        var fails = 1
        val full =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) = if (path.endsWith(theirs) && fails-- > 0) throw IOException("full") else access.write(path, from)
            }
        assertIs<PullOutcome.Failed>(pull(passOver(full), sunshine))
        assertEquals("newer", File(root, theirs).readText())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    /** One state for both would hold the hash of the other game's save. */
    @Test
    fun eachMakersGameHasAStateOfItsOwn() {
        restorer.writes = null
        assertEquals(PullOutcome.Pulled, pull(pass, sunshine))
        val first = restorer.requests.single().first
        // The state of the platform can be of the other game, and the record knows what was synced last.
        assertEquals(true, first.overwriteLocal)
        val kept = records.read().sigilState.keys - SIGIL_KEY
        assertEquals(setOf(SigilStateKey.parse("$PKG:gamecube/$LAYOUT/GSHE01")), kept)
    }

    /** Every kind of file that holds the saves of more than one game, and a folder that does. */
    private val shared =
        listOf(
            "memcards/Mcd001.ps2",
            "memcards/Mcd002.bin",
            "memcards/shared_card_1.mcd",
            "psxlab/cards/card1.mcd",
            "GC/MemoryCardA.USA.raw",
            "vmu_save_A1.bin",
            "pcsx-card1.mcd",
            "hdd/drive.img",
            "memcards/Folder.ps2/BASLUS-1/icon.sys",
            gci(gale),
        )

    /** Sigil makes a blank card in the place of one that isn't listed, without the game before. */
    @Test
    fun aFileThatAnEarlierPullMadeIsListedForTheNext() {
        for (path in shared) {
            val first = passOver(access)
            File(root, path).parentFile.mkdirs()
            restorer.requests.clear()
            restorer.adds = path
            assertEquals(PullOutcome.Pulled, pull(first))
            // The launch check has a pass for each pull, all from one look.
            assertEquals(PullOutcome.Pulled, pull(passOver(access), gale), path)
            val (one, two) = restorer.requests.map { it.first.collect.listing }
            assertFalse(path in one, path)
            assertContains(two, path)
            assertEquals(two.distinct(), two)
        }
    }

    /** A core's folder is where sigil reads from. */
    @Test
    fun aFileThatAPullMadeIsListedByItsPathInTheCoresFolder() {
        val card = "saves/Flycast/vmu_save_A1.bin"
        File(root, card).parentFile.mkdirs()
        val inCore = PullPass(run.inFolder("saves/Flycast"), access) { true }
        restorer.adds = card
        restorer.writes = null
        pull(inCore)
        pull(inCore, gale)
        assertEquals(
            listOf("vmu_save_A1.bin"),
            restorer.requests
                .last()
                .first.collect.listing,
        )
        // It is no file of another folder's.
        val other = PullPass(run.inFolder("saves/Other"), access) { true }
        restorer.adds = null
        pull(other)
        assertEquals(
            emptyList(),
            restorer.requests
                .last()
                .first.collect.listing,
        )
    }

    @Test
    fun aFileThatAPullMadeAndALaterOneRemovedIsNotListed() {
        val card = File(root, "memcards/Mcd001.ps2").apply { parentFile.mkdirs() }
        restorer.adds = "memcards/Mcd001.ps2"
        pull(pass)
        restorer.adds = null
        restorer.notes = card.path
        restorer.afterNote = { card.delete() }
        pull(pass)
        restorer.notes = null
        pull(pass, gale)
        assertFalse(
            "memcards/Mcd001.ps2" in
                restorer.requests
                    .last()
                    .first.collect.listing,
        )
    }

    /** The player restores over a look that stopped short, or another app made the card since. */
    @Test
    fun aFileThatTheLookMissedIsNotWrittenOver() {
        for (path in shared - gci(gale)) {
            val live = File(root, path).apply { parentFile.mkdirs() }.apply { writeText("live") }
            restorer.adds = path
            val reason = assertIs<PullOutcome.Failed>(pull(pass)).reason
            assertContains(reason, "didn't see the file ${live.name}")
            assertEquals("live", live.readText())
            assertEquals(null, pendingPutBack())
        }
    }

    @Test
    fun aFileThatTheRestoreItselfMadeCanBeWrittenAgain() {
        File(root, "memcards").mkdirs()
        restorer.adds = "memcards/Mcd001.ps2"
        restorer.addsTwice = true
        assertEquals(PullOutcome.Pulled, pull(pass))
    }

    /** Killed between sigil's write and the moment the other game's save goes back. */
    @Test
    fun aPullCutOffBeforeTheOtherMakersSaveIsBackLeavesItToTheNextRun() {
        for (before in listOf("newer", null)) {
            if (before == null) File(root, theirs).delete() else File(root, theirs).writeText(before)
            File(root, gci(gshe)).writeText("old save")
            restorer.adds = theirs
            restorer.dies = OutOfMemoryError("killed")
            assertFailsWith<OutOfMemoryError> { pull(pass, sunshine) }
            assertEquals("added", File(root, theirs).readText())
            restorer.dies = null
            runBlocking { runner.putBacks.pending(PKG, access) }
            assertEquals(before, File(root, theirs).takeIf { it.exists() }?.readText())
            assertEquals("old save", File(root, gci(gshe)).readText())
        }
    }

    private fun copyOf(vararg paths: String): SafetyCopy {
        val safety = safetyIn(safetyDir) { NOW }
        runBlocking { safety.keep(gshe.game.path, root.path, paths.toList()) { path, into -> access.copy(path, into) } }
        return safety.of(gshe.game.path).first()
    }

    /** A copy of an earlier version, or one made before sigil wrote to the other file. */
    @Test
    fun aSafetyCopyDoesntBringTheOtherMakersSaveBack() {
        File(root, theirs).writeText("old")
        val copy = copyOf(gci(gshe), theirs)
        File(root, theirs).writeText("newer")
        File(root, gci(gshe)).writeText("played on")
        val restored = runBlocking { runner.restoreCopy(pass, sunshine, copy, listOf(gci(gshe))) }
        assertEquals(PullOutcome.Pulled, restored)
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals("newer", File(root, theirs).readText())
    }

    /** The game's settings name a GCI folder elsewhere, so the copy has the real paths. */
    @Test
    fun aSafetyCopyOfAMovedFolderLeavesTheOtherMakersSaveToo() {
        File(root, theirs).writeText("newer")
        val moved = mapOf("0-${theirs.substringAfterLast('/')}" to "${root.path}/Mod/${theirs.substringAfterLast('/')}")
        val copy = copyOf(gci(gshe))
        File(copy.folder, moved.keys.single()).writeText("old")
        runBlocking { runner.restoreCopy(pass, sunshine, copy.copy(moved = moved), emptyList()) }
        assertFalse(File(moved.values.single()).exists())
    }

    @Test
    fun aSafetyCopyOfTheOtherMakersSaveAloneIsNotRestored() {
        File(root, theirs).writeText("old")
        val copy = copyOf(theirs)
        File(root, theirs).writeText("newer")
        val restored = runBlocking { runner.restoreCopy(pass, sunshine, copy, listOf(gci(gshe))) }
        assertContains(assertIs<PullOutcome.Failed>(restored).reason, "another game")
        assertEquals("newer", File(root, theirs).readText())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }
}
