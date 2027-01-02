package io.github.theprismsystem.savehalla.core.watch

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class HoldRecordTest {
    private val dir: File = Files.createTempDirectory("holds").toFile()
    private val file = File(dir, "held")
    private val starts = mutableMapOf(7 to "100", 8 to "200")

    private fun record(at: File = file) = HoldRecord(at, starts::get)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun theNextHelperFindsWhatWasHeld() {
        assertEquals(emptyList(), record().left())
        val first = record()
        first.add(7)
        first.add(8)
        assertEquals(listOf(7, 8), record().left())
        first.remove(7)
        first.remove(9)
        assertEquals(listOf(8), record().left())
        first.remove(8)
        assertEquals(emptyList(), record().left())
    }

    @Test
    fun whatWasLetGoIsForgotten() {
        record().add(7)
        val next = record()
        next.settled()
        assertEquals(emptyList(), record().left())
    }

    @Test
    fun aLaterProcessWithTheSameIdIsNotIt() {
        record().add(7)
        starts[7] = "300"
        assertEquals(emptyList(), record().left())
        starts.remove(7)
        assertEquals(emptyList(), record().left())
    }

    @Test
    fun aProcessThatIsGoneOrAFileOfSomethingElseIsNoHold() {
        record().add(9)
        assertEquals(emptyList(), record().left())
        file.writeText("x 1\n7\n\n")
        assertEquals(emptyList(), record().left())
    }

    @Test
    fun aRecordThatCannotBeWrittenStopsNothing() {
        val lost = record(File(dir, "none/held"))
        lost.add(7)
        lost.remove(7)
        assertEquals(emptyList(), lost.left())
    }
}
