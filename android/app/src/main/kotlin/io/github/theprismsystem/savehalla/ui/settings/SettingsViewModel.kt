package io.github.theprismsystem.savehalla.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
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

/** The settings, the helper's state and the day's uploads; each change is written at once. */
class SettingsViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val changes = MutableStateFlow(0)
    private val folderError = MutableStateFlow(false)
    private val ticks = flow { while (true) emit(Unit).also { delay(TICK_MS) } }

    val state: StateFlow<SettingsUiState?> =
        combine(ticks, changes, folderError) { _, _, error -> build().copy(folderError = error) }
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
            HelperCardState(hello != null, hello?.starter, hello?.startedAtMs),
            uploads,
            graph.times
                .read()
                .catalogMs
                .takeIf { it > 0 },
            System.currentTimeMillis(),
            emulatorFolders = emulatorFolders(settings, graph.definitions),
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

    /** The sync mode, for the header; setup chooses it too, so it is read again while shown. */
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

    /** Adds the folder a document tree link points to, or says the location can't be used; the next run scans again. */
    fun addFolder(link: String) {
        val path = DocumentTree.toPath(link)
        folderError.value = path == null
        if (path == null) return
        change({ it.copy(gameFolders = (it.gameFolders + path).distinct()) }) {
            graph.times.update { it.copy(libraryMs = 0) }
        }
    }

    fun removeFolder(path: String) {
        change({ it.copy(gameFolders = it.gameFolders - path) }) { graph.times.update { it.copy(libraryMs = 0) } }
    }

    fun signOut() {
        viewModelScope.launch(Dispatchers.IO) {
            graph.account.signOut()
            SyncStatusService.stop(getApplication())
            changes.update { it + 1 }
        }
    }

    /** Stops the helper and starts a new one, which is told the watched emulators again. */
    fun restartHelper() {
        viewModelScope.launch(Dispatchers.IO) {
            val settings = graph.settings.read()
            val launched = graph.launcher(viewModelScope).restart(settings.starter)
            if (launched is LaunchResult.Running) {
                try {
                    launched.session.call { Watch(it, settings.watched.toList(), settings.holds) }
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
    definitions: List<EmulatorDefinition>,
): List<Pair<String, String>> {
    val names = definitions.flatMap { definition -> definition.packages.map { it to definition.name } }.toMap()
    return settings.emulatorFolders
        .flatMap { (pkg, folders) -> folders.map { it to (names[pkg] ?: pkg) } }
        .filter { (folder, _) -> folder !in settings.gameFolders }
}
