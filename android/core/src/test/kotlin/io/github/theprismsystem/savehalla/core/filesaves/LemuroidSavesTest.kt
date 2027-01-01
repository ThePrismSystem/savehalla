package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.matches
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LemuroidSavesTest {
    private val definition = DefinitionLoader.loadAll().single { it.id == "lemuroid" }
    private val saves = mutableListOf<FileEntry>()
    private val access =
        object : SaveRootAccess by LocalRootAccess() {
            override suspend fun walk(
                root: String,
                maxDepth: Int,
            ) = Walked(saves).takeIf { root == "$FILES/saves" }
        }

    private fun save(
        name: String,
        at: Long,
        size: Long = 1,
    ) {
        saves += FileEntry(name, false, size, at)
    }

    private fun plan(
        name: String,
        platform: String,
    ): CoreGroup =
        runBlocking {
            val game = LocalGame("/storage/SD/roms/$name", 1, 1, platform, null, null)
            FileSavePlanner(access, definition, "com.swordfish.lemuroid").plan(listOf(game)).groups.single()
        }

    @Test
    fun eachPlatformHasTheLayoutAndStatesOfItsCore() {
        val kart = plan("Kart.gba", "gba")
        assertEquals(FILES to "saves", kart.root to kart.saveFolder)
        assertEquals("mgba", kart.definition.layout)
        assertEquals(listOf("states/mgba"), kart.definition.states.map { it.folder })
        assertEquals("pcsx_rearmed", plan("Disc.cue", "psx").definition.layout)
        assertEquals(definition.platforms.toSet(), definition.fileSaves?.cores?.keys)
    }

    @Test
    fun aDsGameHasTheSaveThatIsNewest() {
        assertEquals("libretro", plan("Kart.nds", "nds").definition.layout)
        save("Kart.srm", 2)
        save("Kart.dsv", 1)
        assertEquals("libretro", plan("Kart.nds", "nds").definition.layout)
        save("Kart.sav", 9, size = 0)
        assertEquals("libretro", plan("Kart.nds", "nds").definition.layout)
        save("Dogs.srm", 1)
        save("Dogs.dsv", 2)
        assertEquals("desmume", plan("Dogs.nds", "nds").definition.layout)
        save("Old.sav", 1)
        assertEquals("melonds", plan("Old.nds", "nds").definition.layout)
    }

    @Test
    fun aDsStateIsLeftAloneAsItNeedsASecondFile() {
        assertTrue(plan("Kart.nds", "nds").definition.states.isEmpty())
    }

    @Test
    fun onlyNumberedStatesSync() {
        val rule = definition.states.single()
        val game = GameIdentity("gba", "Kart (USA)", "Kart (USA)", "Kart (USA)", 0)
        assertEquals(2, rule.matches("Kart (USA).gba.slot2", game, "Kart (USA)"))
        listOf("Kart (USA).gba.state", "Kart (USA).gba.slot2.metadata", "Kart (USA).gba.slot5").forEach {
            assertNull(rule.matches(it, game, "Kart (USA)"), it)
        }
    }

    private companion object {
        const val FILES = "/storage/emulated/0/Android/data/com.swordfish.lemuroid/files"
    }
}
