package io.github.theprismsystem.savehalla.core.melonds

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.MelonSaves
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MelonPlannerTest {
    private val definition =
        EmulatorDefinition(
            "watermelonds",
            "WatermelonDS",
            listOf("me.magnum.melondualds"),
            "melonds",
            listOf("nds"),
            mapOf("nds" to listOf("nds")),
            listOf("{app_data}"),
            states = listOf(StateRule("", "^(?<id>.+)\\.ml(?<slot>\\d)$", IdForm.CONTENT_STEM)),
            melonSaves =
                MelonSaves(
                    "{app_data}/shared_prefs/{package}_preferences.xml",
                    "use_rom_dir",
                    "sram_dir",
                    "save_file_use_srm_extension",
                    "save_state_location",
                    "rom_search_dirs",
                    "{android_data}/files/saves",
                ),
        )
    private val kart = game("/storage/SD/roms/nds/Kart (USA).nds")
    private val dogs = game("/storage/SD/roms/nds/more/Dogs (USA).nds")

    private fun game(path: String) = LocalGame(path, 1, 1, "nds", null, null)

    @Test
    fun aGameOutsideTheLibrarySavesInTheAppsFolder() {
        val more = """<map><set name="rom_search_dirs"><string>$TREE/SD%3Aroms%2Fnds%2Fmore</string></set></map>"""
        val folders = plan(more).associate { it.paths.single() to folderOf(it) }
        val own = "/storage/emulated/0/Android/data/me.magnum.melondualds/files/saves"
        assertEquals(mapOf(kart.path to own, dogs.path to "/storage/SD/roms/nds/more"), folders)
        assertEquals(listOf(own), plan(null).map(::folderOf))
    }

    @Test
    fun aLibraryFolderSaveHallaCantPlaceMayHoldTheGame() {
        val cloud = """<map><set name="rom_search_dirs"><string>content://com.example/tree/x</string></set></map>"""
        assertEquals(2, plan(cloud).size)
    }

    private companion object {
        const val TREE = "content://com.android.externalstorage.documents/tree"
        const val LIBRARY = """<set name="rom_search_dirs"><string>$TREE/SD%3Aroms%2Fnds</string></set>"""
    }

    private fun prefs(vararg lines: String) = lines.joinToString("", "<map>$LIBRARY", "</map>")

    private fun plan(settings: String?) =
        MelonPlanner.plan(definition, "me.magnum.melondualds", settings, listOf(kart, dogs)).groups

    private fun folderOf(group: CoreGroup) = "${group.root}/${group.saveFolder}"

    @Test
    fun savesSitBesideEachGameByDefault() {
        val groups = plan(prefs())
        assertEquals(setOf("/storage/SD/roms/nds", "/storage/SD/roms/nds/more"), groups.map(::folderOf).toSet())
        assertEquals(setOf(kart.path), groups.single { it.saveFolder == "nds" }.paths)
        assertTrue(groups.all { it.definition.layout == "melonds" })
    }

    @Test
    fun aChosenFolderHoldsEveryGamesSave() {
        val settings =
            prefs(
                """<boolean name="use_rom_dir" value="false" />""",
                """<set name="sram_dir"><string>$TREE/SD%3Asaves%2Fnds</string></set>""",
            )
        val group = plan(settings).single()
        assertEquals("/storage/SD/saves/nds", folderOf(group))
        assertEquals(setOf(kart.path, dogs.path), group.paths)
    }

    @Test
    fun aChosenFolderWaitsForBesideTheGameToBeTurnedOff() {
        val settings = prefs("""<set name="sram_dir"><string>/storage/SD/saves/nds</string></set>""")
        assertEquals(2, plan(settings).size)
    }

    @Test
    fun noChosenFolderMeansBesideTheGame() {
        val settings = prefs("""<boolean name="use_rom_dir" value="false" />""", """<set name="sram_dir" />""")
        assertEquals(2, plan(settings).size)
    }

    @Test
    fun srmNamesUseTheLibretroLayout() {
        val settings = prefs("""<boolean name="save_file_use_srm_extension" value="true" />""")
        assertTrue(plan(settings).all { it.definition.layout == "libretro" })
    }

    @Test
    fun statesBesideTheSavesAreKeptInTheSaveFolder() {
        val group = plan(prefs()).single { it.saveFolder == "nds" }
        assertEquals(listOf("nds"), group.definition.states.map { it.folder })
    }

    @Test
    fun statesElsewhereAreLeftOut() {
        val internal = prefs("""<string name="save_state_location">internal_dir</string>""")
        assertTrue(plan(internal).all { it.definition.states.isEmpty() })
        val romDir =
            prefs(
                """<boolean name="use_rom_dir" value="false" />""",
                """<set name="sram_dir"><string>/storage/SD/saves/nds</string></set>""",
                """<string name="save_state_location">rom_dir</string>""",
            )
        assertTrue(
            plan(romDir)
                .single()
                .definition.states
                .isEmpty(),
        )
    }

    @Test
    fun statesBesideTheGameFollowSavesThere() {
        val romDir = prefs("""<string name="save_state_location">rom_dir</string>""")
        assertTrue(plan(romDir).all { it.definition.states.isNotEmpty() })
    }

    @Test
    fun aFolderSaveHallaCantReachThrows() {
        val settings =
            prefs(
                """<boolean name="use_rom_dir" value="false" />""",
                """<set name="sram_dir"><string>content://com.example.cloud/tree/saves</string></set>""",
            )
        assertFailsWith<IOException> { plan(settings) }
    }

    @Test
    fun damagedSettingsThrow() {
        assertFailsWith<IOException> { plan("<map") }
    }

    @Test
    fun aFlagThatIsNeitherTrueNorFalseKeepsItsDefault() {
        val settings =
            prefs(
                """<boolean name="use_rom_dir" value="maybe" />""",
                """<set name="sram_dir"><string>/storage/SD/saves</string></set>""",
            )
        assertEquals(2, plan(settings).size)
    }

    @Test
    fun aBlankChosenFolderMeansBesideTheGame() {
        val settings =
            prefs(
                """<boolean name="use_rom_dir" value="false" />""",
                """<set name="sram_dir"><string> </string></set>""",
            )
        assertEquals(2, plan(settings).size)
    }
}
