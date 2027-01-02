package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class SeedlessDsSavesTest {
    private val files = mutableMapOf<String, String>()
    private val access =
        object : SaveRootAccess by LocalRootAccess() {
            override suspend fun exists(path: String) = path in files || path in FOLDERS

            override suspend fun readText(path: String) = files[path]

            override suspend fun walk(
                root: String,
                maxDepth: Int,
            ) = Walked(
                files.keys
                    .filter { it.substringBeforeLast('/') == root }
                    .map { FileEntry(it.substringAfterLast('/'), false, 1, 1) },
            )
        }

    private fun game(name: String) = LocalGame("$ROMS/$name.nds", 1, 1, "nds", null, null)

    private fun prefs(
        name: String,
        vararg lines: String,
    ) {
        files["$DATA/shared_prefs/$name.xml"] = lines.joinToString("", "<map>", "</map>")
    }

    private fun plan(vararg games: String): List<CoreGroup> =
        runBlocking {
            val definition = DefinitionLoader.loadAll().single { it.id == "seedlessds" }
            FileSavePlanner(access, definition, PKG).plan(games.map(::game)).groups
        }

    private fun folderOf(group: CoreGroup) = "${group.root}/${group.saveFolder}"

    private fun place(
        number: Int,
        folder: String = "",
    ) = """<int name="_SaveLocation" value="$number" /><string name="_SaveFolder">$folder</string>"""

    @Test
    fun savesAndStatesAreBesideTheGameByDefault() {
        val group = plan("Kart").single()
        assertEquals(ROMS, folderOf(group))
        assertEquals("desmume", group.definition.layout)
        assertEquals(listOf("nds"), group.definition.states.map { it.folder })
    }

    @Test
    fun theAppsStorageHasAFolderForStates() {
        prefs("seedless_config", place(1))
        val group = plan("Kart").single()
        assertEquals("$USER/backup", folderOf(group))
        assertEquals(listOf("savestates"), group.definition.states.map { it.folder })
    }

    @Test
    fun aChosenFolderHasBothAndWithoutOneTheAppsStorageDoes() {
        prefs("seedless_config", place(2, "$TREE/primary%3ASaves"))
        assertEquals("/storage/emulated/0/Saves", folderOf(plan("Kart").single()))
        prefs("seedless_config", place(2))
        assertEquals("$USER/backup", folderOf(plan("Kart").single()))
    }

    @Test
    fun aProfileHasItsOwnFolderAndSettings() {
        prefs("profiles", """<string name="_current">Sam</string>""")
        assertEquals("$ROMS/p${"Sam".hashCode()}", folderOf(plan("Kart").single()))
        prefs("seedless_config__${"Sam".hashCode()}", place(1))
        assertEquals("$USER/p${"Sam".hashCode()}/backup", folderOf(plan("Kart").single()))
        prefs("profiles", """<string name="_current">Default</string>""")
        assertEquals(ROMS, folderOf(plan("Kart").single()))
    }

    @Test
    fun theRawFormatCanBeOneGames() {
        prefs("pg_${"Kart".hashCode()}", ON, RAW)
        prefs("pg_${"Dogs".hashCode()}", RAW)
        val layouts = plan("Kart", "Dogs").associate { it.paths.single() to it.definition.layout }
        assertEquals(mapOf("$ROMS/Kart.nds" to "melonds", "$ROMS/Dogs.nds" to "desmume"), layouts)
        prefs("seedless_config", RAW)
        prefs("pg_${"Kart".hashCode()}", ON)
        assertEquals("melonds", plan("Kart", "Dogs").single().definition.layout)
    }

    @Test
    fun aSaveStillInTheAppsStorageIsTheOneInUse() {
        files["$USER/backup/Kart.dsv"] = ""
        files["$USER/backup/Dogs.dsv"] = ""
        files["$ROMS/Dogs.dsv"] = ""
        val folders = plan("Kart", "Dogs").associate { it.paths.single() to folderOf(it) }
        assertEquals(mapOf("$ROMS/Kart.nds" to "$USER/backup", "$ROMS/Dogs.nds" to ROMS), folders)
    }

    private companion object {
        const val PKG = "com.seedlessds.app"
        const val DATA = "/data/data/$PKG"
        const val USER = "$DATA/files/SeedlessDS/user"
        const val ROMS = "/storage/SD/roms/nds"

        /** The SD card, and the folder that a test chooses. */
        val FOLDERS = setOf("/storage/SD", "/storage/emulated/0/Saves")
        const val TREE = "content://com.android.externalstorage.documents/tree"
        const val ON = """<boolean name="_HasPerGame" value="true" />"""
        const val RAW = """<boolean name="_RawSavFormat" value="true" />"""
    }
}
