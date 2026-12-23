package io.github.theprismsystem.savehalla

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.emulators.EmulatorCatalog
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** Android hides packages the manifest doesn't query, so every emulator package must be listed. */
class ManifestQueriesTest {
    @Test
    fun queriesEveryEmulatorPackage() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val queried = Regex("""<package android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        val wanted = EmulatorCatalog.names().keys + DefinitionLoader.loadAll().flatMap { it.packages }
        assertEquals(emptySet(), wanted - queried)
    }
}
