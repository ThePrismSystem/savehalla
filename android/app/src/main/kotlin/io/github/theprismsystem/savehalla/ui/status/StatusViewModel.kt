package io.github.theprismsystem.savehalla.ui.status

import android.app.Application
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.packageOfKey
import io.github.theprismsystem.savehalla.core.backup.pathOfKey
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.status.StatusModel
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.StatusRows
import io.github.theprismsystem.savehalla.core.status.SyncActivity
import io.github.theprismsystem.savehalla.core.sync.Versions
import io.github.theprismsystem.savehalla.work.PeriodicCheckWorker
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Reads the stores, WorkManager and the in-flight uploads into the status screen's state. */
class StatusViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = SyncGraph.get(app)
    private val work = WorkManager.getInstance(app)
    private val versions = MutableStateFlow<Map<Int, Int>>(emptyMap())
    private val ticks = flow { while (true) emit(System.currentTimeMillis()).also { delay(TICK_MS) } }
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

    val state: StateFlow<StatusUiState?> =
        combine(
            ticks,
            work.getWorkInfosByTagFlow(SyncEmulatorWorker.TAG),
            work.getWorkInfosForUniqueWorkFlow(PeriodicCheckWorker.NAME),
            graph.uploading,
            graph.helperRunning,
        ) { now, sync, periodic, uploading, _ -> build(now, sync, periodic, uploading) }
            .combine(versions) { state, counts ->
                state.copy(details = state.details.mapValues { (_, d) -> d.copy(versions = d.romId?.let(counts::get)) })
            }.combine(graph.uploadingGame) { state, path ->
                state.copy(uploadingGame = path?.substringAfterLast('/')?.substringBeforeLast('.'))
            }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    private fun build(
        now: Long,
        sync: List<WorkInfo>,
        periodic: List<WorkInfo>,
        uploading: Map<String, String>,
    ): StatusUiState {
        val records = graph.records.read()
        val pending =
            graph.pending
                .read()
                .byEmulator
                .flatMap { (pkg, paths) -> paths.map { it to pkg } }
                .toMap()
        val catalog = graph.catalog.read().catalog()
        val library =
            graph.library
                .read()
                .games
                .associateBy { it.path }
        val matches = StatusRows.matches(records, pending.keys.mapNotNull(library::get), catalog, graph.answers.read())
        val pkgs =
            records.games.keys.associate { pathOfKey(it) to packageOfKey(it) } + pending +
                uploading.entries.associate { (pkg, path) -> path to pkg }
        val waitingFor = graph.waiting.read().byEmulator
        val waiting =
            sync
                .filter { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0 }
                .flatMap { info ->
                    SyncEmulatorWorker.packagesOf(info).mapNotNull { pkg ->
                        waitingFor[pkg]?.let {
                            it to
                                info.nextScheduleTimeMillis
                        }
                    }
                }.toMap()
        val activity = SyncActivity(uploading.values.toSet(), waiting, periodic.firstOrNull()?.nextScheduleTimeMillis)
        val names =
            pkgs.mapValues { graph.nameOf(it.value) } +
                records.games.keys.associateWith { graph.nameOf(packageOfKey(it)) }
        val (needs, recent) = StatusRows.from(records, matches, activity, names)
        val titles = recent.filter { it.path in activity.uploading }.map { it.title }
        return StatusUiState(
            summary = StatusModel.summary(graph.statusInput(sync, titles)),
            needs = needs,
            recent = recent,
            details = details(pkgs, records, catalog, matches),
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
                },
        )
    }

    private fun details(
        pkgs: Map<String, String>,
        records: SyncRecords,
        catalog: RommCatalog,
        matches: Map<String, MatchResult>,
    ): Map<String, FocusDetails> =
        pkgs.mapValues { (path, pkg) ->
            val record = records.game(pkg, path)
            val rom = record?.let { catalog.byId(it.romId) }
            // A game waiting for an answer has no RomM game yet; its candidates share its platform.
            val slug = (rom ?: (matches[path] as? MatchResult.Several)?.candidates?.firstOrNull())?.platformSlug
            FocusDetails(
                pkg = pkg,
                platform = slug?.let { catalog.platformName(it) ?: it },
                romId = rom?.id,
                deviceAtMs = record?.snapshot?.values?.maxOfOrNull { it.mtimeMs },
                rommAtMs = record?.uploadedAtMs,
                emulatorVersion = record?.emulatorVersion,
                stateSlots =
                    record
                        ?.stateHashes
                        ?.keys
                        ?.toList()
                        .orEmpty(),
                versions = null,
            )
        }

    /**
     * The game the Status screen has focused while it's on screen: the one picked last, or the
     * first row, as the screen picks before the player moves.
     */
    val focused: StateFlow<FocusUi?> =
        combine(state, focusedKey, onScreen) { current, key, shown ->
            current?.takeIf { shown }?.let { status ->
                val rows = status.needs + status.recent
                (rows.firstOrNull { it.key == key } ?: rows.firstOrNull())?.let { FocusUi(it, status) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    /** The Status screen came on screen, or left it. */
    fun shown(on: Boolean) {
        onScreen.value = on
    }

    /** Counts RomM's versions in the slot this device uploads to when a game gets focus. */
    fun focus(row: StatusRow) {
        focusedKey.value = row.key
        val romId =
            state.value
                ?.details
                ?.get(row.path)
                ?.romId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val client = graph.romm() ?: return@launch
            val settings = graph.settings.read()
            val deviceId = settings.signedIn?.deviceId ?: return@launch
            try {
                val count = Versions.list(client.sync, romId, settings.versionSlots(deviceId), deviceId).size
                versions.update { it + (romId to count) }
            } catch (_: RommException) {
                // The count waits for the next focus.
            }
        }
    }

    fun uploadNow(row: StatusRow) {
        state.value
            ?.details
            ?.get(row.path)
            ?.pkg
            ?.let { SyncEmulatorWorker.enqueue(getApplication(), it) }
    }

    fun startHelper() = StartHelperWorker.enqueue(getApplication())

    private companion object {
        const val TICK_MS = 5_000L
        const val STOP_MS = 5_000L
        const val THOR = "Thor"
    }
}
