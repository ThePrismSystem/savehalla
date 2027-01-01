package io.github.theprismsystem.savehalla

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

class StandInDefinitionTest {
    /** Debug builds load it at the start, so one that can't be read stops the app and the helper. */
    @Test
    fun theDebugBuildsDefinitionLoads() {
        val standIn = File("src/debug/assets/emulators/fake.json").readText()
        assertTrue(DefinitionLoader.loadAll(listOf(standIn)).any { it.id == "fake" })
    }
}
