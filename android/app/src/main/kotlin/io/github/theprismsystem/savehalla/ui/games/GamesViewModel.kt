package io.github.theprismsystem.savehalla.ui.games

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.backup.leftOutOf
import io.github.theprismsystem.savehalla.core.backup.withoutCore
import io.github.theprismsystem.savehalla.core.games.GameFilter
import io.github.theprismsystem.savehalla.core.games.GameList
import io.github.theprismsystem.savehalla.core.games.RowNotes
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** The games with saves and each one's match, matched again from the stores without hashing. */
class GamesViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val filter = MutableStateFlow(GameFilter.ALL)
    private val ticks = tickEvery(TICK_MS)

    val state: StateFlow<GamesUiState?> =
        combine(filter, ticks) { filter, _ -> build(filter) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    fun filter(value: GameFilter) {
        filter.value = value
    }

    private fun build(filter: GameFilter): GamesUiState {
        val records = graph.records.read()
        val games = graph.library.read().withSaves(records)
        val catalog = graph.catalog.read().catalog()
        val answers = graph.answers.read()
        val matcher = Matcher { it }
        // Before RomM's games are read every game would look missing from RomM, so none shows a match.
        val matches =
            if (catalog.size ==
                0
            ) {
                emptyMap()
            } else {
                games.associate { it.path to matcher.match(it, catalog, answers) }
            }
        val names = GameList.emulatorNames(graph.definitions, graph.settings.read().watched)
        val titleIds =
            games
                .mapNotNull { game ->
                    game.identity?.titleId?.takeIf { it.isNotEmpty() }?.let {
                        game.path to
                            it
                    }
                }.toMap()
        val notes =
            RowNotes(records.withoutCore(), graph.uploads.read(), records.leftOutOf(graph.settings.read().watched))
        return GamesUiState(
            filter,
            GameList.rows(games, matches, filter, names, notes),
            titleIds,
            rommRead = catalog.size > 0,
        )
    }

    private companion object {
        const val TICK_MS = 10_000L
        const val STOP_MS = 5_000L
    }
}
