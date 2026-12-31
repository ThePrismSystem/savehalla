package io.github.theprismsystem.savehalla.ui.conflict

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.Conflicts
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * A save, or the state in [slot], that changed on both sides. [hereMs] is when it changed on this
 * device, in [emulator]. When SaveHalla knows when RomM's copy was played, [rommMs] is that time and
 * [rommEmulator] the emulator, on [rommDevice] unless it was this one. Else [rommMs] and [rommDevice] are when
 * and from where it was uploaded, where known.
 */
data class ConflictUiState(
    val conflict: Conflict,
    val title: String,
    val slot: Int?,
    val hereMs: Long?,
    val rommMs: Long?,
    val rommDevice: String?,
    val emulator: String,
    val rommEmulator: String? = null,
    /** The copy of a replaced save stays for good, not for 30 days. */
    val keepsBackups: Boolean = false,
) {
    val key: ConflictKey get() = conflict.key
}

/** The open "Both saves changed" choice, if any, and the answer to it. */
class ConflictViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val key = MutableStateFlow<ConflictKey?>(null)

    /** The choice as the records have it. A sync can change what it is about while it's open. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ConflictUiState?> =
        key
            .flatMapLatest { open ->
                if (open == null) flowOf(null) else tickEvery(REFRESH_MS).map { graph.records.read().conflicts[open] }
            }.distinctUntilChanged()
            .map { it?.let(::build) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun open(conflict: ConflictKey) {
        key.value = conflict
    }

    fun close() {
        key.value = null
    }

    /**
     * Keeps the choice and runs the emulator's sync, which acts on it. When a sync changed the question
     * after the player saw it, the new one stays open instead.
     */
    fun answer(choice: Choice) {
        val shown = state.value?.conflict ?: return
        viewModelScope.launch(Dispatchers.IO) {
            var taken = false
            graph.records.update { all ->
                val answered = Conflicts.answer(all, shown, choice)
                taken = answered != null
                answered ?: all
            }
            if (taken) {
                key.compareAndSet(shown.key, null)
                SyncEmulatorWorker.enqueue(getApplication(), shown.pkg)
            }
        }
    }

    private fun build(conflict: Conflict): ConflictUiState {
        val rom =
            graph.catalog
                .read()
                .catalog()
                .byId(conflict.romId)
        val played =
            Conflicts
                .playedHere(graph.records.read(), conflict.romId, conflict.remoteUpdatedAt, conflict.pkg)
                .takeIf { conflict.statePath == null }
        return ConflictUiState(
            conflict,
            gameTitle(rom, conflict.path),
            conflict.slot,
            conflict.localChangedAtMs,
            played?.atMs ?: conflict.remotePlayedAtMs ?: conflict.remoteUpdatedAt?.let(RommTime::epochMs),
            conflict.remoteDeviceName.takeIf { played == null },
            graph.nameOf(conflict.pkg),
            played?.let { graph.nameOf(it.pkg) } ?: conflict.remoteEmulator,
            graph.settings.read().keepBackups,
        )
    }

    private companion object {
        const val REFRESH_MS = 1_000L
    }
}
