package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.romm.RommSave
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What devices that share RomM do when one is behind, a label is lost, or RomM no longer has all saves. */
class LineageCasesTest {
    private val dir: File = Files.createTempDirectory("lineage").toFile()
    private val romm = RommSlots()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun device(
        id: String,
        vararg layouts: String,
        same: Boolean = false,
        discs: Int = 1,
    ) = SyncedDevice(id, dir, romm, layouts.toSet(), same, discs)

    private fun SyncedDevice.send(
        layout: String,
        vararg saves: String,
    ) = saves.forEach {
        play(layout, it)
        sync(layout)
    }

    private fun row(content: String): RommSave = romm.rows.last { romm.contentOf(it) == content }

    private fun madeFrom(content: String): String? =
        row(content).madeFrom?.let { from -> romm.contentOf(romm.rows.single { it.id == from }) }

    private fun SyncedDevice.shown(): List<String> =
        questions.map { question -> romm.contentOf(romm.rows.single { it.id == question.remoteId }) }

    /** The device has [save] in [layout] after two syncs, and [asked] tells what it shows. */
    private fun SyncedDevice.has(
        layout: String,
        save: String,
        vararg asked: String,
    ) {
        repeat(2) { sync(layout) }
        assertEquals(save to asked.toList(), saveIn(layout) to shown())
    }

    @Test
    fun eachSaveTellsWhatItWasMadeFrom() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1", "2")
        tablet.sync(DUCK)
        tablet.send(DUCK, "3")
        assertEquals(listOf(null, "1", "2"), listOf("1", "2", "3").map(::madeFrom))
        // The download counts for RomM too, so nothing goes up twice.
        assertEquals(listOf("phone $DUCK 1", "phone $DUCK 2", "tablet $DUCK 3"), romm.log)
    }

    private fun longIdle(other: () -> Unit = {}): SyncedDevice {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1")
        tablet.sync(DUCK)
        other()
        (2..13).forEach { phone.send(DUCK, "$it") }
        assertTrue(romm.rows.none { romm.contentOf(it) == "1" })
        return tablet
    }

    @Test
    fun aDeviceThatWasAwayForLongTakesTheNewest() = longIdle().has(DUCK, "13")

    @Test
    fun withTwoLayoutsItAsksOnce() {
        val tablet = longIdle { device("handheld", SWAN).send(SWAN, "swan") }
        // The other layout is from before the saves that are left.
        tablet.has(DUCK, "1", "13")
        tablet.answer(DUCK, Choice.KEEP_ROMM)
        tablet.has(DUCK, "13")
    }

    @Test
    fun anOldCopyThatIsPlayedDoesNotReplaceTheNewestElsewhere() {
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, same = true)
        phone.send(DUCK, "10")
        phone.send(SWAN, "10")
        phone.send(DUCK, "50")
        tablet.sync(DUCK)
        phone.send(SWAN, "11")
        assertEquals("10", madeFrom("11"))
        tablet.has(DUCK, "50", "11")
        phone.has(DUCK, "50")
    }

    @Test
    fun anAnswerDoesNotCountOnADeviceThatIsFurther() {
        val phone = device("phone", DUCK, same = true)
        val tablet = device("tablet", SWAN, same = true)
        val handheld = device("handheld", DUCK, same = true)
        phone.send(DUCK, "10")
        tablet.sync(SWAN)
        handheld.sync(DUCK)
        phone.send(DUCK, "15")
        handheld.sync(DUCK)
        // The tablet is asked about "15", and answers once RomM has "16" too.
        romm.withoutLabel = setOf("phone")
        phone.send(DUCK, "16")
        tablet.send(SWAN, "20")
        tablet.answer(SWAN, Choice.KEEP_DEVICE)
        tablet.sync(SWAN)
        assertEquals("16", madeFrom("20"))
        handheld.has(DUCK, "15", "20")
    }

    @Test
    fun theSameLayoutNeedsNoLabels() {
        romm.withoutLabel = setOf("phone", "tablet")
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1")
        tablet.sync(DUCK)
        tablet.send(DUCK, "2", "3")
        phone.has(DUCK, "3")
    }

    /** The tablet had the phone's "duck", and then goes on with its "swan". */
    private fun changesLine(vararg withoutLabel: String) {
        romm.withoutLabel = withoutLabel.toSet()
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, same = true)
        phone.send(DUCK, "duck")
        tablet.sync(DUCK)
        phone.send(SWAN, "swan 1")
        tablet.has(DUCK, "duck", "swan 1")
        tablet.answer(DUCK, Choice.KEEP_ROMM)
        tablet.has(DUCK, "swan 1")
        tablet.send(DUCK, "swan 2")
        phone.has(DUCK, "duck", "swan 2")
    }

    @Test
    fun aDeviceThatChangesToAnotherLineDoesNotReplaceTheFirst() = changesLine()

    @Test
    fun norWithItsLabelLost() = changesLine("tablet")

    @Test
    fun norWithoutAnyLabel() = changesLine("tablet", "phone")

    @Test
    fun aSaveThatABackupOfRommLacksIsAskedAbout() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1")
        tablet.sync(DUCK)
        val restore = romm.backup()
        phone.send(DUCK, "2", "3")
        restore()
        // RomM gives "1b" the ID that "2" had.
        tablet.send(DUCK, "1b")
        phone.has(DUCK, "3", "1b")
        tablet.send(DUCK, "1c", "1d")
        phone.has(DUCK, "3", "1d")
        phone.answer(DUCK, Choice.KEEP_DEVICE)
        phone.has(DUCK, "3")
        tablet.has(DUCK, "3")
    }

    @Test
    fun aSaveThatRommLostWithAllOthersIsAskedAbout() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        val restore = romm.backup()
        phone.send(DUCK, "1", "2")
        tablet.sync(DUCK)
        phone.send(DUCK, "3")
        restore()
        // The tablet hasn't seen "3", and sends what RomM lost.
        tablet.sync(DUCK)
        tablet.send(DUCK, "2b", "2c", "2d")
        phone.has(DUCK, "3", "2d")
    }

    /** The phone has "3" and the tablet "2" when saves are deleted in RomM. The tablet then goes on. */
    private fun afterDeleting(
        delete: () -> Unit,
        vararg later: String,
    ) {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1", "2")
        tablet.sync(DUCK)
        phone.send(DUCK, "3")
        delete()
        tablet.sync(DUCK)
        tablet.send(DUCK, *later)
        phone.has(DUCK, "3", later.lastOrNull() ?: "2")
        phone.answer(DUCK, Choice.KEEP_DEVICE)
        phone.has(DUCK, "3")
        tablet.has(DUCK, "3")
    }

    @Test
    fun whenAllSavesAreDeletedAnOldOneThatComesBackIsAskedAbout() = afterDeleting({ romm.delete { true } })

    @Test
    fun soIsWhatWasMadeFromIt() = afterDeleting({ romm.delete { true } }, "2b", "2c")

    @Test
    fun whenTheSaveHereIsDeletedByHandAnotherLineIsAskedAbout() = afterDeleting({ romm.drop("3") }, "2b", "2c")

    /** The tablet has the save of the phone's other emulator. RomM has only the phone's older one left. */
    @Test
    fun aDeletedSaveOfAnotherEmulatorDoesNotComeBackUnasked() {
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, same = true)
        phone.send(DUCK, "duck")
        phone.send(SWAN, "swan")
        tablet.has(DUCK, "swan")
        romm.drop("swan")
        tablet.has(DUCK, "swan", "duck")
        phone.has(DUCK, "duck")
    }

    @Test
    fun aQuestionStaysWhenRommDropsTheSaveHere() {
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, same = true)
        phone.send(DUCK, "duck 1")
        tablet.sync(DUCK)
        phone.send(SWAN, "swan 1")
        tablet.has(DUCK, "duck 1", "swan 1")
        romm.withoutLabel = setOf("phone")
        phone.send(DUCK, "duck 2")
        // Now RomM looks as if there was one line only.
        romm.drop("duck 1")
        romm.drop("swan 1")
        tablet.has(DUCK, "duck 1", "duck 2")
    }

    /** It was asked about a save of another line. The next one is of its own. */
    @Test
    fun aQuestionGoesOnceTheLineIsCertain() {
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, same = true)
        phone.send(DUCK, "duck 1")
        tablet.sync(DUCK)
        phone.send(SWAN, "swan 1")
        tablet.has(DUCK, "duck 1", "swan 1")
        phone.send(DUCK, "duck 2")
        tablet.has(DUCK, "duck 2")
    }

    @Test
    fun aPopupWithoutAnAnswerLeavesNoQuestion() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1")
        tablet.sync(DUCK)
        phone.send(DUCK, "2")
        tablet.ignorePopup(DUCK)
        assertEquals(1, tablet.questions.size)
        tablet.has(DUCK, "2")
    }

    /** The player copied the save over by hand, and both devices found it equal. */
    @Test
    fun equalSavesGoOnFromTheSameRow() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1")
        tablet.send(DUCK, "1")
        phone.forgetRows()
        tablet.forgetRows()
        tablet.send(DUCK, "2")
        assertEquals("1", madeFrom("2"))
        phone.has(DUCK, "2")
    }

    @Test
    fun anOlderSavePutBackReplacesTheLaterOneEverywhere() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1", "2")
        tablet.sync(DUCK)
        phone.putBack(DUCK, row("1"))
        phone.sync(DUCK)
        assertEquals("2", madeFrom("1"))
        tablet.has(DUCK, "1")
    }

    /** The tablet still has the "1" from the start, and plays on. */
    @Test
    fun goingOnFromTheStartIsNotGoingOnFromASavePutBack() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.send(DUCK, "1")
        tablet.sync(DUCK)
        phone.send(DUCK, "2")
        val handheld = device("handheld", DUCK)
        handheld.sync(DUCK)
        phone.putBack(DUCK, row("1"))
        phone.sync(DUCK)
        tablet.send(DUCK, "1b")
        assertEquals("1b", romm.newest)
        handheld.has(DUCK, "2", "1b")
    }

    /** Its save was the other emulator's. It is gone, and the game made a new one. */
    @Test
    fun aNewGameIsMadeFromNothing() {
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, same = true)
        phone.send(DUCK, "10")
        phone.send(SWAN, "10")
        tablet.sync(DUCK)
        phone.lose(SWAN)
        phone.send(SWAN, "new game")
        assertEquals("new game", romm.newest)
        assertNull(madeFrom("new game"))
        tablet.has(DUCK, "10", "new game")
    }

    /** One file is two games in RomM, and one answer does for both. */
    @Test
    fun theSaveOfTwoGamesIsOneLineForEach() {
        val phone = device("phone", DUCK, discs = 2)
        val tablet = device("tablet", DUCK, discs = 2)
        phone.send(DUCK, "1")
        tablet.sync(DUCK)
        phone.send(DUCK, "2 phone")
        tablet.send(DUCK, "2 tablet")
        repeat(4) {
            tablet.questions.firstOrNull()?.let { tablet.answer(DUCK, Choice.KEEP_DEVICE, it.romId) }
            tablet.sync(DUCK)
        }
        assertEquals(emptyList(), tablet.shown())
        assertEquals(listOf("2 phone", "2 phone"), sentFrom("2 tablet"))
        phone.has(DUCK, "2 tablet")
    }

    /** An older version moved "1" up for the first game. That doesn't make it newer than what the second one has. */
    @Test
    fun aSaveThatWasMovedUpDoesNotGoOverThatOfTheOtherGame() {
        val phone = device("phone", DUCK, discs = 2)
        val tablet = device("tablet", DUCK, discs = 2)
        phone.send(DUCK, "1", "2")
        romm.moveUp("1")
        repeat(3) { tablet.sync(DUCK) }
        assertEquals(1, romm.rows.count { romm.contentOf(it) == "1" && it.romId == 2 })
        repeat(2) { phone.sync(DUCK) }
        assertEquals("2", phone.saveIn(DUCK))
    }

    /**
     * SaveHalla copied "20" before its emulator had sent it, and that one then sent "21". Then the player no longer
     * keeps them the same.
     */
    private fun goesOnFromACopy(hadOne: Boolean) {
        val phone = device("phone", DUCK, SWAN, same = true)
        val tablet = device("tablet", SWAN, same = true)
        phone.send(SWAN, "19")
        if (hadOne) phone.sync(DUCK)
        phone.play(SWAN, "20")
        phone.copy(SWAN, DUCK, isShared = true)
        phone.send(SWAN, "21")
        tablet.sync(SWAN)
        phone.keepTheSame(false)
        phone.send(DUCK, "20 and on")
        assertEquals("20 and on", romm.newest)
        assertNull(madeFrom("20 and on"))
        tablet.has(SWAN, "21", "20 and on")
    }

    @Test
    fun aCopyThatIsPlayedIsNotMadeFromTheLaterSave() = goesOnFromACopy(hadOne = false)

    @Test
    fun norWhenItsEmulatorHadSynced() = goesOnFromACopy(hadOne = true)

    /** RomM keeps the saves of each file extension apart, so the old one stays for good. */
    @Test
    fun anOldSaveWithAnotherFileExtensionSaysNothing() {
        val phone = device("phone", DUCK)
        val tablet = device("tablet", DUCK)
        phone.unitName = "save.zip"
        phone.send(DUCK, "0")
        phone.unitName = "save.srm"
        phone.send(DUCK, "1")
        tablet.sync(DUCK)
        (2..13).forEach { phone.send(DUCK, "$it") }
        assertEquals(listOf("0", "4"), romm.rows.take(2).map(romm::contentOf))
        tablet.has(DUCK, "13")
    }

    private fun sentFrom(content: String) =
        romm.rows.filter { romm.contentOf(it) == content }.map { row ->
            romm.rows.find { it.id == row.madeFrom }?.let(romm::contentOf)
        }

    private companion object {
        const val DUCK = "duckstation"
        const val SWAN = "swanstation"
    }
}
