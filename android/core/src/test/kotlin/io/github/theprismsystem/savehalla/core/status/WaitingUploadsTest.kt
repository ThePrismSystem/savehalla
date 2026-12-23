package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import kotlin.test.Test
import kotlin.test.assertEquals

class WaitingUploadsTest {
    private val dolphin = "org.dolphinemu.dolphinemu"
    private val waiting = WaitingUploads(mapOf("other.pkg" to "/g/b.iso"))

    @Test
    fun retryRecordsTheGame() {
        val after = waiting.after(dolphin, BackupOutcome.Retry("down", "/g/a.iso"))
        assertEquals(mapOf("other.pkg" to "/g/b.iso", dolphin to "/g/a.iso"), after.byEmulator)
    }

    @Test
    fun otherOutcomeClearsIt() {
        val after =
            waiting
                .after(
                    dolphin,
                    BackupOutcome.Retry("down", "/g/a.iso"),
                ).after(dolphin, BackupOutcome.Done(1, 0))
        assertEquals(waiting, after)
    }

    @Test
    fun retryWithoutAGameClearsIt() {
        assertEquals(
            waiting,
            WaitingUploads(waiting.byEmulator + (dolphin to "/g/a.iso")).after(dolphin, BackupOutcome.Retry("down")),
        )
    }
}
