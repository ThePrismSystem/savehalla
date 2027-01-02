package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncedRow
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.helper.FileEntry

/**
 * One game's two-way decision with the player's answers applied. [stale] are the keys of answers given
 * about other copies than the ones there now, which count no longer.
 */
internal data class TwoWayStep(
    val decision: GameDecision,
    val save: SyncAction,
    val saveAnswer: Choice?,
    val states: List<Pair<StateDecision, SyncAction>>,
    val stale: List<ConflictKey>,
    /**
     * RomM's save replaces the device's even where sigil sees a change: the restore of it came undone, or the files
     * here hold no save.
     */
    val again: Boolean = false,
    /** Whether the save on the device is known to be one that can't be read, so that nothing of it goes up. */
    val isUnread: Boolean = false,
    /** Whether the files on the device hold no save for certain. */
    val isBlank: Boolean = false,
    /** Whether the save here is known to come after RomM's, which is an old one of another game with the same files. */
    val isLater: Boolean = false,
) {
    val path: String get() = decision.target.game.path

    /**
     * RomM's save that an upload was made from: what the player kept the one here over, or the one last synced. The
     * save of another game wasn't made from any of this one's.
     */
    val madeFrom: SyncedRow?
        get() =
            when {
                saveAnswer != null -> decision.remoteSave?.let(SyncedRow::of)
                isLater -> null
                else -> decision.base
            }

    fun pulls(): Boolean = save == SyncAction.DOWNLOAD || states.any { it.second == SyncAction.DOWNLOAD }

    /** This step for a game whose files hold no save: RomM's comes down where it has one. */
    fun blank(): TwoWayStep {
        val action = if (decision.remoteSave == null) save else SyncAction.DOWNLOAD
        return copy(save = action, saveAnswer = null, again = true, isBlank = true)
    }

    /** The conflict over the save, or over [state], with [local] here since [changedAtMs] and what RomM has for it. */
    fun conflict(
        pkg: String,
        state: StateDecision?,
        local: Map<String, FileEntry>,
        changedAtMs: Long? = local.changedAtMs(),
    ): Conflict {
        val target = decision.target
        val base =
            Conflict(
                path = target.game.path,
                romId = target.romId,
                pkg = pkg,
                slot = state?.slot,
                statePath = state?.path,
                localChangedAtMs = changedAtMs,
                local = local,
                isUnread = state == null && isUnread,
            )
        val known =
            if (state == null) decision.remoteSave?.let(base::withRemote) else state.remote?.let(base::withRemote)
        return known ?: base
    }

    companion object {
        /** [files] gives the device's files of the save, for null, or of a state. */
        fun of(
            decision: GameDecision,
            answers: Map<ConflictKey, Answer>,
            pkg: String,
            files: (StateDecision?) -> Map<String, FileEntry>,
        ): TwoWayStep {
            val stale = mutableListOf<ConflictKey>()
            val path = decision.target.game.path

            fun standing(
                state: StateDecision?,
                id: Int?,
                updatedAt: String?,
            ): Choice? {
                val key = ConflictKey(GameKey(pkg, path), state?.path)
                val answer = answers[key] ?: return null
                val holds = answer.holdsFor(files(state), id, updatedAt)
                if (!holds) stale += key
                return answer.choice.takeIf { holds }
            }
            val saveAnswer = standing(null, decision.remoteSave?.id, decision.remoteSave?.updatedAt)
            val states =
                decision.states.map { state ->
                    state to resolve(state.action, standing(state, state.remote?.id, state.remote?.updatedAt))
                }
            val isKeptUnread = saveAnswer != null && answers[ConflictKey(GameKey(pkg, path))]?.isUnread == true
            return TwoWayStep(
                decision,
                resolve(decision.save, saveAnswer),
                saveAnswer,
                states,
                stale,
                isUnread = decision.isUnread || isKeptUnread,
            )
        }

        /** The answer overrides the decision: RomM's copy comes down, or the device's goes up. */
        private fun resolve(
            action: SyncAction,
            answer: Choice?,
        ): SyncAction =
            when (answer) {
                Choice.KEEP_ROMM -> SyncAction.DOWNLOAD
                Choice.KEEP_DEVICE -> SyncAction.UPLOAD
                null -> action
            }
    }
}
