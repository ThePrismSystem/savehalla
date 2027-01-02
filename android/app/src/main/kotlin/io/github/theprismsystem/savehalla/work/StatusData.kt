package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.askingFor
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.games.GameList
import io.github.theprismsystem.savehalla.core.games.GameRow
import io.github.theprismsystem.savehalla.core.games.RowNotes
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.retroarch.isFor
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.StatusRows
import io.github.theprismsystem.savehalla.core.status.SyncActivity
import io.github.theprismsystem.savehalla.core.status.conflictsOutside
import io.github.theprismsystem.savehalla.core.status.consoleIn
import io.github.theprismsystem.savehalla.core.store.Remembered

/** Every game with a save: the questions in [needs], and the other [games]. */
@DeviceOnly
class StatusData(
    val needs: List<StatusRow>,
    val games: List<StatusRow>,
    val catalog: RommCatalog,
) {
    /** How many games the headline says aren't backed up, which are those the list shows for it. */
    val notBackedUp: Int get() = games.filter { it.kind.notBackedUp }.distinctBy { it.path }.size
}

/**
 * What Status makes from the stores alone. The screen and the notification ask every few seconds, and a large
 * library takes a while, so each part is only made again once a store it's from changed.
 */
@DeviceOnly
class StatusCache(
    private val graph: SyncGraph,
) {
    private val lastCatalog = Remembered<RommCatalog>()
    private val lastGames = Remembered<List<GameRow>>()
    private val lastCount = Remembered<Int>()

    fun catalog(): RommCatalog {
        val cache = graph.catalog.read()
        return lastCatalog.from(listOf(cache)) { cache.catalog() }
    }

    /** How many games aren't backed up, whatever syncs now. */
    fun notBackedUp(): Int = lastCount.from(stores() + graph.pending.read()) { graph.statusData().notBackedUp }

    /** The games with saves and each one's match, without hashing. */
    fun games(): List<GameRow> =
        lastGames.from(stores()) {
            val records = graph.records.read()
            val games = graph.library.read().withSaves(records)
            val answers = graph.answers.read()
            val settings = graph.settings.read()
            val catalog = catalog()
            val matcher = Matcher { it }
            // Before RomM's games are read every game would look missing from RomM.
            val matches =
                if (catalog.size == 0) {
                    emptyMap()
                } else {
                    games.associate { it.path to matcher.match(it, catalog, answers) }
                }
            val targets = graph.shares.targets()
            val names = GameList.emulatorNames(graph.definitions, settings.watched)
            GameList.rows(
                games,
                matches,
                names,
                RowNotes(
                    records,
                    settings.watched,
                    graph.uploads.read(),
                    graph.shared.read(),
                    { game, pkg -> targets.of(game, pkg).isNotEmpty() },
                    graph::nameOf,
                ),
            )
        }

    private fun stores(): List<Any> =
        listOf(
            graph.records.read(),
            graph.library.read(),
            graph.catalog.read(),
            graph.answers.read(),
            graph.settings.read(),
            graph.uploads.read(),
            graph.shared.read(),
        )
}

/** What the Status screen lists and counts, with [activity] for what the stores don't hold. */
@DeviceOnly
fun SyncGraph.statusData(activity: SyncActivity = SyncActivity()): StatusData {
    val settings = settings.read()
    val all = records.read()
    val records = all.askingFor(settings.watched)
    val catalog = statusCache.catalog()
    val asking =
        pending
            .read()
            .askingFor(settings.watched)
            .byEmulator
            .flatMap { (pkg, paths) -> paths.map { it to pkg } }
            .toMap()
    val library = library.read().games.associateBy { it.path }
    val apart = shared.read().openQuestions(settings)
    val matches =
        StatusRows
            .matches(records, asking.keys.mapNotNull(library::get), catalog, answers.read())
            .filterValues { catalog.size > 0 || it != MatchResult.NotInRomm }
    val (asks, others) =
        StatusRows.from(
            records,
            matches,
            activity.copy(unasked = all.conflictsOutside(settings.watched)),
            asking,
            ::nameOf,
        )
    val (needs, synced) =
        listOf(StatusRows.apart(apart, matches, ::nameOf) + asks, others).map { rows ->
            rows.map { row ->
                val rom = (matches[row.path] as? MatchResult.Matched)?.rom
                val game = library[row.path]
                val perCore = row.pkg?.let(definitions::forPackage)?.perCore == true
                row.copy(
                    console = row.consoleIn(library.values, rom),
                    coreAnswered = perCore && game != null && settings.coreAnswers.isFor(game),
                )
            }
        }
    return StatusData(needs, StatusRows.all(synced, needs, statusCache.games()), catalog)
}

/** The RomM game of [game], without hashing its file. A screen can't wait for that. */
@DeviceOnly
internal fun SyncGraph.matchOf(game: LocalGame): MatchResult =
    Matcher { it }.match(game, statusCache.catalog(), answers.read())

/** The one RomM game that [game] matches, as [matchOf] finds it. */
@DeviceOnly
internal fun SyncGraph.romOf(game: LocalGame): CatalogRom? = (matchOf(game) as? MatchResult.Matched)?.rom
