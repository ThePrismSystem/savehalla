package io.github.theprismsystem.savehalla.ui.share

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.work.ShareSavesWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.keepSeparate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The games whose emulators have different saves while the question about them is open, and its answers. */
class WhichSavesViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val current = MutableStateFlow<List<DifferentSaves>?>(null)
    val state: StateFlow<List<DifferentSaves>?> = current

    /** Opens the question for every game that waits for one. */
    fun open() {
        viewModelScope.launch(Dispatchers.IO) { current.value = build().ifEmpty { null } }
    }

    fun close() {
        current.value = null
    }

    /**
     * Keeps the save of the package [chosen] for each path, and copies it to the other emulators. A game without a
     * package keeps its different saves.
     */
    fun answer(chosen: Map<String, String?>) {
        val asked = current.value.orEmpty()
        close()
        graph.scope.launch {
            val (separate, same) = asked.partition { chosen[it.path] == null }
            separate.forEach { graph.keepSeparate(getApplication(), it.path) }
            same.forEach { game ->
                game.saves.firstOrNull { it.pkg == chosen[game.path] }?.let {
                    graph.shares.answer(game.path, it.pkg, it.hash, game.saves.map { save -> save.hash }.toSet())
                }
            }
            ShareSavesWorker.enqueue(getApplication())
        }
    }

    private fun build(): List<DifferentSaves> {
        val games =
            graph.library
                .read()
                .games
                .associateBy { it.path }
        return graph.shared
            .read()
            .openQuestions(graph.settings.read())
            .map { (path, question) ->
                val saves =
                    question.choices.map { (pkg, save) ->
                        SaveToChoose(pkg, graph.nameOf(pkg), save.hash, save.changedAtMs)
                    }
                DifferentSaves(path, titleOf(path, games[path]), saves.sortedByDescending { it.atMs ?: 0 })
            }.sortedBy { it.title.lowercase() }
    }

    private fun titleOf(
        path: String,
        game: LocalGame?,
    ): String {
        val match = game?.let { Matcher { it }.match(it, graph.statusCache.catalog(), graph.answers.read()) }
        return gameTitle((match as? MatchResult.Matched)?.rom, path)
    }
}
