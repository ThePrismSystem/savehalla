package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The settings of apps that are made from other emulators, where they differ from those. */
class ForkFixturesTest {
    private fun definition(id: String) = DefinitionLoader.loadAll().single { it.id == id }

    private fun fixture(id: String): File = File(requireNotNull(javaClass.getResource("/fixtures/$id")).toURI())

    /** Reads the fixture's copies of files in the emulator's private folder. */
    private fun appReader(id: String): (String) -> String? =
        { path -> File(fixture(id), path.removePrefix("{app_data}/")).takeIf { it.isFile }?.readText() }

    @Test
    fun alpineAndBananaNativeReadTheirFolderForAllGames() {
        for (id in listOf("alpine", "banana-native")) {
            val folders = checkNotNull(definition(id).saveFolders)
            val read: suspend (String) -> String? = { appReader(id)(it) }
            val moved = runBlocking { folders.moved("/r", read = read) }
            assertEquals(mapOf("saves" to "/storage/1234-ABCD/Saves"), moved, id)
            val perGame = checkNotNull(folders.perGame)
            val own = perGame.read(checkNotNull(appReader(id)(perGame.file)))
            assertEquals(mapOf("0100F2C0115B6000" to "/storage/1234-ABCD/Zelda"), own, id)
            assertEquals(false, perGame.keepsInApp, id)
        }
        assertEquals(true, definition("peanuts").saveFolders?.perGame?.keepsInApp)
    }

    @Test
    fun citronMovesOnlyItsSaves() {
        val citron = definition("citron")
        val text = File(fixture("citron"), "config/config.ini").readText()
        val moved = runBlocking { checkNotNull(citron.saveFolders).moved("/r") { text } }
        assertEquals(mapOf("nand/user/save" to "/storage/1234-ABCD/Citron/nand/user/save"), moved)
        assertEquals(listOf("/storage/1234-ABCD/Switch"), citron.gameFolders.flatMap { it.folders(text) })
    }

    @Test
    fun hakuxReadsItsGameFolders() {
        val text = checkNotNull(appReader("hakux")("{app_data}/shared_prefs/x1box_prefs.xml"))
        val (now, old) = definition("hakux").gameFolders
        assertEquals(listOf("/storage/emulated/0/Xbox", "/storage/1234-ABCD/Games/Xbox"), now.folders(text))
        assertEquals(listOf("/storage/emulated/0/Old"), old.folders(text))
    }

    @Test
    fun xendroidReadsItsGameFolders() {
        val phone = "/storage/emulated/0/Xbox 360"
        val folders = { id: String ->
            definition("xendroid")
                .gameFolders
                .flatMap { source ->
                    val file = File(fixture(id), source.file.removePrefix("{app_data}/"))
                    source.folders(PreferencesDataStore.decode(source.file, file.readBytes()))
                }.distinct()
        }
        assertEquals(listOf(phone), folders("xendroid"))
        assertEquals(listOf(phone, "/storage/1234-ABCD/X360"), folders("xendroid-plus"))
    }

    @Test
    fun azaharAndPokeDaisyPlayBundles() {
        for (id in listOf("azahar", "pokedaisy")) {
            assertTrue(definition(id).extensions.getValue("3ds").containsAll(listOf("bcci", "bcxi")), id)
        }
    }

    @Test
    fun forksHaveTheirOwnNames() {
        val names =
            listOf(
                "aenu.aps3e.premium" to "aPS3e Premium",
                "com.miHoYo.Yuanshen.nightly" to "Eden Optimized Nightly",
                "dev.legacy.eden_emulator.nightly" to "Eden Legacy Nightly",
                "dev.ironlemon.ironlemon_emulator" to "Iron Lemon",
            )
        names.forEach { (pkg, name) -> assertEquals(name, DefinitionLoader.loadAll().forPackage(pkg)?.name) }
        assertEquals("Iron Lemon Spoofed", definition("lemon").labels["com.antutu.benchmark.full"])
    }

    @Test
    fun dolphinCsUsesAChosenFolderOnlyWithAccessToAllFiles() {
        assertTrue(definition("dolphin").saveRootFrom.all { it.needsAllFiles })
    }

    @Test
    fun asterwakeReadsEncryptedGames() {
        val asterwake = definition("asterwake")
        assertEquals("{app_data}/no_backup/prod.keys", asterwake.keyFile)
        assertEquals(listOf("nup", "nsp", "xci", "nsz", "xcz"), asterwake.extensions["switch"])
    }
}
