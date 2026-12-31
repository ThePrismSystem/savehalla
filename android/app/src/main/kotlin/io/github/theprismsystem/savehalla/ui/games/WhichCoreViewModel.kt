package io.github.theprismsystem.savehalla.ui.games

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.retroarch.withCore
import io.github.theprismsystem.savehalla.core.retroarch.withoutCore
import io.github.theprismsystem.savehalla.core.retroarch.withoutCoreQuestion
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The open "Which core do you use for this game?" question, if any, and the answer to it. */
class WhichCoreViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val current = MutableStateFlow<WhichCoreUiState?>(null)
    val state: StateFlow<WhichCoreUiState?> = current

    fun open(row: StatusRow) {
        val key = GameKey(row.pkg ?: return, row.path)
        viewModelScope.launch(Dispatchers.IO) {
            val choices = graph.records.read().coreQuestions[key] ?: return@launch
            current.value = WhichCoreUiState(key, row.title, row.console, choices)
        }
    }

    /** Forgets the answer that the game of [row] goes by, and syncs again, which asks once more. */
    fun forget(row: StatusRow) {
        viewModelScope.launch(Dispatchers.IO) {
            val game =
                graph.library
                    .read()
                    .games
                    .firstOrNull { it.path == row.path } ?: return@launch
            graph.settings.update { it.withoutCore(game) }
            row.pkg?.let { SyncEmulatorWorker.enqueue(getApplication(), it) }
        }
    }

    fun close() {
        current.value = null
    }

    /** Keeps the answer and runs the sync again, which now knows where the game's saves are. */
    fun answer(
        core: String,
        forSystem: Boolean,
    ) {
        val key = current.value?.key ?: return
        current.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val games = graph.library.read().games
            val system = games.firstOrNull { it.path == key.path }?.platform.takeIf { forSystem }
            val alike = games.filter { system != null && it.platform == system }.map { it.path }.toSet()
            graph.settings.update { it.withCore(key, core, system) }
            graph.records.update { it.withoutCoreQuestion(key, alike) }
            SyncEmulatorWorker.enqueue(getApplication(), key.pkg)
        }
    }
}
