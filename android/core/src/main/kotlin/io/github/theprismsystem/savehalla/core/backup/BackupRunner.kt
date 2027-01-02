package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.files.withTemp
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.RommStateHash
import io.github.theprismsystem.savehalla.core.romm.SaveUpload
import io.github.theprismsystem.savehalla.core.romm.StateUpload
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.layoutsOf
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.LastLook
import io.github.theprismsystem.savehalla.core.sync.Made
import io.github.theprismsystem.savehalla.core.sync.SlotNow
import io.github.theprismsystem.savehalla.core.sync.inTurn
import io.github.theprismsystem.savehalla.core.sync.noteTaken
import java.io.File
import java.io.IOException

/** The upload calls of [RommClient]. */
interface SaveUploader {
    suspend fun uploadSave(upload: SaveUpload): RommSave

    suspend fun uploadState(upload: StateUpload): RommState

    /** The slot's newest save, when it is [upload] from this device: RomM took it, though its answer got lost. */
    suspend fun stored(upload: SaveUpload): RommSave? = null
}

/**
 * What a run needs from the device: a scratch folder, the version of an emulator by package, and
 * the time. It also needs a way to copy a file from the save root into the scratch folder.
 */
data class BackupEnvironment(
    val tempDir: File,
    val emulatorVersion: (String) -> String,
    val now: () -> Long,
    /** Told the path of the game whose upload starts, and null when it ends. */
    val uploading: suspend (String?) -> Unit = {},
    /** Told what the run is doing as it goes on. */
    val step: (SyncStep) -> Unit = {},
    /** The name of an emulator by package, as the player knows it. */
    val emulatorName: (String) -> String = { it },
    val copy: suspend (path: String, into: File) -> Unit,
)

sealed interface BackupOutcome {
    /**
     * [undone] are the games, by path, whose save RomM can send: a restore of it came undone, or there is no save
     * of the game here.
     */
    data class Done(
        val uploaded: Int,
        val unchanged: Int,
        val undone: List<String> = emptyList(),
    ) : BackupOutcome

    /** RomM refused the token. Nothing more is uploaded until the player signs in again. */
    data object SignedOut : BackupOutcome

    /** RomM couldn't be reached or failed while uploading [game]. Try the whole run again later. */
    data class Retry(
        val reason: String,
        val game: String? = null,
    ) : BackupOutcome

    /** The emulator has several profiles and the player hasn't said whose saves to back up. */
    data class NeedsProfile(
        val profiles: List<String>,
    ) : BackupOutcome
}

/** Starts the error noted on a game whose state file couldn't be read. A state upload clears it. */
internal const val UNREADABLE = "Couldn't read "

/**
 * Collects each planned game's saves with sigil and uploads the ones that changed, then the save
 * states. A game's record and sigil's state change only once RomM has taken the upload.
 */
class BackupRunner(
    internal val collector: SaveCollector,
    private val client: SaveUploader,
    internal val records: JsonFileStore<SyncRecords>,
    internal val settings: () -> Settings,
    internal val environment: BackupEnvironment,
) {
    /** As [BackupEnvironment.step]. */
    val step: (SyncStep) -> Unit get() = environment.step

    /** With a [look], RomM is asked once more before each upload. */
    suspend fun run(
        emulator: EmulatorRun,
        plan: BackupPlan,
        look: LastLook? = null,
    ): BackupOutcome {
        val current = settings()
        val account = current.account
        return when {
            account is Account.TokenRefused -> BackupOutcome.SignedOut
            !current.backupStarted || account !is Account.SignedIn -> BackupOutcome.Done(0, 0)
            else -> Pass(emulator, plan, current, account.deviceId, look).run()
        }
    }

    internal val look = SaveLook(collector, records, settings, environment.tempDir, environment.copy)

    /**
     * Compares [target]'s save with [remote]. When it holds just what [remote] does, this records the two as synced.
     */
    suspend fun compare(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        remote: RommSave,
    ): LocalSave = look.compare(emulator, plan, target, remote) { recordSame(emulator, plan, target, remote, it) }

    /** Records [state] as synced when it holds just what [remote] does. False when it differs or can't be read. */
    suspend fun recordIfSameState(
        emulator: EmulatorRun,
        state: StateTarget,
        remote: RommState,
    ): Boolean {
        val hash = remote.contentHash ?: return false
        val same =
            environment.tempDir.withTemp("same-${state.path.substringAfterLast('/')}") { file ->
                copied(emulator, state, file) &&
                    RommStateHash.isSame(file, hash) &&
                    FileHasher.sha256(file) == state.sha256
            }
        if (same) records.update { it.withSyncedState(emulator.pkg, state, remote, emulator.stateFolder(state.path)) }
        return same
    }

    private fun recordSame(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        remote: RommSave,
        same: CollectResult.Collected,
    ) {
        val identity = checkNotNull(target.game.identity)
        records.update { all ->
            all
                .withGame(target.game.path, target.romId, emulator.pkg) {
                    it.syncedWith(SyncedAs.of(remote)).copy(
                        snapshot = it.snapshot + plan.entries[target.game.path].orEmpty(),
                        layout = emulator.definition.layout,
                        saveFolders = emulator.foldersOf(target, plan.entries[target.game.path].orEmpty().keys),
                        profile = settings().profileOf(emulator.pkg, emulator.profile).orEmpty(),
                        putBackHere = false,
                        sigilBehind = same.change == SaveChange.RESTORE_UNDONE,
                    )
                }.withSigilState(emulator.pkg, identity, emulator.definition.layout, same.state)
        }
    }

    /** Runs an upload: a refused token stops the run, an unreachable or failing server asks for a retry. */
    private suspend fun attempt(
        target: GameTarget,
        pkg: String,
        local: Map<String, FileEntry>,
        state: String? = null,
        block: suspend () -> Unit,
    ): BackupOutcome? {
        environment.uploading(target.game.path)
        return try {
            block()
            null
        } catch (_: RommException.Unauthorized) {
            BackupOutcome.SignedOut
        } catch (e: RommException.Conflict) {
            null.also { conflicted(target, pkg, local, e.message.orEmpty(), state) }
        } catch (e: RommException) {
            if (e.retryable) {
                BackupOutcome.Retry(e.message.orEmpty(), target.game.path)
            } else {
                null.also { recordError(target, pkg, e.message.orEmpty(), state) }
            }
        } finally {
            environment.uploading(null)
        }
    }

    /** In two-way sync, RomM's newer save in the slot is the player's to weigh. A backup notes it. */
    private fun conflicted(
        target: GameTarget,
        pkg: String,
        local: Map<String, FileEntry>,
        message: String,
        state: String?,
    ) {
        if (settings().mode != SyncMode.TWO_WAY) return recordError(target, pkg, message, state)
        val conflict =
            Conflict(target.game.path, target.romId, pkg, localChangedAtMs = environment.now(), local = local)
        records.update { it.withConflict(conflict) }
    }

    /** Notes why [target]'s save failed, or its state at [state]. */
    private fun recordError(
        target: GameTarget,
        pkg: String,
        message: String,
        state: String? = null,
    ) {
        records.update { all ->
            all.withGame(target.game.path, target.romId, pkg) {
                val errors =
                    if (state == null) it.errors.copy(save = message) else it.errors.stateFailed(state, message)
                it.copy(errors = errors)
            }
        }
    }

    /** False once the player has turned the emulator off, or signed out, while a run is under way. */
    private fun isOn(pkg: String) = settings().backsUp(pkg)

    /** Copies a state file out of the save root. One that can't be read is noted on its game and skipped. */
    private suspend fun copied(
        emulator: EmulatorRun,
        state: StateTarget,
        into: File,
    ): Boolean =
        try {
            environment.copy("${emulator.saveRoot}/${state.path}", into)
            true
        } catch (e: HelperUnavailable) {
            throw e
        } catch (_: IOException) {
            recordError(state.target, emulator.pkg, UNREADABLE + into.name, state.path)
            false
        }

    private inner class Pass(
        private val emulator: EmulatorRun,
        private val plan: BackupPlan,
        private val settings: Settings,
        private val deviceId: String,
        private val lastLook: LastLook?,
    ) {
        private val layout = emulator.definition.layout
        private val pkg = emulator.pkg
        private val version = environment.emulatorVersion(pkg)
        private val slot = settings.uploadSlot(deviceId, pkg)
        private val profile = settings.profileOf(pkg, emulator.profile).orEmpty()

        /** The saves on a shared card that the game being collected was given. */
        private var claimed = emptyList<String>()
        private var uploaded = 0
        private var unchanged = 0
        private val undone = mutableListOf<String>()

        /** A game the player gave a save first, so that sigil no longer gives it to another one. */
        private val collected =
            plan.collect
                .filter { it.game.identity != null }
                .sortedByDescending { records.read().claimedBy(emulator, it).isNotEmpty() }
        private val total = collected.size + plan.states.size
        private var begun = 0

        /** A save put behind the others is counted once. */
        private val next = { environment.step(SyncStep.Sending(begun, total)).also { if (begun < total) begun++ } }

        suspend fun run(): BackupOutcome {
            val outcome = saves() ?: states() ?: BackupOutcome.Done(uploaded, unchanged, undone)
            plan.unreadable.forEach { state ->
                recordError(state.target, pkg, UNREADABLE + state.path.substringAfterLast('/'), state.path)
            }
            return outcome
        }

        private suspend fun saves(): BackupOutcome? {
            val queue = ArrayDeque(collected)
            val putBack = mutableSetOf<String>()
            var stop: BackupOutcome? = null
            while (stop == null && isOn(pkg) && queue.isNotEmpty()) {
                val target = queue.removeFirst()
                next()
                when (val step = collectOrUpload(target)) {
                    Step.Next -> Unit
                    is Step.Stop -> stop = step.outcome
                    is Step.Uncollected ->
                        if (putBack.add(target.game.path)) {
                            queue.addLast(target)
                        } else {
                            recordError(target, pkg, step.why.message)
                        }
                }
            }
            return stop
        }

        private suspend fun collectOrUpload(target: GameTarget): Step {
            val identity = checkNotNull(target.game.identity)
            claimed = records.read().claimedBy(emulator, target)
            val base = records.read().sigilStateFor(emulator.pkg, identity, layout)
            return environment.tempDir.withTemp("unit-$layout-${target.romId}") { unit ->
                when (
                    val result =
                        collector.collect(
                            emulator.collectRequest(
                                target,
                                identity,
                                settings.profiles,
                                base,
                                claimed,
                            ),
                            unit,
                        )
                ) {
                    is CollectResult.NoSaves -> {
                        records.update { it.withVolumeSeen(pkg, target, layout, base, result.state) }
                        Step.Next.also { noteNoSaves(target, result) }
                    }
                    is CollectResult.Collected -> {
                        val key = GameKey(pkg, target.game.path)
                        records.noteCard(emulator, target, result.unowned, hasSave = true)
                        val isSettled =
                            target.game.path !in plan.overwrite &&
                                records.settledCopy(key, result.contentHash, settings()) {
                                    environment.now()
                                }
                        val record = records.read().game(pkg, target.game.path).forRom(target.romId)
                        val sent = records.read().sentBefore(emulator, target, result, settings)
                        val isOfAnother = records.read().hasForAnother(key, target.romId, result.contentHash)
                        val taken = plan.taken(target, result, record, slot, isOfAnother).unlessSent(record, sent)
                        when (taken.unlessSettled(isSettled)) {
                            Taken.UPLOAD -> upload(target, result, unit, base).toStep()
                            Taken.KEEP -> keep(target, result.takeIf { it.change == SaveChange.UNCHANGED }, base)
                            Taken.SENT -> {
                                recordSent(target, result, base, checkNotNull(sent))
                                unchanged++
                                Step.Next
                            }
                            Taken.RESTORE_AGAIN -> Step.Next.also { undone += target.game.path }
                        }
                    }
                    is CollectResult.Refused -> refused(target, result.why)
                }
            }
        }

        /**
         * Sigil found none of the game's saves in the files found for it. RomM's can come down when there is none for
         * certain. A save that the player keeps counts as one, also when it can't be read.
         */
        private suspend fun noteNoSaves(
            target: GameTarget,
            result: CollectResult.NoSaves,
        ) {
            val path = target.game.path
            val files = plan.entries[path].orEmpty()
            if (look.isNone(emulator, plan, target)) {
                records.noteCard(emulator, target, result.unowned, hasSave = false)
                records.noteNoSave(GameKey(pkg, path), target.romId, files.keys)
                if (path in plan.inRomm) undone += path
                return
            }
            val why = look.missedBy(emulator, target).why(files.keys)
            records.noteCard(emulator, target, result.unowned, hasSave = why != null || path in plan.overwrite)
            records.noteKeptUnread(GameKey(pkg, path), files)
            if (why == null) return
            records.update { all ->
                all.withGame(target.game.path, target.romId, pkg) {
                    it.copy(snapshot = it.snapshot + files, errors = it.errors.copy(save = why))
                }
            }
        }

        /** Keeps the save as it is. [same] is what sigil collected from the state [base], if it saw no change. */
        private fun keep(
            target: GameTarget,
            same: CollectResult.Collected?,
            base: ByteArray?,
        ): Step {
            val entries = plan.entries[target.game.path].orEmpty()
            records.update { all ->
                all
                    .withVolumeSeen(
                        pkg,
                        target,
                        layout,
                        base,
                        same?.state,
                    ).withGame(target.game.path, target.romId, pkg) {
                        it.copy(
                            snapshot = it.snapshot + all.seen(emulator, target, claimed, entries),
                            layout = layout,
                            saveFolders = emulator.foldersOf(target, entries.keys),
                            saveMissing = false,
                            profile = profile,
                            errors = it.errors.copy(save = null),
                            putBackHere = false,
                        )
                    }
            }
            unchanged++
            return Step.Next
        }

        private suspend fun upload(
            target: GameTarget,
            result: CollectResult.Collected,
            unit: File,
            base: ByteArray?,
        ): BackupOutcome? {
            val entries = plan.entries[target.game.path].orEmpty()
            val isKept = target.game.path in plan.overwrite
            val key = GameKey(pkg, target.game.path)
            return attempt(target, pkg, entries) {
                inTurn(deviceId, target.romId) {
                    val record = records.read().game(pkg, target.game.path).forRom(target.romId)
                    val made = Made(result.contentHash, plan.madeFrom[target.game.path], isKept)
                    val now = lastLook?.at(target, record, made)
                    if (now is SlotNow.Taken) return@inTurn records.noteTaken(pkg, target, now.save, entries)
                    val free = now as? SlotNow.Free
                    val inRomm = (now as? SlotNow.Has)?.save
                    val stored =
                        inRomm ?: client.uploadOnce(
                            records,
                            key,
                            SaveUpload(
                                romId = target.romId,
                                emulator = layout,
                                emulatorVersion = version,
                                slot = slot,
                                deviceId = deviceId,
                                contentHash = result.contentHash,
                                keep = settings.keepVersions,
                                fileName = result.artifact,
                                body = unit,
                                // Back up only never pulls, so RomM keeps a save this install never saw.
                                overwrite =
                                    settings.mode == SyncMode.BACKUP_ONLY || isKept || free?.hasContent == true,
                                played =
                                    record.playedIn(
                                        environment.emulatorName(pkg),
                                        collector.datedFiles(emulator, target, entries),
                                    ),
                                madeFrom = free?.madeFrom,
                            ),
                        )
                    val at = GameRecord(target.romId, uploadedAtMs = environment.now(), slot = slot)
                    // RomM can have it as another emulator's.
                    val sent = at.copy(syncedSaveAt = stored.updatedAt, syncedLayout = stored.emulator ?: layout)
                    recordSent(target, result, base, sent.copy(syncedRow = SyncedRow.of(stored)))
                    if (inRomm == null) uploaded++ else unchanged++
                }
            }
        }

        /** Notes that RomM has the save collected as [result], where and since when [sent] tells. */
        private fun recordSent(
            target: GameTarget,
            result: CollectResult.Collected,
            base: ByteArray?,
            sent: GameRecord,
        ) {
            val hash = SyncedBase.Hash(result.contentHash)
            val identity = checkNotNull(target.game.identity)
            val entries = plan.entries[target.game.path].orEmpty()
            val key = GameKey(pkg, target.game.path)
            records.update { before ->
                val all = before.withSender(key, result.contentHash)
                // A restore since the collect wrote a newer base for sigil. This one is older than it.
                val newer = all.sigilStateFor(emulator.pkg, identity, layout) contentEquals base
                (if (newer) all.withSigilState(pkg, identity, layout, result.state) else all)
                    .withGame(target.game.path, target.romId, pkg) {
                        it
                            .syncedWith(
                                hash,
                                sent.slot ?: slot,
                                sent.syncedSaveAt,
                                sent.syncedLayout,
                                sent.syncedRow,
                            ).copy(
                                snapshot = it.snapshot + all.seen(emulator, target, claimed, entries),
                                layout = layout,
                                saveFolders = emulator.foldersOf(target, entries.keys),
                                profile = profile,
                                uploadedAtMs = sent.uploadedAtMs,
                                emulatorVersion = version,
                                putBackHere = false,
                                sigilBehind = result.change == SaveChange.RESTORE_UNDONE,
                            )
                    }.settled(ConflictKey(key))
                    .let { it.copy(triedUploads = it.triedUploads - key) }
            }
        }

        /** A profile to choose stops the run. An uncollected card waits behind the other games once. */
        private fun refused(
            target: GameTarget,
            why: Refusal,
        ): Step =
            when (why) {
                is Refusal.PickProfile -> Step.Stop(BackupOutcome.NeedsProfile(why.profiles))
                is Refusal.Uncollected -> Step.Uncollected(why)
                else -> Step.Next.also { recordError(target, pkg, why.message) }
            }

        private suspend fun states(): BackupOutcome? {
            var stop: BackupOutcome? = null
            plan.states.groupBy { it.target.romId }.forEach { (romId, states) ->
                inTurn(deviceId, romId) {
                    val pending = states.iterator()
                    while (stop == null && isOn(pkg) && pending.hasNext()) {
                        next()
                        stop = state(pending.next())
                    }
                }
            }
            return stop
        }

        private suspend fun state(state: StateTarget): BackupOutcome? =
            environment.tempDir.withTemp(state.path.substringAfterLast('/')) { file ->
                // A game can empty the file as it writes, and RomM keeps no older state.
                if (copied(emulator, state, file) && file.length() > 0) {
                    attempt(state.target, pkg, mapOf(state.path to state.entry), state.path) {
                        val newer = lastLook?.newer(state)
                        val isSame = newer?.contentHash?.let { RommStateHash.isSame(file, it) } == true
                        if (newer != null && !isSame) return@attempt records.noteTaken(pkg, state, newer)
                        val stored =
                            newer
                                ?: client.uploadState(
                                    StateUpload(
                                        romId = state.target.romId,
                                        emulator = layout,
                                        emulatorVersion = version,
                                        deviceId = deviceId,
                                        fileName = file.name,
                                        body = file,
                                        maker = emulator.definition.stateMaker(pkg),
                                    ),
                                )
                        records.update { it.withSyncedState(pkg, state, stored, emulator.stateFolder(state.path)) }
                        if (newer == null) uploaded++ else unchanged++
                    }
                } else {
                    null
                }
            }
    }

    /** What became of one game: go on, stop the run, or try it again after the others. */
    private sealed interface Step {
        data object Next : Step

        data class Stop(
            val outcome: BackupOutcome,
        ) : Step

        data class Uncollected(
            val why: Refusal,
        ) : Step
    }

    /** What to do with a save sigil collected. */
    internal enum class Taken { UPLOAD, KEEP, SENT, RESTORE_AGAIN }

    private fun BackupOutcome?.toStep(): Step = this?.let { Step.Stop(it) } ?: Step.Next
}

/**
 * Uploads [upload], the save of [key]. After a try that failed, as when a proxy gave up on RomM, this
 * first asks if RomM stored it. Each repeated upload would be one more version, and push out an older one.
 */
private suspend fun SaveUploader.uploadOnce(
    records: JsonFileStore<SyncRecords>,
    key: GameKey,
    upload: SaveUpload,
): RommSave {
    val tried = records.read().triedUploads[key] == upload.contentHash
    return (if (tried) stored(upload) else null) ?: try {
        uploadSave(upload)
    } catch (e: RommException) {
        if (e.retryable) records.update { it.copy(triedUploads = it.triedUploads + (key to upload.contentHash)) }
        throw e
    }
}

/**
 * What to do with [target]'s save, collected as [result], after the last sync left [record]. One that
 * [isOfAnother], as [hasForAnother] says, is unchanged only for the other game. One that came after the last synced
 * one was missing is new, also when sigil has seen it before.
 */
private fun BackupPlan.taken(
    target: GameTarget,
    result: CollectResult.Collected,
    record: GameRecord?,
    slot: String,
    isOfAnother: Boolean,
): BackupRunner.Taken {
    val path = target.game.path
    val putBack = record?.putBackHere == true
    val isNew = isOfAnother || (record?.saveMissing == true && record.contentHash != result.contentHash)
    return when {
        path in force -> BackupRunner.Taken.UPLOAD
        // Put back over itself: RomM has it as the newest already, unless it's the other mode's.
        putBack && result.contentHash == record?.contentHash && record.slot == slot -> BackupRunner.Taken.KEEP
        putBack || result.change == SaveChange.CHANGED -> BackupRunner.Taken.UPLOAD
        result.change == SaveChange.UNCHANGED -> if (isNew) BackupRunner.Taken.UPLOAD else BackupRunner.Taken.KEEP
        path in inRomm -> BackupRunner.Taken.RESTORE_AGAIN
        else -> BackupRunner.Taken.UPLOAD
    }
}

/** A copy whose source has sent it, or a newer save, by now stays here as it is. */
private fun BackupRunner.Taken.unlessSettled(isSettled: Boolean) = if (isSettled) BackupRunner.Taken.KEEP else this

/**
 * As this says, unless another emulator [sent] the save. One that went up before from this emulator and is gone
 * from RomM goes up again, as the other's is gone too.
 */
private fun BackupRunner.Taken.unlessSent(
    record: GameRecord?,
    sent: GameRecord?,
) = if (this == BackupRunner.Taken.UPLOAD && sent != null && record?.contentHash != sent.contentHash) {
    BackupRunner.Taken.SENT
} else {
    this
}

/**
 * The record of another emulator on this device that sent the save in [result], for a game whose save is kept
 * the same. In two-way sync RomM's list tells that.
 */
private fun SyncRecords.sentBefore(
    emulator: EmulatorRun,
    target: GameTarget,
    result: CollectResult.Collected,
    settings: Settings,
): GameRecord? {
    val path = target.game.path
    val layouts = settings.layoutsOf(path, target.game.platform, emulator.definition.layout)
    return games
        .filterKeys { it.path == path && it.pkg != emulator.pkg }
        .values
        .firstOrNull {
            settings.mode == SyncMode.BACKUP_ONLY &&
                settings.sameSaves.keeps(path) &&
                it.romId == target.romId &&
                it.contentHash == result.contentHash &&
                it.layout in layouts &&
                it.slot != null &&
                it.slot != Settings.SHARED_SLOT
        }
}

/** Notes whether [target] has a save, and the [unowned] ones on the card that its platform shares. */
internal fun JsonFileStore<SyncRecords>.noteCard(
    emulator: EmulatorRun,
    target: GameTarget,
    unowned: List<String>,
    hasSave: Boolean,
) = update { all ->
    val key = GameKey(emulator.pkg, target.game.path)
    val layout = emulator.definition.layout
    val platform = target.game.platform?.takeIf { it in SaveLocator.SHARED_VOLUMES }
    val noted = if (platform == null) all else all.withUnclaimed(emulator.pkg, layout, platform, unowned)
    noted.copy(withoutSave = if (hasSave) noted.withoutSave - key else noted.withoutSave + (key to layout))
}

/**
 * [files] as seen for a collect that gave [target] the saves [claimed]. When the player answered since, its shared
 * card counts as unseen, so the next sync collects again.
 */
private fun SyncRecords.seen(
    emulator: EmulatorRun,
    target: GameTarget,
    claimed: List<String>,
    files: Map<String, FileEntry>,
) = if (claimedBy(emulator, target) == claimed) files else files.filterKeys { !SaveLocator.isSharedVolume(it) }

private fun SyncRecords.claimedBy(
    emulator: EmulatorRun,
    target: GameTarget,
) = claimedBy(emulator.pkg, emulator.definition.layout, target.game.path)
