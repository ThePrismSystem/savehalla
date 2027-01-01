package io.github.theprismsystem.savehalla.core.emulators

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import kotlin.test.Test
import kotlin.test.assertEquals

class EmulatorCatalogTest {
    @Test
    fun namesOnlyWhatHasNoDefinition() {
        val names = EmulatorCatalog.names()
        assertEquals("Cherry Native", names["dev.nxnative.android.evolved"])
        val defined = DefinitionLoader.loadAll().flatMap { it.packages }
        assertEquals(emptyList(), defined.filter { it in names })
    }
}
