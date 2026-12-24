package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.DownloadNotWritten
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipFile
import kotlin.coroutines.cancellation.CancellationException

sealed interface PullOutcome {
    data object Pulled : PullOutcome

    /** The device's save changed since the last sync; nothing was replaced. */
    data object Conflict : PullOutcome

    /** This game couldn't be pulled; its record says why. */
    data class Failed(
        val reason: String,
    ) : PullOutcome

    data object SignedOut : PullOutcome

    /** RomM couldn't be reached or failed; try again later. */
    data class Retry(
        val reason: String,
    ) : PullOutcome
}

/** What pulls need besides RomM and sigil: where safety copies go, the time, and a folder for downloads. */
class PullEnvironment(
    val safety: SafetyCopies,
    val now: () -> Long,
    val tempDir: File,
)

/**
 * One emulator's save root as a sync run found it. [proceed] says whether a pull may still write;
 * when it says no, the pull stops before writing and answers [PullOutcome.Conflict].
 */
class PullPass(
    val run: EmulatorRun,
    val access: SaveRootAccess,
    val proceed: () -> Boolean = { true },
)

/** A pass over the emulator's plain [access], read through the run's redirects. */
fun EmulatorRun.pullPass(access: SaveRootAccess): PullPass = PullPass(this, Redirects(redirects).over(access, saveRoot))

/**
 * Brings a save or state down from RomM in place of the device's. The download comes first, so a
 * failed one changes nothing; then the files about to be replaced go to the safety copies; then
 * sigil, or for a state a plain write, puts RomM's copy in place. A restore that fails partway gets
 * the safety copy written back. The record changes only once the new files are in place.
 */
class PullRunner(
    private val client: SaveSource,
    private val restorer: SaveRestorer,
    private val records: JsonFileStore<SyncRecords>,
    private val settings: () -> Settings,
    private val environment: PullEnvironment,
) {
    val putBacks = PutBacks(environment.safety, records)

    /** [located] are the game's save files now, relative to the save root. */
    suspend fun pullSave(
        pass: PullPass,
        target: GameTarget,
        remote: RommSave,
        located: List<String>,
        overwriteLocal: Boolean,
    ): PullOutcome =
        withDevice { deviceId ->
            val identity = target.game.identity
            val unit = File(environment.tempDir.apply { mkdirs() }, "pull-${remote.id}.unit")
            try {
                when {
                    identity == null -> failed(target, pass.run.pkg, "The game has no ID to restore it by")
                    else ->
                        fetch(target, pass.run.pkg) { client.downloadSave(remote.id, deviceId, unit) }
                            ?: PullOutcome.Conflict.takeUnless { pass.proceed() }
                            ?: restore(
                                pass,
                                SaveRestore(
                                    target,
                                    identity,
                                    unit,
                                    located,
                                    overwriteLocal,
                                    TwoWayPlanner.remoteToken(remote),
                                ),
                            )
                }
            } finally {
                unit.delete()
            }
        }

    /**
     * Puts an older [version] of the game's save in place of the device's, asking nothing. Neither
     * sigil's state nor the record learns of it, so the next sync finds the save changed and uploads
     * it as the newest.
     */
    suspend fun restoreVersion(
        pass: PullPass,
        target: GameTarget,
        version: RommSave,
        located: List<String>,
    ): PullOutcome =
        withDevice { deviceId ->
            val identity = target.game.identity
            val unit = File(environment.tempDir.apply { mkdirs() }, "version-${version.id}.unit")
            try {
                when (identity) {
                    null -> failed(target, pass.run.pkg, "The game has no ID to restore it by")
                    else ->
                        fetch(target, pass.run.pkg) { client.downloadSave(version.id, deviceId, unit) }
                            ?: restore(pass, SaveRestore(target, identity, unit, located, true, null))
                }
            } finally {
                unit.delete()
            }
        }

    /** Writes RomM's [remote] state at [path], relative to the save root, as the game's [slot]. */
    suspend fun pullState(
        pass: PullPass,
        target: GameTarget,
        slot: Int,
        path: String,
        remote: RommState,
    ): PullOutcome =
        withDevice {
            val file = File(environment.tempDir.apply { mkdirs() }, "pull-state-${remote.id}")
            try {
                fetch(target, pass.run.pkg) { client.downloadState(remote.id, file) }
                    ?: place(pass, StatePlace(target, slot, path, remote), file)
            } finally {
                file.delete()
            }
        }

    /**
     * [token] is what the next sync compares with RomM's save, recorded once it's restored; an older
     * version has none, so the record stays as it was and the next sync uploads the save.
     */
    private class SaveRestore(
        val target: GameTarget,
        val identity: GameIdentity,
        val unit: File,
        val located: List<String>,
        val overwriteLocal: Boolean,
        val token: String?,
    )

    private class StatePlace(
        val target: GameTarget,
        val slot: Int,
        val path: String,
        val remote: RommState,
    )

    private suspend fun withDevice(block: suspend (String) -> PullOutcome): PullOutcome {
        val deviceId = settings().signedIn?.deviceId
        return if (deviceId == null) PullOutcome.SignedOut else block(deviceId)
    }

    /** Runs a download: null once it is done, else what became of the pull. */
    private suspend fun fetch(
        target: GameTarget,
        pkg: String,
        download: suspend () -> Unit,
    ): PullOutcome? =
        try {
            download()
            null
        } catch (_: RommException.Unauthorized) {
            PullOutcome.SignedOut
        } catch (e: RommException) {
            if (e.retryable) PullOutcome.Retry(e.message.orEmpty()) else failed(target, pkg, e.message.orEmpty())
        } catch (e: DownloadNotWritten) {
            failed(target, pkg, e.message.orEmpty())
        }

    /** A copy of the save as it is, to put back if the restore fails; a lost helper ends the run instead. */
    private suspend fun safetyCopy(
        pass: PullPass,
        save: SaveRestore,
    ): Result<File?> =
        try {
            Result.success(
                environment.safety.keep(save.target.game.path, pass.run.saveRoot, save.located) { path, into ->
                    pass.access.copy(path, into)
                },
            )
        } catch (e: HelperGone) {
            throw e
        } catch (e: IOException) {
            Result.failure(e)
        }

    private suspend fun restore(
        pass: PullPass,
        save: SaveRestore,
    ): PullOutcome {
        val run = pass.run
        val kept =
            safetyCopy(pass, save).getOrElse { e ->
                return failed(save.target, run.pkg, "Couldn't copy the save before replacing it: ${e.message}")
            }
        val key = "${save.identity.platform}/${run.definition.layout}"
        val request =
            CollectRequest(
                save.identity,
                run.definition.layout,
                save.target.contentPath,
                run.sigilRoot,
                run.listingFor(save.identity),
                run.optionsFor(save.identity),
                settings().profiles[run.pkg] ?: run.profile,
                records.read().sigilState[key]?.let { BASE64_IN.decode(it) },
                run.redirectsFor(save.identity),
            )
        // Whatever stops a restore partway, the safety copy goes back.
        val result =
            runCatching { restorer.restore(RestoreRequest(request, save.overwriteLocal), save.unit) }
                .getOrElse { e ->
                    if (e is CancellationException || e is Error) throw e
                    RestoreResult.Refused(RestoreResult.IO, e.message ?: e.javaClass.simpleName)
                }
        return when (result) {
            is RestoreResult.Restored -> {
                records.update { all ->
                    if (save.token != null) {
                        all
                            .withGame(save.target.game.path, save.target.romId, run.pkg) {
                                it.copy(
                                    contentHash = save.token,
                                    slot = Settings.SHARED_SLOT,
                                    pulledAtMs = environment.now(),
                                    lastError = null,
                                )
                            }.copy(sigilState = all.sigilState + (key to BASE64_OUT.encodeToString(result.state)))
                    } else {
                        all.withGame(save.target.game.path, save.target.romId, run.pkg) { it.copy(lastError = null) }
                    }
                }
                PullOutcome.Pulled
            }
            RestoreResult.Conflict -> PullOutcome.Conflict
            is RestoreResult.Refused ->
                if (result.code == RestoreResult.IO && kept != null && !putBacks.write(kept, pass.access)) {
                    // Half restored, and the copy couldn't go back either: the next run puts it back first.
                    putBacks.noteLeft(kept, pass.access)
                    failed(save.target, run.pkg, INCOMPLETE, pendingPutBack = kept.path)
                } else {
                    failed(save.target, run.pkg, listOfNotNull(result.code, result.problem).joinToString(": "))
                }
        }
    }

    private suspend fun place(
        pass: PullPass,
        state: StatePlace,
        file: File,
    ): PullOutcome {
        val run = pass.run
        val full = "${run.saveRoot}/${state.path}"
        if (!matchesRomm(file, state.remote.contentHash)) {
            val name = state.path.substringAfterLast('/')
            return failed(state.target, run.pkg, "RomM sent something other than $name, so it wasn't written")
        }
        return try {
            if (pass.access.exists(full)) {
                environment.safety.keep(state.target.game.path, run.saveRoot, listOf(state.path)) { path, into ->
                    pass.access.copy(path, into)
                }
            }
            pass.access.write(full, file)
            val sha = hexDigest("SHA-256", file)
            records.update { all ->
                all.withGame(state.target.game.path, state.target.romId, run.pkg) {
                    it.copy(
                        stateHashes = it.stateHashes + (state.slot to sha),
                        stateRemoteHashes =
                            state.remote.contentHash?.let { hash -> it.stateRemoteHashes + (state.slot to hash) }
                                ?: (it.stateRemoteHashes - state.slot),
                        pulledAtMs = environment.now(),
                        lastError = null,
                    )
                }
            }
            PullOutcome.Pulled
        } catch (e: HelperGone) {
            throw e
        } catch (e: IOException) {
            failed(state.target, run.pkg, "Couldn't write ${state.path.substringAfterLast('/')}: ${e.message}")
        }
    }

    private fun failed(
        target: GameTarget,
        pkg: String,
        message: String,
        pendingPutBack: String? = null,
    ): PullOutcome {
        records.update { all ->
            all.withGame(target.game.path, target.romId, pkg) {
                it.copy(lastError = message, pendingPutBack = pendingPutBack ?: it.pendingPutBack)
            }
        }
        return PullOutcome.Failed(message)
    }

    companion object {
        /** Noted on a game whose restore stopped partway, until its safety copy is back in place. */
        const val INCOMPLETE =
            "The restore stopped partway, so the save from before it goes back in place on the next sync"
        private val BASE64_IN: Base64.Decoder = Base64.getDecoder()
        private val BASE64_OUT: Base64.Encoder = Base64.getEncoder()
    }
}

/**
 * Whether [file] is the state RomM listed. RomM hashes a state as the MD5 of its bytes, or its own
 * way when the state is a zip archive; a zip, or a state listed without a hash, isn't checked.
 */
private fun matchesRomm(
    file: File,
    hash: String?,
): Boolean =
    hash == null ||
        runCatching { ZipFile(file).close() }.isSuccess ||
        hexDigest("MD5", file).equals(hash, ignoreCase = true)

private fun hexDigest(
    algorithm: String,
    file: File,
): String {
    val digest = MessageDigest.getInstance(algorithm)
    file.inputStream().use { input ->
        val buffer = ByteArray(BUFFER)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private const val BUFFER = 64 * 1024
