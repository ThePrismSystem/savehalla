package io.github.theprismsystem.savehalla.core.retroarch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RetroArchHistoryTest {
    private fun playlist(vararg items: Pair<String, String>) =
        items.joinToString(",", "{\"version\":\"1.5\",\"items\":[", "]}") { (path, core) ->
            "{\"path\":\"$path\",\"label\":\"x\",\"core_path\":\"$core\",\"core_name\":\"x\"}"
        }

    @Test
    fun mapsContentToItsCore() {
        val lpl =
            playlist(
                "/roms/snes/Game.sfc" to "/data/user/0/com.retroarch.aarch64/cores/snes9x_libretro_android.so",
            )
        assertEquals(mapOf("/roms/snes/Game.sfc" to PlayedWith("snes9x")), RetroArchHistory.cores(lpl))
    }

    @Test
    fun aCoreFileWithoutAndroidInItsName() {
        assertEquals(
            mapOf("/roms/gb/A.gb" to PlayedWith("gambatte")),
            RetroArchHistory.cores(
                playlist(
                    "/roms/gb/A.gb" to "/cores/gambatte_libretro.so",
                ),
            ),
        )
    }

    @Test
    fun newestHistoryEntryWins() {
        val lpl =
            playlist(
                "/roms/gba/A.gba" to "/cores/mgba_libretro_android.so",
                "/roms/gba/A.gba" to "/cores/gpsp_libretro_android.so",
            )
        assertEquals(mapOf("/roms/gba/A.gba" to PlayedWith("mgba")), RetroArchHistory.cores(lpl))
    }

    @Test
    fun playlistWithoutACoreSaysNothing() {
        assertEquals(emptyMap(), RetroArchHistory.cores(playlist("/roms/nes/A.nes" to "DETECT")))
    }

    @Test
    fun contentInsideAnArchiveIsTheArchive() {
        val lpl = playlist("/roms/nes/A.zip#A.nes" to "/cores/nestopia_libretro_android.so")
        assertEquals(mapOf("/roms/nes/A.zip" to PlayedWith("nestopia", "A.nes")), RetroArchHistory.cores(lpl))
    }

    @Test
    fun brokenPlaylistIsNoPlaylist() {
        assertEquals(null, RetroArchHistory.cores("not json"))
    }

    @Test
    fun historyWinsOverPlaylists() {
        val (mgba, gpsp) = listOf(PlayedWith("mgba"), PlayedWith("gpsp"))
        val history = mapOf("/roms/gba/A.gba" to mgba)
        val playlists = listOf(mapOf("/roms/gba/A.gba" to gpsp, "/roms/gba/B.gba" to gpsp))
        assertEquals(
            mapOf("/roms/gba/A.gba" to mgba, "/roms/gba/B.gba" to gpsp),
            RetroArchHistory.merge(history, playlists),
        )
    }

    @Test
    fun readsTheCoresNameFromItsInfoFile() {
        assertEquals(
            "Snes9x",
            RetroArchHistory.libraryName(
                "core",
                "display_name = \"Nintendo - SNES / SFC (Snes9x)\"\ncorename = \"Snes9x\"\n",
            ),
        )
        assertNull(RetroArchHistory.libraryName("core", "display_name = \"x\"\n"))
    }

    @Test
    fun oddPlaylistEntriesAreSkipped() {
        val core = "\"core_path\":\"/cores/mgba_libretro_android.so\""
        val items =
            listOf(
                "42",
                "{$core}",
                "{\"path\":null,$core}",
                "{\"path\":\"\",$core}",
                "{\"path\":\"/g/a.gba\"}",
                "{\"path\":\"/g/b.gba\",\"core_path\":null}",
                "{\"path\":\"/g/c.gba\",\"core_path\":\"/cores/mgba.dll\"}",
                "{\"path\":\"/g/d.gba\",\"core_path\":\"/cores/mgba_libretro.so\"}",
            )
        val lpl = items.joinToString(",", "{\"items\":[", "]}")
        assertEquals(mapOf("/g/d.gba" to PlayedWith("mgba")), RetroArchHistory.cores(lpl))
    }

    @Test
    fun playlistThatIsNotAnObjectIsNoPlaylist() = assertEquals(null, RetroArchHistory.cores("[1,2]"))

    @Test
    fun playlistWithoutItemsSaysNothing() = assertEquals(emptyMap(), RetroArchHistory.cores("{}"))

    @Test
    fun infoFileWithoutACoreNameSaysNothing() {
        assertEquals(null, RetroArchHistory.libraryName("core", "display_name = \"mGBA\"\n"))
        assertEquals(null, RetroArchHistory.libraryName("core", "corename = \"\"\n"))
    }

    @Test
    fun aCoreNamedOtherwiseInItsInfoFileGoesByItsOwnName() {
        val info = "corename = \"mupen64plus_next_gles3\"\n"
        assertEquals("Mupen64Plus-Next", RetroArchHistory.libraryName("mupen64plus_next_gles3", info))
    }

    @Test
    fun anEntryWithoutACoreHasThePlaylists() {
        val items = "\"items\":[{\"path\":\"/g/a#1.gba\",\"core_path\":\"DETECT\"}]"
        val lpl = "{\"default_core_path\":\"/cores/mgba_libretro_android.so\",$items}"
        assertEquals(mapOf("/g/a#1.gba" to PlayedWith("mgba")), RetroArchHistory.cores(lpl))
        assertEquals(null, RetroArchHistory.cores("{\"items\":3}"))
    }

    @Test
    fun aGameOpenedThroughTheFolderPickerIsKnownByItsPath() {
        val link = "saf://content:%2F%2Fcom.android.externalstorage.documents%2Ftree%2F1234-ABCD%253Aroms/gba/Quest.gba"
        val lpl = """{"items":[{"path":"$link","core_path":"/cores/mgba_libretro_android.so"}]}"""
        assertEquals(setOf("/storage/1234-ABCD/roms/gba/Quest.gba"), RetroArchHistory.cores(lpl)?.keys)
    }

    @Test
    fun aLinkToAnotherAppsFilesStaysAsItIs() {
        val link = "content://org.example.files/Quest.gba"
        val lpl = """{"items":[{"path":"$link","core_path":"/cores/mgba_libretro_android.so"}]}"""
        assertEquals(setOf(link), RetroArchHistory.cores(lpl)?.keys)
    }
}
