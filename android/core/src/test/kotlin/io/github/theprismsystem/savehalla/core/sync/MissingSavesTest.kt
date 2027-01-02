package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.NOT_COLLECTED
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveLook
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.SaveRootSource
import io.github.theprismsystem.savehalla.core.definitions.Setting
import io.github.theprismsystem.savehalla.core.definitions.SettingFormat
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.match.CatalogSource
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** What a sync and the launch check do about a synced game whose save is no longer on the device. */
class MissingSavesTest : EmulatorSyncFixture() {
    private val file get() = File(root, gci)
    private val record get() =
        records
            .read()
            .games.values
            .single()

    private fun remote(
        hash: String,
        at: String = "2026-12-23T10:00:00",
        id: Int = 1,
    ) = RommSave(id, "save.gci", "autosave", at, hash, 7, "dolphin_standalone", "dev-1")

    /** A save of a hundred hours that is the same here and in RomM. The hash of a save is its text. */
    private fun synced() {
        whileCollecting = {
            val text = file.readText()
            val change =
                if (requests.last().state?.decodeToString() == text) SaveChange.UNCHANGED else SaveChange.CHANGED
            answer =
                if (text.isEmpty() || text == BLANK || text.startsWith(ODD)) {
                    CollectResult.NoSaves()
                } else {
                    CollectResult.Collected("save.gci", text, change, text.encodeToByteArray())
                }
        }
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        write(gci, HOURS)
        sync(twoWay = twoWay())
        remoteSaves = listOf(remote(HOURS))
        saves.clear()
    }

    /** The game makes its first save again, and the emulator closes. */
    private fun aNewGameIsAskedAbout() {
        write(gci, "new game")
        sync(twoWay = twoWay())
        assertEquals(emptyList(), saves.map { it.contentHash })
        assertEquals(1, records.read().conflicts.size)
        assertEquals("new game", file.readText())
    }

    @Test
    fun aSaveGoneWhileRommIsOutOfReachIsMissing() {
        synced()
        file.delete()
        listFailure = RommException.Unreachable(IOException("away from home"))
        sync(twoWay = twoWay())
        listFailure = null
        aNewGameIsAskedAbout()
    }

    @Test
    fun aSaveGoneWhileTheSignInHasEndedIsMissing() {
        synced()
        file.delete()
        savedFailure = RommException.Unauthorized()
        assertEquals(BackupOutcome.SignedOut, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).outcome)
        savedFailure = null
        aNewGameIsAskedAbout()
    }

    @Test
    fun aGameThatRunsIsNotLookedAtWithoutRomm() {
        synced()
        file.delete()
        running = true
        savedFailure = RommException.Unauthorized()
        sync(twoWay = twoWay())
        assertEquals(false, record.saveMissing)
        running = false
        settings.update { it.copy(mode = SyncMode.BACKUP_ONLY) }
        sync(twoWay = twoWay())
        assertEquals(false, record.saveMissing)
    }

    @Test
    fun aLookThatFailsLeavesTheOutcomeAsItWas() {
        synced()
        savedFailure = RommException.Unauthorized()
        val twoWay = TwoWay(saveSource, twoWay().puller) { throw HelperGone() }
        assertEquals(BackupOutcome.SignedOut, assertIs<SyncResult.Ran>(sync(twoWay = twoWay)).outcome)
    }

    @Test
    fun aNewGameAfterTheEmulatorWasInstalledAgainIsAskedAbout() {
        synced()
        root.deleteRecursively()
        assertFailsWith<IOException> { sync(twoWay = twoWay()) }
        aNewGameIsAskedAbout()
    }

    @Test
    fun aNewGameAfterTheLaunchCheckFoundNoFolderIsAskedAbout() {
        synced()
        root.deleteRecursively()
        assertEquals(emptyList(), runBlocking { glanceSync().launchGlance(pkg, access) }.seen)
        aNewGameIsAskedAbout()
    }

    @Test
    fun aFolderThatComesBackAsItWasAsksNothing() {
        synced()
        val away = File(dir, "away")
        root.renameTo(away)
        assertFailsWith<IOException> { sync(twoWay = twoWay()) }
        assertEquals(true, record.saveMissing)
        away.renameTo(root)
        sync(twoWay = twoWay())
        assertEquals(false, record.saveMissing)
        write(gci, "a hundred and one hours")
        sync(twoWay = twoWay())
        assertEquals(listOf("a hundred and one hours"), saves.map { it.contentHash })
    }

    @Test
    fun aFolderThatTheSettingsNameAndThatIsGoneHasNoSaves() {
        synced()
        val pointer = File(dir, "pointer").apply { writeText(root.path) }
        val named = dolphin.copy(saveRootFrom = listOf(SaveRootSource(Setting(pointer.path, SettingFormat.TEXT))))
        root.deleteRecursively()
        assertFailsWith<IOException> { sync(listOf(named), twoWay = twoWay()) }
        assertEquals(true, record.saveMissing)
    }

    private fun missingWithout(
        folder: String,
        saveFolders: Set<String> = setOf(folder),
    ): Boolean {
        synced()
        records.update { all ->
            all.copy(
                saveRoots = mapOf(pkg to folder),
                games = all.games.mapValues { it.value.copy(saveFolders = saveFolders) },
            )
        }
        runBlocking { stores.foundRoot(dolphin.copy(saveRoot = listOf(folder)), pkg, access) }
        return record.saveMissing
    }

    @Test
    fun savesOnStorageThatIsOutAreNotMissing() {
        assertEquals(false, missingWithout("/storage/1234-ABCD/dolphin"))
        assertEquals(false, missingWithout("${PathTemplate.SHARED}/dolphin"))
    }

    @Test
    fun savesInAnotherFolderThatIsThereAreNotMissing() {
        val gone = File(dir, "gone").path
        assertEquals(false, missingWithout(gone, setOf(games.path)))
        assertEquals(true, missingWithout(gone, setOf(File(dir, "gone too").path)))
        assertEquals(true, missingWithout(gone, setOf("$gone/saves")))
    }

    @Test
    fun aHelperThatIsGoneSaysNothingOfTheSaves() {
        synced()
        val lost =
            object : SaveRootAccess by access {
                override suspend fun exists(path: String): Boolean = throw HelperGone()
            }
        assertFailsWith<HelperGone> { runBlocking { stores.foundRoot(dolphin, pkg, lost) } }
        assertEquals(false, record.saveMissing)
    }

    private fun launchSync(source: CatalogSource) =
        EmulatorSync(
            stores,
            listOf(dolphin),
            LibraryScanner(listOf(dolphin), identifier),
            CatalogSync(source, catalogStore),
            collector,
            SyncClock({ now }, {}),
        )

    @Test
    fun theLaunchCheckNotesAMissingSaveBeforeItWaitsForRomm() =
        runTest {
            synced()
            file.delete()
            val hangs =
                object : CatalogSource by source {
                    override suspend fun savedRoms(states: Boolean): Set<Int> {
                        delay(60_000)
                        return emptySet()
                    }
                }
            val check = LaunchCheck(saveSource, records::read, { launchSync(hangs).launchGlance(it, access).seen })
            assertEquals(LaunchDecision.Resume, check.check(pkg, "dev-1"))
            assertEquals(true, record.saveMissing)
        }

    @Test
    fun theLaunchCheckFindsAGameThatRommHasASaveOfSince() {
        synced()
        file.delete()
        // The game's ID is known, but nothing of a save.
        records.update { it.copy(games = emptyMap()) }
        library.update { all -> all.copy(games = all.games.map { it.copy(savedIn = emptySet()) }) }
        catalogStore.update { it.copy(saved = emptySet()) }
        val seen = runBlocking { glanceSync().launchGlance(pkg, access) }.seen
        assertEquals(listOf(7), seen.flatMap { it.targets }.map { it.romId })
    }

    @Test
    fun rommsSaveReplacesAnEmptyFile() {
        synced()
        write(gci, "")
        val ran = assertIs<SyncResult.Ran>(sync(twoWay = twoWay()))
        assertEquals(1 to emptyList(), ran.pulled to saves.toList())
        assertEquals(true, restored.single().overwriteLocal)
        assertEquals("restored", file.readText())
        assertEquals(true, File(dir, "safety").walk().any { it.name == file.name })
    }

    /** As beta.2 left it: the empty file is noted, and no save came down. */
    @Test
    fun rommsSaveReplacesAnEmptyFileFromBefore() {
        synced()
        notedUnread("")
        sync(twoWay = twoWay())
        assertEquals("restored", file.readText())
    }

    @Test
    fun theLaunchCheckOffersRommsSaveForAnEmptyFile() {
        synced()
        write(gci, "")
        val check = LaunchCheck(saveSource, records::read, { glanceSync().launchGlance(it, access).seen })
        val offer = assertIs<LaunchDecision.Offer>(runBlocking { check.check(pkg, "dev-1") }).games.single()
        assertEquals(false to true, offer.conflict to offer.overwrites)
        assertEquals(true, record.saveMissing)
    }

    @Test
    fun rommsSaveComesBackOntoABlankCard() {
        synced()
        write(gci, BLANK)
        assertEquals(1, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).pulled)
        assertEquals("restored", file.readText())
        assertEquals(emptyMap(), records.read().withoutSave)
    }

    @Test
    fun aCardThatIsBlankWhileRommIsOutOfReachHasNoSave() {
        synced()
        write(gci, BLANK)
        listFailure = RommException.Unreachable(IOException("away from home"))
        sync(twoWay = twoWay())
        assertEquals(true, record.saveMissing)
        listFailure = null
        aNewGameIsAskedAbout()
    }

    @Test
    fun aBlankFileWhosePullWaitsStillHasNoSave() {
        synced()
        write(gci, BLANK)
        running = true
        repeat(2) {
            sync(twoWay = twoWay())
            assertEquals(true, record.saveMissing)
        }
        running = false
        aNewGameIsAskedAbout()
    }

    @Test
    fun aPullThatWaitedComesDownAtTheNextSync() {
        synced()
        write(gci, BLANK)
        running = true
        sync(twoWay = twoWay())
        running = false
        sync(twoWay = twoWay())
        assertEquals("restored", file.readText())
    }

    /** As beta.2 left it: the blank file is noted with an error, and no save came down. */
    @Test
    fun rommsSaveComesBackOntoABlankFileFromBefore() {
        synced()
        notedUnread(BLANK)
        sync(twoWay = twoWay())
        assertEquals("restored" to null, file.readText() to record.problem)
    }

    private fun notedUnread(text: String) {
        write(gci, text)
        val seen = mapOf(gci to FileEntry(gci, false, file.length(), file.lastModified()))
        val error = GameErrors(save = NOT_COLLECTED + file.name)
        records.update { all ->
            all.copy(games = all.games.mapValues { it.value.copy(snapshot = seen, errors = error) })
        }
    }

    @Test
    fun aSaveThatCannotBeReadStays() {
        synced()
        write(gci, "$ODD, a hundred and one hours")
        repeat(2) { assertEquals(0, assertIs<SyncResult.Ran>(sync(twoWay = twoWay())).pulled) }
        assertEquals(true to false, (record.problem != null) to record.saveMissing)
        // A newer one in RomM is a question.
        remoteSaves = listOf(remote("theirs", "2026-12-24T10:00:00", 2))
        sync(twoWay = twoWay())
        assertEquals("$ODD, a hundred and one hours", file.readText())
        assertEquals(1, records.read().conflicts.size)
        keepThisDevices()
        repeat(2) { sync(twoWay = twoWay()) }
        assertEquals("$ODD, a hundred and one hours", file.readText())
        assertEquals(0 to 1, records.read().conflicts.size to records.read().answers.size)
        assertEquals(emptyList(), saves.map { it.contentHash })
    }

    /** A game that was opened here and never saved can leave files that sigil finds no save in. */
    private fun keptUnread() {
        synced()
        records.update { it.copy(games = emptyMap(), sigilState = emptyMap()) }
        write(gci, "$ODD bytes")
        sync(twoWay = twoWay())
        keepThisDevices()
    }

    @Test
    fun keepingASaveThatCannotBeReadIsNotForTheFirstRealOne() {
        keptUnread()
        aNewGameIsAskedAbout()
        keepThisDevices()
        write(gci, "new game, played on")
        sync(twoWay = twoWay())
        assertEquals(listOf("new game, played on"), saves.map { it.contentHash })
    }

    @Test
    fun keepingASaveThatCannotBeReadHoldsWhileItsFilesAreTheSame() {
        keptUnread()
        repeat(2) { sync(twoWay = twoWay()) }
        assertEquals(0 to 1, records.read().conflicts.size to records.read().answers.size)
        aNewGameIsAskedAbout()
    }

    @Test
    fun aKeptSaveThatCannotBeReadLaterIsNotForTheNextOne() {
        synced()
        write(gci, "two hundred hours")
        remoteSaves = listOf(remote("theirs", "2026-12-24T10:00:00", 2))
        sync(twoWay = twoWay())
        keepThisDevices()
        write(gci, "$ODD, three hundred hours")
        repeat(2) { sync(twoWay = twoWay()) }
        assertEquals("$ODD, three hundred hours", file.readText())
        assertEquals(0, records.read().conflicts.size)
        aNewGameIsAskedAbout()
    }

    /** Nothing goes up, so RomM's list of games isn't read for it at each sync. */
    @Test
    fun aKeptSaveThatCannotBeReadDoesNotReadTheGamesAgain() {
        synced()
        write(gci, "$ODD save")
        remoteSaves = listOf(remote("theirs", "2026-12-24T10:00:00", 2))
        sync(twoWay = twoWay())
        keepThisDevices()
        romFailure = RommException.Http(500, null)
        platformCalls = 0
        repeat(3) { sync(twoWay = twoWay()) }
        assertEquals(0, platformCalls)
    }

    /** RomM has no save of the game left, so there is nothing to ask about. */
    @Test
    fun aSaveThatCannotBeReadReadsTheGamesAgainOnlyOnce() {
        synced()
        write(gci, "$ODD save")
        remoteSaves = emptyList()
        romFailure = RommException.Http(500, null)
        platformCalls = 0
        repeat(3) { sync(twoWay = twoWay()) }
        assertEquals(1, platformCalls)
    }

    private fun keepThisDevices() =
        records.update { all ->
            checkNotNull(Conflicts.answer(all, all.conflicts.values.single(), Choice.KEEP_DEVICE))
        }

    @Test
    fun aFileThatCannotBeCopiedIsNotKnownToBeBlank() {
        synced()
        write(gci, BLANK)
        val look =
            SaveLook(collector, records, settings::read, File(dir, "tmp")) { _, _ -> throw IOException("gone") }
        val lost = SaveLook(collector, records, settings::read, File(dir, "tmp")) { _, _ -> throw HelperGone() }
        runBlocking {
            val glance = glanceSync().glance(pkg, access).seen.single()
            val target = glance.targets.single()
            assertEquals(false, look.isNone(glance.run, glance.plan, target))
            assertFailsWith<HelperGone> { lost.isNone(glance.run, glance.plan, target) }
            val large = mapOf(target.game.path to mapOf(gci to FileEntry(gci, false, Long.MAX_VALUE, 1)))
            assertEquals(false, lost.isNone(glance.run, glance.plan.copy(entries = large), target))
        }
    }

    @Test
    fun anAnswerToKeepTheSaveIsNotForTheNextOne() {
        synced()
        write(gci, "a hundred and one hours")
        remoteSaves = listOf(remote("theirs", "2026-12-24T10:00:00", 2))
        sync(twoWay = twoWay())
        keepThisDevices()
        file.delete()
        listFailure = RommException.Unreachable(IOException("away from home"))
        sync(twoWay = twoWay())
        listFailure = null
        aNewGameIsAskedAbout()
    }

    @Test
    fun anAnswerToKeepTheSaveIsNotForAGameWithoutAFolder() {
        synced()
        val answer = Answer(Choice.KEEP_DEVICE, record.snapshot, 1, "2026-12-23T10:00:00")
        val key =
            ConflictKey(
                records
                    .read()
                    .games.keys
                    .single(),
            )
        records.update { it.copy(answers = mapOf(key to answer)) }
        root.deleteRecursively()
        assertFailsWith<IOException> { sync(twoWay = twoWay()) }
        assertEquals(emptyMap(), records.read().answers)
    }

    @Test
    fun anEmptyStateIsNotSent() {
        write(gci)
        write(STATE, "a good state")
        sync()
        write(STATE, "")
        sync()
        assertEquals(1, states.size)
        // Emptied once the sync saw it.
        write(STATE, "a newer state")
        write(gci, "a newer save")
        whileCollecting = { write(STATE, "") }
        sync()
        assertEquals(1, states.size)
    }

    private companion object {
        const val HOURS = "a hundred hours"
        const val BLANK = "\u0000\u0000\u0000"
        const val ODD = "odd"
        const val STATE = "StateSaves/GSHE01.s01"
    }
}
