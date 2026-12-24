package io.github.theprismsystem.savehalla.core.launch

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.sync.RemoteView
import io.github.theprismsystem.savehalla.core.sync.SyncAction
import io.github.theprismsystem.savehalla.core.sync.TwoWayPlanner
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** One emulator's run, matched games and what one walk of its save root found, for [LaunchCheck]. */
class LaunchGlance(
    val run: EmulatorRun,
    val targets: List<GameTarget>,
    val plan: BackupPlan,
)

sealed interface LaunchDecision {
    data object Resume : LaunchDecision

    data class Offer(
        val games: List<LaunchOffer>,
    ) : LaunchDecision
}

/** RomM's newer save for a game; [conflict] when the device's save changed too. */
data class LaunchOffer(
    val target: GameTarget,
    val remote: RommSave,
    val conflict: Boolean,
)

/**
 * Asks RomM, while a starting emulator is held, whether it has a newer save for any of the
 * emulator's games. A check that fails or takes longer than [budgetMs] lets the game start with the
 * device's saves, and the next sync notices the difference.
 */
class LaunchCheck(
    private val source: SaveSource,
    private val records: () -> SyncRecords,
    private val glance: suspend (pkg: String) -> LaunchGlance?,
    private val budgetMs: Long = BUDGET_MS,
) {
    suspend fun check(
        pkg: String,
        deviceId: String,
    ): LaunchDecision =
        try {
            withTimeoutOrNull(budgetMs) { decide(pkg, deviceId) } ?: LaunchDecision.Resume
        } catch (_: RommException) {
            LaunchDecision.Resume
        } catch (_: IOException) {
            LaunchDecision.Resume
        }

    private suspend fun decide(
        pkg: String,
        deviceId: String,
    ): LaunchDecision {
        val seen = glance(pkg)
        val ids =
            seen
                ?.targets
                ?.map { it.romId }
                ?.distinct()
                .orEmpty()
        val offers =
            if (seen == null || ids.isEmpty()) {
                emptyList()
            } else {
                val definition = seen.run.definition
                val remote = RemoteView.of(source.saves(ids, Settings.SHARED_SLOT), emptyList(), definition.layout)
                val known = records().forPackage(pkg)
                TwoWayPlanner(definition, deviceId).decide(seen.targets, seen.plan, known, remote).mapNotNull {
                    val asks = it.save == SyncAction.DOWNLOAD || it.save == SyncAction.CONFLICT
                    it.remoteSave?.takeIf { asks }?.let { save ->
                        LaunchOffer(
                            it.target,
                            save,
                            it.save == SyncAction.CONFLICT,
                        )
                    }
                }
            }
        return if (offers.isEmpty()) LaunchDecision.Resume else LaunchDecision.Offer(offers)
    }

    companion object {
        const val BUDGET_MS = 2_000L
    }
}
