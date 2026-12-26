package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GameShelfTest : EmulatorSyncFixture() {
    private val scanner = LibraryScanner(listOf(dolphin), identifier)

    private fun listed(): LocalGame {
        library.write(scanner.scan(listOf(games), LibraryIndex(emptyList())))
        return library.read().games.single()
    }

    @Test
    fun whatAnotherEmulatorNotedMeanwhileStays() {
        val game = listed()
        val shelf = GameShelf(library, scanner.reader, dolphin)
        library.update { index -> index.copy(games = index.games.map { it.copy(savedIn = setOf("other")) }) }
        shelf.identify(game)
        shelf.save(pkg, setOf(game.path))
        val kept = library.read().games.single()
        assertEquals(setOf("other", pkg), kept.savedIn)
        assertEquals(gshe, kept.identity)
    }

    @Test
    fun whatWasReadOfAFileThatChangedSinceIsDropped() {
        val game = listed()
        val shelf = GameShelf(library, scanner.reader, dolphin)
        shelf.identify(game)
        library.update { index -> index.copy(games = index.games.map { it.copy(size = 99) }) }
        shelf.save()
        assertNull(
            library
                .read()
                .games
                .single()
                .identity,
        )
    }
}
