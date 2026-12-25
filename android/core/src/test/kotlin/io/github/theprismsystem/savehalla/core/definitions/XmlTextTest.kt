package io.github.theprismsystem.savehalla.core.definitions

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class XmlTextTest {
    @Test
    fun textThatIsntXmlIsNoneAndPrintsNothing() {
        val printed = ByteArrayOutputStream()
        val err = System.err
        System.setErr(PrintStream(printed))
        val document =
            try {
                XmlText.parse("[UI]\nPaths\\save_directory=/sdcard/saves")
            } finally {
                System.setErr(err)
            }
        assertNull(document)
        // The parser's own report would go to the log on every sync of an emulator with a broken file.
        assertEquals("", printed.toString())
    }

    @Test
    fun xmlIsRead() {
        val document = assertNotNull(XmlText.parse("""<map><string name="a">b</string></map>"""))
        assertEquals("map", document.documentElement.tagName)
    }
}
