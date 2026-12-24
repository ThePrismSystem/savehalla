package io.github.theprismsystem.savehalla.ui.conflict

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommException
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
 * device; [rommMs] and [rommDevice], when and where RomM's copy was saved, where known. [lastError]
 * is why the game's last sync failed, such as a choice that couldn't be carried out.
 */
data class ConflictUiState(
    val key: String,
    val title: String,
    val slot: Int?,
    val hereMs: Long?,
    val rommMs: Long?,
    val rommDevice: String?,
    val lastError: String? = null,
)

/** The open "Both saves changed" choice, if any, and the answer to it. */
class ConflictViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val key = MutableStateFlow<String?>(null)

    /** The choice as the records have it, then with the name of the device RomM's save came from. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ConflictUiState?> =
        key
            .transformLatest { open ->
                val conflict = open?.let { graph.records.read().conflicts[it] }
                val shown = conflict?.let { build(it) }
                emit(shown)
                val name = conflict?.remoteDevice?.let { deviceName(it) }
                if (shown != null && name != null) emit(shown.copy(rommDevice = name))
            }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun open(conflict: String) {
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
        val records = graph.records.read()
        val rom =
            graph.catalog
                .read()
                .let { RommCatalog(it.roms, it.platforms) }
                .byId(conflict.romId)
        return ConflictUiState(
            conflict.key,
            rom?.let { it.name ?: it.fsName } ?: conflict.path.substringAfterLast('/').substringBeforeLast('.'),
            conflict.slot,
            conflict.localChangedAtMs,
            conflict.remoteUpdatedAt?.let(RommTime::epochMs),
            null,
            records.game(conflict.pkg, conflict.path)?.lastError,
        )
    }

    private suspend fun deviceName(id: String): String? =
        try {
            graph.romm()?.sync?.deviceName(id)
        } catch (_: RommException) {
            null
        }
}
