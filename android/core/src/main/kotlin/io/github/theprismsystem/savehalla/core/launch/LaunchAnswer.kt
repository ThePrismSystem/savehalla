package io.github.theprismsystem.savehalla.core.launch

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.isUnread
import io.github.theprismsystem.savehalla.core.backup.withConflict
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Answer
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.PullOutcome

/**
 * Carries out the player's answer while the helper holds a starting emulator of [pkg]. A pulls
 * RomM's saves one game at a time until the hold ends. B keeps this device's save for the next sync
 * to upload, for the games whose save changed here too. For the others it only skips RomM's this
 * time, since an older save must not go up over a newer one. That also goes for a game that SaveHalla doesn't know
 * to have a save here, as the next one would be a new save: the sync after it asks. No answer, or no popup to ask with,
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
                // Of games that share a save, the one with the newest goes first.
                offer.games.sortedByDescending { RommTime.epochMs(it.remote.updatedAt) }.map { game ->
                    // Once the emulator runs, a pull would write under it.
                    val outcome = if (released()) PullOutcome.Conflict else pull(game)
                    if (outcome != PullOutcome.Pulled) conflicted(game)
                    game to outcome
                }
            Choice.KEEP_DEVICE -> {
                val answers =
                    offer.games.filter { it.conflict && hasSave(it) }.associate { game ->
                        ConflictKey(GameKey(pkg, game.target.game.path)) to
                            Answer(
                                Choice.KEEP_DEVICE,
                                game.local,
                                game.remote.id,
                                game.remote.updatedAt,
                                isUnread(game),
                            )
                    }
                records.update { it.copy(conflicts = it.conflicts - answers.keys, answers = it.answers + answers) }
                emptyList()
            }
            null -> emptyList<Pair<LaunchOffer, PullOutcome>>().also { leave(offer) }
        }

    /** Whether a sync found a save of [game] here. Its files alone can also be a blank memory card. */
    private fun hasSave(game: LaunchOffer): Boolean {
        val known = records.read()
        val key = GameKey(pkg, game.target.game.path)
        val record = known.games[key].forRom(game.target.romId)
        val isSynced = record?.base != null && !record.saveMissing
        return key !in known.withoutSave && (isSynced || ConflictKey(key) in known.conflicts)
    }

    /** Whether the last sync couldn't read the save of [game]. */
    private fun isUnread(game: LaunchOffer): Boolean {
        val known = records.read()
        val key = GameKey(pkg, game.target.game.path)
        return known.conflicts[ConflictKey(key)]?.isUnread == true ||
            known.games[key].forRom(game.target.romId)?.isUnread == true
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
                isUnread = isUnread(game),
            ).withRemote(remote)
        records.update { it.withConflict(conflict) }
    }
}
