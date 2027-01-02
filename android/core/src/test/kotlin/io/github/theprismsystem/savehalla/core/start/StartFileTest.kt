package io.github.theprismsystem.savehalla.core.start

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StartFileTest {
    private val command = StartCommand.build("io.github.theprismsystem.savehalla.debug", StartFile.STARTER, 1_234_567)

    @Test
    fun isOneLineUnder256Characters() {
        val text = StartFile.text(command)
        assertEquals(1, text.count { it == '\n' })
        assertTrue(text.endsWith("\n"))
        assertTrue(text.length < 256, "${text.length} characters")
    }

    @Test
    fun runsTheSameCommandAsTheOtherStarters() {
        assertEquals("$command\n", StartFile.text(command))
        assertTrue(StartCommand.startsHelper(command, StartFile.STARTER))
        assertTrue(!StartCommand.startsHelper(command, "su"))
    }

    @Test
    fun pathIsTheFolderAndTheName() = assertEquals("Download/SaveHalla/start-savehalla.sh", StartFile.PATH)

    @Test
    fun aFileIsLeftOverOnceItsTimeIsUp() {
        val made = 1_000_000L
        assertFalse(StartFile.isLeftOver(made, made))
        assertFalse(StartFile.isLeftOver(made, made + StartFile.KEPT_MS))
        assertTrue(StartFile.isLeftOver(made, made + StartFile.KEPT_MS + 1))
        // Another app can give the file any time.
        assertTrue(StartFile.isLeftOver(made, made - 1))
    }
}
