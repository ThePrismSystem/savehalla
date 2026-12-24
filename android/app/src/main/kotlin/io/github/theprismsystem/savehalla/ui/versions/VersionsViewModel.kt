package io.github.theprismsystem.savehalla.ui.versions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.packageOfKey
import io.github.theprismsystem.savehalla.core.backup.pathOfKey
import io.github.theprismsystem.savehalla.core.helper.Running
import io.github.theprismsystem.savehalla.core.helper.sees
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.RestoreOutcome
import io.github.theprismsystem.savehalla.core.sync.RoutedRootAccess
import io.github.theprismsystem.savehalla.core.sync.Versions
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
import io.github.theprismsystem.savehalla.sigil.SaveTools
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The open Versions screen, if any: one game's saves in RomM, and restoring one of them. */
class VersionsViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val current = MutableStateFlow<VersionsUiState?>(null)
    val state: StateFlow<VersionsUiState?> = current.asStateFlow()
    private var opened: Opened? = null

    /** The game at [path], the emulator package that plays it and the saves listed for it. */
    private class Opened(
        val path: String,
        val pkg: String,
        val emulator: String,
        val saves: List<RommSave>,
    )

    fun open(path: String) {
        current.value = VersionsUiState(path.substringAfterLast('/').substringBeforeLast('.'), null)
        viewModelScope.launch(Dispatchers.IO) { load(path) }
    }

    fun close() {
        opened = null
        current.value = null
    }

    fun restore(id: Int) {
        val game = opened ?: return
        val version = game.saves.firstOrNull { it.id == id } ?: return
        current.update { it?.copy(message = VersionsMessage.Working) }
        viewModelScope.launch(Dispatchers.IO) {
            val message = restoreWithHelper(game, version)
            current.update { it?.copy(message = message) }
        }
    }

    /** The RomM game the game at a path matched and the emulator package that plays it. */
    private class Found(
        val rom: CatalogRom,
        val pkg: String,
    )

    private suspend fun load(path: String) {
        val settings = graph.settings.read()
        val found = find(path, settings.watched)
        val client = graph.romm()
        val deviceId = settings.signedIn?.deviceId
        val title = found?.rom?.let { it.name ?: it.fsName } ?: current.value?.title.orEmpty()
        current.value =
            if (settings.account is Account.TokenRefused) {
                VersionsUiState(title, emptyList(), VersionsMessage.SignIn)
            } else if (found == null || client == null || deviceId == null) {
                VersionsUiState(title, emptyList())
            } else {
                try {
                    val saves = Versions.list(client.sync, found.rom.id, settings.uploadSlot(deviceId))
                    val emulator = graph.definitions.firstOrNull { found.pkg in it.packages }?.name ?: found.pkg
                    opened = Opened(path, found.pkg, emulator, saves)
                    VersionsUiState(title, rows(client, saves, deviceId))
                } catch (_: RommException.Unauthorized) {
                    graph.account.markSignedOut()
                    VersionsUiState(title, emptyList(), VersionsMessage.SignIn)
                } catch (_: RommException) {
                    VersionsUiState(title, emptyList(), VersionsMessage.Unreachable)
                }
            }
    }

    /** The emulator is the one that last synced the game, else the one it's installed in, else a watched one. */
    private fun find(
        path: String,
        watched: Set<String>,
    ): Found? {
        val catalog = graph.catalog.read().let { RommCatalog(it.roms, it.platforms) }
        val game =
            graph.library
                .read()
                .games
                .firstOrNull { it.path == path } ?: return null
        val match = Matcher { g -> g }.match(game, catalog, graph.answers.read()) as? MatchResult.Matched
        val pkg =
            graph.records
                .read()
                .games.keys
                .firstOrNull { pathOfKey(it) == path }
                ?.let(::packageOfKey)
                ?: game.installedBy
                ?: graph.definitions
                    .filter { definition ->
                        definition.platforms.any { PlatformSlugs.same(it, game.platform.orEmpty()) }
                    }.flatMap { it.packages }
                    .firstOrNull { it in watched }
        return if (match == null || pkg == null) null else Found(match.rom, pkg)
    }

    private suspend fun rows(
        client: RommClient,
        saves: List<RommSave>,
        deviceId: String,
    ): List<VersionRow> {
        val names = HashMap<String, String?>()
        return saves.map { save ->
            val device = save.originDeviceId
            val name =
                when (device) {
                    null, deviceId -> null
                    else ->
                        names.getOrPut(device) {
                            runCatching { client.sync.deviceName(device) }.getOrNull()
                                ?: device
                        }
                }
            VersionRow(save.id, RommTime.epochMs(save.updatedAt) ?: 0, name)
        }
    }

    private suspend fun CoroutineScope.restoreWithHelper(
        game: Opened,
        version: RommSave,
    ): VersionsMessage {
        val client = graph.romm()
        val launched = graph.launcher(this).ensureRunning(graph.settings.read().starter)
        val app = getApplication<Application>()
        return if (client == null || launched !is LaunchResult.Running) {
            VersionsMessage.Failed(app.getString(R.string.status_helper_stopped))
        } else {
            try {
                val session = launched.session
                val access = RoutedRootAccess(HelperRootAccess(session), LocalRootAccess())
                val sync = graph.emulatorSync(client, SaveTools.collector(session))
                val versions =
                    Versions(graph.pullRunner(client, session, game.pkg), access, { sync.glance(it, access) }) { pkg ->
                        session.sees(pkg)
                    }
                when (val outcome = versions.restore(game.path, version, game.pkg)) {
                    RestoreOutcome.Restored ->
                        VersionsMessage.Restored.also { SyncEmulatorWorker.enqueue(app, game.pkg) }
                    RestoreOutcome.EmulatorRunning -> VersionsMessage.Running(game.emulator)
                    is RestoreOutcome.Failed -> VersionsMessage.Failed(outcome.message)
                }
            } finally {
                launched.session.close()
            }
        }
    }
}
