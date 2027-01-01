package io.github.theprismsystem.savehalla.core.drive

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame

class DriveSavesTest {
    private val dir: File = Files.createTempDirectory("drive").toFile()
    private val game = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)
    private var saved: String? = "old"
    private var refusal: Refusal? = null
    private val folders = mutableListOf<String>()

    /** The image: one game's unit is the text [saved]. */
    private val image =
        object : SaveCollector, SaveRestorer {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                assertEquals(null, request.state)
                val why = refusal
                val unit = saved
                return when {
                    why != null -> CollectResult.Refused(why)
                    unit == null -> CollectResult.NoSaves(emptyList())
                    else -> collected(unit).also { into.writeText(unit) }
                }
            }

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = emptyList<String>()

            override fun subdirs(layout: String) = emptyList<String>()

            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                refusal?.let { return RestoreResult.Refused(it) }
                saved = unit.readText()
                return RestoreResult.Restored(byteArrayOf(9))
            }
        }

    private fun collected(unit: String) =
        CollectResult.Collected("a.zip", "hash of $unit", SaveChange.CHANGED, byteArrayOf(9), emptyList())

    private val inFolders =
        object : SaveCollector by image, SaveRestorer {
            override fun collect(
                request: CollectRequest,
                into: File,
            ) = CollectResult.NoSaves(emptyList()).also { folders += "collect" }

            override fun subdirs(layout: String) = listOf("UDATA")

            override fun restore(
                request: RestoreRequest,
                unit: File,
            ) = RestoreResult.Conflict.also { folders += "restore" }
        }
    private val collector = DriveCollector(image, inFolders) { SparseDrive.withGames() }
    private val restorer = DriveRestorer(image, inFolders, collector)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun request(
        state: String? = null,
        listing: List<String> = listOf("hdd.img"),
    ) = CollectRequest(game, "x1box", "", dir.path, listing, emptyMap(), null, state?.encodeToByteArray())

    private fun unit(text: String) = File(dir, "unit").apply { writeText(text) }

    @Test
    fun aSaveOnTheImageIsKnownByTheHashOfItsUnit() {
        val into = File(dir, "out")
        val first = assertIs<CollectResult.Collected>(collector.collect(request(), into))
        assertEquals(SaveChange.CHANGED, first.change)
        assertEquals("hash of old", first.state?.decodeToString())
        val again = assertIs<CollectResult.Collected>(collector.collect(request("hash of old"), into))
        assertEquals(SaveChange.UNCHANGED, again.change)
        saved = null
        assertIs<CollectResult.NoSaves>(collector.collect(request(), into))
        assertEquals(listOf("4D530004", "4D530064", "54540001"), collector.cardIds("x1box", "", "hdd.img"))
        assertEquals(listOf("UDATA"), collector.subdirs("x1box"))
    }

    @Test
    fun withoutAnImageTheFoldersAreUsed() {
        val request = request(listing = listOf("UDATA/4d530064/a"))
        assertIs<CollectResult.NoSaves>(collector.collect(request, File(dir, "out")))
        assertIs<RestoreResult.Conflict>(restorer.restore(RestoreRequest(request, true), unit("new")))
        assertEquals(listOf("collect", "restore"), folders)
    }

    @Test
    fun aRestoreDoesntTakeTheSaveOfAnyoneWhoPlayedOn() {
        assertIs<RestoreResult.Conflict>(restorer.restore(RestoreRequest(request("hash of x"), false), unit("new")))
        assertEquals("old", saved)
        val done = restorer.restore(RestoreRequest(request("hash of old"), false), unit("new"))
        assertEquals("hash of new", assertIs<RestoreResult.Restored>(done).state.decodeToString())
        assertEquals("new", saved)
        assertIs<RestoreResult.Restored>(restorer.restore(RestoreRequest(request("hash of x"), true), unit("newer")))
        assertEquals("newer", saved)
        refusal = Refusal.Other("DAMAGED", null)
        listOf(true, false).forEach {
            assertIs<RestoreResult.Refused>(restorer.restore(RestoreRequest(request(), it), unit("bad")))
        }
        assertEquals("newer", saved)
    }

    private val files = LocalRootAccess()
    private val path = "${dir.path}/hdd.img"

    private fun access() =
        DriveSaves(image, image) { game.takeIf { _ -> it == "/a.iso" } }.over(files, dir.path, "/a.iso")

    @Test
    fun aSafetyCopyIsTheGamesUnitAndNotTheDrive() =
        runBlocking {
            File(path).writeText("8 GB")
            val kept = File(dir, "kept")
            access().copy(path, kept)
            assertEquals("old", kept.readText())
            assertEquals("hash of old", access().sha256(path))
            saved = "half"
            access().write(path, kept)
            assertEquals("old", saved)
            assertEquals("8 GB", File(path).readText())
        }

    @Test
    fun aGameThatHadNoSavesHasAnEmptyCopy() =
        runBlocking {
            saved = null
            val kept = File(dir, "kept")
            access().copy(path, kept)
            assertContentEquals(ByteArray(0), kept.readBytes())
            assertEquals("", access().sha256(path))
            saved = "new"
            access().write(path, kept)
            assertEquals("new", saved)
        }

    @Test
    fun theDriveIsNeverRemoved() =
        runBlocking {
            File(path).writeText("8 GB")
            assertFailsWith<IOException> { access().remove(path) }
            assertEquals("8 GB", File(path).readText())
            val other = unit("other")
            access().remove(other.path)
            assertFalse(other.exists())
        }

    @Test
    fun aDriveThatCantBeReadThrows() =
        runBlocking {
            refusal = Refusal.Other("DAMAGED", null)
            val kept = unit("kept")
            assertFailsWith<IOException> { access().copy(path, File(dir, "x")) }
            assertFailsWith<IOException> { access().sha256(path) }
            assertFailsWith<IOException> { access().write(path, kept) }
            Unit
        }

    @Test
    fun otherFilesAndUnknownGamesAreReachedAsTheyAre() =
        runBlocking {
            val other = File(dir, "other").apply { writeText("text") }
            access().copy(other.path, File(dir, "copy"))
            assertEquals("text", File(dir, "copy").readText())
            assertEquals(files.sha256(other.path), access().sha256(other.path))
            access().write(other.path, unit("more"))
            assertEquals("more", other.readText())
            assertSame(files, DriveSaves(image, image) { null }.over(files, dir.path, "/b.iso"))
            Unit
        }
}
