package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProblemNotesTest {
    private val dir = Files.createTempDirectory("problems").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun records(file: File) = JsonFileStore(file, SyncRecords.serializer()) { SyncRecords() }

    @Test
    fun aProblemIsToldOnce() {
        val records = records(File(dir, "records.json"))
        val told = records.noteProblem("org.emu", "Emu", EmulatorError("disk full", 1))
        assertEquals(Attention(AttentionKind.SYNC_FAILED, "Emu", "disk full", "org.emu"), told)
        assertNull(records.noteProblem("org.emu", "Emu", EmulatorError("disk full", 2)))
    }

    /** About nothing known, or the next look would find no such problem and take the notification away. */
    @Test
    fun aProblemThatCantBeStoredIsToldAllTheSame() {
        val blocked = File(dir, "file").apply { writeText("") }
        val told = records(File(blocked, "records.json")).noteProblem("org.emu", "Emu", EmulatorError("disk full", 1))
        assertEquals(Attention(AttentionKind.SYNC_FAILED, "Emu", "disk full"), told)
    }
}
