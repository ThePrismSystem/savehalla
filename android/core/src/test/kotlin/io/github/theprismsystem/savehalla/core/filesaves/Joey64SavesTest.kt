package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class Joey64SavesTest {
    /** What each file holds. */
    private val files = mutableMapOf<String, String>()
    private val access =
        object : SaveRootAccess by LocalRootAccess() {
            override suspend fun exists(path: String) = path in files || path == FOLDER

            override suspend fun readText(path: String) = files[path]

            override suspend fun sha256(path: String) = files.getValue(path)

            override suspend fun walk(
                root: String,
                maxDepth: Int,
            ) = Walked(
                files.keys
                    .filter { it.substringBeforeLast('/') == root }
                    .map { FileEntry(it.substringAfterLast('/'), false, 1, WRITTEN) },
            )
        }

    private fun plan(): CorePlan.Groups =
        runBlocking {
            val definition = DefinitionLoader.loadAll().single { it.id == "joey64" }
            val game = LocalGame(KART, 1, 1, "n64", null, null)
            FileSavePlanner(access, definition, PKG).plan(listOf(game))
        }

    private fun folder(more: String = "") {
        files["$DATA/shared_prefs/data_folder.xml"] = """<map><string name="tree">$LINK</string>$more</map>"""
    }

    private fun stamp(at: Long) {
        files["$DATA/shared_prefs/srm_sync.xml"] = """<map><long name="Kart" value="$at" /></map>"""
    }

    private fun assertSyncs() {
        val plan = plan()
        assertEquals(emptyMap(), plan.leftOut)
        assertEquals("$FOLDER/saves", plan.groups.single().let { "${it.root}/${it.saveFolder}" })
    }

    private fun assertWaits(why: LeftOut) {
        val plan = plan()
        assertEquals(mapOf(KART to why), plan.leftOut)
        assertEquals(setOf(KART), plan.waiting)
        assertEquals(emptyList(), plan.groups)
    }

    @Test
    fun withoutADataFolderItsOwnFilesAreTheSaves() {
        files["$DATA/files/saves/Kart.srm"] = "new"
        val group = plan().groups.single()
        assertEquals("$DATA/files" to "saves", group.root to group.saveFolder)
        assertEquals("mupen64plus_next", group.definition.layout)
        assertEquals(listOf("states"), group.definition.states.map { it.folder })
    }

    @Test
    fun aDataFolderHasTheSavesWhileTheCopyIsInStep() {
        folder()
        assertSyncs()
        files["$DATA/files/saves/Kart.srm"] = "old"
        files["$FOLDER/saves/Kart.srm"] = "newer, from another device"
        stamp(WRITTEN)
        assertSyncs()
    }

    @Test
    fun aCopyWithProgressTheFolderLacksWaits() {
        folder()
        files["$DATA/files/saves/Kart.srm"] = "new"
        assertWaits(LeftOut.NEWER_IN_APP)
        files["$FOLDER/saves/Kart.srm"] = "old"
        stamp(WRITTEN - 1)
        assertWaits(LeftOut.NEWER_IN_APP)
        files["$FOLDER/saves/Kart.srm"] = "new"
        assertSyncs()
    }

    @Test
    fun aFolderInAnotherFormatIsLeftAlone() {
        folder(format("""{"format":"rmg"}"""))
        assertWaits(LeftOut.OTHER_FORMAT)
        folder(format("not JSON"))
        assertWaits(LeftOut.OTHER_FORMAT)
        folder(format("[]"))
        assertWaits(LeftOut.OTHER_FORMAT)
        folder(format("""{"format":"retroarch"}"""))
        assertSyncs()
    }

    /** Joey64 writes the new format first, and then changes the files one by one. */
    @Test
    fun aFolderWhoseFormatStillChangesWaits() {
        folder(format("""{"format":"retroarch"}""") + """<string name="format_changing|$LINK">x</string>""")
        assertWaits(LeftOut.NEWER_IN_APP)
        folder("""<string name="format_changing|content://other">x</string>""")
        assertSyncs()
    }

    private fun format(json: String) = """<string name="format|$LINK">$json</string>"""

    private companion object {
        const val PKG = "com.joeysretro.joey64"
        const val DATA = "/data/data/$PKG"
        const val KART = "/storage/SD/roms/n64/Kart.z64"
        const val FOLDER = "/storage/emulated/0/Joey64"
        const val LINK = "content://com.android.externalstorage.documents/tree/primary%3AJoey64"
        const val WRITTEN = 1_000L
    }
}
