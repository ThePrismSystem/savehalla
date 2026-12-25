package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.xbox.XboxSaveUnit
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefinitionLoaderTest {
    private val all = DefinitionLoader.loadAll()

    @Test
    fun loadsEveryDefinition() {
        assertEquals(
            listOf(
                "aps3e",
                "armsx1",
                "armsx3",
                "asterwake",
                "azahar",
                "banana-native",
                "cemu",
                "dolphin",
                "duckstation",
                "eden",
                "hakux",
                "pcsx2",
                "peanuts",
                "ppsspp",
                "ppsspp-duo",
                "retroarch",
                "vita3k",
                "watermelonds",
                "xendroid",
            ),
            all.map { it.id }.sorted(),
        )
    }

    @Test
    fun everyLayoutIsOneSigilOrSaveHallaReads() {
        // hakuX's drive is folders, which SaveHalla reads itself; sigil reads Xbox saves only from an image.
        all.forEach { assertTrue(it.layout in SIGIL_LAYOUTS + XboxSaveUnit.LAYOUT, "${it.id} has layout ${it.layout}") }
    }

    @Test
    fun packagesAreUnique() {
        val packages = all.flatMap { it.packages }
        assertEquals(packages.size, packages.toSet().size)
    }

    @Test
    fun forPackageFindsDolphin() {
        assertEquals("dolphin", DefinitionLoader.loadAll().forPackage("org.dolphinemu.dolphinemu")?.id)
    }

    @Test
    fun forPackageOfUnknownAppIsNull() {
        assertNull(DefinitionLoader.loadAll().forPackage("com.example.notanemulator"))
    }

    @Test
    fun stateRegexesCompile() {
        all.flatMap { it.states }.forEach { Regex(it.pattern) }
    }

    @Test
    fun everyDefinitionNamesItsSources() {
        all.forEach { assertTrue(it.sources.isNotEmpty(), it.id) }
    }

    @Test
    fun extensionsAreLowerCaseWithoutDots() {
        all.flatMap { it.extensions.values.flatten() }.forEach {
            assertEquals(it.lowercase(), it)
            assertTrue(!it.startsWith("."), it)
        }
    }

    @Test
    fun extraDefinitionsAreAdded() {
        val extra =
            """{"id":"fake","name":"Fake","packages":["com.example.fake"],"layout":"dolphin_standalone",""" +
                """"platforms":["gamecube"],"extensions":{"gamecube":["iso"]},"saveRoot":["{android_data}/files"],""" +
                """"sources":["test"]}"""
        assertEquals("fake", DefinitionLoader.loadAll(listOf(extra)).forPackage("com.example.fake")?.id)
    }

    @Test
    fun unknownKeyFails() {
        val typo =
            """{"id":"x","name":"X","packages":[],"layout":"eden","platforms":[],"extensions":{},""" +
                """"saveRoot":[],"sources":[],"savRoot":[]}"""
        assertFailsWith<SerializationException> { DefinitionLoader.loadAll(listOf(typo)) }
    }
}
