package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.FileSaves
import io.github.theprismsystem.savehalla.core.definitions.IdForm
import io.github.theprismsystem.savehalla.core.definitions.OtherLayout
import io.github.theprismsystem.savehalla.core.definitions.SavePlace
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FileSavePlannerTest {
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
            fileSaves =
                FileSaves(
                    "{app_data}/shared_prefs/{package}_preferences.xml",
                    "use_rom_dir",
                    mapOf("false" to SavePlace.CHOSEN),
                    folderKey = "sram_dir",
                    appFolder = "{android_data}/files/saves",
                    otherLayout = OtherLayout("save_file_use_srm_extension", "libretro"),
                    stateLocationKey = "save_state_location",
                    searchDirsKey = "rom_search_dirs",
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

    /** The folders that aren't there. */
    private var gone = emptyList<String>()

    private val chosen =
        arrayOf(
            """<boolean name="use_rom_dir" value="false" />""",
            """<set name="sram_dir"><string>$TREE/SD%3Asaves%2Fnds</string></set>""",
        )

    @Test
    fun aChosenFolderThatIsGoneIsToldAndNotTakenForEmpty() {
        gone = listOf("/storage/SD")
        assertTrue("Put back the SD card" in assertFailsWith<IOException> { plan(prefs(*chosen)) }.message.orEmpty())
        gone = listOf("/storage/SD/saves")
        assertTrue("Choose the folder again" in assertFailsWith<IOException> { plan(prefs(*chosen)) }.message.orEmpty())
    }

    @Test
    fun anN64GameThatCantBeReadIsNamed() {
        val gopher = DefinitionLoader.loadAll().single { it.id == "gopher64" }
        val game = LocalGame("/g/Kart.z64", 1, 1, "n64", null, null)
        val plan =
            runBlocking { FileSavePlanner(LocalRootAccess(), gopher, gopher.packages.first()).plan(listOf(game)) }
        assertEquals(mapOf(game.path to LeftOut.NO_ID), plan.leftOut)
        assertEquals(emptyList(), plan.groups)
    }

    @Test
    fun gamesOnACardThatIsOutWait() {
        gone = listOf("/storage/SD")
        assertEquals(emptyList(), plan(prefs()))
    }

    private fun prefs(vararg lines: String) = lines.joinToString("", "<map>$LIBRARY", "</map>")

    private fun plan(settings: String?) =
        runBlocking {
            val access =
                object : SaveRootAccess by LocalRootAccess() {
                    override suspend fun readText(path: String) = settings

                    override suspend fun exists(path: String) = gone.none { path.startsWith(it) }
                }
            FileSavePlanner(access, definition, "me.magnum.melondualds").plan(listOf(kart, dogs)).groups
        }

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
    fun aChosenFolderThatIsNoPathLeavesTheGamesAlone() {
        val settings =
            prefs(
                """<boolean name="use_rom_dir" value="false" />""",
                """<set name="sram_dir"><string>saves/nds</string></set>""",
            )
        assertEquals(emptyList(), plan(settings))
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
