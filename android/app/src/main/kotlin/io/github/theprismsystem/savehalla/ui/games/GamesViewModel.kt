package io.github.theprismsystem.savehalla.ui.games

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.leftOutOf
import io.github.theprismsystem.savehalla.core.backup.withoutCore
import io.github.theprismsystem.savehalla.core.games.GameFilter
import io.github.theprismsystem.savehalla.core.games.GameList
import io.github.theprismsystem.savehalla.core.games.RowNotes
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The games with saves and each one's match, matched again from the stores without hashing. */
class GamesViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val filter = MutableStateFlow(GameFilter.ALL)
    private val ticks = tickEvery(TICK_MS)

    /** Every game, whatever the filter. Matching them takes a while, so it waits until something changed. */
    private val games =
        ticks
            .map { Stores.of(graph) }
            .distinctUntilChanged()
            .map(::build)

    val state: StateFlow<GamesUiState?> =
        combine(filter, games) { filter, all ->
            all.copy(filter = filter, rows = GameList.filtered(all.rows, filter))
        }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    fun filter(value: GameFilter) {
        filter.value = value
    }

    /** What the list is made of. A store gives the same object until it's written, so comparing these is quick. */
    private class Stores(
        val records: SyncRecords,
        val library: LibraryIndex,
        val catalog: CatalogCache,
        val answers: MatchAnswers,
        val settings: Settings,
        val uploads: UploadRecords,
    ) {
        private val all = listOf(records, library, catalog, answers, settings, uploads)

        override fun equals(other: Any?) = other is Stores && all.zip(other.all).all { (a, b) -> a === b }

        override fun hashCode() = System.identityHashCode(records)

        companion object {
            fun of(graph: SyncGraph) =
                Stores(
                    graph.records.read(),
                    graph.library.read(),
                    graph.catalog.read(),
                    graph.answers.read(),
                    graph.settings.read(),
                    graph.uploads.read(),
                )
        }
    }

    private fun build(from: Stores): GamesUiState {
        val games = from.library.withSaves(from.records)
        val catalog = from.catalog.catalog()
        val matcher = Matcher { it }
        // Before RomM's games are read every game would look missing from RomM, so none shows a match.
        val matches =
            if (catalog.size == 0) {
                emptyMap()
            } else {
                games.associate { it.path to matcher.match(it, catalog, from.answers) }
            }
        val watched = from.settings.watched
        val names = GameList.emulatorNames(graph.definitions, watched)
        val titleIds = games.filter { it.titleId.isNotEmpty() }.associate { it.path to it.titleId }
        val notes = RowNotes(from.records.withoutCore(), from.uploads, from.records.leftOutOf(watched))
        return GamesUiState(
            GameFilter.ALL,
            GameList.rows(games, matches, names, notes),
            titleIds,
            rommRead = catalog.size > 0,
        )
    }

    private companion object {
        const val TICK_MS = 10_000L
        const val STOP_MS = 5_000L
    }
}
