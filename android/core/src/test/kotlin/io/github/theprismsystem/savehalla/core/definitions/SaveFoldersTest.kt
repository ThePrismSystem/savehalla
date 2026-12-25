package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.core.sync.redirectsFor
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SaveFoldersTest {
    private val launcher =
        """
        <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
        <map>
            <string name="folder_save_0100A">/storage/sd/mine/zelda/</string>
            <string name="folder_pack_0100A">/storage/sd/packs/0100A</string>
            <string name="folder_save_0100B">/storage/sd/saves/switch</string>
            <boolean name="folder_save_flag" value="true" />
        </map>
        """.trimIndent()

    @Test
    fun eachGamesFolderIsReadFromItsKey() {
        assertEquals(
            mapOf("0100A" to "/storage/sd/mine/zelda", "0100B" to "/storage/sd/saves/switch"),
            PerGameFolders("{app_data}/shared_prefs/launcher.xml", "folder_save_").read(launcher),
        )
    }

    @Test
    fun aBrokenFileThrows() {
        assertFailsWith<IOException> { PerGameFolders("launcher.xml", "folder_save_").read("<map") }
    }

    @Test
    fun theGlobalFolderHoldsEveryGamesFolder() {
        assertEquals(Redirects(mapOf("saves" to "/sd/saves")), SaveFolders.redirects("/sd/saves", emptyMap()))
    }

    @Test
    fun aGamesOwnFolderIsUsedAsItIsWithItsDeviceSaveBeside() {
        assertEquals(
            Redirects(mapOf("saves/0100A" to "/sd/zelda", "saves/0100A_device" to "/sd/zelda_device")),
            SaveFolders.redirects(null, mapOf("0100A" to "/sd/zelda")),
        )
    }

    @Test
    fun aGamesFolderThatIsTheGlobalOneMeansTheGlobalOne() {
        assertEquals(
            Redirects(mapOf("saves" to "/sd/saves")),
            SaveFolders.redirects("/sd/saves/", mapOf("0100B" to "/sd/saves")),
        )
    }

    @Test
    fun noFoldersLeaveTheRootAlone() {
        assertEquals(Redirects(emptyMap()), SaveFolders.redirects(null, emptyMap()))
    }

    @Test
    fun aBlankFolderIsSkippedAndOneOutOfReachThrows() {
        val folders = PerGameFolders("launcher.xml", "folder_save_")
        assertEquals(emptyMap(), folders.read("""<map><string name="folder_save_0100A"> </string></map>"""))
        val cloud = """<map><string name="folder_save_0100B">content://com.other.provider/tree/x</string></map>"""
        assertFailsWith<IOException> { folders.read(cloud) }
    }

    @Test
    fun dolphinsSettingsAreReadInItsSaveRoot() =
        runBlocking {
            val root = Files.createTempDirectory("dolphin").toFile()
            try {
                File(root, "Config").mkdirs()
                File(
                    root,
                    "Config/Dolphin.ini",
                ).writeText("[General]\nNANDRootPath = /sd/Wii\n[Core]\nGCIFolderAPathOverride = /sd/A\n")
                val dolphin = DefinitionLoader.loadAll().single { it.id == "dolphin" }
                val folders = LocalRootAccess().redirectsFor(dolphin, "org.dolphinemu.dolphinemu", root.path).folders
                assertEquals("/sd/Wii", folders["Wii"])
                assertEquals("/sd/A", folders["GC/USA/Card A"])
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun xenDroidReadsTheSecondaryRoot() =
        runBlocking {
            val dir = Files.createTempDirectory("xendroid").toFile()
            try {
                val root = File(dir, "compose")
                val sd = File(dir, "sd/content")
                // toml++ writes a string without escapes as a literal string, in single quotes.
                File(root.apply { mkdirs() }, "xenia-canary.config.toml")
                    .writeText("[Storage]\ncontent_root_secondary = '${sd.path}'\n")
                File(root, "content/E0000123/4D5307E6/00000001").mkdirs()
                File(sd, "E0000123/4D5307E6/00000001").mkdirs()
                File(sd, "E0000123/415607D2/00000001").mkdirs()
                File(sd, "E0000123/415607D2/00000002").mkdirs()
                // Only folders at a content type's depth are content folders.
                File(sd, "E0000123/415607D2/notes.txt").writeText("not content")
                val xendroid = DefinitionLoader.loadAll().single { it.id == "xendroid" }
                val folders = LocalRootAccess().redirectsFor(xendroid, "xendroid.compose", root.path).folders
                // A folder the content root has stays there, as XenDroid's SelectContentRoot keeps it.
                assertEquals(
                    mapOf(
                        "content/E0000123/415607D2/00000001" to "${sd.path}/E0000123/415607D2/00000001",
                        "content/E0000123/415607D2/00000002" to "${sd.path}/E0000123/415607D2/00000002",
                    ),
                    folders,
                )
            } finally {
                dir.deleteRecursively()
            }
        }

    @Test
    fun xenDroidReadsAMovedContentRoot() =
        runBlocking {
            val dir = Files.createTempDirectory("xendroid").toFile()
            try {
                val root = File(dir, "compose")
                val main = File(dir, "sd/main")
                val second = File(dir, "sd/second")
                File(root.apply { mkdirs() }, "xenia-canary.config.toml").writeText(
                    "[Storage]\ncontent_root = '${main.path}'\ncontent_root_secondary = '${second.path}'\n",
                )
                File(main, "E0000123/4D5307E6/00000001").mkdirs()
                File(second, "E0000123/4D5307E6/00000001").mkdirs()
                File(second, "E0000123/415607D2/00000001").mkdirs()
                val xendroid = DefinitionLoader.loadAll().single { it.id == "xendroid" }
                val folders = LocalRootAccess().redirectsFor(xendroid, "xendroid.compose", root.path).folders
                // The second root fills in only what the moved content root lacks.
                assertEquals(
                    mapOf(
                        "content" to main.path,
                        "content/E0000123/415607D2/00000001" to "${second.path}/E0000123/415607D2/00000001",
                    ),
                    folders,
                )
                // A relative content root is below the storage root.
                File(root, "xenia-canary.config.toml").writeText("[Storage]\ncontent_root = 'saves'\n")
                assertEquals(
                    mapOf("content" to "${root.path}/saves"),
                    LocalRootAccess().redirectsFor(xendroid, "xendroid.compose", root.path).folders,
                )
            } finally {
                dir.deleteRecursively()
            }
        }

    @Test
    fun settingsFilesThatArentThereMoveNothing() =
        runBlocking {
            val all = DefinitionLoader.loadAll()
            for (id in listOf("peanuts", "dolphin", "xendroid", "duckstation")) {
                val definition = all.single { it.id == id }
                assertEquals(
                    Redirects(emptyMap()),
                    LocalRootAccess().redirectsFor(definition, definition.packages.first(), "/nowhere"),
                    id,
                )
            }
        }

    @Test
    fun duckStationGameCardNamedLikeAnotherCardLeavesThatCardAlone() =
        runBlocking {
            val root = Files.createTempDirectory("duckstation").toFile()
            try {
                File(root, "settings.ini").writeText("[MemoryCards]\nCard1Path = /sd/main/shared_card_1.mcd\n")
                File(root, "memcards").mkdirs()
                File(root, "memcards/SLUS-00594_1.mcd").writeText("card")
                val settings = File(root, "gamesettings").apply { mkdirs() }
                File(settings, "SCUS-94163.ini").writeText("[MemoryCards]\nCard1Path = /sd/ff7/shared_card_1.mcd\n")
                File(settings, "SLES-00001.ini").writeText("[MemoryCards]\nCard2Path = /sd/other/shared_card_2.mcd\n")
                File(settings, "SLUS-00594.ini").writeText("[MemoryCards]\nCard1Path = /sd/old/SLUS-00594_1.mcd\n")
                File(settings, "SCES-00002.ini").writeText("[MemoryCards]\nCard1Path = /sd/fine.mcd\n")
                val duckstation = DefinitionLoader.loadAll().single { it.id == "duckstation" }
                // Every game reads the shared cards and the card folder's own files where they are.
                assertEquals(
                    mapOf(
                        "memcards/shared_card_1.mcd" to "/sd/main/shared_card_1.mcd",
                        "memcards/fine.mcd" to "/sd/fine.mcd",
                    ),
                    LocalRootAccess().redirectsFor(duckstation, "com.github.stenzek.duckstation", root.path).folders,
                )
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun savesOnAMissingSdCardStopTheRun(): Unit =
        runBlocking {
            val root = Files.createTempDirectory("redirects").toFile()
            try {
                val duckstation = DefinitionLoader.loadAll().single { it.id == "duckstation" }
                val station = "com.github.stenzek.duckstation"
                val gone = "/storage/0000-0000"
                // Read as empty, a folder there would have every RomM save pulled into it.
                File(root, "settings.ini").writeText("[MemoryCards]\nDirectory = $gone/PSX/memcards\n")
                val moved =
                    assertFailsWith<IOException> { LocalRootAccess().redirectsFor(duckstation, station, root.path) }
                assertContains(moved.message.orEmpty(), "$gone/PSX/memcards")
                File(root, "settings.ini").writeText("")
                File(root, "gamesettings").mkdirs()
                File(root, "gamesettings/SCUS-94163.ini").writeText("[MemoryCards]\nCard1Path = $gone/ff7.mcd\n")
                assertFailsWith<IOException> { LocalRootAccess().redirectsFor(duckstation, station, root.path) }
                val xendroid = DefinitionLoader.loadAll().single { it.id == "xendroid" }
                File(root, "xenia-canary.config.toml").writeText("[Storage]\ncontent_root_secondary = '$gone/xenia'\n")
                assertFailsWith<IOException> { LocalRootAccess().redirectsFor(xendroid, "xendroid.compose", root.path) }
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun savesOnInternalStorageNeedNoCard() =
        runBlocking {
            val root = Files.createTempDirectory("redirects").toFile()
            try {
                val duckstation = DefinitionLoader.loadAll().single { it.id == "duckstation" }
                File(root, "settings.ini").writeText("[MemoryCards]\nDirectory = /storage/emulated/0/PSX/memcards\n")
                // A folder the emulator hasn't made yet on internal storage only has no saves.
                assertEquals(
                    mapOf("memcards" to "/storage/emulated/0/PSX/memcards"),
                    LocalRootAccess().redirectsFor(duckstation, "com.github.stenzek.duckstation", root.path).folders,
                )
                File(root, "settings.ini").writeText("[MemoryCards]\nDirectory = /storage/self/primary/PSX/memcards\n")
                assertEquals(
                    mapOf("memcards" to "/storage/self/primary/PSX/memcards"),
                    LocalRootAccess().redirectsFor(duckstation, "com.github.stenzek.duckstation", root.path).folders,
                )
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun duckStationListsAGamesOwnCardKeptOutsideItsCardFolder() =
        runBlocking {
            val root = Files.createTempDirectory("duckstation").toFile()
            try {
                val settings = File(root, "gamesettings").apply { mkdirs() }
                File(settings, "SCUS-94163.ini").writeText("[MemoryCards]\nCard1Path = /sd/ff7.mcd\n")
                // A card in the card folder is listed there already, and other files hold no cards.
                File(settings, "SLUS-00594.ini").writeText("[MemoryCards]\nCard1Path = beside.mcd\n")
                File(settings, "SLES-00001.ini").writeText("[Display]\nScale = 2\n")
                File(settings, "notes.txt").writeText("[MemoryCards]\nCard1Path = /sd/notes.mcd\n")
                File(settings, "old").mkdirs()
                val duckstation = DefinitionLoader.loadAll().single { it.id == "duckstation" }
                assertEquals(
                    mapOf("memcards/ff7.mcd" to "/sd/ff7.mcd"),
                    LocalRootAccess().redirectsFor(duckstation, "com.github.stenzek.duckstation", root.path).folders,
                )
            } finally {
                root.deleteRecursively()
            }
        }
}
