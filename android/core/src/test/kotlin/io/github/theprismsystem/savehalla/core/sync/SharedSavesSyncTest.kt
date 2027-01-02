package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CopyOf
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.syncedWith
import io.github.theprismsystem.savehalla.core.backup.withCopiesSettled
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.SameSaves
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A PlayStation game in two emulators with different layouts: this one syncs, the other made RomM's save. */
class SharedSavesSyncTest : TwoWaySyncFixture() {
    override val definition =
        dolphin.copy(layout = "duckstation", platforms = listOf("psx"), states = emptyList())
    override val game = gshe.copy(game = gshe.game.copy(platform = "psx"))

    private fun keepTheSame(on: Boolean = true) = settings.update { it.copy(sameSaves = SameSaves(all = on)) }

    private fun theirs(
        hash: String,
        id: Int = 70,
    ) = remote(hash, id).copy(emulator = "armsx1")

    @Test
    fun anotherLayoutsNewerSaveComesDown() {
        synced()
        source.saves = listOf(theirs("synced", 69), theirs("newer").copy(madeFrom = 69))
        keepTheSame()
        assertEquals(1, sync().pulled)
        assertEquals("newer" to "armsx1", record().contentHash to record().syncedLayout)
        assertTrue(uploads.isEmpty())
    }

    @Test
    fun gamesNotKeptTheSameSeeTheirOwnLayoutOnly() {
        synced()
        source.saves = listOf(theirs("newer").copy(originDeviceId = DEVICE))
        assertEquals(0, sync().pulled)
        assertEquals(listOf("duckstation"), uploads.map { it.emulator })
    }

    @Test
    fun theSameSaveOfAnotherLayoutIsNotSentAgain() {
        synced()
        changeHere()
        source.saves = listOf(theirs("local-hash"))
        keepTheSame()
        assertEquals(BackupOutcome.Done(0, 0), sync().outcome)
        assertTrue(uploads.isEmpty() && records.read().conflicts.isEmpty())
        assertEquals("local-hash", record().contentHash)
    }

    @Test
    fun turningItOffSendsTheNextSave() {
        synced()
        records.update { all ->
            all.withGame(gshe.game.path, 1, PKG) {
                it.copy(syncedSaveAt = "2026-12-24T10:00:00", syncedLayout = "armsx1")
            }
        }
        // The last one this emulator made is older than what was shared since.
        val shared = theirs("synced", 71).copy(updatedAt = "2026-12-24T10:00:00")
        source.saves = listOf(shared, remote("ancient").copy(emulator = "duckstation"))
        // RomM has it, and another upload would move it above newer ones.
        assertEquals(0, sync().pulled)
        assertTrue(uploads.isEmpty())
        changeHere()
        sync()
        assertEquals(listOf("duckstation"), uploads.map { it.emulator })
        assertTrue(records.read().conflicts.isEmpty())
        assertEquals("duckstation", record().syncedLayout)
    }

    private fun backUpOnly() = settings.update { it.copy(mode = SyncMode.BACKUP_ONLY) }

    /** What the other emulator sent from this device. */
    private fun sent(change: (GameRecord) -> GameRecord = { it }) =
        records.update { all ->
            all.withGame(gshe.game.path, 1, OTHER) {
                change(
                    it.copy(
                        contentHash = "local-hash",
                        slot = "Thor (dev-1)",
                        layout = "armsx1",
                        uploadedAtMs = 7,
                        syncedLayout = "armsx1",
                    ),
                )
            }
        }

    private fun backUp() =
        runBlocking {
            val (snapshot, plan) = scan()
            runner.run(EmulatorRun(PKG, definition, root.path, snapshot.entries.keys.sorted(), emptyMap()), plan)
        }

    @Test
    fun aBackupDoesNotSendWhatAnotherEmulatorSent() {
        backUpOnly()
        keepTheSame()
        sent()
        assertEquals(BackupOutcome.Done(0, 1), backUp())
        assertTrue(uploads.isEmpty())
        val record = record()
        assertEquals("local-hash" to "Thor (dev-1)", record.contentHash to record.slot)
        assertEquals("armsx1", record.syncedLayout)
        assertEquals(7, record.uploadedAtMs)
        // Its files count as seen.
        assertEquals(emptyList(), runBlocking { scan() }.second.collect)
    }

    @Test
    fun aSharedSaveThatRommLostGoesUpAgain() {
        backUpOnly()
        keepTheSame()
        sent()
        synced("local-hash", "Thor (dev-1)")
        runBlocking {
            val (snapshot, plan) = scan()
            val run = EmulatorRun(PKG, definition, root.path, snapshot.entries.keys.sorted(), emptyMap())
            runner.run(run, plan.sending(listOf(game)))
        }
        assertEquals(1, uploads.size)
    }

    @Test
    fun aBackupSendsWhatTheOtherEmulatorDidNot() {
        backUpOnly()
        val others =
            listOf<(GameRecord) -> GameRecord>(
                { it.copy(contentHash = "other") },
                { it.copy(slot = "autosave") },
                { it.copy(slot = null) },
                { it.copy(layout = "pcsx2_standalone") },
                { GameRecord(2, contentHash = "local-hash", slot = "Thor (dev-1)", layout = "armsx1") },
            )
        keepTheSame()
        others.forEach { change ->
            records.update { it.copy(games = emptyMap()) }
            sent(change)
            backUp()
        }
        assertEquals(others.size, uploads.size)
        keepTheSame(false)
        records.update { it.copy(games = emptyMap()) }
        sent()
        backUp()
        assertEquals(others.size + 1, uploads.size)
    }

    /** The save here is a copy of the other emulator's, which hadn't sent it yet. Before it, RomM had "older". */
    private fun copied(
        sinceMs: Long? = null,
        isOverdue: Boolean = false,
    ) {
        keepTheSame()
        settings.update { it.copy(watched = setOf(PKG, OTHER)) }
        synced("older", settings.read().uploadSlot(DEVICE))
        records.update { all ->
            all.withGame(gshe.game.path, 1, PKG) {
                it.copy(copyOf = CopyOf(OTHER, "local-hash", null, "local-hash", sinceMs, isOverdue))
            }
        }
    }

    private fun settle() = records.update { it.withCopiesSettled(PKG, settings.read()) { NOW } }

    @Test
    fun aCopyIsLeftToItsSource() {
        backUpOnly()
        copied()
        settle()
        assertEquals(NOW, record().copyOf?.sinceMs)
        assertEquals(BackupOutcome.Done(0, 0), backUp())
        // Its source sends it, and then a newer one. The copy is never sent.
        sent()
        settle()
        assertEquals("local-hash" to null, record().contentHash to record().copyOf)
        assertEquals("Thor (dev-1)" to "armsx1", record().slot to record().syncedLayout)
        sent { it.copy(contentHash = "newer") }
        settle()
        backUp()
        assertTrue(uploads.isEmpty())
    }

    @Test
    fun aCopyOlderThanWhatItsSourceSentNeverGoesUp() {
        backUpOnly()
        copied(sinceMs = NOW - 7_200_000)
        sent { it.copy(contentHash = "newer") }
        settle()
        backUp()
        assertTrue(uploads.isEmpty())
        // RomM never had it, so nothing takes it for a save that is there.
        assertNull(record().slot)
    }

    @Test
    fun anOverdueCopyStaysBehindASourceThatSendsFirst() {
        backUpOnly()
        copied(sinceMs = NOW - 3_600_000)
        settle()
        assertEquals(true, record().copyOf?.isOverdue)
        // The source sends a newer save once this sync has its plan.
        sent { it.copy(contentHash = "newer") }
        assertEquals(BackupOutcome.Done(0, 1), backUp())
        assertTrue(uploads.isEmpty())
        assertEquals(null to false, record().copyOf to record().putBackHere)
    }

    @Test
    fun aCopyNoLongerKeptTheSameTakesTheNewerSaveInTwoWaySync() {
        copied()
        keepTheSame(false)
        sent { it.copy(contentHash = "newer", slot = "autosave", syncedLayout = "dolphin_standalone") }
        settle()
        assertEquals(Triple("local-hash", null, false), record().run { Triple(contentHash, copyOf, putBackHere) })
    }

    @Test
    fun theOthersWaitForTheCopyThatIsSentInstead() {
        backUpOnly()
        copied(isOverdue = true)
        val third = CopyOf(OTHER, "local-hash", null, "its own")
        records.update { all ->
            all
                .withGame(gshe.game.path, 1, PKG) { it.copy(putBackHere = true) }
                .withGame(gshe.game.path, 1, "org.third") { it.copy(copyOf = third) }
                .withGame("/other", 2, "org.third") { it.copy(copyOf = third) }
        }
        backUp()
        val games = records.read().games
        val waits = games.getValue(GameKey("org.third", gshe.game.path)).copyOf
        assertEquals(third.copy(pkg = PKG, before = "older", isBaseKnown = true), waits)
        assertEquals(third, games.getValue(GameKey("org.third", "/other")).copyOf)
    }

    @Test
    fun anOverdueCopyIsTriedUntilItIsSent() {
        backUpOnly()
        copied(isOverdue = true)
        records.update { all -> all.withGame(gshe.game.path, 1, PKG) { it.copy(putBackHere = true) } }
        settle()
        backUp()
        assertEquals(1, uploads.size)
        assertNull(record().copyOf)
    }

    @Test
    fun aCopyInTwoWaySyncWaitsAndThenTakesTheNewerSave() {
        copied()
        source.saves = listOf(theirs("older", 69))
        settle()
        assertEquals(0, sync().pulled)
        val newer = theirs("newer")
        sent { it.syncedWith(SyncedAs.of(newer)) }
        source.saves = listOf(newer)
        settle()
        assertEquals(1, sync().pulled)
        assertTrue(uploads.isEmpty() && records.read().conflicts.isEmpty())
        assertEquals("newer", record().contentHash)
    }

    @Test
    fun anotherDevicesSaveDoesNotReplaceACopyThatWaits() {
        copied()
        source.saves = listOf(theirs("another device's"))
        settle()
        assertEquals(0, sync().pulled)
        assertTrue(uploads.isEmpty() && records.read().conflicts.isEmpty())
    }

    @Test
    fun aSaveMadeAfterTheCopyGoesUp() {
        backUpOnly()
        copied()
        changeHere()
        settle()
        backUp()
        assertEquals(1, uploads.size)
        assertNull(record().copyOf)
    }

    @Test
    fun aCopyGoesUpWhenItsSourceWillNotSendIt() {
        backUpOnly()
        val cases =
            listOf(
                { copied(sinceMs = NOW - 3_600_000) },
                { copied(sinceMs = NOW + 1) },
                { copied().also { settings.update { it.copy(watched = setOf(PKG)) } } },
                { copied().also { keepTheSame(false) } },
            )
        cases.forEachIndexed { i, case ->
            records.update { it.copy(games = emptyMap()) }
            case()
            settle()
            backUp()
            assertEquals(i + 1, uploads.size)
        }
    }

    @Test
    fun aCopyOfTheSaveRommHasNeedsNoWait() {
        backUpOnly()
        copied()
        records.update { all ->
            all.withGame(
                gshe.game.path,
                1,
                PKG,
            ) { it.copy(copyOf = CopyOf(OTHER, "local-hash", "local-hash", "local-hash")) }
        }
        sent()
        settle()
        assertNull(record().copyOf)
    }

    /** RetroArch plays the game with another core now, whose folder has an old save. */
    @Test
    fun aSaveThatIsNotTheSharedOneIsAskedAbout() {
        synced()
        records.update { all ->
            all.withGame(gshe.game.path, 1, PKG) {
                it.copy(
                    syncedSaveAt = "2026-12-24T10:00:00",
                    syncedLayout = "armsx1",
                    saveFolders = setOf("/the other core's folder"),
                )
            }
        }
        source.saves = listOf(remote("theirs").copy(emulator = "duckstation"))
        sync()
        assertTrue(uploads.isEmpty())
        assertEquals(1, records.read().conflicts.size)
    }
}
