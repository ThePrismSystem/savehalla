package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CardTitles
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.claimedBy
import io.github.theprismsystem.savehalla.core.backup.collectRequest
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.lostState
import io.github.theprismsystem.savehalla.core.backup.recordOf
import io.github.theprismsystem.savehalla.core.backup.settled
import io.github.theprismsystem.savehalla.core.backup.sigilStateFor
import io.github.theprismsystem.savehalla.core.backup.syncedWith
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.backup.withSigilState
import io.github.theprismsystem.savehalla.core.backup.withState
import io.github.theprismsystem.savehalla.core.backup.withUnclaimed
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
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
)

/**
 * A game's save files on the device: their [paths] below the save root. [seen] is what they were when a
 * pull was decided. When one changed since, the pull answers [PullOutcome.Conflict].
 */
class SaveFiles(
    val paths: List<String>,
    val seen: Map<String, FileEntry> = emptyMap(),
) {
    constructor(seen: Map<String, FileEntry>) : this(seen.keys.toList(), seen)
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
        return when {
            identity == null -> records.failed(target, pass.run.pkg, NO_ID)
            !pass.proceed() -> PullOutcome.Running
            pass.changedSince(here.seen) -> PullOutcome.Conflict
            else -> restore(pass, SaveRestore(target, identity, NamedUnit(unit.file, unit.name), here, true, synced))
        }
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
        val files = copy.filesFor(target, root)
        val there = copy.paths.filter { it in files }.filter { pass.access.exists("$root/$it") }
        val unusable = whyUnusable(copy, files)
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
                    all.withGame(target.game.path, target.romId, pass.run.pkg) {
                        it.copy(errors = copy.restoredIn(it), putBackHere = true, copyOf = null)
                    }
                }) { note ->
                    files.forEach { (name, path) ->
                        note(path)
                        onDrive.access.write(path, File(copy.folder, name))
                    }
                    (replaced - copy.paths.toSet()).forEach {
                        note("$root/$it")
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
            val unit = File(environment.tempDir.apply { mkdirs() }, "pull-${save.id}.unit")
            try {
                when (identity) {
                    null -> records.failed(target, pkg, NO_ID)
                    else ->
                        fetch(target, pkg) { client.downloadSave(save.id, deviceId, unit) }
                            ?: (if (isWhole(unit, save)) null else records.failed(target, pkg, WRONG_SAVE))
                            ?: (if (pass.run.holdsOthers(unit, identity)) records.failed(target, pkg, OTHERS) else null)
                            ?: PullOutcome.Running.takeUnless { pass.proceed() }
                            ?: restoreOf(identity, unit).let { save ->
                                if (pass.changedSince(save.here.seen)) PullOutcome.Conflict else restore(pass, save)
                            }
                }
            } finally {
                unit.delete()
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
            val file = File(environment.tempDir.apply { mkdirs() }, "pull-state-${remote.id}")
            try {
                fetch(target, pass.run.pkg, state.path) { client.downloadState(remote.id, file) }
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
        val layout = run.definition.layout
        val content =
            run.restorePath(save.target, save.identity) ?: return records.failed(save.target, run.pkg, UNNAMED_CARD)
        val state = records.read().sigilStateFor(run.pkg, save.identity, layout)
        val asked =
            run.collectRequest(
                save.target.copy(contentPath = content),
                save.identity,
                settings().profiles,
                state,
                records.read().claimedBy(run.pkg, layout, save.target.game.path),
            )
        val pathOf = { at: String -> run.pathFor(asked.n64?.onDevice(at) ?: at, save.identity) }
        // An earlier pull of this run can have made the card that this game goes on.
        val collect = made.listedIn(asked, pathOf)
        return replace.run(pass.onDrive(save.identity, environment.drives), save.target, save.here.paths, { all, done ->
            val profile = settings().profileOf(run.pkg, run.profile).orEmpty()
            restored(all, run, save, done, environment.now()).let { now ->
                now.withGame(save.target.game.path, save.target.romId, run.pkg) { it.copy(profile = profile) }
            }
        }) { note ->
            val known = records.read()
            val record = known.game(run.pkg, save.target.game.path).forRom(save.target.romId)
            // The record already told that the save on the device is the one last synced.
            val settled = record?.sigilBehind == true || known.lostState(run.pkg, save.identity, layout, record)
            val guards = RestoreGuards(pass, collect, environment.tempDir.apply { mkdirs() })
            val request =
                RestoreRequest(collect, save.overwriteLocal || settled, save.unit.name) { path ->
                    val to = pathOf(path)
                    // Sigil writes from its own thread and waits for this.
                    runBlocking {
                        guards.beforeWrite(path, to)
                        note(to)
                    }
                }
            guards.over { restorer.restore(request, save.unit.file) }.also { result ->
                if (result is RestoreResult.Restored) made.note(guards.written, pass.access)
                val names = ((result as? RestoreResult.Refused)?.why as? Refusal.Exists)?.names.orEmpty()
                val platform = save.target.game.platform
                if (names.isNotEmpty() && platform != null) {
                    records.update { it.withUnclaimed(run.pkg, layout, platform, names, more = true) }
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
        return PullOutcome.Pulled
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

/**
 * The content path to restore [target]'s save under. For an emulator that names a card after the
 * game's title, this has the title its card has. A game without a card gets the title it should
 * have. Null when that can't be told.
 */
private fun EmulatorRun.restorePath(
    target: GameTarget,
    identity: GameIdentity,
): String? {
    val byTitle = definition.cardsNamedByTitle && optionsFor(identity)[CARD_TYPE] == PER_TITLE
    val unnamed = byTitle && target.contentPath in target.paths
    return if (unnamed) CardTitles.guessFor(target) else target.contentPath
}

private const val CARD_TYPE = "Card1Type"
private const val PER_TITLE = "PerGameTitle"

/**
 * Whether [unit] has the size RomM listed for [save]. A save's hash is of what's in it, which only
 * sigil can tell. So the size is what shows a proxy's page or a cut-off file sent in its place.
 */
private fun isWhole(
    unit: File,
    save: RommSave,
): Boolean = save.sizeBytes == null || save.sizeBytes == unit.length()

/** Whether the save in [unit] has files of other Switch games than [game], as earlier versions could upload. */
private fun EmulatorRun.holdsOthers(
    unit: File,
    game: GameIdentity,
): Boolean =
    definition.layout == SwitchFolders.LAYOUT &&
        ZipNames.of(unit).orEmpty().any { SwitchFolders.isOfAnother(it, game.titleId) }

/**
 * Whether [file] is the state RomM listed. RomM hashes a state as the MD5 of its bytes, or its own
 * way when the state is a zip archive. A zip, or a state listed without a hash, isn't checked.
 */
private fun matchesRomm(
    file: File,
    hash: String?,
): Boolean =
    hash == null ||
        ZipNames.of(file) != null ||
        FileHasher.hash(file).md5.equals(hash, ignoreCase = true)

/** A downloaded save and the name RomM has for it, by which sigil tells which of a console's memories it's for. */
private class NamedUnit(
    val file: File,
    val name: String,
)

/**
 * [pulled] is RomM's save the next sync compares with, recorded once it's restored. An older
 * version has none, and the record says to upload it instead.
 */
private class SaveRestore(
    val target: GameTarget,
    val identity: GameIdentity,
    val unit: NamedUnit,
    val here: SaveFiles,
    val overwriteLocal: Boolean,
    val pulled: SyncedAs?,
)

/** Whether any of the save files [seen], by path below the save root, is gone or changed. */
private suspend fun PullPass.changedSince(seen: Map<String, FileEntry>): Boolean =
    seen.entries.groupBy({ it.key.substringBeforeLast('/', "") }).any { (folder, files) ->
        val path = if (folder.isEmpty()) run.saveRoot else "${run.saveRoot}/$folder"
        val now =
            access
                .walk(path, 1)
                ?.entries
                .orEmpty()
                .associateBy { it.path }
        files.any { (file, entry) -> SaveSnapshot.differs(now[file.substringAfterLast('/')], entry) }
    }

/** [all] once [save] is in place, at [nowMs]. */
private fun restored(
    all: SyncRecords,
    run: EmulatorRun,
    save: SaveRestore,
    result: RestoreResult.Restored,
    nowMs: Long,
): SyncRecords {
    val path = save.target.game.path
    val pulled = save.pulled
    val recorded =
        all.withGame(path, save.target.romId, run.pkg) {
            val restored =
                it.copy(
                    errors = it.errors.saveSynced(),
                    putBackHere = pulled == null,
                    sigilBehind = false,
                    copyOf = null,
                )
            if (pulled == null) {
                restored
            } else {
                restored
                    .syncedWith(pulled.base, pulled.slot, pulled.updatedAt, pulled.layout)
                    .copy(
                        layout = run.definition.layout,
                        saveFolders = run.foldersOf(save.target, save.here.paths.toSet()),
                        pulledAtMs = nowMs,
                    )
            }
        }
    val known = recorded.withSigilState(run.pkg, save.identity, run.definition.layout, result.state)
    return if (pulled == null) known else known.settled(ConflictKey(GameKey(run.pkg, path)))
}

/** [record]'s errors once this copy is back in place: those about the states it holds are settled, or the save's. */
private fun SafetyCopy.restoredIn(record: GameRecord): GameErrors {
    val states = paths.filter { it in record.states }
    val errors = states.fold(record.errors) { errors, path -> errors.stateSynced(path) }
    return if (states.size == fileNames.size) errors else errors.saveSynced()
}
