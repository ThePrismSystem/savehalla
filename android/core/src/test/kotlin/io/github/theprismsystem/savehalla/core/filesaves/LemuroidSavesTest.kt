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
    private var picked: String? = null
    private val access =
        object : SaveRootAccess by LocalRootAccess() {
            override suspend fun walk(
                root: String,
                maxDepth: Int,
            ) = Walked(saves).takeIf { root == "$FILES/saves" }

            override suspend fun readText(path: String) = picked.takeIf { path == "$PICKS/prefs.data" }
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

    private fun pick(core: String) {
        picked = """{"data":[{"type":"string","key":"pref_key_core_selection_nds","value":"$core"}]}"""
    }

    private fun dsLayout(game: String) = plan("$game.nds", "nds").definition.layout

    @Test
    fun melonDsPlaysTheNewerOfItsSaveAndDeSmuMEs() {
        pick("melonds")
        assertEquals("libretro", dsLayout("Kart"))
        save("Kart.srm", 2)
        save("Kart.dsv", 1)
        assertEquals("libretro", dsLayout("Kart"))
        save("Dogs.srm", 1)
        save("Dogs.dsv", 2)
        assertEquals("desmume", dsLayout("Dogs"))
    }

    @Test
    fun melonDsTakesAnOldSaveOnlyWithoutAnother() {
        pick("melonds")
        save("Kart.srm", 1)
        save("Kart.sav", 9)
        assertEquals("libretro", dsLayout("Kart"))
        save("Old.sav", 1)
        assertEquals("melonds", dsLayout("Old"))
        save("Empty.sav", 1, size = 0)
        assertEquals("libretro", dsLayout("Empty"))
    }

    @Test
    fun deSmuMEPlaysItsOwnSavesOnly() {
        pick("desmume")
        save("Kart.srm", 9)
        assertEquals("desmume", dsLayout("Kart"))
        assertEquals("mgba", plan("Kart.gba", "gba").definition.layout)
    }

    @Test
    fun withoutAPickDeSmuMEIsInUseWhileItHasASave() {
        save("Kart.srm", 9)
        assertEquals("libretro", dsLayout("Kart"))
        save("Dogs.dsv", 1, size = 0)
        assertEquals("libretro", dsLayout("Kart"))
        save("Cats.dsv", 1)
        assertEquals("desmume", dsLayout("Kart"))
    }

    @Test
    fun aGameInAnArchiveIsLeftAloneAsItsSaveHasAnotherName() {
        listOf("zip", "7Z").forEach { ending ->
            val game = LocalGame("/storage/SD/roms/Kart.$ending", 1, 1, "gba", null, null)
            val groups =
                runBlocking {
                    FileSavePlanner(access, definition, "com.swordfish.lemuroid").plan(listOf(game)).groups
                }
            assertTrue(groups.isEmpty())
        }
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
        const val PICKS = "/data/data/com.swordfish.lemuroid/files/harmony_prefs/harmony_options"
    }
}
