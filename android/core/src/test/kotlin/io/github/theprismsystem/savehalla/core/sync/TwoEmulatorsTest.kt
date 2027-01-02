package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One game in two emulators with different layouts of one family, on one device or two. */
class TwoEmulatorsTest {
    private val dir: File = Files.createTempDirectory("two").toFile()
    private val romm = RommSlots()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun device(
        id: String,
        vararg layouts: String,
        same: Boolean = false,
    ) = SyncedDevice(id, dir, romm, layouts.toSet(), same)

    /** RomM's saves, each as its layout and content, in the order RomM got them. */
    private fun rows(): List<String> =
        romm.rows.sortedBy(RommSave::updatedAt).map {
            "${it.emulator} ${romm.contentOf(it)}"
        }

    /** Both emulators have "hour 10", and RomM has it from [DUCK]. The player then goes on in [DUCK]. */
    private fun oldCopyIn(phone: SyncedDevice) {
        phone.play(DUCK, "hour 10")
        phone.sync(DUCK)
        phone.play(SWAN, "hour 10")
        phone.sync(SWAN)
        phone.play(DUCK, "hour 50")
        phone.sync(DUCK)
    }

    @Test
    fun anOldCopyInAnotherEmulatorNeverBecomesTheNewest() {
        val phone = device("phone", DUCK, SWAN)
        oldCopyIn(phone)
        repeat(2) { phone.sync(SWAN, DUCK) }
        assertEquals("hour 50" to "hour 10", phone.saveIn(DUCK) to phone.saveIn(SWAN))
        assertEquals(listOf("$DUCK hour 10", "$DUCK hour 50"), rows())
        assertTrue(phone.questions.isEmpty())
        // Once it's played, it goes up as its own.
        phone.play(SWAN, "hour 11")
        phone.sync(SWAN, DUCK)
        assertEquals("$SWAN hour 11", rows().last())
        assertEquals("hour 50", phone.saveIn(DUCK))
        assertTrue(phone.questions.isEmpty())
    }

    @Test
    fun anOldCopyStaysDownWhenRommDroppedTheSaveItIsOf() {
        val phone = device("phone", DUCK, SWAN)
        oldCopyIn(phone)
        romm.drop("hour 10")
        phone.sync(SWAN, DUCK)
        assertEquals(listOf("$DUCK hour 50"), rows())
        assertEquals("hour 50", phone.saveIn(DUCK))
    }

    /** Before 0.1.0-beta.3, the sync of the old copy moved "hour 10" up, and noted it as the emulator's own. */
    @Test
    fun aSaveThatWasMovedUpBeforeIsAskedAbout() {
        val phone = device("phone", DUCK, SWAN)
        oldCopyIn(phone)
        romm.moveUp("hour 10")
        phone.sync(DUCK)
        assertEquals("hour 50", phone.saveIn(DUCK))
        assertEquals(1, phone.questions.size)
        phone.answer(DUCK, Choice.KEEP_DEVICE)
        phone.sync(DUCK, SWAN, DUCK)
        assertEquals("hour 50" to "hour 50", phone.saveIn(DUCK) to romm.newest)
        assertTrue(phone.questions.isEmpty())
    }

    @Test
    fun aRecordThatNamesTheWrongLayoutIsPutRight() {
        val phone = device("phone", DUCK, SWAN)
        oldCopyIn(phone)
        phone.records.update { all ->
            all.copy(games = all.games.mapValues { (key, game) -> game.copy(syncedLayout = key.pkg) })
        }
        phone.sync(SWAN)
        romm.drop("hour 10")
        phone.sync(SWAN)
        assertEquals("$DUCK hour 50", rows().last())
    }

    @Test
    fun turningTheSameSaveOffKeepsBoth() {
        val phone = device("phone", DUCK, SWAN, same = true)
        phone.play(DUCK, "hour 20")
        phone.sync(DUCK)
        phone.play(SWAN, "hour 20")
        phone.sync(SWAN)
        phone.keepTheSame(false)
        phone.sync(SWAN, DUCK)
        phone.play(DUCK, "hour 30")
        phone.sync(DUCK, SWAN, DUCK)
        assertEquals("hour 30" to "hour 20", phone.saveIn(DUCK) to phone.saveIn(SWAN))
        assertEquals("hour 30", romm.newest)
        assertTrue(phone.questions.isEmpty())
    }

    @Test
    fun aSaveThatRommLostGoesUpAgain() {
        val phone = device("phone", DUCK, SWAN)
        phone.play(SWAN, "mine")
        phone.sync(SWAN)
        phone.play(DUCK, "another game")
        phone.sync(DUCK)
        romm.delete(SWAN)
        phone.sync(SWAN)
        assertEquals("$SWAN mine", rows().last())
        assertEquals(0, phone.questions.size)
    }

    /** The player puts an older save back by hand, which RomM still has. */
    @Test
    fun anOlderSaveThatIsPlayedAgainIsTheNewestEverywhere() {
        val phone = device("phone", DUCK)
        val handheld = device("handheld", DUCK)
        listOf("hour 1", "hour 2").forEach {
            phone.play(DUCK, it)
            phone.sync(DUCK)
        }
        handheld.sync(DUCK)
        phone.play(DUCK, "hour 1")
        phone.sync(DUCK)
        assertEquals(listOf("$DUCK hour 1", "$DUCK hour 2", "$DUCK hour 1"), rows())
        handheld.sync(DUCK)
        assertEquals("hour 1", handheld.saveIn(DUCK))
        assertTrue(handheld.questions.isEmpty())
    }

    /** [phone] keeps its saves the same. [handheld] has one emulator, and doesn't. They had "hour 10" in common. */
    private fun sharedAndApart(phone: SyncedDevice): SyncedDevice {
        val handheld = device("handheld", DUCK)
        handheld.play(DUCK, "hour 10")
        handheld.sync(DUCK)
        phone.sync(SWAN)
        assertEquals("hour 10", phone.saveIn(SWAN))
        phone.play(SWAN, "hour 20")
        phone.sync(SWAN)
        return handheld
    }

    /** The handheld sends "hour 11" and doesn't look at the phone's "hour 20", which is another emulator's to it. */
    private fun passed(phone: SyncedDevice): SyncedDevice {
        val handheld = sharedAndApart(phone)
        assertEquals(LaunchDecision.Resume, handheld.start(DUCK))
        handheld.play(DUCK, "hour 11")
        handheld.sync(DUCK)
        assertEquals("hour 11" to 0, romm.newest to handheld.questions.size)
        return handheld
    }

    @Test
    fun theDeviceThatWouldLoseItsSaveAsks() {
        val phone = device("phone", SWAN, same = true)
        passed(phone)
        repeat(2) { phone.sync(SWAN) }
        assertEquals("hour 20", phone.saveIn(SWAN))
        val question = phone.questions.single()
        assertEquals("handheld" to true, question.remoteDevice to question.rommSideKnown)
        assertEquals(true, assertIs<LaunchDecision.Offer>(phone.start(SWAN)).games.single().conflict)
    }

    @Test
    fun rommsSaveOfAnotherEmulatorCanBeTaken() {
        val phone = device("phone", SWAN, same = true)
        val handheld = passed(phone)
        phone.sync(SWAN)
        phone.answer(SWAN, Choice.KEEP_ROMM)
        repeat(2) { phone.sync(SWAN) }
        assertEquals("hour 11", phone.saveIn(SWAN))
        phone.play(SWAN, "hour 12")
        phone.sync(SWAN)
        handheld.sync(DUCK)
        assertEquals("hour 12" to "hour 11", romm.newest to handheld.saveIn(DUCK))
        assertTrue(handheld.questions.isEmpty() && phone.questions.isEmpty())
    }

    /** RomM has the chosen save already, below the one it was chosen over. */
    @Test
    fun aChosenSaveGoesAboveTheOther() {
        val phone = device("phone", SWAN, same = true)
        passed(phone)
        phone.sync(SWAN)
        phone.answer(SWAN, Choice.KEEP_DEVICE)
        repeat(3) { phone.sync(SWAN) }
        assertEquals(listOf("$DUCK hour 10", "$SWAN hour 20", "$DUCK hour 11", "$SWAN hour 20"), rows())
        assertTrue(phone.questions.isEmpty())
    }

    /** The answer counts on the other device too: the player saw both saves. */
    @Test
    fun aChosenSaveIsNotAskedAboutAgain() {
        val phone = device("phone", DUCK)
        val handheld = device("handheld", DUCK)
        phone.play(DUCK, "hour 10")
        phone.sync(DUCK)
        handheld.sync(DUCK)
        phone.play(DUCK, "phone 11")
        phone.sync(DUCK)
        handheld.play(DUCK, "handheld 11")
        handheld.sync(DUCK)
        handheld.answer(DUCK, Choice.KEEP_DEVICE)
        handheld.sync(DUCK)
        phone.sync(DUCK)
        assertEquals("handheld 11" to 0, phone.saveIn(DUCK) to phone.questions.size)
    }

    /** The tablet sees the phone's "swan 2", and not its "duck 2" below that. */
    @Test
    fun anAnswerDoesNotCountForASaveThatWasNotShown() {
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, same = true)
        phone.play(SWAN, "swan 1")
        phone.play(DUCK, "duck 1")
        phone.sync(SWAN, DUCK)
        tablet.sync(DUCK)
        phone.play(DUCK, "duck 2")
        phone.sync(DUCK)
        phone.play(SWAN, "swan 2")
        phone.sync(SWAN)
        tablet.sync(DUCK)
        assertEquals("swan 2", tablet.questions.single().let { asked -> shown(asked) })
        tablet.answer(DUCK, Choice.KEEP_DEVICE)
        tablet.sync(DUCK)
        phone.sync(DUCK, SWAN)
        assertEquals("duck 2" to "duck 1", phone.saveIn(DUCK) to phone.questions.single().let(::shown))
    }

    private fun shown(question: Conflict) = romm.contentOf(romm.rows.single { it.id == question.remoteId })

    /** RomM's save comes down, and can't be put in place. The device doesn't have it then. */
    @Test
    fun aDownloadThatStaysOutDoesNotCount() {
        val phone = device("phone", SWAN, same = true)
        val handheld = device("handheld", DUCK, same = true)
        handheld.play(DUCK, "hour 10")
        handheld.sync(DUCK)
        phone.sync(SWAN)
        phone.play(SWAN, "hour 20")
        phone.sync(SWAN)
        handheld.play(DUCK, "hour 11")
        handheld.sync(DUCK)
        handheld.answer(DUCK, Choice.KEEP_ROMM)
        handheld.refusesRestores = true
        handheld.sync(DUCK)
        handheld.play(DUCK, "hour 12")
        handheld.sync(DUCK)
        phone.sync(SWAN)
        assertEquals("hour 20" to "hour 12", phone.saveIn(SWAN) to handheld.saveIn(DUCK))
        assertEquals("hour 20", romm.newest)
        assertEquals(1, handheld.questions.size)
    }

    /** The handheld took "hour 20", and the player then puts the save from before it back. */
    @Test
    fun anOlderSavePutBackGoesAboveTheLaterOne() {
        val phone = device("phone", SWAN, same = true)
        val handheld = device("handheld", DUCK, same = true)
        handheld.play(DUCK, "hour 10")
        handheld.sync(DUCK)
        phone.sync(SWAN)
        phone.play(SWAN, "hour 20")
        phone.sync(SWAN)
        handheld.sync(DUCK)
        assertEquals("hour 20", handheld.saveIn(DUCK))
        // With the switch off, its own newest row is the one that it puts back.
        handheld.keepTheSame(false)
        handheld.play(DUCK, "hour 10")
        handheld.sync(DUCK)
        assertEquals("hour 10", romm.newest)
    }

    /** The player copied the save to the other device before SaveHalla was there. */
    @Test
    fun aSaveThatBothHadAtTheStartIsCarriedOn() {
        val phone = device("phone", SWAN, same = true)
        val handheld = device("handheld", DUCK, same = true)
        phone.play(SWAN, "hour 10")
        phone.sync(SWAN)
        handheld.play(DUCK, "hour 10")
        handheld.sync(DUCK)
        handheld.play(DUCK, "hour 11")
        handheld.sync(DUCK)
        phone.sync(SWAN)
        assertEquals("hour 11", phone.saveIn(SWAN))
        assertTrue(phone.questions.isEmpty() && handheld.questions.isEmpty())
    }

    @Test
    fun aNoteThatRommRefusesOnlyAsks() {
        val phone = device("phone", DUCK)
        val handheld = device("handheld", DUCK)
        phone.play(DUCK, "hour 10")
        phone.sync(DUCK)
        romm.noteRefusal = RommException.Http(404, "gone")
        handheld.sync(DUCK)
        handheld.play(DUCK, "hour 11")
        handheld.sync(DUCK)
        phone.sync(DUCK)
        assertEquals("hour 10" to 1, phone.saveIn(DUCK) to phone.questions.size)
    }

    /** The phone's save goes up after the handheld looked, and before its upload. */
    @Test
    fun progressThatComesDuringTheUploadIsAskedAbout() {
        val phone = device("phone", DUCK)
        val handheld = device("handheld", DUCK)
        handheld.play(DUCK, "hour 10")
        handheld.sync(DUCK)
        phone.sync(DUCK)
        phone.play(DUCK, "hour 20")
        handheld.play(DUCK, "hour 11")
        romm.beforeUpload = { phone.syncNow(DUCK) }
        handheld.sync(DUCK)
        assertEquals("hour 20", romm.newest)
        assertEquals("phone", handheld.questions.single().remoteDevice)
    }

    /** The phone keeps two lines apart, and the handheld goes on with one of them. */
    @Test
    fun emulatorsKeptApartAskNothing() {
        val phone = device("phone", DUCK, SWAN)
        val handheld = device("handheld", DUCK)
        phone.play(DUCK, "duck 1")
        phone.play(SWAN, "swan 1")
        phone.sync(DUCK, SWAN)
        handheld.sync(DUCK)
        repeat(3) { round ->
            phone.play(SWAN, "swan 2.$round")
            phone.sync(SWAN)
            assertEquals(LaunchDecision.Resume, handheld.start(DUCK))
            handheld.play(DUCK, "duck 2.$round")
            handheld.sync(DUCK)
            phone.sync(DUCK)
            assertEquals("duck 2.$round", phone.saveIn(DUCK))
        }
        assertTrue(phone.questions.isEmpty() && handheld.questions.isEmpty())
    }

    /** The tablet keeps the same save everywhere, while the phone it shares RomM with keeps two lines. */
    @Test
    fun aLineKeptApartElsewhereIsNoNewerSaveHere() {
        val phone = device("phone", DUCK, SWAN)
        val tablet = device("tablet", DUCK, SWAN, same = true)
        phone.play(SWAN, "swan 1")
        phone.play(DUCK, "duck 1")
        phone.sync(SWAN, DUCK)
        tablet.sync(DUCK, SWAN)
        assertEquals("duck 1" to "duck 1", tablet.saveIn(DUCK) to tablet.saveIn(SWAN))
        phone.play(SWAN, "swan 2")
        phone.sync(SWAN)
        tablet.sync(DUCK)
        assertEquals("duck 1" to 1, tablet.saveIn(DUCK) to tablet.questions.size)
        // The line it has goes on.
        phone.play(DUCK, "duck 2")
        phone.sync(DUCK)
        tablet.sync(DUCK)
        assertEquals("duck 2" to 0, tablet.saveIn(DUCK) to tablet.questions.size)
    }

    /** Both emulators count the same saves as theirs here, as two that share a layout do. */
    @Test
    fun twoSyncsAtOnceAskAboutTheSecondSave() {
        val phone = device("phone", DUCK, SWAN, same = true)
        phone.play(DUCK, "hour 100")
        phone.play(SWAN, "ten minutes")
        runBlocking {
            // Both list RomM before either sends.
            val second =
                async(start = CoroutineStart.LAZY) { phone.syncNow(SWAN) }
            romm.beforeUpload = {
                second.start()
                yield()
            }
            phone.syncNow(DUCK)
            second.await()
        }
        assertEquals(listOf("$DUCK hour 100"), rows())
        phone.sync(DUCK, SWAN)
        assertEquals("hour 100" to "ten minutes", phone.saveIn(DUCK) to phone.saveIn(SWAN))
        assertEquals(listOf(SWAN), phone.questions.map { it.pkg })
    }

    @Test
    fun aSendWithoutAListLooksToo() {
        val phone = device("phone", DUCK, SWAN, same = true)
        phone.play(DUCK, "hour 100")
        phone.sync(DUCK)
        phone.play(SWAN, "ten minutes")
        phone.sendUnweighed(SWAN)
        assertEquals("hour 100" to 1, romm.newest to phone.questions.size)
        // What it knows is no news: the save last synced, or an older one.
        phone.play(DUCK, "hour 101")
        phone.sendUnweighed(DUCK)
        assertEquals("hour 101", romm.newest)
    }

    @Test
    fun aSendWithoutAListGoesOnWhenRommListsNothing() {
        val phone = device("phone", DUCK)
        phone.play(DUCK, "hour 1")
        romm.refusal = RommException.Unreachable(IOException("down"))
        assertIs<BackupOutcome.Retry>(phone.sendUnweighed(DUCK))
        romm.refusal = RommException.Unauthorized()
        assertEquals(BackupOutcome.SignedOut, phone.sendUnweighed(DUCK))
        assertNull(romm.newest)
        romm.refusal = RommException.Http(404, "no list")
        assertEquals(BackupOutcome.Done(1, 0), phone.sendUnweighed(DUCK))
        assertEquals("hour 1", romm.newest)
    }

    @Test
    fun theSameSaveFromBothIsSentOnce() {
        val phone = device("phone", DUCK, SWAN)
        phone.play(DUCK, "hour 10")
        phone.play(SWAN, "hour 10")
        phone.sync(DUCK, SWAN)
        assertEquals(listOf("$DUCK hour 10"), rows())
        val record =
            phone.records
                .read()
                .games.values
                .single { it.pkg == SWAN }
        assertEquals(DUCK to "#hour 10", record.syncedLayout to record.contentHash)
        assertNull(record.errors.save)
    }

    private companion object {
        const val DUCK = "duckstation"
        const val SWAN = "swanstation"
    }
}
