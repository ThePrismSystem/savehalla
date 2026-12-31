package io.github.theprismsystem.savehalla.ui.emulators

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.theprismsystem.savehalla.core.emulators.EmulatorCatalog
import io.github.theprismsystem.savehalla.core.emulators.EmulatorFacts
import io.github.theprismsystem.savehalla.core.emulators.InstalledEmulators
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.work.PackageVersions
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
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

/** Installed emulators, which ones are watched, and their profiles. */
class EmulatorsViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val catalogNames by lazy { EmulatorCatalog.names() }
    private val changes = MutableStateFlow(0)
    private val ticks = tickEvery(TICK_MS)

    val state: StateFlow<EmulatorsUiState?> =
        combine(ticks, changes) { _, _ -> build() }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    private fun build(): EmulatorsUiState {
        val settings = graph.settings.read()
        val records = graph.records.read()
        val packages = catalogNames.keys + graph.definitions.flatMap { it.packages }
        val installed =
            packages
                .mapNotNull { pkg ->
                    PackageVersions.app(getApplication(), pkg)?.let { pkg to it }
                }.toMap()
        val facts =
            EmulatorFacts(
                InstalledEmulators.gameCounts(graph.library.read().withSaves(records), records),
                records.saveRoots,
                records.profileChoices,
                records.ownSync,
                records.withoutFile,
                records.notSetUp,
            )
        val (supported, unsupported) =
            InstalledEmulators.rows(
                installed,
                catalogNames,
                graph.definitions,
                settings,
                facts,
            )
        val targets = graph.shares.targets()
        val partners =
            supported
                .associate { it.pkg to targets.partners(it.pkg).map(graph::nameOf).sorted() }
                .filterValues { it.isNotEmpty() }
        val same = settings.sameSaves.all.takeIf { partners.isNotEmpty() || it }
        return EmulatorsUiState(supported, unsupported, settings.profiles, same, partners)
    }

    /**
     * Watches or stops watching [pkg]. Once backups have started, the helper learns of it straight away, and an
     * emulator turned on syncs once.
     */
    fun watch(
        pkg: String,
        on: Boolean,
    ) = change(setOf(pkg)) { if (on) it + pkg else it - pkg }

    /** As [watch], for every supported emulator that is off. */
    fun watchAll() {
        val off =
            state.value
                ?.supported
                .orEmpty()
                .filter { !it.watched }
                .map { it.pkg }
                .toSet()
        change(off) { it + off }
    }

    private fun change(
        packages: Set<String>,
        watched: (Set<String>) -> Set<String>,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val settings = graph.settings.update { it.copy(watched = watched(it.watched)) }
            if (settings.backupStarted) StartHelperWorker.enqueue(getApplication())
            packages.filter(settings::backsUp).forEach {
                SyncEmulatorWorker.enqueue(getApplication(), it, check = true)
            }
            changes.update { it + 1 }
        }
    }

    /**
     * Keeps the save of every game the same in all emulators, or stops that. [onAsk] opens the question for the
     * games whose emulators have different saves.
     */
    fun keepSame(
        on: Boolean,
        onAsk: () -> Unit,
    ) {
        // In the app's own scope: leaving the screen must not stop a copy between two files.
        graph.scope.launch {
            val settings = graph.settings.update { it.copy(sameSaves = it.sameSaves.copy(all = on)) }
            changes.update { it + 1 }
            graph.shares.run()
            if (on) {
                onAsk()
            } else {
                // Each goes back to its own saves in RomM, so what it has now goes up as its own.
                graph.checkAll(settings)
            }
        }
    }

    fun profile(
        pkg: String,
        profile: String,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            graph.settings.update { it.copy(profiles = it.profiles + (pkg to profile)) }
            // The emulator's backups waited for this answer.
            SyncEmulatorWorker.enqueue(getApplication(), pkg)
            changes.update { it + 1 }
        }
    }

    private companion object {
        const val TICK_MS = 10_000L
        const val STOP_MS = 5_000L
    }
}
