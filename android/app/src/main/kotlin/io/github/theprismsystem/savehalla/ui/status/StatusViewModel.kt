package io.github.theprismsystem.savehalla.ui.status

import android.app.Application
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.layoutsOf
import io.github.theprismsystem.savehalla.core.share.olderSlots
import io.github.theprismsystem.savehalla.core.status.GameDetails
import io.github.theprismsystem.savehalla.core.status.RommCopies
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusModel
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.SyncActivity
import io.github.theprismsystem.savehalla.core.sync.Versions
import io.github.theprismsystem.savehalla.start.running
import io.github.theprismsystem.savehalla.ui.tickEvery
import io.github.theprismsystem.savehalla.work.PeriodicCheckWorker
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.clearSettled
import io.github.theprismsystem.savehalla.work.packagesOf
import io.github.theprismsystem.savehalla.work.platformOf
import io.github.theprismsystem.savehalla.work.queued
import io.github.theprismsystem.savehalla.work.queuedPackages
import io.github.theprismsystem.savehalla.work.statusData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Reads the stores, WorkManager and the in-flight uploads into the status screen's state. */
class StatusViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val work = WorkManager.getInstance(app)
    private val listed = MutableStateFlow<Map<String, RommCopies>>(emptyMap())
    private var asking: Job? = null
    private val ticks = tickEvery(TICK_MS).map { System.currentTimeMillis() }
    private val focusedKey = MutableStateFlow<String?>(null)
    private val onScreen = MutableStateFlow(false)

    init {
        // Until the status service connects or a sync runs, nothing has said whether the helper runs.
        viewModelScope.launch(Dispatchers.IO) {
            graph.helperRunning.value = graph.launcher(viewModelScope).running() != null
        }
    }

    /** True while the bottom screen shows the focused game, so the Status screen leaves it out. */
    val panelElsewhere = MutableStateFlow(false)

    /** What the panel shows, kept here so that a new activity shows the same. */
    val panel = PanelState()

    val state: StateFlow<StatusUiState?> =
        combine(
            ticks,
            work.getWorkInfosByTagFlow(SyncEmulatorWorker.TAG),
            work.getWorkInfosForUniqueWorkFlow(PeriodicCheckWorker.NAME),
            graph.uploading,
            graph.helperRunning,
        ) { now, sync, periodic, uploading, _ ->
            graph.clearSettled(getApplication<Application>())
            build(now, sync, periodic, uploading)
        }.combine(listed) { state, copies ->
            state.copy(details = details(state.needs + state.games, copies))
        }.combine(graph.uploadingGame) { state, path ->
            state.copy(uploadingGame = path?.substringAfterLast('/')?.substringBeforeLast('.'))
        }.combine(graph.helperProblem) { state, problem ->
            state.copy(helperProblem = problem)
        }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    private fun build(
        now: Long,
        sync: List<WorkInfo>,
        periodic: List<WorkInfo>,
        uploading: Map<String, String>,
    ): StatusUiState {
        val records = graph.records.read()
        val waitingFor = graph.waiting.read().byEmulator
        val waiting =
            sync
                .queued()
                .flatMap { info ->
                    packagesOf(info).mapNotNull { pkg ->
                        waitingFor[pkg]?.let { GameKey(pkg, it) to info.nextScheduleTimeMillis }
                    }
                }.toMap()
        val inFlight = uploading.map { (pkg, path) -> GameKey(pkg, path) }.toSet()
        val activity =
            SyncActivity(inFlight, waiting, periodic.firstOrNull()?.nextScheduleTimeMillis, sync.queuedPackages())
        val data = graph.statusData(activity)
        val titles = data.games.filter { it.kind == RowKind.UPLOADING }.map { it.title }
        return StatusUiState(
            summary = StatusModel.summary(graph.statusInput(sync, titles, data.notBackedUp)),
            needs = data.needs,
            games = data.games,
            details = emptyMap(),
            pulls = graph.settings.read().mode == SyncMode.TWO_WAY,
            rommRead = data.catalog.size > 0,
            onThor = Build.MODEL.contains(THOR, ignoreCase = true),
            lastCheckMs =
                graph.times
                    .read()
                    .catalogMs
                    .takeIf { it > 0 },
            nowMs = now,
            notificationsOff = !NotificationManagerCompat.from(getApplication<Application>()).areNotificationsEnabled(),
            failures =
                StatusModel.emulatorFailures(records, graph.settings.read().watched).map { (pkg, reason) ->
                    getApplication<Application>().getString(R.string.status_emulator_failed, graph.nameOf(pkg), reason)
                } +
                    listOfNotNull(
                        graph.data.missing?.let {
                            getApplication<Application>().getString(R.string.data_folder_missing, it.path)
                        },
                    ),
        )
    }

    /** By [StatusRow.key], with what RomM [listed] for the games that had the focus. */
    private fun details(
        rows: List<StatusRow>,
        listed: Map<String, RommCopies>,
    ): Map<String, GameDetails> {
        val records = graph.records.read()
        return rows.associate { row ->
            val record = row.pkg?.let { records.game(it, row.path) }
            val perCore = row.pkg?.let(graph.definitions::forPackage)?.perCore == true
            row.key to GameDetails.of(record, listed[row.key]).copy(core = record?.layout?.takeIf { perCore })
        }
    }

    /**
     * The game the Status screen has focused while it's on screen. This is the one chosen last, or
     * the one the screen starts with.
     */
    val focused: StateFlow<FocusUi?> =
        combine(state, focusedKey, onScreen) { current, key, shown ->
            current?.takeIf { shown }?.let { status ->
                status.focused(key)?.let { FocusUi(it, status) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    /** The Status screen came on screen, or left it. */
    fun shown(on: Boolean) {
        onScreen.value = on
    }

    /** Asks RomM for the saves and save states of [row]'s game, once the focus has stayed on it for a moment. */
    fun focus(row: StatusRow) {
        focusedKey.value = row.key
        asking?.cancel()
        asking =
            viewModelScope.launch(Dispatchers.IO) {
                delay(SETTLE_MS)
                val client = graph.romm() ?: return@launch
                val settings = graph.settings.read()
                val deviceId = settings.signedIn?.deviceId ?: return@launch
                val romId = romIdOf(row) ?: return@launch
                val layout =
                    row.pkg?.let { Versions.layoutOf(it, row.path, graph.records.read(), graph.definitions) }
                try {
                    val slots = settings.olderSlots(deviceId, row.path, row.pkg, graph.records.read())
                    val layouts =
                        layout?.let { settings.layoutsOf(row.path, graph.platformOf(row.path), it) }
                    val saves = Versions.list(client.sync, romId, slots, deviceId, layouts)
                    val copies = RommCopies.of(saves, client.sync.states(listOf(romId)), layout)
                    listed.update { it + (row.key to copies) }
                } catch (_: RommException) {
                    // It waits for the next focus.
                }
            }
    }

    private fun romIdOf(row: StatusRow): Int? {
        val record = row.pkg?.let { graph.records.read().game(it, row.path) }
        val library = graph.library.read().games
        val match = { game: LocalGame -> Matcher { it }.match(game, graph.statusCache.catalog(), graph.answers.read()) }
        return record?.romId
            ?: (library.firstOrNull { it.path == row.path }?.let(match) as? MatchResult.Matched)?.rom?.id
    }

    fun uploadNow(row: StatusRow) {
        row.pkg?.let { SyncEmulatorWorker.enqueue(getApplication(), it) }
    }

    /** Starts the helper the player's usual way, or by [starter]. */
    fun startHelper(starter: String? = null) =
        StartHelperWorker.enqueue(getApplication(), byPlayer = true, starter = starter)

    private companion object {
        const val TICK_MS = 5_000L
        const val STOP_MS = 5_000L
        const val SETTLE_MS = 300L
        const val THOR = "Thor"
    }
}
