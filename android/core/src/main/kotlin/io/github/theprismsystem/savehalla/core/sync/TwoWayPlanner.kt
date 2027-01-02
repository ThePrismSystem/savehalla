package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncedBase
import io.github.theprismsystem.savehalla.core.backup.SyncedRow
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.holdsSave
import io.github.theprismsystem.savehalla.core.backup.isUnread
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.backup.waitsForSource
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.pathOf
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.SaveFamilies

/**
 * RomM's saves and states made by one emulator: the newest save of each game, and every state.
 * [othersStates] has the file names of the states of each game that another emulator made, and [hashes] the
 * hash of every save of each game, older ones too. [slots] has every save, by game.
 */
data class RemoteView(
    val saves: Map<Int, RommSave>,
    val states: Map<Int, List<RommState>>,
    val othersStates: Map<Int, Set<String>> = emptyMap(),
    /** Every save in the slot, older ones and those of other emulators too. */
    val all: List<RommSave> = emptyList(),
    val slots: Map<Int, SlotSaves> = emptyMap(),
) {
    /** The hash of each of these saves, with its game. */
    val hashes: Set<Pair<Int, String?>> =
        all.filter { it.contentHash != null }.map { it.romId to it.contentHash }.toSet()

    /**
     * Whether RomM no longer lists the save that [record] was last synced with. It deletes old versions, but after it
     * went back to a backup, the game's ID can also be another game's.
     */
    fun lacksSaveOf(record: GameRecord?): Boolean {
        val base = record?.base?.takeIf { record.slot == Settings.SHARED_SLOT } ?: return false
        return all.none {
            it.romId == record.romId && (SyncedBase.of(it) == base || it.updatedAt == record.syncedSaveAt)
        }
    }

    companion object {
        /** [makers] are the names in [RommState.maker] of the states this emulator can use, null for one without. */
        fun of(
            saves: List<RommSave>,
            states: List<RommState>,
            layout: String,
            makers: Set<String?>,
            /** The layouts whose saves count as this emulator's, by RomM's game. */
            layoutsOf: (romId: Int) -> Set<String> = { setOf(layout) },
        ): RemoteView {
            // Up to beta.2 an empty state could go up. The device's takes its place.
            val (own, others) =
                states.filter { it.sizeBytes != 0L }.partition {
                    it.emulator == layout && it.maker in makers
                }
            val slots =
                saves.groupBy { it.romId }.mapValues { (romId, list) ->
                    val (mine, theirs) = list.partition { it.emulator in layoutsOf(romId) }
                    SlotSaves(mine, theirs)
                }
            return RemoteView(
                slots.mapNotNull { (romId, slot) -> slot.newest?.let { romId to it } }.toMap(),
                own.groupBy { it.romId },
                others.groupBy({ it.romId }, { it.fileName }).mapValues { it.value.toSet() },
                saves,
                slots,
            )
        }
    }
}

/** A state's decision. [path] is where its file is, or goes, in the save root. */
data class StateDecision(
    val slot: Int,
    val path: String,
    val action: SyncAction,
    val remote: RommState?,
)

data class GameDecision(
    val target: GameTarget,
    val save: SyncAction,
    val remoteSave: RommSave?,
    val states: List<StateDecision>,
    /** Whether the save is still the one that the last sync couldn't read. */
    val isUnread: Boolean = false,
    /** RomM's row of the save that the one here was made from. Null when that isn't known. */
    val base: SyncedRow? = null,
    /** Whether [remoteSave] can take the place of the save last synced unasked, if that is the one here. */
    val isInLine: Boolean = false,
)

/**
 * Decides each game both ways from what the backup plan found changed on the device, what RomM has,
 * and the records of the last sync.
 *
 * A save hash recorded for another slot is no common base, since the shared slot never had it. RomM
 * can have a save older than the last one synced, as after its server was restored from a backup.
 * That is no newer save to take, so the player decides. The same goes for a state.
 *
 * A save in another folder than the one last synced is no change to it, and can be much older. A
 * save made after the last one was gone from the device is a new one too, and so is another profile's.
 * None of these has a common base.
 *
 * RomM hashes states itself and keeps one per file name. So a state is known by its file, and
 * compared with the device's record of each side, never across them.
 */
class TwoWayPlanner(
    private val definition: EmulatorDefinition,
    private val deviceId: String,
    /** The real folders of a game's save files, as [EmulatorRun.foldersOf] gives them. */
    private val foldersOf: (GameTarget, Set<String>) -> Set<String> = { _, _ -> emptySet() },
    /** Whether a state is in another folder than its record tells of, as [EmulatorRun.isElsewhere]. */
    private val isElsewhere: (String, StateRecord) -> Boolean = { _, _ -> false },
) {
    constructor(run: EmulatorRun, deviceId: String) : this(run.definition, deviceId, run::foldersOf, run::isElsewhere)

    fun decide(
        targets: List<GameTarget>,
        plan: BackupPlan,
        records: Map<String, GameRecord>,
        remote: RemoteView,
        asked: Set<String> = emptySet(),
    ): List<GameDecision> =
        targets.mapNotNull { target ->
            val record = records[target.game.path].forRom(target.romId)
            val waits = record.waitsForSource(plan.hasChanged(target, record))
            val isIdle = plan.holdsSave(target.game.path) && !waits
            decide(target, plan, record, remote)?.let { found ->
                found.weighed(isIdle, record, remote, isAsked = target.game.path in asked)
            }
        }

    private fun decide(
        target: GameTarget,
        plan: BackupPlan,
        record: GameRecord?,
        remote: RemoteView,
    ): Found? {
        val files = plan.entries[target.game.path].orEmpty().keys
        val hasSave = plan.holdsSave(target.game.path)
        val changed = plan.hasChanged(target, record)
        val base =
            record?.base?.let(Token::Known)?.takeUnless {
                target.game.path in plan.otherProfile || isAnother(target, files, changed, record)
            }
        val local =
            when {
                !hasSave -> null
                changed -> Token.LocalChange
                else -> base ?: Token.LocalChange
            }
        val remoteSave = remote.saves[target.romId]
        val synced = base?.takeIf { record.slot == Settings.SHARED_SLOT }
        val decided =
            SyncDecision.decide(
                local = local,
                remote =
                    remoteSave?.let {
                        Token.Known(SyncedBase.of(it))
                    },
                synced = synced,
            )
        val save =
            when {
                hasSave && record.waitsForSource(changed) -> SyncAction.NOTHING
                hasSave -> decided.over(record, remoteSave, isKnown = base != null)
                else -> decided
            }
        val states = states(target, plan, record, remote)
        return if (!hasSave &&
            remoteSave == null &&
            states.isEmpty()
        ) {
            null
        } else {
            val decision = GameDecision(target, save, remoteSave, states, plan.isStillUnread(target, record))
            Found(decision, hasBase = synced != null, isSynced = synced == local)
        }
    }

    /**
     * A [decision] over the newest saves alone. [hasBase] says that the save here comes from the one last synced with
     * the shared slot, and [isSynced] that it still is that one.
     */
    private class Found(
        val decision: GameDecision,
        val hasBase: Boolean,
        val isSynced: Boolean,
    )

    /**
     * This decision, where RomM's save takes the place of one that [isIdle], not played since the last sync, only when
     * it was made from that. A question that the player [isAsked] goes only once that is certain: RomM can drop the
     * saves that tell otherwise.
     */
    private fun Found.weighed(
        isIdle: Boolean,
        record: GameRecord?,
        remote: RemoteView,
        isAsked: Boolean,
    ): GameDecision {
        val synced = record?.takeIf { it.base != null && it.slot == Settings.SHARED_SLOT } ?: return decision
        val slot = remote.slots[decision.target.romId] ?: SlotSaves()
        val family =
            SaveFamilies.layoutsWith(
                definition.layout,
                decision.target.game.platform
                    .orEmpty(),
            )
        val line = decision.remoteSave?.let { slot.lineTo(it, synced, definition.layout, family) }
        val known =
            decision.copy(
                base = slot.parent(synced)?.takeIf { hasBase }?.let(SyncedRow::of),
                isInLine = line == Line.PROVEN || (line == Line.LIKELY && !isAsked),
            )
        return if (isIdle && isSynced) known.ofIdle(slot, synced, family) else known
    }

    private fun GameDecision.ofIdle(
        slot: SlotSaves,
        record: GameRecord,
        family: Set<String>,
    ): GameDecision =
        when {
            save == SyncAction.DOWNLOAD && !isInLine -> copy(save = SyncAction.CONFLICT)
            save == SyncAction.UPLOAD && slot.needsNo(record, definition.layout, family) ->
                copy(save = SyncAction.NOTHING, remoteSave = slot.synced(record) ?: remoteSave)
            // RomM lost it, and has an older one that other devices can still have.
            save == SyncAction.UPLOAD && remoteSave != null -> copy(save = SyncAction.CONFLICT)
            else -> this
        }

    /**
     * This action, unless [remote] is older than the save last synced. Then the player decides. When that one was
     * another emulator's, from when their saves were kept the same, the device's goes up in this one's layout. That
     * is only so when the save here [isKnown] to come from it.
     */
    private fun SyncAction.over(
        record: GameRecord?,
        remote: RommSave?,
        isKnown: Boolean,
    ): SyncAction {
        val wentBack = remote != null && record?.syncedSaveAt.isAfter(remote.updatedAt)
        val wasOthers = isKnown && record?.syncedLayout.let { it != null && it != definition.layout }
        return when {
            !wentBack || (this != SyncAction.DOWNLOAD && this != SyncAction.CONFLICT) -> this
            wasOthers -> SyncAction.UPLOAD
            else -> SyncAction.CONFLICT
        }
    }

    /**
     * Whether the save in [files] is another one than [record] tells of: none of the folders that held
     * that one holds it, or that one was gone before.
     */
    private fun isAnother(
        target: GameTarget,
        files: Set<String>,
        changed: Boolean,
        record: GameRecord,
    ): Boolean {
        val now = foldersOf(target, files)
        val elsewhere = now.isNotEmpty() && record.saveFolders.isNotEmpty() && now.none { it in record.saveFolders }
        return elsewhere || (changed && record.saveMissing)
    }

    /** Whether the [changed] state at [path] is no change to [known], the one last synced from another folder. */
    private fun isAnother(
        path: String,
        known: StateRecord,
        changed: Set<String>,
    ) = path in changed && isElsewhere(path, known)

    /** Whether [target]'s save changed here. One that couldn't be read did, also with the files of the last sync. */
    private fun BackupPlan.hasChanged(
        target: GameTarget,
        record: GameRecord?,
    ) = collects(target) || record?.isUnread == true

    /** A state that can't be read is left as it is: nothing tells whether the player changed it. */
    private fun states(
        target: GameTarget,
        plan: BackupPlan,
        record: GameRecord?,
        remoteView: RemoteView,
    ): List<StateDecision> {
        val remoteStates = remoteView.states[target.romId].orEmpty()
        val others = remoteView.othersStates[target.romId].orEmpty()
        val unreadable = plan.unreadable.filter { it.target.game.path == target.game.path }.map { it.path }
        val local = plan.stateFiles[target.game.path].orEmpty()
        val changed =
            plan.states
                .filter { it.target.game.path == target.game.path }
                .map { it.path }
                .toSet()
        val remote =
            remoteStates
                .sortedBy { it.updatedAt }
                .mapNotNull { state ->
                    definition.stateSlot(state.fileName, target)?.let { (rule, slot) ->
                        rule.pathOf(state.fileName) to (state to slot)
                    }
                }.toMap()
        return (local.keys + remote.keys - unreadable.toSet()).sorted().map { path ->
            val remoteState = remote[path]?.first
            val known = record?.states?.get(path)?.takeUnless { isAnother(path, it, changed) }
            val localToken =
                when {
                    path !in local -> null
                    known != null && path !in changed -> Token.Synced
                    else -> Token.LocalChange
                }
            val base =
                known?.version
                    ?: remoteState?.takeIf { known != null && it.originDeviceId == deviceId }?.version
            val remoteToken = remoteState?.let { if (it.version == base) Token.Synced else Token.RemoteChange }
            val decided =
                SyncDecision.decide(
                    local = localToken,
                    remote = remoteToken,
                    synced = Token.Synced.takeIf { known != null },
                )
            // RomM keeps one state per name. Two emulators would replace each other's at each sync.
            val replaced = localToken == Token.Synced && remoteState == null && path.substringAfterLast('/') in others
            val here = known.takeIf { localToken == Token.Synced }
            val action = if (replaced) SyncAction.NOTHING else decided.over(here, remoteState)
            StateDecision(local[path] ?: remote.getValue(path).second, path, action, remoteState)
        }
    }

    /** What the three-way comparison compares: a known copy of a save or state, or a side's state of change. */
    private sealed interface Token {
        data class Known(
            val base: SyncedBase,
        ) : Token

        /** Changed on the device. Its hash isn't known until it's collected. */
        data object LocalChange : Token

        data object RemoteChange : Token

        /** As it was at the last sync. */
        data object Synced : Token
    }

    /** This action, unless RomM got [remote] before the state that is [here] as it was last synced. */
    private fun SyncAction.over(
        here: StateRecord?,
        remote: RommState?,
    ): SyncAction {
        val ours = here?.rommAtMs
        val theirs = remote?.updatedAt?.let(RommTime::epochMs)
        val wentBack = ours != null && theirs != null && ours > theirs
        return if (wentBack && this == SyncAction.DOWNLOAD) SyncAction.CONFLICT else this
    }
}

/** Whether the files of [target]'s save aren't those of the last sync. */
private fun BackupPlan.collects(target: GameTarget) = collect.any { it.game.path == target.game.path }

/** Whether [target]'s save has the same files as when it couldn't be read. */
private fun BackupPlan.isStillUnread(
    target: GameTarget,
    record: GameRecord?,
) = record?.isUnread == true && !collects(target)
