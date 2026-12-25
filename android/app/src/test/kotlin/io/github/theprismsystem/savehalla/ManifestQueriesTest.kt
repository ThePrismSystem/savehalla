package io.github.theprismsystem.savehalla

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.emulators.EmulatorCatalog
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Android hides packages the manifest doesn't query, so every emulator package must be listed. */
class ManifestQueriesTest {
    @Test
    fun queriesEveryEmulatorPackage() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val queried = Regex("""<package android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        val wanted = EmulatorCatalog.names().keys + DefinitionLoader.loadAll().flatMap { it.packages }
        assertEquals(emptySet(), wanted - queried)
    }

    /** Without it a notification tapped while the app is open puts a second copy of its screen on top. */
    @Test
    fun aNotificationReusesTheOpenScreen() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val activity = manifest.substringAfter("android:name=\".MainActivity\"").substringBefore(">")
        assertTrue("android:launchMode=\"singleTop\"" in activity)
    }
}
