package io.github.theprismsystem.savehalla.ui.update

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.update.AutoBlock
import io.github.theprismsystem.savehalla.core.update.Release
import io.github.theprismsystem.savehalla.core.update.UpdateState
import io.github.theprismsystem.savehalla.core.update.UpdateStep
import io.github.theprismsystem.savehalla.core.update.WhatsNew
import io.github.theprismsystem.savehalla.start.running
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.update.UpdateWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the update rows and screens show. */
data class UpdateUi(
    val version: String,
    val state: UpdateState = UpdateState(),
    val step: UpdateStep? = null,
    val auto: Boolean = false,
    val block: AutoBlock? = null,
    /** Android asks the player before it installs an update. */
    val asks: Boolean = false,
    /** The player opened the changelog of the new version. */
    val open: Boolean = false,
    /** Whether the root helper runs, for the screen after an update. Null while that isn't known. */
    val helperRunning: Boolean? = null,
    val nowMs: Long = 0,
) {
    val newest: Release? get() = state.newer.firstOrNull()

    /** A new version waits for the player, as automatic updates won't install it. */
    val ready: Boolean get() = newest != null && (!auto || block != null || state.waitsForPlayer)

    /** What the last automatic update changed, shown before anything else until it is closed. */
    val whatsNew: WhatsNew? get() = state.whatsNew
}

/** The updates of SaveHalla: the check, the changelog before an update, and what's new after one. */
class UpdateViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val updates get() = graph.updates
    private val changes = MutableStateFlow(0)
    private val open = MutableStateFlow(false)

    /** The step comes apart from the rest: a download changes it many times a second. */
    private val step = MutableStateFlow<UpdateStep?>(null)

    val state: StateFlow<UpdateUi?> =
        combine(tickEvery(TICK_MS), changes) { _, _ -> build() }
            .combine(open) { state, open -> state.copy(open = open && state.newest != null) }
            .combine(step) { state, step -> state.copy(step = step) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            updates.updater.started()
            changes.update { it + 1 }
            updates.updater.step.collect {
                step.value = it
                if (it == null) changes.update { count -> count + 1 }
            }
        }
    }

    private suspend fun build(): UpdateUi {
        val settings = graph.settings.read()
        val state = updates.updater.read()
        return UpdateUi(
            updates.installed.name,
            state,
            auto = settings.autoUpdate,
            block = updates.block(settings),
            asks = updates.asks,
            helperRunning = if (state.whatsNew == null) null else graph.launcher(viewModelScope).running() != null,
            nowMs = System.currentTimeMillis(),
        )
    }

    fun check() {
        graph.scope.launch { updates.updater.check() }
    }

    fun open() {
        open.value = true
    }

    fun later() {
        open.value = false
    }

    /** Installs the newest version, once nothing writes a save. Android first asks for the permission it needs. */
    fun install() {
        if (step.value != null) return
        if (!updates.mayInstall) return askPermission()
        graph.scope.launch {
            updates.updater.install(automatic = false) { handOver -> graph.locks.allIdleWithin(IDLE_MS, handOver) }
        }
    }

    fun closeWhatsNew() {
        viewModelScope.launch(Dispatchers.IO) {
            updates.updater.seen()
            changes.update { it + 1 }
        }
    }

    fun auto(on: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val now: Settings = graph.settings.update { it.copy(autoUpdate = on) }
            val app = getApplication<Application>()
            if (now.autoUpdate) UpdateWorker.enqueueInstall(app) else UpdateWorker.cancelInstall(app)
            changes.update { it + 1 }
        }
        if (on && !updates.mayInstall) askPermission()
    }

    private fun askPermission() {
        val app = getApplication<Application>()
        app.startActivity(
            Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.fromParts("package", app.packageName, null),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private companion object {
        const val TICK_MS = 10_000L
        const val STOP_MS = 5_000L

        /** How long an update by hand waits for a sync or an upload to end. */
        const val IDLE_MS = 10_000L
    }
}
