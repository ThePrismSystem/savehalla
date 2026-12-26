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
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/**
 * A save, or the state in [slot], that changed on both sides. [hereMs] is when it changed on this
 * device. [rommMs] and [rommDevice] are when and where RomM's copy was saved, where known.
 */
data class ConflictUiState(
    val key: ConflictKey,
    val title: String,
    val slot: Int?,
    val hereMs: Long?,
    val rommMs: Long?,
    val rommDevice: String?,
)

/** The open "Both saves changed" choice, if any, and the answer to it. */
class ConflictViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val key = MutableStateFlow<ConflictKey?>(null)

    /** The choice as the records have it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ConflictUiState?> =
        key
            .transformLatest { open ->
                emit(open?.let { graph.records.read().conflicts[it] }?.let { build(it) })
            }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun open(conflict: ConflictKey) {
        key.value = conflict
    }

    fun close() {
        key.value = null
    }

    /** Keeps the choice and runs the emulator's sync, which acts on it. */
    fun answer(choice: Choice) {
        val open = key.value ?: return
        key.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val pkg =
                graph.records
                    .read()
                    .conflicts[open]
                    ?.pkg
            graph.records.update { Conflicts.answer(it, open, choice) }
            pkg?.let { SyncEmulatorWorker.enqueue(getApplication(), it) }
        }
    }

    private fun build(conflict: Conflict): ConflictUiState {
        val rom =
            graph.catalog
                .read()
                .catalog()
                .byId(conflict.romId)
        return ConflictUiState(
            conflict.key,
            gameTitle(rom, conflict.path),
            conflict.slot,
            conflict.localChangedAtMs,
            conflict.remoteUpdatedAt?.let(RommTime::epochMs),
            conflict.remoteDeviceName,
        )
    }
}
