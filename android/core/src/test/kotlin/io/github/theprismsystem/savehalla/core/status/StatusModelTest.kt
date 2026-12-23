package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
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
        )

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
        assertEquals(2, StatusModel.needsAnswer(pending, records))
        assertEquals(1, StatusModel.needsAnswer(pending, SyncRecords()))
    }
}
