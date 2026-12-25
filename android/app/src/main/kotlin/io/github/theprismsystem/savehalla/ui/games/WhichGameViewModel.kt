package io.github.theprismsystem.savehalla.ui.games

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.match.question
import io.github.theprismsystem.savehalla.core.romm.title
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The open "Which game is this?" question, if any, and the answer to it. */
class WhichGameViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val path = MutableStateFlow<String?>(null)

    val state: StateFlow<WhichGameUiState?> =
        path
            .map { it?.let(::build) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun open(game: String) {
        path.value = game
    }

    fun close() {
        path.value = null
    }

    /**
     * Keeps the answer, drops the question, and runs the emulator's sync again so its saves go to the
     * picked game. Picked over another file of the same game, this one takes the other's place.
     */
    fun answer(romId: Int?) {
        val game = path.value ?: return
        val shares = state.value?.sharesGame == true
        path.value = null
        viewModelScope.launch(Dispatchers.IO) {
            graph.answers.update { if (shares) it.insteadOfOthers(game, romId) else it.with(game, romId) }
            val pkg = graph.pending.read().emulatorOf(game)
            graph.pending.update { it.without(game) }
            pkg?.let { SyncEmulatorWorker.enqueue(getApplication(), it) }
        }
    }

    /** The question for [game], or null once it has an answer or matches nothing. */
    private fun build(game: String): WhichGameUiState? {
        val catalog = graph.catalog.read().catalog()
        val local =
            graph.library
                .read()
                .games
                .firstOrNull { it.path == game }
        val match = local?.let { Matcher { g -> g }.match(it, catalog, graph.answers.read()) }
        // A sync asks about a file with a single match when another file has saves for the same game.
        val asked = graph.pending.read().emulatorOf(game) != null
        val several = if (asked) match?.question() else match as? MatchResult.Several
        return several?.let {
            WhichGameUiState(
                game,
                game.substringAfterLast('/'),
                it.candidates.map { rom ->
                    Candidate(
                        rom.id,
                        rom.title,
                        catalog.platformName(rom.platformSlug) ?: rom.platformSlug,
                        (rom.regions + listOfNotNull(rom.revision)).joinToString(", ").ifEmpty { null },
                        rom.fsName,
                    )
                },
            )
        }
    }
}
