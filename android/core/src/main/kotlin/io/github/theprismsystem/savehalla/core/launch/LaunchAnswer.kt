package io.github.theprismsystem.savehalla.core.launch

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.withConflict
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Answer
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.watch.LaunchGate

/**
 * Carries out the player's answer while the helper holds a starting emulator of [pkg]. A pulls
 * RomM's saves one game at a time until the hold ends. B keeps this device's save for the next sync
 * to upload, for the games whose save changed here too. For the others it only skips RomM's this
 * time, since an older save must not go up over a newer one. No answer, or no popup to ask with,
 * leaves the offers as conflicts. Whatever A asked for that didn't come down waits as a conflict too.
 */
class LaunchAnswer(
    private val records: JsonFileStore<SyncRecords>,
    private val pkg: String,
) {
    /**
     * What became of each pull A (RomM's saves) asked for. Empty for B (this device's) or no
     * answer. [released] is whether writing has to stop: the helper has let the emulator run, or is
     * about to.
     */
    suspend fun act(
        choice: Choice?,
        offer: LaunchDecision.Offer,
        released: () -> Boolean,
        pull: suspend (LaunchOffer) -> PullOutcome,
    ): List<Pair<LaunchOffer, PullOutcome>> =
        when (choice) {
            Choice.KEEP_ROMM ->
                offer.games.map { game ->
                    // Once the emulator runs, a pull would write under it.
                    val outcome = if (released()) PullOutcome.Conflict else pull(game)
                    if (outcome != PullOutcome.Pulled) conflicted(game)
                    game to outcome
                }
            Choice.KEEP_DEVICE -> {
                val answers =
                    offer.games.filter { it.conflict }.associate { game ->
                        ConflictKey(GameKey(pkg, game.target.game.path)) to
                            Answer(Choice.KEEP_DEVICE, game.local, game.remote.id, game.remote.updatedAt)
                    }
                records.update { it.copy(conflicts = it.conflicts - answers.keys, answers = it.answers + answers) }
                emptyList()
            }
            null -> emptyList<Pair<LaunchOffer, PullOutcome>>().also { leave(offer) }
        }

    /** Leaves RomM's newer saves as conflicts, for when the player can't be asked or didn't answer. */
    fun leave(offer: LaunchDecision.Offer) {
        offer.games.forEach(::conflicted)
    }

    private fun conflicted(game: LaunchOffer) {
        val remote = game.remote
        val conflict =
            Conflict(
                game.target.game.path,
                game.target.romId,
                pkg,
                localChangedAtMs = game.hereMs,
                local = game.local,
            ).withRemote(remote)
        records.update { it.withConflict(conflict) }
    }

    companion object {
        /** Kept for the download, the safety copy and the restore after the player answers. */
        const val PULL_BUDGET_MS = 15_000L

        /** Kept clear at the end of the hold, so a restore that starts in time also ends in it. */
        const val RESTORE_MS = 5_000L

        /**
         * Whether a pull may start writing at [nowMs]. The helper lets the emulator run when the hold
         * reaches its limit, and a session that doesn't watch the emulator never hears that it did.
         */
        fun mayWrite(
            heldAtMs: Long,
            nowMs: Long,
        ): Boolean = nowMs < heldAtMs + LaunchGate.LIMIT_MS - RESTORE_MS

        /** How long the popup can wait for an answer at [nowMs] and still leave the pull its time. */
        fun answerWindowMs(
            heldAtMs: Long,
            nowMs: Long,
        ): Long = (heldAtMs + LaunchGate.LIMIT_MS - PULL_BUDGET_MS - nowMs).coerceAtLeast(0)
    }
}
