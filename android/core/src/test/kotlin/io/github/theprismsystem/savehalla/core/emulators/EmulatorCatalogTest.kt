package io.github.theprismsystem.savehalla.core.emulators

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import kotlin.test.Test
import kotlin.test.assertEquals

class EmulatorCatalogTest {
    @Test
    fun namesEachPackage() {
        val names = EmulatorCatalog.names()
        assertEquals("Eden Duo", names["dev.igawa6.edenduo"])
        val unnamed = DefinitionLoader.loadAll().flatMap { it.packages }.filter { it !in names }
        assertEquals(emptyList(), unnamed)
    }
}
