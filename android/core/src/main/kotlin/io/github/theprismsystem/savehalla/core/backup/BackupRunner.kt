package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameMove
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.SaveName
import io.github.theprismsystem.savehalla.core.definitions.gameMoves
import io.github.theprismsystem.savehalla.core.definitions.gameOptions
import io.github.theprismsystem.savehalla.core.definitions.gameRedirects
import io.github.theprismsystem.savehalla.core.definitions.ofGame
import io.github.theprismsystem.savehalla.core.definitions.preferredOptions
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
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
import io.github.theprismsystem.savehalla.core.sync.Redirects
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

/** The emulator whose saves are backed up, by its package [pkg], with its save root as read for this run. */
data class EmulatorRun(
    val pkg: String,
    val definition: EmulatorDefinition,
    val saveRoot: String,
    /** The files there, and the empty folders, which end in "/". */
    val listing: List<String>,
    val options: Map<String, String>,
    /** The profile the emulator's own settings name, used until the player chooses one. */
    val profile: String? = null,
    /** The folder sigil reads the saves from: the save root, or a core's folder below it. */
    val sigilRoot: String = saveRoot,
    /** Folders below the save root the emulator keeps elsewhere, as `Redirects` holds them. */
    val redirects: Map<String, String> = emptyMap(),
    /** The definition's per-game settings files, name to text. */
    val gameSettings: Map<String, String> = emptyMap(),
    /** The files games' own settings point to that are there, each as [GameMove.below] names it. */
    val gameFiles: Set<String> = emptySet(),
    /** Whether the preference that turns on the definition's [EmulatorDefinition.ownCards] is on. */
    val ownCards: Boolean = false,
    /** The settings files the emulator ships for these games, name to text. */
    val shippedSettings: Map<String, String> = emptyMap(),
    /** The games' own settings kept as preferences, by serial. */
    val gamePreferences: Map<String, String> = emptyMap(),
    /** The emulator uses this folder for states only while it can't use the one set. What is there may be old. */
    val standsIn: Boolean = false,
) {
    /** The folder that really holds the state at [path] below the save root. */
    fun stateFolder(path: String): String = realPath("$saveRoot/$path").substringBeforeLast('/')

    /** Whether the state at [path] is in another folder than the one [known] tells of. It can be much older. */
    fun isElsewhere(
        path: String,
        known: StateRecord,
    ): Boolean = known.folder?.let { it != stateFolder(path) } ?: standsIn

    /** [options], changed by [game]'s own settings, and its own card when it plays one. */
    fun optionsFor(game: GameIdentity): Map<String, String> {
        val options =
            definition.withCards(
                options + definition.gameOptions(shippedSettings, game) + definition.gameOptions(gameSettings, game) +
                    definition.preferredOptions(gamePreferences, game),
            )
        val own = definition.ownCards?.takeIf { ownCards && game.titleId.isNotBlank() } ?: return options
        val slot = options[own.option]
        return if (slot == null || slot.equals(own.defaultCard, ignoreCase = true)) {
            options + (own.option to own.card.replace("{serial}", game.titleId))
        } else {
            options
        }
    }

    /**
     * [redirects], with the places of [game]'s own saves, which win over those of a game with the same extra data, and
     * the files its own settings point elsewhere.
     */
    fun redirectsFor(game: GameIdentity): Map<String, String> {
        val places = definition.saveFolders?.places.orEmpty()
        return redirects + places.ofGame(game.titleId) { PathTemplate.resolve(it, pkg, root = saveRoot) } +
            definition.gameRedirects(gameSettings, game) { redirects[it] ?: "$saveRoot/$it" }
    }

    /**
     * The folders that really hold [target]'s save files at [paths] below the save root. When none is
     * the same as before, the emulator now uses another folder, whose save can be an old one.
     */
    fun foldersOf(
        target: GameTarget,
        paths: Set<String>,
    ): Set<String> {
        val moved = Redirects(target.game.identity?.let(::redirectsFor) ?: redirects)
        return paths
            .map { path ->
                moved.folderOf(path) ?: if ("$saveRoot/$path".startsWith("$sigilRoot/")) sigilRoot else saveRoot
            }.toSet()
    }

    /** Where [target]'s files at [paths] below the save root are: each folder's one file, or what holds its files. */
    fun placesOf(
        target: GameTarget,
        paths: Set<String>,
    ): List<String> {
        val moved = Redirects(target.game.identity?.let(::redirectsFor) ?: redirects)
        return paths
            .groupBy { moved.folderOf(it) }
            .values
            .sortedByDescending { it.size }
            .map { files ->
                val real = files.map { moved.real(saveRoot, it).split('/') }
                real
                    .reduce { a, b -> a.zip(b).takeWhile { (x, y) -> x == y }.map { it.first } }
                    .joinToString("/")
            }
    }

    /** Where the file at [path], a full path as the layout has it, really is. */
    fun realPath(path: String): String = Redirects(redirects).realOf(path)

    /**
     * The path to reach the file sigil writes at [path] for [game] by, over this run's [redirects]. A
     * file the game's own settings point elsewhere has its real path, since the run's redirects name
     * another file.
     */
    fun pathFor(
        path: String,
        game: GameIdentity,
    ): String = Redirects(redirectsFor(game)).realOf(path).takeIf { it != realPath(path) } ?: path

    private fun Redirects.realOf(path: String): String =
        path.removePrefix("$saveRoot/").takeIf { it != path }?.let { real(saveRoot, it) } ?: path

    /**
     * [listing], as sigil sees it for [game]. Each file that the game's own settings point
     * elsewhere is listed while that file is there, and left out while it isn't. So sigil neither
     * misses the game's card nor reads another. The empty folders are for the platforms whose saves
     * are folders.
     */
    fun listingFor(game: GameIdentity): List<String> {
        val listing = if (game.platform in FOLDER_SAVES) listing else listing.filterNot { it.endsWith("/") }
        val own = definition.gameMoves(gameSettings, game)
        if (own.isEmpty()) return listing
        val (present, absent) = own.entries.partition { (move, value) -> move.below(saveRoot, value) in gameFiles }
        val gone = absent.map { it.key.file }.toSet()
        return listing.filterNot { it in gone } + present.map { it.key.file }.filterNot { it in listing }
    }
}

/** The platforms whose saves sigil carries as folders, empty ones included (its docs/sync.md, "What syncs"). */
private val FOLDER_SAVES = setOf("switch", "wiiu", "psvita", "ps3", "psp", "wii", "3ds", "xbox360")

/**
 * What sigil needs to collect or restore the save of [target], which [identity] names. [profiles]
 * are the player's choices, and [claimed] the saves on a shared card they gave the game.
 */
fun EmulatorRun.collectRequest(
    target: GameTarget,
    identity: GameIdentity,
    profiles: Map<String, String>,
    state: ByteArray?,
    claimed: List<String>,
): CollectRequest {
    val n64 = target.game.n64.takeIf { definition.fileSaves?.name == SaveName.N64_HASH }
    val listing = listingFor(identity)
    return CollectRequest(
        identity,
        definition.layout,
        target.contentPath,
        sigilRoot,
        n64?.let { listing.map(it::forSigil) } ?: listing,
        optionsFor(identity),
        profiles[pkg] ?: profile,
        state,
        redirectsFor(identity),
        target.discIds,
        claimed,
        n64,
    )
}

sealed interface BackupOutcome {
    /** [undone] are the games, by path, whose restore came undone and whose save RomM can send again. */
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
    private val collector: SaveCollector,
    private val client: SaveUploader,
    private val records: JsonFileStore<SyncRecords>,
    private val settings: () -> Settings,
    private val environment: BackupEnvironment,
) {
    /** As [BackupEnvironment.step]. */
    val step: (SyncStep) -> Unit get() = environment.step

    suspend fun run(
        emulator: EmulatorRun,
        plan: BackupPlan,
    ): BackupOutcome {
        val current = settings()
        val account = current.account
        return when {
            account is Account.TokenRefused -> BackupOutcome.SignedOut
            !current.backupStarted || account !is Account.SignedIn -> BackupOutcome.Done(0, 0)
            else -> Pass(emulator, plan, current, account.deviceId).run()
        }
    }

    /**
     * Collects [target]'s save and, when it holds just what [remote] does, records the two as synced.
     * False for a save that differs or can't be collected.
     */
    fun recordIfSame(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        remote: RommSave,
    ): Boolean {
        val identity = target.game.identity?.takeIf { remote.contentHash != null } ?: return false
        val layout = emulator.definition.layout
        val base = records.read().sigilStateFor(emulator.pkg, identity, layout)
        val unit = File(environment.tempDir.apply { mkdirs() }, "same-$layout-${target.romId}")
        val result =
            try {
                val request =
                    emulator.collectRequest(
                        target,
                        identity,
                        settings().profiles,
                        base,
                        records.read().claimedBy(emulator, target),
                    )
                collector.collect(request, unit)
            } finally {
                unit.delete()
            }
        val collected = result as? CollectResult.Collected
        val unowned = collected?.unowned ?: (result as? CollectResult.NoSaves)?.unowned
        unowned?.let { records.noteCard(emulator, target, it, hasSave = collected != null) }
        val same = collected?.takeIf { it.contentHash == remote.contentHash }
        if (same != null) recordSame(emulator, plan, target, remote, same)
        return same != null
    }

    /** Records [state] as synced when it holds just what [remote] does. False when it differs or can't be read. */
    suspend fun recordIfSameState(
        emulator: EmulatorRun,
        state: StateTarget,
        remote: RommState,
    ): Boolean {
        val hash = remote.contentHash ?: return false
        val file = File(environment.tempDir.apply { mkdirs() }, "same-${state.path.substringAfterLast('/')}")
        val same =
            try {
                copied(emulator, state, file) &&
                    RommStateHash.isSame(file, hash) &&
                    FileHasher.sha256(file) == state.sha256
            } finally {
                file.delete()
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
                    it.syncedWith(SyncedBase.of(remote), Settings.SHARED_SLOT, remote.updatedAt, remote.emulator).copy(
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
            environment.tempDir.mkdirs()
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
            val unit = File(environment.tempDir, "unit-$layout-${target.romId}")
            return try {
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
                    is CollectResult.NoSaves -> Step.Next.also { noteNoSaves(target, identity, result.unowned) }
                    is CollectResult.Collected -> {
                        records.noteCard(emulator, target, result.unowned, hasSave = true)
                        val isSettled =
                            target.game.path !in plan.overwrite &&
                                records.settledCopy(GameKey(pkg, target.game.path), result.contentHash, settings()) {
                                    environment.now()
                                }
                        val record = records.read().game(pkg, target.game.path).forRom(target.romId)
                        val sent = records.read().sentBefore(emulator, target, result, settings)
                        val taken = plan.taken(target, result, record, slot).unlessSent(record, sent)
                        when (taken.unlessSettled(isSettled)) {
                            Taken.UPLOAD -> upload(target, result, unit, base).toStep()
                            Taken.KEEP -> keep(target)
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
            } finally {
                unit.delete()
            }
        }

        /** Sigil found none of the game's saves in the files found for it, but the [unowned] ones on a shared card. */
        private fun noteNoSaves(
            target: GameTarget,
            identity: GameIdentity,
            unowned: List<String>,
        ) {
            val files = plan.entries[target.game.path].orEmpty()
            val redirects = Redirects(emulator.redirectsFor(identity))
            val missed =
                MissedSaves { collector.cardIds(layout, emulator.saveRoot, redirects.real(emulator.saveRoot, it)) }
            val why = missed.why(files.keys)
            records.noteCard(emulator, target, unowned, hasSave = why != null)
            if (why == null) return
            records.update { all ->
                all.withGame(target.game.path, target.romId, pkg) {
                    it.copy(snapshot = it.snapshot + files, errors = it.errors.copy(save = why))
                }
            }
        }

        private fun keep(target: GameTarget): Step {
            val entries = plan.entries[target.game.path].orEmpty()
            records.update { all ->
                all.withGame(target.game.path, target.romId, pkg) {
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
            return attempt(target, pkg, entries) {
                val stored =
                    client.uploadOnce(
                        records,
                        GameKey(pkg, target.game.path),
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
                            // Back up only never pulls, so a save this install never saw is kept as an older version.
                            overwrite = settings.mode == SyncMode.BACKUP_ONLY || target.game.path in plan.overwrite,
                            played =
                                records
                                    .read()
                                    .game(pkg, target.game.path)
                                    .forRom(target.romId)
                                    .playedIn(
                                        environment.emulatorName(pkg),
                                        collector.datedFiles(emulator, target, entries),
                                    ),
                        ),
                    )
                val now = GameRecord(target.romId, uploadedAtMs = environment.now(), slot = slot)
                val made = now.copy(syncedSaveAt = stored.updatedAt, syncedLayout = layout)
                recordSent(target, result, base, made)
                uploaded++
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
                        it.syncedWith(hash, sent.slot ?: slot, sent.syncedSaveAt, sent.syncedLayout).copy(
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
            val pending = plan.states.iterator()
            while (stop == null && isOn(pkg) && pending.hasNext()) {
                next()
                stop = state(pending.next())
            }
            return stop
        }

        private suspend fun state(state: StateTarget): BackupOutcome? {
            val file = File(environment.tempDir, state.path.substringAfterLast('/'))
            return try {
                if (copied(emulator, state, file)) {
                    attempt(state.target, pkg, mapOf(state.path to state.entry), state.path) {
                        val stored =
                            client.uploadState(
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
                        uploaded++
                    }
                } else {
                    null
                }
            } finally {
                file.delete()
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

/** What to do with [target]'s save, collected as [result], after the last sync left [record]. */
private fun BackupPlan.taken(
    target: GameTarget,
    result: CollectResult.Collected,
    record: GameRecord?,
    slot: String,
): BackupRunner.Taken {
    val path = target.game.path
    val putBack = record?.putBackHere == true
    return when {
        path in force -> BackupRunner.Taken.UPLOAD
        // Put back over itself: RomM has it as the newest already, unless it's the other mode's.
        putBack && result.contentHash == record?.contentHash && record.slot == slot -> BackupRunner.Taken.KEEP
        putBack || result.change == SaveChange.CHANGED -> BackupRunner.Taken.UPLOAD
        result.change == SaveChange.UNCHANGED -> BackupRunner.Taken.KEEP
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
private fun JsonFileStore<SyncRecords>.noteCard(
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

/** [files], or none when one is a card with saves of other games too: its date is that of the last to save. */
private fun SaveCollector.datedFiles(
    emulator: EmulatorRun,
    target: GameTarget,
    files: Map<String, FileEntry>,
): Map<String, FileEntry> {
    val redirects =
        Redirects(
            target.game.identity
                ?.let(emulator::redirectsFor)
                .orEmpty(),
        )
    val owners = { path: String ->
        cardIds(emulator.definition.layout, emulator.saveRoot, redirects.real(emulator.saveRoot, path)).size
    }
    val isShared = { path: String ->
        SaveLocator.isSharedVolume(path) || (SaveLocator.isCard(path) && owners(path) > 1)
    }
    return if (files.keys.any(isShared)) emptyMap() else files
}

private fun SyncRecords.claimedBy(
    emulator: EmulatorRun,
    target: GameTarget,
) = claimedBy(emulator.pkg, emulator.definition.layout, target.game.path)
