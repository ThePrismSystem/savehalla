package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * Hashes large files one at a time and keeps each hash in the [library] as soon as it's read. So a file two
 * emulators need, or a sync and the game uploads, is read once.
 */
class KeptHashes(
    private val library: JsonFileStore<LibraryIndex>,
    private val reader: GameReader,
) {
    /** [game] with its hashes. Without them if the file can't be read. */
    fun of(game: LocalGame): LocalGame {
        if (game.hashes != null || game.isFolder) return game
        return synchronized(oneFile) {
            val kept =
                library
                    .read()
                    .games
                    .firstOrNull { it.path == game.path && it.isSameFileAs(game) }
                    ?.hashes
            if (kept != null) game.copy(hashes = kept) else reader.ensureHashes(game).also(::keep)
        }
    }

    private fun keep(read: LocalGame) {
        if (read.hashes == null) return
        library.update { index ->
            index.copy(
                games =
                    index.games.map {
                        if (it.path == read.path && it.isSameFileAs(read)) it.copy(hashes = read.hashes) else it
                    },
            )
        }
    }

    private companion object {
        val oneFile = Any()
    }
}

private fun LocalGame.isSameFileAs(other: LocalGame) = size == other.size && mtimeMs == other.mtimeMs
