package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.pathOf
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.RommTime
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
 * since the shared slot never had it. A save in RomM older than the last one synced, as after its
 * server was restored from a backup, is no newer save to take, so the player decides. RomM hashes
 * states itself, so a state is compared with the device's record of each side rather than across them.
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
            val record = records.games[target.game.path].forRom(target.romId)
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
                changed -> Token.LocalChange
                else -> record?.saveToken() ?: Token.LocalChange
            }
        val remoteSave = remote.saves[target.romId]
        val synced = record?.saveToken()?.takeIf { record.slot == Settings.SHARED_SLOT }
        val decided = SyncDecision.decide(local = local, remote = remoteSave?.let(::tokenOf), synced = synced)
        val wentBack = hasSave && remoteSave != null && record?.syncedSaveAt.isAfter(remoteSave.updatedAt)
        val save = if (decided == SyncAction.DOWNLOAD && wentBack) SyncAction.CONFLICT else decided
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
                    definition.stateSlot(state.fileName, target)?.let { (rule, slot) ->
                        slot to (state to rule.pathOf(state.fileName))
                    }
                }.toMap()
        return (local.keys + remote.keys).sorted().map { slot ->
            val remoteState = remote[slot]?.first
            val recorded = record?.stateHashes?.containsKey(slot) == true
            val localToken =
                when {
                    slot !in local -> null
                    recorded && slot !in changed -> Token.Synced
                    else -> Token.LocalChange
                }
            val base =
                record?.stateRemoteHashes?.get(slot)
                    ?: remoteState?.takeIf { recorded && it.originDeviceId == deviceId }?.version
            val remoteToken = remoteState?.let { if (it.version == base) Token.Synced else Token.RemoteChange }
            val action =
                SyncDecision.decide(
                    local = localToken,
                    remote = remoteToken,
                    synced = Token.Synced.takeIf { recorded },
                )
            StateDecision(slot, local[slot] ?: remote.getValue(slot).second, action, remoteState)
        }
    }

    /** What the three-way comparison compares: a known copy of a save or state, or a side's state of change. */
    private sealed interface Token {
        data class Hash(
            val hash: String,
        ) : Token

        /** RomM's save by its ID, when RomM has no hash for it. */
        data class RommId(
            val id: Int,
        ) : Token

        /** Changed on the device; its hash isn't known until it's collected. */
        data object LocalChange : Token

        data object RemoteChange : Token

        /** As it was at the last sync. */
        data object Synced : Token
    }

    private fun tokenOf(save: RommSave): Token = save.contentHash?.let(Token::Hash) ?: Token.RommId(save.id)

    private fun GameRecord.saveToken(): Token? =
        contentHash?.let { hash ->
            hash
                .removePrefix(ALPHA_ONE_ID)
                .takeIf { hash.startsWith(ALPHA_ONE_ID) }
                ?.toIntOrNull()
                ?.let(Token::RommId) ?: Token.Hash(hash)
        } ?: pulledSaveId?.let(Token::RommId)

    /** Whether this RomM time is later than [other]; not when either can't be read. */
    private fun String?.isAfter(other: String): Boolean {
        val mine = this?.let(RommTime::epochMs)
        val theirs = RommTime.epochMs(other)
        return mine != null && theirs != null && mine > theirs
    }

    private companion object {
        /** How alpha.1 recorded a save pulled without RomM's hash: this text, then RomM's ID for it. */
        const val ALPHA_ONE_ID = "\u0000RomM save "
    }
}
