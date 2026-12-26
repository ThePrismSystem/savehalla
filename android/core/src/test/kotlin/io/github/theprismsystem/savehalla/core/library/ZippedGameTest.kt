package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ZippedGameTest {
    private val dir: File = Files.createTempDirectory("zips").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun zip(
        name: String,
        vararg entries: String,
    ) = File(dir, name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write(it.toByteArray())
            }
        }
    }

    private fun sevenZip(
        name: String,
        vararg entries: String,
    ) = File(dir, name).also { file ->
        SevenZOutputFile(file).use { archive ->
            entries.forEach { entry ->
                val folder = entry.endsWith('/')
                archive.putArchiveEntry(archive.createArchiveEntry(dir, entry).apply { isDirectory = folder })
                if (!folder) archive.write(entry.toByteArray())
                archive.closeArchiveEntry()
            }
        }
    }

    @Test
    fun onlyA7zWithOneGameIsAGame() {
        val games = setOf("gba")
        assertEquals("gba", ZippedGame.find(sevenZip("a.7z", "readme.txt", "x/", "x/A.GBA"), games)?.extension)
        assertNull(ZippedGame.find(sevenZip("b.7z", "a.gba", "b.gba"), games))
        assertNull(ZippedGame.find(sevenZip("c.7z", "a.txt"), games))
        assertNull(ZippedGame.find(File(dir, "d.7z").apply { writeText("no 7z") }, games))
    }

    @Test
    fun aGameLargerThanIts7zSaysIsRefused() {
        val game = assertNotNull(ZippedGame.find(sevenZip("a.7z", "notes.txt", "game.gba"), setOf("gba")))
        assertEquals(8L, game.size)
        assertEquals("game.gba", game.unpacked(8) { it.readText() })
        assertFailsWith<IOException> { game.unpacked(7) { it.readText() } }
    }

    @Test
    fun a7zThatNeedsTooMuchMemoryIsRefused() {
        val file = sevenZip("a.7z", "game.gba")
        val game = assertNotNull(ZippedGame.find(file, setOf("gba"), memoryKiB = 1024))
        assertFailsWith<IOException> { game.unpacked(8) { it.readText() } }
    }

    @Test
    fun aDamaged7zIsNotLeftOpen() {
        val file = sevenZip("a.7z", "game.gba").apply { writeBytes(readBytes().dropLast(1).toByteArray()) }
        repeat(5) { assertFailsWith<IOException> { ZippedGame.find(file, setOf("gba")) } }
        val open = File("/proc/self/fd").listFiles().orEmpty().map { it.canonicalPath }
        assertEquals(emptyList(), open.filter { it == file.canonicalPath })
    }

    @Test
    fun a7zThatStopsBeingReadableIsRefused() {
        val file = sevenZip("a.7z", "game.gba")
        val game = assertNotNull(ZippedGame.find(file, setOf("gba")))
        file.writeText("cut short")
        assertFailsWith<IOException> { game.unpacked(8) { it.readText() } }
    }

    @Test
    fun a7zGameHasThePlatformAndHashesOfTheGameInIt() {
        val inner = FileHasher.hash(File(dir, "plain.txt").apply { writeText("A.gba") })
        sevenZip("A.7Z", "A.gba")
        sevenZip("notes.7z", "a.txt")
        val game = scan().single()
        assertEquals("gba", game.platform)
        assertEquals(inner, game.hashes)
        val large = scan(limit = 1).single()
        assertNull(large.hashes)
        assertEquals(inner, scanner.reader.ensureHashes(large).hashes)
    }

    @Test
    fun onlyAZipWithOneGameIsAGame() {
        val games = setOf("gba")
        assertEquals("gba", ZippedGame.find(zip("a.zip", "readme.txt", "x/", "x/A.GBA"), games)?.extension)
        assertNull(ZippedGame.find(zip("b.zip", "a.gba", "b.gba"), games))
        assertNull(ZippedGame.find(zip("c.zip", "a.txt"), games))
        assertNull(ZippedGame.find(File(dir, "d.zip").apply { writeText("no zip") }, games))
    }

    @Test
    fun aGameLargerThanItsZipSaysIsRefused() {
        val game = assertNotNull(ZippedGame.find(zip("a.zip", "game.gba"), setOf("gba")))
        assertEquals("game.gba", game.unpacked(8) { it.readText() })
        assertFailsWith<IOException> { game.unpacked(7) { it.readText() } }
    }

    private val identifier =
        object : GameIdentifier {
            override val version = "1"

            override fun identify(
                path: String,
                platform: String?,
            ) = null
        }

    private fun scan(limit: Long = LibraryScanner.DEFAULT_HASH_LIMIT) =
        LibraryScanner(DefinitionLoader.loadAll(), identifier, limit)
            .also { scanner = it }
            .scan(listOf(dir), LibraryIndex(emptyList()))
            .games
            .map(scanner.reader::open)

    private lateinit var scanner: LibraryScanner

    @Test
    fun aZippedGameHasThePlatformAndHashesOfTheGameInIt() {
        val inner = FileHasher.hash(File(dir, "plain.txt").apply { writeText("A.gba") })
        zip("a.zip", "A.gba")
        zip("notes.zip", "a.txt")
        val game = scan().single()
        assertEquals("gba", game.platform)
        assertEquals(inner, game.hashes)
        val large = scan(limit = 1).single()
        assertNull(large.hashes)
        assertEquals(inner, scanner.reader.ensureHashes(large).hashes)
    }
}
