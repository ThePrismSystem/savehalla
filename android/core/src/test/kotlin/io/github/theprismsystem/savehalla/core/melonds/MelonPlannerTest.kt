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
                ),
        )
    private val kart = game("/storage/SD/roms/nds/Kart (USA).nds")
    private val dogs = game("/storage/SD/roms/nds/more/Dogs (USA).nds")

    private fun game(path: String) = LocalGame(path, 1, 1, "nds", null, null)

    private companion object {
        const val TREE = "content://com.android.externalstorage.documents/tree"
    }

    private fun prefs(vararg lines: String) = lines.joinToString("", "<map>", "</map>")

    private fun plan(settings: String?) = MelonPlanner.plan(definition, settings, listOf(kart, dogs)).groups

    private fun folderOf(group: CoreGroup) = "${group.root}/${group.saveFolder}"

    @Test
    fun savesSitBesideEachGameByDefault() {
        val groups = plan(null)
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
        val group = plan(null).single { it.saveFolder == "nds" }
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
