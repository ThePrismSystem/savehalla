package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameKeysTest {
    private val dir: File = Files.createTempDirectory("keys").toFile()
    private val key = "0f".repeat(32)
    private val keys = GameKeys()
    private var opened = 0

    /** Knows a game only with the key, as sigil does an encrypted one. */
    private val identifier =
        object : GameIdentifier {
            override val version = "1"

            override fun identify(
                path: String,
                platform: String?,
            ): GameIdentity? {
                opened++
                return keys.header
                    ?.takeIf {
                        path.endsWith(
                            "/known.nsp",
                        )
                    }?.let { GameIdentity("switch", "ID", "ID", "ID", 0) }
            }
        }
    private val reader = LibraryScanner(DefinitionLoader.loadAll(), identifier, keys = keys).reader

    private fun game(
        name: String,
        platform: String = "switch",
    ): LocalGame {
        val file = File(dir, name).also { it.writeText("data") }
        return LocalGame(file.path, 4, file.lastModified(), platform, null, null)
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun onlyTheHeaderKeyIsTaken() {
        keys.offer("master_key_00 = ${"a".repeat(32)}\n  header_key=$key \nother = 1\n")
        assertEquals("header_key = $key", keys.header)
        keys.offer(null)
        keys.offer("header_key = short")
        keys.offer("header_key_source = $key")
        assertEquals("header_key = $key", keys.header)
    }

    @Test
    fun withoutAKeyNothingIsReadAgain() {
        assertFalse(keys.mayOpen("switch"))
        val read = reader.identify(game("known.nsp"))
        assertNull(read.identity)
        assertFalse(reader.isUnread(read))
    }

    @Test
    fun aGameWithoutAnIdIsReadOnceMoreWithTheKey() {
        val known = reader.identify(game("known.nsp"))
        val strange = reader.identify(game("strange.nsp"))
        val disc = reader.identify(game("disc.iso", "ps2"))
        keys.offer("header_key = $key")
        opened = 0
        assertTrue(reader.isUnread(known) && reader.isUnread(strange))
        assertFalse(reader.isUnread(disc))
        assertFalse(keys.mayOpen(null))
        assertEquals("ID", reader.identify(known).identity?.titleId)
        val tried = reader.identify(strange)
        assertTrue(tried.triedKey)
        assertEquals(2, opened)
        assertEquals(tried, reader.identify(tried))
        assertEquals(2, opened)
    }
}
