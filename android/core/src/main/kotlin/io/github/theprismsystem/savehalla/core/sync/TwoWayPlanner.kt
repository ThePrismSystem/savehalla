package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.matches
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.settings.Settings

/** RomM's saves and states made by one emulator: the newest save of each game, and every state. */
data class RemoteView(
    val saves: Map<Int, RommSave>,
    val states: Map<Int, List<RommState>>,
) {
    companion object {
        fun of(
            saves: List<RommSave>,
            states: List<RommState>,
            layout: String,
        ) = RemoteView(
            saves
                .filter { it.emulator == layout }
                .groupBy { it.romId }
                .mapValues { (_, list) -> list.maxWith(compareBy({ it.updatedAt }, { it.id })) },
            states.filter { it.emulator == layout }.groupBy { it.romId },
        )
    }
}

/** A state slot's decision; [path] is where the slot's file is, or goes, in the save root. */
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
)

/**
 * Decides each game both ways from what the backup plan found changed on the device, what RomM
 * has, and the records of the last sync. A save hash recorded for another slot is no common base,
 * since the shared slot never had it. RomM hashes states itself, so a state is compared with the
 * device's record of each side rather than across them.
 */
class TwoWayPlanner(
    private val definition: EmulatorDefinition,
    private val deviceId: String,
) {
    fun decide(
        targets: List<GameTarget>,
        plan: BackupPlan,
        records: SyncRecords,
        remote: RemoteView,
    ): List<GameDecision> =
        targets.mapNotNull { target ->
            val record = records.games[target.game.path]?.takeIf { it.romId == target.romId }
            decide(target, plan, record, remote)
        }

    private fun decide(
        target: GameTarget,
        plan: BackupPlan,
        record: GameRecord?,
        remote: RemoteView,
    ): GameDecision? {
        val hasSave = !plan.entries[target.game.path].isNullOrEmpty()
        val changed = plan.collect.any { it.game.path == target.game.path }
        val local =
            when {
                !hasSave -> null
                changed -> LOCAL_CHANGE
                else -> record?.contentHash ?: LOCAL_CHANGE
            }
        val remoteSave = remote.saves[target.romId]
        val synced = record?.contentHash?.takeIf { record.slot == Settings.SHARED_SLOT }
        val save = SyncDecision.decide(local, remoteSave?.let(::remoteToken), synced)
        val states = states(target, plan, record, remote.states[target.romId].orEmpty())
        return if (!hasSave &&
            remoteSave == null &&
            states.isEmpty()
        ) {
            null
        } else {
            GameDecision(target, save, remoteSave, states)
        }
    }

    private fun states(
        target: GameTarget,
        plan: BackupPlan,
        record: GameRecord?,
        remoteStates: List<RommState>,
    ): List<StateDecision> {
        val identity = target.game.identity ?: return emptyList()
        val local = plan.stateFiles[target.game.path].orEmpty()
        val changed =
            plan.states
                .filter { it.target.game.path == target.game.path }
                .map { it.slot }
                .toSet()
        val remote =
            remoteStates
                .sortedBy { it.updatedAt }
                .mapNotNull { state ->
                    slotOf(state.fileName, identity)?.let { (slot, path) -> slot to (state to path) }
                }.toMap()
        return (local.keys + remote.keys).sorted().map { slot ->
            val remoteState = remote[slot]?.first
            val recorded = record?.stateHashes?.containsKey(slot) == true
            val localToken =
                when {
                    slot !in local -> null
                    recorded && slot !in changed -> SYNCED
                    else -> LOCAL_CHANGE
                }
            val base =
                record?.stateRemoteHashes?.get(slot)
                    ?: remoteState?.takeIf { recorded && it.originDeviceId == deviceId }?.contentHash
            val remoteToken =
                remoteState?.let {
                    if (it.contentHash != null &&
                        it.contentHash == base
                    ) {
                        SYNCED
                    } else {
                        REMOTE_CHANGE
                    }
                }
            val action = SyncDecision.decide(localToken, remoteToken, SYNCED.takeIf { recorded })
            StateDecision(slot, local[slot] ?: remote.getValue(slot).second, action, remoteState)
        }
    }

    /** The slot a state file of RomM's holds for the game, and its path in the save root. */
    private fun slotOf(
        fileName: String,
        identity: GameIdentity,
    ): Pair<Int, String>? =
        definition.states.firstNotNullOfOrNull { rule ->
            rule.matches(fileName, identity)?.let { slot ->
                slot to if (rule.folder.isEmpty()) fileName else "${rule.folder}/$fileName"
            }
        }

    companion object {
        /** Stand-ins that can't be a real hash: a change whose hash isn't known yet, and an unchanged side. */
        private const val LOCAL_CHANGE = "\u0000changed here"
        private const val REMOTE_CHANGE = "\u0000changed in RomM"
        private const val SYNCED = "\u0000as last synced"
        private const val REMOTE_ID = "\u0000RomM save "

        /** What stands for RomM's save in the comparison: its hash, or its ID when RomM has no hash for it. */
        fun remoteToken(save: RommSave): String = save.contentHash ?: "$REMOTE_ID${save.id}"
    }
}
