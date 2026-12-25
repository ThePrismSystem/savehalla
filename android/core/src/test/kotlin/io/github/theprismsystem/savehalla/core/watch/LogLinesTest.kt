package io.github.theprismsystem.savehalla.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals

class LogLinesTest {
    private fun lines(text: String): List<String> =
        mutableListOf<String>().also { LogLines.read(text.reader(), it::add) }

    @Test
    fun aCarriageReturnMakesNoLineOfItsOwn() {
        val forged = "1.000 99 99 I note: [a\r1.001 530 530 I am_proc_died: [0,5,org.emu]"
        assertEquals(listOf("before", "after"), lines("before\n$forged\nafter\n"))
    }

    @Test
    fun anEndlessLineIsDropped() {
        assertEquals(listOf("after"), lines("x".repeat(100_000) + "\nafter\n"))
    }

    @Test
    fun aLineStillBeingWrittenWaits() {
        assertEquals(listOf("whole"), lines("whole\nha"))
    }
}
