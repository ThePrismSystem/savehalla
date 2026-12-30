package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.GameReader
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.TitleKey
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/** One emulator's games while a run looks for those with saves. What it reads of a file is kept, so it's read once. */
internal class GameShelf(
    private val library: JsonFileStore<LibraryIndex>,
    private val reader: GameReader,
    private val definition: EmulatorDefinition,
) {
    private val games =
        library
            .read()
            .games
            .filter(definition::plays)
            .associateByTo(LinkedHashMap()) { it.path }
    private val unsaved = mutableMapOf<String, LocalGame>()

    /** The Switch updates and DLC among the files, which are no games but know the ID of theirs. */
    private val addOns =
        mutableMapOf<String, GameIdentity>().also { all ->
            library.read().games.forEach { all.note(it) }
        }

    val all: List<LocalGame> get() = games.values.toList()

    /** The paths of the games called each [TitleKey]. The names don't change while a run reads the files. */
    private val titles by lazy { games.keys.groupBy { TitleKey.of(it.substringAfterLast('/')) } }

    fun titled(keys: Collection<String>): List<LocalGame> =
        keys.flatMap { titles[it].orEmpty() }.distinct().mapNotNull(games::get)

    /** The IDs of the games that the updates and DLC here are for, by the [TitleKey] of their names. */
    fun idsOfAddOns(): List<Pair<String, String>> =
        addOns.map { (path, game) -> TitleKey.ofRelease(path.substringAfterLast('/')) to game.titleId }

    fun isUnread(game: LocalGame): Boolean = game.identifiedBy != reader.version && !game.isFolder

    /** [game] with its ID read. Null when that shows it's of another system. */
    fun identify(game: LocalGame): LocalGame? =
        keep(game, reader.identify(games[game.path] ?: game)).also { if (unsaved.size >= SAVE_EVERY) save() }

    /** [game] with its ID and, unless it's too large for now, its hashes. Null when it's of another system. */
    fun open(game: LocalGame): LocalGame? {
        val before = games[game.path] ?: game
        // Reading a whole file takes long enough to be worth keeping at once.
        return keep(before, reader.open(before)).also { if (before.hashes == null) save() }
    }

    /** [game] as [identity] says it is, when its file couldn't tell. */
    fun name(
        game: LocalGame,
        identity: GameIdentity,
    ): LocalGame? = keep(game, game.copy(identity = identity, identifiedBy = reader.version))

    private fun keep(
        before: LocalGame,
        read: LocalGame,
    ): LocalGame? {
        if (read != before) unsaved[read.path] = read
        addOns.note(read)
        if (definition.plays(read)) games[read.path] = read else games -= read.path
        return games[read.path]
    }

    /** Writes what was read, and with [savedIn], that [pkg] has saves of just the games at these paths. */
    fun save(
        pkg: String = "",
        savedIn: Set<String>? = null,
    ) {
        val now = { games: List<LocalGame> -> games.map { marked(read(it), pkg, savedIn) } }
        val known = library.read().games
        // Worked out again inside the update, as another emulator's sync may have noted something since.
        if (now(known) != known) library.update { it.copy(games = now(it.games)) }
        unsaved.clear()
    }

    /** [stored] with what this run read of it, unless the file has changed since. */
    private fun read(stored: LocalGame): LocalGame =
        unsaved[stored.path]
            ?.takeIf { it.size == stored.size && it.mtimeMs == stored.mtimeMs }
            ?.copy(savedIn = stored.savedIn)
            ?: stored

    private fun marked(
        game: LocalGame,
        pkg: String,
        savedIn: Set<String>?,
    ): LocalGame =
        when {
            savedIn == null || (game.path in savedIn) == (pkg in game.savedIn) -> game
            game.path in savedIn -> game.copy(savedIn = game.savedIn + pkg)
            else -> game.copy(savedIn = game.savedIn - pkg)
        }

    private companion object {
        /** How many IDs are read between two writes. */
        const val SAVE_EVERY = 20
    }
}

/** Notes [file]'s ID if it's an update or DLC. */
private fun MutableMap<String, GameIdentity>.note(file: LocalGame) {
    file.identity?.takeIf { it.isAddOn }?.let { put(file.path, it) }
}
