package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.collectRequest
import io.github.theprismsystem.savehalla.core.backup.settled
import io.github.theprismsystem.savehalla.core.backup.sigilStateFor
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.backup.withSigilState
import io.github.theprismsystem.savehalla.core.backup.withState
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.library.FileHasher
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
import java.util.zip.ZipFile

sealed interface PullOutcome {
    data object Pulled : PullOutcome

    /** The device's save changed since the last sync; nothing was replaced. */
    data object Conflict : PullOutcome

    /** The emulator runs now, or is about to; nothing was replaced. */
    data object Running : PullOutcome

    /** This game couldn't be pulled, and its save is as it was; its record says why. */
    data class Failed(
        val reason: String,
    ) : PullOutcome

    /** The restore stopped partway, and the save from before it goes back only on the next run. */
    data object Incomplete : PullOutcome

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
 * One emulator's save root as a sync run found it. [proceed] is asked right before each write whether
 * the emulator is still closed or held; when it says no, the pull answers [PullOutcome.Running].
 */
class PullPass(
    val run: EmulatorRun,
    val access: SaveRootAccess,
    val proceed: suspend () -> Boolean,
)

/** A pass over the emulator's plain [access], read through the run's redirects. */
fun EmulatorRun.pullPass(
    access: SaveRootAccess,
    proceed: suspend () -> Boolean,
): PullPass = PullPass(this, Redirects(redirects).over(access, saveRoot), proceed)

/**
 * Brings a save or state down from RomM in place of the device's. The download comes first, so a
 * failed one changes nothing; then the files about to be replaced go to the safety copies; then
 * sigil, or for a state a plain write, puts RomM's copy in place. The record changes only once the
 * new files are in place, and an answer that asked for them is used up with it.
 */
class PullRunner(
    private val client: SaveSource,
    private val restorer: SaveRestorer,
    private val records: JsonFileStore<SyncRecords>,
    private val settings: () -> Settings,
    private val environment: PullEnvironment,
) {
    val putBacks = PutBacks(environment.safety, records)
    private val replace = GuardedReplace(records, environment.safety, putBacks)

    /** [located] are the game's save files now, relative to the save root. */
    suspend fun pullSave(
        pass: PullPass,
        target: GameTarget,
        remote: RommSave,
        located: List<String>,
        overwriteLocal: Boolean,
    ): PullOutcome =
        downloadAndRestore(pass, target, remote) { identity, unit ->
            SaveRestore(target, identity, unit, located, overwriteLocal, remote)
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
        downloadAndRestore(pass, target, version) { identity, unit ->
            SaveRestore(target, identity, unit, located, true, null)
        }

    /**
     * Puts the files of a safety [copy] back in place of [replaced], the game's files now. As after
     * [restoreVersion], the next sync uploads them as the newest.
     */
    suspend fun restoreCopy(
        pass: PullPass,
        target: GameTarget,
        copy: SafetyCopy,
        replaced: List<String>,
    ): PullOutcome {
        val root = pass.run.saveRoot
        val there = copy.paths.filter { pass.access.exists("$root/$it") }
        return when {
            KeptCopy(copy.folder).whole() == null -> records.failed(target, pass.run.pkg, COPY_GONE)
            !pass.proceed() -> PullOutcome.Running
            else ->
                replace.run(pass, target, (there + replaced).distinct(), { all, _ ->
                    all.withGame(target.game.path, target.romId, pass.run.pkg) { it.copy(lastError = null) }
                }) { note ->
                    copy.paths.forEach { path ->
                        note("$root/$path", path !in there)
                        pass.access.write("$root/$path", File(copy.folder, path))
                    }
                    (replaced - copy.paths.toSet()).forEach { pass.access.remove("$root/$it") }
                    RestoreResult.Restored("", ByteArray(0))
                }
        }
    }

    /** Downloads [save] to a temporary file, then restores it as [restoreOf] says. */
    private suspend fun downloadAndRestore(
        pass: PullPass,
        target: GameTarget,
        save: RommSave,
        restoreOf: (GameIdentity, File) -> SaveRestore,
    ): PullOutcome =
        withDevice { deviceId ->
            val pkg = pass.run.pkg
            val identity = target.game.identity
            val unit = File(environment.tempDir.apply { mkdirs() }, "pull-${save.id}.unit")
            try {
                when (identity) {
                    null -> records.failed(target, pkg, "The game has no ID to restore it by")
                    else ->
                        fetch(target, pkg) { client.downloadSave(save.id, deviceId, unit) }
                            ?: (if (isWhole(unit, save)) null else records.failed(target, pkg, WRONG_SAVE))
                            ?: PullOutcome.Running.takeUnless { pass.proceed() }
                            ?: restore(pass, restoreOf(identity, unit))
                }
            } finally {
                unit.delete()
            }
        }

    /**
     * Writes RomM's [remote] state at [path], relative to the save root, as the game's [slot], in place
     * of the file [seen] when that was decided. One that changed since answers [PullOutcome.Conflict].
     */
    suspend fun pullState(
        pass: PullPass,
        target: GameTarget,
        state: StateDecision,
        remote: RommState,
        seen: FileEntry?,
    ): PullOutcome =
        withDevice {
            val file = File(environment.tempDir.apply { mkdirs() }, "pull-state-${remote.id}")
            try {
                fetch(target, pass.run.pkg) { client.downloadState(remote.id, file) }
                    ?: PullOutcome.Running.takeUnless { pass.proceed() }
                    ?: place(pass, StatePlace(target, state.slot, state.path, remote, seen), file)
            } finally {
                file.delete()
            }
        }

    private class StatePlace(
        val target: GameTarget,
        val slot: Int,
        val path: String,
        val remote: RommState,
        val seen: FileEntry?,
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
            if (e.retryable) {
                PullOutcome.Retry(e.message.orEmpty())
            } else {
                records.failed(target, pkg, e.message.orEmpty())
            }
        } catch (e: DownloadNotWritten) {
            records.failed(target, pkg, e.message.orEmpty())
        }

    private suspend fun restore(
        pass: PullPass,
        save: SaveRestore,
    ): PullOutcome {
        val run = pass.run
        val layout = run.definition.layout
        val state = records.read().sigilStateFor(save.identity, layout)
        val collect = run.collectRequest(save.identity, save.target.contentPath, settings().profiles, state)
        val listed = collect.listing.map { "${collect.saveRoot}/$it" }.toSet()
        return replace.run(pass, save.target, save.located, { all, done ->
            restored(all, run, save, done, environment.now())
        }) { note ->
            val request = RestoreRequest(collect, save.overwriteLocal) { note(it, it !in listed) }
            restorer.restore(request, save.unit)
        }
    }

    private suspend fun place(
        pass: PullPass,
        state: StatePlace,
        file: File,
    ): PullOutcome {
        val run = pass.run
        val name = state.path.substringAfterLast('/')
        if (!matchesRomm(file, state.remote.contentHash)) {
            return records.failed(state.target, run.pkg, "RomM sent something other than $name, so it wasn't written")
        }
        return try {
            replaceState(pass, state, file)
        } catch (e: HelperGone) {
            throw e
        } catch (e: IOException) {
            records.failed(state.target, run.pkg, "Couldn't write $name: ${e.message}")
        }
    }

    private suspend fun replaceState(
        pass: PullPass,
        state: StatePlace,
        file: File,
    ): PullOutcome {
        val run = pass.run
        val path = state.target.game.path
        val full = "${run.saveRoot}/${state.path}"
        val now = if (pass.access.exists(full)) pass.access.fileAt(full) else null
        if (SaveSnapshot.differs(now, state.seen)) return PullOutcome.Conflict
        if (now != null) {
            environment.safety.keep(
                path,
                run.saveRoot,
                listOf(state.path),
            ) { from, into -> pass.access.copy(from, into) }
        }
        pass.access.write(full, file)
        val sha = FileHasher.sha256(file)
        val written =
            pass.access
                .fileAt(full)
                ?.let { mapOf(state.path to it.copy(path = state.path)) }
                .orEmpty()
        records.update { all ->
            all
                .withGame(path, state.target.romId, run.pkg) {
                    it.withState(state.slot, sha, state.remote.version).copy(
                        snapshot = it.snapshot + written,
                        pulledAtMs = environment.now(),
                        lastError = null,
                    )
                }.settled(Conflicts.key(run.pkg, path, state.slot))
        }
        return PullOutcome.Pulled
    }

    companion object {
        /** Noted on a game whose restore stopped partway, until its safety copy is back in place. */
        const val INCOMPLETE =
            "The restore stopped partway, so the save from before it goes back in place on the next sync"
        private const val WRONG_SAVE = "RomM sent something other than the save, so it wasn't restored"
        private const val COPY_GONE = "That safety copy is gone or damaged"
    }
}

/**
 * Whether [unit] has the size RomM listed for [save]. A save's hash is of what's in it, which only sigil
 * can tell, so the size is what shows a proxy's page or a cut-off file sent in its place.
 */
private fun isWhole(
    unit: File,
    save: RommSave,
): Boolean = save.sizeBytes == null || save.sizeBytes == unit.length()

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
        FileHasher.hash(file).md5.equals(hash, ignoreCase = true)

/**
 * [pulled] is RomM's save the next sync compares with, recorded once it's restored; an older
 * version has none, so the record stays as it was and the next sync uploads the save.
 */
private class SaveRestore(
    val target: GameTarget,
    val identity: GameIdentity,
    val unit: File,
    val located: List<String>,
    val overwriteLocal: Boolean,
    val pulled: RommSave?,
)

/** [all] once [save] is in place, at [nowMs]. */
private fun restored(
    all: SyncRecords,
    run: EmulatorRun,
    save: SaveRestore,
    result: RestoreResult.Restored,
    nowMs: Long,
): SyncRecords {
    val path = save.target.game.path
    val pulled = save.pulled ?: return all.withGame(path, save.target.romId, run.pkg) { it.copy(lastError = null) }
    return all
        .withGame(path, save.target.romId, run.pkg) {
            it.copy(
                contentHash = pulled.contentHash,
                pulledSaveId = pulled.id.takeIf { pulled.contentHash == null },
                syncedSaveAt = pulled.updatedAt,
                slot = Settings.SHARED_SLOT,
                pulledAtMs = nowMs,
                lastError = null,
            )
        }.withSigilState(save.identity, run.definition.layout, result.state)
        .settled(Conflicts.key(run.pkg, path, null))
}
