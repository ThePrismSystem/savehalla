package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.holding
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import java.io.IOException

sealed interface RestoreOutcome {
    data object Restored : RestoreOutcome

    data object EmulatorRunning : RestoreOutcome

    data class Failed(
        val message: String,
    ) : RestoreOutcome
}

/**
 * Puts an older save of a game back. [glance] gives an emulator's save root and games as a launch
 * check sees them; [running] says whether the emulator is open.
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
        try {
            if (running(pkg)) RestoreOutcome.EmulatorRunning else restoreStopped(gamePath, version, pkg)
        } catch (e: IOException) {
            RestoreOutcome.Failed(e.message ?: HelperGone.MESSAGE)
        }

    private suspend fun restoreStopped(
        gamePath: String,
        version: RommSave,
        pkg: String,
    ): RestoreOutcome {
        val seen = glance(pkg).holding(gamePath)
        val target = seen?.targets?.firstOrNull { it.game.path == gamePath }
        val outcome =
            if (seen == null || target == null) {
                PullOutcome.Failed(NOT_FOUND)
            } else {
                val located =
                    seen.plan.entries[gamePath]
                        .orEmpty()
                        .keys
                        .toList()
                pulls.restoreVersion(seen.run.pullPass(access), target, version, located)
            }
        return when (outcome) {
            PullOutcome.Pulled -> RestoreOutcome.Restored
            is PullOutcome.Failed -> RestoreOutcome.Failed(outcome.reason)
            is PullOutcome.Retry -> RestoreOutcome.Failed(outcome.reason)
            PullOutcome.SignedOut -> RestoreOutcome.Failed(SIGNED_OUT)
            PullOutcome.Conflict -> RestoreOutcome.Failed(CHANGED_HERE)
        }
    }

    companion object {
        private const val NOT_FOUND = "The emulator doesn't list this game."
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
