package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration

/** What a restore that stops partway leaves. */
class PullWritesTest : PullRunnerFixture() {
    @Test
    fun cardTheGameIsNotOnYetGoesBackWhole() {
        val card = "GC/MemoryCardA.USA.59.raw"
        File(root, card).also { it.parentFile.mkdirs() }.writeText("other games")
        restorer.adds = card
        restorer.writesTo = card
        restorer.writes = null
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        val outcome = runBlocking { runner.pullSave(passOver(access, card), gshe, remoteSave, here(), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("other games", File(root, card).readText())
        assertEquals("other games", File(kept().single(), card).readText())
    }

    @Test
    fun failedRestoreToAGamesOwnCardLeavesTheEverydayCard() {
        val shared = File(root, "memcards/shared_card_1.mcd").apply { parentFile.mkdirs() }
        shared.writeText("everyday saves")
        val station = DefinitionLoader.loadAll().single { it.id == "duckstation" }
        val own = "[MemoryCards]\nCard1Type = Shared\nCard1Path = ${dir.path}/own.mcd\n"
        val disc =
            assertNotNull(
                gshe.game.identity,
            ).copy(platform = "psx", titleId = "SCUS-94163", saveId = "SCUS-94163")
        val psx = gshe.copy(game = gshe.game.copy(identity = disc))
        val stationRun =
            EmulatorRun(
                PKG,
                station,
                root.path,
                emptyList(),
                emptyMap(),
                gameSettings =
                    mapOf(
                        "SCUS-94163.ini" to own,
                    ),
            )
        // Sigil's own redirect sends this name to the game's card, which can't be written.
        restorer.notes = shared.path
        restorer.writes = null
        restorer.result = RestoreResult.Refused(Refusal.Io("read-only"))
        val theirs = remoteSave.copy(emulator = station.layout)
        val outcome =
            runBlocking { runner.pullSave(PullPass(stationRun, access) { true }, psx, theirs, here(), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("everyday saves", shared.readText())
    }

    @Test
    fun gamesOwnCardGoesBackWhereItIs() {
        val own = File(dir, "own.mcd").apply { writeText("own card") }
        val station = DefinitionLoader.loadAll().single { it.id == "duckstation" }
        val settings = "[MemoryCards]\nCard1Type = Shared\nCard1Path = ${own.path}\n"
        val disc =
            assertNotNull(
                gshe.game.identity,
            ).copy(platform = "psx", titleId = "SCUS-94163", saveId = "SCUS-94163")
        val psx = gshe.copy(game = gshe.game.copy(identity = disc))
        val stationRun =
            EmulatorRun(
                PKG,
                station,
                root.path,
                emptyList(),
                emptyMap(),
                gameSettings =
                    mapOf(
                        "SCUS-94163.ini" to settings,
                    ),
                gameFiles = setOf(own.path),
            )
        restorer.notes = "${root.path}/memcards/shared_card_1.mcd"
        restorer.afterNote = { own.writeText("half") }
        restorer.writes = null
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        val theirs = remoteSave.copy(emulator = station.layout)
        val over = PullPass(stationRun, access) { true }
        assertIs<PullOutcome.Failed>(runBlocking { runner.pullSave(over, psx, theirs, here(), false) })
        assertEquals("own card", own.readText())
        // The copy of a card from elsewhere can be restored too.
        own.writeText("later")
        val copy = SafetyCopies(safetyDir, { NOW }).of(psx.game.path).single()
        assertEquals(PullOutcome.Pulled, runBlocking { runner.restoreCopy(over, psx, copy, emptyList()) })
        assertEquals("own card", own.readText())
    }

    @Test
    fun sessionPlayedDuringTheDownloadIsNotReplaced() {
        val seen = mapOf(gci(gshe) to entryOf(File(root, gci(gshe))))
        File(root, gci(gshe)).writeText("played meanwhile")
        val outcome = runBlocking { runner.pullSave(pass, gshe, remoteSave, SaveFiles(seen), true) }
        assertEquals(PullOutcome.Conflict, outcome)
        assertEquals("played meanwhile", File(root, gci(gshe)).readText())
        assertEquals(emptyList(), restorer.requests)
        val now = mapOf(gci(gshe) to entryOf(File(root, gci(gshe))))
        assertEquals(
            PullOutcome.Pulled,
            runBlocking { runner.pullSave(pass, gshe, remoteSave, SaveFiles(now), true) },
        )
    }

    @Test
    fun emulatorStartedDuringTheRestoreGetsItsOldSave() {
        val eager = PullEnvironment(SafetyCopies(safetyDir, { NOW }), { NOW }, tempDir, Duration.ZERO)
        val asking = PullRunner(source, restorer, records, { settings }, eager)
        var asked = 0
        restorer.adds = "GC/USA/Card A/01-GSHE-Second.gci"
        restorer.afterNote = { File(root, gci(gshe)).writeText("half") }
        restorer.notes = File(root, gci(gshe)).path
        // Closed for the download, the safety copy and the first file, then started.
        val starting = PullPass(run, access) { asked++ < 3 }
        val outcome = runBlocking { asking.pullSave(starting, gshe, remoteSave, here(gci(gshe)), false) }
        assertEquals(PullOutcome.Running, outcome)
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertNull(record().problem)
        assertNull(pendingPutBack())
    }

    @Test
    fun failedRestoreOnASharedCardPutsTheWholeCardBack() {
        val card = "GC/MemoryCardA.USA.59.raw"
        File(root, card).also { it.parentFile.mkdirs() }.writeText("both games")
        restorer.writesTo = card
        restorer.writes = "half written"
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        val outcome = runBlocking { runner.pullSave(pass, gshe, remoteSave, here(card), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("both games", File(root, card).readText())
        assertEquals("both games", File(kept().single(), card).readText())
    }

    @Test
    fun filesTheRestoreAddedGoWithAFailedOne() {
        val added = "GC/USA/Card A/01-GSHE-Second.gci"
        restorer.adds = added
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertFalse(File(root, added).exists())
    }

    @Test
    fun failedRestoreOntoNoSaveLeavesNothing() {
        File(root, gci(gshe)).delete()
        restorer.adds = gci(gshe)
        // Not sigil's I/O error, but files were written before it.
        restorer.result = RestoreResult.Refused(Refusal.Other("OOM", null))
        val bare = PullPass(run.copy(listing = emptyList()), access) { true }
        val outcome = runBlocking { runner.pullSave(bare, gshe, remoteSave, here(), false) }
        assertEquals(PullOutcome.Failed("OOM"), outcome)
        assertFalse(File(root, gci(gshe)).exists())
        assertEquals(emptyList(), kept())
        assertNull(pendingPutBack())
    }
}
