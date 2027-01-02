package io.github.theprismsystem.savehalla.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.settings.watchRequest
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.GameFolders
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.running
import io.github.theprismsystem.savehalla.ui.setup.DataPicker
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.noteStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The settings, the helper's state and the day's uploads. Each change is written at once. */
class SettingsViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val changes = MutableStateFlow(0)
    private val folderError = MutableStateFlow(false)
    private val ticks = tickEvery(TICK_MS)

    /** The folder for SaveHalla's data. Whatever data is in a new one makes way. */
    val data = DataPicker(graph, viewModelScope, offersRestore = false) { changes.update { it + 1 } }

    val state: StateFlow<SettingsUiState?> =
        combine(ticks, changes, folderError) { _, _, error ->
            data.refresh()
            build().copy(folderError = error)
        }.combine(data.state) { state, data -> state.copy(data = data) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    private suspend fun build(): SettingsUiState {
        val settings = graph.settings.read()
        val hello = graph.launcher(viewModelScope).running()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val uploads =
            graph.records.read().games.values.count { record ->
                record.uploadedAtMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today } == true
            }
        val server =
            settings.account
                .takeUnless { it is Account.SignedOut }
                ?.server
                ?.let { URI(it).host ?: it }
        return SettingsUiState(
            settings,
            server,
            HelperCardState(hello != null, hello?.starter, hello?.startedAtMs, graph.helperProblem.value),
            uploads,
            graph.times
                .read()
                .catalogMs
                .takeIf { it > 0 },
            System.currentTimeMillis(),
            emulatorFolders = emulatorFolders(settings, graph::nameOf),
            unreadableFolders = graph.library.read().unavailable,
        )
    }

    /** Writes the change off the main thread, then runs [then] with the new settings. */
    private fun change(
        block: (Settings) -> Settings,
        then: (Settings) -> Unit = {},
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            then(graph.settings.update(block))
            changes.update { it + 1 }
        }
    }

    fun notification(mode: NotificationMode) {
        val app = getApplication<Application>()
        change({ it.copy(notification = mode) }) {
            if (mode == NotificationMode.ALWAYS) SyncStatusService.startIfWanted(app) else SyncStatusService.stop(app)
        }
    }

    /** The sync mode, for the header. Setup chooses it too, so it is read again while shown. */
    val syncMode: StateFlow<SyncMode> =
        combine(ticks, changes) { _, _ -> graph.settings.read().mode }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), SyncMode.BACKUP_ONLY)

    /** Switches the mode and tells the helper which emulators to hold as they start. */
    fun mode(mode: SyncMode) {
        change({ it.copy(mode = mode) }) { StartHelperWorker.enqueue(getApplication()) }
    }

    fun keepVersions(keep: Int?) = change({ it.copy(keepVersions = keep) })

    /** With the start file, the helper also adds its line to the firmware's boot script, or takes it out. */
    fun startAtBoot(on: Boolean) {
        change({ it.copy(startAtBoot = on) }) { now ->
            if (now.starter == StartFile.STARTER) StartHelperWorker.enqueue(getApplication())
        }
    }

    /** Adds the folder a document tree link points to, or says the location can't be used, and scans it. */
    fun addFolder(link: String) {
        val path = DocumentTree.toPath(link)
        folderError.value = path == null
        if (path != null) changeFolders(check = true) { add(path) }
    }

    /** Changes the game folders, and with [check] has every emulator sync, which reads them again. */
    fun changeFolders(
        check: Boolean = false,
        change: GameFolders.() -> Unit,
    ) {
        change({ it }) { now ->
            GameFolders(graph.settings, graph.times).change()
            if (check) graph.checkAll(now)
        }
    }

    fun signOut() {
        viewModelScope.launch(Dispatchers.IO) {
            graph.account.signOut()
            SyncStatusService.stop(getApplication())
            changes.update { it + 1 }
        }
    }

    /**
     * Stops the helper and starts a new one, which is told the watched emulators again. [fromFile] makes the start
     * file for it, for a player whose root didn't start the helper.
     */
    fun restartHelper(fromFile: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val settings = graph.settings.read()
            val launched = graph.launcher(viewModelScope).restart(if (fromFile) StartFile.STARTER else settings.starter)
            graph.noteStart(launched, byPlayer = true)
            if (launched is LaunchResult.Running) {
                try {
                    launched.session.call { settings.watchRequest(it, graph.definitions) }
                } catch (_: IOException) {
                    // The card shows the helper stopped on its next refresh.
                } finally {
                    launched.session.close()
                }
            }
            changes.update { it + 1 }
        }
    }

    private companion object {
        const val TICK_MS = 10_000L
        const val STOP_MS = 5_000L
    }
}

/** The folders the emulators' settings name, with the emulator's name, leaving out the player's own. */
private fun emulatorFolders(
    settings: Settings,
    nameOf: (String) -> String,
): List<Pair<String, String>> =
    settings.emulatorFolders
        .flatMap { (pkg, folders) -> folders.map { it to nameOf(pkg) } }
        .filter { (folder, _) -> folder !in settings.gameFolders }
