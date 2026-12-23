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
        assertEquals(mapOf("/roms/snes/Game.sfc" to "snes9x"), RetroArchHistory.cores(lpl))
    }

    @Test
    fun aCoreFileWithoutAndroidInItsName() {
        assertEquals(
            mapOf("/roms/gb/A.gb" to "gambatte"),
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
        assertEquals(mapOf("/roms/gba/A.gba" to "mgba"), RetroArchHistory.cores(lpl))
    }

    @Test
    fun playlistWithoutACoreSaysNothing() {
        assertEquals(emptyMap(), RetroArchHistory.cores(playlist("/roms/nes/A.nes" to "DETECT")))
    }

    @Test
    fun contentInsideAnArchiveIsTheArchive() {
        val lpl = playlist("/roms/nes/A.zip#A.nes" to "/cores/nestopia_libretro_android.so")
        assertEquals(mapOf("/roms/nes/A.zip" to "nestopia"), RetroArchHistory.cores(lpl))
    }

    @Test
    fun brokenPlaylistSaysNothing() {
        assertEquals(emptyMap(), RetroArchHistory.cores("not json"))
    }

    @Test
    fun historyWinsOverPlaylists() {
        val history = mapOf("/roms/gba/A.gba" to "mgba")
        val playlists = listOf(mapOf("/roms/gba/A.gba" to "gpsp", "/roms/gba/B.gba" to "gpsp"))
        assertEquals(
            mapOf("/roms/gba/A.gba" to "mgba", "/roms/gba/B.gba" to "gpsp"),
            RetroArchHistory.merge(history, playlists),
        )
    }

    @Test
    fun readsTheCoresNameFromItsInfoFile() {
        assertEquals(
            "Snes9x",
            RetroArchHistory.libraryName("display_name = \"Nintendo - SNES / SFC (Snes9x)\"\ncorename = \"Snes9x\"\n"),
        )
        assertNull(RetroArchHistory.libraryName("display_name = \"x\"\n"))
    }
}
