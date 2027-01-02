package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.romm.RommException
import java.io.File
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/** Two games in RomM that have one save file on the device. */
class TwoGamesOneSaveTest : TwoDiscsFixture() {
    @Test
    fun eachNewSaveGoesUpForBothGames() {
        add(1, "start")
        add(2, "start")
        run()
        listOf("hour 1", "hour 2 .", "hour 3 ..", "hour 40 .....").forEach {
            play(it)
            run()
            assertEquals(listOf(it, it), listOf(inRomm(1), inRomm(2)))
        }
        run()
        assertEquals(8, saves.size)
        assertEquals(emptyList(), asked())
    }

    @Test
    fun aNewDeviceGetsTheNewestSaveAndSendsItForTheOtherGame() {
        secondIsBehind()
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals(emptyList(), asked())
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals(listOf(2 to "hour 40 ....."), saves.map { it.romId to it.contentHash })
        run()
        assertEquals(1, saves.size)
        assertEquals(emptyList(), asked())
    }

    @Test
    fun soDoesAnEmulatorThatWasInstalledAgain() {
        secondIsBehind()
        recordsOf(here = 1)
        save.delete()
        run()
        assertEquals("hour 40 .....", save.readText())
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals("hour 40 .....", inRomm(2))
        assertEquals(emptyList(), asked())
    }

    @Test
    fun theNewestSaveGoesFirstWhicheverGameHasIt() {
        add(2, "hour 1")
        add(1, "hour 1")
        add(2, "hour 40 .....")
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals(emptyList(), asked())
    }

    @Test
    fun aSaveThatTheOtherGameNeverHadIsAskedAboutOnce() {
        add(2, "another game's start")
        add(1, "hour 40 .....")
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals(listOf(second), asked())
        val question =
            records
                .read()
                .conflicts.values
                .single()
        run()
        assertEquals(
            question.remoteId,
            records
                .read()
                .conflicts.values
                .single()
                .remoteId,
        )
        assertEquals(emptyList(), saves)
        answer(second, Choice.KEEP_DEVICE)
        run()
        assertEquals("hour 40 .....", inRomm(2))
        run()
        assertEquals(emptyList(), asked())
        assertEquals("hour 40 .....", inRomm(1))
    }

    @Test
    fun theOtherAnswerBringsThatSaveDown() {
        add(2, "another game's start")
        add(1, "hour 40 .....")
        run()
        answer(second, Choice.KEEP_ROMM)
        run()
        assertEquals("another game's start", save.readText())
        // It is older than the save of the first game, which nothing may replace without a question.
        run()
        assertEquals(listOf(first), asked())
        assertEquals("hour 40 .....", inRomm(1))
        answer(first, Choice.KEEP_DEVICE)
        run()
        run()
        assertEquals(listOf("another game's start", "another game's start"), listOf(inRomm(1), inRomm(2)))
        assertEquals(emptyList(), asked())
    }

    @Test
    fun aGameThatAnEarlierVersionLeftBehindCatchesUp() {
        secondIsBehind()
        recordsOf(here = 1)
        run()
        assertEquals(listOf(2 to "hour 40 ....."), saves.map { it.romId to it.contentHash })
        assertEquals(emptyList(), asked())
        run()
        assertEquals(1, saves.size)
    }

    @Test
    fun anOlderSaveThatAnEarlierVersionPutInPlaceIsAskedAbout() {
        secondIsBehind()
        recordsOf(here = 2)
        run()
        assertEquals(listOf(first), asked())
        assertEquals(emptyList(), saves)
        answer(first, Choice.KEEP_ROMM)
        run()
        assertEquals("hour 40 .....", save.readText())
        run()
        assertEquals("hour 40 .....", inRomm(2))
        assertEquals(emptyList(), asked())
    }

    @Test
    fun soIsOneThatTheFirstGameHasNotSeenYet() {
        secondIsBehind()
        recordsOf(here = 2)
        val key = GameKey(pkg, first.path)
        records.update { all ->
            val old = all.games.getValue(key)
            val other = old.snapshot.mapValues { it.value.copy(mtimeMs = 1) }
            all.copy(games = all.games + (key to old.copy(snapshot = other)))
        }
        run()
        assertEquals(listOf(first), asked())
        assertEquals(emptyList(), saves)
    }

    @Test
    fun aSaveFromAnotherDeviceForBothGamesComesDown() {
        secondIsBehind()
        recordsOf(here = 1)
        add(1, "hour 50 ......")
        add(2, "hour 50 ......")
        run()
        assertEquals("hour 50 ......", save.readText())
        run()
        assertEquals(emptyList(), asked())
        assertEquals(emptyList(), saves)
    }

    @Test
    fun anOldSaveThatComesBackForTheGameBehindDoesNotComeDown() {
        secondIsBehind()
        recordsOf(here = 1)
        remoteSaves = remoteSaves.filterNot { it.romId == 2 && it.contentHash == "hour 2 ." }
        records.update { all ->
            val key = GameKey(pkg, second.path)
            val old = all.games.getValue(key)
            all.copy(games = all.games + (key to old.copy(syncedSaveAt = null)))
        }
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals("hour 40 .....", inRomm(2))
        assertEquals(emptyList(), asked())
    }

    @Test
    fun aNewDeviceAsksNothingWhenBothGamesHaveTheSameSave() {
        add(1, "hour 40 .....")
        add(2, "hour 40 .....")
        run()
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals(emptyList(), asked())
        assertEquals(emptyList(), saves)
        assertEquals(SyncRecords().conflicts, records.read().conflicts)
    }

    /** The question for the first game waits, and nothing goes up for either. */
    private fun assertWaits() {
        assertEquals(listOf(first), asked())
        assertEquals("hour 40 .....", inRomm(1))
    }

    @Test
    fun aQuestionStaysWhenThePlayerPlaysOnAndOneAnswerDoesForBoth() {
        secondIsBehind()
        recordsOf(here = 2)
        run()
        assertWaits()
        play("hour 3, from hour 2")
        run()
        assertWaits()
        play("hour 4, from hour 2 too")
        run()
        assertWaits()
        assertEquals(emptyList(), saves)
        answer(first, Choice.KEEP_DEVICE)
        run()
        assertEquals(listOf("hour 4, from hour 2 too", "hour 4, from hour 2 too"), listOf(inRomm(1), inRomm(2)))
        run()
        assertEquals(emptyList(), asked())
        assertEquals(2, saves.size)
    }

    @Test
    fun soDoesTheAnswerThatTakesRommsSave() {
        secondIsBehind()
        recordsOf(here = 2)
        play("hour 3, from hour 2")
        run()
        assertWaits()
        answer(first, Choice.KEEP_ROMM)
        run()
        assertEquals("hour 40 .....", save.readText())
        assertEquals(emptyList(), saves)
        run()
        run()
        assertEquals(listOf("hour 40 .....", "hour 40 ....."), listOf(inRomm(1), inRomm(2)))
        assertEquals(emptyList(), asked())
    }

    @Test
    fun anOlderSaveThatRommsAnswerBroughtIsAskedAboutAfterMorePlay() {
        add(2, "another game's start")
        add(1, "hour 40 .....")
        run()
        answer(second, Choice.KEEP_ROMM)
        run()
        assertEquals("another game's start", save.readText())
        play("another game's start, and 1 hour")
        run()
        assertWaits()
    }

    @Test
    fun whatWasPlayedOnTheOlderSaveBeforeTheUpdateIsAskedAbout() {
        secondIsBehind()
        recordsOf(here = 2)
        val key = GameKey(pkg, first.path)
        records.update { all ->
            val old = all.games.getValue(key)
            val other = old.snapshot.mapValues { it.value.copy(mtimeMs = 1) }
            all.copy(games = all.games + (key to old.copy(snapshot = other)))
        }
        play("hour 3, from hour 2")
        run()
        assertWaits()
        assertEquals(emptyList(), saves)
    }

    @Test
    fun whatWasPlayedOnTheNewestSaveBeforeTheUpdateGoesUpForBoth() {
        secondIsBehind()
        recordsOf(here = 1)
        play("hour 41 ......")
        run()
        assertEquals(listOf("hour 41 ......", "hour 41 ......"), listOf(inRomm(1), inRomm(2)))
        assertEquals(emptyList(), asked())
    }

    @Test
    fun nothingGoesUpForThemWhileRommDoesNotListItsSaves() {
        secondIsBehind()
        recordsOf(here = 2)
        play("hour 3, from hour 2")
        listFailure = RommException.Http(400, null)
        run()
        assertEquals(emptyList(), saves)
    }

    @Test
    fun progressGoesUpWhileTheOtherGameHasAQuestion() {
        add(2, "another game's start")
        add(1, "hour 40 .....")
        run()
        play("hour 41 ......")
        run()
        assertEquals(listOf("hour 41 ......", "another game's start"), listOf(inRomm(1), inRomm(2)))
        assertEquals(listOf(second), asked())
    }

    /** The other device only has the second game, and is ahead with it. */
    private fun secondIsAheadElsewhere() {
        add(1, "v1")
        add(2, "v1")
        run()
        play("v2")
        run()
        add(2, "v3 elsewhere")
    }

    @Test
    fun twoDevicesSettleWhenOneHasOnlyTheSecondGame() {
        secondIsAheadElsewhere()
        repeat(4) { run() }
        assertEquals("v3 elsewhere", save.readText())
        assertEquals(listOf("v3 elsewhere", "v3 elsewhere"), listOf(inRomm(1), inRomm(2)))
        assertEquals(3, saves.size)
        assertEquals(emptyList(), asked())
    }

    @Test
    fun oneAnswerDoesForBothWhenTheOtherDeviceIsAhead() {
        for (choice in Choice.entries) {
            secondIsAheadElsewhere()
            val before = saves.size
            play("v3 here, $choice")
            run()
            assertEquals(listOf(second), asked())
            assertEquals(before, saves.size)
            answer(second, choice)
            repeat(3) { run() }
            val kept = if (choice == Choice.KEEP_ROMM) "v3 elsewhere" else "v3 here, $choice"
            assertEquals(listOf(kept, kept, kept), listOf(save.readText(), inRomm(1), inRomm(2)))
            assertEquals(emptyList(), asked())
        }
    }

    private fun change(
        disc: File,
        to: (GameRecord) -> GameRecord,
    ) = records.update { all ->
        val key = GameKey(pkg, disc.path)
        all.copy(games = all.games + (key to to(all.games.getValue(key))))
    }

    /** When nothing tells which of the two saves was the last one here, the player is asked. */
    @Test
    fun whatWasPlayedOnASaveThatCannotBeTracedIsAskedAbout() {
        val later = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()
        val state = mapOf("GSHE.s01" to StateRecord(1, "sha"))
        val cases =
            listOf<() -> Unit>(
                // The time can be that of the state.
                { change(first) { it.copy(uploadedAtMs = null, pulledAtMs = later, states = state) } },
                { change(first) { it.copy(uploadedAtMs = null, pulledAtMs = null) } },
                { change(second) { it.copy(uploadedAtMs = null, pulledAtMs = null) } },
                { change(second) { it.copy(putBackHere = true) } },
            )
        for (case in cases) {
            remoteSaves = emptyList()
            records.write(SyncRecords())
            secondIsBehind()
            recordsOf(here = 1)
            case()
            play("hour 41 or 3 $minute")
            run()
            assertWaits()
            assertEquals(emptyList(), saves)
        }
    }

    @Test
    fun aDownloadWithoutStatesTellsWhichSaveWasLast() {
        secondIsBehind()
        recordsOf(here = 1)
        val later = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()
        change(first) { it.copy(uploadedAtMs = null, pulledAtMs = later) }
        play("hour 41 ......")
        run()
        assertEquals(listOf("hour 41 ......", "hour 41 ......"), listOf(inRomm(1), inRomm(2)))
    }

    @Test
    fun aSaveThatIsNeitherOfTheTwoStaysAsItIs() {
        secondIsBehind()
        recordsOf(here = 1)
        whileCollecting = { answer = CollectResult.Collected("s", "neither", SaveChange.UNCHANGED, byteArrayOf(1)) }
        run()
        assertEquals(emptyList(), saves)
        assertEquals(emptyList(), asked())
    }
}
