package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.CopyOf
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SaveSharerTest : ShareFixture() {
    /** Nothing catches it, as when Android ends the app. */
    private class AppEnds : Error()

    @Test
    fun aNewSaveReachesTheOtherEmulators() =
        runTest {
            play(DUCK, "one")
            assertEquals(SaveSharer.Ran(setOf(ARMS, RETRO)), sharer.run(DUCK))
            assertEquals(listOf("one", "one", "one"), saves())
            play(ARMS, "two")
            assertEquals(setOf(DUCK, RETRO), sharer.run(ARMS).changed)
            assertEquals(listOf("two", "two", "two"), saves())
            assertEquals(
                3,
                shared
                    .read()
                    .games
                    .getValue(FF7)
                    .members.values
                    .count { it.version == 2 },
            )
        }

    @Test
    fun aCopyTellsWhichEmulatorSendsIt() =
        runTest {
            sent(DUCK)
            unsent += DUCK
            play(DUCK, "one")
            sharer.run()
            val copy = record(ARMS)
            assertEquals(CopyOf(DUCK, "hash of one", "in RomM", "hash of one"), copy.copyOf)
            assertFalse(copy.putBackHere)
            assertEquals(setOf("FF7.sav"), copy.snapshot.keys)
            // A copy of a copy isn't in RomM either.
            file(RETRO, FF7).delete()
            records.update { all -> all.withGame(FF7, 1, ARMS) { it.copy(contentHash = "old", slot = "autosave") } }
            exchange.copy(ARMS, mapOf(RETRO to listOf(FF7)), same = true)
            assertTrue(record(RETRO).putBackHere)
        }

    @Test
    fun aCopyOfACopyWaitsForTheFirstSource() =
        runTest {
            sent(DUCK)
            unsent += DUCK
            open += RETRO
            play(DUCK, "one")
            sharer.run()
            open.clear()
            open += DUCK
            sharer.run()
            assertEquals("one", file(RETRO, FF7).readText())
            assertEquals(CopyOf(DUCK, "hash of one", "in RomM", "hash of one"), record(RETRO).copyOf)
        }

    @Test
    fun aSaveWhoseFilesAreUnchangedIsNotCollected() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            collected = 0
            assertEquals(SaveSharer.Ran(), sharer.run())
            assertEquals(0, collected)
        }

    @Test
    fun aCopyThatStoppedGoesOnWithoutAQuestion() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(DUCK, "two")
            beforeWrite = { if (it == RETRO) throw AppEnds() }
            runCatching { sharer.run() }
            beforeWrite = {}
            // Until the next sync puts back the save that was cut off, no run touches it.
            file(RETRO, FF7).writeText("tw")
            sharer.run()
            assertEquals("tw", file(RETRO, FF7).readText())
            play(RETRO, "one").also { file(RETRO, FF7).setLastModified(1_010_000) }
            records.update { it.copy(pendingPutBacks = emptyMap()) }
            sharer.run()
            assertEquals(listOf("two", "two", "two"), saves())
            assertTrue(shared.read().questions.isEmpty())
        }

    @Test
    fun onlyAnEmulatorThatGetsASaveIsReadyForAWrite() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            assertEquals(setOf(RETRO, ARMS), asksToWrite)
            asksToWrite.clear()
            sharer.run()
            assertEquals(emptySet(), asksToWrite)
        }

    @Test
    fun anOpenEmulatorGetsItLater() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(DUCK, "two")
            open += ARMS
            assertEquals(setOf(RETRO), sharer.run(DUCK).changed)
            open.clear()
            assertEquals(setOf(ARMS), sharer.run(ARMS).changed)
            assertEquals(listOf("two", "two", "two"), saves())
        }

    @Test
    fun anEmulatorThatWasPlayedMeanwhileIsAskedAbout() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            open += ARMS
            play(DUCK, "two")
            sharer.run(DUCK)
            play(ARMS, "mine")
            open.clear()
            assertEquals(SaveSharer.Ran(asks = setOf(FF7)), sharer.run(ARMS))
            assertEquals(listOf("two", "mine", "two"), saves())
            // Asked once.
            assertEquals(SaveSharer.Ran(), sharer.run())
            val choice =
                shared
                    .read()
                    .questions
                    .getValue(FF7)
                    .choices
                    .getValue(ARMS)
            assertEquals(ShareChoice("hash of mine", clock), choice)
            sharer.answer(FF7, ARMS, choice.hash, setOf("hash of one", choice.hash))
            assertEquals(setOf(DUCK, RETRO), sharer.run().changed)
            assertEquals(listOf("mine", "mine", "mine"), saves())
            assertEquals(ShareRecords(shared.read().games), shared.read())
        }

    private suspend fun choices() =
        shared
            .read()
            .questions
            .getValue(FF7)
            .choices

    @Test
    fun aCopyIsAskedAboutAsTheSaveItWasMadeFrom() =
        runTest {
            play(RETRO, "one")
            open += ARMS
            assertEquals(setOf(DUCK), sharer.run().changed)
            play(ARMS, "mine")
            open.clear()
            sharer.run()
            val mine = ShareChoice("hash of mine", 1_020_000)
            assertEquals(mapOf(RETRO to ShareChoice("hash of one", 1_010_000), ARMS to mine), choices())
        }

    @Test
    fun aCopyWithAHashOfItsOwnIsAskedAboutAsTheSaveItWasMadeFrom() =
        runTest {
            rewriting += root(DUCK).path
            play(RETRO, "one")
            open += ARMS
            sharer.run()
            play(ARMS, "mine")
            open.clear()
            sharer.run()
            assertEquals(setOf(RETRO, ARMS), choices().keys)
            assertEquals(1_010_000, choices().getValue(RETRO).changedAtMs)
        }

    @Test
    fun aCopyKeepsTheTimeOfASaveInAnOpenEmulator() =
        runTest {
            play(RETRO, "one")
            open += ARMS
            sharer.run()
            play(ARMS, "mine")
            open.clear()
            open += RETRO
            sharer.run()
            val mine = ShareChoice("hash of mine", 1_020_000)
            assertEquals(mapOf(DUCK to ShareChoice("hash of one", 1_010_000), ARMS to mine), choices())
        }

    @Test
    fun anAnswerForASaveThatChangedSinceIsAskedAgain() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "two")
            sharer.run()
            sharer.answer(FF7, ARMS, "hash of two", setOf("hash of one"))
            play(ARMS, "three")
            sharer.run()
            assertEquals(listOf("one", "three", null), saves())
            assertEquals(
                "hash of three",
                shared
                    .read()
                    .questions
                    .getValue(FF7)
                    .choices
                    .getValue(ARMS)
                    .hash,
            )
            assertTrue(shared.read().answers.isEmpty())
        }

    @Test
    fun onlyTheGamesThePlayerWantsAreKeptTheSame() =
        runTest {
            games = listOf(FF7, CRASH)
            settings = settings.copy(sameSaves = SameSaves().with(CRASH, true))
            play(DUCK, "one")
            play(DUCK, "crash", CRASH)
            sharer.run()
            assertEquals(listOf("one", null, null), saves())
            assertEquals(listOf("crash", "crash", "crash"), saves(CRASH))
            settings = settings.copy(sameSaves = SameSaves(all = true).with(CRASH, false))
            play(DUCK, "more", CRASH)
            sharer.run()
            assertEquals(listOf("one", "one", "one"), saves())
            assertEquals(listOf("more", "crash", "crash"), saves(CRASH))
            assertEquals(setOf(FF7), shared.read().games.keys)
        }

    @Test
    fun withNothingToKeepTheSameNoEmulatorIsRead() =
        runTest {
            settings = settings.copy(sameSaves = SameSaves())
            play(DUCK, "one")
            assertEquals(SaveSharer.Ran(), sharer.run())
            settings = settings.copy(sameSaves = SameSaves(all = true), watched = setOf(DUCK))
            assertEquals(SaveSharer.Ran(), sharer.run())
            assertTrue(sessions.isEmpty())
        }

    @Test
    fun aSaveThatCannotBeReadStays() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "locked")
            assertEquals(setOf(RETRO), sharer.run().changed)
            assertEquals(listOf("one", "locked", "one"), saves())
        }

    @Test
    fun aCopyThatCannotBeReadBackIsTriedAgain() =
        runTest {
            play(DUCK, "one")
            beforeWrite = { gone += it }
            sharer.run()
            assertNull(
                shared
                    .read()
                    .games
                    .getValue(FF7)
                    .members[ARMS],
            )
            beforeWrite = {}
            gone.clear()
            assertEquals(SaveSharer.Ran(), sharer.run())
            assertEquals(
                3,
                shared
                    .read()
                    .games
                    .getValue(FF7)
                    .members.size,
            )
        }

    @Test
    fun aCopyWithAHashOfItsOwnIsStillTheSameSave() =
        runTest {
            rewriting += root(ARMS).path
            play(DUCK, "one")
            assertEquals(setOf(ARMS, RETRO), sharer.run().changed)
            assertEquals(SaveSharer.Ran(), sharer.run())
            play(DUCK, "two")
            assertEquals(setOf(ARMS, RETRO), sharer.run().changed)
            play(ARMS, "three")
            assertEquals(setOf(DUCK, RETRO), sharer.run().changed)
            assertEquals(listOf("three", "three", "three"), saves())
            assertTrue(shared.read().questions.isEmpty())
        }

    @Test
    fun aCopyOfASaveInRommIsNotSentAgain() =
        runTest {
            play(DUCK, "one")
            sent(DUCK)
            sharer.run()
            val copy = record(ARMS)
            assertEquals(
                listOf("in RomM", "autosave", "duckstation"),
                listOf(copy.contentHash, copy.slot, copy.syncedLayout),
            )
            assertFalse(copy.putBackHere)
            unsent += DUCK
            play(DUCK, "two")
            sharer.run()
            assertEquals(CopyOf(DUCK, "hash of two", "in RomM", "hash of two"), record(ARMS).copyOf)
        }

    @Test
    fun anEmulatorThatIsNotKnownTakesNoPart() =
        runTest {
            settings = settings.copy(watched = settings.watched + "org.unknown")
            assertEquals(layouts.keys, sharer.emulators().toSet())
            assertEquals(emptyList(), sharer.emulators("org.unknown"))
            assertEquals(emptyList(), sharer.emulators("org.not.watched"))
            assertEquals(layouts.keys, sharer.emulators(DUCK).toSet())
        }

    private fun inRomm(
        pkg: String,
        hash: String,
        at: String,
    ) = records.update { all ->
        all.withGame(FF7, 1, pkg) { it.copy(contentHash = hash, slot = "autosave", syncedSaveAt = at) }
    }

    @Test
    fun anOlderSaveThatIsChosenGoesToRommAsTheNewest() =
        runTest {
            settings = settings.copy(mode = SyncMode.TWO_WAY)
            play(DUCK, "old")
            play(ARMS, "new")
            inRomm(DUCK, "hash of old", "2026-12-20T10:00:00")
            inRomm(ARMS, "hash of new", "2026-12-21T10:00:00")
            sharer.run()
            sharer.answer(FF7, DUCK, "hash of old", setOf("hash of old", "hash of new"))
            assertEquals(layouts.keys, sharer.run().changed)
            assertEquals(listOf("old", "old", "old"), saves())
            // RomM's newest counts as weighed by both, so neither sync takes it back or asks.
            listOf(DUCK, ARMS).forEach { assertEquals("hash of new", record(it).contentHash) }
            // The one it's from sends it for both.
            assertEquals(listOf(true, false), listOf(DUCK, ARMS).map { record(it).putBackHere })
            assertEquals(CopyOf(DUCK, "hash of old", "hash of new", "hash of old"), record(ARMS).copyOf)
        }

    @Test
    fun theNewestSaveThatIsChosenIsNotSentAgain() =
        runTest {
            play(DUCK, "old")
            play(ARMS, "new")
            inRomm(DUCK, "hash of old", "2026-12-20T10:00:00")
            inRomm(ARMS, "hash of new", "2026-12-21T10:00:00")
            sharer.run()
            sharer.answer(FF7, ARMS, "hash of new", setOf("hash of old", "hash of new"))
            sharer.run()
            assertEquals(listOf("new", "new", "new"), saves())
            assertFalse(record(ARMS).putBackHere || record(DUCK).putBackHere)
        }

    @Test
    fun anAnswerDoesNotCoverASaveMadeAfterIt() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "two")
            sharer.run()
            open += ARMS
            open += RETRO
            sharer.answer(FF7, DUCK, "hash of one", setOf("hash of one", "hash of two"))
            sharer.run()
            open.clear()
            play(ARMS, "hours later")
            assertEquals("hours later", file(ARMS, FF7).readText())
            sharer.run()
            assertEquals("hours later", file(ARMS, FF7).readText())
            assertEquals(setOf(FF7), shared.read().questions.keys)
        }

    @Test
    fun aSaveOfAnotherProfileOrAfterAnEmptyFolderIsAskedAbout() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            profiles[DUCK] = "second"
            play(DUCK, "of the second profile")
            sharer.run()
            assertEquals(listOf("of the second profile", "one", "one"), saves())
            assertEquals(setOf(FF7), shared.read().questions.keys)
            profiles.clear()
            play(DUCK, "one")
            sharer.run()
            assertTrue(shared.read().questions.isEmpty())
            records.update { all -> all.withGame(FF7, 1, DUCK) { it.copy(saveMissing = true) } }
            play(DUCK, "a new game")
            sharer.run()
            assertEquals(listOf("a new game", "one", "one"), saves())
        }

    @Test
    fun anUnrelatedSaveIsNotPutOverOneThatIsBehind() =
        runTest {
            settings = settings.copy(watched = setOf(DUCK, ARMS))
            play(DUCK, "one")
            sharer.run()
            open += ARMS
            play(DUCK, "two")
            sharer.run()
            open.clear()
            profiles[DUCK] = "second"
            play(DUCK, "other")
            sharer.run()
            assertEquals("one", file(ARMS, FF7).readText())
            assertEquals(
                setOf(DUCK, ARMS),
                shared
                    .read()
                    .questions
                    .getValue(FF7)
                    .choices.keys,
            )
        }

    @Test
    fun aChosenSaveThatNeverSyncedGoesToRommToo() =
        runTest {
            play(DUCK, "never synced")
            play(ARMS, "synced")
            records.update { all ->
                all.withGame(FF7, 1, ARMS) { it.copy(contentHash = "hash of synced", slot = "a device's slot") }
            }
            sharer.run()
            sharer.answer(FF7, DUCK, "hash of never synced", setOf("hash of synced", "hash of never synced"))
            assertTrue(DUCK in sharer.run().changed)
            assertEquals("hash of synced" to true, record(DUCK).contentHash to record(DUCK).putBackHere)
            assertEquals(1, record(DUCK).romId)
            assertEquals(List(3) { "never synced" }, saves())
        }

    @Test
    fun inTwoWaySyncOnlyTheSharedSavesInRommCount() =
        runTest {
            settings = settings.copy(mode = SyncMode.TWO_WAY)
            play(DUCK, "one")
            play(ARMS, "two")
            records.update { all ->
                all.withGame(FF7, 1, ARMS) { it.copy(contentHash = "hash of two", slot = "a backup's slot") }
            }
            sharer.run()
            sharer.answer(FF7, DUCK, "hash of one", setOf("hash of one", "hash of two"))
            assertFalse(DUCK in sharer.run().changed)
            assertEquals(List(3) { "one" }, saves())
        }

    @Test
    fun anAnswerForAnEmulatorWhoseSaveIsGoneIsNotUsed() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "two")
            sharer.run()
            sharer.answer(FF7, DUCK, "hash of one", setOf("hash of one", "hash of two"))
            file(DUCK, FF7).delete()
            sharer.run()
            assertEquals("two", file(ARMS, FF7).readText())
        }

    @Test
    fun anOpenEmulatorDoesNotBringTheOtherSaveBack() =
        runTest {
            for (mode in SyncMode.entries) {
                settings = settings.copy(mode = mode)
                listOf(DUCK, RETRO).forEach { play(it, "old") }
                play(ARMS, "new")
                listOf(DUCK, RETRO).forEach { inRomm(it, "hash of old", "2026-12-20T10:00:00") }
                inRomm(ARMS, "hash of new", "2026-12-21T10:00:00")
                shared.update { ShareRecords() }
                sharer.run()
                open += RETRO
                sharer.answer(FF7, DUCK, "hash of old", setOf("hash of old", "hash of new"))
                sharer.run()
                // Its next sync sees nothing new in RomM until the chosen save is there.
                assertEquals("hash of new" to false, record(RETRO).contentHash to record(RETRO).putBackHere)
                assertTrue(record(DUCK).putBackHere)
                open.clear()
                records.update { SyncRecords() }
            }
        }

    @Test
    fun aGameWithACoreOfAnotherFormatKeepsItsOwnRecord() =
        runTest {
            play(DUCK, "old")
            play(ARMS, "new")
            inRomm(DUCK, "hash of old", "2026-12-20T10:00:00")
            inRomm(ARMS, "hash of new", "2026-12-21T10:00:00")
            open += RETRO
            records.update { all ->
                all.withGame(FF7, 1, RETRO) { it.copy(contentHash = "own", slot = "autosave", layout = "own core") }
            }
            sharer.run()
            sharer.answer(FF7, DUCK, "hash of old", setOf("hash of old", "hash of new"))
            sharer.run()
            assertEquals("own", record(RETRO).contentHash)
        }

    private fun failures() = shared.read().failures[FF7].orEmpty()

    @Test
    fun aCopyThatFailsIsToldUntilOneWorks() =
        runTest {
            play(DUCK, "one")
            refusing += ARMS
            sharer.run()
            assertEquals(setOf(ARMS), failures().keys)
            assertContains(failures().getValue(ARMS), "full")
            // While it is open, nothing new is known.
            open += ARMS
            sharer.run()
            assertEquals(setOf(ARMS), failures().keys)
            open.clear()
            refusing.clear()
            sharer.run()
            assertEquals(emptyMap(), failures())
            assertEquals("one", file(ARMS, FF7).readText())
        }

    @Test
    fun anEmulatorWhoseSavesCannotBeReadIsToldForItsGames() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(ARMS, "locked")
            sharer.run()
            assertEquals(mapOf(ARMS to "IO: locked"), failures())
            play(ARMS, "one")
            problems[ARMS] = "the card is damaged"
            failing[RETRO] = "no folder"
            sharer.run()
            assertEquals(mapOf(ARMS to "the card is damaged", RETRO to "no folder"), failures())
            problems.clear()
            failing.clear()
            // The Status screen tells of a helper that stopped.
            gone += ARMS
            sharer.run()
            assertEquals(mapOf(ARMS to "the card is damaged"), failures())
            gone.clear()
            sharer.run()
            assertEquals(emptyMap(), failures())
        }

    @Test
    fun aGameKeptApartHasNoFailures() =
        runTest {
            play(DUCK, "one")
            refusing += ARMS
            sharer.run()
            settings = settings.copy(sameSaves = SameSaves(all = true).with(FF7, false))
            sharer.run()
            assertEquals(emptyMap(), failures())
        }

    @Test
    fun aSaveMadeAfterTheLookIsNotReplaced() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            play(DUCK, "two")
            var looks = 0
            afterLook = { if (it == ARMS && looks++ == 0) play(ARMS, "played meanwhile") }
            assertEquals(setOf(RETRO), sharer.run().changed)
            afterLook = {}
            assertEquals(listOf("two", "played meanwhile", "two"), saves())
            assertEquals(emptyMap(), failures())
            sharer.run()
            assertEquals(setOf(FF7), shared.read().questions.keys)
        }

    @Test
    fun twoGamesReachOneCardInOneRun() =
        runTest {
            games = listOf(FF7, CRASH)
            onCard += ARMS
            play(DUCK, "one")
            play(DUCK, "crash", CRASH)
            sharer.run()
            assertEquals(mapOf("FF7" to "one", "Crash" to "crash"), cardOf(ARMS))
            assertEquals(emptyMap(), shared.read().failures)
            play(DUCK, "two")
            play(DUCK, "crash 2", CRASH)
            sharer.run()
            assertEquals(mapOf("FF7" to "two", "Crash" to "crash 2"), cardOf(ARMS))
        }

    @Test
    fun anEmulatorThatIsTurnedOffHoldsNothingUp() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            open += ARMS
            play(DUCK, "two")
            sharer.run()
            open.clear()
            settings = settings.copy(watched = setOf(DUCK, ARMS))
            file(DUCK, FF7).delete()
            play(ARMS, "mine")
            sharer.run()
            assertEquals("mine", file(DUCK, FF7).readText())
        }

    @Test
    fun aSaveThatCameFromRommIsTheSharedOne() =
        runTest {
            play(DUCK, "one")
            sharer.run()
            open += ARMS
            play(DUCK, "two")
            sent(DUCK)
            sharer.run()
            open.clear()
            // The popup at the start put RomM's save there. Its format gives it a hash of its own.
            rewriting += root(ARMS).path
            play(ARMS, "two")
            sent(ARMS)
            listOf(DUCK, ARMS).forEach { pkg ->
                records.update { all ->
                    all.withGame(FF7, 1, pkg) { it.copy(snapshot = glance(pkg).plan.entries.getValue(FF7)) }
                }
            }
            sharer.run()
            assertEquals(emptyMap(), shared.read().questions)
            assertEquals(setOf(DUCK, ARMS, RETRO), shared.read().sharing(FF7))
            play(ARMS, "three")
            sharer.run()
            assertEquals(listOf("three", "three", "three"), saves())
        }

    @Test
    fun aGameThatWaitsForItsPutBackIsLeftAlone() =
        runTest {
            play(DUCK, "one")
            play(ARMS, "half a restore")
            records.update { it.copy(pendingPutBacks = mapOf(GameKey(ARMS, FF7) to "/safety/1")) }
            sharer.run()
            assertEquals(listOf("one", "half a restore", "one"), saves())
            assertEquals(emptyMap(), shared.read().questions)
        }
}
