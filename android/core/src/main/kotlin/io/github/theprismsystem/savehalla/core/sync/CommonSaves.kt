package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.idsOf
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.settings.Settings

/** What RomM's save of a game is next to the one on the device, which another game in RomM has too. */
internal enum class Weighed {
    /** No other game has that save, or the other game's is no newer. */
    FINE,

    /** It is an older save of the other game. */
    OLDER,

    /** Nothing tells which one is newer. */
    UNSURE,
}

/**
 * The games of [targets] that are one save on the device and several games in RomM, such as the two discs of a
 * GameCube game. They have the same ID and the same save files. RomM has a line of saves for each, as [remote] shows,
 * and one can be behind the other. So what comes down for one game must not replace a newer save of the other.
 */
internal class CommonSaves(
    private val targets: List<GameTarget>,
    private val remote: RemoteView,
) {
    /** The other games in RomM with an ID of [target]'s. Each can still have a save of its own. */
    fun namesakes(target: GameTarget): List<GameTarget> = targets.filter { it.isNamesakeOf(target) }

    /** The games that have their save in the same files as [target], which [files] gives as they are now. */
    fun sharing(
        target: GameTarget,
        files: (GameTarget) -> Set<String>,
    ): List<GameTarget> {
        val here = files(target)
        return namesakes(target).filter { here.isNotEmpty() && files(it) == here }
    }

    /**
     * The game that shares [target]'s save and last synced it after [target] did, when that was another save. With it
     * goes its record. [records] are the emulator's.
     */
    fun newerOf(
        target: GameTarget,
        records: Map<String, GameRecord>,
        files: (GameTarget) -> Set<String>,
    ): Pair<GameTarget, GameRecord>? {
        val own = records[target.game.path].forRom(target.romId)
        return sharing(target, files)
            .mapNotNull { other -> records[other.game.path].forRom(other.romId)?.let { other to it } }
            .filter { (_, it) -> it.slot == Settings.SHARED_SLOT && it.contentHash != null && it.isNewerThan(own) }
            .maxByOrNull { (_, it) -> it.syncedAtMs ?: Long.MAX_VALUE }
    }

    /** What RomM's save [theirs] of [target] is next to the one in its files, as [newerOf] takes them. */
    fun weigh(
        target: GameTarget,
        theirs: RommSave,
        records: Map<String, GameRecord>,
        files: (GameTarget) -> Set<String>,
    ): Weighed {
        val (_, newest) = newerOf(target, records, files) ?: return Weighed.FINE
        val isPast = RommTime.isAfter(newest.syncedSaveAt, theirs.updatedAt)
        return when {
            theirs.contentHash == newest.contentHash -> Weighed.FINE
            isPast && newest.romId to theirs.contentHash in remote.hashes -> Weighed.OLDER
            // The other game gets the same newer save.
            !isPast && theirs.isSameAs(remote.saves[newest.romId]) -> Weighed.FINE
            else -> Weighed.UNSURE
        }
    }

    /** Whether RomM's save [theirs] of [target] is one that another game with its ID had before its newest. */
    fun isOldOfAnother(
        target: GameTarget,
        theirs: RommSave,
    ): Boolean =
        namesakes(target).any { other ->
            val newest = remote.saves[other.romId]
            !theirs.isSameAs(newest) &&
                RommTime.isAfter(newest?.updatedAt, theirs.updatedAt) &&
                other.romId to theirs.contentHash in remote.hashes
        }

    private fun RommSave.isSameAs(other: RommSave?) = contentHash != null && contentHash == other?.contentHash

    private val GameRecord.syncedAtMs: Long? get() = syncedSaveAt?.let(RommTime::epochMs)

    /** Whether this save is another one than [own]'s and was synced after it. So it counts when a time isn't known. */
    private fun GameRecord.isNewerThan(own: GameRecord?): Boolean {
        val isEarlier = RommTime.isAfter(own?.syncedSaveAt, syncedSaveAt) || own?.syncedSaveAt == syncedSaveAt
        return own?.contentHash != contentHash && !(syncedAtMs != null && isEarlier)
    }
}

/** Whether this is another game in RomM with an ID of [target]'s. */
internal fun GameTarget.isNamesakeOf(target: GameTarget): Boolean =
    romId != target.romId &&
        game.platform == target.game.platform &&
        idsOf(this).any { it in idsOf(target) }

/** The steps of one run for games that share a save, decided over [input] and the emulator's [records]. */
internal class CommonSteps(
    private val common: CommonSaves,
    private val input: TwoWayInput,
    private val records: Map<String, GameRecord>,
) {
    private val files = { game: GameTarget -> input.saveEntries(game).keys }
    private val changed =
        input.plan.collect
            .map { it.game.path }
            .toSet()

    /**
     * [steps], where no game takes a save that another one with the same save files has left behind. The newer save
     * goes up for both, once nothing is open for the other game. [hashHere] collects the save of a game.
     */
    fun settle(
        steps: List<TwoWayStep>,
        hashHere: (GameTarget) -> String?,
    ): List<TwoWayStep> {
        val weighed = steps.map { weighed(it, steps) }
        val lagging = weighed.mapNotNull { lagging(it, weighed, hashHere) }.toMap()
        return weighed.map { step -> lagging[step.path]?.let { step.copy(save = it) } ?: step }
    }

    private fun weighed(
        step: TwoWayStep,
        all: List<TwoWayStep>,
    ): TwoWayStep {
        val target = step.decision.target
        val theirs = step.decision.remoteSave?.takeIf { step.save in OPEN && step.saveAnswer == null }
        return when (theirs?.let { common.weigh(target, it, records, files) }) {
            null, Weighed.FINE -> step
            Weighed.UNSURE -> step.copy(save = SyncAction.CONFLICT)
            Weighed.OLDER -> {
                val others = common.sharing(target, files).map { it.game.path }
                val isOpen = all.any { it.path in others && it.save in OPEN }
                step.copy(save = if (isOpen) SyncAction.NOTHING else SyncAction.UPLOAD)
            }
        }
    }

    /**
     * What to do when [step]'s game was last synced with an older save than another one in the same files, as earlier
     * versions could leave them. Either its save in RomM is behind, or the older save replaced the newer one here.
     * Then the player decides for the other game, whose path comes with the action.
     */
    private fun lagging(
        step: TwoWayStep,
        all: List<TwoWayStep>,
        hashHere: (GameTarget) -> String?,
    ): Pair<String, SyncAction>? {
        val target = step.decision.target
        val own = records[step.path].forRom(target.romId)?.takeIf { isIdle(step) && it.copyOf == null }
        val newest = own?.let { common.newerOf(target, records, files)?.second }
        val ahead = all.firstOrNull { it.decision.target.romId == newest?.romId && it.saveAnswer == null }
        val here =
            when (ahead?.save) {
                // The files are as they were when this game synced, and changed for the other one.
                SyncAction.UPLOAD -> own?.contentHash?.takeIf { ahead.path in changed }
                SyncAction.NOTHING -> hashHere(target)
                else -> null
            }
        return when {
            ahead == null || here == null -> null
            here == own?.contentHash -> ahead.path to SyncAction.CONFLICT
            here == newest?.contentHash -> step.path to SyncAction.UPLOAD
            else -> null
        }
    }

    private fun isIdle(step: TwoWayStep) =
        step.save == SyncAction.NOTHING && step.decision.remoteSave != null && step.path !in changed

    private companion object {
        val OPEN = setOf(SyncAction.DOWNLOAD, SyncAction.CONFLICT)
    }
}
