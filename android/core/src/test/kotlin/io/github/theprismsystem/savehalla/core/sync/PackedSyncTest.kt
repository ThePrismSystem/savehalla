package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Emulators with saves of a layout that SaveHalla packs itself. */
class PackedSyncTest : ShippedSyncFixture() {
    private fun listed(pkg: String) = collected(pkg).listing.filter { !it.endsWith("/") }.toSet()

    @Test
    fun playHasItsMemoryCardsAsFolders() {
        game("a.iso", GameIdentity("ps2", "SLUS-20152", "BASLUS-20152", "SLUS_201.52", 0))
        val data = "/data/data/$PLAY/files/Play Data Files"
        put("$data/vfs/mc0/BASLUS-20999/icon.sys")
        run(PLAY)
        assertEquals(emptyList(), requests)
        put("$data/vfs/mc0/BASLUS-20152AC04/SYS")
        put("$data/states/SLUS_201.52.st3.zip", "state")
        put("$data/states/SLUS_209.99.st1.zip", "other")
        assertEquals("play", collected(PLAY).layout)
        assertEquals(listOf("SLUS_201.52.st3.zip"), states.map { it.fileName })
    }

    @Test
    fun pico8HasTheSaveThatTheCartNames() {
        game("celeste.p8.png", GameIdentity("pico", "celeste", "celeste", "celeste", 0))
        val data = "$SHARED/Documents/pico8/data"
        put("$data/cdata/celeste2.p8d.txt")
        run(PICO)
        assertEquals(emptyList(), requests)
        put("$data/cdata/celeste.p8d.txt")
        assertEquals("$SHARED/Documents/pico8/data", collected(PICO).saveRoot)
        // The cover of another game is no cart.
        game("cover.png", GameIdentity("pico", "cover", "cover", "cover", 0), id = 21)
        put("$data/cdata/cover.p8d.txt")
        put("$data/cdata/celeste.p8d.txt", "newer")
        assertEquals("celeste", collected(PICO).game.titleId)
    }

    @Test
    fun scummVmHasItsGamesInItsOwnList() {
        roms += rom(30, null, "scummvm").copy(name = "monkey", fsName = "monkey")
        val files = "/data/data/$SCUMMVM/files"
        val game = "$SHARED/Games/monkey"
        val own = "[monkey-cd]\npath=$game\n"
        put("$files/scummvm.ini", "[scummvm]\nversion=2.9.1\n$own")
        put("$files/saves/timestamps")
        put("$files/saves/monkey.s00", "other")
        put("$files/saves/monkey-cd.s01")
        assertEquals(setOf("monkey-cd.s01"), listed(SCUMMVM).filter { it.startsWith("monkey-") }.toSet())
        assertEquals("monkey-cd", requests.single().game.titleId)
        assertEquals(
            listOf(game),
            library
                .read()
                .games
                .map { it.path }
                .filter { "monkey" in it },
        )
        // A second one in the folder, which ScummVM puts first, doesn't take the place of the one that synced.
        put("$files/scummvm.ini", "[scummvm]\nsavepath=$SHARED/Saves\n[monkey-a]\npath=$game\n$own")
        put("$SHARED/Saves/monkey-cd.s01", "newer")
        val moved = collected(SCUMMVM)
        assertEquals("$SHARED/Saves", moved.saveRoot)
        assertEquals("monkey-cd", moved.game.titleId)
        // A game that the player took out of ScummVM is gone here as well.
        put("$files/scummvm.ini", "[scummvm]\nsavepath=$SHARED/Saves\n")
        run(SCUMMVM)
        assertEquals(emptyList(), requests)
        assertEquals(emptyList(), library.read().games.filter { it.installedBy == SCUMMVM })
    }

    @Test
    fun vitaNativeHasASaveForEachProfile() {
        val vita = GameIdentity("psvita", "PCSE00001", "PCSE00001", "PCSE00001", 0)
        game("a.vpk", vita)
        val files = "/data/data/$VITA/files"
        val fs = "$files/games/PCSE00001/fs"
        put("$fs/savedata-default/data.bin")
        put("$fs/savedata-11111111-2222/data.bin")
        val first = collected(VITA)
        assertEquals("$fs/savedata-default", first.redirects["savedata/PCSE00001"])
        assertEquals(setOf("savedata/PCSE00001/data.bin"), first.listing.filter { it.startsWith("savedata/") }.toSet())
        prefs(VITA, text("active", "11111111-2222"), "profiles")
        put("$fs/savedata-11111111-2222/data.bin", "another")
        assertEquals("$fs/savedata-11111111-2222", collected(VITA).redirects["savedata/PCSE00001"])
        prefs(VITA, text("active", "33333333-4444"), "profiles")
        assertIs<SyncResult.Ran>(run(VITA))
        assertEquals(emptyList(), requests)
    }

    @Test
    fun vitaNativesOwnGamesCount() {
        identities["param.sfo"] = GameIdentity("psvita", "PCSE00001", "PCSE00001", "PCSE00001", 0)
        roms += rom(31, "PCSE00001", "psvita")
        val game = "/data/data/$VITA/files/games/PCSE00001"
        put("$game/fs/app0/sce_sys/param.sfo")
        put("$game/fs/savedata-default/data.bin")
        assertEquals(game, collected(VITA).contentPath)
    }

    private val halo = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)

    @Test
    fun x1BoxHasTheDriveInAnImage() {
        game("a.iso", halo)
        game("b.iso", GameIdentity("xbox", "MS-004", "4D530004", "MS-004", 0), id = 21)
        // The second core's copy of the saves stays there, and isn't the one that counts.
        put("/data/data/$X1/files/hakux/hdd/Partition1/UDATA/4d530004/a")
        put("${data(X1)}/x1box/hdd.img")
        cards["hdd.img"] = listOf("4D530064")
        val request = collected(X1)
        assertEquals("${data(X1)}/x1box", request.saveRoot)
        assertEquals("x1box", request.layout)
        assertEquals(halo, request.game)
        assertTrue("hdd.img" in request.listing)
    }

    @Test
    fun x1BoxWithoutAnImageHasFolders() {
        game("a.iso", halo)
        val drive = "/data/data/$X1/files/hakux/hdd"
        put("$drive/Partition1/UDATA/4d530064/a")
        put("$drive/Partition1/UDATA/4d530004/a")
        assertEquals(setOf("UDATA/4d530064/a", "UDATA/4d530004/a"), listed(X1))
        assertEquals("$drive/Partition1", requests.single().saveRoot)
        // An image that the settings name counts while it is there.
        val named = { path: String -> prefs(X1, text("hddPath", path), "x1box_prefs") }
        named("$SHARED/Xbox/gone.img")
        put("$drive/Partition1/UDATA/4d530064/a", "newer")
        assertEquals("$drive/Partition1", collected(X1).saveRoot)
        put("$SHARED/Xbox/hdd.img")
        cards["hdd.img"] = listOf("4D530064")
        named("$SHARED/Xbox/hdd.img")
        assertEquals("$SHARED/Xbox", collected(X1).saveRoot)
        put("$SHARED/Xbox/xbox.qcow2")
        named("$SHARED/Xbox/xbox.qcow2")
        assertTrue("hdd.img" in assertFailsWith<IOException> { run(X1) }.message.orEmpty())
        named("$SHARED/Xbox/hdd.img")
        // The last run's saves of the second core aren't in the image yet.
        put("$drive/.x1box-sync")
        assertTrue("Open X1 BOX" in assertFailsWith<IOException> { run(X1) }.message.orEmpty())
        assertEquals(emptyList(), requests)
    }

    private companion object {
        const val X1 = "com.izzy2lost.x1box"
        const val PLAY = "com.virtualapplications.play"
        const val PICO = "io.wip.pico8"
        const val SCUMMVM = "org.scummvm.scummvm"
        const val VITA = "dev.vitanative.library"
    }
}
