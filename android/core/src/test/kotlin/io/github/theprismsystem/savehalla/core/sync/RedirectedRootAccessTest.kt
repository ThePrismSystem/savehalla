package io.github.theprismsystem.savehalla.core.sync

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RedirectedRootAccessTest {
    private val dir: File = Files.createTempDirectory("redirect").toFile()
    private val root = File(dir, "app/files").apply { mkdirs() }
    private val global = File(dir, "sd/saves/switch").apply { mkdirs() }
    private val picked = File(dir, "sd/mine/zelda").apply { mkdirs() }
    private val redirects =
        Redirects(
            mapOf(
                "saves" to global.path,
                "saves/0100A" to picked.path,
                "saves/0100A_device" to "${picked.path}_device",
            ),
        )
    private val access = RedirectedRootAccess(LocalRootAccess(), root.path, redirects)

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    private fun file(
        parent: File,
        path: String,
        text: String = path,
    ) = File(parent, path).apply {
        parentFile.mkdirs()
        writeText(text)
    }

    @Test
    fun aMovedFileStandsInForTheFile() =
        runBlocking {
            val card = file(dir, "sd/cards/Mine.USA.raw", "card bytes")
            val moved =
                RedirectedRootAccess(
                    LocalRootAccess(),
                    root.path,
                    Redirects(
                        mapOf(
                            "GC/MemoryCardA.USA.raw" to card.path,
                        ),
                    ),
                )
            val listed = checkNotNull(moved.walk(root.path, 4)).entries.single { it.path == "GC/MemoryCardA.USA.raw" }
            // A file, as big as the real one, so sigil reads it as the card it is.
            assertEquals(false, listed.isDirectory)
            assertEquals(card.length(), listed.size)
            assertEquals("card bytes", moved.readText("${root.path}/GC/MemoryCardA.USA.raw"))
        }

    @Test
    fun aPickedFolderStandsInForTheGamesFolder() =
        runBlocking {
            file(picked, "main")
            assertEquals("main", access.readText("${root.path}/saves/0100A/main"))
            assertTrue(access.exists("${root.path}/saves/0100A"))
        }

    @Test
    fun theDeviceSaveSitsBesideThePickedFolder() =
        runBlocking {
            file(File("${picked.path}_device"), "device")
            assertEquals("device", access.readText("${root.path}/saves/0100A_device/device"))
        }

    @Test
    fun otherGamesUseTheGlobalFolder() =
        runBlocking {
            file(global, "0100B/main")
            assertEquals("0100B/main", access.readText("${root.path}/saves/0100B/main"))
        }

    @Test
    fun pathsOutsideTheRedirectsAreLeftAsTheyAre() =
        runBlocking {
            file(root, "logs/today")
            assertEquals("logs/today", access.readText("${root.path}/logs/today"))
            assertNull(access.readText("${root.path}/saves-old/x"))
        }

    @Test
    fun walkingTheSavesFolderListsEveryGamesFolder() =
        runBlocking {
            file(global, "0100B/main")
            file(global, "0100A/stale")
            file(picked, "main")
            file(root, "saves/0100C/ignored")
            val paths =
                checkNotNull(access.walk("${root.path}/saves", 3))
                    .entries
                    .filter { !it.isDirectory }
                    .map { it.path }
                    .sorted()
            assertEquals(listOf("0100A/main", "0100B/main"), paths)
        }

    @Test
    fun walkingListsAPickedFolderEvenWithoutTheGlobalOne() =
        runBlocking {
            global.deleteRecursively()
            file(picked, "main")
            val paths =
                checkNotNull(access.walk("${root.path}/saves", 3)).entries.filter { !it.isDirectory }.map { it.path }
            assertEquals(listOf("0100A/main"), paths)
        }

    @Test
    fun aPickedFolderThatIsGoneListsNothing() =
        runBlocking {
            picked.deleteRecursively()
            file(global, "0100B/main")
            val entries = checkNotNull(access.walk("${root.path}/saves", 3)).entries
            assertFalse(entries.any { it.path.startsWith("0100A") })
        }

    @Test
    fun writesAndRemovesLandInTheRealFolder() =
        runBlocking {
            val from = File(dir, "unit").apply { writeText("new") }
            access.write("${root.path}/saves/0100A/main", from)
            assertEquals("new", File(picked, "main").readText())
            access.remove("${root.path}/saves/0100A/main")
            assertFalse(File(picked, "main").exists())
        }

    @Test
    fun theLongestRedirectWins() {
        assertEquals("${picked.path}/a/b", redirects.real(root.path, "saves/0100A/a/b"))
        assertEquals("${global.path}/0100AB/x", redirects.real(root.path, "saves/0100AB/x"))
        assertEquals("${root.path}/other", redirects.real(root.path, "other"))
    }

    @Test
    fun copiesAndHashesReadTheRealFolder() =
        runBlocking {
            file(picked, "main", "zelda")
            val into = File(dir, "copy")
            access.copy("${root.path}/saves/0100A/main", into)
            assertEquals("zelda", into.readText())
            assertEquals(
                LocalRootAccess().sha256(File(picked, "main").path),
                access.sha256("${root.path}/saves/0100A/main"),
            )
        }

    @Test
    fun foldersOutsideTheSaveRootAreReadAsTheyAre() =
        runBlocking {
            val game = file(dir, "games/kart.nds", "rom")
            assertEquals("rom", access.readText(game.path))
            assertEquals(listOf("kart.nds"), access.walk(game.parentFile.path, 1)?.entries?.map { it.path })
        }

    @Test
    fun aShallowWalkListsAMovedFolderWithoutItsFiles() =
        runBlocking {
            file(global, "0100B/main")
            assertEquals(listOf("saves"), checkNotNull(access.walk(root.path, 1)).entries.map { it.path })
        }
}
