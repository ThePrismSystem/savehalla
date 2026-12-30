package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class KeptHashesTest {
    private val dir: File = Files.createTempDirectory("hashes").toFile()
    private val library =
        JsonFileStore(File(dir, "library.json"), LibraryIndex.serializer()) { LibraryIndex(emptyList()) }
    private val identifier =
        object : GameIdentifier {
            override val version = "1"

            override fun identify(
                path: String,
                platform: String?,
            ): GameIdentity? = null
        }
    private val hashes = KeptHashes(library, LibraryScanner(emptyList(), identifier).reader)
    private val file = File(dir, "game.iso").apply { writeText("game") }
    private val game = LocalGame(file.path, 4, 1, "ps2", null, null)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun aHashIsKeptAndNotReadAgain() {
        library.update { it.copy(games = listOf(game, game.copy(path = "/other.iso"))) }
        val first = hashes.of(game)
        assertEquals(FileHasher.hash(file), first.hashes)
        assertEquals(listOf(first.hashes, null), library.read().games.map { it.hashes })
        file.delete()
        // Another emulator's sync has the game as it was before the hash.
        assertEquals(first, hashes.of(game))
        assertSame(first, hashes.of(first))
    }

    @Test
    fun aHashOfAnEarlierFileDoesNotCount() {
        val old = FileHashes("1", "2", "3")
        library.update { it.copy(games = listOf(game.copy(size = 9, hashes = old), game.copy(path = "/x"))) }
        assertEquals(FileHasher.hash(file), hashes.of(game).hashes)
        assertEquals(
            old,
            library
                .read()
                .games
                .first()
                .hashes,
        )
        library.update { it.copy(games = listOf(game.copy(mtimeMs = 9, hashes = old))) }
        assertEquals(FileHasher.hash(file), hashes.of(game).hashes)
    }

    @Test
    fun aFileThatIsGoneHasNoHash() {
        file.delete()
        assertNull(hashes.of(game).hashes)
        assertNull(hashes.of(game.copy(isFolder = true)).hashes)
    }

    @Test
    fun twoAtOnceReadTheFileOnce() {
        library.update { it.copy(games = listOf(game)) }
        val results = mutableListOf<FileHashes?>()
        List(
            4,
        ) { thread { hashes.of(game).hashes.let { synchronized(results) { results += it } } } }.forEach { it.join() }
        assertEquals(setOf<FileHashes?>(FileHasher.hash(file)), results.toSet())
    }
}
