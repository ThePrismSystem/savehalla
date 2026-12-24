package io.github.theprismsystem.savehalla.core.sync

import java.io.IOException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogTextTest {
    @Test
    fun messagesAreLeftOut() {
        val cause = UnknownHostException("Unable to resolve host \"romm.example.net\"")
        val text = IOException("GET https://romm.example.net/api failed", cause).forLog()
        assertFalse("romm.example.net" in text)
        assertTrue(text.startsWith("IOException at "))
        assertTrue(" <- UnknownHostException at " in text)
    }

    @Test
    fun throwableWithoutAStackIsJustItsClass() =
        assertEquals("IOException", IOException("x").apply { stackTrace = emptyArray() }.forLog())
}
