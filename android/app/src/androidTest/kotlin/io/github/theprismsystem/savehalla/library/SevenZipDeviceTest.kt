package io.github.theprismsystem.savehalla.library

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.library.ZippedGame
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Base64
import kotlin.test.assertEquals

/** Android has no 7z reader of its own, so this checks the one the app brings works on it. */
@RunWith(AndroidJUnit4::class)
class SevenZipDeviceTest {
    @Test
    fun readsTheGameInA7z() {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "game.7z")
        try {
            file.writeBytes(Base64.getDecoder().decode(ARCHIVE))
            assertEquals("game.gba", ZippedGame.find(file, setOf("gba"))?.unpacked(LIMIT) { it.readText() })
        } finally {
            file.delete()
        }
    }

    private companion object {
        const val LIMIT = 8L

        /** Made by 7-Zip from readme.txt and game.gba, which holds its own name. */
        const val ARCHIVE =
            "N3q8ryccAATxAplwewAAAAAAAAAgAAAAAAAAAN/v/yIBAA1nYW1lLmdiYW5vdGVzCgAAAIEzB64PzxYxDAfIQ39Bsf" +
                "r931/lO9ZHrqpRk8zkd5BW6by0hw06h4vi04BWR7xXeGFnCbRFByVOhyzOrHtzsJS64uZ/eqXraEianskir6u7i4QJ" +
                "mvj63kyNQ7nsplonuC3aMjdAAAAXBhIBCWkABwsBAAEjAwEBBV0AEAAADH4KAa1P6iYAAA=="
    }
}
