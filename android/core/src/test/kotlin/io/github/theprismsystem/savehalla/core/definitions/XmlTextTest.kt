package io.github.theprismsystem.savehalla.core.definitions

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class XmlTextTest {
    @Test
    fun textThatIsntXmlThrowsAndPrintsNothing() {
        val printed = ByteArrayOutputStream()
        val err = System.err
        System.setErr(PrintStream(printed))
        try {
            assertFailsWith<IOException> { XmlText.parse("[UI]\nPaths\\save_directory=/sdcard/saves") }
        } finally {
            System.setErr(err)
        }
        // The parser's own report would go to the log on every sync of an emulator with a broken file.
        assertEquals("", printed.toString())
    }

    @Test
    fun anEmptyFileHasNoDocument() = assertNull(XmlText.parse("\n"))

    @Test
    fun xmlIsRead() {
        val document = assertNotNull(XmlText.parse("""<map><string name="a">b</string></map>"""))
        assertEquals("map", document.documentElement.tagName)
    }
}
