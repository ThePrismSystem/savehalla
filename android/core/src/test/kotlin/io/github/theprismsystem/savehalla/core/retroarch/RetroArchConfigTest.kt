package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RetroArchConfigTest {
    private val root = "/data/ra/files"
    private val appData = "/data/data/com.retroarch.aarch64"

    /** Where newer and older versions of RetroArch keep the history, without a setting for it. */
    private val defaultHistory =
        listOf("$root/playlists/builtin/content_history.lpl", "$appData/content_history.lpl")

    private fun parse(text: String) = RetroArchConfig.parse(text, root, appData)

    @Test
    fun readsSaveAndStateFolders() {
        val config =
            parse(
                "savefile_directory = \"/storage/emulated/0/RA/saves\"\n" +
                    "savestate_directory = \"/storage/emulated/0/RA/states\"\n",
            )
        assertEquals("/storage/emulated/0/RA/saves", config.saves.folder)
        assertEquals("/storage/emulated/0/RA/states", config.states.folder)
    }

    @Test
    fun overridesAreInTheConfigFolder() {
        assertEquals("$root/config", parse("").overridesDir)
        assertEquals("/sd/ra-config", parse("rgui_config_directory = \"/sd/ra-config/\"\n").overridesDir)
        // Empty means the folder retroarch.cfg is in.
        assertEquals(root, parse("rgui_config_directory = \"\"\n").overridesDir)
    }

    @Test
    fun defaultMeansTheRoot() {
        val config = parse("savefile_directory = \"default\"\nsavestate_directory = \":/states\"\n")
        assertEquals("$root/saves", config.saves.folder)
        assertEquals("$root/states", config.states.folder)
    }

    @Test
    fun missingSettingsTakeRetroArchsDefaults() {
        val config = parse("")
        assertEquals(Sorting("$root/saves", byCore = true, byContent = false, inContentDir = false), config.saves)
        assertEquals(Sorting("$root/states", byCore = true, byContent = false, inContentDir = false), config.states)
        assertEquals(defaultHistory, config.historyFiles)
        assertEquals("$root/playlists", config.playlistDir)
        assertEquals("$appData/info", config.infoDir)
        assertNull(config.cloudSync)
    }

    @Test
    fun theAutomaticStateLoadsUnlessTheSettingIsOff() {
        assertEquals(true, parse("").loadsAutoState)
        assertEquals(true, parse("savestate_auto_load = \"odd\"\n").loadsAutoState)
        assertEquals(true, parse("savestate_auto_load = \"true\"\n").loadsAutoState)
        assertEquals(false, parse("savestate_auto_load = \"false\"\n").loadsAutoState)
    }

    @Test
    fun emptySaveFolderMeansTheContentsFolder() {
        val config = parse("savefile_directory = \"\"\n")
        assertEquals("/roms/snes/Snes9x", config.saves.folderFor("/roms/snes/Game.sfc", "Snes9x"))
    }

    @Test
    fun saveFolderFollowsTheSortSettings() {
        val byCore = parse("")
        assertEquals("$root/saves/Snes9x", byCore.saves.folderFor("/roms/snes/Game.sfc", "Snes9x"))
        val byBoth = parse("sort_savefiles_by_content_enable = \"true\"\n")
        assertEquals("$root/saves/snes/Snes9x", byBoth.saves.folderFor("/roms/snes/Game.sfc", "Snes9x"))
        val flat = parse("sort_savefiles_enable = \"false\"\n")
        assertEquals("$root/saves", flat.saves.folderFor("/roms/snes/Game.sfc", "Snes9x"))
        val inContent = parse("savefiles_in_content_dir = \"true\"\nsort_savefiles_enable = \"false\"\n")
        assertEquals("/roms/snes", inContent.saves.folderFor("/roms/snes/Game.sfc", "Snes9x"))
    }

    @Test
    fun cloudSyncNeedsWebdav() {
        val webdav =
            "cloud_sync_enable = \"true\"\ncloud_sync_driver = \"webdav\"\n" +
                "webdav_url = \"https://romm.example/api/sync/retroarch/\"\n"
        assertEquals(CloudSync("https://romm.example/api/sync/retroarch/", syncsSaves = true), parse(webdav).cloudSync)
        assertNull(parse(webdav.replace("webdav\"", "other\"")).cloudSync)
        assertNull(parse(webdav.replace("enable = \"true\"", "enable = \"false\"")).cloudSync)
    }

    @Test
    fun cloudSyncWithoutSavesLeavesThemToSaveHalla() {
        val text =
            "cloud_sync_enable = \"true\"\ncloud_sync_driver = \"webdav\"\n" +
                "webdav_url = \"https://romm.example/api/sync/retroarch/\"\ncloud_sync_sync_saves = \"false\"\n"
        assertFalse(requireNotNull(parse(text).cloudSync).coversRomm("https://romm.example"))
    }

    @Test
    fun coversRommOnlyForThisServersSyncPath() {
        val sync = CloudSync("https://romm.example/api/sync/retroarch/", syncsSaves = true)
        assertTrue(sync.coversRomm("https://romm.example"))
        assertTrue(sync.coversRomm("https://romm.example/"))
        assertTrue(
            CloudSync("https://romm.example/api/sync/retroarch", syncsSaves = true).coversRomm("https://romm.example"),
        )
        assertFalse(sync.coversRomm("https://other.example"))
        assertFalse(CloudSync("https://romm.example/dav/", syncsSaves = true).coversRomm("https://romm.example"))
    }

    @Test
    fun safFoldersAreRead() {
        val config =
            parse(
                "savefile_directory = \"saf://content:%2F%2Fcom.android.externalstorage.documents%2Ftree%2F" +
                    "1A2B-3C4D%253Aroms%252Fsaves\"\n",
            )
        assertEquals("/storage/1A2B-3C4D/roms/saves", config.saves.folder)
    }

    @Test
    fun theHistoryFileTheConfigNamesIsRead() {
        val history = "/storage/emulated/0/RetroArch/playlists/builtin/content_history.lpl"
        assertEquals(listOf(history), parse("content_history_path = \"$history\"\n").historyFiles)
    }

    @Test
    fun anEmptyHistoryPathFallsBackToTheHistoryFolder() {
        val config =
            parse("content_history_path = \"\"\ncontent_history_directory = \"/storage/emulated/0/RA/history\"\n")
        // Without a path, RetroArch sets the default one after it.
        assertEquals(
            listOf("/storage/emulated/0/RA/history/content_history.lpl") + defaultHistory,
            config.historyFiles,
        )
    }

    @Test
    fun anEmptyHistoryFolderMeansTheAppsFolder() {
        assertEquals(defaultHistory, parse("content_history_directory = \"\"\n").historyFiles)
    }

    @Test
    fun aHistoryPathInTheConfigsFolder() {
        assertEquals(listOf("$root/history.lpl"), parse("content_history_path = \":/history.lpl\"\n").historyFiles)
    }

    @Test
    fun aFolderOfAnotherProviderStaysAsItIs() {
        val other = "content://com.example.cloud/tree/saves"
        assertEquals(other, parse("savefile_directory = \"$other\"\n").saves.folder)
    }

    /** configuration.c: a folder of the player's own gives the file in it, whatever the other setting says. */
    @Test
    fun theHistoryFolderThePlayerSetWins() {
        val config = parse("content_history_path = \"/old/h.lpl\"\ncontent_history_directory = \"/sd/history\"\n")
        assertEquals(listOf("/sd/history/content_history.lpl", "/old/h.lpl"), config.historyFiles)
    }

    @Test
    fun theFirstOfARepeatedKeyCounts() {
        assertEquals("/a", parse("savefile_directory = \"/a\"\nsavefile_directory = \"/b\"\n").saves.folder)
    }

    @Test
    fun onOffValuesAreReadAsRetroArchDoes() {
        val byCore = { value: String -> parse("sort_savefiles_enable = $value\n").saves.byCore }
        assertTrue(byCore("\"1\""))
        assertTrue(byCore("true"))
        assertFalse(byCore("0"))
        assertFalse(byCore("\"false\""))
        // Its default is on.
        assertTrue(byCore("\"no\""))
        assertFalse(parse("savefiles_in_content_dir = \"yes\"\n").saves.inContentDir)
    }

    @Test
    fun whatFollowsAValueIsPassedOver() {
        val folder = { line: String -> RetroArchConfig.values(line)["savefile_directory"] }
        assertEquals("/x y", folder("savefile_directory = \"/x y\" # my saves"))
        assertEquals("/x", folder("  savefile_directory = /x # my saves"))
        assertEquals("/x", folder("savefile_directory = /x y"))
        assertEquals("/x#1", folder("savefile_directory = \"/x#1\""))
        assertEquals("", folder("savefile_directory ="))
        assertNull(folder("# savefile_directory = \"/x\""))
        assertNull(folder("savefile_directory \"/x\""))
        // RetroArch takes all of this for a name.
        assertNull(folder("savefile_directory=\"/x\""))
    }

    private val files = mutableMapOf<String, String>()
    private val access =
        object : SaveRootAccess by LocalRootAccess() {
            override suspend fun readText(path: String) = files[path]
        }

    private fun included(path: String) = runBlocking { access.configText(path) }?.let(RetroArchConfig::values)

    @Test
    fun includedFilesAreReadWhereTheyAreNamed() {
        files["/ra/a.cfg"] = "one = \"a\"\n#include \"more/b.cfg\"\ntwo = \"a\"\nthree = \"a\"\n"
        files["/ra/more/b.cfg"] = "one = \"b\"\ntwo = \"b\"\n#include \"/c.cfg\"\n#include \"gone.cfg\"\n#include \n"
        files["/c.cfg"] = "four = \"c\"\n"
        assertEquals(mapOf("one" to "a", "two" to "b", "four" to "c", "three" to "a"), included("/ra/a.cfg"))
        assertNull(included("/ra/gone.cfg"))
    }

    @Test
    fun aFileThatIncludesItselfEnds() {
        files["/ra/a.cfg"] = "one = \"a\"\n#include \"a.cfg\"\n"
        assertEquals(mapOf("one" to "a"), included("/ra/a.cfg"))
    }
}
