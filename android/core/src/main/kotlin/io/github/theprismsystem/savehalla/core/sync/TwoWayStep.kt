package io.github.theprismsystem.savehalla.core.sync

/** One game's two-way decision with the player's answers applied; [answered] are the answers it uses. */
internal class TwoWayStep(
    val decision: GameDecision,
    val save: SyncAction,
    val saveAnswer: Choice?,
    val states: List<Pair<StateDecision, SyncAction>>,
    val answered: List<String>,
) {
    val path: String get() = decision.target.game.path

    fun pulls(): Boolean = save == SyncAction.DOWNLOAD || states.any { it.second == SyncAction.DOWNLOAD }

    /** The conflict over the save, or over the state in [slot], with what RomM has for it. */
    fun conflict(
        pkg: String,
        slot: Int?,
        changedAtMs: Long?,
    ): Conflict {
        val target = decision.target
        val base =
            Conflict(
                path = target.game.path,
                romId = target.romId,
                pkg = pkg,
                slot = slot,
                localChangedAtMs = changedAtMs,
            )
        return if (slot == null) {
            decision.remoteSave?.let(base::withRemote)
        } else {
            states
                .firstOrNull { it.first.slot == slot }
                ?.first
                ?.remote
                ?.let(base::withRemote)
        } ?: base
    }

    companion object {
        fun of(
            decision: GameDecision,
            answers: Map<String, Choice>,
            pkg: String,
        ): TwoWayStep {
            val path = decision.target.game.path
            val saveAnswer = answers[Conflicts.key(pkg, path, null)]
            val states =
                decision.states.map { state ->
                    state to resolve(state.action, answers[Conflicts.key(pkg, path, state.slot)], state.remote != null)
                }
            val keys =
                listOf(Conflicts.key(pkg, path, null)) + decision.states.map { Conflicts.key(pkg, path, it.slot) }
            val save = resolve(decision.save, saveAnswer, decision.remoteSave != null)
            return TwoWayStep(decision, save, saveAnswer, states, keys.filter { it in answers })
        }

        /** The answer overrides the decision: RomM's copy comes down if RomM has one, the device's goes up. */
        private fun resolve(
            action: SyncAction,
            answer: Choice?,
            inRomm: Boolean,
        ): SyncAction =
            when {
                answer == Choice.KEEP_ROMM && inRomm -> SyncAction.DOWNLOAD
                answer == Choice.KEEP_DEVICE -> SyncAction.UPLOAD
                else -> action
            }
    }
}
