package io.github.theprismsystem.savehalla.core.emulators

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EmulatorCatalogTest {
    @Test
    fun namesEachPackage() {
        val names = EmulatorCatalog.names()
        assertEquals("Eden Duo", names["dev.igawa6.edenduo"])
        assertTrue(names.size >= 30)
    }
}
