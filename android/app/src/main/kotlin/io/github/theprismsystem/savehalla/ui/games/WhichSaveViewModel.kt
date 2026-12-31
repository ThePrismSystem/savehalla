package io.github.theprismsystem.savehalla.ui.games

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.backup.CardSave
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.backup.ownersFor
import io.github.theprismsystem.savehalla.core.backup.withClaim
import io.github.theprismsystem.savehalla.core.games.Consoles
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The open "Which game is this save from?" question, if any, and the answer to it. */
class WhichSaveViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val current = MutableStateFlow<WhichSaveUiState?>(null)
    val state: StateFlow<WhichSaveUiState?> = current

    /** The saves of the opened row still to ask about. A game can have several on the card. */
    private var left = emptyList<CardSave>()

    fun open(row: StatusRow) {
        left = row.cardSaves
        next()
    }

    fun close() {
        left = emptyList()
        current.value = null
    }

    /** Keeps the answer and runs the sync again, which backs the save up as the game's. */
    fun answer(path: String?) {
        val save = current.value?.save ?: return
        next()
        viewModelScope.launch(Dispatchers.IO) {
            graph.records.update { it.withClaim(save, path) }
            SyncEmulatorWorker.enqueue(getApplication(), save.pkg)
        }
    }

    private fun next() {
        val save = left.firstOrNull()
        left = left.drop(1)
        if (save == null) {
            current.value = null
        } else {
            viewModelScope.launch(Dispatchers.IO) { current.value = build(save) }
        }
    }

    private fun build(save: CardSave): WhichSaveUiState {
        val records = graph.records.read()
        val catalog = graph.catalog.read().catalog()
        val answers = graph.answers.read()
        val games = records.ownersFor(save, graph.library.read().games)
        val has = records.cardClaims.firstOrNull { it.save == save }?.path
        return WhichSaveUiState(
            save,
            Consoles.nameOf(games.firstOrNull(), null),
            games.map {
                val rom = (Matcher { game -> game }.match(it, catalog, answers) as? MatchResult.Matched)?.rom
                SaveOwner(it.path, gameTitle(rom, it.path), it.path == has)
            },
        )
    }
}
