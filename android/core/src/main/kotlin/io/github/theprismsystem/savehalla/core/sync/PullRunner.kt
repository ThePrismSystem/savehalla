package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.collectRequest
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.recordOf
import io.github.theprismsystem.savehalla.core.backup.settled
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.backup.withState
import io.github.theprismsystem.savehalla.core.backup.withUnclaimed
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
import io.github.theprismsystem.savehalla.core.files.withTemp
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.DownloadNotWritten
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.SaveFamilies
import io.github.theprismsystem.savehalla.core.share.SharedUnit
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

sealed interface PullOutcome {
    data object Pulled : PullOutcome

    /** The device's save changed since the last sync. Nothing was replaced. */
    data object Conflict : PullOutcome

    /** The emulator runs now, or is about to. Nothing was replaced. */
    data object Running : PullOutcome

    /**
     * This game couldn't be pulled, and its save is as it was. Its record says why. [putBack] are the files that
     * were written and went back, by path below the save root.
     */
    data class Failed(
        val reason: String,
        val putBack: Map<String, PutBackFile> = emptyMap(),
    ) : PullOutcome

    /** The restore stopped partway, and the save from before it goes back only on the next run. */
    data object Incomplete : PullOutcome

    /** Sigil can't tell which of the emulator's profiles the save is for. Nothing was replaced. */
    data class NeedsProfile(
        val profiles: List<String>,
    ) : PullOutcome

    data object SignedOut : PullOutcome

    /** RomM couldn't be reached or failed. Try again later. */
    data class Retry(
        val reason: String,
    ) : PullOutcome
}

/**
 * What pulls need besides RomM and sigil: where safety copies go, the time, and a folder for
 * downloads. [askEvery] is how often a restore under way asks whether it may go on.
 */
class PullEnvironment(
    val safety: SafetyCopies,
    val now: () -> Long,
    val tempDir: File,
    val askEvery: Duration = 500.milliseconds,
    /** How to reach one game's saves on an Xbox drive image, which is too large to copy. */
    val drives: DriveSaves? = null,
    /** Collects a save again when sigil refuses a restore for what its state says of it. */
    val collector: SaveCollector? = null,
)

/**
 * A game's save files on the device: their [paths] below the save root. [seen] is what they were when a
 * pull was decided. When one changed since, the pull answers [PullOutcome.Conflict]. So it does when [look], which
 * finds the game's files again, gives a new one. Sigil sees that itself, unless it is to replace the save anyway, so
 * only then is there a look.
 */
class SaveFiles(
    val paths: List<String>,
    val seen: Map<String, FileEntry> = emptyMap(),
    internal val look: (suspend () -> Set<String>)? = null,
) {
    constructor(seen: Map<String, FileEntry>, look: (suspend () -> Set<String>)? = null) :
        this(seen.keys.toList(), seen, look)
}

/**
 * One emulator's save root as a sync run found it. [proceed] is asked right before each write
 * whether the emulator is still closed or held. When it says no, the pull answers
 * [PullOutcome.Running].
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
 * Brings a save or state down from RomM in place of the device's. The order keeps the device's save
 * safe:
 * 1. The download comes first, so a failed one changes nothing.
 * 2. The files about to be replaced go to the safety copies.
 * 3. Sigil, or for a state a plain write, puts RomM's copy in place.
 * 4. The record changes only once the new files are in place. An answer that asked for them is used
 * up with it.
 */
class PullRunner(
    private val client: SaveSource,
    private val restorer: SaveRestorer,
    internal val records: JsonFileStore<SyncRecords>,
    internal val settings: () -> Settings,
    internal val environment: PullEnvironment,
) {
    val putBacks = PutBacks(environment.safety, records, environment.drives)
    private val made = MadeFiles()
    private val replace = GuardedReplace(records, environment.safety, putBacks, environment.askEvery)

    /** Puts RomM's save [remote] in place of the game's files [here]. */
    suspend fun pullSave(
        pass: PullPass,
        target: GameTarget,
        remote: RommSave,
        here: SaveFiles,
        overwriteLocal: Boolean,
    ): PullOutcome =
        downloadAndRestore(pass, target, remote) { identity, unit ->
            SaveRestore(target, identity, NamedUnit(unit, remote.fileName), here, overwriteLocal, SyncedAs.of(remote))
        }

    /**
     * Puts an older [version] of the game's save in place of the device's, asking nothing. The record
     * notes that the player put it back, so the next sync uploads it as the newest.
     */
    suspend fun restoreVersion(
        pass: PullPass,
        target: GameTarget,
        version: RommSave,
        located: List<String>,
    ): PullOutcome =
        if (version.emulator in
            SaveFamilies.layoutsWith(pass.run.definition.layout, target.game.platform.orEmpty())
        ) {
            downloadAndRestore(pass, target, version) { identity, unit ->
                SaveRestore(target, identity, NamedUnit(unit, version.fileName), SaveFiles(located), true, null)
            }
        } else {
            PullOutcome.Failed(OTHER_EMULATOR)
        }

    /**
     * Puts the save [unit] of another emulator in place of the game's files [here]. With [synced], RomM has that
     * save already, for both emulators. Else the next sync uploads it as the newest, as after [restoreVersion].
     */
    suspend fun restoreUnit(
        pass: PullPass,
        target: GameTarget,
        unit: SharedUnit,
        here: SaveFiles,
        synced: SyncedAs? = null,
    ): PullOutcome {
        val identity = target.game.identity
        val noCard = identity?.let(pass.run::noCardFor)
        return when {
            identity == null -> records.failed(target, pass.run.pkg, NO_ID)
            noCard != null -> records.failed(target, pass.run.pkg, noCard)
            !pass.proceed() -> PullOutcome.Running
            pass.changedSince(here.seen) -> PullOutcome.Conflict
            else -> restore(pass, SaveRestore(target, identity, NamedUnit(unit.file, unit.name), here, true, synced))
        }
    }

    /**
     * Puts the files of a safety [copy] back in place of [replaced], the game's files now. As after
     * [restoreVersion], the next sync uploads them as the newest. A copy that [isState] says nothing of the save, which
     * stays as it was last synced. The state is uploaded as it differs from the one last synced.
     */
    suspend fun restoreCopy(
        pass: PullPass,
        target: GameTarget,
        copy: SafetyCopy,
        replaced: List<String>,
        isState: Boolean = false,
    ): PullOutcome {
        val root = pass.run.saveRoot
        val files = copy.filesFor(target, root)
        val there = copy.paths.filter { it in files }.filter { pass.access.exists("$root/$it") }
        val key = GameKey(pass.run.pkg, target.game.path)
        val waiting = records.read().waitingFiles(key)
        val unusable =
            whyUnusable(copy, files)
                ?: pass.halfRestored(files.values + replaced.map { "$root/$it" }, waiting)
        val game = target.game.identity
        return when {
            pass.isOnDrive && game == null -> records.failed(target, pass.run.pkg, NO_ID)
            unusable != null -> records.failed(target, pass.run.pkg, unusable)
            pass.isOnDrive && copy.paths.all { File(copy.folder, it).length() == 0L } ->
                records.failed(target, pass.run.pkg, COPY_EMPTY)
            pass.isOnDrive && XboxDriveImage.isIn(copy.paths) != XboxDriveImage.isIn(pass.run.listing) ->
                records.failed(target, pass.run.pkg, COPY_OTHER_DRIVE)
            !pass.proceed() -> PullOutcome.Running
            else -> {
                val onDrive = pass.onDrive(game, environment.drives)
                replace.run(onDrive, target, (there + replaced).distinct(), { all, _ ->
                    all
                        .withGame(target.game.path, target.romId, pass.run.pkg) {
                            it.restoredFrom(copy, isState)
                        }.withStateMoved(key, replaced.filter { it in pass.run.definition.autoStatesOf(target) })
                }) { note ->
                    files.forEach { (name, path) ->
                        note(path, false)
                        onDrive.access.write(path, File(copy.folder, name))
                    }
                    (replaced - copy.paths.toSet()).forEach {
                        note("$root/$it", false)
                        onDrive.access.remove("$root/$it")
                    }
                    RestoreResult.Restored(ByteArray(0))
                }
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
            client.noting(save, deviceId, environment.tempDir, "pull-${save.id}.unit") { unit ->
                when (identity) {
                    null -> records.failed(target, pkg, NO_ID)
                    else ->
                        pass.run.noCardFor(identity)?.let { records.failed(target, pkg, it) }
                            ?: fetch(target, pkg) { client.downloadSave(save.id, deviceId, unit) }
                            ?: (if (isWhole(unit, save)) null else records.failed(target, pkg, WRONG_SAVE))
                            ?: (if (pass.run.holdsOthers(unit, identity)) records.failed(target, pkg, OTHERS) else null)
                            ?: PullOutcome.Running.takeUnless { pass.proceed() }
                            ?: restoreOf(identity, unit).let { save ->
                                val isStale = pass.changedBefore(save, records.read())
                                if (isStale) PullOutcome.Conflict else restore(pass, save)
                            }
                }
            }
        }

    /**
     * Writes RomM's [remote] state at [path], relative to the save root, as the game's [state], in place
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
            environment.tempDir.withTemp("pull-state-${remote.id}") { file ->
                fetch(target, pass.run.pkg, state.path) { client.downloadState(remote.id, file) }
                    ?: PullOutcome.Running.takeUnless { pass.proceed() }
                    ?: place(pass, StatePlace(target, state.slot, state.path, remote, seen), file)
            }
        }

    private class StatePlace(
        val target: GameTarget,
        val slot: Int,
        val path: String,
        val remote: RommState,
        val seen: FileEntry?,
    )

    /** Runs a download: null once it is done, else what became of the pull. */
    private suspend fun fetch(
        target: GameTarget,
        pkg: String,
        state: String? = null,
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
                records.failed(target, pkg, e.message.orEmpty(), state)
            }
        } catch (e: DownloadNotWritten) {
            records.failed(target, pkg, e.message.orEmpty(), state)
        }

    private suspend fun restore(
        pass: PullPass,
        save: SaveRestore,
    ): PullOutcome {
        val run = pass.run
        val content =
            run.restorePath(save.target, save.identity) ?: return records.failed(save.target, run.pkg, UNNAMED_CARD)
        val target = save.target.copy(contentPath = content)
        val asked = run.collectRequest(target, save.identity, settings().profiles, records.read())
        val pathOf = { at: String -> run.pathFor(asked.n64?.onDevice(at) ?: at, save.identity) }
        // An earlier pull of this run can have made the card that this game goes on.
        val collect = made.listedIn(asked, pathOf)
        val auto = pass.autoStates(save.target)
        val files = (save.here.paths + auto).distinct()
        return replace.run(pass.onDrive(save.identity, environment.drives), save.target, files, { all, done ->
            val profile = settings().profileOf(run.pkg, run.profile).orEmpty()
            restored(all, run, save, done, environment.now()).let { now ->
                now
                    .withGame(save.target.game.path, save.target.romId, run.pkg) { it.copy(profile = profile) }
                    .withStateMoved(GameKey(run.pkg, save.target.game.path), auto)
            }
        }) { note ->
            val isOver = records.read().isReplacedUnasked(run, save)
            val waiting = records.read().waitingFiles(GameKey(run.pkg, save.target.game.path))
            val temp = environment.tempDir.apply { mkdirs() }
            val guards = RestoreGuards(pass, collect, temp, waiting, made.savesOfNamesakes(save.target))
            val record = records.read().game(run.pkg, save.target.game.path).forRom(save.target.romId)
            val request =
                RestoreRequest(collect, isOver, save.unit.name) { path ->
                    val to = pathOf(path)
                    // Sigil writes from its own thread and waits for this.
                    runBlocking {
                        guards.beforeWrite(path, to)
                        note(to, guards.isOthers(path))
                    }
                }
            val restore: suspend (
                RestoreRequest,
            ) -> RestoreResult = { guards.over { restorer.restore(it, save.unit.file) } }
            val done = environment.collector?.restoring(request, record, temp, restore) ?: restore(request)
            done.also { result ->
                if (result is RestoreResult.Restored) {
                    made.note(guards.written, pass.access, save.target)
                    auto.map { "${run.saveRoot}/$it" }.forEach {
                        note(it, false)
                        pass.access.remove(it)
                    }
                }
                val names = ((result as? RestoreResult.Refused)?.why as? Refusal.Exists)?.names.orEmpty()
                val platform = save.target.game.platform
                if (names.isNotEmpty() && platform != null) {
                    records.update { it.withUnclaimed(run.pkg, run.definition.layout, platform, names, more = true) }
                }
            }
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
            val why = "RomM sent something other than $name, so it wasn't written"
            return records.failed(state.target, run.pkg, why, state.path)
        }
        return try {
            replaceState(pass, state, file)
        } catch (e: HelperUnavailable) {
            throw e
        } catch (e: IOException) {
            records.failed(state.target, run.pkg, "Couldn't write $name: ${e.message}", state.path)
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
        val kept =
            now?.let {
                environment.safety.keep(path, run.saveRoot, listOf(state.path)) { from, into ->
                    pass.access.copy(from, into)
                }
            }
        // A state can take a while to copy, and the player can start the emulator meanwhile.
        return if (pass.proceed()) {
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
                        it
                            .withState(
                                state.path,
                                state.remote.recordOf(state.slot, sha, run.stateFolder(state.path)),
                            ).copy(
                                snapshot = it.snapshot + written,
                                pulledAtMs = environment.now(),
                                errors = it.errors.stateSynced(state.path),
                            )
                    }.settled(ConflictKey(GameKey(run.pkg, path), state.path))
            }
            PullOutcome.Pulled
        } else {
            kept?.deleteRecursively()
            PullOutcome.Running
        }
    }

    companion object {
        /** Why [copy], of which [files] are to be restored, can't be, or null. */
        private fun whyUnusable(
            copy: SafetyCopy,
            files: Map<String, String>,
        ): String? =
            when {
                KeptCopy(copy.folder).whole(read = true) == null -> COPY_GONE
                files.isEmpty() -> COPY_OTHERS
                SwitchFolders.holdOthers(copy.paths) -> COPY_MIXED
                else -> null
            }

        /** Noted on a game whose restore stopped partway, until its safety copy is back in place. */
        const val INCOMPLETE =
            "The restore stopped partway, so the save from before it goes back in place on the next sync"
        private const val OTHER_EMULATOR = "Another emulator made this save, and this one can't read it."
        private const val NO_ID = "The game has no ID to restore it by"
        private const val WRONG_SAVE = "RomM sent something other than the save, so it wasn't restored"
        private const val OTHERS =
            "RomM's save of this game also holds saves of other games, so it wasn't restored. " +
                "Delete that save in RomM, or restore an older save."
        private const val UNNAMED_CARD =
            "This game has no memory card yet, and SaveHalla can't tell what the emulator will call it. " +
                "Save once in the game, then sync again."

        private const val COPY_MIXED = "That backup also holds saves of other games, so it wasn't restored"
        private const val COPY_OTHERS =
            "That backup only holds the save of another game with the same ID, so it wasn't restored"
        private const val COPY_EMPTY =
            "The game had no save when that backup was made, and SaveHalla can't remove a save from the Xbox drive"
        private const val COPY_OTHER_DRIVE =
            "That backup is of another kind of Xbox drive than X1 BOX has now, so it wasn't restored. " +
                "One is a drive image, and the other is folders."
        internal const val COPY_GONE = "That backup is gone or damaged"
    }
}

/** [pull] with a file called [name] in [dir] for the download of [save]. RomM hears once the save is in place. */
private suspend fun SaveSource.noting(
    save: RommSave,
    deviceId: String,
    dir: File,
    name: String,
    pull: suspend (File) -> PullOutcome,
): PullOutcome {
    val outcome = dir.withTemp(name) { pull(it) }
    if (outcome == PullOutcome.Pulled) noteHad(save, deviceId)
    return outcome
}

/** Runs [block] with this device's ID at RomM. */
private suspend fun PullRunner.withDevice(block: suspend (String) -> PullOutcome): PullOutcome {
    val deviceId = settings().signedIn?.deviceId
    return if (deviceId == null) PullOutcome.SignedOut else block(deviceId)
}

/** Runs [restore] with a private copy of [copy], which is [game]'s and can have moved since it was listed. */
internal suspend fun PullRunner.withPrivate(
    copy: SafetyCopy,
    game: String,
    restore: suspend (SafetyCopy) -> PullOutcome,
): PullOutcome {
    val temp = File(environment.tempDir, "backup")
    val safety = environment.safety
    return try {
        val brought =
            safety.brought(copy, game, temp)
                ?: safety
                    .of(
                        game,
                    ).firstOrNull { it.folder.name == copy.folder.name }
                    ?.let { safety.brought(it, game, temp) }
        brought?.let { restore(it) } ?: PullOutcome.Failed(PullRunner.COPY_GONE)
    } finally {
        temp.deleteRecursively()
    }
}
