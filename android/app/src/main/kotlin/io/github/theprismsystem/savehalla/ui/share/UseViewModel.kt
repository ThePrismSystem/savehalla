package io.github.theprismsystem.savehalla.ui.share

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.ShareTarget
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Copies the save of the game the player opened to other emulators, once or each time it changes. */
class UseViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val current = MutableStateFlow<UseUiState?>(null)
    val state: StateFlow<UseUiState?> = current
    private var opened: Opened? = null

    /** The game at [path], with the save it has in [pkg]. */
    private class Opened(
        val path: String,
        val pkg: String,
    )

    fun open(row: StatusRow) {
        val game = Opened(row.path, row.pkg ?: return)
        opened = game
        current.value = null
        viewModelScope.launch(Dispatchers.IO) { show(game) { build(game) } }
    }

    fun close() {
        opened = null
        current.value = null
    }

    fun copy(to: List<String>) {
        val game = opened ?: return
        work(game) {
            val outcomes = graph.shares.copy(game.path, game.pkg, to)
            val now = build(game)
            now?.copy(rows = now.rows.map { it.after(outcomes[it.pkg]) })
        }
    }

    /** Keeps the saves the same, or stops that. [onAsk] opens the question when the emulators have different saves. */
    fun keepSame(
        on: Boolean,
        onAsk: () -> Unit,
    ) {
        val game = opened ?: return
        work(game) {
            if (!on) {
                stop(game)
            } else if (graph.shares.keepSame(game.path, game.pkg)) {
                onAsk()
            }
            build(game)
        }
    }

    /** Each emulator goes back to its own saves in RomM, so what it has now goes up as its own. */
    private suspend fun stop(game: Opened) {
        val had = graph.shares.targets().playing(game.path, game.pkg)
        val settings = graph.settings.update { it.copy(sameSaves = it.sameSaves.with(game.path, false)) }
        graph.shares.run(game.pkg)
        had.filter(settings::backsUp).forEach { SyncEmulatorWorker.enqueue(getApplication(), it, check = true) }
    }

    /** Runs [how] in the app's own scope, as leaving the page must not stop a copy between two files. */
    private fun work(
        game: Opened,
        how: suspend () -> UseUiState?,
    ) {
        current.update { it?.copy(working = true) }
        graph.scope.launch { show(game, how) }
    }

    private suspend fun show(
        game: Opened,
        how: suspend () -> UseUiState?,
    ) {
        val next = how()
        // On the main thread, where the page opens and closes: it may show another game by now.
        withContext(Dispatchers.Main) { if (opened === game) current.value = next }
    }

    /** The time of a save that a copy replaced says nothing any more. */
    private fun UseRow.after(outcome: CopyOutcome?): UseRow =
        if (outcome == CopyOutcome.Copied) {
            copy(outcome = outcome, has = ShareTarget.Has.SAME_SAVE, atMs = null)
        } else {
            copy(outcome = outcome)
        }

    private fun build(of: Opened): UseUiState? {
        val games = graph.library.read().games
        val game = games.firstOrNull { it.path == of.path } ?: return null
        val targets = graph.shares.targets()
        val rows =
            targets.of(game, of.pkg).map {
                val atMs = if (it.has == ShareTarget.Has.OWN_SAVE) targets.changedAtMs(of.path, it.pkg) else null
                UseRow(it.pkg, graph.nameOf(it.pkg), it.has, atMs)
            }
        val same =
            graph.settings
                .read()
                .sameSaves
                .keeps(of.path)
        return UseUiState(
            graph.nameOf(of.pkg),
            targets.changedAtMs(of.path, of.pkg),
            rows.sortedBy { it.name.lowercase() },
            same,
        )
    }
}
