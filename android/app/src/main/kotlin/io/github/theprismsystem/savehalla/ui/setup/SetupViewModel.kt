package io.github.theprismsystem.savehalla.ui.setup

import android.annotation.SuppressLint
import android.app.Application
import android.os.Build
import android.os.Environment
import android.provider.Settings.Global
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.setup.SetupState
import io.github.theprismsystem.savehalla.core.setup.SetupStep
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.GameFolders
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.running
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.firstSync
import io.github.theprismsystem.savehalla.work.noteStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import android.provider.Settings as AndroidSettings

/** First setup: which step is on screen, and the work behind each one. */
class SetupViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val local = MutableStateFlow(Local())
    private val changes = MutableStateFlow(0)
    private val ticks = tickEvery(TICK_MS)

    /**
     * What's on screen besides the stores. [reached] is the furthest step the player has moved to.
     * So a step that's already done, such as one with a folder added, waits for Continue.
     */
    private data class Local(
        val reached: SetupStep? = null,
        val helper: HelperUi = HelperUi(),
        val folderError: Boolean = false,
        /** When Start queued the first sync. */
        val startedAt: Long = 0,
        /** The first sync ended. What an answer starts after that doesn't hold up the next question. */
        val synced: Boolean = false,
    )

    val signIn =
        SetupSignIn(
            graph,
            viewModelScope,
            deviceName(app),
            androidId(app),
            { SignInScopes.of(graph.settings.read().uploadGames) },
        ) { refresh() }

    /** The first step, where the data goes. Restored settings name the server to sign in to. */
    val data =
        DataPicker(graph, viewModelScope, offersRestore = true) {
            signIn.prefill(graph.settings.read().serverUrl)
            changes.update { it + 1 }
        }

    private val work = WorkManager.getInstance(app)

    /** What moves the first sync's step along. */
    private val syncing =
        combine(
            // The read of RomM's list goes on when no scan does.
            graph.scanning.combine(graph.listing) { scan, _ -> scan },
            work.getWorkInfosByTagFlow(SyncEmulatorWorker.TAG),
            graph.steps,
            ::Triple,
        )

    val state: StateFlow<SetupUiState?> =
        combine(ticks, changes, local, signIn.state, syncing) { _, _, current, signIn, (scan, jobs, steps) ->
            val shown = build(current, signIn)
            if (shown?.step == SetupStep.FIRST_SYNC) {
                val queued = System.currentTimeMillis() - current.startedAt > QUEUEING_MS
                val sync = graph.firstSync(scan, jobs, steps, queued, current.synced)
                if (sync.finished) local.update { it.copy(synced = true) }
                shown.copy(firstSync = sync)
            } else {
                shown
            }
        }.combine(data.state) { shown, data -> shown?.copy(data = data) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val settings = graph.settings.read()
            val next = next(settings)
            val starters = graph.availableStarters()
            signIn.prefill(settings.serverUrl)
            data.refresh()
            local.update { it.copy(reached = next, helper = HelperUi(starters)) }
        }
        viewModelScope.launch {
            // The start file is gone once its time is up, so its steps go too.
            graph.helperProblem.filter { it == LaunchResult.NeedsTap }.collect {
                local.update { it.copy(helper = it.helper.withoutStartFile()) }
            }
        }
    }

    private suspend fun next(settings: Settings): SetupStep {
        val signedIn = settings.signedIn != null
        val hello = if (signedIn && !settings.backupStarted) graph.launcher(viewModelScope).running() else null
        // A helper the player started from the firmware's menu says so only when it answers.
        hello?.starter?.takeIf { it != settings.starter }?.let { starter ->
            graph.settings.update { it.copy(starter = starter) }
        }
        val dataChosen = graph.data.isSettled(settings, signedIn)
        return SetupState.next(settings, signedIn, hello != null, Environment.isExternalStorageManager(), dataChosen)
    }

    private suspend fun build(
        current: Local,
        signIn: SignInUi,
    ): SetupUiState? {
        val reached = current.reached ?: return null
        val settings = graph.settings.read()
        val next = next(settings)
        val step = SetupState.shown(next, reached)
        val games = GamesUi(Environment.isExternalStorageManager(), settings.gameFolders, current.folderError)
        return SetupUiState(step, signIn, current.helper, games, canContinue = next > step, mode = settings.mode)
    }

    private fun reach(step: SetupStep) {
        local.update { it.copy(reached = maxOf(it.reached ?: step, step)) }
    }

    /** Looks again at what changed outside the app, such as files access after returning from Android's settings. */
    fun refresh() {
        changes.update { it + 1 }
        data.refresh()
        viewModelScope.launch(Dispatchers.IO) {
            // KernelSU shows apps its su only once the player has allowed them.
            val starters = graph.availableStarters()
            local.update { it.copy(helper = it.helper.copy(starters = starters)) }
        }
    }

    fun startHelper(starter: String) {
        local.update { it.copy(helper = it.helper.copy(starting = true, problem = null)) }
        viewModelScope.launch(Dispatchers.IO) {
            val launched = graph.launcher(viewModelScope).ensureRunning(starter, byPlayer = true)
            graph.noteStart(launched, byPlayer = true)
            if (launched is LaunchResult.Running) {
                graph.settings.update { it.copy(starter = launched.hello.starter) }
                launched.session.close()
            }
            val problem = launched.takeUnless { it is LaunchResult.Running }
            local.update { it.copy(helper = it.helper.copy(starting = false, problem = problem)) }
            refresh()
        }
    }

    /** Adds the folder a document tree link points to, or says the location can't be used. */
    fun addFolder(link: String) {
        val path = DocumentTree.toPath(link)
        local.update { it.copy(folderError = path == null) }
        if (path == null) return
        viewModelScope.launch(Dispatchers.IO) {
            GameFolders(graph.settings, graph.times).add(path)
            refresh()
        }
    }

    fun removeFolder(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            GameFolders(graph.settings, graph.times).remove(path)
            refresh()
        }
    }

    /** Moves past the step on screen, which the Continue button only allows once it's done. */
    fun proceed() {
        val step = state.value?.step ?: return
        SetupStep.entries.getOrNull(step.ordinal + 1)?.let(::reach)
    }

    fun mode(mode: SyncMode) {
        viewModelScope.launch(Dispatchers.IO) {
            graph.settings.update { it.copy(mode = mode) }
            refresh()
        }
    }

    /** Starts backing up: a first upload per watched emulator, the watch list to the helper, and the notification. */
    fun start() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            // First, or the app would open for a moment before this step shows.
            local.update { it.copy(startedAt = System.currentTimeMillis()) }
            reach(SetupStep.FIRST_SYNC)
            val settings = graph.settings.update { it.copy(backupStarted = true) }
            // One that is open can be halfway through a save. It syncs once it is closed.
            settings.watched.forEach { SyncEmulatorWorker.enqueue(app, it, check = true, untilClosed = true) }
            StartHelperWorker.enqueue(app)
            SyncStatusService.startIfWanted(app)
            refresh()
        }
    }

    private companion object {
        const val TICK_MS = 2_000L
        const val STOP_MS = 5_000L
        const val QUEUEING_MS = 3_000L
    }
}

private suspend fun SyncGraph.availableStarters() = starters().filter { it.available() }.map { it.id }

internal fun deviceName(app: Application): String =
    Global.getString(app.contentResolver, Global.DEVICE_NAME) ?: Build.MODEL

/**
 * Android's ID for apps signed with SaveHalla's key on this device. It outlives a reinstall, so
 * RomM sees the same device again. Only a hash of it leaves the device.
 */
@SuppressLint("HardwareIds")
internal fun androidId(app: Application): String? =
    AndroidSettings.Secure.getString(app.contentResolver, AndroidSettings.Secure.ANDROID_ID)
