package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.GameReader
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.util.concurrent.ConcurrentHashMap

/** Reads the IDs of game files, each once for all emulators of its system whose syncs run at one time. */
internal class SharedReads(
    private val library: JsonFileStore<LibraryIndex>,
    private val reader: GameReader,
) {
    private val mine = mutableSetOf<Read>()

    fun isUnread(game: LocalGame): Boolean = reader.isUnread(game)

    /** [game] with its ID read. When another emulator's sync reads that file now or just did, this uses its result. */
    fun identify(game: LocalGame): LocalGame {
        if (!isUnread(game)) return game
        val file = Read(library, reader.version, game.path, game.size, game.mtimeMs)
        val read = READS.computeIfAbsent(file) { lazy { stored(game) ?: reader.identify(game) } }.value
        // A file without an ID may have one at the next try.
        if (read.identity == null) READS.remove(file) else mine += file
        return read.copy(
            savedIn = game.savedIn,
            onlyInRomm = game.onlyInRomm,
            standsIn = game.standsIn,
            hashes = read.hashes ?: game.hashes,
        )
    }

    /** The library has what [identify] read by now. */
    fun saved() {
        READS -= mine
        mine.clear()
    }

    /** What the library knows of [game]'s file by now, if this version has read it. */
    private fun stored(game: LocalGame): LocalGame? =
        library.read().games.firstOrNull {
            it.path == game.path && it.size == game.size && it.mtimeMs == game.mtimeMs && !isUnread(it)
        }

    /** A file as it was when [version] read it for [library]. */
    private data class Read(
        val library: JsonFileStore<LibraryIndex>,
        val version: String,
        val path: String,
        val size: Long,
        val mtimeMs: Long,
    )

    private companion object {
        /** What syncs read now, or read and haven't saved yet. */
        val READS = ConcurrentHashMap<Read, Lazy<LocalGame>>()
    }
}
