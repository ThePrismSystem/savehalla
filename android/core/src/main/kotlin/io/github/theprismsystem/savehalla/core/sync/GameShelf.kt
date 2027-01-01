package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.canPlay
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.library.GameReader
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.match.TitleKey
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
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
    private val reads = SharedReads(library, reader)

    /** The Switch updates and DLC among the files, by path. */
    private val addOns = mutableMapOf<String, LocalGame>()

    init {
        library.read().games.forEach(::noteAddOn)
        // Which of them stand in for a game is found again, as the game itself may be here by now.
        games -= addOns.keys
    }

    val all: List<LocalGame> get() = games.values.toList()

    /** The paths of the games called each [TitleKey]. The names don't change while a run reads the files. */
    private val titles by lazy { games.keys.groupBy { TitleKey.of(it.substringAfterLast('/')) } }

    fun titled(keys: Collection<String>): List<LocalGame> =
        keys.flatMap { titles[it].orEmpty() }.distinct().mapNotNull(games::get)

    /** The Switch updates and DLC here. They are no games, but know the ID of theirs. */
    val updatesAndDlc: List<LocalGame> get() = addOns.values.toList()

    /** Those of [updatesAndDlc] whose game no file here is known to be. */
    val withoutGame: List<LocalGame>
        get() {
            val here = games.values.map { it.titleId }.toSet()
            return updatesAndDlc.filter { it.titleId !in here }
        }

    fun isUnread(game: LocalGame): Boolean = reads.isUnread(game)

    /** Whether the emulator can play a RomM game. */
    val canPlay: (CatalogRom) -> Boolean = { definition.canPlay(TitleIds.of(it)) }

    /** [game] with its ID read. Null when that shows it's of another system. */
    fun identify(game: LocalGame): LocalGame? =
        keep(game, reads.identify(games[game.path] ?: game)).also { if (unsaved.size >= SAVE_EVERY) save() }

    /** [game] with its ID and, unless it's too large for now, its hashes. Null when it's of another system. */
    fun open(game: LocalGame): LocalGame? {
        val before = games[game.path] ?: game
        // Reading a whole file takes long enough to be worth keeping at once.
        return keep(before, reader.open(reads.identify(before))).also { if (before.hashes == null) save() }
    }

    private fun noteAddOn(file: LocalGame) {
        if (file.identity?.isAddOn == true && PlatformSlugs.anyOf(definition.platforms, file.platform)) {
            addOns[file.path] = file
        }
    }

    /** Keeps [read], what is known of [before] now. Null when that shows it's of another system. */
    fun keep(
        before: LocalGame,
        read: LocalGame,
    ): LocalGame? {
        if (read != before) unsaved[read.path] = read
        noteAddOn(read)
        if (definition.plays(read)) games[read.path] = read else games -= read.path
        return games[read.path]
    }

    /**
     * Writes what was read, and with [savedIn], that [pkg] has saves of just the games at these paths. RomM has
     * the saves of the ones that are [away], and this device has none.
     */
    fun save(
        pkg: String = "",
        savedIn: Set<String>? = null,
        away: Set<String> = emptySet(),
    ) {
        val ids =
            games.values
                .filter { !it.standsIn }
                .mapNotNull { it.identity?.titleId }
                .toSet()
        val now = { games: List<LocalGame> ->
            games.map { stored ->
                val game = marked(read(stored), pkg, savedIn, away)
                if (game.standsIn && game.titleId in ids) game.copy(standsIn = false) else game
            }
        }
        val known = library.read().games
        // Worked out again inside the update, as another emulator's sync may have noted something since.
        if (now(known) != known) library.update { it.copy(games = now(it.games)) }
        unsaved.clear()
        reads.saved()
    }

    /** [stored] with what this run read of it, unless the file has changed since. */
    private fun read(stored: LocalGame): LocalGame =
        unsaved[stored.path]
            ?.takeIf { it.size == stored.size && it.mtimeMs == stored.mtimeMs }
            // Another emulator's sync may have taken it for its game meanwhile.
            ?.let {
                it.copy(
                    savedIn = stored.savedIn,
                    onlyInRomm = stored.onlyInRomm,
                    standsIn = it.standsIn || stored.standsIn,
                    n64 = it.n64 ?: stored.n64,
                )
            }
            ?: stored

    private fun marked(
        game: LocalGame,
        pkg: String,
        savedIn: Set<String>?,
        away: Set<String>,
    ): LocalGame {
        if (savedIn == null) return game
        val here = game.savedIn.with(pkg, game.path in savedIn)
        val inRomm = game.onlyInRomm.with(pkg, game.path in away)
        return if (here == game.savedIn && inRomm == game.onlyInRomm) {
            game
        } else {
            game.copy(savedIn = here, onlyInRomm = inRomm)
        }
    }

    private fun Set<String>.with(
        pkg: String,
        has: Boolean,
    ) = if (has) this + pkg else this - pkg

    private companion object {
        /** How many IDs are read between two writes. */
        const val SAVE_EVERY = 20
    }
}
