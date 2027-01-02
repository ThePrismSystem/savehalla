package io.github.theprismsystem.savehalla.core.update

import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** What an update is doing now. */
sealed interface UpdateStep {
    data object Checking : UpdateStep

    data class Downloading(
        val bytes: Long,
        val size: Long,
    ) : UpdateStep

    data object Installing : UpdateStep
}

enum class InstallResult { INSTALLED, NEEDS_PLAYER, CANCELLED, FAILED }

/** Hands an APK to Android. [mayAsk] says whether Android's question can come up now. */
fun interface UpdateInstaller {
    suspend fun install(
        apk: File,
        mayAsk: Boolean,
    ): InstallResult

    /** Whether Android still installs an update that [install] was stopped for. It can't be held back then. */
    fun isInstalling(): Boolean = false
}

/** Finds, checks and installs new versions of SaveHalla. One at a time, whoever asks. */
class Updater(
    private val state: JsonFileStore<UpdateState>,
    private val source: GitHubReleases,
    private val download: UpdateDownload,
    private val installer: UpdateInstaller,
    /** The version that runs now, and the time. */
    private val installed: AppVersion,
    private val now: () -> Long,
) {
    private val turn = Mutex()

    /** Whether the update that ended the last run is settled. One noted since then is under way. */
    private var settled = false
    private val doing = MutableStateFlow<UpdateStep?>(null)

    val step: StateFlow<UpdateStep?> = doing.asStateFlow()

    fun read(): UpdateState = state.read()

    /** Settles the update that ended the last run of the app, if one did. Only the first call does anything. */
    @Synchronized
    fun started() {
        if (settled) return
        settled = true
        val before = state.read()
        val after = before.afterStart(installed.code, now())
        if (after == before) return
        state.update { it.afterStart(installed.code, now()) }
        if (before.installing != null) download.clear()
    }

    /** The player has seen what the last automatic update changed. */
    fun seen() {
        state.update { it.copy(whatsNew = null) }
    }

    /** Asks GitHub for new versions. A failed check keeps those known. */
    suspend fun check() =
        turn.withLock {
            doing(UpdateStep.Checking) {
                val newer = source.list().newerThan(installed.code)
                state.update { before ->
                    val same = before.newer.firstOrNull()?.code == newer.firstOrNull()?.code
                    before.copy(
                        checkedAtMs = now(),
                        newer = newer,
                        problem = before.problem?.takeIf { same && it.ofVersion },
                    )
                }
            }
        }

    /**
     * Installs the newest version. An [automatic] update passes over one that failed a check and never has
     * Android ask. [whenFree] runs the install itself once nothing would be interrupted, or gives null when
     * something would. Does nothing while a check or another install is under way.
     */
    suspend fun install(
        automatic: Boolean,
        whenFree: suspend (suspend () -> InstallResult) -> InstallResult?,
    ): InstallResult? {
        started()
        if (!turn.tryLock()) return null
        return try {
            installNewest(automatic, whenFree)
        } finally {
            turn.unlock()
        }
    }

    private suspend fun installNewest(
        automatic: Boolean,
        whenFree: suspend (suspend () -> InstallResult) -> InstallResult?,
    ): InstallResult? {
        val known = state.read()
        val newer = known.newer
        val release = newer.firstOrNull()?.takeUnless { automatic && known.waitsForPlayer } ?: return null
        var result: InstallResult? = null
        doing(UpdateStep.Downloading(0, release.size)) {
            when (val got = download.get(release) { doing.value = UpdateStep.Downloading(it, release.size) }) {
                is UpdateDownload.Result.Refused ->
                    state.update {
                        it.copy(problem = UpdateProblem.of(got.problem), refused = it.refused + release.code)
                    }
                is UpdateDownload.Result.Ready -> {
                    result = whenFree { handOver(got.apk, Installing(installed.name, newer, automatic)) }
                    if (result == null && !automatic) state.update { it.copy(problem = UpdateProblem.WORKING) }
                }
            }
        }
        return result
    }

    private suspend fun handOver(
        apk: File,
        update: Installing,
    ): InstallResult {
        doing.value = UpdateStep.Installing
        // Android ends the app as it installs, so this is noted first.
        state.update { it.copy(installing = update, problem = null) }
        // The player can leave Android's question without an answer, and nothing syncs until this ends. After a late
        // answer, Android installs the update all the same, and a sync that began by then would be cut off.
        val result =
            try {
                withTimeoutOrNull(ANSWER_MS) { installer.install(apk, mayAsk = !update.automatic) }
                    ?: InstallResult.FAILED.also { awaitAndroid() }
            } catch (e: CancellationException) {
                // The installer gave up its session, so no later start may take this update for done.
                state.update { it.copy(installing = null) }
                throw e
            }
        if (result != InstallResult.INSTALLED) {
            val problem = UpdateProblem.NOT_INSTALLED.takeIf { result == InstallResult.FAILED }
            val asksFor =
                update.releases
                    .first()
                    .code
                    .takeIf { result == InstallResult.NEEDS_PLAYER || (update.automatic && problem != null) }
            state.update { it.copy(installing = null, problem = problem, asksFor = asksFor) }
        }
        return result
    }

    private suspend fun awaitAndroid() {
        withTimeoutOrNull(INSTALL_MS) { while (installer.isInstalling()) delay(LOOK_MS) }
    }

    private suspend fun doing(
        first: UpdateStep,
        block: suspend () -> Unit,
    ) {
        doing.value = first
        try {
            block()
        } catch (e: UpdateException) {
            state.update { it.copy(problem = UpdateProblem.of(e)) }
        } finally {
            doing.value = null
        }
    }

    private companion object {
        const val ANSWER_MS = 60_000L
        const val INSTALL_MS = 120_000L
        const val LOOK_MS = 1_000L
    }
}
