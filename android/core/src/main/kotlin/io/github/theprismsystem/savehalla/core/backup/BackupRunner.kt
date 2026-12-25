package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.GameMove
import io.github.theprismsystem.savehalla.core.definitions.gameMoves
import io.github.theprismsystem.savehalla.core.definitions.gameOptions
import io.github.theprismsystem.savehalla.core.definitions.gameRedirects
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveUpload
import io.github.theprismsystem.savehalla.core.romm.StateUpload
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.Conflicts
import java.io.File
import java.io.IOException

/** The upload calls of [RommClient]. */
interface SaveUploader {
    suspend fun uploadSave(upload: SaveUpload): RommSave

    suspend fun uploadState(upload: StateUpload): RommState
}

/**
 * What a run needs from the device: a scratch folder, the version of an emulator by package, the
 * time, and a way to copy a file from the save root into the scratch folder.
 */
data class BackupEnvironment(
    val tempDir: File,
    val emulatorVersion: (String) -> String,
    val now: () -> Long,
    /** Told the path of the game whose upload starts, and null when it ends. */
    val uploading: suspend (String?) -> Unit = {},
    val copy: suspend (path: String, into: File) -> Unit,
)

/** The emulator whose saves are backed up, by its package [pkg], with its save root as read for this run. */
data class EmulatorRun(
    val pkg: String,
    val definition: EmulatorDefinition,
    val saveRoot: String,
    val listing: List<String>,
    val options: Map<String, String>,
    /** The profile the emulator's own settings name, used until the player picks one. */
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
) {
    /** [options], changed by [game]'s own settings, and its own card when it plays one. */
    fun optionsFor(game: GameIdentity): Map<String, String> {
        val options = options + definition.gameOptions(gameSettings, game)
        val own = definition.ownCards?.takeIf { ownCards && game.titleId.isNotBlank() } ?: return options
        val slot = options[own.option]
        return if (slot == null || slot.equals(own.defaultCard, ignoreCase = true)) {
            options + (own.option to own.card.replace("{serial}", game.titleId))
        } else {
            options
        }
    }

    /** [redirects], with the files [game]'s own settings point elsewhere. */
    fun redirectsFor(game: GameIdentity): Map<String, String> =
        redirects + definition.gameRedirects(gameSettings, game) { redirects[it] ?: "$saveRoot/$it" }

    /**
     * [listing], as sigil sees it for [game]: each file its own settings point elsewhere is listed while that
     * file is there, and left out while it isn't, so sigil neither misses the game's card nor reads another.
     */
    fun listingFor(game: GameIdentity): List<String> {
        val own = definition.gameMoves(gameSettings, game)
        if (own.isEmpty()) return listing
        val (present, absent) = own.entries.partition { (move, value) -> move.below(saveRoot, value) in gameFiles }
        val gone = absent.map { it.key.file }.toSet()
        return listing.filterNot { it in gone } + present.map { it.key.file }.filterNot { it in listing }
    }
}

/** What sigil needs to collect or restore [identity]'s save; [profiles] are the player's picks. */
fun EmulatorRun.collectRequest(
    identity: GameIdentity,
    contentPath: String,
    profiles: Map<String, String>,
    state: ByteArray?,
) = CollectRequest(
    identity,
    definition.layout,
    contentPath,
    sigilRoot,
    listingFor(identity),
    optionsFor(identity),
    profiles[pkg] ?: profile,
    state,
    redirectsFor(identity),
)

sealed interface BackupOutcome {
    data class Done(
        val uploaded: Int,
        val unchanged: Int,
    ) : BackupOutcome

    /** RomM refused the token; nothing more is uploaded until the player signs in again. */
    data object SignedOut : BackupOutcome

    /** RomM couldn't be reached or failed while uploading [game]; try the whole run again later. */
    data class Retry(
        val reason: String,
        val game: String? = null,
    ) : BackupOutcome

    /** The emulator has several profiles and the player hasn't said whose saves to back up. */
    data class NeedsProfile(
        val profiles: List<String>,
    ) : BackupOutcome
}

/** Starts the error noted on a game whose state file couldn't be read; a state upload clears it. */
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
        val base = records.read().sigilStateFor(identity, layout)
        val unit = File(environment.tempDir.apply { mkdirs() }, "same-$layout-${target.romId}")
        val result =
            try {
                val request = emulator.collectRequest(identity, target.contentPath, settings().profiles, base)
                collector.collect(request, unit)
            } finally {
                unit.delete()
            }
        val same = (result as? CollectResult.Collected)?.takeIf { it.contentHash == remote.contentHash }
        if (same != null) recordSame(emulator, plan, target, remote, same.state)
        return same != null
    }

    private fun recordSame(
        emulator: EmulatorRun,
        plan: BackupPlan,
        target: GameTarget,
        remote: RommSave,
        state: ByteArray,
    ) {
        val identity = checkNotNull(target.game.identity)
        records.update { all ->
            all
                .withGame(target.game.path, target.romId, emulator.pkg) {
                    it.copy(
                        snapshot = it.snapshot + plan.entries[target.game.path].orEmpty(),
                        contentHash = remote.contentHash,
                        pulledSaveId = null,
                        syncedSaveAt = remote.updatedAt,
                        slot = Settings.SHARED_SLOT,
                        lastError = null,
                    )
                }.withSigilState(identity, emulator.definition.layout, state)
        }
    }

    /** Runs an upload: a refused token stops the run, an unreachable or failing server asks for a retry. */
    private suspend fun attempt(
        target: GameTarget,
        pkg: String,
        local: Map<String, FileEntry>,
        block: suspend () -> Unit,
    ): BackupOutcome? {
        environment.uploading(target.game.path)
        return try {
            block()
            null
        } catch (_: RommException.Unauthorized) {
            BackupOutcome.SignedOut
        } catch (e: RommException.Conflict) {
            null.also { conflicted(target, pkg, local, e.message.orEmpty()) }
        } catch (e: RommException) {
            if (e.retryable) {
                BackupOutcome.Retry(e.message.orEmpty(), target.game.path)
            } else {
                null.also { recordError(target, pkg, e.message.orEmpty()) }
            }
        } finally {
            environment.uploading(null)
        }
    }

    /** In two-way sync, RomM's newer save in the slot is the player's to weigh; a backup notes it. */
    private fun conflicted(
        target: GameTarget,
        pkg: String,
        local: Map<String, FileEntry>,
        message: String,
    ) {
        if (settings().mode != SyncMode.TWO_WAY) return recordError(target, pkg, message)
        val conflict =
            Conflict(target.game.path, target.romId, pkg, localChangedAtMs = environment.now(), local = local)
        records.update { it.withConflict(conflict) }
    }

    private fun recordError(
        target: GameTarget,
        pkg: String,
        message: String,
    ) {
        records.update { all -> all.withGame(target.game.path, target.romId, pkg) { it.copy(lastError = message) } }
    }

    /** Copies a state file out of the save root; one that can't be read is noted on its game and skipped. */
    private suspend fun copied(
        emulator: EmulatorRun,
        state: StateTarget,
        into: File,
    ): Boolean =
        try {
            environment.copy("${emulator.saveRoot}/${state.path}", into)
            true
        } catch (e: HelperGone) {
            throw e
        } catch (_: IOException) {
            recordError(state.target, emulator.pkg, UNREADABLE + into.name)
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
        private var uploaded = 0
        private var unchanged = 0

        suspend fun run(): BackupOutcome {
            environment.tempDir.mkdirs()
            val outcome = saves() ?: states() ?: BackupOutcome.Done(uploaded, unchanged)
            plan.unreadable.forEach { (target, message) -> recordError(target, pkg, message) }
            return outcome
        }

        private suspend fun saves(): BackupOutcome? {
            val queue = ArrayDeque(plan.collect.filter { it.game.identity != null })
            val putBack = mutableSetOf<String>()
            var stop: BackupOutcome? = null
            while (stop == null && queue.isNotEmpty()) {
                val target = queue.removeFirst()
                when (val step = collectOrUpload(target)) {
                    Step.Next -> Unit
                    is Step.Stop -> stop = step.outcome
                    is Step.Uncollected ->
                        if (putBack.add(target.game.path)) {
                            queue.addLast(target)
                        } else {
                            recordError(target, pkg, listOfNotNull(UNCOLLECTED, step.problem).joinToString(": "))
                        }
                }
            }
            return stop
        }

        private suspend fun collectOrUpload(target: GameTarget): Step {
            val identity = checkNotNull(target.game.identity)
            val base = records.read().sigilStateFor(identity, layout)
            val unit = File(environment.tempDir, "unit-$layout-${target.romId}")
            return try {
                when (
                    val result =
                        collector.collect(
                            emulator.collectRequest(identity, target.contentPath, settings.profiles, base),
                            unit,
                        )
                ) {
                    CollectResult.NoSaves -> Step.Next
                    is CollectResult.Collected ->
                        if (result.changed || target.game.path in plan.force) {
                            upload(target, result, unit, base).toStep()
                        } else {
                            keep(target)
                        }
                    is CollectResult.Refused -> refused(target, result)
                }
            } finally {
                unit.delete()
            }
        }

        private fun keep(target: GameTarget): Step {
            val entries = plan.entries[target.game.path].orEmpty()
            records.update { all ->
                all.withGame(target.game.path, target.romId, pkg) {
                    it.copy(
                        snapshot =
                            it.snapshot + entries,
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
                val slot = settings.uploadSlot(deviceId)
                val stored =
                    client.uploadSave(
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
                        ),
                    )
                val identity = checkNotNull(target.game.identity)
                records.update { all ->
                    // A restore since the collect wrote a newer base for sigil; this one is older than it.
                    val newer = all.sigilStateFor(identity, layout) contentEquals base
                    (if (newer) all.withSigilState(identity, layout, result.state) else all)
                        .withGame(target.game.path, target.romId, pkg) {
                            it.copy(
                                snapshot = it.snapshot + entries,
                                contentHash = result.contentHash,
                                pulledSaveId = null,
                                syncedSaveAt = stored.updatedAt,
                                slot = slot,
                                uploadedAtMs = environment.now(),
                                lastError = null,
                                emulatorVersion = version,
                            )
                        }.settled(Conflicts.key(pkg, target.game.path, null))
                }
                uploaded++
            }
        }

        /** AMBIGUOUS stops the run for a profile choice; UNCOLLECTED waits behind the other games once. */
        private fun refused(
            target: GameTarget,
            result: CollectResult.Refused,
        ): Step =
            when (result.code) {
                AMBIGUOUS -> Step.Stop(BackupOutcome.NeedsProfile(result.profiles))
                UNCOLLECTED -> Step.Uncollected(result.problem)
                else ->
                    Step.Next.also {
                        recordError(
                            target,
                            pkg,
                            listOfNotNull(result.code, result.problem).joinToString(": "),
                        )
                    }
            }

        private suspend fun states(): BackupOutcome? {
            var stop: BackupOutcome? = null
            val pending = plan.states.iterator()
            while (stop == null && pending.hasNext()) stop = state(pending.next())
            return stop
        }

        private suspend fun state(state: StateTarget): BackupOutcome? {
            val file = File(environment.tempDir, state.path.substringAfterLast('/'))
            return try {
                if (copied(emulator, state, file)) {
                    attempt(state.target, pkg, mapOf(state.path to state.entry)) {
                        val stored =
                            client.uploadState(
                                StateUpload(
                                    romId = state.target.romId,
                                    emulator = layout,
                                    emulatorVersion = version,
                                    deviceId = deviceId,
                                    fileName = file.name,
                                    body = file,
                                ),
                            )
                        records.update { all ->
                            all
                                .withGame(state.target.game.path, state.target.romId, pkg) {
                                    it.withState(state.slot, state.sha256, stored.version).copy(
                                        snapshot = it.snapshot + (state.path to state.entry),
                                        lastError = it.lastError?.takeUnless { e -> e.startsWith(UNREADABLE) },
                                    )
                                }.settled(Conflicts.key(pkg, state.target.game.path, state.slot))
                        }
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
            val problem: String?,
        ) : Step
    }

    private fun BackupOutcome?.toStep(): Step = this?.let { Step.Stop(it) } ?: Step.Next

    private companion object {
        const val AMBIGUOUS = "AMBIGUOUS"
        const val UNCOLLECTED = "UNCOLLECTED"
    }
}
