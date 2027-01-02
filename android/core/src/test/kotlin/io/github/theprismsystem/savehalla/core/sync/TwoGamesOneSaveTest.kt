package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.withSigilState
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import java.time.Instant
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Two discs with one ID, each a game of its own in RomM, and one GCI for both. Sigil's stand-in keeps the hash that it
 * last synced for the ID, and a save's hash is its text.
 */
class TwoGamesOneSaveTest : EmulatorSyncFixture() {
    private val save get() = File(root, gci)
    private val first = File(games, "Two Discs (USA) (Disc 1).iso")
    private val second = File(games, "Two Discs (USA) (Disc 2).iso")
    private var minute = 0

    private val romm =
        object : SaveSource by saveSource {
            override suspend fun downloadSave(
                id: Int,
                deviceId: String,
                into: File,
            ) = into.writeText(remoteSaves.single { it.id == id }.contentHash.orEmpty())
        }

    private val sigil =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                val here = save.takeIf { it.exists() }?.readText()
                val last = request.collect.state?.decodeToString()
                val theirs = unit.readText()
                val isOver = here == null || here == theirs || request.overwriteLocal
                if (!isOver && here != last) return RestoreResult.Conflict
                if (here != theirs) {
                    request.note(save.path)
                    save.apply { parentFile.mkdirs() }.writeText(theirs)
                }
                return RestoreResult.Restored(theirs.encodeToByteArray())
            }
        }

    @BeforeTest
    fun setUpDiscs() {
        disc.delete()
        roms =
            listOf(first, second)
                .mapIndexed { i, file ->
                    file.writeText("disc number $i")
                    identities[file.name] = gshe
                    val sizes = setOf(file.length())
                    CatalogRom(
                        i + 1,
                        "Two Discs",
                        file.name,
                        "ngc",
                        gshe.titleId,
                        listOf("USA"),
                        null,
                        emptySet(),
                        sizes,
                    )
                }.toMutableList()
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        whileCollecting = {
            val hash = save.readText()
            val isLast = requests.last().state?.decodeToString() == hash
            val change = if (isLast) SaveChange.UNCHANGED else SaveChange.CHANGED
            answer = CollectResult.Collected("save.gci", hash, change, hash.encodeToByteArray())
        }
        storedAt = { add(it.romId, it.contentHash).updatedAt }
    }

    /** RomM gets a save of the disc [romId]. */
    private fun add(
        romId: Int,
        text: String,
    ): RommSave {
        minute++
        val at = "2026-12-01T10:%02d:00".format(minute)
        val made = RommSave(100 + minute, "s.gci", "autosave", at, text, romId, "dolphin_standalone", "dev-2")
        return made.also { remoteSaves += it }
    }

    private fun run(): SyncResult {
        val puller =
            PullRunner(
                romm,
                sigil,
                records,
                settings::read,
                PullEnvironment(
                    safetyIn(File(dir, "safety")) { now },
                    { now },
                    File(dir, "tmp"),
                    collector = collector,
                ),
            )
        // Not hashed, as discs of their size aren't.
        return sync(hashLimit = 1, twoWay = TwoWay(romm, puller) { false }).also { now += 60_000 }
    }

    private fun play(text: String) {
        save.apply { parentFile.mkdirs() }.writeText(text)
        minute++
        save.setLastModified(1_800_000_000_000 + minute * 60_000L)
    }

    private fun inRomm(romId: Int) = remoteSaves.last { it.romId == romId }.contentHash

    private fun asked() =
        records
            .read()
            .conflicts.keys
            .map { File(it.game.path) }

    private fun answer(
        disc: File,
        choice: Choice,
    ) = records.update {
        val key = ConflictKey(GameKey(pkg, disc.path))
        checkNotNull(Conflicts.answer(it, it.conflicts.getValue(key), choice))
    }

    /** What an earlier version left: RomM has each save of the first disc, and only the first two of the second. */
    private fun secondIsBehind() {
        add(1, "hour 1")
        add(2, "hour 1")
        add(1, "hour 2 .")
        add(2, "hour 2 .")
        add(1, "hour 40 .....")
    }

    /** The records that go with it, when the save here is the one of the disc [here]. */
    private fun recordsOf(here: Int) {
        val pulledAt = Instant.parse("2026-12-02T10:00:00Z").toEpochMilli()
        val newest = listOf(1, 2).associateWith { rom -> remoteSaves.last { it.romId == rom } }
        play(newest.getValue(here).contentHash.orEmpty())
        run()
        val seen =
            records
                .read()
                .games.values
                .first { it.romId == here }
                .snapshot
        records.update { all ->
            val games =
                listOf(first, second).withIndex().associate { (i, disc) ->
                    val theirs = newest.getValue(i + 1)
                    GameKey(pkg, disc.path) to
                        GameRecord(
                            i + 1,
                            seen,
                            theirs.contentHash,
                            uploadedAtMs = RommTime.epochMs(theirs.updatedAt),
                            // The older save is only in place here because it came down last.
                            pulledAtMs = pulledAt.takeIf { here == 2 && i + 1 == here },
                            pkg = pkg,
                            slot = "autosave",
                            syncedSaveAt = theirs.updatedAt,
                            syncedLayout = "dolphin_standalone",
                        )
                }
            all
                .copy(games = games, conflicts = emptyMap())
                .withSigilState(pkg, gshe, "dolphin_standalone", save.readBytes())
        }
        remoteSaves =
            remoteSaves.filter {
                Instant.parse(
                    "${it.updatedAt}Z",
                ) <= Instant.parse("${newest.getValue(1).updatedAt}Z")
            }
        saves.clear()
    }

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
