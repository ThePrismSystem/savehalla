package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.isOnlyOf
import io.github.theprismsystem.savehalla.core.backup.located
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.backup.stateSlotAt
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.SaveModel
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.launch.holding
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.NEWEST_LAST
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import java.io.IOException

sealed interface RestoreOutcome {
    data object Restored : RestoreOutcome

    data object EmulatorRunning : RestoreOutcome

    /** The save on the device is a mix until the next sync puts back the one from before. */
    data object Incomplete : RestoreOutcome

    /** The save on the device is as it was. */
    data class Failed(
        val message: String,
    ) : RestoreOutcome
}

/**
 * Puts an older save of a game back: one from RomM, or a safety copy. [glance] gives an emulator's
 * save root and games as a launch check sees them, and what kept it from seeing some. [running]
 * says whether the emulator is open.
 */
class Versions(
    private val pulls: PullRunner,
    private val access: SaveRootAccess,
    private val glance: suspend (String) -> LaunchGlances,
    /** The folders below the save root that a layout's saves are in, as [SaveCollector.subdirs] has them. */
    private val saveFolders: (String) -> List<String>,
    private val running: suspend (String) -> Boolean,
) {
    /** Puts [version] in place of the save of the game at [gamePath], which [pkg] plays, while [pkg] is closed. */
    suspend fun restore(
        gamePath: String,
        version: RommSave,
        pkg: String,
    ): RestoreOutcome =
        whileClosed(gamePath, pkg) { pass, target, seen ->
            pulls.restoreVersion(pass, target, version, seen.plan.located(target.game.path))
        }

    /** As [restore], from a safety [copy] of the game's save, or of one of its states. */
    suspend fun restoreCopy(
        gamePath: String,
        copy: SafetyCopy,
        pkg: String,
    ): RestoreOutcome =
        whileClosed(gamePath, pkg) { pass, target, seen ->
            pulls.withPrivate(copy, gamePath) { restoreFrom(it, pass, target, seen) }
        }

    private suspend fun restoreFrom(
        copy: SafetyCopy,
        pass: PullPass,
        target: GameTarget,
        seen: LaunchGlance,
    ): PullOutcome =
        if (copy.root != seen.run.saveRoot) {
            PullOutcome.Failed(OTHER_FOLDER)
        } else if (!copy.trusted && !copy.isOnlyOf(target, seen.run.definition)) {
            PullOutcome.Failed(NOT_OWN)
        } else {
            val isState = copy.fileNames.all { seen.run.definition.stateSlot(it, target) != null }
            // A memory card or another file that can hold other games' saves stays. Those games may not be
            // in RomM, so nothing here knows of them.
            val located = seen.plan.located(target.game.path)
            val replaced =
                if (isState) {
                    emptyList()
                } else {
                    located.filter { seen.run.definition.isOnlyOf(target, it) } + pass.autoStates(target)
                }
            pulls.restoreCopy(pass, target, copy, replaced, isState)
        }

    private suspend fun whileClosed(
        gamePath: String,
        pkg: String,
        restore: suspend (PullPass, GameTarget, LaunchGlance) -> PullOutcome,
    ): RestoreOutcome =
        try {
            if (running(pkg)) {
                RestoreOutcome.EmulatorRunning
            } else {
                val glances = glance(pkg)
                val seen = glances.seen.holding(gamePath)
                val target = seen?.targetOf(gamePath)
                val isPending = GameKey(pkg, gamePath) in pulls.records.read().pendingPutBacks
                if (isPending || glances.isHalfRestored(gamePath)) {
                    // A glance leaves out a game whose last restore stopped partway.
                    RestoreOutcome.Incomplete
                } else if (seen == null || target == null) {
                    RestoreOutcome.Failed(glances.problem ?: NOT_FOUND)
                } else {
                    val pass = seen.run.pullPass(access) { !running(pkg) }
                    outcomeOf(
                        pulls.records.askedByPlayer(GameKey(pkg, target.game.path)) { restore(pass, target, seen) },
                    )
                }
            }
        } catch (e: IOException) {
            RestoreOutcome.Failed(e.message ?: HelperGone.MESSAGE)
        }

    private fun outcomeOf(pulled: PullOutcome): RestoreOutcome =
        when (pulled) {
            PullOutcome.Pulled -> RestoreOutcome.Restored
            PullOutcome.Running -> RestoreOutcome.EmulatorRunning
            PullOutcome.Incomplete -> RestoreOutcome.Incomplete
            is PullOutcome.Failed -> RestoreOutcome.Failed(pulled.reason)
            is PullOutcome.Retry -> RestoreOutcome.Failed(pulled.reason)
            is PullOutcome.NeedsProfile -> RestoreOutcome.Failed(PICK_PROFILE)
            PullOutcome.SignedOut -> RestoreOutcome.Failed(SIGNED_OUT)
            PullOutcome.Conflict -> RestoreOutcome.Failed(CHANGED_HERE)
        }

    /** Whether [copy] holds nothing but [target]'s own saves and states, all below the save root. */
    private fun SafetyCopy.isOnlyOf(
        target: GameTarget,
        definition: EmulatorDefinition,
    ): Boolean =
        moved.isEmpty() &&
            paths.all { path ->
                (definition.isOnlyOf(target, path) && definition.savesIn(path)) ||
                    definition.stateSlotAt(path, target) != null ||
                    path in definition.autoStatesOf(target)
            }

    /** Whether [path] is in a save folder. The ID can also be in the name of a game's settings or cheats. */
    private fun EmulatorDefinition.savesIn(path: String): Boolean =
        packed != null ||
            saveModel != SaveModel.Plain ||
            saveFolders(layout).any { it.isEmpty() || path.startsWith("$it/") }

    companion object {
        private const val NOT_OWN =
            "SaveHalla can't tell that this backup holds only this game's save. It is from before a reset, " +
                "or another app changed it."
        private const val NOT_FOUND =
            "SaveHalla can't tell yet where this emulator keeps the save. Play the game once, close it, then try again."
        private const val OTHER_FOLDER = "This backup is from another emulator's save folder, or from before it moved."
        internal const val PICK_PROFILE = "Pick a profile for this emulator under Emulators, then try again."
        private const val SIGNED_OUT = "Sign in to RomM again."
        private const val CHANGED_HERE =
            "The save on this device changed since the last sync, so it wasn't replaced. Try again after the next sync."

        /**
         * Every save of [romId] in [slots] that is in one of [layouts], newest first, asked for by [deviceId].
         * Without them, as for a game RetroArch has yet to sync, every emulator's.
         */
        suspend fun list(
            source: SaveSource,
            romId: Int,
            slots: List<String>,
            deviceId: String,
            layouts: Set<String>?,
        ): List<RommSave> =
            slots
                .flatMap { source.saves(listOf(romId), it, deviceId) }
                .filter { it.romId == romId && (layouts == null || it.emulator in layouts) }
                .distinctBy { it.id }
                .sortedWith(NEWEST_LAST.reversed())

        /**
         * The emulator package whose save of [game] to show and restore. It is the one that last
         * synced the game, else the one the game is installed in, else a [watched] one that plays
         * it.
         */
        fun packageFor(
            game: LocalGame,
            records: SyncRecords,
            definitions: List<EmulatorDefinition>,
            watched: Set<String>,
        ): String? =
            records.games
                .filterKeys { it.path == game.path }
                .maxByOrNull { (_, record) -> record.inRommAtMs ?: 0 }
                ?.key
                ?.pkg
                ?: game.installedBy
                ?: definitions.filter { it.plays(game) }.flatMap { it.packages }.firstOrNull { it in watched }

        /** The layout [pkg] keeps the save of the game at [path] in, where that's known without a look. */
        fun layoutOf(
            pkg: String,
            path: String,
            records: SyncRecords,
            definitions: List<EmulatorDefinition>,
        ): String? =
            records.game(pkg, path)?.layout
                ?: definitions.forPackage(pkg)?.takeIf { it.saveModel == SaveModel.Plain }?.layout
    }
}
