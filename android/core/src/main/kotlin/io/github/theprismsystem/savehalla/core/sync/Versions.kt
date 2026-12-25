package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.located
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.holding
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
 * save root and games as a launch check sees them; [running] says whether the emulator is open.
 */
class Versions(
    private val pulls: PullRunner,
    private val access: SaveRootAccess,
    private val glance: suspend (String) -> List<LaunchGlance>,
    private val running: suspend (String) -> Boolean,
) {
    /** Puts [version] in place of the save of the game at [gamePath], which [pkg] plays, while [pkg] is closed. */
    suspend fun restore(
        gamePath: String,
        version: RommSave,
        pkg: String,
    ): RestoreOutcome =
        whileClosed(gamePath, pkg) { pass, target, seen ->
            pulls.restoreVersion(pass, target, version, seen.plan.located(gamePath))
        }

    /** As [restore], from a safety [copy] of the game's save, or of one of its states. */
    suspend fun restoreCopy(
        gamePath: String,
        copy: SafetyCopy,
        pkg: String,
    ): RestoreOutcome =
        whileClosed(gamePath, pkg) { pass, target, seen ->
            if (copy.root != seen.run.saveRoot) return@whileClosed PullOutcome.Failed(OTHER_FOLDER)
            val isState = copy.paths.all { seen.run.definition.stateSlot(it.substringAfterLast('/'), target) != null }
            // A file other games keep saves in too, such as a memory card, stays where the copy has none of it.
            val others = (seen.plan.entries - gamePath).values.flatMap { it.keys }.toSet()
            val replaced = if (isState) emptyList() else seen.plan.located(gamePath) - others
            pulls.restoreCopy(pass, target, copy, replaced)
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
                val seen = glance(pkg).holding(gamePath)
                val target = seen?.targets?.firstOrNull { it.game.path == gamePath }
                if (seen == null || target == null) {
                    RestoreOutcome.Failed(NOT_FOUND)
                } else {
                    outcomeOf(restore(seen.run.pullPass(access) { !running(pkg) }, target, seen))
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
            PullOutcome.SignedOut -> RestoreOutcome.Failed(SIGNED_OUT)
            PullOutcome.Conflict -> RestoreOutcome.Failed(CHANGED_HERE)
        }

    companion object {
        private const val NOT_FOUND = "The emulator doesn't list this game."
        private const val OTHER_FOLDER = "This copy is from another emulator's save folder, or from before it moved."
        private const val SIGNED_OUT = "Sign in to RomM again."
        private const val CHANGED_HERE =
            "The save on this device changed since the last sync, so it wasn't replaced. Try again after the next sync."

        /** Every save of [romId] in [slots], newest first, asked for by [deviceId]. */
        suspend fun list(
            source: SaveSource,
            romId: Int,
            slots: List<String>,
            deviceId: String,
        ): List<RommSave> =
            slots
                .flatMap { source.saves(listOf(romId), it, deviceId) }
                .filter { it.romId == romId }
                .distinctBy { it.id }
                .sortedWith(compareByDescending<RommSave> { it.updatedAt }.thenByDescending { it.id })
    }
}
