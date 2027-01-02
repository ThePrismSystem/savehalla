package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.holdSave
import io.github.theprismsystem.savehalla.core.backup.idsOf
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.SaveFamilies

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
    private val byId =
        targets
            .flatMap { target -> idsOf(target).map { (target.game.platform to it) to target } }
            .groupBy({ it.first }, { it.second })

    /** The other games in RomM with an ID of [target]'s. Each can still have a save of its own. */
    fun namesakes(target: GameTarget): List<GameTarget> =
        idsOf(target)
            .flatMap { byId[target.game.platform to it].orEmpty() }
            .distinct()
            .filter { it.romId != target.romId }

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
            isPast && isBefore(theirs, newest, target) -> Weighed.OLDER
            // The other game gets the same newer save.
            !isPast && theirs.isSameAs(remote.saves[newest.romId]) -> Weighed.FINE
            else -> Weighed.UNSURE
        }
    }

    /**
     * Whether RomM's save [theirs] of [target] is one that another game with its ID had before its newest. A game with
     * other [files] than [target]'s has a save of its own.
     */
    fun isOldOfAnother(
        target: GameTarget,
        theirs: RommSave,
        files: (GameTarget) -> Set<String>,
    ): Boolean =
        namesakes(target).filter { files(it) == files(target) }.any { other ->
            val newest = remote.saves[other.romId]
            !theirs.isSameAs(newest) &&
                RommTime.isAfter(newest?.updatedAt, theirs.updatedAt) &&
                other.romId to theirs.contentHash in remote.hashes
        }

    /** Whether the other game's save of [newest] was made from the one that it had with the content of [theirs]. */
    private fun isBefore(
        theirs: RommSave,
        newest: GameRecord,
        target: GameTarget,
    ): Boolean {
        val slot = remote.slots[newest.romId] ?: return false
        val old = theirs.contentHash?.let(slot::holding)
        val next = slot.parent(newest)
        val family = SaveFamilies.layoutsWith(old?.emulator.orEmpty(), target.game.platform.orEmpty())
        return old != null && next != null && slot.line(old, next, old.emulator, family) != Line.UNKNOWN
    }

    private fun RommSave.isSameAs(other: RommSave?) = contentHash != null && contentHash == other?.contentHash
}

private val GameRecord.syncedAtMs: Long? get() = syncedSaveAt?.let(RommTime::epochMs)

/** Whether this save is another one than [own]'s and was synced after it. So it counts when a time isn't known. */
private fun GameRecord.isNewerThan(own: GameRecord?): Boolean {
    val isEarlier = RommTime.isAfter(own?.syncedSaveAt, syncedSaveAt) || own?.syncedSaveAt == syncedSaveAt
    return own?.contentHash != contentHash && !(syncedAtMs != null && isEarlier)
}

/**
 * Whether the save in the files that this game shares with that of [other] comes from this one's: it was the last
 * that SaveHalla sent or put there. [GameRecord.pulledAtMs] can be the time of a state, so it counts for this game only
 * without any, and for the other one always.
 */
private fun GameRecord.isLastHere(other: GameRecord?): Boolean {
    val mine = listOfNotNull(uploadedAtMs, pulledAtMs.takeIf { states.isEmpty() }).maxOrNull()
    val theirs = other?.inRommAtMs
    return other == null || (!other.putBackHere && mine != null && theirs != null && mine > theirs)
}

/** Whether this is another game in RomM with an ID of [target]'s. */
internal fun GameTarget.isNamesakeOf(target: GameTarget): Boolean =
    romId != target.romId &&
        game.platform == target.game.platform &&
        idsOf(this).any { it in idsOf(target) }

/**
 * This plan without the games of [targets] that share a save with another one that was last synced with another save.
 * Without RomM's list, nothing tells which of the two the save on the device comes from.
 */
internal fun BackupPlan.withoutUnsettled(
    targets: List<GameTarget>,
    records: Map<String, GameRecord>,
): BackupPlan {
    val common = CommonSaves(targets, RemoteView(emptyMap(), emptyMap()))
    val files = { game: GameTarget -> entries[game.game.path].orEmpty().keys }
    return copy(
        collect =
            collect.filter { target ->
                val own = records[target.game.path].forRom(target.romId)
                common.sharing(target, files).all { other ->
                    val theirs = records[other.game.path].forRom(other.romId)
                    own?.contentHash == theirs?.contentHash
                }
            },
    )
}

/**
 * The steps of one run for games that share a save, decided over [input] and the emulator's [records]. The games at the
 * paths [blank] have files without a save, so they share none.
 */
internal class CommonSteps(
    private val common: CommonSaves,
    private val input: TwoWayInput,
    private val records: Map<String, GameRecord>,
    private val blank: Set<String>,
) {
    private val files = { game: GameTarget ->
        val here = input.saveEntries(game)
        if (game.game.path !in blank && here.holdSave()) here.keys else emptySet()
    }
    private val changed =
        input.plan.collect
            .map { it.game.path }
            .toSet()

    /**
     * [steps], where no game takes or sends a save that isn't newer than that of another one with the same save files.
     * The newer save goes up for both, once nothing is open for the other game. [hashHere] collects the save of a game.
     */
    fun settle(
        steps: List<TwoWayStep>,
        hashHere: (GameTarget) -> String?,
    ): List<TwoWayStep> {
        val weighed = steps.map(::weighed)
        val found = weighed.mapNotNull { traced(it, weighed, hashHere) }
        // The same game can be found next to several others, and a question goes before the rest.
        val actions = found.sortedBy { it.second == SyncAction.CONFLICT }.toMap()
        val traced = weighed.map { step -> actions[step.path]?.let { step.copy(save = it) } ?: step }
        return traced.map { if (waits(it, traced)) it.copy(save = SyncAction.NOTHING) else it }
    }

    private fun weighed(step: TwoWayStep): TwoWayStep {
        val target = step.decision.target
        val theirs = step.decision.remoteSave?.takeIf { step.save in OPEN && step.saveAnswer == null }
        return when (theirs?.let { common.weigh(target, it, records, files) }) {
            null, Weighed.FINE -> step
            Weighed.UNSURE -> step.copy(save = SyncAction.CONFLICT)
            Weighed.OLDER -> step.copy(save = SyncAction.UPLOAD, isLater = true)
        }
    }

    /**
     * What to do when [step]'s game was last synced with an older save than another one in the same files. Either its
     * save in RomM is behind, or the older save took the place of the newer one here, and the player can have played on
     * from it. Then the player decides for the other game, whose path comes with the action.
     */
    private fun traced(
        step: TwoWayStep,
        all: List<TwoWayStep>,
        hashHere: (GameTarget) -> String?,
    ): Pair<String, SyncAction>? {
        val target = step.decision.target
        val own = recordOf(step)?.takeIf { it.copyOf == null }
        val (other, newest) = common.newerOf(target, records, files)?.takeIf { step.isUnasked } ?: return null
        val ahead = all.firstOrNull { it.path == other.game.path && it.isUnasked && it.decision.remoteSave != null }
        val isHere = { hash: String? -> hash != null && hash == hashHere(target) }
        return when {
            ahead == null || own == null -> null
            ahead.path in changed -> {
                // The file is as it was when this game synced, or it changed since for both.
                val isOwn = step.path !in changed || !newest.isLastHere(own)
                (ahead.path to SyncAction.CONFLICT).takeIf { isOwn }
            }
            step.save != SyncAction.NOTHING || ahead.save != SyncAction.NOTHING -> null
            isHere(own.contentHash) -> ahead.path to SyncAction.CONFLICT
            isHere(newest.contentHash) -> step.path to SyncAction.UPLOAD
            else -> null
        }
    }

    /**
     * Whether [step]'s save stays here while another game with the same files has a question or a download, so that one
     * answer does for both. Not when it is the newer one of the two: the player's progress goes up.
     */
    private fun waits(
        step: TwoWayStep,
        all: List<TwoWayStep>,
    ): Boolean {
        val isPlainUpload = step.save == SyncAction.UPLOAD && step.saveAnswer == null
        if (!isPlainUpload) return false
        val others = common.sharing(step.decision.target, files).map { it.game.path }
        return all.any { it.path in others && it.save in OPEN && recordOf(step)?.isNewerThan(recordOf(it)) != true }
    }

    private fun recordOf(step: TwoWayStep): GameRecord? = records[step.path].forRom(step.decision.target.romId)

    /** Whether the player has no say in it, now or before. */
    private val TwoWayStep.isUnasked get() = saveAnswer == null && save !in OPEN

    private companion object {
        val OPEN = setOf(SyncAction.DOWNLOAD, SyncAction.CONFLICT)
    }
}
