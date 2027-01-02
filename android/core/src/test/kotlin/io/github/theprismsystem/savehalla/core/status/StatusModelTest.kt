package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.askingFor
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlin.test.Test
import kotlin.test.assertEquals

class StatusModelTest {
    private val calm =
        StatusInput(
            helperRunning = true,
            signedOut = false,
            uploading = emptyList(),
            waiting = 0,
            needsAnswer = 0,
            anythingUploaded = true,
            failing = 0,
            filesAccess = true,
        )

    @Test
    fun aGameOfAnEmulatorThatIsOffAsksNothing() {
        val pending = PendingAnswers(mapOf("a.emu" to listOf("/g/1"), "b.emu" to listOf("/g/2")))
        assertEquals(mapOf("a.emu" to listOf("/g/1")), pending.askingFor(setOf("a.emu")).byEmulator)
        assertEquals(1, StatusModel.needsAnswer(pending, SyncRecords(), Settings(watched = setOf("a.emu"))))
        assertEquals(0, StatusModel.needsAnswer(pending, SyncRecords(), Settings()))
    }

    @Test
    fun pendingAnswersCountEachGameOnce() {
        assertEquals(0, PendingAnswers().count)
        assertEquals(2, PendingAnswers(mapOf("a.emu" to listOf("/g/1", "/g/2"), "b.emu" to listOf("/g/2"))).count)
    }

    @Test
    fun answeringRemovesTheGameEverywhere() {
        val pending = PendingAnswers(mapOf("a.pkg" to listOf("/x", "/y"), "b.pkg" to listOf("/x")))
        assertEquals(PendingAnswers(mapOf("a.pkg" to listOf("/y"), "b.pkg" to emptyList())), pending.without("/x"))
        assertEquals("a.pkg", pending.emulatorOf("/y"))
        assertEquals(null, pending.emulatorOf("/z"))
    }

    @Test
    fun allInRomm() = assertEquals(Summary.AllInRomm, StatusModel.summary(calm))

    @Test
    fun unansweredProfileNeedsAnAnswer() {
        val records =
            SyncRecords(profileChoices = mapOf("dev.eden" to listOf("user1", "user2"), "org.other" to listOf("a", "b")))
        val settings = Settings(watched = setOf("dev.eden", "org.other"), profiles = mapOf("org.other" to "a"))
        assertEquals(1, StatusModel.needsAnswer(PendingAnswers(), records, settings))
        assertEquals(0, StatusModel.needsAnswer(PendingAnswers(), records, settings.copy(watched = setOf("org.other"))))
    }

    @Test
    fun missingAllFilesAccessBlocks() {
        val locked = calm.copy(filesAccess = false, needsAnswer = 1, failing = 2, uploading = listOf("Eden"))
        assertEquals(Summary.NoFilesAccess, StatusModel.summary(locked))
        assertEquals(Summary.HelperStopped, StatusModel.summary(locked.copy(helperRunning = false)))
    }

    @Test
    fun failingGamesChangeTheHeadline() {
        val failing = calm.copy(failing = 1)
        assertEquals(Summary.Failing(1), StatusModel.summary(failing))
        assertEquals(Summary.Failing(1), StatusModel.summary(failing.copy(anythingUploaded = false, waiting = 2)))
        assertEquals(Summary.SignedOut, StatusModel.summary(failing.copy(signedOut = true)))
        assertEquals(Summary.HelperStopped, StatusModel.summary(failing.copy(helperRunning = false)))
    }

    @Test
    fun failingCountsGamesAndEmulators() {
        val records =
            SyncRecords(
                mapOf(
                    GameKey("org.emu", "/g/a") to
                        GameRecord(1, pkg = "org.emu", errors = GameErrors(save = "RomM answered 400")),
                    GameKey("org.emu", "/g/b") to GameRecord(2, pkg = "org.emu"),
                ),
                emulatorErrors = mapOf("org.emu" to EmulatorError("disk full", 1)),
            )
        assertEquals(2, StatusModel.failing(records, setOf("org.emu")))
    }

    /** Its saves synced, so no sync failed, but the player should look at the emulator. */
    @Test
    fun aNoteOfASyncThatRanIsNoFailure() {
        val noted = SyncRecords(emulatorErrors = mapOf("org.emu" to EmulatorError("Choose the folder", 1, ran = true)))
        val watched = setOf("org.emu")
        assertEquals(0, StatusModel.failing(noted, watched))
        assertEquals(1, StatusModel.noted(noted, watched))
        assertEquals(0, StatusModel.noted(noted, emptySet()))
        assertEquals(mapOf("org.emu" to "Choose the folder"), StatusModel.emulatorFailures(noted, watched))
        assertEquals(Summary.Noted(1), StatusModel.summary(calm.copy(noted = 1)))
        assertEquals(Summary.Failing(2), StatusModel.summary(calm.copy(noted = 1, failing = 2)))
        val uploading = calm.copy(noted = 1, uploading = listOf("Eden"))
        assertEquals(Summary.Uploading(listOf("Eden")), StatusModel.summary(uploading))
        val failed = SyncRecords(emulatorErrors = mapOf("org.emu" to EmulatorError("disk full", 1)))
        assertEquals(0, StatusModel.noted(failed, watched))
    }

    @Test
    fun onlyWatchedEmulatorsCountAsFailing() {
        val records =
            SyncRecords(
                mapOf(
                    GameKey("org.gone", "/g/a") to
                        GameRecord(1, pkg = "org.gone", errors = GameErrors(save = "RomM answered 400")),
                ),
                emulatorErrors =
                    mapOf(
                        "org.emu" to EmulatorError("disk full", 1),
                        "org.gone" to EmulatorError("old", 1),
                    ),
            )
        assertEquals(1, StatusModel.failing(records, setOf("org.emu")))
        assertEquals(mapOf("org.emu" to "disk full"), StatusModel.emulatorFailures(records, setOf("org.emu")))
    }

    @Test
    fun theFirstScanIsSaidToRun() {
        val scanning = calm.copy(scanned = 12, uploading = listOf("Dolphin"), anythingUploaded = false)
        assertEquals(Summary.Scanning(12), StatusModel.summary(scanning))
        assertEquals(Summary.NeedsAnswer(1), StatusModel.summary(scanning.copy(needsAnswer = 1)))
    }

    @Test
    fun uploading() =
        assertEquals(
            Summary.Uploading(listOf("Dolphin")),
            StatusModel.summary(calm.copy(uploading = listOf("Dolphin"))),
        )

    @Test
    fun needsAnswer() = assertEquals(Summary.NeedsAnswer(2), StatusModel.summary(calm.copy(needsAnswer = 2)))

    @Test
    fun waiting() = assertEquals(Summary.Waiting(3), StatusModel.summary(calm.copy(waiting = 3)))

    @Test
    fun helperStopped() = assertEquals(Summary.HelperStopped, StatusModel.summary(calm.copy(helperRunning = false)))

    @Test
    fun signedOut() = assertEquals(Summary.SignedOut, StatusModel.summary(calm.copy(signedOut = true)))

    @Test
    fun emptyBeforeFirstUpload() = assertEquals(Summary.Empty, StatusModel.summary(calm.copy(anythingUploaded = false)))

    @Test
    fun signedOutBeatsEverything() {
        val busy =
            StatusInput(
                helperRunning = false,
                signedOut = true,
                uploading = listOf("Eden"),
                waiting = 1,
                needsAnswer = 1,
                anythingUploaded = false,
                failing = 1,
                filesAccess = false,
            )
        assertEquals(Summary.SignedOut, StatusModel.summary(busy))
    }

    @Test
    fun helperStoppedBeatsNeedsAnswer() {
        assertEquals(Summary.HelperStopped, StatusModel.summary(calm.copy(helperRunning = false, needsAnswer = 4)))
    }

    @Test
    fun needsAnswerBeatsUploadingAndUploadingBeatsWaiting() {
        assertEquals(
            Summary.NeedsAnswer(1),
            StatusModel.summary(calm.copy(needsAnswer = 1, uploading = listOf("Eden"))),
        )
        assertEquals(
            Summary.Uploading(listOf("Eden")),
            StatusModel.summary(calm.copy(uploading = listOf("Eden"), waiting = 2)),
        )
        assertEquals(Summary.Waiting(2), StatusModel.summary(calm.copy(waiting = 2, anythingUploaded = false)))
    }

    @Test
    fun conflictsCountAsNeedingAnAnswer() {
        val pending = PendingAnswers(mapOf("org.dolphinemu.dolphinemu" to listOf("/g/a.iso")))
        val conflict = Conflict("/g/b.iso", 2, "org.dolphinemu.dolphinemu")
        val records = SyncRecords(conflicts = mapOf(conflict.key to conflict))
        val settings = Settings(watched = setOf("org.dolphinemu.dolphinemu"))
        assertEquals(2, StatusModel.needsAnswer(pending, records, settings))
        assertEquals(1, StatusModel.needsAnswer(pending, SyncRecords(), settings))
        // Nothing acts on an answer while the emulator is off.
        assertEquals(0, StatusModel.needsAnswer(pending, records, Settings()))
        assertEquals(records, records.askingFor(settings.watched))
        assertEquals(SyncRecords(), records.askingFor(emptySet()))
    }

    @Test
    fun aPickedProfileThatsGoneIsAskedAboutAgain() {
        val records = SyncRecords(profileChoices = mapOf("dev.eden" to listOf("user1", "user2")))
        val watched = Settings(watched = setOf("dev.eden"))
        assertEquals(1, StatusModel.needsAnswer(PendingAnswers(), records, watched))
        val picked = watched.copy(profiles = mapOf("dev.eden" to "user1"))
        assertEquals(0, StatusModel.needsAnswer(PendingAnswers(), records, picked))
        val gone = watched.copy(profiles = mapOf("dev.eden" to "user9"))
        assertEquals(1, StatusModel.needsAnswer(PendingAnswers(), records, gone))
    }

    @Test
    fun gamesThatCantBeBackedUpAreInTheHeadlineOnceTheRestIsDone() {
        val some = calm.copy(leftOut = 2)
        assertEquals(Summary.LeftOut(2), StatusModel.summary(some))
        assertEquals(Summary.LeftOut(2), StatusModel.summary(some.copy(anythingUploaded = false)))
        assertEquals(Summary.Waiting(1), StatusModel.summary(some.copy(waiting = 1)))
    }

    /** The game's file is in no folder that SaveHalla knows, so no row of a game counts it. */
    @Test
    fun aSaveWhoseGameFileIsMissingIsNotCalledBackedUp() {
        assertEquals(Summary.LeftOut(3), StatusModel.summary(calm.copy(leftOut = 2, withoutFile = 1)))
        assertEquals(Summary.LeftOut(1), StatusModel.summary(calm.copy(withoutFile = 1, anythingUploaded = false)))
        val records = SyncRecords(withoutFile = mapOf("org.a" to listOf("Daxter", "Ys"), "org.b" to listOf("Ys")))
        assertEquals(2, StatusModel.withoutFile(records, setOf("org.a", "org.b")))
        assertEquals(1, StatusModel.withoutFile(records, setOf("org.b")))
        assertEquals(0, StatusModel.withoutFile(records, emptySet()))
    }

    /** The count comes from the rows that the list shows, without those the player chose by turning an emulator off. */
    @Test
    fun eachGameThatIsNotBackedUpCountsOnce() {
        val row = { path: String, kind: RowKind, reason: NotBackedUp? ->
            StatusRow(path, "a.emu", path, "A", kind, reason = reason)
        }
        val rows =
            listOf(
                row("/g/1", RowKind.LEFT_OUT, NotBackedUp.NO_ID),
                row("/g/1", RowKind.LEFT_OUT, NotBackedUp.SHARED_NAME),
                row("/g/2", RowKind.NOT_IN_ROMM, NotBackedUp.NOT_IN_ROMM),
                row("/g/3", RowKind.LEFT_OUT, NotBackedUp.EMULATOR_OFF),
                row("/g/4", RowKind.UPLOADED, null),
            )
        assertEquals(2, StatusModel.leftOut(rows))
        assertEquals(0, StatusModel.leftOut(rows.takeLast(2)))
    }

    /**
     * Each combination of what can be going on. What is more urgent hides the rest. This is only the order: the
     * counts have tests of their own.
     */
    @Test
    fun allInRommIsSaidOnlyWhenNothingElseIs() {
        val states =
            listOf<Pair<Summary, (StatusInput) -> StatusInput>>(
                Summary.SignedOut to { it.copy(signedOut = true) },
                Summary.HelperStopped to { it.copy(helperRunning = false) },
                Summary.NoFilesAccess to { it.copy(filesAccess = false) },
                Summary.NeedsAnswer(1) to { it.copy(needsAnswer = 1) },
                Summary.Failing(1) to { it.copy(failing = 1) },
                Summary.Scanning(5) to { it.copy(scanned = 5) },
                Summary.Uploading(listOf("A")) to { it.copy(uploading = listOf("A")) },
                Summary.Checking(listOf("B")) to { it.copy(checking = listOf("B")) },
                Summary.Waiting(1) to { it.copy(waiting = 1) },
                Summary.Noted(1) to { it.copy(noted = 1) },
                Summary.LeftOut(1) to { it.copy(leftOut = it.leftOut + 1) },
                Summary.LeftOut(1) to { it.copy(withoutFile = it.withoutFile + 1) },
            )
        for (bits in 0 until (1 shl states.size)) {
            val chosen = states.filterIndexed { index, _ -> bits shr index and 1 == 1 }
            val input = chosen.fold(calm) { input, (_, change) -> change(input) }
            val expected =
                when {
                    chosen.isEmpty() -> Summary.AllInRomm
                    chosen.all { it.first is Summary.LeftOut } -> Summary.LeftOut(chosen.size)
                    else -> chosen.first().first
                }
            assertEquals(expected, StatusModel.summary(input), input.toString())
        }
    }

    @Test
    fun onlyAGameNotAskedAboutBeforeIsNew() {
        val asked = PendingAnswers(mapOf("org.a" to listOf("/a.iso")))
        assertEquals(null, asked.firstNew("org.a", listOf("/a.iso")))
        assertEquals("/b.iso", asked.firstNew("org.a", listOf("/a.iso", "/b.iso")))
        assertEquals("/a.iso", asked.firstNew("org.b", listOf("/a.iso")))
    }

    @Test
    fun aCheckIsNotCalledAnUpload() {
        val checking = calm.copy(checking = listOf("Eden", "Dolphin"), waiting = 1)
        assertEquals(Summary.Checking(listOf("Eden", "Dolphin")), StatusModel.summary(checking))
        assertEquals(
            Summary.Uploading(listOf("Kirby")),
            StatusModel.summary(checking.copy(uploading = listOf("Kirby"))),
        )
    }
}
