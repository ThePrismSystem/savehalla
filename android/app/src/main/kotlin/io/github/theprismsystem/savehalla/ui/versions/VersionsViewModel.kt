package io.github.theprismsystem.savehalla.ui.versions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.helper.seesBeforeWrite
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.romm.title
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.layoutsOf
import io.github.theprismsystem.savehalla.core.share.olderSlots
import io.github.theprismsystem.savehalla.core.share.restorable
import io.github.theprismsystem.savehalla.core.sync.RestoreOutcome
import io.github.theprismsystem.savehalla.core.sync.SafetyCopy
import io.github.theprismsystem.savehalla.core.sync.Versions
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.ui.status.OlderSave
import io.github.theprismsystem.savehalla.work.EmulatorTools
import io.github.theprismsystem.savehalla.work.ShareSavesWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.ensureHelper
import io.github.theprismsystem.savehalla.work.lockKeys
import io.github.theprismsystem.savehalla.work.sharing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The older saves the player looks at, if any: one game's in RomM and its safety copies. Restores them too. */
class VersionsViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val current = MutableStateFlow<VersionsUiState?>(null)
    val state: StateFlow<VersionsUiState?> = current.asStateFlow()
    private var opened: Opened? = null
    private var loading: Job? = null

    /** The game at [path], the emulator package that plays it, and the saves and copies listed for it. */
    private class Opened(
        val path: String,
        val pkg: String,
        val saves: List<RommSave>,
        /** Each with the emulator it goes back to. */
        val copies: Map<SafetyCopy, String>,
    )

    /** Opens the versions of the game at [path] in [pkg], or else in the emulator that last synced it. */
    fun open(
        path: String,
        pkg: String? = null,
    ) {
        close()
        val title = stemOf(path)
        current.value = VersionsUiState(title, null)
        loading = viewModelScope.launch(Dispatchers.IO) { load(path, pkg, title) }
    }

    fun close() {
        loading?.cancel()
        opened = null
        current.value = null
    }

    fun restore(save: OlderSave) {
        val game = opened ?: return
        when (save) {
            is OlderSave.InRomm ->
                game.saves.firstOrNull { it.id == save.row.id }?.let { version ->
                    restore(game, game.pkg) { restore(game.path, version, game.pkg) }
                }
            is OlderSave.Backup ->
                game.copies.entries.firstOrNull { it.key.folder.name == save.row.id }?.let { (copy, pkg) ->
                    restore(game, pkg) { restoreCopy(game.path, copy, pkg) }
                }
        }
    }

    private fun restore(
        game: Opened,
        pkg: String,
        how: suspend Versions.() -> RestoreOutcome,
    ) {
        current.update { it?.copy(message = VersionsMessage.Working) }
        // In the app's own scope: leaving the screen must not stop a restore between two files.
        graph.scope.launch {
            val message = graph.locks.alone(graph.lockKeys(pkg)) { restoreWithHelper(pkg, how) }
            // On the main thread, where the screen opens and closes: it may show another game by now.
            withContext(Dispatchers.Main) { if (opened === game) current.update { it?.copy(message = message) } }
        }
    }

    /** A game in the library, the RomM game it matched and the emulator package that plays it. */
    private class Found(
        val game: LocalGame,
        val rom: CatalogRom,
        val pkg: String,
        val layout: String?,
    )

    private suspend fun load(
        path: String,
        pkg: String?,
        stem: String,
    ) {
        val settings = graph.settings.read()
        val found = find(path, pkg, settings.watched)
        val client = graph.romm()
        val deviceId = settings.signedIn?.deviceId
        val title = found?.rom?.title ?: stem
        val records = graph.records.read()
        val copies =
            found?.let { graph.safety.of(path).restorable(path, it.pkg, records, settings) }.orEmpty()
        val rows = found?.let { game -> copies.map { (copy, pkg) -> rowOf(copy, game, pkg) } }.orEmpty()
        var saves = emptyList<RommSave>()
        var message: VersionsMessage? = null
        if (settings.account is Account.TokenRefused) {
            message = VersionsMessage.SignIn
        } else if (found != null && client != null && deviceId != null) {
            try {
                val slots = settings.olderSlots(deviceId, path, found.pkg, records)
                saves = Versions.list(client.sync, found.rom.id, slots, deviceId, layoutsOf(settings, found))
            } catch (_: RommException.Unauthorized) {
                graph.account.markSignedOut()
                message = VersionsMessage.SignIn
            } catch (_: RommException) {
                message = VersionsMessage.Unreachable
            }
        }
        // On the main thread, so a screen closed meanwhile has cancelled this and stays closed.
        withContext(Dispatchers.Main) {
            opened = found?.let { Opened(path, it.pkg, saves, copies) }
            current.value = VersionsUiState(title, rows(saves, deviceId), message, rows)
        }
    }

    /** The layouts whose saves in RomM are the game's too, or null for all of them. */
    private fun layoutsOf(
        settings: Settings,
        of: Found,
    ): Set<String>? = of.layout?.let { settings.layoutsOf(of.game.path, of.game.platform, it) }

    private fun rowOf(
        copy: SafetyCopy,
        of: Found,
        pkg: String,
    ): CopyRow {
        val target = GameTarget(of.game, of.rom.id, of.game.path)
        val name = copy.fileNames.first()
        val slot =
            graph.definitions
                .forPackage(pkg)
                ?.stateSlot(name, target)
                ?.second
        return CopyRow(copy.folder.name, copy.atMs, slot)
    }

    private fun find(
        path: String,
        asked: String?,
        watched: Set<String>,
    ): Found? {
        val catalog = graph.catalog.read().catalog()
        val game =
            graph.library
                .read()
                .games
                .firstOrNull { it.path == path } ?: return null
        val match = Matcher { g -> g }.match(game, catalog, graph.answers.read()) as? MatchResult.Matched
        val records = graph.records.read()
        val pkg = asked ?: Versions.packageFor(game, records, graph.definitions, watched)
        return if (match == null || pkg == null) {
            null
        } else {
            Found(game, match.rom, pkg, Versions.layoutOf(pkg, path, records, graph.definitions))
        }
    }

    private fun rows(
        saves: List<RommSave>,
        deviceId: String?,
    ): List<VersionRow> =
        saves.map { save ->
            val device = save.originDeviceId
            val name =
                when (device) {
                    null, deviceId -> null
                    else -> save.originDeviceName ?: device
                }
            VersionRow(save.id, save.played?.atMs ?: RommTime.epochMs(save.updatedAt) ?: 0, name)
        }

    private suspend fun CoroutineScope.restoreWithHelper(
        pkg: String,
        how: suspend Versions.() -> RestoreOutcome,
    ): VersionsMessage {
        val client = graph.romm()
        val launched = graph.ensureHelper(this, pkg)
        val app = getApplication<Application>()
        return if (client == null || launched !is LaunchResult.Running) {
            VersionsMessage.Failed(app.getString(R.string.status_helper_stopped))
        } else {
            try {
                val session = launched.session
                val tools = EmulatorTools(graph, client, session, pkg)
                val versions =
                    Versions(
                        tools.puller,
                        tools.access,
                        { tools.sync.glance(it, tools.access) },
                        tools.collector::subdirs,
                    ) {
                        session.seesBeforeWrite(graph.sharing(it))
                    }
                when (val outcome = versions.how()) {
                    RestoreOutcome.Restored ->
                        VersionsMessage.Restored.also {
                            SyncEmulatorWorker.enqueue(app, pkg)
                            ShareSavesWorker.enqueue(app, pkg)
                        }
                    // The sync puts back the save from before.
                    RestoreOutcome.Incomplete ->
                        VersionsMessage.Incomplete.also { SyncEmulatorWorker.enqueue(app, pkg) }
                    RestoreOutcome.EmulatorRunning -> VersionsMessage.Running(graph.nameOf(pkg))
                    is RestoreOutcome.Failed -> VersionsMessage.Failed(outcome.message)
                }
            } finally {
                launched.session.close()
            }
        }
    }
}
